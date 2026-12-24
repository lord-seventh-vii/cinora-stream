package com.example.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Live sound settings for the music modes. The player's sound processor reads these while it
 * plays, so a change is heard straight away.
 */
object MusicFx {
  @Volatile var bass = 0f          // 0..1
  @Volatile var reverb = 0f        // 0..1
  @Volatile var lowPassHz = 0f     // 0 = off
  @Volatile var highPassHz = 0f    // 0 = off
  @Volatile var eightD = false
  @Volatile var rain = 0f          // 0..1 (before the ambience slider)
  @Volatile var crackle = 0f       // 0..1 (before the ambience slider)
  @Volatile var ambience = 0.6f    // ambience slider
  @Volatile var karaoke = 0        // 0 off, 1 instrumental, 2 vocals
  @Volatile var level = 0f         // current loudness 0..1, for the ambience visualiser

  fun reset() {
    bass = 0f; reverb = 0f; lowPassHz = 0f; highPassHz = 0f
    eightD = false; rain = 0f; crackle = 0f; ambience = 0.6f; karaoke = 0
  }

  val isNeutral: Boolean
    get() = bass == 0f && reverb == 0f && lowPassHz == 0f && highPassHz == 0f && !eightD && rain == 0f && crackle == 0f && karaoke == 0
}

/** Applies the music modes to 16-bit stereo sound. Other formats pass through untouched. */
@UnstableApi
class MusicFxProcessor : BaseAudioProcessor() {
  private var sr = 44100f

  // one-pole filter memories (left, right)
  private var bassL = 0f; private var bassR = 0f
  private var lpL = 0f; private var lpR = 0f
  private var hpL = 0f; private var hpR = 0f
  private var vocLo = 0f; private var vocHi = 0f
  private var rainLp = 0f; private var rainHp = 0f
  private var crackleEnv = 0f
  private var panPhase = 0.0
  private var seed = 0x2545F491

  // simple hall reverb: four echo lines and two smoothing lines
  private var combs = Array(4) { FloatArray(1) }
  private var combPos = IntArray(4)
  private var combLp = FloatArray(4)
  private var allpass = Array(2) { FloatArray(1) }
  private var allPos = IntArray(2)

  override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
    if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 2) {
      return AudioProcessor.AudioFormat.NOT_SET
    }
    sr = inputAudioFormat.sampleRate.toFloat()
    val k = sr / 44100f
    val combLen = intArrayOf(1557, 1617, 1491, 1422)
    combs = Array(4) { FloatArray((combLen[it] * k).toInt().coerceAtLeast(8)) }
    combPos = IntArray(4)
    combLp = FloatArray(4)
    val allLen = intArrayOf(556, 225)
    allpass = Array(2) { FloatArray((allLen[it] * k).toInt().coerceAtLeast(8)) }
    allPos = IntArray(2)
    return inputAudioFormat
  }

  private fun coef(hz: Float): Float = (1.0 - exp(-2.0 * PI * hz / sr)).toFloat()

  private fun noise(): Float {
    // quick pseudo-random number in -1..1
    seed = seed xor (seed shl 13); seed = seed xor (seed ushr 17); seed = seed xor (seed shl 5)
    return seed / 2147483648f
  }

  override fun queueInput(inputBuffer: ByteBuffer) {
    val n = inputBuffer.remaining()
    val out = replaceOutputBuffer(n)
    // Measure loudness (every 8th sample is plenty) for the beat visualiser.
    run {
      var sum = 0f
      var cnt = 0
      var p = inputBuffer.position()
      val end = inputBuffer.limit() - 1
      while (p < end) {
        val v = inputBuffer.getShort(p) / 32768f
        sum += v * v
        cnt++
        p += 32
      }
      if (cnt > 0) {
        val rms = kotlin.math.sqrt(sum / cnt)
        MusicFx.level = MusicFx.level * 0.6f + rms * 0.4f
      }
    }
    if (MusicFx.isNeutral) {
      out.put(inputBuffer)
      out.flip()
      return
    }
    val bass = MusicFx.bass
    val reverb = MusicFx.reverb
    val lpOn = MusicFx.lowPassHz > 0f
    val hpOn = MusicFx.highPassHz > 0f
    val aLp = if (lpOn) coef(MusicFx.lowPassHz) else 1f
    val aHp = if (hpOn) coef(MusicFx.highPassHz) else 0f
    val aBass = coef(140f)
    val eightD = MusicFx.eightD
    val amb = MusicFx.ambience
    val rain = MusicFx.rain * amb
    val crackle = MusicFx.crackle * amb
    val karaoke = MusicFx.karaoke
    val aVocLo = coef(220f)
    val aVocHi = coef(3800f)
    val panStep = 2.0 * PI * 0.11 / sr
    val feedback = 0.72f + 0.14f * reverb
    val aRainLp = coef(7000f)
    val aRainHp = coef(900f)

    while (inputBuffer.remaining() >= 4) {
      var l = inputBuffer.short / 32768f
      var r = inputBuffer.short / 32768f

      if (karaoke == 1) {
        // Instrumental: whatever sits dead centre (usually the singer) cancels out.
        val side = (l - r) * 0.85f
        l = side; r = side
      } else if (karaoke == 2) {
        // Vocals (rough): keep the centre, and only the range a voice lives in.
        val mid = (l + r) * 0.5f
        vocLo += aVocLo * (mid - vocLo)
        vocHi += aVocHi * (mid - vocHi)
        val v = (vocHi - vocLo) * 1.5f
        l = v; r = v
      }

      if (bass > 0f) {
        bassL += aBass * (l - bassL); bassR += aBass * (r - bassR)
        l += bassL * bass * 1.8f; r += bassR * bass * 1.8f
      }
      if (hpOn) {
        hpL += aHp * (l - hpL); hpR += aHp * (r - hpR)
        l -= hpL; r -= hpR
      }
      if (lpOn) {
        lpL += aLp * (l - lpL); lpR += aLp * (r - lpR)
        l = lpL; r = lpR
      }

      if (eightD) {
        panPhase += panStep
        if (panPhase > 2.0 * PI) panPhase -= 2.0 * PI
        val p = (sin(panPhase) + 1.0) * PI / 4.0
        val mid = (l + r) * 0.5f
        l = (mid * cos(p) * 1.35).toFloat() + l * 0.12f
        r = (mid * sin(p) * 1.35).toFloat() + r * 0.12f
      }

      if (reverb > 0f) {
        val input = (l + r) * 0.25f
        var wet = 0f
        for (i in 0 until 4) {
          val buf = combs[i]
          val y = buf[combPos[i]]
          combLp[i] = y * 0.75f + combLp[i] * 0.25f
          buf[combPos[i]] = input + combLp[i] * feedback
          combPos[i] = (combPos[i] + 1) % buf.size
          wet += y
        }
        for (i in 0 until 2) {
          val buf = allpass[i]
          val y = buf[allPos[i]]
          val x = wet
          buf[allPos[i]] = x + y * 0.5f
          allPos[i] = (allPos[i] + 1) % buf.size
          wet = y - x * 0.5f
        }
        val mix = reverb * 0.55f
        l = l * (1f - mix * 0.4f) + wet * mix
        r = r * (1f - mix * 0.4f) + wet * mix
      }

      if (rain > 0f) {
        val w = noise()
        rainLp += aRainLp * (w - rainLp)
        rainHp += aRainHp * (rainLp - rainHp)
        val drops = if (noise() > 0.9994f) noise() * 0.5f else 0f
        val a = (rainLp - rainHp) * 0.16f * rain + drops * 0.05f * rain
        l += a; r += a * 0.9f
      }
      if (crackle > 0f) {
        if (noise() > 0.99955f) crackleEnv = noise() * 0.35f
        crackleEnv *= 0.82f
        val hiss = noise() * 0.004f
        l += (crackleEnv + hiss) * crackle; r += (crackleEnv * 0.8f + hiss) * crackle
      }

      // soft limit so boosted sound does not crackle harshly
      if (l > 1f) l = 1f else if (l < -1f) l = -1f
      if (r > 1f) r = 1f else if (r < -1f) r = -1f
      out.putShort((l * 32767f).toInt().toShort())
      out.putShort((r * 32767f).toInt().toShort())
    }
    out.flip()
  }
}
