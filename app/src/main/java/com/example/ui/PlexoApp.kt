package com.example.ui

import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.example.ui.components.glassSource
import androidx.compose.runtime.collectAsState
import com.example.R
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Download
import androidx.compose.foundation.layout.height
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.size
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import kotlinx.coroutines.launch
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.player.PlayerMode
import com.example.ui.components.FlowBottomNavigationBar
import com.example.ui.components.FlowMiniPlayer
import com.example.ui.components.FlowSideNavigationRail
import androidx.compose.foundation.clickable
import com.example.ui.screens.ChannelScreen
import com.example.ui.screens.CustomWebsitePluginBuilderDialog
import com.example.ui.screens.ExploreAndSubsScreen
import com.example.ui.screens.HomeFeedScreen
import com.example.ui.screens.HeroHome
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.foundation.layout.statusBarsPadding
import com.example.ui.screens.LibraryHubScreen
import com.example.ui.screens.PluginApprovalDialog
import com.example.ui.screens.PluginLoginWebViewDialog
import com.example.ui.screens.PluginsHubScreen
import com.example.ui.screens.VideoPlayerOverlay
import com.example.ui.screens.WebsiteBrowserSnifferDialog
import com.example.ui.theme.MiniPlayerQuickAction
import com.example.ui.theme.PlayerBackdropStyle
import com.example.ui.theme.PlexoAmbientBackdrop
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.PlexoTheme

@Composable
fun PlexoApp(
  viewModel: PlexoViewModel,
  inPipMode: Boolean,
  onRequestPip: () -> Unit,
) {
  val appearance by viewModel.appearanceSettings.collectAsStateWithLifecycle()
  val downloadLive by viewModel.downloadLive.collectAsStateWithLifecycle()
  val seriesDownloadBusy by viewModel.seriesDownloadBusy.collectAsStateWithLifecycle()
  val downloadSettings by viewModel.downloadSettings.collectAsStateWithLifecycle()
  val siteCheckOn by viewModel.siteCheck.collectAsStateWithLifecycle()
  val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
  val pluginItems by viewModel.combinedFeedItems.collectAsStateWithLifecycle()
  val feedSources by viewModel.feedSources.collectAsStateWithLifecycle()
  val hiddenFeedSources by viewModel.hiddenFeedSources.collectAsStateWithLifecycle()
  val isLoadingMoreFeed by viewModel.isLoadingMoreFeed.collectAsStateWithLifecycle()
  val feedOnly by viewModel.homeFeedItems.collectAsStateWithLifecycle()
  // A mood chip or "I've got … minutes" shows its own videos (fetched for the choice).
  val picksActive by viewModel.picksActive.collectAsStateWithLifecycle()
  val pickItems by viewModel.pickItems.collectAsStateWithLifecycle()
  val pickLoading by viewModel.pickLoading.collectAsStateWithLifecycle()
  val homeFeedItems = if (picksActive) pickItems else feedOnly
  val isLoadingFeed by viewModel.isLoadingFeed.collectAsStateWithLifecycle()
  val isRefreshingFeed by viewModel.isRefreshingFeed.collectAsStateWithLifecycle()
  val smartRankingEnabled by viewModel.smartRankingEnabled.collectAsStateWithLifecycle()
  val history by viewModel.history.collectAsStateWithLifecycle()
  val continueWatching by viewModel.continueWatching.collectAsStateWithLifecycle()
  val favorites by viewModel.favorites.collectAsStateWithLifecycle()
  val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
  val subscribedFeedItems by viewModel.subscribedFeedItems.collectAsStateWithLifecycle()
  val subChannels by viewModel.subChannels.collectAsStateWithLifecycle()
  val isLoadingMoreResults by viewModel.isLoadingMoreResults.collectAsStateWithLifecycle()
  val scrollToTop by viewModel.scrollToTop.collectAsStateWithLifecycle()
  val subsLoading by viewModel.subsLoading.collectAsStateWithLifecycle()
  val playlists by viewModel.playlists.collectAsStateWithLifecycle()
  val allPlaylistEntries by viewModel.allPlaylistEntries.collectAsStateWithLifecycle()
  val allNotes by viewModel.allNotes.collectAsStateWithLifecycle()
  val downloads by viewModel.downloads.collectAsStateWithLifecycle()
  // Ask once for notification permission, so download progress can be shown (Android 13+).
  val notifAsk =
    androidx.activity.compose.rememberLauncherForActivityResult(
      androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) {}
  val ctxForNotif = androidx.compose.ui.platform.LocalContext.current
  LaunchedEffect(downloads.isNotEmpty()) {
    if (downloads.isNotEmpty() && android.os.Build.VERSION.SDK_INT >= 33 &&
      androidx.core.content.ContextCompat.checkSelfPermission(ctxForNotif, android.Manifest.permission.POST_NOTIFICATIONS) !=
      android.content.pm.PackageManager.PERMISSION_GRANTED
    ) {
      notifAsk.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
  }
  val libraryStatus by viewModel.libraryStatusMessage.collectAsStateWithLifecycle()
  val unifiedSearchResults by viewModel.unifiedSearchResults.collectAsStateWithLifecycle()
  val searchChannelCards by viewModel.searchChannelCards.collectAsStateWithLifecycle()
  val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
  val installedPlugins by viewModel.installedPlugins.collectAsStateWithLifecycle()
  val blockerStats by viewModel.blockerStats.collectAsStateWithLifecycle()
  val pendingManifest by viewModel.pendingInstallManifest.collectAsStateWithLifecycle()
  val pluginLoading by viewModel.pluginLoading.collectAsStateWithLifecycle()
  val pluginStatus by viewModel.pluginStatusMessage.collectAsStateWithLifecycle()
  val loginPlugin by viewModel.loginWebViewPlugin.collectAsStateWithLifecycle()
  val showCustomWebsiteBuilder by viewModel.showCustomWebsiteBuilder.collectAsStateWithLifecycle()
  val websiteBuilderTesting by viewModel.websiteBuilderTesting.collectAsStateWithLifecycle()
  val websiteBuilderTestPreview by viewModel.websiteBuilderTestPreview.collectAsStateWithLifecycle()
  val websiteBuilderTestError by viewModel.websiteBuilderTestError.collectAsStateWithLifecycle()
  val browserSnifferPlugin by viewModel.browserSnifferPlugin.collectAsStateWithLifecycle()
  val browserSnifferInitialUrl by viewModel.browserSnifferInitialUrl.collectAsStateWithLifecycle()
  val playerState by viewModel.playerUiState.collectAsStateWithLifecycle()
  // Opening a video closes the keyboard and lets go of the search box (no cursor handle left over the video).
  val rootFocus = androidx.compose.ui.platform.LocalFocusManager.current
  val rootKeyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
  LaunchedEffect(playerState.currentItem?.id, playerState.playerMode) {
    if (playerState.currentItem != null && playerState.playerMode == com.example.player.PlayerMode.VIDEO_FULL) {
      rootFocus.clearFocus(force = true)
      rootKeyboard?.hide()
    }
  }
  // Home autoplay stays quiet while the real player is open or playing.
  val autoplayBlocked = playerState.currentItem != null && (playerState.isPlaying || playerState.playerMode != com.example.player.PlayerMode.HIDDEN)
  LaunchedEffect(autoplayBlocked) { com.example.ui.components.HomeAutoplay.blocked.value = autoplayBlocked }
  val activePlayer by viewModel.playerManager.activePlayer.collectAsStateWithLifecycle()
  val showSearch by viewModel.showSearchBar.collectAsStateWithLifecycle()
  val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
  val submittedQuery by viewModel.submittedQuery.collectAsStateWithLifecycle()
  val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
  val searchSuggestions by viewModel.searchSuggestions.collectAsStateWithLifecycle()
  var libraryDownloadsTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
  // Study mode (Experimental Lab)
  val studyOn by com.example.study.StudyPrefs.enabled.collectAsStateWithLifecycle()
  val studyFocusPref by com.example.study.StudyPrefs.focus.collectAsStateWithLifecycle()
  val studyIds by viewModel.studyIds.collectAsStateWithLifecycle()
  val studyLoading by viewModel.studyLoading.collectAsStateWithLifecycle()
  val studyResults by viewModel.studyResults.collectAsStateWithLifecycle()
  val studyMessage by viewModel.studyMessage.collectAsStateWithLifecycle()
  val allNotesForStudy by viewModel.allNotes.collectAsStateWithLifecycle()
  var showStudy by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(studyOn) { if (!studyOn) showStudy = false }
  val openStudySignal by viewModel.openStudy.collectAsStateWithLifecycle()
  LaunchedEffect(openStudySignal) {
    if (openStudySignal != 0L && studyOn) {
      showStudy = true
      viewModel.playerManager.minimizeToMiniPlayer()
    }
  }
  val classicHome by viewModel.classicHome.collectAsStateWithLifecycle()
  val googleSubVideos by viewModel.googleSubVideos.collectAsStateWithLifecycle()
  val searchChannels by viewModel.searchChannels.collectAsStateWithLifecycle()
  val channelPage by viewModel.channelPage.collectAsStateWithLifecycle()
  val scriptErrors by viewModel.scriptErrors.collectAsStateWithLifecycle()
  val pipOnLeave by viewModel.pipOnLeave.collectAsStateWithLifecycle()
  // The Subs tab only exists once there is something in it.
  val floatingMini by viewModel.floatingMini.collectAsStateWithLifecycle()
  // Signed in with Google, the account's YouTube subscriptions count too.
  val hasSubs = subscriptions.isNotEmpty() || googleSubVideos.isNotEmpty()
  val shortsEnabled by viewModel.shortsEnabled.collectAsStateWithLifecycle()
  val shortsSwipe by viewModel.shortsSwipeAction.collectAsStateWithLifecycle()
  val shortsPreload by viewModel.shortsPreload.collectAsStateWithLifecycle()
  val shortsRefreshing by viewModel.shortsRefreshing.collectAsStateWithLifecycle()
  var shortsFullscreen by remember { mutableStateOf(false) }
  val homeChips by viewModel.homeChips.collectAsStateWithLifecycle()
  val ytSignedIn = installedPlugins.any { it.manifest.engineType == com.example.plugins.PluginEngineType.YOUTUBE && it.isGoogleSignedIn }
  LaunchedEffect(ytSignedIn) { if (!ytSignedIn && viewModel.selectedChip.value != null) viewModel.selectChip(null) }
  val selectedChip by viewModel.selectedChip.collectAsStateWithLifecycle()
  val chipItems by viewModel.chipItems.collectAsStateWithLifecycle()
  val chipLoading by viewModel.chipLoading.collectAsStateWithLifecycle()
  val shortsQuery by viewModel.shortsQuery.collectAsStateWithLifecycle()
  val togetherEnabled by viewModel.togetherEnabled.collectAsStateWithLifecycle()
  val togetherRoom by viewModel.togetherRoom.collectAsStateWithLifecycle()
  val togetherReaction by viewModel.togetherReaction.collectAsStateWithLifecycle()
  val togetherName by viewModel.togetherName.collectAsStateWithLifecycle()
  val togetherTalking by viewModel.togetherTalking.collectAsStateWithLifecycle()
  val togetherNotice by viewModel.togetherNotice.collectAsStateWithLifecycle()
  val togetherContext = androidx.compose.ui.platform.LocalContext.current
  LaunchedEffect(togetherNotice) {
    togetherNotice?.let {
      android.widget.Toast.makeText(togetherContext, it, android.widget.Toast.LENGTH_SHORT).show()
      viewModel.clearTogetherNotice()
    }
  }
  val togetherActions = remember(viewModel) {
    com.example.ui.screens.TogetherActions(
      setName = { viewModel.setTogetherName(it) },
      create = { mode -> viewModel.together.create(mode); viewModel.together.sendState(force = true) },
      join = { viewModel.together.join(it) },
      leave = { viewModel.together.leave() },
      sendChat = { viewModel.sendTogetherChat(it) },
      react = { viewModel.together.sendReaction(it) },
      setAnyone = { viewModel.together.setAnyoneCanControl(it) },
      heart = { viewModel.together.sendHeart() },
      sleep = { viewModel.together.setSleepTimer(it) },
      vote = { id, t -> viewModel.together.vote(id, t) },
      playVideo = { id, t -> viewModel.playTogetherVideo(id, t) },
      passRemote = { viewModel.together.passRemote(it) },
      startVoice = { viewModel.startTogetherVoice() },
      stopVoice = { walkie -> viewModel.stopTogetherVoice(walkie) },
      playVoiceNote = { viewModel.playVoiceNote(it) },
      togglePlay = { viewModel.playerManager.togglePlayPause() },
      pomodoro = { phase, min -> viewModel.together.startPomodoro(phase, min) }
    )
  }
  val togetherExtras = remember(viewModel) {
    com.example.ui.screens.TogetherExtraActions(
      ourListAdd = { id, t -> viewModel.together.ourListAdd(id, t) },
      ourListRemove = { viewModel.together.ourListRemove(it) },
      loveNote = { id, pos, text -> viewModel.together.loveNote(id, pos, text) },
      hold = { viewModel.together.hold(it) },
      holdDone = { viewModel.holdConnected() },
      groupQueueAdd = { id, t -> viewModel.together.groupQueueAdd(id, t) },
      setMovieNight = { viewModel.together.setMovieNight(it) }
    )
  }
  val reactionBursts = remember { androidx.compose.runtime.mutableStateListOf<Pair<String, Long>>() }
  LaunchedEffect(togetherReaction) {
    val r = togetherReaction ?: return@LaunchedEffect
    if (com.example.together.TogetherPrefs.isOn("silent")) {
      // Silent reactions: one small emoji, no shower.
      android.widget.Toast.makeText(togetherContext, r.first, android.widget.Toast.LENGTH_SHORT).show()
      return@LaunchedEffect
    }
    if (reactionBursts.none { b -> b.second == r.second }) reactionBursts.add(r)
  }
  val addonStore by viewModel.addonStore.collectAsStateWithLifecycle()
  val addonStoreState by viewModel.addonStoreState.collectAsStateWithLifecycle()
  val ambience by viewModel.ambience.collectAsStateWithLifecycle()
  // Looks (Settings) reads and changes the ambience from anywhere.
  LaunchedEffect(ambience.choice) {
    com.example.core.packs.Looks.ambienceChoice.value = ambience.choice
    com.example.core.packs.Looks.setAmbience = { c -> viewModel.updateAmbience { it.copy(choice = c) } }
  }
  var showAmbience by remember { mutableStateOf(false) }
  val ambiencePicker =
    androidx.activity.compose.rememberLauncherForActivityResult(
      androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.setCustomAmbience(uri) }
  val musicEngine by viewModel.musicEngine.collectAsStateWithLifecycle()
  val musicFx by viewModel.musicFx.collectAsStateWithLifecycle()
  var showTogether by remember { mutableStateOf(false) }
  val openTogetherTick by viewModel.openTogetherSheet.collectAsState()
  LaunchedEffect(openTogetherTick) { if (openTogetherTick > 0) showTogether = true }
  var showTelegram by remember { mutableStateOf(false) }
  val anime4kEnabled by com.example.player.Anime4K.enabled.collectAsStateWithLifecycle()
  var showTgPicker by remember { mutableStateOf(false) }
  val telegramUi by viewModel.telegramUi.collectAsStateWithLifecycle()
  val telegramChats by viewModel.telegramChats.collectAsStateWithLifecycle()
  var showMusicModes by remember { mutableStateOf(false) }
  val stackedCards by viewModel.stackedCards.collectAsStateWithLifecycle()
  val shortsBackground by viewModel.shortsBackground.collectAsStateWithLifecycle()
  val shortsList by viewModel.shorts.collectAsStateWithLifecycle()
  com.example.core.NavBar.init(androidx.compose.ui.platform.LocalContext.current)
  val navOrder by com.example.core.NavBar.order.collectAsState()
  val navHidden by com.example.core.NavBar.hidden.collectAsState()
  val navTabs =
    remember(hasSubs, shortsEnabled, navOrder, navHidden) {
      com.example.core.NavBar.arrange(
        FlowDestination.entries.filter {
          (it != FlowDestination.SUBSCRIPTIONS || (hasSubs && com.example.core.Features.SUBSCRIPTIONS)) &&
            (it != FlowDestination.SHORTS || shortsEnabled) &&
            (it != FlowDestination.LIBRARY || com.example.core.Features.LIBRARY) &&
            (it != FlowDestination.PLUGINS || com.example.core.Features.ADDONS)
        },
        navOrder, navHidden
      )
    }
  // A tab that isn't released yet can never stay open (e.g. from an old link).
  LaunchedEffect(navTabs, currentTab) {
    if (currentTab !in navTabs && currentTab != FlowDestination.SUBSCRIPTIONS) viewModel.selectTab(FlowDestination.HOME)
  }
  LaunchedEffect(currentTab) { com.example.core.CrashReporter.trail("Tab: ${currentTab.label}") }
  val liteMode by com.example.core.CorePrefs.liteMode.collectAsStateWithLifecycle()
  val backupServers by com.example.core.CorePrefs.backupServers.collectAsStateWithLifecycle()
  val addonsPaused by com.example.core.CorePrefs.addonsPaused.collectAsStateWithLifecycle()
  var aboutPage by remember { mutableStateOf<String?>(null) }
  val showAbout = aboutPage != null
  // First launch on a low-end phone: suggest Lite mode once.
  var showLiteSuggest by remember {
    mutableStateOf(com.example.core.DeviceProfile.isLowEnd && !com.example.core.CorePrefs.liteSuggested && !com.example.core.CorePrefs.liteMode.value)
  }
  val instantStart by com.example.core.CorePrefs.instantStart.collectAsStateWithLifecycle()
  val ambientFill by com.example.core.CorePrefs.ambientFill.collectAsStateWithLifecycle()
  val ambientStrength by com.example.core.CorePrefs.ambientStrength.collectAsStateWithLifecycle()
  LaunchedEffect(showAbout) { if (showAbout) com.example.core.CrashReporter.trail("About") }
  val pendingCrash by com.example.core.CrashReporter.pending.collectAsStateWithLifecycle()
  val offerSafeMode by com.example.core.CrashReporter.offerSafeMode.collectAsStateWithLifecycle()
  val updateAnnounce by com.example.core.UpdateChecker.announce.collectAsStateWithLifecycle()
  LaunchedEffect(shortsEnabled, currentTab) {
    if (!shortsEnabled && currentTab == FlowDestination.SHORTS) viewModel.selectTab(FlowDestination.HOME)
  }
  LaunchedEffect(hasSubs, currentTab) {
    if (!hasSubs && currentTab == FlowDestination.SUBSCRIPTIONS) {
      kotlinx.coroutines.delay(900)
      viewModel.selectTab(FlowDestination.HOME)
    }
  }
  // Never let the screen sleep while a video is playing.
  val keepOnView = androidx.compose.ui.platform.LocalView.current
  androidx.compose.runtime.DisposableEffect(playerState.isPlaying) {
    keepOnView.keepScreenOn = playerState.isPlaying
    onDispose { keepOnView.keepScreenOn = false }
  }

  val backupExporter =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
      if (uri != null) viewModel.exportBackupToUri(uri)
    }

  val ctxFiles = androidx.compose.ui.platform.LocalContext.current
  val localFilePicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null) viewModel.playLocalFile(uri)
    }
  val tasteExporter =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
      if (uri != null) runCatching {
        ctxFiles.contentResolver.openOutputStream(uri)?.use { it.write(com.example.reco.Reco.exportJson().toByteArray()) }
        android.widget.Toast.makeText(ctxFiles, "Recommendations saved to the file", android.widget.Toast.LENGTH_SHORT).show()
      }
    }
  val tasteImporter =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null) {
        val ok = runCatching {
          val text = ctxFiles.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
          com.example.reco.Reco.importJson(text, com.example.ui.reco.RecoImportMode.replace)
        }.getOrDefault(false)
        android.widget.Toast.makeText(ctxFiles, if (ok) (if (com.example.ui.reco.RecoImportMode.replace) "Recommendations replaced from the file" else "Recommendations merged from the file") else "That file isn't a Cinora recommendations file", android.widget.Toast.LENGTH_SHORT).show()
      }
    }

  // Quiet mode 🤫: muted (or very low) with captions on, for every video while it's switched on.
  val quietOn by com.example.core.ExtrasPrefs.quietMode.collectAsStateWithLifecycle()
  val quietLow by com.example.core.ExtrasPrefs.quietVeryLow.collectAsStateWithLifecycle()
  LaunchedEffect(quietOn, quietLow, playerState.currentItem?.id, activePlayer) {
    viewModel.playerManager.applyQuiet(quietOn, quietLow)
  }

  // Take-a-break and bedtime reminders, counted while a video is actually playing.
  val breakOn by com.example.core.ExtrasPrefs.breakReminder.collectAsStateWithLifecycle()
  val breakMinutes by com.example.core.ExtrasPrefs.breakMinutes.collectAsStateWithLifecycle()
  val bedtimeOn by com.example.core.ExtrasPrefs.bedtimeReminder.collectAsStateWithLifecycle()
  val bedtimeHour by com.example.core.ExtrasPrefs.bedtimeHour.collectAsStateWithLifecycle()
  var reminder by remember { mutableStateOf<String?>(null) }
  var watchedSeconds by remember { mutableStateOf(0) }
  var bedtimeShownOn by remember { mutableStateOf(-1) }
  LaunchedEffect(playerState.isPlaying, breakOn, bedtimeOn) {
    while (playerState.isPlaying && (breakOn || bedtimeOn)) {
      kotlinx.coroutines.delay(10_000)
      watchedSeconds += 10
      if (breakOn && watchedSeconds >= breakMinutes * 60 && reminder == null) {
        reminder = "You've been watching for ${if (breakMinutes < 60) "$breakMinutes minutes" else "${breakMinutes / 60}${if (breakMinutes % 60 != 0) ".5" else ""} hours"}. How about a short break?"
        watchedSeconds = 0
      }
      if (bedtimeOn && reminder == null) {
        val cal = java.util.Calendar.getInstance()
        val h = cal.get(java.util.Calendar.HOUR_OF_DAY)
        val late = if (bedtimeHour >= 12) (h >= bedtimeHour || h < 5) else (h in bedtimeHour until 5)
        val day = cal.get(java.util.Calendar.DAY_OF_YEAR) - (if (h < 5) 1 else 0)
        if (late && bedtimeShownOn != day) {
          bedtimeShownOn = day
          reminder = "It's getting late. Time to wind down for bed?"
        }
      }
    }
  }

  val subsImporter =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null) viewModel.importLibrary(uri)
    }
  val backupImporter =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null) viewModel.importBackupFromUri(uri)
    }

  PlexoTheme(appearanceSettings = appearance) {
    val colors = MaterialTheme.colorScheme
    // Queue (from the mini player), with Radio mode.
    val queueOpen by com.example.ui.components.QueueSheetState.open.collectAsState()
    val radioOn by viewModel.radioOn.collectAsState()
    if (queueOpen) com.example.ui.components.QueueSheet(viewModel.playerManager, radioOn, onStopRadio = { viewModel.stopRadio() })
    // Cinora Wrapped.
    // Shown as a full-screen window on top of everything (it used to open hidden behind the app).
    if (com.example.ui.components.WrappedState.open.collectAsState().value) {
      androidx.compose.ui.window.Dialog(
        onDismissRequest = { com.example.ui.components.WrappedState.open.value = false },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
      ) {
        com.example.ui.components.WrappedScreen(viewModel.history.collectAsState().value, onClose = { com.example.ui.components.WrappedState.open.value = false })
      }
    }
    // Binge Buddy dialogs, and the quality picker every download asks first.
    com.example.ui.binge.BingeDialogs(viewModel)
    // Smart pause: pauses when you look away from the full player, plays when you look back.
    run {
      val sp by viewModel.playerUiState.collectAsStateWithLifecycle()
      com.example.player.SmartPauseWatcher(
        active = sp.currentItem != null && sp.playerMode == com.example.player.PlayerMode.VIDEO_FULL && !inPipMode,
        isPlaying = sp.isPlaying,
        onPause = { viewModel.playerManager.pauseIfPlaying() },
        onResume = {
          viewModel.playerManager.seekBy(-com.example.player.SmartPause.REWIND_MS)
          viewModel.playerManager.playIfPaused()
        }
      )
    }
    com.example.ui.components.DownloadAskHost()
    // Clip and share.
    viewModel.clipItem.collectAsState().value?.let { clipFor ->
      val pos = viewModel.playerUiState.collectAsState().value.let { if (it.currentItem?.id == clipFor.id) it.positionMs else 0L }
      com.example.ui.components.ClipSheet(clipFor, pos, source = { viewModel.clipSource(clipFor) }, onDismiss = { viewModel.closeClip() })
    }

    pendingManifest?.let { manifest ->
      PluginApprovalDialog(
        manifest = manifest,
        onApprove = { domains, caps -> viewModel.confirmInstallPendingPlugin(domains, caps) },
        onDismiss = { viewModel.dismissPendingPlugin() }
      )
    }

    loginPlugin?.let { plugin ->
      PluginLoginWebViewDialog(
        plugin = plugin,
        onAuthStatusChanged = { signedIn ->
          viewModel.onPluginGoogleAuthChanged(plugin.manifest.id, signedIn)
        },
        onDismiss = { viewModel.closePluginLogin() }
      )
    }

    if (showCustomWebsiteBuilder) {
      CustomWebsitePluginBuilderDialog(
        isTesting = websiteBuilderTesting,
        testPreviewItems = websiteBuilderTestPreview,
        testError = websiteBuilderTestError,
        onTestExtract = { name, url, searchTmpl, linkFilter, regex ->
          viewModel.testCustomWebsitePlugin(name, url, searchTmpl, linkFilter, regex)
        },
        onInstallWebsitePlugin = { name, url, searchTmpl, linkFilter, regex ->
          viewModel.installCustomWebsitePlugin(name, url, searchTmpl, linkFilter, regex)
        },
        onGenerateJson = { name, url, searchTmpl, linkFilter, regex ->
          viewModel.generateCustomWebsiteJson(name, url, searchTmpl, linkFilter, regex)
        },
        onDismiss = { viewModel.closeCustomWebsiteBuilder() }
      )
    }

    browserSnifferPlugin?.let { plugin ->
      WebsiteBrowserSnifferDialog(
        plugin = plugin,
        initialUrlOverride = browserSnifferInitialUrl,
        onPlayCapturedStream = { streamUrl, title, ownerPlugin ->
          viewModel.playCapturedWebStream(streamUrl, title, ownerPlugin)
        },
        onDismiss = { viewModel.closeWebsiteBrowser() }
      )
    }

    val ambientSeed = playerState.currentItem ?: homeFeedItems.firstOrNull()

    androidx.compose.runtime.CompositionLocalProvider(
      com.example.ui.components.LocalPreviewResolver provides { item: com.example.player.PlexoMediaItem -> viewModel.previewUrlFor(item) },
      com.example.ui.components.LocalAutoplaySource provides { item: com.example.player.PlexoMediaItem -> viewModel.autoplaySource(item) },
      com.example.ui.components.LocalPrefetch provides { item: com.example.player.PlexoMediaItem -> viewModel.prefetch(item) },
      com.example.ui.components.LocalVideoActions provides
        remember(viewModel) {
          com.example.ui.components.VideoActions(
            playNext = { viewModel.playNext(it) },
            addToQueue = { viewModel.addToQueue(it) },
            watchLater = { viewModel.watchLater(it) },
            playlists = { viewModel.playlists.value.filter { !it.isSmart }.map { it.id to it.name } },
            addToPlaylist = { id, item -> viewModel.addToPlaylist(id, item) },
            newPlaylistWith = { name, item -> viewModel.newPlaylistWith(name, item) },
            isSubscribed = { viewModel.isSubscribed(it.creator, it.pluginId) },
            toggleSubscribe = { viewModel.toggleSubscription(it, jump = false) },
            openChannel = { viewModel.openChannel(it.creator, it.pluginId, it.creatorUrl, it.sourceLabel) },
            moreLikeThis = { viewModel.moreLikeThis(it) },
            notInterested = { viewModel.notInterested(it) },
            markWatched = { viewModel.markWatched(it) },
            blockChannel = { viewModel.dontRecommendChannel(it) },
            download = { viewModel.quickDownload(it) },
            canDownload = com.example.core.Features.DOWNLOADS,
            channelAvatar = { viewModel.channelAvatar(it) },
            startRadio = { viewModel.startRadio(it) },
            clip = { viewModel.openClip(it) }
          )
        },
      com.example.ui.components.LocalTasteActions provides
        remember(viewModel) {
          com.example.ui.components.TasteActions(
            notInterested = { viewModel.notInterested(it) },
            blockChannel = { viewModel.dontRecommendChannel(it) }
          )
        },
      com.example.ui.components.LocalOpenChannel provides { item: com.example.player.PlexoMediaItem ->
        if (item.creator.isNotBlank()) viewModel.openChannel(item.creator, item.pluginId, item.creatorUrl, item.sourceLabel)
      }
    ) {
    Box(modifier = Modifier.fillMaxSize().background(colors.background)) {
      if (!liteMode && !appearance.flatLook) PlexoAmbientBackdrop(
        seedKey = ambientSeed?.id ?: "plexo_ambient_${currentTab.name}",
        seedImageUrl = ambientSeed?.thumbnailPath
      )
      if (!inPipMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
          val isWideLayout = maxWidth >= 600.dp

          Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            topBar = {
              if (currentTab != FlowDestination.SHORTS) FlowTopHeader(
                classicHome = classicHome,
                onToggleLayout = { viewModel.toggleClassicHome() },
                title = currentTab.label,
                showSearch = showSearch,
                searchQuery = searchQuery,
                onToggleSearch = { viewModel.toggleSearchBar(it) },
                onSearchChange = { viewModel.updateSearchQuery(it) },
                onSubmitSearch = { viewModel.submitSearch() },
                isDark = appearance.themeMode != ThemeMode.LIGHT,
                onToggleTheme = { viewModel.toggleDarkTheme() },
                studyOn = studyOn,
                onOpenStudy = { showStudy = true }
              )
            },
            bottomBar = {
              if (!isWideLayout && !(shortsFullscreen && currentTab == FlowDestination.SHORTS)) {
                Column(modifier = Modifier.fillMaxWidth()) {
                  if (!floatingMini) FlowMiniPlayer(
                    player = activePlayer,
                    playerState = playerState,
                    onExpand = { viewModel.playerManager.expandCurrentPlayer() },
                    onTogglePlayPause = { viewModel.playerManager.togglePlayPause() },
                    onQuickAction = { action ->
                      when (action) {
                        MiniPlayerQuickAction.LIKE -> viewModel.toggleCurrentFavorite()
                        MiniPlayerQuickAction.QUEUE -> { com.example.ui.components.QueueSheetState.open.value = true }
                        MiniPlayerQuickAction.SHUFFLE -> viewModel.playerManager.toggleShuffle()
                        MiniPlayerQuickAction.SKIP_10S -> viewModel.playerManager.seekBy(10_000L)
                        MiniPlayerQuickAction.PIP -> onRequestPip()
                      }
                    },
                    onSkipNext = { viewModel.playerManager.skipNext() },
                    onDismiss = { viewModel.playerManager.dismissPlayer() }
                  )
                  FlowBottomNavigationBar(
                    currentTab = currentTab,
                    tabs = navTabs,
                    onSelectTab = { viewModel.selectTab(it) }
                  )
                }
              }
            }
          ) { innerPadding ->
            // On Home the list runs to the very top and scrolls under the header.
            val homeTopPad = if (currentTab == FlowDestination.HOME) innerPadding.calculateTopPadding() else 0.dp
            // The bar shrinks while a feed scrolls down and comes back when scrolling up (glass capsule).
            val shrinkScroll = remember {
              object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                override fun onPostScroll(
                  consumed: androidx.compose.ui.geometry.Offset,
                  available: androidx.compose.ui.geometry.Offset,
                  source: androidx.compose.ui.input.nestedscroll.NestedScrollSource
                ): androidx.compose.ui.geometry.Offset {
                  if (consumed.y < -8f) com.example.core.NavBar.collapsed.value = true
                  else if (consumed.y > 8f) com.example.core.NavBar.collapsed.value = false
                  return androidx.compose.ui.geometry.Offset.Zero
                }
              }
            }
            LaunchedEffect(currentTab) { com.example.core.NavBar.collapsed.value = false }
            Row(
              modifier = Modifier.fillMaxSize()
                .nestedScroll(shrinkScroll)
                .glassSource(com.example.ui.components.GlassBackdrop.main)
                .padding(top = innerPadding.calculateTopPadding() - homeTopPad)
            ) {
              if (isWideLayout) {
                FlowSideNavigationRail(
                  currentTab = currentTab,
                  tabs = navTabs,
                  onSelectTab = { viewModel.selectTab(it) }
                )
              }

              Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                val bottomPad =
                  if (isWideLayout && playerState.currentItem != null) 92.dp
                  else innerPadding.calculateBottomPadding() + 12.dp

                val isUnifiedSearchActive = showSearch && submittedQuery.isNotBlank()
                AnimatedContent(
                  targetState = if (isUnifiedSearchActive) FlowDestination.HOME else currentTab,
                  transitionSpec = {
                    fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) togetherWith
                      fadeOut(spring(stiffness = Spring.StiffnessMedium))
                  },
                  label = "flowTabContent"
                ) { tab ->
                  when (tab) {
                    FlowDestination.HOME ->
                      // Lite mode uses the plain list instead of the big hero carousel.
                      if (!isUnifiedSearchActive && !classicHome && !liteMode) HeroHome(
                        onToggleLayout = { viewModel.toggleClassicHome() },
                        items = homeFeedItems,
                        googleSubVideos = googleSubVideos,
                        continueWatching = continueWatching,
                        isLoadingFeed = isLoadingFeed || (picksActive && pickLoading),
                        isRefreshing = isRefreshingFeed,
                        isLoadingMore = isLoadingMoreFeed || (picksActive && isLoadingMoreResults),
                        isDark = appearance.themeMode != ThemeMode.LIGHT,
                        feedSources = feedSources,
                        hiddenSources = hiddenFeedSources,
                        onToggleSource = { viewModel.toggleFeedSource(it) },
                        onRefresh = { if (picksActive) viewModel.refreshPicks() else viewModel.refreshPluginFeeds(userInitiated = true) },
                        onLoadMore = { if (picksActive) viewModel.loadMorePicks() else viewModel.loadMoreFeed() },
                        onOpenSearch = { viewModel.toggleSearchBar(true) },
                        onToggleTheme = { viewModel.toggleDarkTheme() },
                        onPlayQueue = { q, idx -> viewModel.playQueueWithResume(q, idx) },
                        onResumeHistory = { viewModel.resumeHistoryItem(it) },
                        bottomContentPadding = bottomPad,
                        scrollToTop = scrollToTop
                      ) else HomeFeedScreen(
                        scrollToTop = scrollToTop,
                        items = homeFeedItems,
                        continueWatching = continueWatching,
                        smartRankingEnabled = smartRankingEnabled,
                        isLoadingFeed = isLoadingFeed || (picksActive && pickLoading),
                        isRefreshing = isRefreshingFeed,
                        unifiedSearchResults = unifiedSearchResults,
                        isSearching = isSearching,
                        searchQuery = if (showSearch) submittedQuery else "",
                        topContentPadding = homeTopPad,
                        // Topic chips (Music, Gaming, News, Live…) only with a YouTube login: they come from your account's feed.
                        emptyTopics = viewModel.emptyTopics.collectAsState().value,
                        homeChips = if (ytSignedIn) homeChips else emptyList(),
                        selectedChip = if (ytSignedIn) selectedChip else null,
                        chipItems = chipItems,
                        chipLoading = chipLoading,
                        onSelectChip = { viewModel.selectChip(it) },
                        searchChannels = searchChannels,
                        onOpenChannel = { c -> viewModel.openChannel(c.name, c.pluginId, c.url, c.sourceLabel) },
                        channelCards = searchChannelCards,
                        subscribedNames = remember(subscriptions) { subscriptions.map { it.creatorName.lowercase() }.toSet() },
                        onToggleChannelSub = { viewModel.toggleChannelCardSubscription(it) },
                        onRefreshFeed = {
                          if (isUnifiedSearchActive) viewModel.submitSearch(submittedQuery)
                          else if (picksActive) viewModel.refreshPicks()
                          else viewModel.refreshPluginFeeds(userInitiated = true)
                        },
                        onOpenPluginsTab = { viewModel.selectTab(FlowDestination.PLUGINS) },
                        onToggleSmartRanking = { viewModel.toggleSmartRanking() },
                        onResumeHistory = { viewModel.resumeHistoryItem(it) },
                        onPlayQueue = { q, idx -> viewModel.playQueueWithResume(q, idx) },
                        onAddToQueue = { viewModel.playerManager.addToQueue(it) },
                        bottomContentPadding = bottomPad,
                        feedSources = feedSources,
                        hiddenSources = hiddenFeedSources,
                        onToggleSource = { viewModel.toggleFeedSource(it) },
                        isLoadingMore = isLoadingMoreFeed || isLoadingMoreResults,
                        onLoadMore = { if (picksActive) viewModel.loadMorePicks() else viewModel.loadMoreFeed() },
                        onLoadMoreSearch = { viewModel.loadMoreSearch() },
                        onLoadMoreChip = { viewModel.loadMoreChip() }
                      )

                    FlowDestination.SUBSCRIPTIONS ->
                      com.example.ui.screens.SubscriptionsScreen(
                        allChannels = viewModel.allSubChannels.collectAsStateWithLifecycle().value,
                        newChannels = viewModel.subChannelsWithNew.collectAsStateWithLifecycle().value,
                        // Channels followed in Cinora, then (signed in) the account's YouTube subscriptions, taking turns.
                        items = remember(subscribedFeedItems, googleSubVideos) {
                          if (googleSubVideos.isEmpty()) subscribedFeedItems
                          else {
                            val seen = HashSet<String>()
                            val a = subscribedFeedItems.iterator()
                            val b = googleSubVideos.iterator()
                            val out = ArrayList<com.example.player.PlexoMediaItem>()
                            while (a.hasNext() || b.hasNext()) {
                              if (a.hasNext()) a.next().let { if (seen.add(it.id.takeLast(11))) out += it }
                              if (b.hasNext()) b.next().let { if (seen.add(it.id.takeLast(11))) out += it }
                            }
                            out
                          }
                        },
                        loading = subsLoading,
                        onLoadMore = { viewModel.loadMoreSubscriptions() },
                        onRefresh = { viewModel.refreshPluginFeeds(userInitiated = true) },
                        onRetry = { viewModel.retrySubscriptions() },
                        onPlayQueue = { q, idx -> viewModel.playQueueWithResume(q, idx) },
                        onAddToQueue = { viewModel.playerManager.addToQueue(it) },
                        onOpenChannel = { c -> viewModel.openChannel(c.name, c.pluginId, c.url, "") },
                        onUnsubscribe = { c -> viewModel.unsubscribeChannel(c) },
                        bottomContentPadding = bottomPad,
                        scrollToTop = scrollToTop
                      )

                    FlowDestination.LIBRARY ->
                      LibraryHubScreen(
                        history = history,
                        favorites = favorites,
                        playlists = playlists,
                        allPlaylistEntries = allPlaylistEntries,
                        downloads = downloads,
                        notes = allNotes,
                        wifiOnlyDownloads = appearance.wifiOnlyDownloads,
                        statusMessage = libraryStatus,
                        resolveSmartPlaylistItems = { rule -> viewModel.resolveSmartPlaylistItems(rule) },
                        onPlayQueue = { q, idx -> viewModel.playQueueWithResume(q, idx) },
                        onAddToQueue = { viewModel.playerManager.addToQueue(it) },
                        onResumeHistory = { viewModel.resumeHistoryItem(it) },
                        onToggleHistoryFinished = { id, fin -> viewModel.toggleHistoryFinished(id, fin) },
                        onDeleteHistoryItem = { viewModel.deleteHistoryItem(it) },
                        onClearHistory = { viewModel.clearHistory() },
                        onToggleFavorite = { viewModel.toggleFavorite(it) },
                        onCreatePlaylist = { viewModel.createPlaylist(it) },
                        onDeletePlaylist = { viewModel.deletePlaylist(it) },
                        onCleanPlaylistDuplicates = { viewModel.cleanPlaylistDuplicates(it) },
                        onRemovePlaylistEntry = { viewModel.removePlaylistEntry(it) },
                        onReorderPlaylist = { viewModel.reorderPlaylist(it) },
                        onSetWifiOnlyDownloads = { viewModel.setWifiOnlyDownloads(it) },
                        onMoveDownloadPriorityUp = { viewModel.moveDownloadPriorityUp(it) },
                        onRetryDownload = { viewModel.retryDownload(it) },
                        onPauseDownload = { viewModel.pauseDownload(it) },
                        onResumeDownload = { viewModel.resumeDownload(it) },
                        onDeleteDownload = { viewModel.deleteDownload(it) },
                        onToggleDownloadFinished = { id, fin -> viewModel.toggleDownloadFinished(id, fin) },
                        downloadLive = downloadLive,
                        onStopDownload = { viewModel.stopDownload(it) },
                        onPauseAllDownloads = { viewModel.pauseAllDownloads() },
                        onResumeAllDownloads = { viewModel.resumeAllDownloads() },
                        onSaveDownloadToGallery = { viewModel.saveDownloadToGallery(it) },
                        onExportSeries = { k, t -> viewModel.exportSeries(k, t) },
                        onOpenNoteAndSeek = { viewModel.openNoteAndSeek(it) },
                        onDeleteNote = { viewModel.deleteNote(it) },
                        onExportBackup = { backupExporter.launch("cinora_backup.json") },
                        onImportBackup = { backupImporter.launch(arrayOf("application/json", "*/*")) },
                        onClearStatus = { viewModel.clearLibraryStatus() },
                        openDownloadsTick = libraryDownloadsTick,
                        bottomContentPadding = bottomPad
                      )

                    FlowDestination.SHORTS -> {
                      val likedIds = remember(favorites) { favorites.map { it.mediaId }.toSet() }
                      com.example.ui.screens.ShortsScreen(
                        shorts = shortsList,
                        likedIds = likedIds,
                        swipeRightDownloads = shortsSwipe == "download",
                        preloadCount = shortsPreload,
                        backgroundPlay = shortsBackground,
                        query = shortsQuery,
                        onSearch = { viewModel.searchShorts(it) },
                        isRefreshing = shortsRefreshing,
                        fullscreen = shortsFullscreen,
                        onRefresh = { viewModel.refreshShorts() },
                        onSetFullscreen = { shortsFullscreen = it },
                        onLoadMore = { viewModel.loadMoreShorts() },
                        resolve = { viewModel.resolveShort(it) },
                        onLike = { viewModel.toggleFavorite(it) },
                        onDislike = { viewModel.dislikeShort(it) },
                        onSave = { viewModel.saveShort(it) }
                      )
                    }

                    FlowDestination.SETTINGS -> {
                      val yt = installedPlugins.firstOrNull { it.manifest.engineType == com.example.plugins.PluginEngineType.YOUTUBE }
                      com.example.ui.screens.SettingsScreen(
                        onSetThemeStyle = { viewModel.setThemeStyle(it) },
                        onOpenStudy = { showStudy = true },
                        onImportSubscriptions = { subsImporter.launch(arrayOf("text/*", "application/json", "application/zip", "*/*")) },
                        isDark = appearance.themeMode != ThemeMode.LIGHT,
                        autoPlayNext = appearance.autoPlayNext,
                        pipOnLeave = pipOnLeave,
                        floatingMini = floatingMini,
                        stackedCards = stackedCards,
                        togetherRoom = togetherRoom,
                        ambienceChoice = ambience.choice,
                        onOpenAmbience = { showAmbience = true },
                        onOpenTogether = { showTogether = true },
                        telegramStatus =
                          when (telegramUi.stage) {
                            com.example.telegram.TgStage.READY -> "Logged in" + (if (telegramUi.me.isNotBlank()) " as ${telegramUi.me}" else "") +
                              (if (telegramUi.linkedChatTitle.isNotBlank()) " · chat: ${telegramUi.linkedChatTitle}" else "")
                            com.example.telegram.TgStage.UNSUPPORTED -> "Not available on this phone"
                            else -> "Log in to chat on Telegram in Together rooms"
                          },
                        onOpenTelegram = { showTelegram = true },
                        anime4k = anime4kEnabled,
                        onSetAnime4k = { com.example.player.Anime4K.setEnabled(it) },
                        onLeaveTogether = { viewModel.together.leave() },
                        musicEngine = musicEngine,
                        onSetMusicEngine = { viewModel.setMusicEngine(it) },
                        togetherEnabled = togetherEnabled,
                        onSetTogetherEnabled = { viewModel.setTogetherEnabled(it) },
                        onSetStackedCards = { viewModel.setStackedCards(it) },
                        shortsEnabled = shortsEnabled,
                        shortsPreload = shortsPreload,
                        shortsBackground = shortsBackground,
                        onSetShortsBackground = { viewModel.setShortsBackground(it) },
                        onSetShortsPreload = { viewModel.setShortsPreload(it) },
                        shortsSwipeDownloads = shortsSwipe == "download",
                        onSetShortsEnabled = { viewModel.setShortsEnabled(it) },
                        onSetShortsSwipeDownloads = { viewModel.setShortsSwipeAction(if (it) "download" else "playlist") },
                        onSetFloatingMini = { viewModel.setFloatingMini(it) },
                        sponsorBlock = appearance.sponsorBlockEnabled,
                        wifiOnlyDownloads = appearance.wifiOnlyDownloads,
                        googleSignedIn = yt?.isGoogleSignedIn == true,
                        onToggleDark = { viewModel.toggleDarkTheme() },
                        onSetAutoPlay = {
                          viewModel.setAutoPlayNext(it)
                          viewModel.playerManager.setAutoPlayNext(it)
                        },
                        onSetPipOnLeave = { viewModel.setPipOnLeave(it) },
                        onSetSponsorBlock = { viewModel.setSponsorBlockEnabled(it) },
                        onSetWifiOnly = { viewModel.setWifiOnlyDownloads(it) },
                        onGoogleSignIn = { yt?.let { viewModel.openPluginLogin(it) } },
                        onSyncYouTubePlaylists = { viewModel.syncYouTubePlaylists(userInitiated = true) },
                        onGoogleSignOut = { yt?.let { viewModel.signOutPluginGoogle(it.manifest.id) } },
                        onClearSearchHistory = { viewModel.clearSearchHistory() },
                        onClearWatchHistory = { viewModel.clearHistory() },
                        onExportBackup = { backupExporter.launch("cinora_backup.json") },
                        onImportBackup = { backupImporter.launch(arrayOf("application/json", "*/*")) },
                        bottomContentPadding = bottomPad,
                        downloadSettings = downloadSettings,
                        onSetDownloadSettings = { viewModel.updateDownloadSettings(it) },
                        siteCheck = siteCheckOn,
                        onSetSiteCheck = { viewModel.setSiteCheck(it) },
                        liteMode = liteMode,
                        onSetLiteMode = { com.example.core.CorePrefs.setLiteMode(it) },
                        backupServers = backupServers,
                        onSetBackupServers = { com.example.core.CorePrefs.setBackupServers(it) },
                        addonsPaused = addonsPaused,
                        onSetAddonsPaused = { viewModel.setAddonsPaused(it) },
                        onOpenAbout = { aboutPage = "main" },
                        onOpenAboutPage = { aboutPage = it },
                        instantStart = instantStart,
                        onSetInstantStart = { com.example.core.CorePrefs.setInstantStart(it) },
                        ambientFill = ambientFill,
                        onSetAmbientFill = { com.example.core.CorePrefs.setAmbientFill(it) },
                        ambientStrength = ambientStrength,
                        onSetAmbientStrength = { com.example.core.CorePrefs.setAmbientStrength(it) },
                        smartRanking = smartRankingEnabled,
                        onToggleSmartRanking = { viewModel.toggleSmartRanking() },
                        onPlayFile = { localFilePicker.launch(arrayOf("video/*", "audio/*")) },
                        onExportTaste = { tasteExporter.launch("cinora_recommendations.json") },
                        onImportTaste = { tasteImporter.launch(arrayOf("application/json", "*/*")) }
                      )
                    }

                    FlowDestination.PLUGINS ->
                      PluginsHubScreen(
                        installedPlugins = installedPlugins,
                        starterPlugins = viewModel.starterPlugins,
                        blockerStats = blockerStats,
                        isLoading = pluginLoading,
                        statusMessage = pluginStatus,
                        onInstallFromUrl = { viewModel.fetchPluginFromUrl(it) },
                        onImportRawJson = { viewModel.importPluginFromRawJson(it) },
                        onInstallStarterPlugin = { viewModel.requestInstallStarterPlugin(it) },
                        onInstallAllStarters = { viewModel.installAllStarterPlugins() },
                        onOpenCustomWebsiteBuilder = { viewModel.openCustomWebsiteBuilder() },
                        onOpenWebsiteBrowser = { plugin -> viewModel.openWebsiteBrowser(plugin) },
                        onExportPluginJson = { manifest -> viewModel.exportManifestJson(manifest) },
                        onSetPluginEnabled = { id, en -> viewModel.setPluginEnabled(id, en) },
                        onToggleCapability = { id, cap -> viewModel.togglePluginCapability(id, cap) },
                        onSelectDefaultQuality = { id, q -> viewModel.setPluginDefaultQuality(id, q) },
                        onToggleSponsorBlock = { id, en -> viewModel.setPluginSponsorBlockEnabled(id, en) },
                        onToggleSponsorCategory = { id, cat -> viewModel.togglePluginSponsorBlockCategory(id, cat) },
                        onOpenPluginLogin = { viewModel.openPluginLogin(it) },
                        onGoogleSignOut = { id -> viewModel.signOutPluginGoogle(id) },
                        onUninstallPlugin = { viewModel.uninstallPlugin(it) },
                        pluginErrors = scriptErrors,
                        store = addonStore,
                        storeState = addonStoreState,
                        onLoadStore = { viewModel.loadAddonStore() },
                        onInstallStore = { viewModel.installStoreAddon(it) },
                        bottomContentPadding = bottomPad
                      )
                  }
                }

                // Thumb-reach buttons above the bottom bar: Search on Home and Subs, Downloads in Library.
                // They hop to the left when the floating mini player sits on the right.
                val miniOnRight = floatingMini && playerState.playerMode == PlayerMode.MINI && playerState.currentItem != null
                val fabBias by androidx.compose.animation.core.animateFloatAsState(
                  if (miniOnRight) -1f else 1f,
                  spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
                  label = "fabSide"
                )
                val fabKind =
                  when {
                    isWideLayout -> 0
                    !showSearch && (currentTab == FlowDestination.HOME || currentTab == FlowDestination.SUBSCRIPTIONS) -> 1
                    currentTab == FlowDestination.LIBRARY && com.example.core.Features.DOWNLOADS -> 2
                    else -> 0
                  }
                androidx.compose.animation.AnimatedVisibility(
                  visible = fabKind != 0,
                  enter = scaleIn(spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                  exit = scaleOut() + fadeOut(),
                  modifier = Modifier.align(androidx.compose.ui.BiasAlignment(fabBias, 1f)).padding(start = 18.dp, end = 18.dp, bottom = bottomPad + 2.dp)
                ) {
                  var lastKind by remember { androidx.compose.runtime.mutableIntStateOf(1) }
                  if (fabKind != 0) lastKind = fabKind
                  val glassFab = com.example.core.NavBar.style.collectAsState().value == "capsule" &&
                    com.example.core.NavBar.bool(com.example.core.NavBar.glassValues.collectAsState().value, "glassFab")
                  // Shrinks while a feed scrolls down, so it covers less.
                  val fabSmall = com.example.core.NavBar.collapsed.collectAsState().value
                  val fabScale by androidx.compose.animation.core.animateFloatAsState(if (fabSmall) 0.7f else 1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium), label = "fabScale")
                  val fabMod = Modifier.graphicsLayer { scaleX = fabScale; scaleY = fabScale; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f) }
                  if (glassFab) com.example.ui.components.GlassFab(modifier = fabMod,
                    icon = if (lastKind == 2) Icons.Filled.Download else Icons.Filled.Search,
                    label = if (lastKind == 2) "Downloads" else "Search",
                    onClick = {
                      if (lastKind == 2) libraryDownloadsTick++ else viewModel.toggleSearchBar(true)
                    }
                  ) else com.example.ui.components.ThumbFab(
                    modifier = fabMod,
                    icon = if (lastKind == 2) Icons.Filled.Download else Icons.Filled.Search,
                    label = if (lastKind == 2) "Downloads" else "Search",
                    onClick = {
                      if (lastKind == 2) libraryDownloadsTick++ else viewModel.toggleSearchBar(true)
                    }
                  )
                }

                if (showSearch && searchQuery != submittedQuery) {
                  SearchHistoryPanel(
                    history = searchHistory,
                    typed = searchQuery,
                    suggestions = searchSuggestions,
                    onFill = { viewModel.updateSearchQuery("$it ") },
                    onPick = { viewModel.submitSearch(it) },
                    onRemove = { viewModel.removeSearchHistoryItem(it) },
                    onClearAll = { viewModel.clearSearchHistory() },
                    modifier = Modifier.align(Alignment.TopStart).padding(top = homeTopPad)
                  )
                }

                if (isWideLayout) {
                  FlowMiniPlayer(
                    player = activePlayer,
                    playerState = playerState,
                    onExpand = { viewModel.playerManager.expandCurrentPlayer() },
                    onTogglePlayPause = { viewModel.playerManager.togglePlayPause() },
                    onQuickAction = { action ->
                      when (action) {
                        MiniPlayerQuickAction.LIKE -> viewModel.toggleCurrentFavorite()
                        MiniPlayerQuickAction.QUEUE -> { com.example.ui.components.QueueSheetState.open.value = true }
                        MiniPlayerQuickAction.SHUFFLE -> viewModel.playerManager.toggleShuffle()
                        MiniPlayerQuickAction.SKIP_10S -> viewModel.playerManager.seekBy(10_000L)
                        MiniPlayerQuickAction.PIP -> onRequestPip()
                      }
                    },
                    onSkipNext = { viewModel.playerManager.skipNext() },
                    onDismiss = { viewModel.playerManager.dismissPlayer() },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
                  )
                }
              }
            }
          }
        }
      }

      // The channel page covers the whole screen so its blurred cover can bleed to the very top.
      if (!inPipMode) channelPage?.let { ch ->
        val subbed = remember(subscriptions, ch.name, ch.pluginId) { viewModel.isSubscribed(ch.name, ch.pluginId) }
        ChannelScreen(
          state = ch,
          isSubscribed = subbed,
          onBack = { if (!viewModel.closeChannelPlaylist()) viewModel.closeChannel() },
          onToggleSubscribe = { viewModel.toggleChannelSubscription() },
          onLoadMore = { viewModel.loadMoreChannel() },
          onPlayQueue = { q, idx -> viewModel.playQueueWithResume(q, idx) },
          onAddToQueue = { viewModel.playerManager.addToQueue(it) },
          onSelectTab = { viewModel.selectChannelTab(it) },
          onOpenPlaylist = { viewModel.openChannelPlaylist(it) },
          onSelectSort = { viewModel.selectChannelSort(it) },
          onSearch = { viewModel.searchChannel(it) },
          onDownloadSeries =
            if (ch.url != null && ch.pluginId?.startsWith("org.plexo.js.") == true) {
              { q, from, to -> viewModel.downloadSeries(ch, q, from, to) }
            } else null,
          seriesDownloadBusy = seriesDownloadBusy,
          onDownloadPlaylist = { name, url, items, q, per -> viewModel.downloadPlaylist(name, url, items, q, per) },
          onSavePlaylist = { name, items -> viewModel.savePlaylistToLibrary(name, items) },
          onQueueAll = { viewModel.queueAll(it) }
        )
      }

      // 🎓 Study mode screen (Experimental Lab): above the app, below the player.
      AnimatedVisibility(
        visible = showStudy && studyOn && !inPipMode,
        enter = fadeIn() + slideInVertically { it / 8 },
        exit = fadeOut() + slideOutVertically { it / 8 }
      ) {
        com.example.ui.study.StudyScreen(
          loading = studyLoading,
          results = studyResults,
          message = studyMessage,
          actions =
            com.example.ui.study.StudyActions(
              search = { viewModel.studySearch(it) },
              play = { items, i -> viewModel.playFromStudy(items, i) },
              playCourse = { url, name -> viewModel.playStudyCourse(url, name) },
              follow = { url, name, ch, dl -> viewModel.followCourse(url, name, ch, dl) },
              unfollow = { viewModel.unfollowCourse(it) },
              notes = { allNotesForStudy },
              openNote = { viewModel.openNoteAndSeek(it) },
              deleteNote = { viewModel.deleteNote(it) },
              clearMessage = { viewModel.clearStudyMessage() },
              playById = { id, t -> viewModel.playStudyById(id, t) },
              downloadCourse = { url, name, q -> viewModel.downloadCourse(url, name, q) },
              listenCourse = { url, name -> viewModel.listenToCourse(url, name) },
              startStudyRoom = if (togetherEnabled) ({ viewModel.together.create("Study"); showStudy = false; showTogether = true }) else null
            ),
          onClose = { showStudy = false }
        )
      }

      if (floatingMini && !inPipMode && playerState.playerMode == PlayerMode.MINI && playerState.currentItem != null) {
        com.example.ui.components.FloatingMiniPlayer(
          player = activePlayer,
          playerState = playerState,
          onExpand = { viewModel.playerManager.expandCurrentPlayer() },
          onTogglePlayPause = { viewModel.playerManager.togglePlayPause() },
          onDismiss = { viewModel.playerManager.dismissPlayer() },
          onSkipPrevious = { viewModel.playerManager.skipPrevious() },
          onSkipNext = { viewModel.playerManager.skipNext() },
          modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 118.dp)
        )
      }

      AnimatedVisibility(
        visible =
          (playerState.playerMode == PlayerMode.VIDEO_FULL || inPipMode) &&
            playerState.currentItem != null,
        enter =
          scaleIn(
            initialScale = 0.92f,
            animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow)
          ) + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 3 } + fadeIn(),
        exit =
          scaleOut(targetScale = 0.94f) + slideOutVertically { it / 3 } + fadeOut()
      ) {
        val currentVideo = playerState.currentItem
        val notesForCurrent =
          remember(allNotes, currentVideo?.id) {
            if (currentVideo == null) emptyList()
            else allNotes.filter { it.mediaId == currentVideo.id }.sortedBy { it.timestampMs }
          }
        val isSub =
          remember(subscriptions, currentVideo?.creator, currentVideo?.pluginId) {
            currentVideo != null && viewModel.isSubscribed(currentVideo.creator, currentVideo.pluginId)
          }

        // 1.3 Looks: a new random mix for each video, if that's on.
        LaunchedEffect(playerState.currentItem?.id) { com.example.core.packs.Looks.setNow(playerState.currentItem) }
        val ambienceNow =
          (if (ambience.choice.startsWith("pack:")) ambience.choice
          else com.example.ui.ambience.resolveAmbience(
            ambience.choice,
            playerState.currentItem?.title,
            if (ambience.followMusic) musicFx.modes else emptySet()
          ).let { if (ambience.choice == "None") "None" else it })
            // Lite mode: no moving ambience.
            .let { if (com.example.core.CorePrefs.liteMode.collectAsState().value) "None" else it }
        com.example.ui.ambience.AmbienceGlassTheme(active = ambienceNow != "None" && !inPipMode) {
          VideoPlayerOverlay(
            onSetAudioOnly = { viewModel.playerManager.setAudioOnly(it) },
            studyFocus = studyFocusPref && (playerState.currentItem?.id in studyIds),
            isStudyLecture = playerState.currentItem?.id in studyIds,
            onMarkDoubt = { ms -> playerState.currentItem?.let { viewModel.markDoubt(it, ms) } },
            onExplainDifferently = { playerState.currentItem?.let { viewModel.explainDifferently(it) } },
            onSelectSubtitle = { viewModel.playerManager.selectSubtitle(it) },
            player = activePlayer,
            playerState = playerState,
            appearanceSettings = appearance,
            inPipMode = inPipMode,
            isSubscribedCreator = isSub,
            playlists = playlists,
            notesForCurrentVideo = notesForCurrent,
            wifiOnlyDefault = appearance.wifiOnlyDownloads,
            onMinimize = { viewModel.playerManager.minimizeToMiniPlayer() },
            onEnterPip = onRequestPip,
            onTogglePlayPause = { viewModel.playerManager.togglePlayPause() },
            onSeekTo = { viewModel.playerManager.seekTo(it) },
            onSeekBy = { viewModel.playerManager.seekBy(it) },
            onSkipNext = { viewModel.playerManager.skipNext() },
            onSkipPrevious = { viewModel.playerManager.skipPrevious() },
            onSelectSpeed = { viewModel.playerManager.setPlaybackSpeed(it) },
            onHoldBoost = { viewModel.playerManager.setHoldBoost(it) },
            onToggleRepeatOne = { viewModel.playerManager.toggleRepeatOne() },
            onSetSleepTimerMinutes = { viewModel.playerManager.setSleepTimerMinutes(it) },
            onToggleAutoPlayNext = {
              viewModel.setAutoPlayNext(it)
              viewModel.playerManager.setAutoPlayNext(it)
            },
            onToggleSponsorBlock = { viewModel.setSponsorBlockEnabled(it) },
            onToggleSponsorCategory = { viewModel.toggleActiveSponsorCategory(it) },
            onToggleSubtitles = { viewModel.playerManager.toggleSubtitles() },
            onSelectQuality = { viewModel.playerManager.selectQuality(it) },
            onSelectAudio = { viewModel.playerManager.switchAudioTrack(it) },
            stackedCards = stackedCards && !liteMode,
            lockPortrait = togetherRoom != null,
            ambienceScene = ambienceNow,
            ambienceSettings = ambience,
            togetherEnabled = togetherEnabled,
            togetherActive = togetherRoom != null,
            togetherRoom = togetherRoom,
            onTogetherChat = { viewModel.sendTogetherChat(it) },
            onTogetherReact = { viewModel.together.sendReaction(it) },
            onOpenTogether = { showTogether = true },
            togetherActions = togetherActions,
            togetherTalking = togetherTalking,
            onOpenMusicModes = { showMusicModes = true },
            onToggleFavorite = { viewModel.toggleCurrentFavorite() },
            onToggleSubscribe = {
              currentVideo?.let { viewModel.toggleSubscription(it) }
            },
            onOpenChannel = { name, pid, url, label -> viewModel.openChannel(name, pid, url, label) },
            onCreatePlaylist = { viewModel.createPlaylist(it) },
            onAddToPlaylist = { plId ->
              currentVideo?.let { viewModel.addToPlaylist(plId, it) }
            },
            onEnqueueDownload = { mode, qualityLabel, wifiOnly ->
              currentVideo?.let { viewModel.enqueueDownload(it, mode, qualityLabel, wifiOnly) }
            },
            onAddNote = { ts, text ->
              currentVideo?.let { viewModel.addVideoNote(it, ts, text) }
            },
            onDeleteNote = { viewModel.deleteNote(it) },
            onPlayQueueItem = { q, idx -> viewModel.playQueueWithResume(q, idx) },
            onLoadMoreRelated = { viewModel.loadMoreRelatedVideos() },
            showSaveToPlaylist = com.example.core.Features.LIBRARY,
            showDownload = com.example.core.Features.DOWNLOADS,
            onAddToBinge = if (com.example.core.Bloom.bingeBuddy.collectAsState().value) ({ currentVideo?.let { viewModel.addToBinge(it) } }) else null,
            showMusicModes = com.example.core.Features.MUSIC_MODES,
            onDislike = { viewModel.dislikeCurrent() }
          )
        }
      }

      if (showTogether) {
        com.example.ui.screens.TogetherSheet(
          room = togetherRoom,
          myName = togetherName,
          upNext = playerState.relatedItems
            .filter { togetherRoom?.mode != "Family" || !com.example.together.TogetherPrefs.isOn("kidsafe") || com.example.together.KidSafe.ok(it.title) }
            .mapNotNull { v -> v.id.takeIf { it.length > 12 }?.takeLast(11)?.let { id -> id to v.title } },
          actions = togetherActions,
          onDismiss = { showTogether = false },
          current = playerState.currentItem?.let { c -> c.id.takeIf { it.length > 12 }?.takeLast(11)?.let { id -> Triple(id, c.title, playerState.positionMs) } },
          extras = togetherExtras
        )
      }
      if (showTelegram) {
        val tg = viewModel.telegram
        com.example.ui.screens.TelegramSheet(
          ui = telegramUi,
          onDownload = { tg.downloadLibrary() },
          onSaveKeys = { id, hash -> tg.saveKeys(id, hash) },
          onPhone = { tg.submitPhone(it) },
          onCode = { tg.submitCode(it) },
          onPassword = { tg.submitPassword(it) },
          onEmail = { tg.submitEmail(it) },
          onEmailCode = { tg.submitEmailCode(it) },
          onRestart = { tg.restartLogin() },
          onLogOut = { tg.logOut() },
          onForgetKeys = { tg.forgetKeys() },
          onPickChat = { showTelegram = false; showTgPicker = true },
          onDismiss = { showTelegram = false }
        )
      }
      if (showTgPicker) {
        com.example.ui.screens.TelegramChatPickerSheet(
          chats = telegramChats,
          linkedId = telegramUi.linkedChatId,
          onLoad = { viewModel.telegram.loadChats() },
          onPick = { viewModel.telegram.linkChat(it) },
          onUnlink = { viewModel.telegram.unlinkChat() },
          onDismiss = { showTgPicker = false }
        )
      }
      if (showAmbience) {
        com.example.ui.ambience.AmbiencePickerSheet(
          settings = ambience,
          onChoose = { c -> viewModel.updateAmbience { it.copy(choice = c) } },
          onBlur = { v -> viewModel.updateAmbience { it.copy(blur = v) } },
          onOpacity = { v -> viewModel.updateAmbience { it.copy(opacity = v) } },
          onSpeed = { v -> viewModel.updateAmbience { it.copy(speed = v) } },
          onPauseOnSaver = { v -> viewModel.updateAmbience { it.copy(pauseOnSaver = v) } },
          onFollowMusic = { v -> viewModel.updateAmbience { it.copy(followMusic = v) } },
          onPickCustom = { ambiencePicker.launch(arrayOf("image/*", "video/*")) },
          onDismiss = { showAmbience = false }
        )
      }
      if (showMusicModes) {
        com.example.ui.screens.MusicModesSheet(
          state = musicFx,
          engineOn = musicEngine,
          onToggleMode = { viewModel.toggleMusicMode(it) },
          onPitch = { viewModel.setMusicPitch(it) },
          onTempo = { viewModel.setMusicTempo(it) },
          onBass = { viewModel.setMusicBass(it) },
          onAmbience = { viewModel.setMusicAmbience(it) },
          onKaraoke = { viewModel.setMusicKaraoke(it) },
          onReverb = { viewModel.setMusicReverb(it) },
          onWarmth = { viewModel.setMusicWarmth(it) },
          onSpatial = { viewModel.setMusicSpatial(it) },
          onRain = { viewModel.setMusicRain(it) },
          onReset = { viewModel.resetMusicFx() },
          onDismiss = { showMusicModes = false }
        )
      }
      // Every reaction becomes a shower of that emoji over the whole screen, video included.
      reactionBursts.toList().forEach { burst ->
        androidx.compose.runtime.key(burst.second) {
          com.example.ui.screens.ReactionRain(
            emoji = burst.first,
            stamp = burst.second,
            onDone = {
              reactionBursts.remove(burst)
              viewModel.clearTogetherReaction(burst.second)
            },
            modifier = Modifier.fillMaxSize()
          )
        }
      }

      reminder?.let { text ->
        if (!inPipMode) {
          androidx.compose.material3.AlertDialog(
            onDismissRequest = { reminder = null },
            title = { Text("Time for a break") },
            text = { Text(text) },
            confirmButton = {
              androidx.compose.material3.TextButton(onClick = {
                if (playerState.isPlaying) viewModel.playerManager.togglePlayPause()
                reminder = null
              }) { Text("Pause video") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { reminder = null }) { Text("Keep watching") } }
          )
        }
      }
      if (showAbout && !inPipMode) {
        com.example.ui.screens.AboutScreen(onBack = { aboutPage = null }, startPage = aboutPage ?: "main")
      }
      if (!inPipMode && showLiteSuggest && !offerSafeMode && pendingCrash == null) {
        androidx.compose.material3.AlertDialog(
          onDismissRequest = { showLiteSuggest = false; com.example.core.CorePrefs.liteSuggested = true },
          title = { Text("Make ${com.example.core.AppInfo.NAME} lighter?") },
          text = {
            Text(
              "This phone may run smoother with Lite mode: a plain, simple look with fewer effects. " +
                "Videos play the same. You can change it any time in Settings → Look."
            )
          },
          confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
              com.example.core.CorePrefs.setLiteMode(true)
              com.example.core.CorePrefs.liteSuggested = true
              showLiteSuggest = false
            }) { Text("Turn on Lite mode") }
          },
          dismissButton = {
            androidx.compose.material3.TextButton(onClick = {
              com.example.core.CorePrefs.liteSuggested = true
              showLiteSuggest = false
            }) { Text("No thanks") }
          }
        )
      }
      if (!inPipMode) {
        if (offerSafeMode) {
          com.example.ui.screens.SafeModeDialog(
            onSafeMode = {
              com.example.core.CrashReporter.enterSafeMode()
              viewModel.setAddonsPaused(true)
            },
            onDismiss = { com.example.core.CrashReporter.dismissSafeMode() }
          )
        } else if (pendingCrash != null) {
          com.example.ui.screens.CrashPromptDialog(
            log = pendingCrash!!,
            onDismiss = { com.example.core.CrashReporter.dismissPending() }
          )
        } else updateAnnounce?.let { u ->
          com.example.ui.screens.UpdateAvailableDialog(update = u, onDismiss = { com.example.core.UpdateChecker.dismissAnnouncement() })
        }
      }

      if (!inPipMode && libraryStatus != null && currentTab != FlowDestination.LIBRARY) {
        LaunchedEffect(libraryStatus) {
          kotlinx.coroutines.delay(3200L)
          viewModel.clearLibraryStatus()
        }
        com.example.ui.theme.PlexoSurfaceCard(
          cornerRadius = 20.dp,
          highlighted = true,
          onClick = { viewModel.clearLibraryStatus() },
          modifier =
            Modifier
              .align(Alignment.BottomCenter)
              .padding(horizontal = 16.dp, vertical = 96.dp)
              .testTag("global_status_pill")
        ) {
          Text(
            text = libraryStatus.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
          )
        }
      }
    }
    }
  }
}

@Composable
private fun FlowTopHeader(
  classicHome: Boolean,
  onToggleLayout: () -> Unit,
  title: String,
  showSearch: Boolean,
  searchQuery: String,
  onToggleSearch: (Boolean) -> Unit,
  onSearchChange: (String) -> Unit,
  onSubmitSearch: () -> Unit,
  isDark: Boolean,
  onToggleTheme: () -> Unit,
  studyOn: Boolean = false,
  onOpenStudy: () -> Unit = {}
) {
  val colors = MaterialTheme.colorScheme
  val focusManager = LocalFocusManager.current
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .background(Brush.verticalGradient(0f to colors.background.copy(alpha = 0.88f), 0.6f to colors.background.copy(alpha = 0.55f), 1f to Color.Transparent))
        .statusBarsPadding()
        .padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween
  ) {
    if (showSearch) {
      // A solid, rounded search pill. The keyboard comes up as soon as it opens or is tapped.
      val focus = remember { androidx.compose.ui.focus.FocusRequester() }
      val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
      val appear = remember { androidx.compose.animation.core.Animatable(0f) }
      LaunchedEffect(Unit) {
        launch { appear.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)) }
        kotlinx.coroutines.delay(60)
        runCatching { focus.requestFocus() }
        keyboard?.show()
      }
      Row(
        modifier =
          Modifier
            .weight(1f)
            .graphicsLayer {
              // The search pill grows open from the right, where the button was.
              val p = appear.value
              alpha = p.coerceIn(0f, 1f)
              scaleX = 0.6f + 0.4f * p
              scaleY = 0.85f + 0.15f * p
              transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)
            }
            .height(50.dp)
            .shadow(6.dp, RoundedCornerShape(26.dp), clip = false)
            .clip(RoundedCornerShape(26.dp))
            .background(colors.surfaceContainerHigh.copy(alpha = 0.96f))
            .border(1.dp, colors.onSurface.copy(alpha = 0.10f), RoundedCornerShape(26.dp))
            .clickable {
              runCatching { focus.requestFocus() }
              keyboard?.show()
            }
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
          androidx.compose.foundation.text.BasicTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions =
              KeyboardActions(
                onSearch = {
                  onSubmitSearch()
                  focusManager.clearFocus()
                }
              ),
            modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("top_search_input")
          )
          if (searchQuery.isEmpty()) {
            Text("Search YouTube", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
          }
        }
        if (searchQuery.isEmpty()) {
          // Voice search: say what you want; the search runs as soon as you stop talking.
          val voice = com.example.ui.components.rememberVoiceSearch { said ->
            onSearchChange(said)
            onSubmitSearch()
            focusManager.clearFocus()
          }
          if (voice != null) {
            IconButton(onClick = { keyboard?.hide(); voice() }, modifier = Modifier.minimumInteractiveComponentSize().testTag("top_voice_search")) {
              Icon(Icons.Rounded.Mic, contentDescription = "Voice search", tint = colors.onSurfaceVariant)
            }
          }
        }
        if (searchQuery.isNotEmpty()) {
          IconButton(
            onClick = { onSearchChange(""); runCatching { focus.requestFocus() }; keyboard?.show() },
            modifier = Modifier.minimumInteractiveComponentSize()
          ) {
            Icon(Icons.Filled.Close, contentDescription = "Clear", tint = colors.onSurfaceVariant)
          }
        }
      }
      if (studyOn) {
        // 🎓 Study mode, right beside the search bar.
        Box(
          Modifier.padding(start = 6.dp).size(40.dp).clip(androidx.compose.foundation.shape.CircleShape).background(colors.primary.copy(alpha = 0.14f)).clickable(onClick = onOpenStudy),
          contentAlignment = Alignment.Center
        ) { Text("🎓", style = MaterialTheme.typography.titleMedium) }
      }
      Spacer(Modifier.width(6.dp))
      Text(
        "Cancel",
        style = MaterialTheme.typography.labelLarge,
        color = colors.primary,
        modifier =
          Modifier.clip(RoundedCornerShape(50)).clickable { onToggleSearch(false) }
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag("top_search_close")
      )
    } else {
      Row(verticalAlignment = Alignment.CenterVertically) {
        // The app icon and name. The intro's flying icon lands exactly here, then hands over.
        val brandAlpha = LocalBrandAlpha.current
        Image(
          painter = painterResource(R.drawable.plexo_logo),
          contentDescription = null,
          modifier = Modifier.size(HeaderBrandIconSize).graphicsLayer { alpha = brandAlpha.floatValue }
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "Cinora",
          style = MaterialTheme.typography.headlineSmall,
          color = colors.primary,
          modifier = Modifier.graphicsLayer { alpha = brandAlpha.floatValue }
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "• $title",
          style = MaterialTheme.typography.titleMedium,
          color = colors.onSurfaceVariant
        )
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        if (studyOn) {
          IconButton(onClick = onOpenStudy, modifier = Modifier.minimumInteractiveComponentSize().testTag("top_study_button")) {
            Text("🎓", style = MaterialTheme.typography.titleLarge)
          }
        }
        IconButton(
          onClick = { onToggleSearch(true) },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("top_search_button")
        ) {
          Icon(Icons.Filled.Search, contentDescription = "Search", tint = colors.onBackground)
        }
        IconButton(
          onClick = onToggleTheme,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("top_theme_toggle")
        ) {
          Icon(
            imageVector = if (isDark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
            contentDescription = if (isDark) "Switch to light mode" else "Switch to dark mode",
            tint = colors.onBackground
          )
        }
      }
    }
  }
}

@androidx.compose.runtime.Composable
private fun SearchHistoryPanel(
  history: List<String>,
  typed: String,
  suggestions: List<String>,
  onFill: (String) -> Unit,
  onPick: (String) -> Unit,
  onRemove: (String) -> Unit,
  onClearAll: () -> Unit,
  modifier: Modifier = Modifier
) {
  val shown = history.filter { typed.isBlank() || it.contains(typed.trim(), ignoreCase = true) }.take(if (typed.isBlank()) 12 else 3)
  val suggest = if (typed.isBlank()) emptyList() else suggestions.filter { s -> shown.none { it.equals(s, true) } && !s.equals(typed.trim(), true) }.take(8)
  if (typed.isBlank() && shown.isEmpty()) return
  val colors = MaterialTheme.colorScheme
  // Floats over the page like a frosted card: the page shows faintly at the edges, text stays clear.
  androidx.compose.foundation.layout.Column(
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 4.dp)
        .shadow(14.dp, RoundedCornerShape(22.dp), clip = false)
        .clip(RoundedCornerShape(22.dp))
        .background(colors.surfaceContainer.copy(alpha = 0.95f))
        .border(1.dp, colors.onSurface.copy(alpha = 0.08f), RoundedCornerShape(22.dp))
        .padding(vertical = 6.dp)
  ) {
    if (typed.isNotBlank()) {
      Row(
        modifier = Modifier.fillMaxWidth().clickable { onPick(typed) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Icon(Icons.Filled.Search, null, tint = colors.primary, modifier = Modifier.size(20.dp))
        Text(
          "Search \"${typed.trim()}\"",
          style = MaterialTheme.typography.bodyLarge,
          color = colors.primary,
          maxLines = 1,
          modifier = Modifier.padding(start = 14.dp)
        )
      }
    }
    if (shown.isNotEmpty()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          "Recent searches",
          style = MaterialTheme.typography.labelLarge,
          color = colors.onSurfaceVariant,
          modifier = Modifier.weight(1f)
        )
        Text(
          "Clear all",
          style = MaterialTheme.typography.labelLarge,
          color = colors.primary,
          modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClearAll).padding(horizontal = 10.dp, vertical = 8.dp)
        )
      }
      shown.forEach { q ->
        Row(
          modifier = Modifier.fillMaxWidth().clickable { onPick(q) }.padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Icon(Icons.Filled.History, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
          Text(
            q,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurface,
            modifier = Modifier.weight(1f).padding(start = 14.dp, top = 10.dp, bottom = 10.dp),
            maxLines = 1
          )
          IconButton(onClick = { onRemove(q) }) {
            Icon(Icons.Filled.Close, contentDescription = "Remove", tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
          }
        }
      }
    }
    suggest.forEach { q ->
      Row(
        modifier = Modifier.fillMaxWidth().clickable { onPick(q) }.padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Icon(Icons.Filled.Search, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Text(
          q,
          style = MaterialTheme.typography.bodyLarge,
          color = colors.onSurface,
          modifier = Modifier.weight(1f).padding(start = 14.dp, top = 10.dp, bottom = 10.dp),
          maxLines = 1,
          overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        IconButton(onClick = { onFill(q) }) {
          Icon(
            Icons.Filled.NorthWest, contentDescription = "Put in search box",
            tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp)
          )
        }
      }
    }
  }
}
