package com.example.ui.ambience

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

/** Real filmed scenes shipped with the app: name to its video. */
val REAL_AMBIENCES = mapOf("Rainy city (real)" to com.example.R.raw.amb_rainy_city)

const val CUSTOM_AMBIENCE = "Your video or photo"

/**
 * A real, filmed ambience: a short silent clip that loops seamlessly (or the person's own
 * photo or video). It rests while [paused].
 */
@Composable
fun AmbienceVideo(
  uri: String,
  modifier: Modifier = Modifier,
  blurDp: Float = 0f,
  opacity: Float = 1f,
  paused: Boolean = false,
  isPhoto: Boolean = false
) {
  val look =
    modifier
      .graphicsLayer { alpha = opacity }
      .then(if (blurDp > 0.5f) Modifier.blur(blurDp.dp) else Modifier)
  if (isPhoto) {
    coil.compose.AsyncImage(model = uri, contentDescription = null, contentScale = ContentScale.Crop, modifier = look)
    return
  }
  val context = LocalContext.current
  val player =
    remember(uri) {
      ExoPlayer.Builder(context).build().apply {
        volume = 0f
        repeatMode = Player.REPEAT_MODE_ONE
        videoChangeFrameRateStrategy = C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
        // Never take sound focus away from the video you are watching.
        setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, false)
        setMediaItem(MediaItem.fromUri(uri))
        prepare()
      }
    }
  var shown by remember(uri) { mutableStateOf(false) }
  DisposableEffect(player) {
    val l =
      object : Player.Listener {
        override fun onRenderedFirstFrame() {
          shown = true
        }
      }
    player.addListener(l)
    onDispose {
      player.removeListener(l)
      player.release()
    }
  }
  LaunchedEffect(paused, player) { player.playWhenReady = !paused }
  Box(modifier = look) {
    AndroidView(
      factory = { ctx ->
        (android.view.LayoutInflater.from(ctx).inflate(com.example.R.layout.plexo_player_texture, null) as PlayerView).apply {
          useController = false
          resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
          setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
          this.player = player
        }
      },
      onRelease = { it.player = null },
      modifier = if (shown) Modifier.fillMaxSize() else Modifier.size(1.dp)
    )
  }
}

/** The address of a bundled real ambience clip. */
fun rawAmbienceUri(context: android.content.Context, res: Int): String =
  "android.resource://${context.packageName}/$res"
