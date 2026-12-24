package com.example.net

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebSettings
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Extra request headers that some video servers need (for example "Referer: https://kwik.cx/").
 *
 * Add-ons hand these over with each stream. They are remembered per server (host) so the
 * player, HLS segment requests and the downloader all send them, even after a restart.
 * Cookies a site set during its security check (Cloudflare) are added from the browser's
 * cookie store, together with the browser's User-Agent they belong to.
 */
object StreamHeaders {
  private const val PREFS = "plexo_stream_headers"
  private val byHost = ConcurrentHashMap<String, Map<String, String>>()
  @Volatile private var appContext: Context? = null
  @Volatile private var cachedUa: String? = null

  const val FALLBACK_UA =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

  fun init(context: Context) {
    if (appContext != null) return
    val app = context.applicationContext
    appContext = app
    runCatching {
      val saved = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
      for ((host, value) in saved) {
        val o = JSONObject(value as? String ?: continue)
        byHost[host] = o.keys().asSequence().associateWith { o.getString(it) }
      }
    }
  }

  /** The built-in browser's User-Agent. Cloudflare passes only work with the same one. */
  fun browserUserAgent(): String {
    cachedUa?.let { return it }
    val ctx = appContext ?: return FALLBACK_UA
    val ua = runCatching { WebSettings.getDefaultUserAgent(ctx) }.getOrNull()?.takeIf { it.isNotBlank() } ?: FALLBACK_UA
    cachedUa = ua
    return ua
  }

  private fun hostOf(url: String): String =
    runCatching { Uri.parse(url).host?.lowercase() }.getOrNull().orEmpty()

  /** Remember the headers a stream needs. */
  fun register(url: String, headers: Map<String, String>) {
    val host = hostOf(url)
    if (host.isBlank() || headers.isEmpty()) return
    if (byHost[host] == headers) return
    byHost[host] = headers
    appContext?.let { ctx ->
      runCatching {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
          .putString(host, JSONObject(headers).toString())
          .apply()
      }
    }
  }

  fun registered(url: String): Map<String, String> = byHost[hostOf(url)].orEmpty()

  /** Browser cookies for this address (empty if none). */
  fun cookiesFor(url: String): String =
    runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull().orEmpty()

  /** Everything to send when fetching this address: saved headers, browser cookies and a matching User-Agent. */
  fun forUrl(url: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    out.putAll(registered(url))
    val cookies = cookiesFor(url)
    if (cookies.isNotBlank()) {
      out["Cookie"] = mergeCookies(cookies, out["Cookie"])
      if (cookies.contains("cf_clearance")) out["User-Agent"] = browserUserAgent()
    }
    return out
  }

  /** Joins two "a=1; b=2" cookie strings; values in [extra] win. */
  fun mergeCookies(base: String?, extra: String?): String {
    val map = LinkedHashMap<String, String>()
    for (part in listOfNotNull(base, extra)) {
      part.split(";").forEach { kv ->
        val name = kv.substringBefore("=").trim()
        if (name.isNotEmpty()) map[name] = kv.substringAfter("=", "").trim()
      }
    }
    return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
  }
}
