package com.example.ui.components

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
import androidx.compose.ui.graphics.lerp
import com.example.core.packs.Packs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Seek-bar looks from downloaded packs (1.3 Dopamine). Like the volume/brightness styles, the pack
 * only names the drawing and its colours; the drawings are here.
 */
fun DrawScope.drawPackSeekTrack(def: Packs.SeekDef, fraction: Float, cy: Float, h: Float, t: Float, dragging: Boolean) {
  val w = size.width
  val px = w * fraction.coerceIn(0f, 1f)
  val dp = density
  val from = Color(def.from)
  val to = Color(def.to)
  val grad = Brush.horizontalGradient(listOf(from, lerp(from, to, 0.5f), to), 0f, w)
  val phase = t * 2f * PI.toFloat()
  val th = h * 1.2f
  // Looks with their own track.
  when (def.renderer) {
    "filmstrip" -> {
      val sh = h * 4.2f
      drawRect(Color(0xFF111114), Offset(0f, cy - sh / 2f), Size(w, sh))
      if (px > 0f) drawRect(Brush.horizontalGradient(listOf(from, to), 0f, w), Offset(0f, cy - sh / 2f), Size(px, sh), alpha = 0.55f)
      var x = 2f * dp
      while (x < w) {
        drawRect(Color(0xFFE9E3D5).copy(alpha = 0.75f), Offset(x, cy - sh / 2f + 1f * dp), Size(2.5f * dp, 2f * dp))
        drawRect(Color(0xFFE9E3D5).copy(alpha = 0.75f), Offset(x, cy + sh / 2f - 3f * dp), Size(2.5f * dp, 2f * dp))
        x += 7f * dp
      }
      return
    }
    "waveform" -> {
      var x = 0f
      var i = 0
      while (x < w) {
        val n = sin(i * 12.9898f) * 43758.547f
        val r = n - kotlin.math.floor(n)
        val bh = (0.25f + 0.75f * r) * h * 3.2f * (0.85f + 0.15f * sin(phase * 2f + i * 0.3f))
        val c = if (x <= px) lerp(from, to, x / w) else Color.White.copy(alpha = 0.3f)
        drawLine(c, Offset(x, cy - bh / 2f), Offset(x, cy + bh / 2f), strokeWidth = 1.6f * dp, cap = StrokeCap.Round)
        x += 3.2f * dp
        i++
      }
      return
    }
  }
  // The unplayed part: a faint line.
  drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(0f, cy - th / 2f), Size(w, th), CornerRadius(th / 2f))
  if (px <= 0f) return
  // Soft glow under the played part.
  drawRoundRect(grad, Offset(0f, cy - th * 1.6f), Size(px, th * 3.2f), CornerRadius(th * 1.6f), alpha = 0.22f)
  drawRoundRect(grad, Offset(0f, cy - th / 2f), Size(px, th), CornerRadius(th / 2f))
  when (def.renderer) {
    "crystalwave" -> {
      // Two thin waves of light flowing along the played part.
      for (k in 0..1) {
        val amp = (if (k == 0) 4f else 2.5f) * dp
        val len = (if (k == 0) 60f else 38f) * dp
        val path = Path()
        var x = 0f
        path.moveTo(0f, cy)
        while (x <= px) {
          val fade = ((px - x) / (14f * dp)).coerceIn(0f, 1f) * (x / (20f * dp)).coerceIn(0f, 1f)
          path.lineTo(x, cy + sin(x / len * 2f * PI.toFloat() - phase * (1f + k * 0.6f)) * amp * fade)
          x += 3f
        }
        drawPath(path, grad, style = Stroke(1.1f * dp, cap = StrokeCap.Round), alpha = if (k == 0) 0.7f else 0.45f)
      }
    }
    "ember" -> {
      // Sparks drifting up from the played part, thicker near the thumb.
      for (i in 0 until 14) {
        val seed = i * 0.6180339f
        val life = (t * 1.3f + seed) % 1f
        val x = px - (seed * 97f % 1f) * (90f * dp)
        if (x < 0f) continue
        val y = cy - life * 14f * dp
        val c = lerp(from, to, (x / w).coerceIn(0f, 1f))
        drawCircle(c.copy(alpha = (1f - life) * 0.9f), (1.6f - life) * dp, Offset(x + sin(life * 6f + i) * 2f * dp, y))
      }
    }
    "katana" -> {
      // Steel with a gleam travelling along it.
      drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFF2F4F8), Color(0xFF8A93A0)), cy - th / 2f, cy + th / 2f), Offset(0f, cy - th / 2f), Size(px, th), CornerRadius(th / 2f), alpha = 0.85f)
      val gx = (t % 1f) * px
      drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White, Color.Transparent), gx - 24f * dp, gx + 24f * dp), Offset(gx - 24f * dp, cy - th), Size(48f * dp, th * 2f), alpha = 0.8f)
    }
    "lightning" -> {
      // A crackling bolt that changes shape many times a second.
      val step = (t * 14f).toInt()
      val path = Path()
      path.moveTo(0f, cy)
      var x = 0f
      var i = 0
      while (x < px) {
        x = (x + 7f * dp).coerceAtMost(px)
        val n = sin((i + step * 31) * 12.9898f) * 43758.547f
        val j = (n - kotlin.math.floor(n) - 0.5f) * 7f * dp * ((px - x) / (12f * dp)).coerceIn(0f, 1f)
        path.lineTo(x, cy + j)
        i++
      }
      drawPath(path, to.copy(alpha = 0.35f), style = Stroke(4f * dp, cap = StrokeCap.Round))
      drawPath(path, Color.White, style = Stroke(1.2f * dp, cap = StrokeCap.Round))
    }
    "goldline" -> {
      val gx = (t % 1f) * px
      drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), Color.Transparent), Offset(gx, cy), 8f * dp), 8f * dp, Offset(gx, cy))
    }
    "cassette" -> {
      // Tape texture: little dashes moving along.
      var x = -((t * 40f * dp) % (8f * dp))
      while (x < px) {
        if (x > 0f) drawLine(Color.Black.copy(alpha = 0.35f), Offset(x, cy - th / 2f), Offset(x + 3f * dp, cy + th / 2f), strokeWidth = 0.8f * dp)
        x += 8f * dp
      }
    }
    "sakura" -> {
      // A few petals floating along the played part.
      for (i in 0 until 6) {
        val seed = i * 0.381966f
        val u = (t * 0.5f + seed) % 1f
        val x = u * px
        val y = cy - 5f * dp + sin(u * 9f + i) * 4f * dp
        rotate(u * 360f + i * 40f, Offset(x, y)) {
          drawOval(lerp(from, Color.White, 0.35f).copy(alpha = 0.8f), Offset(x - 2.2f * dp, y - 1.3f * dp), Size(4.4f * dp, 2.6f * dp))
        }
      }
    }
  }
}

fun DrawScope.drawPackSeekThumb(def: Packs.SeekDef, x: Float, cy: Float, dragging: Boolean, t: Float) {
  val dp = density
  val big = if (dragging) 1.35f else 1f
  val from = Color(def.from)
  val to = Color(def.to)
  val c = lerp(from, to, (x / size.width).coerceIn(0f, 1f))
  val o = Offset(x, cy)
  when (def.renderer) {
    "crystalwave" -> {
      // A faceted crystal gem with a soft glow.
      val r = 8f * dp * big
      drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.55f), Color.Transparent), o, r * 2.4f), r * 2.4f, o)
      val gem = Path()
      for (k in 0 until 6) {
        val a = k * PI.toFloat() / 3f + PI.toFloat() / 6f + t * 0.4f
        val px = x + cos(a) * r
        val py = cy + sin(a) * r
        if (k == 0) gem.moveTo(px, py) else gem.lineTo(px, py)
      }
      gem.close()
      drawPath(gem, Brush.linearGradient(listOf(Color.White, lerp(c, Color.White, 0.3f), c), Offset(x - r, cy - r), Offset(x + r, cy + r)))
      drawPath(gem, Color.White.copy(alpha = 0.9f), style = Stroke(1f * dp))
      drawLine(Color.White.copy(alpha = 0.6f), Offset(x - r * 0.5f, cy - r * 0.2f), Offset(x + r * 0.5f, cy - r * 0.2f), strokeWidth = 0.8f * dp)
    }
    "ember" -> {
      val r = 6f * dp * big
      val flicker = 0.85f + 0.15f * sin(t * 2f * PI.toFloat() * 3f)
      drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.7f * flicker), Color.Transparent), o, r * 3f), r * 3f, o)
      drawCircle(lerp(c, Color.White, 0.5f), r, o)
      drawCircle(Color.White, r * 0.45f, o)
    }
    "sakura" -> {
      val r = 8f * dp * big
      drawCircle(c.copy(alpha = 0.25f), r * 1.6f, o)
      rotate(t * 120f, o) {
        for (k in 0 until 5) {
          rotate(k * 72f, o) {
            drawOval(lerp(from, Color.White, 0.45f), Offset(x - r * 0.32f, cy - r), Size(r * 0.64f, r * 0.95f))
          }
        }
      }
      drawCircle(lerp(to, Color.White, 0.2f), r * 0.28f, o)
    }
    "katana" -> {
      // Sword guard.
      val r = 7f * dp * big
      drawCircle(Color(0xFFC9A24A), r, o)
      drawCircle(Color(0xFF2A1F1A), r * 0.55f, o)
      drawCircle(Color(0xFFF2E3B3), r, o, style = Stroke(1f * dp))
    }
    "lightning" -> {
      val r = 6f * dp * big
      drawCircle(Brush.radialGradient(listOf(Color.White, to.copy(alpha = 0.6f), Color.Transparent), o, r * 3f), r * 3f, o)
      drawCircle(Color.White, r * 0.6f, o)
    }
    "filmstrip" -> {
      // Playhead: a line with a triangle on top.
      val hh = 12f * dp * big
      drawLine(Color.White, Offset(x, cy - hh), Offset(x, cy + hh * 0.7f), strokeWidth = 2f * dp)
      drawPath(Path().apply { moveTo(x - 5f * dp, cy - hh - 6f * dp); lineTo(x + 5f * dp, cy - hh - 6f * dp); lineTo(x, cy - hh); close() }, c)
    }
    "goldline" -> {
      val r = 6f * dp * big
      drawPath(Path().apply { moveTo(x, cy - r); lineTo(x + r * 0.75f, cy); lineTo(x, cy + r); lineTo(x - r * 0.75f, cy); close() }, Brush.linearGradient(listOf(Color(0xFFFFF1B8), Color(0xFFD4A537)), Offset(x - r, cy - r), Offset(x + r, cy + r)))
    }
    "waveform" -> {
      drawLine(Color.White, Offset(x, cy - 10f * dp * big), Offset(x, cy + 10f * dp * big), strokeWidth = 2.2f * dp, cap = StrokeCap.Round)
    }
    "cassette" -> {
      // A tiny cassette with turning reels.
      val cw = 22f * dp * big
      val ch = 14f * dp * big
      drawRoundRect(Color(0xFF2B2B30), Offset(x - cw / 2f, cy - ch / 2f), Size(cw, ch), CornerRadius(2.5f * dp))
      drawRoundRect(c, Offset(x - cw * 0.38f, cy - ch * 0.3f), Size(cw * 0.76f, ch * 0.42f), CornerRadius(1.5f * dp))
      for (rx in listOf(x - cw * 0.2f, x + cw * 0.2f)) {
        drawCircle(Color.White, 2.6f * dp * big, Offset(rx, cy - ch * 0.09f))
        rotate(t * 720f, Offset(rx, cy - ch * 0.09f)) { drawLine(Color.Black, Offset(rx - 2f * dp, cy - ch * 0.09f), Offset(rx + 2f * dp, cy - ch * 0.09f), strokeWidth = 0.8f * dp) }
      }
    }
    else -> drawCircle(c, 6.5f * dp * big, o)
  }
}
