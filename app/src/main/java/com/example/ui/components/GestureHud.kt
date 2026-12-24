package com.example.ui.components

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** How the volume and brightness swipes look (Settings → Player and gestures). */
object HudStyle {
  /** Key, name, one-line description. */
  val styles =
    listOf(
      Triple("dial", "Dial", "A rotary dial rolls in from the edge"),
      Triple("liquid", "Liquid", "A glass tube that fills with light"),
      Triple("orbit", "Orbit", "A glowing ring in the middle"),
      Triple("matrix", "Dot matrix", "LED dots, like a retro display"),
      Triple("edge", "Edge glow", "A thin line of light along the edge"),
      Triple("classic", "Classic", "The simple pill with a number")
    )

  private var sp: SharedPreferences? = null
  private val _style = MutableStateFlow("dial")
  val style: StateFlow<String> = _style.asStateFlow()
  private val _haptics = MutableStateFlow(true)
  /** A soft tick every 10%. */
  val haptics: StateFlow<Boolean> = _haptics.asStateFlow()

  fun init(context: Context) {
    if (sp != null) return
    sp = context.applicationContext.getSharedPreferences("gesture_hud", Context.MODE_PRIVATE).also {
      _style.value = it.getString("style", "dial") ?: "dial"
      _haptics.value = it.getBoolean("haptics", true)
    }
  }

  fun setStyle(s: String) { _style.value = s; sp?.edit()?.putString("style", s)?.apply() }
  fun setHaptics(on: Boolean) { _haptics.value = on; sp?.edit()?.putBoolean("haptics", on)?.apply() }
}

private val Amber = Color(0xFFFFC24A)
private val Aqua = Color(0xFF38D9F5)
private val Ink = Color(0xFF0E1014)

/** Brightness is warm amber, volume cool aqua. */
fun hudColor(brightness: Boolean) = if (brightness) Amber else Aqua

/**
 * The volume / brightness display. Fills its container: the dial and edge styles hug the left
 * edge for brightness and the right edge for volume; the others sit in the middle.
 */
@Composable
fun GestureHud(style: String, brightness: Boolean, value: Float, modifier: Modifier = Modifier, haptics: Boolean = true) {
  val v by animateFloatAsState(value.coerceIn(0f, 1f), spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow), label = "hud")
  val haptic = LocalHapticFeedback.current
  var lastStep by remember { mutableIntStateOf(-1) }
  LaunchedEffect((value * 10).toInt()) {
    val step = (value * 10).toInt()
    if (haptics && lastStep >= 0 && step != lastStep) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    lastStep = step
  }
  // Styles from downloaded packs (1.3): "pack:<pack>/<style>".
  if (style.startsWith("pack:")) {
    val found = com.example.core.packs.Packs.slider(style)
    if (found != null) { PackHud(found.first, found.second, brightness, v, modifier); return }
  }
  when (style) {
    "liquid" -> LiquidHud(brightness, v, modifier)
    "orbit" -> OrbitHud(brightness, v, modifier)
    "matrix" -> MatrixHud(brightness, v, modifier)
    "edge" -> EdgeHud(brightness, v, modifier)
    else -> DialHud(brightness, v, modifier)
  }
}

// ---------------- Dial ----------------

@Composable
private fun DialHud(brightness: Boolean, v: Float, modifier: Modifier) {
  val tm = rememberTextMeasurer()
  val accent = hudColor(brightness)
  BoxWithConstraints(modifier.fillMaxSize()) {
    val numStyle = TextStyle(color = Color.White, fontSize = (min(maxHeight.value, 320f) / 26f).coerceIn(7f, 13f).sp, fontWeight = FontWeight.Medium)
    Canvas(Modifier.fillMaxSize()) {
      val dir = if (brightness) 1f else -1f
      val r = min(min(size.height * 0.44f, size.width * 0.42f), 130.dp.toPx())
      val c = Offset(if (brightness) 0f else size.width, size.height / 2f)
      // Soft light around the dial.
      drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.32f), Color.Transparent), c, r * 1.5f), r * 1.5f, c)
      drawCircle(Ink.copy(alpha = 0.94f), r, c)
      drawCircle(Color.White.copy(alpha = 0.10f), r, c, style = Stroke(r * 0.012f))
      val step = 2.4f
      val cur = v * 100f
      for (i in 0..100) {
        val a = (i - cur) * step
        if (abs(a) > 86f) continue
        val rad = a * PI.toFloat() / 180f
        val fade = (1f - abs(a) / 90f).coerceIn(0f, 1f)
        val major = i % 5 == 0
        val r1 = r * (if (major) 0.80f else 0.86f)
        val r2 = r * 0.94f
        val cx = cos(rad); val sy = sin(rad)
        val filled = i <= cur
        drawLine(
          (if (filled) accent else Color.White).copy(alpha = (if (filled) 0.95f else 0.55f) * fade),
          Offset(c.x + dir * r1 * cx, c.y + r1 * sy),
          Offset(c.x + dir * r2 * cx, c.y + r2 * sy),
          strokeWidth = r * (if (major) 0.012f else 0.007f),
          cap = StrokeCap.Round
        )
        if (major) {
          val label = tm.measure(i.toString(), numStyle.copy(color = Color.White.copy(alpha = 0.85f * fade)))
          val rn = r * 0.68f
          val p = Offset(c.x + dir * rn * cx, c.y + rn * sy)
          rotate(if (brightness) a else -a, p) {
            drawText(label, topLeft = Offset(p.x - label.size.width / 2f, p.y - label.size.height / 2f))
          }
        }
      }
      // Pointer at the middle.
      drawLine(accent, Offset(c.x + dir * r * 0.97f, c.y), Offset(c.x + dir * r * 1.07f, c.y), strokeWidth = r * 0.02f, cap = StrokeCap.Round)
      // Hub with the value in LED dots.
      drawCircle(Brush.radialGradient(listOf(Color(0xFF1B1E25), Ink), c, r * 0.5f), r * 0.5f, c)
      val digits = (cur + 0.5f).toInt().toString()
      val dot = min(r * 0.03f, r * 0.40f / (digits.length * 6 * 1.9f))
      val w = dotTextWidth(digits, dot)
      val mid = if (brightness) r * 0.25f else size.width - r * 0.25f
      drawDots(digits, Offset(mid - w / 2f, c.y - dot * 1.9f * 3.5f), dot, Color.White)
      val iconDot = r * 0.018f
      drawDots(if (brightness) "☀" else "♪", Offset(mid - dotTextWidth("☀", iconDot) / 2f, c.y - r * 0.36f), iconDot, accent)
    }
  }
}

// ---------------- Liquid ----------------

@Composable
private fun LiquidHud(brightness: Boolean, v: Float, modifier: Modifier) {
  val accent = hudColor(brightness)
  val t = rememberInfiniteTransition(label = "liquid")
  val phase by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "phase")
  val bubbles by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "bub")
  Canvas(modifier.fillMaxSize()) {
    val h = min(size.height * 0.62f, 220.dp.toPx())
    val w = (h * 0.24f).coerceAtMost(size.width * 0.16f)
    val x = if (brightness) size.width * 0.10f else size.width * 0.90f - w
    val top = (size.height - h) / 2f
    val corner = CornerRadius(w / 2f, w / 2f)
    drawRoundRect(Ink.copy(alpha = 0.55f), Offset(x, top), Size(w, h), corner)
    val tube = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(x, top, x + w, top + h, corner)) }
    clipPath(tube) {
      val level = top + h * (1f - v)
      val wave = Path().apply {
        moveTo(x, size.height)
        var px = x
        while (px <= x + w + 1f) {
          lineTo(px, level + sin(phase + (px - x) / w * 2f * PI.toFloat()) * w * 0.07f * (if (v in 0.02f..0.98f) 1f else 0f))
          px += 2f
        }
        lineTo(x + w, size.height)
        close()
      }
      drawPath(wave, Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0.55f)), level, top + h))
      for (i in 0 until 6) {
        val p = (bubbles + i / 6f) % 1f
        val by = top + h - p * (top + h - level)
        if (by > level) drawCircle(Color.White.copy(alpha = 0.35f * (1f - p)), w * (0.04f + (i % 3) * 0.02f), Offset(x + w * (0.2f + 0.6f * ((i * 37) % 10) / 10f), by))
      }
    }
    drawRoundRect(Color.White.copy(alpha = 0.28f), Offset(x, top), Size(w, h), corner, style = Stroke(w * 0.04f))
    // Glass shine.
    drawRoundRect(Color.White.copy(alpha = 0.12f), Offset(x + w * 0.18f, top + h * 0.06f), Size(w * 0.12f, h * 0.5f), CornerRadius(w, w))
    val digits = (v * 100f + 0.5f).toInt().toString()
    val dot = w * 0.075f
    drawDots(digits, Offset(x + w / 2f - dotTextWidth(digits, dot) / 2f, top - dot * 9f), dot, Color.White)
    drawDots(if (brightness) "☀" else "♪", Offset(x + w / 2f - dotTextWidth("☀", dot) / 2f, top + h + dot * 2.5f), dot, accent)
  }
}

// ---------------- Orbit ----------------

@Composable
private fun OrbitHud(brightness: Boolean, v: Float, modifier: Modifier) {
  val accent = hudColor(brightness)
  val tm = rememberTextMeasurer()
  val t = rememberInfiniteTransition(label = "orbit")
  val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "spin")
  BoxWithConstraints(modifier.fillMaxSize()) {
    val big = TextStyle(color = Color.White, fontSize = (min(maxWidth.value, maxHeight.value) / 7f).coerceIn(12f, 26f).sp, fontWeight = FontWeight.Bold)
    Canvas(Modifier.fillMaxSize()) {
      // At most ~180 dp across, so it doesn't cover the video.
      val r = min(min(size.width, size.height) * 0.26f, 70.dp.toPx())
      val c = center
      drawCircle(Ink.copy(alpha = 0.72f), r * 1.28f, c)
      drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.22f * v + 0.05f), Color.Transparent), c, r * 1.6f), r * 1.6f, c)
      val sw = r * 0.13f
      val tl = Offset(c.x - r, c.y - r)
      drawArc(Color.White.copy(alpha = 0.12f), 135f, 270f, false, tl, Size(r * 2, r * 2), style = Stroke(sw, cap = StrokeCap.Round))
      drawArc(
        Brush.sweepGradient(listOf(accent.copy(alpha = 0.3f), accent, Color.White, accent.copy(alpha = 0.3f)), c),
        135f, 270f * v, false, tl, Size(r * 2, r * 2), style = Stroke(sw, cap = StrokeCap.Round)
      )
      val head = (135f + 270f * v) * PI.toFloat() / 180f
      val hp = Offset(c.x + r * cos(head), c.y + r * sin(head))
      drawCircle(accent.copy(alpha = 0.35f), sw * 1.4f, hp)
      drawCircle(Color.White, sw * 0.42f, hp)
      // Small satellites circling.
      for (i in 0 until 3) {
        val a = (spin + i * 120f) * PI.toFloat() / 180f
        drawCircle(accent.copy(alpha = 0.6f), sw * 0.18f, Offset(c.x + r * 1.18f * cos(a), c.y + r * 1.18f * sin(a)))
      }
      val label = tm.measure("${(v * 100 + 0.5f).toInt()}", big)
      drawText(label, topLeft = Offset(c.x - label.size.width / 2f, c.y - label.size.height / 2f))
      val dot = r * 0.045f
      drawDots(if (brightness) "☀" else "♪", Offset(c.x - dotTextWidth("☀", dot) / 2f, c.y + r * 0.42f), dot, accent)
    }
  }
}

// ---------------- Dot matrix ----------------

@Composable
private fun MatrixHud(brightness: Boolean, v: Float, modifier: Modifier) {
  val accent = hudColor(brightness)
  Canvas(modifier.fillMaxSize()) {
    val cols = 24
    val rows = 5
    // A small panel near the top centre (never more than ~260 dp wide), so the video stays visible.
    val dot = min(min(size.width * 0.62f / (cols * 2.2f), size.height * 0.05f), 4.5.dp.toPx())
    val gap = dot * 2.2f
    val w = cols * gap
    val left = (size.width - w) / 2f
    val top = size.height * 0.08f + gap * 6.2f
    drawRoundRect(Ink.copy(alpha = 0.82f), Offset(left - gap * 1.2f, top - gap * 6.2f), Size(w + gap * 2.4f, rows * gap + gap * 7.6f), CornerRadius(gap * 2, gap * 2))
    val lit = v * cols
    for (cI in 0 until cols) for (rI in 0 until rows) {
      // A rising bar graph: columns further right stand taller.
      val tall = 1 + (cI * rows) / cols
      val on = cI < lit && (rows - rI) <= tall
      val p = Offset(left + cI * gap + gap / 2f, top + rI * gap)
      drawCircle(if (on) accent else Color.White.copy(alpha = 0.10f), dot / 2f * (if (on) 1.15f else 1f), p)
    }
    val digits = "${(v * 100 + 0.5f).toInt()}%"
    val d2 = dot * 0.9f
    drawDots(digits, Offset(left + w - dotTextWidth(digits, d2), top - gap * 5f), d2, Color.White)
    drawDots(if (brightness) "☀" else "♪", Offset(left, top - gap * 5f), d2, accent)
  }
}

// ---------------- Edge glow ----------------

@Composable
private fun EdgeHud(brightness: Boolean, v: Float, modifier: Modifier) {
  val accent = hudColor(brightness)
  Canvas(modifier.fillMaxSize()) {
    val h = size.height * 0.7f
    val top = (size.height - h) / 2f
    val x = if (brightness) size.width * 0.018f else size.width * 0.982f
    val sw = (size.width * 0.008f).coerceIn(3f, 9f)
    drawLine(Color.White.copy(alpha = 0.18f), Offset(x, top), Offset(x, top + h), sw, StrokeCap.Round)
    val y = top + h * (1f - v)
    // Glow behind the lit part.
    drawLine(accent.copy(alpha = 0.25f), Offset(x, y), Offset(x, top + h), sw * 4f, StrokeCap.Round)
    drawLine(Brush.verticalGradient(listOf(Color.White, accent), y, top + h), Offset(x, y), Offset(x, top + h), sw, StrokeCap.Round)
    drawCircle(Color.White, sw * 1.2f, Offset(x, y))
    // A small bubble with the number follows the level.
    val digits = "${(v * 100 + 0.5f).toInt()}"
    val dot = sw * 0.55f
    val bw = dotTextWidth(digits, dot) + dot * 6
    val bh = dot * 13f
    val bx = if (brightness) x + sw * 4f else x - sw * 4f - bw
    drawRoundRect(Ink.copy(alpha = 0.85f), Offset(bx, y - bh / 2f), Size(bw, bh), CornerRadius(bh / 2f, bh / 2f))
    drawDots(digits, Offset(bx + dot * 3f, y - dot * 3.5f * 1.2f + dot * 0.6f), dot, accent)
  }
}

// ---------------- LED dot font ----------------

private val glyphs: Map<Char, List<String>> =
  mapOf(
    '0' to listOf(".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###."),
    '1' to listOf("..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###."),
    '2' to listOf(".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####"),
    '3' to listOf("####.", "....#", "....#", ".###.", "....#", "....#", "####."),
    '4' to listOf("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#."),
    '5' to listOf("#####", "#....", "####.", "....#", "....#", "#...#", ".###."),
    '6' to listOf("..##.", ".#...", "#....", "####.", "#...#", "#...#", ".###."),
    '7' to listOf("#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#..."),
    '8' to listOf(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."),
    '9' to listOf(".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##.."),
    '%' to listOf("##...", "##..#", "...#.", "..#..", ".#...", "#..##", "...##"),
    '☀' to listOf("#.#.#", ".###.", "#####", "#####", "#####", ".###.", "#.#.#"),
    '♪' to listOf("..###", "..#.#", "..#..", "..#..", "###..", "###..", ".#...")
  )

private fun dotTextWidth(text: String, dot: Float): Float = text.length * 6 * dot * 1.9f - dot * 1.9f

/** Draws text in round LED dots; [dot] is the dot diameter. */
private fun DrawScope.drawDots(text: String, topLeft: Offset, dot: Float, color: Color) {
  val pitch = dot * 1.9f
  text.forEachIndexed { i, ch ->
    val g = glyphs[ch] ?: return@forEachIndexed
    val ox = topLeft.x + i * 6 * pitch
    g.forEachIndexed { row, line ->
      line.forEachIndexed { col, px ->
        val p = Offset(ox + col * pitch + dot / 2f, topLeft.y + row * pitch + dot / 2f)
        if (px == '#') drawCircle(color, dot / 2f, p) else drawCircle(color.copy(alpha = 0.08f), dot / 2f, p)
      }
    }
  }
}

/** A small looping preview for the style picker in Settings. */
@Composable
fun GestureHudPreview(style: String, modifier: Modifier = Modifier) {
  val t = rememberInfiniteTransition(label = "preview")
  val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = LinearEasing)), label = "p")
  // Up, pause, down: like a real swipe.
  val v = 0.2f + 0.6f * (0.5f - 0.5f * cos(p * 2 * PI.toFloat()))
  val brightness = (style.hashCode() and 1) == 0
  GestureHud(style, brightness, v, modifier, haptics = false)
}
