package com.example.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * More pack volume/brightness styles (1.3 Dopamine, packs 4):
 * Anime: Katana Slash, Torii Gate, Chakra Swirl. Movie: Film Reel, Golden Spotlight, IMAX Edge.
 * Music: Equalizer, Vinyl, Neon Pulse.
 */

private fun noise(i: Int, k: Int): Float {
  val x = sin(i * 12.9898f + k * 78.233f) * 43758.547f
  return x - kotlin.math.floor(x)
}

// ---------------- Anime ----------------

/** A sword along the edge: the blade glows from the hilt up to the level, a gleam rides it. */
internal fun Hud.katana() {
  val len = min(h * 0.64f, dp(270f))
  val x = ex(dp(34f))
  val bottom = h / 2f + len / 2f
  val top = h / 2f - len / 2f
  val bw = dp(9f)
  val blade = Path().apply {
    moveTo(x - dir * bw / 2f, bottom - dp(26f))
    lineTo(x - dir * bw / 2f, top + dp(16f))
    quadraticBezierTo(x, top - dp(4f), x + dir * bw / 2f, top + dp(6f))
    lineTo(x + dir * bw / 2f, bottom - dp(26f))
    close()
  }
  ds.drawPath(blade, Brush.horizontalGradient(listOf(Color(0xFF6B7380), Color(0xFFE6EAF0), Color(0xFF8A93A0)), x - bw, x + bw))
  // Lit part, from the guard up to the level.
  val litTop = bottom - dp(26f) - (len - dp(26f)) * v
  ds.clipRect(0f, litTop, w, h) { drawPath(blade, Brush.verticalGradient(listOf(light, accent), litTop, bottom)) }
  glowPath(Path().apply { moveTo(x + dir * bw / 2f, bottom - dp(26f)); lineTo(x + dir * bw / 2f, litTop) }, accent, dp(1.5f))
  // Guard and grip.
  ds.drawRoundRect(Color(0xFFC9A24A), Offset(x - dp(14f), bottom - dp(28f)), Size(dp(28f), dp(6f)), CornerRadius(dp(3f)))
  ds.drawRoundRect(Color(0xFF2A1F1A), Offset(x - dp(5f), bottom - dp(22f)), Size(dp(10f), dp(30f)), CornerRadius(dp(3f)))
  for (i in 0 until 5) ds.drawLine(accent.copy(alpha = 0.6f), Offset(x - dp(5f), bottom - dp(19f) + i * dp(6f)), Offset(x + dp(5f), bottom - dp(16f) + i * dp(6f)), strokeWidth = dp(1.2f))
  // Gleam at the level.
  glowDot(Offset(x, litTop), dp(3.5f), light)
  // A short slash of light sweeping by now and then.
  val sw = (t * 2f) % 1f
  if (sw < 0.35f) {
    val y = top + (bottom - top) * (sw / 0.35f)
    ds.drawLine(Color.White.copy(alpha = 0.7f * (1f - sw / 0.35f)), Offset(x - bw, y + dp(6f)), Offset(x + bw, y - dp(6f)), strokeWidth = dp(1.5f))
  }
  readout(Offset(x + dir * dp(56f), h / 2f), big = 22f)
}

/** A shrine gate: the pillars fill with light from the ground up; the top beam lights near the top. */
internal fun Hud.torii() {
  val gh = min(h * 0.6f, dp(230f))
  val gw = min(w * 0.24f, dp(150f))
  val x0 = ex(dp(24f)) - (if (left) 0f else gw)
  val bottom = h / 2f + gh / 2f
  val top = h / 2f - gh / 2f
  val pw = dp(11f)
  val p1 = x0 + gw * 0.18f
  val p2 = x0 + gw * 0.82f - pw
  val red = Color(0xFFB3261E)
  ds.drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.25f * glow), Color.Transparent), Offset(x0 + gw / 2f, h / 2f), gw), gw, Offset(x0 + gw / 2f, h / 2f))
  for (px in listOf(p1, p2)) {
    ds.drawRect(red.copy(alpha = 0.35f), Offset(px, top + dp(18f)), Size(pw, gh - dp(18f)))
    val litH = (gh - dp(18f)) * v
    ds.drawRect(Brush.verticalGradient(listOf(light, accent), bottom - litH, bottom), Offset(px, bottom - litH), Size(pw, litH))
  }
  // Beams: the lower one, and the curved top one that lights as the level nears the top.
  val beamA = (v * 1.4f - 0.4f).coerceIn(0f, 1f)
  ds.drawRect(lerp(red.copy(alpha = 0.5f), accent, beamA), Offset(x0 + gw * 0.08f, top + dp(30f)), Size(gw * 0.84f, dp(7f)))
  val roof = Path().apply {
    moveTo(x0 - dp(6f), top + dp(6f))
    quadraticBezierTo(x0 + gw / 2f, top + dp(16f), x0 + gw + dp(6f), top + dp(6f))
    lineTo(x0 + gw + dp(2f), top + dp(16f))
    quadraticBezierTo(x0 + gw / 2f, top + dp(24f), x0 - dp(2f), top + dp(16f))
    close()
  }
  ds.drawPath(roof, lerp(red.copy(alpha = 0.6f), accent, beamA))
  if (beamA > 0f) glowPath(roof, light.copy(alpha = beamA), dp(1f), beamA)
  readout(Offset(x0 + gw / 2f, h / 2f + dp(18f)), big = 20f, showName = false)
}

/** A spiral of energy that winds tighter and brighter as the level rises. */
internal fun Hud.chakra() {
  val r = min(h * 0.3f, dp(110f))
  val c = Offset(ex(dp(20f) + r), h / 2f)
  ds.drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.3f * glow), Color.Transparent), c, r * 1.4f), r * 1.4f, c)
  ds.drawCircle(Color.Black.copy(alpha = 0.45f), r * 0.55f, c)
  val turns = 0.6f + 1.4f * v
  for (arm in 0 until 3) {
    val p = Path()
    val steps = 60
    for (s in 0..steps) {
      val f = s / steps.toFloat()
      val ang = (arm * 120f + t * 360f + f * 360f * turns) * PI.toFloat() / 180f
      val rr = r * (0.55f + 0.45f * f)
      val pt = Offset(c.x + rr * kotlin.math.cos(ang), c.y + rr * sin(ang))
      if (s == 0) p.moveTo(pt.x, pt.y) else p.lineTo(pt.x, pt.y)
    }
    glowPath(p, lerp(accent, light, arm * 0.25f).copy(alpha = 0.4f + 0.6f * v), dp(1.6f), 0.4f + 0.6f * v)
  }
  glowPath(arc(c, r * 1.05f, -90f, 360f * v), accent, dp(2.2f))
  readout(c, big = 20f, showName = false)
}

// ---------------- Movie ----------------

/** A turning film reel; the frames round its rim light up to the level. */
internal fun Hud.reel() {
  val r = min(h * 0.3f, dp(105f))
  val c = Offset(ex(dp(18f) + r), h / 2f)
  ds.drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.22f * glow), Color.Transparent), c, r * 1.5f), r * 1.5f, c)
  ds.drawCircle(Color(0xFF15161A), r, c)
  ds.drawCircle(Color(0xFF8A8F99), r, c, style = Stroke(dp(2f)))
  ds.rotate(t * 360f * 0.5f, c) {
    for (i in 0 until 5) {
      val p = onCircle(c, r * 0.55f, i * 72f)
      drawCircle(Color.Black, r * 0.2f, p)
      drawCircle(Color(0xFF8A8F99), r * 0.2f, p, style = Stroke(dp(1.2f)))
    }
    drawCircle(Color(0xFF8A8F99), r * 0.12f, c)
  }
  val frames = 24
  val lit = (v * frames).roundToInt()
  for (i in 0 until frames) {
    val deg = -90f + i * 360f / frames
    ds.rotate(deg + 90f, onCircle(c, r * 1.16f, deg)) {
      val p = onCircle(c, r * 1.16f, deg)
      drawRect(if (i < lit) accent else Color.White.copy(alpha = 0.15f), Offset(p.x - dp(5f), p.y - dp(4f)), Size(dp(10f), dp(8f)))
    }
  }
  readout(Offset(c.x + dir * (r + dp(62f)), c.y), big = 22f)
}

/** A spotlight beam from the top corner; it opens wider and brighter with the level. */
internal fun Hud.spotlight() {
  val src = Offset(ex(dp(10f)), dp(6f))
  val target = Offset(ex(min(w * 0.3f, dp(190f))), h * 0.78f)
  val spread = dp(18f) + v * min(w * 0.18f, dp(120f))
  val beam = Path().apply {
    moveTo(src.x - dp(6f), src.y)
    lineTo(target.x - spread, target.y)
    lineTo(target.x + spread, target.y)
    lineTo(src.x + dp(6f), src.y)
    close()
  }
  ds.drawPath(beam, Brush.verticalGradient(listOf(light.copy(alpha = 0.55f * (0.4f + 0.6f * v)), accent.copy(alpha = 0.12f + 0.25f * v)), src.y, target.y))
  // Light pool on the floor and the lamp.
  ds.drawOval(Brush.radialGradient(listOf(light.copy(alpha = 0.5f * (0.4f + 0.6f * v)), Color.Transparent), target, spread * 1.3f), Offset(target.x - spread * 1.3f, target.y - spread * 0.35f), Size(spread * 2.6f, spread * 0.7f))
  ds.drawCircle(Color(0xFF2A2A30), dp(12f), src)
  glowDot(src, dp(5f), light)
  // Dust in the beam.
  for (i in 0 until 14) {
    val f = (noise(i, 1) + t * 0.15f) % 1f
    val p = Offset(src.x + (target.x - src.x) * f + (noise(i, 2) - 0.5f) * spread * f * 1.6f, src.y + (target.y - src.y) * f)
    ds.drawCircle(Color.White.copy(alpha = 0.35f * v), dp(1.2f), p)
  }
  readout(Offset(target.x, target.y - dp(60f)), big = 24f)
}

/** Cinema light bars along the edge, filling up from the bottom. */
internal fun Hud.imax() {
  val bh = min(h * 0.66f, dp(260f))
  val segs = 20
  val segH = bh / segs
  val lit = (v * segs).roundToInt()
  for (col in 0 until 3) {
    val x = ex(dp(14f) + col * dp(14f))
    for (i in 0 until segs) {
      val y = h / 2f + bh / 2f - (i + 1) * segH
      val on = i < lit && (col == 0 || i < lit - col * 2)
      val c = if (on) lerp(accent, Color.White, (i / segs.toFloat()) * 0.4f) else Color.White.copy(alpha = 0.08f)
      ds.drawRoundRect(c, Offset(x - dp(4f), y + dp(1f)), Size(dp(8f), segH - dp(2f)), CornerRadius(dp(2f)))
    }
  }
  // Wash of light spilling into the screen.
  ds.drawRect(Brush.horizontalGradient(if (left) listOf(accent.copy(alpha = 0.3f * v), Color.Transparent) else listOf(Color.Transparent, accent.copy(alpha = 0.3f * v)), if (left) 0f else w - dp(180f), if (left) dp(180f) else w))
  readout(Offset(ex(dp(96f)), h / 2f), big = 24f)
}

// ---------------- Music ----------------

/** Equalizer bars dancing; their height follows the level. */
internal fun Hud.equalizer() {
  val n = 9
  val bw = dp(9f)
  val gap = dp(5f)
  val maxH = min(h * 0.5f, dp(190f))
  val base = h / 2f + maxH / 2f
  for (i in 0 until n) {
    val x = ex(dp(18f) + i * (bw + gap)) - (if (left) 0f else bw)
    val dance = 0.55f + 0.45f * abs(sin(t * 2f * PI.toFloat() * (1f + noise(i, 1)) + i))
    val bh = maxH * (0.15f + 0.85f * v) * dance
    ds.drawRoundRect(Brush.verticalGradient(listOf(light, accent, accent.copy(alpha = 0.6f)), base - bh, base), Offset(x, base - bh), Size(bw, bh), CornerRadius(bw / 2f))
    ds.drawRoundRect(accent.copy(alpha = 0.18f), Offset(x, base + dp(4f)), Size(bw, bh * 0.25f), CornerRadius(bw / 2f))
  }
  readout(Offset(ex(dp(18f) + n * (bw + gap) / 2f), base - maxH - dp(28f)), big = 22f, showName = false, iconAbove = false)
}

/** A spinning record; the tone arm swings in as the level rises. */
internal fun Hud.vinyl() {
  val r = min(h * 0.3f, dp(108f))
  val c = Offset(ex(dp(16f) + r), h / 2f)
  ds.drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.2f * glow), Color.Transparent), c, r * 1.4f), r * 1.4f, c)
  ds.drawCircle(Color(0xFF0D0D10), r, c)
  for (g in 1..6) ds.drawCircle(Color.White.copy(alpha = 0.05f), r * (0.45f + g * 0.09f), c, style = Stroke(dp(0.7f)))
  ds.rotate(t * 360f * 1.5f, c) {
    drawArc(Color.White.copy(alpha = 0.12f), -30f, 40f, false, Offset(c.x - r * 0.9f, c.y - r * 0.9f), Size(r * 1.8f, r * 1.8f), style = Stroke(dp(3f)))
  }
  ds.drawCircle(Brush.radialGradient(listOf(light, accent), c, r * 0.36f), r * 0.36f, c)
  ds.drawCircle(Color.Black, dp(3f), c)
  // Tone arm from the top corner on the screen side.
  val pivot = Offset(c.x + dir * r * 0.95f, c.y - r * 1.05f)
  val ang = (if (left) 110f else 70f) + (if (left) 1f else -1f) * 28f * v
  val tip = onCircle(pivot, r * 1.25f, ang)
  ds.drawCircle(Color(0xFF9AA0AA), dp(7f), pivot)
  ds.drawLine(Color(0xFFCDD2DA), pivot, tip, strokeWidth = dp(3f), cap = StrokeCap.Round)
  glowDot(tip, dp(3f), accent)
  readout(Offset(c.x + dir * (r + dp(60f)), c.y), big = 22f)
}

/** A neon ring that beats; the beat gets stronger with the level. */
internal fun Hud.neonPulse() {
  val r = min(h * 0.28f, dp(100f))
  val c = Offset(ex(dp(24f) + r), h / 2f)
  val beat = abs(sin(t * 2f * PI.toFloat() * 2f))
  val rr = r * (1f + 0.06f * beat * v)
  ds.drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = (0.15f + 0.35f * beat * v) * glow), Color.Transparent), c, rr * 1.6f), rr * 1.6f, c)
  ds.drawCircle(Color.Black.copy(alpha = 0.5f), rr * 0.85f, c)
  glowPath(Path().apply { addOval(Rect(c, rr)) }, accent.copy(alpha = 0.35f), dp(1.5f), 0.5f)
  glowPath(arc(c, rr, -90f, 360f * v), accent, dp(3f))
  glowPath(Path().apply { addOval(Rect(c, rr * 0.85f)) }, light.copy(alpha = 0.25f + 0.5f * beat * v), dp(1f), 0.5f)
  readout(c, big = 24f, showName = false)
}
