package com.example.core

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Subtitle styling (1.2 Cascade): size, text colour, background and position. Used for normal and dual subtitles. */
object SubStyle {
  data class Style(
    /** 0 small, 1 normal, 2 large, 3 extra large. */
    val size: Int = 1,
    /** 0 white, 1 yellow, 2 cyan, 3 green. */
    val color: Int = 0,
    /** 0 outline only, 1 drop shadow, 2 see-through box, 3 solid box, 4 glass pill. */
    val background: Int = 2,
    /** Distance from the bottom of the video, 0 to 30 (% of the height). */
    val raise: Int = 8,
    val bold: Boolean = false
  )

  val SIZES = listOf("Small", "Normal", "Large", "Extra large")
  val COLORS = listOf("White", "Yellow", "Cyan", "Green")
  val BACKGROUNDS = listOf("Outline", "Shadow", "See-through box", "Solid box", "Glass pill")

  private val sizeScale = listOf(0.78f, 1f, 1.25f, 1.55f)
  private val textColors = listOf(0xFFFFFFFF, 0xFFFFE066, 0xFF7DE3FF, 0xFF8CFF9E)

  private var sp: SharedPreferences? = null
  private val _style = MutableStateFlow(Style())
  val style: StateFlow<Style> = _style.asStateFlow()

  fun init(context: Context) {
    val p = context.getSharedPreferences("sub_style", Context.MODE_PRIVATE)
    sp = p
    _style.value = Style(p.getInt("size", 1), p.getInt("color", 0), p.getInt("bg", 2), p.getInt("raise", 8), p.getBoolean("bold", false))
  }

  fun set(s: Style) {
    _style.value = s
    sp?.edit()?.putInt("size", s.size)?.putInt("color", s.color)?.putInt("bg", s.background)?.putInt("raise", s.raise)?.putBoolean("bold", s.bold)?.apply()
  }

  fun reset() = set(Style())

  fun scale(s: Style): Float = sizeScale.getOrElse(s.size) { 1f }
  fun textColor(s: Style): Color = Color(textColors.getOrElse(s.color) { 0xFFFFFFFF })
  fun boxColor(s: Style): Color = when (s.background) { 2 -> Color.Black.copy(alpha = 0.5f); 3 -> Color.Black; 4 -> Color.Black.copy(alpha = 0.42f); else -> Color.Transparent }

  /** Applies the style to the player's own subtitle view. */
  @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
  fun apply(view: SubtitleView?, s: Style = style.value) {
    view ?: return
    // Glass pill: Cinora draws the line itself, so the player's own subtitles stay hidden.
    if (s.background == 4) { view.visibility = android.view.View.INVISIBLE; return }
    val fg = textColors.getOrElse(s.color) { 0xFFFFFFFF }.toInt()
    val bg = when (s.background) { 2 -> 0x80000000.toInt(); 3 -> 0xFF000000.toInt(); else -> 0 }
    val edge = when (s.background) { 0 -> CaptionStyleCompat.EDGE_TYPE_OUTLINE; 1 -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW; else -> CaptionStyleCompat.EDGE_TYPE_NONE }
    view.setApplyEmbeddedStyles(false)
    view.setApplyEmbeddedFontSizes(false)
    view.setStyle(CaptionStyleCompat(fg, bg, 0, edge, 0xFF000000.toInt(), if (s.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT))
    view.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * scale(s))
    view.setBottomPaddingFraction(s.raise / 100f)
  }
}
