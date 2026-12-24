package com.example.ui.ambience

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

/**
 * Ambience scenes are dark, moody footage (rain at night, city lights...). With the light theme,
 * dark text disappeared into them, so while an ambience is showing the player page switches to
 * light text on a gently darkened, frosted look that works over every scene.
 */
@Composable
fun AmbienceGlassTheme(active: Boolean, content: @Composable () -> Unit) {
  if (!active) return content()
  val base = MaterialTheme.colorScheme
  val ink = Color(0xFFF4F5F8)
  val glass =
    base.copy(
      background = Color(0xFF0B0C10),
      surface = Color(0xFF15161B),
      surfaceVariant = Color(0xFF23252C),
      surfaceContainer = Color(0xFF1A1B21),
      surfaceContainerHigh = Color(0xFF202128),
      surfaceContainerHighest = Color(0xFF262830),
      surfaceContainerLow = Color(0xFF15161B),
      surfaceContainerLowest = Color(0xFF0B0C10),
      onBackground = ink,
      onSurface = ink,
      onSurfaceVariant = Color(0xFFC9CCD6),
      outline = Color(0x66FFFFFF),
      outlineVariant = Color(0x33FFFFFF),
      inverseSurface = ink,
      inverseOnSurface = Color(0xFF15161B)
    )
  MaterialTheme(colorScheme = glass, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
    CompositionLocalProvider(LocalContentColor provides ink, content = content)
  }
}
