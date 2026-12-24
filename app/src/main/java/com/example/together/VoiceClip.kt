package com.example.together

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * Walkie-talkie and voice notes: records a short clip while the button is held (small AAC,
 * about 3 KB a second) and plays clips that arrive. The microphone is used only while recording.
 */
object VoiceClip {
  private var recorder: MediaRecorder? = null
  private var file: File? = null
  private var startedAt = 0L
  private var player: MediaPlayer? = null

  /** Longest clip, so a stuck finger can't send a huge file. */
  const val MAX_MS = 30_000

  fun start(context: Context): Boolean {
    stopRecording(discard = true)
    val dir = File(context.cacheDir, "together_voice").apply { mkdirs() }
    val f = File(dir, "out_${System.currentTimeMillis()}.m4a")
    return runCatching {
      val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
      r.setAudioSource(MediaRecorder.AudioSource.MIC)
      r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
      r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
      r.setAudioChannels(1)
      r.setAudioSamplingRate(16_000)
      r.setAudioEncodingBitRate(24_000)
      r.setMaxDuration(MAX_MS)
      r.setOutputFile(f.absolutePath)
      r.prepare()
      r.start()
      recorder = r
      file = f
      startedAt = System.currentTimeMillis()
      true
    }.getOrElse { stopRecording(discard = true); false }
  }

  /** Stops recording. Returns the clip and its length, or null if it was too short or failed. */
  fun stopRecording(discard: Boolean = false): Pair<File, Long>? {
    val r = recorder ?: return null
    val f = file
    val ms = System.currentTimeMillis() - startedAt
    recorder = null
    file = null
    val ok = runCatching { r.stop() }.isSuccess
    runCatching { r.release() }
    if (discard || !ok || f == null || ms < 400) { f?.delete(); return null }
    return f to ms.coerceAtMost(MAX_MS.toLong())
  }

  val isRecording: Boolean get() = recorder != null

  /** Plays a clip; [onEnd] runs when it finishes (used to bring the video's sound back). */
  fun play(file: File, onEnd: () -> Unit = {}) {
    stopPlaying()
    runCatching {
      val p = MediaPlayer()
      p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
      p.setDataSource(file.absolutePath)
      p.setOnCompletionListener { stopPlaying(); onEnd() }
      p.setOnErrorListener { _, _, _ -> stopPlaying(); onEnd(); true }
      p.prepare()
      p.start()
      player = p
    }.onFailure { onEnd() }
  }

  fun stopPlaying() {
    runCatching { player?.stop() }
    runCatching { player?.release() }
    player = null
  }
}
