package com.example.ui.screens

import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.GridView
import kotlinx.coroutines.launch

import androidx.compose.animation.togetherWith
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.NetworkCell
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Slider
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.HdrOn
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.FolderOpen

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PictureInPicture
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwipeRight
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Window
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.PlexoSurfaceCard

/** All settings in one tidy list: one card per topic, one line per setting. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
  isDark: Boolean,
  autoPlayNext: Boolean,
  pipOnLeave: Boolean,
  floatingMini: Boolean,
  stackedCards: Boolean,
  togetherEnabled: Boolean,
  ambienceChoice: String = "None",
  onOpenAmbience: () -> Unit = {},
  togetherRoom: com.example.together.TogetherRoom? = null,
  onOpenTogether: () -> Unit = {},
  anime4k: Boolean = true,
  onSetAnime4k: (Boolean) -> Unit = {},
  telegramStatus: String = "",
  onOpenTelegram: () -> Unit = {},
  onLeaveTogether: () -> Unit = {},
  musicEngine: Boolean,
  onSetMusicEngine: (Boolean) -> Unit,
  onSetTogetherEnabled: (Boolean) -> Unit,
  onSetStackedCards: (Boolean) -> Unit,
  shortsEnabled: Boolean,
  shortsPreload: Int,
  shortsBackground: Boolean,
  onSetShortsBackground: (Boolean) -> Unit,
  onSetShortsPreload: (Int) -> Unit,
  shortsSwipeDownloads: Boolean,
  onSetShortsEnabled: (Boolean) -> Unit,
  onSetShortsSwipeDownloads: (Boolean) -> Unit,
  onSetFloatingMini: (Boolean) -> Unit,
  sponsorBlock: Boolean,
  wifiOnlyDownloads: Boolean,
  googleSignedIn: Boolean,
  onToggleDark: () -> Unit,
  onSetThemeStyle: (String) -> Unit = {},
  onSetAutoPlay: (Boolean) -> Unit,
  onSetPipOnLeave: (Boolean) -> Unit,
  onSetSponsorBlock: (Boolean) -> Unit,
  onSetWifiOnly: (Boolean) -> Unit,
  onGoogleSignIn: () -> Unit,
  onSyncYouTubePlaylists: () -> Unit = {},
  onGoogleSignOut: () -> Unit,
  onClearSearchHistory: () -> Unit,
  onClearWatchHistory: () -> Unit,
  onExportBackup: () -> Unit,
  onImportBackup: () -> Unit,
  onImportSubscriptions: () -> Unit = {},
  onOpenStudy: () -> Unit = {},
  bottomContentPadding: Dp,
  downloadSettings: com.example.data.DownloadSettings = com.example.data.DownloadSettings(),
  onSetDownloadSettings: (com.example.data.DownloadSettings) -> Unit = {},
  siteCheck: Boolean = true,
  onSetSiteCheck: (Boolean) -> Unit = {},
  liteMode: Boolean = false,
  onSetLiteMode: (Boolean) -> Unit = {},
  backupServers: Boolean = false,
  onSetBackupServers: (Boolean) -> Unit = {},
  addonsPaused: Boolean = false,
  onSetAddonsPaused: (Boolean) -> Unit = {},
  onOpenAbout: () -> Unit = {},
  instantStart: Boolean = true,
  onSetInstantStart: (Boolean) -> Unit = {},
  ambientFill: Boolean = true,
  onSetAmbientFill: (Boolean) -> Unit = {},
  ambientStrength: Int = 1,
  onSetAmbientStrength: (Int) -> Unit = {},
  smartRanking: Boolean = true,
  onToggleSmartRanking: () -> Unit = {},
  onPlayFile: () -> Unit = {},
  onExportTaste: () -> Unit = {},
  onImportTaste: () -> Unit = {},
  /** Opens Settings → About on a page: "main", "news" or "privacy". */
  onOpenAboutPage: (String) -> Unit = { onOpenAbout() },
  modifier: Modifier = Modifier
) {
  val F = com.example.core.Features
  val X = com.example.core.ExtrasPrefs
  val red = Color(0xFFFF3B30)
  val blue = Color(0xFF2F9BFF)
  val purple = Color(0xFF8E5CF7)
  val green = Color(0xFF34C759)
  val orange = Color(0xFFFF9500)
  val grey = Color(0xFF8E8E93)
  val teal = Color(0xFF30B0C7)
  val indigo = Color(0xFF5856D6)
  val pink = Color(0xFFFF4D8D)
  val yellow = Color(0xFFFFB020)

  var page by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("home") }
  var highlight by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
  var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
  androidx.activity.compose.BackHandler(enabled = page != "home") { page = "home"; highlight = null }

  val subtitlesOn by X.rowSubtitles.collectAsState()
  val ryd by X.returnDislikes.collectAsState()
  val deArrow by X.deArrow.collectAsState()
  val lyrics by X.lyrics.collectAsState()
  val eq by X.equalizer.collectAsState()
  val eqPreset by com.example.core.EqualizerPrefs.preset.collectAsState()
  val breaks by X.breakReminder.collectAsState()
  val breakMins by X.breakMinutes.collectAsState()
  val bedtime by X.bedtimeReminder.collectAsState()
  val bedHour by X.bedtimeHour.collectAsState()
  val buttons by X.playerButtons.collectAsState()
  val quiet by X.quietMode.collectAsState()
  val quietAsk by X.quietAsk.collectAsState()
  val quietLow by X.quietVeryLow.collectAsState()
  val crashPrompt by com.example.core.CorePrefs.crashPrompt.collectAsState()
  val autoUpdate by com.example.core.CorePrefs.autoUpdateCheck.collectAsState()
  val context = androidx.compose.ui.platform.LocalContext.current
  val colourTheme by com.example.ui.theme.ColorThemes.current.collectAsState()
  val privacyChip = listOfNotNull(
    "INCOGNITO".takeIf { com.example.core.Bloom.incognito.collectAsState().value },
    "LOCKED".takeIf { com.example.core.Bloom.appLock.collectAsState().value },
    "KIDS".takeIf { com.example.core.Bloom.kidsLock.collectAsState().value }
  ).joinToString(" · ").ifEmpty { null }
  val homeLayoutNow = when (com.example.core.Bloom.homeLayout.collectAsState().value) { "compact" -> "List"; "grid" -> "Grid"; else -> "Big cards" }
  val recoEnabled by com.example.reco.Reco.enabled.collectAsState()
  val recoPaused by com.example.reco.Reco.paused.collectAsState()
  val proxy by com.example.core.NetSettings.proxy.collectAsState()
  val region by com.example.core.NetSettings.region.collectAsState()
  var showEq by remember { mutableStateOf(false) }
  var showProxy by remember { mutableStateOf(false) }

  if (showEq) EqualizerSheet(onDismiss = { showEq = false })
  if (showProxy) ProxyDialog(proxy, onDismiss = { showProxy = false })

  val powersOn = listOf(quiet, breaks, bedtime).count { it }
  val regionLabel = com.example.core.NetSettings.regions.firstOrNull { it.second == region }?.first ?: "${region.language}-${region.country}"

  fun open(p: String, key: String? = null) {
    page = p
    highlight = key
    query = ""
  }

  // Kids lock: Settings open only with the parent's PIN.
  val kidsLockOn by com.example.core.Bloom.kidsLock.collectAsState()
  var kidsUnlocked by remember { mutableStateOf(false) }
  if (kidsLockOn && !kidsUnlocked) {
    var ask by remember { mutableStateOf(false) }
    Column(modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
      Text("🧒", style = MaterialTheme.typography.displayMedium)
      Text("Kids lock is on", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
      Text("A parent's PIN opens Settings.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 18.dp))
      androidx.compose.material3.Button(onClick = { ask = true }) { Text("I'm a parent") }
    }
    if (ask) com.example.ui.privacy.PinGateDialog("kids", "Parent PIN", onDismiss = { ask = false }, onOk = { ask = false; kidsUnlocked = true })
    return
  }
  // The main list keeps its scroll position while a settings page is open, so Back returns to the same spot.
  val homeListState = androidx.compose.foundation.lazy.rememberLazyListState()
  androidx.compose.runtime.CompositionLocalProvider(LocalSettingsHighlight provides highlight, LocalRowSubtitles provides subtitlesOn) {
    androidx.compose.animation.AnimatedContent(
      targetState = page,
      transitionSpec = {
        if (targetState != "home") {
          (androidx.compose.animation.slideInHorizontally { it / 3 } + androidx.compose.animation.fadeIn()) togetherWith androidx.compose.animation.fadeOut()
        } else {
          androidx.compose.animation.fadeIn() togetherWith (androidx.compose.animation.slideOutHorizontally { it / 3 } + androidx.compose.animation.fadeOut())
        }
      },
      label = "settingsPage",
      modifier = modifier.fillMaxSize()
    ) { current ->
      if (current == "home") {
        // ---- Main list: search on top, short section labels, big rounded rows ----
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          state = homeListState,
          contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomContentPadding),
          verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
          item(key = "search") { SettingsSearchBar(query) { query = it } }
          if (query.isNotBlank()) {
            val hits = searchSettings(query).distinctBy { it.page + "/" + it.key }
            if (hits.isEmpty()) {
              item(key = "nohits") {
                Text("No setting matches \"${query.trim()}\"", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
              }
            }
            items(hits.size, key = { "hit_" + hits[it].page + "/" + hits[it].key }) { i ->
              val h = hits[i]
              HubRow(Icons.Rounded.Search, grey, h.title, h.where, null) { open(h.page, h.key) }
            }
          } else {
            // Shortcuts to the most used pages, then five groups.
            item(key = "s_shortcuts") {
              Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                  com.example.ui.kit.ShortcutTile(Icons.Rounded.Palette, "Theme", null, purple, { open("theme") }, Modifier.weight(1f))
                  com.example.ui.kit.ShortcutTile(Icons.Rounded.PlayCircle, "Player", null, blue, { open("player") }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                  if (F.DOWNLOADS) com.example.ui.kit.ShortcutTile(Icons.Rounded.Download, "Downloads", null, green, { open("downloads") }, Modifier.weight(1f))
                  com.example.ui.kit.ShortcutTile(Icons.Rounded.Science, "Lab", null, yellow, { open("superpowers") }, Modifier.weight(1f))
                }
              }
            }
            item(key = "s_you") {
              HubGroup("You", listOf<HubItem?>(
                { HubRow(Icons.Rounded.AccountCircle, red, "YouTube account", if (googleSignedIn) "Signed in: your feed, subscriptions and playlists" else "Not signed in. Everything works without it", if (googleSignedIn) "SIGNED IN" else "SIGN IN") { open("account") } },
                { HubRow(Icons.Rounded.AutoAwesome, purple, "Recommendations", "Topics, your taste, profiles, reset and pause", if (!recoEnabled) "OFF" else if (recoPaused) "PAUSED" else com.example.reco.Reco.profile.value.emoji + " " + com.example.reco.Reco.profile.value.name.uppercase()) { open("recommendations") } },
                { HubRow(Icons.Rounded.Language, orange, "Language and region", "Country and language of YouTube's feed and search", regionLabel.substringBefore(" (").uppercase()) { open("language") } }
              ))
            }
            item(key = "s_look") {
              HubGroup("Look and feel", listOf<HubItem?>(
                { HubRow(Icons.Rounded.Palette, purple, "Theme and colours", "Light or dark, colour themes and Lite mode", if (liteMode) "LITE" else com.example.ui.theme.ColorThemes.palette(colourTheme).name.uppercase()) { open("theme") } },
                { HubRow(Icons.Rounded.AutoAwesome, purple, "Looks", "Sliders, seek bar and ambience, with Random", null) { open("looks") } },
                { HubRow(Icons.Rounded.Layers, purple, "Bottom bar and display", "Bar styles, mini player, menus and cards", null) { open("appearance") } },
                { HubRow(Icons.Rounded.GridView, blue, "Home layout and library", "Big cards, list or grid; Continue watching; Watch later clean-up", homeLayoutNow.uppercase()) { open("homelib") } }
              ))
            }
            item(key = "s_watch") {
              HubGroup("Watching", listOf<HubItem?>(
                { HubRow(Icons.Rounded.PlayCircle, blue, "Player and gestures", "Controls, buttons, autoplay and mini player", null) { open("player") } },
                { HubRow(Icons.Rounded.GraphicEq, blue, "Video and sound", "Quality, instant start, HDR, Dolby and equaliser", if (eq) eqPreset.uppercase() else "AUTO") { open("quality") } },
                { HubRow(Icons.Rounded.MusicNote, pink, "Subtitles and lyrics", "Subtitle style, dual subtitles, captions and lyrics", null) { open("lyrics") } },
                if (F.SHORTS) ({ HubRow(Icons.Rounded.Bolt, orange, "Shorts", "Shorts tab, background play, preloading and swipe actions", null) { open("shorts") } }) else null,
                if (F.TOGETHER) ({ HubRow(Icons.Rounded.Groups, pink, "Together mode", "Watch with others in sync", null) { open("together") } }) else null
              ))
            }
            item(key = "s_data") {
              HubGroup("Downloads and data", listOf<HubItem?>(
                if (F.DOWNLOADS) ({ HubRow(Icons.Rounded.Download, green, "Downloads and storage", "Download location, quality and storage", null) { open("downloads") } }) else null,
                if (F.LIBRARY) ({ HubRow(Icons.Rounded.History, grey, "Backup and restore", "Library, settings and recommendations in one file", null) { open("backup") } }) else null,
                { HubRow(Icons.Rounded.Security, green, "Privacy and data", "Incognito, App lock, Kids lock, history and crash reports", privacyChip) { open("privacy") } },
                { HubRow(Icons.Rounded.FastForward, green, "SponsorBlock and extras", "Skip sponsors, dislikes, DeArrow, backup servers", if (sponsorBlock) "SPONSORBLOCK ON" else null) { open("youtube") } },
                { HubRow(Icons.Rounded.Cast, teal, "Casting and proxy", "TV casting and network proxy", if (proxy.active) "PROXY ON" else null) { open("connections") } },
                if (F.ADDONS) ({ HubRow(Icons.Rounded.Extension, blue, "Add-ons", "Install and manage add-ons", null) { open("addons") } }) else null
              ))
            }
            item(key = "s_cinora") {
              HubGroup(com.example.core.AppInfo.NAME, listOf<HubItem?>(
                { HubRow(Icons.Rounded.Science, yellow, "Experimental Lab", "Features in testing, each with its own switch", "$powersOn ON") { open("superpowers") } },
                { HubRow(Icons.Rounded.Info, indigo, "About and updates", "Version, updates, what's new, licences and support", "${com.example.core.AppInfo.VERSION} ${com.example.core.AppInfo.CODENAME}".uppercase()) { onOpenAboutPage("main") } }
              ))
            }
          }
        }
      } else {
        // ---- A settings page ----
        val title =
          mapOf(
            "account" to "YouTube account", "theme" to "Theme and colours", "homelib" to "Home layout and library",
            "appearance" to "Bottom bar and display", "player" to "Player and gestures", "quality" to "Video and sound",
            "lyrics" to "Subtitles and lyrics", "youtube" to "SponsorBlock and extras", "privacy" to "Privacy and data", "connections" to "Casting and proxy",
            "language" to "Language and region", "superpowers" to "Experimental Lab", "backup" to "Backup and restore",
            "shorts" to "Shorts", "downloads" to "Downloads and storage", "addons" to "Add-ons", "together" to "Together mode", "recommendations" to "Recommendations", "taste" to "Your taste", "packs" to "Looks", "looks" to "Looks"
          )[current] ?: "Settings"
        Column(
          modifier =
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
              .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomContentPadding),
          verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.IconButton(onClick = { page = "home"; highlight = null }) {
              Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
          }
          when (current) {
            "theme" -> {
              Section("Light or dark") {
                SLine("dark", Icons.Rounded.DarkMode, purple, "Theme", null,
                  "Light, Dark, Flat dark (plain dark surfaces, no glow) or Pure black for AMOLED screens: true black saves battery and looks deepest on OLED.", onClick = null) {}
                // Flat dark and Pure black are always offered (no longer an Experimental switch).
                val extra = true
                val styles = listOf("light", "dark", "flat", "black")
                val cur = com.example.ui.theme.LocalAppearanceSettings.current.themeStyle
                // A switch strip with icons: light · dark · flat dark · pure black.
                val curIdx = styles.indexOf(cur).coerceAtLeast(if (cur == "light") 0 else 1)
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                  Text(listOf("Light", "Dark", "Flat dark", "Pure black")[curIdx], style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                  com.example.ui.kit.IconSegments(
                    listOf(
                      Icons.Rounded.LightMode to "Light",
                      Icons.Rounded.DarkMode to "Dark",
                      Icons.Rounded.BrightnessMedium to "Flat dark",
                      Icons.Rounded.Circle to "Pure black"
                    ),
                    curIdx,
                    onSelect = { onSetThemeStyle(styles[it]) }
                  )
                }
                Divide()
                SToggle("lite", Icons.Rounded.Speed, purple, "Lite mode", "Plain, light look for slower phones. Playback works the same", liteMode, onSetLiteMode,
                  "Switches off the glow, blur, hero carousel, opening animation and forced 120 Hz, and loads smaller thumbnails. Playback works the same. Your other look settings come back exactly as they were when you turn it off. Also on the app icon: long-press it.")
              }
              Section("Colour theme") {
                SettingKey("colours")
                Text(
                  if (liteMode) "Lite mode uses your wallpaper's colours. Turn Lite mode off to use a colour theme." else "Sets the accent colour across the app, with a light tint on the backgrounds.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(start = 14.dp, top = 12.dp, end = 14.dp)
                )
                ColourThemePicker(colourTheme, com.example.ui.theme.LocalAppearanceSettings.current.themeStyle != "light") { com.example.ui.theme.ColorThemes.set(context, it) }
              }
            }
            "appearance" -> {
              Section("Cards and lists") {
                SToggle("stacked", Icons.Rounded.Layers, purple, "Stacked suggestion cards", "Cards under the player stack and blur as you scroll", stackedCards, onSetStackedCards, null)
                Divide()
                SToggle("subtitles", Icons.Rounded.Title, purple, "Row descriptions", "A short description under each Settings section", subtitlesOn, { X.setRowSubtitles(it) },
                  "Turn off for a cleaner Settings list that shows only the names.")
              }
              com.example.ui.components.NavBarSettings()
            }
            "looks", "packs" -> com.example.ui.packs.LooksPage(
              startTab = when (highlight) { "slider", "seek" -> 1; "ambience", "pageglow", "ambientfill" -> 2; else -> 0 },
              ambientFill = ambientFill, onSetAmbientFill = onSetAmbientFill,
              ambientStrength = ambientStrength, onSetAmbientStrength = onSetAmbientStrength,
              onMoreAmbience = onOpenAmbience
            )
            "player" -> {
              Section("Buttons and remotes") {
                val hs by com.example.core.Bloom.headset.collectAsState()
                SLine("headset", Icons.Rounded.Headphones, blue, "Headset button",
                  when (hs) { "seek" -> "Press twice: forward 10 s · three times: back 10 s"; "off" -> "Phone's usual behaviour"; else -> "Press twice: next video · three times: previous" },
                  "Works with wired and Bluetooth headsets that have a play button, even with the screen off. One press always plays or pauses.", onClick = null) {}
                val hsModes = listOf("next", "seek", "off")
                ChoiceRow(listOf("Next / previous", "Skip 10 s", "Off"), hsModes.indexOf(hs).coerceAtLeast(0)) { com.example.core.Bloom.setHeadset(hsModes[it]) }
                Divide()
                SToggle("lockextras", Icons.Rounded.LockOpen, blue, "Lock screen controls", "Back 10 s, forward 10 s and speed on the lock screen and notification",
                  com.example.core.Bloom.lockExtras.collectAsState().value, { com.example.core.Bloom.setLockExtras(it) },
                  "The speed button steps through 1x, 1.25x, 1.5x, 2x and 0.75x. Drag the bar on the lock screen to seek.")
                Divide()
                SToggle("remotekeys", Icons.Rounded.Keyboard, blue, "Keyboard and remote keys", "Control the open video with a keyboard or Bluetooth remote",
                  com.example.core.Bloom.remoteKeys.collectAsState().value, { com.example.core.Bloom.setRemoteKeys(it) },
                  "Space or K: play/pause. ← →: 5 s. J / L: 10 s. N / P or Page down / up: next / previous. M: mute. Shift + > / <: faster / slower. 0–9: jump through the video.")
              }
              Section("Playing") {
                SToggle("autoplay", Icons.Rounded.PlayCircle, blue, "Autoplay next video", "Plays the next one when a video ends", autoPlayNext, onSetAutoPlay, null)
                Divide()
                SToggle("pip", Icons.Rounded.PictureInPicture, blue, "Picture-in-picture", "Keeps playing in a window when you leave", pipOnLeave, onSetPipOnLeave, null)
                Divide()
                val splitOn by com.example.core.Bloom.splitLayout.collectAsState()
                SToggle("split", Icons.Rounded.VerticalSplit, blue, "Split-screen layout", "Works beside another app without turning the screen", splitOn, { com.example.core.Bloom.setSplitLayout(it) },
                  "In split screen, the video sits on top with its details below. If Cinora's half is short, the video fills it.")
                Divide()
                SToggle("floatingmini", Icons.Rounded.Window, blue, "Floating mini player", "A small draggable video instead of a bar", floatingMini, onSetFloatingMini, null)
                Divide()
                SToggle("radio", Icons.Rounded.Radio, blue, "Radio mode", "Start radio from any song's ⋮ menu: an endless mix of similar songs", com.example.core.Bloom.radio.collectAsState().value, { com.example.core.Bloom.setRadio(it) },
                  "The mix is made on your phone from the songs related to what's playing, skipping ones you've blocked or already heard. Open the queue from the mini player to see what's coming or stop the radio.")
                Divide()
                SToggle("clip", Icons.Rounded.ContentCut, blue, "Clip and share", "A Clip button in each video's ⋮ menu: a short clip or GIF to share", com.example.core.Bloom.clip.collectAsState().value, { com.example.core.Bloom.setClip(it) },
                  "Cuts the last few seconds up to where you are, on your phone, and opens Share. Works on downloads and on YouTube videos up to 720p.")
                if (F.ANIME4K) {
                  Divide()
                  SToggle("anime4k", Icons.Rounded.AutoAwesome, blue, "Anime4K for anime", "Sharper lines on anime and cartoons", anime4k, onSetAnime4k, null)
                }
              }
              Section("Bedtime mode") {
                val bed by com.example.core.Bloom.bedtime.collectAsState()
                val bs by com.example.core.Bloom.bedStart.collectAsState()
                val be by com.example.core.Bloom.bedEnd.collectAsState()
                fun hm(m: Int) = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, m / 60); set(java.util.Calendar.MINUTE, m % 60) }.time)
                SToggle("bedtimemode", Icons.Rounded.Bedtime, blue, "Bedtime mode", if (bed) "From ${hm(bs)} to ${hm(be)}" else "Warmer colours, softer sound and a sleep timer at night", bed, { com.example.core.Bloom.setBedtime(it) },
                  "During these hours the screen gets a warm tint, videos play a little softer, and a 30-minute sleep timer starts with each video (unless you've set your own).")
                if (bed) {
                  val starts = listOf(21 * 60, 22 * 60, 22 * 60 + 30, 23 * 60, 0)
                  Text("Starts", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 62.dp))
                  ChoiceRow(starts.map { hm(it) }, starts.indexOf(bs).coerceAtLeast(0)) { com.example.core.Bloom.setBedTimes(starts[it], be) }
                  val ends = listOf(5 * 60, 6 * 60, 7 * 60, 8 * 60)
                  Text("Ends", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 62.dp))
                  ChoiceRow(ends.map { hm(it) }, ends.indexOf(be).coerceAtLeast(0)) { com.example.core.Bloom.setBedTimes(bs, ends[it]) }
                }
              }
              Section("Player buttons") {
                SettingKey("buttons")
                val names =
                  mapOf(
                    "audio" to "Audio only", "quiet" to "Quiet mode", "cast" to "Cast", "subtitles" to "Subtitles", "pip" to "Picture-in-picture", "autoplay" to "Autoplay",
                    "sleep" to "Sleep timer", "lyrics" to "Lyrics", "equalizer" to "Equalizer"
                  )
                Text(
                  "Choose which buttons the player shows",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(start = 14.dp, top = 12.dp, end = 14.dp)
                )
                androidx.compose.foundation.layout.FlowRow(
                  modifier = Modifier.padding(12.dp),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  X.playerButtonKeys.forEach { k -> Choice(names[k] ?: k, k in buttons) { X.setPlayerButton(k, k !in buttons) } }
                }
              }
              Section("On this phone") {
                SLine("playfile", Icons.Rounded.FolderOpen, blue, "Play a video or song from this phone", "Open a file stored on your phone", null, onClick = onPlayFile) { Chevron() }
              }
            }
            "quality" -> {
              Section("Speed") {
                SToggle("instant", Icons.Rounded.Bolt, blue, "Instant start", "Gets videos you look at ready in advance", instantStart, onSetInstantStart,
                  "While nothing is playing, the video cards you stop on are made ready in the background (on Wi-Fi, their first moments too), so a tap starts straight away. It pauses while you watch, so it never slows a video down. Uses a little data.")
                Divide()
                SToggle("weaknet", Icons.Rounded.SignalCellularAlt, blue, "Weak network help", "Start low and step up, retry quietly, keep Home offline", com.example.core.Bloom.weakNetwork.collectAsState().value, { com.example.core.Bloom.setWeakNetwork(it) },
                  "On a slow or patchy connection, videos start at 480p and climb back to your usual quality once they play smoothly. If the connection drops, Cinora waits and carries on from the same moment instead of showing an error. Home keeps the last videos it loaded, so it opens even offline.")
              }
              Section("Sound") {
                SLine("equalizer", Icons.Rounded.Equalizer, blue, "Equalizer", if (eq) "On · $eqPreset" else "Off", "Presets and your own Custom setting. Uses your phone's own sound effects, so some phones apply it only to headphones.", onClick = { showEq = true }) { Chevron() }
              }
              Section("HDR and Dolby") {
                val hdr by com.example.core.CorePrefs.hdrVideo.collectAsState()
                val dolby by com.example.core.CorePrefs.dolbySound.collectAsState()
                val canHdr = com.example.core.DeviceProfile.hdrCapable
                SToggle("hdr", Icons.Rounded.HdrOn, orange, "HDR video",
                  if (canHdr) "Brighter, richer colour on videos made in HDR" else "This phone's screen or decoder can't show HDR",
                  hdr && canHdr, { com.example.core.CorePrefs.setHdrVideo(it) },
                  "When a video comes in HDR and your phone can show it, Cinora plays the HDR version: brighter highlights and deeper colours. It shows \"HDR\" next to the quality in the player's settings menu. Starts with the next video.")
                Divide()
                SToggle("dolby", Icons.Rounded.SurroundSound, purple, "Dolby sound (Atmos)",
                  if (com.example.core.DeviceProfile.dolbyDecoder) "Surround and Dolby Atmos when a video has it" else "Spatial sound on supported phones",
                  dolby, { com.example.core.CorePrefs.setDolbySound(it) },
                  "Picks the Dolby Digital Plus / Atmos sound track when a video or a file on your phone has one, and lets Dolby Atmos and spatial audio phones place the sound around you. Most YouTube videos have only stereo sound; films and files with Dolby tracks benefit most. Starts with the next video.")
              }
              Section("Quality") {
                SLine("quality", Icons.Rounded.HighQuality, blue, "Starting quality", "1080p on Wi-Fi, 720p on mobile data or slower phones", "Videos start at a quality that loads fast, in the format your phone plays best. Pick any quality from the player's settings menu.", onClick = null) {}
              }
            }
            "lyrics" -> {
              Section("Lyrics") {
                SToggle("lyricsbtn", Icons.Rounded.MusicNote, pink, "Lyrics", "A Lyrics button for music videos", lyrics, { X.setLyrics(it) },
                  "Lyrics come from LRCLIB, a free lyrics library. It gets the song and artist name, only when you open Lyrics.")
              }
              Section("Dual subtitles") {
                val dual by com.example.core.Bloom.dualSubs.collectAsState()
                val top by com.example.core.Bloom.firstLang.collectAsState()
                val bottom by com.example.core.Bloom.secondLang.collectAsState()
                SToggle("dualsubs", Icons.Rounded.Subtitles, pink, "Dual subtitles", "Two languages at once, one above the other", dual, { com.example.core.Bloom.setDualSubs(it) },
                  "Uses the video's own captions in each language, or YouTube's automatic translation when one is missing. Turn the player's normal subtitles off while this is on, so the lines don't overlap.")
                if (dual) {
                  val langs = listOf("hi" to "Hindi", "en" to "English", "bn" to "Bengali", "ta" to "Tamil", "te" to "Telugu", "mr" to "Marathi", "gu" to "Gujarati", "kn" to "Kannada", "ml" to "Malayalam", "pa" to "Punjabi", "ur" to "Urdu", "es" to "Spanish", "fr" to "French", "de" to "German", "ja" to "Japanese", "ko" to "Korean", "ar" to "Arabic")
                  Text("On top", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 18.dp, top = 6.dp))
                  androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    langs.forEach { (code, name) -> Choice(name, top == code) { com.example.core.Bloom.setFirstLang(code) } }
                  }
                  Text("Below", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 18.dp, top = 6.dp))
                  androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    langs.forEach { (code, name) -> Choice(name, bottom == code) { com.example.core.Bloom.setSecondLang(code) } }
                  }
                }
              }
              Section("Subtitle style") {
                val st by com.example.core.SubStyle.style.collectAsState()
                // Live preview over a dark "video" strip.
                Box(
                  Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().height(130.dp).clip(RoundedCornerShape(14.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF3A4A5E), Color(0xFF1B2330))))
                ) {
                  val k = com.example.core.SubStyle.scale(st)
                  Text(
                    "This is how subtitles will look",
                    color = com.example.core.SubStyle.textColor(st),
                    fontSize = (15f * k).sp,
                    fontWeight = if (st.bold) FontWeight.Bold else FontWeight.Normal,
                    style = MaterialTheme.typography.bodyLarge.copy(shadow = if (st.background < 2) androidx.compose.ui.graphics.Shadow(Color.Black, androidx.compose.ui.geometry.Offset(2f, 2f), 6f) else null),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = (4 + st.raise * 1.1f).dp)
                      .clip(RoundedCornerShape(4.dp)).background(com.example.core.SubStyle.boxColor(st)).padding(horizontal = 6.dp, vertical = 2.dp)
                  )
                }
                SLine("substyle", Icons.Rounded.ClosedCaption, pink, "Text size", com.example.core.SubStyle.SIZES[st.size],
                  "Size, colour, background and position apply to the player's subtitles and to dual subtitles. Some videos carry their own subtitle styling; this replaces it so every video looks the same.", onClick = null) {}
                ChoiceRow(com.example.core.SubStyle.SIZES, st.size) { com.example.core.SubStyle.set(st.copy(size = it)) }
                SLine("subcolor", Icons.Rounded.Palette, pink, "Text colour", com.example.core.SubStyle.COLORS[st.color], null, onClick = null) {}
                ChoiceRow(com.example.core.SubStyle.COLORS, st.color) { com.example.core.SubStyle.set(st.copy(color = it)) }
                SLine("subbg", Icons.Rounded.Subtitles, pink, "Background", com.example.core.SubStyle.BACKGROUNDS[st.background], null, onClick = null) {}
                ChoiceRow(com.example.core.SubStyle.BACKGROUNDS, st.background) { com.example.core.SubStyle.set(st.copy(background = it)) }
                SLine("subpos", Icons.Rounded.VerticalAlignBottom, pink, "Position", "Raised ${st.raise}% from the bottom", null, onClick = null) {}
                Slider(
                  value = st.raise.toFloat(), onValueChange = { com.example.core.SubStyle.set(st.copy(raise = it.toInt())) }, valueRange = 0f..30f,
                  modifier = Modifier.padding(start = 62.dp, end = 18.dp)
                )
                SToggle("subbold", Icons.Rounded.FormatBold, pink, "Bold text", null, st.bold, { com.example.core.SubStyle.set(st.copy(bold = it)) }, null)
                SLine("subreset", Icons.Rounded.Refresh, grey, "Reset subtitle style", null, null, onClick = { com.example.core.SubStyle.reset() }) {}
              }
              Section("Subtitles") {
                SLine("quietlink", Icons.Rounded.ClosedCaption, pink, "Quiet mode", if (quiet) "On" else "Captions float over the video while it plays without sound", null, onClick = { open("superpowers", "quiet") }) { Chevron() }
              }
            }
            "youtube" -> {
              Section("SponsorBlock") {
                SToggle("sponsor", Icons.Rounded.FastForward, green, "Skip sponsor segments", "Jumps over sponsored parts", sponsorBlock, onSetSponsorBlock,
                  "SponsorBlock only gets a short scrambled piece of the video's ID, shared with many other videos, so it can't tell what you watch.")
              }
              Section("YouTube extras") {
                SToggle("ryd", Icons.Rounded.ThumbDown, green, "Return YouTube Dislike", "Shows dislike counts again", ryd, { X.setReturnDislikes(it) },
                  "To show the count, returnyoutubedislikeapi.com receives the ID of the video you open.")
                Divide()
                SToggle("dearrow", Icons.Rounded.Title, green, "DeArrow", "Honest, crowd-written titles and thumbnails", deArrow, { X.setDeArrow(it) },
                  "Titles are looked up privately (a short scrambled piece of the ID). Replacement thumbnails come from DeArrow's image server, which sees the video's ID.")
                Divide()
                SToggle("backupservers", Icons.Rounded.Security, green, "Backup YouTube servers", "Piped and Invidious when YouTube fails", backupServers, onSetBackupServers,
                  "These volunteer-run servers can see which videos you open, so they're off unless you switch them on.")
              }
            }
            "privacy" -> {
              val incognito by com.example.core.Bloom.incognito.collectAsState()
              val appLock by com.example.core.Bloom.appLock.collectAsState()
              val kidsLimit by com.example.core.Bloom.kidsLimit.collectAsState()
              val kidsUsed by com.example.core.Bloom.kidsUsedMin.collectAsState()
              var setAppPin by remember { mutableStateOf(false) }
              var offAppPin by remember { mutableStateOf(false) }
              var setKidsPin by remember { mutableStateOf(false) }
              var offKidsPin by remember { mutableStateOf(false) }
              Section("Incognito") {
                SToggle("incognito", Icons.Rounded.VisibilityOff, green, "Incognito mode", "Nothing saved to history, searches or recommendations", incognito, { com.example.core.Bloom.setIncognito(it) },
                  "While it's on, videos you watch and things you search aren't saved, and recommendations don't learn. The app's picture in recent apps is hidden (on Android 12 and older this also blocks screenshots).")
              }
              Section("App lock") {
                SToggle("applock", Icons.Rounded.Fingerprint, green, "App lock", "Fingerprint or PIN to open Cinora", appLock, { on -> if (on) { setAppPin = true } else { offAppPin = true } },
                  "Cinora asks for your fingerprint or PIN when it opens, and again after it's been in the background for 30 seconds. The PIN is kept on this phone only, scrambled.")
              }
              Section("Kids lock") {
                SToggle("kidslock", Icons.Rounded.ChildCare, green, "Kids lock", "Safe search, a daily time limit and no comments, protected by a PIN", kidsLockOn,
                  { on -> if (on) { setKidsPin = true } else { offKidsPin = true } },
                  "Hides videos with grown-up words in the title or description from Home, search and Up next, removes comments, and stops playback when today's time is used. Settings need the parent PIN while it's on.")
                Divide()
                SLine("kidslimit", Icons.Rounded.Timer, green, "Daily time limit", if (kidsLimit == 0) "No limit" else "$kidsLimit minutes a day · $kidsUsed used today", null, onClick = null) {}
                val limits = listOf(30, 60, 90, 120, 0)
                ChoiceRow(listOf("30 min", "1 hour", "1½ hours", "2 hours", "No limit"), limits.indexOf(kidsLimit).coerceAtLeast(0)) { com.example.core.Bloom.setKidsLimit(limits[it]) }
              }
              if (setAppPin) com.example.ui.privacy.PinSetupDialog("App lock PIN", onDismiss = { setAppPin = false }) { pin -> com.example.core.Bloom.setAppLock(true, pin); setAppPin = false }
              if (offAppPin) com.example.ui.privacy.PinGateDialog("app", "Turn off App lock", onDismiss = { offAppPin = false }) { com.example.core.Bloom.setAppLock(false); offAppPin = false }
              if (setKidsPin) com.example.ui.privacy.PinSetupDialog("Parent PIN for Kids lock", onDismiss = { setKidsPin = false }) { pin ->
                com.example.core.Bloom.setKidsLock(true, pin); setKidsPin = false; kidsUnlocked = true; com.example.reco.Reco.refilter()
              }
              if (offKidsPin) com.example.ui.privacy.PinGateDialog("kids", "Turn off Kids lock", onDismiss = { offKidsPin = false }) {
                com.example.core.Bloom.setKidsLock(false); offKidsPin = false; com.example.reco.Reco.refilter()
              }
              Section("Your data") {
                SToggle("crash", Icons.Rounded.WarningAmber, green, "Ask after a crash", "Offer to send a report next time", crashPrompt, { com.example.core.CorePrefs.setCrashPrompt(it) },
                  "Crash logs stay on your phone for 30 days and never include your account, searches, titles or links. Nothing is sent unless you choose to.")
                Divide()
                SLine("clearsearch", Icons.Rounded.DeleteSweep, green, "Clear search history", null, null, onClick = onClearSearchHistory) { Chevron() }
                Divide()
                SLine("clearwatch", Icons.Rounded.History, green, "Clear watch history", null, null, onClick = onClearWatchHistory) { Chevron() }
                Divide()
                SLine("privacypage", Icons.Rounded.Shield, green, "What stays on your phone", "Everything each service can see", null, onClick = { onOpenAboutPage("privacy") }) { Chevron() }
              }
            }
            "account" -> {
              Section("YouTube") {
                SLine(
                  "youtube", Icons.Rounded.AccountCircle, red, "YouTube account",
                  if (googleSignedIn) "Signed in · tap to sign out" else "Sign in for your own feed", null,
                  onClick = if (googleSignedIn) onGoogleSignOut else onGoogleSignIn
                ) { Chevron() }
                if (googleSignedIn) {
                  Divide()
                  SLine(
                    "ytplaylists", Icons.Rounded.PlaylistPlay, red, "Sync my YouTube playlists",
                    "Your playlists and Watch later, in the Library", null, onClick = onSyncYouTubePlaylists
                  ) { Chevron() }
                }
                if (F.TELEGRAM) {
                  Divide()
                  SLine("telegram", Icons.Rounded.Send, Color(0xFF2AABEE), "Telegram", telegramStatus.ifBlank { null }, null, onClick = onOpenTelegram) { Chevron() }
                }
              }
              Section("What signing in changes") {
                Text(
                  "Signed in, Home shows your own YouTube feed and subscriptions, with topic chips (Music, Gaming, News, Live…) at the top. The Subs tab shows your YouTube subscriptions, and your playlists and Watch later appear in the Library (they update by themselves every few hours; changes are made on YouTube). Signed out, Cinora works fully: Home is built on your phone from the topics you choose in Recommendations.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(14.dp)
                )
              }
            }
            "connections" -> {
              Section("Casting") {
                SLine("cast", Icons.Rounded.Cast, teal, "Cast to a TV", "Tap the Cast button in the player", "Finds smart TVs, Kodi and other DLNA players on your Wi-Fi, with no Google services. Most videos play on the TV at 360p, the best single file YouTube offers.", onClick = null) {}
              }
              Section("Network") {
                SLine("proxy", Icons.Rounded.Router, teal, "Proxy", if (proxy.active) "${proxy.type} · ${proxy.host}:${proxy.port}" else "Off",
                  "For places where YouTube is slow or blocked. Everything the app loads goes through it, so only use one you trust.", onClick = { showProxy = true }) { Chevron() }
              }
            }
            "language" -> {
              Section("YouTube language and region") {
                SettingKey("region")
                Text(
                  "Sets the language and country of YouTube's feeds, search and titles. Cinora's menus are in English for now.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(14.dp)
                )
                com.example.core.NetSettings.regions.forEach { (label, r) ->
                  Row(
                    Modifier.fillMaxWidth().clickable { com.example.core.NetSettings.setRegion(r) }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    androidx.compose.material3.RadioButton(selected = r == region, onClick = null)
                    Text(label, modifier = Modifier.padding(start = 10.dp))
                  }
                }
              }
            }
            "recommendations" -> com.example.ui.reco.RecommendationsSettings(onExport = onExportTaste, onImport = onImportTaste, onOpenTaste = { open("taste") })
            "taste" -> com.example.ui.reco.YourTastePage()
            "homelib" -> {
              val layout by com.example.core.Bloom.homeLayout.collectAsState()
              val finish by com.example.core.Bloom.finishRow.collectAsState()
              val minutes by com.example.core.Bloom.tenMinutes.collectAsState()
              val clean by com.example.core.Bloom.autoCleanDays.collectAsState()
              Section("Home layout") {
                SLine("homelayout", Icons.Rounded.GridView, blue, "Layout", null,
                  "Big cards: one large video at a time. Compact list: small pictures, more videos on screen. Grid: two videos side by side.", onClick = null) {}
                val layouts = listOf("big", "compact", "grid")
                ChoiceRow(listOf("Big cards", "Compact list", "Grid"), layouts.indexOf(layout).coerceAtLeast(0)) { com.example.core.Bloom.setHomeLayout(layouts[it]) }
              }
              Section("Autoplay on Home") {
                val ap by com.example.core.Bloom.autoplay.collectAsState()
                SLine("homeautoplay", Icons.Rounded.PlayCircle, blue, "Autoplay", when (ap) { "always" -> "Always"; "off" -> "Off"; else -> "On Wi-Fi only" },
                  "The video in the middle of the screen plays by itself, muted, after a moment. Tap 🔊 on it for sound. It stops when you scroll, and tapping it opens the full player from the same moment. It uses a small 360p stream, but still uses data on every video you stop on.", onClick = null) {}
                val modes = listOf("wifi", "always", "off")
                ChoiceRow(listOf("Wi-Fi only", "Always", "Off"), modes.indexOf(ap).coerceAtLeast(0)) { com.example.core.Bloom.setAutoplay(modes[it]) }
              }
              Section("Home rows") {
                SToggle("finishrow", Icons.Rounded.PlayCircle, blue, "Continue watching on Home", "Videos you left halfway, best first", finish, { com.example.core.Bloom.setFinishRow(it) },
                  "Only real unfinished videos: no songs or Shorts, nothing you left in the first moments, nothing older than 2 weeks (lectures and series stay). Tap × on a card to take it out.")
                Divide()
                SToggle("minutes", Icons.Rounded.Timer, blue, "\"I've got … minutes\" filter", "Pick the time you have; Home shows only videos that fit", minutes, { com.example.core.Bloom.setTenMinutes(it) }, null)
              }
              Section("Cinora Wrapped 🎁") {
                SToggle("wrapped", Icons.Rounded.CardGiftcard, blue, "Cinora Wrapped", "Your year in videos, on the Library page in December", com.example.core.Bloom.wrapped.collectAsState().value, { com.example.core.Bloom.setWrapped(it) },
                  "Top channels, hours watched, topics and late-night habits, worked out on your phone from your watch history. Never uploaded.")
                Divide()
                SLine("wrappednow", Icons.Rounded.CardGiftcard, blue, "Open my Wrapped", "See this year so far", null, onClick = { com.example.ui.components.WrappedState.open.value = true }) { Chevron() }
              }
              Section("Watch later") {
                SLine("autoclean", Icons.Rounded.PlaylistRemove, blue, "Auto-clean Watch later", if (clean == 0) "Off" else "Watched videos leave after $clean days",
                  "Videos you've watched to the end are removed from Watch later after the days you choose. Unwatched ones always stay.", onClick = null) {}
                val days = listOf(0, 3, 7, 14)
                ChoiceRow(listOf("Off", "3 days", "1 week", "2 weeks"), days.indexOf(clean).coerceAtLeast(0)) { com.example.core.Bloom.setAutoCleanDays(days[it]) }
              }
            }
            "superpowers" -> SuperpowersPage(
              quiet = quiet, quietAsk = quietAsk, quietLow = quietLow,
              breaks = breaks, breakMins = breakMins, bedtime = bedtime, bedHour = bedHour,
              onImportSubscriptions = onImportSubscriptions, onSetThemeStyle = onSetThemeStyle,
              onOpenStudy = onOpenStudy
            )
            "backup" -> {
            Section("From another app") {
              SLine("importsubs", Icons.Rounded.Subscriptions, red, "Import from NewPipe, Flow or YouTube", "Subscriptions, watch history and playlists. No sign-in",
                "NewPipe: Settings → Backup and restore → Export database, then pick that .zip (subscriptions, history and playlists come across). Flow: export a backup and pick the file. Subscriptions only: NewPipe's subscriptions .json or Google Takeout's subscriptions.csv (or the whole .zip). Nothing is uploaded.",
                onClick = onImportSubscriptions) { Chevron() }
            }
            Section("Backup and restore") {
              SLine("export", Icons.Rounded.FileUpload, grey, "Export backup", "Save library and settings to a file", null, onClick = onExportBackup) { Chevron() }
              Divide()
              SLine("import", Icons.Rounded.FileDownload, grey, "Import backup", "Restore from a backup file", null, onClick = onImportBackup) { Chevron() }
            }
            }
            "shorts" -> LegacyShorts(shortsEnabled, onSetShortsEnabled, shortsPreload, onSetShortsPreload, shortsSwipeDownloads, onSetShortsSwipeDownloads, shortsBackground, onSetShortsBackground)
            "downloads" -> {
              SmartDownloadsSection()
              LegacyDownloads(wifiOnlyDownloads, onSetWifiOnly, downloadSettings, onSetDownloadSettings)
            }
            "addons" -> Section("Add-ons") {
              Toggle(Icons.Rounded.Extension, blue, "Add-ons", if (addonsPaused) "Switched off (safe mode). Turn on to load your add-ons" else "Load your installed add-ons", !addonsPaused) { onSetAddonsPaused(!it) }
              Divide()
              Toggle(Icons.Rounded.Security, blue, "Pass site security checks", "Lets add-ons open sites protected by Cloudflare checks", siteCheck, onSetSiteCheck)
            }
            "together" -> LegacyTogether(togetherEnabled, onSetTogetherEnabled, togetherRoom, onOpenTogether, onLeaveTogether)
          }
        }
      }
    }
  }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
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
private fun Line(
  icon: ImageVector,
  tint: Color,
  title: String,
  subtitle: String?,
  onClick: (() -> Unit)? = null,
  trailing: @Composable () -> Unit
) {
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(horizontal = 14.dp, vertical = 11.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Box(
      modifier = Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(tint),
      contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(21.dp)) }
    Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
      Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (subtitle != null) {
        Text(
          subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis
        )
      }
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

@Composable
private fun Chevron() {
  Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
  Box(
    modifier = Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClick),
    contentAlignment = Alignment.Center
  ) { Text(label, style = MaterialTheme.typography.titleLarge) }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
  Text(
    label,
    style = MaterialTheme.typography.labelLarge,
    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
    modifier =
      Modifier
        .clip(RoundedCornerShape(50))
        .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 7.dp)
  )
}

private fun speedLabel(kbps: Int): String = if (kbps >= 1024) "${kbps / 1024} MB/s" else "$kbps KB/s"

/** Shown when downloads run at full speed with many connections, which YouTube may punish. */
@Composable
fun YoutubeThrottleWarning(modifier: Modifier = Modifier, onFix: (() -> Unit)? = null) {
  val amber = Color(0xFFFFB020)
  Row(
    modifier =
      modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(amber.copy(alpha = 0.14f))
        .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(Icons.Rounded.WarningAmber, null, tint = amber)
    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
      Text("Full throttle on YouTube", style = MaterialTheme.typography.titleSmall, color = amber)
      Text(
        "YouTube limits downloads. Full speed with many connections can make YouTube slow you down, fail downloads or ask you to prove you're not a bot for a while. 4 connections is safer.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
    if (onFix != null) {
      Text(
        "Use 4",
        style = MaterialTheme.typography.labelLarge,
        color = Color.Black,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(amber).clickable(onClick = onFix).padding(horizontal = 12.dp, vertical = 7.dp)
      )
    }
  }
}

@Composable
private fun ProxyDialog(current: com.example.core.NetSettings.ProxyConfig, onDismiss: () -> Unit) {
  var type by remember { mutableStateOf(current.type) }
  var host by remember { mutableStateOf(current.host) }
  var port by remember { mutableStateOf(if (current.port > 0) current.port.toString() else "") }
  androidx.compose.material3.AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Proxy") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          "For places where YouTube is slow or blocked. Everything Cinora loads, videos included, goes through the proxy. Only use one you trust: it can see what you watch.",
          style = MaterialTheme.typography.bodySmall
        )
        Row(Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).padding(3.dp)) {
          listOf("Off", "HTTP", "SOCKS").forEach { t -> Choice(t, type == t) { type = t } }
        }
        if (type != "Off") {
          androidx.compose.material3.OutlinedTextField(value = host, onValueChange = { host = it.trim() }, label = { Text("Server address") }, singleLine = true)
          androidx.compose.material3.OutlinedTextField(
            value = port,
            onValueChange = { port = it.filter(Char::isDigit).take(5) },
            label = { Text("Port") },
            singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
          )
        }
      }
    },
    confirmButton = {
      androidx.compose.material3.TextButton(onClick = {
        com.example.core.NetSettings.setProxy(com.example.core.NetSettings.ProxyConfig(type, host, port.toIntOrNull() ?: 0))
        onDismiss()
      }) { Text("Save") }
    },
    dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } }
  )
}

// ---------------- New Settings layout: hub rows, pages, search, ⓘ info ----------------

/** The setting that search jumped to; its row scrolls into view and glows briefly. */
private val LocalSettingsHighlight = androidx.compose.runtime.compositionLocalOf<String?> { null }
private val LocalRowSubtitles = androidx.compose.runtime.compositionLocalOf { true }

private data class SettingHit(val page: String, val key: String, val title: String, val where: String, val words: String)

/** Every setting, so search can jump straight to it. */
private val SETTING_INDEX: List<SettingHit> =
  listOf(
    SettingHit("theme", "lite", "Lite mode", "Theme and colours", "slow phone battery simple plain fast"),
    SettingHit("appearance", "stacked", "Stacked suggestion cards", "Display and effects", "blur cards player"),
    SettingHit("appearance", "subtitles", "Row descriptions", "Display and effects", "clean look descriptions"),
    SettingHit("appearance", "navbar", "Bottom bar", "Display and effects", "bottom bar navigation tabs capsule glass labels slim hide reorder"),
    SettingHit("account", "ytplaylists", "Sync my YouTube playlists", "Account", "youtube playlists watch later sync import"),
    SettingHit("looks", "ambientfill", "Ambient fill", "Looks", "black bars full screen blur glow battery"),
    SettingHit("player", "autoplay", "Autoplay next video", "Player and gestures", "next queue"),
    SettingHit("player", "pip", "Picture-in-picture", "Player and gestures", "pip window floating"),
    SettingHit("looks", "looks", "Volume and brightness look", "Looks", "looks sliders styles volume brightness swipe random anime"),
    SettingHit("looks", "ambience", "Ambience", "Looks", "ambience scene background rain cherry blossom moving"),
    SettingHit("looks", "random", "Random look", "Looks", "random mix shuffle every video"),
    SettingHit("player", "headset", "Headset button", "Player and gestures", "headset earphones bluetooth double press triple press button"),
    SettingHit("player", "lockextras", "Lock screen controls", "Player and gestures", "lock screen notification skip 10 seconds speed controls"),
    SettingHit("player", "remotekeys", "Keyboard and remote keys", "Player and gestures", "keyboard bluetooth remote keys shortcuts presenter"),
    SettingHit("player", "split", "Split-screen layout", "Player and gestures", "split screen multi window multitasking two apps"),
    SettingHit("player", "floatingmini", "Floating mini player", "Player and gestures", "mini bar"),
    SettingHit("player", "buttons", "Player buttons", "Player and gestures", "cast subtitles pip autoplay sleep lyrics equalizer"),
    SettingHit("player", "playfile", "Play a file from this phone", "Player and gestures", "local gallery music"),
    SettingHit("looks", "pageglow", "Page glow", "Looks", "glow ambient background blur video colours live"),
    SettingHit("looks", "seek", "Seek bar style", "Looks", "seek bar slider wavy squiggly neon capsule material progress"),
    SettingHit("lyrics", "substyle", "Subtitle style", "Lyrics and subtitles", "subtitles captions size colour color background position font bigger"),
    SettingHit("lyrics", "dualsubs", "Dual subtitles", "Lyrics and subtitles", "two languages subtitles captions hindi english translate"),
    SettingHit("superpowers", "binge", "Binge Buddy", "Experimental Lab", "series episodes anime cartoon course lectures binge download next episode intro"),
    SettingHit("player", "bedtimemode", "Bedtime mode", "Player and gestures", "night sleep warm colours volume timer bedtime"),
    SettingHit("homelib", "wrapped", "Cinora Wrapped", "Home layout and library", "wrapped year recap stats hours channels"),
    SettingHit("player", "clip", "Clip and share", "Player and gestures", "clip gif cut share moment"),
    SettingHit("player", "radio", "Radio mode", "Player and gestures", "radio music songs mix endless"),
    SettingHit("privacy", "incognito", "Incognito mode", "Privacy and data", "private history incognito secret"),
    SettingHit("privacy", "applock", "App lock", "Privacy and data", "fingerprint pin lock password"),
    SettingHit("privacy", "kidslock", "Kids lock", "Privacy and data", "children child safe parental control time limit"),
    SettingHit("homelib", "homeautoplay", "Autoplay on Home", "Home layout and library", "autoplay video play automatically sound preview"),
    SettingHit("homelib", "homelayout", "Home layout", "Home layout and library", "big cards compact list grid layout"),
    SettingHit("homelib", "finishrow", "Continue watching", "Home layout and library", "continue watching half watched"),
    SettingHit("homelib", "minutes", "I've got 10 minutes filter", "Home layout and library", "time short length minutes"),
    SettingHit("homelib", "autoclean", "Auto-clean Watch later", "Home layout and library", "watch later remove watched clean"),
    SettingHit("theme", "colours", "Colour theme", "Theme and colours", "colour color accent ocean violet rose sunset gold forest mint crimson mono"),
    SettingHit("theme", "dark", "Theme", "Theme and colours", "dark light flat dark pure black amoled oled theme night more themes"),
    SettingHit("superpowers", "bgplay", "Background play", "Superpowers", "background minimize screen off audio notification"),
    SettingHit("superpowers", "audioonly", "Audio only", "Superpowers", "audio only sound music data battery headphones"),
    SettingHit("superpowers", "study", "Study mode", "Experimental Lab", "study school class board exam lectures neet jee upsc ssc cbse"),
    *(if (com.example.core.Features.CLEAN_BOARD) arrayOf(SettingHit("superpowers", "cleanboard", "Clean board", "Experimental Lab", "clean board teacher whiteboard blackboard notes pdf")) else emptyArray()),
    SettingHit("backup", "importsubs", "Import from NewPipe, Flow or YouTube", "Backup and restore", "subscriptions import takeout newpipe flow history playlists backup"),
    SettingHit("quality", "weaknet", "Weak network help", "Video and sound", "slow network weak signal offline buffering data retry low quality"),
    SettingHit("recommendations", "onlymine", "Only my topics", "Recommendations", "only my topics home interests filter"),
    SettingHit("quality", "instant", "Instant start", "Video and sound", "fast speed preload data"),
    SettingHit("quality", "hdr", "HDR video", "Video and sound", "hdr bright colour color hdr10"),
    SettingHit("quality", "dolby", "Dolby sound (Atmos)", "Video and sound", "dolby atmos surround spatial audio sound"),
    SettingHit("quality", "equalizer", "Equalizer", "Video and sound", "bass treble sound audio preset"),
    SettingHit("quality", "quality", "Starting quality", "Video and sound", "1080p 720p resolution data"),
    SettingHit("lyrics", "lyricsbtn", "Lyrics", "Lyrics and subtitles", "songs music karaoke"),
    SettingHit("superpowers", "quiet", "Quiet mode", "Experimental Lab", "mute silent captions subtitles sound volume"),
    SettingHit("youtube", "sponsor", "Skip sponsor segments", "SponsorBlock and extras", "sponsorblock ads skip"),
    SettingHit("youtube", "ryd", "Return YouTube Dislike", "SponsorBlock and extras", "dislikes count"),
    SettingHit("youtube", "dearrow", "DeArrow", "SponsorBlock and extras", "clickbait titles thumbnails"),
    SettingHit("youtube", "backupservers", "Backup YouTube servers", "SponsorBlock and extras", "piped invidious"),
    SettingHit("privacy", "crash", "Ask after a crash", "Privacy and data", "crash report bug logs"),
    SettingHit("privacy", "clearsearch", "Clear search history", "Privacy and data", "delete"),
    SettingHit("privacy", "clearwatch", "Clear watch history", "Privacy and data", "delete"),
    SettingHit("account", "youtube", "YouTube account", "Account", "sign in login google"),
    SettingHit("connections", "cast", "Cast to a TV", "Casting and proxy", "dlna kodi smart tv chromecast"),
    SettingHit("connections", "proxy", "Proxy", "Casting and proxy", "vpn blocked network socks http"),
    SettingHit("language", "region", "YouTube language and region", "Language and region", "country hindi english"),
    SettingHit("recommendations", "reco", "Recommendations", "Settings", "recommendations feed home interested topics profiles pause reset"),
    SettingHit("recommendations", "blocked", "Blocked channels and topics", "Recommendations", "not interested hide block hashtag"),
    SettingHit("superpowers", "breaks", "Take-a-break reminder", "Superpowers", "break time wellbeing"),
    SettingHit("superpowers", "bedtime", "Bedtime reminder", "Superpowers", "sleep night late"),
    SettingHit("downloads", "downloads", "Downloads", "Downloads and storage", "wifi speed limit gallery offline connections"),
    SettingHit("downloads", "smartdl", "Smart downloads", "Downloads and storage", "smart downloads automatic subscriptions offline new videos mobile data"),
    SettingHit("backup", "export", "Export backup", "Backup and restore", "library save file"),
    SettingHit("backup", "import", "Import backup", "Backup and restore", "restore library file")
  )

private fun searchSettings(q: String): List<SettingHit> {
  val words = q.lowercase().split(" ").filter { it.isNotBlank() }
  return SETTING_INDEX.filter { h ->
    val text = (h.title + " " + h.where + " " + h.words).lowercase()
    words.all { text.contains(it) }
  }
}

@Composable
private fun SettingsSearchBar(query: String, onChange: (String) -> Unit) {
  val colors = MaterialTheme.colorScheme
  val focus = remember { androidx.compose.ui.focus.FocusRequester() }
  val kb = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
  Row(
    modifier =
      Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(26.dp))
        .background(colors.surfaceContainerHigh.copy(alpha = 0.96f))
        .border(1.dp, colors.onSurface.copy(alpha = 0.10f), RoundedCornerShape(26.dp))
        .clickable { runCatching { focus.requestFocus() }; kb?.show() }
        .padding(start = 16.dp, end = 6.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(Icons.Rounded.Search, null, tint = colors.onSurfaceVariant)
    Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
      androidx.compose.foundation.text.BasicTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.primary),
        modifier = Modifier.fillMaxWidth().focusRequester(focus)
      )
      if (query.isEmpty()) Text("Search settings", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
    }
    if (query.isNotEmpty()) {
      androidx.compose.material3.IconButton(onClick = { onChange("") }) { Icon(Icons.Rounded.Close, "Clear", tint = colors.onSurfaceVariant) }
    }
  }
}

@Composable
private fun HubSection(title: String, content: @Composable () -> Unit) = Section(title, content)

private typealias HubItem = @Composable () -> Unit

/** Colour themes as swatches: tap one and the whole app changes at once. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ColourThemePicker(selected: String, dark: Boolean, onPick: (String) -> Unit) {
  androidx.compose.foundation.layout.FlowRow(
    Modifier.fillMaxWidth().padding(12.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    com.example.ui.theme.ColorThemes.all.forEach { p ->
      val on = p.id == selected
      val a = if (dark) p.dark else p.light
      val b = if (dark) p.dark2 else p.light2
      val c = if (dark) p.dark3 else p.light3
      Column(
        Modifier.clip(RoundedCornerShape(16.dp)).clickable { onPick(p.id) }.padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
      ) {
        Box(
          Modifier.size(54.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .background(androidx.compose.ui.graphics.Brush.sweepGradient(listOf(a, b, c, a)))
            .then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, androidx.compose.foundation.shape.CircleShape) else Modifier),
          contentAlignment = Alignment.Center
        ) {
          if (on) Text("✓", color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        }
        Text(
          p.name,
          style = MaterialTheme.typography.labelMedium,
          color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 4.dp)
        )
      }
    }
  }
}

/** A hub section from a list of rows (hidden rows are null), with dividers between them. */
@Composable
private fun HubGroup(title: String, rows: List<HubItem?>) {
  val shown = rows.filterNotNull()
  if (shown.isEmpty()) return
  HubSection(title) { shown.forEachIndexed { i, row -> if (i > 0) Divide(); row() } }
}

/** A big rounded row: icon tile, name, funny subtitle, value chip and arrow. */
@Composable
private fun HubRow(icon: ImageVector, tint: Color, title: String, subtitle: String?, chip: String?, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val showSub = LocalRowSubtitles.current
  Row(
    modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(tint), contentAlignment = Alignment.Center) {
      Icon(icon, null, tint = Color.White, modifier = Modifier.size(23.dp))
    }
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
      Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (subtitle != null && showSub) {
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
    if (chip != null) {
      Text(
        chip,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = colors.primary,
        maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(colors.primary.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 5.dp)
      )
      Spacer(Modifier.width(6.dp))
    }
    Chevron()
  }
}

/** Scrolls into view and glows when search jumped to this setting. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Modifier.searchTarget(key: String): Modifier {
  val hl = LocalSettingsHighlight.current == key
  val requester = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
  val glow = remember { androidx.compose.animation.core.Animatable(0f) }
  androidx.compose.runtime.LaunchedEffect(hl) {
    if (hl) {
      kotlinx.coroutines.delay(320)
      runCatching { requester.bringIntoView() }
      glow.snapTo(1f)
      glow.animateTo(0f, androidx.compose.animation.core.tween(2200))
    }
  }
  val color = MaterialTheme.colorScheme.primary
  return this.bringIntoViewRequester(requester).background(color.copy(alpha = 0.22f * glow.value))
}

/** For sections without a single row (e.g. button chips): lets search scroll there. */
@Composable
private fun SettingKey(key: String) {
  Box(Modifier.fillMaxWidth().height(1.dp).searchTarget(key))
}

@Composable
private fun SLine(
  key: String,
  icon: ImageVector,
  tint: Color,
  title: String,
  subtitle: String?,
  info: String?,
  onClick: (() -> Unit)?,
  trailing: @Composable () -> Unit
) {
  var showInfo by remember { mutableStateOf(false) }
  Row(
    modifier =
      Modifier.fillMaxWidth().searchTarget(key)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(horizontal = 14.dp, vertical = 11.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(tint), contentAlignment = Alignment.Center) {
      Icon(icon, null, tint = Color.White, modifier = Modifier.size(21.dp))
    }
    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (info != null) {
          // ⓘ: what this setting does, in plain words.
          Icon(
            Icons.Rounded.Info, "About this setting",
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 6.dp).size(18.dp).clip(CircleShape).clickable { showInfo = true }
          )
        }
      }
      if (subtitle != null) {
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
      }
    }
    trailing()
  }
  if (showInfo && info != null) {
    androidx.compose.material3.AlertDialog(
      onDismissRequest = { showInfo = false },
      icon = { Icon(icon, null) },
      title = { Text(title) },
      text = { Text(info) },
      confirmButton = { androidx.compose.material3.TextButton(onClick = { showInfo = false }) { Text("Got it") } }
    )
  }
}

@Composable
private fun SToggle(key: String, icon: ImageVector, tint: Color, title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit, info: String?) {
  SLine(key, icon, tint, title, subtitle, info, onClick = { onChange(!checked) }) { Switch(checked = checked, onCheckedChange = onChange) }
}

@Composable
private fun ChoiceRow(labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
  Row(
    Modifier.padding(start = 62.dp, end = 14.dp, bottom = 10.dp).horizontalScroll(rememberScrollState())
      .clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).padding(3.dp)
  ) {
    labels.forEachIndexed { i, l -> Choice(l, selected == i) { onPick(i) } }
  }
}

// ---------------- Experimental Lab ----------------

private data class Power(val group: String, val emoji: String, val key: String, val isNew: Boolean = false)

/** Superpowers: small switches, big flex. Grouped, with filter chips; Quiet mode is new in 1.0 Aurora. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SuperpowersPage(
  quiet: Boolean,
  quietAsk: Boolean,
  quietLow: Boolean,
  breaks: Boolean,
  breakMins: Int,
  bedtime: Boolean,
  bedHour: Int,
  onImportSubscriptions: () -> Unit = {},
  onSetThemeStyle: (String) -> Unit = {},
  onOpenStudy: () -> Unit = {}
) {
  val X = com.example.core.ExtrasPrefs
  val studyOn by com.example.study.StudyPrefs.enabled.collectAsState()
  val audioPower by X.audioOnlyPower.collectAsState()
  val bgPlay by com.example.core.CorePrefs.backgroundPlay.collectAsState()
  val themesPower by X.extraThemes.collectAsState()
  val importPower by X.subsImport.collectAsState()
  val bingeOn by com.example.core.Bloom.bingeBuddy.collectAsState()
  com.example.player.SmartPause.init(androidx.compose.ui.platform.LocalContext.current)
  val smartOn by com.example.player.SmartPause.enabled.collectAsState()
  val themeStyle = com.example.ui.theme.LocalAppearanceSettings.current.themeStyle
  val colors = MaterialTheme.colorScheme
  // Superpowers by type: tap a tile to open its switches.
  data class Kind(val name: String, val emoji: String, val tint: Color, val on: Int, val total: Int, val names: String)
  val kinds =
    listOf(
      Kind("Playback", "play", Color(0xFF38BDF8), listOf(quiet, audioPower, bgPlay, smartOn).count { it }, 4, "Smart pause · Quiet mode · Audio only · Background play"),
      Kind("Library", "library", Color(0xFF34D399), listOf(importPower).count { it }, 1, "Import subscriptions"),
      Kind("Wellbeing", "well", Color(0xFFFBBF24), listOf(breaks, bedtime).count { it }, 2, "Break and bedtime reminders"),
      Kind("Learning", "study", Color(0xFF14B8A6), listOf(studyOn).count { it }, 1, if (com.example.core.Features.CLEAN_BOARD) "Study mode · Clean board" else "Study mode"),
      Kind("Binge Buddy", "binge", Color(0xFF3B82F6), listOf(bingeOn).count { it }, 1, "Whole series in order, next episode always ready")
    )
  var group by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
  androidx.activity.compose.BackHandler(enabled = group != null) { group = null }
  if (group == null) {
    Text(
      "Features still being tested. Switch any of them on or off at any time.",
      style = MaterialTheme.typography.bodyMedium,
      color = colors.onSurfaceVariant,
      modifier = Modifier.padding(start = 4.dp)
    )
    kinds.chunked(2).forEach { pair ->
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        pair.forEach { k ->
          com.example.ui.theme.PlexoSurfaceCard(cornerRadius = 22.dp, modifier = Modifier.weight(1f).height(150.dp), onClick = { group = k.name }) {
            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(k.tint.copy(alpha = 0.22f), Color.Transparent)))) {
              Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(k.tint.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                  Icon(labIcon(k.emoji), null, tint = k.tint, modifier = Modifier.size(24.dp))
                }
                Column {
                  Text(k.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.onSurface, maxLines = 1)
                  Text("${k.on} of ${k.total} on", style = MaterialTheme.typography.labelMedium, color = k.tint)
                  Text(k.names, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
              }
            }
          }
        }
        if (pair.size == 1) Spacer(Modifier.weight(1f))
      }
    }
  } else {
    Row(
      Modifier.clip(RoundedCornerShape(50)).clickable { group = null }.padding(horizontal = 6.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = colors.primary, modifier = Modifier.size(20.dp))
      Text("  All experimental features", style = MaterialTheme.typography.labelLarge, color = colors.primary)
    }
    val k = kinds.first { it.name == group }
    Text(k.name, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = colors.onSurface, modifier = Modifier.padding(start = 4.dp))
  }
  fun shows(g: String) = group == g

  if (shows("Binge Buddy")) com.example.ui.binge.BingeSettings()

  if (shows("Learning")) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val focusOn by com.example.study.StudyPrefs.focus.collectAsState()
    val cleanOn by com.example.study.StudyPrefs.cleanBoard.collectAsState()
    val look by com.example.study.StudyPrefs.boardLook.collectAsState()
    val catcherOn by com.example.study.StudyPrefs.boardCatcher.collectAsState()
    val modelState by com.example.study.CleanBoardModel.state.collectAsState()
    PowerCard("🎓", "Study mode", "Lectures that teach. Memes stay outside.", studyOn,
      { com.example.study.StudyPrefs.setEnabled(it) }, isNew = true, key = "study",
      info = "Finds the right lectures for your country, class and board, or for a competitive exam (JEE, NEET, UPSC, SSC, banking and more). YouTube doesn't label class or teacher country, so Cinora works it out from clues and scores results on your phone: no extra servers. Results come in groups (full courses, chapter lectures, quick revision), with badges like \"Class 10\" or \"Hindi\". Open it with the 🎓 button next to search. Also: Follow course (new lectures arrive in your Library), Focus mode, progress tracking and timestamp notes.") {
      if (studyOn) {
        FlowRowButtons(listOf("Open Study mode" to onOpenStudy))
        var showStudySettings by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        Row(
          Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.onSurface.copy(alpha = 0.06f)).clickable { showStudySettings = !showStudySettings }.padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text("Study mode settings", style = MaterialTheme.typography.titleSmall, color = colors.onSurface, modifier = Modifier.weight(1f))
          Icon(if (showStudySettings) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null, tint = colors.onSurfaceVariant)
        }
        if (showStudySettings) {
          val sw by com.example.study.StudyFeatures.on.collectAsState()
          com.example.study.StudyFeatures.groups.forEach { g ->
            Text(g, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = colors.primary, modifier = Modifier.padding(top = 8.dp))
            if (g == com.example.study.StudyFeatures.FOCUS) {
              TogetherSwitchRow("Focus mode", "Lectures hide recommendations and comments",
                "Lectures opened from Study mode show only notes and the lecture itself. Tap 🎓 → Show comments and more to see everything for one video.",
                focusOn) { com.example.study.StudyPrefs.setFocus(it) }
            }
            com.example.study.StudyFeatures.all.filter { it.group == g }.forEach { x ->
              TogetherSwitchRow(x.title, x.sub, x.info, sw[x.key] ?: x.default) { com.example.study.StudyFeatures.set(x.key, it) }
            }
            if (g == com.example.study.StudyFeatures.NOTES && com.example.core.Features.CLEAN_BOARD) Text("Clean board and Board catcher have their own card below.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
          }
        }
      }
    }
    if (studyOn && com.example.core.Features.CLEAN_BOARD) {
      PowerCard("🪄", "Clean board", "Teacher in the way? Not any more.", cleanOn,
        { on ->
          com.example.study.StudyPrefs.setCleanBoard(on)
          if (on) scope.launch { com.example.study.CleanBoardModel.ensure(ctx.applicationContext) }
        }, isNew = true, key = "cleanboard",
        info = "A tiny on-phone person-finding model (under 1 MB, downloaded the first time you switch this on) spots the teacher. Cinora remembers every part of the board it has seen and patches the teacher's spot with it. Works best with a still camera; the memory resets when the camera zooms or moves, and writing hidden behind the teacher appears once they step aside. Runs only while switched on, about 4 frames a second, to save battery. In the player: 🪄 changes the look, 📸 saves the board.") {
        if (cleanOn) {
          Text(
            when (val st = modelState) {
              is com.example.study.CleanBoardModel.State.Ready -> "Model ready on this phone."
              is com.example.study.CleanBoardModel.State.Downloading -> "Downloading the model (under 1 MB)…"
              is com.example.study.CleanBoardModel.State.Failed -> "Model download failed (${st.why}). Using the simpler motion mode for now."
              else -> "The model downloads the first time a lecture plays."
            },
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
          )
          Row(Modifier.horizontalScroll(rememberScrollState()).clip(RoundedCornerShape(50)).background(colors.onSurface.copy(alpha = 0.08f)).padding(3.dp)) {
            listOf("ghost" to "👻 Ghost teacher", "invisible" to "🫥 Invisible teacher", "peek" to "🖼️ Board peek").forEach { (k, l) ->
              Choice(l, look == k) { com.example.study.StudyPrefs.setBoardLook(k) }
            }
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
              Text("📸 Board catcher", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
              Text("Saves a clean board each time it fills up, just before it's wiped", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Switch(checked = catcherOn, onCheckedChange = { com.example.study.StudyPrefs.setBoardCatcher(it) })
          }
        }
      }
    }
  }
  if (shows("Playback")) com.example.player.SmartPauseSettings()
  if (shows("Playback")) {
    PowerCard("🤫", "Quiet mode", "Watch without sound: captions or lyrics float over the video", quiet, { X.setQuietMode(it) }, isNew = true, key = "quiet",
      info = "The video plays muted (or very low) and its captions float over the picture: no dark box in full screen, at most two lines at a time, and sound notes like [music] in the middle. Uses the video's own or YouTube's auto captions; music videos without captions show lyrics. Also available from a button in the player.") {
      if (quiet) {
        Text("Sound while on", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        Row(Modifier.clip(RoundedCornerShape(50)).background(colors.onSurface.copy(alpha = 0.08f)).padding(3.dp)) {
          Choice("Muted", !quietLow) { X.setQuietVeryLow(false) }
          Choice("Very low", quietLow) { X.setQuietVeryLow(true) }
        }
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Ask when I turn the volume to zero", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = quietAsk, onCheckedChange = { X.setQuietAsk(it) })
      }
      val autoOff by X.quietAutoOff.collectAsState()
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Turn off when I raise the volume", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = autoOff, onCheckedChange = { X.setQuietAutoOff(it) })
      }
    }
  }
  if (shows("Playback")) {
    PowerCard("🎧", "Audio only", "A player button that plays only the sound, to save data and battery", audioPower,
      { X.setAudioOnlyPower(it); if (!it) com.example.player.AudioOnly.set(false) }, isNew = true, key = "audioonly",
      info = "Tap the headphones button in the player and only the sound stream is fetched: no picture, far less data, and it keeps playing in the background like a music app. It stays on for the next videos until you tap it again.")
    PowerCard("🔊", "Background play", "Keeps playing with the app closed or the screen off", bgPlay,
      { com.example.core.CorePrefs.setBackgroundPlay(it) }, isNew = true, key = "bgplay",
      info = "Sound carries on when you leave the app or lock the phone, with play, pause and skip in the notification. Turn off to pause instead.")
  }
  if (shows("Library")) {
    PowerCard("📥", "Import subscriptions", "From YouTube (Google Takeout) or NewPipe. No sign-in", importPower,
      { X.setSubsImport(it) }, isNew = true, key = "importsubs",
      info = "YouTube: at takeout.google.com choose only \"YouTube and YouTube Music\" → subscriptions, download, then pick subscriptions.csv (or the whole .zip). NewPipe: Subscriptions → ⋮ → Export to a file, then pick the .json. Your Google account is never used.") {
      if (importPower) FlowRowButtons(listOf("Choose file" to onImportSubscriptions))
    }
  }
  if (shows("Appearance")) {
    PowerCard("🖤", "Extra themes", "Adds Flat dark and Pure black (AMOLED) to Appearance", themesPower,
      { on -> X.setExtraThemes(on); if (!on && (themeStyle == "flat" || themeStyle == "black")) onSetThemeStyle("dark") }, isNew = true, key = "themes",
      info = "Flat dark: plain dark surfaces with no glow behind the app. Pure black: true #000 for AMOLED screens, deepest blacks and a little battery saved.") {
      if (themesPower) {
        val styles = listOf("light", "dark", "flat", "black")
        Row(Modifier.horizontalScroll(rememberScrollState()).clip(RoundedCornerShape(50)).background(colors.onSurface.copy(alpha = 0.08f)).padding(3.dp)) {
          listOf("Light", "Dark", "Flat dark", "Pure black").forEachIndexed { i, l -> Choice(l, themeStyle == styles[i]) { onSetThemeStyle(styles[i]) } }
        }
      }
    }
  }
  if (shows("Wellbeing")) {
    PowerCard("☕", "Break reminder", "A reminder after a set amount of watch time", breaks, { X.setBreakReminder(it) }, key = "breaks", info = null) {
      if (breaks) {
        Row(Modifier.clip(RoundedCornerShape(50)).background(colors.onSurface.copy(alpha = 0.08f)).padding(3.dp)) {
          listOf(30, 60, 90, 120).forEach { m -> Choice(if (m < 60) "$m min" else "${m / 60}${if (m % 60 != 0) ".5" else ""} h", breakMins == m) { X.setBreakMinutes(m) } }
        }
      }
    }
    PowerCard("🌙", "Bedtime reminder", "A reminder when you watch past a set time", bedtime, { X.setBedtimeReminder(it) }, key = "bedtime", info = null) {
      if (bedtime) {
        Row(Modifier.horizontalScroll(rememberScrollState()).clip(RoundedCornerShape(50)).background(colors.onSurface.copy(alpha = 0.08f)).padding(3.dp)) {
          listOf(21, 22, 23, 0, 1).forEach { h -> Choice(if (h == 0) "12 am" else if (h < 12) "$h am" else "${h - 12} pm", bedHour == h) { X.setBedtimeHour(h) } }
        }
      }
    }
  }
  if (group == null) Text(
    "More experimental features will arrive in later updates.",
    style = MaterialTheme.typography.bodySmall,
    color = colors.onSurfaceVariant,
    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
  )
}

@Composable
private fun FlowRowButtons(buttons: List<Pair<String, () -> Unit>>) {
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    buttons.forEach { (label, action) ->
      Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier =
          Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
            .clickable(onClick = action).padding(horizontal = 14.dp, vertical = 8.dp)
      )
    }
  }
}

/** One Superpower: emoji, name, one-line description, switch, ⓘ, optional extras underneath. */
@Composable
private fun PowerCard(
  emoji: String,
  title: String,
  description: String,
  checked: Boolean?,
  onChange: ((Boolean) -> Unit)?,
  key: String,
  info: String?,
  isNew: Boolean = false,
  extra: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {}
) {
  val colors = MaterialTheme.colorScheme
  var showInfo by remember { mutableStateOf(false) }
  PlexoSurfaceCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth().searchTarget(key)) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        val (ic, tint) = labCardIcon(emoji)
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tint), contentAlignment = Alignment.Center) {
          Icon(ic, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.onSurface)
            if (isNew) {
              Text(
                "NEW",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.Black,
                modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(50)).background(Color(0xFFFFD60A)).padding(horizontal = 7.dp, vertical = 2.dp)
              )
            }
            if (info != null) {
              Icon(
                Icons.Rounded.Info, "About this feature",
                tint = colors.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(start = 6.dp).size(18.dp).clip(CircleShape).clickable { showInfo = true }
              )
            }
          }
          Text(description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        if (checked != null && onChange != null) Switch(checked = checked, onCheckedChange = onChange)
      }
      extra()
    }
  }
  if (showInfo && info != null) {
    androidx.compose.material3.AlertDialog(
      onDismissRequest = { showInfo = false },
      title = { Text(title) },
      text = { Text(info) },
      confirmButton = { androidx.compose.material3.TextButton(onClick = { showInfo = false }) { Text("Got it") } }
    )
  }
}

// ---------------- Pages for later updates (shown only once released) ----------------

@Composable
private fun LegacyShorts(
  shortsEnabled: Boolean, onSetShortsEnabled: (Boolean) -> Unit,
  shortsPreload: Int, onSetShortsPreload: (Int) -> Unit,
  shortsSwipeDownloads: Boolean, onSetShortsSwipeDownloads: (Boolean) -> Unit,
  shortsBackground: Boolean, onSetShortsBackground: (Boolean) -> Unit
) {
  val orange = Color(0xFFFF9500)
  Section("Shorts") {
    Toggle(Icons.Rounded.Bolt, orange, "Shorts tab", "Show Shorts in the bottom bar", shortsEnabled, onSetShortsEnabled)
    Divide()
    Line(Icons.Rounded.Speed, orange, "Preload ahead", "Upcoming Shorts made ready in advance") {
      Row(
        modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        verticalAlignment = Alignment.CenterVertically
      ) {
        StepButton("−") { onSetShortsPreload(shortsPreload - 1) }
        Text("$shortsPreload", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 6.dp))
        StepButton("+") { onSetShortsPreload(shortsPreload + 1) }
      }
    }
    Divide()
    Line(Icons.Rounded.SwipeRight, orange, "Swipe right", "What swiping a Short to the right does") {
      Row(Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).padding(3.dp)) {
        Choice("Save", !shortsSwipeDownloads) { onSetShortsSwipeDownloads(false) }
        Choice("Download", shortsSwipeDownloads) { onSetShortsSwipeDownloads(true) }
      }
    }
    Divide()
    Toggle(Icons.Rounded.PlaylistPlay, orange, "Play in background", "Keep a Short playing after you leave the app", shortsBackground, onSetShortsBackground)
  }
}

@Composable
private fun LegacyDownloads(
  wifiOnlyDownloads: Boolean,
  onSetWifiOnly: (Boolean) -> Unit,
  ds: com.example.data.DownloadSettings,
  onSetDownloadSettings: (com.example.data.DownloadSettings) -> Unit
) {
  val green = Color(0xFF34C759)
  Section("Downloads") {
    Toggle(Icons.Rounded.Wifi, green, "Wi-Fi only", "Never download on mobile data", wifiOnlyDownloads, onSetWifiOnly)
    Divide()
    Line(Icons.Rounded.Speed, green, "Speed limit", if (ds.speedLimitKbps == 0) "Off · full speed" else "Max " + speedLabel(ds.speedLimitKbps)) {}
    Row(
      Modifier.padding(start = 62.dp, end = 14.dp, bottom = 10.dp).horizontalScroll(rememberScrollState())
        .clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).padding(3.dp)
    ) {
      listOf(0, 512, 1024, 2048, 5120, 10240).forEach { k ->
        Choice(if (k == 0) "Off" else speedLabel(k), ds.speedLimitKbps == k) { onSetDownloadSettings(ds.copy(speedLimitKbps = k)) }
      }
    }
    Divide()
    Line(Icons.Rounded.Layers, green, "Connections per download", "More parts at once = faster on most servers") {
      Row(
        modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        verticalAlignment = Alignment.CenterVertically
      ) {
        StepButton("−") { onSetDownloadSettings(ds.copy(connectionsPerDownload = (ds.connectionsPerDownload - 1).coerceAtLeast(1))) }
        Text("${ds.connectionsPerDownload}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 6.dp))
        StepButton("+") { onSetDownloadSettings(ds.copy(connectionsPerDownload = (ds.connectionsPerDownload + 1).coerceAtMost(32))) }
      }
    }
    if (ds.youtubeFullThrottle) {
      YoutubeThrottleWarning(
        Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
        onFix = { onSetDownloadSettings(ds.copy(connectionsPerDownload = com.example.data.DownloadSettings.YOUTUBE_SAFE_CONNECTIONS)) }
      )
    }
    Divide()
    Line(Icons.Rounded.Bolt, green, "Downloads at once", "Videos downloading at the same time") {
      Row(
        modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        verticalAlignment = Alignment.CenterVertically
      ) {
        StepButton("−") { onSetDownloadSettings(ds.copy(maxConcurrent = (ds.maxConcurrent - 1).coerceAtLeast(1))) }
        Text("${ds.maxConcurrent}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 6.dp))
        StepButton("+") { onSetDownloadSettings(ds.copy(maxConcurrent = (ds.maxConcurrent + 1).coerceAtMost(5))) }
      }
    }
    Divide()
    Toggle(Icons.Rounded.PhotoLibrary, green, "Save to Gallery when done", "Copies each finished download to Movies/Cinora", ds.autoSaveToGallery) {
      onSetDownloadSettings(ds.copy(autoSaveToGallery = it))
    }
  }
}

@Composable
private fun LegacyTogether(
  togetherEnabled: Boolean,
  onSetTogetherEnabled: (Boolean) -> Unit,
  togetherRoom: com.example.together.TogetherRoom?,
  onOpenTogether: () -> Unit,
  onLeaveTogether: () -> Unit
) {
  val pink = Color(0xFFFF4D8D)
  Section("Together mode") {
    Toggle(Icons.Rounded.Groups, pink, "Together mode", "Watch in sync with your partner, friends or family", togetherEnabled, onSetTogetherEnabled)
    if (togetherEnabled) {
      Divide()
      if (togetherRoom == null) {
        Line(Icons.Rounded.PlayCircle, pink, "Start or join a room", "Couple, Friends or Family, with a code to share", onClick = onOpenTogether) { Chevron() }
      } else {
        Line(Icons.Rounded.Groups, pink, "Room ${togetherRoom.code}", "${togetherRoom.mode} · ${togetherRoom.people} here", onClick = onOpenTogether) { Chevron() }
        Divide()
        Line(Icons.Rounded.DeleteSweep, pink, "Leave room", "Exit this room on this phone", onClick = onLeaveTogether) { Chevron() }
      }
    }
  }
  if (!togetherEnabled) return
  val on by com.example.together.TogetherPrefs.on.collectAsState()
  com.example.together.TogetherPrefs.groups.forEach { group ->
    Section(group) {
      val rows = com.example.together.TogetherPrefs.all.filter { it.group == group }
      rows.forEachIndexed { i, sw ->
        if (i > 0) Divide()
        TogetherSwitchRow(sw.title, sw.sub, sw.info, on[sw.key] ?: sw.default) { com.example.together.TogetherPrefs.set(sw.key, it) }
      }
    }
  }
  val memories by com.example.together.TogetherHistory.items.collectAsState()
  var confirmClear by remember { mutableStateOf(false) }
  Section("🔒 Privacy") {
    Line(Icons.Rounded.Lock, pink, "Encrypted, no accounts", "Messages, voice and sync are encrypted with a key made from the room code. The relay only passes on scrambled data.") {}
    Divide()
    Line(Icons.Rounded.Mic, pink, "Microphone", "Asked for only the first time you hold the talk button. Nothing is recorded otherwise.") {}
    Divide()
    Line(Icons.Rounded.DeleteSweep, pink, "Clear Memory lane", if (memories.isEmpty()) "Nothing saved" else "${memories.size} videos saved on this phone", onClick = { if (memories.isNotEmpty()) confirmClear = true }) { Chevron() }
  }
  if (confirmClear) {
    androidx.compose.material3.AlertDialog(
      onDismissRequest = { confirmClear = false },
      title = { Text("Clear Memory lane?") },
      text = { Text("This removes the list of videos you watched together from this phone.") },
      confirmButton = { androidx.compose.material3.TextButton(onClick = { com.example.together.TogetherHistory.clear(); confirmClear = false }) { Text("Clear") } },
      dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
    )
  }
}

/** Volume and brightness look: live previews of every style. */
@Composable
private fun HudStylePicker(onOpenPacks: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val style by com.example.ui.components.HudStyle.style.collectAsState()
  val haptics by com.example.ui.components.HudStyle.haptics.collectAsState()
  Section("Volume and brightness look") {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("Shown while you swipe on the video: left side for brightness, right side for volume.",
        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
      // Built-in styles, then styles from downloaded packs (1.3 Dopamine).
      val installedPacks by com.example.core.packs.Packs.installed.collectAsState()
      val all = remember(installedPacks) {
        com.example.ui.components.HudStyle.styles + com.example.core.packs.Packs.sliderStyles().map { (k, d) -> Triple(k, d.name, d.sub) }
      }
      androidx.compose.foundation.lazy.LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        items(all.size) { i ->
          val (key, name, sub) = all[i]
          val on = key == style
          Column(
            Modifier.width(150.dp).clip(RoundedCornerShape(18.dp))
              .border(if (on) 2.dp else 1.dp, if (on) colors.primary else colors.onSurface.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
              .clickable { com.example.ui.components.HudStyle.setStyle(key) }
          ) {
            Box(
              Modifier.fillMaxWidth().aspectRatio(16f / 10f)
                .background(Brush.linearGradient(listOf(Color(0xFF26324A), Color(0xFF0B0D12), Color(0xFF3A2A3E))))
            ) {
              if (key == "classic") {
                Text("Volume 62%", color = Color.White, style = MaterialTheme.typography.labelMedium,
                  modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 10.dp, vertical = 5.dp))
              } else com.example.ui.components.GestureHudPreview(key, Modifier.fillMaxSize())
            }
            Column(Modifier.padding(10.dp)) {
              Text(name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = if (on) colors.primary else colors.onSurface)
              Text(sub, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2)
            }
          }
        }
        item {
          // Opens the pack store.
          Column(
            Modifier.width(150.dp).clip(RoundedCornerShape(18.dp))
              .border(1.dp, colors.primary.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
              .clickable(onClick = onOpenPacks)
          ) {
            Box(
              Modifier.fillMaxWidth().aspectRatio(16f / 10f)
                .background(Brush.linearGradient(listOf(Color(0xFFFF8A3D).copy(alpha = 0.35f), Color(0xFF0B0D12), Color(0xFF9B5CFF).copy(alpha = 0.35f)))),
              contentAlignment = Alignment.Center
            ) {
              Icon(Icons.Rounded.Download, null, tint = Color.White, modifier = Modifier.size(30.dp))
            }
            Column(Modifier.padding(10.dp)) {
              Text("More looks", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = colors.primary)
              Text("Get packs like the Anime pack", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2)
            }
          }
        }
      }
      Row(Modifier.fillMaxWidth().clickable { com.example.ui.components.HudStyle.setHaptics(!haptics) }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text("Soft tick every 10%", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
          Text("A light vibration as the level passes each step", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Switch(checked = haptics, onCheckedChange = { com.example.ui.components.HudStyle.setHaptics(it) })
      }
    }
  }
}

/** One Together mode switch with its ⓘ explanation. */
@Composable
private fun TogetherSwitchRow(title: String, sub: String, info: String, checked: Boolean, onChange: (Boolean) -> Unit) {
  val colors = MaterialTheme.colorScheme
  var showInfo by remember { mutableStateOf(false) }
  Row(
    Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(Modifier.weight(1f)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
        Icon(
          Icons.Rounded.Info, "About this feature",
          tint = colors.onSurfaceVariant.copy(alpha = 0.7f),
          modifier = Modifier.padding(start = 6.dp).size(18.dp).clip(CircleShape).clickable { showInfo = true }
        )
      }
      Text(sub, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
    Switch(checked = checked, onCheckedChange = onChange)
  }
  if (showInfo) {
    androidx.compose.material3.AlertDialog(
      onDismissRequest = { showInfo = false },
      title = { Text(title) },
      text = { Text(info) },
      confirmButton = { androidx.compose.material3.TextButton(onClick = { showInfo = false }) { Text("Got it") } }
    )
  }
}

/** Icons for the Experimental Lab sections. */
private fun labIcon(key: String): ImageVector =
  when (key) {
    "play" -> Icons.Rounded.PlayCircle
    "recs" -> Icons.Rounded.Psychology
    "library" -> Icons.Rounded.VideoLibrary
    "look" -> Icons.Rounded.Palette
    "study" -> Icons.Rounded.School
    "binge" -> Icons.Rounded.VideoLibrary
    else -> Icons.Rounded.SelfImprovement
  }

/** Icon tile for each Experimental Lab card (the cards are keyed by their old emoji). */
private fun labCardIcon(key: String): Pair<ImageVector, Color> =
  when (key) {
    "🤫" -> Icons.Rounded.ClosedCaption to Color(0xFFEC4899)
    "🎧" -> Icons.Rounded.Headphones to Color(0xFF3B82F6)
    "🔊" -> Icons.Rounded.PlayCircle to Color(0xFF0EA5E9)
    "📥" -> Icons.Rounded.FileDownload to Color(0xFF22C55E)
    "🖤" -> Icons.Rounded.DarkMode to Color(0xFF6366F1)
    "🧠" -> Icons.Rounded.Psychology to Color(0xFF8B5CF6)
    "🚫" -> Icons.Rounded.Block to Color(0xFFEF4444)
    "☕" -> Icons.Rounded.Timer to Color(0xFFF59E0B)
    "🌙" -> Icons.Rounded.Bedtime to Color(0xFF4F46E5)
    "🎓" -> Icons.Rounded.School to Color(0xFF14B8A6)
    "🪄" -> Icons.Rounded.AutoFixHigh to Color(0xFFA855F7)
    else -> Icons.Rounded.Science to Color(0xFF64748B)
  }


/** Smart downloads (1.3): new videos from subscriptions download by themselves. */
@Composable
private fun SmartDownloadsSection() {
  val context = androidx.compose.ui.platform.LocalContext.current
  androidx.compose.runtime.LaunchedEffect(Unit) { com.example.data.SmartDownloads.init(context) }
  val s by com.example.data.SmartDownloads.settings.collectAsState()
  val green = Color(0xFF34C759)
  fun set(n: com.example.data.SmartDownloads.Settings) = com.example.data.SmartDownloads.update(context, n)
  Section("Smart downloads") {
    SToggle("smartdl", Icons.Rounded.Download, green, "Smart downloads", "New videos from your subscriptions download by themselves", s.enabled, { set(s.copy(enabled = it)) },
      "Every few hours Cinora checks your subscribed channels and downloads up to two new videos from each, so they're ready offline. It starts from the next new video, not older ones. Downloads continue by themselves if the connection drops.")
    if (s.enabled) {
      Divide()
      SLine("smartdl_data", Icons.Rounded.NetworkCell, green, "On mobile data", if (s.mobileMb <= 0) "Wi-Fi only" else "Up to ${if (s.mobileMb >= 1000) "${s.mobileMb / 1000} GB" else "${s.mobileMb} MB"} a day", null, onClick = null) {}
      val limits = listOf(0, 100, 300, 1000)
      ChoiceRow(listOf("Wi-Fi only", "100 MB", "300 MB", "1 GB"), limits.indexOf(s.mobileMb).coerceAtLeast(0)) { set(s.copy(mobileMb = limits[it])) }
      Divide()
      SLine("smartdl_q", Icons.Rounded.HighQuality, green, "Quality", "${s.quality}p", null, onClick = null) {}
      val qs = listOf(360, 480, 720)
      ChoiceRow(listOf("360p", "480p", "720p"), qs.indexOf(s.quality).coerceAtLeast(1)) { set(s.copy(quality = qs[it])) }
      Divide()
      SLine("smartdl_keep", Icons.Rounded.AutoDelete, green, "Keep for", "${s.keepDays} days, then removed", null, onClick = null) {}
      val ks = listOf(3, 7, 14)
      ChoiceRow(listOf("3 days", "7 days", "14 days"), ks.indexOf(s.keepDays).coerceAtLeast(1)) { set(s.copy(keepDays = ks[it])) }
    }
  }
}
