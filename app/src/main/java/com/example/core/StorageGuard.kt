package com.example.core

import android.content.Context
import android.content.SharedPreferences
import android.os.StatFs
import com.example.player.PlexoMediaItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Keeps downloads from filling up the phone completely. */
object StorageGuard {
  private const val MIN_FREE = 1_000_000_000L
  private var dir: File? = null
  private var prefs: SharedPreferences? = null
  private var warnedAt = 0L

  private val _enabled = MutableStateFlow(true)
  val enabled: StateFlow<Boolean> = _enabled

  fun init(context: Context) {
    if (dir != null) return
    dir = context.applicationContext.filesDir
    prefs = context.applicationContext.getSharedPreferences("storage_guard", Context.MODE_PRIVATE)
    _enabled.value = prefs?.getBoolean("enabled", true) ?: true
  }

  fun setEnabled(on: Boolean) {
    _enabled.value = on
    prefs?.edit()?.putBoolean("enabled", on)?.apply()
  }

  fun freeBytes(): Long = runCatching { dir?.let { StatFs(it.path).availableBytes } ?: Long.MAX_VALUE }.getOrDefault(Long.MAX_VALUE)

  fun low(): Boolean = _enabled.value && freeBytes() < MIN_FREE

  fun shouldWarn(): Boolean {
    val now = System.currentTimeMillis()
    if (now - warnedAt < 30 * 60_000L) return false
    warnedAt = now
    return true
  }

  /** Rough byte estimate for a quality label + video list (for download confirmation UI). */
  fun estimateBytes(items: List<PlexoMediaItem>, quality: String): Long {
    val kbps = when {
      quality.contains("2160") || quality.contains("4K", true) -> 12_000L
      quality.contains("1440") || quality.contains("2K", true) -> 6_500L
      quality.contains("1080") -> 3_500L
      quality.contains("720") -> 1_800L
      quality.contains("480") -> 900L
      quality.contains("360") -> 550L
      quality.contains("Audio", true) -> 128L
      else -> 1_800L
    }
    return items.sumOf { (it.durationMs.coerceAtLeast(60_000L) / 1000L) * kbps * 125L }
  }

  fun sizeLabel(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> "%.1f GB".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> "%.0f MB".format(bytes / 1_048_576.0)
    else -> "%.0f KB".format((bytes / 1024.0).coerceAtLeast(1.0))
  }
}
