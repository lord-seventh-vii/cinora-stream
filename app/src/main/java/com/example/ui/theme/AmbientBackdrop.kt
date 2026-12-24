package com.example.ui.theme

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

private val thumbnailPaletteCache = ConcurrentHashMap<String, Pair<Color, Color>>()

private fun extractPaletteFromBitmap(bitmap: Bitmap): Pair<Color, Color>? {
  val w = bitmap.width
  val h = bitmap.height
  if (w <= 0 || h <= 0) return null

  fun boostTone(rSum: Float, gSum: Float, bSum: Float, weight: Float): Color {
    if (weight <= 0f) return FlowIndigo
    val r = (rSum / weight) / 255f
    val g = (gSum / weight) / 255f
    val b = (bSum / weight) / 255f
    val maxC = maxOf(r, g, b)
    val minC = minOf(r, g, b)
    // Lift very dark frames slightly so ambient color stays atmospheric instead of pure grey
    val lift = if (maxC < 0.25f) 0.14f else 0.0f
    val boost = if (maxC - minC > 0.08f) 1.15f else 1.0f
    val avg = (r + g + b) / 3f
    val nr = (avg + (r - avg) * boost + lift).coerceIn(0.08f, 0.94f)
    val ng = (avg + (g - avg) * boost + lift).coerceIn(0.08f, 0.94f)
    val nb = (avg + (b - avg) * boost + lift).coerceIn(0.08f, 0.94f)
    return Color(nr, ng, nb, 1f)
  }

  var topR = 0f
  var topG = 0f
  var topB = 0f
  var topW = 0f
  var botR = 0f
  var botG = 0f
  var botB = 0f
  var botW = 0f

  val stepX = (w / 12).coerceAtLeast(1)
  val stepY = (h / 12).coerceAtLeast(1)
  for (y in 0 until h step stepY) {
    for (x in 0 until w step stepX) {
      val px = bitmap.getPixel(x, y)
      val r = ((px shr 16) and 0xFF).toFloat()
      val g = ((px shr 8) and 0xFF).toFloat()
      val b = (px and 0xFF).toFloat()
      val spread = (maxOf(r, g, b) - minOf(r, g, b)) / 255f
      val weight = 0.45f + spread * 1.8f
      if (y >= h / 2) {
        // Weight bottom-edge thumbnail pixels higher so color matches the video border bleed
        botR += r * weight
        botG += g * weight
        botB += b * weight
        botW += weight
      } else {
        topR += r * weight
        topG += g * weight
        topB += b * weight
        topW += weight
      }
    }
  }
  val bottomDominant = boostTone(botR, botG, botB, botW)
  val topDominant = boostTone(topR, topG, topB, topW)
  return bottomDominant to topDominant
}

@Composable
fun rememberAmbientColors(seedKey: String, seedImageUrl: String?): Pair<Color, Color> {
  val context = LocalContext.current
  val fallback = remember(seedKey) { harmonicCoverPalette(seedKey) }
  var sampled by remember(seedKey, seedImageUrl) {
    mutableStateOf(seedImageUrl?.let { thumbnailPaletteCache[it] } ?: fallback)
  }

  LaunchedEffect(seedKey, seedImageUrl) {
    val rawUrl = seedImageUrl?.takeIf { it.isNotBlank() }
    if (rawUrl == null) {
      sampled = fallback
      return@LaunchedEffect
    }
    thumbnailPaletteCache[rawUrl]?.let {
      sampled = it
      return@LaunchedEffect
    }
    val model: Any = if (rawUrl.startsWith("http")) rawUrl else File(rawUrl)
    val extracted =
      withContext(Dispatchers.IO) {
        runCatching {
          val loader = ImageLoader(context)
          val req =
            ImageRequest.Builder(context)
              .data(model)
              .size(48)
              .allowHardware(false)
              .build()
          val res = loader.execute(req) as? SuccessResult ?: return@runCatching null
          val bmp = (res.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
          extractPaletteFromBitmap(bmp)
        }.getOrNull()
      }
    if (extracted != null) {
      thumbnailPaletteCache[rawUrl] = extracted
      sampled = extracted
    } else {
      sampled = fallback
    }
  }

  val animPrimary by animateColorAsState(
    targetValue = sampled.first,
    animationSpec = tween(durationMillis = 650),
    label = "ambientPrimaryColor"
  )
  val animSecondary by animateColorAsState(
    targetValue = sampled.second,
    animationSpec = tween(durationMillis = 650),
    label = "ambientSecondaryColor"
  )
  return animPrimary to animSecondary
}

/**
 * The "bleeding" ambient look: colors sampled from the current cover glow from the top edge
 * (behind the status bar and video) and melt into the page background. It is two static
 * gradients, so it costs almost nothing, and it adapts to dark and light themes.
 */
@Composable
fun PlexoAmbientBackdrop(
  seedKey: String,
  seedImageUrl: String?,
  modifier: Modifier = Modifier
) {
  val base = MaterialTheme.colorScheme.background
  val dark = base.luminance() < 0.5f
  val (a, b) = rememberAmbientColors(seedKey = seedKey, seedImageUrl = seedImageUrl)
  val topAlpha = if (dark) 0.88f else 0.72f
  val midAlpha = if (dark) 0.52f else 0.42f
  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(base)
        .drawBehind {
          drawRect(
            brush =
              Brush.verticalGradient(
                colors = listOf(a.copy(alpha = topAlpha), b.copy(alpha = midAlpha), Color.Transparent),
                startY = 0f,
                endY = size.height * 0.85f
              )
          )
          drawRect(
            brush =
              Brush.radialGradient(
                colors = listOf(b.copy(alpha = if (dark) 0.34f else 0.26f), Color.Transparent),
                center = Offset(size.width * 0.85f, size.height * 0.55f),
                radius = size.width * 0.95f
              )
          )
        }
  )
}
