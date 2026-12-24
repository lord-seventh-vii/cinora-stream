package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** File sizes for the download sheet: read from YouTube links (clen=) or asked from the server. */
object StreamSize {
  private val cache = ConcurrentHashMap<String, Long>()
  private val http by lazy {
    OkHttpClient.Builder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS).build()
  }

  /** Size in bytes, or null when it can't be found (e.g. HLS). */
  suspend fun of(url: String?, headers: Map<String, String> = emptyMap()): Long? {
    if (url.isNullOrBlank() || !url.startsWith("http")) return null
    if (url.contains(".m3u8", true) || url.contains(".mpd", true)) return null
    cache[url]?.let { return it.takeIf { n -> n > 0 } }
    android.net.Uri.parse(url).getQueryParameter("clen")?.toLongOrNull()?.let {
      cache[url] = it
      return it
    }
    val n =
      withContext(Dispatchers.IO) {
        runCatching {
          val b = Request.Builder().url(url).head()
          headers.forEach { (k, v) -> b.header(k, v) }
          http.newCall(b.build()).execute().use { r ->
            if (r.isSuccessful) r.header("Content-Length")?.toLongOrNull() else null
          }
        }.getOrNull()
          ?: runCatching {
            // Some servers refuse HEAD: ask for one byte and read the total from Content-Range.
            val b = Request.Builder().url(url).header("Range", "bytes=0-0")
            headers.forEach { (k, v) -> b.header(k, v) }
            http.newCall(b.build()).execute().use { r ->
              r.header("Content-Range")?.substringAfter("/")?.toLongOrNull()
            }
          }.getOrNull()
      }
    cache[url] = n ?: -1L
    return n
  }

  fun label(bytes: Long?): String =
    when {
      bytes == null || bytes <= 0 -> "—"
      bytes >= 1L shl 30 -> String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
      bytes >= 1L shl 20 -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024))
      else -> String.format(java.util.Locale.US, "%d KB", (bytes / 1024).coerceAtLeast(1))
    }
}
