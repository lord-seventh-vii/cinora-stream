package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.common.text.CueGroup
import com.example.core.SubStyle

/** Subtitles as a frosted glass pill: the current line, softly faded in when it changes. */
@Composable
fun GlassSubtitles(player: Player?, style: SubStyle.Style, fullscreen: Boolean, modifier: Modifier = Modifier) {
  var line by remember { mutableStateOf("") }
  DisposableEffect(player) {
    val p = player ?: return@DisposableEffect onDispose { }
    line = p.currentCues.cues.joinToString("\n") { it.text?.toString().orEmpty() }.trim()
    val l = object : Player.Listener {
      override fun onCues(cueGroup: CueGroup) {
        line = cueGroup.cues.joinToString("\n") { it.text?.toString().orEmpty() }.trim()
      }
    }
    p.addListener(l)
    onDispose { p.removeListener(l) }
  }
  val k = SubStyle.scale(style)
  Box(modifier.padding(horizontal = 24.dp), contentAlignment = Alignment.BottomCenter) {
    Box(Modifier.fillMaxWidth().fillMaxHeight(1f - style.raise / 100f), contentAlignment = Alignment.BottomCenter) {
      AnimatedContent(
        targetState = line,
        transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.96f)) togetherWith fadeOut() },
        label = "glassSub"
      ) { text ->
        if (text.isNotBlank()) {
          val shape = RoundedCornerShape(22.dp)
          Text(
            text,
            color = SubStyle.textColor(style),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium.copy(
              fontSize = (if (fullscreen) 19f else 15f).times(k).sp,
              fontWeight = if (style.bold) FontWeight.Bold else FontWeight.Medium
            ),
            modifier = Modifier
              .clip(shape)
              .background(Color.Black.copy(alpha = 0.42f))
              .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent)))
              .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0.06f))), shape)
              .padding(horizontal = 16.dp, vertical = 8.dp)
          )
        }
      }
    }
  }
}
