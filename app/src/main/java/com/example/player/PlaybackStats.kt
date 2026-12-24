package com.example.player

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Numbers for the hidden stats panel (Settings → About → tap the version 7 times). */
object PlaybackStats {
  data class Snapshot(
    val timeToFirstFrameMs: Long? = null,
    val droppedFrames: Int = 0,
    val videoFormat: String = "–",
    val audioFormat: String = "–",
    val decoder: String = "–",
    val frameRate: Float = 0f,
    val fromCache: Boolean = false
  )

  private val _snap = MutableStateFlow(Snapshot())
  val snapshot: StateFlow<Snapshot> = _snap.asStateFlow()

  /** Video frame rate, used to match the screen's refresh rate. */
  private val _frameRate = MutableStateFlow(0f)
  val frameRate: StateFlow<Float> = _frameRate.asStateFlow()

  @Volatile private var tapAt = 0L

  /** Called the moment a video is tapped. */
  fun markTap() {
    tapAt = SystemClock.elapsedRealtime()
    _snap.value = Snapshot()
    _frameRate.value = 0f
  }

  @OptIn(UnstableApi::class)
  val listener =
    object : AnalyticsListener {
      override fun onRenderedFirstFrame(eventTime: AnalyticsListener.EventTime, output: Any, renderTimeMs: Long) {
        val t = tapAt
        if (t > 0) {
          _snap.value = _snap.value.copy(timeToFirstFrameMs = SystemClock.elapsedRealtime() - t)
          tapAt = 0
        }
      }

      override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
        _snap.value = _snap.value.copy(droppedFrames = _snap.value.droppedFrames + droppedFrames)
      }

      override fun onVideoInputFormatChanged(
        eventTime: AnalyticsListener.EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?
      ) {
        val fps = if (format.frameRate > 0) format.frameRate else 0f
        val kbps = if (format.bitrate > 0) " · ${format.bitrate / 1000} kbps" else ""
        _snap.value =
          _snap.value.copy(
            videoFormat = "${format.width}×${format.height}" + (if (fps > 0) " @ ${"%.0f".format(fps)} fps" else "") +
              " · ${format.codecs ?: format.sampleMimeType ?: "?"}$kbps",
            frameRate = fps
          )
        _frameRate.value = fps
      }

      override fun onAudioInputFormatChanged(
        eventTime: AnalyticsListener.EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?
      ) {
        val kbps = if (format.bitrate > 0) " · ${format.bitrate / 1000} kbps" else ""
        _snap.value = _snap.value.copy(audioFormat = "${format.codecs ?: format.sampleMimeType ?: "?"} · ${format.sampleRate} Hz$kbps")
      }

      override fun onVideoDecoderInitialized(
        eventTime: AnalyticsListener.EventTime,
        decoderName: String,
        initializedTimestampMs: Long,
        initializationDurationMs: Long
      ) {
        _snap.value = _snap.value.copy(decoder = decoderName)
      }
    }
}
