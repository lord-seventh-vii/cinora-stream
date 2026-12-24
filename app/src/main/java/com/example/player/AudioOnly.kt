package com.example.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Audio-only mode: play just the sound stream, no picture. Saves data and battery and keeps playing
 * in the background like any music app. Stays on for the following videos until switched off.
 */
object AudioOnly {
  private val _on = MutableStateFlow(false)
  val on: StateFlow<Boolean> = _on.asStateFlow()
  fun set(value: Boolean) { _on.value = value }
}
