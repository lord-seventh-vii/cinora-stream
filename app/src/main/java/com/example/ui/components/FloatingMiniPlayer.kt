package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.player.PlayerUiState
import kotlin.math.roundToInt

/** Picture-in-picture style mini player: a small floating video you can drag around inside the app. */
@Composable
fun FloatingMiniPlayer(
  player: Player?,
  playerState: PlayerUiState,
  onExpand: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onDismiss: () -> Unit,
  onSkipPrevious: () -> Unit = {},
  onSkipNext: () -> Unit = {},
  modifier: Modifier = Modifier
) {
  val item = playerState.currentItem ?: return
  var dx by remember { mutableFloatStateOf(0f) }
  var dy by remember { mutableFloatStateOf(0f) }
  val shape = RoundedCornerShape(16.dp)
  Box(
    modifier =
      modifier
        .offset { IntOffset(dx.roundToInt(), dy.roundToInt()) }
        .pointerInput(Unit) {
          detectDragGestures { change, drag ->
            change.consume()
            dx = (dx + drag.x).coerceIn(-size.width * 0.9f, 0f)
            dy = (dy + drag.y).coerceIn(-size.height * 4.2f, 0f)
          }
        }
        .size(width = 216.dp, height = 122.dp)
        .shadow(14.dp, shape)
        .clip(shape)
        .background(Color.Black)
        .clickable(onClick = onExpand)
  ) {
    ThumbImage(item.thumbnailPath, item.title, Modifier.fillMaxSize())
    AndroidView(
      factory = { ctx ->
        (android.view.LayoutInflater.from(ctx).inflate(com.example.R.layout.plexo_player_texture, null) as PlayerView).apply {
          useController = false
          resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        }
      },
      update = { if (it.player !== player) it.player = player },
      onRelease = { it.player = null },
      modifier = Modifier.fillMaxSize()
    )
    Box(
      modifier =
        Modifier.align(Alignment.TopEnd).padding(6.dp).size(28.dp).clip(CircleShape)
          .background(Color.Black.copy(alpha = 0.55f)).clickable(onClick = onDismiss),
      contentAlignment = Alignment.Center
    ) { Icon(Icons.Filled.Close, "Close", tint = Color.White, modifier = Modifier.size(18.dp)) }
    // Previous · Play/Pause · Next along the bottom, over a soft shade so they read on any picture.
    Box(
      Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(52.dp)
        .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
    )
    androidx.compose.foundation.layout.Row(
      Modifier.align(Alignment.BottomCenter).padding(bottom = 7.dp),
      horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      MiniCtl(Icons.Filled.SkipPrevious, "Previous", 30, onSkipPrevious)
      MiniCtl(if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play or pause", 36, onTogglePlayPause)
      MiniCtl(Icons.Filled.SkipNext, "Next", 30, onSkipNext)
    }
    if (playerState.durationMs > 0L) {
      Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.25f))) {
        Box(
          Modifier
            .fillMaxWidth((playerState.positionMs.toFloat() / playerState.durationMs).coerceIn(0f, 1f))
            .height(3.dp)
            .background(Color.Red)
        )
      }
    }
  }
}

@Composable
private fun MiniCtl(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, sizeDp: Int, onClick: () -> Unit) {
  Box(
    modifier = Modifier.size(sizeDp.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).clickable(onClick = onClick),
    contentAlignment = Alignment.Center
  ) { Icon(icon, label, tint = Color.White, modifier = Modifier.size((sizeDp * 0.62f).dp)) }
}
