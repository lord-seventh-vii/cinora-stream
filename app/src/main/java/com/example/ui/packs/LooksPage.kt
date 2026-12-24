package com.example.ui.packs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.core.packs.Looks
import com.example.core.packs.Packs
import kotlinx.coroutines.launch

/**
 * Looks (Settings → Looks): the volume/brightness slider, the seek bar and the ambience, in three
 * tabs, all styles together. Random picks a mix; "New mix every video" does it for every video.
 * Extra styles download once with "Get all looks" (kept separate so the app stays light).
 */
@Composable
fun LooksPage(
  startTab: Int,
  ambientFill: Boolean,
  onSetAmbientFill: (Boolean) -> Unit,
  ambientStrength: Int,
  onSetAmbientStrength: (Int) -> Unit,
  onMoreAmbience: () -> Unit
) {
  val colors = MaterialTheme.colorScheme
  val scope = rememberCoroutineScope()
  var tab by rememberSaveable { mutableIntStateOf(startTab) }
  val index by Packs.index.collectAsState()
  val installed by Packs.installed.collectAsState()
  val jobs by Packs.jobs.collectAsState()
  val mixEvery by Looks.mixEveryVideo.collectAsState()
  LaunchedEffect(Unit) { Packs.refresh() }

  Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
    // Get all looks (only until everything is downloaded).
    val missing = index.filter { !installed.containsKey(it.id) || Packs.hasUpdate(it.id) }.filterNot { Packs.needsUpdate(it) }
    if (missing.isNotEmpty()) {
      var busy by remember { mutableStateOf(false) }
      val total = missing.sumOf { it.size }
      val progress = missing.mapNotNull { (jobs[it.id] as? Packs.Job.Downloading)?.progress }.let { if (it.isEmpty()) 0f else it.average().toFloat() }
      val failed = missing.any { jobs[it.id] is Packs.Job.Failed }
      Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
          .background(Brush.linearGradient(listOf(Color(0xFFFF8A3D).copy(alpha = 0.25f), Color(0xFF9B5CFF).copy(alpha = 0.25f))))
          .clickable(enabled = !busy) {
            busy = true
            scope.launch { missing.forEach { Packs.download(it) }; busy = false }
          }
          .padding(16.dp)
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Rounded.Download, null, tint = colors.primary)
          Spacer(Modifier.size(10.dp))
          Column(Modifier.weight(1f)) {
            Text(
              if (busy) "Getting looks…" else if (failed) "Try again: get all looks" else "Get all looks (${sizeText(total)})",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = colors.onSurface
            )
            Text("Adds more sliders, seek bars and ambiences. Works offline afterwards.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
          }
        }
        if (busy) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
      }
    }

    // Random.
    Row(
      Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.surfaceVariant.copy(alpha = 0.5f)).padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(
        Modifier.clip(RoundedCornerShape(50)).background(colors.primary).clickable { Looks.randomize() }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Icon(Icons.Rounded.Casino, null, tint = colors.onPrimary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.size(8.dp))
        Text("Random", color = colors.onPrimary, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
      }
      Spacer(Modifier.size(12.dp))
      Column(Modifier.weight(1f)) {
        Text("New mix every video", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
        Text("A random slider, seek bar and ambience each time", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
      }
      Switch(checked = mixEvery, onCheckedChange = { Looks.setMixEveryVideo(it) })
    }

    // Tabs.
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(colors.surfaceVariant.copy(alpha = 0.6f)).padding(4.dp)) {
      listOf("Sliders", "Seek bar", "Ambience").forEachIndexed { i, label ->
        val on = i == tab
        Text(
          label, textAlign = TextAlign.Center,
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal),
          color = if (on) colors.onPrimary else colors.onSurfaceVariant,
          modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (on) colors.primary else Color.Transparent)
            .clickable { tab = i }.padding(vertical = 10.dp)
        )
      }
    }

    when (tab) {
      0 -> SlidersTab(installed)
      1 -> SeekTab(installed)
      else -> AmbienceTab(installed, ambientFill, onSetAmbientFill, ambientStrength, onSetAmbientStrength, onMoreAmbience)
    }
  }
}

@Composable
private fun SlidersTab(installed: Map<String, Packs.Installed>) {
  val colors = MaterialTheme.colorScheme
  val current by com.example.ui.components.HudStyle.style.collectAsState()
  val haptics by com.example.ui.components.HudStyle.haptics.collectAsState()
  val keys = remember(installed) { Looks.allSliders() }
  Text("Shown while you swipe on the video: left for brightness, right for volume.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
  keys.chunked(2).forEach { row ->
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      row.forEach { key ->
        val on = key == current
        Column(
          Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
            .border(if (on) 2.dp else 1.dp, if (on) colors.primary else colors.onSurface.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
            .clickable { com.example.ui.components.HudStyle.setStyle(key) }
        ) {
          Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f).background(Brush.linearGradient(listOf(Color(0xFF26324A), Color(0xFF0B0D12), Color(0xFF3A2A3E))))) {
            if (key == "classic") {
              Text(
                "Volume 62%", color = Color.White, style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 10.dp, vertical = 5.dp)
              )
            } else com.example.ui.components.GestureHudPreview(key, Modifier.fillMaxSize())
          }
          Text(
            Looks.name(key), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (on) colors.primary else colors.onSurface, modifier = Modifier.padding(10.dp), maxLines = 1
          )
        }
      }
      if (row.size == 1) Spacer(Modifier.weight(1f))
    }
  }
  Row(Modifier.fillMaxWidth().clickable { com.example.ui.components.HudStyle.setHaptics(!haptics) }, verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text("Soft tick every 10%", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
      Text("A light vibration as the level passes each step", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
    Switch(checked = haptics, onCheckedChange = { com.example.ui.components.HudStyle.setHaptics(it) })
  }
}

@Composable
private fun SeekTab(installed: Map<String, Packs.Installed>) {
  val colors = MaterialTheme.colorScheme
  val current by com.example.core.ExtrasPrefs.sliderStyle.collectAsState()
  val keys = remember(installed) { Looks.allSeekBars() }
  Text("The bar under the video. Some styles move gently while you watch.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
  keys.forEach { key ->
    val on = key == current
    Row(
      Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.6f))
        .border(if (on) 2.dp else 0.dp, if (on) colors.primary else Color.Transparent, RoundedCornerShape(14.dp))
        .clickable { com.example.core.ExtrasPrefs.setSliderStyle(key) }
        .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(Looks.name(key), style = MaterialTheme.typography.labelLarge, color = if (on) colors.primary else Color.White, modifier = Modifier.weight(0.38f), maxLines = 1)
      com.example.ui.components.SeekStylePreview(key, Modifier.weight(0.62f))
    }
  }
}

@Composable
private fun AmbienceTab(
  installed: Map<String, Packs.Installed>,
  ambientFill: Boolean,
  onSetAmbientFill: (Boolean) -> Unit,
  ambientStrength: Int,
  onSetAmbientStrength: (Int) -> Unit,
  onMoreAmbience: () -> Unit
) {
  val colors = MaterialTheme.colorScheme
  val current by Looks.ambienceChoice.collectAsState()
  val glow by com.example.core.ExtrasPrefs.pageGlow.collectAsState()
  val keys = remember(installed) { listOf("None") + Looks.allAmbiences() }
  Text("A scene that moves softly behind the video page.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
  keys.chunked(3).forEach { row ->
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      row.forEach { key ->
        val on = key == current
        Column(
          Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
            .border(if (on) 2.dp else 0.dp, if (on) colors.primary else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable { Looks.setAmbience?.invoke(key) }
        ) {
          Box(Modifier.fillMaxWidth().aspectRatio(0.85f).background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
            if (key == "None") Text("Off", style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant)
            // Only the chosen one moves, so the page stays light.
            else com.example.ui.ambience.AmbienceScene(scene = key, modifier = Modifier.fillMaxSize(), paused = !on, stillPreview = key in com.example.ui.ambience.REAL_AMBIENCES)
          }
          Text(
            if (key == "None") "Off" else Looks.name(key),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal),
            color = if (on) colors.primary else colors.onSurface, maxLines = 1, modifier = Modifier.padding(6.dp)
          )
        }
      }
      repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
    }
  }
  Text(
    "More ambience options: time of day, your own video or photo, blur and speed",
    style = MaterialTheme.typography.labelLarge, color = colors.primary,
    modifier = Modifier.clickable(onClick = onMoreAmbience).padding(vertical = 6.dp)
  )
  Spacer(Modifier.height(4.dp))
  Text("Page glow", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
  Text("A glow of the video's colours behind the player: soft colours, or a live blurred picture.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
  Segmented(listOf("Soft colours", "Live picture"), if (glow == "Live") 1 else 0) { com.example.core.ExtrasPrefs.setPageGlow(if (it == 1) "Live" else "Soft") }
  Row(Modifier.fillMaxWidth().clickable { onSetAmbientFill(!ambientFill) }, verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text("Ambient fill", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
      Text("In full screen, black bars show a soft, blurred copy of the video", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
    Switch(checked = ambientFill, onCheckedChange = onSetAmbientFill)
  }
  if (ambientFill) Segmented(listOf("Subtle", "Normal", "Strong"), ambientStrength, onSetAmbientStrength)
}

@Composable
private fun Segmented(labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
  val colors = MaterialTheme.colorScheme
  Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(colors.surfaceVariant.copy(alpha = 0.6f)).padding(4.dp)) {
    labels.forEachIndexed { i, l ->
      val on = i == selected
      Text(
        l, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge, color = if (on) colors.onPrimary else colors.onSurfaceVariant,
        modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (on) colors.primary else Color.Transparent).clickable { onPick(i) }.padding(vertical = 8.dp)
      )
    }
  }
}

private fun sizeText(bytes: Long): String =
  when {
    bytes <= 0 -> "small"
    bytes < 1024 * 1024 -> "${(bytes / 1024).coerceAtLeast(1)} KB"
    else -> "%.1f MB".format(bytes / (1024f * 1024f))
  }
