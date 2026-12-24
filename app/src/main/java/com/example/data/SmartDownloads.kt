package com.example.data

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.example.player.MediaKind
import com.example.player.PlexoMediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Smart downloads (1.3 Dopamine): new videos from your subscriptions download by themselves,
 * on Wi-Fi and on mobile data (within a daily mobile data limit), and old ones are cleaned up.
 */
object SmartDownloads {
  const val SERIES_KEY = "auto:smart"
  private const val PREFS = "smart_downloads"

  data class Settings(
    val enabled: Boolean = false,
    /** Daily limit on mobile data, in MB (0 = Wi-Fi only). */
    val mobileMb: Int = 300,
    /** Days to keep them before they're removed. */
    val keepDays: Int = 7,
    /** Height of the picture, e.g. 480. */
    val quality: Int = 480
  )

  private val _settings = MutableStateFlow(Settings())
  val settings: StateFlow<Settings> = _settings.asStateFlow()
  private var loaded = false

  fun init(context: Context) {
    if (loaded) return
    loaded = true
    val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    _settings.value = Settings(p.getBoolean("enabled", false), p.getInt("mobile_mb", 300), p.getInt("keep_days", 7), p.getInt("quality", 480))
  }

  fun update(context: Context, s: Settings) {
    _settings.value = s
    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putBoolean("enabled", s.enabled).putInt("mobile_mb", s.mobileMb).putInt("keep_days", s.keepDays).putInt("quality", s.quality).apply()
    if (s.enabled) SmartDownloadJob.schedule(context, runSoon = true) else SmartDownloadJob.cancel(context)
  }

  private fun today() = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

  /** Bytes still allowed on mobile data today. */
  fun mobileBudgetLeft(context: Context): Long {
    init(context)
    val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val used = if (p.getString("day", "") == today()) p.getLong("used", 0) else 0L
    return _settings.value.mobileMb.toLong() * 1024 * 1024 - used
  }

  fun addMobileBytes(context: Context, bytes: Long) {
    val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val t = today()
    val used = if (p.getString("day", "") == t) p.getLong("used", 0) else 0L
    p.edit().putString("day", t).putLong("used", used + bytes).apply()
  }

  /** Looks for new videos and queues them; removes old smart downloads. Returns how many were queued. */
  suspend fun run(context: Context): Int {
    init(context)
    val s = _settings.value
    if (!s.enabled) return 0
    val app = context.applicationContext
    val dao = PlexoDatabase.getInstance(app).plexoDao()
    val engine = DownloadManagerEngine.get(app, dao)
    if (engine.resolver == null) engine.resolver = { e -> DownloadResolve.resolve(app, e) }
    val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val subPrefs = app.getSharedPreferences("cinora_subs", Context.MODE_PRIVATE)

    // Clean up: smart downloads older than the chosen days.
    val all = dao.observeDownloads().first()
    val cutoff = System.currentTimeMillis() - s.keepDays * 24L * 3600_000L
    all.filter { it.seriesKey == SERIES_KEY && it.status == "COMPLETED" && it.createdAtMs < cutoff }.forEach { runCatching { engine.deleteDownload(it) } }

    val repo = com.example.plugins.PluginRepository(app)
    repo.loadPlugins()
    val sandbox = com.example.plugins.PluginSandboxEngine(app)
    val plugins = repo.plugins.value
    val have = all.map { it.mediaId }.toSet()
    val subs = dao.observeSubscriptions().first()
    var queued = 0
    for (sub in subs) {
      if (queued >= 12) break
      val url = subPrefs.getString("${sub.creatorKey}|url", null) ?: continue
      val videos = withTimeoutOrNull(25_000) { runCatching { sandbox.ytSubscriptionChannel(plugins, url) }.getOrNull()?.second } ?: continue
      // Only real videos (no live streams, no Shorts).
      val fresh = videos.filter { it.durationMs >= 75_000 }.take(5)
      val seenKey = "seen|${sub.creatorKey}"
      val seen = prefs.getStringSet(seenKey, null)
      if (seen == null) {
        // First time for this channel: start from now, don't download its older videos.
        prefs.edit().putStringSet(seenKey, fresh.map { it.id }.toSet()).apply()
        continue
      }
      val newOnes = fresh.filter { it.id !in seen && it.id !in have }
      for (v in newOnes.take(2)) {
        engine.enqueueDownload(
          item = v.copy(kind = MediaKind.VIDEO),
          downloadMode = "VIDEO",
          wifiOnly = s.mobileMb <= 0,
          existingCount = all.size + queued,
          preferredQuality = "${s.quality}p",
          seriesKey = SERIES_KEY,
          seriesTitle = "Smart downloads"
        )
        queued++
      }
      prefs.edit().putStringSet(seenKey, (seen + fresh.map { it.id }).toList().takeLast(60).toSet()).apply()
    }
    engine.startQueueIfIdle()
    return queued
  }
}

/** Runs smart downloads every few hours when there's a connection. */
class SmartDownloadJob : JobService() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var work: Job? = null

  override fun onStartJob(params: JobParameters): Boolean {
    work = scope.launch {
      runCatching { withTimeoutOrNull(4 * 60_000) { SmartDownloads.run(applicationContext) } }
      jobFinished(params, false)
    }
    return true
  }

  override fun onStopJob(params: JobParameters): Boolean { work?.cancel(); return true }

  companion object {
    private const val ID = 7301
    private const val SOON = 7302

    fun schedule(context: Context, runSoon: Boolean = false) {
      runCatching {
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        if (js.allPendingJobs.none { it.id == ID }) {
          js.schedule(
            JobInfo.Builder(ID, ComponentName(context, SmartDownloadJob::class.java))
              .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
              .setPeriodic(3 * 3600_000L)
              .setPersisted(true)
              .build()
          )
        }
        if (runSoon) {
          js.schedule(
            JobInfo.Builder(SOON, ComponentName(context, SmartDownloadJob::class.java))
              .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
              .setMinimumLatency(5_000)
              .build()
          )
        }
      }
    }

    fun cancel(context: Context) {
      runCatching { context.getSystemService(JobScheduler::class.java)?.apply { cancel(ID); cancel(SOON) } }
    }
  }
}

/** Starts waiting downloads again as soon as there's a connection, even with the app closed. */
class DownloadRetryJob : JobService() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onStartJob(params: JobParameters): Boolean {
    scope.launch {
      runCatching {
        val app = applicationContext
        val engine = DownloadManagerEngine.get(app, PlexoDatabase.getInstance(app).plexoDao())
        if (engine.resolver == null) engine.resolver = { e -> DownloadResolve.resolve(app, e) }
        engine.startQueueIfIdle()
      }
      jobFinished(params, false)
    }
    return true
  }

  override fun onStopJob(params: JobParameters): Boolean = true

  companion object {
    private const val ID = 7303
    private const val CHARGING_ID = 7305

    /** Binge Buddy "only while charging": start again once the phone is plugged in. */
    fun scheduleCharging(context: Context) {
      runCatching {
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        if (js.allPendingJobs.any { it.id == CHARGING_ID }) return
        js.schedule(
          JobInfo.Builder(CHARGING_ID, ComponentName(context, DownloadRetryJob::class.java))
            .setRequiresCharging(true)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build()
        )
      }
    }

    fun schedule(context: Context) {
      runCatching {
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        if (js.allPendingJobs.any { it.id == ID }) return
        js.schedule(
          JobInfo.Builder(ID, ComponentName(context, DownloadRetryJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build()
        )
      }
    }
  }
}

/** Gets a download link without the app's screens (for background downloads). */
object DownloadResolve {
  @Volatile private var repo: com.example.plugins.PluginRepository? = null
  @Volatile private var sandbox: com.example.plugins.PluginSandboxEngine? = null

  suspend fun resolve(context: Context, e: DownloadEntity): ResolvedDownload? {
    val page = e.sourcePageUrl ?: e.remoteUrl.takeIf { it.startsWith("jsplugin://") || it.startsWith("youtube://") } ?: return null
    val r0 = repo ?: com.example.plugins.PluginRepository(context.applicationContext).also { it.loadPlugins(); repo = it }
    val sb = sandbox ?: com.example.plugins.PluginSandboxEngine(context.applicationContext).also { sandbox = it }
    val item = PlexoMediaItem(
      id = e.mediaId, uri = page, title = e.title, creator = e.creator, kind = MediaKind.VIDEO,
      isLocalFile = false, sourceLabel = e.sourceLabel, pluginId = e.pluginId
    )
    val r = sb.resolvePlayableItem(item, r0.plugins.value)
    val variants = r.qualities.filter { it.url.startsWith("http") && !it.label.equals("Auto", ignoreCase = true) }
    val lang = variants.firstOrNull()?.audioLanguage
    val same = variants.filter { it.audioLanguage == lang }
    fun height(v: com.example.plugins.QualityVariant) = Regex("""(\d{3,4})""").find(v.label)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    val want = Regex("""(\d{3,4})""").find(e.preferredQuality.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
    val pick = want?.let { w -> same.filter { height(it) <= w }.maxByOrNull { height(it) } ?: same.minByOrNull { kotlin.math.abs(height(it) - w) } }
      ?: same.maxByOrNull { height(it) } ?: variants.firstOrNull()
    return when {
      pick != null && e.downloadMode == "AUDIO_ONLY" && !pick.audioUrl.isNullOrBlank() -> ResolvedDownload(pick.audioUrl!!, null, pick.headers)
      pick != null -> ResolvedDownload(pick.url, pick.audioUrl, pick.headers)
      r.uri.startsWith("http") -> ResolvedDownload(r.uri, r.audioUri)
      else -> null
    }
  }
}
