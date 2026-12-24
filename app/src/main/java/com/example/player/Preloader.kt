package com.example.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Gets a tapped-soon video ready: opens the connection to the video server ahead of time and,
 * on Wi-Fi, saves the first moments of the picture and sound into the stream cache, so the
 * first frame appears almost straight after the tap.
 */
@OptIn(UnstableApi::class)
object Preloader {
  private const val VIDEO_BYTES = 768L * 1024
  private const val AUDIO_BYTES = 192L * 1024
  private val primed = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

  fun isUnmetered(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    return !cm.isActiveNetworkMetered
  }

  /** Call off the main thread with a resolved (playable) item. */
  fun warm(context: Context, item: PlexoMediaItem) {
    val video = item.uri.takeIf { it.startsWith("http") } ?: return
    val audio = item.audioUri?.takeIf { it.startsWith("http") }
    if (!primed.add(video)) return
    if (primed.size > 40) synchronized(primed) { primed.iterator().let { it.next(); it.remove() } }
    if (isUnmetered(context) && !video.contains(".m3u8") && !video.contains(".mpd")) {
      prime(context, video, VIDEO_BYTES)
      if (audio != null) prime(context, audio, AUDIO_BYTES)
    } else {
      preconnect(video)
    }
  }

  /** Opens a connection to the server so the real request skips the handshake. */
  private fun preconnect(url: String) {
    runCatching {
      val c = URL(url).openConnection() as HttpURLConnection
      c.requestMethod = "GET"
      c.setRequestProperty("Range", "bytes=0-0")
      c.setRequestProperty("User-Agent", com.example.net.StreamHeaders.FALLBACK_UA)
      c.connectTimeout = 5000
      c.readTimeout = 5000
      c.inputStream.use { it.read() }
      c.disconnect()
    }
  }

  private fun prime(context: Context, url: String, bytes: Long) {
    runCatching {
      val http =
        DefaultHttpDataSource.Factory()
          .setAllowCrossProtocolRedirects(true)
          .setConnectTimeoutMs(8_000)
          .setReadTimeoutMs(10_000)
          .setDefaultRequestProperties(mapOf("User-Agent" to com.example.net.StreamHeaders.FALLBACK_UA))
      val withHeaders =
        ResolvingDataSource.Factory(http) { spec ->
          val extra = com.example.net.StreamHeaders.forUrl(spec.uri.toString())
          if (extra.isEmpty()) spec else spec.withAdditionalHeaders(extra)
        }
      val factory = StreamCache.wrap(context, YouTubeChunkedDataSource.Factory(withHeaders))
      val source = factory.createDataSource() as? CacheDataSource ?: return
      CacheWriter(source, DataSpec(Uri.parse(url), 0, bytes), null, null).cache()
    }
  }
}
