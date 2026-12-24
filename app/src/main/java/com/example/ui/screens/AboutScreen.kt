package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.AppInfo
import com.example.core.CorePrefs
import com.example.core.CrashReporter
import com.example.core.UpdateChecker
import com.example.ui.theme.PlexoSurfaceCard
import java.text.DateFormat
import java.util.Date

private data class Credit(val name: String, val licence: String, val url: String)

private val CREDITS =
  listOf(
    Credit("AndroidX, Jetpack Compose and Media3 (ExoPlayer)", "Apache 2.0", "https://developer.android.com/jetpack"),
    Credit("NewPipe Extractor", "GPL-3.0", "https://github.com/TeamNewPipe/NewPipeExtractor"),
    Credit("OkHttp", "Apache 2.0", "https://square.github.io/okhttp/"),
    Credit("Coil", "Apache 2.0", "https://coil-kt.github.io/coil/"),
    Credit("QuickJS for Android (Cash App)", "Apache 2.0", "https://github.com/cashapp/quickjs-java"),
    Credit("Kotlin and kotlinx libraries", "Apache 2.0", "https://kotlinlang.org"),
    Credit("SponsorBlock and DeArrow data", "CC BY-NC-SA 4.0", "https://sponsor.ajay.app"),
    Credit("Return YouTube Dislike", "Data from returnyoutubedislike.com", "https://returnyoutubedislike.com"),
    Credit("LRCLIB lyrics", "Free, open lyrics database", "https://lrclib.net"),
    Credit("Outfit and Plus Jakarta Sans fonts", "SIL Open Font Licence", "https://fonts.google.com")
  )

/** Settings → About: version, updates, what's new, contact, crash logs, privacy and credits. */
@Composable
fun AboutScreen(onBack: () -> Unit, startPage: String = "main") {
  val context = LocalContext.current
  var page by remember(startPage) { mutableStateOf(startPage) }
  // Opened straight on a page (e.g. What's new from Settings): Back closes it.
  BackHandler { if (page != "main" && startPage == "main") page = "main" else onBack() }

  Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
      Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { if (page != "main" && startPage == "main") page = "main" else onBack() }) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }
        Text(
          when (page) {
            "crashes" -> "Crash logs"
            "privacy" -> "Privacy"
            "credits" -> "Open-source credits"
            "news" -> "What's new"
            else -> "About"
          },
          style = MaterialTheme.typography.titleLarge
        )
      }
      when (page) {
        "crashes" -> CrashLogsPage()
        "privacy" -> PrivacyPage()
        "credits" -> CreditsPage()
        "news" -> WhatsNewPage()
        else -> AboutMain(onOpen = { page = it })
      }
    }
  }
}

@Composable
private fun AboutMain(onOpen: (String) -> Unit) {
  val context = LocalContext.current
  val update by UpdateChecker.state.collectAsState()
  val autoCheck by CorePrefs.autoUpdateCheck.collectAsState()
  val blue = Color(0xFF2F9BFF)
  val green = Color(0xFF34C759)
  val orange = Color(0xFFFF9500)
  val purple = Color(0xFF8E5CF7)
  val grey = Color(0xFF8E8E93)
  val tg = Color(0xFF2AABEE)
  var askAttach by remember { mutableStateOf(false) }
  if (askAttach) {
    AlertDialog(
      onDismissRequest = { askAttach = false },
      title = { Text("Add the latest crash log?") },
      text = { Text("It helps find the problem. It never includes your account, searches, video titles or links.") },
      confirmButton = {
        TextButton(onClick = { askAttach = false; CrashReporter.openGithubIssue(context, CrashReporter.latest(), "Bug report") }) { Text("Add log") }
      },
      dismissButton = {
        TextButton(onClick = { askAttach = false; CrashReporter.openGithubIssue(context, null, "Bug report") }) { Text("Without log") }
      }
    )
  }

  LazyColumn(
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp),
    verticalArrangement = Arrangement.spacedBy(18.dp),
    modifier = Modifier.fillMaxSize().navigationBarsPadding()
  ) {
    item {
      Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.plexo_logo), contentDescription = null, modifier = Modifier.size(84.dp))
        Spacer(Modifier.height(10.dp))
        Text(AppInfo.NAME, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        // Tapping the version 7 times shows or hides the stats panel over the player.
        var taps by remember { mutableStateOf(0) }
        Text(
          "Version ${AppInfo.FULL_VERSION}",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
            taps++
            if (taps >= 7) {
              taps = 0
              val on = !CorePrefs.statsPanel.value
              CorePrefs.setStatsPanel(on)
              android.widget.Toast.makeText(context, if (on) "Stats panel on" else "Stats panel off", android.widget.Toast.LENGTH_SHORT).show()
            }
          }.padding(horizontal = 8.dp, vertical = 2.dp)
        )
        Spacer(Modifier.height(8.dp))
        Text(
          "Take the tour again",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.clip(RoundedCornerShape(50)).clickable { com.example.ui.TourPrefs.replay() }
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)).padding(horizontal = 16.dp, vertical = 8.dp)
        )
        // 1.2 tutorials: the "What's new" tour and the one-time tips, again.
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            "What's new in 1.3",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clip(RoundedCornerShape(50)).clickable { com.example.ui.WhatsNew.replay() }
              .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)).padding(horizontal = 16.dp, vertical = 8.dp)
          )
          Text(
            "Show tips again",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
              com.example.ui.Tips.reset()
              android.widget.Toast.makeText(context, "Tips will show again as you use the app", android.widget.Toast.LENGTH_SHORT).show()
            }.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)).padding(horizontal = 16.dp, vertical = 8.dp)
          )
        }
      }
    }
    item {
      AboutSection("Updates") {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
          val statusText =
            when (val s = update) {
              UpdateChecker.State.Idle -> "Tap to see if there's a newer version."
              UpdateChecker.State.Checking -> "Checking…"
              UpdateChecker.State.UpToDate -> "You have the latest version."
              is UpdateChecker.State.Available -> "${AppInfo.NAME} ${s.update.version} ${s.update.codename} is available."
              is UpdateChecker.State.Downloading -> "Downloading ${AppInfo.NAME} ${s.update.version}… ${(s.progress * 100).toInt()}%"
              is UpdateChecker.State.ReadyToInstall -> "Downloaded. Tap Install."
              is UpdateChecker.State.Failed -> s.message
            }
          Text(statusText, style = MaterialTheme.typography.bodyMedium)
          val s = update
          if (s is UpdateChecker.State.Downloading) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
          }
          Spacer(Modifier.height(10.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (s) {
              is UpdateChecker.State.Available ->
                Button(onClick = { UpdateChecker.download(context, s.update) }) { Text("Download and install") }
              is UpdateChecker.State.ReadyToInstall ->
                Button(onClick = { UpdateChecker.install(context, s.file) }) { Text("Install") }
              is UpdateChecker.State.Downloading, UpdateChecker.State.Checking -> {}
              else -> Button(onClick = { UpdateChecker.check(manual = true) }) { Text("Check for updates") }
            }
          }
        }
        Divide()
        Toggle(Icons.Rounded.Update, blue, "Check automatically", "Looks for a new version when the app opens, and once a day with a notification", autoCheck) {
          CorePrefs.setAutoUpdateCheck(it)
        }
        Divide()
        Line(Icons.Rounded.NewReleases, blue, "What's new", "Notes for this version and earlier ones", onClick = { onOpen("news") })
      }
    }
    item {
      AboutSection("Contact and feedback") {
        Line(Icons.Rounded.BugReport, orange, "Report a problem", "Opens a ready-filled report on GitHub. Nothing is sent until you submit it there", onClick = {
          if (CrashReporter.latest() != null) askAttach = true
          else CrashReporter.openGithubIssue(context, null, "Bug report")
        })
        Divide()
        Line(Icons.Rounded.Lightbulb, orange, "Suggest a feature", "Share an idea on GitHub", onClick = {
          CrashReporter.open(
            context,
            AppInfo.ISSUES_NEW + "?title=" + android.net.Uri.encode("Idea: ") +
              "&body=" + android.net.Uri.encode("**What would you like ${AppInfo.NAME} to do?**\n\n")
          )
        })
        Divide()
        Line(Icons.Rounded.Code, grey, "Developer on GitHub", AppInfo.RELEASE_PAGE.removePrefix("https://"), onClick = {
          CrashReporter.open(context, AppInfo.RELEASE_PAGE)
        })
        if (AppInfo.TELEGRAM_USERNAME.isNotBlank()) {
          Divide()
          Line(Icons.Rounded.Send, tg, "Developer on Telegram", "t.me/" + AppInfo.TELEGRAM_USERNAME + " (@" + AppInfo.TELEGRAM_USERNAME + ")", onClick = {
            CrashReporter.open(context, "https://t.me/" + AppInfo.TELEGRAM_USERNAME)
          })
        }
      }
    }
    item {
      AboutSection("App") {
        Line(Icons.Rounded.Public, green, "Release page", "Downloads, version history and help", onClick = {
          CrashReporter.open(context, AppInfo.RELEASES_PAGE)
        })
        Divide()
        Line(Icons.Rounded.Share, green, "Share ${AppInfo.NAME}", "Send the download link to friends", onClick = {
          runCatching {
            val i = Intent(Intent.ACTION_SEND).apply {
              type = "text/plain"
              putExtra(Intent.EXTRA_TEXT, "${AppInfo.NAME}: a fast, private video app. Get it here: ${AppInfo.RELEASE_PAGE}")
            }
            context.startActivity(Intent.createChooser(i, "Share ${AppInfo.NAME}"))
          }
        })
        Divide()
        Line(Icons.Rounded.WarningAmber, purple, "Crash logs", "Saved on this phone only", onClick = { onOpen("crashes") })
        Divide()
        Line(Icons.Rounded.Shield, purple, "Privacy", "What stays on your phone and what's never collected", onClick = { onOpen("privacy") })
        Divide()
        Line(Icons.Rounded.Code, grey, "Open-source credits", "Libraries ${AppInfo.NAME} is built with", onClick = { onOpen("credits") })
      }
    }
  }
}

@Composable
private fun WhatsNewPage() {
  LazyColumn(
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
    modifier = Modifier.fillMaxSize().navigationBarsPadding()
  ) {
    items(AppInfo.CHANGELOG) { r ->
      PlexoSurfaceCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("${r.version} ${r.codename}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          if (r.version == AppInfo.VERSION) Text("Your version", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
          r.notes.forEach { Text("•  $it", style = MaterialTheme.typography.bodyMedium) }
        }
      }
    }
  }
}

@Composable
private fun PrivacyPage() {
  val blocks =
    listOf(
      "No tracking. No telemetry. Private by design." to
        "${AppInfo.NAME} has no analytics, no ads, no Firebase and no Google Play Services. It doesn't ask for your location, contacts or camera; the microphone is asked for only if you use the walkie-talkie in a Together room.",
      "Kept on your phone" to
        "Your settings, watch position, search history and crash logs are stored only on this phone. Uninstalling the app deletes them.",
      "YouTube" to
        "Videos, search and channels load straight from YouTube, so YouTube sees what you watch, like in any browser. If you sign in, YouTube knows it's you.",
      "Backup YouTube servers (off unless you switch them on)" to
        "Piped and Invidious are volunteer-run servers that can help when YouTube is slow or blocked. If you switch them on in Settings → Privacy, those servers can see which videos you open.",
      "SponsorBlock (when skipping sponsors is on)" to
        "SponsorBlock only receives a short scrambled piece of the video's ID, shared with many other videos, so it can't tell which video you're watching.",
      "Return YouTube Dislike (when on)" to
        "To show dislike counts, returnyoutubedislikeapi.com receives the ID of the video you open. Switch it off in Settings → YouTube extras.",
      "DeArrow (off unless you switch it on)" to
        "Better titles are looked up privately, with only a short scrambled piece of the video's ID. Replacement thumbnails come from DeArrow's image server, which sees the video's ID.",
      "Lyrics (only when you open them)" to
        "LRCLIB receives the song and artist name to find the lyrics.",
      "Casting" to
        "Finding TVs stays on your home Wi-Fi. The TV you pick receives the video's link and plays it straight from YouTube.",
      "Proxy (off unless you set one)" to
        "If you set a proxy, everything ${AppInfo.NAME} loads goes through it, so it can see what you watch. Only use one you trust.",
      "Recommendations" to
        "What ${AppInfo.NAME} learns about what you like is kept on this phone. You can export it, import it or start fresh in Settings.",
      "Update checks" to
        "${AppInfo.NAME} asks GitHub whether a new version is out. Nothing about you or your phone is sent.",
      "Crash reports" to
        "If the app crashes, the log is saved on your phone. It's only sent if you choose to, and it never contains your account, searches, video titles or links.",
      "Nothing else" to "No other data is collected or sent anywhere."
    )
  LazyColumn(
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    modifier = Modifier.fillMaxSize().navigationBarsPadding()
  ) {
    items(blocks) { (title, body) ->
      PlexoSurfaceCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }
  }
}

@Composable
private fun CreditsPage() {
  val context = LocalContext.current
  LazyColumn(
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
    modifier = Modifier.fillMaxSize().navigationBarsPadding()
  ) {
    item {
      Text(
        "${AppInfo.NAME} is built with these open-source projects. Thank you to everyone who makes them.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
    items(CREDITS) { c ->
      PlexoSurfaceCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth(), onClick = { CrashReporter.open(context, c.url) }) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
          Text(c.name, style = MaterialTheme.typography.titleSmall)
          Text(c.licence, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }
  }
}

@Composable
private fun CrashLogsPage() {
  val context = LocalContext.current
  val logs by CrashReporter.logs.collectAsState()
  val prompt by CorePrefs.crashPrompt.collectAsState()
  var viewing by remember { mutableStateOf<CrashReporter.CrashLog?>(null) }
  LaunchedEffect(Unit) { CrashReporter.refresh() }
  val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }

  LazyColumn(
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    modifier = Modifier.fillMaxSize().navigationBarsPadding()
  ) {
    item {
      AboutSection("Settings") {
        Toggle(Icons.Rounded.WarningAmber, Color(0xFF8E5CF7), "Ask after a crash", "Offer to send a report the next time the app opens", prompt) {
          CorePrefs.setCrashPrompt(it)
        }
      }
    }
    item {
      Text(
        "Logs are kept on this phone for 30 days. They never include your account, searches, video titles or links.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
    if (logs.isEmpty()) {
      item { Text("No crashes recorded.", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 12.dp)) }
    } else {
      items(logs, key = { it.file.name }) { log ->
        PlexoSurfaceCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth(), onClick = { viewing = log }) {
          Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("${log.kind} · ${fmt.format(Date(log.time))}", style = MaterialTheme.typography.titleSmall)
            Text(log.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
          }
        }
      }
      item {
        TextButton(onClick = { CrashReporter.deleteAll() }) { Text("Delete all logs") }
      }
    }
  }
  viewing?.let { log ->
    CrashLogDialog(
      log = log,
      onDelete = { CrashReporter.delete(log); viewing = null },
      onDismiss = { viewing = null }
    )
  }
}

/** Shows one log with Send (GitHub / share / copy) and Delete. */
@Composable
fun CrashLogDialog(log: CrashReporter.CrashLog, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
  val context = LocalContext.current
  var sending by remember { mutableStateOf(false) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("${log.kind} report") },
    text = {
      Box(
        Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(12.dp))
          .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
      ) {
        LazyColumn(Modifier.padding(10.dp)) {
          item {
            SelectionContainer {
              Text(log.text(), fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)
            }
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = { sending = true }) { Text("Send report") } },
    dismissButton = {
      Row {
        if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete") }
        TextButton(onClick = onDismiss) { Text("Close") }
      }
    }
  )
  if (sending) SendReportDialog(log = log, onDone = { sending = false })
}

/** The three ways to send a report. Nothing is sent unless the user picks one. */
@Composable
fun SendReportDialog(log: CrashReporter.CrashLog, onDone: () -> Unit) {
  val context = LocalContext.current
  AlertDialog(
    onDismissRequest = onDone,
    title = { Text("Send report") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SendOption("GitHub issue", "Opens a ready-filled report on the ${AppInfo.NAME} page") {
          CrashReporter.openGithubIssue(context, log, "${log.kind}: ${log.summary.take(60)}"); onDone()
        }
        SendOption("Share", "Send it to the developer on Telegram or any app") { CrashReporter.share(context, log); onDone() }
        SendOption("Copy", "Copy the full log to paste anywhere") {
          CrashReporter.copy(context, log)
          android.widget.Toast.makeText(context, "Report copied", android.widget.Toast.LENGTH_SHORT).show()
          onDone()
        }
      }
    },
    confirmButton = {},
    dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } }
  )
}

@Composable
private fun SendOption(title: String, subtitle: String, onClick: () -> Unit) {
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp)) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

/** Next launch after a crash: "Cinora closed unexpectedly". */
@Composable
fun CrashPromptDialog(log: CrashReporter.CrashLog, onDismiss: () -> Unit) {
  var view by remember { mutableStateOf(false) }
  var send by remember { mutableStateOf(false) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (log.kind == "Freeze") "${AppInfo.NAME} stopped responding" else "${AppInfo.NAME} closed unexpectedly") },
    text = {
      Text(
        "A report was saved on your phone. Sending it helps get this fixed. It doesn't include your account, searches, video titles or links."
      )
    },
    confirmButton = { TextButton(onClick = { send = true }) { Text("Send report") } },
    dismissButton = {
      Row {
        TextButton(onClick = { view = true }) { Text("View") }
        TextButton(onClick = onDismiss) { Text("Dismiss") }
      }
    }
  )
  if (view) CrashLogDialog(log = log, onDelete = null, onDismiss = { view = false })
  if (send) SendReportDialog(log = log, onDone = { send = false; onDismiss() })
}

/** Offered after two crashes in a row while starting. */
@Composable
fun SafeModeDialog(onSafeMode: () -> Unit, onDismiss: () -> Unit) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Open in safe mode?") },
    text = {
      Text(
        "${AppInfo.NAME} closed twice while starting. Safe mode turns on Lite mode and switches add-ons off so the app can open. " +
          "You can turn both back on in Settings."
      )
    },
    confirmButton = { TextButton(onClick = onSafeMode) { Text("Use safe mode") } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Not now") } }
  )
}

/** Shown once when an automatic check finds a new version: "Cinora Bloom is here". */
@Composable
fun UpdateAvailableDialog(update: UpdateChecker.Update, onDismiss: () -> Unit) {
  val context = LocalContext.current
  val title = if (update.codename.isNotBlank()) "${AppInfo.NAME} ${update.codename} is here" else "${AppInfo.NAME} ${update.version} is here"
  AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Icon(Icons.Rounded.SystemUpdate, contentDescription = null) },
    title = { Text(title) },
    text = {
      Column {
        Text("Version ${update.version}" + if (update.sizeBytes > 0) " · ${update.sizeBytes / (1024 * 1024)} MB" else "", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.height(220.dp)) {
          LazyColumn { item { Text(update.notes.ifBlank { "Bug fixes and improvements." }, style = MaterialTheme.typography.bodyMedium) } }
        }
      }
    },
    confirmButton = { TextButton(onClick = { UpdateChecker.download(context, update); onDismiss() }) { Text("Update") } },
    dismissButton = {
      Row {
        TextButton(onClick = { UpdateChecker.skip(update); onDismiss() }) { Text("Skip") }
        TextButton(onClick = onDismiss) { Text("Later") }
      }
    }
  )
}

// ---- small building blocks, same look as Settings ----

@Composable
private fun AboutSection(title: String, content: @Composable () -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      title.uppercase(),
      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(start = 14.dp)
    )
    PlexoSurfaceCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
      Column(modifier = Modifier.fillMaxWidth()) { content() }
    }
  }
}

@Composable
private fun Line(icon: ImageVector, tint: Color, title: String, subtitle: String?, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {
  Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}) {
  Row(
    modifier = Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
      .padding(horizontal = 14.dp, vertical = 11.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(tint), contentAlignment = Alignment.Center) {
      Icon(icon, null, tint = Color.White, modifier = Modifier.size(21.dp))
    }
    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
      Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
      if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
    trailing()
  }
}

@Composable
private fun Toggle(icon: ImageVector, tint: Color, title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
  Line(icon, tint, title, subtitle, onClick = { onChange(!checked) }) { Switch(checked = checked, onCheckedChange = onChange) }
}

@Composable
private fun Divide() {
  Box(Modifier.fillMaxWidth().padding(start = 62.dp).height(1.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)))
}
