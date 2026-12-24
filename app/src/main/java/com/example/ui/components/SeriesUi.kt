package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Binge Buddy's card after an episode: keep the whole series in the Library? */
@Composable
fun SeriesOfferDialog(
  show: String,
  lecture: Boolean,
  canDownload: Boolean,
  onKeep: (download: Boolean, next5: Boolean) -> Unit,
  onNotNow: () -> Unit,
  onNever: () -> Unit
) {
  var pickDownload by remember { mutableStateOf(false) }
  val what = if (lecture) "course" else "series"
  AlertDialog(
    onDismissRequest = onNotNow,
    title = { Text(if (lecture) "🎓 Keep the whole course?" else "📚 Keep the whole series?") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          if (pickDownload) "Download every episode of \"$show\" in the background, in order, starting with the next one you haven't watched."
          else "Save every episode of \"$show\" in your Library, sorted from the first to the last, so you never lose your place.",
          style = MaterialTheme.typography.bodyMedium
        )
        if (pickDownload) {
          Button(onClick = { onKeep(true, false) }, modifier = Modifier.fillMaxWidth()) { Text("Download all") }
          FilledTonalButton(onClick = { onKeep(true, true) }, modifier = Modifier.fillMaxWidth()) { Text("Just the next 5") }
          Text("Uses your Downloads settings for quality and Wi-Fi only.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
          Button(onClick = { onKeep(false, false) }, modifier = Modifier.fillMaxWidth()) { Text("Keep") }
          if (canDownload) FilledTonalButton(onClick = { pickDownload = true }, modifier = Modifier.fillMaxWidth()) { Text("Keep + download all") }
          Column(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            TextButton(onClick = onNotNow, modifier = Modifier.fillMaxWidth()) { Text("Not now") }
            TextButton(onClick = onNever, modifier = Modifier.fillMaxWidth()) { Text("Never for this channel") }
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = { if (pickDownload) TextButton(onClick = { pickDownload = false }) { Text("Back") } }
  )
}
