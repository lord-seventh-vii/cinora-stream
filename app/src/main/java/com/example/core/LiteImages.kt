package com.example.core

import android.content.Context
import coil.Coil
import coil.ImageLoader
import coil.intercept.Interceptor
import coil.request.ImageResult

/**
 * The app's image loader. In Lite mode YouTube thumbnails are loaded in their medium size
 * (320×180) instead of the large ones, and images appear without a fade, which is lighter
 * on memory, data and slower processors.
 */
object LiteImages {
  private val bigThumb = Regex("""(i\d?\.ytimg\.com/vi(?:_webp)?/[^/]+/)(?:maxresdefault|sddefault|hqdefault|hq720)(\.\w+)""")

  private val interceptor =
    object : Interceptor {
      override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val req = chain.request
        val data = req.data
        if (!CorePrefs.liteMode.value || data !is String) return chain.proceed(req)
        val smaller = bigThumb.replace(data) { m -> m.groupValues[1] + "mqdefault" + m.groupValues[2] }
        return if (smaller == data) chain.proceed(req)
        else chain.proceed(req.newBuilder().data(smaller).crossfade(false).build())
      }
    }

  fun install(context: Context) {
    Coil.setImageLoader(
      ImageLoader.Builder(context.applicationContext)
        .components { add(interceptor) }
        .build()
    )
  }
}
