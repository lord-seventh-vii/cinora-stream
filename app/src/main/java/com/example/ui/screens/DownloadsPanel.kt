package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.DownloadEntity
import com.example.data.DownloadLiveStats
import com.example.ui.components.ThumbImage
import kotlin.math.cos
import kotlin.math.sin

/** Everything the Downloads screen can do. */
class DownloadActions(
  val onPause: (DownloadEntity) -> Unit,
  val onResume: (DownloadEntity) -> Unit,
  val onStop: (DownloadEntity) -> Unit,
  val onRetry: (DownloadEntity) -> Unit,
  val onDelete: (DownloadEntity) -> Unit,
  val onOpen: (DownloadEntity) -> Unit,
  val onSaveToGallery: (DownloadEntity) -> Unit,
  val onExportSeries: (seriesKey: String, title: String) -> Unit,
  val onPauseAll: () -> Unit,
  val onResumeAll: () -> Unit,
  val onSetWifiOnly: (Boolean) -> Unit
)

private val ACTIVE = setOf("DOWNLOADING", "JOINING")
private val WAITING = setOf("QUEUED", "PAUSED_WIFI")
private val STOPPED = setOf("PAUSED", "STOPPED", "FAILED", "EXPIRED")

fun formatBytes(b: Long): String =
  when {
    b >= 1L shl 30 -> String.format(java.util.Locale.US, "%.2f GB", b / 1073741824.0)
    b >= 1L shl 20 -> String.format(java.util.Locale.US, "%.0f MB", b / 1048576.0)
    b >= 1024 -> "${b / 1024} KB"
    else -> "$b B"
  }

fun formatRate(bps: Long): String =
  when {
    bps >= 1L shl 20 -> String.format(java.util.Locale.US, "%.1f MB/s", bps / 1048576.0)
    bps >= 1024 -> "${bps / 1024} KB/s"
    else -> "$bps B/s"
  }

private fun timeLeft(d: DownloadEntity, bps: Long): String? {
  if (bps <= 0 || d.totalBytes <= 0) return null
  val sec = (d.totalBytes - d.downloadedBytes).coerceAtLeast(0) / bps
  return when {
    sec >= 3600 -> "${sec / 3600}h ${(sec % 3600) / 60}m left"
    sec >= 60 -> "${sec / 60}m ${sec % 60}s left"
    else -> "${sec}s left"
  }
}

/** The new Downloads tab: live speed card, filter chips, download cards and series folders. */
fun LazyListScope.downloadsPanel(
  downloads: List<DownloadEntity>,
  live: DownloadLiveStats,
  wifiOnly: Boolean,
  filter: String,
  onFilter: (String) -> Unit,
  expandedSeries: Set<String>,
  onToggleSeries: (String) -> Unit,
  actions: DownloadActions
) {
  item(key = "dl_speed_card") { SpeedCard(downloads, live, actions) }

  item(key = "dl_chips") {
    val counts =
      linkedMapOf(
        "All" to downloads.size,
        "Downloading" to downloads.count { it.status in ACTIVE },
        "Queued" to downloads.count { it.status in WAITING },
        "Completed" to downloads.count { it.status == "COMPLETED" },
        "Paused" to downloads.count { it.status == "PAUSED" || it.status == "STOPPED" },
        "Failed" to downloads.count { it.status == "FAILED" || it.status == "EXPIRED" }
      )
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      counts.forEach { (name, n) ->
        if (n > 0 || name == "All") Chip("$name  $n", selected = filter == name) { onFilter(name) }
      }
      Spacer(Modifier.width(4.dp))
      Text("Wi-Fi only", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Spacer(Modifier.width(6.dp))
      Switch(checked = wifiOnly, onCheckedChange = actions.onSetWifiOnly)
    }
  }

  val shown =
    downloads.filter {
      when (filter) {
        "Downloading" -> it.status in ACTIVE
        "Queued" -> it.status in WAITING
        "Completed" -> it.status == "COMPLETED"
        "Paused" -> it.status == "PAUSED" || it.status == "STOPPED"
        "Failed" -> it.status == "FAILED" || it.status == "EXPIRED"
        else -> true
      }
    }

  if (shown.isEmpty()) {
    item(key = "dl_empty") {
      Column(Modifier.fillMaxWidth().padding(vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.Download, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(48.dp))
        Text(
          if (downloads.isEmpty()) "Downloaded videos play here without internet." else "Nothing here.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 8.dp)
        )
      }
    }
    return
  }

  // Episodes of the same series are shown together in one folder card.
  val groups = LinkedHashMap<String, MutableList<DownloadEntity>>()
  for (d in shown) groups.getOrPut(d.seriesKey?.let { "s:$it" } ?: "v:${d.mediaId}") { mutableListOf() }.add(d)

  // Neatly sorted: playlists and series (one folder each) first, then single videos.
  fun isFolder(key: String, list: List<DownloadEntity>) =
    key.startsWith("s:") && (list.size > 1 || downloads.count { "s:" + it.seriesKey == key } > 1)
  val folders = groups.filter { (k, l) -> isFolder(k, l) }
  val singles = groups.filter { (k, l) -> !isFolder(k, l) }
  val ordered = LinkedHashMap<String, MutableList<DownloadEntity>>().apply { putAll(folders); putAll(singles) }
  var shownFolderHead = false
  var shownSingleHead = false

  for ((key, list) in ordered) {
    if (isFolder(key, list) && !shownFolderHead) {
      shownFolderHead = true
      item(key = "dl_head_folders") { DownloadsHeading("Playlists and series", folders.size) }
    }
    if (!isFolder(key, list) && !shownSingleHead) {
      shownSingleHead = true
      item(key = "dl_head_singles") { DownloadsHeading("Videos", singles.values.sumOf { it.size }) }
    }
    if (isFolder(key, list)) {
      val seriesKey = key.removePrefix("s:")
      val eps = list.sortedWith(compareBy({ it.episodeNumber }, { it.title }))
      item(key = "dl_series_$seriesKey") {
        SeriesCard(eps, seriesKey, live, expanded = seriesKey in expandedSeries, onToggle = { onToggleSeries(seriesKey) }, actions = actions)
      }
      if (seriesKey in expandedSeries) {
        eps.forEach { d -> item(key = "dl_ep_" + d.mediaId) { DownloadCard(d, live.perItem[d.mediaId] ?: 0L, actions, indent = true) } }
      }
    } else {
      list.forEach { d -> item(key = "dl_" + d.mediaId) { DownloadCard(d, live.perItem[d.mediaId] ?: 0L, actions, indent = false) } }
    }
  }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
  val c = MaterialTheme.colorScheme
  Text(
    text,
    style = MaterialTheme.typography.labelLarge,
    color = if (selected) c.onPrimary else c.onSurface,
    modifier =
      Modifier.clip(RoundedCornerShape(50))
        .background(if (selected) c.primary else c.surfaceVariant.copy(alpha = 0.5f))
        .border(1.dp, if (selected) c.primary else c.outline.copy(alpha = 0.3f), RoundedCornerShape(50))
        .clickable(onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 8.dp)
  )
}

@Composable
private fun SpeedCard(downloads: List<DownloadEntity>, live: DownloadLiveStats, actions: DownloadActions) {
  val c = MaterialTheme.colorScheme
  val active = downloads.count { it.status in ACTIVE }
  val queued = downloads.count { it.status in WAITING }
  val done = downloads.count { it.status == "COMPLETED" }
  val anyRunning = active + queued > 0
  val paused = downloads.count { it.status == "PAUSED" || it.status == "STOPPED" || it.status == "FAILED" }
  val bps = live.totalBytesPerSecond
  val mbps = bps / 1048576f
  // Dial range grows with the speed: 0–16, 0–32, 0–64 … MB/s.
  var top = 16f
  while (mbps > top * 0.95f && top < 1024f) top *= 2
  val blue = Brush.linearGradient(listOf(c.primary, c.primary.copy(alpha = 0.75f)))

  Column(
    modifier =
      Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        .fillMaxWidth()
        .clip(RoundedCornerShape(28.dp))
        .background(blue)
        .padding(18.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.size(10.dp).clip(CircleShape).background(if (bps > 0) Color(0xFF7CF5C8) else Color.White.copy(alpha = 0.5f)))
      Spacer(Modifier.width(8.dp))
      Text("Total speed", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
      if (anyRunning || paused > 0) {
        Row(
          modifier =
            Modifier.clip(RoundedCornerShape(50))
              .background(Color.White.copy(alpha = 0.18f))
              .clickable { if (anyRunning) actions.onPauseAll() else actions.onResumeAll() }
              .padding(horizontal = 14.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Icon(if (anyRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(if (anyRunning) "Pause all" else "Resume all", color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
      }
    }

    Box(Modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.BottomCenter) {
      Gauge(fraction = (mbps / top).coerceIn(0f, 1f), top = top, modifier = Modifier.fillMaxSize())
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.Bottom) {
          val big = if (bps >= 1048576) String.format(java.util.Locale.US, "%.1f", mbps) else "${bps / 1024}"
          Text(big, color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Bold)
          Spacer(Modifier.width(6.dp))
          Text(if (bps >= 1048576) "MB/s" else "KB/s", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
        }
        Text("Peak " + formatRate(live.peakBytesPerSecond), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
      }
    }

    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      StatTile(Icons.Rounded.Bolt, active, "Active", Modifier.weight(1f))
      StatTile(Icons.Rounded.HourglassTop, queued, "Queued", Modifier.weight(1f))
      StatTile(Icons.Rounded.CheckCircle, done, "Done", Modifier.weight(1f))
    }
    Spacer(Modifier.height(10.dp))
    SpeedGraph(live.history, Modifier.fillMaxWidth().height(40.dp))
  }
}

@Composable
private fun Gauge(fraction: Float, top: Float, modifier: Modifier) {
  Canvas(modifier) {
    val stroke = 14.dp.toPx()
    val radius = minOf(size.width / 2f, size.height) * 0.78f
    val center = Offset(size.width / 2f, size.height * 0.62f)
    val arcSize = Size(radius * 2, radius * 2)
    val topLeft = Offset(center.x - radius, center.y - radius)
    // Dial runs from 180° (left) over the top to 0° (right).
    drawArc(Color.White.copy(alpha = 0.22f), 180f, 180f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
    drawArc(Color.White, 180f, 180f * fraction, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
    // Ticks
    for (i in 0..24) {
      val a = Math.toRadians(180.0 + i * 7.5)
      val r1 = radius + stroke * 0.9f
      val r2 = r1 + if (i % 6 == 0) 10.dp.toPx() else 5.dp.toPx()
      drawLine(
        Color.White.copy(alpha = 0.6f),
        Offset(center.x + (r1 * cos(a)).toFloat(), center.y + (r1 * sin(a)).toFloat()),
        Offset(center.x + (r2 * cos(a)).toFloat(), center.y + (r2 * sin(a)).toFloat()),
        strokeWidth = 1.5.dp.toPx()
      )
    }
    // Needle
    val na = Math.toRadians(180.0 + 180.0 * fraction)
    val nl = radius * 0.62f
    drawLine(Color(0xFFFFD36B), center, Offset(center.x + (nl * cos(na)).toFloat(), center.y + (nl * sin(na)).toFloat()), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
    drawCircle(Color.White, 9.dp.toPx(), center)
    drawCircle(Color(0xFF3D5AFE).copy(alpha = 0.9f), 4.dp.toPx(), center)
  }
}

@Composable
private fun StatTile(icon: ImageVector, value: Int, label: String, modifier: Modifier) {
  Column(
    modifier =
      modifier.clip(RoundedCornerShape(20.dp))
        .background(Color.White.copy(alpha = 0.14f))
        .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(20.dp))
        .padding(vertical = 12.dp),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Icon(icon, null, tint = Color(0xFFFFD36B), modifier = Modifier.size(22.dp))
    Text("$value", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    Text(label, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium)
  }
}

@Composable
private fun SpeedGraph(history: List<Long>, modifier: Modifier) {
  Canvas(modifier) {
    if (history.size < 2) {
      drawLine(Color.White.copy(alpha = 0.5f), Offset(0f, size.height - 2f), Offset(size.width, size.height - 2f), 2f)
      return@Canvas
    }
    val max = (history.maxOrNull() ?: 1L).coerceAtLeast(1L).toFloat()
    val step = size.width / (history.size - 1)
    val line = Path()
    val fill = Path()
    history.forEachIndexed { i, v ->
      val x = i * step
      val y = size.height - (v / max) * (size.height - 4f) - 2f
      if (i == 0) { line.moveTo(x, y); fill.moveTo(x, size.height); fill.lineTo(x, y) } else { line.lineTo(x, y); fill.lineTo(x, y) }
    }
    fill.lineTo(size.width, size.height)
    fill.close()
    drawPath(fill, Color.White.copy(alpha = 0.18f))
    drawPath(line, Color.White.copy(alpha = 0.85f), style = Stroke(2.dp.toPx()))
  }
}

@Composable
private fun TypeBadge(d: DownloadEntity, modifier: Modifier = Modifier) {
  val label =
    when {
      d.downloadMode == "AUDIO_ONLY" -> "M4A"
      d.localFilePath?.endsWith(".ts") == true -> "TS"
      d.remoteUrl.contains(".m3u8") -> "HLS"
      else -> "MP4"
    }
  Text(
    label,
    color = Color.White,
    fontSize = 10.sp,
    fontWeight = FontWeight.Bold,
    modifier = modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFFE53950)).padding(horizontal = 6.dp, vertical = 1.dp)
  )
}

@Composable
private fun RoundButton(icon: ImageVector, desc: String, onClick: () -> Unit) {
  val c = MaterialTheme.colorScheme
  Box(
    modifier = Modifier.size(38.dp).clip(CircleShape).background(c.surfaceVariant.copy(alpha = 0.7f)).clickable(onClick = onClick),
    contentAlignment = Alignment.Center
  ) { Icon(icon, desc, tint = c.onSurface, modifier = Modifier.size(20.dp)) }
}

@Composable
private fun ProgressRing(fraction: Float, running: Boolean, onClick: () -> Unit) {
  val c = MaterialTheme.colorScheme
  Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
    Canvas(Modifier.size(44.dp)) {
      val s = 4.dp.toPx()
      drawArc(c.outline.copy(alpha = 0.25f), 0f, 360f, false, Offset(s / 2, s / 2), Size(size.width - s, size.height - s), style = Stroke(s))
      drawArc(c.primary, -90f, 360f * fraction, false, Offset(s / 2, s / 2), Size(size.width - s, size.height - s), style = Stroke(s, cap = StrokeCap.Round))
    }
    Icon(if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (running) "Pause" else "Resume", tint = c.primary, modifier = Modifier.size(20.dp))
  }
}

@Composable
private fun DownloadCard(d: DownloadEntity, bps: Long, actions: DownloadActions, indent: Boolean) {
  val c = MaterialTheme.colorScheme
  var menu by remember { mutableStateOf(false) }
  val running = d.status in ACTIVE || d.status in WAITING
  val sizeText =
    if (d.totalBytes > 0) "${d.progressPercent}% of ${formatBytes(d.totalBytes)}" else "${d.progressPercent}%"
  val status =
    when (d.status) {
      "COMPLETED" -> "Ready offline" + if (d.exportedPath != null) " · in Gallery" else ""
      "DOWNLOADING" -> listOfNotNull(sizeText, timeLeft(d, bps)).joinToString(" · ")
      "JOINING" -> "Joining picture and sound · ${d.progressPercent}%"
      "QUEUED" -> "Waiting · $sizeText"
      "PAUSED_WIFI" -> "Waiting for Wi-Fi"
      "PAUSED" -> "Paused · $sizeText"
      "STOPPED" -> "Stopped"
      "EXPIRED" -> "Link expired · tap retry"
      "FAILED" -> "Failed" + (d.errorMessage?.let { " · $it" } ?: "")
      else -> d.status
    }

  Column(
    modifier =
      Modifier.padding(start = if (indent) 32.dp else 16.dp, end = 16.dp, top = 5.dp, bottom = 5.dp)
        .fillMaxWidth()
        .clip(RoundedCornerShape(24.dp))
        .background(c.surfaceVariant.copy(alpha = 0.35f))
        .border(1.dp, c.outline.copy(alpha = 0.15f), RoundedCornerShape(24.dp))
        .clickable { if (d.status == "COMPLETED") actions.onOpen(d) else menu = !menu }
        .padding(12.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.width(92.dp).aspectRatio(16f / 10f).clip(RoundedCornerShape(16.dp)).background(c.surfaceVariant)) {
        ThumbImage(d.thumbnailPath, d.title, Modifier.fillMaxSize())
        TypeBadge(d, Modifier.align(Alignment.BottomStart).padding(5.dp))
      }
      Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
        Text(d.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          if (d.status == "DOWNLOADING") {
            Text(
              formatRate(bps),
              style = MaterialTheme.typography.labelMedium,
              color = c.primary,
              modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(c.primary.copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Spacer(Modifier.width(6.dp))
          }
          Text(status, style = MaterialTheme.typography.bodySmall, color = if (d.status == "FAILED") c.error else c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
      when (d.status) {
        "COMPLETED" -> Icon(Icons.Rounded.CheckCircle, "Done", tint = c.primary, modifier = Modifier.size(30.dp))
        "FAILED", "EXPIRED", "STOPPED" -> RoundButton(Icons.Rounded.Refresh, "Retry") { actions.onRetry(d) }
        else -> ProgressRing(d.progressPercent / 100f, running) { if (running) actions.onPause(d) else actions.onResume(d) }
      }
    }
    // Buttons on every download.
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
      if (d.status == "COMPLETED") {
        ActionPill(Icons.Rounded.PlayArrow, "Open") { actions.onOpen(d) }
        ActionPill(Icons.Rounded.Image, "Save to Gallery") { actions.onSaveToGallery(d) }
      } else {
        if (running) ActionPill(Icons.Rounded.Pause, "Pause") { actions.onPause(d) }
        else ActionPill(Icons.Rounded.PlayArrow, "Resume") { if (d.status == "PAUSED") actions.onResume(d) else actions.onRetry(d) }
        if (d.status != "STOPPED") ActionPill(Icons.Rounded.Stop, "Stop") { actions.onStop(d) }
      }
      Spacer(Modifier.weight(1f))
      RoundButton(Icons.Rounded.Delete, "Delete") { actions.onDelete(d) }
    }
  }
}

@Composable
private fun ActionPill(icon: ImageVector, label: String, onClick: () -> Unit) {
  val c = MaterialTheme.colorScheme
  Row(
    modifier = Modifier.clip(RoundedCornerShape(50)).background(c.primary.copy(alpha = 0.12f)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(icon, null, tint = c.primary, modifier = Modifier.size(16.dp))
    Spacer(Modifier.width(5.dp))
    Text(label, style = MaterialTheme.typography.labelLarge, color = c.primary)
  }
}

@Composable
private fun SeriesCard(
  eps: List<DownloadEntity>,
  seriesKey: String,
  live: DownloadLiveStats,
  expanded: Boolean,
  onToggle: () -> Unit,
  actions: DownloadActions
) {
  val c = MaterialTheme.colorScheme
  val title = eps.firstOrNull()?.seriesTitle ?: eps.firstOrNull()?.creator ?: "Series"
  val done = eps.count { it.status == "COMPLETED" }
  val running = eps.any { it.status in ACTIVE || it.status in WAITING }
  val pct = if (eps.isEmpty()) 0f else eps.sumOf { if (it.status == "COMPLETED") 100 else it.progressPercent } / (eps.size * 100f)
  val speed = eps.sumOf { live.perItem[it.mediaId] ?: 0L }
  val size = eps.sumOf { it.totalBytes }

  Column(
    modifier =
      Modifier.padding(horizontal = 16.dp, vertical = 5.dp)
        .fillMaxWidth()
        .clip(RoundedCornerShape(24.dp))
        .background(c.primary.copy(alpha = 0.10f))
        .border(1.dp, c.primary.copy(alpha = 0.25f), RoundedCornerShape(24.dp))
        .clickable(onClick = onToggle)
        .padding(14.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.width(92.dp).aspectRatio(16f / 10f).clip(RoundedCornerShape(16.dp)).background(c.surfaceVariant)) {
        ThumbImage(eps.firstOrNull()?.thumbnailPath, title, Modifier.fillMaxSize())
        Icon(Icons.Rounded.VideoLibrary, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(26.dp))
      }
      Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
          "$done/${eps.size} episodes" + (if (size > 0) " · " + formatBytes(size) else "") + (if (speed > 0) " · " + formatRate(speed) else ""),
          style = MaterialTheme.typography.bodySmall,
          color = c.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)).background(c.outline.copy(alpha = 0.2f))) {
          Box(Modifier.fillMaxWidth(pct.coerceIn(0.01f, 1f)).height(5.dp).clip(RoundedCornerShape(50)).background(c.primary))
        }
      }
      Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (expanded) "Hide episodes" else "Show episodes", tint = c.onSurfaceVariant)
    }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      if (done > 0) ActionPill(Icons.Rounded.Image, "Export all") { actions.onExportSeries(seriesKey, title) }
      if (running) ActionPill(Icons.Rounded.Pause, "Pause series") { eps.filter { it.status in ACTIVE || it.status in WAITING }.forEach(actions.onPause) }
      else if (done < eps.size) ActionPill(Icons.Rounded.PlayArrow, "Resume series") { eps.filter { it.status != "COMPLETED" }.forEach { if (it.status == "PAUSED") actions.onResume(it) else actions.onRetry(it) } }
    }
  }
}

@Composable
private fun DownloadsHeading(title: String, count: Int) {
  Text(
    "$title · $count",
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 2.dp)
  )
}
