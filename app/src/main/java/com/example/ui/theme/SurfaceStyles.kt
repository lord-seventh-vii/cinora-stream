package com.example.ui.theme

import androidx.compose.runtime.collectAsState

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun PlexoSurfaceCard(
  modifier: Modifier = Modifier,
  cornerRadius: Dp = 24.dp,
  highlighted: Boolean = false,
  onClick: (() -> Unit)? = null,
  interactionSource: MutableInteractionSource? = null,
  content: @Composable BoxScope.() -> Unit
) {
  val appearance = LocalAppearanceSettings.current
  val colors = MaterialTheme.colorScheme
  val isDark = colors.background.luminance() < 0.4f
  val shape = RoundedCornerShape(cornerRadius)

  // Lite mode: plain, solid Material You cards (no glass, gradients or shadows).
  // Lite mode and the flat themes use plain, solid cards.
  val lite = com.example.core.CorePrefs.liteMode.collectAsState().value || appearance.flatLook
  val ambientGlow = !lite
  val style = if (lite) SurfaceStyle.MATERIAL_YOU else appearance.surfaceStyle
  val baseColor =
    when (style) {
      SurfaceStyle.MATERIAL_YOU ->
        if (highlighted) {
          colors.primaryContainer.copy(alpha = if (ambientGlow) 0.56f else 0.72f)
        } else {
          colors.surfaceContainer.copy(alpha = if (ambientGlow) (if (isDark) 0.54f else 0.70f) else 1f)
        }
      SurfaceStyle.CLAYMORPHISM ->
        if (highlighted) {
          colors.primaryContainer.copy(alpha = if (ambientGlow) 0.68f else 1f)
        } else {
          colors.surfaceContainerHigh.copy(alpha = if (ambientGlow) (if (isDark) 0.62f else 0.74f) else 1f)
        }
      SurfaceStyle.NEUMORPHISM ->
        if (highlighted) {
          colors.surfaceContainerHigh.copy(alpha = if (ambientGlow) 0.66f else 1f)
        } else {
          colors.background.copy(alpha = if (ambientGlow) (if (isDark) 0.58f else 0.74f) else 1f)
        }
      SurfaceStyle.FROSTED_GLASSMORPHISM ->
        if (highlighted) {
          colors.primaryContainer.copy(alpha = if (isDark) 0.40f else 0.54f)
        } else {
          colors.surfaceContainer.copy(alpha = if (isDark) 0.46f else 0.62f)
        }
    }

  val styledModifier =
    when (style) {
      SurfaceStyle.MATERIAL_YOU -> {
        modifier
          .clip(shape)
          .background(baseColor, shape)
      }

      SurfaceStyle.CLAYMORPHISM -> {
        val topHighlight =
          if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.85f)
        val bottomShadow =
          if (isDark) Color.Black.copy(alpha = 0.65f) else colors.primary.copy(alpha = 0.16f)
        modifier
          .shadow(elevation = 10.dp, shape = shape, ambientColor = bottomShadow, spotColor = bottomShadow)
          .clip(shape)
          .background(
            brush =
              Brush.linearGradient(
                colors = listOf(baseColor.copy(alpha = (baseColor.alpha + 0.14f).coerceAtMost(0.95f)), baseColor),
                start = Offset.Zero,
                end = Offset(400f, 400f)
              ),
            shape = shape
          )
          .drawBehind {
            drawRoundRect(
              brush =
                Brush.linearGradient(
                  colors = listOf(topHighlight, Color.Transparent, bottomShadow.copy(alpha = 0.35f))
                ),
              cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
            )
          }
      }

      SurfaceStyle.NEUMORPHISM -> {
        val lightRim = if (isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.92f)
        val darkDrop = if (isDark) Color.Black.copy(alpha = 0.85f) else Color(0xFFB4C0D3).copy(alpha = 0.65f)
        modifier
          .shadow(elevation = 8.dp, shape = shape, ambientColor = darkDrop, spotColor = darkDrop)
          .clip(shape)
          .background(baseColor, shape)
      }

      SurfaceStyle.FROSTED_GLASSMORPHISM -> {
        val frostBorder =
          Brush.linearGradient(
            colors =
              listOf(
                Color.White.copy(alpha = if (isDark) 0.28f else 0.72f),
                colors.primary.copy(alpha = 0.24f),
                Color.White.copy(alpha = if (isDark) 0.06f else 0.25f)
              )
          )
        modifier
          .clip(shape)
          .background(
            brush =
              Brush.verticalGradient(
                colors = listOf(baseColor.copy(alpha = baseColor.alpha + 0.08f), baseColor)
              ),
            shape = shape
          )
      }
    }

  val clickableModifier =
    if (onClick != null) {
      if (interactionSource != null) {
        styledModifier.clickable(
          interactionSource = interactionSource,
          indication = LocalIndication.current,
          onClick = onClick
        )
      } else {
        styledModifier.clickable(onClick = onClick)
      }
    } else {
      styledModifier
    }

  // Text inside a card always reads in the theme's text colour (Pure black and Flat themes included).
  androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides colors.onSurface) {
    Box(modifier = clickableModifier, content = content)
  }
}

fun coverShapeFor(style: CoverShapeStyle): Shape {
  return when (style) {
    CoverShapeStyle.ROUNDED_SQUARE -> RoundedCornerShape(24.dp)
    CoverShapeStyle.CIRCLE -> CircleShape
    CoverShapeStyle.PILL -> RoundedCornerShape(percent = 36)
    CoverShapeStyle.DIAMOND_SOFT -> RoundedCornerShape(topStart = 36.dp, topEnd = 12.dp, bottomStart = 12.dp, bottomEnd = 36.dp)
    CoverShapeStyle.SCALLOPED ->
      GenericShape { size, _ ->
        val cx = size.width / 2f
        val cy = size.height / 2f
        val baseRadius = minOf(cx, cy) * 0.90f
        val lobes = 10
        val amplitude = minOf(cx, cy) * 0.085f
        val steps = 120
        for (i in 0..steps) {
          val angle = (2.0 * PI * i) / steps
          val r = baseRadius + amplitude * cos(lobes * angle).toFloat()
          val x = cx + r * cos(angle).toFloat()
          val y = cy + r * sin(angle).toFloat()
          if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
      }
  }
}
