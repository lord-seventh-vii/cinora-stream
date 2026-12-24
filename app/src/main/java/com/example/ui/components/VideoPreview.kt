package com.example.ui.components

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.player.PlexoMediaItem
import kotlinx.coroutines.delay

/** Opens the channel page of a video's creator. Provided by the app root. */
val LocalOpenChannel = staticCompositionLocalOf<(PlexoMediaItem) -> Unit> { {} }

/** Finds a small, quick-to-start stream for a video, for the muted previews. Provided by the app root. */
val LocalPreviewResolver =
  staticCompositionLocalOf<suspend (PlexoMediaItem) -> String?> { { null } }

/** "Not interested" and "Don't recommend channel" from a card's menu. Provided by the app root. */
class TasteActions(val notInterested: (PlexoMediaItem) -> Unit, val blockChannel: (PlexoMediaItem) -> Unit)
val LocalTasteActions = staticCompositionLocalOf<TasteActions?> { null }

/** Gets a video ready in the background (stream link, connection, first seconds). Provided by the app root. */
val LocalPrefetch = staticCompositionLocalOf<(PlexoMediaItem) -> Unit> { {} }

/** When a card stays on screen for a moment, get its video ready so a tap starts instantly. */
@Composable
fun PrefetchWhenShown(item: PlexoMediaItem, dwellMs: Long = 900L) {
  val prefetch = LocalPrefetch.current
  LaunchedEffect(item.id) {
    delay(dwellMs)
    prefetch(item)
  }
}

private val PEEK_SPOTS = floatArrayOf(0.18f, 0.42f, 0.66f, 0.86f, 0.30f, 0.55f)

/**
 * A muted preview of the real video that hops between different moments, like a trailer peek.
 * The caller keeps the thumbnail underneath; this only becomes visible after its first frame.
 */
@Composable
fun PreviewVideo(item: PlexoMediaItem, modifier: Modifier = Modifier) {
  val resolver = LocalPreviewResolver.current
  val url by
    produceState<String?>(initialValue = item.previewUrl, key1 = item.id) {
      if (item.previewUrl == null) value = runCatching { resolver(item) }.getOrNull()
    }
  val u = url ?: return
  val context = LocalContext.current
  val player =
    remember(u) {
      ExoPlayer.Builder(context).build().apply {
        volume = 0f
        repeatMode = Player.REPEAT_MODE_ALL
        trackSelectionParameters =
          trackSelectionParameters.buildUpon().setMaxVideoSize(1920, 1080).build()
        videoChangeFrameRateStrategy = C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
        setMediaItem(MediaItem.fromUri(u))
        prepare()
        playWhenReady = true
      }
    }
  var shown by remember(u) { mutableStateOf(false) }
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
  // Real videos: jump between different moments. Short preview clips just loop.
  LaunchedEffect(player, item.id) {
    if (item.previewUrl != null) return@LaunchedEffect
    var i = 0
    while (true) {
      val d = player.duration
      if (d != C.TIME_UNSET && d > 20_000L) {
        player.seekTo((d * PEEK_SPOTS[i % PEEK_SPOTS.size]).toLong())
        i++
        delay(3200)
      } else {
        delay(300)
      }
    }
  }
  AndroidView(
    factory = { ctx ->
      // Texture-based view so the preview can be faded and masked like any other picture.
      (android.view.LayoutInflater.from(ctx).inflate(com.example.R.layout.plexo_player_texture, null) as PlayerView).apply {
        useController = false
        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        this.player = player
      }
    },
    update = { it.player = player },
    modifier = if (shown) modifier.fillMaxSize() else Modifier.size(1.dp)
  )
}

/**
 * A video thumbnail. For YouTube it layers the sharp 16:9 picture over the small one, so there
 * are no black bars and nothing blank when the sharp version does not exist.
 */
@Composable
fun ThumbImage(path: String?, contentDescription: String?, modifier: Modifier = Modifier) {
  if (path.isNullOrBlank()) return
  val scale = androidx.compose.ui.layout.ContentScale.Crop
  if ("i.ytimg.com/vi/" in path) {
    val base = path.substringBeforeLast("/")
    coil.compose.AsyncImage(model = "$base/mqdefault.jpg", contentDescription = contentDescription, contentScale = scale, modifier = modifier)
    coil.compose.AsyncImage(model = "$base/hq720.jpg", contentDescription = null, contentScale = scale, modifier = modifier)
  } else {
    val model: Any = if (path.startsWith("http")) path else java.io.File(path)
    coil.compose.AsyncImage(model = model, contentDescription = contentDescription, contentScale = scale, modifier = modifier)
  }
}

/** A link other people can open for this video. */
fun PlexoMediaItem.shareUrl(): String =
  if (pluginId?.contains("youtube") == true && id.length > 12) {
    val vid = id.takeLast(11)
    if (kind == com.example.player.MediaKind.SHORT) "https://youtube.com/shorts/$vid" else "https://youtu.be/$vid"
  } else uri

/** Opens Android's share sheet for a link. */
fun shareLink(context: android.content.Context, title: String, link: String) {
  runCatching {
    val send =
      android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_SUBJECT, title)
        putExtra(android.content.Intent.EXTRA_TEXT, if (title.isBlank()) link else "$title\n$link")
      }
    context.startActivity(android.content.Intent.createChooser(send, "Share").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
  }
}

/** The title and thumbnail to show for a video: DeArrow's honest ones when that's switched on. */
@Composable
fun rememberBranding(item: PlexoMediaItem): Pair<String, String?> {
  val on = com.example.core.ExtrasPrefs.deArrow.collectAsState().value
  if (!on) return item.title to item.thumbnailPath
  val map = com.example.core.DeArrow.branding.collectAsState().value
  LaunchedEffect(item.id) { com.example.core.DeArrow.request(item) }
  return com.example.core.DeArrow.titleFor(item, map) to com.example.core.DeArrow.thumbFor(item, map)
}
