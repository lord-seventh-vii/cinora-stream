package com.example.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Seek-bar styles where a little character travels along the bar as the video plays.
 * Wheels roll with the distance travelled, so they stop when the video is paused.
 */
object SeekRiders {
  val names = listOf("Race Car", "Ninja", "Motorbike", "Rocket", "Steam Train", "Surfer", "Paper Plane")
}

private const val TAU = (2 * PI).toFloat()

/** Track and played part for the rider styles. */
fun DrawScope.drawRiderTrack(style: String, fraction: Float, cy: Float, h: Float, t: Float, dragging: Boolean) {
  val w = size.width
  val px = w * fraction.coerceIn(0f, 1f)
  val dp = density
  val th = if (dragging) h * 1.4f else h
  val rest = Color.White.copy(alpha = 0.28f)
  when (style) {
    "Race Car" -> {
      // Asphalt with moving lane dashes on the played part.
      drawLine(rest, Offset(px, cy), Offset(w, cy), th, StrokeCap.Round)
      drawLine(Color(0xFF2B2F36), Offset(0f, cy), Offset(px, cy), th * 1.9f, StrokeCap.Round)
      drawLine(
        Color.White.copy(alpha = 0.85f), Offset(0f, cy), Offset(px, cy), th * 0.35f,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6 * dp, 6 * dp), -t * 12 * dp * 4)
      )
      drawLine(Color(0xFFE11D2E), Offset(0f, cy + th), Offset(px, cy + th), th * 0.35f)
    }
    "Ninja" -> {
      drawLine(rest, Offset(px, cy), Offset(w, cy), th, StrokeCap.Round)
      drawLine(Brush.horizontalGradient(listOf(Color(0xFF312E81), Color(0xFFDC2626)), 0f, px.coerceAtLeast(1f)), Offset(0f, cy), Offset(px, cy), th, StrokeCap.Round)
      // Speed lines behind the ninja.
      for (k in 0 until 3) {
        val len = (10 + 6 * k) * dp
        val y = cy - (5 + 4 * k) * dp
        val a = 0.5f - 0.12f * k
        drawLine(Color.White.copy(alpha = a), Offset(px - 10 * dp - len, y), Offset(px - 10 * dp, y), 1.2f * dp, StrokeCap.Round)
      }
    }
    "Motorbike" -> {
      drawLine(rest, Offset(px, cy), Offset(w, cy), th, StrokeCap.Round)
      drawLine(Color(0xFFF59E0B), Offset(0f, cy), Offset(px, cy), th, StrokeCap.Round)
      // Dust kicked up behind the back wheel.
      for (k in 0 until 5) {
        val p = (t * 2f + k / 5f) % 1f
        drawCircle(Color(0xFFD6B98C).copy(alpha = 0.55f * (1f - p)), (1.2f + 2.5f * p) * dp, Offset(px - 12 * dp - p * 14 * dp, cy - 2 * dp - p * 5 * dp))
      }
    }
    "Rocket" -> {
      drawLine(rest, Offset(px, cy), Offset(w, cy), th, StrokeCap.Round)
      drawLine(Brush.horizontalGradient(listOf(Color(0x00FF6A00), Color(0xFFFF6A00), Color(0xFFFFE066)), 0f, px.coerceAtLeast(1f)), Offset(0f, cy), Offset(px, cy), th * 1.3f, StrokeCap.Round)
      // Smoke puffs drifting off the trail.
      for (k in 0 until 6) {
        val p = (t + k / 6f) % 1f
        val x = px - 12 * dp - p * 40 * dp
        if (x > 0) drawCircle(Color.White.copy(alpha = 0.35f * (1f - p)), (1.5f + 3f * p) * dp, Offset(x, cy - p * 4 * dp + sin(k * 2f) * 2 * dp))
      }
    }
    "Steam Train" -> {
      // Rails with sleepers.
      drawLine(rest, Offset(px, cy), Offset(w, cy), th * 0.7f)
      var x = 0f
      while (x < px) { drawLine(Color(0xFF8B5A2B), Offset(x, cy - 2.5f * dp), Offset(x, cy + 2.5f * dp), 1.6f * dp); x += 6 * dp }
      drawLine(Color(0xFFC0C6CF), Offset(0f, cy - 1.2f * dp), Offset(px, cy - 1.2f * dp), 1f * dp)
      drawLine(Color(0xFFC0C6CF), Offset(0f, cy + 1.2f * dp), Offset(px, cy + 1.2f * dp), 1f * dp)
    }
    "Surfer" -> {
      drawLine(rest, Offset(px, cy), Offset(w, cy), th, StrokeCap.Round)
      // The played part is a rolling wave.
      val path = Path()
      var x = 0f
      path.moveTo(0f, cy)
      while (x <= px) {
        val amp = 2.6f * dp * (x / px.coerceAtLeast(1f))
        path.lineTo(x, cy + sin(x / (9 * dp) - t * TAU) * amp)
        x += 2f
      }
      drawPath(path, Brush.horizontalGradient(listOf(Color(0xFF0EA5E9), Color(0xFF67E8F9)), 0f, px.coerceAtLeast(1f)), style = Stroke(th * 1.2f, cap = StrokeCap.Round))
    }
    else -> { // Paper Plane
      drawLine(rest, Offset(px, cy), Offset(w, cy), th, StrokeCap.Round)
      drawLine(Color.White.copy(alpha = 0.9f), Offset(0f, cy), Offset(px, cy), th, StrokeCap.Round)
      // A dashed flight path looping behind the plane.
      val path = Path()
      val start = (px - 46 * dp).coerceAtLeast(0f)
      path.moveTo(start, cy - 3 * dp)
      var x = start
      while (x <= px - 8 * dp) { path.lineTo(x, cy - 7 * dp + sin((x - start) / (7 * dp)) * 3 * dp); x += 2f }
      drawPath(path, Color.White.copy(alpha = 0.6f), style = Stroke(1f * dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * dp, 3 * dp), -t * 24 * dp)))
    }
  }
}

/** The character at [x], standing on the bar at [cy]. Bigger while dragging. */
fun DrawScope.drawRider(style: String, x: Float, cy: Float, dragging: Boolean, t: Float) {
  val dp = density
  val big = if (dragging) 1.3f else 1f
  scale(big, Offset(x, cy)) {
    when (style) {
      "Race Car" -> raceCar(x, cy, dp, t)
      "Ninja" -> ninja(x, cy, dp, t)
      "Motorbike" -> motorbike(x, cy, dp, t, dragging)
      "Rocket" -> rocket(x, cy, dp, t)
      "Steam Train" -> train(x, cy, dp, t)
      "Surfer" -> surfer(x, cy, dp, t)
      else -> plane(x, cy, dp, t)
    }
  }
}

private fun DrawScope.wheel(c: Offset, r: Float, dp: Float, angle: Float, rim: Color = Color(0xFFD1D5DB)) {
  drawCircle(Color(0xFF111111), r, c)
  drawCircle(rim, r * 0.55f, c)
  for (k in 0 until 4) {
    val a = angle + k * PI.toFloat() / 2f
    drawLine(Color(0xFF111111), c, Offset(c.x + cos(a) * r * 0.55f, c.y + sin(a) * r * 0.55f), 0.8f * dp)
  }
}

private fun DrawScope.raceCar(x: Float, cy: Float, dp: Float, t: Float) {
  val base = cy - 3.2f * dp
  val roll = x / (3f * dp)
  // Exhaust puffs.
  for (k in 0 until 3) {
    val p = (t * 2f + k / 3f) % 1f
    drawCircle(Color(0xFF9CA3AF).copy(alpha = 0.5f * (1f - p)), (1f + 2f * p) * dp, Offset(x - 13 * dp - p * 9 * dp, base - 1 * dp - p * 3 * dp))
  }
  val body = Path().apply {
    moveTo(x - 12 * dp, base)
    lineTo(x - 12 * dp, base - 4 * dp)
    lineTo(x - 5 * dp, base - 5 * dp)
    lineTo(x - 2 * dp, base - 8.5f * dp)
    lineTo(x + 4 * dp, base - 8.5f * dp)
    lineTo(x + 7 * dp, base - 5 * dp)
    lineTo(x + 12.5f * dp, base - 3.5f * dp)
    lineTo(x + 12.5f * dp, base)
    close()
  }
  drawPath(body, Brush.verticalGradient(listOf(Color(0xFFFF4D4D), Color(0xFFB91C1C)), base - 9 * dp, base))
  // Window and racing stripe.
  val glass = Path().apply { moveTo(x - 1.2f * dp, base - 7.6f * dp); lineTo(x + 3.6f * dp, base - 7.6f * dp); lineTo(x + 5.6f * dp, base - 5.2f * dp); lineTo(x - 3.2f * dp, base - 5.2f * dp); close() }
  drawPath(glass, Color(0xFF93C5FD))
  drawLine(Color.White, Offset(x - 11 * dp, base - 2.6f * dp), Offset(x + 12 * dp, base - 2.6f * dp), 0.9f * dp)
  // Spoiler and headlight.
  drawLine(Color(0xFF7F1D1D), Offset(x - 12.5f * dp, base - 6.2f * dp), Offset(x - 9 * dp, base - 6.2f * dp), 1.2f * dp)
  drawCircle(Color(0xFFFDE68A), 0.9f * dp, Offset(x + 11.8f * dp, base - 2.4f * dp))
  wheel(Offset(x - 7 * dp, base), 3 * dp, dp, roll)
  wheel(Offset(x + 7.5f * dp, base), 3 * dp, dp, roll)
}

private fun DrawScope.ninja(x: Float, cy: Float, dp: Float, t: Float) {
  val run = sin(t * TAU * 3f)
  val ground = cy - 1.5f * dp
  val hip = Offset(x - 0.5f * dp, ground - 6 * dp - kotlin.math.abs(run) * 0.8f * dp)
  val neck = Offset(x + 1.5f * dp, hip.y - 6 * dp)
  val head = Offset(neck.x + 0.8f * dp, neck.y - 2.8f * dp)
  val ink = Color(0xFF111827)
  val rim = Color.White.copy(alpha = 0.85f)
  fun limb(a: Offset, b: Offset, c: Offset) {
    for ((col, wd) in listOf(rim to 3.4f, ink to 2f)) {
      drawLine(col, a, b, wd * dp, StrokeCap.Round)
      drawLine(col, b, c, wd * dp, StrokeCap.Round)
    }
  }
  // Legs and arms swing opposite each other.
  val l1 = Offset(hip.x + run * 3.5f * dp, hip.y + 3.2f * dp)
  val l2 = Offset(hip.x - run * 3.5f * dp, hip.y + 3.2f * dp)
  limb(hip, l1, Offset(l1.x + 1.5f * dp, ground))
  limb(hip, l2, Offset(l2.x - 1.5f * dp, ground - kotlin.math.abs(run) * 1.5f * dp))
  for ((col, wd) in listOf(rim to 3.6f, ink to 2.3f)) drawLine(col, hip, neck, wd * dp, StrokeCap.Round)
  limb(neck, Offset(neck.x - run * 3 * dp, neck.y + 2.5f * dp), Offset(neck.x - run * 4.5f * dp, neck.y + 4 * dp))
  limb(neck, Offset(neck.x + run * 3 * dp, neck.y + 2.5f * dp), Offset(neck.x + run * 4.5f * dp, neck.y + 1 * dp))
  drawCircle(rim, 3.1f * dp, head)
  drawCircle(ink, 2.4f * dp, head)
  // Eye slit and the red headband with tails flowing back.
  drawLine(Color.White, Offset(head.x - 0.2f * dp, head.y - 0.2f * dp), Offset(head.x + 2 * dp, head.y - 0.2f * dp), 0.7f * dp)
  drawLine(Color(0xFFEF4444), Offset(head.x - 2.4f * dp, head.y - 1.3f * dp), Offset(head.x + 2.2f * dp, head.y - 1.3f * dp), 1f * dp)
  val tail = Path().apply {
    moveTo(head.x - 2.4f * dp, head.y - 1.3f * dp)
    quadraticBezierTo(head.x - 5 * dp, head.y - 1 * dp + sin(t * TAU * 4) * 1.5f * dp, head.x - 8 * dp, head.y - 0.5f * dp + sin(t * TAU * 4 + 1) * 2f * dp)
  }
  drawPath(tail, Color(0xFFEF4444), style = Stroke(1f * dp, cap = StrokeCap.Round))
  // A spinning shuriken on its back.
  rotate(t * 720f, Offset(neck.x - 2.5f * dp, neck.y + 1 * dp)) {
    val c = Offset(neck.x - 2.5f * dp, neck.y + 1 * dp)
    for (k in 0 until 4) {
      val a = k * PI.toFloat() / 2f
      drawLine(Color(0xFFCBD5E1), c, Offset(c.x + cos(a) * 1.8f * dp, c.y + sin(a) * 1.8f * dp), 0.8f * dp)
    }
  }
}

private fun DrawScope.motorbike(x: Float, cy: Float, dp: Float, t: Float, wheelie: Boolean) {
  val base = cy - 3.4f * dp
  val roll = x / (3.4f * dp)
  val rear = Offset(x - 7 * dp, base)
  // A wheelie while you drag.
  rotate(if (wheelie) -16f else 0f, rear) {
    val front = Offset(x + 7.5f * dp, base)
    wheel(rear, 3.4f * dp, dp, roll, Color(0xFF9CA3AF))
    wheel(front, 3.4f * dp, dp, roll, Color(0xFF9CA3AF))
    // Frame, tank and seat.
    drawLine(Color(0xFF374151), rear, Offset(x, base - 3 * dp), 1.4f * dp, StrokeCap.Round)
    drawLine(Color(0xFF374151), Offset(x + 4.5f * dp, base - 6.5f * dp), front, 1.4f * dp, StrokeCap.Round)
    drawRoundRect(Color(0xFF2563EB), Offset(x - 3 * dp, base - 6.5f * dp), Size(8 * dp, 3.6f * dp), CornerRadius(1.8f * dp))
    drawRoundRect(Color(0xFF111827), Offset(x - 6.5f * dp, base - 5.4f * dp), Size(5 * dp, 1.6f * dp), CornerRadius(0.8f * dp))
    drawLine(Color(0xFF9CA3AF), Offset(x + 4.5f * dp, base - 6.5f * dp), Offset(x + 3.6f * dp, base - 9.5f * dp), 1f * dp, StrokeCap.Round)
    // Rider, leaning forward.
    val hip = Offset(x - 3.5f * dp, base - 6.4f * dp)
    val shoulder = Offset(x + 0.5f * dp, base - 11.5f * dp)
    drawLine(Color(0xFF1F2937), hip, shoulder, 2.4f * dp, StrokeCap.Round)
    drawLine(Color(0xFF1F2937), shoulder, Offset(x + 3.6f * dp, base - 9.5f * dp), 1.4f * dp, StrokeCap.Round)
    drawLine(Color(0xFF1F2937), hip, Offset(x + 0.5f * dp, base - 3.5f * dp), 1.6f * dp, StrokeCap.Round)
    drawCircle(Color(0xFFF59E0B), 2.5f * dp, Offset(shoulder.x + 1.3f * dp, shoulder.y - 2.3f * dp))
    drawLine(Color(0xFF111827), Offset(shoulder.x + 1.6f * dp, shoulder.y - 2.6f * dp), Offset(shoulder.x + 3.6f * dp, shoulder.y - 2.6f * dp), 1f * dp)
    drawCircle(Color(0xFFFDE68A), 0.9f * dp, Offset(front.x + 1.5f * dp, base - 6 * dp))
  }
}

private fun DrawScope.rocket(x: Float, cy: Float, dp: Float, t: Float) {
  val y = cy - 0.5f * dp + sin(t * TAU * 2) * 0.8f * dp
  val flame = 5 * dp + sin(t * TAU * 8) * 1.6f * dp
  val fl = Path().apply { moveTo(x - 7 * dp, y - 2.2f * dp); lineTo(x - 7 * dp - flame, y); lineTo(x - 7 * dp, y + 2.2f * dp); close() }
  drawPath(fl, Brush.horizontalGradient(listOf(Color(0x00FF3D00), Color(0xFFFF6A00), Color(0xFFFFE066)), x - 7 * dp - flame, x - 7 * dp))
  val body = Path().apply {
    moveTo(x - 7 * dp, y - 2.8f * dp); lineTo(x + 4 * dp, y - 2.8f * dp)
    quadraticBezierTo(x + 9 * dp, y - 2 * dp, x + 10 * dp, y)
    quadraticBezierTo(x + 9 * dp, y + 2 * dp, x + 4 * dp, y + 2.8f * dp)
    lineTo(x - 7 * dp, y + 2.8f * dp); close()
  }
  drawPath(body, Brush.verticalGradient(listOf(Color.White, Color(0xFFCBD5E1)), y - 3 * dp, y + 3 * dp))
  val finTop = Path().apply { moveTo(x - 7 * dp, y - 2.8f * dp); lineTo(x - 9 * dp, y - 5.5f * dp); lineTo(x - 3.5f * dp, y - 2.8f * dp); close() }
  val finBot = Path().apply { moveTo(x - 7 * dp, y + 2.8f * dp); lineTo(x - 9 * dp, y + 5.5f * dp); lineTo(x - 3.5f * dp, y + 2.8f * dp); close() }
  drawPath(finTop, Color(0xFFEF4444)); drawPath(finBot, Color(0xFFEF4444))
  drawCircle(Color(0xFF0EA5E9), 1.5f * dp, Offset(x + 3 * dp, y))
  drawCircle(Color.White, 1.5f * dp, Offset(x + 3 * dp, y), style = Stroke(0.6f * dp))
}

private fun DrawScope.train(x: Float, cy: Float, dp: Float, t: Float) {
  val base = cy - 2.6f * dp
  val roll = x / (2.4f * dp)
  // Smoke puffs rising from the chimney.
  for (k in 0 until 4) {
    val p = (t * 1.5f + k / 4f) % 1f
    drawCircle(Color(0xFFE5E7EB).copy(alpha = 0.7f * (1f - p)), (1.2f + 2.6f * p) * dp, Offset(x + 5 * dp - p * 9 * dp, base - 12 * dp - p * 7 * dp))
  }
  drawRoundRect(Color(0xFF1F2937), Offset(x - 2 * dp, base - 7 * dp), Size(10 * dp, 5 * dp), CornerRadius(2.5f * dp)) // boiler
  drawRect(Color(0xFFB91C1C), Offset(x - 9 * dp, base - 10 * dp), Size(7.5f * dp, 8 * dp)) // cab
  drawRect(Color(0xFF111827), Offset(x - 10 * dp, base - 11 * dp), Size(9.5f * dp, 1.5f * dp)) // roof
  drawRect(Color(0xFFFDE68A), Offset(x - 7.5f * dp, base - 8.5f * dp), Size(3 * dp, 2.6f * dp)) // window
  drawRect(Color(0xFF111827), Offset(x + 4.5f * dp, base - 11 * dp), Size(2 * dp, 4.2f * dp)) // chimney
  drawRect(Color(0xFFD4A017), Offset(x - 2 * dp, base - 2.6f * dp), Size(11 * dp, 0.9f * dp))
  val cow = Path().apply { moveTo(x + 8 * dp, base - 2.4f * dp); lineTo(x + 11 * dp, base); lineTo(x + 8 * dp, base); close() }
  drawPath(cow, Color(0xFF6B7280))
  wheel(Offset(x - 5.5f * dp, base), 2.4f * dp, dp, roll, Color(0xFFB91C1C))
  wheel(Offset(x + 0.5f * dp, base), 2.4f * dp, dp, roll, Color(0xFFB91C1C))
  wheel(Offset(x + 6 * dp, base), 2.4f * dp, dp, roll, Color(0xFFB91C1C))
  // Coupling rod moving with the wheels.
  val r = 1.2f * dp
  drawLine(Color(0xFFD1D5DB), Offset(x - 5.5f * dp + cos(roll) * r, base + sin(roll) * r), Offset(x + 6 * dp + cos(roll) * r, base + sin(roll) * r), 0.8f * dp)
}

private fun DrawScope.surfer(x: Float, cy: Float, dp: Float, t: Float) {
  val tilt = sin(t * TAU) * 8f
  val y = cy - 1.5f * dp + sin(t * TAU) * 1.2f * dp
  rotate(tilt, Offset(x, y)) {
    drawRoundRect(Color(0xFFFACC15), Offset(x - 7 * dp, y - 1 * dp), Size(14 * dp, 2.2f * dp), CornerRadius(1.1f * dp))
    drawLine(Color(0xFFEF4444), Offset(x - 6 * dp, y + 0.1f * dp), Offset(x + 6 * dp, y + 0.1f * dp), 0.5f * dp)
    val hip = Offset(x - 0.5f * dp, y - 6 * dp)
    val ink = Color(0xFF0F172A)
    drawLine(ink, Offset(x - 3.2f * dp, y - 1 * dp), Offset(hip.x - 1 * dp, hip.y + 2.5f * dp), 1.5f * dp, StrokeCap.Round)
    drawLine(ink, Offset(hip.x - 1 * dp, hip.y + 2.5f * dp), hip, 1.5f * dp, StrokeCap.Round)
    drawLine(ink, Offset(x + 3 * dp, y - 1 * dp), Offset(hip.x + 1.5f * dp, hip.y + 2.5f * dp), 1.5f * dp, StrokeCap.Round)
    drawLine(ink, Offset(hip.x + 1.5f * dp, hip.y + 2.5f * dp), hip, 1.5f * dp, StrokeCap.Round)
    val sh = Offset(x + 0.5f * dp, y - 11 * dp)
    drawLine(Color(0xFF0EA5E9), hip, sh, 2.4f * dp, StrokeCap.Round)
    drawLine(ink, sh, Offset(sh.x - 4.5f * dp, sh.y + 1.5f * dp), 1.2f * dp, StrokeCap.Round)
    drawLine(ink, sh, Offset(sh.x + 4.5f * dp, sh.y - 0.5f * dp), 1.2f * dp, StrokeCap.Round)
    drawCircle(Color(0xFFF5C6A5), 2 * dp, Offset(sh.x + 0.5f * dp, sh.y - 2.6f * dp))
    drawLine(Color(0xFF78350F), Offset(sh.x - 1.4f * dp, sh.y - 3.8f * dp), Offset(sh.x + 2.2f * dp, sh.y - 4 * dp), 1.2f * dp, StrokeCap.Round)
  }
  // Spray off the back of the board.
  for (k in 0 until 4) {
    val p = (t * 2f + k / 4f) % 1f
    drawCircle(Color.White.copy(alpha = 0.7f * (1f - p)), (0.7f + 0.8f * p) * dp, Offset(x - 8 * dp - p * 6 * dp, y - p * 5 * dp + k * 0.6f * dp))
  }
}

private fun DrawScope.plane(x: Float, cy: Float, dp: Float, t: Float) {
  val y = cy - 7 * dp + sin(t * TAU) * 1.8f * dp
  rotate(sin(t * TAU) * -6f, Offset(x, y)) {
    val top = Path().apply { moveTo(x + 8 * dp, y); lineTo(x - 7 * dp, y - 5 * dp); lineTo(x - 3 * dp, y + 0.6f * dp); close() }
    val bottom = Path().apply { moveTo(x + 8 * dp, y); lineTo(x - 3 * dp, y + 0.6f * dp); lineTo(x - 5 * dp, y + 4 * dp); close() }
    val fold = Path().apply { moveTo(x + 8 * dp, y); lineTo(x - 3 * dp, y + 0.6f * dp); lineTo(x - 1.5f * dp, y + 2.6f * dp); close() }
    drawPath(top, Color.White)
    drawPath(bottom, Color(0xFFE2E8F0))
    drawPath(fold, Color(0xFF94A3B8))
  }
}
