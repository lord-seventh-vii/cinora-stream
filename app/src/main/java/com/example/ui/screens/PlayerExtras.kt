package com.example.ui.screens

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.core.CorePrefs
import com.example.player.PlaybackStats
import com.example.player.Storyboard
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.min

/**
 * Ambient fill for black bars (full screen): when the video doesn't fill the screen, the bars
 * show a blurred, enlarged, slightly darkened copy of the picture that moves with it.
 *
 * Light on battery: the copy is a 64×36 snapshot taken a few times a second, not a second video.
 * Only drawn when bars are actually visible (Fit mode and a different shape from the screen).
 * Off in Lite mode, in Battery Saver, or with the switch in Settings → Video player.
 */
@Composable
fun AmbientBarFill(
  playerView: PlayerView?,
  videoWidth: Int,
  videoHeight: Int,
  fitMode: Boolean,
  playing: Boolean,
  modifier: Modifier = Modifier
) {
  val enabled by CorePrefs.ambientFill.collectAsState()
  val strength by CorePrefs.ambientStrength.collectAsState()
  val lite by CorePrefs.liteMode.collectAsState()
  val saving = com.example.ui.ambience.rememberBatterySaving()
  var box by remember { mutableStateOf(IntSize.Zero) }
  var frame by remember { mutableStateOf<ImageBitmap?>(null) }

  val barsVisible =
    fitMode && videoWidth > 0 && videoHeight > 0 && box.width > 0 && box.height > 0 &&
      run {
        val va = videoWidth.toFloat() / videoHeight
        val sa = box.width.toFloat() / box.height
        abs(va - sa) / sa > 0.03f
      }
  val active = enabled && !lite && !saving && barsVisible
  val shown by animateFloatAsState(if (active && frame != null) 1f else 0f, tween(450), label = "ambientFill")

  LaunchedEffect(active, playerView, playing) {
    if (!active) return@LaunchedEffect
    val tv = playerView?.videoSurfaceView as? TextureView ?: return@LaunchedEffect
    val bufs = Array(3) { Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888) }
    var n = 0
    while (true) {
      if (tv.isAvailable) {
        val bmp = bufs[n++ % bufs.size]
        runCatching { tv.getBitmap(bmp) }.onSuccess { frame = it.asImageBitmap() }
      }
      delay(if (playing) 250L else 1000L)
    }
  }

  Box(modifier.onSizeChanged { box = it }) {
    val f = frame
    if (shown > 0.01f && f != null && videoWidth > 0 && videoHeight > 0) {
      val (fillAlpha, dark) =
        when (strength) {
          0 -> 0.55f to 0.55f
          2 -> 1f to 0.22f
          else -> 0.8f to 0.4f
        }
      // Everything except the picture itself.
      val bars =
        remember(videoWidth, videoHeight) {
          GenericShape { size, _ ->
            val k = min(size.width / videoWidth, size.height / videoHeight)
            val w = videoWidth * k
            val h = videoHeight * k
            val l = (size.width - w) / 2f
            val t = (size.height - h) / 2f
            fillType = PathFillType.EvenOdd
            addRect(Rect(0f, 0f, size.width, size.height))
            addRect(Rect(l, t, l + w, t + h))
          }
        }
      Box(Modifier.fillMaxSize().clip(bars)) {
        Canvas(Modifier.fillMaxSize().blur(28.dp, BlurredEdgeTreatment.Rectangle)) {
          // Enlarged a little, so the edges of the copy never show.
          val grow = 1.18f
          val w = size.width * grow
          val h = size.height * grow
          drawImage(
            image = f,
            dstOffset = IntOffset(((size.width - w) / 2f).toInt(), ((size.height - h) / 2f).toInt()),
            dstSize = IntSize(w.toInt(), h.toInt()),
            alpha = fillAlpha * shown,
            filterQuality = FilterQuality.Low
          )
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dark * shown)))
      }
    }
  }
}

/** The frame from the video's storyboard at a given time, cut out of its page image. */
@Composable
fun StoryboardFrame(storyboard: Storyboard, positionMs: Long, width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp) {
  val f = storyboard.frameAt(positionMs) ?: return
  Box(Modifier.size(width, height).clip(RoundedCornerShape(10.dp))) {
    AsyncImage(
      model = f.url,
      contentDescription = null,
      contentScale = ContentScale.FillBounds,
      modifier =
        Modifier
          .wrapContentSize(Alignment.TopStart, unbounded = true)
          .requiredSize(width * storyboard.columns, height * storyboard.rows)
          .offset(x = -(width * f.column), y = -(height * f.row))
    )
  }
}

/** Hidden stats panel: time to first frame, buffer, dropped frames and formats. */
@Composable
fun PlaybackStatsPanel(player: Player?, quality: String, modifier: Modifier = Modifier) {
  val snap by PlaybackStats.snapshot.collectAsState()
  var bufferMs by remember { mutableLongStateOf(0L) }
  var tick by remember { mutableIntStateOf(0) }
  LaunchedEffect(player) {
    while (true) {
      bufferMs = player?.let { (it.bufferedPosition - it.currentPosition).coerceAtLeast(0L) } ?: 0L
      tick++
      delay(500)
    }
  }
  val lines =
    listOf(
      "First frame" to (snap.timeToFirstFrameMs?.let { "$it ms" } ?: "–"),
      "Buffer ahead" to "%.1f s".format(bufferMs / 1000f),
      "Dropped frames" to "${snap.droppedFrames}",
      "Quality" to quality,
      "Video" to snap.videoFormat,
      "Decoder" to snap.decoder,
      "Audio" to snap.audioFormat,
      "Phone" to (if (com.example.core.DeviceProfile.isLowEnd) "low-end" else "standard") +
        " · HW AV1 ${if (com.example.core.DeviceProfile.hwAv1) "yes" else "no"}" +
        " · HW VP9 ${if (com.example.core.DeviceProfile.hwVp9) "yes" else "no"}"
    )
  Column(
    modifier
      .clip(RoundedCornerShape(12.dp))
      .background(Color.Black.copy(alpha = 0.72f))
      .padding(horizontal = 10.dp, vertical = 8.dp)
  ) {
    lines.forEach { (k, v) ->
      Text(
        "$k: $v",
        color = Color.White,
        fontFamily = FontFamily.Monospace,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        style = MaterialTheme.typography.labelSmall
      )
    }
  }
}

/**
 * Quiet mode 🤫 captions: float over the video while it plays without sound. In full screen there's
 * no dark box, just shadowed text; in the normal player a light see-through glass strip. At most two
 * lines at once: when a third arrives the oldest goes. Sound notes like [music] show in italics.
 * Videos without captions show their lyrics instead (music videos).
 */
@Composable
fun QuietCaptions(
  player: Player?,
  item: com.example.player.PlexoMediaItem,
  positionMs: Long,
  fullscreen: Boolean,
  modifier: Modifier = Modifier
) {
  val lines = remember(item.id) { androidx.compose.runtime.mutableStateListOf<Pair<Long, String>>() }
  var lastCueAt by remember(item.id) { mutableLongStateOf(0L) }
  var counter by remember(item.id) { mutableLongStateOf(0L) }
  androidx.compose.runtime.DisposableEffect(player, item.id) {
    val l =
      object : Player.Listener {
        override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
          val text = cueGroup.cues.mapNotNull { it.text?.toString()?.trim() }.filter { it.isNotBlank() }
          if (text.isEmpty()) return
          lastCueAt = System.currentTimeMillis()
          text.flatMap { it.split('\n') }.map { it.trim() }.filter { it.isNotBlank() }.forEach { t ->
            if (lines.lastOrNull()?.second != t) {
              lines.add(++counter to t)
              while (lines.size > 2) lines.removeAt(0)
            }
          }
        }
      }
    player?.addListener(l)
    onDispose { player?.removeListener(l) }
  }
  // Captions that stopped arriving fade away after a few seconds.
  LaunchedEffect(lastCueAt) {
    if (lastCueAt == 0L) return@LaunchedEffect
    delay(4500)
    if (System.currentTimeMillis() - lastCueAt >= 4400) lines.clear()
  }

  // No captions at all: lyrics (when Lyrics are switched on), following the music.
  val lyricsOn by com.example.core.ExtrasPrefs.lyrics.collectAsState()
  val lyrics by androidx.compose.runtime.produceState<com.example.core.Lyrics.Result?>(null, item.id, lyricsOn) {
    value =
      if (item.subtitles.isEmpty() && lyricsOn && !item.isLocalFile) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.example.core.Lyrics.fetch(item) }
      } else null
  }
  val shown: List<Pair<Long, String>> =
    if (lines.isNotEmpty()) lines.toList()
    else {
      val synced = lyrics?.synced.orEmpty()
      val i = synced.indexOfLast { it.timeMs <= positionMs + 200 }
      if (i < 0) emptyList()
      else listOfNotNull(synced.getOrNull(i - 1), synced[i]).filter { it.text.isNotBlank() }.map { it.timeMs to it.text }
    }

  Column(
    modifier = modifier.animateContentSize(),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    shown.forEachIndexed { idx, (id, text) ->
      androidx.compose.runtime.key(id) {
        val isNote = text.startsWith("[") && text.endsWith("]") || text.startsWith("♪")
        val alpha = remember { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(Unit) { alpha.animateTo(1f, tween(220)) }
        // The older of two lines is a little dimmer.
        val dim = if (shown.size == 2 && idx == 0) 0.72f else 1f
        val style =
          MaterialTheme.typography.titleMedium.copy(
            fontSize = if (fullscreen) 20.sp else 16.sp,
            fontWeight = if (isNote) androidx.compose.ui.text.font.FontWeight.Normal else androidx.compose.ui.text.font.FontWeight.SemiBold,
            fontStyle = if (isNote) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.9f), androidx.compose.ui.geometry.Offset(0f, 2f), 10f)
          )
        Text(
          text,
          color = Color.White.copy(alpha = alpha.value * dim),
          style = style,
          modifier =
            Modifier.padding(vertical = 2.dp)
              .then(
                if (fullscreen) Modifier
                else Modifier.clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.28f * alpha.value)).padding(horizontal = 10.dp, vertical = 3.dp)
              )
        )
      }
    }
  }
}
