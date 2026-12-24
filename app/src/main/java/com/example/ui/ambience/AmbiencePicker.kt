package com.example.ui.ambience

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

data class AmbienceSettings(
  val choice: String = "None",
  val blur: Float = 4f,
  val opacity: Float = 0.55f,
  val speed: Float = 1f,
  val pauseOnSaver: Boolean = true,
  val followMusic: Boolean = true,
  val customUri: String? = null,
  val customIsPhoto: Boolean = false
)

/** Pick an ambience with live previews, and tune blur, see-through and speed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmbiencePickerSheet(
  settings: AmbienceSettings,
  onChoose: (String) -> Unit,
  onBlur: (Float) -> Unit,
  onOpacity: (Float) -> Unit,
  onSpeed: (Float) -> Unit,
  onPauseOnSaver: (Boolean) -> Unit,
  onFollowMusic: (Boolean) -> Unit,
  onPickCustom: () -> Unit = {},
  onDismiss: () -> Unit
) {
  val colors = MaterialTheme.colorScheme
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    LazyVerticalGrid(
      columns = GridCells.Fixed(3),
      modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      item(span = { GridItemSpan(3) }) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Ambience", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
          Text(
            "A moving scene behind the area under the video. Hidden in full screen. \"Real\" scenes are filmed; the rest are drawn.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
          )
          Text(
            "Change your own video or photo",
            style = MaterialTheme.typography.labelLarge,
            color = colors.primary,
            modifier = Modifier.clickable(onClick = onPickCustom).padding(vertical = 6.dp)
          )
        }
      }
      val groups =
        listOf(
          "Real" to AMBIENCE_CHOICES.filter { it == "None" || it in REAL_AMBIENCES || it == CUSTOM_AMBIENCE },
          "Smart" to listOf("Auto (time of day)", "Surprise me", "Smart (from video)"),
          "Animated" to AMBIENCE_CHOICES.filter { it !in REAL_AMBIENCES && it != CUSTOM_AMBIENCE && it != "None" && it !in listOf("Auto (time of day)", "Surprise me", "Smart (from video)") }
        ) + listOfNotNull(
          // Ambiences from downloaded packs (1.3).
          com.example.core.packs.Packs.ambienceStyles().map { it.first }.takeIf { it.isNotEmpty() }?.let { "From packs" to it }
        )
      groups.forEach { (title, names) ->
      item(span = { GridItemSpan(3) }, key = "group_" + title) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
      }
      items(names, key = { it }) { name ->
        val selected = name == settings.choice
        val preview = resolveAmbience(name, null, emptySet())
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .aspectRatio(0.8f)
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.verticalGradient(listOf(colors.surfaceVariant, colors.surface)))
                .border(if (selected) 3.dp else 0.dp, if (selected) colors.primary else Color.Transparent, RoundedCornerShape(16.dp))
                .clickable { if (name == CUSTOM_AMBIENCE && settings.customUri == null) onPickCustom() else onChoose(name) },
            contentAlignment = Alignment.Center
          ) {
            when {
              preview == "None" -> Text("Off", style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant)
              preview == CUSTOM_AMBIENCE && settings.customUri == null ->
                Text("+ Choose", style = MaterialTheme.typography.titleMedium, color = colors.primary)
              else ->
                AmbienceScene(
                  scene = preview,
                  modifier = Modifier.fillMaxSize(),
                  speed = settings.speed,
                  customUri = settings.customUri,
                  customIsPhoto = settings.customIsPhoto,
                  stillPreview = true
                )
            }
          }
          Text(
            com.example.core.packs.Packs.nameOf(name) ?: name,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal),
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.padding(top = 4.dp)
          )
        }
      }
      }
      item(span = { GridItemSpan(3) }) {
        Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          SliderRow("Blur", "${settings.blur.toInt()}", settings.blur, 0f..20f, onBlur)
          SliderRow("See-through", "${(settings.opacity * 100).toInt()}%", settings.opacity, 0.1f..1f, onOpacity)
          SliderRow("Animation speed", "%.1fx".format(settings.speed), settings.speed, 0.25f..2f, onSpeed)
          SwitchRow("Follow Music modes", "Rainy mood or Lo-fi switches to Rain", settings.followMusic, onFollowMusic)
          SwitchRow("Rest on Battery Saver", "Freeze the scene when the battery is low", settings.pauseOnSaver, onPauseOnSaver)
          Box(Modifier.height(8.dp))
        }
      }
    }
  }
}

@Composable
private fun SliderRow(label: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
  Column {
    Row {
      Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
      Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Slider(value = v, onValueChange = onChange, valueRange = range)
  }
}

@Composable
private fun SwitchRow(title: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) {
  Row(modifier = Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(modifier = Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleSmall)
      Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(checked = on, onCheckedChange = onChange)
  }
}
