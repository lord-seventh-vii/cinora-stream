package com.example.ui.theme

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Colour themes: each one sets the app's accent colours and gives the backgrounds a light tint of
 * the same colour. Works with Light, Dark, Flat dark and Pure black.
 */
object ColorThemes {
  data class Palette(
    val id: String,
    val name: String,
    /** Accent on dark backgrounds. */
    val dark: Color,
    val dark2: Color,
    val dark3: Color,
    /** Accent on light backgrounds (deeper, so text stays readable). */
    val light: Color,
    val light2: Color,
    val light3: Color
  )

  val all =
    listOf(
      Palette("ocean", "Ocean", Color(0xFF38BDF8), Color(0xFF818CF8), Color(0xFFA78BFA), Color(0xFF0284C7), Color(0xFF4F46E5), Color(0xFF7C3AED)),
      Palette("violet", "Violet", Color(0xFFA78BFA), Color(0xFFF0ABFC), Color(0xFF818CF8), Color(0xFF7C3AED), Color(0xFFC026D3), Color(0xFF4F46E5)),
      Palette("rose", "Rose", Color(0xFFFB7185), Color(0xFFF9A8D4), Color(0xFFFDBA74), Color(0xFFE11D48), Color(0xFFDB2777), Color(0xFFEA580C)),
      Palette("sunset", "Sunset", Color(0xFFFB923C), Color(0xFFF472B6), Color(0xFFFACC15), Color(0xFFEA580C), Color(0xFFDB2777), Color(0xFFCA8A04)),
      Palette("gold", "Gold", Color(0xFFFACC15), Color(0xFFFB923C), Color(0xFFA3E635), Color(0xFFB45309), Color(0xFFC2410C), Color(0xFF4D7C0F)),
      Palette("forest", "Forest", Color(0xFF4ADE80), Color(0xFF2DD4BF), Color(0xFFA3E635), Color(0xFF16A34A), Color(0xFF0D9488), Color(0xFF65A30D)),
      Palette("mint", "Mint", Color(0xFF2DD4BF), Color(0xFF38BDF8), Color(0xFF86EFAC), Color(0xFF0D9488), Color(0xFF0284C7), Color(0xFF16A34A)),
      Palette("crimson", "Crimson", Color(0xFFF87171), Color(0xFFFB923C), Color(0xFFF472B6), Color(0xFFDC2626), Color(0xFFEA580C), Color(0xFFDB2777)),
      Palette("mono", "Mono", Color(0xFFE2E8F0), Color(0xFF94A3B8), Color(0xFFCBD5E1), Color(0xFF334155), Color(0xFF475569), Color(0xFF64748B))
    )

  private const val PREFS = "cinora_colour_theme"
  private val _current = MutableStateFlow("ocean")
  val current: StateFlow<String> = _current.asStateFlow()
  @Volatile private var loaded = false

  fun init(context: Context) {
    if (loaded) return
    loaded = true
    _current.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("theme", "ocean") ?: "ocean"
  }

  fun set(context: Context, id: String) {
    _current.value = id
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("theme", id).apply()
  }

  fun palette(id: String): Palette = all.firstOrNull { it.id == id } ?: all.first()

  private fun onColor(c: Color): Color {
    val lum = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
    return if (lum > 0.55f) Color(0xFF0B0E14) else Color.White
  }

  /** Applies [id] to a ready colour scheme. Ocean on its own is the original look, unchanged. */
  fun apply(base: ColorScheme, id: String, isLight: Boolean, pureBlack: Boolean): ColorScheme {
    if (id == "ocean") return base
    val p = palette(id)
    val a = if (isLight) p.light else p.dark
    val b = if (isLight) p.light2 else p.dark2
    val c = if (isLight) p.light3 else p.dark3
    // A light wash of the colour over the backgrounds (none on pure black, to keep true black).
    fun tint(x: Color, amount: Float) = if (pureBlack && x == Color(0xFF000000)) x else a.copy(alpha = amount).compositeOver(x)
    val t = if (isLight) 0.05f else 0.06f
    return base.copy(
      primary = a,
      onPrimary = onColor(a),
      primaryContainer = a.copy(alpha = if (isLight) 0.18f else 0.28f).compositeOver(base.surface),
      onPrimaryContainer = if (isLight) a.copy(alpha = 0.9f).compositeOver(Color.Black) else a.copy(alpha = 0.35f).compositeOver(Color.White),
      secondary = b,
      onSecondary = onColor(b),
      secondaryContainer = b.copy(alpha = if (isLight) 0.18f else 0.26f).compositeOver(base.surface),
      tertiary = c,
      onTertiary = onColor(c),
      background = tint(base.background, t),
      surface = tint(base.surface, t),
      surfaceVariant = tint(base.surfaceVariant, t + 0.02f),
      surfaceContainerLow = tint(base.surfaceContainerLow, t),
      surfaceContainer = tint(base.surfaceContainer, t + 0.02f),
      surfaceContainerHigh = tint(base.surfaceContainerHigh, t + 0.03f),
      outline = tint(base.outline, 0.12f)
    )
  }
}
