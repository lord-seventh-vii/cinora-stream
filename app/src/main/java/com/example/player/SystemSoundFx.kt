package com.example.player

import android.media.audiofx.BassBoost
import android.media.audiofx.EnvironmentalReverb
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AuxEffectInfo
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Music modes using the phone's own sound effects (equaliser, bass boost, surround and hall echo).
 * They sit after the player, so they cannot stop a video from loading. Any effect a phone does not
 * have is simply skipped.
 */
object SystemSoundFx {
  private val main = Handler(Looper.getMainLooper())
  @Volatile private var player: ExoPlayer? = null
  private var session = 0
  private var eq: Equalizer? = null
  private var bassBoost: BassBoost? = null
  private var virtualizer: Virtualizer? = null
  private var reverbFx: EnvironmentalReverb? = null

  private data class Wanted(val lowPassHz: Float, val highPassHz: Float, val bass: Float, val spatial: Float, val reverb: Float)
  private var wanted = Wanted(0f, 0f, 0f, 0f, 0f)

  /** Called by the playback service once the player exists, and whenever its sound session changes. */
  fun attach(p: ExoPlayer) {
    player = p
    main.post { rebuild(p.audioSessionId) }
  }

  fun detach() {
    main.post {
      releaseAll()
      player = null
    }
  }

  /** The user's own equaliser: gains in dB for 60 Hz, 230 Hz, 910 Hz, 3.6 kHz and 14 kHz, or null when off. */
  @Volatile private var userGainsDb: FloatArray? = null
  val userBandsHz = floatArrayOf(60f, 230f, 910f, 3600f, 14000f)

  fun setUserEq(gainsDb: FloatArray?) {
    userGainsDb = gainsDb?.copyOf()
    main.post { push() }
  }

  /** Gain for any frequency, blended between the two nearest of the five bands (on a log scale). */
  private fun userGainAt(hz: Float, g: FloatArray): Float {
    val b = userBandsHz
    if (hz <= b.first()) return g.first()
    if (hz >= b.last()) return g.last()
    for (i in 0 until b.size - 1) {
      if (hz in b[i]..b[i + 1]) {
        val t = (ln(hz / b[i]) / ln(b[i + 1] / b[i]))
        return g[i] + (g[i + 1] - g[i]) * t
      }
    }
    return 0f
  }

  fun apply(lowPassHz: Float, highPassHz: Float, bass: Float, spatial: Float, reverb: Float) {
    wanted = Wanted(lowPassHz, highPassHz, bass, spatial, reverb)
    main.post { push() }
  }

  private fun rebuild(newSession: Int) {
    if (newSession == 0) return
    if (newSession != session) {
      releaseAll()
      session = newSession
    }
    push()
  }

  private fun releaseAll() {
    runCatching { player?.clearAuxEffectInfo() }
    listOf(eq, bassBoost, virtualizer, reverbFx).forEach { runCatching { it?.release() } }
    eq = null; bassBoost = null; virtualizer = null; reverbFx = null
  }

  private fun push() {
    val p = player ?: return
    if (session == 0) session = p.audioSessionId
    if (session == 0) return
    val w = wanted

    // Equaliser: muffles highs (warmth, underwater) or cuts lows (old radio).
    val user = userGainsDb
    val needEq = w.lowPassHz > 0f || w.highPassHz > 0f || user != null
    if (needEq) {
      val e = eq ?: runCatching { Equalizer(0, session) }.getOrNull()?.also { eq = it }
      e?.let {
        runCatching {
          val range = it.bandLevelRange
          val minLvl = range[0].toInt()
          val maxLvl = range[1].toInt()
          for (b in 0 until it.numberOfBands) {
            val fc = it.getCenterFreq(b.toShort()) / 1000f
            var cut = 0f
            if (w.lowPassHz > 0f && fc > w.lowPassHz) cut += (ln(fc / w.lowPassHz) / ln(2f)) * 600f
            if (w.highPassHz > 0f && fc < w.highPassHz) cut += (ln(w.highPassHz / fc) / ln(2f)) * 700f
            val boost = if (user != null) userGainAt(fc, user) * 100f else 0f // dB -> millibels
            it.setBandLevel(b.toShort(), (boost - cut).toInt().coerceIn(minLvl, maxLvl).toShort())
          }
          it.enabled = true
        }
      }
    } else {
      eq?.let { runCatching { it.enabled = false } }
    }

    if (w.bass > 0.01f) {
      val b = bassBoost ?: runCatching { BassBoost(0, session) }.getOrNull()?.also { bassBoost = it }
      b?.let { runCatching { it.setStrength((w.bass * 1000).toInt().coerceIn(0, 1000).toShort()); it.enabled = true } }
    } else bassBoost?.let { runCatching { it.enabled = false } }

    if (w.spatial > 0.01f) {
      val v = virtualizer ?: runCatching { Virtualizer(0, session) }.getOrNull()?.also { virtualizer = it }
      v?.let { runCatching { it.setStrength((w.spatial * 1000).toInt().coerceIn(0, 1000).toShort()); it.enabled = true } }
    } else virtualizer?.let { runCatching { it.enabled = false } }

    // Hall echo: a shared effect that the player sends part of its sound to.
    if (w.reverb > 0.01f) {
      val r = reverbFx ?: runCatching { EnvironmentalReverb(0, 0) }.getOrNull()?.also { reverbFx = it }
      r?.let {
        runCatching {
          val amt = min(1f, w.reverb)
          it.decayTime = (900 + amt * 5000).toInt()
          it.decayHFRatio = 900
          it.roomLevel = (-1400 + amt * 1400).toInt().toShort()
          it.reverbLevel = (-1800 + amt * 2400).toInt().coerceAtMost(2000).toShort()
          it.reverbDelay = 40
          it.diffusion = 1000
          it.density = 1000
          it.enabled = true
          p.setAuxEffectInfo(AuxEffectInfo(it.id, 0.6f + 0.4f * amt))
        }
      }
    } else {
      reverbFx?.let { runCatching { it.enabled = false } }
      runCatching { p.clearAuxEffectInfo() }
    }
  }
}
