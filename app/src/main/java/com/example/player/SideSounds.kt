package com.example.player

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.exp

/**
 * Rain and vinyl crackle for Music modes, played as their own quiet sound next to the video.
 * They never pass through the video player, so they cannot stop a video from playing.
 */
object SideSounds {
  @Volatile var rain = 0f
  @Volatile var crackle = 0f
  @Volatile var volume = 0.6f
  @Volatile private var wantPlaying = false
  private var thread: Thread? = null

  /** Sound only while a video is actually playing and one of the sounds is on. */
  fun update(videoPlaying: Boolean) {
    val should = videoPlaying && (rain > 0.01f || crackle > 0.01f)
    if (should == wantPlaying && (thread != null) == should) return
    wantPlaying = should
    if (should && thread == null) start()
  }

  private fun start() {
    val t =
      Thread {
        val rate = 44100
        val minBuf = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val track =
          runCatching {
            AudioTrack.Builder()
              .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
              )
              .setAudioFormat(
                AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
              )
              .setBufferSizeInBytes(minBuf * 2)
              .setTransferMode(AudioTrack.MODE_STREAM)
              .build()
          }.getOrNull()
        if (track == null) {
          thread = null
          return@Thread
        }
        val frames = 1024
        val buf = ShortArray(frames * 2)
        var seed = 0x1234567
        fun noise(): Float {
          seed = seed xor (seed shl 13); seed = seed xor (seed ushr 17); seed = seed xor (seed shl 5)
          return seed / 2147483648f
        }
        val aLp = (1.0 - exp(-2.0 * Math.PI * 6500.0 / rate)).toFloat()
        val aHp = (1.0 - exp(-2.0 * Math.PI * 700.0 / rate)).toFloat()
        var lpL = 0f; var hpL = 0f; var lpR = 0f; var hpR = 0f
        var drop = 0f; var pop = 0f
        var gain = 0f
        runCatching { track.play() }
        while (wantPlaying) {
          val r = rain
          val c = crackle
          val target = volume
          for (i in 0 until frames) {
            gain += (target - gain) * 0.0005f
            var l = 0f
            var rr = 0f
            if (r > 0f) {
              val n1 = noise(); val n2 = noise()
              lpL += aLp * (n1 - lpL); hpL += aHp * (lpL - hpL)
              lpR += aLp * (n2 - lpR); hpR += aHp * (lpR - hpR)
              if (noise() > 0.9993f) drop = noise() * 0.6f
              drop *= 0.93f
              l += ((lpL - hpL) * 0.55f + drop * 0.25f) * r
              rr += ((lpR - hpR) * 0.55f + drop * 0.18f) * r
            }
            if (c > 0f) {
              if (noise() > 0.9996f) pop = noise() * 0.5f
              pop *= 0.8f
              val hiss = noise() * 0.006f
              l += (pop + hiss) * c
              rr += (pop * 0.85f + hiss) * c
            }
            buf[i * 2] = (l * gain * 32767f).coerceIn(-32767f, 32767f).toInt().toShort()
            buf[i * 2 + 1] = (rr * gain * 32767f).coerceIn(-32767f, 32767f).toInt().toShort()
          }
          if (track.write(buf, 0, buf.size) < 0) break
        }
        runCatching { track.pause(); track.flush(); track.release() }
        thread = null
      }
    t.name = "plexo-side-sounds"
    t.isDaemon = true
    thread = t
    t.start()
  }
}
