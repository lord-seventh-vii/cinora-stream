package com.example.core

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Privacy-safe crash reports.
 *
 * When Cinora crashes or freezes, the log is saved on the phone only. Nothing is ever uploaded:
 * the next launch asks whether to send it, and sending means the user opens a GitHub issue,
 * shares it (e.g. to Telegram) or copies it themselves.
 *
 * Logs never contain account names, search terms, video titles or links: the trail of recent
 * screens only records screen names, and the error text is scrubbed before saving.
 */
object CrashReporter {

  data class CrashLog(val file: File, val time: Long, val kind: String, val summary: String) {
    fun text(): String = runCatching { file.readText() }.getOrDefault("")
  }

  private lateinit var app: Context
  private val trail = ArrayDeque<String>()
  private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

  private val _pending = MutableStateFlow<CrashLog?>(null)
  /** A crash from last time that the user hasn't seen yet. */
  val pending: StateFlow<CrashLog?> = _pending.asStateFlow()

  private val _offerSafeMode = MutableStateFlow(false)
  /** True when the app crashed twice in a row while starting. */
  val offerSafeMode: StateFlow<Boolean> = _offerSafeMode.asStateFlow()

  private val _logs = MutableStateFlow<List<CrashLog>>(emptyList())
  val logs: StateFlow<List<CrashLog>> = _logs.asStateFlow()

  private fun dir(): File = File(app.filesDir, "crashes").apply { mkdirs() }
  private fun pendingMarker(): File = File(dir(), ".pending")

  fun install(context: Context) {
    if (::app.isInitialized) return
    app = context.applicationContext
    CorePrefs.init(app)

    // Safe mode: crashes in the first seconds after opening are counted (see the handler below).
    if (CorePrefs.startupCrashes >= 2) _offerSafeMode.value = true
    CorePrefs.starting = true
    Handler(Looper.getMainLooper()).postDelayed({
      CorePrefs.starting = false
      CorePrefs.startupCrashes = 0
    }, 8_000)

    deleteOldLogs()
    refresh()
    val marker = pendingMarker()
    if (marker.exists()) {
      val name = runCatching { marker.readText().trim() }.getOrDefault("")
      marker.delete()
      if (CorePrefs.crashPrompt.value) _pending.value = _logs.value.firstOrNull { it.file.name == name }
    }

    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { t, e ->
      runCatching {
        if (CorePrefs.starting) CorePrefs.startupCrashes = CorePrefs.startupCrashes + 1
        save("Crash", "Thread: ${t.name}", android.util.Log.getStackTraceString(e))
      }
      previous?.uncaughtException(t, e)
    }
    startFreezeWatchdog()
  }

  /** Records a screen or action name (never titles, links or search words). */
  fun trail(event: String) {
    synchronized(trail) {
      trail.addLast("${stamp.format(Date())}  $event")
      while (trail.size > 15) trail.removeFirst()
    }
  }

  private fun save(kind: String, where: String, raw: String) {
    val now = System.currentTimeMillis()
    val recent = synchronized(trail) { trail.toList() }
    val body =
      buildString {
        appendLine("${AppInfo.NAME} ${AppInfo.FULL_VERSION} (build ${com.example.BuildConfig.VERSION_CODE}, ${com.example.BuildConfig.GIT_SHA})")
        appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Lite mode: ${if (CorePrefs.liteMode.value) "on" else "off"}")
        appendLine("Type: $kind · ${stamp.format(Date(now))}")
        appendLine(where)
        appendLine()
        appendLine("Last screens and actions:")
        if (recent.isEmpty()) appendLine("  (none)") else recent.forEach { appendLine("  $it") }
        appendLine()
        appendLine("Error:")
        append(scrub(raw).take(14_000))
      }
    val f = File(dir(), "${kind.lowercase().replace(' ', '_')}_$now.txt")
    f.writeText(body)
    pendingMarker().writeText(f.name)
  }

  /** Removes anything personal from error text: links, e-mail addresses and quoted text. */
  fun scrub(text: String): String =
    text
      .replace(Regex("""[a-zA-Z][a-zA-Z0-9+.-]*://\S+"""), "[link]")
      .replace(Regex("""\b(www\.)\S+"""), "[link]")
      .replace(Regex("""[\w.+-]+@[\w-]+\.[\w.]+"""), "[email]")
      .replace(Regex("\"[^\"\\n]{1,300}\""), "\"[text]\"")
      .replace(Regex("'[^'\\n]{4,300}'"), "'[text]'")

  // ---- Freezes (app not responding) ----

  private fun startFreezeWatchdog() {
    val main = Handler(Looper.getMainLooper())
    Thread({
      var reportedThisFreeze = false
      while (true) {
        val answered = java.util.concurrent.atomic.AtomicBoolean(false)
        main.post { answered.set(true) }
        Thread.sleep(5_000)
        if (!answered.get()) {
          if (!reportedThisFreeze && !android.os.Debug.isDebuggerConnected()) {
            reportedThisFreeze = true
            val stack = Looper.getMainLooper().thread.stackTrace.joinToString("\n") { "    at $it" }
            runCatching { save("Freeze", "The screen stopped responding for over 5 seconds", "Main thread was busy here:\n$stack") }
            refresh()
          }
        } else {
          reportedThisFreeze = false
        }
      }
    }, "cinora-freeze-watch").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
  }

  // ---- Log list ----

  fun refresh() {
    if (!::app.isInitialized) return
    _logs.value =
      (dir().listFiles() ?: emptyArray())
        .filter { it.isFile && it.name.endsWith(".txt") }
        .sortedByDescending { it.lastModified() }
        .map { f ->
          val kind = if (f.name.startsWith("freeze")) "Freeze" else "Crash"
          val firstErr =
            runCatching { f.readLines().dropWhile { it != "Error:" }.drop(1).firstOrNull { it.isNotBlank() } }.getOrNull()
          CrashLog(f, f.lastModified(), kind, firstErr?.trim()?.take(120) ?: kind)
        }
  }

  private fun deleteOldLogs() {
    val cutoff = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
    dir().listFiles()?.forEach { if (it.name.endsWith(".txt") && it.lastModified() < cutoff) it.delete() }
  }

  fun delete(log: CrashLog) { log.file.delete(); refresh() }
  fun deleteAll() { dir().listFiles()?.forEach { if (it.name.endsWith(".txt")) it.delete() }; refresh() }
  fun dismissPending() { _pending.value = null }
  fun dismissSafeMode() {
    _offerSafeMode.value = false
    CorePrefs.startupCrashes = 0
  }

  fun enterSafeMode() {
    CorePrefs.setLiteMode(true)
    CorePrefs.setAddonsPaused(true)
    dismissSafeMode()
  }

  fun latest(): CrashLog? = _logs.value.firstOrNull()

  // ---- Sending (always the user's choice) ----

  fun openGithubIssue(context: Context, log: CrashLog?, title: String = "Crash report") {
    // Recent screens (never titles, searches or links) help to see what led up to it.
    val recent = synchronized(trail) { trail.toList() }
    val text = log?.text().orEmpty().ifBlank {
      deviceSummary() + (if (recent.isNotEmpty()) "\n\nLast screens and actions:\n" + recent.joinToString("\n") { "  $it" } else "")
    }
    // Links have a length limit, so long logs are cut; "Copy" gives the full log.
    val body =
      "**What happened?**\n\n\n**What did you expect?**\n\n\n**Steps to make it happen again (if you know)**\n1. \n2. \n\n" +
        "**Details (filled in by Cinora)**\n```\n${text.take(5_000)}\n```"
    val url = AppInfo.ISSUES_NEW + "?title=" + Uri.encode("${AppInfo.NAME} ${AppInfo.VERSION}: $title") + "&body=" + Uri.encode(body)
    open(context, url)
  }

  fun share(context: Context, log: CrashLog) {
    runCatching {
      val i = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "${AppInfo.NAME} crash report")
        putExtra(Intent.EXTRA_TEXT, log.text())
      }
      context.startActivity(Intent.createChooser(i, "Send report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
  }

  fun copy(context: Context, log: CrashLog) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("${AppInfo.NAME} crash report", log.text()))
  }

  fun deviceSummary(): String =
    "${AppInfo.NAME} ${AppInfo.FULL_VERSION} (build ${com.example.BuildConfig.VERSION_CODE}, ${com.example.BuildConfig.GIT_SHA})\n" +
      "Phone: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

  fun open(context: Context, url: String) {
    runCatching {
      context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
  }
}
