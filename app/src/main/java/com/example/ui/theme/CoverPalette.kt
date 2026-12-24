package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.abs

/** Picks a stable pair of accent colors for a cover/avatar from any seed string. */
fun harmonicCoverPalette(seedKey: String): Pair<Color, Color> {
  val palette =
    listOf(
      FlowCyan to FlowIndigo,
      Color(0xFFFF6B6B) to Color(0xFF7B2CBF),
      Color(0xFF10B981) to Color(0xFF0284C7),
      Color(0xFFF59E0B) to Color(0xFFEF4444),
      Color(0xFF38BDF8) to Color(0xFFEC4899),
      Color(0xFFA855F7) to Color(0xFF06B6D4)
    )
  val index = abs(seedKey.hashCode()) % palette.size
  return palette[index]
}
