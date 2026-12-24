package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.HeartBroken
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.player.PlexoMediaItem
import com.example.ui.components.ThumbImage
import com.example.ui.components.shareLink
import com.example.ui.components.shareUrl
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private enum class Burst { LIKE, DISLIKE, SAVE, DOWNLOAD }

private val heightRx = Regex("(\\d{3,4})p")

/** Sharpest stream up to [maxHeight] (1080p, or 480p on a weak connection), video plus its separate sound track when there is one. */
private fun bestStreams(r: PlexoMediaItem, maxHeight: Int = 1080): Pair<String, String?> {
  val best =
    r.qualities
      .filter { it.url.startsWith("http") }
      .mapNotNull { q -> heightRx.find(q.label)?.groupValues?.get(1)?.toIntOrNull()?.let { h -> h to q } }
      .filter { it.first <= maxHeight }
      .maxByOrNull { it.first }
      ?.second
  return if (best != null) best.url to best.audioUrl else r.uri to r.audioUri
}

/**
 * Vertical Shorts as rounded cards, one per page, swiped up and down like reels.
 * Tap: pause. Double tap: like. Hold: 2x speed. Swipe left: dislike. Swipe right: save or download.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ShortsScreen(
  shorts: List<PlexoMediaItem>,
  likedIds: Set<String>,
  swipeRightDownloads: Boolean,
  preloadCount: Int,
  backgroundPlay: Boolean,
  query: String,
  onSearch: (String) -> Unit,
  isRefreshing: Boolean,
  fullscreen: Boolean,
  onRefresh: () -> Unit,
  onSetFullscreen: (Boolean) -> Unit,
  onLoadMore: () -> Unit,
  resolve: suspend (PlexoMediaItem) -> PlexoMediaItem?,
  onLike: (PlexoMediaItem) -> Unit,
  onDislike: (PlexoMediaItem) -> Unit,
  onSave: (PlexoMediaItem) -> Unit,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val view = LocalView.current
  val scope = rememberCoroutineScope()

  // Two players: one shows the current Short, the other gets the next one ready in advance.
  val players =
    remember {
      Array(2) {
        ExoPlayer.Builder(context).build().apply {
          repeatMode = Player.REPEAT_MODE_ONE
          videoChangeFrameRateStrategy = C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
        }
      }
    }
  val loadedId = remember { arrayOfNulls<String>(2) }
  val renderedId = remember { mutableStateMapOf<Int, String?>() }
  var active by remember { mutableIntStateOf(0) }

  DisposableEffect(Unit) {
    view.keepScreenOn = true
    val listeners =
      players.mapIndexed { i, p ->
        object : Player.Listener {
          override fun onRenderedFirstFrame() {
            renderedId[i] = loadedId[i]
          }
        }.also { p.addListener(it) }
      }
    onDispose {
      view.keepScreenOn = false
      players.forEachIndexed { i, p ->
        p.removeListener(listeners[i])
        p.release()
      }
    }
  }

  var paused by remember { mutableStateOf(false) }
  // Leaving or minimising the app stops the Short, unless background play is switched on.
  val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner, backgroundPlay) {
    val obs =
      androidx.lifecycle.LifecycleEventObserver { _, e ->
        if (!backgroundPlay) {
          when (e) {
            androidx.lifecycle.Lifecycle.Event.ON_STOP -> players.forEach { it.playWhenReady = false }
            androidx.lifecycle.Lifecycle.Event.ON_START -> if (!paused) players[active].playWhenReady = true
            else -> Unit
          }
        }
      }
    lifecycleOwner.lifecycle.addObserver(obs)
    onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
  }
  // Sound tracks of the Short on screen, and the one picked by hand (if any).
  var tracks by remember { mutableStateOf<List<com.example.player.AudioTrackOption>>(emptyList()) }
  var showLanguages by remember { mutableStateOf(false) }

  if (shorts.isEmpty()) {
    LaunchedEffect(Unit) { onLoadMore() }
    Box(modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
      if (isRefreshing || query.isBlank()) CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
      else Text("No Shorts found for \"$query\"", color = Color.White)
      ShortsSearchBar(
        query = query,
        compact = false,
        onSearch = onSearch,
        modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(horizontal = 12.dp, vertical = 7.dp)
      )
    }
    return
  }

  val pagerState = rememberPagerState(pageCount = { shorts.size })
  var burst by remember { mutableStateOf<Pair<Burst, Long>?>(null) }
  fun fire(kind: Burst) {
    burst = kind to System.nanoTime()
  }

  LaunchedEffect(pagerState.settledPage, shorts.size) {
    if (pagerState.settledPage >= shorts.size - 4) onLoadMore()
  }

  suspend fun load(i: Int, item: PlexoMediaItem, audioOverride: String? = null) {
    if (loadedId[i] == item.id && audioOverride == null) return
    loadedId[i] = item.id
    renderedId[i] = null
    players[i].stop()
    val r = resolve(item)
    if (r == null || loadedId[i] != item.id) return
    val weak = com.example.core.Bloom.weakNetwork.value && com.example.core.WeakNet.isWeak(context)
    val (videoUrl, ownAudio) = bestStreams(r, if (weak) 480 else 1080)
    val audioUrl = audioOverride ?: ownAudio
    val factory = DefaultMediaSourceFactory(context)
    val video = factory.createMediaSource(MediaItem.fromUri(videoUrl))
    val audio = audioUrl?.takeIf { it.startsWith("http") }
    players[i].setMediaSource(
      if (audio != null) MergingMediaSource(video, factory.createMediaSource(MediaItem.fromUri(audio))) else video
    )
    players[i].setPlaybackSpeed(1f)
    players[i].prepare()
  }

  // Play the Short the pager settled on; get the next one ready on the spare player.
  val settled = pagerState.settledPage
  val current = shorts.getOrNull(settled)
  LaunchedEffect(current?.id) {
    val item = current ?: return@LaunchedEffect
    paused = false
    val spare = 1 - active
    if (loadedId[spare] == item.id) active = spare
    val a = active
    players[1 - a].playWhenReady = false
    tracks = emptyList()
    load(a, item)
    players[a].setPlaybackSpeed(1f)
    players[a].playWhenReady = true
    tracks = resolve(item)?.audioTracks.orEmpty()
    shorts.getOrNull(settled + 1)?.let { next ->
      load(1 - a, next)
      players[1 - a].playWhenReady = false
    }
  }
  // Look up the streams of the following Shorts ahead of time, so they start quickly.
  LaunchedEffect(settled, preloadCount, shorts.size) {
    for (k in 2..preloadCount) {
      val item = shorts.getOrNull(settled + k) ?: break
      resolve(item)
    }
  }

  // In full screen, Back brings the bottom bar and the card look back.
  androidx.activity.compose.BackHandler(enabled = fullscreen) { onSetFullscreen(false) }

  androidx.compose.material3.pulltorefresh.PullToRefreshBox(
    isRefreshing = isRefreshing,
    onRefresh = onRefresh,
    modifier = modifier.fillMaxSize().background(Color.Black)
  ) {
    VerticalPager(
      state = pagerState,
      beyondViewportPageCount = 1,
      key = { shorts[it].id },
      modifier = Modifier.fillMaxSize()
    ) { page ->
      val item = shorts[page]
      val isCurrent = pagerState.settledPage == page
      val dragX = remember(item.id) { Animatable(0f) }
      val liked = item.id in likedIds
      val cardShape = RoundedCornerShape(if (fullscreen) 0.dp else 30.dp)

      fun next() {
        scope.launch {
          if (page < shorts.lastIndex) pagerState.animateScrollToPage(page + 1)
          dragX.snapTo(0f)
        }
      }

      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .then(
              if (fullscreen) Modifier
              else Modifier.statusBarsPadding().padding(start = 10.dp, end = 10.dp, top = 60.dp, bottom = 104.dp)
            )
            .graphicsLayer {
              // Tinder-style: the card follows the finger and tilts as it goes.
              translationX = dragX.value
              rotationZ = (dragX.value / size.width) * 14f
              alpha = 1f - (abs(dragX.value) / size.width).coerceIn(0f, 0.6f)
            }
            .shadow(18.dp, cardShape)
            .clip(cardShape)
            .background(Color(0xFF111111))
            .pointerInput(item.id) {
              detectTapGestures(
                onTap = {
                  if (isCurrent) {
                    paused = !paused
                    players[active].playWhenReady = !paused
                  }
                },
                onDoubleTap = {
                  if (!liked) onLike(item)
                  fire(Burst.LIKE)
                },
                onLongPress = { if (isCurrent) players[active].setPlaybackSpeed(2f) },
                onPress = {
                  tryAwaitRelease()
                  players[active].setPlaybackSpeed(1f)
                }
              )
            }
            .pointerInput(item.id, swipeRightDownloads) {
              detectHorizontalDragGestures(
                onDragEnd = {
                  val w = size.width.toFloat()
                  scope.launch {
                    when {
                      dragX.value < -w * 0.28f -> {
                        fire(Burst.DISLIKE)
                        dragX.animateTo(-w * 1.3f, tween(200))
                        onDislike(item)
                        next()
                      }
                      dragX.value > w * 0.28f -> {
                        fire(if (swipeRightDownloads) Burst.DOWNLOAD else Burst.SAVE)
                        dragX.animateTo(w * 1.3f, tween(200))
                        onSave(item)
                        next()
                      }
                      else -> dragX.animateTo(0f, spring(dampingRatio = 0.55f))
                    }
                  }
                },
                onDragCancel = { scope.launch { dragX.animateTo(0f, tween(200)) } },
                onHorizontalDrag = { change, amount ->
                  change.consume()
                  scope.launch { dragX.snapTo(dragX.value + amount) }
                }
              )
            }
      ) {
        ThumbImage(item.thumbnailPath, item.title, Modifier.fillMaxSize())
        if (isCurrent) {
          val ready = renderedId[active] == item.id
          AndroidView(
            factory = { ctx ->
              (android.view.LayoutInflater.from(ctx).inflate(com.example.R.layout.plexo_player_texture, null) as PlayerView).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
              }
            },
            update = { if (it.player !== players[active]) it.player = players[active] },
            onRelease = { it.player = null },
            modifier = if (ready) Modifier.fillMaxSize() else Modifier.size(1.dp)
          )
          if (!ready) {
            CircularProgressIndicator(
              color = Color.White,
              strokeWidth = 2.5.dp,
              modifier = Modifier.align(Alignment.Center).size(34.dp)
            )
          }
        }

        Box(
          modifier =
            Modifier.align(Alignment.TopEnd).then(if (fullscreen) Modifier.statusBarsPadding() else Modifier)
              .padding(12.dp).size(42.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f))
              .clickable { onSetFullscreen(!fullscreen) },
          contentAlignment = Alignment.Center
        ) {
          Icon(
            if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
            "Full screen",
            tint = Color.White,
            modifier = Modifier.size(24.dp)
          )
        }

        if (isCurrent && paused) {
          Icon(
            Icons.Filled.PlayArrow,
            "Paused",
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.align(Alignment.Center).size(84.dp)
          )
        }

        Box(
          Modifier.fillMaxWidth().height(230.dp).align(Alignment.BottomCenter)
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
        )
        Column(
          modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 80.dp, bottom = 20.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (item.creatorAvatar != null) {
              Box(Modifier.size(34.dp).clip(CircleShape)) { ThumbImage(item.creatorAvatar, null, Modifier.fillMaxSize()) }
            }
            Text(
              item.creator.ifBlank { "YouTube Shorts" },
              color = Color.White,
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              maxLines = 1
            )
          }
          if (item.title.isNotBlank()) {
            Text(item.title, color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
          }
        }
        Column(
          modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 22.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
          horizontalAlignment = Alignment.CenterHorizontally
        ) {
          val likePop = remember(item.id) { Animatable(1f) }
          LaunchedEffect(liked) {
            likePop.snapTo(0.6f)
            likePop.animateTo(1f, spring(dampingRatio = 0.32f, stiffness = 420f))
          }
          Box(Modifier.graphicsLayer { scaleX = likePop.value; scaleY = likePop.value }) {
            SideButton(if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (liked) Color(0xFFFF3B5C) else Color.White) {
              if (!liked) fire(Burst.LIKE)
              onLike(item)
            }
          }
          SideButton(Icons.Filled.ThumbDown, Color.White) {
            fire(Burst.DISLIKE)
            onDislike(item)
            scope.launch {
              delay(650)
              next()
            }
          }
          SideButton(if (swipeRightDownloads) Icons.Filled.Download else Icons.Filled.BookmarkAdd, Color.White) {
            fire(if (swipeRightDownloads) Burst.DOWNLOAD else Burst.SAVE)
            onSave(item)
          }
          SideButton(Icons.Filled.Share, Color.White) {
            shareLink(context, item.title, item.shareUrl())
          }
          if (isCurrent && tracks.size > 1) {
            Box {
              SideButton(Icons.Filled.Translate, Color.White) { showLanguages = true }
              androidx.compose.material3.DropdownMenu(expanded = showLanguages, onDismissRequest = { showLanguages = false }) {
                tracks.forEach { t ->
                  androidx.compose.material3.DropdownMenuItem(
                    text = { Text(if (t.original) "${t.label} (original)" else t.label) },
                    onClick = {
                      showLanguages = false
                      scope.launch {
                        val pos = players[active].currentPosition
                        load(active, item, audioOverride = t.url)
                        players[active].seekTo(pos)
                        players[active].playWhenReady = true
                      }
                    }
                  )
                }
              }
            }
          }
        }
      }
    }

    ShortsSearchBar(
      query = query,
      compact = fullscreen,
      onSearch = onSearch,
      modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(horizontal = 12.dp, vertical = 7.dp)
    )

    burst?.let { (kind, stamp) ->
      ActionBurst(kind = kind, stamp = stamp, onDone = { if (burst?.second == stamp) burst = null }, modifier = Modifier.align(Alignment.Center))
    }

    // 1.2 one-time tip for the Shorts tab.
    com.example.ui.TipOnce(
      "shorts", "Swipe up for the next Short. Tap to pause, double-tap to like, hold for 2x speed. Swipe left to dislike, right to save. The mic in search lets you search by voice.",
      modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp),
      visible = shorts.isNotEmpty()
    )
  }
}

/**
 * Instagram-style reaction: the icon pops in with a quick overshoot, sits for a moment,
 * then drifts up and fades away.
 */
@Composable
private fun ActionBurst(kind: Burst, stamp: Long, onDone: () -> Unit, modifier: Modifier = Modifier) {
  val scale = remember(stamp) { Animatable(0f) }
  val rise = remember(stamp) { Animatable(0f) }
  val tilt = remember(stamp) { ((stamp / 1000L) % 31L).toFloat() - 15f }
  LaunchedEffect(stamp) {
    scale.animateTo(1.25f, tween(170, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    scale.animateTo(0.92f, tween(110))
    scale.animateTo(1f, tween(90))
    delay(330)
    launch { scale.animateTo(0.8f, tween(280)) }
    rise.animateTo(1f, tween(280, easing = androidx.compose.animation.core.FastOutLinearInEasing))
    onDone()
  }
  val icon =
    when (kind) {
      Burst.LIKE -> Icons.Rounded.Favorite
      Burst.DISLIKE -> Icons.Rounded.HeartBroken
      Burst.SAVE -> Icons.Rounded.Bookmark
      Burst.DOWNLOAD -> Icons.Rounded.Download
    }
  val brush =
    if (kind == Burst.LIKE) Brush.linearGradient(listOf(Color(0xFFFF7A59), Color(0xFFFF2D6F), Color(0xFFC837AB)))
    else Brush.linearGradient(listOf(Color.White, Color(0xFFEDEDED)))
  Icon(
    icon,
    null,
    tint = Color.White,
    modifier =
      modifier
        .size(132.dp)
        .graphicsLayer {
          scaleX = scale.value
          scaleY = scale.value
          rotationZ = tilt
          translationY = -110f * rise.value * density
          alpha = 1f - rise.value
          compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
        }
        .drawWithContent {
          drawContent()
          drawRect(brush = brush, blendMode = androidx.compose.ui.graphics.BlendMode.SrcIn)
        }
  )
}

/** Search for Shorts. Wide pill normally; a round magnifying glass in full screen that opens when tapped. */
@Composable
private fun ShortsSearchBar(query: String, compact: Boolean, onSearch: (String) -> Unit, modifier: Modifier = Modifier) {
  var open by remember(compact) { mutableStateOf(!compact) }
  var text by remember(query) { mutableStateOf(query) }
  val focus = androidx.compose.ui.platform.LocalFocusManager.current
  androidx.compose.foundation.layout.BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
    val w by androidx.compose.animation.core.animateDpAsState(
      targetValue = if (open) maxWidth else 46.dp,
      animationSpec = spring(dampingRatio = 0.78f, stiffness = 260f),
      label = "shortsSearchWidth"
    )
    Row(
      modifier =
        Modifier
          .size(width = w, height = 46.dp)
          .clip(RoundedCornerShape(23.dp))
          .background(Color.Black.copy(alpha = 0.5f))
          .clickable(enabled = !open) { open = true },
      verticalAlignment = Alignment.CenterVertically
    ) {
      Icon(Icons.Rounded.Search, "Search Shorts", tint = Color.White, modifier = Modifier.padding(start = 11.dp).size(24.dp))
      if (w > 130.dp) {
        androidx.compose.foundation.text.BasicTextField(
          value = text,
          onValueChange = { text = it },
          singleLine = true,
          textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
          cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
          keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
          keyboardActions =
            androidx.compose.foundation.text.KeyboardActions(
              onSearch = {
                onSearch(text)
                focus.clearFocus()
                if (compact) open = false
              }
            ),
          modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
          decorationBox = { inner ->
            if (text.isEmpty()) Text("Search Shorts", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodyLarge)
            inner()
          }
        )
        if (text.isEmpty()) {
          val voice = com.example.ui.components.rememberVoiceSearch { said -> text = said; onSearch(said); focus.clearFocus(); if (compact) open = false }
          if (voice != null) {
            Icon(
              Icons.Rounded.Mic, "Voice search", tint = Color.White,
              modifier = Modifier.clip(CircleShape).clickable { voice() }.padding(8.dp).size(22.dp)
            )
          }
        }
        if (text.isNotEmpty() || compact) {
          Icon(
            Icons.Rounded.Close,
            "Clear",
            tint = Color.White,
            modifier =
              Modifier
                .clip(CircleShape)
                .clickable {
                  if (text.isNotEmpty()) {
                    text = ""
                    if (query.isNotEmpty()) onSearch("")
                  } else {
                    focus.clearFocus()
                    open = false
                  }
                }
                .padding(10.dp)
                .size(20.dp)
          )
        }
      }
    }
  }
}

@Composable
private fun SideButton(icon: ImageVector, tint: Color, onClick: () -> Unit) {
  Box(
    modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable(onClick = onClick),
    contentAlignment = Alignment.Center
  ) { Icon(icon, null, tint = tint, modifier = Modifier.size(26.dp)) }
}
