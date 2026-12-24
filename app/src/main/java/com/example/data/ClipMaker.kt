package com.example.data

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer

/**
 * Clip and share: cuts a short part of a video on the phone. The picture and sound are copied as
 * they are (no re-encoding), so a clip is quick and keeps the quality. A GIF is made from the clip.
 */
object ClipMaker {
  /** Copies [startMs]..[startMs]+[lengthMs] of [source] (a file path or a single-file web link) into an MP4. */
  fun cut(source: String, headers: Map<String, String>, startMs: Long, lengthMs: Long, out: File, onProgress: (Int) -> Unit, stopped: () -> Boolean): File {
    val ex = MediaExtractor()
    try {
      if (source.startsWith("http")) ex.setDataSource(source, headers) else ex.setDataSource(source)
      // VP9 / Opus (WebM downloads) go into a WebM file; everything else into MP4.
      val webm = (0 until ex.trackCount).any { val m = ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty(); m.contains("vp8") || m.contains("vp9") || m.contains("opus") || m.contains("vorbis") }
      val target = if (webm) File(out.path.removeSuffix(".mp4") + ".webm") else out
      val mux = MediaMuxer(target.path, if (webm) MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM else MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
      val map = HashMap<Int, Int>()
      var maxInput = 4 shl 20
      var haveVideo = false
      var haveAudio = false
      for (i in 0 until ex.trackCount) {
        val f = ex.getTrackFormat(i)
        val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
        val isVideo = mime.startsWith("video/")
        if ((isVideo && !haveVideo) || (mime.startsWith("audio/") && !haveAudio)) {
          if (isVideo) { haveVideo = true } else { haveAudio = true }
          ex.selectTrack(i)
          map[i] = mux.addTrack(f)
          if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) maxInput = maxOf(maxInput, f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
        }
      }
      if (map.isEmpty()) throw IllegalStateException("No picture or sound in this video")
      val startUs = startMs * 1000L
      val endUs = startUs + lengthMs * 1000L
      ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
      val firstUs = ex.sampleTime.coerceAtLeast(0L)
      mux.start()
      var buf = ByteBuffer.allocate(maxInput)
      val info = MediaCodec.BufferInfo()
      while (true) {
        if (stopped()) throw InterruptedException()
        val t = ex.sampleTime
        if (t < 0 || t > endUs) break
        val track = ex.sampleTrackIndex
        // Big frames get a bigger buffer (the size is known on Android 9+; older phones use a large one).
        val size = if (android.os.Build.VERSION.SDK_INT >= 28) ex.sampleSize else -1L
        if (size > buf.capacity()) buf = ByteBuffer.allocate(size.toInt() + 4096)
        buf.clear()
        val n = ex.readSampleData(buf, 0)
        if (n < 0) break
        val dst = map[track]
        if (dst != null) {
          info.set(0, n, (t - firstUs).coerceAtLeast(0L), if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
          mux.writeSampleData(dst, buf, info)
        }
        onProgress((((t - firstUs).toFloat() / (endUs - firstUs).coerceAtLeast(1)) * 100).toInt().coerceIn(0, 99))
        if (!ex.advance()) break
      }
      mux.stop()
      mux.release()
      return target
    } finally {
      ex.release()
    }
  }

  /** A small looping GIF from a clip: [fps] frames a second, [width] pixels wide. */
  fun gif(clip: File, out: File, fps: Int = 8, width: Int = 360, onProgress: (Int) -> Unit, stopped: () -> Boolean): File {
    val r = MediaMetadataRetriever()
    try {
      r.setDataSource(clip.path)
      val durMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
      val frames = ((durMs / 1000f) * fps).toInt().coerceIn(1, 120)
      BufferedOutputStream(FileOutputStream(out), 1 shl 16).use { os ->
        var enc: GifEncoder? = null
        for (i in 0 until frames) {
          if (stopped()) throw InterruptedException()
          val us = i * 1_000_000L / fps
          val bmp = r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST) ?: continue
          val h = (bmp.height * width / bmp.width.toFloat()).toInt().coerceAtLeast(2)
          val small = Bitmap.createScaledBitmap(bmp, width, h, true)
          if (enc == null) enc = GifEncoder(os, width, h, 100 / fps).also { it.start() }
          enc.frame(small)
          if (small !== bmp) small.recycle()
          bmp.recycle()
          onProgress(((i + 1) * 100 / frames).coerceIn(0, 99))
        }
        enc?.finish()
      }
      return out
    } finally {
      runCatching { r.release() }
    }
  }
}

/** Minimal GIF89a writer: fixed 6×6×6 colour cube, LZW, looping forever. */
private class GifEncoder(private val os: OutputStream, private val w: Int, private val h: Int, private val delayCs: Int) {
  fun start() {
    os.write("GIF89a".toByteArray())
    short(w); short(h)
    os.write(0xF7) // global colour table, 256 entries
    os.write(0); os.write(0)
    for (i in 0 until 256) {
      if (i < 216) { os.write((i / 36) * 51); os.write(((i / 6) % 6) * 51); os.write((i % 6) * 51) } else { os.write(0); os.write(0); os.write(0) }
    }
    // Loop forever.
    os.write(byteArrayOf(0x21, 0xFF.toByte(), 0x0B)); os.write("NETSCAPE2.0".toByteArray()); os.write(byteArrayOf(3, 1, 0, 0, 0))
  }

  fun frame(b: Bitmap) {
    os.write(byteArrayOf(0x21, 0xF9.toByte(), 4, 0)); short(delayCs.coerceAtLeast(2)); os.write(0); os.write(0)
    os.write(0x2C); short(0); short(0); short(w); short(h); os.write(0)
    val px = IntArray(w * h)
    b.getPixels(px, 0, w, 0, 0, w, h)
    val idx = ByteArray(px.size)
    for (i in px.indices) {
      val c = px[i]
      val r = ((c shr 16) and 0xFF) * 6 / 256
      val g = ((c shr 8) and 0xFF) * 6 / 256
      val bl = (c and 0xFF) * 6 / 256
      idx[i] = (r * 36 + g * 6 + bl).toByte()
    }
    lzw(idx)
  }

  fun finish() { os.write(0x3B); os.flush() }

  private fun short(v: Int) { os.write(v and 0xFF); os.write((v shr 8) and 0xFF) }

  /** LZW as in the classic GIF encoders: the code size grows right after a code is written. */
  private fun lzw(data: ByteArray) {
    val minCode = 8
    os.write(minCode)
    val block = ByteArray(255)
    var blockLen = 0
    var acc = 0
    var bits = 0
    fun emitByte(b: Int) { block[blockLen++] = b.toByte(); if (blockLen == 255) { os.write(255); os.write(block, 0, 255); blockLen = 0 } }
    val clear = 1 shl minCode
    val eoi = clear + 1
    var codeSize = minCode + 1
    var maxCode = (1 shl codeSize) - 1
    var next = eoi + 1
    var clearFlag = false
    fun output(code: Int) {
      acc = acc or (code shl bits); bits += codeSize
      while (bits >= 8) { emitByte(acc and 0xFF); acc = acc ushr 8; bits -= 8 }
      if (clearFlag) {
        codeSize = minCode + 1; maxCode = (1 shl codeSize) - 1; clearFlag = false
      } else if (next > maxCode) {
        codeSize++
        maxCode = if (codeSize == 12) 4096 else (1 shl codeSize) - 1
      }
    }
    val dict = HashMap<Int, Int>(8192)
    output(clear)
    var ent = data[0].toInt() and 0xFF
    for (i in 1 until data.size) {
      val c = data[i].toInt() and 0xFF
      val key = (ent shl 8) or c
      val found = dict[key]
      if (found != null) { ent = found; continue }
      output(ent)
      ent = c
      if (next < 4096) {
        dict[key] = next++
      } else {
        dict.clear(); next = eoi + 1; clearFlag = true
        output(clear)
      }
    }
    output(ent)
    output(eoi)
    if (bits > 0) emitByte(acc and 0xFF)
    if (blockLen > 0) { os.write(blockLen); os.write(block, 0, blockLen) }
    os.write(0)
  }
}
