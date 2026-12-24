package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.core.DlnaCast
import com.example.core.EqualizerPrefs
import com.example.core.ExtrasPrefs
import com.example.core.Lyrics
import com.example.player.PlexoMediaItem
import com.example.player.formatDurationMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Lyrics for the playing song. Synced lyrics follow the music; tap a line to jump to it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsSheet(item: PlexoMediaItem, positionMs: Long, onSeek: (Long) -> Unit, onDismiss: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val result by produceState<Lyrics.Result?>(null, item.id) { value = withContext(Dispatchers.IO) { Lyrics.fetch(item) } }
  var loaded by remember(item.id) { mutableStateOf(false) }
  LaunchedEffect(result) { if (result != null) loaded = true }
  LaunchedEffect(item.id) { kotlinx.coroutines.delay(8000); loaded = true }
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
      val r = result
      Text(r?.title?.ifBlank { null } ?: Lyrics.guess(item).second, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
      Text(r?.artist?.ifBlank { null } ?: Lyrics.guess(item).first, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
      Spacer(Modifier.height(14.dp))
      when {
        r == null && !loaded -> Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        r == null || (r.synced.isEmpty() && r.plain.isBlank()) ->
          Text("No lyrics found for this song.", color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 40.dp))
        r.synced.isNotEmpty() -> {
          val current = r.synced.indexOfLast { it.timeMs <= positionMs + 300 }.coerceAtLeast(0)
          val list = rememberLazyListState()
          LaunchedEffect(current) { list.animateScrollToItem((current - 3).coerceAtLeast(0)) }
          LazyColumn(state = list, modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp), contentPadding = PaddingValues(bottom = 120.dp)) {
            itemsIndexed(r.synced) { i, line ->
              Text(
                line.text.ifBlank { "♪" },
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = if (i == current) FontWeight.Bold else FontWeight.Medium),
                color = if (i == current) colors.onSurface else colors.onSurfaceVariant.copy(alpha = if (i < current) 0.45f else 0.75f),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onSeek(line.timeMs) }.padding(vertical = 6.dp)
              )
            }
          }
        }
        else ->
          LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
            item { SelectionContainer { Text(r.plain, style = MaterialTheme.typography.bodyLarge) } }
          }
      }
      Text(
        "Lyrics from LRCLIB",
        style = MaterialTheme.typography.labelSmall,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 10.dp)
      )
    }
  }
}

/** Equaliser for videos: presets and five bands you can move yourself (saved as Custom). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerSheet(onDismiss: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val on by ExtrasPrefs.equalizer.collectAsState()
  val preset by EqualizerPrefs.preset.collectAsState()
  val gains by EqualizerPrefs.gains.collectAsState()
  val labels = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Equalizer", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = { ExtrasPrefs.setEqualizer(it); EqualizerPrefs.apply() })
      }
      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(EqualizerPrefs.presets.map { it.first } + EqualizerPrefs.CUSTOM) { name ->
          val sel = name == preset
          Text(
            name,
            style = MaterialTheme.typography.labelLarge,
            color = if (sel) colors.onPrimary else colors.onSurface,
            modifier =
              Modifier.clip(RoundedCornerShape(50))
                .background(if (sel) colors.primary else colors.onSurface.copy(alpha = 0.10f))
                .clickable(enabled = on) { EqualizerPrefs.choosePreset(name) }
                .padding(horizontal = 14.dp, vertical = 8.dp)
          )
        }
      }
      labels.forEachIndexed { i, label ->
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(62.dp))
          Slider(
            value = gains.getOrElse(i) { 0f },
            onValueChange = { EqualizerPrefs.setBand(i, it) },
            valueRange = -12f..12f,
            enabled = on,
            modifier = Modifier.weight(1f)
          )
          Text(
            "%+.0f dB".format(gains.getOrElse(i) { 0f }),
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.width(54.dp)
          )
        }
      }
      Text(
        "Uses your phone's own sound effects. Some phones apply them only to headphones or not at all.",
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 14.dp)
      )
    }
  }
}

/** Pick a TV or player on the Wi-Fi, then control what's playing on it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastSheet(item: PlexoMediaItem, positionMs: Long, onStartCasting: () -> Unit, onStopCasting: (Long) -> Unit, onDismiss: () -> Unit) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val st by DlnaCast.state.collectAsState()
  LaunchedEffect(Unit) { if (st.connected == null && st.devices.isEmpty()) DlnaCast.scan(context) }
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      val connected = st.connected
      if (connected != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Filled.Cast, null, tint = colors.primary)
          Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text("Playing on ${connected.name}", style = MaterialTheme.typography.titleMedium)
            Text(st.title, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
          }
        }
        val dur = st.durationMs.coerceAtLeast(1L)
        var dragging by remember { mutableStateOf<Float?>(null) }
        Slider(
          value = dragging ?: (st.positionMs.toFloat() / dur).coerceIn(0f, 1f),
          onValueChange = { dragging = it },
          onValueChangeFinished = { dragging?.let { DlnaCast.seek((it * dur).toLong()) }; dragging = null }
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("${formatDurationMs(st.positionMs)} / ${formatDurationMs(st.durationMs)}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
          IconButton(onClick = { DlnaCast.playPause() }) { Icon(if (st.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play or pause") }
          IconButton(onClick = { onStopCasting(DlnaCast.stop()) }) { Icon(Icons.Filled.Stop, "Stop casting") }
        }
      } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("Cast to a TV", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
          if (st.scanning) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
          else OutlinedButton(onClick = { DlnaCast.scan(context) }) { Text("Search again") }
        }
        Text(
          "Smart TVs, Kodi and other DLNA players on the same Wi-Fi. Most videos play on the TV at 360p, the best single file YouTube offers.",
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant
        )
        st.devices.forEach { d ->
          Row(
            modifier =
              Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.onSurface.copy(alpha = 0.06f))
                .clickable {
                  DlnaCast.cast(d, item, positionMs)
                  onStartCasting()
                }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(Icons.Filled.Tv, null)
            Column(Modifier.padding(start = 12.dp)) {
              Text(d.name, style = MaterialTheme.typography.titleSmall)
              if (d.model.isNotBlank()) Text(d.model, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
          }
        }
      }
      st.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.error) }
      Spacer(Modifier.height(12.dp))
    }
  }
}
