package com.example.ui.theme

enum class ThemeMode(val label: String, val subtitle: String) {
  MATERIAL_YOU("Material You", "Follows your Android wallpaper colors"),
  DARK("Flow Dark", "Deep obsidian night palette"),
  LIGHT("Flow Light", "Crisp daylight surfaces"),
  TRUE_BLACK("True Black AMOLED", "Pure #000000 canvas for OLED screens")
}

enum class SurfaceStyle(val label: String, val subtitle: String) {
  MATERIAL_YOU("Material You", "Flow expressive tonal cards and crisp outlines"),
  CLAYMORPHISM("Claymorphism", "Soft 3D puffy pillows with dual inner highlights"),
  NEUMORPHISM("Neumorphism", "Tactile extruded soft-UI shadows and highlights"),
  FROSTED_GLASSMORPHISM("Frosted Glass", "Translucent glass panels over ambient glow")
}

enum class PlayerBackdropStyle(val label: String) {
  SOLID_COLOR("Solid Color"),
  COVER_COLORS("Cover Colors"),
  MOVING_COLORS("Moving Colors"),
  COVER_SHAPES("Cover Shapes"),
  TRUE_BLACK("True Black")
}

enum class MiniPlayerStyle(val label: String) {
  TINTED("Tinted"),
  VIVID("Vivid"),
  APP_THEME("App Theme"),
  COVER_COLORS("Cover Colors"),
  BLACK("Black"),
  OUTLINED("Outlined")
}

enum class MiniPlayerProgressStyle(val label: String) {
  FILL("Fill Behind"),
  FRAME_LINE("Frame Edge"),
  STRAIGHT("Straight Line"),
  WAVY("Wavy Flow")
}

enum class CoverShapeStyle(val label: String) {
  ROUNDED_SQUARE("Rounded"),
  CIRCLE("Vinyl Circle"),
  PILL("Capsule"),
  SCALLOPED("Expressive Scallop"),
  DIAMOND_SOFT("Soft Squircle")
}

enum class MiniPlayerQuickAction(val label: String) {
  LIKE("Favorite"),
  QUEUE("Queue"),
  SHUFFLE("Shuffle"),
  SKIP_10S("Skip 10s"),
  PIP("Mini PiP")
}

/**
 * Plexo has one fixed look. Only the behaviour switches below are stored; every visual choice
 * is a constant (bleeding ambient backdrop, straight progress line, rounded covers) except
 * the dark/light switch.
 */
data class AppearanceSettings(
  val themeMode: ThemeMode = ThemeMode.DARK,
  val surfaceStyle: SurfaceStyle = SurfaceStyle.MATERIAL_YOU,
  val playerBackdropStyle: PlayerBackdropStyle = PlayerBackdropStyle.SOLID_COLOR,
  val miniPlayerStyle: MiniPlayerStyle = MiniPlayerStyle.TINTED,
  val miniPlayerProgressStyle: MiniPlayerProgressStyle = MiniPlayerProgressStyle.STRAIGHT,
  val coverShapeStyle: CoverShapeStyle = CoverShapeStyle.ROUNDED_SQUARE,
  val quickActions: List<MiniPlayerQuickAction> =
    listOf(MiniPlayerQuickAction.SKIP_10S, MiniPlayerQuickAction.QUEUE),
  val autoPlayNext: Boolean = false,
  val wifiOnlyDownloads: Boolean = true,
  val sponsorBlockEnabled: Boolean = true,
  /** Flat look: solid surfaces, no glow behind the app (Flat dark and Pure black themes). */
  val flatLook: Boolean = false,
  /** "light", "dark", "flat" or "black". */
  val themeStyle: String = "dark"
)
