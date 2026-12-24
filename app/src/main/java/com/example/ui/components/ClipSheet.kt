package com.example.ui.components

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.player.PlexoMediaItem
import com.example.player.formatDurationMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Clip and share: the last few seconds up to where you are, as a video clip or a GIF, made on the
 * phone and shared with any app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClipSheet(item: PlexoMediaItem, positionMs: Long, source: suspend () -> Pair<String, Map<String, String>>?, onDismiss: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val endAt = remember { positionMs.coerceAtLeast(0L) }
  var seconds by remember { mutableIntStateOf(15) }
  var gif by remember { mutableStateOf(false) }
  var working by remember { mutableStateOf(false) }
  var pct by remember { mutableIntStateOf(0) }
  var error by remember { mutableStateOf<String?>(null) }
  val cancelled = remember { booleanArrayOf(false) }
  DisposableEffect(Unit) { onDispose { cancelled[0] = true } }
  val lengths = if (gif) listOf(3, 5, 8) else listOf(10, 15, 30, 60)
  androidx.compose.runtime.LaunchedEffect(gif) { if (seconds !in lengths) seconds = lengths[1] }
  val startMs = (endAt - seconds * 1000L).coerceAtLeast(0L)

  ModalBottomSheet(onDismissRequest = { cancelled[0] = true; onDismiss() }) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Text("Clip and share", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
      Text(
        "From ${formatDurationMs(startMs)} to ${formatDurationMs(startMs + seconds * 1000L)} of \"${item.title.take(50)}\"",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !gif, onClick = { gif = false }, label = { Text("Video clip") })
        FilterChip(selected = gif, onClick = { gif = true }, label = { Text("GIF") })
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        lengths.forEach { s -> FilterChip(selected = seconds == s, onClick = { seconds = s }, label = { Text("Last ${s}s") }) }
      }
      if (working) {
        LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth())
        Text(if (gif) "Making the GIF… $pct%" else "Cutting the clip… $pct%", style = MaterialTheme.typography.bodySmall)
      }
      error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
          enabled = !working,
          onClick = {
            working = true; error = null; pct = 0; cancelled[0] = false
            scope.launch {
              val result = runCatching {
                val src = source() ?: throw IllegalStateException("This video can't be clipped right now. Try again once it has started playing.")
                withContext(Dispatchers.IO) {
                  val dir = File(context.cacheDir, "exports/clips").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                  val safe = item.title.replace(Regex("[^\\p{L}\\p{N} ]"), "").trim().take(40).ifBlank { "clip" }
                  val mp4 = com.example.data.ClipMaker.cut(src.first, src.second, startMs, seconds * 1000L, File(dir, "$safe.mp4"),
                    { pct = if (gif) it / 3 else it }, { cancelled[0] })
                  if (!gif) mp4
                  else com.example.data.ClipMaker.gif(mp4, File(dir, "$safe.gif"), onProgress = { pct = 33 + it * 2 / 3 }, stopped = { cancelled[0] }).also { mp4.delete() }
                }
              }
              working = false
              result.onSuccess { f ->
                val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
                val send = Intent(Intent.ACTION_SEND).apply {
                  type = if (gif) "image/gif" else if (f.name.endsWith(".webm")) "video/webm" else "video/mp4"
                  putExtra(Intent.EXTRA_STREAM, uri)
                  putExtra(Intent.EXTRA_TEXT, item.title)
                  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { context.startActivity(Intent.createChooser(send, "Share clip").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                onDismiss()
              }.onFailure { e -> if (!cancelled[0]) error = e.message ?: "Couldn't make the clip" }
            }
          }
        ) { Text(if (gif) "Make GIF and share" else "Make clip and share") }
        TextButton(onClick = { cancelled[0] = true; onDismiss() }) { Text("Cancel") }
      }
      Text(
        "Made on your phone; nothing is uploaded. Clips start at the nearest key frame, so they may begin a moment early.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 12.dp)
      )
    }
  }
}
