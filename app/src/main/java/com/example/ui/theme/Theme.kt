package com.example.ui.theme

import androidx.compose.runtime.collectAsState

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

val LocalAppearanceSettings = staticCompositionLocalOf { AppearanceSettings() }

private val FlowDarkColorScheme =
  darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF042233),
    primaryContainer = Color(0xFF133A52),
    onPrimaryContainer = Color(0xFFCBEFFF),
    secondary = Color(0xFF818CF8),
    onSecondary = Color(0xFF0E1438),
    secondaryContainer = Color(0xFF272E59),
    onSecondaryContainer = Color(0xFFE0E5FF),
    tertiary = Color(0xFFA78BFA),
    background = FlowDarkBackground,
    onBackground = FlowDarkOnSurface,
    surface = FlowDarkSurface,
    onSurface = FlowDarkOnSurface,
    surfaceVariant = FlowDarkSurfaceContainer,
    onSurfaceVariant = FlowDarkOnSurfaceVariant,
    surfaceContainerLow = FlowDarkSurface,
    surfaceContainer = FlowDarkSurfaceContainer,
    surfaceContainerHigh = FlowDarkSurfaceHigh,
    outline = Color(0xFF313B4F),
    error = FlowRose
  )

private val FlowAmoledColorScheme =
  FlowDarkColorScheme.copy(
    background = FlowAmoledBackground,
    surface = FlowAmoledSurface,
    surfaceVariant = FlowAmoledContainer,
    surfaceContainerLow = FlowAmoledSurface,
    surfaceContainer = FlowAmoledContainer,
    surfaceContainerHigh = FlowAmoledContainerHigh,
    outline = Color(0xFF232A38)
  )

private val FlowLightColorScheme =
  lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8F2FF),
    onPrimaryContainer = Color(0xFF062C42),
    secondary = Color(0xFF4F46E5),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE4E6FF),
    onSecondaryContainer = Color(0xFF191559),
    tertiary = Color(0xFF7C3AED),
    background = FlowLightBackground,
    onBackground = FlowLightOnSurface,
    surface = FlowLightSurface,
    onSurface = FlowLightOnSurface,
    surfaceVariant = FlowLightSurfaceContainer,
    onSurfaceVariant = FlowLightOnSurfaceVariant,
    surfaceContainerLow = FlowLightSurface,
    surfaceContainer = FlowLightSurfaceContainer,
    surfaceContainerHigh = FlowLightSurfaceHigh,
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFE11D48)
  )

val PlexoShapes =
  Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(34.dp)
  )

@Composable
fun PlexoTheme(
  appearanceSettings: AppearanceSettings = AppearanceSettings(),
  content: @Composable () -> Unit
) {
  val context = LocalContext.current
  val systemDark = isSystemInDarkTheme()

  // Lite mode: plain Material You colours taken from the phone's wallpaper (Android 12+).
  val lite = com.example.core.CorePrefs.liteMode.collectAsState().value
  val colorScheme =
    if (lite && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      if (appearanceSettings.themeMode == ThemeMode.LIGHT) dynamicLightColorScheme(context) else dynamicDarkColorScheme(context)
    } else when (appearanceSettings.themeMode) {
      ThemeMode.MATERIAL_YOU -> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
          if (systemDark) FlowDarkColorScheme else FlowLightColorScheme
        }
      }
      ThemeMode.DARK -> FlowDarkColorScheme
      ThemeMode.LIGHT -> FlowLightColorScheme
      ThemeMode.TRUE_BLACK -> FlowAmoledColorScheme
    }

  // Colour theme: not when the colours come from the wallpaper (Material You or Lite mode).
  ColorThemes.init(context)
  val colourTheme = ColorThemes.current.collectAsState().value
  val fromWallpaper = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (lite || appearanceSettings.themeMode == ThemeMode.MATERIAL_YOU)
  val themed =
    if (fromWallpaper) colorScheme
    else androidx.compose.runtime.remember(colorScheme, colourTheme) {
      ColorThemes.apply(colorScheme, colourTheme, isLight = colorScheme === FlowLightColorScheme, pureBlack = colorScheme === FlowAmoledColorScheme)
    }

  androidx.compose.runtime.SideEffect {
    val p = ColorThemes.palette(if (fromWallpaper) "ocean" else colourTheme)
    if (Accent.a != p.dark) { Accent.a = p.dark; Accent.b = p.dark2; Accent.c = p.dark3 }
  }

  CompositionLocalProvider(LocalAppearanceSettings provides appearanceSettings) {
    MaterialTheme(
      colorScheme = themed,
      typography = PlexoTypography,
      shapes = PlexoShapes
    ) {
      // Text that isn't inside a card still gets the theme's text colour (light in dark mode),
      // never Android's default black.
      CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides themed.onBackground, content = content)
    }
  }
}
