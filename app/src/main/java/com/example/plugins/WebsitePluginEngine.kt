package com.example.plugins

import android.net.Uri
import com.example.player.MediaKind
import com.example.player.PlexoMediaItem
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder

object WebsitePluginEngine {

  private val defaultStreamRegex =
    Regex("""https?://[^\s"'<>\\]+?\.(?:mp4|m3u8|webm|mpd)(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)

  private val ogVideoRegex =
    Regex(
      """<meta[^>]+(?:property|name)=["'](?:og:video(?::secure_url|:url)?|twitter:player:stream)["'][^>]+content=["']([^"']+)["']""",
      RegexOption.IGNORE_CASE
    )

  private val ogTitleRegex =
    Regex("""<meta[^>]+(?:property|name)=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

  private val htmlTitleRegex =
    Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

  private val ogImageRegex =
    Regex("""<meta[^>]+(?:property|name)=["'](?:og:image|twitter:image)["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

  private val videoTagRegex =
    Regex("""<(?:video|source)[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

  private val jsonLdRegex =
    Regex("""<script[^>]+type=["']application/ld\+json["'][^>]*>(.*?)</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

  private val anchorRegex =
    Regex("""<a[^>]+href=["']([^"'#]+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

  fun buildWebsiteManifest(
    name: String,
    websiteUrl: String,
    searchUrlTemplate: String?,
    itemLinkFilter: String?,
    streamRegexOverride: String?
  ): PluginManifest {
    val cleanUrl =
      websiteUrl.trim().let {
        if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it"
      }
    val host = Uri.parse(cleanUrl).host?.lowercase().orEmpty()
    val cleanName = name.trim().ifBlank { host.ifBlank { "Custom Website" } }
    val safeId =
      "org.plexo.web.${cleanName.lowercase().replace(Regex("[^a-z0-9]"), "_").take(24)}_${cleanUrl.hashCode().toString().replace("-", "n")}"

    val domains = mutableSetOf<String>()
    if (host.isNotBlank()) {
      domains.add(host)
      if (host.startsWith("www.")) domains.add(host.removePrefix("www."))
    }
    searchUrlTemplate?.trim()?.takeIf { it.startsWith("http") }?.let { tmpl ->
      Uri.parse(tmpl).host?.lowercase()?.takeIf { it.isNotBlank() }?.let { domains.add(it) }
    }

    return PluginManifest(
      id = safeId,
      name = cleanName,
      version = "1.0.0",
      author = "Custom Website Addon",
      description = "Custom website extractor & ad-free browser addon for $host",
      sourceUrl = cleanUrl,
      allowedDomains = domains.toList(),
      urlPatterns = if (host.isNotBlank()) listOf("$host/") else emptyList(),
      capabilities =
        listOf(
          PluginCapability.HOME_FEED,
          PluginCapability.SEARCH,
          PluginCapability.RELATED_VIDEOS,
          PluginCapability.DOWNLOADS
        ),
      engineType = PluginEngineType.WEBSITE_HTML,
      categoryTag = "Custom Websites",
      endpoints =
        PluginEndpoints(
          homeFeedUrl = cleanUrl,
          searchUrlTemplate = searchUrlTemplate?.trim()?.takeIf { it.isNotBlank() }
        ),
      websiteConfig =
        WebsiteScraperConfig(
          catalogPageUrl = cleanUrl,
          searchUrlTemplate = searchUrlTemplate?.trim()?.takeIf { it.isNotBlank() },
          itemLinkFilter = itemLinkFilter?.trim().orEmpty(),
          streamRegexOverride = streamRegexOverride?.trim().orEmpty()
        )
    )
  }

  fun fetchWebsiteFeed(
    manifest: PluginManifest,
    approvedDomains: List<String>,
    query: String?,
    client: OkHttpClient
  ): List<PlexoMediaItem> {
    val config = manifest.websiteConfig
    val baseUrl = config.catalogPageUrl.ifBlank { manifest.endpoints.homeFeedUrl ?: manifest.sourceUrl }
    val searchTmpl = config.searchUrlTemplate ?: manifest.endpoints.searchUrlTemplate
    val targetUrl =
      if (!query.isNullOrBlank() && !searchTmpl.isNullOrBlank()) {
        searchTmpl.replace("{query}", Uri.encode(query))
      } else {
        baseUrl
      }
    if (targetUrl.isBlank()) return emptyList()
    if (!AdAndPopupBlocker.isDomainAllowed(targetUrl, approvedDomains)) return emptyList()

    val html = fetchHtml(targetUrl, client) ?: return emptyList()
    val extracted =
      extractFromHtml(
        pageUrl = targetUrl,
        html = html,
        manifest = manifest,
        config = config
      )

    return if (query.isNullOrBlank() || !searchTmpl.isNullOrBlank()) {
      extracted
    } else {
      extracted.filter {
        it.title.contains(query, ignoreCase = true) ||
          it.creator.contains(query, ignoreCase = true)
      }
    }
  }

  fun resolveWebPageStream(
    item: PlexoMediaItem,
    plugins: List<InstalledPlugin>,
    client: OkHttpClient
  ): PlexoMediaItem {
    val pageUrl = item.uri.removePrefix("webpage://").trim()
    if (!pageUrl.startsWith("http")) return item
    val owner = plugins.firstOrNull { it.manifest.id == item.pluginId }
    if (owner != null && !AdAndPopupBlocker.isDomainAllowed(pageUrl, owner.approvedDomains)) {
      return item
    }

    val html = fetchHtml(pageUrl, client) ?: return item
    val regex =
      owner?.manifest?.websiteConfig?.streamRegexOverride
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { Regex(it, RegexOption.IGNORE_CASE) }.getOrNull() }
        ?: defaultStreamRegex

    val candidates = mutableListOf<QualityVariant>()

    ogVideoRegex.findAll(html).forEach { m ->
      val u = resolveRelativeUrl(pageUrl, decodeHtmlEntities(m.groupValues[1]))
      if (u.startsWith("http") && !AdAndPopupBlocker.isAdOrTrackerUrl(u)) {
        candidates.add(QualityVariant("Primary Stream", u))
      }
    }
    videoTagRegex.findAll(html).forEach { m ->
      val u = resolveRelativeUrl(pageUrl, decodeHtmlEntities(m.groupValues[1]))
      if (u.startsWith("http") && !AdAndPopupBlocker.isAdOrTrackerUrl(u)) {
        candidates.add(QualityVariant("HTML5 Video", u))
      }
    }
    regex.findAll(html).forEach { m ->
      val u = decodeHtmlEntities(m.value)
      if (u.startsWith("http") && !AdAndPopupBlocker.isAdOrTrackerUrl(u)) {
        val label =
          when {
            u.contains(".m3u8", true) -> "Auto (HLS)"
            u.contains(".webm", true) -> "WebM"
            else -> "MP4"
          }
        candidates.add(QualityVariant(label, u))
      }
    }

    val distinct = candidates.distinctBy { it.url }
    val best = distinct.firstOrNull()
    return if (best != null) {
      item.copy(uri = best.url, qualityLabel = best.label, qualities = distinct.take(4))
    } else {
      item
    }
  }

  private fun fetchHtml(url: String, client: OkHttpClient): String? {
    return runCatching {
      client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
        if (!resp.isSuccessful) null else resp.body?.string()
      }
    }.getOrNull()
  }

  fun extractFromHtml(
    pageUrl: String,
    html: String,
    manifest: PluginManifest,
    config: WebsiteScraperConfig
  ): List<PlexoMediaItem> {
    val results = mutableListOf<PlexoMediaItem>()
    val host = Uri.parse(pageUrl).host.orEmpty().ifBlank { manifest.name }
    val pageThumb = ogImageRegex.find(html)?.groupValues?.getOrNull(1)?.let { resolveRelativeUrl(pageUrl, decodeHtmlEntities(it)) }
    val pageTitle =
      ogTitleRegex.find(html)?.groupValues?.getOrNull(1)
        ?: htmlTitleRegex.find(html)?.groupValues?.getOrNull(1)?.replace(Regex("\\s+"), " ")?.trim()
        ?: manifest.name

    // 1. JSON-LD VideoObject extraction
    jsonLdRegex.findAll(html).forEachIndexed { idx, match ->
      val rawJson = match.groupValues[1].trim()
      parseJsonLdObjects(rawJson, pageUrl, manifest, host, pageThumb, idx, results)
    }

    // 2. Direct OpenGraph / <video> / MP4 / M3U8 stream links
    val customRegex =
      config.streamRegexOverride
        .takeIf { it.isNotBlank() }
        ?.let { runCatching { Regex(it, RegexOption.IGNORE_CASE) }.getOrNull() }
        ?: defaultStreamRegex

    val directUrls = linkedSetOf<String>()
    ogVideoRegex.findAll(html).forEach { m ->
      directUrls.add(resolveRelativeUrl(pageUrl, decodeHtmlEntities(m.groupValues[1])))
    }
    videoTagRegex.findAll(html).forEach { m ->
      val resolved = resolveRelativeUrl(pageUrl, decodeHtmlEntities(m.groupValues[1]))
      if (resolved.contains(".mp4", true) || resolved.contains(".m3u8", true) || resolved.contains(".webm", true)) {
        directUrls.add(resolved)
      }
    }
    customRegex.findAll(html).forEach { m ->
      directUrls.add(decodeHtmlEntities(m.value))
    }

    directUrls
      .filter { it.startsWith("http") && !AdAndPopupBlocker.isAdOrTrackerUrl(it) }
      .take(15)
      .forEachIndexed { idx, streamUrl ->
        val niceName =
          runCatching {
            val seg = Uri.parse(streamUrl).lastPathSegment?.substringBeforeLast('.').orEmpty()
            URLDecoder.decode(seg, "UTF-8").replace('_', ' ').replace('-', ' ').trim()
          }.getOrDefault("")
        val title =
          if (idx == 0 && pageTitle.isNotBlank() && niceName.length < 4) decodeHtmlEntities(pageTitle)
          else niceName.ifBlank { "${decodeHtmlEntities(pageTitle)} #${idx + 1}" }

        results.add(
          PlexoMediaItem(
            id = "${manifest.id}_dir_${streamUrl.hashCode()}",
            uri = AdAndPopupBlocker.stripTrackingParams(streamUrl),
            title = title,
            creator = host,
            kind = MediaKind.VIDEO,
            durationMs = 0L,
            thumbnailPath = pageThumb,
            isLocalFile = false,
            sourceLabel = manifest.name,
            qualityLabel = if (streamUrl.contains(".m3u8", true)) "HLS" else "Stream",
            pluginId = manifest.id,
            category = manifest.categoryTag
          )
        )
      }

    // 3. Linked video pages matching optional filter or video keywords
    val linkFilter = config.itemLinkFilter.trim()
    anchorRegex.findAll(html).forEach { match ->
      if (results.size >= 24) return@forEach
      val rawHref = decodeHtmlEntities(match.groupValues[1].trim())
      val resolvedHref = resolveRelativeUrl(pageUrl, rawHref)
      if (!resolvedHref.startsWith("http") || resolvedHref == pageUrl) return@forEach
      if (AdAndPopupBlocker.isAdOrTrackerUrl(resolvedHref)) return@forEach

      val linkText = decodeHtmlEntities(match.groupValues[2].replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim())
      val matchesFilter =
        if (linkFilter.isNotBlank()) {
          resolvedHref.contains(linkFilter, ignoreCase = true) || linkText.contains(linkFilter, ignoreCase = true)
        } else {
          resolvedHref.contains("/watch", true) ||
            resolvedHref.contains("/video", true) ||
            resolvedHref.contains("/w/", true) ||
            resolvedHref.contains("/details/", true) ||
            resolvedHref.contains("/episode", true)
        }

      if (matchesFilter && linkText.length >= 4 && Uri.parse(resolvedHref).host?.equals(host, ignoreCase = true) == true) {
        results.add(
          PlexoMediaItem(
            id = "${manifest.id}_pg_${resolvedHref.hashCode()}",
            uri = "webpage://$resolvedHref",
            title = linkText.take(100),
            creator = host,
            kind = MediaKind.VIDEO,
            durationMs = 0L,
            thumbnailPath = pageThumb,
            isLocalFile = false,
            sourceLabel = manifest.name,
            qualityLabel = "Web Page",
            pluginId = manifest.id,
            category = manifest.categoryTag
          )
        )
      }
    }

    return results.distinctBy { it.uri }
  }

  private fun parseJsonLdObjects(
    rawJson: String,
    pageUrl: String,
    manifest: PluginManifest,
    host: String,
    fallbackThumb: String?,
    idx: Int,
    out: MutableList<PlexoMediaItem>
  ) {
    runCatching {
      if (rawJson.startsWith("[")) {
        val arr = JSONArray(rawJson)
        for (i in 0 until arr.length()) {
          arr.optJSONObject(i)?.let { inspectJsonLdObject(it, pageUrl, manifest, host, fallbackThumb, idx * 10 + i, out) }
        }
      } else {
        val obj = JSONObject(rawJson)
        inspectJsonLdObject(obj, pageUrl, manifest, host, fallbackThumb, idx, out)
      }
    }
  }

  private fun inspectJsonLdObject(
    obj: JSONObject,
    pageUrl: String,
    manifest: PluginManifest,
    host: String,
    fallbackThumb: String?,
    idx: Int,
    out: MutableList<PlexoMediaItem>
  ) {
    val graph = obj.optJSONArray("@graph")
    if (graph != null) {
      for (i in 0 until graph.length()) {
        graph.optJSONObject(i)?.let { inspectJsonLdObject(it, pageUrl, manifest, host, fallbackThumb, idx + i, out) }
      }
    }
    val type = obj.optString("@type")
    if (!type.contains("Video", ignoreCase = true)) return

    val contentUrl = obj.optString("contentUrl").ifBlank { obj.optString("embedUrl") }
    if (!contentUrl.startsWith("http") || AdAndPopupBlocker.isAdOrTrackerUrl(contentUrl)) return

    val title = decodeHtmlEntities(obj.optString("name").ifBlank { "${manifest.name} Video #${idx + 1}" })
    val thumb =
      when (val t = obj.opt("thumbnailUrl")) {
        is String -> t.takeIf { it.startsWith("http") }
        is JSONArray -> t.optString(0).takeIf { it.startsWith("http") }
        else -> null
      } ?: fallbackThumb
    val creator =
      obj.optJSONObject("author")?.optString("name")?.ifBlank { null } ?: host

    out.add(
      PlexoMediaItem(
        id = "${manifest.id}_ld_${contentUrl.hashCode()}",
        uri = AdAndPopupBlocker.stripTrackingParams(resolveRelativeUrl(pageUrl, contentUrl)),
        title = title,
        creator = creator,
        kind = MediaKind.VIDEO,
        durationMs = 0L,
        thumbnailPath = thumb,
        isLocalFile = false,
        sourceLabel = manifest.name,
        qualityLabel = if (contentUrl.contains(".m3u8", true)) "HLS" else "Video",
        pluginId = manifest.id,
        category = manifest.categoryTag
      )
    )
  }

  private fun resolveRelativeUrl(base: String, ref: String): String {
    val clean = ref.trim()
    if (clean.isBlank()) return ""
    if (clean.startsWith("http://") || clean.startsWith("https://")) return clean
    if (clean.startsWith("//")) return "https:$clean"
    return runCatching {
      java.net.URI(base).resolve(clean).toString()
    }.getOrDefault(clean)
  }

  private fun decodeHtmlEntities(input: String): String =
    input
      .replace("&amp;", "&")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
}
