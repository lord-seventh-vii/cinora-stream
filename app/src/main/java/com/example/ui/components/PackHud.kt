package com.example.ui.components

import android.graphics.BlurMaskFilter
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.packs.Packs
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Volume/brightness styles from downloaded packs (1.3 Dopamine). The pack picks the drawing by
 * name and brings its colours and artwork; the drawings live here, in the app.
 * Brightness is drawn on the left, volume on the right (mirrored).
 */
@Composable
fun PackHud(def: Packs.SliderDef, packDir: File?, brightness: Boolean, v: Float, modifier: Modifier = Modifier) {
  val accent = Color(if (brightness) def.brightColor else def.volumeColor)
  val tm = rememberTextMeasurer()
  val icon = rememberVectorPainter(if (brightness) Icons.Rounded.LightMode else Icons.Rounded.VolumeUp)
  val glow = def.params["glow"] ?: 1f
  // A slow, endless clock for shimmer and breathing light.
  val t by rememberInfiniteTransition(label = "packhud").animateFloat(0f, 1f, infiniteRepeatable(tween(5000, easing = LinearEasing)), label = "t")
  val artName = if (brightness) def.brightArt else def.volumeArt
  val art = remember(packDir, artName) {
    if (packDir == null || artName == null) null
    else runCatching { android.graphics.BitmapFactory.decodeFile(File(packDir, artName).path)?.asImageBitmap() }.getOrNull()
  }
  val label = if (brightness) "Brightness" else "Volume"
  Canvas(modifier.fillMaxSize()) {
    val k = Hud(this, brightness, v.coerceIn(0f, 1f), accent, glow, t, tm, label, icon)
    when (def.renderer) {
      "eclipse" -> k.eclipse()
      "fans" -> k.fans()
      "orbital" -> k.orbital()
      "aura" -> k.aura()
      "halo" -> k.halo()
      "precision" -> k.precision()
      "katana" -> k.katana()
      "torii" -> k.torii()
      "chakra" -> k.chakra()
      "reel" -> k.reel()
      "spotlight" -> k.spotlight()
      "imax" -> k.imax()
      "equalizer" -> k.equalizer()
      "vinyl" -> k.vinyl()
      "neonpulse" -> k.neonPulse()
      "beasts" -> k.beasts(art, if (brightness) def.params["artCx"] ?: 0.56f else def.params["artCx2"] ?: 0.48f, def.params["artCy"] ?: 0.595f, def.params["artR"] ?: 0.235f)
      else -> k.crescent()
    }
  }
}

/** Everything one frame of a pack style needs. */
internal class Hud(
  val ds: DrawScope, val left: Boolean, val v: Float, val accent: Color, val glow: Float, val t: Float,
  val tm: TextMeasurer, val label: String, val icon: VectorPainter
) {
  val dir = if (left) 1f else -1f
  val w get() = ds.size.width
  val h get() = ds.size.height
  fun dp(x: Float) = with(ds) { x.dp.toPx() }
  /** x measured from the side's own edge (left edge for brightness, right edge for volume). */
  fun ex(fromEdge: Float) = if (left) fromEdge else w - fromEdge
  val light = lerp(accent, Color.White, 0.35f)
  val pctText get() = "${(v * 100).roundToInt()}%"

  // ---- shared pieces ----

  /** A smooth glowing line: real blur where the phone supports it, soft layers otherwise. */
  fun glowPath(path: Path, color: Color, width: Float, strength: Float = 1f) {
    val g = glow * strength
    if (com.example.core.CorePrefs.liteMode.value) {
      // Lite mode: one soft layer, no blur.
      ds.drawPath(path, color.copy(alpha = 0.25f * g), style = Stroke(width * 3f, cap = StrokeCap.Round))
    } else if (Build.VERSION.SDK_INT >= 28) {
      ds.drawIntoCanvas { c ->
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
          style = android.graphics.Paint.Style.STROKE
          strokeWidth = width * 2.6f
          strokeCap = android.graphics.Paint.Cap.ROUND
          this.color = color.copy(alpha = (0.75f * g).coerceAtMost(1f)).toArgb()
          maskFilter = BlurMaskFilter(width * 3.2f + dp(6f), BlurMaskFilter.Blur.NORMAL)
        }
        c.nativeCanvas.drawPath(path.asAndroidPath(), p)
      }
    } else {
      for (i in 8 downTo 1) ds.drawPath(path, color.copy(alpha = 0.035f * g * (9 - i)), style = Stroke(width * (1f + i * 0.9f), cap = StrokeCap.Round))
    }
    ds.drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round))
  }

  fun glowDot(c: Offset, r: Float, color: Color = accent) {
    ds.drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.85f * glow), color.copy(alpha = 0.25f * glow), Color.Transparent), c, r * 3.2f), r * 3.2f, c)
    ds.drawCircle(Color.White, r, c)
  }

  fun drawIcon(c: Offset, s: Float, tint: Color = Color.White) =
    ds.translate(c.x - s / 2f, c.y - s / 2f) { with(icon) { draw(Size(s, s), colorFilter = ColorFilter.tint(tint)) } }

  /** Icon, number and name stacked around a point. */
  fun readout(c: Offset, big: Float = 24f, showName: Boolean = true, iconAbove: Boolean = true) {
    val pct = tm.measure(pctText, TextStyle(color = Color.White, fontSize = big.sp, fontWeight = FontWeight.SemiBold))
    val name = tm.measure(label, TextStyle(color = Color.White.copy(alpha = 0.8f), fontSize = (big * 0.46f).sp))
    val iconSize = dp(big * 0.85f)
    val total = (if (iconAbove) iconSize + dp(4f) else 0f) + pct.size.height + (if (showName) name.size.height else 0)
    var y = c.y - total / 2f
    if (iconAbove) { drawIcon(Offset(c.x, y + iconSize / 2f), iconSize); y += iconSize + dp(4f) }
    with(ds) { drawText(pct, topLeft = Offset(c.x - pct.size.width / 2f, y)) }
    y += pct.size.height
    if (showName) with(ds) { drawText(name, topLeft = Offset(c.x - name.size.width / 2f, y)) }
  }

  fun arc(c: Offset, r: Float, start: Float, sweep: Float) = Path().apply { arcTo(Rect(c, r), start, sweep, true) }

  /** A point on a circle; degrees, 0 = right, 90 = down. */
  fun onCircle(c: Offset, r: Float, deg: Float) = (deg * PI.toFloat() / 180f).let { Offset(c.x + r * cos(it), c.y + r * sin(it)) }

  /** Angle for a level along the edge side: bottom (0%) to top (100%). */
  fun edgeAngle(level: Float) = if (left) 90f + 180f * level else 90f - 180f * level

  // ---- Crescent Flame ----
  fun crescent() {
    val r = min(h * 0.34f, dp(125f))
    val c = Offset(ex(dp(18f) + r), h / 2f)
    val outer = Path().apply { addOval(Rect(c, r)) }
    val inner = Path().apply { addOval(Rect(Offset(c.x + dir * r * 0.42f, c.y), r * 0.86f)) }
    val moon = Path().apply { op(outer, inner, PathOperation.Difference) }
    // Warm halo, the dim moon, then the lit part rising from the bottom.
    ds.drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.20f * glow), Color.Transparent), c, r * 1.5f), r * 1.5f, c)
    ds.drawPath(moon, accent.copy(alpha = 0.16f))
    val top = c.y + r - 2f * r * v
    ds.clipRect(0f, top, w, h) { drawPath(moon, Brush.verticalGradient(listOf(light, accent, accent.copy(alpha = 0.8f)), top, c.y + r)) }
    // Glowing outer rim (the side facing the edge), brighter up to the level.
    glowPath(arc(c, r, edgeAngle(0f), if (left) 180f else -180f), accent.copy(alpha = 0.45f), dp(1.5f), 0.5f)
    glowPath(arc(c, r, edgeAngle(0f), (if (left) 180f else -180f) * v), accent, dp(2.5f))
    // The spark riding the rim.
    glowDot(onCircle(c, r, edgeAngle(v)), dp(5f))
    // Shimmer: a small light running round the moon.
    ds.drawCircle(light.copy(alpha = 0.5f), dp(2f), onCircle(c, r, edgeAngle(t)))
    readout(Offset(c.x + dir * r * 0.40f, c.y), big = 22f)
  }

  // ---- Eclipse ----
  fun eclipse() {
    val r = min(min(w, h) * 0.34f, dp(140f))
    val c = Offset(w / 2f, h / 2f)
    // Corona: grows with the level; the dark moon is see-through glass, darker in the middle.
    val corona = 0.25f + 0.55f * v
    ds.drawCircle(Brush.radialGradient(listOf(Color.Transparent, accent.copy(alpha = corona * 0.55f * glow), Color.Transparent), c, r * 1.45f), r * 1.45f, c)
    ds.drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.62f), Color.Black.copy(alpha = 0.48f), accent.copy(alpha = 0.18f)), c, r * 0.9f), r * 0.9f, c)
    glowPath(Path().apply { addOval(Rect(c, r * 0.9f)) }, accent.copy(alpha = 0.35f + 0.5f * v), dp(1.2f), 0.6f)
    // Shimmer of light travelling round the corona.
    val sh = t * 360f
    glowPath(arc(c, r * 0.9f, sh, 40f), light.copy(alpha = 0.55f), dp(1.5f), 0.7f)
    // The ring: faint full circle, then the swiped half lit up to the level.
    ds.drawCircle(Color.White.copy(alpha = 0.14f), r, c, style = Stroke(dp(2.5f)))
    glowPath(arc(c, r, 90f, (if (left) 180f else -180f) * v), accent, dp(4f))
    // Knob with the icon.
    val kp = onCircle(c, r, 90f + (if (left) 180f else -180f) * v)
    val kr = dp(17f)
    ds.drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.7f * glow), Color.Transparent), kp, kr * 2.4f), kr * 2.4f, kp)
    ds.drawCircle(accent, kr, kp)
    ds.drawCircle(Color.White.copy(alpha = 0.8f), kr, kp, style = Stroke(dp(1.5f)))
    drawIcon(kp, kr * 1.15f)
    readout(c, big = 30f, iconAbove = false)
  }

  // ---- Fan Blades ----
  fun fans() {
    val big = min(h * 0.40f, dp(150f))
    val c = Offset(ex(big * 0.45f), h / 2f)
    val n = 12
    val lit = (v * n).roundToInt()
    for (i in 0 until n) {
      // Blades fan from the bottom (i = 0) to the top, opening into the screen.
      val a0 = if (left) 90f - (180f / n) * i else 90f + (180f / n) * i
      val sweep = (if (left) -1f else 1f) * (180f / n - 2.5f)
      val blade = Path().apply {
        arcTo(Rect(c, big), a0, sweep, true)
        arcTo(Rect(c, big * 0.5f), a0 + sweep, -sweep, false)
        close()
      }
      if (i < lit) {
        val f = i / (n - 1f)
        ds.drawPath(blade, Brush.radialGradient(listOf(lerp(accent, Color.White, 0.25f), accent, accent.copy(alpha = 0.7f)), c, big))
        if (i == lit - 1) glowPath(blade, light, dp(1.2f), 0.9f)
        else ds.drawPath(blade, Color.White.copy(alpha = 0.15f + 0.1f * f), style = Stroke(dp(0.8f)))
      } else {
        ds.drawPath(blade, Color.White.copy(alpha = 0.07f))
        ds.drawPath(blade, Color.White.copy(alpha = 0.10f), style = Stroke(dp(0.8f)))
      }
    }
    ds.drawCircle(Color.Black.copy(alpha = 0.62f), big * 0.45f, c)
    ds.drawCircle(accent.copy(alpha = 0.5f), big * 0.45f, c, style = Stroke(dp(1.2f)))
    readout(Offset(c.x + dir * big * 0.08f, c.y), big = 20f, showName = false)
  }

  // ---- Eclipse Orbital ----
  fun orbital() {
    val r = min(h * 0.33f, dp(120f))
    val c = Offset(ex(dp(14f) + r), h / 2f)
    ds.drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Black.copy(alpha = 0.2f), Color.Transparent), c, r * 1.1f), r * 1.1f, c)
    // Two thin orbits on the edge side, slightly offset, and a faint inner orbit.
    ds.drawCircle(Color.White.copy(alpha = 0.08f), r * 0.82f, c, style = Stroke(dp(1f)))
    glowPath(arc(c, r, edgeAngle(0f), if (left) 180f else -180f), accent.copy(alpha = 0.55f), dp(1.3f), 0.5f)
    glowPath(arc(Offset(c.x + dir * dp(6f), c.y), r * 1.06f, edgeAngle(0.1f), if (left) 150f else -150f), accent.copy(alpha = 0.35f), dp(1f), 0.4f)
    glowPath(arc(c, r, edgeAngle(0f), (if (left) 180f else -180f) * v), accent, dp(2.2f))
    // The planet at the level, with a little moon circling it.
    val p = onCircle(c, r, edgeAngle(v))
    glowDot(p, dp(7f), accent)
    ds.drawCircle(lerp(accent, Color.White, 0.6f), dp(7f), p)
    ds.drawCircle(Color.White.copy(alpha = 0.8f), dp(2f), onCircle(p, dp(14f), t * 360f))
    readout(c, big = 24f)
  }

  // ---- Aura Wave ----
  fun aura() {
    val base = Offset(ex(dp(30f)), h * 0.62f)
    val len = min(h * 0.55f, dp(210f))
    val n = 6
    val spread = 25f + 75f * v
    for (i in 0 until n) {
      val f = i / (n - 1f)
      val deg = -90f + dir * (5f + spread * f) // up, opening into the screen
      val tip = onCircle(base, len * (1f - 0.12f * f), deg)
      val ctrl = onCircle(base, len * 0.55f, deg + dir * 28f)
      val ctrl2 = onCircle(base, len * 0.45f, deg + dir * 6f)
      val feather = Path().apply {
        moveTo(base.x, base.y)
        quadraticBezierTo(ctrl.x, ctrl.y, tip.x, tip.y)
        quadraticBezierTo(ctrl2.x, ctrl2.y, base.x, base.y)
        close()
      }
      val sway = 0.08f * sin((t * 2f * PI.toFloat()) + i)
      val alpha = (0.25f + 0.6f * v) * (1f - 0.1f * f) + sway
      ds.drawPath(feather, Brush.linearGradient(listOf(accent.copy(alpha = alpha.coerceIn(0f, 1f)), lerp(accent, Color.White, 0.4f).copy(alpha = alpha * 0.6f), Color.Transparent), base, tip))
      glowPath(Path().apply { moveTo(base.x, base.y); quadraticBezierTo(ctrl.x, ctrl.y, tip.x, tip.y) }, accent.copy(alpha = 0.6f * (0.4f + 0.6f * v)), dp(1f), 0.5f)
    }
    readout(Offset(base.x + dir * dp(46f), base.y + dp(40f)), big = 22f, showName = false)
  }

  // ---- Dual Halo ----
  fun halo() {
    val r = min(h * 0.30f, dp(105f))
    val c = Offset(ex(dp(18f) + r), h / 2f)
    ds.drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.25f * glow), Color.Transparent), c, r * 1.5f), r * 1.5f, c)
    ds.drawCircle(Color.Black.copy(alpha = 0.55f), r * 0.78f, c)
    val ticks = 60
    val lit = (v * ticks).roundToInt()
    for (i in 0 until ticks) {
      val deg = -90f + i * 360f / ticks
      val on = i < lit
      val a = onCircle(c, r * 0.84f, deg)
      val b = onCircle(c, r * (if (i % 5 == 0) 0.98f else 0.94f), deg)
      ds.drawLine(if (on) lerp(accent, Color.White, 0.15f) else Color.White.copy(alpha = 0.16f), a, b, strokeWidth = dp(if (on) 2.2f else 1.4f), cap = StrokeCap.Round)
    }
    glowPath(Path().apply { addOval(Rect(c, r * 1.06f)) }, accent.copy(alpha = 0.5f), dp(1.2f), 0.6f)
    glowPath(arc(c, r * 1.06f, -90f, 360f * v), accent, dp(2.2f))
    readout(c, big = 22f, showName = false)
  }

  // ---- Precision Arc ----
  fun precision() {
    val r = min(h * 0.42f, dp(165f))
    val c = Offset(ex(-r * 0.18f), h / 2f)
    // The scale runs on the screen side of the circle: bottom (0) to top (100).
    val a0 = if (left) 65f else 115f
    val sweep = if (left) -130f else 130f
    fun angle(level: Float) = a0 + sweep * level
    ds.drawPath(arc(c, r, a0, sweep), Color.White.copy(alpha = 0.18f), style = Stroke(dp(2f)))
    glowPath(arc(c, r, a0, sweep * v), accent, dp(3f))
    for (i in 0..50) {
      val level = i / 50f
      val major = i % 5 == 0
      val deg = angle(level)
      val p1 = onCircle(c, r - dp(if (major) 12f else 7f), deg)
      val p2 = onCircle(c, r - dp(2f), deg)
      ds.drawLine(if (level <= v) lerp(accent, Color.White, 0.2f) else Color.White.copy(alpha = 0.3f), p1, p2, strokeWidth = dp(if (major) 1.6f else 1f))
      if (i % 10 == 0) {
        val num = tm.measure("${i * 2}", TextStyle(color = Color.White.copy(alpha = 0.75f), fontSize = 10.sp))
        val lp = onCircle(c, r - dp(24f), deg)
        with(ds) { drawText(num, topLeft = Offset(lp.x - num.size.width / 2f, lp.y - num.size.height / 2f)) }
      }
    }
    glowDot(onCircle(c, r, angle(v)), dp(5.5f))
    readout(onCircle(c, r - dp(78f), angle(0.5f)), big = 22f, showName = false)
  }

  // ---- Spirit Beasts ----
  fun beasts(art: ImageBitmap?, cxF: Float, cyF: Float, rF: Float) {
    val ih = min(h * 0.8f, dp(300f))
    var ring: Offset
    var rr: Float
    if (art != null) {
      val iw = ih * art.width / art.height
      val x0 = if (left) dp(6f) else w - dp(6f) - iw
      val y0 = h / 2f - ih / 2f
      // Breathing light on the spirit.
      val breathe = 0.85f + 0.15f * sin(t * 2f * PI.toFloat())
      ds.drawImage(
        art, IntOffset.Zero, IntSize(art.width, art.height),
        dstOffset = IntOffset(x0.roundToInt(), y0.roundToInt()), dstSize = IntSize(iw.roundToInt(), ih.roundToInt()),
        alpha = (0.55f + 0.45f * v) * breathe
      )
      ring = Offset(x0 + iw * cxF, y0 + ih * cyF)
      rr = iw * rF
    } else {
      rr = min(h * 0.18f, dp(70f))
      ring = Offset(ex(dp(30f) + rr), h / 2f + dp(20f))
    }
    ds.drawCircle(Color.Black.copy(alpha = 0.5f), rr * 0.92f, ring)
    for (i in 0 until 48) {
      val deg = -90f + i * 7.5f
      val on = i / 48f < v
      ds.drawLine(if (on) accent else Color.White.copy(alpha = 0.18f), onCircle(ring, rr * 1.05f, deg), onCircle(ring, rr * (if (i % 4 == 0) 1.16f else 1.11f), deg), strokeWidth = dp(1.2f))
    }
    ds.drawCircle(Color.White.copy(alpha = 0.12f), rr, ring, style = Stroke(dp(2f)))
    glowPath(arc(ring, rr, -90f, 360f * v), accent, dp(3f))
    glowDot(onCircle(ring, rr, -90f + 360f * v), dp(4f))
    readout(ring, big = 20f, showName = false)
  }
}
