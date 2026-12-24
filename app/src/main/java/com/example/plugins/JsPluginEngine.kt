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

  private fun parseActors(arr: JSONArray?): List<ActorLink> {
    if (arr == null || arr.length() == 0) return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
      val a = arr.optJSONObject(i) ?: return@mapNotNull null
      val n = a.optString("name").trim()
      val u = a.optString("url").trim()
      if (n.isNotBlank() && u.startsWith("http")) ActorLink(n, u) else null
    }
  }

  private fun parseComments(json: String): List<VideoComment> {
    val arr = JSONArray(json)
    val out = mutableListOf<VideoComment>()
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      val text = o.optString("text").trim()
      if (text.isBlank()) continue
      out.add(
        VideoComment(
          id = o.optString("id").ifBlank { "c_${i}_${text.hashCode()}" },
          author = o.optString("author").ifBlank { "Viewer" },
          text = text,
          publishedLabel = o.optString("published").ifBlank { o.optString("time") },
          likesCount = o.optInt("likes", o.optInt("likesCount", 0)),
          avatarUrl = o.optString("avatar").ifBlank { o.optString("avatarUrl") }.takeIf { it.startsWith("http") },
          pinned = o.optBoolean("pinned", false),
          hearted = o.optBoolean("hearted", false),
          byCreator = o.optBoolean("byCreator", false),
          replyCount = o.optInt("replyCount", o.optInt("replies", 0)),
          repliesKey = o.optString("repliesKey").takeIf { it.isNotBlank() }
        )
      )
    }
    return out
  }

  private fun parseSubtitles(arr: JSONArray?): List<SubtitleTrack> {
    if (arr == null || arr.length() == 0) return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
      val o = arr.optJSONObject(i) ?: return@mapNotNull null
      val url = o.optString("url").trim()
      if (!url.startsWith("http")) return@mapNotNull null
      SubtitleTrack(
        label = o.optString("label").ifBlank { o.optString("lang", "Subtitles") },
        languageCode = o.optString("lang", o.optString("languageCode", "en")),
        url = url,
        mimeType = o.optString("mimeType").ifBlank { if (url.contains(".srt", true)) "application/x-subrip" else "text/vtt" }
      )
    }
  }

  private fun parseChapters(arr: JSONArray?): List<VideoChapter> {
    if (arr == null || arr.length() == 0) return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
      val o = arr.optJSONObject(i) ?: return@mapNotNull null
      val title = o.optString("title").trim()
      if (title.isBlank()) return@mapNotNull null
      val startMs = when {
        o.has("startMs") -> o.optLong("startMs", 0L)
        o.has("start") -> parseDurationMs(o.opt("start"))
        else -> 0L
      }
      VideoChapter(title = title, startMs = startMs.coerceAtLeast(0L))
    }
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
      val isShort = o.optBoolean("isShort", false)
      val views = when {
        o.has("viewCount") -> o.optLong("viewCount", -1L)
        o.has("views") -> {
          val raw = o.opt("views")
          if (raw is Number) raw.toLong() else com.example.player.parseViewText(raw?.toString())
        }
        else -> -1L
      }
      out.add(
        PlexoMediaItem(
          id = "${plugin.manifest.id}_$id",
          uri = "jsplugin://$url",
          title = title,
          creator = o.optString("creator").ifBlank { o.optString("artist").ifBlank { plugin.manifest.name } },
          creatorUrl = o.optString("creatorUrl").ifBlank { o.optString("channelUrl") }.takeIf { it.startsWith("http") },
          creatorAvatar = o.optString("creatorAvatar").ifBlank { o.optString("avatar") }.takeIf { it.startsWith("http") },
          previewUrl = o.optString("preview").takeIf { it.startsWith("http") },
          actors = parseActors(o.optJSONArray("actors")),
          kind = if (isShort) MediaKind.SHORT else MediaKind.VIDEO,
          durationMs = parseDurationMs(o.opt("duration")),
          thumbnailPath = thumb,
          isLocalFile = false,
          sourceLabel = plugin.manifest.name,
          qualityLabel = "Auto",
          pluginId = plugin.manifest.id,
          category = o.optString("category").ifBlank { plugin.manifest.categoryTag },
          viewCount = views,
          uploadedText = o.optString("uploaded").ifBlank { o.optString("published") }.takeIf { it.isNotBlank() },
          description = o.optString("description").takeIf { it.isNotBlank() },
          sourcePageUrl = url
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

  /** A channel / artist / actor page of this site: its videos, page by page. */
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

  /** Optional channel / artist header metadata from JS plugin: getChannel(url). */
  fun channelHeader(plugin: InstalledPlugin, url: String): com.example.player.ChannelHeader? =
    runCatching {
      withScript(plugin) { js ->
        val raw =
          js.evaluate(
            "JSON.stringify(typeof getChannel === 'function' ? getChannel(${JSONObject.quote(url)}) : null)"
          ) as? String ?: return@withScript null
        if (raw == "null" || raw.isBlank()) return@withScript null
        val o = JSONObject(raw)
        val name = o.optString("name").trim()
        if (name.isBlank()) return@withScript null
        val tabs = o.optJSONArray("tabs")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) } }
          ?: listOf("Videos")
        com.example.player.ChannelHeader(
          name = name,
          url = url,
          avatar = o.optString("avatar").takeIf { it.startsWith("http") },
          banner = o.optString("banner").takeIf { it.startsWith("http") },
          subscribers = o.optLong("subscribers", o.optLong("followers", -1L)),
          tabs = tabs,
          id = o.optString("id"),
          description = o.optString("description")
        )
      }
    }.getOrNull()

  /** Recommendations / related videos from JS plugin: related(url, page). */
  fun related(plugin: InstalledPlugin, pageUrl: String, page: Int = 1): List<PlexoMediaItem> =
    runCatching {
      withScript(plugin) { js ->
        val json =
          js.evaluate(
            "JSON.stringify(typeof related === 'function' ? related(${JSONObject.quote(pageUrl)}, $page) : [])"
          ) as String
        listFrom(plugin, json)
      }
    }.getOrDefault(emptyList())

  /** Comments from JS plugin: comments(url, page). */
  fun comments(plugin: InstalledPlugin, pageUrl: String, page: Int = 1): List<VideoComment> =
    runCatching {
      withScript(plugin) { js ->
        val json =
          js.evaluate(
            "JSON.stringify(typeof comments === 'function' ? comments(${JSONObject.quote(pageUrl)}, $page) : [])"
          ) as String
        parseComments(json)
      }
    }.getOrDefault(emptyList())

  /** Comment replies from JS plugin: replies(commentKey, page). */
  fun replies(plugin: InstalledPlugin, repliesKey: String, page: Int = 1): List<VideoComment> =
    runCatching {
      withScript(plugin) { js ->
        val json =
          js.evaluate(
            "JSON.stringify(typeof replies === 'function' ? replies(${JSONObject.quote(repliesKey)}, $page) : [])"
          ) as String
        parseComments(json)
      }
    }.getOrDefault(emptyList())

  /** Subtitle tracks from JS plugin: subtitles(url). */
  fun subtitles(plugin: InstalledPlugin, pageUrl: String): List<SubtitleTrack> =
    runCatching {
      withScript(plugin) { js ->
        val json =
          js.evaluate(
            "JSON.stringify(typeof subtitles === 'function' ? subtitles(${JSONObject.quote(pageUrl)}) : [])"
          ) as String
        parseSubtitles(JSONArray(json))
      }
    }.getOrDefault(emptyList())

  /** Chapters from JS plugin: chapters(url). */
  fun chapters(plugin: InstalledPlugin, pageUrl: String): List<VideoChapter> =
    runCatching {
      withScript(plugin) { js ->
        val json =
          js.evaluate(
            "JSON.stringify(typeof chapters === 'function' ? chapters(${JSONObject.quote(pageUrl)}) : [])"
          ) as String
        parseChapters(JSONArray(json))
      }
    }.getOrDefault(emptyList())

  /** Turns a jsplugin:// item into one with a real, playable link and all available metadata. Null if it failed. */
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
                audioUrl = o.optString("audioUrl").takeIf { it.startsWith("http") },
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

        // Channel, cast, description, views, subtitles, chapters & comments (best effort: never blocks playback).
        var creator = item.creator
        var creatorUrl = item.creatorUrl
        var creatorAvatar = item.creatorAvatar
        var actors = item.actors
        var description = item.description
        var viewCount = item.viewCount
        var uploadedText = item.uploadedText
        var subs = item.subtitles
        var chaps = item.chapters
        var cmts = item.comments
        runCatching {
          val info =
            JSONObject(
              js.evaluate(
                "JSON.stringify(typeof getInfo === 'function' ? getInfo(${JSONObject.quote(pageUrl)}) : pageInfo(${JSONObject.quote(pageUrl)}))"
              ) as String
            )
          val c = info.optString("creator").ifBlank { info.optString("artist") }
          if (c.isNotBlank()) {
            creator = c
            creatorUrl = info.optString("creatorUrl").ifBlank { info.optString("channelUrl") }.takeIf { it.startsWith("http") } ?: creatorUrl
          }
          info.optString("creatorAvatar").ifBlank { info.optString("avatar") }.takeIf { it.startsWith("http") }?.let { creatorAvatar = it }
          val parsedActors = parseActors(info.optJSONArray("actors"))
          if (parsedActors.isNotEmpty()) actors = parsedActors
          info.optString("description").takeIf { it.isNotBlank() }?.let { description = it }
          if (info.has("viewCount")) {
            info.optLong("viewCount", -1L).takeIf { it >= 0 }?.let { viewCount = it }
          } else if (info.has("views")) {
            val raw = info.opt("views")
            val parsed = if (raw is Number) raw.toLong() else com.example.player.parseViewText(raw?.toString())
            if (parsed >= 0) viewCount = parsed
          }
          info.optString("uploaded").ifBlank { info.optString("published") }.takeIf { it.isNotBlank() }?.let { uploadedText = it }
          val parsedSubs = parseSubtitles(info.optJSONArray("subtitles"))
          if (parsedSubs.isNotEmpty()) subs = parsedSubs
          val parsedChaps = parseChapters(info.optJSONArray("chapters"))
          if (parsedChaps.isNotEmpty()) chaps = parsedChaps
          info.optJSONArray("comments")?.let { arr ->
            val parsedCmts = parseComments(arr.toString())
            if (parsedCmts.isNotEmpty()) cmts = parsedCmts
          }
        }
        item.copy(
          uri = variants.first().url,
          audioUri = variants.first().audioUrl,
          qualityLabel = variants.first().label,
          qualities = variants,
          creator = creator,
          creatorUrl = creatorUrl,
          creatorAvatar = creatorAvatar,
          actors = actors,
          description = description,
          viewCount = viewCount,
          uploadedText = uploadedText,
          subtitles = subs,
          chapters = chaps,
          comments = cmts,
          sourcePageUrl = pageUrl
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
     *   // @name Example Site
     *   // @domains example.com, cdn.example.com
     *   // @adult true (optional)
     *
     * Supported JS functions:
     *   home(page), search(query, page), getStream(url),
     *   getInfo(url), related(url, page), comments(url, page), replies(key, page),
     *   browse(url, page), getChannel(url), subtitles(url), chapters(url)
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
      val isAdultTag = tag("adult").equals("true", ignoreCase = true) || tag("nsfw").equals("true", ignoreCase = true)
      val rawCat = tag("category")
      val category = when {
        rawCat.isNotBlank() -> rawCat
        isAdultTag -> "Adult (18+)"
        else -> "Video"
      }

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
            if (script.contains("function comments") || script.contains("comments =")) add(PluginCapability.COMMENTS)
            if (script.contains("function subtitles") || script.contains("subtitles =")) add(PluginCapability.SUBTITLES)
            add(PluginCapability.DOWNLOADS)
            if (login != null) add(PluginCapability.ACCOUNT_LOGIN)
          },
        engineType = PluginEngineType.JS_PLUGIN,
        categoryTag = category,
        endpoints = PluginEndpoints(loginUrl = login),
        script = script
      )
    }
  }
}
