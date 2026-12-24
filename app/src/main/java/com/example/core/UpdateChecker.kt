package com.example.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Checks the public release repo for a newer version, downloads the APK and opens the installer.
 * It only talks to GitHub, and sends nothing about the phone or the user.
 */
object UpdateChecker {

  data class Update(
    val version: String,
    val codename: String,
    val notes: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val pageUrl: String
  )

  sealed interface State {
    data object Idle : State
    data object Checking : State
    data object UpToDate : State
    data class Available(val update: Update) : State
    data class Downloading(val update: Update, val progress: Float) : State
    data class ReadyToInstall(val update: Update, val file: File) : State
    data class Failed(val message: String) : State
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val http =
    OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()

  private val _state = MutableStateFlow<State>(State.Idle)
  val state: StateFlow<State> = _state.asStateFlow()

  /** Set when an automatic check finds an update, so the "is here" card is shown once. */
  private val _announce = MutableStateFlow<Update?>(null)
  val announce: StateFlow<Update?> = _announce.asStateFlow()

  /** Called on launch: checks at most once every 6 hours, if automatic checks are on. */
  fun autoCheck() {
    if (!CorePrefs.autoUpdateCheck.value) return
    if (System.currentTimeMillis() - CorePrefs.lastUpdateCheck < 6L * 60 * 60 * 1000) return
    check(manual = false)
  }

  fun check(manual: Boolean = true) {
    if (_state.value is State.Checking || _state.value is State.Downloading) return
    _state.value = State.Checking
    scope.launch {
      val result = runCatching { fetchLatest() }
      CorePrefs.lastUpdateCheck = System.currentTimeMillis()
      val update = result.getOrNull()
      _state.value =
        when {
          result.isFailure -> if (manual) State.Failed("Couldn't reach GitHub. Check your connection and try again.") else State.Idle
          update == null -> if (manual) State.UpToDate else State.Idle
          else -> State.Available(update)
        }
      if (update != null && !manual && CorePrefs.skippedVersion != update.version) _announce.value = update
    }
  }

  fun fetchLatest(): Update? {
    val req =
      Request.Builder()
        .url("https://api.github.com/repos/${AppInfo.RELEASE_REPO}/releases/latest")
        .header("Accept", "application/vnd.github+json")
        .build()
    http.newCall(req).execute().use { resp ->
      if (resp.code == 404) return null // no releases yet
      if (!resp.isSuccessful) error("HTTP ${resp.code}")
      val o = JSONObject(resp.body?.string().orEmpty())
      val tag = o.optString("tag_name").removePrefix("v").removePrefix("V").trim()
      if (tag.isBlank() || compareVersions(tag, AppInfo.VERSION) <= 0) return null
      val assets = o.optJSONArray("assets")
      var apk: JSONObject? = null
      if (assets != null) {
        for (i in 0 until assets.length()) {
          val a = assets.optJSONObject(i) ?: continue
          if (a.optString("name").endsWith(".apk", ignoreCase = true)) { apk = a; break }
        }
      }
      apk ?: return null
      // Release titles look like "Cinora 1.1 Bloom": the last word is the codename.
      val title = o.optString("name").trim()
      val codename = title.split(" ").lastOrNull()?.takeIf { it.isNotBlank() && !it.first().isDigit() && it != AppInfo.NAME }.orEmpty()
      return Update(
        version = tag,
        codename = codename,
        notes = o.optString("body").trim(),
        apkUrl = apk.optString("browser_download_url"),
        sizeBytes = apk.optLong("size"),
        pageUrl = o.optString("html_url").ifBlank { AppInfo.RELEASES_PAGE }
      )
    }
  }

  /** 1.10 is newer than 1.9. Returns >0 if a is newer than b. */
  fun compareVersions(a: String, b: String): Int {
    val pa = a.split('.', '-').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    val pb = b.split('.', '-').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(pa.size, pb.size)) {
      val d = pa.getOrElse(i) { 0 } - pb.getOrElse(i) { 0 }
      if (d != 0) return d
    }
    return 0
  }

  fun dismissAnnouncement() { _announce.value = null }

  fun skip(update: Update) {
    CorePrefs.skippedVersion = update.version
    _announce.value = null
  }

  fun download(context: Context, update: Update) {
    if (_state.value is State.Downloading) return
    _announce.value = null
    val app = context.applicationContext
    _state.value = State.Downloading(update, 0f)
    scope.launch {
      runCatching {
        val dir = File(app.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "${AppInfo.NAME}-${update.version}.apk")
        http.newCall(Request.Builder().url(update.apkUrl).build()).execute().use { resp ->
          if (!resp.isSuccessful) error("HTTP ${resp.code}")
          val body = resp.body ?: error("Empty download")
          val total = body.contentLength().takeIf { it > 0 } ?: update.sizeBytes
          body.byteStream().use { input ->
            out.outputStream().use { output ->
              val buf = ByteArray(64 * 1024)
              var done = 0L
              var lastShown = 0f
              while (true) {
                val n = input.read(buf)
                if (n < 0) break
                output.write(buf, 0, n)
                done += n
                if (total > 0) {
                  val p = (done.toFloat() / total).coerceIn(0f, 1f)
                  if (p - lastShown >= 0.01f) { lastShown = p; _state.value = State.Downloading(update, p) }
                }
              }
            }
          }
        }
        out
      }.onSuccess { file ->
        _state.value = State.ReadyToInstall(update, file)
        install(app, file)
      }.onFailure {
        _state.value = State.Failed("Download failed. Try again, or get it from the release page.")
      }
    }
  }

  /** Opens Android's installer. First time, Android asks to allow installs from Cinora. */
  fun install(context: Context, file: File) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
      runCatching {
        context.startActivity(
          Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
      }
      return
    }
    runCatching {
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
      context.startActivity(
        Intent(Intent.ACTION_VIEW)
          .setDataAndType(uri, "application/vnd.android.package-archive")
          .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
      )
    }
  }

  fun reset() { if (_state.value !is State.Downloading) _state.value = State.Idle }
}
