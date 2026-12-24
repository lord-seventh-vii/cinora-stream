package com.example.ui.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.player.PlexoMediaItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Autoplay on Home: the video card in the middle of the screen plays by itself, muted (with a
 * "Tap for sound" button), after a short moment. It stops when scrolled away; a tap opens the full player at the same moment.
 */
object HomeAutoplay {
  /** The card playing now (or about to). */
  val activeId = MutableStateFlow<String?>(null)
  /** True while something else needs the sound (the main player is open or playing). */
  val blocked = MutableStateFlow(false)
  /** Starts muted; "Tap for sound" turns sound on until the app is closed. */
  val muted = MutableStateFlow(true)
  /** Where autoplay got to, so the full player can carry on from there. */
  private val reached = ConcurrentHashMap<String, Long>()

  fun remember(id: String, positionMs: Long) { if (positionMs > 1500) reached[id] = positionMs }

  /** The moment to start the full player at, once (then forgotten). */
  fun takeStart(id: String): Long? = reached.remove(id)

  /** Should autoplay run now? "always", "wifi" (default) or "off". */
  fun allowed(context: Context): Boolean {
    when (com.example.core.Bloom.autoplay.value) {
      "off" -> return false
      "always" -> return true
    }
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
  }
}

/** Finds a small stream with sound for autoplay: (video, separate audio or null). Provided by the app root. */
val LocalAutoplaySource = staticCompositionLocalOf<suspend (PlexoMediaItem) -> Pair<String, String?>?> { { null } }

/** The playing picture on a card's thumbnail (the thumbnail stays underneath until the first frame). */
@Composable
fun AutoplayVideo(item: PlexoMediaItem, modifier: Modifier = Modifier) {
  val source = LocalAutoplaySource.current
  val src by produceState<Pair<String, String?>?>(null, item.id) { value = runCatching { source(item) }.getOrNull() }
  val s = src ?: return
  val context = LocalContext.current
  val muted by HomeAutoplay.muted.collectAsState()
  val player =
    remember(s) {
      ExoPlayer.Builder(context).build().apply {
        volume = if (HomeAutoplay.muted.value) 0f else 1f
        trackSelectionParameters = trackSelectionParameters.buildUpon().setMaxVideoSize(854, 480).build()
        val f = DefaultMediaSourceFactory(context)
        val video = f.createMediaSource(MediaItem.fromUri(s.first))
        setMediaSource(if (s.second != null) MergingMediaSource(video, f.createMediaSource(MediaItem.fromUri(s.second!!))) else video)
        prepare()
        playWhenReady = true
      }
    }
  var shown by remember(s) { mutableStateOf(false) }
  var progress by remember(s) { mutableFloatStateOf(0f) }
  var scrubAt by remember(s) { mutableStateOf<Float?>(null) }
  LaunchedEffect(muted, player) {
    player.volume = if (muted) 0f else 1f
    // Only with sound does it pause music apps, like any video with sound.
    player.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), !muted)
  }
  DisposableEffect(player) {
    val l = object : Player.Listener { override fun onRenderedFirstFrame() { shown = true } }
    player.addListener(l)
    onDispose {
      HomeAutoplay.remember(item.id, player.currentPosition)
      player.removeListener(l)
      player.release()
    }
  }
  // Pauses when the app goes to the background.
  val owner = LocalLifecycleOwner.current
  DisposableEffect(owner, player) {
    val obs = LifecycleEventObserver { _, e ->
      if (e == Lifecycle.Event.ON_PAUSE) player.pause()
      if (e == Lifecycle.Event.ON_RESUME && HomeAutoplay.activeId.value == item.id) player.play()
    }
    owner.lifecycle.addObserver(obs)
    onDispose { owner.lifecycle.removeObserver(obs) }
  }
  LaunchedEffect(player) {
    while (true) {
      val d = player.duration
      if (d > 0 && d != C.TIME_UNSET && scrubAt == null) progress = (player.currentPosition.toFloat() / d).coerceIn(0f, 1f)
      HomeAutoplay.remember(item.id, player.currentPosition)
      delay(500)
    }
  }
  Box(if (shown) modifier.fillMaxSize() else Modifier.size(1.dp)) {
    AndroidView(
      factory = { ctx ->
        (android.view.LayoutInflater.from(ctx).inflate(com.example.R.layout.plexo_player_texture, null) as PlayerView).apply {
          useController = false
          resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
          this.player = player
        }
      },
      update = { it.player = player },
      modifier = Modifier.fillMaxSize()
    )
    if (shown) {
      // Sound on or off (for this session), top-right.
      Text(
        if (muted) "🔊  Tap for sound" else "🔇",
        fontSize = if (muted) 13.sp else 15.sp,
        color = Color.White,
        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
          .background(Color.Black.copy(alpha = 0.6f)).clickable { HomeAutoplay.muted.value = !muted }
          .padding(horizontal = if (muted) 11.dp else 8.dp, vertical = 6.dp)
      )
      // Thin progress line along the bottom.
      Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(if (scrubAt != null) 5.dp else 3.dp).background(Color(0xFFEF4444)))
      // Thumbnail scrub: slide a finger along the bottom of the playing video to flip through it.
      Box(
        Modifier.align(Alignment.BottomStart).fillMaxWidth().height(44.dp).pointerInput(player) {
          detectHorizontalDragGestures(
            onDragStart = { o ->
              val d = player.duration
              if (d > 0 && d != C.TIME_UNSET) {
                player.pause()
                scrubAt = (o.x / size.width).coerceIn(0f, 1f)
                player.seekTo((scrubAt!! * d).toLong())
              }
            },
            onDragEnd = { scrubAt = null; player.play() },
            onDragCancel = { scrubAt = null; player.play() }
          ) { change, dx ->
            val d = player.duration
            val at = scrubAt
            if (d > 0 && d != C.TIME_UNSET && at != null) {
              change.consume()
              val n = (at + dx / size.width).coerceIn(0f, 1f)
              scrubAt = n
              progress = n
              player.seekTo((n * d).toLong())
            }
          }
        }
      )
      scrubAt?.let { f ->
        val d = player.duration.coerceAtLeast(0)
        Text(
          fmtTime((f * d).toLong()) + " / " + fmtTime(d),
          color = Color.White, fontSize = 13.sp,
          modifier = Modifier.align(Alignment.Center).clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 10.dp, vertical = 5.dp)
        )
      }
    }
  }
}

private fun fmtTime(ms: Long): String {
  val t = ms / 1000
  return if (t >= 3600) "%d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60) else "%d:%02d".format(t / 60, t % 60)
}
