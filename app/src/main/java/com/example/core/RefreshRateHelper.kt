package com.example.core

import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.Display
import android.view.WindowManager

/** Cinora always runs at the highest refresh rate the screen offers, aiming for 120 Hz. */
object RefreshRateHelper {

  private const val TARGET_HZ = 120f

  @Suppress("DEPRECATION")
  private fun getActiveDisplay(context: Context): Display? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      context.display ?: (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay
    } else {
      (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay
    }
  }

  fun force120Hz(activity: Activity) {
    val window = activity.window
    val attrs = window.attributes
    var changed = false

    val display = getActiveDisplay(activity)
    val modes = display?.supportedModes
    if (display != null && modes != null && modes.isNotEmpty()) {
      val current = display.mode
      val sameResolution =
        modes.filter {
          it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
        }
      val pool = if (sameResolution.isNotEmpty()) sameResolution else modes.toList()
      // Prefer the mode closest to 120 Hz that is not below it; otherwise the fastest available.
      val best =
        pool.filter { it.refreshRate >= TARGET_HZ - 1f }.minByOrNull { it.refreshRate }
          ?: pool.maxByOrNull { it.refreshRate }
      if (best != null && attrs.preferredDisplayModeId != best.modeId) {
        attrs.preferredDisplayModeId = best.modeId
        changed = true
      }
    }
    if (attrs.preferredRefreshRate != TARGET_HZ) {
      attrs.preferredRefreshRate = TARGET_HZ
      changed = true
    }
    if (changed) window.attributes = attrs
    // Android 15+: ask the system for the high frame-rate class for everything drawn in this window.
    if (Build.VERSION.SDK_INT >= 35) {
      window.decorView.requestedFrameRate = android.view.View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
    }
  }

  /**
   * While a video plays in the full player, run the screen at a rate the video's frame rate divides
   * evenly (e.g. 24 fps on 120 Hz or 48 Hz, 25 fps on 50/100 Hz), so motion has no judder.
   * Returns false when no such mode exists, leaving the screen as it is.
   */
  fun matchVideo(activity: Activity, fps: Float): Boolean {
    if (fps < 10f) return false
    val display = getActiveDisplay(activity) ?: return false
    val current = display.mode
    val pool =
      display.supportedModes.filter {
        it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
      }
    fun fits(rate: Float): Boolean {
      val ratio = rate / fps
      val whole = kotlin.math.round(ratio)
      return whole >= 1f && kotlin.math.abs(ratio - whole) < 0.02f
    }
    // Fastest rate that fits, so the app stays smooth too.
    val best = pool.filter { fits(it.refreshRate) }.maxByOrNull { it.refreshRate } ?: return false
    val attrs = activity.window.attributes
    if (attrs.preferredDisplayModeId != best.modeId) {
      attrs.preferredDisplayModeId = best.modeId
      attrs.preferredRefreshRate = best.refreshRate
      activity.window.attributes = attrs
    }
    return true
  }
}
