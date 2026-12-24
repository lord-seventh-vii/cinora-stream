package com.example.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * Keeps the most recently watched video pieces on the phone (up to 250 MB, oldest dropped first),
 * so going back to a video, or seeking back, plays straight away without downloading again.
 */
@OptIn(UnstableApi::class)
object StreamCache {
  private const val MAX_BYTES = 250L * 1024 * 1024
  @Volatile private var cache: SimpleCache? = null

  private fun get(context: Context): SimpleCache? =
    cache ?: synchronized(this) {
      cache ?: runCatching {
        SimpleCache(
          File(context.applicationContext.cacheDir, "video_cache"),
          LeastRecentlyUsedCacheEvictor(MAX_BYTES),
          StandaloneDatabaseProvider(context.applicationContext)
        )
      }.getOrNull().also { cache = it }
    }

  /**
   * YouTube links change every session and carry expiry times, so the same video would never match.
   * The key keeps only what identifies the file itself: video, format and size.
   */
  private val keyFactory = CacheKeyFactory { spec ->
    val uri = spec.uri
    if (uri.host?.endsWith("googlevideo.com") == true) {
      val id = uri.getQueryParameter("id")
      val itag = uri.getQueryParameter("itag")
      val clen = uri.getQueryParameter("clen")
      if (id != null && itag != null) "yt:$id:$itag:${clen.orEmpty()}" else spec.key ?: uri.toString()
    } else {
      spec.key ?: uri.toString()
    }
  }

  /** Wraps the normal network source. If the cache can't be opened, plays straight from the network. */
  fun wrap(context: Context, upstream: DataSource.Factory): DataSource.Factory {
    val c = get(context) ?: return upstream
    return CacheDataSource.Factory()
      .setCache(c)
      .setUpstreamDataSourceFactory(upstream)
      .setCacheKeyFactory(keyFactory)
      .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
  }

  /** Only real files are worth caching; live streams and local files are left alone. */
  fun isCacheable(uri: Uri): Boolean = uri.scheme == "https" || uri.scheme == "http"
}
