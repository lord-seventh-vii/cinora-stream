package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * A little play-button blob that hops, squishes when it lands and blinks, with three dots
 * bouncing underneath. Shown while things load, instead of loading text.
 */
@Composable
fun CuteLoader(modifier: Modifier = Modifier) {
  val colors = MaterialTheme.colorScheme
  val t = rememberInfiniteTransition(label = "cuteLoader")
  val hop by t.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "hop")
  val blink by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2600), RepeatMode.Restart), label = "blink")
  val dots by t.animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Restart), label = "dots")

  // Up and down in a smooth arc; squish while touching the ground.
  val height = kotlin.math.sin(hop * Math.PI).toFloat()
  val squish = if (height < 0.15f) 1f - (0.15f - height) * 1.6f else 1f
  Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.size(width = 84.dp, height = 84.dp), contentAlignment = Alignment.BottomCenter) {
      Canvas(
        Modifier.size(62.dp).graphicsLayer {
          translationY = -height * 22.dp.toPx()
          scaleY = squish
          scaleX = 2f - squish
          transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
        }
      ) {
        val w = size.width
        val h = size.height
        // Body: a soft rounded screen.
        drawRoundRect(colors.primary, cornerRadius = CornerRadius(w * 0.3f, w * 0.3f))
        // Eyes (blink now and then).
        val eyeH = if (blink > 0.94f) h * 0.03f else h * 0.12f
        listOf(0.34f, 0.66f).forEach { x ->
          drawRoundRect(
            Color.White,
            topLeft = Offset(w * x - w * 0.05f, h * 0.30f - eyeH / 2),
            size = Size(w * 0.10f, eyeH),
            cornerRadius = CornerRadius(w * 0.05f, w * 0.05f)
          )
        }
        // A tiny play-triangle smile.
        val p =
          Path().apply {
            moveTo(w * 0.44f, h * 0.52f)
            lineTo(w * 0.62f, h * 0.62f)
            lineTo(w * 0.44f, h * 0.72f)
            close()
          }
        drawPath(p, Color.White)
      }
    }
    // Its shadow shrinks as it jumps.
    Canvas(Modifier.size(width = 60.dp, height = 8.dp)) {
      val k = 1f - height * 0.45f
      drawOval(
        colors.onSurface.copy(alpha = 0.12f * k),
        topLeft = Offset(size.width * (1 - k) / 2, 0f),
        size = Size(size.width * k, size.height)
      )
    }
    Spacer(Modifier.height(14.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
      repeat(3) { i ->
        val phase = ((dots - i * 0.18f) % 1f + 1f) % 1f
        val up = kotlin.math.max(0f, kotlin.math.sin(phase * Math.PI * 2).toFloat())
        Canvas(Modifier.size(8.dp).graphicsLayer { translationY = -up * 6.dp.toPx() }) {
          drawCircle(colors.primary.copy(alpha = 0.45f + 0.55f * up))
        }
      }
    }
  }
}
