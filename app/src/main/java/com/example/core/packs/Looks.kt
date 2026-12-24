package com.example.core.packs

import android.content.Context
import android.content.SharedPreferences
import com.example.player.PlexoMediaItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Looks (1.3 Dopamine): the volume/brightness slider, the seek bar and the ambience, mixed freely.
 * "Random" picks a random combination; "New mix every video" does it for each new video.
 */
object Looks {
  private var sp: SharedPreferences? = null

  private val _mixEveryVideo = MutableStateFlow(false)
  val mixEveryVideo: StateFlow<Boolean> = _mixEveryVideo.asStateFlow()

  /** The ambience chosen in Settings, and a way to change it (set by the app). */
  val ambienceChoice = MutableStateFlow("None")
  var setAmbience: ((String) -> Unit)? = null

  private var lastVideo: String? = null

  fun init(context: Context) {
    if (sp != null) return
    val p = context.applicationContext.getSharedPreferences("looks", Context.MODE_PRIVATE)
    sp = p
    _mixEveryVideo.value = p.getBoolean("mix_every_video", false)
  }

  fun setMixEveryVideo(on: Boolean) { _mixEveryVideo.value = on; sp?.edit()?.putBoolean("mix_every_video", on)?.apply() }

  /** Every volume/brightness style: built in, then downloaded. */
  fun allSliders(): List<String> =
    com.example.ui.components.HudStyle.styles.map { it.first } + Packs.sliderStyles().map { it.first }

  /** Every seek-bar look: built in, then downloaded. */
  fun allSeekBars(): List<String> = com.example.ui.components.SeekStyles.all + Packs.seekStyles().map { it.first }

  /** Every ambience scene (no "Off", no "Auto"/"Smart" choices, no own video). */
  fun allAmbiences(): List<String> =
    com.example.ui.ambience.AMBIENCE_CHOICES.filter {
      it != "None" && it != com.example.ui.ambience.CUSTOM_AMBIENCE && it !in listOf("Auto (time of day)", "Surprise me", "Smart (from video)")
    } + Packs.ambienceStyles().map { it.first }

  /** A random slider, seek bar and ambience. Keeps the ambience off if it was off. */
  fun randomize() {
    val hud = com.example.ui.components.HudStyle.style.value
    val seek = com.example.core.ExtrasPrefs.sliderStyle.value
    allSliders().filter { it != hud }.randomOrNull()?.let { com.example.ui.components.HudStyle.setStyle(it) }
    allSeekBars().filter { it != seek }.randomOrNull()?.let { com.example.core.ExtrasPrefs.setSliderStyle(it) }
    val amb = ambienceChoice.value
    if (amb != "None") allAmbiences().filter { it != amb }.randomOrNull()?.let { setAmbience?.invoke(it) }
  }

  /** Called when a video opens: a new mix for each new video, if that's on. */
  fun setNow(item: PlexoMediaItem?) {
    val id = item?.id ?: return
    if (id == lastVideo) return
    lastVideo = id
    if (_mixEveryVideo.value) randomize()
  }

  /** Name to show for any look key. */
  fun name(key: String): String = Packs.nameOf(key)
    ?: com.example.ui.components.HudStyle.styles.firstOrNull { it.first == key }?.second
    ?: key
}
