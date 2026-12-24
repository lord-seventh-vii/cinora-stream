package com.example.plugins

import android.net.Uri
import android.util.Xml
import android.webkit.CookieManager
import com.example.player.MediaKind
import com.example.player.PlexoMediaItem
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

object YouTubePluginEngine {

  private val pipedInstances =
    listOf(
      "https://pipedapi.kavin.rocks",
      "https://pipedapi.tokhmi.xyz",
      "https://pipedapi.adminforge.de",
      "https://api.piped.private.coffee",
      "https://pipedapi.syncpundit.io"
    )

  private val invidiousInstances =
    listOf(
      "https://inv.nadeko.net",
      "https://invidious.nerdvpn.de",
      "https://yewtu.be",
      "https://invidious.fdn.fr"
    )

  // Public YouTube creator/science/animation RSS feeds used as resilient fast fallback
  private val openChannelFeeds =
    listOf(
      "NASA" to "UCLA_DiR1FfKNvjuUpBHmylQ",
      "Kurzgesagt" to "UCsXVk37bltHxD1rDPwtNM8Q",
      "TED" to "UCAuUUnT6oDeKwE6v1NGQxug",
      "Veritasium" to "UCHnyfMqiRRG1u-2MsSQLbXA",
      "Blender" to "UCSMOQeBJ2RAnuKH8n1-4COQ"
    )

  private val topicKeywords =
    listOf(
      "trending technology",
      "science documentary",
      "music video",
      "gaming highlights",
      "space exploration",
      "cooking recipe",
      "travel vlog",
      "coding tutorial"
    )

  private val relatedCache = ConcurrentHashMap<String, List<PlexoMediaItem>>()
  private val resolvedStreamCache = ConcurrentHashMap<String, Pair<Long, PlexoMediaItem>>()
  private const val STREAM_CACHE_TTL_MS = 20L * 60L * 1000L
  private val racePool = Executors.newCachedThreadPool()

  @Volatile private var preferredPipedHost: String? = null
  @Volatile private var preferredInvidiousHost: String? = null

  /**
   * Backup YouTube servers (Piped and Invidious) are run by volunteers who can see which videos
   * you open. They are off unless switched on in Settings → Privacy.
   */
  @Volatile var backupServersEnabled: Boolean = false

  private fun orderedPipedInstances(): List<String> {
    if (!backupServersEnabled) return emptyList()
    val pref = preferredPipedHost ?: return pipedInstances
    return listOf(pref) + pipedInstances.filter { it != pref }
  }

  private fun orderedInvidiousInstances(): List<String> {
    if (!backupServersEnabled) return emptyList()
    val pref = preferredInvidiousHost ?: return invidiousInstances
    return listOf(pref) + invidiousInstances.filter { it != pref }
  }

  private fun <T> raceFirstValid(
    tasks: List<() -> T?>,
    isValid: (T) -> Boolean
  ): T? {
    if (tasks.isEmpty()) return null
    if (tasks.size == 1) {
      return runCatching { tasks[0]() }.getOrNull()?.takeIf(isValid)
    }
    val ecs = ExecutorCompletionService<T?>(racePool)
    val futures = mutableListOf<Future<T?>>()
    for (task in tasks) {
      futures.add(ecs.submit(Callable { runCatching { task() }.getOrNull() }))
    }
    var winner: T? = null
    try {
      repeat(futures.size) {
        val done = runCatching { ecs.take().get() }.getOrNull()
        if (done != null && isValid(done)) {
          winner = done
          return winner
        }
      }
    } finally {
      futures.forEach { it.cancel(true) }
    }
    return winner
  }

  fun hasGoogleYouTubeSession(): Boolean {
    val cm = CookieManager.getInstance()
    return listOf("https://www.youtube.com", "https://m.youtube.com", "https://accounts.google.com", "https://www.google.com")
      .any { u ->
        val c = runCatching { cm.getCookie(u) }.getOrNull().orEmpty()
        c.contains("SAPISID=") || c.contains("__Secure-3PAPISID=") || c.contains("__Secure-1PAPISID=")
      }
  }

  fun signOutGoogleYouTube() {
    runCatching {
      val cm = CookieManager.getInstance()
      cm.removeAllCookies(null)
      cm.flush()
    }
  }

  fun extractYouTubeVideoId(rawUrl: String): String? {
    val clean = rawUrl.trim()
    val uri = runCatching { Uri.parse(clean) }.getOrNull() ?: return null
    val host = uri.host?.lowercase().orEmpty()
    if (!host.contains("youtube.com") && !host.contains("youtu.be") && !clean.startsWith("youtube://")) {
      return null
    }
    if (clean.startsWith("youtube://")) {
      return clean.removePrefix("youtube://").substringBefore("?").trim().takeIf { it.length >= 6 }
    }
    if (host.contains("youtu.be")) {
      return uri.pathSegments.firstOrNull()?.takeIf { it.length >= 6 }
    }
    uri.getQueryParameter("v")?.takeIf { it.length >= 6 }?.let { return it }
    val segments = uri.pathSegments
    val idxShorts = segments.indexOf("shorts")
    if (idxShorts >= 0 && idxShorts + 1 < segments.size) {
      return segments[idxShorts + 1].takeIf { it.length >= 6 }
    }
    val idxEmbed = segments.indexOf("embed")
    if (idxEmbed >= 0 && idxEmbed + 1 < segments.size) {
      return segments[idxEmbed + 1].takeIf { it.length >= 6 }
    }
    return null
  }

  fun fetchYouTubeFeed(
    plugin: InstalledPlugin,
    query: String?,
    client: OkHttpClient
  ): List<PlexoMediaItem> {
    val manifest = plugin.manifest
    val cleanQuery = query?.trim()?.takeIf { it.isNotBlank() }

    // 0. If signed in with Google account, prioritize personalized Home feed
    if (cleanQuery == null && (plugin.isGoogleSignedIn || hasGoogleYouTubeSession())) {
      val personalized = fetchPersonalizedYouTubeFeed(manifest, client)
      if (personalized.isNotEmpty()) return personalized
    }

    // 1. Race NewPipeExtractor (direct YouTube), Piped, Invidious, and HTML/RSS in parallel — fastest responder wins
    val tasks = mutableListOf<() -> List<PlexoMediaItem>>()
    if (cleanQuery != null) {
      tasks.add { NewPipeYouTubeBridge.search(cleanQuery, manifest, client) }
      tasks.add { searchYouTubeHtmlFallback(cleanQuery, manifest, client) }
    } else {
      tasks.add { NewPipeYouTubeBridge.fetchTrending(manifest, client) }
      tasks.add { fetchYouTubeRssFallback(manifest, client) }
    }
    orderedPipedInstances().take(3).forEach { base ->
      tasks.add {
        val endpoint =
          if (cleanQuery == null) "$base/trending?region=US"
          else "$base/search?q=${Uri.encode(cleanQuery)}&filter=all"
        fetchFromPiped(endpoint, manifest, client, isSearch = cleanQuery != null).also {
          if (it.isNotEmpty()) preferredPipedHost = base
        }
      }
    }
    orderedInvidiousInstances().take(2).forEach { base ->
      tasks.add {
        val endpoint =
          if (cleanQuery == null) "$base/api/v1/trending?region=US"
          else "$base/api/v1/search?q=${Uri.encode(cleanQuery)}&type=video"
        fetchFromInvidious(endpoint, manifest, client).also {
          if (it.isNotEmpty()) preferredInvidiousHost = base
        }
      }
    }

    return raceFirstValid(tasks) { it.isNotEmpty() }.orEmpty()
  }

  fun resolveYouTubeVideo(
    item: PlexoMediaItem,
    plugins: List<InstalledPlugin>,
    client: OkHttpClient
  ): PlexoMediaItem {
    val videoId = item.uri.removePrefix("youtube://").substringBefore("?").trim()
    if (videoId.isBlank()) return item

    val now = System.currentTimeMillis()
    val cachedEntry = resolvedStreamCache[videoId]
    if (cachedEntry != null && (now - cachedEntry.first) < STREAM_CACHE_TTL_MS &&
      cachedEntry.second.uri.startsWith("http")
    ) {
      val cached = cachedEntry.second
      return cached.copy(
        id = item.id,
        pluginId = item.pluginId,
        sourceLabel = item.sourceLabel,
        category = item.category
      )
    }

    val owner = plugins.firstOrNull { it.manifest.id == item.pluginId }
    val ownerManifest = owner?.manifest
    val allowSponsorBlock =
      owner == null ||
        (PluginCapability.SKIP_SEGMENTS in owner.approvedCapabilities &&
          AdAndPopupBlocker.isDomainAllowed("https://sponsor.ajay.app/", owner.approvedDomains))

    // Start SponsorBlock fetch asynchronously so it never blocks video stream startup
    val sponsorFuture =
      if (allowSponsorBlock) {
        racePool.submit(Callable { fetchSponsorBlockSegments(videoId, client) })
      } else {
        null
      }

    // Race NewPipeExtractor, concurrent InnerTube profiles, top Piped mirrors, and top Invidious mirrors
    val resolveTasks = mutableListOf<() -> PlexoMediaItem?>()
    resolveTasks.add {
      val (resolvedNp, npRelated) = NewPipeYouTubeBridge.resolveVideo(videoId, item, ownerManifest, client)
      if (npRelated.isNotEmpty()) relatedCache[videoId] = npRelated
      resolvedNp
    }
    innerTubeProfiles.forEach { (clientName, clientVersion, ua) ->
      resolveTasks.add {
        resolveViaInnerTubeProfile(videoId, item, client, clientName, clientVersion, ua)
      }
    }
    // The trusted browser session (and the signed-in account, if any): what YouTube's bot check wants.
    resolveTasks.add { resolveViaWebSession(videoId, item, client, makeSession = true) }
    orderedPipedInstances().take(3).forEach { base ->
      resolveTasks.add {
        resolveViaPiped(base, videoId, item, ownerManifest, client)?.also {
          preferredPipedHost = base
        }
      }
    }
    orderedInvidiousInstances().take(2).forEach { base ->
      resolveTasks.add {
        resolveViaInvidious(base, videoId, item, ownerManifest, client)?.also {
          preferredInvidiousHost = base
        }
      }
    }

    var resolved = raceFirstValid(resolveTasks) { it.uri != item.uri && it.uri.startsWith("http") }

    // YouTube asked "are you a bot?": make a fresh browser session and try once more with it.
    if (resolved == null && (YtSession.isBotCheck(NewPipeYouTubeBridge.lastResolveError) || YtSession.isBotCheck(lastPlayerReason))) {
      runCatching { YtSession.ensure(force = true) }
      val again = mutableListOf<() -> PlexoMediaItem?>()
      again.add { resolveViaWebSession(videoId, item, client, makeSession = false) }
      innerTubeProfiles.take(2).forEach { (n, v, ua) -> again.add { resolveViaInnerTubeProfile(videoId, item, client, n, v, ua) } }
      resolved = raceFirstValid(again) { it.uri != item.uri && it.uri.startsWith("http") }
      if (resolved != null) NewPipeYouTubeBridge.lastResolveError = null
    }

    // Give SponsorBlock at most 250ms after stream resolution so startup stays instant
    val sponsorSegments =
      if (sponsorFuture != null) {
        runCatching { sponsorFuture.get(250, TimeUnit.MILLISECONDS) }.getOrDefault(emptyList())
      } else {
        emptyList()
      }

    return if (resolved != null) {
      val finalItem = resolved.copy(sponsorSegments = sponsorSegments.ifEmpty { resolved.sponsorSegments })
      resolvedStreamCache[videoId] = System.currentTimeMillis() to finalItem
      finalItem
    } else if (sponsorSegments.isNotEmpty()) {
      item.copy(sponsorSegments = sponsorSegments)
    } else {
      item
    }
  }

  fun fetchSponsorBlockSegmentsForItem(
    item: PlexoMediaItem,
    owner: InstalledPlugin?,
    client: OkHttpClient
  ): List<SponsorBlockSegment> {
    if (item.sponsorSegments.isNotEmpty()) return item.sponsorSegments
    if (owner != null &&
      (PluginCapability.SKIP_SEGMENTS !in owner.approvedCapabilities ||
        !AdAndPopupBlocker.isDomainAllowed("https://sponsor.ajay.app/", owner.approvedDomains))
    ) {
      return emptyList()
    }
    val videoId = extractVideoIdFromItem(item) ?: return emptyList()
    return fetchSponsorBlockSegments(videoId, client)
  }

  fun fetchSponsorBlockSegments(
    videoId: String,
    client: OkHttpClient
  ): List<SponsorBlockSegment> {
    val segments = mutableListOf<SponsorBlockSegment>()
    runCatching {
      val cats = Uri.encode("""["sponsor","selfpromo","interaction","intro","outro","preview","filler"]""")
      // Privacy: SponsorBlock only gets the first 4 characters of a scrambled (SHA-256) video ID.
      // It answers with segments for every video sharing that prefix, and we keep only ours.
      val prefix =
        MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray())
          .joinToString("") { "%02x".format(it) }.take(4)
      val url = "https://sponsor.ajay.app/api/skipSegments/$prefix?categories=$cats"
      client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList()
        val videos = JSONArray(resp.body?.string().orEmpty())
        var arr = JSONArray()
        for (v in 0 until videos.length()) {
          val entry = videos.optJSONObject(v) ?: continue
          if (entry.optString("videoID") == videoId) {
            arr = entry.optJSONArray("segments") ?: JSONArray()
            break
          }
        }
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val uuid = obj.optString("UUID", "sb_$i")
          val category = obj.optString("category", "sponsor")
          val span = obj.optJSONArray("segment") ?: continue
          if (span.length() < 2) continue
          val startMs = (span.optDouble(0, 0.0) * 1000.0).toLong().coerceAtLeast(0L)
          val endMs = (span.optDouble(1, 0.0) * 1000.0).toLong().coerceAtLeast(startMs)
          if (endMs - startMs >= 1000L) {
            segments.add(
              SponsorBlockSegment(
                uuid = uuid,
                category = category,
                startMs = startMs,
                endMs = endMs
              )
            )
          }
        }
      }
    }
    return segments.sortedBy { it.startMs }
  }

  fun fetchComments(
    item: PlexoMediaItem,
    client: OkHttpClient
  ): List<VideoComment> {
    val videoId = extractVideoIdFromItem(item) ?: return emptyList()
    // YouTube itself first: only it can give every page, replies and the real total.
    NewPipeYouTubeBridge.fetchComments(videoId, client).let { if (it.isNotEmpty()) return it }
    val tasks = mutableListOf<() -> List<VideoComment>>()

    orderedPipedInstances().take(3).forEach { base ->
      tasks.add {
        val list = mutableListOf<VideoComment>()
        runCatching {
          val req = Request.Builder().url("$base/comments/$videoId").build()
          client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use
            val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("comments") ?: return@use
            for (i in 0 until minOf(arr.length(), 25)) {
              val c = arr.optJSONObject(i) ?: continue
              val text = NewPipeYouTubeBridge.cleanCommentText(c.optString("commentText"))
              if (text.isBlank()) continue
              list.add(
                VideoComment(
                  id = c.optString("commentId", "yt_c_$i"),
                  author = c.optString("author", "Viewer"),
                  text = text,
                  publishedLabel = c.optString("commentedTime", ""),
                  likesCount = c.optInt("likeCount", 0)
                )
              )
            }
          }
        }
        if (list.isNotEmpty()) preferredPipedHost = base
        list
      }
    }

    orderedInvidiousInstances().take(2).forEach { base ->
      tasks.add {
        val list = mutableListOf<VideoComment>()
        runCatching {
          val req = Request.Builder().url("$base/api/v1/comments/$videoId").build()
          client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use
            val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("comments") ?: return@use
            for (i in 0 until minOf(arr.length(), 25)) {
              val c = arr.optJSONObject(i) ?: continue
              val text = c.optString("content").trim()
              if (text.isBlank()) continue
              list.add(
                VideoComment(
                  id = c.optString("commentId", "inv_c_$i"),
                  author = c.optString("author", "Viewer"),
                  text = text,
                  publishedLabel = c.optString("publishedText", ""),
                  likesCount = c.optInt("likeCount", 0)
                )
              )
            }
          }
        }
        if (list.isNotEmpty()) preferredInvidiousHost = base
        list
      }
    }

    return raceFirstValid(tasks) { it.isNotEmpty() }.orEmpty()
  }

  fun getCachedRelatedVideos(item: PlexoMediaItem): List<PlexoMediaItem> {
    val videoId = extractVideoIdFromItem(item) ?: return emptyList()
    return relatedCache[videoId].orEmpty()
  }

  fun fetchRelatedVideos(
    item: PlexoMediaItem,
    ownerManifest: PluginManifest?,
    client: OkHttpClient
  ): List<PlexoMediaItem> {
    val manifest = ownerManifest ?: StarterPluginsDirectory.createYouTubeManifest()
    val videoId = extractVideoIdFromItem(item)
    if (videoId != null) {
      val cached = relatedCache[videoId]
      if (!cached.isNullOrEmpty()) return cached
      val fetched = fetchRelatedForVideoId(videoId, manifest, client)
      if (fetched.isNotEmpty()) {
        relatedCache[videoId] = fetched
        return fetched
      }
    }
    val query = buildRelatedKeywordQuery(item, page = 0)
    return searchYouTubeHtmlFallback(query, manifest, client).filter { it.id != item.id }
  }

  fun fetchMoreRelatedVideos(
    currentItem: PlexoMediaItem,
    existingRelated: List<PlexoMediaItem>,
    page: Int,
    owner: InstalledPlugin?,
    client: OkHttpClient
  ): List<PlexoMediaItem> {
    val manifest = owner?.manifest ?: StarterPluginsDirectory.createYouTubeManifest()
    val excludedIds =
      (listOf(currentItem.id) + existingRelated.map { it.id }).toSet()
    val excludedVideoIds =
      (listOfNotNull(extractVideoIdFromItem(currentItem)) +
        existingRelated.mapNotNull { extractVideoIdFromItem(it) }).toSet()

    // Rotate seed videos from the end of existingRelated so endless recommendations expand naturally
    val seedCandidate =
      existingRelated
        .asReversed()
        .drop((page - 1).coerceAtLeast(0) % existingRelated.size.coerceAtLeast(1))
        .firstOrNull { extractVideoIdFromItem(it) != null }
        ?: currentItem
    val seedVideoId = extractVideoIdFromItem(seedCandidate)

    val collected = mutableListOf<PlexoMediaItem>()
    if (seedVideoId != null) {
      val fromSeed = fetchRelatedForVideoId(seedVideoId, manifest, client)
      collected.addAll(
        fromSeed.filter { rel ->
          val rVid = extractVideoIdFromItem(rel)
          rel.id !in excludedIds && (rVid == null || rVid !in excludedVideoIds)
        }
      )
    }

    if (collected.size < 6) {
      val keywordQuery = buildRelatedKeywordQuery(currentItem, page)
      val searched =
        if (owner != null) {
          fetchYouTubeFeed(owner, keywordQuery, client)
        } else {
          searchYouTubeHtmlFallback(keywordQuery, manifest, client)
        }
      val extra =
        searched.filter { rel ->
          val rVid = extractVideoIdFromItem(rel)
          rel.id !in excludedIds &&
            (rVid == null || rVid !in excludedVideoIds) &&
            collected.none { it.id == rel.id }
        }
      collected.addAll(extra)
    }

    return collected.distinctBy { it.id }
  }

  private fun buildRelatedKeywordQuery(item: PlexoMediaItem, page: Int): String {
    val cleanWords =
      item.title
        .replace(Regex("[^A-Za-z0-9 ]"), " ")
        .split(Regex("\\s+"))
        .filter { it.length >= 3 }
    val creatorWord = item.creator.takeIf { it.isNotBlank() && !it.equals("YouTube", true) }.orEmpty()
    return when {
      page == 0 && cleanWords.isNotEmpty() -> cleanWords.take(3).joinToString(" ")
      // Later pages search by channel and topic, not by the title, so they bring
      // different videos instead of more uploads of the same song.
      page % 2 == 1 && creatorWord.isNotBlank() -> creatorWord
      else -> {
        val topic = topicKeywords[page % topicKeywords.size]
        if (creatorWord.isNotBlank()) "$creatorWord $topic" else topic
      }
    }.ifBlank { topicKeywords[page % topicKeywords.size] }
  }

  private fun fetchRelatedForVideoId(
    videoId: String,
    manifest: PluginManifest,
    client: OkHttpClient
  ): List<PlexoMediaItem> {
    val tasks = mutableListOf<() -> List<PlexoMediaItem>>()
    orderedPipedInstances().take(2).forEach { base ->
      tasks.add {
        val relList = mutableListOf<PlexoMediaItem>()
        runCatching {
          client.newCall(Request.Builder().url("$base/streams/$videoId").build()).execute().use { resp ->
            if (!resp.isSuccessful) return@use
            val obj = JSONObject(resp.body?.string().orEmpty())
            val relArr = obj.optJSONArray("relatedStreams") ?: return@use
            for (i in 0 until minOf(relArr.length(), 16)) {
              val r = relArr.optJSONObject(i) ?: continue
              val rId = r.optString("url").substringAfter("v=", "").substringBefore("&")
              if (rId.isBlank()) continue
              val rDur = r.optLong("duration", 0L)
              relList.add(
                PlexoMediaItem(
                  id = "${manifest.id}_$rId",
                  uri = "youtube://$rId",
                  title = r.optString("title", "Related Video"),
                  creator = r.optString("uploaderName", "YouTube"),
                  kind = if (rDur in 1L..68L) MediaKind.SHORT else MediaKind.VIDEO,
                  durationMs = rDur.coerceAtLeast(0L) * 1000L,
                  thumbnailPath = r.optString("thumbnail").ifBlank { "https://i.ytimg.com/vi/$rId/hqdefault.jpg" },
                  isLocalFile = false,
                  sourceLabel = manifest.name,
                  qualityLabel = "Auto",
                  pluginId = manifest.id,
                  category = manifest.categoryTag,
        viewCount = r.optLong("views", -1L), uploadedText = r.optString("uploadedDate").takeIf { it.isNotBlank() && it != "null" }

                )
              )
            }
          }
        }
        if (relList.isNotEmpty()) preferredPipedHost = base
        relList
      }
    }

    orderedInvidiousInstances().take(2).forEach { base ->
      tasks.add {
        val relList = mutableListOf<PlexoMediaItem>()
        runCatching {
          client.newCall(Request.Builder().url("$base/api/v1/videos/$videoId").build()).execute().use { resp ->
            if (!resp.isSuccessful) return@use
            val obj = JSONObject(resp.body?.string().orEmpty())
            val recArr = obj.optJSONArray("recommendedVideos") ?: return@use
            for (i in 0 until minOf(recArr.length(), 16)) {
              val r = recArr.optJSONObject(i) ?: continue
              val rId = r.optString("videoId")
              if (rId.isBlank()) continue
              val rDur = r.optLong("lengthSeconds", 0L)
              relList.add(
                PlexoMediaItem(
                  id = "${manifest.id}_$rId",
                  uri = "youtube://$rId",
                  title = r.optString("title", "Related Video"),
                  creator = r.optString("author", "YouTube"),
                  kind = if (rDur in 1L..68L) MediaKind.SHORT else MediaKind.VIDEO,
                  durationMs = rDur.coerceAtLeast(0L) * 1000L,
                  thumbnailPath = "https://i.ytimg.com/vi/$rId/hqdefault.jpg",
                  isLocalFile = false,
                  sourceLabel = manifest.name,
                  qualityLabel = "Auto",
                  pluginId = manifest.id,
                  category = manifest.categoryTag,
        viewCount = r.optLong("viewCount", -1L), uploadedText = r.optString("publishedText").takeIf { it.isNotBlank() && it != "null" }

                )
              )
            }
          }
        }
        if (relList.isNotEmpty()) preferredInvidiousHost = base
        relList
      }
    }

    tasks.add { fetchRelatedViaInnerTubeNext(videoId, manifest, client) }

    return raceFirstValid(tasks) { it.isNotEmpty() }.orEmpty()
  }

  private fun fetchRelatedViaInnerTubeNext(
    videoId: String,
    manifest: PluginManifest,
    client: OkHttpClient
  ): List<PlexoMediaItem> {
    val results = mutableListOf<PlexoMediaItem>()
    runCatching {
      val payload =
        JSONObject().apply {
          put("videoId", videoId)
          put(
            "context",
            JSONObject().put(
              "client",
              JSONObject()
                .put("clientName", "WEB")
                .put("clientVersion", "2.20241114.01.00")
                .put("hl", com.example.core.NetSettings.region.value.language)
                .put("gl", com.example.core.NetSettings.region.value.country)
            )
          )
        }.toString()
      val req =
        Request.Builder()
          .url("https://www.youtube.com/youtubei/v1/next?prettyPrint=false")
          .post(payload.toRequestBody("application/json".toMediaType()))
          .build()
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList()
        val body = resp.body?.string().orEmpty()
        val seenIds = mutableSetOf(videoId)
        val regex =
          Regex(
            """"compactVideoRenderer":\{"videoId":"([A-Za-z0-9_-]{11})".*?"title":\{(?:"simpleText":"([^"]+)"|"runs":\[\{"text":"([^"]+)")"""
          )
        regex.findAll(body).take(20).forEach { m ->
          val vid = m.groupValues[1]
          val rawTitle = (m.groupValues[2].ifBlank { m.groupValues[3] })
            .replace("\\u0026", "&")
            .replace("\\\"", "\"")
          if (vid.isNotBlank() && rawTitle.isNotBlank() && seenIds.add(vid)) {
            results.add(
              PlexoMediaItem(
                id = "${manifest.id}_$vid",
                uri = "youtube://$vid",
                title = rawTitle,
                creator = "YouTube",
                kind = MediaKind.VIDEO,
                durationMs = 0L,
                thumbnailPath = "https://i.ytimg.com/vi/$vid/hqdefault.jpg",
                isLocalFile = false,
                sourceLabel = manifest.name,
                qualityLabel = "Auto",
                pluginId = manifest.id,
                category = manifest.categoryTag
              )
            )
          }
        }
      }
    }
    return results
  }

  fun extractVideoIdFromItem(item: PlexoMediaItem): String? {
    if (item.uri.startsWith("youtube://")) {
      return item.uri.removePrefix("youtube://").substringBefore("?").trim()
    }
    return item.id.substringAfter("youtube_").takeIf { it.length in 8..16 && !it.contains(" ") }
  }

  private fun fetchFromPiped(
    endpoint: String,
    manifest: PluginManifest,
    client: OkHttpClient,
    isSearch: Boolean
  ): List<PlexoMediaItem> {
    val list = mutableListOf<PlexoMediaItem>()
    runCatching {
      client.newCall(Request.Builder().url(endpoint).build()).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList()
        val body = resp.body?.string().orEmpty()
        val arr =
          if (isSearch) JSONObject(body).optJSONArray("items") ?: JSONArray()
          else JSONArray(body)
        for (i in 0 until minOf(arr.length(), 24)) {
          val obj = arr.optJSONObject(i) ?: continue
          if (isSearch && obj.optString("type", "stream") != "stream") continue
          val rawUrl = obj.optString("url")
          val videoId =
            rawUrl.substringAfter("v=", "").substringBefore("&")
              .ifBlank { rawUrl.substringAfter("/shorts/", "").substringBefore("?") }
          if (videoId.isBlank()) continue
          val title = obj.optString("title", "YouTube Video")
          val creator = obj.optString("uploaderName", "YouTube Creator").ifBlank { "YouTube" }
          val durationSec = obj.optLong("duration", 0L)
          val isShort = obj.optBoolean("isShort", false) || durationSec in 1L..68L || rawUrl.contains("/shorts/")
          val thumb = obj.optString("thumbnail").ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }

          list.add(
            PlexoMediaItem(
              id = "${manifest.id}_$videoId",
              uri = "youtube://$videoId",
              title = title,
              creator = creator,
              kind = if (isShort) MediaKind.SHORT else MediaKind.VIDEO,
              durationMs = durationSec.coerceAtLeast(0L) * 1000L,
              thumbnailPath = thumb,
              isLocalFile = false,
              sourceLabel = manifest.name,
              qualityLabel = "Auto",
              pluginId = manifest.id,
              category = manifest.categoryTag,
        viewCount = obj.optLong("views", -1L), uploadedText = obj.optString("uploadedDate").takeIf { it.isNotBlank() && it != "null" }

            )
          )
        }
      }
    }
    return list
  }

  private fun fetchFromInvidious(
    endpoint: String,
    manifest: PluginManifest,
    client: OkHttpClient
  ): List<PlexoMediaItem> {
    val list = mutableListOf<PlexoMediaItem>()
    runCatching {
      client.newCall(Request.Builder().url(endpoint).build()).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList()
        val arr = JSONArray(resp.body?.string().orEmpty())
        for (i in 0 until minOf(arr.length(), 24)) {
          val obj = arr.optJSONObject(i) ?: continue
          val videoId = obj.optString("videoId")
          if (videoId.isBlank()) continue
          val title = obj.optString("title", "YouTube Video")
          val creator = obj.optString("author", "YouTube").ifBlank { "YouTube" }
          val durationSec = obj.optLong("lengthSeconds", 0L)
          val thumbs = obj.optJSONArray("videoThumbnails")
          val thumb =
            thumbs?.optJSONObject(0)?.optString("url")?.takeIf { it.startsWith("http") }
              ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

          list.add(
            PlexoMediaItem(
              id = "${manifest.id}_$videoId",
              uri = "youtube://$videoId",
              title = title,
              creator = creator,
              kind = if (durationSec in 1L..68L) MediaKind.SHORT else MediaKind.VIDEO,
              durationMs = durationSec.coerceAtLeast(0L) * 1000L,
              thumbnailPath = thumb,
              isLocalFile = false,
              sourceLabel = manifest.name,
              qualityLabel = "Auto",
              pluginId = manifest.id,
              category = manifest.categoryTag,
        viewCount = obj.optLong("viewCount", -1L), uploadedText = obj.optString("publishedText").takeIf { it.isNotBlank() && it != "null" }

            )
          )
        }
      }
    }
    return list
  }

  private fun resolveViaPiped(
    base: String,
    videoId: String,
    item: PlexoMediaItem,
    ownerManifest: PluginManifest?,
    client: OkHttpClient
  ): PlexoMediaItem? {
    return runCatching {
      client.newCall(Request.Builder().url("$base/streams/$videoId").build()).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        val obj = JSONObject(resp.body?.string().orEmpty())
        val variants = mutableListOf<QualityVariant>()

        val hls = obj.optString("hls")
        if (hls.startsWith("http")) {
          variants.add(QualityVariant("Auto (HLS)", hls))
        }

        val aStreams = obj.optJSONArray("audioStreams")
        var bestAudioUrl: String? = null
        var bestAudioScore = -1L
        if (aStreams != null) {
          for (i in 0 until aStreams.length()) {
            val a = aStreams.optJSONObject(i) ?: continue
            val url = a.optString("url")
            if (!url.startsWith("http")) continue
            val mime = a.optString("mimeType").lowercase()
            val bitrate = a.optLong("bitrate", 0L)
            val codecBonus = if (mime.contains("mp4") || mime.contains("m4a")) 1_000_000_000L else 0L
            val score = codecBonus + bitrate
            if (score > bestAudioScore) {
              bestAudioScore = score
              bestAudioUrl = url
            }
          }
        }

        val vStreams = obj.optJSONArray("videoStreams")
        val adaptiveByRes = linkedMapOf<Int, Pair<QualityVariant, Boolean>>()
        val muxedVariants = mutableListOf<QualityVariant>()
        if (vStreams != null) {
          for (i in 0 until vStreams.length()) {
            val s = vStreams.optJSONObject(i) ?: continue
            val videoOnly = s.optBoolean("videoOnly", true)
            val url = s.optString("url")
            val qLabel = s.optString("quality", "MP4").trim()
            if (!url.startsWith("http") || qLabel.isBlank()) continue
            val mime = s.optString("mimeType").lowercase()
            val res = Regex("""(\d{3,4})""").find(qLabel)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val niceLabel = if (res >= 2160) "2160p (4K) MP4" else "$qLabel MP4"
            if (!videoOnly) {
              muxedVariants.add(QualityVariant(niceLabel, url))
            } else if (bestAudioUrl != null && res > 0) {
              val isMp4 = mime.contains("mp4") || s.optString("format").equals("MPEG_4", ignoreCase = true)
              val existing = adaptiveByRes[res]
              if (existing == null || (!existing.second && isMp4)) {
                adaptiveByRes[res] = QualityVariant(niceLabel, url, audioUrl = bestAudioUrl) to isMp4
              }
            }
          }
        }

        adaptiveByRes.entries
          .sortedByDescending { it.key }
          .forEach { variants.add(it.value.first) }
        muxedVariants.forEach { mv ->
          if (variants.none { it.label == mv.label }) variants.add(mv)
        }

        val distinctVariants = variants.distinctBy { it.label }
        val chosen =
          distinctVariants.firstOrNull { it.audioUrl == null && !it.label.contains("HLS") }
            ?: distinctVariants.firstOrNull()
            ?: return@use null

        val subtitles = mutableListOf<SubtitleTrack>()
        val subArr = obj.optJSONArray("subtitles")
        if (subArr != null) {
          for (i in 0 until minOf(subArr.length(), 8)) {
            val sub = subArr.optJSONObject(i) ?: continue
            val url = sub.optString("url")
            if (url.startsWith("http")) {
              subtitles.add(
                SubtitleTrack(
                  label = sub.optString("name", sub.optString("code", "CC")),
                  languageCode = sub.optString("code", "en"),
                  url = url,
                  mimeType = sub.optString("mimeType", "text/vtt").ifBlank { "text/vtt" }
                )
              )
            }
          }
        }

        val chapters = mutableListOf<VideoChapter>()
        val chapArr = obj.optJSONArray("chapters")
        if (chapArr != null) {
          for (i in 0 until chapArr.length()) {
            val ch = chapArr.optJSONObject(i) ?: continue
            val chTitle = ch.optString("title").trim()
            val startSec = ch.optLong("start", -1L)
            if (chTitle.isNotBlank() && startSec >= 0L) {
              chapters.add(VideoChapter(title = chTitle, startMs = startSec * 1000L))
            }
          }
        }

        val relArr = obj.optJSONArray("relatedStreams")
        if (relArr != null && ownerManifest != null) {
          val relList = mutableListOf<PlexoMediaItem>()
          for (i in 0 until minOf(relArr.length(), 15)) {
            val r = relArr.optJSONObject(i) ?: continue
            val rId = r.optString("url").substringAfter("v=", "").substringBefore("&")
            if (rId.isBlank()) continue
            val rDur = r.optLong("duration", 0L)
            relList.add(
              PlexoMediaItem(
                id = "${ownerManifest.id}_$rId",
                uri = "youtube://$rId",
                title = r.optString("title", "Related Video"),
                creator = r.optString("uploaderName", "YouTube"),
                kind = if (rDur in 1L..68L) MediaKind.SHORT else MediaKind.VIDEO,
                durationMs = rDur.coerceAtLeast(0L) * 1000L,
                thumbnailPath = r.optString("thumbnail").ifBlank { "https://i.ytimg.com/vi/$rId/hqdefault.jpg" },
                isLocalFile = false,
                sourceLabel = ownerManifest.name,
                qualityLabel = "Auto",
                pluginId = ownerManifest.id,
                category = ownerManifest.categoryTag,
        viewCount = r.optLong("views", -1L), uploadedText = r.optString("uploadedDate").takeIf { it.isNotBlank() && it != "null" }

              )
            )
          }
          if (relList.isNotEmpty()) relatedCache[videoId] = relList
        }

        val durMs = obj.optLong("duration", 0L).let { if (it > 0L) it * 1000L else item.durationMs }
        item.copy(
          uri = chosen.url,
          audioUri = chosen.audioUrl ?: bestAudioUrl,
          title = obj.optString("title").ifBlank { item.title },
          creator = obj.optString("uploader").ifBlank { item.creator },
          durationMs = durMs,
          thumbnailPath = obj.optString("thumbnailUrl").ifBlank { item.thumbnailPath },
          qualityLabel = chosen.label,
          qualities = distinctVariants,
          subtitles = subtitles.ifEmpty { item.subtitles },
          chapters = chapters.ifEmpty { item.chapters }
        )
      }
    }.getOrNull()
  }

  private fun resolveViaInvidious(
    base: String,
    videoId: String,
    item: PlexoMediaItem,
    ownerManifest: PluginManifest?,
    client: OkHttpClient
  ): PlexoMediaItem? {
    return runCatching {
      client.newCall(Request.Builder().url("$base/api/v1/videos/$videoId").build()).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        val obj = JSONObject(resp.body?.string().orEmpty())
        val variants = mutableListOf<QualityVariant>()

        val hls = obj.optString("hlsUrl")
        if (hls.startsWith("http")) {
          variants.add(QualityVariant("Auto (HLS)", hls))
        }

        val adaptiveFormats = obj.optJSONArray("adaptiveFormats")
        var bestAudioUrl: String? = null
        var bestAudioScore = -1L
        val adaptiveByRes = linkedMapOf<Int, Pair<QualityVariant, Boolean>>()
        if (adaptiveFormats != null) {
          for (i in 0 until adaptiveFormats.length()) {
            val af = adaptiveFormats.optJSONObject(i) ?: continue
            val type = af.optString("type").lowercase()
            val url = af.optString("url")
            if (type.startsWith("audio/") && url.startsWith("http")) {
              val br = af.optString("bitrate").toLongOrNull() ?: af.optLong("bitrate", 0L)
              val bonus = if (type.contains("mp4") || type.contains("m4a")) 1_000_000_000L else 0L
              if (bonus + br > bestAudioScore) {
                bestAudioScore = bonus + br
                bestAudioUrl = url
              }
            }
          }
          if (bestAudioUrl != null) {
            for (i in 0 until adaptiveFormats.length()) {
              val af = adaptiveFormats.optJSONObject(i) ?: continue
              val type = af.optString("type").lowercase()
              val url = af.optString("url")
              val label = af.optString("qualityLabel")
              if (type.startsWith("video/") && url.startsWith("http") && label.isNotBlank()) {
                val res = Regex("""(\d{3,4})""").find(label)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                if (res > 0) {
                  val isMp4 = type.contains("mp4")
                  val niceLabel = if (res >= 2160) "2160p (4K) MP4" else "$label MP4"
                  val existing = adaptiveByRes[res]
                  if (existing == null || (!existing.second && isMp4)) {
                    adaptiveByRes[res] = QualityVariant(niceLabel, url, audioUrl = bestAudioUrl) to isMp4
                  }
                }
              }
            }
          }
        }
        adaptiveByRes.entries
          .sortedByDescending { it.key }
          .forEach { variants.add(it.value.first) }

        val formatStreams = obj.optJSONArray("formatStreams")
        if (formatStreams != null) {
          for (i in formatStreams.length() - 1 downTo 0) {
            val f = formatStreams.optJSONObject(i) ?: continue
            val url = f.optString("url")
            val label = f.optString("qualityLabel", "MP4")
            if (url.startsWith("http")) {
              val niceLabel = "$label MP4"
              if (variants.none { it.label == niceLabel }) {
                variants.add(QualityVariant(niceLabel, url))
              }
            }
          }
        }

        val distinctVariants = variants.distinctBy { it.label }
        val chosen =
          distinctVariants.firstOrNull { it.audioUrl == null && !it.label.contains("HLS") }
            ?: distinctVariants.firstOrNull()
            ?: return@use null

        val subtitles = mutableListOf<SubtitleTrack>()
        val captions = obj.optJSONArray("captions")
        if (captions != null) {
          for (i in 0 until minOf(captions.length(), 8)) {
            val cap = captions.optJSONObject(i) ?: continue
            val rel = cap.optString("url")
            val fullUrl = if (rel.startsWith("http")) rel else "$base$rel"
            if (rel.isNotBlank()) {
              subtitles.add(
                SubtitleTrack(
                  label = cap.optString("label", "CC"),
                  languageCode = cap.optString("languageCode", "en"),
                  url = fullUrl,
                  mimeType = "text/vtt"
                )
              )
            }
          }
        }

        val recArr = obj.optJSONArray("recommendedVideos")
        if (recArr != null && ownerManifest != null) {
          val relList = mutableListOf<PlexoMediaItem>()
          for (i in 0 until minOf(recArr.length(), 15)) {
            val r = recArr.optJSONObject(i) ?: continue
            val rId = r.optString("videoId")
            if (rId.isBlank()) continue
            val rDur = r.optLong("lengthSeconds", 0L)
            relList.add(
              PlexoMediaItem(
                id = "${ownerManifest.id}_$rId",
                uri = "youtube://$rId",
                title = r.optString("title", "Related Video"),
                creator = r.optString("author", "YouTube"),
                kind = if (rDur in 1L..68L) MediaKind.SHORT else MediaKind.VIDEO,
                durationMs = rDur.coerceAtLeast(0L) * 1000L,
                thumbnailPath = "https://i.ytimg.com/vi/$rId/hqdefault.jpg",
                isLocalFile = false,
                sourceLabel = ownerManifest.name,
                qualityLabel = "Auto",
                pluginId = ownerManifest.id,
                category = ownerManifest.categoryTag,
        viewCount = r.optLong("viewCount", -1L), uploadedText = r.optString("publishedText").takeIf { it.isNotBlank() && it != "null" }

              )
            )
          }
          if (relList.isNotEmpty()) relatedCache[videoId] = relList
        }

        val durMs = obj.optLong("lengthSeconds", 0L).let { if (it > 0L) it * 1000L else item.durationMs }
        item.copy(
          uri = chosen.url,
          audioUri = chosen.audioUrl ?: bestAudioUrl,
          title = obj.optString("title").ifBlank { item.title },
          creator = obj.optString("author").ifBlank { item.creator },
          durationMs = durMs,
          qualityLabel = chosen.label,
          qualities = distinctVariants,
          subtitles = subtitles.ifEmpty { item.subtitles }
        )
      }
    }.getOrNull()
  }

  /** YouTube's own reason the last direct request was refused (e.g. LOGIN_REQUIRED). */
  @Volatile private var lastPlayerReason: String? = null

  private const val WEB_VERSION = "2.20251120.01.00"
  private const val SAFARI_UA =
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Safari/605.1.15,gzip(gfe)"

  /** Plays through the trusted browser session (with the YouTube account, if signed in). */
  private fun resolveViaWebSession(
    videoId: String,
    item: PlexoMediaItem,
    client: OkHttpClient,
    makeSession: Boolean
  ): PlexoMediaItem? {
    if (makeSession) runCatching { YtSession.ensure() }
    if (YtSession.visitorData == null && !hasGoogleYouTubeSession()) return null
    return resolveViaInnerTubeProfile(videoId, item, client, "WEB", WEB_VERSION, SAFARI_UA, session = true)
  }

  private val innerTubeProfiles =
    listOf(
      Triple("ANDROID_VR", "1.60.19", "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"),
      Triple("IOS", "19.45.4", "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)"),
      Triple("ANDROID", "19.44.38", "com.google.android.youtube/19.44.38 (Linux; U; Android 14; en_US) gzip")
    )

  private fun resolveViaInnerTubeProfile(
    videoId: String,
    item: PlexoMediaItem,
    client: OkHttpClient,
    clientName: String,
    clientVersion: String,
    ua: String,
    session: Boolean = false
  ): PlexoMediaItem? {
    return runCatching {
      val visitor = YtSession.visitorData
      val cookieHeader = if (session) YtSession.cookies().ifBlank { youtubeCookies() } else ""
      val auth = if (session && cookieHeader.isNotBlank()) authHeaderFor(cookieHeader) else null
      val payload =
        JSONObject().apply {
          put("videoId", videoId)
          put(
            "context",
            JSONObject().put(
              "client",
              JSONObject()
                .put("clientName", clientName)
                .put("clientVersion", clientVersion)
                .apply { if (!session) put("androidSdkVersion", 34) }
                .put("hl", com.example.core.NetSettings.region.value.language)
                .put("gl", com.example.core.NetSettings.region.value.country)
                .apply { visitor?.let { put("visitorData", it) } }
            )
          )
        }.toString()
      val req =
        Request.Builder()
          .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
          .header("User-Agent", ua)
          .header("Origin", "https://www.youtube.com")
          .apply {
            visitor?.let { header("X-Goog-Visitor-Id", it) }
            if (session) {
              header("X-YouTube-Client-Name", "1")
              header("X-YouTube-Client-Version", clientVersion)
              header("Referer", "https://www.youtube.com/watch?v=$videoId")
              if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader)
              auth?.let {
                header("Authorization", it)
                header("X-Origin", "https://www.youtube.com")
                header("X-Goog-AuthUser", "0")
              }
            }
          }
          .post(payload.toRequestBody("application/json".toMediaType()))
          .build()

      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        val root = JSONObject(resp.body?.string().orEmpty())
        root.optJSONObject("playabilityStatus")?.let { ps ->
          val st = ps.optString("status")
          if (st.isNotBlank() && st != "OK") lastPlayerReason = "$st: ${ps.optString("reason")}"
        }
        val streamingData = root.optJSONObject("streamingData") ?: return@use null
        // The browser session can only use YouTube's HLS stream (its other links are locked).
        if (session && !streamingData.optString("hlsManifestUrl").startsWith("http")) return@use null
        val variants = mutableListOf<QualityVariant>()

        val hls = streamingData.optString("hlsManifestUrl")
        if (hls.startsWith("http")) {
          variants.add(QualityVariant("Auto (HLS)", hls))
        }

        val adaptiveFormats = streamingData.optJSONArray("adaptiveFormats")
        var bestAudio: String? = null
        var bestAudioScore = -1L
        val adaptiveByRes = linkedMapOf<Int, Pair<QualityVariant, Boolean>>()
        if (adaptiveFormats != null) {
          for (i in 0 until adaptiveFormats.length()) {
            val af = adaptiveFormats.optJSONObject(i) ?: continue
            val mime = af.optString("mimeType").lowercase()
            val url = af.optString("url")
            val bitrate = af.optLong("bitrate", 0L)
            val codecBonus = if (mime.contains("mp4") || mime.contains("m4a")) 1_000_000_000L else 0L
            if (mime.startsWith("audio/") && url.startsWith("http") && (codecBonus + bitrate) > bestAudioScore) {
              bestAudio = url
              bestAudioScore = codecBonus + bitrate
            }
          }
          if (bestAudio != null) {
            for (i in adaptiveFormats.length() - 1 downTo 0) {
              val af = adaptiveFormats.optJSONObject(i) ?: continue
              val mime = af.optString("mimeType").lowercase()
              val url = af.optString("url")
              val label = af.optString("qualityLabel")
              if (mime.startsWith("video/") && url.startsWith("http") && label.isNotBlank()) {
                val res = Regex("""(\d{3,4})""").find(label)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                if (res > 0) {
                  val isMp4 = mime.contains("mp4")
                  val niceLabel = if (res >= 2160) "2160p (4K) MP4" else "$label MP4"
                  val existing = adaptiveByRes[res]
                  if (existing == null || (!existing.second && isMp4)) {
                    adaptiveByRes[res] = QualityVariant(niceLabel, url, audioUrl = bestAudio) to isMp4
                  }
                }
              }
            }
          }
        }

        adaptiveByRes.entries
          .sortedByDescending { it.key }
          .forEach { variants.add(it.value.first) }

        val formats = streamingData.optJSONArray("formats")
        if (formats != null) {
          for (i in formats.length() - 1 downTo 0) {
            val f = formats.optJSONObject(i) ?: continue
            val url = f.optString("url")
            val label = f.optString("qualityLabel", "MP4")
            if (url.startsWith("http")) {
              val niceLabel = "$label MP4"
              if (variants.none { it.label == niceLabel }) {
                variants.add(QualityVariant(niceLabel, url))
              }
            }
          }
        }

        val distinct = variants.distinctBy { it.label }
        val chosen =
          distinct.firstOrNull { it.audioUrl == null && !it.label.contains("HLS") }
            ?: distinct.firstOrNull()
            ?: return@use null
        val videoDetails = root.optJSONObject("videoDetails")
        val durSec = videoDetails?.optString("lengthSeconds")?.toLongOrNull() ?: 0L
        item.copy(
          uri = chosen.url,
          audioUri = chosen.audioUrl,
          title = videoDetails?.optString("title")?.ifBlank { null } ?: item.title,
          creator = videoDetails?.optString("author")?.ifBlank { null } ?: item.creator,
          durationMs = if (durSec > 0L) durSec * 1000L else item.durationMs,
          qualityLabel = chosen.label,
          qualities = distinct
        )
      }
    }.getOrNull()
  }

  private fun fetchYouTubeRssFallback(
    manifest: PluginManifest,
    client: OkHttpClient
  ): List<PlexoMediaItem> {
    val futures =
      openChannelFeeds.take(4).map { (defaultAuthor, channelId) ->
        racePool.submit(
          Callable<List<PlexoMediaItem>> {
            val channelItems = mutableListOf<PlexoMediaItem>()
            runCatching {
              val url = "https://www.youtube.com/feeds/videos.xml?channel_id=$channelId"
              client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val xml = resp.body?.string().orEmpty()
                val parser = Xml.newPullParser()
                parser.setInput(StringReader(xml))
                var inEntry = false
                var tag = ""
                var vid = ""
                var title = ""
                var author = defaultAuthor
                var event = parser.eventType
                var addedFromChannel = 0

                while (event != XmlPullParser.END_DOCUMENT && addedFromChannel < 4) {
                  when (event) {
                    XmlPullParser.START_TAG -> {
                      tag = parser.name.lowercase()
                      if (tag == "entry") {
                        inEntry = true
                        vid = ""
                        title = ""
                        author = defaultAuthor
                      }
                    }
                    XmlPullParser.TEXT -> {
                      val txt = parser.text?.trim().orEmpty()
                      if (inEntry && txt.isNotBlank()) {
                        when {
                          tag.endsWith("videoid") -> vid = txt
                          tag == "title" && title.isBlank() -> title = txt
                          tag == "name" -> author = txt
                        }
                      }
                    }
                    XmlPullParser.END_TAG -> {
                      if (parser.name.lowercase() == "entry") {
                        inEntry = false
                        if (vid.isNotBlank() && title.isNotBlank()) {
                          channelItems.add(
                            PlexoMediaItem(
                              id = "${manifest.id}_$vid",
                              uri = "youtube://$vid",
                              title = title,
                              creator = author,
                              kind = MediaKind.VIDEO,
                              durationMs = 0L,
                              thumbnailPath = "https://i.ytimg.com/vi/$vid/hqdefault.jpg",
                              isLocalFile = false,
                              sourceLabel = manifest.name,
                              qualityLabel = "Auto",
                              pluginId = manifest.id,
                              category = manifest.categoryTag
                            )
                          )
                          addedFromChannel++
                        }
                      }
                      tag = ""
                    }
                  }
                  event = parser.next()
                }
              }
            }
            channelItems
          }
        )
      }
    val channelGroups =
      futures.map { runCatching { it.get(4, TimeUnit.SECONDS) }.getOrDefault(emptyList()) }
        .filter { it.isNotEmpty() }
    val maxPerChannel = channelGroups.maxOfOrNull { it.size } ?: 0
    val interleaved = ArrayList<PlexoMediaItem>(channelGroups.sumOf { it.size })
    for (idx in 0 until maxPerChannel) {
      for (group in channelGroups) {
        if (idx < group.size) {
          interleaved.add(group[idx])
        }
      }
    }
    return interleaved
  }

  private fun searchYouTubeHtmlFallback(
    query: String,
    manifest: PluginManifest,
    client: OkHttpClient
  ): List<PlexoMediaItem> {
    val results = mutableListOf<PlexoMediaItem>()
    runCatching {
      val searchUrl = "https://www.youtube.com/results?search_query=${Uri.encode(query)}"
      val req =
        Request.Builder()
          .url(searchUrl)
          .header(
            "User-Agent",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
          )
          .header("Cookie", "CONSENT=YES+cb")
          .header("Accept-Language", "en-US,en;q=0.9")
          .build()
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList()
        val html = resp.body?.string().orEmpty()
        val videoMatchRegex =
          Regex(""""videoRenderer":\{"videoId":"([A-Za-z0-9_-]{11})".*?"title":\{"runs":\[\{"text":"([^"]+)"""")
        videoMatchRegex.findAll(html).take(16).forEach { m ->
          val vid = m.groupValues[1]
          val rawTitle = m.groupValues[2].replace("\\u0026", "&").replace("\\\"", "\"")
          if (results.none { it.uri == "youtube://$vid" }) {
            results.add(
              PlexoMediaItem(
                id = "${manifest.id}_$vid",
                uri = "youtube://$vid",
                title = rawTitle,
                creator = "YouTube",
                kind = MediaKind.VIDEO,
                durationMs = 0L,
                thumbnailPath = "https://i.ytimg.com/vi/$vid/hqdefault.jpg",
                isLocalFile = false,
                sourceLabel = manifest.name,
                qualityLabel = "Auto",
                pluginId = manifest.id,
                category = manifest.categoryTag
              )
            )
          }
        }
      }
    }
    return results
  }

  /** The account's Subscriptions feed (newest uploads from channels the user follows on YouTube). */
  fun fetchSubscriptionFeed(plugin: InstalledPlugin, client: OkHttpClient): List<PlexoMediaItem> {
    googleStatus = ""
    if (!(plugin.isGoogleSignedIn || hasGoogleYouTubeSession())) return emptyList()
    val body = signedInBrowse("FEsubscriptions", client, onError = { googleStatus = it })
    if (body.isBlank()) return emptyList()
    val out = parseYouTubeVideos(body, plugin.manifest, "Subscriptions", plugin.manifest.name)
    return out.take(30)
  }

  /** One of the account's own playlists (or Watch later, id "WL"), read only. */
  data class AccountPlaylist(val id: String, val title: String, val videos: List<PlexoMediaItem>)

  private fun eachJsonObject(any: Any?, f: (JSONObject) -> Unit) {
    when (any) {
      is JSONObject -> { f(any); val keys = any.keys(); while (keys.hasNext()) eachJsonObject(any.opt(keys.next()), f) }
      is org.json.JSONArray -> for (i in 0 until any.length()) eachJsonObject(any.opt(i), f)
    }
  }

  private fun textOf(o: JSONObject?): String? =
    o?.optString("simpleText")?.takeIf { it.isNotBlank() }
      ?: o?.optJSONArray("runs")?.let { r -> (0 until r.length()).joinToString("") { r.optJSONObject(it)?.optString("text").orEmpty() } }?.takeIf { it.isNotBlank() }
      ?: o?.optString("content")?.takeIf { it.isNotBlank() }

  /** Every video of one of the account's playlists ("WL" = Watch later), up to about 800. */
  private fun accountPlaylistVideos(id: String, plugin: InstalledPlugin, client: OkHttpClient): List<PlexoMediaItem> {
    val out = LinkedHashMap<String, PlexoMediaItem>()
    var body = signedInBrowse("VL$id", client)
    var pages = 0
    while (body.isNotBlank() && pages++ < 8) {
      val root = runCatching { JSONObject(body) }.getOrNull() ?: break
      var next: String? = null
      eachJsonObject(root) { o ->
        o.optJSONObject("playlistVideoRenderer")?.let { v ->
          val vid = v.optString("videoId")
          val title = textOf(v.optJSONObject("title"))
          if (vid.length == 11 && title != null && vid !in out) {
            val by = v.optJSONObject("shortBylineText")
            val chan = textOf(by)
            val chanId = by?.optJSONArray("runs")?.optJSONObject(0)?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
            out[vid] = PlexoMediaItem(
              id = "${plugin.manifest.id}_$vid",
              uri = "youtube://$vid",
              title = title,
              creator = chan ?: "YouTube",
              creatorUrl = chanId?.takeIf { it.startsWith("UC") }?.let { "https://www.youtube.com/channel/$it" },
              kind = MediaKind.VIDEO,
              durationMs = (v.optString("lengthSeconds").toLongOrNull() ?: 0L) * 1000L,
              thumbnailPath = "https://i.ytimg.com/vi/$vid/hqdefault.jpg",
              isLocalFile = false,
              sourceLabel = plugin.manifest.name,
              qualityLabel = "Auto",
              pluginId = plugin.manifest.id,
              category = "YouTube playlist"
            )
          }
        }
        o.optJSONObject("continuationCommand")?.optString("token")?.takeIf { it.isNotBlank() }?.let { next = it }
      }
      // Newer layout without playlistVideoRenderer: read the lockups instead.
      if (out.isEmpty() && pages == 1) parseYouTubeVideos(body, plugin.manifest, "YouTube playlist", plugin.manifest.name).forEach { out[it.id] = it }
      val token = next ?: break
      body = signedInBrowse(null, client, continuation = token)
    }
    return out.values.toList()
  }

  /** A channel the signed-in account subscribes to. */
  data class AccountChannel(val id: String, val name: String, val avatar: String?)

  /** The account's subscribed channels, with their pictures (empty when not signed in). */
  fun fetchAccountChannels(plugin: InstalledPlugin, client: OkHttpClient): List<AccountChannel> {
    if (!(plugin.isGoogleSignedIn || hasGoogleYouTubeSession())) return emptyList()
    val out = LinkedHashMap<String, AccountChannel>()
    var body = signedInBrowse("FEchannels", client)
    var pages = 0
    while (body.isNotBlank() && pages++ < 6) {
      val root = runCatching { JSONObject(body) }.getOrNull() ?: break
      var next: String? = null
      eachJsonObject(root) { o ->
        o.optJSONObject("channelRenderer")?.let { c ->
          val id = c.optString("channelId")
          val name = textOf(c.optJSONObject("title"))
          val thumbs = c.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
          val url = thumbs?.optJSONObject(thumbs.length() - 1)?.optString("url")?.let { if (it.startsWith("//")) "https:$it" else it }
          if (id.startsWith("UC") && !name.isNullOrBlank()) out.putIfAbsent(id, AccountChannel(id, name, url))
        }
        o.optJSONObject("continuationCommand")?.optString("token")?.takeIf { it.isNotBlank() }?.let { next = it }
      }
      val token = next ?: break
      body = signedInBrowse(null, client, continuation = token)
    }
    return out.values.toList()
  }

  /** The account's own playlists and Watch later, read only (empty when not signed in). */
  fun fetchAccountPlaylists(plugin: InstalledPlugin, client: OkHttpClient): List<AccountPlaylist> {
    if (!(plugin.isGoogleSignedIn || hasGoogleYouTubeSession())) return emptyList()
    val out = ArrayList<AccountPlaylist>()
    accountPlaylistVideos("WL", plugin, client).takeIf { it.isNotEmpty() }?.let { out += AccountPlaylist("WL", "Watch later", it) }
    val lists = LinkedHashMap<String, String>()
    for (browse in listOf("FEplaylist_aggregation", "FElibrary")) {
      val body = signedInBrowse(browse, client)
      val root = runCatching { JSONObject(body) }.getOrNull() ?: continue
      eachJsonObject(root) { o ->
        o.optJSONObject("lockupViewModel")?.let { l ->
          val id = l.optString("contentId")
          val type = l.optString("contentType")
          val title = l.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")?.optJSONObject("title")?.optString("content")
          if (id.isNotBlank() && (type.contains("PLAYLIST") || id.startsWith("PL")) && !title.isNullOrBlank()) lists.putIfAbsent(id, title)
        }
        for (k in listOf("gridPlaylistRenderer", "playlistRenderer")) {
          o.optJSONObject(k)?.let { r ->
            val id = r.optString("playlistId")
            val title = textOf(r.optJSONObject("title"))
            if (id.isNotBlank() && !title.isNullOrBlank()) lists.putIfAbsent(id, title)
          }
        }
      }
      if (lists.isNotEmpty()) break
    }
    lists.filterKeys { it != "WL" && it != "LL" && !it.startsWith("RD") }.entries.take(30).forEach { (id, title) ->
      val vids = accountPlaylistVideos(id, plugin, client)
      if (vids.isNotEmpty()) out += AccountPlaylist(id, title, vids)
    }
    return out
  }

  private fun extractVideosFromRawYouTubePayload(
    raw: String,
    manifest: PluginManifest,
    isPersonalized: Boolean
  ): List<PlexoMediaItem> {
    val results = mutableListOf<PlexoMediaItem>()
    val seenIds = mutableSetOf<String>()
    val rendererRegex =
      Regex(
        """"videoRenderer":\{"videoId":"([A-Za-z0-9_-]{11})".*?"title":\{(?:"runs":\[\{"text":"([^"]+)"|"simpleText":"([^"]+)")"""
      )
    rendererRegex.findAll(raw).take(30).forEach { m ->
      val vid = m.groupValues[1]
      val titleRaw = (m.groupValues[2].ifBlank { m.groupValues[3] })
        .replace("\\u0026", "&")
        .replace("\\\"", "\"")
      if (vid.isNotBlank() && titleRaw.isNotBlank() && seenIds.add(vid)) {
        results.add(
          PlexoMediaItem(
            id = "${manifest.id}_$vid",
            uri = "youtube://$vid",
            title = titleRaw,
            creator = if (isPersonalized) "YouTube • For You" else "YouTube",
            kind = MediaKind.VIDEO,
            durationMs = 0L,
            thumbnailPath = "https://i.ytimg.com/vi/$vid/hqdefault.jpg",
            isLocalFile = false,
            sourceLabel = if (isPersonalized) "YouTube • Signed In" else manifest.name,
            qualityLabel = "Auto",
            pluginId = manifest.id,
            category = if (isPersonalized) "For You" else manifest.categoryTag
          )
        )
      }
    }
    return results
  }

  private fun extractCookieValue(cookieHeader: String, key: String): String? {
    return cookieHeader
      .split(";")
      .map { it.trim() }
      .firstOrNull { it.startsWith("$key=") }
      ?.substringAfter("=")
      ?.trim()
      ?.takeIf { it.isNotBlank() }
  }

  private fun computeSapisidHashHeader(sapisid: String, origin: String): String {
    val ts = System.currentTimeMillis() / 1000L
    val input = "$ts $sapisid $origin"
    val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
    val hex = digest.joinToString("") { "%02x".format(it) }
    return "SAPISIDHASH ${ts}_$hex"
  }

  /** What went wrong the last time the signed-in feeds were fetched (shown to the user). */
  @Volatile var googleStatus: String = ""

  private const val WEB_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
  private const val WEB_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36"

  /** All three hash flavours YouTube accepts, built from whichever auth cookies exist. */
  private fun authHeaderFor(cookieHeader: String): String? {
    val origin = "https://www.youtube.com"
    val ts = System.currentTimeMillis() / 1000L
    fun h(v: String): String {
      val d = MessageDigest.getInstance("SHA-1").digest("$ts $v $origin".toByteArray(Charsets.UTF_8))
      return "${ts}_" + d.joinToString("") { "%02x".format(it) }
    }
    val plain = extractCookieValue(cookieHeader, "SAPISID")
    val p1 = extractCookieValue(cookieHeader, "__Secure-1PAPISID")
    val p3 = extractCookieValue(cookieHeader, "__Secure-3PAPISID")
    val parts = mutableListOf<String>()
    (plain ?: p3)?.let { parts += "SAPISIDHASH ${h(it)}" }
    p1?.let { parts += "SAPISID1PHASH ${h(it)}" }
    p3?.let { parts += "SAPISID3PHASH ${h(it)}" }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" ")
  }

  @Volatile var googleHomeStatus: String = ""
  @Volatile private var homeContinuation: String? = null

  private fun youtubeCookies(): String {
    val cm = CookieManager.getInstance()
    return listOf("https://www.youtube.com", "https://m.youtube.com")
      .map { runCatching { cm.getCookie(it) }.getOrNull().orEmpty() }
      .firstOrNull { it.contains("SAPISID") || it.contains("PAPISID") }
      .orEmpty()
  }

  /**
   * Signed-in calls use their own plain connection. The shared one rewrites every request to
   * identify as "PlexoAndroid", and YouTube ignores a login that arrives from an unknown app.
   */
  private val signedInClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
      .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
      .callTimeout(25, java.util.concurrent.TimeUnit.SECONDS)
      .followRedirects(true)
      .build()
  }

  @Suppress("UNUSED_PARAMETER")
  private fun patient(client: OkHttpClient): OkHttpClient = signedInClient

  /** Signed-in browse request (FEwhat_to_watch, FEsubscriptions, or a continuation). Returns raw JSON or "". */
  private fun signedInBrowse(
    browseId: String?,
    client: OkHttpClient,
    continuation: String? = null,
    onError: (String) -> Unit = {}
  ): String {
    val cookieHeader = youtubeCookies()
    val auth = authHeaderFor(cookieHeader)
    if (cookieHeader.isBlank() || auth == null) {
      onError("Signed in, but YouTube login cookies are missing. Sign in again from the Plugins tab.")
      return ""
    }
    val payload =
      JSONObject().apply {
        if (continuation != null) put("continuation", continuation) else put("browseId", browseId)
        put(
          "context",
          JSONObject()
            .put(
              "client",
              JSONObject().put("clientName", "WEB").put("clientVersion", "2.20250101.00.00").put("hl", com.example.core.NetSettings.region.value.language).put("gl", com.example.core.NetSettings.region.value.country)
                .apply { homeVisitorData?.let { put("visitorData", it) } }
            )
            .put("user", JSONObject().put("lockedSafetyMode", false))
        )
      }.toString()
    val req =
      Request.Builder()
        .url("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false&key=$WEB_KEY")
        .header("Cookie", cookieHeader)
        .header("Authorization", auth)
        .header("Origin", "https://www.youtube.com")
        .header("X-Origin", "https://www.youtube.com")
        .header("Referer", "https://www.youtube.com/")
        .header("X-Goog-AuthUser", "0")
        .header("X-Youtube-Client-Name", "1")
        .header("X-Youtube-Client-Version", "2.20250101.00.00")
        .header("User-Agent", DESKTOP_UA)
        .apply { homeVisitorData?.let { header("X-Goog-Visitor-Id", it) } }
        .post(payload.toRequestBody("application/json".toMediaType()))
        .build()
    return runCatching {
      patient(client).newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) {
          onError("YouTube refused the signed-in request (HTTP ${resp.code}).")
          ""
        } else resp.body?.string().orEmpty()
      }
    }.getOrElse {
      onError("Could not reach YouTube: ${it.message}")
      ""
    }
  }

  private const val DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"

  @Volatile private var homeVisitorData: String? = null

  private fun rememberContinuation(raw: String) {
    // The "load more" marker at the end of the list, not the filter chips at the top.
    homeContinuation =
      Regex("""continuationItemRenderer":\{.{0,600}?"continuationCommand":\{"token":"([^"]+)"""")
        .findAll(raw).lastOrNull()?.groupValues?.get(1)
        ?: Regex(""""continuationCommand":\{"token":"([^"]+)"""").findAll(raw).lastOrNull()?.groupValues?.get(1)
    Regex(""""visitorData":"([^"]+)"""").find(raw)?.groupValues?.get(1)?.let { homeVisitorData = it.replace("\\u003d", "=").replace("%3D", "=") }
  }

  /** The signed-in account's own YouTube home page, exactly as YouTube recommends it. */
  private fun fetchPersonalizedYouTubeFeed(
    manifest: PluginManifest,
    client: OkHttpClient
  ): List<PlexoMediaItem> {
    googleHomeStatus = ""
    var body = signedInBrowse("FEwhat_to_watch", client, onError = { googleHomeStatus = it })
    var items = if (body.isBlank()) emptyList() else parseYouTubeVideos(body, manifest, "For You", manifest.name)
    if (items.isEmpty()) {
      // Second route: the normal youtube.com home page, read with the account's cookies.
      body =
        runCatching {
          val req =
            Request.Builder()
              .url("https://www.youtube.com/")
              .header("Cookie", youtubeCookies())
              .header("User-Agent", DESKTOP_UA)
              .header("Accept-Language", "en-US,en;q=0.9")
              .build()
          patient(client).newCall(req).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
        }.getOrDefault("")
      items = if (body.isBlank()) emptyList() else parseYouTubeVideos(body, manifest, "For You", manifest.name)
    }
    var seenLoggedIn = body.contains("\"LOGGED_IN\":true") || body.contains("\"logged_in\",\"value\":\"1\"")
    if (items.isEmpty()) {
      // Third route: the mobile site, the same one the sign-in window used.
      val mobile =
        runCatching {
          val req =
            Request.Builder()
              .url("https://m.youtube.com/")
              .header("Cookie", youtubeCookies())
              .header("User-Agent", WEB_UA)
              .header("Accept-Language", "en-US,en;q=0.9")
              .build()
          patient(client).newCall(req).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
        }.getOrDefault("")
      if (mobile.isNotBlank()) {
        // The mobile page hides its data behind \x22-style escapes.
        val decoded =
          mobile.replace("\\x22", "\"").replace("\\x7b", "{").replace("\\x7d", "}")
            .replace("\\x5b", "[").replace("\\x5d", "]").replace("\\x3d", "=").replace("\\/", "/")
        seenLoggedIn = seenLoggedIn || decoded.contains("\"LOGGED_IN\":true") || decoded.contains("\"logged_in\",\"value\":\"1\"")
        items = parseYouTubeVideos(decoded, manifest, "For You", manifest.name)
        if (items.isNotEmpty()) body = decoded
      }
    }
    if (items.isNotEmpty()) {
      googleHomeStatus = ""
      rememberContinuation(body)
      rememberChips(body)
    } else if (googleHomeStatus.isBlank()) {
      googleHomeStatus =
        if (seenLoggedIn)
          "YouTube sees your login but sent no recommendations. This happens when the account's watch history is off or the account is brand new."
        else
          "YouTube did not accept the saved login. Open Plugins, sign out of YouTube, then sign in again."
    }
    return items.take(40)
  }

  /** The next page of the signed-in home feed (empty when signed out or at the end). */
  fun fetchPersonalizedMore(plugin: InstalledPlugin, client: OkHttpClient): List<PlexoMediaItem> {
    if (!(plugin.isGoogleSignedIn || hasGoogleYouTubeSession())) return emptyList()
    val token = homeContinuation
    if (token != null) {
      val body = signedInBrowse(null, client, continuation = token)
      if (body.isNotBlank()) {
        val next = parseYouTubeVideos(body, plugin.manifest, "For You", plugin.manifest.name)
        rememberContinuation(body)
        if (next.isNotEmpty()) return next
      }
    }
    // No further page: ask YouTube for a fresh home page, which brings new recommendations.
    val fresh = signedInBrowse("FEwhat_to_watch", client)
    if (fresh.isBlank()) return emptyList()
    rememberContinuation(fresh)
    return parseYouTubeVideos(fresh, plugin.manifest, "For You", plugin.manifest.name)
  }

  // ---- Channel extras: sorted videos, search inside a channel, posts ----

  private fun channelBrowse(channelId: String, params: String?, query: String? = null, continuation: String? = null): String {
    val f = JSONObject()
    if (continuation != null) f.put("continuation", continuation)
    else {
      f.put("browseId", channelId)
      if (params != null) f.put("params", params)
      if (query != null) f.put("query", query)
    }
    return innertubePost("browse", f)
  }

  private fun lastContinuation(raw: String): String? =
    Regex("""continuationItemRenderer":\{.{0,600}?"continuationCommand":\{"token":"([^"]+)"""")
      .findAll(raw).lastOrNull()?.groupValues?.get(1)

  /**
   * A channel's Courses (YouTube's free course playlists), if it has any. The Courses section isn't in
   * every channel, so its address is read from the channel page itself.
   */
  fun channelCourses(channelId: String): List<com.example.player.ChannelPlaylist> =
    runCatching {
      val home = JSONObject(channelBrowse(channelId, null))
      // Find the "Courses" tab and the code that opens it.
      var params: String? = null
      walkJson(home) { o ->
        val tab = o.optJSONObject("tabRenderer") ?: return@walkJson
        val url = tab.optJSONObject("endpoint")?.optJSONObject("commandMetadata")?.optJSONObject("webCommandMetadata")?.optString("url").orEmpty()
        if (url.endsWith("/courses") || tab.optString("title").equals("Courses", ignoreCase = true)) {
          params = tab.optJSONObject("endpoint")?.optJSONObject("browseEndpoint")?.optString("params")?.takeIf { it.isNotBlank() }
        }
      }
      val p = params ?: return@runCatching emptyList<com.example.player.ChannelPlaylist>()
      val page = JSONObject(channelBrowse(channelId, p))
      val out = LinkedHashMap<String, com.example.player.ChannelPlaylist>()
      walkJson(page) { o ->
        // Newer layout: lockupViewModel; older: gridPlaylistRenderer / playlistRenderer.
        o.optJSONObject("lockupViewModel")?.let { l ->
          val id = l.optString("contentId")
          if (id.startsWith("PL") || id.startsWith("OL") || l.optString("contentType").contains("PLAYLIST")) {
            val meta = l.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
            val title = meta?.optJSONObject("title")?.optString("content").orEmpty()
            var thumb: String? = null
            var count = 0L
            walkJson(l.optJSONObject("contentImage") ?: JSONObject()) { c ->
              if (thumb == null) c.optJSONArray("sources")?.optJSONObject(0)?.optString("url")?.takeIf { it.startsWith("http") }?.let { thumb = it }
              c.optString("text").takeIf { it.isNotBlank() }?.let { t ->
                Regex("(\\d[\\d,]*)").find(t)?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull()?.let { if (count == 0L) count = it }
              }
            }
            if (title.isNotBlank()) out.putIfAbsent(id, com.example.player.ChannelPlaylist(title, "https://www.youtube.com/playlist?list=$id", thumb, count))
          }
        }
        val r = o.optJSONObject("gridPlaylistRenderer") ?: o.optJSONObject("playlistRenderer")
        if (r != null) {
          val id = r.optString("playlistId")
          val title = r.optJSONObject("title")?.let { t -> t.optString("simpleText").ifBlank { t.optJSONArray("runs")?.optJSONObject(0)?.optString("text").orEmpty() } }.orEmpty()
          val thumbs = r.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            ?: r.optJSONArray("thumbnails")?.optJSONObject(0)?.optJSONArray("thumbnails")
          val thumb = thumbs?.optJSONObject((thumbs.length() - 1).coerceAtLeast(0))?.optString("url")
          val countText = (r.optJSONObject("videoCountText") ?: r.optJSONObject("videoCountShortText"))?.toString().orEmpty()
          val count = Regex("(\\d[\\d,]*)").find(countText)?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull() ?: 0L
          if (id.isNotBlank() && title.isNotBlank()) out.putIfAbsent(id, com.example.player.ChannelPlaylist(title, "https://www.youtube.com/playlist?list=$id", thumb, count))
        }
      }
      out.values.toList()
    }.getOrDefault(emptyList())

  private fun walkJson(node: Any?, visit: (JSONObject) -> Unit) {
    when (node) {
      is JSONObject -> {
        visit(node)
        node.keys().forEach { k -> walkJson(node.opt(k), visit) }
      }
      is org.json.JSONArray -> for (i in 0 until node.length()) walkJson(node.opt(i), visit)
    }
  }

  /** The sort choices of a channel's Videos section (Latest, Popular, Oldest), each with its token. */
  fun channelVideoSorts(channelId: String): List<Pair<String, String>> {
    val body = channelBrowse(channelId, "EgZ2aWRlb3PyBgQKAjoA")
    val out = LinkedHashMap<String, String>()
    val token = Regex(""""continuationCommand":\{"token":"([^"]+)"""")
    val text = Regex(""""text":(?:\{(?:"runs":\[\{"text":"|"simpleText":")|")([^"]+)"""")
    (body.split("\"chipCloudChipRenderer\":{").drop(1) + body.split("\"chipViewModel\":{").drop(1)).forEach { full ->
      val c = full.take(2500)
      val label = text.find(c)?.groupValues?.get(1) ?: return@forEach
      val t = token.find(c)?.groupValues?.get(1) ?: return@forEach
      if (label.length <= 20) out.putIfAbsent(label, t)
    }
    return out.entries.map { it.key to it.value }
  }

  /** A page of channel videos reached through a token (a sort choice, or "more of the same"). */
  fun channelVideosByToken(
    plugin: InstalledPlugin,
    token: String,
    channelName: String
  ): Pair<List<PlexoMediaItem>, String?> {
    val body = channelBrowse("", null, continuation = token)
    if (body.isBlank()) return emptyList<PlexoMediaItem>() to null
    val items =
      parseYouTubeVideos(body, plugin.manifest, plugin.manifest.categoryTag, plugin.manifest.name)
        .map { if (it.creator == "YouTube") it.copy(creator = channelName) else it }
    return items to lastContinuation(body)
  }

  /** Searches only inside one channel. */
  fun searchInChannel(plugin: InstalledPlugin, channelId: String, query: String, channelName: String): List<PlexoMediaItem> {
    val body = channelBrowse(channelId, "EgZzZWFyY2jyBgQKAloA", query = query)
    if (body.isBlank()) return emptyList()
    return parseYouTubeVideos(body, plugin.manifest, plugin.manifest.categoryTag, plugin.manifest.name)
      .map { if (it.creator == "YouTube") it.copy(creator = channelName) else it }
  }

  /** The channel's community posts (text, picture, when). */
  fun channelPosts(channelId: String): List<com.example.player.ChannelPost> {
    var body = channelBrowse(channelId, "EgVwb3N0c_IGBAoCSgA%3D")
    if (!body.contains("backstagePostRenderer")) body = channelBrowse(channelId, "Egljb21tdW5pdHnyBgQKAkoA")
    val uni = Regex("""\\u([0-9a-fA-F]{4})""")
    fun clean(t: String) =
      uni.replace(t) { it.groupValues[1].toInt(16).toChar().toString() }
        .replace("\\n", "\n").replace("\\\"", "\"").replace("\\/", "/")
    val textRx = Regex(""""text":"((?:[^"\\]|\\.)*)"""")
    val whenRx = Regex(""""publishedTimeText":\{"runs":\[\{"text":"([^"]+)"""")
    val imgRx = Regex(""""url":"(https:[^"]+)"""")
    return body.split("\"backstagePostRenderer\":{").drop(1).mapNotNull { full ->
      val chunk = full.take(14000)
      val idx = chunk.indexOf("\"contentText\":{")
      val textPart =
        if (idx >= 0) {
          val end = listOf(chunk.indexOf("\"expandButton\"", idx), chunk.indexOf("\"backstageAttachment\"", idx), chunk.indexOf("\"publishedTimeText\"", idx))
            .filter { it > idx }.minOrNull() ?: (idx + 4000).coerceAtMost(chunk.length)
          textRx.findAll(chunk.substring(idx, end)).joinToString("") { clean(it.groupValues[1]) }
        } else ""
      val imgIdx = chunk.indexOf("\"backstageImageRenderer\"")
      val image =
        if (imgIdx >= 0) imgRx.findAll(chunk.substring(imgIdx, (imgIdx + 2500).coerceAtMost(chunk.length))).lastOrNull()?.groupValues?.get(1)?.let { clean(it) }
        else null
      if (textPart.isBlank() && image == null) null
      else com.example.player.ChannelPost(text = textPart.trim(), image = image, time = whenRx.find(chunk)?.groupValues?.get(1).orEmpty())
    }
  }

  // ---- Home topic chips ----

  /** The topic chips YouTube shows above the signed-in home feed: label to "show this topic" token. */
  @Volatile var homeChips: List<Pair<String, String>> = emptyList()

  private fun rememberChips(raw: String) {
    val found = LinkedHashMap<String, String>()
    val token = Regex(""""continuationCommand":\{"token":"([^"]+)"""")
    val oldText = Regex(""""text":\{(?:"runs":\[\{"text":"|"simpleText":")((?:[^"\\]|\\.)+)"""")
    raw.split("\"chipCloudChipRenderer\":{").drop(1).forEach { full ->
      val c = full.take(2500)
      val label = oldText.find(c)?.groupValues?.get(1) ?: return@forEach
      val t = token.find(c)?.groupValues?.get(1) ?: return@forEach
      found.putIfAbsent(label.replace("\\u0026", "&"), t)
    }
    val newText = Regex("""^"text":"((?:[^"\\]|\\.)+)"""")
    raw.split("\"chipViewModel\":{").drop(1).forEach { full ->
      val c = full.take(2500)
      val label = newText.find(c)?.groupValues?.get(1) ?: Regex(""""text":"((?:[^"\\]|\\.)+)"""").find(c.take(300))?.groupValues?.get(1) ?: return@forEach
      val t = token.find(c)?.groupValues?.get(1) ?: return@forEach
      found.putIfAbsent(label.replace("\\u0026", "&"), t)
    }
    if (found.isNotEmpty()) homeChips = found.entries.filter { it.key.length <= 40 }.take(14).map { it.key to it.value }
  }

  /** Videos of one home topic chip. */
  fun fetchChipVideos(plugin: InstalledPlugin, client: OkHttpClient, token: String): List<PlexoMediaItem> {
    val body = signedInBrowse(null, client, continuation = token)
    if (body.isBlank()) return emptyList()
    return parseYouTubeVideos(body, plugin.manifest, "For You", plugin.manifest.name)
  }

  // ---- Shorts ----

  @Volatile private var shortsSequence: String? = null

  /** Posts to a YouTube app endpoint, with the account's login when there is one. */
  private fun innertubePost(endpoint: String, fields: JSONObject): String {
    val cookieHeader = youtubeCookies()
    val auth = if (cookieHeader.isBlank()) null else authHeaderFor(cookieHeader)
    fields.put(
      "context",
      JSONObject().put(
        "client",
        JSONObject().put("clientName", "WEB").put("clientVersion", "2.20250101.00.00").put("hl", com.example.core.NetSettings.region.value.language).put("gl", com.example.core.NetSettings.region.value.country)
          .apply { homeVisitorData?.let { put("visitorData", it) } }
      )
    )
    val req =
      Request.Builder()
        .url("https://www.youtube.com/youtubei/v1/$endpoint?prettyPrint=false&key=$WEB_KEY")
        .header("Origin", "https://www.youtube.com")
        .header("X-Origin", "https://www.youtube.com")
        .header("Referer", "https://www.youtube.com/shorts/")
        .header("X-Youtube-Client-Name", "1")
        .header("X-Youtube-Client-Version", "2.20250101.00.00")
        .header("User-Agent", DESKTOP_UA)
        .apply {
          if (auth != null) {
            header("Cookie", cookieHeader)
            header("Authorization", auth)
            header("X-Goog-AuthUser", "0")
          }
        }
        .post(fields.toString().toRequestBody("application/json".toMediaType()))
        .build()
    return runCatching {
      signedInClient.newCall(req).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
    }.getOrDefault("")
  }

  private val reelIdRx = Regex(""""reelWatchEndpoint":\{"videoId":"([A-Za-z0-9_-]{11})"""")

  private fun shortItem(manifest: PluginManifest, vid: String): PlexoMediaItem =
    PlexoMediaItem(
      id = "${manifest.id}_$vid",
      uri = "youtube://$vid",
      title = "",
      creator = "",
      kind = MediaKind.SHORT,
      thumbnailPath = "https://i.ytimg.com/vi/$vid/oar2.jpg",
      isLocalFile = false,
      sourceLabel = manifest.name,
      qualityLabel = "Auto",
      pluginId = manifest.id,
      category = "Shorts"
    )

  /**
   * The next batch of YouTube's own Shorts feed: personalised when signed in, general otherwise.
   * [restart] begins a new feed instead of continuing the current one.
   */
  fun fetchShortsFeed(plugin: InstalledPlugin, restart: Boolean): List<PlexoMediaItem> {
    val manifest = plugin.manifest
    val ids = LinkedHashSet<String>()
    if (restart || shortsSequence == null) {
      val first =
        innertubePost(
          "reel/reel_item_watch",
          JSONObject().put("params", "CA8%3D").put("inputType", "REEL_WATCH_INPUT_TYPE_SEEDLESS").put("disablePlayerResponse", true)
        )
      shortsSequence = Regex(""""sequenceContinuation":"([^"]+)"""").find(first)?.groupValues?.get(1)
      reelIdRx.findAll(first).forEach { ids += it.groupValues[1] }
    }
    val seq = shortsSequence
    if (seq != null) {
      val body = innertubePost("reel/reel_watch_sequence", JSONObject().put("sequenceParams", seq))
      reelIdRx.findAll(body).forEach { ids += it.groupValues[1] }
      shortsSequence =
        Regex(""""continuationCommand":\{"token":"([^"]+)"""").findAll(body).lastOrNull()?.groupValues?.get(1)
    }
    return ids.map { shortItem(manifest, it) }
  }

  /** Pulls videos out of a YouTube JSON page: desktop (old and new layouts) and mobile. */
  private fun parseYouTubeVideos(raw: String, manifest: PluginManifest, category: String, label: String): List<PlexoMediaItem> {
    val out = mutableListOf<PlexoMediaItem>()
    val seen = mutableSetOf<String>()
    val uni = Regex("""\\u([0-9a-fA-F]{4})""")
    fun clean(t: String): String =
      uni.replace(t) { it.groupValues[1].toInt(16).toChar().toString() }
        .replace("\\\"", "\"").replace("\\/", "/").replace("\\n", " ").trim()
    fun img(u: String?): String? {
      val c = u?.let { clean(it) }?.takeIf { it.isNotBlank() } ?: return null
      return if (c.startsWith("//")) "https:$c" else c.takeIf { it.startsWith("http") }
    }
    fun secs(t: String?): Long {
      val p = t?.split(":")?.mapNotNull { it.toLongOrNull() } ?: return 0L
      return p.fold(0L) { acc, v -> acc * 60 + v }
    }
    val str = """((?:[^"\\]|\\.)+)"""
    val durRx = Regex(""""(?:text|simpleText)":"(\d{1,2}:\d{2}(?::\d{2})?)"""")
    val chanRx = Regex(""""browseId":"(UC[A-Za-z0-9_-]{22})"""")
    // "1.2M views", "1,234 views", "No views" and "3 days ago" / "Streamed 2 weeks ago".
    val viewsRx = Regex(""""(?:simpleText|text|content)":"((?:[\d.,]+\s*(?:[KMBkmb]|lakh|crore)?|No)\s+views?)"""")
    val agoRx = Regex(""""(?:simpleText|text|content)":"((?:Streamed |Premiered )?\d+\s+(?:second|minute|hour|day|week|month|year)s?\s+ago)"""")
    fun add(vid: String?, title: String?, channel: String?, avatar: String?, dur: String?, chunk: String = "") {
      if (vid == null || vid.length != 11 || title.isNullOrBlank() || !seen.add(vid)) return
      out.add(
        PlexoMediaItem(
          id = "${manifest.id}_$vid",
          uri = "youtube://$vid",
          title = clean(title),
          creator = channel?.let { clean(it) }.orEmpty().ifBlank { "YouTube" },
          creatorAvatar = img(avatar),
          creatorUrl = chanRx.find(chunk)?.groupValues?.get(1)?.let { "https://www.youtube.com/channel/$it" },
          kind = MediaKind.VIDEO,
          durationMs = secs(dur) * 1000L,
          thumbnailPath = "https://i.ytimg.com/vi/$vid/hqdefault.jpg",
          isLocalFile = false,
          sourceLabel = label,
          qualityLabel = "Auto",
          pluginId = manifest.id,
          category = category,
          viewCount = viewsRx.find(chunk)?.groupValues?.get(1)?.let { com.example.player.parseViewText(it) } ?: -1L,
          uploadedText = agoRx.find(chunk)?.groupValues?.get(1)?.let { clean(it) }
        )
      )
    }
    fun first(rx: Regex, s: String) = rx.find(s)?.groupValues?.get(1)

    // Newer desktop layout (lockups). Each piece runs up to the next lockup, so nothing is cut off.
    val lkTitle = Regex(""""lockupMetadataViewModel":\{"title":\{"content":"$str"""")
    val lkChan = Regex(""""metadataParts":\[\{"text":\{"content":"$str"""")
    val lkAvatar = Regex(""""avatarViewModel":\{"image":\{"sources":\[\{"url":"([^"]+)"""")
    val lkId = Regex(""""contentId":"([A-Za-z0-9_-]{11})"""")
    raw.split("\"lockupViewModel\":{").drop(1).forEach { full ->
      val chunk = full.take(20000)
      if ("LOCKUP_CONTENT_TYPE_VIDEO" !in chunk) return@forEach
      add(first(lkId, chunk), first(lkTitle, chunk), first(lkChan, chunk), first(lkAvatar, chunk), first(durRx, chunk), chunk)
    }

    // Older desktop layout.
    val vrTitle = Regex(""""title":\{(?:"runs":\[\{"text":"|"simpleText":")$str"""")
    val vrChan = Regex(""""(?:ownerText|longBylineText|shortBylineText)":\{"runs":\[\{"text":"$str"""")
    val vrAvatar = Regex(""""channelThumbnailWithLinkRenderer":\{"thumbnail":\{"thumbnails":\[\{"url":"([^"]+)"""")
    val vrDur = Regex(""""lengthText":\{.*?"simpleText":"(\d{1,2}:\d{2}(?::\d{2})?)"""")
    raw.split("\"videoRenderer\":{\"videoId\":\"").drop(1).forEach { full ->
      val chunk = full.take(12000)
      add(chunk.take(11), first(vrTitle, chunk), first(vrChan, chunk), first(vrAvatar, chunk), first(vrDur, chunk), chunk)
    }

    // Mobile site layout.
    val mwId = Regex(""""videoId":"([A-Za-z0-9_-]{11})"""")
    val mwTitle = Regex(""""headline":\{"runs":\[\{"text":"$str"""")
    val mwChan = Regex(""""shortBylineText":\{"runs":\[\{"text":"$str"""")
    val mwAvatar = Regex(""""channelThumbnail":\{"channelThumbnailWithLinkRenderer":\{"thumbnail":\{"thumbnails":\[\{"url":"([^"]+)"""")
    raw.split("\"videoWithContextRenderer\":{").drop(1).forEach { full ->
      val chunk = full.take(12000)
      add(first(mwId, chunk), first(mwTitle, chunk), first(mwChan, chunk), first(mwAvatar, chunk), first(vrDur, chunk), chunk)
    }
    return out
  }
}
