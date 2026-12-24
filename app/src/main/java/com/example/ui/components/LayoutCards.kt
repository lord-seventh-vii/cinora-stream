package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.player.PlexoMediaItem
import com.example.player.formatDurationMs

private fun subLine(item: PlexoMediaItem): String =
  listOfNotNull(item.creator.takeIf { it.isNotBlank() }, item.uploadedText?.takeIf { it.isNotBlank() }).joinToString(" · ")

@Composable
private fun Thumb(item: PlexoMediaItem, modifier: Modifier) {
  Box(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
    if (!item.thumbnailPath.isNullOrBlank()) {
      AsyncImage(model = item.thumbnailPath, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
    if (HomeAutoplay.activeId.collectAsState().value == item.id) AutoplayVideo(item)
    if (item.durationMs > 0) {
      Text(
        formatDurationMs(item.durationMs),
        color = Color.White,
        style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(RoundedCornerShape(5.dp))
          .background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 5.dp, vertical = 1.dp)
      )
    }
  }
}

@Composable
private fun MoreButton(item: PlexoMediaItem) {
  if (LocalVideoActions.current == null) return
  var menu by remember(item.id) { mutableStateOf(false) }
  Text(
    "⋮",
    style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.clip(CircleShape).clickable { menu = true }.padding(horizontal = 8.dp, vertical = 2.dp)
  )
  if (menu) VideoOptionsSheet(item, onDismiss = { menu = false })
}

/** Home layout "Compact list": small thumbnail on the left, title and channel on the right. */
@Composable
fun CompactVideoRow(item: PlexoMediaItem, onPlay: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(horizontal = 14.dp, vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Thumb(item, Modifier.width(156.dp).aspectRatio(16f / 9f))
    Column(Modifier.weight(1f)) {
      Text(item.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 3, overflow = TextOverflow.Ellipsis)
      Text(subLine(item), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
    }
    MoreButton(item)
  }
}

/** Home layout "Grid": two videos per row. */
@Composable
fun GridVideoCard(item: PlexoMediaItem, onPlay: () -> Unit) {
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onPlay).padding(bottom = 6.dp)) {
    Thumb(item, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
    Row(Modifier.padding(top = 6.dp)) {
      Column(Modifier.weight(1f)) {
        Text(item.title, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(subLine(item), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      MoreButton(item)
    }
  }
}
