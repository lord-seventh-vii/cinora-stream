package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.together.TogetherRoom
import com.example.ui.MusicFxState
import com.example.ui.components.shareLink

@Composable
private fun Pill(label: String, selected: Boolean, tint: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) {
  Text(
    label,
    style = MaterialTheme.typography.labelLarge,
    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
    modifier =
      Modifier
        .clip(RoundedCornerShape(50))
        .background(if (selected) tint else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f))
        .clickable(onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 9.dp)
  )
}

/** Watch together: make a room, share its code, chat, and keep everyone on the same moment. */
/** Music modes, laid out like a sound studio: presets on top, fine-tuning below. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicModesSheet(
  state: MusicFxState,
  engineOn: Boolean = false,
  onToggleMode: (String) -> Unit,
  onPitch: (Float) -> Unit,
  onTempo: (Float) -> Unit,
  onBass: (Float) -> Unit,
  onAmbience: (Float) -> Unit,
  onKaraoke: (Int) -> Unit,
  onReverb: (Float) -> Unit = {},
  onWarmth: (Float) -> Unit = {},
  onSpatial: (Float) -> Unit = {},
  onRain: (Float) -> Unit = {},
  onReset: () -> Unit,
  onDismiss: () -> Unit
) {
  val ink = Color(0xFFF3EEE6)
  val muted = Color(0xFFB9AE9F)
  val card = Color(0xFF2E2820)
  val line = Color(0xFF4A4136)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = Color(0xFF231E17),
    sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      // Header
      Row(modifier = Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier = Modifier.size(52.dp).clip(CircleShape).background(card).androidx_border(line),
          contentAlignment = Alignment.Center
        ) { Text("🎚️", style = MaterialTheme.typography.titleLarge) }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("Music modes", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = ink)
          Text(
            if (state.modes.isEmpty()) "Original sound" else state.modes.joinToString(", "),
            style = MaterialTheme.typography.bodyMedium,
            color = muted,
            maxLines = 1
          )
        }
        Text("↺", style = MaterialTheme.typography.headlineSmall, color = ink, modifier = Modifier.clip(CircleShape).clickable(onClick = onReset).padding(10.dp))
        Text("✕", style = MaterialTheme.typography.titleLarge, color = ink, modifier = Modifier.clip(CircleShape).clickable(onClick = onDismiss).padding(10.dp))
      }

      Label("PRESETS", muted)
      androidx.compose.foundation.lazy.LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        items(com.example.ui.MUSIC_PRESETS.size) { i ->
          val p = com.example.ui.MUSIC_PRESETS[i]
          val on = p.name in state.modes
          Column(
            modifier =
              Modifier.clip(RoundedCornerShape(22.dp))
                .background(if (on) ink else card)
                .androidx_border(if (on) ink else line, 22)
                .clickable { onToggleMode(p.name) }
                .padding(horizontal = 18.dp, vertical = 14.dp)
          ) {
            Text("${p.name} ${p.emoji}", style = MaterialTheme.typography.titleMedium, color = if (on) Color(0xFF231E17) else ink)
            Text(p.blurb, style = MaterialTheme.typography.bodySmall, color = if (on) Color(0xFF5A5045) else muted)
          }
        }
      }

      Label("FINE-TUNING", muted)
      Column(modifier = Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StudioSlider("Playback speed", "%.2fx".format(state.tempo), state.tempo, 0.5f..1.5f, onTempo, ink, muted, card, line)
        StudioSlider("Pitch", "%.2fx".format(state.pitch), state.pitch, 0.5f..1.5f, onPitch, ink, muted, card, line)
        StudioSlider("Reverb space", pct(state.reverb), state.reverb, 0f..1f, onReverb, ink, muted, card, line)
        StudioSlider("Lo-fi warmth (muffled, next-door)", pct(state.warmth), state.warmth, 0f..1f, onWarmth, ink, muted, card, line)
        StudioSlider("Bass", pct(state.bass), state.bass, 0f..1f, onBass, ink, muted, card, line)
        StudioSlider("Width (8D)", pct(state.spatial), state.spatial, 0f..1f, onSpatial, ink, muted, card, line)
        StudioSlider("Rain", pct(state.rain), state.rain, 0f..1f, onRain, ink, muted, card, line)
        StudioSlider("Rain and crackle volume", pct(state.ambience), state.ambience, 0f..1f, onAmbience, ink, muted, card, line)
      }
    }
  }
}

private fun pct(v: Float) = if (v < 0.01f) "Off" else "${(v * 100).toInt()}%"

@Composable
private fun Label(text: String, color: Color) {
  Text(
    text,
    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = androidx.compose.ui.unit.TextUnit(1.5f, androidx.compose.ui.unit.TextUnitType.Sp)),
    color = color,
    modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
  )
}

@Composable
private fun StudioSlider(
  title: String,
  value: String,
  v: Float,
  range: ClosedFloatingPointRange<Float>,
  onChange: (Float) -> Unit,
  ink: Color,
  muted: Color,
  card: Color,
  line: Color
) {
  Column(
    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(card).androidx_border(line, 24).padding(horizontal = 18.dp, vertical = 12.dp)
  ) {
    Row {
      Text(title, style = MaterialTheme.typography.titleMedium, color = ink, modifier = Modifier.weight(1f))
      Text(value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = ink)
    }
    Slider(
      value = v,
      onValueChange = onChange,
      valueRange = range,
      colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = ink, activeTrackColor = ink, inactiveTrackColor = line)
    )
  }
}

private fun Modifier.androidx_border(c: Color, r: Int = 100): Modifier =
  this.border(1.dp, c, RoundedCornerShape(r.dp))

private val NAME_COLORS =
  listOf(Color(0xFFFFD166), Color(0xFF7BDFF2), Color(0xFFFF8FAB), Color(0xFFB8F2A0), Color(0xFFCDB4FF), Color(0xFFFFB37A))

/** Live-stream style chat: the newest messages float over the bottom-left of the video, then fade. */
@Composable
fun TogetherChatOverlay(room: TogetherRoom, modifier: Modifier = Modifier) {
  val now by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
    while (true) {
      kotlinx.coroutines.delay(1000)
      value = System.currentTimeMillis()
    }
  }
  val recent = room.chat.takeLast(4).filter { now - it.at < 12_000L }
  Column(modifier = modifier.fillMaxWidth(0.78f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
    recent.forEach { c ->
      val age = (now - c.at).coerceAtLeast(0L)
      val fade = if (age > 9_000L) (1f - (age - 9_000L) / 3_000f).coerceIn(0f, 1f) else 1f
      val tint = NAME_COLORS[kotlin.math.abs(c.from.hashCode()) % NAME_COLORS.size]
      Row(
        modifier =
          Modifier
            .graphicsLayer { alpha = fade }
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.32f))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
          Text(c.name.take(1).uppercase(), color = Color.Black, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
        }
        Spacer(Modifier.width(7.dp))
        Text(
          text =
            androidx.compose.ui.text.buildAnnotatedString {
              pushStyle(androidx.compose.ui.text.SpanStyle(color = tint, fontWeight = FontWeight.Bold))
              append(c.name)
              pop()
              append("  ")
              append(c.text)
            },
          color = Color.White,
          style = MaterialTheme.typography.bodyMedium,
          maxLines = 2
        )
      }
    }
  }
}

/** One reaction becomes a shower: many of the same emoji rise from the bottom and flow out past the top. */
@Composable
fun ReactionRain(emoji: String, stamp: Long, onDone: () -> Unit, modifier: Modifier = Modifier) {
  data class Bit(val x: Float, val delay: Float, val dur: Float, val size: Float, val sway: Float, val phase: Float)
  val bits =
    remember(stamp) {
      val r = java.util.Random(stamp)
      List(34) { Bit(r.nextFloat(), r.nextFloat() * 1.9f, 2.0f + r.nextFloat() * 1.5f, 26f + r.nextFloat() * 34f, 14f + r.nextFloat() * 30f, r.nextFloat() * 6.28f) }
    }
  val clock = remember(stamp) { androidx.compose.animation.core.Animatable(0f) }
  LaunchedEffect(stamp) {
    clock.animateTo(5.6f, androidx.compose.animation.core.tween(5600, easing = androidx.compose.animation.core.LinearEasing))
    onDone()
  }
  androidx.compose.foundation.layout.BoxWithConstraints(modifier = modifier) {
    val w = maxWidth
    val h = maxHeight
    bits.forEach { b ->
      Text(
        emoji,
        fontSize = androidx.compose.ui.unit.TextUnit(b.size, androidx.compose.ui.unit.TextUnitType.Sp),
        modifier =
          Modifier.graphicsLayer {
            val p = ((clock.value - b.delay) / b.dur).coerceIn(0f, 1f)
            // ease out so they shoot up and then float
            val e = 1f - (1f - p) * (1f - p)
            translationX = w.toPx() * b.x * 0.9f + b.sway * density * kotlin.math.sin(p * 7f + b.phase)
            translationY = h.toPx() * (1f - e * 1.15f)
            val pop = kotlin.math.min(1f, p * 8f)
            scaleX = pop
            scaleY = pop
            rotationZ = 18f * kotlin.math.sin(p * 5f + b.phase)
            alpha = if (p <= 0f || p >= 1f) 0f else 1f
          }
      )
    }
  }
}
