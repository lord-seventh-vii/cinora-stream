package com.example.ui.screens

import com.example.ui.components.PluginIcon
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import com.example.ui.components.drawSeekTrack
import com.example.ui.components.drawSeekThumb
import androidx.compose.material.icons.filled.VoiceOverOff
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Subject
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.ClosedCaptionOff
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.ThumbDownOffAlt
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.ThumbUpOffAlt
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.RadioButton
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.layout
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.zIndex
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.blur
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Link
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.PlaylistEntity
import com.example.data.VideoNoteEntity
import com.example.player.MediaKind
import com.example.player.PlayerMode
import com.example.player.PlayerUiState
import com.example.player.PlexoMediaItem
import com.example.player.formatDurationMs
import com.example.player.isVerticalVideo
import com.example.plugins.SponsorBlockCategory
import com.example.plugins.SponsorBlockSegment
import com.example.ui.components.FlowMusicTrackRow
import com.example.ui.components.FlowVideoFeedCard
import com.example.ui.theme.AppearanceSettings
import com.example.ui.theme.FlowCyan
import com.example.ui.theme.LocalAppearanceSettings
import com.example.ui.theme.PlexoAmbientBackdrop
import com.example.ui.theme.PlayerBackdropStyle
import com.example.ui.theme.PlexoSurfaceCard
import com.example.ui.theme.harmonicCoverPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged

@kotlin.OptIn(ExperimentalLayoutApi::class)
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerOverlay(
  player: Player?,
  playerState: PlayerUiState,
  appearanceSettings: AppearanceSettings,
  inPipMode: Boolean,
  isSubscribedCreator: Boolean,
  playlists: List<PlaylistEntity>,
  notesForCurrentVideo: List<VideoNoteEntity>,
  wifiOnlyDefault: Boolean,
  onMinimize: () -> Unit,
  onEnterPip: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onSeekBy: (Long) -> Unit,
  onSkipNext: () -> Unit,
  onSkipPrevious: () -> Unit,
  onSelectSpeed: (Float) -> Unit,
  onHoldBoost: (Boolean) -> Unit,
  onSetAudioOnly: (Boolean) -> Unit = {},
  /** Study mode: this lecture was opened from Study mode and Focus mode is on. */
  studyFocus: Boolean = false,
  /** This video was opened from Study mode. */
  isStudyLecture: Boolean = false,
  onMarkDoubt: (Long) -> Unit = {},
  onExplainDifferently: () -> Unit = {},
  onToggleRepeatOne: () -> Unit,
  onSetSleepTimerMinutes: (Int) -> Unit,
  onToggleAutoPlayNext: (Boolean) -> Unit,
  onToggleSponsorBlock: (Boolean) -> Unit,
  onToggleSponsorCategory: (String) -> Unit,
  onToggleSubtitles: () -> Unit,
  onSelectSubtitle: (com.example.plugins.SubtitleTrack?) -> Unit = {},
  onSelectQuality: (String) -> Unit,
  onSelectAudio: (String) -> Unit = {},
  stackedCards: Boolean = true,
  lockPortrait: Boolean = false,
  ambienceScene: String = "None",
  ambienceSettings: com.example.ui.ambience.AmbienceSettings = com.example.ui.ambience.AmbienceSettings(),
  togetherEnabled: Boolean = false,
  togetherActive: Boolean = false,
  togetherRoom: com.example.together.TogetherRoom? = null,
  onTogetherChat: (String) -> Unit = {},
  onTogetherReact: (String) -> Unit = {},
  onOpenTogether: () -> Unit = {},
  togetherActions: TogetherActions? = null,
  togetherTalking: String? = null,
  onOpenMusicModes: () -> Unit = {},
  onToggleFavorite: () -> Unit,
  onToggleSubscribe: () -> Unit,
  onCreatePlaylist: (String) -> Unit,
  onAddToPlaylist: (String) -> Unit,
  onEnqueueDownload: (String, String?, Boolean) -> Unit,
  onAddNote: (Long, String) -> Unit,
  onDeleteNote: (Long) -> Unit,
  onPlayQueueItem: (List<PlexoMediaItem>, Int) -> Unit,
  onLoadMoreRelated: () -> Unit,
  onOpenChannel: (String, String?, String?, String) -> Unit = { _, _, _, _ -> },
  showSaveToPlaylist: Boolean = true,
  showDownload: Boolean = true,
  onAddToBinge: (() -> Unit)? = null,
  showMusicModes: Boolean = true,
  onDislike: () -> Unit = {},
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val activity = context as? Activity
  val colors = MaterialTheme.colorScheme
  val anime4kOn by com.example.player.Anime4K.active.collectAsState()
  val item = playerState.currentItem ?: return
  val isPortraitVideo = isVerticalVideo(playerState.videoWidth, playerState.videoHeight, item.kind)

  var isFullscreen by remember { mutableStateOf(false) }
  // Split screen (1.2 Cascade): with another app beside or below, Cinora never turns the screen.
  // In a short window the video fills it; in a taller one the video sits on top with the details below.
  val splitConfig = androidx.compose.ui.platform.LocalConfiguration.current
  val inSplit = remember(splitConfig) { activity?.isInMultiWindowMode == true && activity?.isInPictureInPictureMode != true }
  var splitFilled by remember { mutableStateOf(false) }
  LaunchedEffect(inSplit, splitConfig.screenHeightDp) {
    if (!com.example.core.Bloom.splitLayout.value) return@LaunchedEffect
    val short = inSplit && splitConfig.screenHeightDp < 400
    if (short && !isFullscreen) { isFullscreen = true; splitFilled = true }
    else if (!short && splitFilled) { isFullscreen = false; splitFilled = false }
  }
  var showControls by remember { mutableStateOf(true) }
  var isScrubbing by remember { mutableStateOf(false) }
  var showRecommended by remember { mutableStateOf(false) }
  // Top edge of the full-screen "Up next" strip; touches below it belong to the strip, not the video.
  var recPanelTopPx by remember { mutableFloatStateOf(Float.MAX_VALUE) }
  fun inRecPanel(y: Float): Boolean = showRecommended && isFullscreen && y >= recPanelTopPx
  var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
  var ambientFrame by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
  var backProgress by remember { mutableFloatStateOf(0f) }
  val backShown by animateFloatAsState(backProgress, spring(stiffness = Spring.StiffnessMedium), label = "predictiveBack")
  val liteMode by com.example.core.CorePrefs.liteMode.collectAsState()
  val statsOn by com.example.core.CorePrefs.statsPanel.collectAsState()
  // Flow-style extras: which player buttons to show, lyrics, equaliser, casting, dislikes.
  val playerButtons by com.example.core.ExtrasPrefs.playerButtons.collectAsState()
  val lyricsOn by com.example.core.ExtrasPrefs.lyrics.collectAsState()
  val rydOn by com.example.core.ExtrasPrefs.returnDislikes.collectAsState()
  var showLyrics by remember { mutableStateOf(false) }
  var showEqualizer by remember { mutableStateOf(false) }
  var showCast by remember { mutableStateOf(false) }
  var showSleepMenu by remember { mutableStateOf(false) }
  val castState by com.example.core.DlnaCast.state.collectAsState()
  // Ambient glow: only the video's colours, never its picture. A tiny 8x5 sample every 2.5 seconds,
  // heavily blurred and slowly blended, so the page glows like the video without showing frames.
  // "Live picture" (Settings → Appearance) brings back the glow that follows the video: a 48x27 copy, twice a second.
  val pageGlow by com.example.core.ExtrasPrefs.pageGlow.collectAsState()
  val liveGlow = pageGlow == "Live"
  LaunchedEffect(playerViewRef, playerState.isPlaying, isFullscreen, liteMode, liveGlow) {
    val tv = playerViewRef?.videoSurfaceView as? android.view.TextureView ?: return@LaunchedEffect
    val frames =
      Array(3) {
        if (liveGlow) android.graphics.Bitmap.createBitmap(48, 27, android.graphics.Bitmap.Config.ARGB_8888)
        else android.graphics.Bitmap.createBitmap(8, 5, android.graphics.Bitmap.Config.ARGB_8888)
      }
    var n = 0
    while (!isFullscreen && !liteMode) {
      if (tv.isAvailable && playerState.isPlaying) {
        val bmp = frames[n++ % frames.size]
        runCatching { tv.getBitmap(bmp) }.onSuccess { ambientFrame = it }
      }
      kotlinx.coroutines.delay(if (liveGlow) 500L else 2500L)
    }
  }
  var scrubTargetMs by remember { mutableStateOf(0L) }
  var isViewportDragging by remember { mutableStateOf(false) }
  // ---- Full screen that grows out of the video's own spot ----
  // fsP: 0 = video in its place on the page, 1 = video filling the screen (still on the page layout).
  // A landscape video also turns sideways while it grows, so the real screen rotation at the end is invisible.
  val fsP = remember { Animatable(0f) }
  val fsDensity = androidx.compose.ui.platform.LocalDensity.current
  var fsDragging by remember { mutableStateOf(false) }
  var fsDragP by remember { mutableFloatStateOf(0f) }
  // In full screen, swiping down shrinks the video from all sides, following the finger (0..1).
  var fsExitPull by remember { mutableFloatStateOf(0f) }
  val fsExitShown by animateFloatAsState(
    targetValue = if (fsDragging && isFullscreen) fsExitPull else 0f,
    animationSpec = if (fsDragging) snap() else spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
    label = "fsExit"
  )
  var fsBusy by remember { mutableStateOf(false) }
  var rootW by remember { mutableFloatStateOf(0f) }
  var rootH by remember { mutableFloatStateOf(0f) }
  val fsEase = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)
  // Always kept between 0 and 1: a spring can overshoot a little, and negative sizes crash Android.
  fun fsProgress(): Float = (if (fsDragging && !isFullscreen) fsDragP else fsP.value).coerceIn(0f, 1f)

  // True while the video has finished growing and the phone is being turned to landscape.
  var fsRotating by remember { mutableStateOf(false) }

  fun enterFullscreenAnimated(from: Float = 0f) {
    if (isFullscreen || fsBusy) return
    fsBusy = true
    coroutineScope.launch {
      try {
        fsP.snapTo(from)
        val ms = (560 * (1f - from)).toInt().coerceAtLeast(200)
        fsP.animateTo(1f, tween(ms, easing = fsEase))
        val needsTurn = !isPortraitVideo && !lockPortrait && rootH > rootW && !(inSplit && com.example.core.Bloom.splitLayout.value)
        if (needsTurn) {
          // Turn the phone first and keep the turned video on screen until the screen really is
          // landscape; switching layouts before that is what made it flicker.
          fsRotating = true
          kotlinx.coroutines.withTimeoutOrNull(1500) {
            snapshotFlow { rootW > rootH }.first { it }
            // One more frame so the landscape layout has been measured.
            withFrameNanos { }
          }
        }
        isFullscreen = true
        fsP.snapTo(0f)
      } finally {
        fsRotating = false
        fsBusy = false
      }
    }
  }

  fun exitFullscreenAnimated(from: Float = 1f) {
    if (!isFullscreen || fsBusy) return
    fsBusy = true
    coroutineScope.launch {
      try {
        // Back on the page layout, drawn exactly where full screen was, then shrink into place.
        fsP.snapTo(from)
        val wasLandscape = rootW > rootH
        isFullscreen = false
        // Wait for the screen to actually turn back (if it does) before shrinking.
        if (wasLandscape && !lockPortrait) {
          kotlinx.coroutines.withTimeoutOrNull(900) {
            snapshotFlow { rootH > rootW }.first { it }
            withFrameNanos { }
          }
        }
        fsP.animateTo(0f, tween(600, easing = fsEase))
      } finally {
        fsBusy = false
      }
    }
  }

  fun cancelGrow(from: Float) {
    coroutineScope.launch {
      fsP.snapTo(from)
      fsP.animateTo(0f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
    }
  }
  var showSpeedSheet by remember { mutableStateOf(false) }
  var showQualitySheet by remember { mutableStateOf(false) }
  var showPlayerSettings by remember { mutableStateOf(false) }
  var showPlaylistDialog by remember { mutableStateOf(false) }
  var showDownloadDialog by remember { mutableStateOf(false) }
  var showMoreDetails by remember(item.id) { mutableStateOf(false) }
  var isDisliked by remember(item.id) { mutableStateOf(false) }
  var selectedDetailTab by remember { mutableIntStateOf(0) } // 0 = Related, 1 = Comments, 2 = Queue, 3 = Notes
  var commentsOpen by remember(item.id) { mutableStateOf(false) }
  val commentsVideoId = remember(item.id, item.uri) { com.example.plugins.YouTubePluginEngine.extractVideoIdFromItem(item) }
  if (commentsOpen) {
    CommentsSheet(
      videoId = commentsVideoId,
      initial = playerState.activeComments,
      onSeekTo = onSeekTo,
      onDismiss = { commentsOpen = false }
    )
  }
  var noteInput by remember { mutableStateOf("") }
  var newPlaylistName by remember { mutableStateOf("") }
  var downloadModeChoice by remember { mutableStateOf("VIDEO") }
  var downloadWifiOnly by remember(wifiOnlyDefault) { mutableStateOf(wifiOnlyDefault) }
  var hudLabel by remember { mutableStateOf<String?>(null) }
  var hudIsBrightness by remember { mutableStateOf(true) }
  var showChapters by remember { mutableStateOf(false) }
  var showCaptions by remember { mutableStateOf(false) }
  // ---- Study mode (Experimental Lab) ----
  val studyOn by com.example.study.StudyPrefs.enabled.collectAsState()
  val cleanBoardOn by com.example.study.StudyPrefs.cleanBoard.collectAsState()
  val boardLook by com.example.study.StudyPrefs.boardLook.collectAsState()
  val boardCatcherOn by com.example.study.StudyPrefs.boardCatcher.collectAsState()
  var focusShowAll by remember(item.id) { mutableStateOf(false) }
  val studyFocusNow = studyOn && studyFocus && !focusShowAll
  // Kids lock: no comments.
  val kidsNoComments by com.example.core.Bloom.kidsLock.collectAsState()
  LaunchedEffect(kidsNoComments) { if (kidsNoComments && selectedDetailTab == 1) selectedDetailTab = 0 }
  var showNoteDialog by remember { mutableStateOf(false) }
  var noteAtMs by remember { mutableStateOf(0L) }
  var studyMenu by remember { mutableStateOf(false) }
  var dualSubsOn by remember { mutableStateOf(true) }
  val studyFeat by com.example.study.StudyFeatures.on.collectAsState()
  fun sf(key: String) = studyOn && (studyFeat[key] ?: false)
  val pomoEnd by com.example.study.StudyPomodoro.endMs.collectAsState()
  val pomoPhase by com.example.study.StudyPomodoro.phase.collectAsState()
  // Clean board engine: works only while switched on and the video plays, about 4 frames a second.
  val cleanBoardEngine = remember { com.example.study.CleanBoardEngine(context.applicationContext) }
  androidx.compose.runtime.DisposableEffect(Unit) { onDispose { cleanBoardEngine.close() } }
  LaunchedEffect(item.id) { cleanBoardEngine.reset(); cleanBoardEngine.videoId = item.id; cleanBoardEngine.videoTitle = item.title }
  val latestPlaying by rememberUpdatedState(playerState.isPlaying)
  val latestVw by rememberUpdatedState(playerState.videoWidth)
  val latestVh by rememberUpdatedState(playerState.videoHeight)
  val latestCatcher by rememberUpdatedState(boardCatcherOn)
  LaunchedEffect(studyOn, cleanBoardOn, playerViewRef, inPipMode) {
    if (!studyOn || !cleanBoardOn || inPipMode) return@LaunchedEffect
    if (com.example.study.CleanBoardModel.state.value !is com.example.study.CleanBoardModel.State.Ready) {
      com.example.study.CleanBoardModel.ensure(context.applicationContext)
    }
    cleanBoardEngine.run(
      view = { playerViewRef?.videoSurfaceView as? android.view.TextureView },
      videoW = { latestVw },
      videoH = { latestVh },
      active = { latestPlaying },
      catcherOn = { latestCatcher }
    )
  }
  val boardsSaved by cleanBoardEngine.saved.collectAsState()
  LaunchedEffect(boardsSaved) { if (boardsSaved > 0) { hudIsBrightness = false; hudLabel = "Board caught 📸" } }
  LaunchedEffect(studyFocusNow) { if (studyFocusNow) selectedDetailTab = 3 else if (selectedDetailTab == 3) selectedDetailTab = 0 }
  val audioOnly by com.example.player.AudioOnly.on.collectAsState()
  val audioPower by com.example.core.ExtrasPrefs.audioOnlyPower.collectAsState()
  // Chapters are always on now (no longer a Superpower).
  val shownChapters = item.chapters
  var resizeMode by remember(item.id) { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
  // Fit / fill / stretch are drawn by scaling the picture, so changes glide instead of jumping.
  val stretchX = remember(item.id) { Animatable(1f) }
  val stretchY = remember(item.id) { Animatable(1f) }
  var viewW by remember { mutableIntStateOf(0) }
  var viewH by remember { mutableIntStateOf(0) }
  var pinchLive by remember { mutableStateOf(false) }
  var multiTouch by remember { mutableStateOf(false) }
  var lastScaledMode by remember(item.id) { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
  val latestSpeed by rememberUpdatedState(playerState.playbackSpeed)
  val latestSelectSpeed by rememberUpdatedState(onSelectSpeed)
  fun scalesFor(mode: Int): Pair<Float, Float> {
    var vw = playerState.videoWidth
    var vh = playerState.videoHeight
    if (vw <= 0 || vh <= 0) player?.videoSize?.let { vw = (it.width * it.pixelWidthHeightRatio).toInt(); vh = it.height }
    if (mode == AspectRatioFrameLayout.RESIZE_MODE_FIT || vw <= 0 || vh <= 0 || viewW <= 0 || viewH <= 0) return 1f to 1f
    val va = vw.toFloat() / vh
    val sa = viewW.toFloat() / viewH
    val fitW = if (va > sa) viewW.toFloat() else viewH * va
    val fitH = if (va > sa) viewW / va else viewH.toFloat()
    val sx = (viewW / fitW).coerceIn(1f, 4f)
    val sy = (viewH / fitH).coerceIn(1f, 4f)
    return if (mode == AspectRatioFrameLayout.RESIZE_MODE_FILL) sx to sy else maxOf(sx, sy).let { it to it }
  }
  LaunchedEffect(resizeMode, viewW, viewH, playerState.videoWidth, playerState.videoHeight, pinchLive) {
    if (pinchLive) return@LaunchedEffect
    val (tx, ty) = scalesFor(resizeMode)
    if (resizeMode == lastScaledMode && stretchX.value == stretchX.targetValue) {
      // Only the screen size changed (rotation, fullscreen): follow it without a show.
      stretchX.snapTo(tx); stretchY.snapTo(ty)
    } else {
      lastScaledMode = resizeMode
      launch { stretchX.animateTo(tx, tween(560, easing = FastOutSlowInEasing)) }
      launch { stretchY.animateTo(ty, tween(560, easing = FastOutSlowInEasing)) }
    }
  }

  val audioManager = remember(context) {
    context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
  }
  // Quiet mode 🤫: offered every time the volume is turned down to zero or nearly zero
  // (it asks again the next time the volume goes up and back down).
  val quietOn by com.example.core.ExtrasPrefs.quietMode.collectAsState()
  val quietAsk by com.example.core.ExtrasPrefs.quietAsk.collectAsState()
  var askQuiet by remember { mutableStateOf(false) }
  LaunchedEffect(playerState.isPlaying, quietOn, quietAsk) {
    val am = audioManager ?: return@LaunchedEffect
    if (!playerState.isPlaying || quietOn || !quietAsk) return@LaunchedEffect
    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    // "Nearly zero": the lowest step, or under 7% of full volume on phones with many steps.
    val lowMark = maxOf(1, (max * 0.07f).toInt())
    fun isLow(v: Int) = v <= lowMark
    var wasLow = isLow(am.getStreamVolume(AudioManager.STREAM_MUSIC))
    while (true) {
      kotlinx.coroutines.delay(500)
      val low = isLow(am.getStreamVolume(AudioManager.STREAM_MUSIC))
      if (low && !wasLow) askQuiet = true
      if (!low) askQuiet = false
      wasLow = low
    }
  }
  // While Quiet mode is on, turning the volume up switches it off (if that option is on).
  val quietAutoOff by com.example.core.ExtrasPrefs.quietAutoOff.collectAsState()
  LaunchedEffect(quietOn, quietAutoOff) {
    val am = audioManager ?: return@LaunchedEffect
    if (!quietOn || !quietAutoOff) return@LaunchedEffect
    var last = am.getStreamVolume(AudioManager.STREAM_MUSIC)
    while (true) {
      kotlinx.coroutines.delay(400)
      val v = am.getStreamVolume(AudioManager.STREAM_MUSIC)
      if (v > last) {
        com.example.core.ExtrasPrefs.setQuietMode(false)
        android.widget.Toast.makeText(context, "Quiet mode turned off", android.widget.Toast.LENGTH_SHORT).show()
        break
      }
      last = v
    }
  }
  var volPercent by remember { mutableFloatStateOf(-1f) }
  val maxVolume = remember(audioManager) {
    audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
  }
  var volumeLevel by remember(audioManager) {
    mutableIntStateOf(audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 8)
  }
  // Volume buttons on the phone: hand full control back to the phone's volume (undo the fine trim).
  LaunchedEffect(audioManager, quietOn) {
    val am = audioManager ?: return@LaunchedEffect
    while (true) {
      kotlinx.coroutines.delay(500)
      val v = am.getStreamVolume(AudioManager.STREAM_MUSIC)
      if (v != volumeLevel && !isViewportDragging) {
        volumeLevel = v
        volPercent = -1f
        if (!quietOn && (player?.volume ?: 1f) < 1f) player?.volume = 1f
      }
    }
  }
  // Brightness is shown as the phone's own slider does (a curve), so 100% really is full brightness
  // and the first swipe starts from where the phone already is, not from a made-up 50%.
  var brightnessFraction by remember {
    mutableFloatStateOf(
      activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f }?.let { Math.pow(it.toDouble(), 1 / 2.2).toFloat() }
        ?: run {
          val v = runCatching { android.provider.Settings.System.getInt(context.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) }.getOrNull()
          val sys = android.content.res.Resources.getSystem()
          val id = sys.getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
          val max = (if (id != 0) runCatching { sys.getInteger(id) }.getOrNull() else null)?.takeIf { it > 0 } ?: 255
          v?.let { Math.pow((it.toFloat() / max).coerceIn(0f, 1f).toDouble(), 1 / 2.2).toFloat() } ?: 0.6f
        }
    )
  }
  fun applyBrightness(p: Float) {
    activity?.window?.let { w ->
      val lp = w.attributes
      lp.screenBrightness = if (p >= 0.995f) 1f else Math.pow(p.toDouble(), 2.2).toFloat().coerceIn(0.01f, 1f)
      w.attributes = lp
    }
  }
  // Leaving the player hands brightness back to the phone (auto-brightness and sunlight boost included).
  androidx.compose.runtime.DisposableEffect(Unit) {
    onDispose {
      activity?.window?.let { w ->
        val lp = w.attributes
        lp.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        w.attributes = lp
      }
    }
  }

  val latestPosMs by rememberUpdatedState(playerState.positionMs)
  val latestDurMs by rememberUpdatedState(playerState.durationMs)
  val latestOnSeekTo by rememberUpdatedState(onSeekTo)
  val latestOnMinimize by rememberUpdatedState(onMinimize)

  BackHandler(enabled = !inPipMode) {
    when {
      showPlayerSettings -> showPlayerSettings = false
      showSpeedSheet || showQualitySheet -> {
        showSpeedSheet = false
        showQualitySheet = false
      }
      isFullscreen -> exitFullscreenAnimated()
      else -> onMinimize()
    }
  }
  // Predictive back: as the back gesture starts, the player shrinks towards the mini player,
  // and lets go into it when the gesture finishes (or springs back if cancelled).
  androidx.activity.compose.PredictiveBackHandler(
    enabled = !inPipMode && !isFullscreen && !showPlayerSettings && !showSpeedSheet && !showQualitySheet
  ) { progress ->
    try {
      progress.collect { backProgress = it.progress }
      onMinimize()
      backProgress = 0f
    } catch (e: kotlinx.coroutines.CancellationException) {
      backProgress = 0f
      throw e
    }
  }

  if (showLyrics) {
    LyricsSheet(item = item, positionMs = playerState.positionMs, onSeek = onSeekTo, onDismiss = { showLyrics = false })
  }
  if (showEqualizer) EqualizerSheet(onDismiss = { showEqualizer = false })
  if (showCast) {
    CastSheet(
      item = item,
      positionMs = playerState.positionMs,
      // The TV takes over: pause the phone.
      onStartCasting = { if (playerState.isPlaying) onTogglePlayPause() },
      // Back on the phone, carrying on from where the TV got to.
      onStopCasting = { at -> if (at > 0) onSeekTo(at); showCast = false },
      onDismiss = { showCast = false }
    )
  }

  LaunchedEffect(isFullscreen, fsRotating, isPortraitVideo, lockPortrait, inSplit) {
    val act = activity ?: return@LaunchedEffect
    val w = act.window
    val controller = WindowCompat.getInsetsController(w, w.decorView)
    controller.systemBarsBehavior =
      WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    // Plexo animates the video itself, so the screen turn happens in one clean step.
    runCatching {
      w.attributes = w.attributes.apply { rotationAnimation = android.view.WindowManager.LayoutParams.ROTATION_ANIMATION_JUMPCUT }
    }
    if (inSplit && com.example.core.Bloom.splitLayout.value) {
      act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      if (isFullscreen) controller.hide(WindowInsetsCompat.Type.systemBars())
    } else if (isFullscreen || fsRotating) {
      act.requestedOrientation =
        if (isPortraitVideo || lockPortrait) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
      controller.hide(WindowInsetsCompat.Type.systemBars())
    } else {
      // Together mode keeps the phone upright.
      act.requestedOrientation =
        if (lockPortrait) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      controller.hide(WindowInsetsCompat.Type.systemBars())
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      onHoldBoost(false)
      activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      activity?.window?.let { w ->
        val controller = WindowCompat.getInsetsController(w, w.decorView)
        controller.show(WindowInsetsCompat.Type.navigationBars())
        controller.hide(WindowInsetsCompat.Type.statusBars())
      }
    }
  }

  // The pop-up fades soon after the last change; while a finger keeps moving it stays.
  LaunchedEffect(hudLabel) {
    if (hudLabel != null) {
      delay(750L)
      hudLabel = null
    }
  }

  LaunchedEffect(showControls, playerState.isPlaying, isScrubbing, showPlayerSettings, showSpeedSheet, showQualitySheet) {
    // Buttons fade after 3 s while playing, and after 6 s when paused.
    if (showControls && !isScrubbing && !showPlayerSettings && !showSpeedSheet && !showQualitySheet) {
      delay(if (playerState.isPlaying) 3000L else 6000L)
      showControls = false
    }
  }

  if (showPlaylistDialog) {
    val customPlaylists = remember(playlists) { playlists.filter { !it.isSmart } }
    AlertDialog(
      onDismissRequest = { showPlaylistDialog = false },
      title = { Text("Save to Playlist") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            OutlinedTextField(
              value = newPlaylistName,
              onValueChange = { newPlaylistName = it },
              placeholder = { Text("New playlist name") },
              singleLine = true,
              modifier = Modifier.weight(1f).testTag("player_new_playlist_input")
            )
            Button(
              onClick = {
                if (newPlaylistName.isNotBlank()) {
                  onCreatePlaylist(newPlaylistName)
                  newPlaylistName = ""
                }
              },
              modifier = Modifier.testTag("player_create_playlist_btn")
            ) {
              Text("Create")
            }
          }
          if (customPlaylists.isEmpty()) {
            Text(
              "No custom playlists yet. Create one above!",
              style = MaterialTheme.typography.bodySmall,
              color = colors.onSurfaceVariant
            )
          } else {
            customPlaylists.forEach { pl ->
              PlexoSurfaceCard(
                cornerRadius = 14.dp,
                onClick = {
                  onAddToPlaylist(pl.id)
                  showPlaylistDialog = false
                },
                modifier = Modifier.fillMaxWidth().testTag("pick_playlist_${pl.id}")
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Icon(Icons.Filled.PlaylistAdd, contentDescription = null, tint = colors.primary)
                  Text(pl.name, style = MaterialTheme.typography.titleSmall)
                }
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showPlaylistDialog = false }) { Text("Close") }
      }
    )
  }

  if (showDownloadDialog) {
    val downloadableVideoVariants =
      remember(item.id, item.qualities) {
        item.qualities.filter {
          !it.url.contains(".m3u8", ignoreCase = true) &&
            !it.label.contains("DASH", ignoreCase = true) &&
            it.url.startsWith("http")
        }.distinctBy { it.label }
      }
    val hasAdaptiveHdOr4k = remember(downloadableVideoVariants) {
      downloadableVideoVariants.any { it.audioUrl != null }
    }
    val downloadQualityChoices =
      remember(downloadableVideoVariants) {
        if (downloadableVideoVariants.isNotEmpty()) downloadableVideoVariants.map { it.label }
        else listOf("2160p (4K)", "1440p (2K)", "1080p", "720p", "480p", "360p")
      }
    var selectedDownloadQuality by remember(item.id, downloadQualityChoices) {
      // Best quality first, always.
      mutableStateOf(downloadQualityChoices.firstOrNull() ?: "Best")
    }

    AlertDialog(
      onDismissRequest = { showDownloadDialog = false },
      title = { Text("Download") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          if (item.isLocalFile) {
            Text(
              "This video is already stored locally on your phone.",
              style = MaterialTheme.typography.bodyMedium
            )
          } else {
            Text("Choose format for offline playback:", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              FilterChip(
                selected = downloadModeChoice == "VIDEO",
                onClick = { downloadModeChoice = "VIDEO" },
                label = { Text("Video (MP4)") },
                modifier = Modifier.testTag("dl_choice_video")
              )
              FilterChip(
                selected = downloadModeChoice == "AUDIO_ONLY",
                onClick = { downloadModeChoice = "AUDIO_ONLY" },
                label = { Text("Audio Track Only") },
                modifier = Modifier.testTag("dl_choice_audio")
              )
            }
            // Sizes: video + its sound track, worked out in the background.
            val sizes = remember(item.id) { androidx.compose.runtime.mutableStateMapOf<String, Long>() }
            LaunchedEffect(item.id, downloadableVideoVariants) {
              val audioOnlyUrl = downloadableVideoVariants.firstNotNullOfOrNull { it.audioUrl } ?: item.audioUri
              com.example.data.StreamSize.of(audioOnlyUrl)?.let { sizes["__audio"] = it }
              downloadableVideoVariants.forEach { v ->
                launch {
                  val video = com.example.data.StreamSize.of(v.url, v.headers)
                  val audio = if (v.audioUrl != null) com.example.data.StreamSize.of(v.audioUrl) else 0L
                  if (video != null && audio != null) sizes[v.label] = video + audio
                  else if (video != null) sizes[v.label] = video
                }
              }
            }
            if (downloadModeChoice == "AUDIO_ONLY") {
              Text(
                "Sound only · " + com.example.data.StreamSize.label(sizes["__audio"]),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
              )
            }
            if (downloadModeChoice == "VIDEO") {
              Text("Quality", style = MaterialTheme.typography.titleSmall)
              Column(
                modifier =
                  Modifier.fillMaxWidth().heightIn(max = 300.dp).clip(RoundedCornerShape(14.dp))
                    .background(colors.onSurface.copy(alpha = 0.05f))
                    .verticalScroll(rememberScrollState())
              ) {
                downloadQualityChoices.forEach { qLabel ->
                  val picked = selectedDownloadQuality == qLabel
                  Row(
                    modifier =
                      Modifier
                        .fillMaxWidth()
                        .background(if (picked) colors.primary.copy(alpha = 0.12f) else Color.Transparent)
                        .clickable { selectedDownloadQuality = qLabel }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("dl_quality_${qLabel.replace(" ", "_")}"),
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    RadioButton(selected = picked, onClick = { selectedDownloadQuality = qLabel }, modifier = Modifier.size(24.dp))
                    Text(
                      qLabel,
                      style = MaterialTheme.typography.bodyLarge,
                      fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Normal,
                      modifier = Modifier.weight(1f).padding(start = 12.dp)
                    )
                    val bytes = sizes[qLabel]
                    Text(
                      if (bytes != null) com.example.data.StreamSize.label(bytes)
                      else if (downloadableVideoVariants.isEmpty()) "—" else "…",
                      style = MaterialTheme.typography.labelLarge,
                      color = colors.onSurfaceVariant
                    )
                  }
                }
              }
              if (hasAdaptiveHdOr4k) {
                Text(
                  "HD to 8K downloads join picture and sound on your phone, so they play offline.",
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.onSurfaceVariant
                )
              }
            }
            val dlSettings = remember { com.example.data.DownloadSettings.peekSettings(context) }
            if (item.pluginId?.contains("youtube") == true && dlSettings.youtubeFullThrottle) {
              YoutubeThrottleWarning()
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text("Wi-Fi Only", style = MaterialTheme.typography.titleSmall)
              Switch(
                checked = downloadWifiOnly,
                onCheckedChange = { downloadWifiOnly = it },
                modifier = Modifier.testTag("dl_wifi_switch")
              )
            }
          }
        }
      },
      confirmButton = {
        if (!item.isLocalFile) {
          Button(
            onClick = {
              onEnqueueDownload(
                downloadModeChoice,
                if (downloadModeChoice == "VIDEO") selectedDownloadQuality else null,
                downloadWifiOnly
              )
              showDownloadDialog = false
            },
            modifier = Modifier.testTag("dl_confirm_btn")
          ) {
            Text("Start Download")
          }
        }
      },
      dismissButton = {
        TextButton(onClick = { showDownloadDialog = false }) { Text("Cancel") }
      }
    )
  }

  val appearance = LocalAppearanceSettings.current
  val visibleSponsorSegments =
    remember(playerState.sponsorSegments, playerState.activeSponsorCategories, playerState.sponsorBlockEnabled) {
      if (!playerState.sponsorBlockEnabled) emptyList()
      else playerState.sponsorSegments.filter {
        it.category.lowercase() in playerState.activeSponsorCategories
      }
    }
  val videoViewportModifier =
    when {
      inPipMode || isFullscreen -> Modifier.fillMaxSize()
      isPortraitVideo -> Modifier.fillMaxWidth().fillMaxHeight(0.62f + 0.38f * fsProgress())
      else -> {
        // Match the video's own shape so there are no black bars to form a hard box.
        val ratio =
          if (playerState.videoWidth > 0 && playerState.videoHeight > 0)
            (playerState.videoWidth.toFloat() / playerState.videoHeight).coerceIn(1.3f, 2.4f)
          else 16f / 9f
        if (lockPortrait && rootW > 0f && fsProgress() > 0f) {
          // Together mode stays upright: grow the box's height towards the full screen.
          val hPx = (rootW / ratio + (rootH - rootW / ratio) * fsProgress()).coerceAtLeast(1f)
          Modifier.fillMaxWidth().height(with(fsDensity) { hPx.toDp() })
        } else {
          Modifier.fillMaxWidth().aspectRatio(ratio)
        }
      }
    }

  Box(
    modifier =
      modifier.fillMaxSize()
        .onGloballyPositioned {
          rootW = it.size.width.toFloat()
          rootH = it.size.height.toFloat()
        }
        .graphicsLayer {
          if (backShown > 0.001f) {
            val k = 1f - 0.12f * backShown
            scaleX = k
            scaleY = k
            translationY = size.height * 0.08f * backShown
            shape = RoundedCornerShape((32f * backShown).dp)
            clip = true
          }
        }
        .background(if (inPipMode || isFullscreen) Color.Black else colors.background)
  ) {
    if (!inPipMode && !isFullscreen && !liteMode) {
      PlexoAmbientBackdrop(seedKey = item.id, seedImageUrl = item.thumbnailPath)
      ambientFrame?.let { frame ->
        androidx.compose.animation.Crossfade(
          targetState = frame,
          animationSpec = if (liveGlow) tween(450) else tween(2000, easing = androidx.compose.animation.core.LinearEasing),
          label = "ambientGlow"
        ) { f ->
          Box(modifier = Modifier.fillMaxSize()) {
            androidx.compose.foundation.Image(
              bitmap = f.asImageBitmap(),
              contentDescription = null,
              contentScale = ContentScale.Crop,
              filterQuality = if (liveGlow) androidx.compose.ui.graphics.FilterQuality.Medium else androidx.compose.ui.graphics.FilterQuality.High,
              modifier =
                if (liveGlow) Modifier.fillMaxSize().alpha(0.9f)
                else Modifier.fillMaxSize().blur(90.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Rectangle).alpha(0.75f)
            )
          }
        }
        Box(
          Modifier.fillMaxSize().background(
            // Even, light veil over the whole glow so text stays readable all the way down the page.
            Brush.verticalGradient(0f to colors.background.copy(alpha = 0.22f), 1f to colors.background.copy(alpha = 0.38f))
          )
        )
      }
    }

    if (ambienceScene != "None" && !inPipMode && !isFullscreen) {
      val saving = com.example.ui.ambience.rememberBatterySaving()
      // Rest the scene while the app is in the background.
      val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
      var appVisible by remember { mutableStateOf(true) }
      DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
          if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) appVisible = false
          if (e == androidx.lifecycle.Lifecycle.Event.ON_START) appVisible = true
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
      }
      // Smooth blend when the scene changes (e.g. a new video picks a new scene).
      androidx.compose.animation.Crossfade(targetState = ambienceScene, animationSpec = tween(900), label = "ambienceMorph") { sceneNow ->
      com.example.ui.ambience.AmbienceScene(
        scene = sceneNow,
        modifier = Modifier.fillMaxSize(),
        speed = ambienceSettings.speed,
        blurDp = ambienceSettings.blur,
        opacity = ambienceSettings.opacity,
        paused = (ambienceSettings.pauseOnSaver && saving) || !appVisible,
        level = { com.example.player.MusicFx.level },
        customUri = ambienceSettings.customUri,
        customIsPhoto = ambienceSettings.customIsPhoto
      )
      }
      // Soft veil so titles, buttons and cards stay readable over any scene.
      Box(
        Modifier.fillMaxSize().background(
          Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.30f), 0.35f to Color.Black.copy(alpha = 0.42f), 1f to Color.Black.copy(alpha = 0.55f))
        )
      )
    }

    if (togetherRoom != null && !inPipMode && !isFullscreen) {
      TogetherAmbience(mode = togetherRoom.mode, modifier = Modifier.fillMaxSize())
    }

    // The page darkens to black while the video grows over it.
    if (!isFullscreen && !inPipMode) {
      Box(Modifier.fillMaxSize().graphicsLayer { alpha = fsProgress() }.background(Color.Black))
    }

    Column(modifier = Modifier.fillMaxSize()) {
      Box(
        modifier =
          Modifier
            .zIndex(2f)
            // The grow / shrink is worked out here, during layout, from the screen size of this very
            // frame, so the first frame after the phone turns is already right (no flicker).
            .layout { measurable, constraints ->
              val pl = measurable.measure(constraints)
              val rw = constraints.maxWidth.toFloat()
              val rh = constraints.maxHeight.toFloat()
              layout(pl.width, pl.height) {
                pl.placeWithLayer(0, 0) {
                  if (isFullscreen) {
                    // Swiping down in full screen: the picture shrinks from all sides with the finger.
                    val pull = fsExitShown.coerceIn(0f, 1f)
                    val k = 1f - 0.32f * pull
                    scaleX = k
                    scaleY = k
                    if (pull > 0.01f) {
                      shape = RoundedCornerShape((28f * pull).dp)
                      clip = true
                    }
                  } else {
                    val p = fsProgress()
                    val bw = pl.width.toFloat()
                    val bh = pl.height.toFloat()
                    if (p > 0f && bw > 0f && bh > 0f && rw > 0f && rh > 0f && rw < 100_000f && rh < 100_000f) {
                      val turns = !isPortraitVideo && !lockPortrait && rh > rw
                      val full =
                        if (turns) minOf(rh / bw, rw / bh)
                        else if (isPortraitVideo || lockPortrait) 1f // these grow by size instead
                        else minOf(rw / bw, rh / bh)
                      val k = 1f + (full - 1f) * p
                      scaleX = k
                      scaleY = k
                      rotationZ = if (turns) 90f * p else 0f
                      // The video sits at the top of the page; move its centre to the screen's centre.
                      translationX = (rw / 2f - bw / 2f) * p
                      translationY = (rh / 2f - bh / 2f) * p
                      // Rounded corners while it travels, square when it lands.
                      val r = (22f * kotlin.math.sin(p * Math.PI.toFloat())).coerceAtLeast(0f)
                      if (r > 0.5f) {
                        shape = RoundedCornerShape(r.dp)
                        clip = true
                      }
                    }
                  }
                }
              }
            }
            .then(videoViewportModifier)
            .background(if (inPipMode || isFullscreen) Color.Black else Color.Transparent)
            .pointerInput(Unit) {
              detectTapGestures(
                onTap = { pos -> if (!inRecPanel(pos.y)) showControls = !showControls },
                onDoubleTap = { offset ->
                  if (inRecPanel(offset.y)) {
                    // A double tap on the Up next strip must not skip the video.
                  } else if (offset.x < size.width / 2f) {
                    onSeekBy(-10_000L)
                    hudIsBrightness = false
                    hudLabel = "-10s"
                  } else {
                    onSeekBy(10_000L)
                    hudIsBrightness = false
                    hudLabel = "+10s"
                  }
                },
                onPress = press@{ pressPos ->
                  if (inRecPanel(pressPos.y)) return@press
                  var boosted = false
                  val boostJob =
                    coroutineScope.launch {
                      delay(320L)
                      if (!isViewportDragging && !multiTouch) {
                        boosted = true
                        onHoldBoost(true)
                      }
                    }
                  tryAwaitRelease()
                  boostJob.cancel()
                  if (boosted) onHoldBoost(false)
                }
              )
            }
            .pointerInput(Unit) {
              // Two fingers:
              //  - spreading towards the corners -> fill the screen (crops the edges)
              //  - spreading towards the left and right sides -> stretch the picture to the screen
              //  - pinching in -> back to the normal fitted picture
              //  - both fingers swiping up / down (controls hidden) -> faster / slower, and it stays
              // The picture follows the fingers, then glides to its final size on release.
              val speedSteps = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)
              awaitEachGesture {
                val first = awaitFirstDown(requireUnconsumed = false)
                if (inRecPanel(first.position.y)) return@awaitEachGesture
                var zoomTotal = 1f
                var startVec: Offset? = null
                var lastVec: Offset? = null
                var startCentroid: Offset? = null
                var kind = 0 // 0 undecided, 1 resize, 2 speed
                val baseX = stretchX.value
                val baseY = stretchY.value
                val modeAtStart = resizeMode
                val speedAllowed = !showControls
                try {
                  do {
                    val event = awaitPointerEvent()
                    val down = event.changes.filter { it.pressed }
                    if (down.size >= 2) {
                      multiTouch = true
                      val a2 = down[0].position
                      val b2 = down[1].position
                      val centroid = (a2 + b2) / 2f
                      if (startVec == null) { startVec = b2 - a2; startCentroid = centroid }
                      zoomTotal *= event.calculateZoom()
                      lastVec = b2 - a2
                      val moveY = centroid.y - startCentroid!!.y
                      if (kind == 0) {
                        if (speedAllowed && abs(moveY) > 56.dp.toPx() && abs(zoomTotal - 1f) < 0.12f) kind = 2
                        else if (abs(zoomTotal - 1f) > 0.06f) kind = 1
                      }
                      if (kind == 2) {
                        val cur = latestSpeed
                        val idx = speedSteps.indexOfFirst { it >= cur - 0.01f }.let { if (it < 0) speedSteps.lastIndex else it }
                        val next = if (moveY < 0) speedSteps.getOrElse(idx + 1) { speedSteps.last() } else speedSteps.getOrElse(idx - 1) { speedSteps.first() }
                        latestSelectSpeed(next)
                        hudIsBrightness = false
                        hudLabel = "Speed ${if (next % 1f == 0f) next.toInt().toString() else next.toString()}×  · locked"
                        kind = 3 // done for this swipe
                      } else if (kind == 1) {
                        pinchLive = true
                        val sv = startVec!!
                        val nowVec = lastVec!!
                        val v = if (nowVec.getDistance() > sv.getDistance()) nowVec else sv
                        val sideways = abs(v.y) < abs(v.x) * 0.45f
                        val z = zoomTotal.coerceIn(0.8f, 2.6f)
                        val lx = if (z >= 1f || baseX > 1f) (baseX * z).coerceIn(0.85f, 4f) else 1f
                        val ly = if (sideways && z > 1f) baseY else if (z >= 1f || baseY > 1f) (baseY * z).coerceIn(0.85f, 4f) else 1f
                        coroutineScope.launch { stretchX.snapTo(lx); stretchY.snapTo(ly) }
                      }
                      event.changes.forEach { it.consume() }
                    }
                  } while (event.changes.any { it.pressed })
                } finally {
                  if (kind == 1) {
                    val sv = startVec ?: Offset(1f, 0f)
                    val nowVec = lastVec ?: sv
                    val v = if (nowVec.getDistance() > sv.getDistance()) nowVec else sv
                    val sideways = abs(v.y) < abs(v.x) * 0.45f
                    when {
                      zoomTotal > 1.1f -> {
                        resizeMode = if (sideways) AspectRatioFrameLayout.RESIZE_MODE_FILL else AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        hudIsBrightness = false
                        hudLabel = if (sideways) "Stretch to screen" else "Fill screen"
                      }
                      zoomTotal < 0.92f -> {
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        hudIsBrightness = false
                        hudLabel = "Fit to screen"
                      }
                      else -> resizeMode = modeAtStart
                    }
                    lastScaledMode = -1 // always glide after a pinch
                  }
                  pinchLive = false
                  multiTouch = false
                }
              }
            }
            .pointerInput(audioManager) {
              val slopPx = viewConfiguration.touchSlop
              awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val startPos = down.position
                // Swiping through the Up next strip scrolls the strip; it never seeks the video.
                if (inRecPanel(startPos.y)) return@awaitEachGesture
                var totalDx = 0f
                var totalDy = 0f
                var mode = 0 // 0 = undecided, 1 = horizontal seek, 2 = side brightness/volume, 3 = centre swipe up/down
                var seekStartMs = latestPosMs
                var seekTargetMs = seekStartMs
                var volAcc = 0f
                val widthPx = size.width.coerceAtLeast(1).toFloat()
                val heightPx = size.height.coerceAtLeast(1).toFloat()

                try {
                  while (true) {
                    val event = awaitPointerEvent()
                    val pressedCount = event.changes.count { it.pressed }
                    if (pressedCount > 1) {
                      if (mode == 1) {
                        isScrubbing = false
                      }
                      break
                    }
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                      if (mode == 1 && latestDurMs > 0L) {
                        latestOnSeekTo(seekTargetMs)
                      } else if (mode == 4) {
                        val threshold = 72.dp.toPx()
                        if (totalDy < -threshold) showRecommended = true
                        else if (totalDy > threshold) exitFullscreenAnimated(1f - 0.32f * fsExitPull)
                      } else if (mode == 3) {
                        val threshold = 72.dp.toPx()
                        if (!isFullscreen) {
                          // Swipe up: the video has been growing with the finger; finish or settle back.
                          if (totalDy < -threshold || fsDragP > 0.35f) enterFullscreenAnimated(fsDragP)
                          else if (totalDy > threshold) latestOnMinimize()
                          else if (fsDragP > 0f) cancelGrow(fsDragP)
                        } else if (totalDy > threshold) {
                          exitFullscreenAnimated(1f - 0.32f * fsExitPull)
                        }
                      }
                      break
                    }
                    val dx = change.position.x - change.previousPosition.x
                    val dy = change.position.y - change.previousPosition.y
                    totalDx += dx
                    totalDy += dy

                    if (mode == 0 && (abs(totalDx) > slopPx || abs(totalDy) > slopPx)) {
                      mode =
                        when {
                          abs(totalDx) > abs(totalDy) -> 1
                          // Not fullscreen: vertical swipes only toggle fullscreen / minimize.
                          !isFullscreen -> 3
                          // Fullscreen: the sides always adjust brightness (left) and volume (right).
                          startPos.x <= widthPx * 0.3f || startPos.x >= widthPx * 0.7f -> 2
                          // Centre with the controls showing: swipe up brings the recommended videos.
                          showControls -> 4
                          else -> 3
                        }
                      isViewportDragging = true
                      if (mode == 1) {
                        seekStartMs = latestPosMs
                        isScrubbing = true
                      }
                    }

                    if (mode == 3 || mode == 4) {
                      change.consume()
                      fsDragging = true
                      if (!isFullscreen) fsDragP = (-totalDy / (heightPx * 1.6f)).coerceIn(0f, 1f)
                      else if (totalDy > 0f) fsExitPull = (totalDy / (heightPx * 0.9f)).coerceIn(0f, 1f)
                    }
                    if (mode == 1) {
                      change.consume()
                      val totalSpanMs = minOf(120_000L, latestDurMs.coerceAtLeast(60_000L))
                      val deltaMs = ((totalDx / widthPx) * totalSpanMs).toLong()
                      val maxDur = latestDurMs.coerceAtLeast(1L)
                      seekTargetMs = (seekStartMs + deltaMs).coerceIn(0L, maxDur)
                      val diffSec = (seekTargetMs - seekStartMs) / 1000L
                      val sign = if (diffSec >= 0) "+" else ""
                      hudIsBrightness = false
                      scrubTargetMs = seekTargetMs
                      hudLabel = "${sign}${diffSec}s  (${formatDurationMs(seekTargetMs)})"
                    } else if (mode == 4) {
                      change.consume()
                      hudIsBrightness = false
                      hudLabel =
                        when {
                          totalDy < -40f -> "Release for recommended"
                          totalDy > 40f -> "Release to exit fullscreen"
                          else -> null
                        }
                    } else if (mode == 3) {
                      change.consume()
                      hudIsBrightness = false
                      hudLabel =
                        when {
                          totalDy < -40f && !isFullscreen -> "Release for fullscreen"
                          totalDy > 40f && isFullscreen -> "Release to exit fullscreen"
                          totalDy > 40f -> "Release to minimize"
                          else -> null
                        }
                    } else if (mode == 2) {
                      change.consume()
                      // A full-height swipe covers about 80%, so each percent is easy to land on.
                      val delta = -dy / (heightPx * 1.25f)
                      if (startPos.x < widthPx / 2f) {
                        brightnessFraction = (brightnessFraction + delta).coerceIn(0.05f, 1.0f)
                        applyBrightness(brightnessFraction)
                        hudIsBrightness = true
                        hudLabel = "Brightness ${(brightnessFraction * 100).toInt()}%"
                      } else if (audioManager != null) {
                        // Smooth volume, 1% at a time: the phone's volume gets the nearest step above,
                        // and the player trims the rest, so there are no 7% jumps between phone steps.
                        if (volPercent < 0f) volPercent = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / maxVolume.coerceAtLeast(1)
                        volPercent = (volPercent + delta * 100f).coerceIn(0f, 100f)
                        val target = volPercent / 100f * maxVolume
                        val stream = kotlin.math.ceil(target - 0.001f).toInt().coerceIn(0, maxVolume)
                        if (stream != audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)) {
                          audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, stream, 0)
                        }
                        if (!quietOn) player?.volume = if (stream > 0) (target / stream).coerceIn(0f, 1f) else 0f
                        volumeLevel = stream
                        hudIsBrightness = false
                        hudLabel = "Volume ${volPercent.toInt()}%"
                      }
                    }
                  }
                } finally {
                  isViewportDragging = false
                  fsDragging = false
                  fsDragP = 0f
                  fsExitPull = 0f
                  isScrubbing = false
                }
              }
            }
      ) {
        // HDR needs the direct video surface (the normal view shows HDR dull and grey).
        val hdrSurface = playerState.selectedQuality.contains("HDR", true)
        androidx.compose.runtime.DisposableEffect(hdrSurface) {
          if (hdrSurface && android.os.Build.VERSION.SDK_INT >= 26) {
            activity?.window?.colorMode = android.content.pm.ActivityInfo.COLOR_MODE_HDR
          }
          onDispose {
            if (android.os.Build.VERSION.SDK_INT >= 26) activity?.window?.colorMode = android.content.pm.ActivityInfo.COLOR_MODE_DEFAULT
          }
        }
        val subStyle by com.example.core.SubStyle.style.collectAsState()
        androidx.compose.runtime.key(hdrSurface) {
        AndroidView(
          factory = { ctx ->
            (android.view.LayoutInflater.from(ctx).inflate(
              if (hdrSurface) com.example.R.layout.plexo_player_surface else com.example.R.layout.plexo_player_texture, null
            ) as PlayerView).apply {
              useController = false
              this.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
              layoutParams =
                FrameLayout.LayoutParams(
                  ViewGroup.LayoutParams.MATCH_PARENT,
                  ViewGroup.LayoutParams.MATCH_PARENT
                )
              playerViewRef = this
            }
          },
          update = { view ->
            val targetPlayer =
              if (playerState.playerMode == PlayerMode.VIDEO_FULL || inPipMode) player else null
            if (view.player !== targetPlayer) {
              view.player = targetPlayer
            }
            view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            // Fill / stretch: grow the picture frame; the player view clips it to the screen.
            view.clipChildren = true
            view.findViewById<android.view.View>(androidx.media3.ui.R.id.exo_content_frame)?.let { frame ->
              frame.scaleX = stretchX.value
              frame.scaleY = stretchY.value
            }
            view.subtitleView?.visibility = if (quietOn) android.view.View.GONE else android.view.View.VISIBLE
            com.example.core.SubStyle.apply(view.subtitleView, subStyle)
          },
          onRelease = { view -> view.player = null },
          modifier =
            Modifier
              .onSizeChanged { viewW = it.width; viewH = it.height }
              .clipToBounds()
              .then(
            if (inPipMode || isFullscreen || hdrSurface) Modifier.fillMaxSize()
            else
              // Feather the bottom edge of the picture so it melts into the glow below it.
              Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithContent {
                  drawContent()
                  drawRect(
                    brush = Brush.verticalGradient(0.86f to Color.Black, 1f to Color.Transparent),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                  )
                }
              )
        )
        }

        // "Glass pill" subtitles: the current line in a frosted pill (drawn here instead of the player's own).
        if (subStyle.background == 4 && !quietOn && !inPipMode) {
          com.example.ui.components.GlassSubtitles(player = player, style = subStyle, fullscreen = isFullscreen, modifier = Modifier.fillMaxSize())
        }

        // Clean board (Study mode): the remembered board over the teacher, drawn by the GPU.
        if (studyOn && cleanBoardOn && !inPipMode && !hdrSurface) {
          val boardFrame by cleanBoardEngine.frame.collectAsState()
          com.example.ui.study.CleanBoardLayer(
            frame = boardFrame,
            look = boardLook,
            videoWidth = playerState.videoWidth,
            videoHeight = playerState.videoHeight,
            scaleX = stretchX.value,
            scaleY = stretchY.value
          )
        }

        // Ambient fill: the black bars show a soft, blurred copy of the picture (full screen only).
        if (isFullscreen && !inPipMode) {
          AmbientBarFill(
            playerView = playerViewRef,
            videoWidth = playerState.videoWidth,
            videoHeight = playerState.videoHeight,
            fitMode = resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT,
            playing = playerState.isPlaying,
            modifier = Modifier.fillMaxSize()
          )
        }

        if (showNoteDialog) {
          var noteText by remember { mutableStateOf("") }
          androidx.compose.material3.AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            title = { Text("✍️ Note at ${formatDurationMs(noteAtMs)}") },
            text = {
              androidx.compose.material3.OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                placeholder = { Text("What should you remember here?") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
              )
            },
            confirmButton = {
              androidx.compose.material3.TextButton(
                enabled = noteText.isNotBlank(),
                onClick = { onAddNote(noteAtMs, noteText.trim()); showNoteDialog = false; hudIsBrightness = false; hudLabel = "Note saved ✍️" }
              ) { Text("Save") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { showNoteDialog = false }) { Text("Cancel") } }
          )
        }

        if (showCaptions) {
          CaptionListSheet(
            tracks = item.subtitles,
            enabled = playerState.subtitlesEnabled,
            selectedLabel = playerState.subtitleLabel,
            onPick = { onSelectSubtitle(it); showCaptions = false },
            onDismiss = { showCaptions = false }
          )
        }

        if (showChapters && item.chapters.isNotEmpty()) {
          ChapterListSheet(
            chapters = item.chapters,
            positionMs = playerState.positionMs,
            thumbnail = item.thumbnailPath,
            storyboard = item.storyboard,
            onPick = { onSeekTo(it); showChapters = false },
            onDismiss = { showChapters = false }
          )
        }

        // Dual subtitles: two languages at once (Study mode lectures, or any video with the 1.1 switch).
        val bloomDual by com.example.core.Bloom.dualSubs.collectAsState()
        val dualTop by com.example.core.Bloom.firstLang.collectAsState()
        val dualBottom by com.example.core.Bloom.secondLang.collectAsState()
        if (((isStudyLecture && sf("dualsubs") && dualSubsOn) || bloomDual) && !quietOn && !inPipMode && item.subtitles.isNotEmpty()) {
          com.example.ui.study.DualSubtitles(
            item = item,
            positionMs = playerState.positionMs,
            fullscreen = isFullscreen,
            top = if (bloomDual) dualTop else "hi",
            bottom = if (bloomDual) dualBottom else "en",
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = if (isFullscreen) 64.dp else 20.dp)
          )
        }
        if (quietOn && !inPipMode) {
          QuietCaptions(
            player = player,
            item = item,
            positionMs = playerState.positionMs,
            fullscreen = isFullscreen,
            modifier =
              Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = if (isFullscreen) 64.dp else 22.dp)
          )
        }
        androidx.compose.animation.AnimatedVisibility(
          visible = askQuiet && !inPipMode && !quietOn,
          enter = fadeIn() + androidx.compose.animation.slideInVertically { -it },
          exit = fadeOut(),
          modifier = Modifier.align(Alignment.TopCenter).padding(top = if (isFullscreen) 16.dp else 44.dp)
        ) {
          Column(
            Modifier.clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.78f)).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
          ) {
            Text("Turn on Quiet mode?", color = Color.White, style = MaterialTheme.typography.titleSmall)
            Text("Captions float over the video while it's silent", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
              TextButton(onClick = { com.example.core.ExtrasPrefs.setQuietMode(true); askQuiet = false }) { Text("Turn on", color = FlowCyan) }
              TextButton(onClick = { askQuiet = false }) { Text("Not now", color = Color.White) }
              TextButton(onClick = { com.example.core.ExtrasPrefs.setQuietAsk(false); askQuiet = false }) { Text("Don't ask again", color = Color.White.copy(alpha = 0.7f)) }
            }
          }
        }
        LaunchedEffect(askQuiet) { if (askQuiet) { kotlinx.coroutines.delay(9000); askQuiet = false } }

        if (statsOn && !inPipMode) {
          PlaybackStatsPanel(
            player = player,
            quality = playerState.selectedQuality,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 10.dp, top = if (isFullscreen) 10.dp else 36.dp)
          )
        }

        // The tapped video's picture stays up until the first real frame is on screen, so there's
        // never a black flash; the spinner only appears if loading takes longer than 300 ms.
        var firstFrameShown by remember(item.id) { mutableStateOf(false) }
        DisposableEffect(player, item.id) {
          val l =
            object : Player.Listener {
              override fun onRenderedFirstFrame() { firstFrameShown = true }
            }
          player?.addListener(l)
          onDispose { player?.removeListener(l) }
        }
        LaunchedEffect(item.id, playerState.isPlaying) {
          // Fallback for players that don't report the first frame.
          if (playerState.isPlaying) { kotlinx.coroutines.delay(700); firstFrameShown = true }
        }
        val waiting =
          !inPipMode && (playerState.isResolvingStream || (playerState.isBuffering && !playerState.isPlaying))
        val posterUp = !inPipMode && (playerState.isResolvingStream || !firstFrameShown)
        var spinnerDue by remember { mutableStateOf(false) }
        LaunchedEffect(waiting) {
          spinnerDue = false
          if (waiting) { kotlinx.coroutines.delay(300); spinnerDue = true }
        }
        val showStreamLoading = posterUp || (waiting && spinnerDue)
        androidx.compose.animation.AnimatedVisibility(
          visible = showStreamLoading,
          enter = fadeIn(tween(120)),
          exit = fadeOut(tween(220)),
          modifier = Modifier.fillMaxSize()
        ) {
          val pulseTransition = rememberInfiniteTransition(label = "streamLoadingPulse")
          val pulseScale by
            pulseTransition.animateFloat(
              initialValue = 0.90f,
              targetValue = 1.18f,
              animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
              label = "streamPulseScale"
            )
          Box(modifier = Modifier.fillMaxSize().background(if (posterUp) Color.Black else Color.Transparent)) {
            if (posterUp && !item.thumbnailPath.isNullOrBlank()) {
              val thumbModel: Any =
                if (item.thumbnailPath.startsWith("http")) item.thumbnailPath
                else File(item.thumbnailPath)
              AsyncImage(
                model = thumbModel,
                contentDescription = item.title,
                contentScale = if (isFullscreen) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
              )
            }
            val dim by animateFloatAsState(if (spinnerDue) 0.35f else 0f, tween(200), label = "posterDim")
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
            if (spinnerDue) Column(
              modifier = Modifier.align(Alignment.Center).testTag("video_loading_indicator"),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              Box(contentAlignment = Alignment.Center) {
                Box(
                  modifier =
                    Modifier
                      .size(64.dp)
                      .graphicsLayer {
                        scaleX = pulseScale
                        scaleY = pulseScale
                      }
                      .clip(CircleShape)
                      .border(2.dp, FlowCyan.copy(alpha = 0.65f), CircleShape)
                )
                CircularProgressIndicator(
                  color = FlowCyan,
                  strokeWidth = 3.dp,
                  modifier = Modifier.size(44.dp)
                )
              }
              Text(
                text = if (playerState.isResolvingStream) "Loading stream..." else "Buffering...",
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                modifier =
                  Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
              )
            }
          }
        }

        if (!inPipMode) {
          androidx.compose.animation.AnimatedVisibility(
            visible = playerState.isHoldBoostActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).displayCutoutPadding().padding(top = 12.dp)
          ) {
            Row(
              modifier =
                Modifier
                  .clip(RoundedCornerShape(20.dp))
                  .background(Color.Black.copy(alpha = 0.78f))
                  .padding(horizontal = 14.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              Icon(Icons.Filled.FastForward, contentDescription = null, tint = FlowCyan, modifier = Modifier.size(16.dp))
              Text("2.0x Boost", color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
          }

          androidx.compose.animation.AnimatedVisibility(
            visible = playerState.lastSkippedSponsorCategory != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 54.dp)
          ) {
            Row(
              modifier =
                Modifier
                  .clip(RoundedCornerShape(18.dp))
                  .background(Color.Black.copy(alpha = 0.82f))
                  .padding(horizontal = 12.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              Icon(Icons.Filled.FastForward, contentDescription = null, tint = FlowCyan, modifier = Modifier.size(15.dp))
              Text(
                text = "Skipped ${playerState.lastSkippedSponsorCategory} (SponsorBlock)",
                color = Color.White,
                style = MaterialTheme.typography.labelMedium
              )
            }
          }

          if (togetherRoom != null && !inPipMode) {
            TogetherChatOverlay(
              room = togetherRoom,
              modifier = Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 16.dp)
            )
          }

          // Seek card: a preview of the video with the time you are seeking to.
          androidx.compose.animation.AnimatedVisibility(
            visible = isScrubbing && !showStreamLoading,
            enter = fadeIn(tween(100)),
            exit = fadeOut(tween(140)),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 28.dp)
          ) {
            Column(
              modifier =
                Modifier
                  .clip(RoundedCornerShape(14.dp))
                  .background(Color.Black.copy(alpha = 0.82f))
                  .padding(6.dp),
              horizontalAlignment = Alignment.CenterHorizontally
            ) {
              val thumb = item.thumbnailPath
              val board = item.storyboard
              val seekMs = if (scrubTargetMs > 0L || hudLabel != null) scrubTargetMs else playerState.positionMs
              Box(
                modifier = Modifier.size(width = 148.dp, height = 84.dp).clip(RoundedCornerShape(10.dp)).background(Color.DarkGray)
              ) {
                if (board != null) {
                  // Seek preview: the frame at the time being dragged to.
                  StoryboardFrame(board, seekMs, 148.dp, 84.dp)
                } else if (!thumb.isNullOrBlank()) {
                  AsyncImage(
                    model = if (thumb.startsWith("http")) thumb else File(thumb),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                  )
                }
              }
              Text(
                text = formatDurationMs(if (scrubTargetMs > 0L || hudLabel != null) scrubTargetMs else playerState.positionMs),
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(top = 4.dp)
              )
              shownChapters.lastOrNull { it.startMs <= seekMs }?.let { ch ->
                Text(
                  ch.title, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall,
                  maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(148.dp),
                  textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
              }
            }
          }

          // Recommended videos strip (swipe up while the controls are showing, like YouTube).
          androidx.compose.animation.AnimatedVisibility(
            visible = showRecommended && isFullscreen,
            enter = androidx.compose.animation.slideInVertically { it } + fadeIn(),
            exit = androidx.compose.animation.slideOutVertically { it } + fadeOut(),
            modifier =
              Modifier.align(Alignment.BottomCenter).onGloballyPositioned {
                recPanelTopPx = it.positionInParent().y
              }
          ) {
            Column(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.92f))))
                  .padding(top = 28.dp, bottom = 14.dp)
                  .pointerInput(Unit) {
                    awaitEachGesture {
                      val d = awaitFirstDown(requireUnconsumed = false)
                      var total = 0f
                      while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == d.id } ?: break
                        if (!ch.pressed) break
                        total += ch.position.y - ch.previousPosition.y
                        if (total > 60f) {
                          showRecommended = false
                          break
                        }
                      }
                    }
                  }
            ) {
              Text(
                text = "Up next",
                color = Color.White,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
              )
              val related = playerState.relatedItems
              if (related.isEmpty()) {
                Text(
                  "Finding similar videos...",
                  color = Color.White.copy(alpha = 0.7f),
                  modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
              }
              LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                itemsIndexed(related, key = { _, r -> "rec_" + r.id }) { idx, r ->
                  Column(
                    modifier =
                      Modifier.width(170.dp).clickable {
                        showRecommended = false
                        onPlayQueueItem(related, idx)
                      }
                  ) {
                    Box(
                      modifier = Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(10.dp)).background(Color.DarkGray)
                    ) {
                      val t = r.thumbnailPath
                      if (!t.isNullOrBlank()) {
                        AsyncImage(
                          model = if (t.startsWith("http")) t else File(t),
                          contentDescription = null,
                          contentScale = ContentScale.Crop,
                          modifier = Modifier.fillMaxSize()
                        )
                      }
                      PluginIcon(
                        pluginId = r.pluginId,
                        fallbackName = r.sourceLabel,
                        size = 18.dp,
                        modifier = Modifier.align(Alignment.TopStart).padding(5.dp)
                      )
                    }
                    Text(
                      r.title,
                      color = Color.White,
                      style = MaterialTheme.typography.labelMedium,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.padding(top = 4.dp)
                    )
                  }
                }
                item { LaunchedEffect(related.size) { if (related.isNotEmpty()) onLoadMoreRelated() } }
              }
            }
          }

          // Audio only: no picture is fetched, so show the artwork and a clear label instead.
          androidx.compose.animation.AnimatedVisibility(
            visible = audioOnly && !inPipMode,
            enter = fadeIn(tween(300)),
            exit = fadeOut(tween(300)),
            modifier = Modifier.fillMaxSize()
          ) {
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
              if (!item.thumbnailPath.isNullOrBlank()) {
                AsyncImage(
                  model = item.thumbnailPath,
                  contentDescription = null,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize().blur(28.dp).alpha(0.45f)
                )
              }
              Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!item.thumbnailPath.isNullOrBlank()) {
                  AsyncImage(
                    model = item.thumbnailPath,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth(0.42f).aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp))
                  )
                }
                Row(
                  Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 12.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Icon(Icons.Filled.Headphones, null, tint = FlowCyan, modifier = Modifier.size(18.dp))
                  Text("  Audio only · saving data", color = Color.White, style = MaterialTheme.typography.labelLarge)
                }
              }
            }
          }

          val hudStyle by com.example.ui.components.HudStyle.style.collectAsState()
          val hudTicks by com.example.ui.components.HudStyle.haptics.collectAsState()
          val levelLabel = hudLabel?.let { it.startsWith("Volume") || it.startsWith("Brightness") } == true
          var levelIsBright by remember { mutableStateOf(true) }
          if (levelLabel) levelIsBright = hudLabel!!.startsWith("Brightness")
          val fancyLevel = levelLabel && hudStyle != "classic" && !inPipMode
          androidx.compose.animation.AnimatedVisibility(
            visible = fancyLevel,
            enter = fadeIn(tween(160)) + androidx.compose.animation.slideInHorizontally(tween(260)) { if (levelIsBright) -it / 4 else it / 4 },
            exit = fadeOut(tween(260)) + androidx.compose.animation.slideOutHorizontally(tween(300)) { if (levelIsBright) -it / 5 else it / 5 },
            modifier = Modifier.fillMaxSize()
          ) {
            com.example.ui.components.GestureHud(
              style = hudStyle,
              brightness = levelIsBright,
              value = if (levelIsBright) brightnessFraction else (volPercent / 100f).coerceIn(0f, 1f),
              haptics = hudTicks,
              modifier = Modifier.fillMaxSize().displayCutoutPadding()
            )
          }
          androidx.compose.animation.AnimatedVisibility(
            visible = hudLabel != null && !fancyLevel,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
          ) {
            Row(
              modifier =
                Modifier
                  .clip(RoundedCornerShape(20.dp))
                  .background(Color.Black.copy(alpha = 0.72f))
                  .padding(horizontal = 16.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Icon(
                imageVector = hudLabel.orEmpty().let { l ->
                  when {
                    l.startsWith("Brightness") -> Icons.Filled.Brightness6
                    l.startsWith("Volume") -> Icons.Filled.VolumeUp
                    l.startsWith("Speed") -> Icons.Rounded.Speed
                    l.startsWith("Audio only") || l.startsWith("Video on") -> Icons.Filled.Headphones
                    l.startsWith("Stretch") -> Icons.Rounded.OpenInFull
                    l.startsWith("Fill") -> Icons.Rounded.Fullscreen
                    l.startsWith("Fit") -> Icons.Rounded.FitScreen
                    l.startsWith("-") -> Icons.Rounded.FastRewind
                    l.startsWith("+") -> Icons.Rounded.FastForward
                    l.contains("exit fullscreen") -> Icons.Rounded.FullscreenExit
                    l.contains("fullscreen") -> Icons.Rounded.Fullscreen
                    l.contains("recommended") -> Icons.Rounded.VideoLibrary
                    l.contains("minimize") -> Icons.Rounded.KeyboardArrowDown
                    hudIsBrightness -> Icons.Filled.Brightness6
                    else -> Icons.Rounded.PlayCircle
                  }
                },
                contentDescription = null,
                tint = FlowCyan
              )
              Text(
                text = hudLabel.orEmpty(),
                color = Color.White,
                style = MaterialTheme.typography.titleSmall
              )
            }
          }

          androidx.compose.animation.AnimatedVisibility(
            visible = showControls && !showStreamLoading,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize()
          ) {
            Box(
              modifier =
                Modifier
                  .fillMaxSize()
                  .background(
                    Brush.verticalGradient(
                      listOf(
                        Color.Black.copy(alpha = 0.48f),
                        Color.Black.copy(alpha = 0.14f),
                        Color.Black.copy(alpha = 0.56f)
                      )
                    )
                  )
            ) {
              val topBtn = if (isFullscreen) Modifier.minimumInteractiveComponentSize() else Modifier.size(40.dp)
              // Top Bar: Left Minimize Chevron, Right Autoplay + CC + Settings Gear (Matching Reference UI)
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .displayCutoutPadding()
                    .padding(horizontal = if (isFullscreen) 8.dp else 4.dp, vertical = if (isFullscreen) 4.dp else 0.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                IconButton(
                  onClick = {
                    if (isFullscreen) exitFullscreenAnimated() else onMinimize()
                  },
                  modifier = topBtn.testTag("video_minimize_button")
                ) {
                  Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Minimize player",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
                  )
                }

                // Full screen: the video's name (and channel) beside the back arrow.
                if (isFullscreen) {
                  Column(Modifier.weight(1f).padding(start = 4.dp, end = 12.dp)) {
                    val (fsTitle, _) = com.example.ui.components.rememberBranding(item)
                    Text(
                      fsTitle,
                      color = Color.White,
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                    if (item.creator.isNotBlank()) {
                      Text(
                        item.creator,
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                      )
                    }
                  }
                }

                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                  if (audioPower && "audio" in playerButtons && !item.isLocalFile) {
                    IconButton(
                      onClick = {
                        onSetAudioOnly(!audioOnly)
                        hudIsBrightness = false
                        hudLabel = if (!audioOnly) "Audio only" else "Video on"
                      },
                      modifier = topBtn
                    ) {
                      Icon(
                        imageVector = Icons.Filled.Headphones,
                        contentDescription = if (audioOnly) "Turn video back on" else "Audio only",
                        tint = if (audioOnly) FlowCyan else Color.White,
                        modifier = Modifier.size(23.dp)
                      )
                    }
                  }
                  if (studyOn) {
                    // 🎓 Every study tool in one button.
                    Box {
                      IconButton(onClick = { studyMenu = true }, modifier = topBtn) {
                        val left = (pomoEnd - System.currentTimeMillis()).coerceAtLeast(0L)
                        if (pomoEnd > 0 && left > 0) Text((if (pomoPhase == "break") "☕" else "🎓") + "${left / 60_000 + 1}", fontSize = 12.sp, color = Color.White)
                        else Text("🎓", fontSize = 18.sp)
                      }
                      androidx.compose.material3.DropdownMenu(
                        expanded = studyMenu,
                        onDismissRequest = { studyMenu = false },
                        shape = RoundedCornerShape(18.dp),
                        containerColor = colors.surfaceContainerHigh
                      ) {
                        @Composable
                        fun entry(label: String, onClick: () -> Unit) =
                          androidx.compose.material3.DropdownMenuItem(text = { Text(label) }, onClick = { studyMenu = false; onClick() })
                        if (sf("tsnotes")) entry("✍️ Note at ${formatDurationMs(playerState.positionMs)}") { noteAtMs = playerState.positionMs; showNoteDialog = true }
                        if (sf("doubt")) entry("❓ Mark a doubt here") {
                          onMarkDoubt(playerState.positionMs); hudIsBrightness = false; hudLabel = "Doubt marked at ${formatDurationMs(playerState.positionMs)}"
                        }
                        if (sf("splitnotes")) entry("📝 Notes under the video") { selectedDetailTab = 3 }
                        if (sf("explain")) entry("🔁 Explain it differently") { onExplainDifferently() }
                        if (sf("pomodoro")) {
                          if (pomoEnd > System.currentTimeMillis()) entry("⏹️ Stop the timer") { com.example.study.StudyPomodoro.stop() }
                          else {
                            entry("⏱️ Pomodoro: 25 min study") { com.example.study.StudyPomodoro.start("study", 25); hudIsBrightness = false; hudLabel = "25 minutes of study. Focus!" }
                            entry("⏱️ Long block: 50 min study") { com.example.study.StudyPomodoro.start("study", 50); hudIsBrightness = false; hudLabel = "50 minutes of study" }
                          }
                        }
                        if (sf("dualsubs") && isStudyLecture && item.subtitles.isNotEmpty()) entry(if (dualSubsOn) "🔤 Hide Hindi + English subtitles" else "🔤 Show Hindi + English subtitles") { dualSubsOn = !dualSubsOn }
                        if (cleanBoardOn && !inPipMode) {
                          entry("🪄 Board look: " + when (boardLook) { "ghost" -> "ghost teacher"; "invisible" -> "invisible teacher"; else -> "board peek" }) {
                            val next = when (boardLook) { "ghost" -> "invisible"; "invisible" -> "peek"; else -> "ghost" }
                            com.example.study.StudyPrefs.setBoardLook(next)
                            hudIsBrightness = false
                            hudLabel = when (next) { "ghost" -> "Clean board: ghost teacher"; "invisible" -> "Clean board: invisible teacher"; else -> "Clean board: board peek" }
                          }
                          entry("📸 Save this board") {
                            val ok = cleanBoardEngine.catchNow()
                            hudIsBrightness = false
                            hudLabel = if (ok) "Board saved 📸" else "Clean board is still warming up"
                          }
                        }
                        if (studyFocus) entry(if (focusShowAll) "🎯 Back to Focus mode" else "👀 Show comments and more") { focusShowAll = !focusShowAll }
                      }
                    }
                  }
                  if ("quiet" in playerButtons) {
                    IconButton(
                      onClick = { com.example.core.ExtrasPrefs.setQuietMode(!quietOn) },
                      modifier = topBtn
                    ) {
                      Icon(
                        imageVector = Icons.Filled.VoiceOverOff,
                        contentDescription = if (quietOn) "Quiet mode on" else "Quiet mode",
                        tint = if (quietOn) FlowCyan else Color.White,
                        modifier = Modifier.size(23.dp)
                      )
                    }
                  }
                  if ("cast" in playerButtons && com.example.core.Features.CASTING && !item.isLocalFile) {
                    IconButton(onClick = { showCast = true }, modifier = topBtn) {
                      Icon(
                        imageVector = Icons.Filled.Cast,
                        contentDescription = "Cast to TV",
                        tint = if (castState.connected != null) FlowCyan else Color.White,
                        modifier = Modifier.size(24.dp)
                      )
                    }
                  }
                  if ("sleep" in playerButtons) {
                    Box {
                      IconButton(onClick = { showSleepMenu = true }, modifier = topBtn) {
                        Icon(
                          imageVector = Icons.Filled.Bedtime,
                          contentDescription = "Sleep timer",
                          tint = if (playerState.sleepTimerRemainingMinutes > 0) FlowCyan else Color.White,
                          modifier = Modifier.size(22.dp)
                        )
                      }
                      DropdownMenu(expanded = showSleepMenu, onDismissRequest = { showSleepMenu = false }) {
                        listOf(0, 10, 15, 30, 45, 60, 90).forEach { mins ->
                          DropdownMenuItem(
                            text = { Text(if (mins == 0) "Off" else "$mins minutes") },
                            onClick = {
                              showSleepMenu = false
                              onSetSleepTimerMinutes(mins)
                            }
                          )
                        }
                      }
                    }
                  }
                  if ("pip" in playerButtons) {
                    IconButton(onClick = onEnterPip, modifier = topBtn) {
                      Icon(Icons.Filled.PictureInPictureAlt, contentDescription = "Picture-in-picture", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                  }
                  if ("autoplay" in playerButtons) IconButton(
                    onClick = { onToggleAutoPlayNext(!playerState.autoPlayNext) },
                    modifier = topBtn.testTag("video_autoplay_top_button")
                  ) {
                    Icon(
                      imageVector = Icons.Filled.PlayCircleOutline,
                      contentDescription = "Auto-Play",
                      tint = if (playerState.autoPlayNext) Color.White else Color.White.copy(alpha = 0.48f),
                      modifier = Modifier.size(24.dp)
                    )
                  }
                  if ("subtitles" in playerButtons) IconButton(
                    // With several caption tracks, CC opens the list to choose from.
                    onClick = { if (item.subtitles.isNotEmpty()) showCaptions = true else onToggleSubtitles() },
                    modifier = topBtn.testTag("video_subtitles_button")
                  ) {
                    Icon(
                      imageVector =
                        if (playerState.subtitlesEnabled) Icons.Filled.ClosedCaption
                        else Icons.Filled.ClosedCaptionOff,
                      contentDescription = "Subtitles",
                      tint = if (playerState.subtitlesEnabled) FlowCyan else Color.White,
                      modifier = Modifier.size(24.dp)
                    )
                  }
                  IconButton(
                    onClick = {
                      showPlayerSettings = !showPlayerSettings
                      showSpeedSheet = false
                      showQualitySheet = false
                    },
                    modifier = topBtn.testTag("video_settings_button")
                  ) {
                    Icon(
                      imageVector = Icons.Filled.Settings,
                      contentDescription = "Player settings",
                      tint = if (showPlayerSettings) FlowCyan else Color.White,
                      modifier = Modifier.size(24.dp)
                    )
                  }
                }
              }

              // Center Transport Controls: Clean 3-Button Layout (Prev, Play/Pause, Next) — Never Overlaps
              // Smaller in the page player so they never crowd the buttons along the top.
              val small = !isFullscreen
              Row(
                modifier = Modifier.align(Alignment.Center).padding(top = if (small) 14.dp else 0.dp),
                horizontalArrangement = Arrangement.spacedBy(if (small) 30.dp else 38.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                IconButton(
                  onClick = onSkipPrevious,
                  modifier =
                    Modifier
                      .size(if (small) 40.dp else 48.dp)
                      .clip(CircleShape)
                      .background(Color.Black.copy(alpha = 0.38f))
                      .testTag("video_prev_button")
                ) {
                  Icon(
                    imageVector = Icons.Filled.SkipPrevious,
                    contentDescription = "Previous",
                    tint = Color.White,
                    modifier = Modifier.size(if (small) 22.dp else 26.dp)
                  )
                }
                IconButton(
                  onClick = onTogglePlayPause,
                  modifier =
                    Modifier
                      .size(if (small) 54.dp else 66.dp)
                      .clip(CircleShape)
                      .background(Color.Black.copy(alpha = 0.45f))
                      .testTag("video_play_pause_button")
                ) {
                  Icon(
                    imageVector = if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(if (small) 32.dp else 38.dp)
                  )
                }
                IconButton(
                  onClick = onSkipNext,
                  modifier =
                    Modifier
                      .size(if (small) 40.dp else 48.dp)
                      .clip(CircleShape)
                      .background(Color.Black.copy(alpha = 0.38f))
                      .testTag("video_next_button")
                ) {
                  Icon(
                    imageVector = Icons.Filled.SkipNext,
                    contentDescription = "Next",
                    tint = Color.White,
                    modifier = Modifier.size(if (small) 22.dp else 26.dp)
                  )
                }
              }

              // Bottom Row: Left Timestamp Pill ("0:01 / 2:15:48") & Right Fullscreen Circle Button
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .displayCutoutPadding()
                    .padding(start = 12.dp, end = 12.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Box(
                  modifier =
                    Modifier
                      .clip(RoundedCornerShape(50))
                      .background(Color.Black.copy(alpha = 0.58f))
                      .clickable {
                        showQualitySheet = true
                        showSpeedSheet = false
                        showPlayerSettings = false
                      }
                      .padding(horizontal = 12.dp, vertical = 5.dp)
                      .testTag("video_timestamp_pill")
                ) {
                  Text(
                    text = "${formatDurationMs(playerState.positionMs)} / ${formatDurationMs(playerState.durationMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White
                  )
                }
                // The chapter playing now; tap for the full chapter list.
                val nowChapter = shownChapters.lastOrNull { it.startMs <= playerState.positionMs }
                if (nowChapter != null) {
                  Row(
                    modifier =
                      Modifier
                        .padding(horizontal = 8.dp)
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.58f))
                        .clickable { showChapters = true }
                        .padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Text(
                      "• " + nowChapter.title,
                      style = MaterialTheme.typography.labelMedium,
                      color = Color.White,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.White, modifier = Modifier.size(18.dp))
                  }
                } else Spacer(Modifier.weight(1f))

                IconButton(
                  onClick = { if (isFullscreen) exitFullscreenAnimated() else enterFullscreenAnimated() },
                  modifier =
                    Modifier
                      .size(40.dp)
                      .clip(CircleShape)
                      .background(Color.Black.copy(alpha = 0.52f))
                      .testTag("video_fullscreen_button")
                ) {
                  Icon(
                    imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                    contentDescription = "Toggle fullscreen",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                  )
                }
              }
            }
          }

          // Seek bar: shows with the buttons and fades away with them.
          androidx.compose.animation.AnimatedVisibility(
            visible = showControls || isScrubbing,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(220)),
            modifier = Modifier.align(Alignment.BottomCenter)
          ) {
          SponsorSeekBar(
            positionMs = playerState.positionMs,
            durationMs = playerState.durationMs,
            segments = visibleSponsorSegments,
            chapters = shownChapters,
            showThumb = showControls || isScrubbing,
            onSeekTo = onSeekTo,
            onScrubbingChanged = { isScrubbing = it; if (it) scrubTargetMs = 0L },
            onPreview = { scrubTargetMs = it },
            modifier =
              Modifier
                .fillMaxWidth()
                .testTag("video_sponsor_seekbar")
          )
          }
        }
      }

      if (!inPipMode && !isFullscreen) {
        val detailListState = rememberLazyListState()

        LaunchedEffect(item.id) {
          detailListState.scrollToItem(0)
        }

        LaunchedEffect(
          detailListState,
          selectedDetailTab,
          playerState.relatedItems.size,
          playerState.isLoadingMoreRelated,
          item.id
        ) {
          if (selectedDetailTab != 0 || playerState.isLoadingMoreRelated) return@LaunchedEffect
          snapshotFlow {
            val info = detailListState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible to info.totalItemsCount
          }.collect { (lastVisible, total) ->
            if (total > 0 && lastVisible >= total - 3 && !playerState.isLoadingMoreRelated) {
              onLoadMoreRelated()
            }
          }
        }

        val activeSegments =
          remember(playerState.sponsorSegments, playerState.activeSponsorCategories) {
            playerState.sponsorSegments.filter {
              it.category.lowercase() in playerState.activeSponsorCategories
            }
          }

        val ambienceOn = ambienceScene != "None" && !inPipMode && !isFullscreen
        // Over an ambience the buttons get a frosted glass pill with a faint rim, so they stay visible.
        val pillBgColor = colors.onSurface.copy(alpha = if (ambienceOn) 0.16f else 0.09f)
        val pillColors =
          AssistChipDefaults.assistChipColors(
            containerColor = pillBgColor,
            labelColor = colors.onSurface,
            leadingIconContentColor = colors.onSurface
          )
        val pillBorder =
          if (ambienceOn) androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
          else null

        LazyColumn(
          state = detailListState,
          modifier =
            Modifier.fillMaxSize().graphicsLayer {
              // The page fades away as the video grows, and returns as it shrinks back.
              val p = fsProgress()
              alpha = 1f - p
              translationY = p * 60.dp.toPx()
            },
          contentPadding = PaddingValues(bottom = 36.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          // Reference Watch Header: Title, @Creator metadata + ...more, Unified Subscribe + Action Row, Comments Box
          if (togetherRoom != null) {
            item(key = "together_bar") {
              if (togetherActions != null) TogetherBar(room = togetherRoom, talking = togetherTalking, isPlaying = playerState.isPlaying, actions = togetherActions, onOpenRoom = onOpenTogether)
            }
          }
          item(key = "watch_header") {
            Column(
              modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
              verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
              Column(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .clickable { showMoreDetails = !showMoreDetails }
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
              ) {
                val (brandedTitle, _) = com.example.ui.components.rememberBranding(item)
                Text(
                  text = brandedTitle,
                  style =
                    MaterialTheme.typography.titleLarge.copy(
                      fontSize = 19.sp,
                      fontWeight = FontWeight.Bold,
                      lineHeight = 24.sp
                    ),
                  color = colors.onSurface,
                  maxLines = if (showMoreDetails) 4 else 2,
                  overflow = TextOverflow.Ellipsis
                )
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  PluginIcon(pluginId = item.pluginId, fallbackName = item.sourceLabel, size = 18.dp)
                  Text(
                    text =
                      buildString {
                        if (item.viewCount >= 0) append(com.example.player.compactViews(item.viewCount) + "  ")
                        item.uploadedText?.takeIf { it.isNotBlank() }?.let { append("$it  ") }
                        append("@${item.creator.replace(" ", "")}  ${playerState.selectedQuality}" + if (anime4kOn) "  · Anime4K" else "")
                        if (playerState.usedMirrorFallback) append("  •  Mirror")
                        if (playerState.sleepTimerRemainingMinutes > 0) {
                          append("  •  Sleep ${playerState.sleepTimerRemainingMinutes}m")
                        }
                      },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                  )
                  Text(
                    text = if (showMoreDetails) "...less" else "...more",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurface
                  )
                }
                if (showMoreDetails) {
                  Spacer(modifier = Modifier.height(4.dp))
                  // Description: selectable, so any part can be copied.
                  androidx.compose.foundation.text.selection.SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                      if (brandedTitle != item.title) {
                        Text("Original title: ${item.title}", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                      }
                      item.description?.let { d ->
                        Text(text = d, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
                      }
                      Text(
                        text = "${item.creator} • ${item.category} (${playerState.selectedQuality})",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                      )
                    }
                  }
                }
              }

              if (item.actors.isNotEmpty()) {
                LazyRow(
                  contentPadding = PaddingValues(horizontal = 14.dp),
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  items(item.actors, key = { "actor_" + it.url }) { actor ->
                    Text(
                      text = actor.name,
                      style = MaterialTheme.typography.labelLarge,
                      color = colors.onSurface,
                      modifier =
                        Modifier
                          .clip(RoundedCornerShape(50))
                          .background(colors.onSurface.copy(alpha = 0.10f))
                          .clickable { onOpenChannel(actor.name, item.pluginId, actor.url, item.sourceLabel) }
                          .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                  }
                }
              }

              // Flow-style layout: channel line with Subscribe on the right, then one row of actions.
              val shareLink =
                if (item.pluginId?.contains("youtube") == true && item.id.length > 12) "https://youtu.be/${item.id.takeLast(11)}"
                else item.uri

                  Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                  ) {
                    val initials =
                      remember(item.creator) {
                        item.creator
                          .trim()
                          .split(Regex("\\s+"))
                          .filter { it.isNotBlank() }
                          .take(2)
                          .filter { it.isNotEmpty() }.joinToString("") { it.first().uppercase() }
                          .ifBlank { "YT" }
                      }
                    val (avA, avB) = remember(item.creator) { harmonicCoverPalette(item.creator) }
                    Box(
                      modifier =
                        Modifier
                          .size(44.dp)
                          .clip(CircleShape)
                          .background(Brush.linearGradient(listOf(avA, avB)))
                          .clickable { onOpenChannel(item.creator, item.pluginId, item.creatorUrl, item.sourceLabel) },
                      contentAlignment = Alignment.Center
                    ) {
                      Text(
                        text = initials,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                      )
                      if (item.creatorAvatar != null) {
                        AsyncImage(
                          model = item.creatorAvatar,
                          contentDescription = null,
                          contentScale = ContentScale.Crop,
                          modifier = Modifier.fillMaxSize()
                        )
                      }
                    }

                    Text(
                      text = item.creator,
                      style = MaterialTheme.typography.titleSmall,
                      color = colors.onSurface,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier =
                        Modifier
                          .weight(1f)
                          .clickable { onOpenChannel(item.creator, item.pluginId, item.creatorUrl, item.sourceLabel) }
                    )

                    if (isSubscribedCreator) {
                      FilledTonalButton(
                        onClick = onToggleSubscribe,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        modifier = Modifier.height(36.dp).testTag("video_subscribe_button")
                      ) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Subscribed", style = MaterialTheme.typography.labelLarge)
                      }
                    } else {
                      Button(
                        onClick = onToggleSubscribe,
                        shape = RoundedCornerShape(50),
                        colors =
                          ButtonDefaults.buttonColors(
                            containerColor = colors.onSurface,
                            contentColor = colors.surface
                          ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp).testTag("video_subscribe_button")
                      ) {
                        Text(
                          text = "Subscribe",
                          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                      }
                    }
                  }

              LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                item(key = "act_like_dislike") {
                  Row(
                    modifier =
                      Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(pillBgColor)
                        .then(if (ambienceOn) Modifier.border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50)) else Modifier)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Row(
                      modifier =
                        Modifier
                          .clip(RoundedCornerShape(50))
                          .clickable {
                            if (isDisliked) isDisliked = false
                            onToggleFavorite()
                          }
                          .padding(horizontal = 10.dp, vertical = 6.dp)
                          .testTag("video_favorite_button"),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                      Icon(
                        imageVector = if (playerState.isFavorite) Icons.Filled.ThumbUp else Icons.Filled.ThumbUpOffAlt,
                        contentDescription = "Like",
                        tint = if (playerState.isFavorite) FlowCyan else colors.onSurface,
                        modifier = Modifier.size(17.dp)
                      )
                      Text(
                        text = if (playerState.isFavorite) "Liked" else "Like",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface
                      )
                    }
                    Box(
                      modifier =
                        Modifier
                          .width(1.dp)
                          .height(16.dp)
                          .background(colors.onSurface.copy(alpha = 0.20f))
                    )
                    Row(
                      modifier =
                        Modifier
                          .clip(RoundedCornerShape(50))
                          .clickable {
                            isDisliked = !isDisliked
                            if (isDisliked) onDislike()
                            if (isDisliked && playerState.isFavorite) {
                              onToggleFavorite()
                            }
                          }
                          .padding(horizontal = 10.dp, vertical = 6.dp)
                          .testTag("video_dislike_button"),
                      verticalAlignment = Alignment.CenterVertically
                    ) {
                      Icon(
                        imageVector = Icons.Filled.ThumbDownOffAlt,
                        contentDescription = "Dislike",
                        tint = if (isDisliked) FlowCyan else colors.onSurface,
                        modifier = Modifier.size(17.dp)
                      )
                      // Return YouTube Dislike: the dislike count, shown again.
                      if (rydOn) {
                        val ytId = remember(item.id) { com.example.core.youTubeIdOf(item) }
                        val votes by androidx.compose.runtime.produceState<com.example.core.ReturnDislike.Votes?>(null, ytId) {
                          value = ytId?.let { id -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.example.core.ReturnDislike.fetch(id) } }
                        }
                        votes?.dislikes?.takeIf { it >= 0 }?.let { n ->
                          Text(" " + compactCount(n + if (isDisliked) 1 else 0), style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
                        }
                      }
                    }
                  }
                }

                if (showSaveToPlaylist) item(key = "act_save") {
                  AssistChip(
                    onClick = { showPlaylistDialog = true },
                    shape = RoundedCornerShape(50),
                    colors = pillColors,
                    border = pillBorder,
                    leadingIcon = {
                      Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(17.dp))
                    },
                    label = { Text("Save") },
                    modifier = Modifier.height(36.dp).testTag("video_save_playlist_button")
                  )
                }

                if (!item.isLocalFile && showDownload) {
                  item(key = "act_download") {
                    AssistChip(
                      onClick = { showDownloadDialog = true },
                      shape = RoundedCornerShape(50),
                      colors = pillColors,
                      border = pillBorder,
                      leadingIcon = {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                      },
                      label = { Text("Download") },
                      modifier = Modifier.height(36.dp).testTag("video_download_button")
                    )
                  }
                }

                // Binge Buddy: keep this series in order, with the next episodes downloaded.
                if (!item.isLocalFile && onAddToBinge != null) {
                  item(key = "act_binge") {
                    AssistChip(
                      onClick = onAddToBinge,
                      shape = RoundedCornerShape(50),
                      colors = pillColors,
                      border = pillBorder,
                      leadingIcon = {
                        Icon(Icons.Filled.VideoLibrary, contentDescription = null, modifier = Modifier.size(17.dp))
                      },
                      label = { Text("Binge Buddy") },
                      modifier = Modifier.height(36.dp).testTag("video_binge_button")
                    )
                  }
                }

                item(key = "act_share") {
                  AssistChip(
                    onClick = {
                      runCatching {
                        val sendIntent =
                          Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, item.title)
                            putExtra(Intent.EXTRA_TEXT, "${item.title}\n$shareLink")
                          }
                        context.startActivity(Intent.createChooser(sendIntent, "Share video"))
                      }
                    },
                    shape = RoundedCornerShape(50),
                    colors = pillColors,
                    border = pillBorder,
                    leadingIcon = {
                      Icon(Icons.Filled.Share, contentDescription = "Share", modifier = Modifier.size(17.dp))
                    },
                    label = { Text("Share") },
                    modifier = Modifier.height(36.dp).testTag("video_share_button")
                  )
                }

                if (togetherEnabled) {
                  item(key = "act_together") {
                    AssistChip(
                      onClick = onOpenTogether,
                      shape = RoundedCornerShape(50),
                      colors = pillColors,
                      border = pillBorder,
                      leadingIcon = {
                        Icon(
                          Icons.Filled.Groups,
                          contentDescription = null,
                          tint = if (togetherActive) FlowCyan else colors.onSurface,
                          modifier = Modifier.size(17.dp)
                        )
                      },
                      label = { Text(if (togetherActive) "In a room" else "Together") },
                      modifier = Modifier.height(36.dp)
                    )
                  }
                }

                if (lyricsOn && "lyrics" in playerButtons && com.example.core.Features.LYRICS) item(key = "act_lyrics") {
                  AssistChip(
                    onClick = { showLyrics = true },
                    shape = RoundedCornerShape(50),
                    colors = pillColors,
                    border = pillBorder,
                    leadingIcon = { Icon(Icons.Filled.Subject, contentDescription = null, modifier = Modifier.size(17.dp)) },
                    label = { Text("Lyrics") },
                    modifier = Modifier.height(36.dp)
                  )
                }
                if ("equalizer" in playerButtons && com.example.core.Features.EQUALIZER) item(key = "act_equalizer") {
                  AssistChip(
                    onClick = { showEqualizer = true },
                    shape = RoundedCornerShape(50),
                    colors = pillColors,
                    border = pillBorder,
                    leadingIcon = { Icon(Icons.Filled.Equalizer, contentDescription = null, modifier = Modifier.size(17.dp)) },
                    label = { Text("Equalizer") },
                    modifier = Modifier.height(36.dp)
                  )
                }
                if (showMusicModes) item(key = "act_music_modes") {
                  AssistChip(
                    onClick = onOpenMusicModes,
                    shape = RoundedCornerShape(50),
                    colors = pillColors,
                    border = pillBorder,
                    leadingIcon = { Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(17.dp)) },
                    label = { Text("Music modes") },
                    modifier = Modifier.height(36.dp)
                  )
                }

                item(key = "act_copy_link") {
                  AssistChip(
                    onClick = {
                      (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager)
                        ?.setPrimaryClip(android.content.ClipData.newPlainText("Video link", shareLink))
                      hudIsBrightness = false
                      hudLabel = "Link copied"
                    },
                    shape = RoundedCornerShape(50),
                    colors = pillColors,
                    border = pillBorder,
                    leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(17.dp)) },
                    label = { Text("Copy link") },
                    modifier = Modifier.height(36.dp)
                  )
                }

                item(key = "act_copy_time") {
                  AssistChip(
                    onClick = {
                      val secs = playerState.positionMs / 1000L
                      val timed = if (shareLink.contains("youtu.be/")) "$shareLink?t=$secs" else shareLink
                      (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager)
                        ?.setPrimaryClip(android.content.ClipData.newPlainText("Video link", timed))
                      hudIsBrightness = false
                      hudLabel = "Link copied at ${formatDurationMs(playerState.positionMs)}"
                    },
                    shape = RoundedCornerShape(50),
                    colors = pillColors,
                    border = pillBorder,
                    leadingIcon = { Icon(Icons.Filled.Timer, contentDescription = null, modifier = Modifier.size(17.dp)) },
                    label = { Text("Copy at time") },
                    modifier = Modifier.height(36.dp)
                  )
                }
              }

              // SponsorBlock segment jump chips if present
              if (playerState.sponsorBlockEnabled && activeSegments.isNotEmpty()) {
                LazyRow(
                  contentPadding = PaddingValues(horizontal = 14.dp),
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  items(activeSegments, key = { it.uuid }) { seg ->
                    val cat = SponsorBlockCategory.fromApiKey(seg.category)
                    AssistChip(
                      onClick = { onSeekTo(seg.endMs) },
                      shape = RoundedCornerShape(50),
                      colors = pillColors,
                      border = pillBorder,
                      leadingIcon = {
                        Box(
                          modifier =
                            Modifier
                              .size(10.dp)
                              .clip(CircleShape)
                              .background(Color(cat.colorHex))
                        )
                      },
                      label = {
                        Text("${cat.label} ${formatDurationMs(seg.startMs)}–${formatDurationMs(seg.endMs)}")
                      },
                      modifier = Modifier.testTag("sponsor_segment_chip_${seg.uuid}")
                    )
                  }
                }
              }

              // Chapters strip if present
              if (item.chapters.isNotEmpty()) {
                LazyRow(
                  contentPadding = PaddingValues(horizontal = 14.dp),
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  items(item.chapters, key = { "${it.title}_${it.startMs}" }) { chapter ->
                    AssistChip(
                      onClick = { onSeekTo(chapter.startMs) },
                      shape = RoundedCornerShape(50),
                      colors = pillColors,
                      border = pillBorder,
                      label = { Text("${formatDurationMs(chapter.startMs)} ${chapter.title}") },
                      modifier = Modifier.testTag("chapter_chip_${chapter.startMs}")
                    )
                  }
                }
              }

              // Focus mode (Study mode): no comments, no recommendations, just the lecture and your notes.
              if (studyFocusNow) {
                Row(
                  Modifier.fillMaxWidth().padding(horizontal = 14.dp).clip(RoundedCornerShape(16.dp)).background(pillBgColor).padding(horizontal = 14.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Column(Modifier.weight(1f)) {
                    Text("🎯 Focus mode", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = colors.onSurface)
                    Text("Recommendations and comments are hidden. Your notes are below.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                  }
                  androidx.compose.material3.TextButton(onClick = { focusShowAll = true }) { Text("Show all") }
                }
              }
              if (!studyFocusNow && !kidsNoComments) {
              // Sleek Rounded Comments Preview Card Directly Above Related Videos (Matching Reference UI)
              val topComment = playerState.activeComments.firstOrNull()
              Box(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(pillBgColor)
                    .clickable { commentsOpen = true }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("comments_preview_card")
              ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Row(
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                      verticalAlignment = Alignment.CenterVertically
                    ) {
                      Text(
                        text = "Comments",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface
                      )
                      Text(
                        text = commentTotalLabel(commentsVideoId, playerState.activeComments.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant
                      )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                      repeat(2) { dotIdx ->
                        Box(
                          modifier =
                            Modifier
                              .size(6.dp)
                              .clip(CircleShape)
                              .background(
                                if (dotIdx == 0) colors.onSurface
                                else colors.onSurfaceVariant.copy(alpha = 0.35f)
                              )
                        )
                      }
                    }
                  }

                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                  ) {
                    CommentAvatar(topComment, 28)
                    Text(
                      text =
                        topComment?.text
                          ?: "Tap to read the comments",
                      style = MaterialTheme.typography.bodySmall,
                      color = colors.onSurface,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f)
                    )
                  }
                }
              }

              }
              if (selectedDetailTab != 0 && !studyFocusNow) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  FilterChip(
                    selected = selectedDetailTab == 0,
                    onClick = { selectedDetailTab = 0 },
                    shape = RoundedCornerShape(50),
                    label = { Text("Back to Related Videos (${playerState.relatedItems.size})") },
                    modifier = Modifier.testTag("tab_related_videos")
                  )
                  FilterChip(
                    selected = selectedDetailTab == 1,
                    onClick = { selectedDetailTab = 1 },
                    shape = RoundedCornerShape(50),
                    label = { Text("Comments (${playerState.activeComments.size})") },
                    modifier = Modifier.testTag("tab_comments")
                  )
                }
              }
            }
          }

          when (selectedDetailTab) {
            0 -> {
              if (playerState.relatedItems.isEmpty() && !playerState.isLoadingMoreRelated) {
                item(key = "related_empty") {
                  Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                  ) {
                    Text(
                      text = "Loading related videos...",
                      style = MaterialTheme.typography.bodySmall,
                      color = colors.onSurfaceVariant
                    )
                    OutlinedButton(
                      onClick = onLoadMoreRelated,
                      modifier = Modifier.testTag("load_more_related_btn")
                    ) {
                      Text("Load Related Videos")
                    }
                  }
                }
              } else {
                itemsIndexed(
                  items = playerState.relatedItems,
                  key = { _, rel -> "rel_${rel.id}" }
                ) { idx, rel ->
                  // Experiment: a card reaching the top stays there and shrinks away like a stacked card,
                  // while the next one slides up over it.
                  Box(
                    modifier =
                      Modifier
                        .padding(horizontal = 10.dp)
                        .graphicsLayer {
                          val info =
                            if (stackedCards) detailListState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "rel_${rel.id}" }
                            else null
                          if (info != null && info.offset < 0 && info.size > 0) {
                            val f = (-info.offset.toFloat() / info.size).coerceIn(0f, 1f)
                            // Eased so the card settles gently instead of moving at a constant rate.
                            val e = f * f * (3f - 2f * f)
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                            translationY = -info.offset.toFloat() - 14f * e * density
                            scaleX = 1f - 0.07f * e
                            scaleY = 1f - 0.07f * e
                            alpha = 1f - e * e
                            // The card underneath blurs out as the next one covers it (Android 12+).
                            // Kept light and in whole steps so it does not have to be rebuilt on every frame.
                            val r = (kotlin.math.round(9f * e) * density)
                            if (r > 0.5f && e > 0.15f) {
                              renderEffect = androidx.compose.ui.graphics.BlurEffect(r, r, androidx.compose.ui.graphics.TileMode.Decal)
                            }
                          }
                        }
                        .clip(RoundedCornerShape(20.dp))
                        .then(
                          if (ambienceOn) Modifier.background(Color.Black.copy(alpha = 0.32f))
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(20.dp))
                          else Modifier
                        )
                  ) {
                    FlowVideoFeedCard(
                      item = rel,
                      fullBleed = true,
                      onPlay = { onPlayQueueItem(playerState.relatedItems, idx) },
                      onAddToQueue = {}
                    )
                  }
                }
                item(key = "related_endless_footer") {
                  Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                  ) {
                    if (playerState.isLoadingMoreRelated) {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                      ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(
                          text = "Loading more related videos...",
                          style = MaterialTheme.typography.labelMedium,
                          color = colors.onSurfaceVariant
                        )
                      }
                    } else {
                      OutlinedButton(
                        onClick = onLoadMoreRelated,
                        modifier = Modifier.testTag("load_more_related_btn")
                      ) {
                        Text("Load More Related")
                      }
                    }
                  }
                }
              }
            }

            1 -> {
              if (playerState.activeComments.isEmpty()) {
                item {
                  Text(
                    text = "No comments provided for this video.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp)
                  )
                }
              } else {
                items(playerState.activeComments, key = { it.id }) { comment ->
                  val timestamps = remember(comment.text) { extractTimestampsMs(comment.text) }
                  PlexoSurfaceCard(
                    cornerRadius = 18.dp,
                    modifier = Modifier.padding(horizontal = 16.dp)
                  ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                      Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                      ) {
                        Text(comment.author, style = MaterialTheme.typography.titleSmall, color = colors.primary)
                        Text(comment.publishedLabel, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                      }
                      Spacer(modifier = Modifier.height(6.dp))
                      androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(comment.text, style = MaterialTheme.typography.bodyMedium)
                      }
                      if (timestamps.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                          timestamps.forEach { (label, ms) ->
                            AssistChip(
                              onClick = { onSeekTo(ms) },
                              label = { Text("Jump to $label") },
                              modifier = Modifier.testTag("comment_timestamp_$label")
                            )
                          }
                        }
                      }
                      if (comment.likesCount > 0) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                          Icon(Icons.Filled.ThumbUp, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                          Text("${comment.likesCount}", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                      }
                    }
                  }
                }
              }
            }

            2 -> {
              itemsIndexed(
                items = playerState.queue,
                key = { idx, qItem -> "${qItem.id}_$idx" }
              ) { index, queueItem ->
                FlowMusicTrackRow(
                  item = queueItem,
                  isCurrent = index == playerState.currentIndex,
                  onPlay = { onPlayQueueItem(playerState.queue, index) },
                  onAddToQueue = {},
                  modifier = Modifier.padding(horizontal = 16.dp)
                )
              }
            }

            else -> {
              item(key = "add_note_card") {
                val capturedMs = playerState.positionMs
                PlexoSurfaceCard(
                  cornerRadius = 20.dp,
                  highlighted = true,
                  modifier = Modifier.padding(horizontal = 16.dp)
                ) {
                  Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                      Icon(Icons.Filled.EditNote, contentDescription = null, tint = colors.primary)
                      Text("Timestamped Note at ${formatDurationMs(capturedMs)}", style = MaterialTheme.typography.titleSmall)
                    }
                    OutlinedTextField(
                      value = noteInput,
                      onValueChange = { noteInput = it },
                      placeholder = { Text("Write a quick note for this moment...") },
                      modifier = Modifier.fillMaxWidth().testTag("player_note_input")
                    )
                    Button(
                      onClick = {
                        if (noteInput.isNotBlank()) {
                          onAddNote(capturedMs, noteInput)
                          noteInput = ""
                        }
                      },
                      modifier = Modifier.fillMaxWidth().testTag("player_save_note_btn")
                    ) {
                      Text("Save Note at ${formatDurationMs(capturedMs)}")
                    }
                  }
                }
              }

              if (notesForCurrentVideo.isEmpty()) {
                item {
                  Text(
                    text = "No notes for this video yet. Save a note above to bookmark any moment.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp)
                  )
                }
              } else {
                items(notesForCurrentVideo, key = { "pnote_${it.id}" }) { note ->
                  PlexoSurfaceCard(
                    cornerRadius = 16.dp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable { onSeekTo(note.timestampMs) }
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth().padding(12.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                      AssistChip(
                        onClick = { onSeekTo(note.timestampMs) },
                        label = { Text(formatDurationMs(note.timestampMs)) },
                        modifier = Modifier.testTag("player_note_jump_${note.id}")
                      )
                      Text(
                        text = note.noteText,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                      )
                      IconButton(
                        onClick = { onDeleteNote(note.id) },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("player_note_del_${note.id}")
                      ) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete note", tint = colors.onSurfaceVariant)
                      }
                    }
                  }
                }
              }
            }
          }
        }
      } // closes if (!inPipMode && !isFullscreen)
    } // closes outer Column

    // Overlays for Quality, Speed, and All In-Player Settings (work in BOTH Portrait and Fullscreen)
    if (!inPipMode && (showSpeedSheet || showQualitySheet || showPlayerSettings)) {
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null
            ) {
              showSpeedSheet = false
              showQualitySheet = false
              showPlayerSettings = false
            }
            .padding(16.dp),
        contentAlignment = if (isFullscreen) Alignment.Center else Alignment.BottomCenter
      ) {
        if (showSpeedSheet) {
          PlexoSurfaceCard(
            cornerRadius = 24.dp,
            highlighted = true,
            modifier =
              Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .clickable(
                  interactionSource = remember { MutableInteractionSource() },
                  indication = null,
                  onClick = {}
                )
                .testTag("video_speed_sheet")
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text("Playback Speed (Hold video for 2x)", style = MaterialTheme.typography.titleMedium)
                IconButton(
                  onClick = { showSpeedSheet = false },
                  modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                  Icon(Icons.Filled.Close, contentDescription = "Close speed settings")
                }
              }
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f).forEach { spd ->
                  FilterChip(
                    selected = playerState.playbackSpeed == spd,
                    onClick = {
                      onSelectSpeed(spd)
                      showSpeedSheet = false
                    },
                    label = { Text("${spd}x") },
                    modifier = Modifier.testTag("speed_chip_$spd")
                  )
                }
              }
            }
          }
        }

        if (showQualitySheet) {
          val qualityLabels =
            if (item.qualities.isNotEmpty()) item.qualities.map { it.label }
            else listOf("Auto", "2160p (4K)", "1440p (2K)", "1080p", "720p", "480p", "360p")
          PlexoSurfaceCard(
            cornerRadius = 24.dp,
            highlighted = true,
            modifier =
              Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .clickable(
                  interactionSource = remember { MutableInteractionSource() },
                  indication = null,
                  onClick = {}
                )
                .testTag("video_quality_sheet")
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text("Stream Quality", style = MaterialTheme.typography.titleMedium)
                IconButton(
                  onClick = { showQualitySheet = false },
                  modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                  Icon(Icons.Filled.Close, contentDescription = "Close quality settings")
                }
              }
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                qualityLabels.forEach { q ->
                  FilterChip(
                    selected = playerState.selectedQuality == q,
                    onClick = {
                      onSelectQuality(q)
                      showQualitySheet = false
                    },
                    label = { Text(q) },
                    modifier = Modifier.testTag("quality_chip_${q.replace(" ", "_")}")
                  )
                }
              }
              if (item.audioTracks.size > 1) {
                Text("Audio language", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  item.audioTracks.forEach { t ->
                    FilterChip(
                      selected = item.audioUri == t.url,
                      onClick = {
                        onSelectAudio(t.url)
                        showQualitySheet = false
                      },
                      label = { Text(if (t.original) "${t.label} (original)" else t.label) }
                    )
                  }
                }
              }
            }
          }
        }

        if (showPlayerSettings) {
          val qualityLabels =
            if (item.qualities.isNotEmpty()) item.qualities.map { it.label }
            else listOf("Auto", "2160p (4K)", "1440p (2K)", "1080p", "720p", "480p", "360p")
          PlexoSurfaceCard(
            cornerRadius = 24.dp,
            highlighted = true,
            modifier =
              Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
                .heightIn(max = 560.dp)
                .clickable(
                  interactionSource = remember { MutableInteractionSource() },
                  indication = null,
                  onClick = {}
                )
                .testTag("video_player_settings_sheet")
          ) {
            Column(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .verticalScroll(rememberScrollState())
                  .padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Icon(Icons.Filled.Settings, contentDescription = null, tint = colors.primary)
                  Text("Player Settings", style = MaterialTheme.typography.titleLarge)
                }
                IconButton(
                  onClick = { showPlayerSettings = false },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("close_player_settings_btn")
                ) {
                  Icon(Icons.Filled.Close, contentDescription = "Close player settings")
                }
              }

              // Quality (up to 8K)
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Long-press the heading to see what the 8K check found for this video.
                var show8kReport by remember { mutableStateOf(false) }
                Text(
                  "Quality (up to 8K)",
                  style = MaterialTheme.typography.titleSmall,
                  modifier = Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { show8kReport = !show8kReport }) }
                )
                if (show8kReport) {
                  val rep = com.example.plugins.HighResFormats.report
                  Text(
                    if (rep.first.isNotEmpty() && item.id.endsWith(rep.first)) "8K check\n" + rep.second
                    else "8K check: not run for this video (it has no 4K version, or 8K was already found).",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.75f),
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.35f)).padding(10.dp)
                  )
                }
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                  qualityLabels.forEach { q ->
                    FilterChip(
                      selected = playerState.selectedQuality == q,
                      onClick = { onSelectQuality(q) },
                      label = { Text(q) },
                      modifier = Modifier.testTag("settings_quality_${q.replace(" ", "_")}")
                    )
                  }
                }
              }

              // Playback Speed
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Playback Speed", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                  listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f).forEach { spd ->
                    FilterChip(
                      selected = playerState.playbackSpeed == spd,
                      onClick = { onSelectSpeed(spd) },
                      label = { Text("${spd}x") },
                      modifier = Modifier.testTag("settings_speed_$spd")
                    )
                  }
                }
              }

              // Aspect Ratio / Scaling
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Aspect Mode", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  FilterChip(
                    selected = resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT,
                    onClick = { resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT },
                    label = { Text("Fit") },
                    modifier = Modifier.testTag("settings_aspect_fit")
                  )
                  FilterChip(
                    selected = resizeMode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
                    onClick = { resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM },
                    label = { Text("Zoom Fill") },
                    modifier = Modifier.testTag("settings_aspect_zoom")
                  )
                  FilterChip(
                    selected = resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FILL,
                    onClick = { resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL },
                    label = { Text("Stretch") },
                    modifier = Modifier.testTag("settings_aspect_fill")
                  )
                }
              }

              // Core Toggles: Loop, Auto-Play, Subtitles
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Icon(Icons.Filled.RepeatOne, contentDescription = null, tint = colors.primary)
                  Text("Loop Current Video", style = MaterialTheme.typography.titleSmall)
                }
                Switch(
                  checked = playerState.repeatOne,
                  onCheckedChange = { onToggleRepeatOne() },
                  modifier = Modifier.testTag("settings_loop_switch")
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text("Auto-Play Next Video", style = MaterialTheme.typography.titleSmall)
                Switch(
                  checked = playerState.autoPlayNext,
                  onCheckedChange = onToggleAutoPlayNext,
                  modifier = Modifier.testTag("settings_autoplay_switch")
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text("Subtitles / Captions", style = MaterialTheme.typography.titleSmall)
                Switch(
                  checked = playerState.subtitlesEnabled,
                  onCheckedChange = { onToggleSubtitles() },
                  modifier = Modifier.testTag("settings_subtitles_switch")
                )
              }

              // Sleep Timer
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Icon(Icons.Filled.Timer, contentDescription = null, tint = colors.primary)
                  Text(
                    text =
                      if (playerState.sleepTimerRemainingMinutes > 0)
                        "Sleep Timer (${playerState.sleepTimerRemainingMinutes}m left)"
                      else "Sleep Timer",
                    style = MaterialTheme.typography.titleSmall
                  )
                }
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                  listOf(0 to "Off", 15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m").forEach { (mins, label) ->
                    FilterChip(
                      selected =
                        if (mins == 0) playerState.sleepTimerRemainingMinutes == 0
                        else playerState.sleepTimerRemainingMinutes == mins,
                      onClick = { onSetSleepTimerMinutes(mins) },
                      label = { Text(label) },
                      modifier = Modifier.testTag("settings_sleep_$mins")
                    )
                  }
                }
              }

              // SponsorBlock + Categories
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text("SponsorBlock Auto-Skip", style = MaterialTheme.typography.titleSmall)
                  Switch(
                    checked = playerState.sponsorBlockEnabled,
                    onCheckedChange = onToggleSponsorBlock,
                    modifier = Modifier.testTag("settings_sponsorblock_switch")
                  )
                }
                if (playerState.sponsorBlockEnabled) {
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                  ) {
                    SponsorBlockCategory.entries.forEach { cat ->
                      val isCatEnabled = cat.apiKey in playerState.activeSponsorCategories
                      FilterChip(
                        selected = isCatEnabled,
                        onClick = { onToggleSponsorCategory(cat.apiKey) },
                        leadingIcon = {
                          Box(
                            modifier =
                              Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(cat.colorHex))
                          )
                        },
                        label = { Text(cat.label) },
                        modifier = Modifier.testTag("settings_sb_cat_${cat.apiKey}")
                      )
                    }
                  }
                }
              }

              // Brightness & Volume Sliders
              Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Brightness (${(brightnessFraction * 100).toInt()}%)", style = MaterialTheme.typography.titleSmall)
                Slider(
                  value = brightnessFraction,
                  onValueChange = { next ->
                    brightnessFraction = next
                    applyBrightness(next)
                  },
                  valueRange = 0.05f..1.0f,
                  modifier = Modifier.testTag("settings_brightness_slider")
                )
              }
              if (audioManager != null) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text("Volume (${(volumeLevel * 100) / maxVolume}%)", style = MaterialTheme.typography.titleSmall)
                  Slider(
                    value = volumeLevel.toFloat(),
                    onValueChange = { next ->
                      val clamped = next.toInt().coerceIn(0, maxVolume)
                      volumeLevel = clamped
                      audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, 0)
                    },
                    valueRange = 0f..maxVolume.toFloat(),
                    modifier = Modifier.testTag("settings_volume_slider")
                  )
                }
              }

              // Picture-in-picture and downloads

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                OutlinedButton(
                  onClick = {
                    showPlayerSettings = false
                    onEnterPip()
                  },
                  modifier = Modifier.weight(1f).testTag("settings_pip_btn")
                ) {
                  Icon(Icons.Filled.PictureInPictureAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("PiP")
                }
                if (!item.isLocalFile && showDownload) {
                  OutlinedButton(
                    onClick = {
                      showPlayerSettings = false
                      showDownloadDialog = true
                    },
                    modifier = Modifier.weight(1f).testTag("settings_download_btn")
                  ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Download")
                  }
                }
              }

              // Smart pause quick switch (once it has been set up in the Experimental Lab).
              val smartAgreed by com.example.player.SmartPause.agreed.collectAsState()
              if (smartAgreed) {
                val smartOn by com.example.player.SmartPause.enabled.collectAsState()
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                  Column(Modifier.weight(1f)) {
                    Text("Smart pause", style = MaterialTheme.typography.titleSmall)
                    Text("Pauses when you look away", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  }
                  Switch(checked = smartOn, onCheckedChange = { com.example.player.SmartPause.setEnabled(it) })
                }
              }
            }
          }
        }
      }
    }
  }
}

private fun extractTimestampsMs(text: String): List<Pair<String, Long>> {
  val regex = Regex("""\b(\d{1,2}:)?(\d{1,2}):(\d{2})\b""")
  return regex.findAll(text).mapNotNull { match ->
    val raw = match.value
    val parts = raw.split(":").mapNotNull { it.toLongOrNull() }
    val ms =
      when (parts.size) {
        2 -> (parts[0] * 60L + parts[1]) * 1000L
        3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
        else -> null
      }
    if (ms != null) raw to ms else null
  }.distinctBy { it.first }.toList()
}

@Composable
private fun SponsorSeekBar(
  positionMs: Long,
  durationMs: Long,
  segments: List<SponsorBlockSegment>,
  chapters: List<com.example.plugins.VideoChapter> = emptyList(),
  showThumb: Boolean = true,
  onSeekTo: (Long) -> Unit,
  onScrubbingChanged: (Boolean) -> Unit = {},
  onPreview: (Long) -> Unit = {},
  modifier: Modifier = Modifier
) {
  val safeDur = durationMs.coerceAtLeast(1L)
  val currentOnPreview by rememberUpdatedState(onPreview)
  val liveFraction = (positionMs.coerceIn(0L, safeDur).toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)
  var isDragging by remember { mutableStateOf(false) }
  var dragFraction by remember { mutableFloatStateOf(liveFraction) }
  var previewMs by remember { mutableLongStateOf(positionMs) }
  val activeFraction = if (isDragging) dragFraction else liveFraction
  val currentSafeDur by rememberUpdatedState(safeDur)
  val currentOnSeekTo by rememberUpdatedState(onSeekTo)
  val currentOnScrubbingChanged by rememberUpdatedState(onScrubbingChanged)
  val seekBarRed = Color(0xFFFF0033)
  val style by com.example.core.ExtrasPrefs.sliderStyle.collectAsState()
  val clock = com.example.ui.components.rememberSeekClock(style)

  Column(modifier = modifier) {
    if (isDragging) {
      Box(
        modifier =
          Modifier
            .align(Alignment.CenterHorizontally)
            .padding(bottom = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.85f))
            .padding(horizontal = 10.dp, vertical = 3.dp)
      ) {
        val ch = chapters.lastOrNull { it.startMs <= previewMs }
        Text(
          text = if (ch != null) "${formatDurationMs(previewMs)} · ${ch.title}" else formatDurationMs(previewMs),
          style = MaterialTheme.typography.labelSmall,
          color = Color.White,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }

    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(22.dp)
          .pointerInput(Unit) {
            awaitEachGesture {
              val down = awaitFirstDown(requireUnconsumed = false)
              down.consume()
              val w = size.width.coerceAtLeast(1).toFloat()
              val initFrac = (down.position.x / w).coerceIn(0f, 1f)
              isDragging = true
              currentOnScrubbingChanged(true)
              dragFraction = initFrac
              previewMs = (initFrac * currentSafeDur).toLong()
              currentOnPreview(previewMs)

              var lastFrac = initFrac
              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                  change.consume()
                  currentOnSeekTo((lastFrac * currentSafeDur).toLong())
                  break
                }
                val f = (change.position.x / w).coerceIn(0f, 1f)
                lastFrac = f
                dragFraction = f
                previewMs = (f * currentSafeDur).toLong()
                currentOnPreview(previewMs)
                change.consume()
              }
              isDragging = false
              currentOnScrubbingChanged(false)
            }
          },
      contentAlignment = Alignment.BottomCenter
    ) {
      Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
        val trackHeight =
          when {
            isDragging -> 6.dp.toPx()
            showThumb -> 3.5.dp.toPx()
            else -> 2.5.dp.toPx()
          }
        val centerY = size.height - (if (showThumb || isDragging) 6.dp.toPx() else trackHeight / 2f)
        val trackTop = centerY - trackHeight / 2f

        // Track and played part in the chosen slider style.
        drawSeekTrack(style, activeFraction, centerY, trackHeight, clock.value, isDragging)

        // SponsorBlock category-colored markers over the seekbar track
        if (durationMs > 0L) {
          segments.forEach { seg ->
            val startFrac = (seg.startMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)
            val endFrac = (seg.endMs.toFloat() / safeDur.toFloat()).coerceIn(startFrac, 1f)
            val segLeft = size.width * startFrac
            val segWidth = ((size.width * endFrac) - segLeft).coerceAtLeast(4.dp.toPx())
            val segColor = Color(SponsorBlockCategory.fromApiKey(seg.category).colorHex)
            drawRect(
              color = segColor,
              topLeft = Offset(segLeft, trackTop),
              size = Size(segWidth, trackHeight)
            )
          }
        }

        // Chapter starts: small gaps in the bar, like YouTube.
        if (durationMs > 0L && chapters.size > 1) {
          val gap = 2.dp.toPx()
          chapters.drop(1).forEach { c ->
            val x = size.width * (c.startMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)
            drawRect(
              color = Color.Black.copy(alpha = 0.75f),
              topLeft = Offset(x - gap / 2f, trackTop - 0.5f),
              size = Size(gap, trackHeight + 1f),
              blendMode = androidx.compose.ui.graphics.BlendMode.DstOut
            )
          }
        }

        // Red circular scrubbing thumb dot when controls are shown or user is scrubbing
        if (showThumb || isDragging) {
          val edge = 6.dp.toPx()
          drawSeekThumb(
            style,
            (size.width * activeFraction).coerceIn(edge, (size.width - edge).coerceAtLeast(edge)),
            centerY, isDragging, clock.value
          )
        }
      }
    }
  }
}

/** "1.2K" style count. */
private fun compactCount(n: Long): String {
  fun f(v: Double, u: String) = String.format(java.util.Locale.US, if (v < 10) "%.1f" else "%.0f", v).removeSuffix(".0") + u
  return when {
    n >= 1_000_000_000 -> f(n / 1e9, "B")
    n >= 1_000_000 -> f(n / 1e6, "M")
    n >= 1_000 -> f(n / 1e3, "K")
    else -> n.toString()
  }
}


/** Every chapter with its start time; the one playing now is highlighted. Tap to jump there. */
@kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ChapterListSheet(
  chapters: List<com.example.plugins.VideoChapter>,
  positionMs: Long,
  thumbnail: String?,
  storyboard: com.example.player.Storyboard?,
  onPick: (Long) -> Unit,
  onDismiss: () -> Unit
) {
  val colors = MaterialTheme.colorScheme
  val nowIdx = chapters.indexOfLast { it.startMs <= positionMs }
  androidx.compose.material3.ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = colors.background,
    shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
  ) {
    Text(
      "Chapters",
      style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
      modifier = Modifier.padding(start = 20.dp, bottom = 8.dp)
    )
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (nowIdx - 1).coerceAtLeast(0))
    LazyColumn(state = listState, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 28.dp)) {
      itemsIndexed(chapters, key = { i, c -> "ch_${i}_${c.startMs}" }) { i, c ->
        val now = i == nowIdx
        Row(
          Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (now) colors.primary.copy(alpha = 0.14f) else Color.Transparent)
            .clickable { onPick(c.startMs) }
            .padding(8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Box(Modifier.size(width = 112.dp, height = 63.dp).clip(RoundedCornerShape(10.dp)).background(colors.surfaceVariant)) {
            if (storyboard != null) StoryboardFrame(storyboard, c.startMs + 1500L, 112.dp, 63.dp)
            else if (!thumbnail.isNullOrBlank()) AsyncImage(model = thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
          }
          Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(c.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (now) FontWeight.Bold else FontWeight.Medium), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
              formatDurationMs(c.startMs) + if (now) " · playing" else "",
              style = MaterialTheme.typography.labelMedium,
              color = if (now) colors.primary else colors.onSurfaceVariant
            )
          }
        }
      }
    }
  }
}


/** Every caption track the video has: the creator's own first, then automatic ones. */
@kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CaptionListSheet(
  tracks: List<com.example.plugins.SubtitleTrack>,
  enabled: Boolean,
  selectedLabel: String?,
  onPick: (com.example.plugins.SubtitleTrack?) -> Unit,
  onDismiss: () -> Unit
) {
  val colors = MaterialTheme.colorScheme
  val sorted = remember(tracks) {
    tracks.sortedWith(compareBy<com.example.plugins.SubtitleTrack> { it.label.contains("auto", true) }.thenBy { it.label.lowercase() })
  }
  androidx.compose.material3.ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = colors.background,
    shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
  ) {
    Text(
      "Captions",
      style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
      modifier = Modifier.padding(start = 20.dp, bottom = 8.dp)
    )
    LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 28.dp)) {
      item(key = "cc_off") { CaptionRow("Off", null, !enabled) { onPick(null) } }
      itemsIndexed(sorted, key = { i, t -> "cc_${i}_${t.label}" }) { _, t ->
        val on = enabled && (selectedLabel == t.label || (selectedLabel == null && t == sorted.firstOrNull()))
        CaptionRow(
          t.label.ifBlank { t.languageCode },
          if (t.label.contains("auto", true)) "Made by YouTube automatically" else t.languageCode.uppercase(),
          on
        ) { onPick(t) }
      }
    }
  }
}

@Composable
private fun CaptionRow(title: String, sub: String?, selected: Boolean, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
      .background(if (selected) colors.primary.copy(alpha = 0.14f) else Color.Transparent)
      .clickable(onClick = onClick)
      .padding(horizontal = 14.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal))
      if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
    if (selected) Icon(Icons.Filled.Check, null, tint = colors.primary)
  }
}
