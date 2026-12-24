package com.example

import com.example.ui.LocalBrandAlpha
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.FastOutSlowInEasing
import android.Manifest
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.core.RefreshRateHelper
import com.example.player.PlayerMode
import com.example.ui.PlexoApp
import com.example.ui.PlexoIntro
import com.example.ui.PlexoViewModel
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

class MainActivity : ComponentActivity() {

  private val viewModel: PlexoViewModel by viewModels()
  private var inPipMode by mutableStateOf(false)
  private var introFinished = false

  // Picture-in-picture buttons: Previous, Play/Pause, Next and "keep listening" (headphones).
  private var listenInBackground = false
  private val pipReceiver =
    object : android.content.BroadcastReceiver() {
      override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
        val pm = viewModel.playerManager
        when (intent?.action) {
          PIP_PREV -> pm.skipPrevious()
          PIP_PLAY -> pm.togglePlayPause()
          PIP_NEXT -> pm.skipNext()
          PIP_LISTEN -> {
            // Close the floating window but keep the sound playing.
            listenInBackground = true
            moveTaskToBack(true)
          }
        }
      }
    }

  private fun pipAction(action: String, iconRes: Int, title: String, req: Int): android.app.RemoteAction? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
    val pi =
      android.app.PendingIntent.getBroadcast(
        this, req, android.content.Intent(action).setPackage(packageName),
        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
      )
    return android.app.RemoteAction(android.graphics.drawable.Icon.createWithResource(this, iconRes), title, title, pi)
  }

  private fun pipParams(): PictureInPictureParams? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
    val st = viewModel.playerUiState.value
    val ratio =
      if (st.videoWidth > 0 && st.videoHeight > 0) {
        val r = st.videoWidth.toFloat() / st.videoHeight
        when {
          r > 2.39f -> Rational(239, 100)
          r < 0.42f -> Rational(42, 100)
          else -> Rational(st.videoWidth, st.videoHeight)
        }
      } else Rational(16, 9)
    val listen = pipAction(PIP_LISTEN, R.drawable.ic_pip_headphones, "Keep listening", 1)
    val prev = pipAction(PIP_PREV, android.R.drawable.ic_media_previous, "Previous", 2)
    val play =
      pipAction(
        PIP_PLAY,
        if (st.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
        if (st.isPlaying) "Pause" else "Play", 3
      )
    val next = pipAction(PIP_NEXT, android.R.drawable.ic_media_next, "Next", 4)
    val max = runCatching { maxNumPictureInPictureActions }.getOrDefault(3)
    // 🎧 always shows. With room for only three buttons it replaces Previous.
    val actions = (if (max >= 4) listOf(listen, prev, play, next) else listOf(listen, play, next)).filterNotNull().take(max.coerceAtLeast(1))
    return PictureInPictureParams.Builder().setAspectRatio(ratio).setActions(actions).build()
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    com.example.ui.TourPrefs.init(this)
    com.example.ui.WhatsNew.init(this)
    com.example.ui.components.HudStyle.init(this)
    com.example.core.packs.Packs.init(this)
    com.example.core.packs.Looks.init(this)
    runCatching {
      val f = android.content.IntentFilter().apply { addAction(PIP_PREV); addAction(PIP_PLAY); addAction(PIP_NEXT); addAction(PIP_LISTEN) }
      ContextCompat.registerReceiver(this, pipReceiver, f, ContextCompat.RECEIVER_NOT_EXPORTED)
    }
    // Keep the floating window's Play/Pause button in step with the player.
    lifecycleScope.launch {
      viewModel.playerUiState
        .map { Triple(it.isPlaying, it.videoWidth, it.videoHeight) }
        .distinctUntilChanged()
        .collect { if (inPipMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) pipParams()?.let { p -> runCatching { setPictureInPictureParams(p) } } }
    }
    // Crash reports, safe mode and quick settings load first, so even a start-up crash is caught.
    com.example.core.CrashReporter.install(this)
    // Proxy and region first, before anything connects.
    com.example.core.NetSettings.init(this)
    com.example.core.ExtrasPrefs.init(this)
    com.example.core.EqualizerPrefs.init(this)
    com.example.reco.Reco.init(this)
    com.example.core.Bloom.init(this)
    com.example.core.SubStyle.init(this)
    com.example.reco.FeedPrepJob.schedule(applicationContext)
    // 1.2: a daily background check that notifies when a new version is out.
    com.example.core.UpdateNotifyJob.schedule(applicationContext)
    // 1.3: smart downloads of new subscription videos, if turned on.
    com.example.data.SmartDownloads.init(applicationContext)
    if (com.example.data.SmartDownloads.settings.value.enabled) com.example.data.SmartDownloadJob.schedule(applicationContext)
    com.example.core.DeviceProfile.init(this)
    com.example.core.LiteImages.install(this)
    com.example.net.SiteCheck.init(this)
    // A recreated activity (e.g. rotation) has already shown the intro.
    introFinished = savedInstanceState != null || com.example.core.CorePrefs.liteMode.value
    if (savedInstanceState == null && com.example.core.CorePrefs.liteMode.value) com.example.core.UpdateChecker.autoCheck()
    enableEdgeToEdge()
    applyImmersiveFullscreen()
    applyRefreshRate()
    handleShareOrViewIntent(intent)
    handleLiteShortcut(intent)
    handleUpdateTap(intent)

    setContent {
      // Lite mode changes take effect right away: screen speed, and the app-icon shortcut label.
      val lite by com.example.core.CorePrefs.liteMode.collectAsState()
      LaunchedEffect(lite) {
        if (lite) {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            window.attributes = window.attributes.apply { preferredDisplayModeId = 0 }
          }
        } else {
          RefreshRateHelper.force120Hz(this@MainActivity)
        }
        updateLiteShortcut(lite)
      }
      // Match the screen to the video's frame rate while it plays in the full player.
      val fps by com.example.player.PlaybackStats.frameRate.collectAsState()
      val pState by viewModel.playerUiState.collectAsState()
      val videoShowing = pState.playerMode == PlayerMode.VIDEO_FULL && pState.isPlaying
      LaunchedEffect(videoShowing, fps, lite) {
        if (lite) return@LaunchedEffect
        if (!(videoShowing && RefreshRateHelper.matchVideo(this@MainActivity, fps))) {
          RefreshRateHelper.force120Hz(this@MainActivity)
        }
      }
      // Lite mode skips the opening animation.
      var showIntro by rememberSaveable { mutableStateOf(!com.example.core.CorePrefs.liteMode.value) }
      val notificationPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

      LaunchedEffect(showIntro) {
        if (!showIntro && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          val granted =
            ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) ==
              PackageManager.PERMISSION_GRANTED
          if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
          }
        }
      }

      // The intro builds the icon, then the app rises up from the bottom like a card while the
      // icon glides into the header. The feed starts loading the moment the intro starts.
      var appMounted by rememberSaveable { mutableStateOf(!showIntro) }
      var appReady by remember { mutableStateOf(false) }
      val reveal = remember { Animatable(if (showIntro) 0f else 1f) }
      val brandAlpha = remember { mutableFloatStateOf(if (showIntro) 0f else 1f) }
      Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (appMounted) {
          Box(
            Modifier.fillMaxSize().graphicsLayer {
              val e = FastOutSlowInEasing.transform(((reveal.value - 0.04f) / 0.86f).coerceIn(0f, 1f))
              translationY = size.height * 0.6f * (1f - e)
              val s = 0.9f + 0.1f * e
              scaleX = s
              scaleY = s
              val corner = 32.dp.toPx() * (1f - e)
              shape = RoundedCornerShape(corner)
              clip = e < 1f
            }
          ) {
            CompositionLocalProvider(LocalBrandAlpha provides brandAlpha) {
              PlexoApp(
                viewModel = viewModel,
                inPipMode = inPipMode,
                onRequestPip = { tryEnterPip() }
              )
            }
          }
          LaunchedEffect(Unit) {
            withFrameNanos { }
            withFrameNanos { }
            appReady = true
          }
        }
        // First-launch tour: once, right after the intro (or again from Settings → About).
        val tourShow by com.example.ui.TourPrefs.show.collectAsState()
        androidx.compose.animation.AnimatedVisibility(
          visible = tourShow && !showIntro && appMounted,
          enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(400)),
          exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(380)) +
            androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(380), targetScale = 1.06f)
        ) {
          com.example.ui.FirstLaunchTour(onDone = { com.example.ui.TourPrefs.done() }, onImport = { viewModel.importLibrary(it) })
        }
        // 1.2 Cascade: what's new, once after updating (or again from Settings → About).
        com.example.ui.WhatsNewOverlay(appReady = !tourShow && !showIntro && appMounted)
        // Bedtime mode: a warm, soft tint over the whole app (touches go through).
        val bedNow by viewModel.bedtimeNow.collectAsState()
        if (bedNow && appMounted) Box(Modifier.fillMaxSize().background(Color(0xFFFF8A00).copy(alpha = 0.11f)))
        // App lock and Kids lock screens sit above everything.
        val locked by com.example.ui.privacy.AppLockState.locked.collectAsState()
        val kidsOn by com.example.core.Bloom.kidsLock.collectAsState()
        val kidsUsed by com.example.core.Bloom.kidsUsedMin.collectAsState()
        val kidsLimit by com.example.core.Bloom.kidsLimit.collectAsState()
        if (kidsOn && kidsLimit > 0 && kidsUsed >= kidsLimit && appMounted) {
          LaunchedEffect(Unit) { viewModel.playerManager.pauseIfPlaying() }
          com.example.ui.privacy.KidsTimeUpScreen()
        }
        if (locked && appMounted) com.example.ui.privacy.AppLockScreen()
        // Incognito and App lock: the preview in recent apps is hidden.
        val incog by com.example.core.Bloom.incognito.collectAsState()
        val appLockOn by com.example.core.Bloom.appLock.collectAsState()
        LaunchedEffect(incog, appLockOn) { hideFromRecents(incog || appLockOn) }
        if (showIntro) {
          PlexoIntro(
            reveal = reveal,
            appReady = { appReady },
            brandAlpha = brandAlpha,
            // Touching the view model creates it, which starts loading the feed.
            onWarmUp = { viewModel.hashCode() },
            onRevealApp = {
              if (!introFinished) {
                introFinished = true
                viewModel.onStart()
                com.example.core.UpdateChecker.autoCheck()
              }
              appMounted = true
            },
            onFinished = { showIntro = false }
          )
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    listenInBackground = false
    applyImmersiveFullscreen()
    applyRefreshRate()
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (hasFocus) {
      applyImmersiveFullscreen()
      applyRefreshRate()
    }
  }

  private fun applyImmersiveFullscreen() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val lp = window.attributes
      if (lp.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES) {
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        window.attributes = lp
      }
    }
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    controller.systemBarsBehavior =
      WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    controller.hide(WindowInsetsCompat.Type.statusBars())
  }

  override fun onNewIntent(intent: android.content.Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleShareOrViewIntent(intent)
    handleLiteShortcut(intent)
    handleUpdateTap(intent)
  }

  /** Tapped the "new version" notification: show the update card. */
  private fun handleUpdateTap(intent: android.content.Intent?) {
    if (intent?.getBooleanExtra(com.example.core.UpdateNotifyJob.EXTRA_OPEN_UPDATE, false) != true) return
    intent.removeExtra(com.example.core.UpdateNotifyJob.EXTRA_OPEN_UPDATE)
    com.example.core.UpdateChecker.check(manual = false)
  }

  /** Long-press the app icon → "Lite mode on/off". */
  private fun handleLiteShortcut(intent: android.content.Intent?) {
    if (intent?.action != ACTION_TOGGLE_LITE) return
    val on = !com.example.core.CorePrefs.liteMode.value
    com.example.core.CorePrefs.setLiteMode(on)
    android.widget.Toast.makeText(this, if (on) "Lite mode on" else "Lite mode off", android.widget.Toast.LENGTH_SHORT).show()
    intent.action = android.content.Intent.ACTION_MAIN
  }

  private fun updateLiteShortcut(lite: Boolean) {
    runCatching {
      val shortcut =
        androidx.core.content.pm.ShortcutInfoCompat.Builder(this, "lite_mode")
          .setShortLabel(if (lite) "Lite mode off" else "Lite mode on")
          .setLongLabel(if (lite) "Turn Lite mode off" else "Turn Lite mode on")
          .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(this, R.mipmap.ic_launcher))
          .setIntent(
            android.content.Intent(this, MainActivity::class.java)
              .setAction(ACTION_TOGGLE_LITE)
              .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
          )
          .build()
      androidx.core.content.pm.ShortcutManagerCompat.pushDynamicShortcut(this, shortcut)
    }
  }

  private fun applyRefreshRate() {
    if (com.example.core.CorePrefs.liteMode.value) return
    val st = viewModel.playerUiState.value
    val fps = com.example.player.PlaybackStats.frameRate.value
    if (st.playerMode == PlayerMode.VIDEO_FULL && st.isPlaying && RefreshRateHelper.matchVideo(this, fps)) return
    RefreshRateHelper.force120Hz(this)
  }

  companion object {
    const val ACTION_TOGGLE_LITE = "app.cinora.TOGGLE_LITE"
    const val PIP_PREV = "app.cinora.PIP_PREV"
    const val PIP_PLAY = "app.cinora.PIP_PLAY"
    const val PIP_NEXT = "app.cinora.PIP_NEXT"
    const val PIP_LISTEN = "app.cinora.PIP_LISTEN"
  }

  private fun handleShareOrViewIntent(intent: android.content.Intent?) {
    if (intent == null) return
    // Home-screen widget: carry on a video, or open Search.
    when (intent.action) {
      com.example.ui.ContinueWidget.ACTION_RESUME -> {
        intent.getStringExtra(com.example.ui.ContinueWidget.EXTRA_ID)?.let { viewModel.resumeHistoryById(it) }
        return
      }
      com.example.ui.ContinueWidget.ACTION_SEARCH -> { viewModel.toggleSearchBar(true); return }
    }
    // "Open with Cinora" for videos and music on the phone.
    val data = intent.data
    val type = intent.type ?: data?.let { contentResolver.getType(it) }
    if (intent.action == android.content.Intent.ACTION_VIEW && data != null &&
      (data.scheme == "content" || data.scheme == "file") &&
      (type?.startsWith("video/") == true || type?.startsWith("audio/") == true)
    ) {
      viewModel.playLocalFile(data, type)
      return
    }
    val urlText =
      when (intent.action) {
        android.content.Intent.ACTION_VIEW -> intent.dataString
        android.content.Intent.ACTION_SEND -> intent.getStringExtra(android.content.Intent.EXTRA_TEXT)
        else -> null
      }
    if (!urlText.isNullOrBlank()) {
      viewModel.handleIncomingWebLink(urlText)
    }
  }

  override fun onStop() {
    super.onStop()
    if (!isChangingConfigurations) com.example.ui.privacy.AppLockState.onStop()
    com.example.ui.ContinueWidget.refresh(this)
    // Background play off: pause when the app goes away or the screen turns off
    // (not for the floating window, and never in audio-only mode, which is meant for the background).
    if (!com.example.core.CorePrefs.backgroundPlay.value && !isChangingConfigurations && !inPipMode &&
      !com.example.player.AudioOnly.on.value
    ) {
      viewModel.playerManager.pauseIfPlaying()
    }
  }

  /** Hides the app's picture in recent apps (Android 13+); older phones use a secure window. */
  private fun hideFromRecents(hide: Boolean) {
    if (Build.VERSION.SDK_INT >= 33) {
      setRecentsScreenshotEnabled(!hide)
    } else if (hide) {
      window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    } else {
      window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    }
  }

  override fun onDestroy() {
    runCatching { unregisterReceiver(pipReceiver) }
    super.onDestroy()
  }

  override fun onStart() {
    super.onStart()
    com.example.core.Bloom.init(this)
    com.example.core.SubStyle.init(this)
    com.example.ui.privacy.AppLockState.onStart()
    // First launch: the view model starts when the intro ends. After that, on every start.
    if (introFinished) viewModel.onStart()
  }

  /** Keyboard and Bluetooth remote: only while a video is open full size. */
  private fun remoteKeysActive(): Boolean =
    com.example.core.Bloom.remoteKeys.value &&
      viewModel.playerUiState.value.let { it.currentItem != null && it.playerMode == com.example.player.PlayerMode.VIDEO_FULL }

  override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
    // Arrow, centre and page keys go to the video before the screen's own focus moves.
    if (event.action == android.view.KeyEvent.ACTION_DOWN && remoteKeysActive() &&
      event.keyCode in listOf(
        android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT, android.view.KeyEvent.KEYCODE_DPAD_CENTER,
        android.view.KeyEvent.KEYCODE_PAGE_UP, android.view.KeyEvent.KEYCODE_PAGE_DOWN
      ) && com.example.player.RemoteKeys.onKey(event.keyCode, event)
    ) return true
    if (event.action == android.view.KeyEvent.ACTION_UP && remoteKeysActive() &&
      event.keyCode in listOf(android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT, android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_PAGE_UP, android.view.KeyEvent.KEYCODE_PAGE_DOWN)
    ) return true
    return super.dispatchKeyEvent(event)
  }

  override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
    // Letters, space and Enter: only when nothing on screen used them (so typing still works).
    if (remoteKeysActive() && com.example.player.RemoteKeys.onKey(keyCode, event)) return true
    return super.onKeyDown(keyCode, event)
  }

  override fun onUserLeaveHint() {
    super.onUserLeaveHint()
    val playerState = viewModel.playerUiState.value
    // Leaving the app while a video plays (full player or mini player) continues it in a floating window.
    if (viewModel.pipOnLeave.value && playerState.currentItem != null && playerState.isPlaying) {
      tryEnterPip()
    }
  }

  override fun onPictureInPictureModeChanged(
    isInPictureInPictureMode: Boolean,
    newConfig: Configuration
  ) {
    super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
    inPipMode = isInPictureInPictureMode
    if (!isInPictureInPictureMode) {
      // The floating window was closed with ✕ (the app did not come back to the front): stop the video.
      // "Keep listening" closes it too, but the sound carries on.
      if (!listenInBackground && lifecycle.currentState == androidx.lifecycle.Lifecycle.State.CREATED) {
        viewModel.playerManager.dismissPlayer()
      }
    }
  }

  private fun tryEnterPip() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
      packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    ) {
      listenInBackground = false
      val params = pipParams() ?: PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
      runCatching { enterPictureInPictureMode(params) }
    }
  }
}
