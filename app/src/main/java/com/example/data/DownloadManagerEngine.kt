package com.example.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.net.StreamHeaders
import com.example.player.PlexoMediaItem
import com.example.plugins.AdAndPopupBlocker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Live numbers for the Downloads screen (not stored, updated twice a second). */
data class DownloadLiveStats(
  val totalBytesPerSecond: Long = 0L,
  val peakBytesPerSecond: Long = 0L,
  val perItem: Map<String, Long> = emptyMap(),
  /** Recent total speeds, oldest first, for the small graph. */
  val history: List<Long> = emptyList()
)

/** Download settings (Settings → Downloads). */
data class DownloadSettings(
  val maxConcurrent: Int = 1,
  val connectionsPerDownload: Int = 8,
  /** 0 = no limit (full speed). */
  val speedLimitKbps: Int = 0,
  val autoSaveToGallery: Boolean = false
) {
  /**
   * YouTube limits downloads: many parallel connections at full speed can get the phone's
   * connection slowed down or briefly blocked by YouTube (errors, "confirm you're not a bot").
   */
  val youtubeFullThrottle: Boolean
    get() = speedLimitKbps == 0 && connectionsPerDownload > YOUTUBE_SAFE_CONNECTIONS

  companion object {
    /** Current download settings without starting the engine (for screens). */
    fun peekSettings(context: Context): DownloadSettings =
      read(context.getSharedPreferences("plexo_downloads", Context.MODE_PRIVATE))

    fun read(prefs: android.content.SharedPreferences) =
      DownloadSettings(
        maxConcurrent = prefs.getInt("max_concurrent", 1).coerceIn(1, 5),
        connectionsPerDownload = prefs.getInt("connections", 8).coerceIn(1, 32),
        speedLimitKbps = prefs.getInt("speed_limit_kbps", 0).coerceAtLeast(0),
        autoSaveToGallery = prefs.getBoolean("auto_gallery", false)
      )

    const val YOUTUBE_SAFE_CONNECTIONS = 4
  }
}

/** A fresh, playable link for a download, from its add-on. */
data class ResolvedDownload(
  val url: String,
  val audioUrl: String? = null,
  val headers: Map<String, String> = emptyMap()
)

private class ExpiredLinkException(msg: String) : IOException(msg)

/**
 * Plexo's built-in download engine (Ketch-style): every file is split into many parts that
 * download at the same time, HLS videos are fetched piece by piece in parallel and joined into
 * one MP4, several downloads run at once, and everything can be paused and resumed.
 */
class DownloadManagerEngine
private constructor(
  private val context: Context,
  private val dao: PlexoDao
) {
  companion object {
    @Volatile private var instance: DownloadManagerEngine? = null

    /** One engine for the whole app, so downloads keep going when screens close. */
    fun get(context: Context, dao: PlexoDao): DownloadManagerEngine =
      instance ?: synchronized(this) {
        instance ?: DownloadManagerEngine(context.applicationContext, dao).also { instance = it }
      }

    /** Bytes per request for YouTube streams; whole-file requests get slowed down by YouTube. */
    private const val CHUNK = 9L * 1024 * 1024
    private const val MIN_PART = 1L * 1024 * 1024
    private const val PREFS = "plexo_downloads"
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private val client =
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(45, TimeUnit.SECONDS)
      .followRedirects(true)
      .retryOnConnectionFailure(true)
      .connectionPool(okhttp3.ConnectionPool(32, 5, TimeUnit.MINUTES))
      .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 128; maxRequestsPerHost = 32 })
      .build()

  private val downloadsDir: File by lazy {
    (context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: File(context.filesDir, "downloads"))
      .apply { mkdirs() }
  }

  /** Gets a fresh link from the add-on (set by the app). */
  @Volatile var resolver: (suspend (DownloadEntity) -> ResolvedDownload?)? = null

  // ---- settings ----

  private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
  private val _settings = MutableStateFlow(readSettings())
  val settings: StateFlow<DownloadSettings> = _settings.asStateFlow()

  private fun readSettings() = DownloadSettings.read(prefs)

  fun updateSettings(s: DownloadSettings) {
    prefs.edit()
      .putInt("max_concurrent", s.maxConcurrent)
      .putInt("connections", s.connectionsPerDownload)
      .putInt("speed_limit_kbps", s.speedLimitKbps)
      .putBoolean("auto_gallery", s.autoSaveToGallery)
      .apply()
    _settings.value = readSettings()
    startQueueIfIdle()
  }

  // ---- live speed ----

  private val counters = ConcurrentHashMap<String, AtomicLong>()
  private val _live = MutableStateFlow(DownloadLiveStats())
  val live: StateFlow<DownloadLiveStats> = _live.asStateFlow()
  private var tickerJob: Job? = null

  private fun ensureTicker() {
    if (tickerJob?.isActive == true) return
    tickerJob =
      scope.launch {
        val last = HashMap<String, Long>()
        var lastAt = System.currentTimeMillis()
        var peak = _live.value.peakBytesPerSecond
        val history = ArrayDeque<Long>()
        while (isActive) {
          delay(500)
          val now = System.currentTimeMillis()
          val dt = (now - lastAt).coerceAtLeast(1)
          lastAt = now
          val per = HashMap<String, Long>()
          for ((id, c) in counters) {
            val v = c.get()
            val prev = last[id] ?: v
            last[id] = v
            per[id] = ((v - prev) * 1000 / dt).coerceAtLeast(0)
          }
          last.keys.retainAll(counters.keys)
          val total = per.values.sum()
          if (total > peak) peak = total
          history.addLast(total)
          while (history.size > 60) history.removeFirst()
          _live.value = DownloadLiveStats(total, peak, per, history.toList())
          if (active.isEmpty() && total == 0L && history.all { it == 0L }) {
            _live.value = DownloadLiveStats(0, peak, emptyMap(), history.toList())
            break
          }
        }
      }
  }

  // ---- speed limit (shared by all downloads) ----

  private val limiterLock = Any()
  private var bucketTokens = 0.0
  private var bucketAt = System.nanoTime()

  private suspend fun throttle(bytes: Int) {
    val kbps = _settings.value.speedLimitKbps
    if (kbps <= 0) return
    val rate = kbps * 1024.0
    while (true) {
      val wait: Long
      synchronized(limiterLock) {
        val now = System.nanoTime()
        bucketTokens = minOf(rate, bucketTokens + (now - bucketAt) / 1e9 * rate)
        bucketAt = now
        if (bucketTokens >= bytes || bytes > rate) {
          bucketTokens -= bytes
          return
        }
        wait = (((bytes - bucketTokens) / rate) * 1000).toLong().coerceAtLeast(5)
      }
      delay(wait)
    }
  }

  // ---- queue ----

  private val active = ConcurrentHashMap<String, Job>()
  /** Marks a download's coroutines, so its network calls can be cut at once on Pause or Stop. */
  private class TaskTag(val id: String) : kotlin.coroutines.AbstractCoroutineContextElement(TaskTag) {
    companion object Key : kotlin.coroutines.CoroutineContext.Key<TaskTag>
  }
  private val calls = ConcurrentHashMap<String, MutableSet<okhttp3.Call>>()
  private fun cancelCalls(id: String) { calls[id]?.toList()?.forEach { runCatching { it.cancel() } } }
  /** Why a running download was stopped: PAUSE, STOP or DELETE. */
  private val stopReason = ConcurrentHashMap<String, String>()
  private val pumpLock = Mutex()
  @Volatile private var requeued = false

  fun startQueueIfIdle() {
    scope.launch { pump() }
  }

  private fun isCharging(): Boolean =
    runCatching {
      val bm = context.getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager
      bm.isCharging
    }.getOrDefault(true)

  private suspend fun pump() {
    pumpLock.withLock {
      if (!requeued) {
        requeued = true
        runCatching { dao.requeueInterruptedDownloads() }
      }
      val limit = _settings.value.maxConcurrent
      var waitingForWifi = false
      val online = isOnline()
      var waitingForNet = false
      for (next in dao.getPendingDownloads()) {
        if (active.size >= limit) break
        if (active.containsKey(next.mediaId)) continue
        // No connection: wait (a background job and the connection callback start it again).
        if (!online) { waitingForNet = true; break }
        // Storage guard: the phone is almost full, so wait instead of failing halfway.
        if (com.example.core.StorageGuard.low()) {
          if (com.example.core.StorageGuard.shouldWarn()) {
            com.example.core.BingeNotify.show(context, 7204, "Downloads paused", "Your phone is almost out of storage. Free up some space and downloads carry on by themselves.")
          }
          waitingForNet = true
          break
        }
        // Smart downloads on mobile data stop at the daily limit, and continue on Wi-Fi.
        if (isSmart(next) && !isOnUnmeteredWifi() && SmartDownloads.mobileBudgetLeft(context) <= 0) {
          waitingForWifi = true
          continue
        }
        // Binge Buddy "only while charging".
        if (next.seriesKey?.startsWith("series:") == true && com.example.core.BingeBuddy.chargingOnly.value && !isCharging()) {
          DownloadRetryJob.scheduleCharging(context)
          continue
        }
        if (next.wifiOnly && !isOnUnmeteredWifi()) {
          if (next.status != "PAUSED_WIFI") dao.setDownloadStatus(next.mediaId, "PAUSED_WIFI", null)
          waitingForWifi = true
          continue
        }
        val id = next.mediaId
        counters[id] = AtomicLong(0)
        dao.setDownloadStatus(id, "DOWNLOADING", null)
        active[id] =
          scope.launch(TaskTag(id)) {
            try {
              runTask(next)
            } finally {
              active.remove(id)
              counters.remove(id)
              calls.remove(id)
              stopReason.remove(id)
              startQueueIfIdle()
            }
          }
      }
      if (active.isNotEmpty()) {
        DownloadService.start(context)
        ensureTicker()
        updateNotification()
      } else {
        DownloadService.stop(context)
        if (waitingForWifi) scope.launch { delay(15_000); pump() }
        if (waitingForNet) DownloadRetryJob.schedule(context)
      }
    }
  }

  private fun updateNotification() {
    val n = active.size
    val bps = _live.value.totalBytesPerSecond
    DownloadService.update(context, "Downloading $n", formatSpeed(bps), -1)
  }

  fun formatSpeed(bps: Long): String =
    when {
      bps >= 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f MB/s", bps / 1048576.0)
      bps >= 1024 -> "${bps / 1024} KB/s"
      else -> "$bps B/s"
    }

  // ---- adding ----

  suspend fun enqueueDownload(
    item: PlexoMediaItem,
    downloadMode: String, // "VIDEO" or "AUDIO_ONLY"
    wifiOnly: Boolean,
    existingCount: Int,
    headers: Map<String, String> = emptyMap(),
    sourcePageUrl: String? = null,
    preferredQuality: String? = null,
    seriesKey: String? = null,
    seriesTitle: String? = null,
    episodeNumber: Int = 0
  ) {
    if (item.isLocalFile) return
    // Add-on and YouTube videos can be queued before their link is known (e.g. a whole playlist);
    // the link is fetched when each one starts.
    val lazy = item.uri.startsWith("jsplugin://") || item.uri.startsWith("youtube://")
    if (!lazy && !item.uri.startsWith("http")) return
    if (!lazy && AdAndPopupBlocker.isAdOrTrackerUrl(item.uri)) return
    if (headers.isNotEmpty()) StreamHeaders.register(item.uri, headers)

    dao.upsertDownload(
      DownloadEntity(
        mediaId = item.id,
        title = item.title,
        creator = item.creator,
        remoteUrl = item.uri,
        audioRemoteUrl = item.audioUri?.takeIf { it.startsWith("http") },
        localFilePath = null,
        thumbnailPath = item.thumbnailPath,
        durationMs = item.durationMs,
        sourceLabel = item.sourceLabel,
        pluginId = item.pluginId,
        downloadMode = downloadMode,
        status = if (wifiOnly && !isOnUnmeteredWifi()) "PAUSED_WIFI" else "QUEUED",
        progressPercent = 0,
        priorityOrder = existingCount,
        wifiOnly = wifiOnly,
        seriesKey = seriesKey,
        seriesTitle = seriesTitle,
        episodeNumber = episodeNumber,
        headersJson = if (headers.isEmpty()) null else JSONObject(headers).toString(),
        sourcePageUrl = sourcePageUrl ?: item.uri.takeIf { lazy },
        preferredQuality = preferredQuality
      )
    )
    startQueueIfIdle()
  }

  suspend fun movePriorityUp(items: List<DownloadEntity>, index: Int) {
    if (index <= 0 || index >= items.size) return
    val current = items[index]
    val above = items[index - 1]
    dao.updateDownloadPriority(current.mediaId, index - 1)
    dao.updateDownloadPriority(above.mediaId, index)
  }

  // ---- controls ----

  /** Pause: stop now, keep what was already downloaded. */
  suspend fun pauseDownload(entity: DownloadEntity) {
    val id = entity.mediaId
    // The button changes at once; the download stops right after and keeps what it has.
    dao.setDownloadStatus(id, "PAUSED", null)
    active[id]?.let { stopReason[id] = "PAUSE"; it.cancel(); cancelCalls(id) }
  }

  /** Resume: carry on from where it stopped. */
  suspend fun resumeDownload(entity: DownloadEntity) {
    dao.setDownloadStatus(entity.mediaId, "QUEUED", null)
    startQueueIfIdle()
  }

  suspend fun retryDownload(entity: DownloadEntity) {
    dao.setDownloadStatus(entity.mediaId, "QUEUED", null)
    startQueueIfIdle()
  }

  /** Stop: cancel and throw away the partly downloaded file. It can be started again later. */
  suspend fun stopDownload(entity: DownloadEntity) {
    val id = entity.mediaId
    dao.updateDownloadProgress(id, "STOPPED", 0, 0, entity.totalBytes)
    val job = active[id]
    if (job != null) {
      stopReason[id] = "STOP"
      job.cancel()
      cancelCalls(id)
      job.join()
    }
    deleteEverything(id)
    dao.updateDownloadProgress(id, "STOPPED", 0, 0, entity.totalBytes)
  }

  /** Every file a download that isn't finished has made: parts, pieces and a half-joined file. */
  private fun deleteEverything(mediaId: String) {
    val safe = safeName(mediaId)
    downloadsDir.listFiles()?.forEach { f ->
      if (f.name.startsWith("$safe.") || f.name.startsWith("${safe}_")) runCatching { if (f.isDirectory) f.deleteRecursively() else f.delete() }
    }
  }

  suspend fun pauseAll() {
    dao.pauseAllDownloads()
    for ((id, job) in active) {
      stopReason[id] = "PAUSE"
      job.cancel()
      cancelCalls(id)
    }
  }

  suspend fun resumeAll() {
    dao.resumeAllDownloads()
    startQueueIfIdle()
  }

  private fun safeName(mediaId: String) = mediaId.replace(Regex("[^a-zA-Z0-9._-]"), "_")

  /** Throw away partly downloaded pieces (used when a fresh link is fetched). */
  fun discardParts(mediaId: String) {
    val safe = safeName(mediaId)
    downloadsDir.listFiles()?.forEach { f ->
      if (f.name.startsWith(safe) && (f.name.contains(".part") || f.name.endsWith(".plan") || f.name.endsWith(".hls") || f.name.endsWith(".ts.join") || f.name.endsWith(".m4s.join"))) {
        runCatching { if (f.isDirectory) f.deleteRecursively() else f.delete() }
      }
    }
  }

  suspend fun deleteDownload(entity: DownloadEntity) {
    val job = active[entity.mediaId]
    if (job != null) {
      stopReason[entity.mediaId] = "DELETE"
      job.cancel()
      cancelCalls(entity.mediaId)
      job.join()
    }
    if (entity.status != "COMPLETED") deleteEverything(entity.mediaId)
    entity.localFilePath?.let { runCatching { File(it).delete() } }
    discardParts(entity.mediaId)
    dao.deleteDownload(entity.mediaId)
  }

  // ---- running one download ----

  private fun headersOf(task: DownloadEntity, url: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    out["User-Agent"] = StreamHeaders.FALLBACK_UA
    task.headersJson?.let { j ->
      runCatching { val o = JSONObject(j); o.keys().forEach { k -> out[k] = o.getString(k) } }
    }
    out.putAll(StreamHeaders.forUrl(url))
    return out
  }

  private suspend fun refreshLink(task: DownloadEntity): DownloadEntity? {
    val r = resolver ?: return null
    val fresh = runCatching { r(task) }.getOrNull() ?: return null
    if (!fresh.url.startsWith("http")) return null
    if (fresh.headers.isNotEmpty()) StreamHeaders.register(fresh.url, fresh.headers)
    val hj = if (fresh.headers.isEmpty()) task.headersJson else JSONObject(fresh.headers).toString()
    dao.updateDownloadSource(task.mediaId, fresh.url, fresh.audioUrl, hj)
    return task.copy(remoteUrl = fresh.url, audioRemoteUrl = fresh.audioUrl, headersJson = hj)
  }

  private suspend fun runTask(start: DownloadEntity) {
    val id = start.mediaId
    var task = start
    var progress = Progress(task.downloadedBytes, task.totalBytes)
    val saver =
      scope.launch {
        while (isActive) {
          delay(1000)
          val p = progress
          // Progress only: a Pause or Stop tapped meanwhile is never overwritten.
          dao.updateDownloadBytes(id, p.percent(), p.done.get(), p.total.get())
          if (p.joining >= 0) DownloadService.update(context, "Joining picture and sound", "${p.joining}%", p.joining)
          else updateNotification()
        }
      }
    try {
      if (!task.remoteUrl.startsWith("http")) {
        task = refreshLink(task) ?: throw IOException("Couldn't get a video link from the add-on")
      }
      var attempt = 0
      while (true) {
        try {
          progress = Progress(0, 0)
          val file = download(task, progress) { dao.markJoining(id) }
          saver.cancel()
          dao.markDownloadDone(id, file.absolutePath)
          netRetries.remove(id)
          if (isSmart(task) && !isOnUnmeteredWifi()) SmartDownloads.addMobileBytes(context, file.length())
          DownloadService.done(context, task.title)
          if (_settings.value.autoSaveToGallery) {
            runCatching { saveToGallery(dao.getDownload(id) ?: task) }
          }
          return
        } catch (e: ExpiredLinkException) {
          // Links from sites run out: get a fresh one once, then try again.
          attempt++
          val fresh = if (attempt <= 1) refreshLink(task) else null
          if (fresh == null) throw e
          // Same file on a new link (same size): keep what was downloaded. Otherwise start that file again.
          fun clen(u: String?) = u?.let { Regex("[?&]clen=(\\d+)").find(it)?.groupValues?.get(1) }
          val same = clen(task.remoteUrl) != null && clen(task.remoteUrl) == clen(fresh.remoteUrl) && clen(task.audioRemoteUrl) == clen(fresh.audioRemoteUrl)
          if (!same) discardParts(id)
          task = fresh
        }
      }
    } catch (e: Throwable) {
      saver.cancel()
      // A cut network call shows up as an error: if Pause, Stop or Delete was tapped, it's a stop, not a failure.
      if (e is CancellationException || stopReason.containsKey(id)) {
        val pct = if (progress.joining >= 0) progress.downloadPercent() else progress.percent()
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
          when (stopReason[id]) {
            "PAUSE" -> dao.updateDownloadProgress(id, "PAUSED", pct, progress.done.get(), progress.total.get())
            "STOP", "DELETE" -> Unit
            else -> dao.updateDownloadProgress(id, "QUEUED", pct, progress.done.get(), progress.total.get())
          }
        }
        return
      }
      // The connection dropped: wait and continue by itself, keeping what's downloaded.
      if (e !is ExpiredLinkException && isNetworkError(e)) {
        val n = if (isOnline()) (netRetries[id] ?: 0) + 1 else (netRetries[id] ?: 0)
        netRetries[id] = n
        if (n <= 12) {
          kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            dao.updateDownloadProgress(id, "QUEUED", progress.downloadPercent(), progress.done.get(), progress.total.get())
            dao.setDownloadStatus(id, "QUEUED", "Waiting for the connection")
          }
          if (isOnline()) scope.launch { delay(5_000L * n.coerceAtMost(6)); pump() } else DownloadRetryJob.schedule(context)
          return
        }
      }
      val expired = e is ExpiredLinkException
      val status = if (expired) "EXPIRED" else "FAILED"
      kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
        dao.updateDownloadProgress(id, status, progress.percent(), progress.done.get(), progress.total.get())
        dao.setDownloadStatus(id, status, e.message?.take(160))
      }
    }
  }

  private class Progress(done: Long, total: Long) {
    val done = AtomicLong(done)
    val total = AtomicLong(total)
    /** For HLS, where sizes are unknown: pieces finished / all pieces. */
    val piecesDone = AtomicInteger(0)
    @Volatile var pieces = 0
    /** While joining picture and sound: 0..100, otherwise -1. */
    @Volatile var joining = -1
    fun downloadPercent(): Int =
      when {
        pieces > 0 -> (piecesDone.get() * 100 / pieces).coerceIn(0, 99)
        total.get() > 0 -> (done.get() * 100 / total.get()).toInt().coerceIn(0, 99)
        else -> 0
      }
    fun percent(): Int = if (joining >= 0) joining.coerceIn(0, 99) else downloadPercent()
  }

  private suspend fun download(task: DownloadEntity, progress: Progress, onJoining: suspend () -> Unit = {}): File {
    val safe = safeName(task.mediaId)
    val url = task.remoteUrl
    val isHls = url.contains(".m3u8", ignoreCase = true) || url.contains("/hls", ignoreCase = true) && !url.contains(".mp4")
    if (isHls && task.downloadMode != "AUDIO_ONLY") {
      return downloadHls(task, url, File(downloadsDir, "$safe.mp4"), progress)
    }
    val ext = if (task.downloadMode == "AUDIO_ONLY") "m4a" else "mp4"
    val finalFile = File(downloadsDir, "$safe.$ext")
    val audio = task.audioRemoteUrl
    if (task.downloadMode == "AUDIO_ONLY" || audio.isNullOrBlank()) {
      val part = File(downloadsDir, "$safe.part")
      downloadFile(task, url, part, progress)
      finalFile.delete()
      if (!part.renameTo(finalFile)) throw IOException("Couldn't save the file")
      return finalFile
    }
    // Separate picture and sound (HD on YouTube): fetch both at once, then join them on the phone.
    val tempVideo = File(downloadsDir, "${safe}_v.part")
    val tempAudio = File(downloadsDir, "${safe}_a.part")
    coroutineScope {
      val v = async { downloadFile(task, url, tempVideo, progress) }
      val a = async { downloadFile(task, audio, tempAudio, progress) }
      awaitAll(v, a)
    }
    // Join: the streams are only copied into one file (no re-encoding), with a percentage shown.
    progress.joining = 0
    onJoining()
    val job = kotlin.coroutines.coroutineContext[Job]
    val muxed =
      kotlinx.coroutines.withContext(Dispatchers.IO) {
        muxVideoAndAudio(tempVideo, tempAudio, finalFile, File(downloadsDir, "$safe.webm"), { pct -> progress.joining = pct }, { job?.isActive == false })
      } ?: run {
        kotlin.coroutines.coroutineContext.ensureActive()
        throw IOException("Couldn't join picture and sound")
      }
    progress.joining = 100
    runCatching { tempVideo.delete() }
    runCatching { tempAudio.delete() }
    return muxed
  }

  private suspend fun httpGet(url: String, headers: Map<String, String>, range: String? = null): okhttp3.Response {
    val ctx = kotlin.coroutines.coroutineContext
    ctx.ensureActive()
    val req =
      Request.Builder().url(url).apply {
        headers.forEach { (k, v) -> header(k, v) }
        if (range != null) header("Range", range)
      }.build()
    val call = client.newCall(req)
    ctx[TaskTag]?.id?.let { owner -> calls.getOrPut(owner) { ConcurrentHashMap.newKeySet() }.add(call) }
    val resp =
      try { call.execute() } catch (e: IOException) {
        if (call.isCanceled()) throw CancellationException("Stopped") else throw e
      }
    if (resp.code == 403 || resp.code == 410 || resp.code == 401) {
      resp.close()
      throw ExpiredLinkException("The link expired or was refused (HTTP ${resp.code})")
    }
    return resp
  }

  /** Reads a response body into [out], counting speed and honouring the speed limit and pausing. */
  private suspend fun pipe(
    input: java.io.InputStream,
    write: (ByteArray, Int) -> Unit,
    counter: AtomicLong?,
    progress: Progress
  ) {
    val buf = ByteArray(256 * 1024)
    while (true) {
      kotlin.coroutines.coroutineContext.ensureActive()
      val n = input.read(buf)
      if (n == -1) break
      throttle(n)
      write(buf, n)
      counter?.addAndGet(n.toLong())
      progress.done.addAndGet(n.toLong())
    }
  }

  /**
   * Downloads [url] into [target] using many connections at once when the server allows it,
   * continuing from whatever was already downloaded.
   */
  private suspend fun downloadFile(task: DownloadEntity, url: String, target: File, progress: Progress) {
    val headers = headersOf(task, url)
    val counter = counters[task.mediaId]
    val youtube = url.contains("googlevideo.com")
    val clen = Regex("[?&]clen=(\\d+)").find(url)?.groupValues?.get(1)?.toLongOrNull()

    // How big is it, and can it be fetched in parts?
    var total = clen ?: -1L
    var ranges = clen != null
    if (!youtube || clen == null) {
      runCatching {
        httpGet(url, headers, "bytes=0-0").use { r ->
          val cr = r.header("Content-Range")
          if (r.code == 206 && cr != null) {
            ranges = true
            total = cr.substringAfter("/").trim().toLongOrNull() ?: total
          } else if (r.isSuccessful) {
            total = r.body?.contentLength()?.takeIf { it > 0 } ?: total
          }
        }
      }.onFailure { if (it is ExpiredLinkException || it is CancellationException) throw it }
    }
    if (total > 0) progress.total.addAndGet(total)

    val wanted = _settings.value.connectionsPerDownload
    val parts =
      if (!ranges || total <= 0) 1
      else minOf(wanted.toLong(), maxOf(1L, total / MIN_PART)).toInt()

    if (parts <= 1) {
      // One connection, continuing from the end of what we have.
      // (A file started with many connections is laid out differently: start it again.)
      File(target.path + ".plan").takeIf { it.exists() }?.let { it.delete(); target.delete() }
      var have = if (target.exists()) target.length() else 0L
      if (total in 1..have) { progress.done.addAndGet(have); return }
      if (youtube && total > 0) {
        progress.done.addAndGet(have)
        while (have < total) {
          val end = minOf(have + CHUNK, total) - 1
          httpGet("$url&range=$have-$end", headers).use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            FileOutputStream(target, true).use { out ->
              r.body!!.byteStream().use { pipe(it, { b, n -> out.write(b, 0, n); have += n }, counter, progress) }
            }
          }
        }
        return
      }
      httpGet(url, headers, if (have > 0 && ranges) "bytes=$have-" else null).use { r ->
        if (r.code == 416) return
        if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
        val append = r.code == 206 && have > 0
        if (!append) have = 0L
        progress.done.addAndGet(have)
        if (total <= 0) r.body?.contentLength()?.takeIf { it > 0 }?.let { progress.total.addAndGet(it + have) }
        FileOutputStream(target, append).use { out ->
          r.body!!.byteStream().use { pipe(it, { b, n -> out.write(b, 0, n) }, counter, progress) }
        }
      }
      return
    }

    // Many connections, all writing straight into one file at their own place, so nothing is copied
    // again afterwards. How far each part got is kept in the .plan file, so Resume carries on from there.
    val plan = File(target.path + ".plan")
    val size = total / parts
    val got = LongArray(parts)
    val planHead = "$total:$parts"
    val old = runCatching { plan.readLines() }.getOrNull()
    if (old != null && old.firstOrNull() == planHead && target.exists() && target.length() == total) {
      old.drop(1).take(parts).forEachIndexed { i, l -> got[i] = l.toLongOrNull() ?: 0L }
    } else {
      for (i in 0 until 64) File(target.path + ".p$i").delete()
      target.delete()
      RandomAccessFile(target, "rw").use { it.setLength(total) }
    }
    fun savePlan() = runCatching { plan.writeText(planHead + "\n" + got.joinToString("\n")) }
    savePlan()
    progress.done.addAndGet(got.sum())
    val planSaver = scope.launch { while (isActive) { delay(1000); synchronized(got) { savePlan() } } }
    try {
      RandomAccessFile(target, "rw").use { raf ->
        val ch = raf.channel
        coroutineScope {
          (0 until parts).map { i ->
            async(Dispatchers.IO) {
              val from = i * size
              val to = if (i == parts - 1) total - 1 else from + size - 1
              var tries = 0
              while (from + got[i] <= to) {
                try {
                  val at = from + got[i]
                  val rangeUrl = if (youtube) "$url&range=$at-$to" else url
                  httpGet(rangeUrl, headers, if (youtube) null else "bytes=$at-$to").use { r ->
                    if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                    if (!youtube && r.code != 206) throw IOException("Server ignored the part request")
                    r.body!!.byteStream().use {
                      pipe(it, { b, n ->
                        val bb = ByteBuffer.wrap(b, 0, n)
                        var pos = from + got[i]
                        while (bb.hasRemaining()) pos += ch.write(bb, pos)
                        synchronized(got) { got[i] += n }
                      }, counter, progress)
                    }
                  }
                } catch (e: CancellationException) {
                  throw e
                } catch (e: ExpiredLinkException) {
                  throw e
                } catch (e: IOException) {
                  kotlin.coroutines.coroutineContext.ensureActive()
                  tries++
                  if (tries > 6) throw e
                  delay(800L * tries)
                }
              }
            }
          }.awaitAll()
        }
      }
    } finally {
      planSaver.cancel()
      synchronized(got) { savePlan() }
    }
    plan.delete()
  }

  // ---- HLS (m3u8) ----

  private class Segment(val index: Int, val url: String, val keyUrl: String?, val iv: ByteArray?, val seq: Long)

  private fun resolveUrl(base: String, ref: String): String =
    runCatching { java.net.URL(java.net.URL(base), ref.trim()).toString() }.getOrDefault(ref.trim())

  private suspend fun fetchText(url: String, headers: Map<String, String>): String =
    httpGet(url, headers).use { r ->
      if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
      r.body?.string().orEmpty()
    }

  private fun heightOfLabel(label: String?): Int =
    Regex("(\\d{3,4})p?").find(label.orEmpty())?.groupValues?.get(1)?.toIntOrNull() ?: 0

  private suspend fun downloadHls(task: DownloadEntity, masterUrl: String, target: File, progress: Progress): File {
    val headers = headersOf(task, masterUrl)
    var playlistUrl = masterUrl
    var text = fetchText(masterUrl, headers)
    if (!text.contains("#EXTM3U")) throw IOException("Not a video playlist")

    // A master list: pick the wanted quality (or the best).
    if (text.contains("#EXT-X-STREAM-INF")) {
      val lines = text.lines()
      data class V(val h: Int, val bw: Long, val url: String)
      val vs = ArrayList<V>()
      for (i in lines.indices) {
        val l = lines[i]
        if (!l.startsWith("#EXT-X-STREAM-INF")) continue
        val res = Regex("RESOLUTION=(\\d+)x(\\d+)").find(l)
        val h = res?.let { minOf(it.groupValues[1].toInt(), it.groupValues[2].toInt()) } ?: 0
        val bw = Regex("BANDWIDTH=(\\d+)").find(l)?.groupValues?.get(1)?.toLongOrNull() ?: 0
        val next = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") } ?: continue
        vs.add(V(h, bw, resolveUrl(masterUrl, next)))
      }
      val want = heightOfLabel(task.preferredQuality)
      val pick =
        (if (want > 0) vs.minByOrNull { kotlin.math.abs(it.h - want) * 10_000_000L - it.bw } else null)
          ?: vs.maxByOrNull { it.h * 100_000_000L + it.bw }
          ?: throw IOException("No video quality in the playlist")
      playlistUrl = pick.url
      text = fetchText(playlistUrl, headersOf(task, playlistUrl))
    }

    // Read the pieces (and how they are locked, if they are).
    val segs = ArrayList<Segment>()
    var keyUrl: String? = null
    var iv: ByteArray? = null
    var seq = Regex("#EXT-X-MEDIA-SEQUENCE:(\\d+)").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
    var initUrl: String? = null
    for (raw in text.lines()) {
      val l = raw.trim()
      when {
        l.startsWith("#EXT-X-KEY") -> {
          val method = Regex("METHOD=([A-Z0-9-]+)").find(l)?.groupValues?.get(1)
          if (method == null || method == "NONE") { keyUrl = null; iv = null }
          else if (method != "AES-128") throw IOException("This video is locked with $method and can't be saved")
          else {
            keyUrl = Regex("URI=\"([^\"]+)\"").find(l)?.groupValues?.get(1)?.let { resolveUrl(playlistUrl, it) }
            iv = Regex("IV=0[xX]([0-9a-fA-F]+)").find(l)?.groupValues?.get(1)?.let { hexToBytes(it.padStart(32, '0')) }
          }
        }
        l.startsWith("#EXT-X-MAP") ->
          initUrl = Regex("URI=\"([^\"]+)\"").find(l)?.groupValues?.get(1)?.let { resolveUrl(playlistUrl, it) }
        l.isNotEmpty() && !l.startsWith("#") -> {
          segs.add(Segment(segs.size, resolveUrl(playlistUrl, l), keyUrl, iv, seq))
          seq++
        }
      }
    }
    if (segs.isEmpty()) throw IOException("The playlist has no video pieces")

    val dir = File(downloadsDir, safeName(task.mediaId) + ".hls").apply { mkdirs() }
    progress.pieces = segs.size
    val keys = ConcurrentHashMap<String, ByteArray>()
    val segHeaders = headersOf(task, segs.first().url)
    val counter = counters[task.mediaId]
    val next = AtomicInteger(0)
    val workers = _settings.value.connectionsPerDownload.coerceIn(1, 16)

    for (s in segs) if (File(dir, "%05d.seg".format(s.index)).exists()) progress.piecesDone.incrementAndGet()

    coroutineScope {
      (0 until workers).map {
        async(Dispatchers.IO) {
          while (true) {
            val i = next.getAndIncrement()
            if (i >= segs.size) break
            val s = segs[i]
            val done = File(dir, "%05d.seg".format(s.index))
            if (done.exists()) continue
            var tries = 0
            while (true) {
              try {
                val bytes = java.io.ByteArrayOutputStream()
                httpGet(s.url, segHeaders).use { r ->
                  if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                  r.body!!.byteStream().use { pipe(it, { b, n -> bytes.write(b, 0, n) }, counter, progress) }
                }
                var data = bytes.toByteArray()
                if (s.keyUrl != null) {
                  val key = keys.getOrPut(s.keyUrl) {
                    httpGet(s.keyUrl, headersOf(task, s.keyUrl)).use { r ->
                      if (!r.isSuccessful) throw IOException("Key HTTP ${r.code}")
                      r.body!!.bytes()
                    }
                  }
                  val ivBytes = s.iv ?: ByteBuffer.allocate(16).putLong(8, s.seq).array()
                  val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
                  c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(ivBytes))
                  data = c.doFinal(data)
                }
                val tmp = File(dir, "%05d.tmp".format(s.index))
                tmp.writeBytes(data)
                tmp.renameTo(done)
                progress.piecesDone.incrementAndGet()
                break
              } catch (e: CancellationException) {
                throw e
              } catch (e: ExpiredLinkException) {
                throw e
              } catch (e: Exception) {
                tries++
                if (tries > 6) throw IOException("A video piece failed: ${e.message}")
                delay(600L * tries)
              }
            }
          }
        }
      }.awaitAll()
    }

    // Join the pieces into one file, then repackage as MP4 so every gallery app can play it.
    val isFmp4 = initUrl != null
    val joined = File(downloadsDir, safeName(task.mediaId) + if (isFmp4) ".m4s.join" else ".ts.join")
    FileOutputStream(joined, false).use { out ->
      if (initUrl != null) {
        httpGet(initUrl!!, segHeaders).use { r -> r.body!!.byteStream().use { it.copyTo(out) } }
      }
      for (s in segs) File(dir, "%05d.seg".format(s.index)).inputStream().use { it.copyTo(out) }
    }
    target.delete()
    val ok = runCatching { remuxToMp4(joined, target) }.getOrDefault(false)
    val result =
      if (ok && target.length() > 0) {
        joined.delete()
        target
      } else {
        // Couldn't repackage: keep it as it is (Plexo still plays it).
        val keep = File(downloadsDir, safeName(task.mediaId) + if (isFmp4) ".mp4" else ".ts")
        keep.delete()
        joined.renameTo(keep)
        keep
      }
    dir.deleteRecursively()
    return result
  }

  private fun hexToBytes(hex: String): ByteArray =
    ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

  /** Copies every picture and sound track of [input] (TS or fragmented MP4) into a normal MP4. */
  private fun remuxToMp4(input: File, output: File): Boolean {
    val ex = MediaExtractor()
    var muxer: MediaMuxer? = null
    var started = false
    try {
      ex.setDataSource(input.absolutePath)
      muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
      val map = HashMap<Int, Int>()
      for (i in 0 until ex.trackCount) {
        val f = ex.getTrackFormat(i)
        val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
        if (mime.startsWith("video/") || mime.startsWith("audio/")) {
          ex.selectTrack(i)
          map[i] = muxer.addTrack(f)
        }
      }
      if (map.isEmpty()) return false
      muxer.start()
      started = true
      val buf = ByteBuffer.allocate(4 * 1024 * 1024)
      val info = MediaCodec.BufferInfo()
      while (true) {
        val size = ex.readSampleData(buf, 0)
        if (size < 0) break
        val t = map[ex.sampleTrackIndex]
        if (t != null) {
          info.offset = 0
          info.size = size
          info.presentationTimeUs = ex.sampleTime.coerceAtLeast(0L)
          info.flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
          muxer.writeSampleData(t, buf, info)
        }
        ex.advance()
      }
      return true
    } catch (e: Throwable) {
      return false
    } finally {
      if (started) runCatching { muxer?.stop() }
      runCatching { muxer?.release() }
      runCatching { ex.release() }
    }
  }

  // ---- Gallery ----

  /** Copies a finished download into the phone's Gallery (Movies/Plexo/<series>). Returns where it went. */
  suspend fun saveToGallery(entity: DownloadEntity): String? =
    kotlinx.coroutines.withContext(Dispatchers.IO) {
      val src = entity.localFilePath?.let { File(it) }?.takeIf { it.exists() } ?: return@withContext null
      val ext = src.extension.ifBlank { "mp4" }
      // Neat folders: Movies/Cinora/Playlists/<playlist> for playlists, Movies/Cinora/Videos for single videos.
      val series = cleanName(entity.seriesTitle ?: "")
      val folder =
        when {
          series.isBlank() -> "Videos"
          entity.seriesKey?.contains("list=") == true -> "Playlists/$series"
          else -> series
        }
      val epPrefix = if (entity.episodeNumber > 0) "E%02d - ".format(entity.episodeNumber) else ""
      val name = cleanName(epPrefix + entity.title).take(120).ifBlank { "Video" } + "." + ext
      val mime =
        when (ext.lowercase()) {
          "ts" -> "video/mp2t"
          "webm" -> "video/webm"
          "m4a" -> "audio/mp4"
          else -> "video/mp4"
        }
      val relDir = Environment.DIRECTORY_MOVIES + "/Cinora" + if (folder.isNotBlank()) "/$folder" else ""
      val where: String? =
        if (Build.VERSION.SDK_INT >= 29) {
          val values =
            ContentValues().apply {
              put(MediaStore.MediaColumns.DISPLAY_NAME, name)
              put(MediaStore.MediaColumns.MIME_TYPE, mime)
              put(MediaStore.MediaColumns.RELATIVE_PATH, relDir)
              put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
          val collection =
            if (mime.startsWith("audio")) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
          val resolver = context.contentResolver
          val uri = resolver.insert(collection, values) ?: return@withContext null
          resolver.openOutputStream(uri)?.use { out -> src.inputStream().use { it.copyTo(out, 1 shl 20) } }
          values.clear()
          values.put(MediaStore.MediaColumns.IS_PENDING, 0)
          resolver.update(uri, values, null, null)
          "$relDir/$name"
        } else {
          @Suppress("DEPRECATION")
          val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Cinora" + if (folder.isNotBlank()) "/$folder" else "")
          dir.mkdirs()
          val out = File(dir, name)
          src.copyTo(out, overwrite = true)
          android.media.MediaScannerConnection.scanFile(context, arrayOf(out.absolutePath), arrayOf(mime), null)
          out.absolutePath
        }
      if (where != null) dao.setDownloadExported(entity.mediaId, where)
      where
    }

  /** Saves every finished episode of a series to the Gallery. Returns how many were saved. */
  suspend fun exportSeries(seriesKey: String): Int {
    var n = 0
    for (d in dao.getAllDownloads()) {
      if (d.seriesKey == seriesKey && d.status == "COMPLETED") {
        if (runCatching { saveToGallery(d) }.getOrNull() != null) n++
      }
    }
    return n
  }

  private fun cleanName(s: String) = s.replace(Regex("[\\\\/:*?\"<>|]"), " ").replace(Regex("\\s+"), " ").trim()

  /**
   * Joins the downloaded picture and sound into one file without re-encoding.
   * The container follows the formats: VP9 + Opus → WebM; H.264 / H.265 / AV1 + AAC → MP4.
   * Android's own joiner is tried first; for formats it can't take (AV1 on older Android, mixed pairs)
   * Media3's MP4 joiner is used instead.
   */
  private fun muxVideoAndAudio(
    videoFile: File,
    audioFile: File,
    mp4Out: File,
    webmOut: File,
    onProgress: (Int) -> Unit = {},
    stopped: () -> Boolean = { false }
  ): File? {
    val ctl = JoinCtl(onProgress, stopped)
    fun probe(f: File, prefix: String): Pair<Int, MediaFormat>? {
      val ex = MediaExtractor()
      return try {
        ex.setDataSource(f.absolutePath)
        val idx = findTrackIndex(ex, prefix) ?: return null
        idx to ex.getTrackFormat(idx)
      } catch (_: Exception) { null } finally { runCatching { ex.release() } }
    }
    val (_, vFormat) = probe(videoFile, "video/") ?: return null
    val (_, aFormat) = probe(audioFile, "audio/") ?: return null
    val vMime = vFormat.getString(MediaFormat.KEY_MIME).orEmpty().lowercase()
    val aMime = aFormat.getString(MediaFormat.KEY_MIME).orEmpty().lowercase()
    val webmPicture = vMime.contains("vp8") || vMime.contains("vp9")
    val webmSound = aMime.contains("opus") || aMime.contains("vorbis")
    val mp4Picture = vMime.contains("avc") || vMime.contains("hevc") || (vMime.contains("av01") && Build.VERSION.SDK_INT >= 34)
    val mp4Sound = aMime.contains("mp4a") || aMime.contains("aac")
    // Pick the container that fits the formats first, so the file is normally written in one pass:
    // VP9 + Opus → WebM, H.264 / H.265 + AAC → MP4, anything else (AV1, mixed pairs) → Media3's MP4 joiner.
    val tries = ArrayList<() -> File?>()
    when {
      webmPicture && webmSound -> tries += { joinWithAndroid(videoFile, audioFile, webmOut, MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM, ctl) }
      mp4Picture && mp4Sound -> tries += { joinWithAndroid(videoFile, audioFile, mp4Out, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4, ctl) }
    }
    tries += { joinWithMedia3(videoFile, audioFile, mp4Out, ctl) }
    if (!(mp4Picture && mp4Sound)) tries += { joinWithAndroid(videoFile, audioFile, mp4Out, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4, ctl) }
    if (!(webmPicture && webmSound)) tries += { joinWithAndroid(videoFile, audioFile, webmOut, MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM, ctl) }
    for (t in tries) {
      if (stopped()) break
      val out = runCatching { t() }.getOrNull()
      if (out != null && out.exists() && out.length() > 0) {
        // Remove a half-written file of the other kind, if any.
        (if (out == mp4Out) webmOut else mp4Out).takeIf { it.exists() }?.delete()
        return out
      }
    }
    mp4Out.delete()
    webmOut.delete()
    return null
  }

  private class JoinCtl(val report: (Int) -> Unit = {}, val stop: () -> Boolean = { false })

  /** Reads samples from both files in time order (interleaved), growing the buffer for big 8K frames. */
  private inline fun copyInterleaved(
    videoFile: File,
    audioFile: File,
    ctl: JoinCtl,
    vFormatOut: (MediaFormat) -> Unit,
    aFormatOut: (MediaFormat) -> Unit,
    start: () -> Unit,
    write: (isVideo: Boolean, buf: ByteBuffer, info: MediaCodec.BufferInfo) -> Unit
  ) {
    val vEx = MediaExtractor()
    val aEx = MediaExtractor()
    try {
      vEx.setDataSource(videoFile.absolutePath)
      aEx.setDataSource(audioFile.absolutePath)
      val vi = findTrackIndex(vEx, "video/") ?: throw IOException("no picture track")
      val ai = findTrackIndex(aEx, "audio/") ?: throw IOException("no sound track")
      vEx.selectTrack(vi)
      aEx.selectTrack(ai)
      val vf = vEx.getTrackFormat(vi)
      val af = aEx.getTrackFormat(ai)
      vFormatOut(vf)
      aFormatOut(af)
      start()
      val height = runCatching { vf.getInteger(MediaFormat.KEY_HEIGHT) }.getOrDefault(1080)
      var size =
        maxOf(
          runCatching { vf.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) }.getOrDefault(0),
          when { height >= 4320 -> 24; height >= 2160 -> 12; else -> 4 } * 1024 * 1024
        )
      var buf = ByteBuffer.allocateDirect(size)
      val info = MediaCodec.BufferInfo()
      var vDone = false
      var aDone = false
      val duration =
        maxOf(
          runCatching { vf.getLong(MediaFormat.KEY_DURATION) }.getOrDefault(0L),
          runCatching { af.getLong(MediaFormat.KEY_DURATION) }.getOrDefault(0L)
        ).coerceAtLeast(1L)
      var lastPct = -1
      var count = 0
      val report = ctl.report
      val stop = ctl.stop
      while (!vDone || !aDone) {
        if ((++count and 63) == 0) {
          if (stop()) throw CancellationException("Stopped while joining")
          val t = minOf(if (vDone) Long.MAX_VALUE else vEx.sampleTime, if (aDone) Long.MAX_VALUE else aEx.sampleTime)
          val pct = if (t == Long.MAX_VALUE) 100 else (t * 100 / duration).toInt().coerceIn(0, 99)
          if (pct != lastPct) { lastPct = pct; report(pct) }
        }
        val useVideo = !vDone && (aDone || vEx.sampleTime <= aEx.sampleTime)
        val ex = if (useVideo) vEx else aEx
        val need = ex.sampleSize
        if (need < 0 && ex.sampleTime < 0) { if (useVideo) vDone = true else aDone = true; continue }
        if (need > size) { size = (need * 1.5).toLong().toInt(); buf = ByteBuffer.allocateDirect(size) }
        buf.clear()
        val n = ex.readSampleData(buf, 0)
        if (n < 0) { if (useVideo) vDone = true else aDone = true; continue }
        info.offset = 0
        info.size = n
        info.presentationTimeUs = ex.sampleTime.coerceAtLeast(0L)
        info.flags = if ((ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
        buf.position(0)
        buf.limit(n)
        write(useVideo, buf, info)
        ex.advance()
      }
    } finally {
      runCatching { vEx.release() }
      runCatching { aEx.release() }
    }
  }

  /** Android's built-in joiner (MP4 or WebM). */
  private fun joinWithAndroid(videoFile: File, audioFile: File, out: File, format: Int, ctl: JoinCtl = JoinCtl()): File {
    out.delete()
    val muxer = MediaMuxer(out.absolutePath, format)
    var started = false
    var vt = -1
    var at = -1
    try {
      copyInterleaved(
        videoFile, audioFile, ctl,
        vFormatOut = { vt = muxer.addTrack(it) },
        aFormatOut = { at = muxer.addTrack(it) },
        start = { muxer.start(); started = true },
        write = { isVideo, buf, info -> muxer.writeSampleData(if (isVideo) vt else at, buf, info) }
      )
    } catch (e: Exception) {
      runCatching { if (started) muxer.stop() }
      runCatching { muxer.release() }
      out.delete()
      throw e
    }
    muxer.stop()
    muxer.release()
    return out
  }

  /** Media3's MP4 joiner: takes AV1, H.265 and AAC/Opus on every Android version. */
  @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
  private fun joinWithMedia3(videoFile: File, audioFile: File, out: File, ctl: JoinCtl = JoinCtl()): File {
    out.delete()
    java.io.FileOutputStream(out).use { fos ->
      val muxer = androidx.media3.muxer.Mp4Muxer.Builder(fos).build()
      var vt: androidx.media3.muxer.Muxer.TrackToken? = null
      var at: androidx.media3.muxer.Muxer.TrackToken? = null
      try {
        copyInterleaved(
          videoFile, audioFile, ctl,
          vFormatOut = { vt = muxer.addTrack(androidx.media3.common.util.MediaFormatUtil.createFormatFromMediaFormat(it)) },
          aFormatOut = { at = muxer.addTrack(androidx.media3.common.util.MediaFormatUtil.createFormatFromMediaFormat(it)) },
          start = {},
          // Media3's joiner may keep the sample until it writes it, so it gets its own copy.
          write = { isVideo, buf, info ->
            val copy = ByteBuffer.allocate(info.size)
            copy.put(buf)
            copy.flip()
            val ci = MediaCodec.BufferInfo().apply { set(0, info.size, info.presentationTimeUs, info.flags) }
            muxer.writeSampleData(if (isVideo) vt!! else at!!, copy, ci)
          }
        )
      } finally {
        runCatching { muxer.close() }
      }
    }
    if (out.length() == 0L) { out.delete(); throw IOException("join failed") }
    return out
  }

  private fun findTrackIndex(extractor: MediaExtractor, mimePrefix: String): Int? {
    for (i in 0 until extractor.trackCount) {
      val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
      if (mime.startsWith(mimePrefix)) return i
    }
    return null
  }

  /** Any working connection (Wi-Fi or mobile data). */
  private fun isOnline(): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
  }

  /** Errors that come from the connection dropping, not from the video itself. */
  private fun isNetworkError(e: Throwable): Boolean {
    var t: Throwable? = e
    while (t != null) {
      if (t is java.net.UnknownHostException || t is java.net.SocketTimeoutException || t is java.net.ConnectException ||
        t is java.net.SocketException || t is javax.net.ssl.SSLException || t is java.io.InterruptedIOException
      ) return true
      val m = t.message.orEmpty().lowercase()
      if ("unexpected end of stream" in m || "connection" in m || "network" in m || "timeout" in m) return true
      t = t.cause
    }
    return !isOnline()
  }

  // ---- 1.3: retry by themselves when the connection comes back ----

  /** Network retries per download (only counted while online, so a long outage never gives up). */
  private val netRetries = ConcurrentHashMap<String, Int>()

  init {
    com.example.core.BingeBuddy.init(context)
    // When the connection comes back while the app is open, continue at once.
    runCatching {
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
      cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: android.net.Network) { scope.launch { delay(2000); pump() } }
      })
    }
  }

  // ---- 1.3: smart downloads stay within the daily mobile data limit ----

  private fun isSmart(e: DownloadEntity) = e.seriesKey == SmartDownloads.SERIES_KEY

  private fun isOnUnmeteredWifi(): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
  }
}
