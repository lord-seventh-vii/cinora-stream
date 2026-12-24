package com.example.ui.ambience

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Every scene the picker offers. The first three entries are choices, not scenes. */
val AMBIENCE_CHOICES =
  listOf(
    "None", "Auto (time of day)", "Surprise me", "Smart (from video)",
    "Rainy city (real)", "Your video or photo",
    "Rain", "Countryside", "Visualiser", "Snowfall", "Starry night", "Fireflies", "Ocean",
    "Cherry blossom", "Campfire embers", "Aurora", "Autumn leaves", "Neon city", "Lava lamp",
    "Nebula", "Lanterns", "Train window", "Koi pond", "Kites", "Chai steam", "Paper planes",
    "Desert night", "Ink in water", "Retro VHS"
  )

private val SCENES = AMBIENCE_CHOICES.drop(4).filter { it != "Your video or photo" }

/**
 * Turns the chosen setting into the scene to draw right now.
 * [musicModes] links Music modes to scenes; [title] is used by "Smart".
 */
fun resolveAmbience(choice: String, title: String?, musicModes: Set<String>): String {
  if (choice == "None") return "None"
  if ("Rainy mood" in musicModes || "Lo-fi" in musicModes) return "Rainy city (real)"
  val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
  return when (choice) {
    "Auto (time of day)" -> when (hour) {
      in 5..10 -> "Cherry blossom"
      in 11..16 -> "Countryside"
      in 17..19 -> "Lanterns"
      else -> "Starry night"
    }
    "Surprise me" -> SCENES[java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_YEAR) % SCENES.size]
    "Smart (from video)" -> smartPick(title.orEmpty(), hour)
    else -> choice
  }
}

private fun smartPick(title: String, hour: Int): String {
  val t = title.lowercase()
  fun has(vararg w: String) = w.any { it in t }
  return when {
    has("rain", "lofi", "lo-fi", "barish", "baarish", "monsoon", "sad") -> "Rainy city (real)"
    has("christmas", "snow", "winter", "december") -> "Snowfall"
    has("diwali", "deepavali", "lantern", "festival") -> "Lanterns"
    has("ocean", "sea", "beach", "waves") -> "Ocean"
    has("love", "romantic", "ishq", "pyaar", "valentine") -> "Cherry blossom"
    has("night", "sleep", "moon", "chill") -> "Starry night"
    has("party", "dj", "remix", "edm", "dance", "beat", "bass") -> "Visualiser"
    has("drive", "city", "neon") -> "Neon city"
    has("chai", "tea", "coffee", "morning") -> "Chai steam"
    has("kite", "sankranti", "patang") -> "Kites"
    has("travel", "train", "journey", "village") -> "Train window"
    has("space", "galaxy", "universe") -> "Nebula"
    else -> if (hour in 6..17) "Countryside" else "Starry night"
  }
}

// ---- small helpers ----

private fun fract(x: Float) = x - floor(x)

/** Repeatable random number 0..1 for a given index. */
private fun h(i: Int, salt: Int = 0): Float {
  var x = i * 374761393 + salt * 668265263
  x = (x xor (x ushr 13)) * 1274126177
  x = x xor (x ushr 16)
  return (x and 0xFFFFFF) / 16777215f
}

/**
 * Draws an animated scene. Time runs only while the scene is shown; with [paused] it holds still
 * (used for Battery Saver). Reading time only inside the drawing keeps it from rebuilding the screen.
 */
@Composable
fun AmbienceScene(
  scene: String,
  modifier: Modifier = Modifier,
  speed: Float = 1f,
  blurDp: Float = 0f,
  opacity: Float = 1f,
  paused: Boolean = false,
  level: () -> Float = { 0f },
  customUri: String? = null,
  customIsPhoto: Boolean = false,
  stillPreview: Boolean = false
) {
  if (scene == "None") return
  // Ambiences from downloaded packs (1.3).
  val packDef = if (scene.startsWith("pack:")) com.example.core.packs.Packs.ambience(scene)?.first else null
  if (scene.startsWith("pack:") && packDef == null) return
  // Real, filmed scenes.
  val real = REAL_AMBIENCES[scene]
  if (real != null || scene == CUSTOM_AMBIENCE) {
    val ctx = LocalContext.current
    if (stillPreview) {
      if (real != null) {
        androidx.compose.foundation.Image(
          painter = androidx.compose.ui.res.painterResource(com.example.R.drawable.amb_rainy_city_thumb),
          contentDescription = null,
          contentScale = androidx.compose.ui.layout.ContentScale.Crop,
          modifier = modifier
        )
      } else if (customUri != null) {
        coil.compose.AsyncImage(model = customUri, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = modifier)
      }
      return
    }
    val uri = if (real != null) rawAmbienceUri(ctx, real) else customUri ?: return
    AmbienceVideo(uri = uri, modifier = modifier, blurDp = blurDp, opacity = opacity, paused = paused, isPhoto = real == null && customIsPhoto)
    return
  }
  var time by remember { mutableFloatStateOf(0f) }
  LaunchedEffect(paused, speed) {
    if (paused) return@LaunchedEffect
    var last = 0L
    while (true) {
      withFrameNanos { now ->
        if (last != 0L) time += ((now - last) / 1_000_000_000f) * speed
        last = now
      }
    }
  }
  Box(
    modifier =
      modifier
        .graphicsLayer { alpha = opacity }
        .then(if (blurDp > 0.5f) Modifier.blur(blurDp.dp) else Modifier)
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val t = time
      when (scene) {
        "Rain" -> rain(t)
        "Countryside" -> countryside(t)
        "Visualiser" -> visualiser(t, level())
        "Snowfall" -> snowfall(t)
        "Starry night" -> starry(t)
        "Fireflies" -> fireflies(t)
        "Ocean" -> ocean(t)
        "Cherry blossom" -> petals(t, listOf(Color(0xFFFFD6E5), Color(0xFFFFB3CC), Color(0xFFFFFFFF)), Color(0xFFFFC7DA), Color(0xFFB8C6FF))
        "Campfire embers" -> embers(t)
        "Aurora" -> aurora(t)
        "Autumn leaves" -> petals(t, listOf(Color(0xFFE76F51), Color(0xFFF4A261), Color(0xFFD62828), Color(0xFFE9C46A)), Color(0xFFFFD8A8), Color(0xFF8D5A3B), big = true)
        "Neon city" -> neonCity(t)
        "Lava lamp" -> lavaLamp(t)
        "Nebula" -> nebula(t)
        "Lanterns" -> lanterns(t)
        "Train window" -> trainWindow(t)
        "Koi pond" -> koiPond(t)
        "Kites" -> kites(t)
        "Chai steam" -> chaiSteam(t)
        "Paper planes" -> paperPlanes(t)
        "Desert night" -> desertNight(t)
        "Ink in water" -> inkInWater(t)
        "Retro VHS" -> retroVhs(t)
        else -> if (packDef != null) drawPackAmbience(packDef, t)
      }
    }
  }
}

/** Whether animations should rest to save battery. */
@Composable
fun rememberBatterySaving(): Boolean {
  val context = LocalContext.current
  return remember {
    val pm = context.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
    val bm = context.getSystemService(android.content.Context.BATTERY_SERVICE) as? android.os.BatteryManager
    val low = (bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100) in 1..15
    (pm?.isPowerSaveMode == true) || low
  }
}

// ---------------- scenes ----------------

private fun DrawScope.sky(a: Color, b: Color) = drawRect(Brush.verticalGradient(listOf(a, b)))

private fun DrawScope.sky(a: Color, b: Color, c: Color) = drawRect(Brush.verticalGradient(listOf(a, b, c)))

private fun DrawScope.rain(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF1B2333), Color(0xFF2B3A4F), Color(0xFF3A4A5E))
  // lightning: one strike roughly every 7 seconds, at a different place each time
  val slot = floor(t / 7f).toInt()
  val local = t - slot * 7f
  if (h(slot, 3) > 0.25f && local < 0.45f) {
    val flash = if (local < 0.08f || local in 0.16f..0.22f) 1f else 0.25f
    drawRect(Color.White.copy(alpha = 0.32f * flash))
    val x0 = w * (0.15f + 0.7f * h(slot, 5))
    val path = Path().apply {
      moveTo(x0, 0f)
      var x = x0
      var y = 0f
      for (k in 1..9) {
        x += (h(slot * 13 + k, 7) - 0.5f) * w * 0.12f
        y = hh * 0.72f * k / 9f
        lineTo(x, y)
      }
    }
    drawPath(path, Color.White.copy(alpha = 0.9f * flash), style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
    drawPath(path, Color(0xFFB9D2FF).copy(alpha = 0.35f * flash), style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round))
  }
  // distant ground
  drawRect(Color(0xFF151B26), topLeft = Offset(0f, hh * 0.72f), size = Size(w, hh * 0.28f))
  // falling rain behind the glass
  for (i in 0 until 70) {
    val x = w * h(i, 11)
    val y = hh * fract(h(i, 12) + t * (0.9f + h(i, 13)))
    drawLine(Color.White.copy(alpha = 0.18f), Offset(x, y), Offset(x - 6f, y + 26f), strokeWidth = 1.2f)
  }
  // still beads on the glass
  for (i in 0 until 55) {
    val r = (1.5f + 3.5f * h(i, 21)).dp.toPx()
    val c = Offset(w * h(i, 22), hh * h(i, 23))
    drawCircle(Color.White.copy(alpha = 0.10f), r, c)
    drawCircle(Color.White.copy(alpha = 0.35f), r * 0.35f, c + Offset(-r * 0.3f, -r * 0.3f))
  }
  // drops running down the glass with a trail
  for (i in 0 until 16) {
    val x = w * h(i, 31) + sin(t * 0.7f + i) * 3f
    val y = hh * fract(h(i, 32) + t * (0.05f + 0.07f * h(i, 33)))
    val r = (3f + 3f * h(i, 34)).dp.toPx()
    drawLine(Color.White.copy(alpha = 0.10f), Offset(x, y - hh * 0.12f), Offset(x, y), strokeWidth = r * 0.7f, cap = StrokeCap.Round)
    drawCircle(Color.White.copy(alpha = 0.22f), r, Offset(x, y))
    drawCircle(Color.White.copy(alpha = 0.55f), r * 0.32f, Offset(x - r * 0.3f, y - r * 0.35f))
  }
  // frosted edge
  drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.08f)), center = center, radius = max(w, hh) * 0.8f))
}

private fun DrawScope.countryside(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF8EC5FF), Color(0xFFCDE8FF), Color(0xFFFFF4D6))
  drawCircle(Color(0xFFFFF1B8), w * 0.09f, Offset(w * 0.8f, hh * 0.18f))
  drawCircle(Color(0xFFFFF1B8).copy(alpha = 0.25f), w * 0.18f, Offset(w * 0.8f, hh * 0.18f))
  // drifting clouds
  for (i in 0 until 4) {
    val x = (fract(h(i, 41) + t * 0.008f * (1f + i)) * 1.4f - 0.2f) * w
    val y = hh * (0.08f + 0.18f * h(i, 42))
    for (k in 0 until 3) drawCircle(Color.White.copy(alpha = 0.75f), w * (0.05f + 0.02f * k), Offset(x + k * w * 0.05f, y + (k % 2) * 6f))
  }
  fun hill(base: Float, amp: Float, freq: Float, color: Color, shift: Float) {
    val p = Path().apply {
      moveTo(0f, hh)
      var x = 0f
      while (x <= w + 10f) {
        lineTo(x, hh * base + sin(x / w * freq + shift) * hh * amp)
        x += 12f
      }
      lineTo(w, hh)
      close()
    }
    drawPath(p, color)
  }
  hill(0.55f, 0.04f, 4f, Color(0xFF9BC98B), 0.5f)
  hill(0.63f, 0.05f, 3f, Color(0xFF79B26A), 2f)
  // trees swaying from the trunk
  val wind = sin(t * 1.3f) * 0.6f + sin(t * 2.7f) * 0.3f
  for (i in 0 until 6) {
    val x = w * (0.08f + 0.17f * i + 0.05f * h(i, 51))
    val baseY = hh * (0.66f + 0.04f * h(i, 52))
    val treeH = hh * (0.10f + 0.06f * h(i, 53))
    rotate(degrees = wind * (3f + 2f * h(i, 54)), pivot = Offset(x, baseY)) {
      drawLine(Color(0xFF6B4A2F), Offset(x, baseY), Offset(x, baseY - treeH), strokeWidth = treeH * 0.09f)
      drawCircle(Color(0xFF3F7D3A), treeH * 0.42f, Offset(x, baseY - treeH))
      drawCircle(Color(0xFF4F9447), treeH * 0.3f, Offset(x - treeH * 0.22f, baseY - treeH * 0.85f))
    }
  }
  hill(0.74f, 0.03f, 5f, Color(0xFF5E9E4F), 1f)
  // grass blades bending with the wind
  for (i in 0 until 140) {
    val x = w * h(i, 61)
    val y = hh * (0.8f + 0.2f * h(i, 62))
    val len = (14f + 18f * h(i, 63)).dp.toPx()
    val bend = (sin(t * 2.2f + x * 0.01f) * 0.6f + wind * 0.5f) * len * 0.45f
    drawLine(Color(0xFF3E8A3A).copy(alpha = 0.85f), Offset(x, y), Offset(x + bend, y - len), strokeWidth = 2.2f, cap = StrokeCap.Round)
  }
}

private fun DrawScope.visualiser(t: Float, level: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF12002B), Color(0xFF240046), Color(0xFF10002B))
  // Real loudness when the sound engine is on, a gentle rhythm otherwise.
  val beat = if (level > 0.001f) min(1f, level * 3.2f) else (0.45f + 0.35f * abs(sin(t * 3.1f)) * abs(sin(t * 0.7f)))
  val c = Offset(w / 2f, hh * 0.42f)
  val r = min(w, hh) * (0.16f + 0.08f * beat)
  drawCircle(Brush.radialGradient(listOf(Color(0xFFFF4D8D).copy(alpha = 0.55f), Color.Transparent), center = c, radius = r * 2.6f), r * 2.6f, c)
  drawCircle(Color(0xFFFF4D8D).copy(alpha = 0.8f), r, c, style = Stroke(width = 4.dp.toPx()))
  // ring of bars
  for (i in 0 until 48) {
    val a = (i / 48f) * 2f * PI.toFloat() + t * 0.25f
    val v = 0.3f + 0.7f * abs(sin(t * (2f + h(i, 71) * 3f) + i)) * beat
    val r1 = r * 1.15f
    val r2 = r1 + r * 0.9f * v
    drawLine(
      Color.hsv((i * 7.5f + t * 40f) % 360f, 0.7f, 1f),
      Offset(c.x + cos(a) * r1, c.y + sin(a) * r1),
      Offset(c.x + cos(a) * r2, c.y + sin(a) * r2),
      strokeWidth = 4.dp.toPx(),
      cap = StrokeCap.Round
    )
  }
  // floor bars
  val n = 28
  val bw = w / n
  for (i in 0 until n) {
    val v = 0.15f + 0.85f * abs(sin(t * (1.6f + h(i, 72) * 2.4f) + i * 0.6f)) * beat
    val bh = hh * 0.28f * v
    drawRoundRect(
      Brush.verticalGradient(listOf(Color(0xFF00E5FF), Color(0xFF7B61FF)), startY = hh - bh, endY = hh),
      topLeft = Offset(i * bw + bw * 0.15f, hh - bh),
      size = Size(bw * 0.7f, bh),
      cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw * 0.3f)
    )
  }
}

private fun DrawScope.snowfall(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF0F1D35), Color(0xFF203A5C), Color(0xFF39597E))
  for (i in 0 until 90) {
    val depth = 0.4f + 0.6f * h(i, 81)
    val y = hh * fract(h(i, 82) + t * 0.05f * depth)
    val x = w * fract(h(i, 83) + sin(t * 0.6f + i) * 0.02f)
    drawCircle(Color.White.copy(alpha = 0.5f + 0.4f * depth), (1.2f + 2.6f * depth).dp.toPx(), Offset(x, y))
  }
  // frost creeping in from the edges
  drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.28f)), center = center, radius = max(w, hh) * 0.75f))
}

private fun DrawScope.starry(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF030614), Color(0xFF0B1033), Color(0xFF1C1B4A))
  for (i in 0 until 140) {
    val tw = 0.35f + 0.65f * abs(sin(t * (0.8f + h(i, 91) * 2f) + i))
    drawCircle(Color.White.copy(alpha = tw * (0.4f + 0.6f * h(i, 92))), (0.6f + 1.4f * h(i, 93)).dp.toPx(), Offset(w * h(i, 94), hh * h(i, 95)))
  }
  drawCircle(Color(0xFFFFF6D8), min(w, hh) * 0.06f, Offset(w * 0.78f, hh * 0.16f))
  drawCircle(Color(0xFF0B1033), min(w, hh) * 0.055f, Offset(w * 0.765f, hh * 0.15f))
  val slot = floor(t / 5f).toInt()
  val local = (t - slot * 5f) / 0.9f
  if (local in 0f..1f && h(slot, 97) > 0.3f) {
    val sx = w * (0.2f + 0.6f * h(slot, 98))
    val sy = hh * (0.05f + 0.3f * h(slot, 99))
    val head = Offset(sx + w * 0.35f * local, sy + hh * 0.18f * local)
    val tail = head - Offset(w * 0.12f, hh * 0.06f)
    drawLine(Brush.linearGradient(listOf(Color.Transparent, Color.White), start = tail, end = head), tail, head, strokeWidth = 2.5f, cap = StrokeCap.Round)
  }
}

private fun DrawScope.fireflies(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF020B07), Color(0xFF07231A), Color(0xFF0D3324))
  for (i in 0 until 7) {
    val x = w * (i / 6f)
    drawLine(Color(0xFF02120C), Offset(x, hh), Offset(x + 10f, hh * (0.2f + 0.3f * h(i, 101))), strokeWidth = w * 0.03f)
  }
  for (i in 0 until 32) {
    val x = w * (h(i, 102) + 0.08f * sin(t * (0.3f + 0.4f * h(i, 103)) + i))
    val y = hh * (h(i, 104) + 0.06f * cos(t * (0.25f + 0.3f * h(i, 105)) + i * 2))
    val glow = 0.3f + 0.7f * abs(sin(t * (0.9f + h(i, 106)) + i))
    val r = 3.dp.toPx()
    drawCircle(Brush.radialGradient(listOf(Color(0xFFE9FF70).copy(alpha = 0.6f * glow), Color.Transparent), center = Offset(x, y), radius = r * 6), r * 6, Offset(x, y))
    drawCircle(Color(0xFFF7FFB0).copy(alpha = glow), r * 0.6f, Offset(x, y))
  }
}

private fun DrawScope.ocean(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF66C6E8), Color(0xFF1E88B8), Color(0xFF0B3C66))
  for (k in 0 until 4) {
    val base = hh * (0.22f + 0.16f * k)
    val p = Path().apply {
      moveTo(0f, hh)
      var x = 0f
      while (x <= w + 10f) {
        lineTo(x, base + sin(x / w * 6f + t * (0.6f + 0.2f * k) + k) * hh * 0.018f)
        x += 10f
      }
      lineTo(w, hh)
      close()
    }
    drawPath(p, Color.White.copy(alpha = 0.06f))
  }
  for (i in 0 until 30) {
    val y = hh * (1f - fract(h(i, 111) + t * 0.04f * (0.5f + h(i, 112))))
    val x = w * h(i, 113) + sin(t + i) * 8f
    drawCircle(Color.White.copy(alpha = 0.35f), (2f + 5f * h(i, 114)).dp.toPx(), Offset(x, y), style = Stroke(width = 1.5f))
  }
}

private fun DrawScope.petals(t: Float, colors: List<Color>, top: Color, bottom: Color, big: Boolean = false) {
  val w = size.width
  val hh = size.height
  sky(top, Color.White.copy(alpha = 0.9f).compositeOverSafe(top), bottom)
  for (i in 0 until 46) {
    val y = hh * fract(h(i, 121) + t * 0.035f * (0.6f + h(i, 122)))
    val x = w * fract(h(i, 123) + t * 0.02f + sin(t * 0.8f + i) * 0.03f)
    val s = (if (big) 12f else 7f) * (0.6f + 0.8f * h(i, 124))
    rotate(degrees = t * 60f * (h(i, 125) - 0.5f) + i * 30f, pivot = Offset(x, y)) {
      drawOval(colors[i % colors.size].copy(alpha = 0.9f), topLeft = Offset(x - s.dp.toPx(), y - s.dp.toPx() * 0.55f), size = Size(s.dp.toPx() * 2f, s.dp.toPx() * 1.1f))
    }
  }
}

private fun Color.compositeOverSafe(bg: Color): Color =
  Color(red * alpha + bg.red * (1 - alpha), green * alpha + bg.green * (1 - alpha), blue * alpha + bg.blue * (1 - alpha), 1f)

private fun DrawScope.embers(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF0B0503), Color(0xFF1E0A04), Color(0xFF3A1206))
  drawCircle(Brush.radialGradient(listOf(Color(0xFFFF7A1A).copy(alpha = 0.55f + 0.1f * sin(t * 7f)), Color.Transparent), center = Offset(w / 2, hh * 1.05f), radius = w * 0.8f), w * 0.8f, Offset(w / 2, hh * 1.05f))
  for (i in 0 until 50) {
    val life = fract(h(i, 131) + t * 0.12f * (0.6f + h(i, 132)))
    val x = w * (0.3f + 0.4f * h(i, 133)) + sin(t * 2f + i) * w * 0.04f * life
    val y = hh * (1f - life)
    val flick = 0.5f + 0.5f * abs(sin(t * 9f + i))
    drawCircle(Color(0xFFFFB347).copy(alpha = (1f - life) * flick), (1.2f + 2f * h(i, 134)).dp.toPx(), Offset(x, y))
  }
}

private fun DrawScope.aurora(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF020515), Color(0xFF071530), Color(0xFF0C1F2E))
  for (i in 0 until 80) drawCircle(Color.White.copy(alpha = 0.5f * h(i, 141)), 1.2f, Offset(w * h(i, 142), hh * 0.6f * h(i, 143)))
  val cols = listOf(Color(0xFF3CFFB0), Color(0xFF7B61FF), Color(0xFF38D7FF))
  for (k in 0 until 3) {
    val p = Path()
    val base = hh * (0.22f + 0.1f * k)
    var x = 0f
    p.moveTo(0f, base)
    while (x <= w + 10f) {
      p.lineTo(x, base + sin(x / w * 3f + t * 0.35f * (1 + k * 0.3f) + k) * hh * 0.06f)
      x += 10f
    }
    drawPath(p, Brush.verticalGradient(listOf(cols[k].copy(alpha = 0f), cols[k].copy(alpha = 0.5f), cols[k].copy(alpha = 0f)), startY = base - hh * 0.15f, endY = base + hh * 0.25f), style = Stroke(width = hh * 0.16f))
  }
  drawRect(Color(0xFF02060C), topLeft = Offset(0f, hh * 0.85f), size = Size(w, hh * 0.15f))
}

private fun DrawScope.neonCity(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF0D0221), Color(0xFF261447), Color(0xFF3E1F47))
  val neon = listOf(Color(0xFFFF2A6D), Color(0xFF05D9E8), Color(0xFFFFD319), Color(0xFFB967FF))
  for (i in 0 until 26) {
    val x = w * fract(h(i, 151) + t * 0.01f * (h(i, 152) - 0.5f))
    val y = hh * (0.1f + 0.6f * h(i, 153))
    val r = (14f + 40f * h(i, 154)).dp.toPx()
    drawCircle(neon[i % 4].copy(alpha = 0.10f + 0.12f * abs(sin(t * 0.6f + i))), r, Offset(x, y))
  }
  var x = 0f
  var i = 0
  while (x < w) {
    val bw = w * (0.07f + 0.08f * h(i, 155))
    val bh = hh * (0.2f + 0.35f * h(i, 156))
    drawRect(Color(0xFF07020F), topLeft = Offset(x, hh - bh), size = Size(bw, bh))
    for (r in 0 until 8) for (c in 0 until 3) {
      if (h(i * 97 + r * 7 + c, 157) > 0.55f) {
        drawRect(neon[(i + r) % 4].copy(alpha = 0.55f), topLeft = Offset(x + bw * (0.15f + 0.28f * c), hh - bh + bh * (0.06f + 0.11f * r)), size = Size(bw * 0.14f, bh * 0.04f))
      }
    }
    x += bw + 4f
    i++
  }
}

private fun DrawScope.lavaLamp(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF2B0A3D), Color(0xFF6A0572), Color(0xFFAB1E5B))
  for (i in 0 until 7) {
    val x = w * (0.2f + 0.6f * h(i, 161)) + sin(t * 0.3f + i) * w * 0.08f
    val y = hh * (0.5f + 0.42f * sin(t * (0.12f + 0.08f * h(i, 162)) + i * 1.7f))
    val r = w * (0.12f + 0.1f * h(i, 163))
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFF9E00).copy(alpha = 0.85f), Color(0xFFFF4D6D).copy(alpha = 0f)), center = Offset(x, y), radius = r), r, Offset(x, y))
  }
}

private fun DrawScope.nebula(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF02010A), Color(0xFF0A0420))
  val c = center
  val cols = listOf(Color(0xFF7B2FF7), Color(0xFFF107A3), Color(0xFF00C2FF), Color(0xFFFF8A00))
  for (i in 0 until 6) {
    val a = t * 0.05f + i * 1.05f
    val d = min(w, hh) * (0.12f + 0.18f * h(i, 171))
    val p = Offset(c.x + cos(a) * d, c.y + sin(a) * d)
    val r = max(w, hh) * (0.25f + 0.15f * h(i, 172))
    drawCircle(Brush.radialGradient(listOf(cols[i % 4].copy(alpha = 0.32f), Color.Transparent), center = p, radius = r), r, p)
  }
  for (i in 0 until 120) drawCircle(Color.White.copy(alpha = 0.3f + 0.5f * abs(sin(t + i))), 1.1f, Offset(w * h(i, 173), hh * h(i, 174)))
}

private fun DrawScope.lanterns(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF0A0F2C), Color(0xFF241A4A), Color(0xFF4A2752))
  for (i in 0 until 22) {
    val life = fract(h(i, 181) + t * 0.025f * (0.6f + h(i, 182)))
    val x = w * h(i, 183) + sin(t * 0.5f + i) * 12f
    val y = hh * (1.05f - life * 1.15f)
    val s = (10f + 12f * h(i, 184)).dp.toPx() * (1f - life * 0.5f)
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFB347).copy(alpha = 0.45f), Color.Transparent), center = Offset(x, y), radius = s * 2.4f), s * 2.4f, Offset(x, y))
    drawRoundRect(Color(0xFFFF9F43), topLeft = Offset(x - s * 0.5f, y - s * 0.7f), size = Size(s, s * 1.4f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.3f))
    drawRect(Color(0xFFFFE29A), topLeft = Offset(x - s * 0.2f, y + s * 0.4f), size = Size(s * 0.4f, s * 0.2f))
  }
}

private fun DrawScope.trainWindow(t: Float) {
  val w = size.width
  val hh = size.height
  // the sky turns from day to night and back over about two minutes
  val day = 0.5f + 0.5f * sin(t * 0.05f)
  val top = lerpColor(Color(0xFF0B1033), Color(0xFF8EC5FF), day)
  val bottom = lerpColor(Color(0xFF34254F), Color(0xFFFFE3B3), day)
  sky(top, bottom)
  fun layer(speed: Float, base: Float, color: Color, tall: Float, salt: Int) {
    val off = (t * speed) % 1f
    for (k in -1 until 12) {
      val x = (k / 10f - off) * w
      val hgt = hh * tall * (0.4f + 0.6f * h(k + floor(t * speed).toInt() * 10, salt))
      drawRect(color, topLeft = Offset(x, hh * base - hgt), size = Size(w / 10f + 1f, hgt + hh * (1 - base)))
    }
  }
  layer(0.02f, 0.62f, lerpColor(Color(0xFF1B1636), Color(0xFF8FB6C9), day), 0.18f, 191)
  layer(0.06f, 0.72f, lerpColor(Color(0xFF120F26), Color(0xFF6E9E63), day), 0.12f, 192)
  // poles flashing past
  val off = (t * 0.6f) % 1f
  for (k in 0 until 3) {
    val x = ((k / 3f - off) % 1f + 1f) % 1f * w
    drawLine(Color(0xFF1A1A1A).copy(alpha = 0.7f), Offset(x, hh * 0.3f), Offset(x, hh), strokeWidth = 6.dp.toPx())
  }
  drawRect(Color(0xFF2E2E2E), topLeft = Offset(0f, hh * 0.86f), size = Size(w, hh * 0.14f))
}

private fun DrawScope.koiPond(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF0E4D5C), Color(0xFF0A6B73), Color(0xFF07414E))
  for (i in 0 until 5) {
    val a = t * (0.15f + 0.08f * h(i, 201)) + i * 1.3f
    val cx = w * (0.5f + 0.32f * cos(a))
    val cy = hh * (0.5f + 0.32f * sin(a * 1.3f))
    val dir = (a * 180f / PI.toFloat()) + 90f
    val s = (14f + 8f * h(i, 202)).dp.toPx()
    rotate(dir, Offset(cx, cy)) {
      drawOval(if (i % 2 == 0) Color(0xFFFF7B39) else Color(0xFFF7F3E8), topLeft = Offset(cx - s, cy - s * 0.4f), size = Size(s * 2, s * 0.8f))
      drawCircle(Color(0xFFE63946).copy(alpha = 0.7f), s * 0.25f, Offset(cx - s * 0.2f, cy))
    }
  }
  for (i in 0 until 4) {
    val life = fract(h(i, 203) + t * 0.15f)
    val c = Offset(w * h(i + floor(t * 0.15f + h(i, 203)).toInt() * 4, 204), hh * h(i + floor(t * 0.15f + h(i, 203)).toInt() * 4, 205))
    drawCircle(Color.White.copy(alpha = 0.25f * (1 - life)), w * 0.2f * life, c, style = Stroke(width = 2f))
  }
  for (i in 0 until 4) drawCircle(Color(0xFF2D6A4F).copy(alpha = 0.8f), w * 0.07f, Offset(w * h(i, 206), hh * h(i, 207)))
}

private fun DrawScope.kites(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF7FD3FF), Color(0xFFBDE9FF), Color(0xFFFFF2C7))
  val cols = listOf(Color(0xFFFF4D6D), Color(0xFFFFB703), Color(0xFF3A86FF), Color(0xFF8338EC), Color(0xFF06D6A0))
  for (i in 0 until 9) {
    val x = w * (0.08f + 0.84f * h(i, 211)) + sin(t * 0.6f + i) * w * 0.04f
    val y = hh * (0.12f + 0.5f * h(i, 212)) + cos(t * 0.5f + i * 2) * hh * 0.03f
    val s = (16f + 12f * h(i, 213)).dp.toPx()
    rotate(sin(t * 0.9f + i) * 14f, Offset(x, y)) {
      val p = Path().apply { moveTo(x, y - s); lineTo(x + s * 0.7f, y); lineTo(x, y + s); lineTo(x - s * 0.7f, y); close() }
      drawPath(p, cols[i % cols.size])
      val tail = Path().apply {
        moveTo(x, y + s)
        for (k in 1..6) lineTo(x + sin(t * 3f + k + i) * s * 0.3f, y + s + k * s * 0.35f)
      }
      drawPath(tail, cols[(i + 2) % cols.size], style = Stroke(width = 2f))
    }
    drawLine(Color.White.copy(alpha = 0.5f), Offset(x, y), Offset(w * 0.5f, hh * 1.1f), strokeWidth = 1f)
  }
}

private fun DrawScope.chaiSteam(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF3B2A20), Color(0xFF6B4A35), Color(0xFF2A1D16))
  drawRect(Color(0xFF8B6B4E).copy(alpha = 0.35f), topLeft = Offset(w * 0.1f, hh * 0.08f), size = Size(w * 0.8f, hh * 0.55f))
  drawRect(Color(0xFFFFD39A).copy(alpha = 0.18f), topLeft = Offset(w * 0.12f, hh * 0.1f), size = Size(w * 0.76f, hh * 0.51f))
  drawRect(Color(0xFF4A3426), topLeft = Offset(0f, hh * 0.72f), size = Size(w, hh * 0.28f))
  val cx = w * 0.5f
  val cy = hh * 0.72f
  val cw = w * 0.18f
  drawRoundRect(Color(0xFFF2E8DC), topLeft = Offset(cx - cw / 2, cy - cw * 0.9f), size = Size(cw, cw * 0.9f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(cw * 0.12f))
  drawCircle(Color(0xFFF2E8DC), cw * 0.22f, Offset(cx + cw * 0.55f, cy - cw * 0.5f), style = Stroke(width = cw * 0.08f))
  drawOval(Color(0xFFC08552), topLeft = Offset(cx - cw * 0.45f, cy - cw * 0.95f), size = Size(cw * 0.9f, cw * 0.16f))
  for (k in 0 until 3) {
    val p = Path()
    val sx = cx + (k - 1) * cw * 0.25f
    p.moveTo(sx, cy - cw)
    for (j in 1..20) {
      val f = j / 20f
      p.lineTo(sx + sin(f * 6f - t * 1.8f + k) * cw * 0.18f * f, cy - cw - f * hh * 0.35f)
    }
    drawPath(p, Color.White.copy(alpha = 0.22f), style = Stroke(width = cw * 0.1f, cap = StrokeCap.Round))
  }
}

private fun DrawScope.paperPlanes(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFFFFE8D6), Color(0xFFFFD1DC), Color(0xFFCDE7FF))
  for (i in 0 until 6) {
    val life = fract(h(i, 221) + t * 0.05f * (0.6f + h(i, 222)))
    val x = w * (-0.2f + 1.4f * life)
    val y = hh * (0.15f + 0.7f * h(i, 223)) + sin(life * 8f + i) * hh * 0.05f
    val s = (16f + 10f * h(i, 224)).dp.toPx()
    val tilt = cos(life * 8f + i) * 12f
    rotate(tilt, Offset(x, y)) {
      val p = Path().apply { moveTo(x + s, y); lineTo(x - s, y - s * 0.55f); lineTo(x - s * 0.55f, y); lineTo(x - s, y + s * 0.4f); close() }
      drawPath(p, Color.White)
      drawLine(Color(0xFFB0B0C0), Offset(x + s, y), Offset(x - s * 0.55f, y), strokeWidth = 1.5f)
    }
    for (k in 1..5) drawCircle(Color.White.copy(alpha = 0.25f / k), 2f, Offset(x - s - k * s * 0.4f, y + sin(life * 8f + i - k * 0.2f) * 3f))
  }
}

private fun DrawScope.desertNight(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF0B0F2E), Color(0xFF2E2350), Color(0xFF6B4A6E))
  for (i in 0 until 90) drawCircle(Color.White.copy(alpha = 0.3f + 0.6f * abs(sin(t * 0.7f + i))), 1.1f, Offset(w * h(i, 231), hh * 0.55f * h(i, 232)))
  val m = Offset(w * 0.7f, hh * 0.25f)
  drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF4D6).copy(alpha = 0.4f), Color.Transparent), center = m, radius = w * 0.3f), w * 0.3f, m)
  drawCircle(Color(0xFFFFF4D6), w * 0.11f, m)
  fun dune(base: Float, color: Color, shift: Float) {
    val p = Path().apply {
      moveTo(0f, hh)
      var x = 0f
      while (x <= w + 10f) {
        lineTo(x, hh * base + sin(x / w * 3f + shift) * hh * 0.05f)
        x += 12f
      }
      lineTo(w, hh); close()
    }
    drawPath(p, color)
  }
  dune(0.66f, Color(0xFF6B4E3D), 0.4f)
  dune(0.76f, Color(0xFF8A6448), 2.2f)
  for (i in 0 until 40) {
    val x = w * fract(h(i, 233) + t * 0.08f * (0.5f + h(i, 234)))
    val y = hh * (0.7f + 0.28f * h(i, 235)) + sin(t * 2f + i) * 4f
    drawCircle(Color(0xFFE8C9A0).copy(alpha = 0.35f), 1.4f, Offset(x, y))
  }
}

private fun DrawScope.inkInWater(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFFF4F1EA), Color(0xFFE8E4DA))
  val cols = listOf(Color(0xFF3A0CA3), Color(0xFFF72585), Color(0xFF4CC9F0), Color(0xFF7209B7))
  for (i in 0 until 8) {
    val life = fract(h(i, 241) + t * 0.03f)
    val gen = floor(h(i, 241) + t * 0.03f).toInt()
    val c = Offset(w * h(i + gen * 8, 242), hh * h(i + gen * 8, 243) + life * hh * 0.1f)
    val r = max(w, hh) * 0.35f * life
    drawCircle(Brush.radialGradient(listOf(cols[(i + gen) % 4].copy(alpha = 0.35f * (1 - life)), Color.Transparent), center = c, radius = r.coerceAtLeast(1f)), r.coerceAtLeast(1f), c)
  }
}

private fun DrawScope.retroVhs(t: Float) {
  val w = size.width
  val hh = size.height
  sky(Color(0xFF1A0B2E), Color(0xFF3D1A6B), Color(0xFFFF6B9D))
  val sun = Offset(w / 2f, hh * 0.55f)
  drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFD319), Color(0xFFFF2A6D)), startY = sun.y - w * 0.25f, endY = sun.y + w * 0.25f), w * 0.25f, sun)
  for (k in 0 until 6) drawRect(Color(0xFF3D1A6B), topLeft = Offset(0f, sun.y + k * w * 0.04f), size = Size(w, w * 0.012f * (k + 1) * 0.6f))
  drawRect(Color(0xFF12061F), topLeft = Offset(0f, hh * 0.62f), size = Size(w, hh * 0.38f))
  for (k in 0 until 10) {
    val y = hh * 0.62f + hh * 0.38f * ((k + (t * 0.5f % 1f)) / 10f).let { it * it }
    drawLine(Color(0xFFFF2A6D).copy(alpha = 0.6f), Offset(0f, y), Offset(w, y), strokeWidth = 1.5f)
  }
  for (k in -8..8) drawLine(Color(0xFFFF2A6D).copy(alpha = 0.5f), Offset(w / 2f + k * w * 0.02f, hh * 0.62f), Offset(w / 2f + k * w * 0.18f, hh), strokeWidth = 1.5f)
  // scanlines and a rolling bar
  var y = 0f
  while (y < hh) {
    drawLine(Color.Black.copy(alpha = 0.12f), Offset(0f, y), Offset(w, y), strokeWidth = 1f)
    y += 4f
  }
  val bar = hh * fract(t * 0.12f)
  drawRect(Color.White.copy(alpha = 0.05f), topLeft = Offset(0f, bar), size = Size(w, hh * 0.06f))
}

private fun lerpColor(a: Color, b: Color, f: Float): Color =
  Color(a.red + (b.red - a.red) * f, a.green + (b.green - a.green) * f, a.blue + (b.blue - a.blue) * f, 1f)
