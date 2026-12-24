package com.example.plugins

import android.content.Context
import android.net.Uri
import app.cash.quickjs.QuickJs
import com.example.player.ActorLink
import com.example.player.MediaKind
import com.example.player.PlexoMediaItem
import com.example.net.SiteCheck
import com.example.net.StreamHeaders
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** What a plugin's JavaScript can call. */
interface PluginHttp {
  /** Download a page as text. */
  fun get(url: String): String

  /** Same, with extra request headers given as JSON text, e.g. {"Cookie":"a=1"}. */
  fun getH(url: String, headersJson: String): String
}

/**
 * Runs site plugins written in JavaScript (sandboxed in QuickJS).
 *
 * A plugin file may define:
 *   search(query)  -> [{id, title, thumb, url, duration?, creator?}]   (required)
 *   home()         -> same list shape                                   (optional)
 *   getStream(url) -> "https://..." | [{label, url}, ...] best first   (required)
 *
 * The script can only reach the network through `http`, and only on domains
 * the user approved when installing it.
 */
class JsPluginEngine(private val context: Context) {

  private val client =
    OkHttpClient.Builder()
      .connectTimeout(5, TimeUnit.SECONDS)
      .readTimeout(8, TimeUnit.SECONDS)
      .callTimeout(10, TimeUnit.SECONDS)
      .followRedirects(true)
      .build()

  var lastError: String? = null
    private set

  /** Last problem each script add-on ran into (cleared by its next success), shown in the Plugins tab. */
  private val _errors = kotlinx.coroutines.flow.MutableStateFlow<Map<String, String>>(emptyMap())
  val errors: kotlinx.coroutines.flow.StateFlow<Map<String, String>> = _errors

  private fun noteError(plugin: InstalledPlugin, message: String?) {
    _errors.value = _errors.value + (plugin.manifest.id to (message ?: "Unknown error"))
  }

  private fun clearError(plugin: InstalledPlugin) = clearErrorFor(plugin.manifest.id)

  /** Used by other script engines so all add-on problems show in one place. */
  fun reportError(pluginId: String, message: String?) {
    _errors.value = _errors.value + (pluginId to (message ?: "Unknown error"))
  }

  fun clearErrorFor(pluginId: String) {
    if (pluginId in _errors.value) _errors.value = _errors.value - pluginId
  }

  private val prelude: String by lazy {
    runCatching {
      context.assets.open("plugins/_prelude.js").bufferedReader().use { it.readText() }
    }.getOrDefault("")
  }

  private fun scriptOf(plugin: InstalledPlugin): String {
    val m = plugin.manifest
    if (m.script.isNotBlank()) return m.script
    require(m.scriptAsset.isNotBlank()) { "Plugin ${m.name} has no script" }
    return context.assets.open("plugins/${m.scriptAsset}").bufferedReader().use { it.readText() }
  }

  private fun makeHttp(plugin: InstalledPlugin): PluginHttp =
    object : PluginHttp {
      override fun get(url: String): String = getH(url, "{}")

      override fun getH(url: String, headersJson: String): String {
        if (!AdAndPopupBlocker.isDomainAllowed(url, plugin.approvedDomains)) {
          throw IllegalStateException("Blocked: ${Uri.parse(url).host} is not approved for ${plugin.manifest.name}")
        }
        val extra = mutableMapOf<String, String>()
        val h = JSONObject(headersJson)
        for (k in h.keys()) extra[k] = h.getString(k)

        // Sites that only answer real browsers are read through Plexo's hidden browser.
        if (SiteCheck.isBrowserOnly(url)) return SiteCheck.browserGet(url, extra)

        val cookie = StreamHeaders.mergeCookies(StreamHeaders.cookiesFor(url), extra.remove("Cookie"))
        val req =
          Request.Builder()
            .url(url)
            .header("User-Agent", StreamHeaders.browserUserAgent())
            .header("Accept-Language", "en-US,en;q=0.9")
            .apply {
              if (cookie.isNotBlank()) header("Cookie", cookie)
              extra.forEach { (k, v) -> header(k, v) }
            }
            .build()
        val (code, body, challenged) =
          client.newCall(req).execute().use { resp ->
            resp.headers("Set-Cookie").forEach { SiteCheck.storeSetCookie(url, it) }
            val text = resp.body?.string().orEmpty()
            Triple(resp.code, text, SiteCheck.isChallenge(resp.code, { n -> resp.header(n) }, text))
          }
        if (challenged && SiteCheck.enabled) {
          SiteCheck.noteChallenge(url)
          if (cookie.isNotBlank()) extra["Cookie"] = cookie
          return SiteCheck.browserGet(url, extra)
        }
        if (code !in 200..299) throw IllegalStateException("HTTP $code from ${Uri.parse(url).host}")
        return body
      }
    }

  private fun <T> withScript(plugin: InstalledPlugin, block: (QuickJs) -> T): T {
    val js = QuickJs.create()
    try {
      js.set("http", PluginHttp::class.java, makeHttp(plugin))
      js.evaluate(prelude)
      js.evaluate(scriptOf(plugin))
      return block(js)
    } finally {
      js.close()
    }
  }

  private fun parseDurationMs(raw: Any?): Long {
    val s = raw?.toString()?.trim().orEmpty()
    if (s.isBlank()) return 0L
    s.toDoubleOrNull()?.let { return (it * 1000).toLong() }
    val parts = s.split(":").mapNotNull { it.trim().toLongOrNull() }
    if (parts.isEmpty() || parts.size > 3) return 0L
    return parts.fold(0L) { acc, p -> acc * 60 + p } * 1000L
  }

  private fun listFrom(plugin: InstalledPlugin, json: String): List<PlexoMediaItem> {
    val arr = JSONArray(json)
    val out = mutableListOf<PlexoMediaItem>()
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      val url = o.optString("url")
      val title = o.optString("title")
      if (!url.startsWith("http") || title.isBlank()) continue
      val id = o.optString("id").ifBlank { url.hashCode().toString() }
      val thumb = o.optString("thumb").takeIf { it.startsWith("http") }
      out.add(
        PlexoMediaItem(
          id = "${plugin.manifest.id}_$id",
          uri = "jsplugin://$url",
          title = title,
          creator = o.optString("creator").ifBlank { plugin.manifest.name },
          creatorUrl = o.optString("creatorUrl").takeIf { it.startsWith("http") },
          previewUrl = o.optString("preview").takeIf { it.startsWith("http") },
          kind = MediaKind.VIDEO,
          durationMs = parseDurationMs(o.opt("duration")),
          thumbnailPath = thumb,
          isLocalFile = false,
          sourceLabel = plugin.manifest.name,
          qualityLabel = "Auto",
          pluginId = plugin.manifest.id,
          category = plugin.manifest.categoryTag
        )
      )
    }
    return out
  }

  /** Home feed (uses home() if the plugin has it, otherwise an empty search). */
  fun home(plugin: InstalledPlugin, page: Int = 1): List<PlexoMediaItem> =
    runCatching {
      withScript(plugin) { js ->
        val json =
          js.evaluate(
            "JSON.stringify(typeof home === 'function' ? home($page) : search('', $page))"
          ) as String
        listFrom(plugin, json)
      }
    }.onSuccess { clearError(plugin) }
      .onFailure {
        lastError = "${plugin.manifest.name}: ${it.message}"
        noteError(plugin, it.message)
      }.getOrDefault(emptyList())

  fun search(plugin: InstalledPlugin, query: String, page: Int = 1): List<PlexoMediaItem> =
    runCatching {
      withScript(plugin) { js ->
        val json = js.evaluate("JSON.stringify(search(${JSONObject.quote(query)}, $page))") as String
        listFrom(plugin, json)
      }
    }.onSuccess { clearError(plugin) }
      .onFailure {
        lastError = "${plugin.manifest.name}: ${it.message}"
        noteError(plugin, it.message)
      }.getOrDefault(emptyList())

  /** A channel / actor page of this site: its videos, page by page. */
  fun browse(plugin: InstalledPlugin, url: String, page: Int = 1): List<PlexoMediaItem> =
    runCatching {
      withScript(plugin) { js ->
        val json =
          js.evaluate(
            "JSON.stringify(typeof browse === 'function' ? browse(${JSONObject.quote(url)}, $page) : [])"
          ) as String
        listFrom(plugin, json)
      }
    }.onSuccess { clearError(plugin) }
      .onFailure { noteError(plugin, it.message) }
      .getOrDefault(emptyList())

  /** Turns a jsplugin:// item into one with a real, playable link. Null if it failed. */
  fun resolve(item: PlexoMediaItem, plugin: InstalledPlugin): PlexoMediaItem? {
    val pageUrl = item.uri.removePrefix("jsplugin://")
    return runCatching {
      withScript(plugin) { js ->
        val json = js.evaluate("JSON.stringify(getStream(${JSONObject.quote(pageUrl)}))") as String
        val variants = mutableListOf<QualityVariant>()
        val trimmed = json.trim()
        if (trimmed.startsWith("[")) {
          val arr = JSONArray(trimmed)
          for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val u = o.optString("url")
            if (!u.startsWith("http")) continue
            val hdrs = mutableMapOf<String, String>()
            o.optJSONObject("headers")?.let { ho -> for (k in ho.keys()) hdrs[k] = ho.optString(k) }
            if (hdrs.isNotEmpty()) StreamHeaders.register(u, hdrs)
            variants.add(
              QualityVariant(
                label = o.optString("label", "Stream"),
                url = u,
                headers = hdrs,
                audioLanguage = o.optString("audio").ifBlank { null }
              )
            )
          }
        } else {
          val u = JSONArray("[$trimmed]").optString(0)
          if (u.startsWith("http")) variants.add(QualityVariant("Auto", u))
        }
        if (variants.isEmpty()) throw IllegalStateException("The plugin found no playable link")

        // Channel and cast of this video (best effort: never blocks playback).
        var creator = item.creator
        var creatorUrl = item.creatorUrl
        var actors = item.actors
        runCatching {
          val info =
            JSONObject(
              js.evaluate(
                "JSON.stringify(typeof getInfo === 'function' ? getInfo(${JSONObject.quote(pageUrl)}) : pageInfo(${JSONObject.quote(pageUrl)}))"
              ) as String
            )
          val c = info.optString("creator")
          if (c.isNotBlank()) {
            creator = c
            creatorUrl = info.optString("creatorUrl").takeIf { it.startsWith("http") } ?: creatorUrl
          }
          val arr = info.optJSONArray("actors")
          if (arr != null && arr.length() > 0) {
            actors =
              (0 until arr.length()).mapNotNull { i ->
                val a = arr.optJSONObject(i) ?: return@mapNotNull null
                val n = a.optString("name")
                val u = a.optString("url")
                if (n.isNotBlank() && u.startsWith("http")) ActorLink(n, u) else null
              }
          }
        }
        item.copy(
          uri = variants.first().url,
          qualityLabel = variants.first().label,
          qualities = variants,
          creator = creator,
          creatorUrl = creatorUrl,
          actors = actors
        )
      }
    }.onSuccess { clearError(plugin) }
      .onFailure {
        lastError = "${plugin.manifest.name}: ${it.message}"
        noteError(plugin, it.message)
      }.getOrNull()
  }

  companion object {
    const val BROWSER_UA =
      "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    /**
     * Builds a manifest from a plugin script that starts with header lines like:
     *   // @name xHamster
     *   // @domains xhamster.com, xhcdn.com
     */
    fun manifestFromScript(sourceUrl: String, script: String): PluginManifest {
      fun tag(name: String): String =
        Regex("""^\s*//\s*@$name\s+(.+)$""", RegexOption.MULTILINE)
          .find(script)?.groupValues?.getOrNull(1)?.trim().orEmpty()

      val host = Uri.parse(sourceUrl).host?.lowercase().orEmpty()
      val name = tag("name").ifBlank { host.ifBlank { "JS Plugin" } }
      val id =
        tag("id").ifBlank {
          "org.plexo.js." + name.lowercase().replace(Regex("[^a-z0-9]"), "_").take(24)
        }
      val domains =
        tag("domains").split(",").map { it.trim().lowercase() }.filter { it.isNotBlank() }
          .ifEmpty { listOfNotNull(host.takeIf { it.isNotBlank() }) }
      val login = tag("login").ifBlank { null }

      return PluginManifest(
        id = id,
        name = name,
        version = tag("version").ifBlank { "1.0.0" },
        author = tag("author").ifBlank { "Community" },
        description = tag("description").ifBlank { "JavaScript site plugin" },
        sourceUrl = sourceUrl,
        allowedDomains = domains,
        urlPatterns = domains.map { "$it/" },
        capabilities =
          buildList {
            add(PluginCapability.HOME_FEED)
            add(PluginCapability.SEARCH)
            add(PluginCapability.RELATED_VIDEOS)
            add(PluginCapability.DOWNLOADS)
            if (login != null) add(PluginCapability.ACCOUNT_LOGIN)
          },
        engineType = PluginEngineType.JS_PLUGIN,
        categoryTag = tag("category").ifBlank { "Video" },
        endpoints = PluginEndpoints(loginUrl = login),
        script = script
      )
    }
  }
}
