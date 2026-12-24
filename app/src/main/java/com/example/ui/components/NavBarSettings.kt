package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.ViewWeek
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.NavBar
import com.example.ui.FlowDestination

/**
 * Settings → Appearance → Bottom bar, as tidy folding cards:
 * Preview · Style · Colours · Glass · Shape · Edge and shadow · Touch and motion · Tabs · Reset.
 */
@Composable
fun NavBarSettings() {
  NavBar.init(LocalContext.current)
  val colors = MaterialTheme.colorScheme
  val style by NavBar.style.collectAsState()
  val g by NavBar.glassValues.collectAsState()
  val look = if (style == "classic") "classic" else NavBar.str(g, "look")

  Text("Bottom bar", style = MaterialTheme.typography.titleSmall, color = colors.primary, modifier = Modifier.padding(start = 4.dp, top = 10.dp))
  if (style != "classic") Preview(150)

  Fold("style", Icons.Rounded.Style, "Style", lookName(look), startOpen = true) {
    val looks = listOf(
      "glass" to "Liquid glass",
      "neu" to "Neumorphism",
      "clay" to "Clay",
      "material" to "Material You",
      "minimal" to "Minimal",
      "classic" to "Classic"
    )
    looks.chunked(3).forEach { row ->
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        row.forEach { (k, name) ->
          StyleTile(k, name, look == k, Modifier.weight(1f)) {
            if (k == "classic") NavBar.setStyle("classic") else NavBar.applyLook(k)
          }
        }
      }
    }
    Text(lookHelp(look), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
  }

  if (style == "classic") {
    Fold("tabs", Icons.Rounded.ViewWeek, "Tabs", "Names, show, hide and order") { TabsControls() }
    Fold("mini_c", Icons.Rounded.PictureInPictureAlt, "Mini player and menus", "Colours, breathing edge, quick menu") { MiniControls(look) }
    return
  }

  Fold("colours", Icons.Rounded.Palette, "Colours", NavBarColors.palettes.firstOrNull { it.first == NavBar.str(g, "palette") }?.second ?: "Theme", startOpen = true) {
    val context = LocalContext.current
    val dark = colors.background.luminance() < 0.5f
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      NavBarColors.palettes.forEach { (k, name) ->
        val c = NavBarColors.accent(k, colors, context, dark)
        val on = NavBar.str(g, "palette") == k
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(58.dp).clickable { NavBar.set("palette", k) }) {
          Box(
            Modifier.size(42.dp).clip(CircleShape).background(c)
              .border(if (on) 3.dp else 1.dp, if (on) colors.onBackground else colors.onSurface.copy(alpha = 0.15f), CircleShape),
            contentAlignment = Alignment.Center
          ) { if (on) Icon(Icons.Rounded.Check, null, tint = if (c.luminance() > 0.6f) Color.Black else Color.White, modifier = Modifier.size(20.dp)) }
          Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
        }
      }
    }
    Text("Wallpaper takes the colours of your phone's wallpaper (Android 12 and newer).", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
  }

  // The finer controls wait behind one button, so the page stays short.
  var more by rememberSaveable { mutableStateOf(false) }
  Fold("tabs_top", Icons.Rounded.ViewWeek, "Tabs", "Names, show, hide and order") { TabsControls() }
  TextButton(onClick = { more = !more }) { Text(if (more) "Fewer options" else "More options: glass, shape, edge, motion, mini player") }
  if (more && look == "glass") {
    Fold("glass", Icons.Rounded.BlurOn, "Glass", "Blur ${NavBar.f(g, "blur").toInt()} · see-through ${((1 - NavBar.f(g, "alpha")) * 100).toInt()}%") {
      Preview(110)
      SliderRow("Blur", "How frosted the glass is (Android 12 and newer)", NavBar.f(g, "blur"), 0f..40f) { NavBar.set("blur", it) }
      SliderRow("Transparency", "How much of the screen shows through", 1f - NavBar.f(g, "alpha"), 0f..1f, percent = true) { NavBar.set("alpha", 1f - it) }
      Label("Tint")
      Segments(listOf("theme" to "Theme", "dark" to "Dark", "light" to "Light", "accent" to "Colour"), NavBar.str(g, "tint")) { NavBar.set("tint", it) }
    }
  }

  if (more) Fold("shape", Icons.Rounded.CropSquare, "Shape", "Roundness, height, pill and icon size, gap") {
    Preview(110)
    SliderRow("Roundness", "Square corners to a full capsule", NavBar.f(g, "round"), 0f..50f, percent = true, max = 50f) { NavBar.set("round", it) }
    SliderRow("Bar height", null, NavBar.f(g, "height"), 48f..76f) { NavBar.set("height", it) }
    if (look != "minimal") SliderRow("Pill size", "The open tab's pill", NavBar.f(g, "pill"), 0.7f..1.3f, percent = true, max = 1f) { NavBar.set("pill", it) }
    SliderRow("Icon size", null, NavBar.f(g, "icon"), 18f..30f) { NavBar.set("icon", it) }
    SliderRow("Floating gap", "Space around the bar", NavBar.f(g, "gap"), 0f..28f) { NavBar.set("gap", it) }
  }

  if (more) Fold("edge", Icons.Rounded.WbSunny, "Edge and shadow", if (NavBar.bool(g, "shadow")) "Shadow on" else "Shadow off") {
    if (look == "glass") {
      SliderRow("Edge glow", "The light border around the glass", NavBar.f(g, "edge"), 0f..0.6f, percent = true, max = 0.6f) { NavBar.set("edge", it) }
      SliderRow("Edge thickness", null, NavBar.f(g, "edgeW"), 0f..2.5f) { NavBar.set("edgeW", it) }
    }
    if (look != "minimal") SwitchRow("Shadow", if (look == "neu") "The raised look comes from these shadows" else "A soft shadow under the bar", NavBar.bool(g, "shadow")) { NavBar.set("shadow", it) }
    SwitchRow("Matching search button", "The round search button takes the same look", NavBar.bool(g, "glassFab")) { NavBar.set("glassFab", it) }
  }

  if (more) Fold("touch", Icons.Rounded.TouchApp, "Touch and motion", motionName(NavBar.str(g, "anim"))) {
    Label("Animations")
    Segments(listOf("full" to "Full", "simple" to "Simple", "off" to "Off"), NavBar.str(g, "anim")) { NavBar.set("anim", it) }
    Text(
      when (NavBar.str(g, "anim")) {
        "full" -> "The pill slides and stretches like liquid, tabs squish when pressed, icons bounce. Lite mode uses Simple."
        "simple" -> "The pill slides smoothly; no stretch or bounce."
        else -> "No animation."
      },
      style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
    )
    if (NavBar.str(g, "anim") != "off") {
      val sp = NavBar.f(g, "speed")
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Pill speed", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(when { sp >= 0.98f -> "Instant"; sp >= 0.55f -> "Fast"; sp >= 0.3f -> "Normal"; else -> "Relaxed" }, style = MaterialTheme.typography.labelLarge, color = colors.primary)
      }
      Slider(value = sp, onValueChange = { NavBar.set("speed", it) }, valueRange = 0f..1f)
    }
    SwitchRow("Press glow", "Light spreads from your finger when you tap", NavBar.bool(g, "glow")) { NavBar.set("glow", it) }
    if (NavBar.bool(g, "glow")) {
      SliderRow("Glow strength", null, NavBar.f(g, "glowAmt"), 0.1f..1f, percent = true) { NavBar.set("glowAmt", it) }
      Segments(listOf("accent" to "Colour", "white" to "White", "tab" to "Second colour"), NavBar.str(g, "glowColor")) { NavBar.set("glowColor", it) }
    }
    SwitchRow("Shrink while scrolling", "Scrolling down makes the bar small; scroll up or tap it to bring it back", NavBar.bool(g, "shrink")) { NavBar.set("shrink", it) }
    SwitchRow("Vibration", "A light tick when switching tabs", NavBar.bool(g, "haptics")) { NavBar.set("haptics", it) }
  }

  if (more) Fold("mini", Icons.Rounded.PictureInPictureAlt, "Mini player and menus", "Glass, colours, breathing edge, quick menu") { MiniControls(look) }

  TextButton(onClick = { NavBar.resetGlass(); NavBar.setStyle("classic") }) { Text("Reset bottom bar to default") }
}

private fun lookName(k: String) = when (k) {
  "neu" -> "Neumorphism"; "clay" -> "Clay"; "material" -> "Material You"; "minimal" -> "Minimal"; "classic" -> "Classic"; else -> "Liquid glass"
}

private fun lookHelp(k: String) = when (k) {
  "neu" -> "Soft and solid, as if pressed out of the screen. The open tab looks pressed in."
  "clay" -> "Puffy and rounded, like soft clay, in your colour."
  "material" -> "Android's own Material You: a calm tonal bar and a rounded pill."
  "minimal" -> "No background, just icons, with a dot under the open tab."
  "classic" -> "The original full-width bar."
  else -> "Frosted glass with real blur; the pill slides and stretches like liquid."
}

private fun motionName(k: String) = when (k) { "simple" -> "Simple animations"; "off" -> "No animations"; else -> "Full animations" }

/** A live bar on a colourful picture, to try every change. */
@Composable
private fun Preview(heightDp: Int) {
  val colors = MaterialTheme.colorScheme
  var tab by rememberSaveable { mutableStateOf(FlowDestination.HOME.name) }
  val local = remember { GlassSource() }
  Box(Modifier.fillMaxWidth().height(heightDp.dp).clip(RoundedCornerShape(20.dp))) {
    Box(
      Modifier.matchParentSize().glassSource(local).drawBehind {
        drawRect(Brush.linearGradient(listOf(colors.primary, colors.tertiary, colors.secondary)))
        val w = size.width / 7f
        for (i in 0 until 8) drawRect(Color.White.copy(alpha = if (i % 2 == 0) 0.35f else 0.05f), topLeft = Offset(i * w, 0f), size = Size(w / 2f, size.height))
        drawCircle(Color(0xFFFFD54F), radius = size.height * 0.28f, center = Offset(size.width * 0.3f, size.height * 0.55f))
        drawCircle(Color(0xFF26C6DA), radius = size.height * 0.22f, center = Offset(size.width * 0.75f, size.height * 0.65f))
      }
    )
    GlassNavBar(
      currentTab = FlowDestination.valueOf(tab),
      onSelectTab = { tab = it.name },
      tabs = listOf(FlowDestination.HOME, FlowDestination.SUBSCRIPTIONS, FlowDestination.LIBRARY, FlowDestination.SETTINGS),
      modifier = Modifier.align(Alignment.BottomCenter),
      source = local,
      insets = false
    )
  }
}

/** A folding card: a header row that opens or closes its content. */
@Composable
private fun Fold(key: String, icon: ImageVector, title: String, summary: String, startOpen: Boolean = false, content: @Composable () -> Unit) {
  val colors = MaterialTheme.colorScheme
  var open by rememberSaveable(key) { mutableStateOf(startOpen) }
  val turn by animateFloatAsState(if (open) 180f else 0f, label = "fold")
  com.example.ui.theme.PlexoSurfaceCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
    Column {
      Row(
        Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(colors.primary.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
          Icon(icon, null, tint = colors.primary, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
          Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
          Text(summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
        }
        Icon(Icons.Rounded.KeyboardArrowDown, if (open) "Close" else "Open", tint = colors.onSurfaceVariant, modifier = Modifier.rotate(turn))
      }
      AnimatedVisibility(visible = open) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
      }
    }
  }
}

/** A small drawing of each style to pick from. */
@Composable
private fun StyleTile(look: String, name: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val dark = colors.background.luminance() < 0.5f
  Column(
    modifier.clip(RoundedCornerShape(16.dp))
      .border(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.onSurface.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
      .clickable(onClick = onClick).padding(8.dp),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Box(
      Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp))
        .background(if (look == "glass") Brush.linearGradient(listOf(colors.primary, colors.tertiary)) else Brush.linearGradient(listOf(colors.background, colors.background))),
      contentAlignment = Alignment.Center
    ) {
      val bar = Modifier.fillMaxWidth(0.86f).height(18.dp)
      when (look) {
        "glass" -> Box(bar.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.35f)).border(1.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(50)))
        "neu" -> Box(
          bar.drawBehind {
            drawRoundRect(Color.Black.copy(alpha = if (dark) 0.5f else 0.12f), topLeft = Offset(3f, 3f), size = size, cornerRadius = CornerRadius(size.height / 2))
            drawRoundRect(Color.White.copy(alpha = if (dark) 0.06f else 0.9f), topLeft = Offset(-3f, -3f), size = size, cornerRadius = CornerRadius(size.height / 2))
            drawRoundRect(colors.background, size = size, cornerRadius = CornerRadius(size.height / 2))
          }
        )
        "clay" -> Box(bar.clip(RoundedCornerShape(50)).background(Brush.verticalGradient(listOf(colors.primary.copy(alpha = 0.55f), colors.primary.copy(alpha = 0.85f)))))
        "material" -> Box(bar.clip(RoundedCornerShape(8.dp)).background(colors.surfaceVariant))
        "minimal" -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
          repeat(4) { i -> Box(Modifier.size(if (i == 0) 8.dp else 6.dp).clip(CircleShape).background(if (i == 0) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.5f))) }
        }
        else -> Box(Modifier.fillMaxWidth().height(18.dp).background(colors.surfaceVariant))
      }
    }
    Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
  }
}

@Composable
private fun TabsControls() {
  val colors = MaterialTheme.colorScheme
  val labels by NavBar.labels.collectAsState()
  val hidden by NavBar.hidden.collectAsState()
  val order by NavBar.order.collectAsState()
  val all = FlowDestination.entries.filter {
    (it != FlowDestination.PLUGINS || com.example.core.Features.ADDONS) &&
      (it != FlowDestination.LIBRARY || com.example.core.Features.LIBRARY) &&
      (it != FlowDestination.SUBSCRIPTIONS || com.example.core.Features.SUBSCRIPTIONS)
  }
  val arranged = NavBar.arrange(all, order, emptySet())
  Label("Tab names")
  Segments(listOf("selected" to "Open tab", "all" to "All", "none" to "None"), labels) { NavBar.setLabels(it) }
  Label("Show and order")
  Text("Home and Settings always stay. Subs shows once you follow a channel; Shorts follows its own switch.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
  arranged.forEachIndexed { i, tab ->
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(tab.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
      IconButton(onClick = { NavBar.move(tab, -1, all) }, enabled = i > 0) { Icon(Icons.Rounded.KeyboardArrowUp, "Move up") }
      IconButton(onClick = { NavBar.move(tab, 1, all) }, enabled = i < arranged.lastIndex) { Icon(Icons.Rounded.KeyboardArrowDown, "Move down") }
      if (tab in NavBar.locked) Icon(Icons.Rounded.Lock, "Always shown", tint = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 14.dp).size(20.dp))
      else Switch(checked = tab.name !in hidden, onCheckedChange = { NavBar.setHidden(tab, !it) })
    }
  }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelLarge)

/** One rounded strip with the choices side by side (like a segmented switch). */
@Composable
private fun Segments(options: List<Pair<String, String>>, current: String, onPick: (String) -> Unit) {
  val colors = MaterialTheme.colorScheme
  Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(colors.onSurface.copy(alpha = 0.07f)).padding(4.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp)
  ) {
    options.forEach { (k, label) ->
      val on = current == k
      Box(
        Modifier.weight(1f).clip(RoundedCornerShape(50))
          .background(if (on) colors.primary else Color.Transparent)
          .clickable { onPick(k) }.padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
      ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) colors.onPrimary else colors.onSurface, maxLines = 1)
      }
    }
  }
}

@Composable
private fun SliderRow(
  title: String,
  sub: String?,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  percent: Boolean = false,
  max: Float = range.endInclusive,
  onChange: (Float) -> Unit
) {
  val colors = MaterialTheme.colorScheme
  Column {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
      Text(
        if (percent) "${(value / max * 100).toInt()}%" else value.toInt().toString(),
        style = MaterialTheme.typography.labelLarge, color = colors.primary
      )
    }
    if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range)
  }
}

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 8.dp)) {
      Text(title, style = MaterialTheme.typography.bodyLarge)
      Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(checked = checked, onCheckedChange = onChange)
  }
}


@Composable
private fun MiniControls(look: String) {
  val colors = MaterialTheme.colorScheme
  val g by NavBar.glassValues.collectAsState()
  if (look == "glass") SwitchRow("Glass mini player", "The mini player takes the bar's frosted glass look", NavBar.bool(g, "miniMatch")) { NavBar.set("miniMatch", it) }
  SwitchRow("Colours from the video", "The mini player and its play button take the colours of the video's picture", NavBar.bool(g, "thumbColors")) { NavBar.set("thumbColors", it) }
  SwitchRow("Breathing edge", "While playing, the mini player's edge glows softly in and out", NavBar.bool(g, "breath")) { NavBar.set("breath", it) }
  SwitchRow("Quick menu card", "⋮ opens a small card with the main actions (all options one tap away); off opens the full list", NavBar.bool(g, "menuCard")) { NavBar.set("menuCard", it) }
  Text("Subtitles can also be a glass pill: Settings → Subtitles → Background → Glass pill.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
}
