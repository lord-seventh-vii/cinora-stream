package com.example.plugins

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.example.player.MediaKind
import com.example.player.PlexoMediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.StringReader
import java.util.concurrent.TimeUnit

class PluginSandboxEngine(context: Context) {

  private val jsEngine = JsPluginEngine(context.applicationContext)


  private val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    prettyPrint = true
    encodeDefaults = true
  }

  fun encodeManifestJson(manifest: PluginManifest): String =
    json.encodeToString(manifest)

  private val baseClient =
    OkHttpClient.Builder()
      .connectTimeout(12, TimeUnit.SECONDS)
      .readTimeout(15, TimeUnit.SECONDS)
      .followRedirects(true)
      .addInterceptor { chain ->
        val original = chain.request()
        val rawUrl = original.url.toString()

        if (AdAndPopupBlocker.isAdOrTrackerUrl(rawUrl)) {
          return@addInterceptor Response.Builder()
            .request(original)
            .protocol(okhttp3.Protocol.HTTP_1_1)
            .code(204)
            .message("Blocked by Cinora Ad Blocker")
            .body("".toResponseBody())
            .build()
        }

        val cleanUrl = AdAndPopupBlocker.stripTrackingParams(rawUrl)
        val cleanRequest =
          original
            .newBuilder()
            .url(cleanUrl)
            .header("User-Agent", "CinoraAndroid/1.0 (OpenVideoPlayer)")
            .build()
        chain.proceed(cleanRequest)
      }
      .build()

  private val fastFeedClient =
    baseClient.newBuilder()
      .connectTimeout(3200, TimeUnit.MILLISECONDS)
      .readTimeout(4500, TimeUnit.MILLISECONDS)
      .callTimeout(6, TimeUnit.SECONDS)
      .build()

  private val fastResolveClient =
    baseClient.newBuilder()
      .connectTimeout(3800, TimeUnit.MILLISECONDS)
      .readTimeout(5, TimeUnit.SECONDS)
      .callTimeout(7, TimeUnit.SECONDS)
      .build()

  fun parseRawManifestJson(rawJson: String): Result<PluginManifest> =
    runCatching {
      val trimmed = rawJson.trim()
      require(trimmed.startsWith("{")) { "Paste valid plugin JSON starting with {" }
      val decoded = json.decodeFromString<PluginManifest>(trimmed)
      val inferredDomains =
        if (decoded.allowedDomains.isNotEmpty()) decoded.allowedDomains
        else {
          val fromSource = Uri.parse(decoded.sourceUrl).host?.lowercase()
          val fromEndpoint = decoded.endpoints.homeFeedUrl?.let { Uri.parse(it).host?.lowercase() }
          listOfNotNull(fromSource, fromEndpoint).distinct()
        }
      require(inferredDomains.isNotEmpty()) { "Plugin manifest must specify at least one allowed domain" }
      decoded.copy(allowedDomains = inferredDomains)
    }

  suspend fun fetchManifestFromUrl(rawUrl: String): Result<PluginManifest> =
    withContext(Dispatchers.IO) {
      runCatching {
        val trimmed = rawUrl.trim()
        val parsed = Uri.parse(trimmed)
        require(parsed.scheme == "https" || parsed.scheme == "http") {
          "Plugin URL must start with https:// or http://"
        }
        val host = parsed.host?.lowercase().orEmpty()
        require(host.isNotBlank()) { "Invalid plugin URL host" }

        if (AdAndPopupBlocker.isAdOrTrackerUrl(trimmed)) {
          throw IOException("Blocked by Cinora Ad & Tracker Blocker")
        }

        val cleanTarget = AdAndPopupBlocker.stripTrackingParams(trimmed)
        var fetchedBody = ""
        runCatching {
          baseClient.newCall(Request.Builder().url(cleanTarget).build()).execute().use { response ->
            if (response.isSuccessful) {
              fetchedBody = response.body?.string().orEmpty()
            }
          }
        }

        // 1. Try Plexo JSON manifest
        if (fetchedBody.trimStart().startsWith("{")) {
          val jsonManifest =
            runCatching {
              val decoded = json.decodeFromString<PluginManifest>(fetchedBody)
              val domains =
                if (decoded.allowedDomains.isEmpty()) listOf(host) else decoded.allowedDomains
              decoded.copy(sourceUrl = trimmed, allowedDomains = domains)
            }.getOrNull()
          if (jsonManifest != null) return@runCatching jsonManifest
        }

        // 1b. Try JavaScript site plugin (.js with @name / getStream)
        if ((trimmed.substringBefore("?").endsWith(".js", ignoreCase = true) ||
            fetchedBody.contains("// @name")) &&
          fetchedBody.contains("getStream")
        ) {
          return@runCatching JsPluginEngine.manifestFromScript(cleanTarget, fetchedBody)
        }

        // 2. Try RSS / Atom Media Video Feed XML
        if (fetchedBody.contains("<rss", ignoreCase = true) ||
          fetchedBody.contains("<feed", ignoreCase = true) ||
          fetchedBody.contains("<enclosure", ignoreCase = true) ||
          fetchedBody.contains("<media:content", ignoreCase = true)
        ) {
          val rssManifest = detectRssManifest(cleanTarget, host, fetchedBody)
          if (rssManifest != null) return@runCatching rssManifest
        }

        // 3. Auto-detect YouTube URLs / Channels
        if (host.contains("youtube.com") || host.contains("youtu.be")) {
          return@runCatching StarterPluginsDirectory.createYouTubeManifest()
        }

        // 4. Auto-detect PeerTube instances (e.g. https://tilvids.com or https://framatube.org)
        val configUrl = "https://$host/api/v1/config"
        val ptManifest =
          runCatching {
            baseClient.newCall(Request.Builder().url(configUrl).build()).execute().use { resp ->
              if (!resp.isSuccessful) return@use null
              val body = resp.body?.string().orEmpty()
              val obj = JSONObject(body)
              val instanceName = obj.optJSONObject("instance")?.optString("name").orEmpty()
              if (instanceName.isNotBlank() || obj.has("serverVersion")) {
                val safeId = "org.plexo.peertube.${host.replace(Regex("[^a-z0-9]"), "_")}"
                StarterPluginsDirectory.createPeerTubeManifest(
                  id = safeId,
                  name = instanceName.ifBlank { host },
                  host = host,
                  description = "Auto-connected PeerTube addon for $host"
                )
              } else {
                null
              }
            }
          }.getOrNull()

        if (ptManifest != null) return@runCatching ptManifest

        // 4. Fallback: Auto-build a Custom Website Addon if the URL serves an HTML web page
        if (fetchedBody.contains("<html", ignoreCase = true) ||
          fetchedBody.contains("<video", ignoreCase = true) ||
          fetchedBody.contains("og:video", ignoreCase = true) ||
          fetchedBody.contains("<body", ignoreCase = true)
        ) {
          val pageTitle =
            Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
              .find(fetchedBody)
              ?.groupValues
              ?.getOrNull(1)
              ?.replace(Regex("\\s+"), " ")
              ?.trim()
              ?.take(36)
              ?.ifBlank { host }
              ?: host
          return@runCatching WebsitePluginEngine.buildWebsiteManifest(
            name = pageTitle,
            websiteUrl = cleanTarget,
            searchUrlTemplate = null,
            itemLinkFilter = null,
            streamRegexOverride = null
          )
        }

        throw IOException("Could not detect a Cinora JSON plugin, RSS video feed, PeerTube site, or HTML webpage at $host")
      }
    }

  suspend fun testWebsitePluginExtraction(manifest: PluginManifest): Result<List<PlexoMediaItem>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val items =
          WebsitePluginEngine.fetchWebsiteFeed(
            manifest = manifest,
            approvedDomains = manifest.allowedDomains,
            query = null,
            client = baseClient
          )
        items
      }
    }

  /**
   * Home feed from every enabled add-on, mixed one-by-one so sources alternate.
   * [page] 1 is the front page; higher pages keep the feed going. Script add-ons page natively;
   * the others rotate through topics so each page brings fresh videos.
   */
  suspend fun fetchHomeFeed(plugins: List<InstalledPlugin>, page: Int = 1): List<PlexoMediaItem> =
    fetchHomeFeedGrouped(plugins, page).let { interleaveBySource(it) }

  suspend fun fetchHomeFeedGrouped(
    plugins: List<InstalledPlugin>,
    page: Int = 1
  ): List<List<PlexoMediaItem>> =
    coroutineScope {
      val topic: String? = if (page > 1) FEED_TOPICS[(page - 2) % FEED_TOPICS.size] else null
      plugins
        .filter { it.enabled && PluginCapability.HOME_FEED in it.approvedCapabilities }
        .map { plugin ->
          async(Dispatchers.IO) {
            runCatching {
              when (plugin.manifest.engineType) {
                PluginEngineType.PEERTUBE -> loadPeerTubeFeed(plugin, query = topic)
                PluginEngineType.YOUTUBE ->
                  if (page > 1 && (plugin.isGoogleSignedIn || YouTubePluginEngine.hasGoogleYouTubeSession())) {
                    // Signed in: only the account's own YouTube home feed, never topic searches.
                    YouTubePluginEngine.fetchPersonalizedMore(plugin, fastFeedClient)
                  } else {
                    YouTubePluginEngine.fetchYouTubeFeed(plugin, query = topic, fastFeedClient)
                  }
                PluginEngineType.NASA_PUBLIC -> loadNasaFeed(plugin, query = topic)
                PluginEngineType.ARCHIVE_ORG -> loadArchiveOrgFeed(plugin, query = topic)
                PluginEngineType.WIKIMEDIA_COMMONS -> loadWikimediaFeed(plugin, query = topic)
                PluginEngineType.RSS_MEDIA -> loadRssFeed(plugin, query = topic)
                PluginEngineType.WEBSITE_HTML ->
                  WebsitePluginEngine.fetchWebsiteFeed(plugin.manifest, plugin.approvedDomains, query = topic, fastFeedClient)
                PluginEngineType.STANDARD_MANIFEST -> loadCatalogAndRemoteFeed(plugin, query = topic)
                PluginEngineType.JS_PLUGIN -> jsEngine.home(plugin, page)
                PluginEngineType.STREMIO, PluginEngineType.NUVIO, PluginEngineType.GRAYJAY -> emptyList()
              }
            }.getOrDefault(emptyList())
          }
        }
        .awaitAll()
    }

  private val searchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  /** Search a single add-on (blocking). */
  fun searchOne(plugin: InstalledPlugin, query: String, page: Int = 1): List<PlexoMediaItem> =
    runCatching {
      when (plugin.manifest.engineType) {
        PluginEngineType.PEERTUBE -> loadPeerTubeFeed(plugin, query = query)
        PluginEngineType.YOUTUBE -> YouTubePluginEngine.fetchYouTubeFeed(plugin, query = query, fastFeedClient)
        PluginEngineType.NASA_PUBLIC -> loadNasaFeed(plugin, query = query)
        PluginEngineType.ARCHIVE_ORG -> loadArchiveOrgFeed(plugin, query = query)
        PluginEngineType.WIKIMEDIA_COMMONS -> loadWikimediaFeed(plugin, query = query)
        PluginEngineType.RSS_MEDIA -> loadRssFeed(plugin, query = query)
        PluginEngineType.WEBSITE_HTML ->
          WebsitePluginEngine.fetchWebsiteFeed(plugin.manifest, plugin.approvedDomains, query = query, fastFeedClient)
        PluginEngineType.STANDARD_MANIFEST -> loadCatalogAndRemoteFeed(plugin, query = query)
        PluginEngineType.JS_PLUGIN -> jsEngine.search(plugin, query, page)
        PluginEngineType.STREMIO, PluginEngineType.NUVIO, PluginEngineType.GRAYJAY -> emptyList()
      }
    }.getOrDefault(emptyList())

  /** Per-add-on problems of the script add-ons (for the Plugins tab). */
  val scriptErrors get() = jsEngine.errors

  /**
   * Searches every enabled add-on at once and emits each add-on's results the moment they
   * arrive, so the first results show up in a second or two. Slow add-ons are dropped after
   * [timeoutMs] instead of holding everything up.
   */
  fun searchStream(
    plugins: List<InstalledPlugin>,
    query: String,
    timeoutMs: Long = 7000
  ): Flow<List<PlexoMediaItem>> = channelFlow {
    val clean = query.trim()
    if (clean.isBlank()) return@channelFlow
    plugins
      .filter { it.enabled && PluginCapability.SEARCH in it.approvedCapabilities }
      .forEach { plugin ->
        launch {
          val job = searchScope.async { searchOne(plugin, clean) }
          // Script add-ons may need a moment to pass a site's security check the first time.
          val slow = plugin.manifest.engineType == PluginEngineType.JS_PLUGIN
          val limit = if (slow) maxOf(timeoutMs, 30_000) else timeoutMs
          val res = withTimeoutOrNull(limit) { job.await() }
          if (res == null) job.cancel()
          if (!res.isNullOrEmpty()) send(res)
        }
      }
  }

  /** New videos from the signed-in Google account's subscriptions (empty when not signed in). */
  suspend fun fetchGoogleSubscriptionFeed(plugins: List<InstalledPlugin>): List<PlexoMediaItem> =
    withContext(Dispatchers.IO) {
      val yt = plugins.firstOrNull { it.manifest.engineType == PluginEngineType.YOUTUBE && it.enabled }
        ?: return@withContext emptyList()
      YouTubePluginEngine.fetchSubscriptionFeed(yt, fastFeedClient)
    }

  /** The signed-in account's subscribed channels (read only). */
  suspend fun fetchGoogleAccountChannels(plugins: List<InstalledPlugin>): List<YouTubePluginEngine.AccountChannel> =
    withContext(Dispatchers.IO) {
      val yt = plugins.firstOrNull { it.manifest.engineType == PluginEngineType.YOUTUBE && it.enabled }
        ?: return@withContext emptyList()
      YouTubePluginEngine.fetchAccountChannels(yt, fastFeedClient)
    }

  /** The signed-in account's own playlists and Watch later (read only). */
  suspend fun fetchGoogleAccountPlaylists(plugins: List<InstalledPlugin>): List<YouTubePluginEngine.AccountPlaylist> =
    withContext(Dispatchers.IO) {
      val yt = plugins.firstOrNull { it.manifest.engineType == PluginEngineType.YOUTUBE && it.enabled }
        ?: return@withContext emptyList()
      YouTubePluginEngine.fetchAccountPlaylists(yt, fastFeedClient)
    }

  /** Next batch of Shorts: YouTube's own feed first, a "#shorts" search if that comes back empty. */
  private fun ytManifest(plugins: List<InstalledPlugin>): PluginManifest? =
    plugins.firstOrNull { it.manifest.engineType == PluginEngineType.YOUTUBE }?.manifest

  /** Opens a YouTube channel by address, or by name when the address is not known. */
  suspend fun ytOpenChannel(name: String, url: String?): com.example.player.ChannelHeader? =
    withContext(Dispatchers.IO) {
      val address =
        url?.takeIf { it.contains("youtube.com/") } ?: NewPipeYouTubeBridge.findChannelUrl(name, fastResolveClient)
        ?: return@withContext null
      NewPipeYouTubeBridge.openChannel(address, fastResolveClient)
    }

  /** Playlists found by a YouTube search (Binge Buddy looks for the uploader's own series playlist). */
  suspend fun ytPlaylistSearch(query: String) =
    withContext(Dispatchers.IO) { NewPipeYouTubeBridge.studyPlaylists(query, fastResolveClient) }

  /** A channel's own playlists (by its link, or found by its name). */
  suspend fun ytChannelPlaylists(name: String, url: String?) =
    withContext(Dispatchers.IO) {
      val address = url?.takeIf { it.contains("youtube.com/") } ?: NewPipeYouTubeBridge.findChannelUrl(name, fastResolveClient)
      if (address == null) emptyList() else NewPipeYouTubeBridge.channelPlaylistsOf(address, fastResolveClient)
    }

  /** More YouTube results for a search or topic (endless lists). */
  suspend fun ytSearchMore(plugins: List<InstalledPlugin>, query: String) =
    withContext(Dispatchers.IO) {
      val m = ytManifest(plugins) ?: return@withContext emptyList<PlexoMediaItem>()
      NewPipeYouTubeBridge.searchMore(query, m, fastResolveClient)
    }

  /** The next page of a Home topic's own search. */
  suspend fun ytPagerNext(plugins: List<InstalledPlugin>, pager: NewPipeYouTubeBridge.SearchPager) =
    withContext(Dispatchers.IO) {
      val m = ytManifest(plugins) ?: return@withContext emptyList<PlexoMediaItem>()
      pager.next(m, fastResolveClient)
    }

  suspend fun ytFindChannelUrl(name: String): String? =
    withContext(Dispatchers.IO) { NewPipeYouTubeBridge.findChannelUrl(name, fastResolveClient) }

  suspend fun ytSubscriptionChannel(plugins: List<InstalledPlugin>, url: String) =
    withContext(Dispatchers.IO) {
      val m = ytManifest(plugins) ?: return@withContext null
      NewPipeYouTubeBridge.subscriptionChannel(url, m, fastResolveClient)
    }

  suspend fun ytSubscriptionMore(plugins: List<InstalledPlugin>, url: String, name: String) =
    withContext(Dispatchers.IO) {
      val m = ytManifest(plugins) ?: return@withContext emptyList<PlexoMediaItem>()
      NewPipeYouTubeBridge.subscriptionMore(url, name, m, fastResolveClient)
    }

  suspend fun ytChannelTab(plugins: List<InstalledPlugin>, index: Int, more: Boolean) =
    withContext(Dispatchers.IO) {
      val m = ytManifest(plugins) ?: return@withContext (emptyList<PlexoMediaItem>() to emptyList<com.example.player.ChannelPlaylist>())
      NewPipeYouTubeBridge.channelTabItems(index, more, m, fastResolveClient)
    }

  private fun ytPlugin(plugins: List<InstalledPlugin>) =
    plugins.firstOrNull { it.manifest.engineType == PluginEngineType.YOUTUBE }

  suspend fun ytChannelSorts(channelId: String) =
    withContext(Dispatchers.IO) { runCatching { YouTubePluginEngine.channelVideoSorts(channelId) }.getOrDefault(emptyList()) }

  suspend fun ytChannelByToken(plugins: List<InstalledPlugin>, token: String, channelName: String) =
    withContext(Dispatchers.IO) {
      val yt = ytPlugin(plugins) ?: return@withContext (emptyList<PlexoMediaItem>() to null)
      runCatching { YouTubePluginEngine.channelVideosByToken(yt, token, channelName) }.getOrDefault(emptyList<PlexoMediaItem>() to null)
    }

  suspend fun ytChannelSearch(plugins: List<InstalledPlugin>, channelId: String, query: String, channelName: String) =
    withContext(Dispatchers.IO) {
      val yt = ytPlugin(plugins) ?: return@withContext emptyList<PlexoMediaItem>()
      runCatching { YouTubePluginEngine.searchInChannel(yt, channelId, query, channelName) }.getOrDefault(emptyList())
    }

  suspend fun ytChannelCourses(channelId: String) =
    withContext(Dispatchers.IO) { runCatching { YouTubePluginEngine.channelCourses(channelId) }.getOrDefault(emptyList()) }

  suspend fun ytChannelPosts(channelId: String) =
    withContext(Dispatchers.IO) { runCatching { YouTubePluginEngine.channelPosts(channelId) }.getOrDefault(emptyList()) }

  suspend fun ytPlaylist(plugins: List<InstalledPlugin>, url: String): List<PlexoMediaItem> =
    withContext(Dispatchers.IO) {
      val m = ytManifest(plugins) ?: return@withContext emptyList()
      NewPipeYouTubeBridge.playlistItems(url, m, fastResolveClient)
    }

  /** Videos for a home topic chip: YouTube's own chip when there is a token, a search otherwise. */
  suspend fun fetchChipVideos(plugins: List<InstalledPlugin>, label: String, token: String?): List<PlexoMediaItem> =
    withContext(Dispatchers.IO) {
      val yt = plugins.firstOrNull { it.manifest.engineType == PluginEngineType.YOUTUBE && it.enabled }
        ?: return@withContext emptyList()
      val viaChip =
        if (token != null) runCatching { YouTubePluginEngine.fetchChipVideos(yt, fastFeedClient, token) }.getOrDefault(emptyList())
        else emptyList()
      viaChip.ifEmpty { searchOne(yt, label).filter { it.kind != MediaKind.SHORT } }
    }

  suspend fun fetchShorts(
    plugins: List<InstalledPlugin>,
    restart: Boolean,
    page: Int,
    query: String? = null
  ): List<PlexoMediaItem> =
    withContext(Dispatchers.IO) {
      val yt = plugins.firstOrNull { it.manifest.engineType == PluginEngineType.YOUTUBE && it.enabled }
        ?: return@withContext emptyList()
      if (!query.isNullOrBlank()) {
        // Searching Shorts: a few differently-worded searches keep the list going.
        val forms = listOf("$query #shorts", "$query shorts", "$query short video", "best $query #shorts", "$query #shortsfeed", "$query viral shorts")
        if (page >= forms.size) return@withContext emptyList()
        return@withContext searchOne(yt, forms[page]).filter { it.kind == MediaKind.SHORT }
      }
      val feed = runCatching { YouTubePluginEngine.fetchShortsFeed(yt, restart) }.getOrDefault(emptyList())
      if (feed.isNotEmpty()) return@withContext feed
      val topic = SHORTS_TOPICS[page % SHORTS_TOPICS.size]
      searchOne(yt, "#shorts $topic").filter { it.kind == MediaKind.SHORT }
    }

  suspend fun searchAcrossPlugins(
    plugins: List<InstalledPlugin>,
    query: String
  ): List<PlexoMediaItem> =
    interleaveBySource(searchStream(plugins, query).toList())

  /** Videos of a channel / actor: the site's own page when known, else a name search there. */
  suspend fun fetchChannelItems(
    plugins: List<InstalledPlugin>,
    pluginId: String?,
    name: String,
    url: String?,
    page: Int
  ): List<PlexoMediaItem> =
    withContext(Dispatchers.IO) {
      val owner = plugins.firstOrNull { it.manifest.id == pluginId }
      when {
        owner == null -> emptyList()
        url != null && owner.manifest.engineType == PluginEngineType.JS_PLUGIN ->
          jsEngine.browse(owner, url, page).ifEmpty { if (page == 1) jsEngine.search(owner, name, 1) else emptyList() }
        else -> if (page == 1) searchOne(owner, name) else emptyList()
      }
    }

  /** Keywords from a title, for finding similar videos on every add-on. */
  fun keywordsOf(title: String, page: Int = 0): String {
    val words =
      title
        .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
        .split(Regex("\\s+"))
        .filter { it.length >= 3 && it.lowercase() !in STOP_WORDS }
        .distinct()
    if (words.isEmpty()) return ""
    return words.drop((page * 2) % words.size).take(2).joinToString(" ")
  }

  suspend fun resolvePlayableItem(
    item: PlexoMediaItem,
    plugins: List<InstalledPlugin>
  ): PlexoMediaItem =
    withContext(Dispatchers.IO) {
      val owner = plugins.firstOrNull { it.manifest.id == item.pluginId }
      val resolved =
        when {
          item.uri.startsWith("peertube://") -> resolvePeerTubeVideo(item, plugins)
          item.uri.startsWith("youtube://") -> YouTubePluginEngine.resolveYouTubeVideo(item, plugins, fastResolveClient)
          item.uri.startsWith("nasa://") -> resolveNasaVideo(item, plugins)
          item.uri.startsWith("archive://") -> resolveArchiveVideo(item, plugins)
          item.uri.startsWith("webpage://") -> WebsitePluginEngine.resolveWebPageStream(item, plugins, fastResolveClient)
          item.uri.startsWith("jsplugin://") ->
            if (owner != null) jsEngine.resolve(item, owner) ?: item else item
          else -> item
        }
      applyDefaultQuality(resolved, owner?.defaultQuality ?: "Auto")
    }

  internal fun applyDefaultQuality(
    item: PlexoMediaItem,
    preferredQuality: String
  ): PlexoMediaItem {
    if (item.qualities.isEmpty() || preferredQuality.equals("Auto", ignoreCase = true)) {
      return item
    }
    val targetRes = Regex("""(\d{3,4})""").find(preferredQuality)?.groupValues?.getOrNull(1)?.toIntOrNull()
      ?: return item
    val ranked =
      item.qualities.mapNotNull { variant ->
        val res = Regex("""(\d{3,4})""").find(variant.label)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (res != null) variant to res else null
      }
    val chosen =
      ranked.firstOrNull { it.second == targetRes }?.first
        ?: ranked.filter { it.second <= targetRes }.maxByOrNull { it.second }?.first
        ?: ranked.minByOrNull { kotlin.math.abs(it.second - targetRes) }?.first
        ?: return item
    return item.copy(uri = chosen.url, audioUri = chosen.audioUrl, qualityLabel = chosen.label)
  }

  suspend fun loadVideoDetails(
    item: PlexoMediaItem,
    plugins: List<InstalledPlugin>
  ): VideoDetailsBundle =
    coroutineScope {
      val owner = plugins.firstOrNull { it.manifest.id == item.pluginId && it.enabled }
      val pageUrl = item.sourcePageUrl?.takeIf { it.startsWith("http") } ?: item.uri.removePrefix("jsplugin://")
      val isJs = owner?.manifest?.engineType == PluginEngineType.JS_PLUGIN && pageUrl.startsWith("http")

      val relatedDef =
        async(Dispatchers.IO) {
          val ownRelated =
            when {
              owner?.manifest?.engineType == PluginEngineType.YOUTUBE &&
                PluginCapability.RELATED_VIDEOS in owner.approvedCapabilities ->
                runCatching { YouTubePluginEngine.fetchRelatedVideos(item, owner.manifest, fastResolveClient) }
                  .getOrDefault(emptyList())
              isJs && PluginCapability.RELATED_VIDEOS in owner.approvedCapabilities ->
                jsEngine.related(owner, pageUrl, 1)
              else -> emptyList()
            }
          val kw = keywordsOf(item.title).ifBlank { "popular" }
          val others = searchStream(plugins, kw, 6000).toList()
          interleaveBySource(listOf(ownRelated) + others)
            .filter { it.id != item.id }
            .distinctBy { it.id }
        }

      val commentsDef =
        async(Dispatchers.IO) {
          when {
            owner != null && owner.manifest.engineType == PluginEngineType.YOUTUBE &&
              PluginCapability.COMMENTS in owner.approvedCapabilities ->
              YouTubePluginEngine.fetchComments(item, fastResolveClient)
            owner != null && owner.manifest.engineType == PluginEngineType.PEERTUBE &&
              PluginCapability.COMMENTS in owner.approvedCapabilities ->
              fetchPeerTubeComments(item, owner)
            isJs && PluginCapability.COMMENTS in owner.approvedCapabilities ->
              jsEngine.comments(owner, pageUrl, 1).ifEmpty { item.comments }
            owner == null || PluginCapability.COMMENTS in owner.approvedCapabilities ->
              item.comments
            else -> emptyList()
          }
        }

      val subsDef =
        async(Dispatchers.IO) {
          if (item.subtitles.isNotEmpty() || !isJs) item.subtitles
          else if (PluginCapability.SUBTITLES in owner.approvedCapabilities) jsEngine.subtitles(owner, pageUrl)
          else emptyList()
        }

      val chapsDef =
        async(Dispatchers.IO) {
          if (item.chapters.isNotEmpty() || !isJs) item.chapters
          else jsEngine.chapters(owner, pageUrl)
        }

      val sponsorDef =
        async(Dispatchers.IO) {
          when {
            item.sponsorSegments.isNotEmpty() &&
              (owner == null || PluginCapability.SKIP_SEGMENTS in owner.approvedCapabilities) ->
              item.sponsorSegments
            owner?.manifest?.engineType == PluginEngineType.YOUTUBE ->
              YouTubePluginEngine.fetchSponsorBlockSegmentsForItem(item, owner, fastResolveClient)
            else -> emptyList()
          }
        }

      VideoDetailsBundle(
        relatedItems = relatedDef.await(),
        comments = commentsDef.await(),
        chapters = chapsDef.await(),
        qualities = item.qualities,
        subtitles = subsDef.await(),
        sponsorSegments = sponsorDef.await(),
        activePluginName = owner?.manifest?.name ?: item.sourceLabel
      )
    }

  suspend fun fetchCommentReplies(
    item: PlexoMediaItem,
    repliesKey: String,
    page: Int,
    plugins: List<InstalledPlugin>
  ): List<VideoComment> =
    withContext(Dispatchers.IO) {
      val owner = plugins.firstOrNull { it.manifest.id == item.pluginId && it.enabled } ?: return@withContext emptyList()
      if (owner.manifest.engineType == PluginEngineType.JS_PLUGIN) {
        jsEngine.replies(owner, repliesKey, page)
      } else emptyList()
    }

  suspend fun openSourceChannelHeader(
    plugin: InstalledPlugin,
    url: String
  ): com.example.player.ChannelHeader? =
    withContext(Dispatchers.IO) {
      if (plugin.manifest.engineType == PluginEngineType.JS_PLUGIN) jsEngine.channelHeader(plugin, url)
      else null
    }

  suspend fun fetchMoreRelated(
    item: PlexoMediaItem,
    existingRelated: List<PlexoMediaItem>,
    page: Int,
    plugins: List<InstalledPlugin>
  ): List<PlexoMediaItem> =
    withContext(Dispatchers.IO) {
      val owner = plugins.firstOrNull { it.manifest.id == item.pluginId && it.enabled }
      val excludedIds = (listOf(item.id) + existingRelated.map { it.id }).toSet()
      val ownPageUrl = item.sourcePageUrl?.takeIf { it.startsWith("http") } ?: item.uri.removePrefix("jsplugin://")
      val ownMore =
        if (owner?.manifest?.engineType == PluginEngineType.JS_PLUGIN &&
          PluginCapability.RELATED_VIDEOS in owner.approvedCapabilities &&
          ownPageUrl.startsWith("http")
        ) {
          jsEngine.related(owner, ownPageUrl, page + 1)
        } else emptyList()

      val kw = keywordsOf(item.title, page).ifBlank { "popular" }
      val rawMore = interleaveBySource(listOf(ownMore) + searchStream(plugins, kw, 6000).toList())

      rawMore.filter { it.id !in excludedIds }.distinctBy { it.id }
    }

  suspend fun findFallbackMirror(
    failedItem: PlexoMediaItem,
    plugins: List<InstalledPlugin>
  ): PlexoMediaItem? =
    withContext(Dispatchers.IO) {
      if (failedItem.uri.startsWith("youtube://") ||
        failedItem.uri.startsWith("jsplugin://") ||
        failedItem.uri.startsWith("peertube://")
      ) {
        val resolved = resolvePlayableItem(failedItem, plugins)
        if (resolved.uri.startsWith("http")) return@withContext resolved
      }
      val candidates =
        searchAcrossPlugins(
          plugins.filter { it.manifest.id != failedItem.pluginId },
          failedItem.title.split(" ").take(3).joinToString(" ")
        )
      val first = candidates.firstOrNull { it.uri.isNotBlank() && it.uri != failedItem.uri }
        ?: return@withContext null
      resolvePlayableItem(first, plugins)
    }

  fun matchExternalLink(rawUrl: String, plugins: List<InstalledPlugin>): PlexoMediaItem? {
    val clean = AdAndPopupBlocker.stripTrackingParams(rawUrl.trim())
    val host = runCatching { Uri.parse(clean).host?.lowercase().orEmpty() }.getOrDefault("")
    val enabledPlugins = plugins.filter { it.enabled }

    val ytVideoId = YouTubePluginEngine.extractYouTubeVideoId(clean)
    if (ytVideoId != null) {
      val ytPlugin = enabledPlugins.firstOrNull { it.manifest.engineType == PluginEngineType.YOUTUBE }
      return PlexoMediaItem(
        id = "${ytPlugin?.manifest?.id ?: "org.plexo.youtube"}_$ytVideoId",
        uri = "youtube://$ytVideoId",
        title = "YouTube Video ($ytVideoId)",
        creator = "YouTube",
        kind = if (clean.contains("/shorts/", ignoreCase = true)) MediaKind.SHORT else MediaKind.VIDEO,
        thumbnailPath = "https://i.ytimg.com/vi/$ytVideoId/hqdefault.jpg",
        isLocalFile = false,
        sourceLabel = ytPlugin?.manifest?.name ?: "YouTube (Ad-Free)",
        qualityLabel = "Auto",
        pluginId = ytPlugin?.manifest?.id ?: "org.plexo.youtube",
        category = "Trending & Video"
      )
    }

    for (plugin in enabledPlugins) {
      val matchedEntry =
        plugin.manifest.catalog.firstOrNull { entry ->
          entry.streamUrl == clean || entry.webUrl == clean
        }
      if (matchedEntry != null) {
        return matchedEntry.toMediaItem(plugin.manifest)
      }

      if (plugin.manifest.engineType == PluginEngineType.PEERTUBE &&
        plugin.approvedDomains.any { host == it.lowercase() || host.endsWith(".${it.lowercase()}") }
      ) {
        val seg = Uri.parse(clean).lastPathSegment
        if (!seg.isNullOrBlank() && (clean.contains("/w/") || clean.contains("/videos/watch/"))) {
          return PlexoMediaItem(
            id = "${plugin.manifest.id}_$seg",
            uri = "peertube://$host/$seg",
            title = "Shared PeerTube Video",
            creator = plugin.manifest.name,
            kind = MediaKind.VIDEO,
            isLocalFile = false,
            sourceLabel = plugin.manifest.name,
            qualityLabel = "Auto",
            pluginId = plugin.manifest.id
          )
        }
      }

      val patternMatch =
        plugin.manifest.urlPatterns.any { pat ->
          val prefix = pat.removeSuffix("*")
          clean.contains(prefix, ignoreCase = true)
        } || plugin.approvedDomains.any { host == it.lowercase() || host.endsWith(".${it.lowercase()}") }

      if (patternMatch && clean.startsWith("http")) {
        return PlexoMediaItem(
          id = "ext_${clean.hashCode()}",
          uri = clean,
          title = Uri.parse(clean).lastPathSegment?.substringBeforeLast('.')?.ifBlank { "Shared Web Stream" }
            ?: "Shared Web Stream",
          creator = plugin.manifest.name,
          kind = MediaKind.VIDEO,
          isLocalFile = false,
          sourceLabel = plugin.manifest.name,
          qualityLabel = "Stream",
          pluginId = plugin.manifest.id
        )
      }
    }

    if (clean.startsWith("http") && !AdAndPopupBlocker.isAdOrTrackerUrl(clean)) {
      return PlexoMediaItem(
        id = "direct_${clean.hashCode()}",
        uri = clean,
        title = Uri.parse(clean).lastPathSegment?.ifBlank { "Direct Web Stream" } ?: "Direct Web Stream",
        creator = host.ifBlank { "Web Link" },
        kind = MediaKind.VIDEO,
        isLocalFile = false,
        sourceLabel = host.ifBlank { "Web Link" },
        qualityLabel = "Stream"
      )
    }
    return null
  }

  private fun loadPeerTubeFeed(plugin: InstalledPlugin, query: String?): List<PlexoMediaItem> {
    val manifest = plugin.manifest
    val endpoint =
      if (query.isNullOrBlank()) manifest.endpoints.homeFeedUrl
      else manifest.endpoints.searchUrlTemplate?.replace("{query}", Uri.encode(query))
    if (endpoint.isNullOrBlank()) return emptyList()
    if (!AdAndPopupBlocker.isDomainAllowed(endpoint, plugin.approvedDomains)) return emptyList()

    val host = Uri.parse(endpoint).host?.lowercase().orEmpty()
    val results = mutableListOf<PlexoMediaItem>()
    runCatching {
      baseClient.newCall(Request.Builder().url(endpoint).build()).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList()
        val root = JSONObject(resp.body?.string().orEmpty())
        val data = root.optJSONArray("data") ?: JSONArray()
        for (i in 0 until data.length()) {
          val v = data.optJSONObject(i) ?: continue
          val uuid = v.optString("uuid").ifBlank { v.optString("shortUUID") }
          if (uuid.isBlank()) continue
          val title = v.optString("name", "PeerTube Video")
          val durationSec = v.optLong("duration", 0L)
          val thumbRel = v.optString("thumbnailPath").ifBlank { v.optString("previewPath") }
          val thumbUrl =
            if (thumbRel.startsWith("http")) thumbRel
            else if (thumbRel.startsWith("/")) "https://$host$thumbRel"
            else null
          val creator =
            v.optJSONObject("channel")?.optString("displayName")
              ?.ifBlank { null }
              ?: v.optJSONObject("account")?.optString("displayName")
              ?: manifest.name
          val category =
            v.optJSONObject("category")?.optString("label")?.ifBlank { null } ?: manifest.categoryTag

          results.add(
            PlexoMediaItem(
              id = "${manifest.id}_$uuid",
              uri = "peertube://$host/$uuid",
              title = title,
              creator = creator,
              kind = if (durationSec in 1L..75L) MediaKind.SHORT else MediaKind.VIDEO,
              durationMs = durationSec * 1000L,
              thumbnailPath = thumbUrl,
              isLocalFile = false,
              sourceLabel = manifest.name,
              qualityLabel = "Auto",
              pluginId = manifest.id,
              category = category
            )
          )
        }
      }
    }
    return results
  }

  private fun resolvePeerTubeVideo(
    item: PlexoMediaItem,
    plugins: List<InstalledPlugin>
  ): PlexoMediaItem {
    val parsed = Uri.parse(item.uri)
    val host = parsed.host.orEmpty()
    val uuid = parsed.pathSegments.lastOrNull().orEmpty()
    if (host.isBlank() || uuid.isBlank()) return item

    val owner = plugins.firstOrNull { it.manifest.id == item.pluginId }
    if (owner != null && !AdAndPopupBlocker.isDomainAllowed("https://$host/", owner.approvedDomains)) {
      return item
    }

    return runCatching {
      val detailUrl = "https://$host/api/v1/videos/$uuid"
      baseClient.newCall(Request.Builder().url(detailUrl).build()).execute().use { resp ->
        if (!resp.isSuccessful) return@use item
        val obj = JSONObject(resp.body?.string().orEmpty())
        val variants = mutableListOf<QualityVariant>()

        val files = obj.optJSONArray("files")
        if (files != null) {
          for (i in 0 until files.length()) {
            val f = files.optJSONObject(i) ?: continue
            val url = f.optString("fileUrl")
            val label = f.optJSONObject("resolution")?.optString("label").orEmpty().ifBlank { "MP4" }
            if (url.startsWith("http")) variants.add(QualityVariant(label, url))
          }
        }

        val playlists = obj.optJSONArray("streamingPlaylists")
        if (playlists != null && playlists.length() > 0) {
          val firstPl = playlists.optJSONObject(0)
          val hlsUrl = firstPl?.optString("playlistUrl").orEmpty()
          if (hlsUrl.startsWith("http")) {
            variants.add(0, QualityVariant("Auto (HLS)", hlsUrl))
          }
          val plFiles = firstPl?.optJSONArray("files")
          if (plFiles != null) {
            for (i in 0 until plFiles.length()) {
              val f = plFiles.optJSONObject(i) ?: continue
              val url = f.optString("fileUrl")
              val label = f.optJSONObject("resolution")?.optString("label").orEmpty().ifBlank { "HD" }
              if (url.startsWith("http")) variants.add(QualityVariant(label, url))
            }
          }
        }

        val distinctVariants = variants.distinctBy { it.label }
        val chosen = distinctVariants.firstOrNull()
        if (chosen != null) {
          item.copy(
            uri = chosen.url,
            qualityLabel = chosen.label,
            qualities = distinctVariants
          )
        } else item
      }
    }.getOrDefault(item)
  }

  private fun fetchPeerTubeComments(
    item: PlexoMediaItem,
    owner: InstalledPlugin
  ): List<VideoComment> {
    val host = owner.approvedDomains.firstOrNull() ?: return emptyList()
    val uuid = item.id.removePrefix("${owner.manifest.id}_")
    if (uuid.isBlank()) return emptyList()

    val list = mutableListOf<VideoComment>()
    runCatching {
      val url = "https://$host/api/v1/videos/$uuid/comment-threads?count=15"
      baseClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList()
        val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("data") ?: JSONArray()
        for (i in 0 until arr.length()) {
          val c = arr.optJSONObject(i) ?: continue
          val id = c.optString("id", "pt_c_$i")
          val text = c.optString("text").replace(Regex("<[^>]*>"), "").trim()
          if (text.isBlank()) continue
          val author = c.optJSONObject("account")?.optString("displayName").orEmpty().ifBlank { "Viewer" }
          val created = c.optString("createdAt").take(10)
          list.add(VideoComment(id = id, author = author, text = text, publishedLabel = created))
        }
      }
    }
    return list
  }

  private fun loadArchiveOrgFeed(plugin: InstalledPlugin, query: String?): List<PlexoMediaItem> {
    val manifest = plugin.manifest
    val endpoint =
      if (query.isNullOrBlank()) manifest.endpoints.homeFeedUrl
      else manifest.endpoints.searchUrlTemplate?.replace("{query}", Uri.encode(query))
    if (endpoint.isNullOrBlank()) return emptyList()
    if (!AdAndPopupBlocker.isDomainAllowed(endpoint, plugin.approvedDomains)) return emptyList()

    val results = mutableListOf<PlexoMediaItem>()
    runCatching {
      baseClient.newCall(Request.Builder().url(endpoint).build()).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList()
        val docs =
          JSONObject(resp.body?.string().orEmpty())
            .optJSONObject("response")
            ?.optJSONArray("docs") ?: JSONArray()
        for (i in 0 until docs.length()) {
          val doc = docs.optJSONObject(i) ?: continue
          val identifier = doc.optString("identifier")
          if (identifier.isBlank()) continue
          val rawTitle = doc.opt("title")
          val title =
            when (rawTitle) {
              is JSONArray -> rawTitle.optString(0, identifier)
              is String -> rawTitle
              else -> identifier
            }
          val rawCreator = doc.opt("creator")
          val creator =
            when (rawCreator) {
              is JSONArray -> rawCreator.optString(0, "Internet Archive")
              is String -> rawCreator.ifBlank { "Internet Archive" }
              else -> "Internet Archive"
            }

          results.add(
            PlexoMediaItem(
              id = "${manifest.id}_$identifier",
              uri = "archive://$identifier",
              title = title,
              creator = creator,
              kind = MediaKind.VIDEO,
              durationMs = 0L,
              thumbnailPath = "https://archive.org/services/img/$identifier",
              isLocalFile = false,
              sourceLabel = manifest.name,
              qualityLabel = "MP4",
              pluginId = manifest.id,
              category = manifest.categoryTag
            )
          )
        }
      }
    }
    return results
  }

  private fun resolveArchiveVideo(
    item: PlexoMediaItem,
    plugins: List<InstalledPlugin>
  ): PlexoMediaItem {
    val identifier = item.uri.removePrefix("archive://").trim()
    if (identifier.isBlank()) return item
    val owner = plugins.firstOrNull { it.manifest.id == item.pluginId }
    if (owner != null && !AdAndPopupBlocker.isDomainAllowed("https://archive.org/", owner.approvedDomains)) {
      return item
    }

    return runCatching {
      val metaUrl = "https://archive.org/metadata/${Uri.encode(identifier)}/files"
      baseClient.newCall(Request.Builder().url(metaUrl).build()).execute().use { resp ->
        if (!resp.isSuccessful) return@use item
        val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("result") ?: return@use item
        val mp4Files = mutableListOf<Pair<String, Long>>()
        for (i in 0 until arr.length()) {
          val f = arr.optJSONObject(i) ?: continue
          val name = f.optString("name")
          if (name.endsWith(".mp4", ignoreCase = true) && !name.contains(".thumbs/", ignoreCase = true)) {
            val size = f.optString("size").toLongOrNull() ?: 0L
            mp4Files.add(name to size)
          }
        }
        if (mp4Files.isEmpty()) return@use item

        // Prefer smallest reasonably sized H.264 MP4 first for fast playback start, then offer higher variants
        val sorted = mp4Files.sortedBy { if (it.second > 0L) it.second else Long.MAX_VALUE }
        val variants =
          sorted.take(3).mapIndexed { idx, (name, _) ->
            val encodedPath = name.split("/").joinToString("/") { Uri.encode(it) }
            val url = "https://archive.org/download/${Uri.encode(identifier)}/$encodedPath"
            val label = if (idx == 0) "Fast Stream MP4" else "Alt MP4 ${idx + 1}"
            QualityVariant(label, url)
          }
        val primary = variants.first()
        item.copy(uri = primary.url, qualityLabel = primary.label, qualities = variants)
      }
    }.getOrDefault(item)
  }

  private fun loadWikimediaFeed(plugin: InstalledPlugin, query: String?): List<PlexoMediaItem> {
    val manifest = plugin.manifest
    val endpoint =
      if (query.isNullOrBlank()) manifest.endpoints.homeFeedUrl
      else manifest.endpoints.searchUrlTemplate?.replace("{query}", Uri.encode(query))
    if (endpoint.isNullOrBlank()) return emptyList()
    if (!AdAndPopupBlocker.isDomainAllowed(endpoint, plugin.approvedDomains)) return emptyList()

    val results = mutableListOf<PlexoMediaItem>()
    runCatching {
      baseClient.newCall(Request.Builder().url(endpoint).build()).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList()
        val pages =
          JSONObject(resp.body?.string().orEmpty())
            .optJSONObject("query")
            ?.optJSONObject("pages") ?: return emptyList()
        val keys = pages.keys()
        while (keys.hasNext()) {
          val key = keys.next()
          val page = pages.optJSONObject(key) ?: continue
          val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
          val url = info.optString("url")
          val mime = info.optString("mime").lowercase()
          if (!url.startsWith("http")) continue
          if (!url.endsWith(".mp4", true) && !url.endsWith(".webm", true) && !mime.contains("webm") && !mime.contains("mp4")) {
            continue
          }
          val cleanTitle =
            page.optString("title")
              .removePrefix("File:")
              .substringBeforeLast('.')
              .replace('_', ' ')
              .ifBlank { "Wikimedia Clip" }

          results.add(
            PlexoMediaItem(
              id = "${manifest.id}_$key",
              uri = url,
              title = cleanTitle,
              creator = "Wikimedia Commons",
              kind = MediaKind.VIDEO,
              durationMs = 0L,
              thumbnailPath = null,
              isLocalFile = false,
              sourceLabel = manifest.name,
              qualityLabel = if (mime.contains("mp4")) "MP4" else "WebM",
              pluginId = manifest.id,
              category = manifest.categoryTag
            )
          )
        }
      }
    }
    return results
  }

  private fun detectRssManifest(feedUrl: String, feedHost: String, xmlBody: String): PluginManifest? {
    var feedTitle = feedHost
    val domains = mutableSetOf(feedHost)
    var hasMediaEnclosure = false

    runCatching {
      val parser = Xml.newPullParser()
      parser.setInput(StringReader(xmlBody))
      var inItem = false
      var currentTag = ""
      var event = parser.eventType
      while (event != XmlPullParser.END_DOCUMENT) {
        when (event) {
          XmlPullParser.START_TAG -> {
            currentTag = parser.name.lowercase()
            if (currentTag == "item" || currentTag == "entry") inItem = true
            if (currentTag == "enclosure" || currentTag == "content" || currentTag == "media:content") {
              val url = parser.getAttributeValue(null, "url").orEmpty()
              val h = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull()
              if (!h.isNullOrBlank()) {
                domains.add(h)
                hasMediaEnclosure = true
              }
            }
          }
          XmlPullParser.TEXT -> {
            val txt = parser.text?.trim().orEmpty()
            if (!inItem && currentTag == "title" && txt.isNotBlank() && feedTitle == feedHost) {
              feedTitle = txt
            }
          }
          XmlPullParser.END_TAG -> {
            currentTag = ""
          }
        }
        event = parser.next()
      }
    }

    if (!hasMediaEnclosure) return null
    val safeId = "org.plexo.rss.${feedUrl.hashCode().toString().replace("-", "n")}"
    return StarterPluginsDirectory.createRssVideoManifest(
      id = safeId,
      name = feedTitle.take(40),
      feedUrl = feedUrl,
      allowedDomains = domains.toList()
    )
  }

  private fun loadRssFeed(plugin: InstalledPlugin, query: String?): List<PlexoMediaItem> {
    val manifest = plugin.manifest
    val feedUrl = manifest.endpoints.homeFeedUrl ?: return emptyList()
    if (!AdAndPopupBlocker.isDomainAllowed(feedUrl, plugin.approvedDomains)) return emptyList()

    val items = mutableListOf<PlexoMediaItem>()
    runCatching {
      baseClient.newCall(Request.Builder().url(feedUrl).build()).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList()
        val xmlBody = resp.body?.string().orEmpty()
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(xmlBody))

        var inItem = false
        var currentTag = ""
        var title = ""
        var creator = manifest.name
        var streamUrl = ""
        var thumbUrl: String? = null
        var event = parser.eventType

        while (event != XmlPullParser.END_DOCUMENT) {
          when (event) {
            XmlPullParser.START_TAG -> {
              currentTag = parser.name.lowercase()
              if (currentTag == "item" || currentTag == "entry") {
                inItem = true
                title = ""
                creator = manifest.name
                streamUrl = ""
                thumbUrl = null
              } else if (inItem) {
                when {
                  currentTag == "enclosure" || currentTag.endsWith(":content") -> {
                    val url = parser.getAttributeValue(null, "url").orEmpty()
                    val type = parser.getAttributeValue(null, "type").orEmpty().lowercase()
                    if (url.startsWith("http") && (type.isBlank() || type.contains("video") || url.endsWith(".mp4", true) || url.endsWith(".webm", true))) {
                      if (streamUrl.isBlank()) streamUrl = url
                    }
                  }
                  currentTag.endsWith(":thumbnail") || currentTag.endsWith(":image") -> {
                    val tUrl = parser.getAttributeValue(null, "url") ?: parser.getAttributeValue(null, "href")
                    if (!tUrl.isNullOrBlank()) thumbUrl = tUrl
                  }
                }
              }
            }
            XmlPullParser.TEXT -> {
              val txt = parser.text?.trim().orEmpty()
              if (inItem && txt.isNotBlank()) {
                when {
                  currentTag == "title" && title.isBlank() -> title = txt
                  (currentTag == "author" || currentTag.endsWith(":author") || currentTag.endsWith(":creator")) ->
                    creator = txt
                }
              }
            }
            XmlPullParser.END_TAG -> {
              val tag = parser.name.lowercase()
              if (tag == "item" || tag == "entry") {
                inItem = false
                if (streamUrl.startsWith("http") &&
                  AdAndPopupBlocker.isDomainAllowed(streamUrl, plugin.approvedDomains) &&
                  !AdAndPopupBlocker.isAdOrTrackerUrl(streamUrl)
                ) {
                  val itemTitle = title.ifBlank { "RSS Video" }
                  if (query.isNullOrBlank() ||
                    itemTitle.contains(query, ignoreCase = true) ||
                    creator.contains(query, ignoreCase = true)
                  ) {
                    items.add(
                      PlexoMediaItem(
                        id = "${manifest.id}_${streamUrl.hashCode()}",
                        uri = AdAndPopupBlocker.stripTrackingParams(streamUrl),
                        title = itemTitle,
                        creator = creator,
                        kind = MediaKind.VIDEO,
                        durationMs = 0L,
                        thumbnailPath = thumbUrl,
                        isLocalFile = false,
                        sourceLabel = manifest.name,
                        qualityLabel = "RSS Stream",
                        pluginId = manifest.id,
                        category = manifest.categoryTag
                      )
                    )
                  }
                }
              }
              currentTag = ""
            }
          }
          event = parser.next()
        }
      }
    }
    return items.take(25)
  }

  private fun loadNasaFeed(plugin: InstalledPlugin, query: String?): List<PlexoMediaItem> {
    val manifest = plugin.manifest
    val endpoint =
      if (query.isNullOrBlank()) manifest.endpoints.homeFeedUrl
      else manifest.endpoints.searchUrlTemplate?.replace("{query}", Uri.encode(query))
    if (endpoint.isNullOrBlank()) return emptyList()

    val results = mutableListOf<PlexoMediaItem>()
    runCatching {
      baseClient.newCall(Request.Builder().url(endpoint).build()).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList()
        val root = JSONObject(resp.body?.string().orEmpty())
        val items = root.optJSONObject("collection")?.optJSONArray("items") ?: JSONArray()
        val limit = minOf(items.length(), 18)
        for (i in 0 until limit) {
          val entry = items.optJSONObject(i) ?: continue
          val dataArr = entry.optJSONArray("data") ?: continue
          val meta = dataArr.optJSONObject(0) ?: continue
          val nasaId = meta.optString("nasa_id")
          if (nasaId.isBlank()) continue
          val title = meta.optString("title", "NASA Video")
          val center = meta.optString("center", "NASA").ifBlank { "NASA" }
          val linksArr = entry.optJSONArray("links")
          val thumbUrl = linksArr?.optJSONObject(0)?.optString("href")

          results.add(
            PlexoMediaItem(
              id = "${manifest.id}_$nasaId",
              uri = "nasa://$nasaId",
              title = title,
              creator = "NASA ($center)",
              kind = MediaKind.VIDEO,
              durationMs = 0L,
              thumbnailPath = thumbUrl,
              isLocalFile = false,
              sourceLabel = manifest.name,
              qualityLabel = "MP4",
              pluginId = manifest.id,
              category = "Science & Space"
            )
          )
        }
      }
    }
    return results
  }

  private fun resolveNasaVideo(
    item: PlexoMediaItem,
    plugins: List<InstalledPlugin>
  ): PlexoMediaItem {
    val nasaId = item.uri.removePrefix("nasa://").trim()
    if (nasaId.isBlank()) return item
    val owner = plugins.firstOrNull { it.manifest.id == item.pluginId }
    if (owner != null &&
      !AdAndPopupBlocker.isDomainAllowed("https://images-api.nasa.gov/", owner.approvedDomains)
    ) {
      return item
    }

    return runCatching {
      val assetUrl = "https://images-api.nasa.gov/asset/${Uri.encode(nasaId)}"
      baseClient.newCall(Request.Builder().url(assetUrl).build()).execute().use { resp ->
        if (!resp.isSuccessful) return@use item
        val items =
          JSONObject(resp.body?.string().orEmpty())
            .optJSONObject("collection")
            ?.optJSONArray("items") ?: return@use item

        val mp4Urls = mutableListOf<String>()
        for (i in 0 until items.length()) {
          val href = items.optJSONObject(i)?.optString("href").orEmpty()
          if (href.endsWith(".mp4", ignoreCase = true)) {
            mp4Urls.add(href.replace("http://", "https://"))
          }
        }
        val preferred =
          mp4Urls.firstOrNull { it.contains("~medium", ignoreCase = true) }
            ?: mp4Urls.firstOrNull { it.contains("~mobile", ignoreCase = true) }
            ?: mp4Urls.firstOrNull()
        if (preferred != null) {
          val variants =
            mp4Urls.take(3).mapIndexed { idx, u ->
              val label =
                when {
                  u.contains("~orig", true) -> "Original"
                  u.contains("~large", true) -> "1080p"
                  u.contains("~medium", true) -> "720p"
                  u.contains("~mobile", true) -> "480p"
                  else -> "MP4 ${idx + 1}"
                }
              QualityVariant(label, u)
            }
          item.copy(uri = preferred, qualityLabel = variants.firstOrNull()?.label ?: "MP4", qualities = variants)
        } else item
      }
    }.getOrDefault(item)
  }

  private fun loadCatalogAndRemoteFeed(
    plugin: InstalledPlugin,
    query: String?
  ): List<PlexoMediaItem> {
    val manifest = plugin.manifest
    val remoteItems = mutableListOf<PluginVideoEntry>()

    val endpointUrl =
      if (query.isNullOrBlank()) {
        manifest.endpoints.homeFeedUrl
      } else {
        manifest.endpoints.searchUrlTemplate?.replace("{query}", Uri.encode(query))
      }

    if (!endpointUrl.isNullOrBlank() &&
      AdAndPopupBlocker.isDomainAllowed(endpointUrl, plugin.approvedDomains) &&
      !AdAndPopupBlocker.isAdOrTrackerUrl(endpointUrl)
    ) {
      runCatching {
        val req = Request.Builder().url(endpointUrl).build()
        baseClient.newCall(req).execute().use { resp ->
          if (resp.isSuccessful) {
            val body = resp.body?.string().orEmpty()
            if (body.isNotBlank()) {
              remoteItems.addAll(json.decodeFromString<List<PluginVideoEntry>>(body))
            }
          }
        }
      }
    }

    val combined =
      (remoteItems + manifest.catalog)
        .filter { entry ->
          AdAndPopupBlocker.isDomainAllowed(entry.streamUrl, plugin.approvedDomains) &&
            !AdAndPopupBlocker.isAdOrTrackerUrl(entry.streamUrl)
        }
        .filter { entry ->
          query.isNullOrBlank() ||
            entry.title.contains(query, ignoreCase = true) ||
            entry.creator.contains(query, ignoreCase = true) ||
            entry.category.contains(query, ignoreCase = true)
        }

    return combined.map { it.toMediaItem(manifest) }
  }

  private fun PluginVideoEntry.toMediaItem(manifest: PluginManifest): PlexoMediaItem {
    return PlexoMediaItem(
      id = "${manifest.id}_$id",
      uri = AdAndPopupBlocker.stripTrackingParams(streamUrl),
      title = title,
      creator = creator,
      kind = if (isShort) MediaKind.SHORT else MediaKind.VIDEO,
      durationMs = durationMs,
      thumbnailPath = thumbnailUrl,
      isLocalFile = false,
      sourceLabel = manifest.name,
      qualityLabel = qualities.firstOrNull()?.label ?: "HD",
      pluginId = manifest.id,
      category = category,
      qualities = qualities,
      subtitles = subtitles,
      chapters = chapters,
      comments = comments,
      relatedIds = relatedIds
    )
  }

  companion object {
    private val FEED_TOPICS =
      listOf(
        "trending", "new", "popular", "best of the week", "music", "movies", "gaming", "technology",
        "comedy", "documentary", "sports", "news", "travel", "food", "science", "live"
      )

    private val SHORTS_TOPICS = listOf("", "funny", "music", "cricket", "food", "travel", "comedy", "dance", "tech", "art", "football", "gaming")

    private val STOP_WORDS =
      setOf("the","and","with","for","you","her","his","she","him","who","this","that","from","are","was","new","hot","video","full","hd")

    fun interleaveBySource(groups: List<List<PlexoMediaItem>>): List<PlexoMediaItem> {
      val nonEmpty = groups.filter { it.isNotEmpty() }
      if (nonEmpty.isEmpty()) return emptyList()
      if (nonEmpty.size == 1) return nonEmpty.first()
      val maxSize = nonEmpty.maxOf { it.size }
      val result = ArrayList<PlexoMediaItem>(nonEmpty.sumOf { it.size })
      for (idx in 0 until maxSize) {
        for (group in nonEmpty) {
          if (idx < group.size) {
            result.add(group[idx])
          }
        }
      }
      return result
    }
  }
}
