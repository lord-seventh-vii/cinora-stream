package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.player.MediaKind
import com.example.player.PlexoMediaItem
import com.example.player.formatDurationMs
import com.example.ui.theme.FlowCyan
import com.example.ui.theme.FlowIndigo
import com.example.ui.theme.LocalAppearanceSettings
import com.example.ui.theme.PlexoSurfaceCard
import com.example.ui.theme.coverShapeFor
import com.example.ui.theme.harmonicCoverPalette
import java.io.File

@Composable
fun FlowVideoFeedCard(
  item: PlexoMediaItem,
  onPlay: () -> Unit,
  onAddToQueue: () -> Unit,
  onRemove: (() -> Unit)? = null,
  fullBleed: Boolean = false,
  modifier: Modifier = Modifier
) {
  val colors = MaterialTheme.colorScheme
  val (glowA, glowB) = harmonicCoverPalette(item.id)
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val pressScale by
    animateFloatAsState(
      targetValue = if (isPressed) 0.98f else 1f,
      animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
      label = "videoCardPressScale"
    )

  var previewing by remember { mutableStateOf(false) }
  val openChannel = LocalOpenChannel.current
  PrefetchWhenShown(item)
  val (shownTitle, shownThumb) = rememberBranding(item)

  val cardContent: @Composable () -> Unit = {
    Column(modifier = Modifier.fillMaxWidth()) {
      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .pointerInput(item.id, item.previewUrl) {
              detectTapGestures(
                onTap = { onPlay() },
                onPress = {
                  tryAwaitRelease()
                  previewing = false
                },
                onLongPress = { previewing = true }
              )
            }
            .let {
              if (fullBleed) it
              else it.clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            }
            .background(
              Brush.linearGradient(
                listOf(glowA.copy(alpha = 0.42f), glowB.copy(alpha = 0.55f))
              )
            ),
        contentAlignment = Alignment.Center
      ) {
        if (!item.thumbnailPath.isNullOrBlank()) {
          ThumbImage(shownThumb, shownTitle, Modifier.fillMaxSize())
        } else {
          Icon(
            imageVector = Icons.Filled.Videocam,
            contentDescription = null,
            tint = colors.onPrimaryContainer,
            modifier = Modifier.size(44.dp)
          )
        }

        val autoplayId by HomeAutoplay.activeId.collectAsState()
        if (autoplayId == item.id) AutoplayVideo(item) else if (previewing) PreviewVideo(item = item)

        // Subtle bottom-edge gradient for badge legibility
        Box(
          modifier =
            Modifier
              .fillMaxWidth()
              .height(44.dp)
              .align(Alignment.BottomCenter)
              .background(
                Brush.verticalGradient(
                  listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))
                )
              )
        )

        // Duration & Source badge in bottom-right corner
        Row(
          modifier =
            Modifier
              .align(Alignment.BottomEnd)
              .padding(10.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(Color.Black.copy(alpha = 0.78f))
              .padding(horizontal = 8.dp, vertical = 3.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          if (!fullBleed) {
            PluginIcon(pluginId = item.pluginId, fallbackName = item.sourceLabel, size = 16.dp)
          }
          if (item.durationMs > 0L) {
            Text(
              text = formatDurationMs(item.durationMs),
              style = MaterialTheme.typography.labelSmall,
              color = Color.White
            )
          }
        }
      }

      var savePicker by remember { mutableStateOf(false) }
      val editorOn = true // long-press to save is always on
      if (savePicker) SaveToPlaylistPicker(item) { savePicker = false }
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            // Long-press the title area: save to a playlist.
            .then(
              if (editorOn) Modifier.pointerInput(item.id) { detectTapGestures(onLongPress = { savePicker = true }) }
              else Modifier
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        // Creator avatar badge
        Box(
          modifier =
            Modifier
              .padding(top = 2.dp)
              .size(38.dp)
              .clip(RoundedCornerShape(50))
              .clickable { openChannel(item) }
              .background(
                Brush.linearGradient(
                  listOf(glowA.copy(alpha = 0.85f), glowB.copy(alpha = 0.85f))
                )
              ),
          contentAlignment = Alignment.Center
        ) {
          val initials =
            remember(item.creator) {
              item.creator
                .trim()
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }
                .take(2)
                .filter { it.isNotEmpty() }.joinToString("") { it.first().uppercase() }
                .ifBlank { "ST" }
            }
          Text(
            text = initials,
            style = MaterialTheme.typography.labelMedium,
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

        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = shownTitle,
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
          )
          Spacer(modifier = Modifier.height(3.dp))
          // Tapping the channel line opens the channel, not the video.
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { openChannel(item) }.padding(vertical = 3.dp)
          ) {
            PluginIcon(pluginId = item.pluginId, fallbackName = item.sourceLabel, size = 16.dp)
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              // Channel · views · upload time, like YouTube ("Auto" quality said nothing useful).
              text =
                listOfNotNull(
                  item.creator.takeIf { it.isNotBlank() },
                  item.viewCount.takeIf { it >= 0 }?.let { com.example.player.compactViews(it) },
                  item.uploadedText?.takeIf { it.isNotBlank() }
                ).joinToString("  •  ").ifBlank { item.sourceLabel },
              style = MaterialTheme.typography.bodySmall,
              color = colors.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }

        Box {
          // ⋮ opens the full options sheet (Save, Watch later, Share, queue, channel, feed, download…).
          var sheet by remember { mutableStateOf(false) }
          IconButton(
            onClick = { sheet = true },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("queue_add_${item.id}")
          ) {
            Icon(imageVector = Icons.Filled.MoreVert, contentDescription = "More options", tint = colors.onSurfaceVariant)
          }
          if (sheet) VideoOptionsSheet(item = item, onDismiss = { sheet = false })
        }

        if (onRemove != null) {
          IconButton(
            onClick = onRemove,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("remove_item_${item.id}")
          ) {
            Icon(
              imageVector = Icons.Filled.DeleteOutline,
              contentDescription = "Remove from list",
              tint = colors.onSurfaceVariant
            )
          }
        }
      }
    }
  }

  if (fullBleed) {
    Column(
      modifier =
        modifier
          .fillMaxWidth()
          .graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
          }
          .clickable(
            interactionSource = interactionSource,
            indication = androidx.compose.material3.ripple(),
            onClick = onPlay
          )
          .testTag("video_card_${item.id}")
    ) {
      cardContent()
    }
  } else {
    PlexoSurfaceCard(
      modifier =
        modifier
          .fillMaxWidth()
          .graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
          }
          .testTag("video_card_${item.id}"),
      cornerRadius = 20.dp,
      onClick = onPlay,
      interactionSource = interactionSource
    ) {
      cardContent()
    }
  }
}

@Composable
fun FlowMusicTrackRow(
  item: PlexoMediaItem,
  isCurrent: Boolean,
  onPlay: () -> Unit,
  onAddToQueue: () -> Unit,
  modifier: Modifier = Modifier
) {
  val appearance = LocalAppearanceSettings.current
  val colors = MaterialTheme.colorScheme

  PlexoSurfaceCard(
    modifier = modifier.fillMaxWidth().graphicsLayer().testTag("music_row_${item.id}"),
    cornerRadius = 20.dp,
    highlighted = isCurrent,
    onClick = onPlay
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier =
          Modifier
            .size(56.dp)
            .clip(coverShapeFor(appearance.coverShapeStyle))
            .background(Brush.linearGradient(listOf(FlowCyan.copy(alpha = 0.35f), FlowIndigo.copy(alpha = 0.45f)))),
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
            tint = colors.onPrimaryContainer
          )
        }
      }

      Spacer(modifier = Modifier.width(12.dp))

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = item.title,
          style = MaterialTheme.typography.titleSmall,
          color = if (isCurrent) colors.primary else colors.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = "${item.creator} • ${formatDurationMs(item.durationMs)}",
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }

      IconButton(
        onClick = onAddToQueue,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("music_queue_${item.id}")
      ) {
        Icon(
          imageVector = Icons.Filled.QueueMusic,
          contentDescription = "Add to Up-Next queue",
          tint = colors.onSurfaceVariant
        )
      }
    }
  }
}

