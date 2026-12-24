package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** How the icon is built on screen. Short, so the app is reached quickly. */
private const val BUILD_MS = 720
/** Icon drifts to the top-left corner while the app rises from the bottom. */
private const val DRIFT_MS = 620
/** Hand-over from the intro's icon and name to the real ones in the header. */
private const val HANDOFF_MS = 160

private val TileTop = Color(0xFF2E7DFF)
private val TileBottom = Color(0xFF1A62EC)
private val TileEdge = Color(0x80CFE0FF)
private val Glow = Color(0x992B7BFF)

/** Where the header shows the app's icon and name (keep in step with FlowTopHeader). */
val HeaderBrandIconSize = 28.dp
private val HeaderSidePadding = 16.dp
private val HeaderTopPadding = 10.dp
private val HeaderRowHeight = 48.dp
private val HeaderNameGap = 8.dp
private val IntroIconSize = 150.dp

/**
 * How visible the header's own icon and name are. The intro keeps them hidden while its
 * flying copy is on screen, then fades them in as it hands over.
 */
val LocalBrandAlpha = staticCompositionLocalOf<MutableFloatState> { mutableFloatStateOf(1f) }

private fun seg(p: Float, from: Float, to: Float): Float = ((p - from) / (to - from)).coerceIn(0f, 1f)

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** Ease that overshoots a little and settles back, for the "pop" moments. */
private fun backOut(t: Float, s: Float = 1.9f): Float {
  val x = t - 1f
  return x * x * ((s + 1f) * x + s) + 1f
}

/**
 * Opening animation built from the app icon:
 * 1. the blue tile pops in and the play shape spins into place, with a press bounce, ripple and shine;
 * 2. the icon glides to the top-left corner and shrinks to header size while the app rises
 *    up from the bottom like a card, and the name slides out of the icon;
 * 3. the flying icon and name hand over to the real ones in the header.
 *
 * The feed starts loading at the very start ([onWarmUp]) so it is ready when the app appears.
 * Everything reads animated values inside graphicsLayer / draw, so nothing recomposes per frame.
 */
@Composable
fun PlexoIntro(
  reveal: Animatable<Float, AnimationVector1D>,
  appReady: () -> Boolean,
  brandAlpha: MutableFloatState,
  onWarmUp: () -> Unit,
  onRevealApp: () -> Unit,
  onFinished: () -> Unit,
) {
  val build = remember { Animatable(0f) }
  val handoff = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    onWarmUp()
    build.animateTo(1f, tween(BUILD_MS, easing = LinearEasing))
    onRevealApp()
    // Give the app its first couple of frames before it starts moving, so the glide never stutters.
    withTimeoutOrNull(500) { snapshotFlow { appReady() }.first { it } }
    reveal.animateTo(1f, tween(DRIFT_MS, easing = LinearEasing))
    handoff.animateTo(1f, tween(HANDOFF_MS, easing = LinearEasing)) { brandAlpha.floatValue = value }
    brandAlpha.floatValue = 1f
    onFinished()
  }
  val glyph = ImageBitmap.imageResource(R.drawable.plexo_glyph)
  val tileShape = RoundedCornerShape(24)
  val localDensity = LocalDensity.current
  val statusTopPx = WindowInsets.statusBars.getTop(localDensity).toFloat()

  BoxWithConstraints(
    modifier =
      Modifier.fillMaxSize().pointerInput(Unit) {
        // Swallow touches so nothing underneath reacts during the intro.
        awaitPointerEventScope {
          while (true) awaitPointerEvent().changes.forEach { it.consume() }
        }
      },
    contentAlignment = Alignment.Center
  ) {
    val widthPx = constraints.maxWidth.toFloat()
    val heightPx = constraints.maxHeight.toFloat()
    val targetCx: Float
    val targetCy: Float
    val targetScale: Float
    val nameStart = HeaderSidePadding + HeaderBrandIconSize + HeaderNameGap
    with(localDensity) {
      targetCx = (HeaderSidePadding + HeaderBrandIconSize / 2).toPx()
      targetCy = statusTopPx + (HeaderTopPadding + HeaderRowHeight / 2).toPx()
      targetScale = HeaderBrandIconSize.toPx() / IntroIconSize.toPx()
    }
    // How far along the glide to the corner is (0 = centre, 1 = in the header).
    fun glide(r: Float) = FastOutSlowInEasing.transform(seg(r, 0f, 0.8f))

    // Black backdrop, gone as soon as the app starts rising.
    Box(
      Modifier.fillMaxSize()
        .graphicsLayer { alpha = 1f - seg(reveal.value, 0f, 0.12f) }
        .background(Color.Black)
    )

    // Blue glow behind the icon.
    Box(
      Modifier.size(400.dp)
        .graphicsLayer {
          val p = build.value
          val pulse = seg(p, 0.62f, 0.75f) * (1f - seg(p, 0.75f, 1f))
          alpha = seg(p, 0f, 0.3f) * (0.75f + 0.25f * pulse) * (1f - seg(reveal.value, 0f, 0.35f))
          val s = 0.7f + 0.4f * seg(p, 0f, 0.7f) + 0.25f * pulse
          scaleX = s
          scaleY = s
        }
        .background(Brush.radialGradient(listOf(Glow, Color.Transparent)))
    )

    // Ripple ring on the press.
    Box(
      Modifier.size(IntroIconSize)
        .graphicsLayer {
          val t = seg(build.value, 0.66f, 1f)
          val s = 1f + 0.8f * FastOutSlowInEasing.transform(t)
          scaleX = s
          scaleY = s
          alpha = if (t <= 0f) 0f else (1f - t) * 0.8f * (1f - seg(reveal.value, 0f, 0.2f))
        }
        .border(2.dp, Color(0xFF6FA8FF), tileShape)
    )

    // The icon (tile + play shape + shine). Glides to the top-left corner and shrinks.
    Box(
      modifier =
        Modifier.size(IntroIconSize).graphicsLayer {
          val g = glide(reveal.value)
          translationX = lerp(0f, targetCx - widthPx / 2f, g)
          // A slight upward arc makes the glide feel lighter than a straight line.
          translationY = lerp(0f, targetCy - heightPx / 2f, g) - 40f * density * 4f * g * (1f - g)
          val s = lerp(1f, targetScale, g)
          scaleX = s
          scaleY = s
          alpha = 1f - handoff.value
        },
      contentAlignment = Alignment.Center
    ) {
      // Tile: pops in from small with a slight twist.
      Box(
        Modifier.size(IntroIconSize)
          .graphicsLayer {
            val t = seg(build.value, 0f, 0.34f)
            val s = 0.3f + 0.7f * backOut(t)
            scaleX = s
            scaleY = s
            rotationZ = -20f * (1f - FastOutSlowInEasing.transform(t))
            alpha = seg(build.value, 0f, 0.12f)
          }
          .clip(tileShape)
          .background(Brush.verticalGradient(listOf(TileTop, TileBottom)))
          .border(1.5.dp, TileEdge, tileShape)
      ) {
        // Light sweeping diagonally across the tile.
        Canvas(Modifier.fillMaxSize()) {
          val t = seg(build.value, 0.62f, 1f)
          if (t > 0f && t < 1f) {
            val w = size.width
            val x0 = -w + 2.6f * w * FastOutSlowInEasing.transform(t)
            drawRect(
              brush =
                Brush.linearGradient(
                  colors = listOf(Color.Transparent, Color(0x66FFFFFF), Color.Transparent),
                  start = Offset(x0, 0f),
                  end = Offset(x0 + w * 0.55f, size.height * 0.55f)
                )
            )
          }
        }
      }

      // Play shape: spins in, lands, then gives a small "press" bounce.
      Image(
        bitmap = glyph,
        contentDescription = null,
        modifier =
          Modifier.offset(x = 7.dp, y = 3.dp).size(width = 105.dp, height = 111.dp).graphicsLayer {
            val p = build.value
            val enter = seg(p, 0.18f, 0.6f)
            val press = seg(p, 0.6f, 0.7f) * (1f - seg(p, 0.7f, 0.86f))
            val s = (0.15f + 0.85f * backOut(enter, 2.2f)) * (1f - 0.12f * press)
            scaleX = s
            scaleY = s
            rotationZ = -120f * (1f - FastOutSlowInEasing.transform(enter))
            translationX = -60f * density * (1f - FastOutSlowInEasing.transform(enter))
            alpha = seg(p, 0.18f, 0.32f)
          }
      )
    }

    // The name slides out of the icon once it is nearly in the corner.
    Text(
      text = "Cinora",
      color = Color.White,
      fontSize = 24.sp,
      fontWeight = FontWeight.SemiBold,
      maxLines = 1,
      modifier =
        Modifier.align(Alignment.TopStart)
          .padding(start = nameStart)
          .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) {
              placeable.place(0, (targetCy - placeable.height / 2f).roundToInt())
            }
          }
          .graphicsLayer {
            val t = FastOutSlowInEasing.transform(seg(reveal.value, 0.5f, 1f))
            translationX = -(HeaderNameGap + HeaderBrandIconSize / 2).toPx() * (1f - t)
            alpha = seg(reveal.value, 0.5f, 0.7f) * (1f - handoff.value)
          }
          .drawWithContent {
            // Wipe the name in from the icon's edge, left to right.
            val t = FastOutSlowInEasing.transform(seg(reveal.value, 0.5f, 1f))
            clipRect(right = size.width * t) { this@drawWithContent.drawContent() }
          }
    )
  }
}
