package com.example.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.core.NavBar
import com.example.ui.FlowDestination
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the glass blurs: a picture of the screen behind it, recorded as it is drawn. */
class GlassSource {
  var layer: GraphicsLayer? by mutableStateOf(null)
  var origin: Offset by mutableStateOf(Offset.Zero)
}

object GlassBackdrop {
  /** The app's main content, behind the bottom bar. */
  val main = GlassSource()
}

/** Records this content so glass on top of it can show it blurred. */
@Composable
fun Modifier.glassSource(source: GlassSource): Modifier {
  val layer = rememberGraphicsLayer()
  DisposableEffect(layer) {
    source.layer = layer
    onDispose { if (source.layer === layer) source.layer = null }
  }
  return this
    .onGloballyPositioned { source.origin = it.positionInRoot() }
    .drawWithContent {
      layer.record { this@drawWithContent.drawContent() }
      drawLayer(layer)
    }
}

/** The blurred picture of what is behind, clipped to [shape] (real blur on Android 12 and newer). */
@Composable
internal fun GlassBackdropLayer(source: GlassSource?, shape: Shape, blurDp: Float, modifier: Modifier) {
  if (source == null) return
  var origin by remember { mutableStateOf(Offset.Zero) }
  val blurPx = with(LocalDensity.current) { blurDp.dp.toPx() }
  Box(
    modifier
      .onGloballyPositioned { origin = it.positionInRoot() }
      .graphicsLayer {
        this.shape = shape
        clip = true
        renderEffect = if (blurPx > 0.5f && Build.VERSION.SDK_INT >= 31) BlurEffect(blurPx, blurPx, TileMode.Clamp) else null
      }
      .drawBehind {
        val l = source.layer ?: return@drawBehind
        translate(source.origin.x - origin.x, source.origin.y - origin.y) { drawLayer(l) }
      }
  )
}

/** The bottom bar in five looks: liquid glass, neumorphism, clay, Material You, minimal. */
@Composable
fun GlassNavBar(
  currentTab: FlowDestination,
  onSelectTab: (FlowDestination) -> Unit,
  tabs: List<FlowDestination>,
  modifier: Modifier = Modifier,
  source: GlassSource? = null,
  lite: Boolean = false,
  insets: Boolean = true
) {
  val colors = MaterialTheme.colorScheme
  val context = androidx.compose.ui.platform.LocalContext.current
  val g by NavBar.glassValues.collectAsState()
  val labelsMode by NavBar.labels.collectAsState()
  val collapsedNow by NavBar.collapsed.collectAsState()
  val look = NavBar.str(g, "look")
  val shrinkOn = NavBar.bool(g, "shrink")
  val collapsed = collapsedNow && shrinkOn
  val anim = if (lite && NavBar.str(g, "anim") == "full") "simple" else NavBar.str(g, "anim")
  val blur = if (lite || look != "glass") 0f else NavBar.f(g, "blur")
  val glowOn = NavBar.bool(g, "glow") && !lite && anim != "off"
  val haptics = LocalHapticFeedback.current
  val density = LocalDensity.current
  val scope = rememberCoroutineScope()

  val heightDp = NavBar.f(g, "height") * (if (collapsed) 0.8f else 1f)
  val barHeight by animateFloatAsState(heightDp, spring(stiffness = Spring.StiffnessMediumLow), label = "barH")
  val roundPct = NavBar.f(g, "round").roundToInt().coerceIn(0, 50)
  val shape = RoundedCornerShape(roundPct)
  val dark = colors.background.luminance() < 0.5f
  val accent = NavBarColors.accent(NavBar.str(g, "palette"), colors, context, dark)
  val tintBase = when (NavBar.str(g, "tint")) {
    "dark" -> Color(0xFF0E0E12)
    "light" -> Color(0xFFF7F7FA)
    "accent" -> accent
    else -> colors.surface
  }
  val tintAlpha = NavBar.f(g, "alpha").coerceIn(0f, 1f)
  val edgeColor = (if (tintBase.luminance() < 0.5f) Color.White else Color.Black).copy(alpha = NavBar.f(g, "edge").coerceIn(0f, 1f))
  val edgeW = NavBar.f(g, "edgeW")
  val iconSize = NavBar.f(g, "icon") * (if (collapsed) 0.9f else 1f)
  val pillScale = NavBar.f(g, "pill")
  val gap = NavBar.f(g, "gap")
  val glowColor = when (NavBar.str(g, "glowColor")) {
    "white" -> Color.White
    "tab" -> colors.tertiary
    else -> accent
  }
  // Each look's colours.
  val clayBase = androidx.compose.ui.graphics.lerp(colors.surface, accent, if (dark) 0.22f else 0.16f)
  val neuBase = colors.background
  val materialBase = androidx.compose.ui.graphics.lerp(colors.surface, accent, if (dark) 0.10f else 0.07f)
  val pillColor = when (look) {
    "clay" -> accent
    "neu" -> androidx.compose.ui.graphics.lerp(neuBase, Color.Black, if (dark) 0.25f else 0.06f)
    "material" -> androidx.compose.ui.graphics.lerp(colors.surface, accent, if (dark) 0.38f else 0.24f)
    else -> if (NavBar.str(g, "palette") == "theme") colors.primaryContainer else androidx.compose.ui.graphics.lerp(colors.surface, accent, if (dark) 0.42f else 0.26f)
  }
  val onPill = when (look) {
    "clay" -> if (accent.luminance() > 0.6f) Color.Black else Color.White
    "neu" -> accent
    else -> if (NavBar.str(g, "palette") == "theme") colors.onPrimaryContainer else if (dark) Color.White else androidx.compose.ui.graphics.lerp(accent, Color.Black, 0.45f)
  }
  val idleTint = colors.onSurfaceVariant
  val showShadow = NavBar.bool(g, "shadow") && look != "minimal"
  val cornerPx = with(density) { barHeight.dp.toPx() } * roundPct / 100f

  // Where each tab sits inside the bar (px), for the sliding pill.
  val bounds = remember { mutableStateMapOf<FlowDestination, Pair<Float, Float>>() }
  var dragging by remember { mutableStateOf(false) }
  var dragX by remember { mutableFloatStateOf(0f) }
  var hovered by remember { mutableStateOf<FlowDestination?>(null) }
  var pressed by remember { mutableStateOf<FlowDestination?>(null) }
  val pillTab = if (dragging) hovered ?: currentTab else currentTab

  val left = remember { Animatable(0f) }
  val right = remember { Animatable(0f) }
  var placed by remember { mutableStateOf(false) }
  val target = bounds[pillTab]
  LaunchedEffect(target, anim) {
    val t = target ?: return@LaunchedEffect
    if (!placed || anim == "off") {
      left.snapTo(t.first); right.snapTo(t.second); placed = true
      return@LaunchedEffect
    }
    // Pill speed: 0 = relaxed … 1 = instant (default fast).
    val sp = NavBar.f(g, "speed").coerceIn(0f, 1f)
    if (sp >= 0.98f) { left.snapTo(t.first); right.snapTo(t.second); return@LaunchedEffect }
    val k = 300f + sp * sp * 2600f
    if (anim == "simple") {
      launch { left.animateTo(t.first, spring(dampingRatio = 0.86f, stiffness = k)) }
      launch { right.animateTo(t.second, spring(dampingRatio = 0.86f, stiffness = k)) }
    } else {
      // Liquid: the leading edge moves first and the trailing edge follows, so the pill stretches, then settles.
      val movingRight = t.first > left.value
      val lead = spring<Float>(dampingRatio = 0.7f, stiffness = k * 1.6f)
      val trail = spring<Float>(dampingRatio = 0.8f, stiffness = k * 0.75f)
      launch { left.animateTo(t.first, if (movingRight) trail else lead) }
      launch { right.animateTo(t.second, if (movingRight) lead else trail) }
    }
  }

  val lens by animateFloatAsState(if (pressed != null && pressed == pillTab && anim == "full") 1.07f else 1f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "lens")
  val glow = remember { Animatable(0f) }
  var glowAt by remember { mutableStateOf(Offset.Zero) }
  fun startGlow(at: Offset) {
    if (!glowOn) return
    glowAt = at
    scope.launch {
      glow.snapTo(0f)
      glow.animateTo(1f, tween(120))
      glow.animateTo(0f, tween(650))
    }
  }

  fun tick() { if (NavBar.bool(g, "haptics")) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }

  fun tabAt(x: Float): FlowDestination? =
    bounds.entries.minByOrNull { (_, b) -> if (x in b.first..b.second) 0f else minOf(abs(x - b.first), abs(x - b.second)) }?.key

  Box(
    modifier = modifier.fillMaxWidth()
      .then(if (insets) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier)
      .padding(horizontal = (gap + 4f).dp, vertical = (gap * 0.6f + if (look == "neu" || look == "clay") 6f else 0f).dp),
    contentAlignment = Alignment.Center
  ) {
    Box(
      modifier = Modifier
        .then(
          when {
            !showShadow -> Modifier
            look == "neu" -> Modifier.softShadows(cornerPx, light = Color.White.copy(alpha = if (dark) 0.07f else 0.9f), dark = Color.Black.copy(alpha = if (dark) 0.6f else 0.18f), base = neuBase, distance = 6.dp, blur = 12.dp)
            look == "clay" -> Modifier.softShadows(cornerPx, light = Color.Transparent, dark = androidx.compose.ui.graphics.lerp(accent, Color.Black, 0.4f).copy(alpha = 0.35f), base = clayBase, distance = 8.dp, blur = 18.dp, downOnly = true)
            else -> Modifier.shadow(14.dp, shape, ambientColor = Color.Black.copy(alpha = 0.4f), spotColor = Color.Black.copy(alpha = 0.4f))
          }
        )
        .clip(shape)
        .height(barHeight.dp)
    ) {
      when (look) {
        "glass" -> {
          GlassBackdropLayer(source, shape, blur, Modifier.matchParentSize())
          Box(
            Modifier.matchParentSize()
              .background(Brush.verticalGradient(listOf(tintBase.copy(alpha = (tintAlpha + 0.08f).coerceAtMost(1f)), tintBase.copy(alpha = (tintAlpha - 0.06f).coerceAtLeast(0f)))))
              .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.07f else 0.18f), Color.Transparent)))
              .then(if (edgeW > 0.05f) Modifier.border(edgeW.dp, Brush.verticalGradient(listOf(edgeColor, edgeColor.copy(alpha = edgeColor.alpha * 0.35f))), shape) else Modifier)
          )
        }
        "neu" -> Box(Modifier.matchParentSize().background(neuBase))
        "clay" -> Box(
          Modifier.matchParentSize().background(clayBase)
            // Puffy clay: light on the top left, a little shade along the bottom.
            .background(Brush.radialGradient(listOf(Color.White.copy(alpha = if (dark) 0.14f else 0.55f), Color.Transparent), center = Offset(60f, 0f), radius = 420f))
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = if (dark) 0.22f else 0.08f))))
        )
        "material" -> Box(Modifier.matchParentSize().background(materialBase))
        else -> {}
      }
      // Press glow.
      Box(
        Modifier.matchParentSize().drawBehind {
          val a = glow.value * NavBar.f(g, "glowAmt")
          if (a > 0.01f) {
            val r = size.height * (1.2f + 1.4f * glow.value)
            drawCircle(Brush.radialGradient(listOf(glowColor.copy(alpha = 0.55f * a), Color.Transparent), center = glowAt, radius = r), radius = r, center = glowAt)
          }
        }
      )
      // The sliding pill and the tabs.
      Box(Modifier.padding(horizontal = 6.dp).fillMaxHeight()) {
        if (placed || target != null) {
          val pillH = (barHeight - 12f).coerceAtLeast(24f) * pillScale.coerceIn(0.6f, 1f)
          val stretch = if (anim == "full") ((right.value - left.value) - ((target?.second ?: 0f) - (target?.first ?: 0f))).coerceAtLeast(0f) else 0f
          val squeeze = 1f - (stretch / 900f).coerceAtMost(0.12f)
          val growX = with(density) { ((pillScale - 1f).coerceAtLeast(0f) * 12f).dp.toPx() }
          if (look == "minimal") {
            // Minimal: a small dot under the open tab.
            val dot = with(density) { 6.dp.toPx() }
            Box(
              Modifier
                .offset { IntOffset(((left.value + right.value) / 2f - dot / 2f).roundToInt(), with(density) { (barHeight.dp - 9.dp).roundToPx() }) }
                .size(6.dp).clip(CircleShape).background(accent)
            )
          } else {
            Box(
              Modifier
                .offset { IntOffset((left.value - growX).roundToInt(), 0) }
                .width(with(density) { ((right.value - left.value + growX * 2).coerceAtLeast(0f)).toDp() })
                .height(barHeight.dp)
                .padding(vertical = ((barHeight - pillH) / 2f).coerceAtLeast(2f).dp)
                .graphicsLayer { scaleX = lens; scaleY = lens * squeeze }
                .then(if (glowOn && glow.value > 0.01f) Modifier.shadow((10f * glow.value).dp, shape, ambientColor = glowColor, spotColor = glowColor) else Modifier)
                .clip(shape)
                .background(pillColor.copy(alpha = if (look == "glass" && tintAlpha < 0.25f) 0.92f else 1f))
                .then(
                  when (look) {
                    // Pressed in: darker on the top left, lighter on the bottom right.
                    "neu" -> Modifier.background(Brush.linearGradient(listOf(Color.Black.copy(alpha = if (dark) 0.35f else 0.10f), Color.White.copy(alpha = if (dark) 0.04f else 0.6f))))
                    "clay" -> Modifier.background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.12f))))
                    else -> Modifier
                  }
                )
            )
          }
        }
        Row(
          modifier = Modifier.fillMaxHeight()
            .pointerInput(tabs) {
              detectHorizontalDragGestures(
                onDragStart = { o ->
                  if (anim == "off") return@detectHorizontalDragGestures
                  dragging = true; dragX = o.x; hovered = tabAt(o.x)
                  if (collapsed) NavBar.collapsed.value = false
                },
                onDragEnd = {
                  val h = hovered
                  dragging = false; hovered = null
                  if (h != null && h != currentTab) onSelectTab(h)
                },
                onDragCancel = { dragging = false; hovered = null },
                onHorizontalDrag = { change, dx ->
                  change.consume()
                  dragX += dx
                  val now = tabAt(dragX)
                  if (now != hovered) { hovered = now; tick() }
                  startGlow(Offset(dragX, size.height / 2f))
                }
              )
            },
          verticalAlignment = Alignment.CenterVertically
        ) {
          tabs.forEach { destination ->
            val selected = destination == currentTab
            AnimatedVisibility(
              visible = !collapsed || selected,
              enter = fadeIn() + expandHorizontally(),
              exit = fadeOut() + shrinkHorizontally(),
              // Measured here, inside the bar's row (so the pill lands under the right tab).
              modifier = Modifier.onGloballyPositioned {
                val x = it.positionInParent().x
                bounds[destination] = x to (x + it.size.width)
              }
            ) {
              GlassTab(
                destination = destination,
                selected = selected,
                tint = if (destination == pillTab) (if (look == "minimal") accent else onPill) else idleTint,
                showLabel = !collapsed && (labelsMode == "all" || (labelsMode == "selected" && selected)),
                iconSize = iconSize,
                tabHeight = (barHeight - 8f).coerceAtLeast(28f),
                anim = anim,
                leftOf = { bounds[destination]?.first ?: 0f },
                onPress = { at -> pressed = destination; startGlow(at) },
                onRelease = { pressed = null },
                onTap = {
                  if (collapsed) NavBar.collapsed.value = false
                  if (destination != currentTab) tick()
                  onSelectTab(destination)
                }
              )
            }
          }
        }
      }
      // Glass edge on top of everything.
      if (look == "glass" && edgeW > 0.05f) Box(Modifier.matchParentSize().border(edgeW.dp, Brush.verticalGradient(listOf(edgeColor, edgeColor.copy(alpha = edgeColor.alpha * 0.35f))), shape))
    }
  }
}

/** Soft shadows drawn around a rounded shape: light on the top left and dark on the bottom right (neumorphism), or only below (clay). */
private fun Modifier.softShadows(
  cornerPx: Float,
  light: Color,
  dark: Color,
  base: Color,
  distance: androidx.compose.ui.unit.Dp,
  blur: androidx.compose.ui.unit.Dp,
  downOnly: Boolean = false
): Modifier = drawBehind {
  val d = distance.toPx()
  val b = blur.toPx()
  drawIntoCanvas { c ->
    val p = android.graphics.Paint().apply { isAntiAlias = true; color = base.toArgb() }
    if (!downOnly && light.alpha > 0f) {
      p.setShadowLayer(b, -d, -d, light.toArgb())
      c.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, cornerPx, cornerPx, p)
    }
    p.setShadowLayer(b, if (downOnly) 0f else d, d, dark.toArgb())
    c.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, cornerPx, cornerPx, p)
  }
}

/** The bar's colour themes. */
object NavBarColors {
  val palettes = listOf(
    "theme" to "Theme", "wallpaper" to "Wallpaper", "teal" to "Teal", "purple" to "Purple",
    "sunset" to "Sunset", "ocean" to "Ocean", "rose" to "Rose", "mono" to "Mono"
  )

  fun accent(key: String, colors: androidx.compose.material3.ColorScheme, context: android.content.Context, dark: Boolean): Color = when (key) {
    "wallpaper" ->
      if (Build.VERSION.SDK_INT >= 31) (if (dark) androidx.compose.material3.dynamicDarkColorScheme(context) else androidx.compose.material3.dynamicLightColorScheme(context)).primary
      else colors.primary
    "teal" -> Color(0xFF14B8A6)
    "purple" -> Color(0xFF8B5CF6)
    "sunset" -> Color(0xFFF97316)
    "ocean" -> Color(0xFF0EA5E9)
    "rose" -> Color(0xFFF43F5E)
    "mono" -> if (dark) Color(0xFFE5E7EB) else Color(0xFF1F2937)
    else -> colors.primary
  }
}

@Composable
private fun GlassTab(
  destination: FlowDestination,
  selected: Boolean,
  tint: Color,
  showLabel: Boolean,
  iconSize: Float,
  tabHeight: Float,
  anim: String,
  leftOf: () -> Float,
  onPress: (Offset) -> Unit,
  onRelease: () -> Unit,
  onTap: () -> Unit
) {
  val colors = MaterialTheme.colorScheme
  var down by remember { mutableStateOf(false) }
  // Press squish, with a small overshoot when let go.
  val squish by animateFloatAsState(
    if (down && anim != "off") 0.86f else 1f,
    if (anim == "full") spring(dampingRatio = 0.42f, stiffness = 520f) else spring(dampingRatio = 0.9f, stiffness = 900f),
    label = "squish"
  )
  // Icon bounce when the tab opens.
  val bounce = remember { Animatable(1f) }
  var seenSelect by remember { mutableIntStateOf(0) }
  LaunchedEffect(selected) {
    if (selected && seenSelect++ > 0 && anim == "full") {
      bounce.snapTo(0.78f)
      bounce.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 900f))
    }
  }
  Row(
    modifier = Modifier
      .height(tabHeight.dp)
      .graphicsLayer { scaleX = squish; scaleY = squish }
      .pointerInput(destination) {
        detectTapGestures(
          onPress = { o ->
            down = true
            onPress(Offset(leftOf() + o.x, size.height / 2f))
            tryAwaitRelease()
            down = false
            onRelease()
          },
          onTap = { onTap() }
        )
      }
      .padding(horizontal = if (showLabel) 16.dp else 14.dp)
      .testTag("nav_tab_${destination.name.lowercase()}"),
    verticalAlignment = Alignment.CenterVertically
  ) {
    val (filledIcon, outlinedIcon) = destination.icons()
    Icon(
      imageVector = if (selected) filledIcon else outlinedIcon,
      contentDescription = destination.label,
      tint = tint,
      modifier = Modifier.size(iconSize.dp).graphicsLayer { scaleX = bounce.value; scaleY = bounce.value }
    )
    AnimatedVisibility(
      visible = showLabel,
      enter = fadeIn(tween(140, delayMillis = 30)) + expandHorizontally(spring(dampingRatio = 0.85f, stiffness = 1400f)),
      exit = fadeOut(tween(90)) + shrinkHorizontally(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium))
    ) {
      Row {
        Spacer(Modifier.width(8.dp))
        Text(destination.label, style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1)
      }
    }
  }
}

/** A round glass button (the floating search button), with the same press glow. */
@Composable
fun GlassFab(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val colors = MaterialTheme.colorScheme
  val g by NavBar.glassValues.collectAsState()
  var down by remember { mutableStateOf(false) }
  val squish by animateFloatAsState(if (down) 0.88f else 1f, spring(dampingRatio = 0.42f, stiffness = 520f), label = "fab")
  val glowA by animateFloatAsState(if (down && NavBar.bool(g, "glow")) 1f else 0f, tween(if (down) 120 else 600), label = "fabGlow")
  val tintBase = when (NavBar.str(g, "tint")) {
    "dark" -> Color(0xFF0E0E12)
    "light" -> Color(0xFFF7F7FA)
    "accent" -> colors.primary
    else -> colors.surface
  }
  val edge = (if (tintBase.luminance() < 0.5f) Color.White else Color.Black).copy(alpha = NavBar.f(g, "edge").coerceIn(0f, 1f) + 0.05f)
  val accentFab = NavBarColors.accent(NavBar.str(g, "palette"), colors, androidx.compose.ui.platform.LocalContext.current, colors.background.luminance() < 0.5f)
  val glowColor = when (NavBar.str(g, "glowColor")) { "white" -> Color.White; "tab" -> colors.tertiary; else -> accentFab }
  Box(
    modifier = modifier
      .size(58.dp)
      .graphicsLayer { scaleX = squish; scaleY = squish }
      .shadow((12f + 10f * glowA).dp, CircleShape, ambientColor = glowColor.copy(alpha = 0.3f + 0.5f * glowA), spotColor = glowColor.copy(alpha = 0.3f + 0.5f * glowA))
      .clip(CircleShape)
      .background(Brush.verticalGradient(listOf(tintBase.copy(alpha = 0.78f), tintBase.copy(alpha = 0.62f))))
      .background(Brush.radialGradient(listOf(glowColor.copy(alpha = 0.45f * glowA * NavBar.f(g, "glowAmt")), Color.Transparent)))
      .border(NavBar.f(g, "edgeW").coerceAtLeast(0.5f).dp, edge, CircleShape)
      .pointerInput(Unit) {
        detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }, onTap = { onClick() })
      },
    contentAlignment = Alignment.Center
  ) {
    Icon(icon, contentDescription = label, tint = accentFab, modifier = Modifier.size(26.dp))
  }
}
