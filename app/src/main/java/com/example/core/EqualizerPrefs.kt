package com.example.core

import android.content.Context
import android.content.SharedPreferences
import com.example.player.SystemSoundFx
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Equaliser for videos: presets plus your own saved setting (five bands, -12 to +12 dB). */
object EqualizerPrefs {
  val presets: List<Pair<String, FloatArray>> =
    listOf(
      "Flat" to floatArrayOf(0f, 0f, 0f, 0f, 0f),
      "Bass boost" to floatArrayOf(6f, 4f, 0f, 0f, 0f),
      "Treble" to floatArrayOf(0f, 0f, 0f, 3f, 6f),
      "Voice" to floatArrayOf(-3f, 0f, 4f, 3f, 0f),
      "Cinema" to floatArrayOf(4f, 1f, 0f, 2f, 3f),
      "Pop" to floatArrayOf(-1f, 2f, 4f, 2f, -1f),
      "Rock" to floatArrayOf(4f, 2f, -2f, 2f, 4f),
      "Night (soft)" to floatArrayOf(-4f, -1f, 2f, 1f, -3f)
    )
  const val CUSTOM = "Custom"

  private lateinit var sp: SharedPreferences
  private val _preset = MutableStateFlow("Flat")
  val preset: StateFlow<String> = _preset.asStateFlow()
  private val _gains = MutableStateFlow(FloatArray(5))
  val gains: StateFlow<FloatArray> = _gains.asStateFlow()

  fun init(context: Context) {
    if (::sp.isInitialized) return
    sp = context.applicationContext.getSharedPreferences("cinora_eq", Context.MODE_PRIVATE)
    _preset.value = sp.getString("preset", "Flat") ?: "Flat"
    _gains.value =
      if (_preset.value == CUSTOM) load("custom") ?: FloatArray(5)
      else presets.firstOrNull { it.first == _preset.value }?.second?.copyOf() ?: FloatArray(5)
    apply()
  }

  private fun load(key: String): FloatArray? =
    sp.getString(key, null)?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 5 }?.toFloatArray()

  /** Pushes the setting to the player (or switches the equaliser off). */
  fun apply() {
    SystemSoundFx.setUserEq(if (ExtrasPrefs.equalizer.value && Features.EQUALIZER) _gains.value else null)
  }

  fun choosePreset(name: String) {
    _preset.value = name
    _gains.value =
      if (name == CUSTOM) load("custom") ?: _gains.value
      else presets.firstOrNull { it.first == name }?.second?.copyOf() ?: FloatArray(5)
    sp.edit().putString("preset", name).apply()
    apply()
  }

  /** Moving a slider turns the setting into your saved Custom one. */
  fun setBand(index: Int, db: Float) {
    val g = _gains.value.copyOf()
    g[index] = db.coerceIn(-12f, 12f)
    _gains.value = g
    _preset.value = CUSTOM
    sp.edit().putString("preset", CUSTOM).putString("custom", g.joinToString(",")).apply()
    apply()
  }
}
