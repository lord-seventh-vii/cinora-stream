package com.example.core

import android.content.Context
import android.content.SharedPreferences
import com.example.ui.FlowDestination
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** How the bottom bar looks: style, labels, glass, height, and which tabs show in which order. */
object NavBar {
  private var prefs: SharedPreferences? = null

  private val _style = MutableStateFlow("classic")
  /** "capsule" (slim floating pill, the selected tab grows with its name) or "classic". */
  val style: StateFlow<String> = _style
  private val _labels = MutableStateFlow("selected")
  /** "selected" (only the open tab), "all" or "none". */
  val labels: StateFlow<String> = _labels
  private val _glass = MutableStateFlow(true)
  val glass: StateFlow<Boolean> = _glass
  private val _slim = MutableStateFlow(true)
  val slim: StateFlow<Boolean> = _slim
  private val _hidden = MutableStateFlow<Set<String>>(emptySet())
  val hidden: StateFlow<Set<String>> = _hidden
  private val _order = MutableStateFlow<List<String>>(emptyList())
  val order: StateFlow<List<String>> = _order

  // ---- Glass look (sliders) ----
  /** Every slider and switch of the glass bar, by name, with its default. */
  val defaults: Map<String, Any> = mapOf(
    "look" to "glass",      // glass · neu · clay · material · minimal
    "palette" to "theme",   // theme · wallpaper · teal · purple · sunset · ocean · rose · mono
    "blur" to 24f,          // dp of blur behind the glass (0 = clear glass)
    "alpha" to 0.45f,       // how solid the glass tint is (0 = fully see-through)
    "round" to 50f,         // corner roundness in % (50 = full capsule)
    "height" to 60f,        // bar height in dp
    "pill" to 1f,           // size of the open tab's pill
    "icon" to 22f,          // icon size in dp
    "edge" to 0.22f,        // edge glow brightness
    "edgeW" to 1f,          // edge thickness in dp
    "gap" to 14f,           // floating gap from the sides and bottom, dp
    "glowAmt" to 0.6f,
    "speed" to 0.65f,       // pill speed: 0 relaxed … 1 instant
    "miniMatch" to true,    // mini player takes the bar's glass look
    "thumbColors" to false, // mini player colours from the video's thumbnail
    "breath" to false,      // mini player edge breathes while playing
    "menuCard" to false,    // ⋮ opens the quick menu card first      // press glow strength
    "tint" to "theme",      // theme · dark · light · accent
    "glowColor" to "accent",// accent · white · tab
    "anim" to "full",       // full · simple · off
    "shadow" to true,
    "glassFab" to true,
    "glow" to true,
    "shrink" to true,
    "haptics" to true
  )
  private val values = MutableStateFlow<Map<String, Any>>(defaults)
  /** The current glass settings (read with [f], [str], [bool]). */
  val glassValues: StateFlow<Map<String, Any>> = values

  fun f(m: Map<String, Any>, k: String) = (m[k] as? Float) ?: (defaults[k] as Float)
  fun str(m: Map<String, Any>, k: String) = (m[k] as? String) ?: (defaults[k] as String)
  fun bool(m: Map<String, Any>, k: String) = (m[k] as? Boolean) ?: (defaults[k] as Boolean)

  fun set(k: String, v: Any) {
    values.value = values.value + (k to v)
    val e = prefs?.edit() ?: return
    when (v) {
      is Float -> e.putFloat("g_$k", v)
      is String -> e.putString("g_$k", v)
      is Boolean -> e.putBoolean("g_$k", v)
    }
    e.apply()
  }

  /** A style preset: sets the look and the sliders that suit it (each can be fine-tuned after). */
  fun applyLook(look: String) {
    setStyle("capsule")
    val preset: Map<String, Any> = when (look) {
      "neu" -> mapOf("round" to 40f, "height" to 62f, "edge" to 0f, "edgeW" to 0f, "shadow" to true, "pill" to 1f, "gap" to 16f)
      "clay" -> mapOf("round" to 50f, "height" to 64f, "edge" to 0f, "edgeW" to 0f, "shadow" to true, "pill" to 1.05f, "gap" to 16f)
      "material" -> mapOf("round" to 34f, "height" to 64f, "edge" to 0f, "edgeW" to 0f, "shadow" to false, "pill" to 1f, "gap" to 12f)
      "minimal" -> mapOf("edge" to 0f, "edgeW" to 0f, "shadow" to false, "gap" to 8f, "height" to 56f)
      else -> mapOf("round" to 50f, "height" to 60f, "blur" to 24f, "alpha" to 0.45f, "edge" to 0.22f, "edgeW" to 1f, "shadow" to true, "pill" to 1f, "gap" to 14f)
    }
    set("look", look)
    preset.forEach { (k, v) -> set(k, v) }
  }

  fun resetGlass() {
    values.value = defaults
    val e = prefs?.edit() ?: return
    defaults.keys.forEach { e.remove("g_$it") }
    e.apply()
  }

  private fun loadGlass(p: SharedPreferences) {
    values.value = defaults.mapValues { (k, d) ->
      when (d) {
        is Float -> p.getFloat("g_$k", d)
        is String -> p.getString("g_$k", d) ?: d
        is Boolean -> p.getBoolean("g_$k", d)
        else -> d
      }
    }
  }

  /** The bar shrinks while a feed is scrolled down, and comes back on scrolling up. */
  val collapsed = MutableStateFlow(false)

  /** Home and Settings always stay, so the app can always be reached. */
  val locked = setOf(FlowDestination.HOME, FlowDestination.SETTINGS)

  fun init(context: Context) {
    if (prefs != null) return
    val p = context.applicationContext.getSharedPreferences("nav_bar", Context.MODE_PRIVATE)
    prefs = p
    // New installs keep the 1.2 look (classic bar); the new styles are chosen in Settings.
    _style.value = p.getString("style", "classic") ?: "classic"
    _labels.value = p.getString("labels", "selected") ?: "selected"
    _glass.value = p.getBoolean("glass", true)
    _slim.value = p.getBoolean("slim", true)
    _hidden.value = p.getStringSet("hidden", emptySet())?.toSet() ?: emptySet()
    _order.value = p.getString("order", "")?.split(',')?.filter { it.isNotBlank() } ?: emptyList()
    loadGlass(p)
  }

  fun setStyle(v: String) { _style.value = v; prefs?.edit()?.putString("style", v)?.apply() }
  fun setLabels(v: String) { _labels.value = v; prefs?.edit()?.putString("labels", v)?.apply() }
  fun setGlass(v: Boolean) { _glass.value = v; prefs?.edit()?.putBoolean("glass", v)?.apply() }
  fun setSlim(v: Boolean) { _slim.value = v; prefs?.edit()?.putBoolean("slim", v)?.apply() }

  fun setHidden(tab: FlowDestination, hide: Boolean) {
    if (tab in locked) return
    val s = if (hide) _hidden.value + tab.name else _hidden.value - tab.name
    _hidden.value = s
    prefs?.edit()?.putStringSet("hidden", s)?.apply()
  }

  /** The tabs in the chosen order (tabs never placed keep their usual spot at the end). */
  fun arrange(tabs: List<FlowDestination>, order: List<String> = _order.value, hidden: Set<String> = _hidden.value): List<FlowDestination> {
    val shown = tabs.filter { it in locked || it.name !in hidden }
    return shown.sortedBy { t -> order.indexOf(t.name).let { if (it < 0) 100 + t.ordinal else it } }
  }

  fun move(tab: FlowDestination, by: Int, all: List<FlowDestination>) {
    val list = arrange(all, hidden = emptySet()).map { it.name }.toMutableList()
    val i = list.indexOf(tab.name)
    val j = (i + by).coerceIn(0, list.lastIndex)
    if (i < 0 || i == j) return
    list.add(j, list.removeAt(i))
    _order.value = list
    prefs?.edit()?.putString("order", list.joinToString(","))?.apply()
  }
}
