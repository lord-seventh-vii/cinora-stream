package com.example.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** The colour theme's three accents (bright, for dark backgrounds and the player). Ocean by default. */
object Accent {
  var a by mutableStateOf(Color(0xFF38BDF8))
  var b by mutableStateOf(Color(0xFF818CF8))
  var c by mutableStateOf(Color(0xFFA78BFA))
}

val FlowCyan: Color get() = Accent.a
val FlowIndigo: Color get() = Accent.b
val FlowViolet: Color get() = Accent.c
val FlowRose = Color(0xFFFB7185)
val FlowEmerald = Color(0xFF34D399)

val FlowDarkBackground = Color(0xFF0B0E14)
val FlowDarkSurface = Color(0xFF141923)
val FlowDarkSurfaceContainer = Color(0xFF1B2230)
val FlowDarkSurfaceHigh = Color(0xFF232C3D)
val FlowDarkOnSurface = Color(0xFFF1F5F9)
val FlowDarkOnSurfaceVariant = Color(0xFF94A3B8)

val FlowAmoledBackground = Color(0xFF000000)
val FlowAmoledSurface = Color(0xFF090B0F)
val FlowAmoledContainer = Color(0xFF11151E)
val FlowAmoledContainerHigh = Color(0xFF181E2B)

val FlowLightBackground = Color(0xFFF4F7FB)
val FlowLightSurface = Color(0xFFFFFFFF)
val FlowLightSurfaceContainer = Color(0xFFEAF0F8)
val FlowLightSurfaceHigh = Color(0xFFDFE7F2)
val FlowLightOnSurface = Color(0xFF0F172A)
val FlowLightOnSurfaceVariant = Color(0xFF475569)
