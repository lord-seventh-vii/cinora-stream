package com.example.ui.ambience

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import com.example.core.packs.Packs
import kotlin.math.PI
import kotlin.math.sin

/**
 * Ambiences from downloaded packs (1.3 Dopamine). The pack names the drawing and its colours;
 * the drawings are here. [t] is time in seconds.
 */
fun DrawScope.drawPackAmbience(def: Packs.AmbienceDef, t: Float) {
  val c = def.colors
  val a = Color(c.getOrElse(0) { 0xFFFF8A3D })
  val b = Color(c.getOrElse(1) { 0xFF9B5CFF })
  val extra = Color(c.getOrElse(2) { 0xFFFFC7DA })
  when (def.renderer) {
    "spiritflames" -> spiritFlames(t, a, b)
    "lanternfest" -> lanternFestival(t, a)
    "rainytokyo" -> rainyTokyo(t, a, b)
    "cinemahall" -> cinemaHall(t, a)
    "filmgrain" -> filmGrain(t)
    "neonclub" -> neonClub(t, a, b, extra)
    "eqwall" -> eqWall(t, a, b)
    else -> moonSakura(t, a, b, extra)
  }
}

private fun hash(i: Int, k: Int): Float {
  val x = sin(i * 12.9898f + k * 78.233f) * 43758.547f
  return x - kotlin.math.floor(x)
}

/** A night sky with a big glowing moon, cherry blossoms drifting down and warm/cool edge light. */
private fun DrawScope.moonSakura(t: Float, left: Color, right: Color, petal: Color) {
  val w = size.width
  val h = size.height
  drawRect(Brush.verticalGradient(listOf(Color(0xFF0B0E24), Color(0xFF1A1233), Color(0xFF07070D))))
  // Orange glow from the left, purple from the right, breathing slowly.
  val br = 0.75f + 0.25f * sin(t * 0.6f)
  drawRect(Brush.horizontalGradient(listOf(left.copy(alpha = 0.30f * br), Color.Transparent), 0f, w * 0.45f))
  drawRect(Brush.horizontalGradient(listOf(Color.Transparent, right.copy(alpha = 0.30f * br)), w * 0.55f, w))
  // The moon.
  val m = Offset(w * 0.72f, h * 0.18f)
  val mr = kotlin.math.min(w, h) * 0.11f
  drawCircle(Brush.radialGradient(listOf(Color(0xFFDCE6FF).copy(alpha = 0.35f), Color.Transparent), m, mr * 3.2f), mr * 3.2f, m)
  drawCircle(Brush.radialGradient(listOf(Color(0xFFF7F4EA), Color(0xFFC9CFDF)), Offset(m.x - mr * 0.3f, m.y - mr * 0.3f), mr * 1.3f), mr, m)
  drawCircle(Color(0xFF9AA3B8).copy(alpha = 0.35f), mr * 0.18f, Offset(m.x + mr * 0.25f, m.y + mr * 0.1f))
  drawCircle(Color(0xFF9AA3B8).copy(alpha = 0.28f), mr * 0.12f, Offset(m.x - mr * 0.35f, m.y + mr * 0.35f))
  // Stars.
  for (i in 0 until 40) {
    val x = hash(i, 1) * w
    val y = hash(i, 2) * h * 0.55f
    val tw = 0.4f + 0.6f * (0.5f + 0.5f * sin(t * (1f + hash(i, 3) * 2f) + i))
    drawCircle(Color.White.copy(alpha = 0.55f * tw), 1.2f * density, Offset(x, y))
  }
  // Falling petals.
  for (i in 0 until 34) {
    val speed = 0.04f + hash(i, 4) * 0.05f
    val life = (t * speed + hash(i, 5)) % 1f
    val x = (hash(i, 6) * 1.2f - 0.1f) * w + sin(t * 0.8f + i) * 18f * density + life * w * 0.15f
    val y = life * (h + 40f * density) - 20f * density
    val s = (4f + hash(i, 7) * 5f) * density
    val col = lerp(petal, Color.White, hash(i, 8) * 0.4f).copy(alpha = 0.85f)
    rotate(t * 60f * (0.5f + hash(i, 9)) + i * 30f, Offset(x, y)) {
      drawOval(col, Offset(x - s / 2f, y - s * 0.32f), Size(s, s * 0.64f))
    }
  }
}

/** Embers and spirit flames rising: orange on the left, purple on the right. */
private fun DrawScope.spiritFlames(t: Float, left: Color, right: Color) {
  val w = size.width
  val h = size.height
  drawRect(Brush.verticalGradient(listOf(Color(0xFF07060C), Color(0xFF120A16), Color(0xFF1A0C0A))))
  val flick = 0.8f + 0.2f * sin(t * 3.1f) * sin(t * 1.7f)
  drawCircle(Brush.radialGradient(listOf(left.copy(alpha = 0.45f * flick), Color.Transparent), Offset(0f, h), w * 0.6f), w * 0.6f, Offset(0f, h))
  drawCircle(Brush.radialGradient(listOf(right.copy(alpha = 0.45f * flick), Color.Transparent), Offset(w, h), w * 0.6f), w * 0.6f, Offset(w, h))
  for (i in 0 until 60) {
    val onLeft = i % 2 == 0
    val speed = 0.06f + hash(i, 1) * 0.08f
    val life = (t * speed + hash(i, 2)) % 1f
    val baseX = if (onLeft) hash(i, 3) * w * 0.55f else w - hash(i, 3) * w * 0.55f
    val x = baseX + sin(t * 1.3f + i) * 14f * density
    val y = h - life * h * 1.05f
    val col = if (onLeft) lerp(left, Color.White, hash(i, 4) * 0.3f) else lerp(right, Color.White, hash(i, 4) * 0.3f)
    val r = (1f + hash(i, 5) * 2.2f) * density * (1f - life * 0.6f)
    drawCircle(col.copy(alpha = (1f - life) * 0.9f), r * 3f, Offset(x, y), alpha = 0.18f)
    drawCircle(col.copy(alpha = (1f - life)), r, Offset(x, y))
  }
}

/** Paper lanterns floating up into a night sky. */
private fun DrawScope.lanternFestival(t: Float, warm: Color) {
  val w = size.width
  val h = size.height
  drawRect(Brush.verticalGradient(listOf(Color(0xFF070B1F), Color(0xFF151A3A), Color(0xFF2A1A20))))
  for (i in 0 until 30) drawCircle(Color.White.copy(alpha = 0.4f * hash(i, 9)), 1f * density, Offset(hash(i, 1) * w, hash(i, 2) * h * 0.6f))
  for (i in 0 until 22) {
    val speed = 0.02f + hash(i, 3) * 0.03f
    val life = (t * speed + hash(i, 4)) % 1f
    val s = (10f + hash(i, 5) * 16f) * density
    val x = hash(i, 6) * w + sin(t * 0.4f + i) * 12f * density
    val y = h + s - life * (h + 2f * s)
    val glowA = 0.75f + 0.25f * sin(t * 3f + i)
    drawCircle(Brush.radialGradient(listOf(warm.copy(alpha = 0.45f * glowA), Color.Transparent), Offset(x, y), s * 2.2f), s * 2.2f, Offset(x, y))
    drawRoundRect(Brush.verticalGradient(listOf(lerp(warm, Color.White, 0.45f), warm, lerp(warm, Color.Black, 0.3f)), y - s * 0.6f, y + s * 0.6f), Offset(x - s * 0.42f, y - s * 0.6f), Size(s * 0.84f, s * 1.2f), androidx.compose.ui.geometry.CornerRadius(s * 0.3f), alpha = glowA)
  }
}

/** Neon signs reflected in a wet street, with rain falling. */
private fun DrawScope.rainyTokyo(t: Float, a: Color, b: Color) {
  val w = size.width
  val h = size.height
  drawRect(Brush.verticalGradient(listOf(Color(0xFF05060C), Color(0xFF0C0F1E), Color(0xFF080A12))))
  val neon = listOf(a, b, Color(0xFF38D9F5), Color(0xFFFF3D8B))
  for (i in 0 until 9) {
    val x = hash(i, 1) * w
    val c = neon[i % neon.size]
    val flick = if (hash(i + (t * 2f).toInt(), 7) > 0.93f) 0.4f else 1f
    drawRoundRect(c.copy(alpha = 0.7f * flick), Offset(x, h * (0.15f + hash(i, 2) * 0.3f)), Size((14f + hash(i, 3) * 30f) * density, 4f * density), androidx.compose.ui.geometry.CornerRadius(2f * density))
    // Reflection streak on the ground.
    drawRect(Brush.verticalGradient(listOf(c.copy(alpha = 0.35f * flick), Color.Transparent), h * 0.7f, h), Offset(x, h * 0.7f), Size((10f + hash(i, 3) * 20f) * density, h * 0.3f))
  }
  for (i in 0 until 90) {
    val speed = 0.6f + hash(i, 4) * 0.5f
    val life = (t * speed + hash(i, 5)) % 1f
    val x = hash(i, 6) * w - life * 30f * density
    val y = life * h
    drawLine(Color(0xFFBFD4FF).copy(alpha = 0.35f), Offset(x, y), Offset(x - 3f * density, y + 14f * density), strokeWidth = 1f * density)
  }
}

/** A dark cinema: a projector beam with floating dust over rows of seats. */
private fun DrawScope.cinemaHall(t: Float, warm: Color) {
  val w = size.width
  val h = size.height
  drawRect(Brush.verticalGradient(listOf(Color(0xFF0A0506), Color(0xFF1A0709), Color(0xFF0A0304))))
  val src = Offset(w * 0.5f, 0f)
  val beam = androidx.compose.ui.graphics.Path().apply {
    moveTo(src.x - 8f * density, src.y); lineTo(w * 0.05f, h * 0.75f); lineTo(w * 0.95f, h * 0.75f); lineTo(src.x + 8f * density, src.y); close()
  }
  val flicker = 0.85f + 0.15f * sin(t * 9f) * sin(t * 4f)
  drawPath(beam, Brush.verticalGradient(listOf(Color(0xFFFFF3D6).copy(alpha = 0.22f * flicker), Color(0xFFFFF3D6).copy(alpha = 0.04f)), 0f, h * 0.75f))
  for (i in 0 until 40) {
    val f = (hash(i, 1) + t * 0.03f) % 1f
    val x = w * 0.5f + (hash(i, 2) - 0.5f) * w * 0.9f * f
    drawCircle(Color.White.copy(alpha = 0.35f * hash(i, 3)), 1.1f * density, Offset(x, f * h * 0.75f))
  }
  for (row in 0 until 3) {
    val y = h * (0.78f + row * 0.08f)
    var x = -10f * density + row * 12f * density
    while (x < w) {
      drawRoundRect(lerp(warm, Color(0xFF3A0A0E), 0.6f).copy(alpha = 0.85f), Offset(x, y), Size(26f * density, 22f * density), androidx.compose.ui.geometry.CornerRadius(8f * density))
      x += 32f * density
    }
  }
}

/** Warm old film: grain, flicker, scratches and a dark vignette. */
private fun DrawScope.filmGrain(t: Float) {
  val w = size.width
  val h = size.height
  val flick = 0.9f + 0.1f * sin(t * 23f)
  drawRect(Brush.radialGradient(listOf(Color(0xFF6B5236).copy(alpha = flick), Color(0xFF2B2015), Color(0xFF0E0A06)), Offset(w / 2f, h / 2f), kotlin.math.max(w, h) * 0.75f))
  val frame = (t * 18f).toInt()
  for (i in 0 until 160) {
    val x = hash(i + frame * 7, 1) * w
    val y = hash(i + frame * 7, 2) * h
    drawCircle(if (i % 2 == 0) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.18f), 1.1f * density, Offset(x, y))
  }
  if (hash(frame, 5) > 0.6f) {
    val x = hash(frame, 6) * w
    drawLine(Color.White.copy(alpha = 0.18f), Offset(x, 0f), Offset(x + 6f * density, h), strokeWidth = 1f * density)
  }
}

/** Club lights: coloured beams sweeping from the ceiling. */
private fun DrawScope.neonClub(t: Float, a: Color, b: Color, c3: Color) {
  val w = size.width
  val h = size.height
  drawRect(Brush.verticalGradient(listOf(Color(0xFF0B0416), Color(0xFF14082A), Color(0xFF07020D))))
  val cols = listOf(a, b, c3, Color(0xFF38D9F5))
  for (i in 0 until 5) {
    val origin = Offset(w * (0.1f + 0.2f * i), 0f)
    val ang = sin(t * (0.5f + 0.15f * i) + i) * 35f
    rotate(ang, origin) {
      val beam = androidx.compose.ui.graphics.Path().apply {
        moveTo(origin.x - 3f * density, 0f); lineTo(origin.x - h * 0.18f, h); lineTo(origin.x + h * 0.18f, h); lineTo(origin.x + 3f * density, 0f); close()
      }
      drawPath(beam, Brush.verticalGradient(listOf(cols[i % cols.size].copy(alpha = 0.35f), Color.Transparent), 0f, h))
    }
  }
  for (i in 0 until 40) {
    val p = Offset(hash(i, 1) * w, hash(i, 2) * h)
    val on = 0.5f + 0.5f * sin(t * 4f + i)
    drawCircle(cols[i % cols.size].copy(alpha = 0.5f * on), 1.6f * density, p)
  }
}

/** A wall of equalizer bars moving to an imagined beat. */
private fun DrawScope.eqWall(t: Float, a: Color, b: Color) {
  val w = size.width
  val h = size.height
  drawRect(Brush.verticalGradient(listOf(Color(0xFF06060D), Color(0xFF0E0B1C))))
  val bw = 10f * density
  val gap = 4f * density
  var x = 0f
  var i = 0
  while (x < w) {
    val beat = kotlin.math.abs(sin(t * 3.2f + i * 0.45f)) * (0.6f + 0.4f * kotlin.math.abs(sin(t * 1.1f + i * 0.13f)))
    val bh = h * 0.12f + h * 0.55f * beat
    val c = lerp(a, b, x / w)
    drawRect(Brush.verticalGradient(listOf(lerp(c, Color.White, 0.3f), c.copy(alpha = 0.35f)), h - bh, h), Offset(x, h - bh), Size(bw, bh))
    drawRect(c.copy(alpha = 0.15f), Offset(x, 0f), Size(bw, bh * 0.35f))
    x += bw + gap
    i++
  }
}
