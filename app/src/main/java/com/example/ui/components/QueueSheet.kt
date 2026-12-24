package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.player.PlayerControllerManager
import com.example.player.formatDurationMs
import kotlinx.coroutines.flow.MutableStateFlow

/** Opens the queue from the mini player. */
object QueueSheetState { val open = MutableStateFlow(false) }

/** Up next: drag the handle to reorder, ✕ to remove, tap to play. Radio mode keeps it topped up. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(manager: PlayerControllerManager, radioOn: Boolean, onStopRadio: () -> Unit) {
  val st by manager.uiState.collectAsState()
  val colors = MaterialTheme.colorScheme
  val rowPx = with(LocalDensity.current) { 72.dp.toPx() }
  ModalBottomSheet(onDismissRequest = { QueueSheetState.open.value = false }) {
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
      Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text("Up next", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
          Text(
            if (radioOn) "📻 Radio is on: songs like these keep coming" else "Hold ≡ and drag to change the order",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
          )
        }
        if (radioOn) Text("Stop radio", color = colors.primary, modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onStopRadio).padding(10.dp))
      }
      if (st.queue.isEmpty()) {
        Text("Nothing in the queue. Use Play next or Add to queue on any video.", color = colors.onSurfaceVariant, modifier = Modifier.padding(18.dp))
      }
      // Stable keys (the same video twice gets #2), so a row keeps its drag while it moves.
      val keys = remember(st.queue) {
        val seen = HashMap<String, Int>()
        st.queue.map { val n = (seen[it.id] ?: 0) + 1; seen[it.id] = n; it.id + "#" + n }
      }
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
        itemsIndexed(st.queue, key = { i, _ -> keys.getOrElse(i) { "q$i" } }) { index, item ->
          val rowKey = keys.getOrElse(index) { "q$index" }
          var drag by remember(rowKey) { mutableFloatStateOf(0f) }
          var dragging by remember(rowKey) { mutableStateOf(false) }
          val nowIndex by androidx.compose.runtime.rememberUpdatedState(index)
          val size by androidx.compose.runtime.rememberUpdatedState(st.queue.size)
          val current = index == st.currentIndex
          Row(
            Modifier.fillMaxWidth()
              .graphicsLayer { translationY = drag; shadowElevation = if (dragging) 12f else 0f }
              .background(if (current) colors.primary.copy(alpha = 0.12f) else if (dragging) colors.surfaceContainerHigh else colors.surface.copy(alpha = 0f))
              .clickable { if (!current) manager.playQueueIndex(index) }
              .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Text(
              "≡",
              style = MaterialTheme.typography.titleLarge,
              color = colors.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 6.dp).pointerInput(rowKey) {
                detectDragGesturesAfterLongPress(
                  onDragStart = { dragging = true },
                  onDragEnd = { dragging = false; drag = 0f },
                  onDragCancel = { dragging = false; drag = 0f }
                ) { change, amount ->
                  change.consume()
                  drag += amount.y
                  val steps = (drag / rowPx).toInt()
                  if (steps != 0) {
                    val to = (nowIndex + steps).coerceIn(0, size - 1)
                    if (to != nowIndex) manager.moveQueueItem(nowIndex, to)
                    drag -= steps * rowPx
                  }
                }
              }
            )
            Box(Modifier.width(96.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(colors.surfaceVariant)) {
              if (!item.thumbnailPath.isNullOrBlank()) AsyncImage(item.thumbnailPath, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f)) {
              Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (current) FontWeight.Bold else FontWeight.Normal))
              Text(
                (if (current) "▶ Playing · " else "") + item.creator + if (item.durationMs > 0) " · " + formatDurationMs(item.durationMs) else "",
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
              )
            }
            if (!current) Text("✕", color = colors.onSurfaceVariant, modifier = Modifier.clip(CircleShape).clickable { manager.removeQueueItem(index) }.padding(8.dp))
          }
        }
      }
    }
  }
}

