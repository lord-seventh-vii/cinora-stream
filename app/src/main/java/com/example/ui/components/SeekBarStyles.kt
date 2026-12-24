package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Seek-bar looks, picked in Settings → Appearance → Player slider. Each style draws the track,
 * the played part and the thumb; SponsorBlock colours and chapter gaps are drawn in between by the player.
 */
object SeekStyles {
  val all =
    listOf(
      "Classic", "Capsule", "Material", "Wavy", "Squiggly", "Slim", "Neon Glow", "Gradient Flow",
      "Star Cosmic", "Liquid Lava", "Audio Visualizer", "Retro Dot Matrix", "Vinyl Groove", "Cyber Beam"
    ) + SeekRiders.names
  /** Styles that move on their own, so they need a clock. */
  val animated = setOf("Wavy", "Squiggly", "Neon Glow", "Gradient Flow", "Star Cosmic", "Liquid Lava", "Audio Visualizer", "Vinyl Groove", "Cyber Beam") + SeekRiders.names
}

private val Red = Color(0xFFFF0033)
private val Cyan = Color(0xFF38BDF8)
private val Pink = Color(0xFFFF2BD6)
private val Violet = Color(0xFF8B5CF6)
private val Lava1 = Color(0xFFFFB020)
private val Lava2 = Color(0xFFFF3D00)
private val Matrix = Color(0xFF39FF14)
private val Amber = Color(0xFFFFB347)

/** A 0..1 clock for the moving styles (stays at 0 for still ones, so they cost nothing). */
@Composable
fun rememberSeekClock(style: String): State<Float> {
  if (style !in SeekStyles.animated && !style.startsWith("pack:")) return remember { mutableFloatStateOf(0f) }
  val t = rememberInfiniteTransition(label = "seekClock")
  return t.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "seekT")
}

/** Track and played part. [cy] is the bar's centre line, [h] its normal thickness. */
fun DrawScope.drawSeekTrack(style: String, fraction: Float, cy: Float, h: Float, t: Float, dragging: Boolean) {
  val w = size.width
  val px = w * fraction.coerceIn(0f, 1f)
  val dp = density
  val phase = t * 2f * PI.toFloat()
  if (style in SeekRiders.names) { drawRiderTrack(style, fraction, cy, h, t, dragging); return }
  // Seek-bar looks from downloaded packs (1.3).
  if (style.startsWith("pack:")) { com.example.core.packs.Packs.seek(style)?.let { drawPackSeekTrack(it, fraction, cy, h, t, dragging); return } }
  when (style) {
    "Capsule" -> {
      val th = h * 1.9f
      drawRoundRect(Color.White.copy(alpha = 0.25f), Offset(0f, cy - th / 2), Size(w, th), CornerRadius(th / 2))
      if (px > 0f) drawRoundRect(Brush.horizontalGradient(listOf(Color.White, Cyan), 0f, px.coerceAtLeast(1f)), Offset(0f, cy - th / 2), Size(px, th), CornerRadius(th / 2))
    }
    "Material" -> {
      val th = h * 1.5f
      val gap = 6f * dp
      if (px > 0f) drawRoundRect(Cyan, Offset(0f, cy - th / 2), Size((px - gap).coerceAtLeast(0f), th), CornerRadius(th / 2))
      val restStart = (px + gap).coerceAtMost(w)
      drawRoundRect(Cyan.copy(alpha = 0.3f), Offset(restStart, cy - th / 2), Size((w - restStart).coerceAtLeast(0f), th), CornerRadius(th / 2))
      drawCircle(Cyan, 2f * dp, Offset(w - 3f * dp, cy))
    }
    "Wavy", "Squiggly" -> {
      val squig = style == "Squiggly"
      val amp = (if (squig) 2.2f else 3.2f) * dp
      val len = (if (squig) 10f else 20f) * dp
      drawLine(Color.White.copy(alpha = 0.28f), Offset(px, cy), Offset(w, cy), strokeWidth = h * 0.8f, cap = StrokeCap.Round)
      if (px > 2f) {
        val path = Path()
        var x = 0f
        path.moveTo(0f, cy)
        while (x <= px) {
          // The wave calms down near the thumb so it meets the straight track neatly.
          val fade = ((px - x) / (12f * dp)).coerceIn(0f, 1f)
          path.lineTo(x, cy + sin(x / len * 2f * PI.toFloat() - phase * (if (squig) 2f else 1f)) * amp * fade)
          x += 2f
        }
        drawPath(path, if (squig) Color.White else Cyan, style = Stroke(width = h * (if (squig) 1.1f else 1f), cap = StrokeCap.Round))
      }
    }
    "Slim" -> {
      val th = if (dragging) h else 1.6f * dp
      drawRect(Color.White.copy(alpha = 0.22f), Offset(0f, cy - th / 2), Size(w, th))
      drawRect(Color.White, Offset(0f, cy - th / 2), Size(px, th))
    }
    "Neon Glow" -> {
      val pulse = 0.75f + 0.25f * sin(phase)
      drawLine(Pink.copy(alpha = 0.15f), Offset(0f, cy), Offset(w, cy), strokeWidth = h, cap = StrokeCap.Round)
      if (px > 0f) {
        drawLine(Pink.copy(alpha = 0.10f * pulse), Offset(0f, cy), Offset(px, cy), strokeWidth = h * 5f, cap = StrokeCap.Round)
        drawLine(Pink.copy(alpha = 0.25f * pulse), Offset(0f, cy), Offset(px, cy), strokeWidth = h * 2.6f, cap = StrokeCap.Round)
        drawLine(Color.White, Offset(0f, cy), Offset(px, cy), strokeWidth = h * 0.7f, cap = StrokeCap.Round)
      }
    }
    "Gradient Flow" -> {
      val th = h * 1.3f
      drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(0f, cy - th / 2), Size(w, th), CornerRadius(th / 2))
      if (px > 0f) {
        val shift = t * 200f * dp
        drawRoundRect(
          Brush.linearGradient(listOf(Cyan, Violet, Pink, Cyan), Offset(-200f * dp + shift, 0f), Offset(shift, 0f), androidx.compose.ui.graphics.TileMode.Repeated),
          Offset(0f, cy - th / 2), Size(px, th), CornerRadius(th / 2)
        )
      }
    }
    "Star Cosmic" -> {
      val th = h * 1.6f
      drawRoundRect(Color(0xFF1E1B4B).copy(alpha = 0.7f), Offset(0f, cy - th / 2), Size(w, th), CornerRadius(th / 2))
      if (px > 0f) drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF3B0764), Violet, Color(0xFF60A5FA)), 0f, px.coerceAtLeast(1f)), Offset(0f, cy - th / 2), Size(px, th), CornerRadius(th / 2))
      // Twinkling stars across the whole bar, brighter inside the played part.
      var i = 0
      var x = 5f * dp
      while (x < w) {
        val tw = 0.5f + 0.5f * sin(phase * 2f + i * 1.7f)
        val inPlayed = x < px
        drawCircle(Color.White.copy(alpha = (if (inPlayed) 0.95f else 0.35f) * tw), (if (i % 3 == 0) 1.3f else 0.8f) * dp, Offset(x, cy + ((i * 37 % 7) - 3) * 0.6f * dp))
        x += (9 + (i * 13 % 7)) * dp
        i++
      }
    }
    "Liquid Lava" -> {
      val th = h * 1.6f
      drawRoundRect(Color(0xFF3A1200).copy(alpha = 0.55f), Offset(0f, cy - th / 2), Size(w, th), CornerRadius(th / 2))
      if (px > 0f) {
        drawRoundRect(Brush.horizontalGradient(listOf(Lava1, Lava2), 0f, px.coerceAtLeast(1f)), Offset(0f, cy - th / 2), Size(px, th), CornerRadius(th / 2))
        // Bubbles rising and popping along the molten part.
        var i = 0
        var x = 4f * dp
        while (x < px) {
          val b = (sin(phase + i * 1.3f) + 1f) / 2f
          drawCircle(Lava1.copy(alpha = 0.85f), (0.8f + 1.6f * b) * dp, Offset(x, cy - th / 2 - b * 2.5f * dp))
          x += 11f * dp
          i++
        }
      }
    }
    "Audio Visualizer" -> {
      val step = 4f * dp
      var i = 0
      var x = 1.5f * dp
      while (x < w) {
        val n = (sin(i * 12.9898f) * 43758.547f).let { it - kotlin.math.floor(it) }
        val amp = 0.35f + 0.65f * abs(sin(phase * (1.5f + n) + i * 0.7f))
        val bh = (2f + 9f * n * amp) * dp
        drawLine(if (x <= px) Cyan else Color.White.copy(alpha = 0.3f), Offset(x, cy + 1.5f * dp), Offset(x, cy + 1.5f * dp - bh), strokeWidth = 2.2f * dp, cap = StrokeCap.Round)
        x += step
        i++
      }
    }
    "Retro Dot Matrix" -> {
      val step = 5f * dp
      var x = step / 2
      while (x < w) {
        val on = x <= px
        drawCircle(if (on) Matrix else Matrix.copy(alpha = 0.18f), 1.6f * dp, Offset(x, cy))
        if (on) drawCircle(Matrix.copy(alpha = 0.18f), 3f * dp, Offset(x, cy))
        x += step
      }
    }
    "Vinyl Groove" -> {
      val th = h * 1.7f
      drawRoundRect(Color(0xFF1A1A1A).copy(alpha = 0.8f), Offset(0f, cy - th / 2), Size(w, th), CornerRadius(th / 2))
      drawLine(Color.White.copy(alpha = 0.10f), Offset(0f, cy - th / 4), Offset(w, cy - th / 4), strokeWidth = 0.6f * dp)
      drawLine(Color.White.copy(alpha = 0.10f), Offset(0f, cy + th / 4), Offset(w, cy + th / 4), strokeWidth = 0.6f * dp)
      if (px > 0f) drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF8B5A2B), Amber), 0f, px.coerceAtLeast(1f)), Offset(0f, cy - th / 2), Size(px, th), CornerRadius(th / 2))
    }
    "Cyber Beam" -> {
      drawLine(Cyan.copy(alpha = 0.18f), Offset(0f, cy), Offset(w, cy), strokeWidth = h)
      if (px > 0f) {
        drawLine(Cyan.copy(alpha = 0.22f), Offset(0f, cy), Offset(px, cy), strokeWidth = h * 3f)
        drawLine(Cyan, Offset(0f, cy), Offset(px, cy), strokeWidth = h)
        // A bright pulse scans along the played part.
        val sx = px * t
        drawLine(
          Brush.horizontalGradient(listOf(Color.Transparent, Color.White, Color.Transparent), sx - 24f * dp, sx + 24f * dp),
          Offset((sx - 24f * dp).coerceAtLeast(0f), cy), Offset((sx + 24f * dp).coerceAtMost(px), cy), strokeWidth = h * 1.4f
        )
      }
      // Tick marks every 10%.
      for (k in 1..9) drawLine(Cyan.copy(alpha = 0.5f), Offset(w * k / 10f, cy - h * 1.6f), Offset(w * k / 10f, cy - h * 0.9f), strokeWidth = 1f * dp)
    }
    else -> { // Classic
      drawRect(Color.White.copy(alpha = 0.28f), Offset(0f, cy - h / 2), Size(w, h))
      if (px > 0f) drawRect(Red, Offset(0f, cy - h / 2), Size(px, h))
    }
  }
}

/** The thumb at [x]. Big while dragging. */
fun DrawScope.drawSeekThumb(style: String, x: Float, cy: Float, dragging: Boolean, t: Float) {
  val dp = density
  val big = if (dragging) 1.35f else 1f
  val phase = t * 2f * PI.toFloat()
  if (style in SeekRiders.names) { drawRider(style, x, cy, dragging, t); return }
  if (style.startsWith("pack:")) { com.example.core.packs.Packs.seek(style)?.let { drawPackSeekThumb(it, x, cy, dragging, t); return } }
  when (style) {
    "Capsule" -> drawRoundRect(Color.White, Offset(x - 3f * dp * big, cy - 9f * dp * big), Size(6f * dp * big, 18f * dp * big), CornerRadius(3f * dp * big))
    "Material" -> drawRoundRect(Cyan, Offset(x - 2f * dp, cy - 9f * dp * big), Size(4f * dp, 18f * dp * big), CornerRadius(2f * dp))
    "Squiggly" -> drawRoundRect(Color.White, Offset(x - 2.5f * dp, cy - 8f * dp * big), Size(5f * dp, 16f * dp * big), CornerRadius(2.5f * dp))
    "Wavy" -> drawCircle(Cyan, 6.5f * dp * big, Offset(x, cy))
    "Slim" -> drawCircle(Color.White, (if (dragging) 7f else 3.5f) * dp, Offset(x, cy))
    "Neon Glow" -> {
      drawCircle(Pink.copy(alpha = 0.25f), 12f * dp * big, Offset(x, cy))
      drawCircle(Pink, 6.5f * dp * big, Offset(x, cy))
      drawCircle(Color.White, 3f * dp * big, Offset(x, cy))
    }
    "Gradient Flow" -> {
      drawCircle(Color.White, 7f * dp * big, Offset(x, cy))
      drawCircle(Violet, 3f * dp * big, Offset(x, cy))
    }
    "Star Cosmic" -> {
      val r = 8f * dp * big
      val p = Path()
      for (k in 0 until 8) {
        val a = k * PI.toFloat() / 4f - PI.toFloat() / 2f + phase * 0.15f
        val rr = if (k % 2 == 0) r else r * 0.38f
        val px = x + kotlin.math.cos(a) * rr
        val py = cy + sin(a) * rr
        if (k == 0) p.moveTo(px, py) else p.lineTo(px, py)
      }
      p.close()
      drawCircle(Color(0xFFFDE68A).copy(alpha = 0.25f), r * 1.4f, Offset(x, cy))
      drawPath(p, Color(0xFFFDE68A))
    }
    "Liquid Lava" -> {
      drawCircle(Lava2.copy(alpha = 0.3f), 11f * dp * big, Offset(x, cy))
      drawCircle(Brush.radialGradient(listOf(Lava1, Lava2), Offset(x, cy), 7f * dp * big), 7f * dp * big, Offset(x, cy))
    }
    "Audio Visualizer" -> drawLine(Color.White, Offset(x, cy - 9f * dp), Offset(x, cy + 3f * dp), strokeWidth = 2.5f * dp * big, cap = StrokeCap.Round)
    "Retro Dot Matrix" -> drawRect(Matrix, Offset(x - 4f * dp * big, cy - 4f * dp * big), Size(8f * dp * big, 8f * dp * big))
    "Vinyl Groove" -> {
      val r = 8.5f * dp * big
      drawCircle(Color(0xFF111111), r, Offset(x, cy))
      drawCircle(Color.White.copy(alpha = 0.15f), r * 0.75f, Offset(x, cy), style = Stroke(0.6f * dp))
      drawCircle(Amber, r * 0.38f, Offset(x, cy))
      rotate(t * 360f, Offset(x, cy)) { drawLine(Color.White.copy(alpha = 0.6f), Offset(x, cy - r * 0.9f), Offset(x, cy - r * 0.45f), strokeWidth = 1f * dp) }
    }
    "Cyber Beam" -> {
      val r = 7f * dp * big
      val p = Path().apply { moveTo(x, cy - r); lineTo(x + r, cy); lineTo(x, cy + r); lineTo(x - r, cy); close() }
      drawCircle(Cyan.copy(alpha = 0.25f), r * 1.5f, Offset(x, cy))
      drawPath(p, Cyan)
      drawPath(p, Color.White, style = Stroke(1f * dp))
    }
    else -> drawCircle(Red, (if (dragging) 8.5f else 6f) * dp, Offset(x, cy))
  }
}

/** A small live preview of a slider style, for Settings. */
@Composable
fun SeekStylePreview(style: String, modifier: Modifier = Modifier) {
  val clock = rememberSeekClock(style)
  val rider = style in SeekRiders.names
  // Riders travel along the preview so you can see them move.
  val trip = rememberInfiniteTransition(label = "trip")
  val travel = trip.animateFloat(0.08f, 0.92f, infiniteRepeatable(tween(7000, easing = LinearEasing), RepeatMode.Restart), label = "travel")
  Canvas(modifier.fillMaxWidth().height(if (rider) 40.dp else 28.dp)) {
    val t = clock.value
    val cy = if (rider) size.height * 0.75f else size.height / 2f
    val h = 3.5f * density
    val f = if (rider) travel.value else 0.62f
    drawSeekTrack(style, f, cy, h, t, dragging = false)
    drawSeekThumb(style, size.width * f, cy, dragging = false, t = t)
  }
}
