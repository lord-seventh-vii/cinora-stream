package com.example.player

import android.view.KeyEvent
import java.lang.ref.WeakReference

/**
 * 1.2 Cascade: headset button presses, lock-screen extras and keyboard / Bluetooth remote keys,
 * all routed to the app's player (so "next" and "previous" use Cinora's own queue and history).
 */
object RemoteKeys {
  private var manager: WeakReference<PlayerControllerManager>? = null

  fun attach(m: PlayerControllerManager) { manager = WeakReference(m) }

  private val m get() = manager?.get()

  val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)

  fun seekBy(ms: Long) {
    val mgr = m
    if (mgr != null) mgr.seekBy(ms) else PlaybackService.exoPlayer?.let { it.seekTo((it.currentPosition + ms).coerceAtLeast(0)) }
  }

  fun setSpeed(s: Float) {
    val mgr = m
    if (mgr != null) mgr.setPlaybackSpeed(s) else PlaybackService.exoPlayer?.setPlaybackSpeed(s)
  }

  fun next(): Boolean = m?.let { it.skipNext(); true } ?: false
  fun previous(): Boolean = m?.let { it.skipPrevious(); true } ?: false

  /** The next step in 1x → 1.25x → 1.5x → 2x → 0.75x → 1x. */
  fun nextSpeed(current: Float): Float {
    val i = SPEEDS.indexOfFirst { kotlin.math.abs(it - current) < 0.01f }
    return SPEEDS[(i + 1).coerceAtLeast(0) % SPEEDS.size]
  }

  fun speedLabel(s: Float): String = (if (s % 1f == 0f) "%.0f".format(s) else "%.2f".format(s).trimEnd('0')) + "x"

  /**
   * Keyboard and Bluetooth remote keys while a video is open. Returns true when the key was used.
   * Space / K / Enter: play or pause. ← → : 5 s. J / L: 10 s. Page up / down (presenter remotes): previous / next.
   * N / P: next / previous. M: mute. < >: slower / faster. 0–9: jump to 0 %–90 %.
   */
  fun onKey(code: Int, e: KeyEvent): Boolean {
    val mgr = m ?: return false
    val p = PlaybackService.exoPlayer ?: return false
    if (p.mediaItemCount == 0) return false
    when (code) {
      KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_K, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> mgr.togglePlayPause()
      KeyEvent.KEYCODE_DPAD_LEFT -> mgr.seekBy(-5_000)
      KeyEvent.KEYCODE_DPAD_RIGHT -> mgr.seekBy(5_000)
      KeyEvent.KEYCODE_J -> mgr.seekBy(-10_000)
      KeyEvent.KEYCODE_L -> mgr.seekBy(10_000)
      KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_N -> mgr.skipNext()
      KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_P -> mgr.skipPrevious()
      KeyEvent.KEYCODE_M -> p.volume = if (p.volume > 0f) 0f else 1f
      KeyEvent.KEYCODE_PERIOD -> if (e.isShiftPressed) mgr.setPlaybackSpeed((p.playbackParameters.speed + 0.25f).coerceAtMost(3f)) else return false
      KeyEvent.KEYCODE_COMMA -> if (e.isShiftPressed) mgr.setPlaybackSpeed((p.playbackParameters.speed - 0.25f).coerceAtLeast(0.25f)) else return false
      in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
        val d = p.duration
        if (d <= 0) return false
        mgr.seekTo(d * (code - KeyEvent.KEYCODE_0) / 10)
      }
      else -> return false
    }
    return true
  }
}
