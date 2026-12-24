package com.example.ui.components

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.player.MediaKind
import com.example.player.PlayerMode
import com.example.player.PlayerUiState
import com.example.ui.theme.LocalAppearanceSettings
import com.example.ui.theme.MiniPlayerProgressStyle
import com.example.ui.theme.MiniPlayerQuickAction
import com.example.ui.theme.MiniPlayerStyle
import com.example.ui.theme.coverShapeFor
import com.example.ui.theme.harmonicCoverPalette
import java.io.File
import kotlin.math.sin

@OptIn(UnstableApi::class)
@Composable
fun FlowMiniPlayer(
  player: Player? = null,
  playerState: PlayerUiState,
  onExpand: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onQuickAction: (MiniPlayerQuickAction) -> Unit,
  onSkipNext: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier
) {
  val item = playerState.currentItem
  val appearance = LocalAppearanceSettings.current
  val colors = MaterialTheme.colorScheme

  AnimatedVisibility(
    visible = item != null && playerState.playerMode == PlayerMode.MINI,
    enter = slideInVertically(spring(stiffness = Spring.StiffnessMedium)) { it } + fadeIn(),
    exit = slideOutVertically { it } + fadeOut(),
    modifier = modifier
  ) {
    if (item == null) return@AnimatedVisibility

    val progress =
      if (playerState.durationMs > 0L) {
        (playerState.positionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f)
      } else 0f

    val shape = RoundedCornerShape(22.dp)
    val nb by com.example.core.NavBar.glassValues.collectAsState()
    val barStyle by com.example.core.NavBar.style.collectAsState()
    val lite by com.example.core.CorePrefs.liteMode.collectAsState()
    // Colours from the video's own thumbnail.
    val thumbOn = com.example.core.NavBar.bool(nb, "thumbColors")
    val (thumbA, thumbB) = com.example.ui.theme.rememberAmbientColors(item.id, if (thumbOn) item.thumbnailPath else null)
    val glassMini = com.example.core.NavBar.bool(nb, "miniMatch") && barStyle == "capsule" && com.example.core.NavBar.str(nb, "look") == "glass"
    val accentMini = if (thumbOn && !item.thumbnailPath.isNullOrBlank()) thumbA else colors.primary
    // Breathing edge while playing.
    val breathOn = com.example.core.NavBar.bool(nb, "breath") && playerState.isPlaying && !lite
    val breath = if (breathOn) {
      val t = rememberInfiniteTransition(label = "breath")
      val v by t.animateFloat(0.2f, 0.85f, infiniteRepeatable(tween(1700), RepeatMode.Reverse), label = "breathA")
      v
    } else 0f
    val bgBrush =
      when (appearance.miniPlayerStyle) {
        MiniPlayerStyle.TINTED ->
          Brush.horizontalGradient(
            listOf(colors.surfaceContainerHigh, colors.primaryContainer.copy(alpha = 0.55f))
          )
        MiniPlayerStyle.VIVID ->
          Brush.horizontalGradient(
            listOf(colors.primary.copy(alpha = 0.88f), colors.secondary.copy(alpha = 0.85f))
          )
        MiniPlayerStyle.APP_THEME ->
          Brush.horizontalGradient(listOf(colors.surfaceContainer, colors.surfaceContainerHigh))
        MiniPlayerStyle.COVER_COLORS -> {
          val (cA, cB) = if (thumbOn) thumbA to thumbB else harmonicCoverPalette(item.id)
          Brush.horizontalGradient(
            listOf(cA.copy(alpha = 0.44f), cB.copy(alpha = 0.36f))
          )
        }
        MiniPlayerStyle.BLACK ->
          Brush.horizontalGradient(listOf(Color(0xFF05070A), Color(0xFF0C1018)))
        MiniPlayerStyle.OUTLINED ->
          Brush.horizontalGradient(
            listOf(colors.surface.copy(alpha = 0.88f), colors.surface.copy(alpha = 0.88f))
          )
      }

    val contentTint =
      when (appearance.miniPlayerStyle) {
        MiniPlayerStyle.VIVID -> colors.onPrimary
        MiniPlayerStyle.BLACK -> Color.White
        else -> colors.onSurface
      }
    val subTint =
      when (appearance.miniPlayerStyle) {
        MiniPlayerStyle.VIVID -> colors.onPrimary.copy(alpha = 0.82f)
        MiniPlayerStyle.BLACK -> Color(0xFF94A3B8)
        else -> colors.onSurfaceVariant
      }

    val borderStroke =
      if (appearance.miniPlayerStyle == MiniPlayerStyle.OUTLINED) {
        BorderStroke(1.5.dp, colors.primary.copy(alpha = 0.7f))
      } else {
        BorderStroke(1.dp, colors.outline.copy(alpha = 0.25f))
      }

    val waveShift =
      if (appearance.miniPlayerProgressStyle == MiniPlayerProgressStyle.WAVY && playerState.isPlaying) {
        val transition = rememberInfiniteTransition(label = "miniWave")
        val shift by
          transition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
            label = "wavePhase"
          )
        shift
      } else 0f

    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 4.dp)
          // A floating card, with a soft glow in the video's colour while playing.
          .shadow((8f + 14f * breath).dp, shape, ambientColor = accentMini.copy(alpha = 0.25f + 0.6f * breath), spotColor = accentMini.copy(alpha = 0.25f + 0.6f * breath))
          .clip(shape)
          .then(if (glassMini) Modifier else Modifier.background(bgBrush, shape))
          .then(if (breathOn) Modifier.border(1.6.dp, accentMini.copy(alpha = breath), shape) else Modifier)
          
          .pointerInput(Unit) {
            // Decide once, when the finger lifts: a clear swipe up opens the player,
            // a clear swipe down closes it. Small movements stay taps.
            var total = 0f
            detectVerticalDragGestures(
              onDragStart = { total = 0f },
              onDragEnd = {
                if (total < -48.dp.toPx()) onExpand()
                else if (total > 72.dp.toPx()) onDismiss()
                total = 0f
              },
              onDragCancel = { total = 0f },
              onVerticalDrag = { change, dragAmount ->
                change.consume()
                total += dragAmount
              }
            )
          }
          .clickable(onClick = onExpand)
          .testTag("mini_player_bar")
    ) {
      // Glass, like the bottom bar: the screen behind shows through, blurred.
      if (glassMini) {
        com.example.ui.components.GlassBackdropLayer(com.example.ui.components.GlassBackdrop.main, shape, if (lite) 0f else com.example.core.NavBar.f(nb, "blur"), Modifier.matchParentSize())
        Box(
          Modifier.matchParentSize()
            .background(colors.surface.copy(alpha = com.example.core.NavBar.f(nb, "alpha").coerceIn(0.35f, 1f)))
            .background(Brush.horizontalGradient(listOf(thumbA.copy(alpha = 0.22f), thumbB.copy(alpha = 0.12f))))
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent)))
        )
      }
      // Optional Fill-behind progress style
      if (appearance.miniPlayerProgressStyle == MiniPlayerProgressStyle.FILL) {
        Box(
          modifier =
            Modifier
              .matchParentSize()
              .fillMaxWidth(progress)
              .background(colors.primary.copy(alpha = 0.16f))
        )
      }

      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          val isAudioOnly = item.kind == MediaKind.AUDIO
          val thumbModifier =
            if (isAudioOnly) {
              Modifier
                .size(46.dp)
                .clip(coverShapeFor(appearance.coverShapeStyle))
                .background(colors.primaryContainer)
            } else {
              Modifier
                .width(82.dp)
                .height(46.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black)
            }
          val showLiveVideoThumbnail =
            !isAudioOnly && player != null && playerState.playerMode == PlayerMode.MINI

          Box(
            modifier = thumbModifier.testTag("mini_player_thumbnail"),
            contentAlignment = Alignment.Center
          ) {
            if (!item.thumbnailPath.isNullOrBlank()) {
              val model: Any =
                if (item.thumbnailPath.startsWith("http")) item.thumbnailPath
                else File(item.thumbnailPath)
              AsyncImage(
                model = model,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
              )
            } else {
              Icon(
                imageVector = Icons.Filled.Videocam,
                contentDescription = null,
                tint = if (isAudioOnly) colors.onPrimaryContainer else Color.White
              )
            }

            if (showLiveVideoThumbnail) {
              AndroidView(
                factory = { ctx ->
                  PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    isClickable = false
                    isFocusable = false
                    setKeepContentOnPlayerReset(true)
                    layoutParams =
                      FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                      )
                  }
                },
                update = { view ->
                  if (view.player !== player) {
                    view.player = player
                  }
                  view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                },
                onRelease = { view -> view.player = null },
                modifier = Modifier.fillMaxSize().testTag("mini_player_live_video")
              )
            }
          }

          Spacer(modifier = Modifier.width(10.dp))

          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = item.title,
              style = MaterialTheme.typography.titleSmall,
              color = contentTint,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            Text(
              text = item.creator,
              style = MaterialTheme.typography.bodySmall,
              color = subTint,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }

          Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            appearance.quickActions.take(2).forEach { action ->
              val icon =
                when (action) {
                  MiniPlayerQuickAction.LIKE ->
                    if (playerState.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder
                  MiniPlayerQuickAction.QUEUE -> Icons.Filled.QueueMusic
                  MiniPlayerQuickAction.SHUFFLE -> Icons.Filled.Shuffle
                  MiniPlayerQuickAction.SKIP_10S -> Icons.Filled.Forward10
                  MiniPlayerQuickAction.PIP -> Icons.Filled.PictureInPictureAlt
                }
              IconButton(
                onClick = { onQuickAction(action) },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("mini_action_${action.name}")
              ) {
                Icon(imageVector = icon, contentDescription = action.label, tint = contentTint)
              }
            }

            // Big round play button, in the video's colour.
            Box(
              modifier = Modifier.padding(horizontal = 4.dp).size(42.dp)
                .shadow(6.dp, CircleShape, ambientColor = accentMini, spotColor = accentMini)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(accentMini, Color.White, 0.15f), accentMini)))
                .clickable(onClick = onTogglePlayPause)
                .testTag("mini_play_pause_button"),
              contentAlignment = Alignment.Center
            ) {
              Icon(
                imageVector = if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                tint = if (accentMini.luminance() > 0.6f) Color.Black else Color.White
              )
            }

            if (playerState.queue.size > 1) {
              IconButton(
                onClick = onSkipNext,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("mini_next_button")
              ) {
                Icon(imageVector = Icons.Filled.SkipNext, contentDescription = "Next", tint = contentTint)
              }
            } else {
              IconButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("mini_close_button")
              ) {
                Icon(imageVector = Icons.Filled.Close, contentDescription = "Close player", tint = subTint)
              }
            }
          }
        }

        // Bottom / Edge progress line
        if (appearance.miniPlayerProgressStyle != MiniPlayerProgressStyle.FILL) {
          val trackColor = contentTint.copy(alpha = 0.2f)
          val activeColor =
            if (appearance.miniPlayerStyle == MiniPlayerStyle.VIVID) Color.White else colors.primary
          Canvas(modifier = Modifier.fillMaxWidth().height(4.dp).padding(horizontal = 12.dp)) {
            val w = size.width
            val h = size.height
            val activeW = w * progress
            drawLine(
              color = trackColor,
              start = Offset(0f, h / 2f),
              end = Offset(w, h / 2f),
              strokeWidth = 2.dp.toPx(),
              cap = StrokeCap.Round
            )
            if (appearance.miniPlayerProgressStyle == MiniPlayerProgressStyle.WAVY && activeW > 4f) {
              val path = Path()
              val step = 6f
              var x = 0f
              path.moveTo(0f, h / 2f)
              while (x <= activeW) {
                val y = (h / 2f) + sin((x * 0.09f) + waveShift) * (h * 0.38f)
                path.lineTo(x, y)
                x += step
              }
              drawPath(
                path = path,
                color = activeColor,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
              )
            } else {
              drawLine(
                color = activeColor,
                start = Offset(0f, h / 2f),
                end = Offset(activeW, h / 2f),
                strokeWidth =
                  if (appearance.miniPlayerProgressStyle == MiniPlayerProgressStyle.FRAME_LINE) 3.dp.toPx()
                  else 2.2.dp.toPx(),
                cap = StrokeCap.Round
              )
            }
          }
          Spacer(modifier = Modifier.height(3.dp))
        }
      }
    }
  }
}
