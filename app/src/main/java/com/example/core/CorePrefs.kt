package com.example.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Small settings that must be readable instantly at start-up (before the rest of the app loads):
 * update checks, crash prompt, Lite mode, safe mode and backup servers.
 */
object CorePrefs {
  private lateinit var sp: SharedPreferences

  private val _autoUpdateCheck = MutableStateFlow(true)
  val autoUpdateCheck: StateFlow<Boolean> = _autoUpdateCheck.asStateFlow()

  private val _crashPrompt = MutableStateFlow(true)
  val crashPrompt: StateFlow<Boolean> = _crashPrompt.asStateFlow()

  private val _liteMode = MutableStateFlow(false)
  val liteMode: StateFlow<Boolean> = _liteMode.asStateFlow()

  private val _addonsPaused = MutableStateFlow(false)
  /** Set by safe mode: installed add-ons are not loaded until switched back on. */
  val addonsPaused: StateFlow<Boolean> = _addonsPaused.asStateFlow()

  private val _backupServers = MutableStateFlow(false)
  val backupServers: StateFlow<Boolean> = _backupServers.asStateFlow()

  private val _backgroundPlay = MutableStateFlow(true)
  /** Keep playing when the app is minimised or the screen turns off. */
  val backgroundPlay: StateFlow<Boolean> = _backgroundPlay.asStateFlow()

  private val _hdrVideo = MutableStateFlow(true)
  /** Play HDR versions of videos when this phone's screen and decoder can show them. */
  val hdrVideo: StateFlow<Boolean> = _hdrVideo.asStateFlow()
  private val _dolbySound = MutableStateFlow(true)
  /** Prefer Dolby (surround / Atmos) sound when a video has it and the phone can play it. */
  val dolbySound: StateFlow<Boolean> = _dolbySound.asStateFlow()

  private val _instantStart = MutableStateFlow(true)
  /** Get videos ready in the background while their cards are on screen. */
  val instantStart: StateFlow<Boolean> = _instantStart.asStateFlow()

  private val _ambientFill = MutableStateFlow(true)
  /** Blurred copy of the video in the black bars (full screen). */
  val ambientFill: StateFlow<Boolean> = _ambientFill.asStateFlow()

  private val _ambientStrength = MutableStateFlow(1)
  /** 0 = Subtle, 1 = Normal, 2 = Strong. */
  val ambientStrength: StateFlow<Int> = _ambientStrength.asStateFlow()

  private val _statsPanel = MutableStateFlow(false)
  /** Hidden stats panel over the player. */
  val statsPanel: StateFlow<Boolean> = _statsPanel.asStateFlow()

  fun init(context: Context) {
    if (::sp.isInitialized) return
    sp = context.applicationContext.getSharedPreferences("cinora_core", Context.MODE_PRIVATE)
    _autoUpdateCheck.value = sp.getBoolean("auto_update_check", true)
    _crashPrompt.value = sp.getBoolean("crash_prompt", true)
    _liteMode.value = sp.getBoolean("lite_mode", false)
    _addonsPaused.value = sp.getBoolean("addons_paused", false)
    _backupServers.value = sp.getBoolean("backup_servers", false)
    _instantStart.value = sp.getBoolean("instant_start", true)
    _hdrVideo.value = sp.getBoolean("hdr_video", true)
    _backgroundPlay.value = sp.getBoolean("background_play", true)
    _dolbySound.value = sp.getBoolean("dolby_sound", true)
    _ambientFill.value = sp.getBoolean("ambient_fill", true)
    _ambientStrength.value = sp.getInt("ambient_strength", 1)
    _statsPanel.value = sp.getBoolean("stats_panel", false)
    com.example.plugins.YouTubePluginEngine.backupServersEnabled = _backupServers.value
  }

  fun setAutoUpdateCheck(on: Boolean) { _autoUpdateCheck.value = on; sp.edit().putBoolean("auto_update_check", on).apply() }
  fun setCrashPrompt(on: Boolean) { _crashPrompt.value = on; sp.edit().putBoolean("crash_prompt", on).apply() }
  fun setLiteMode(on: Boolean) { _liteMode.value = on; sp.edit().putBoolean("lite_mode", on).apply() }
  fun setAddonsPaused(on: Boolean) { _addonsPaused.value = on; sp.edit().putBoolean("addons_paused", on).apply() }
  fun setBackupServers(on: Boolean) {
    _backupServers.value = on
    com.example.plugins.YouTubePluginEngine.backupServersEnabled = on
    sp.edit().putBoolean("backup_servers", on).apply()
  }

  fun setBackgroundPlay(on: Boolean) { _backgroundPlay.value = on; sp.edit().putBoolean("background_play", on).apply() }
  fun setHdrVideo(on: Boolean) { _hdrVideo.value = on; sp.edit().putBoolean("hdr_video", on).apply() }
  fun setDolbySound(on: Boolean) { _dolbySound.value = on; sp.edit().putBoolean("dolby_sound", on).apply() }
  fun setInstantStart(on: Boolean) { _instantStart.value = on; sp.edit().putBoolean("instant_start", on).apply() }
  fun setAmbientFill(on: Boolean) { _ambientFill.value = on; sp.edit().putBoolean("ambient_fill", on).apply() }
  fun setAmbientStrength(v: Int) { _ambientStrength.value = v.coerceIn(0, 2); sp.edit().putInt("ambient_strength", v.coerceIn(0, 2)).apply() }
  fun setStatsPanel(on: Boolean) { _statsPanel.value = on; sp.edit().putBoolean("stats_panel", on).apply() }

  /** Lite mode is suggested once, on the first launch of a low-end phone. */
  var liteSuggested: Boolean
    get() = sp.getBoolean("lite_suggested", false)
    set(v) { sp.edit().putBoolean("lite_suggested", v).apply() }

  var lastUpdateCheck: Long
    get() = sp.getLong("last_update_check", 0L)
    set(v) { sp.edit().putLong("last_update_check", v).apply() }

  var skippedVersion: String
    get() = sp.getString("skipped_version", "").orEmpty()
    set(v) { sp.edit().putString("skipped_version", v).apply() }

  /** Start-up crash counter used by safe mode. Written with commit() so it survives a crash. */
  var startupCrashes: Int
    get() = sp.getInt("startup_crashes", 0)
    set(v) { sp.edit().putInt("startup_crashes", v).commit() }

  var starting: Boolean
    get() = sp.getBoolean("starting", false)
    set(v) { sp.edit().putBoolean("starting", v).commit() }
}
