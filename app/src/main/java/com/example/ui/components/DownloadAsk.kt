package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.player.PlexoMediaItem
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Every download asks for the quality first, with the best quality picked already.
 * Used by cards, the ⋮ menu, Shorts and Binge Buddy.
 */
object DownloadAsk {
  data class Request(val title: String, val items: List<PlexoMediaItem>, val onPick: (String) -> Unit)
  val pending = MutableStateFlow<Request?>(null)

  fun ask(title: String, items: List<PlexoMediaItem>, onPick: (String) -> Unit) {
    pending.value = Request(title, items, onPick)
  }

  val choices = listOf(
    "Best" to "Highest available",
    "1080p" to "Full HD",
    "720p" to "HD",
    "480p" to "Good balance, less storage",
    "360p" to "Smallest",
    "Audio only" to "Sound only"
  )
}

/** Quality picker for downloads (shown by the app when something asks). */
@Composable
fun DownloadAskHost() {
  val req by DownloadAsk.pending.collectAsState()
  val r = req ?: return
  QualityPickerDialog(
    title = r.title,
    items = r.items,
    initial = "Best",
    onPick = { q -> DownloadAsk.pending.value = null; r.onPick(q) },
    onDismiss = { DownloadAsk.pending.value = null }
  )
}

@Composable
fun QualityPickerDialog(
  title: String,
  items: List<PlexoMediaItem>,
  initial: String = "Best",
  confirmLabel: String = "Download",
  onPick: (String) -> Unit,
  onDismiss: () -> Unit
) {
  var pick by remember { mutableStateOf(initial) }
  val colors = MaterialTheme.colorScheme
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        DownloadAsk.choices.forEach { (q, sub) ->
          val on = pick == q
          Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
              .background(if (on) colors.primary.copy(alpha = 0.12f) else colors.surface.copy(alpha = 0f))
              .clickable { pick = q }.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(Modifier.weight(1f)) {
              Text(q, style = MaterialTheme.typography.titleSmall)
              val size = if (items.isNotEmpty() && items.any { it.durationMs > 0 })
                " · about " + com.example.core.StorageGuard.sizeLabel(com.example.core.StorageGuard.estimateBytes(items, q)) else ""
              Text(sub + size, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (on) Icon(Icons.Rounded.CheckCircle, null, tint = colors.primary, modifier = Modifier.size(20.dp))
          }
        }
        if (items.size > 1) {
          Text("${items.size} videos", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
      }
    },
    confirmButton = { com.example.ui.kit.GlossButton(confirmLabel, { onPick(pick) }, arrows = true, height = 44.dp) },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
  )
}
