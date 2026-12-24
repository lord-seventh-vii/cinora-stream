package com.example.ui.binge

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.BingeBuddy
import com.example.player.PlexoMediaItem
import com.example.ui.PlexoViewModel

private val modes = listOf(
  "next" to "Next episodes",
  "around" to "Previous and next episodes",
  "start" to "Everything from episode 1",
  "new" to "New episodes as they come out"
)

/** All Binge Buddy dialogs (add, not a series, unsure matches, big download, skip intro). */
@Composable
fun BingeDialogs(vm: PlexoViewModel) {
  val ask by vm.bingeAsk.collectAsState()
  val intro by vm.introOffer.collectAsState()
  ask?.let { a ->
    when (a.stage) {
      "choose" -> ChooseDialog(a, vm)
      "notSeries" -> NotSeriesDialog(a, vm)
      "unsure" -> UnsureDialog(a, vm)
      "confirm" -> ConfirmDialog(a, vm)
    }
  }
  intro?.let { o ->
    AlertDialog(
      onDismissRequest = { vm.introAnswer(false) },
      title = { Text("Skip the intro?") },
      text = {
        Text(
          "You skipped the intro of \"${o.name}\" twice. Binge Buddy can skip it by itself from now on, at " +
            com.example.player.formatDurationMs(o.from) + " to " + com.example.player.formatDurationMs(o.to) + ".",
          style = MaterialTheme.typography.bodyMedium
        )
      },
      confirmButton = { Button(onClick = { vm.introAnswer(true) }) { Text("Skip it") } },
      dismissButton = { TextButton(onClick = { vm.introAnswer(false) }) { Text("No thanks") } }
    )
  }
}

@Composable
private fun ChooseDialog(a: PlexoViewModel.BingeAsk, vm: PlexoViewModel) {
  val colors = MaterialTheme.colorScheme
  val canDownload = com.example.core.Features.DOWNLOADS
  var download by remember { mutableStateOf(false) }
  var mode by remember { mutableStateOf("next") }
  var n by remember { mutableStateOf(BingeBuddy.nextCount.value) }
  var quality by remember { mutableStateOf(BingeBuddy.quality.value) }
  var wifi by remember { mutableStateOf(BingeBuddy.wifiOnly.value) }
  AlertDialog(
    onDismissRequest = { vm.bingeDismiss() },
    title = { Text(if (a.offer) "Keep the whole series?" else "Add to Binge Buddy") },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("\"${a.show}\"", style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Option(!download, "Save", "Finds every episode in the background and keeps them in order in your Library") { download = false }
        if (canDownload) Option(download, "Save and download", "Also downloads episodes, in order, with the quality you pick") { download = true }
        if (download) {
          modes.forEach { (key, label) ->
            Row(
              Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { mode = key }.padding(vertical = 2.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              RadioButton(selected = mode == key, onClick = { mode = key })
              Text(label, style = MaterialTheme.typography.bodyMedium)
            }
          }
          if (mode == "next" || mode == "around") {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text("Episodes: ", style = MaterialTheme.typography.bodyMedium)
              Stepper(n, 1, 10) { n = it }
            }
            Text(
              if (mode == "next") "When you finish an episode, the next one downloads, so $n ${if (n == 1) "is" else "are"} always ready."
              else "$n before and $n after this one. Then, like Next episodes, more download as you watch.",
              style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant
            )
          }
          Text("Quality", style = MaterialTheme.typography.labelLarge)
          Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            com.example.ui.components.DownloadAsk.choices.forEach { (q, _) ->
              FilterChip(selected = quality == q, onClick = { quality = q }, label = { Text(q) })
            }
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Only on Wi-Fi", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(checked = wifi, onCheckedChange = { wifi = it })
          }
        }
        if (a.offer) {
          Row {
            TextButton(onClick = { vm.bingeDismiss() }) { Text("Not now") }
            TextButton(onClick = { vm.bingeNeverChannel() }) { Text("Never for this channel") }
          }
        }
      }
    },
    confirmButton = {
      com.example.ui.kit.GlossButton(
        if (download) "Save and download" else "Save",
        { vm.bingeStart(PlexoViewModel.BingePlan(download, mode, n, quality, wifi)) },
        arrows = true, height = 44.dp
      )
    },
    dismissButton = { if (!a.offer) TextButton(onClick = { vm.bingeDismiss() }) { Text("Cancel") } }
  )
}

@Composable
private fun Option(on: Boolean, title: String, sub: String, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
      .background(if (on) colors.primary.copy(alpha = 0.12f) else colors.onSurface.copy(alpha = 0.05f))
      .border(1.dp, if (on) colors.primary else Color.Transparent, RoundedCornerShape(14.dp))
      .clickable(onClick = onClick).padding(12.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleSmall)
      Text(sub, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
    if (on) Icon(Icons.Rounded.CheckCircle, null, tint = colors.primary, modifier = Modifier.size(20.dp))
  }
}

@Composable
private fun Stepper(value: Int, min: Int, max: Int, onChange: (Int) -> Unit) {
  val colors = MaterialTheme.colorScheme
  Row(
    Modifier.clip(RoundedCornerShape(50)).background(colors.onSurface.copy(alpha = 0.08f)),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text("−", style = MaterialTheme.typography.titleMedium, modifier = Modifier.clip(CircleShape).clickable { onChange((value - 1).coerceAtLeast(min)) }.padding(horizontal = 14.dp, vertical = 6.dp))
    Text("$value", style = MaterialTheme.typography.titleMedium)
    Text("+", style = MaterialTheme.typography.titleMedium, modifier = Modifier.clip(CircleShape).clickable { onChange((value + 1).coerceAtMost(max)) }.padding(horizontal = 14.dp, vertical = 6.dp))
  }
}

@Composable
private fun NotSeriesDialog(a: PlexoViewModel.BingeAsk, vm: PlexoViewModel) {
  var typing by remember { mutableStateOf(false) }
  var name by remember { mutableStateOf(a.show) }
  AlertDialog(
    onDismissRequest = { vm.bingeDismiss() },
    title = { Text("This doesn't look like part of a series") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Binge Buddy found no other episodes of this video. Nothing was saved.", style = MaterialTheme.typography.bodyMedium)
        if (typing) {
          OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Series name, e.g. Naruto Hindi") }, modifier = Modifier.fillMaxWidth())
          Button(onClick = { vm.bingeSearchAs(name) }, enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Search") }
        } else {
          if (com.example.core.Features.DOWNLOADS) FilledTonalButton(onClick = { vm.bingeDownloadOne() }, modifier = Modifier.fillMaxWidth()) { Text("Download this video") }
          FilledTonalButton(onClick = { vm.bingeFollowChannel() }, modifier = Modifier.fillMaxWidth()) { Text("Follow this channel's uploads") }
          TextButton(onClick = { typing = true }, modifier = Modifier.fillMaxWidth()) { Text("It is a series. Search anyway") }
        }
      }
    },
    confirmButton = {},
    dismissButton = { TextButton(onClick = { vm.bingeDismiss() }) { Text("Close") } }
  )
}

@Composable
private fun UnsureDialog(a: PlexoViewModel.BingeAsk, vm: PlexoViewModel) {
  val picked = remember { mutableStateListOf<String>() }
  AlertDialog(
    onDismissRequest = { vm.bingeUnsureDone(emptyList()) },
    title = { Text(if (a.seriesId != null) "Missing episodes found elsewhere" else "Are these episodes?") },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          if (a.seriesId != null) "These come from other channels. Binge Buddy only adds the ones you tick."
          else "Binge Buddy isn't sure these belong to \"${a.show}\". Tick the right ones.",
          style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        a.candidates.forEach { c ->
          val on = c.id in picked
          Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { if (on) picked.remove(c.id) else picked.add(c.id) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Checkbox(checked = on, onCheckedChange = { if (on) picked.remove(c.id) else picked.add(c.id) })
            AsyncImage(model = c.thumbnailPath, contentDescription = null, modifier = Modifier.width(72.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)))
            Column(Modifier.padding(start = 8.dp).weight(1f)) {
              Text(c.title, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
              Text(c.creator, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
          }
        }
      }
    },
    confirmButton = { Button(onClick = { vm.bingeUnsureDone(a.candidates.filter { it.id in picked }) }) { Text(if (picked.isEmpty()) "None of these" else "Add ${picked.size}") } }
  )
}

@Composable
private fun ConfirmDialog(a: PlexoViewModel.BingeAsk, vm: PlexoViewModel) {
  val q = a.plan?.quality ?: "Best"
  val size = BingeBuddy.sizeLabel(BingeBuddy.estimateBytes(a.toDownload, q))
  val free = com.example.core.StorageGuard.freeBytes()
  AlertDialog(
    onDismissRequest = { vm.bingeDismiss() },
    title = { Text("Download ${a.toDownload.size} episodes?") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("\"${a.show}\" · about $size at $q", style = MaterialTheme.typography.bodyMedium)
        if (free < Long.MAX_VALUE) Text("Free on your phone: " + BingeBuddy.sizeLabel(free), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("They download one after another, in order.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    },
    confirmButton = { Button(onClick = { vm.bingeConfirmDownload() }) { Text("Download") } },
    dismissButton = { TextButton(onClick = { vm.bingeDismiss() }) { Text("Not now") } }
  )
}

/** Home: "Pick up where you left off", each series' next episode (✓ when downloaded). */
@Composable
fun BingeHomeRow(onPlayQueue: (List<PlexoMediaItem>, Int) -> Unit) {
  val on by BingeBuddy.homeRowOn.collectAsState()
  val lab by com.example.core.Bloom.bingeBuddy.collectAsState()
  val rows by BingeBuddy.homeRow.collectAsState()
  if (!on || !lab || rows.isEmpty()) return
  val colors = MaterialTheme.colorScheme
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    com.example.ui.kit.SectionTitle(Icons.Rounded.VideoLibrary, "Pick up where you left off")
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      items(rows, key = { "bb_" + it.seriesId }) { r ->
        Column(Modifier.width(220.dp).clip(RoundedCornerShape(16.dp)).clickable { onPlayQueue(r.queue, 0) }) {
          Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(colors.surfaceVariant)) {
            AsyncImage(model = r.item.thumbnailPath, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)))))
            Row(Modifier.align(Alignment.BottomStart).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp))
              Text(r.label, style = MaterialTheme.typography.labelLarge, color = Color.White)
            }
            if (r.ready) {
              Row(
                Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Icon(Icons.Rounded.DownloadDone, null, tint = Color(0xFF4ADE80), modifier = Modifier.size(14.dp))
                Text(" Ready offline", style = MaterialTheme.typography.labelSmall, color = Color.White)
              }
            }
          }
          Text(r.series, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
          Text(r.item.title, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp))
        }
      }
    }
  }
}

/** Extra controls on a Binge Buddy series page: seasons, quality, Wi-Fi, find more. */
@Composable
fun BingeSeriesPanel(seriesId: String, items: List<PlexoMediaItem>) {
  val colors = MaterialTheme.colorScheme
  val actions = BingeBuddy.actions ?: return
  val done by BingeBuddy.downloaded.collectAsState()
  var cfg by remember(seriesId) { mutableStateOf(BingeBuddy.cfg(seriesId)) }
  val seasons = remember(items) { items.mapNotNull { com.example.study.Series.episodeOf(it.title)?.season }.distinct().sorted() }
  val ready = items.count { it.id in done }
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text("$ready of ${items.size} downloaded" + when (cfg.mode) {
      "save" -> " · not downloading"
      "new" -> " · new episodes download"
      "start" -> " · downloading all"
      else -> " · next ${cfg.n} kept ready"
    }, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    if (com.example.core.Features.DOWNLOADS) {
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (if (seasons.size > 1) seasons else listOf(seasons.firstOrNull() ?: 1)).forEach { s ->
          FilledTonalButton(onClick = { actions.downloadSeason(seriesId, s) }, contentPadding = PaddingValues(horizontal = 12.dp)) {
            Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
            Text(if (seasons.size > 1) " Season $s" else " Download all")
          }
        }
      }
      Text("Quality for this series", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        com.example.ui.components.DownloadAsk.choices.forEach { (q, _) ->
          FilterChip(selected = cfg.quality == q, onClick = { actions.setSeriesQuality(seriesId, q); cfg = cfg.copy(quality = q) }, label = { Text(q) })
        }
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Only download on Wi-Fi", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = cfg.wifiOnly, onCheckedChange = { actions.setSeriesWifi(seriesId, it); cfg = cfg.copy(wifiOnly = it) })
      }
    }
    TextButton(onClick = { actions.findAgain(seriesId) }) { Text("Find more episodes") }
  }
}

/** The Binge Buddy page in the Experimental Lab. */
@Composable
fun BingeSettings() {
  val colors = MaterialTheme.colorScheme
  val on by com.example.core.Bloom.bingeBuddy.collectAsState()
  val n by BingeBuddy.nextCount.collectAsState()
  val q by BingeBuddy.quality.collectAsState()
  val del by BingeBuddy.autoDelete.collectAsState()
  val notify by BingeBuddy.notify.collectAsState()
  val wifi by BingeBuddy.wifiOnly.collectAsState()
  val charging by BingeBuddy.chargingOnly.collectAsState()
  val offline by BingeBuddy.offlineSwitch.collectAsState()
  val home by BingeBuddy.homeRowOn.collectAsState()
  val lang by BingeBuddy.langLock.collectAsState()
  val intro by BingeBuddy.skipIntro.collectAsState()
  val storage by BingeBuddy.storageGuard.collectAsState()
  val other by BingeBuddy.otherChannels.collectAsState()
  com.example.ui.theme.PlexoSurfaceCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF3B82F6).copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
          Icon(Icons.Rounded.VideoLibrary, null, tint = Color(0xFF3B82F6), modifier = Modifier.size(22.dp))
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
          Text("Binge Buddy", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
          Text("Whole series in order, next episode always ready", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Switch(checked = on, onCheckedChange = { com.example.core.Bloom.setBingeBuddy(it) })
      }
      Text(
        "Tap Binge Buddy under any video. Save keeps the whole series in your Library, in order. Save and download also keeps the next episodes downloaded: finish one, and the next one downloads.",
        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
      )
    }
  }
  if (!on) return
  Group("Downloads") {
    Line("Episodes kept ready", "When you finish one, Buddy downloads up to this many after it") { Stepper(n, 1, 10) { BingeBuddy.setNextCount(it) } }
    Text("Quality", style = MaterialTheme.typography.labelLarge)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      com.example.ui.components.DownloadAsk.choices.forEach { (c, _) -> FilterChip(selected = q == c, onClick = { BingeBuddy.setQuality(c) }, label = { Text(c) }) }
    }
    Toggle("Only on Wi-Fi", "Episodes wait for Wi-Fi", wifi) { BingeBuddy.setWifiOnly(it) }
    Toggle("Only while charging", "Big series download when the phone is plugged in", charging) { BingeBuddy.setChargingOnly(it) }
    Toggle("Delete watched episodes", "Once you finish an episode, the ones before it are deleted to save storage", del) { BingeBuddy.setAutoDelete(it) }
    Toggle("Storage guard", "Downloads pause when the phone is almost full, instead of failing", storage) { BingeBuddy.setStorageGuard(it) }
  }
  Group("Watching") {
    Toggle("Play offline when the network drops", "Switches to the downloaded copy at the same moment", offline) { BingeBuddy.setOfflineSwitch(it) }
    Toggle("Skip intro", "After you skip a series' intro twice, Buddy offers to skip it by itself", intro) { BingeBuddy.setSkipIntro(it) }
    Toggle("\"Pick up where you left off\" on Home", "Each series' next episode, with ✓ when it's downloaded", home) { BingeBuddy.setHomeRow(it) }
    Toggle("New episode alerts", "A notification when a new episode is out", notify) { BingeBuddy.setNotify(it) }
  }
  Group("Finding episodes") {
    Text(
      "Order of trust: the uploader's own playlist, then the same channel, then the same language. Every episode is checked for its name, number and length, and trailers, promos, reactions and recaps are left out.",
      style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
    )
    Toggle("Language lock", "Never mixes a Hindi dub with Japanese or English versions", lang) { BingeBuddy.setLangLock(it) }
    Toggle("Look on other channels", "Missing episodes from other channels are shown to you first, never added by themselves", other) { BingeBuddy.setOtherChannels(it) }
  }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
  Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
  com.example.ui.theme.PlexoSurfaceCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
  }
}

@Composable
private fun Line(title: String, sub: String, end: @Composable () -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 8.dp)) {
      Text(title, style = MaterialTheme.typography.bodyLarge)
      Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    end()
  }
}

@Composable
private fun Toggle(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) =
  Line(title, sub) { Switch(checked = checked, onCheckedChange = onChange) }
