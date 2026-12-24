package com.example.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

/**
 * YouTube slows down (or cuts off) one long open-ended download of its video and audio files,
 * which made playback stop to buffer every 10-15 seconds. Like NewPipe and yt-dlp, Plexo asks
 * for those files in pieces of a few MB using YouTube's own `range=` parameter, one after
 * another, so every request is a short, fast one. The player still sees one continuous stream.
 *
 * Only plain googlevideo "videoplayback" files are split; HLS pieces and every other site
 * pass straight through.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
class YouTubeChunkedDataSource(private val upstream: DataSource) : DataSource {

  class Factory(private val upstream: DataSource.Factory) : DataSource.Factory {
    override fun createDataSource(): DataSource = YouTubeChunkedDataSource(upstream.createDataSource())
  }

  companion object {
    const val CHUNK_BYTES = 8L * 1024 * 1024

    fun isChunkable(uri: Uri): Boolean {
      val host = uri.host ?: return false
      if (!host.endsWith("googlevideo.com")) return false
      val path = uri.path ?: return false
      if (!path.contains("/videoplayback")) return false
      if (path.contains("/sq/") || path.contains("/range/")) return false // HLS / DASH pieces
      if (uri.getQueryParameter("range") != null) return false
      return true
    }
  }

  private var passThrough = false
  private var baseSpec: DataSpec? = null
  private var position = 0L
  private var end = C.LENGTH_UNSET.toLong() // exclusive; unknown when C.LENGTH_UNSET
  private var chunkLeft = 0L
  private var chunkOpen = false
  private var currentUri: Uri? = null
  private var rn = 0

  override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

  override fun open(dataSpec: DataSpec): Long {
    if (!isChunkable(dataSpec.uri) || dataSpec.httpMethod != DataSpec.HTTP_METHOD_GET) {
      passThrough = true
      currentUri = dataSpec.uri
      return upstream.open(dataSpec)
    }
    passThrough = false
    baseSpec = dataSpec
    position = dataSpec.position
    val clen = dataSpec.uri.getQueryParameter("clen")?.toLongOrNull()
    end =
      when {
        dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.position + dataSpec.length
        clen != null && clen > 0 -> clen
        else -> C.LENGTH_UNSET.toLong()
      }
    if (end != C.LENGTH_UNSET.toLong() && position >= end) {
      chunkOpen = false
      return 0
    }
    openChunk()
    return if (end != C.LENGTH_UNSET.toLong()) end - position else C.LENGTH_UNSET.toLong()
  }

  private fun openChunk() {
    val spec = baseSpec ?: return
    var last = position + CHUNK_BYTES - 1
    if (end != C.LENGTH_UNSET.toLong()) last = minOf(last, end - 1)
    val uri =
      spec.uri.buildUpon()
        .appendQueryParameter("range", "$position-$last")
        .appendQueryParameter("rn", (++rn).toString())
        .build()
    currentUri = uri
    upstream.open(
      spec.buildUpon()
        .setUri(uri)
        .setPosition(0)
        .setLength(C.LENGTH_UNSET.toLong())
        .build()
    )
    chunkLeft = last - position + 1
    chunkOpen = true
  }

  override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
    if (passThrough) return upstream.read(buffer, offset, length)
    if (length == 0) return 0
    while (true) {
      if (end != C.LENGTH_UNSET.toLong() && position >= end) return C.RESULT_END_OF_INPUT
      if (!chunkOpen) return C.RESULT_END_OF_INPUT
      if (chunkLeft <= 0) {
        upstream.close()
        chunkOpen = false
        if (!openNextOrEnd()) return C.RESULT_END_OF_INPUT
        continue
      }
      val n = upstream.read(buffer, offset, minOf(length.toLong(), chunkLeft).toInt())
      if (n == C.RESULT_END_OF_INPUT) {
        upstream.close()
        chunkOpen = false
        // The server ended this piece early: that is the end of the file.
        if (chunkLeft > 0) return C.RESULT_END_OF_INPUT
        if (!openNextOrEnd()) return C.RESULT_END_OF_INPUT
        continue
      }
      position += n
      chunkLeft -= n
      return n
    }
  }

  /** Opens the next piece; false when the file turned out to end exactly at the last piece. */
  private fun openNextOrEnd(): Boolean =
    try {
      openChunk()
      true
    } catch (e: androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
      if (end == C.LENGTH_UNSET.toLong() && e.responseCode == 416) false else throw e
    }

  override fun getUri(): Uri? = currentUri

  override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

  override fun close() {
    chunkOpen = false
    upstream.close()
  }
}
