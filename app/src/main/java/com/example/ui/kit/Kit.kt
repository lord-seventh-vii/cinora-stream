package com.example.ui.kit

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Cinora's design kit: glossy pill buttons (with moving arrows), segmented switches with icons,
 * section titles with icons, shortcut tiles. They follow the colour chosen for the bottom bar.
 */
object Kit {
  /** The accent: the bottom bar's colour theme (or the app's). */
  @Composable
  fun accent(): Color {
    val colors = MaterialTheme.colorScheme
    val g by com.example.core.NavBar.glassValues.collectAsState()
    return com.example.ui.components.NavBarColors.accent(
      com.example.core.NavBar.str(g, "palette"), colors, LocalContext.current, colors.background.luminance() < 0.5f
    )
  }
}

/**
 * A glossy pill button. Primary: coloured, with a shine along the top and a soft glow under it.
 * Secondary: frosted glass. [arrows] adds "> > >" that light up one after another.
 */
@Composable
fun GlossButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
  primary: Boolean = true,
  arrows: Boolean = false,
  enabled: Boolean = true,
  height: Dp = 48.dp
) {
  val colors = MaterialTheme.colorScheme
  val accent = Kit.accent()
  val dark = colors.background.luminance() < 0.5f
  var down by remember { mutableStateOf(false) }
  val squish by animateFloatAsState(if (down) 0.94f else 1f, spring(dampingRatio = 0.45f, stiffness = 700f), label = "gloss")
  val shape = RoundedCornerShape(50)
  val base = if (primary) accent else (if (dark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.72f))
  val onBase = if (primary) (if (accent.luminance() > 0.6f) Color.Black else Color.White) else colors.onSurface
  Box(
    modifier = modifier
      .height(height)
      .graphicsLayer { scaleX = squish; scaleY = squish; alpha = if (enabled) 1f else 0.45f }
      .then(
        if (primary) Modifier.shadow(14.dp, shape, ambientColor = accent, spotColor = accent)
        else Modifier.shadow(6.dp, shape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f))
      )
      .clip(shape)
      .background(
        if (primary) Brush.verticalGradient(listOf(lerp(base, Color.White, 0.12f), base, lerp(base, Color.Black, 0.12f)))
        else Brush.verticalGradient(listOf(base, base))
      )
      // Shine along the top.
      .background(Brush.verticalGradient(0f to Color.White.copy(alpha = if (primary) 0.32f else 0.5f), 0.45f to Color.Transparent))
      .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.08f))), shape)
      .pointerInput(enabled) {
        if (!enabled) return@pointerInput
        detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }, onTap = { onClick() })
      }
      .padding(horizontal = 20.dp),
    contentAlignment = Alignment.Center
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (icon != null) {
        Icon(icon, null, tint = onBase, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
      }
      Text(text, color = onBase, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
      if (arrows) {
        Spacer(Modifier.width(6.dp))
        MovingArrows(onBase)
      }
    }
  }
}

/** "> > >" lighting up one after another, inviting a tap. */
@Composable
fun MovingArrows(color: Color) {
  val t = rememberInfiniteTransition(label = "arrows")
  val phase by t.animateFloat(0f, 3f, infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart), label = "arrowPhase")
  Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
    for (i in 0 until 3) {
      val d = ((phase - i + 3f) % 3f)
      val a = (1f - d / 1.6f).coerceIn(0.25f, 1f)
      Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = color, modifier = Modifier.size(20.dp).alpha(a))
    }
  }
}

/** A rounded strip of choices with icons (like Theme: auto · light · dark). */
@Composable
fun IconSegments(options: List<Pair<ImageVector, String>>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
  val colors = MaterialTheme.colorScheme
  val accent = Kit.accent()
  Row(
    modifier.clip(RoundedCornerShape(50)).background(colors.onSurface.copy(alpha = 0.08f)).padding(4.dp),
    horizontalArrangement = Arrangement.spacedBy(2.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    options.forEachIndexed { i, (icon, label) ->
      val on = i == selected
      Box(
        Modifier.clip(RoundedCornerShape(50))
          .background(if (on) accent.copy(alpha = 0.9f) else Color.Transparent)
          .clickable { onSelect(i) }
          .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
      ) {
        Icon(icon, label, tint = if (on) (if (accent.luminance() > 0.6f) Color.Black else Color.White) else colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
      }
    }
  }
}

/** A section title with an outline icon and a "›" to open the full list. */
@Composable
fun SectionTitle(icon: ImageVector?, title: String, onMore: (() -> Unit)? = null, modifier: Modifier = Modifier) {
  val colors = MaterialTheme.colorScheme
  Row(
    modifier.fillMaxWidth().then(if (onMore != null) Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onMore) else Modifier)
      .padding(horizontal = 16.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    if (icon != null) {
      Icon(icon, null, tint = colors.onSurface.copy(alpha = 0.8f), modifier = Modifier.size(22.dp))
      Spacer(Modifier.width(10.dp))
    }
    Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
    if (onMore != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "See all", tint = colors.onSurfaceVariant)
  }
}

/** A soft tinted tile with an icon, a name and a count (History 33 · Liked 31 …). */
@Composable
fun ShortcutTile(icon: ImageVector, label: String, count: Int?, tint: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val colors = MaterialTheme.colorScheme
  val dark = colors.background.luminance() < 0.5f
  Row(
    modifier.clip(RoundedCornerShape(18.dp))
      .background(lerp(colors.surface, tint, if (dark) 0.16f else 0.10f))
      .border(1.dp, tint.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 14.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
    Text(label, style = MaterialTheme.typography.titleSmall, color = colors.onSurface, maxLines = 1, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
    if (count != null) Text("%,d".format(count), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = colors.onSurface.copy(alpha = 0.75f))
  }
}
