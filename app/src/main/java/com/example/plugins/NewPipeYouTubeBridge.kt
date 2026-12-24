package com.example.plugins

import android.net.Uri
import android.webkit.CookieManager
import com.example.player.MediaKind
import com.example.player.PlexoMediaItem
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Native NewPipeExtractor bridge for YouTube feeds, search, stream extraction,
 * related videos, and comments — without WebView wrappers.
 */
object NewPipeYouTubeBridge {

  private const val DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

  private val initialized = AtomicBoolean(false)

  private fun ensureInit(baseClient: OkHttpClient) {
    if (initialized.compareAndSet(false, true)) {
      val npClient =
        baseClient.newBuilder()
          .connectTimeout(8, TimeUnit.SECONDS)
          .readTimeout(12, TimeUnit.SECONDS)
          .writeTimeout(10, TimeUnit.SECONDS)
          .followRedirects(true)
          .followSslRedirects(true)
          .build()
      val r = com.example.core.NetSettings.region.value
      NewPipe.init(
        OkHttpNewPipeDownloader(npClient),
        Localization(r.language.substringBefore('-'), r.country),
        ContentCountry(r.country)
      )
    }
  }

  /**
   * Chapters from timestamps in the description ("0:00 Intro", "1:23 - Setup", "Outro 12:05").
   * Like YouTube: needs at least three, starting at 0:00, in order.
   */
  fun chaptersFromDescription(desc: String?, durationMs: Long): List<VideoChapter> {
    if (desc.isNullOrBlank()) return emptyList()
    val ts = Regex("""(?<![\d:])(?:(\d{1,2}):)?(\d{1,2}):(\d{2})(?![\d:])""")
    val out = ArrayList<VideoChapter>()
    desc.lineSequence().forEach { raw ->
      val line = raw.trim()
      val m = ts.find(line) ?: return@forEach
      val h = m.groupValues[1].toLongOrNull() ?: 0L
      val ms = ((h * 3600) + m.groupValues[2].toLong() * 60 + m.groupValues[3].toLong()) * 1000L
      val title = (line.substring(0, m.range.first) + " " + line.substring(m.range.last + 1))
        .trim().trim('-', '–', '—', '|', ':', '•', '·', ')', '(', '[', ']', ' ').trim()
      if (title.isEmpty() || title.length > 100) return@forEach
      if (durationMs > 0 && ms >= durationMs) return@forEach
      if (out.isNotEmpty() && ms <= out.last().startMs) return@forEach
      out.add(VideoChapter(title = title, startMs = ms))
    }
    return if (out.size >= 3 && out.first().startMs == 0L) out else emptyList()
  }

  /** Comment text as people wrote it: line breaks instead of <br>, links and &amp; etc. turned into plain text. */
  fun cleanCommentText(raw: String?): String {
    val t = raw.orEmpty()
    if (t.isBlank()) return ""
    val plain =
      if (t.contains('<') || t.contains('&')) {
        android.text.Html.fromHtml(t.replace("\n", "<br>"), android.text.Html.FROM_HTML_MODE_LEGACY).toString()
      } else t
    return plain.replace('\u00A0', ' ').replace(Regex("[ \t]+\n"), "\n").replace(Regex("\n{3,}"), "\n\n").trim()
  }

  /** What YouTube suggests while the user is typing a search. */
  fun suggestions(query: String): List<String> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    return runCatching {
      ensureInit(OkHttpClient())
      ServiceList.YouTube.suggestionExtractor.suggestionList(q).filter { it.isNotBlank() }.distinct().take(10)
    }.getOrDefault(emptyList())
  }

  /** YouTube language and region chosen in Settings (feeds, search, titles). */
  fun applyRegion(language: String, country: String) {
    if (initialized.get()) {
      runCatching { NewPipe.setupLocalization(Localization(language.substringBefore('-'), country), ContentCountry(country)) }
    }
  }

  private class OkHttpNewPipeDownloader(
    private val client: OkHttpClient
  ) : Downloader() {
    override fun execute(request: Request): Response {
      val httpMethod = request.httpMethod()
      val url = request.url()
      val headers = request.headers()
      val dataToSend = request.dataToSend()

      val body =
        if (dataToSend != null) {
          val contentType = headers["Content-Type"]?.firstOrNull()?.toMediaTypeOrNull()
          dataToSend.toRequestBody(contentType)
        } else if (httpMethod.equals("POST", ignoreCase = true) || httpMethod.equals("PUT", ignoreCase = true)) {
          ByteArray(0).toRequestBody(null)
        } else {
          null
        }

      val builder =
        okhttp3.Request.Builder()
          .url(url)
          .method(httpMethod, body)
          .header("User-Agent", DESKTOP_UA)

      headers.forEach { (key, values) ->
        if (values.isNotEmpty()) {
          builder.removeHeader(key)
          values.forEach { value -> builder.addHeader(key, value) }
        }
      }

      // Attach consent + optional Google YouTube session cookies for signed-in users
      val sessionCookie =
        runCatching { CookieManager.getInstance().getCookie("https://www.youtube.com") }.getOrNull().orEmpty()
      if (url.contains("youtube.com", ignoreCase = true) || url.contains("googlevideo.com", ignoreCase = true)) {
        val mergedCookie =
          if (sessionCookie.isNotBlank()) "CONSENT=YES+cb; $sessionCookie"
          else "CONSENT=YES+cb"
        if (headers["Cookie"].isNullOrEmpty()) {
          builder.header("Cookie", mergedCookie)
        }
      }

      client.newCall(builder.build()).execute().use { resp ->
        if (resp.code == 429) {
          throw IOException("Rate limited by upstream (HTTP 429)")
        }
        val respBody = resp.body?.string().orEmpty()
        val latestUrl = resp.request.url.toString()
        return Response(
          resp.code,
          resp.message,
          resp.headers.toMultimap(),
          respBody,
          latestUrl
        )
      }
    }
  }

  fun fetchTrending(
    manifest: PluginManifest,
    client: OkHttpClient
  ): List<PlexoMediaItem> {
    return runCatching {
      ensureInit(client)
      val extractor = ServiceList.YouTube.kioskList.defaultKioskExtractor
      extractor.fetchPage()
      extractor.initialPage.items
        .filterIsInstance<StreamInfoItem>()
        .mapNotNull { it.toMediaItem(manifest) }
    }.getOrDefault(emptyList())
  }

  fun search(
    query: String,
    manifest: PluginManifest,
    client: OkHttpClient
  ): List<PlexoMediaItem> {
    val cleanQuery = query.trim()
    if (cleanQuery.isBlank()) return emptyList()
    return runCatching {
      ensureInit(client)
      val extractor = ServiceList.YouTube.getSearchExtractor(cleanQuery)
      extractor.fetchPage()
      extractor.initialPage.items
        .filterIsInstance<StreamInfoItem>()
        .mapNotNull { it.toMediaItem(manifest) }
    }.getOrDefault(emptyList())
  }

  /**
   * Its own page-by-page search, for one Home topic. Each topic keeps its own place, so topics can
   * load side by side (and don't disturb the search you type) and Home can keep going with page 2, 3…
   */
  class SearchPager(val query: String) {
    private var handler: org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler? = null
    private var next: org.schabi.newpipe.extractor.Page? = null
    @Volatile var finished = false
      private set

    @Synchronized
    fun next(manifest: PluginManifest, client: OkHttpClient): List<PlexoMediaItem> {
      if (finished) return emptyList()
      return runCatching {
        ensureInit(client)
        val items =
          if (handler == null) {
            val h = ServiceList.YouTube.searchQHFactory.fromQuery(query.trim())
            val info = org.schabi.newpipe.extractor.search.SearchInfo.getInfo(ServiceList.YouTube, h)
            handler = h
            next = info.nextPage
            info.relatedItems
          } else {
            val page = next ?: run { finished = true; return@runCatching emptyList<PlexoMediaItem>() }
            val more = org.schabi.newpipe.extractor.search.SearchInfo.getMoreItems(ServiceList.YouTube, handler!!, page)
            next = more.nextPage
            more.items
          }
        if (next == null) finished = true
        items.filterIsInstance<StreamInfoItem>().mapNotNull { it.toMediaItem(manifest) }
      }.getOrDefault(emptyList())
    }
  }

  // ---- Endless search: further pages of YouTube results ----

  private var pagedQuery: String? = null
  private var pagedHandler: org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler? = null
  private var pagedNext: org.schabi.newpipe.extractor.Page? = null
  private var pagedFirstServed = false

  /** The next page of results for a search (the first call also returns page one; repeats are dropped later). */
  @Synchronized
  fun searchMore(query: String, manifest: PluginManifest, client: OkHttpClient): List<PlexoMediaItem> =
    runCatching {
      ensureInit(client)
      val clean = query.trim()
      if (clean.isBlank()) return@runCatching emptyList<PlexoMediaItem>()
      val out = mutableListOf<org.schabi.newpipe.extractor.InfoItem>()
      if (pagedQuery != clean || pagedHandler == null) {
        val handler = ServiceList.YouTube.searchQHFactory.fromQuery(clean)
        val info = org.schabi.newpipe.extractor.search.SearchInfo.getInfo(ServiceList.YouTube, handler)
        pagedQuery = clean
        pagedHandler = handler
        pagedNext = info.nextPage
        out += info.relatedItems
      }
      val page = pagedNext
      val handler = pagedHandler
      if (page != null && handler != null) {
        val more = org.schabi.newpipe.extractor.search.SearchInfo.getMoreItems(ServiceList.YouTube, handler, page)
        pagedNext = more.nextPage
        out += more.items
      }
      out.filterIsInstance<StreamInfoItem>().mapNotNull { it.toMediaItem(manifest) }
    }.getOrDefault(emptyList())

  /** Channels matching a search, with their real profile pictures (YouTube's "channels" filter). */
  fun searchChannels(query: String, manifest: PluginManifest, client: OkHttpClient, limit: Int = 6): List<ChannelResult> {
    val clean = query.trim()
    if (clean.isBlank()) return emptyList()
    return runCatching {
      ensureInit(client)
      val ex = ServiceList.YouTube.getSearchExtractor(clean, listOf("channels"), "")
      ex.fetchPage()
      ex.initialPage.items
        .filterIsInstance<org.schabi.newpipe.extractor.channel.ChannelInfoItem>()
        .take(limit)
        .map { c ->
          ChannelResult(
            name = c.name,
            url = c.url,
            avatar =
              c.thumbnails.maxByOrNull { it.width }?.url
                ?.let { if (it.startsWith("//")) "https:$it" else it }
                ?.takeIf { it.startsWith("http") },
            subscribers = c.subscriberCount,
            videos = c.streamCount,
            verified = runCatching { c.isVerified }.getOrDefault(false),
            pluginId = manifest.id,
            sourceLabel = manifest.name
          )
        }
    }.getOrDefault(emptyList())
  }

  /** Video → ready-made single files (height to link), for downloads that need no joining. */
  val singleFiles = java.util.concurrent.ConcurrentHashMap<String, List<Pair<Int, String>>>()

  /** A ready-made file of exactly [height] (or the closest below it, never more than 720p). */
  fun singleFileFor(videoId: String, height: Int): String? =
    singleFiles[videoId]?.filter { it.first <= minOf(height, 720) }?.maxByOrNull { it.first }?.takeIf { it.first >= minOf(height, 720) - 120 }?.second

  private class HighResContext(val top: Int, val hls: String?, val webmAudio: String?, val mp4Audio: String?, val visitor: String?)
  private val highResContext = java.util.concurrent.ConcurrentHashMap<String, HighResContext>()

  /**
   * Sizes above 4K, looked up after the video has started so they never slow playback down:
   * first other YouTube clients (Vision Pro, VR, TV), then the HLS playlist.
   */
  fun highResExtras(videoId: String, client: OkHttpClient): List<QualityVariant> {
    val ctx = highResContext[videoId] ?: return emptyList()
    if (ctx.top != 2160) return emptyList()
    val out = mutableListOf<QualityVariant>()
    runCatching { HighResFormats.fromOtherClients(videoId, client, "${ctx.top}p", ctx.visitor) }.getOrDefault(emptyList())
      .filter { parseResolutionScore(it.getResolution()) > 2160 }
      .forEach { vs ->
        val score = parseResolutionScore(vs.getResolution())
        val codec = runCatching { vs.codec }.getOrNull()
        val mime = com.example.core.DeviceProfile.mimeOf(codec)
        val w = runCatching { vs.width }.getOrDefault(0).takeIf { it > 0 } ?: (score * 16 / 9)
        val chipOk = mime == null || com.example.core.DeviceProfile.canDecodeSize(mime, w, score, hardwareOnly = true)
        val anyOk = mime == null || chipOk || com.example.core.DeviceProfile.canDecodeSize(mime, w, score)
        val hdr = if (com.example.core.isHdrFormat(codec, vs.getResolution())) " HDR" else ""
        val ext = vs.format?.suffix?.uppercase() ?: "MP4"
        val size = if (score >= 4320) " (8K)" else " (5K)"
        val note = when { !anyOk -> " · download only"; !chipOk -> " · may stutter"; else -> "" }
        out += QualityVariant(label = "${vs.getResolution()}$hdr$size $ext$note", url = vs.content, audioUrl = if (ext == "WEBM") ctx.webmAudio else ctx.mp4Audio)
      }
    if (out.isEmpty() && ctx.hls != null) {
      runCatching { HighResFormats.hlsHigh(videoId, ctx.hls, client) }.getOrDefault(emptyList()).forEach { v ->
        val mime = com.example.core.DeviceProfile.mimeOf(v.codec)
        val w = v.height * 16 / 9
        val chipOk = mime == null || com.example.core.DeviceProfile.canDecodeSize(mime, w, v.height, hardwareOnly = true)
        val anyOk = mime == null || chipOk || com.example.core.DeviceProfile.canDecodeSize(mime, w, v.height)
        val size = if (v.height >= 4320) " (8K)" else ""
        val note = when { !anyOk -> " · may not play"; !chipOk -> " · may stutter"; else -> "" }
        out += QualityVariant(label = "${v.height}p${if (v.fps > 30) v.fps.toString() else ""}$size HLS$note", url = v.video, audioUrl = v.audio)
      }
    }
    return out.distinctBy { it.label }
  }

  fun resolveVideo(
    videoId: String,
    item: PlexoMediaItem,
    ownerManifest: PluginManifest?,
    client: OkHttpClient
  ): Pair<PlexoMediaItem?, List<PlexoMediaItem>> {
    return runCatching {
      ensureInit(client)
      val watchUrl = "https://www.youtube.com/watch?v=$videoId"
      val extractor = ServiceList.YouTube.getStreamExtractor(watchUrl)
      val info = StreamInfo.getInfo(extractor)
      // 8K and other new formats the extractor doesn't know yet.
      val extraVideoOnly = runCatching { HighResFormats.missing(extractor, videoId) }.getOrDefault(emptyList()).toMutableList()
      // The extractor asks as YouTube's Shorts player, which stops at 4K. The 8K lookup (other
      // YouTube clients, the HLS playlist) runs after the video has started: see highResExtras.
      val topHeight = (info.videoOnlyStreams + extraVideoOnly).maxOfOrNull { parseResolutionScore(it.getResolution()) } ?: 0

      val variants = mutableListOf<QualityVariant>()

      // 1. HLS manifest (adaptive live/VOD)
      val hls = info.hlsUrl
      if (!hls.isNullOrBlank() && hls.startsWith("http")) {
        variants.add(QualityVariant(label = "Auto (HLS)", url = hls))
      }

      // 2. Best audio stream (prefer M4A/MP4 for universal offline muxing, fallback to highest bitrate)
      val usableAudio =
        info.audioStreams
          .filter { it.isUrl && it.content.startsWith("http") }
          .sortedWith(
            compareByDescending<org.schabi.newpipe.extractor.stream.AudioStream> {
              // Dolby (surround / Atmos) first when switched on and the phone can decode it.
              val c = runCatching { it.codec }.getOrNull()?.lowercase().orEmpty()
              com.example.core.CorePrefs.dolbySound.value && com.example.core.DeviceProfile.dolbyDecoder &&
                (c.startsWith("ec-3") || c.startsWith("ac-3"))
            }.thenByDescending {
              val suffix = it.format?.suffix?.lowercase().orEmpty()
              suffix == "m4a" || suffix == "mp4"
            }.thenByDescending { it.averageBitrate }
          )
      fun isOriginal(a: org.schabi.newpipe.extractor.stream.AudioStream): Boolean {
        val t = runCatching { a.audioTrackType }.getOrNull()
        return t == null || t == org.schabi.newpipe.extractor.stream.AudioTrackType.ORIGINAL
      }
      // One entry per language (best stream of each); the original language first.
      val audioTracks =
        usableAudio
          .groupBy { runCatching { it.audioTrackId }.getOrNull() ?: "default" }
          .values
          .map { group ->
            val a = group.first()
            val name =
              runCatching { a.audioTrackName }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: runCatching { a.audioLocale?.displayLanguage }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: "Original"
            com.example.player.AudioTrackOption(
              label = name,
              url = a.content,
              original = isOriginal(a),
              lang = runCatching { a.audioLocale?.language }.getOrNull()?.takeIf { it.isNotBlank() }
            )
          }
          .sortedByDescending { it.original }
      // Always start in the original language, never an automatic dub.
      val bestAudioUrl = (usableAudio.firstOrNull { isOriginal(it) } ?: usableAudio.firstOrNull())?.content
      // Sound that matches each picture's container, so downloads can be joined cleanly:
      // WebM pictures (VP9) with WebM sound (Opus), MP4 pictures (H.264 / AV1) with MP4 sound (AAC).
      fun originalOf(suffix: String) =
        usableAudio.filter { isOriginal(it) && it.format?.suffix.equals(suffix, true) }.maxByOrNull { it.averageBitrate }?.content
      val webmAudioUrl = originalOf("webm") ?: bestAudioUrl
      val mp4AudioUrl = originalOf("m4a") ?: bestAudioUrl

      // 3. Adaptive high-res streams first (up to 4K 2160p / 1440p / 1080p / 720p / 480p), prefer MP4 codec over WebM
      val adaptiveVariants = mutableListOf<QualityVariant>()
      val adaptiveCodecs = mutableMapOf<String, String>()
      if (!bestAudioUrl.isNullOrBlank()) {
        // HDR plays only when switched on and this phone can show it; otherwise the normal (SDR) versions.
        val hdrOn = com.example.core.CorePrefs.hdrVideo.value && com.example.core.DeviceProfile.hdrCapable
        fun hdrOf(vs: org.schabi.newpipe.extractor.stream.VideoStream) =
          com.example.core.isHdrFormat(runCatching { vs.codec }.getOrNull(), runCatching { vs.getResolution() }.getOrNull())
        val playable = (info.videoOnlyStreams + extraVideoOnly).filter { it.isUrl && it.content.startsWith("http") }
        // With HDR off, use SDR versions, but keep HDR-only sizes (many 8K videos are HDR only).
        val sdrHeights = playable.filterNot { hdrOf(it) }.map { parseResolutionScore(it.getResolution()) }.toSet()
        playable.filter { hdrOn || !hdrOf(it) || parseResolutionScore(it.getResolution()) !in sdrHeights }
          .sortedWith(
            // For each resolution keep the format this phone decodes best in hardware
            // (H.264 up to 1080p, AV1 or VP9 above that only with a hardware decoder).
            compareByDescending<org.schabi.newpipe.extractor.stream.VideoStream> { parseResolutionScore(it.getResolution()) }
              .thenByDescending { hdrOn && hdrOf(it) && com.example.core.DeviceProfile.codecScore(runCatching { it.codec }.getOrNull(), 2160) > 0 }
              .thenByDescending {
                com.example.core.DeviceProfile.codecScore(runCatching { it.codec }.getOrNull(), parseResolutionScore(it.getResolution()))
              }
              .thenByDescending { it.format?.suffix.equals("mp4", ignoreCase = true) }
          )
          .forEach { vs ->
            val res = vs.getResolution()
            val ext = vs.format?.suffix?.uppercase() ?: "MP4"
            val score = parseResolutionScore(res)
            val codec = runCatching { vs.codec }.getOrNull()
            // Every size is listed, up to 8K. Sizes the phone's chip can't decode are still offered
            // (they play with the software decoder if it can, and always download), with a note.
            val mime = com.example.core.DeviceProfile.mimeOf(codec)
            val w = runCatching { vs.width }.getOrDefault(0).takeIf { it > 0 } ?: (score * 16 / 9)
            val chipOk = mime == null || com.example.core.DeviceProfile.canDecodeSize(mime, w, score, hardwareOnly = true)
            val anyOk = mime == null || chipOk || com.example.core.DeviceProfile.canDecodeSize(mime, w, score)
            val hdrTag = if (hdrOf(vs) && !res.contains("HDR", true)) " HDR" else ""
            val size = when { score >= 4320 -> " (8K)"; score >= 2160 -> " (4K)"; score >= 1440 -> " (2K)"; else -> "" }
            val note = when { !anyOk -> " · download only"; !chipOk && score >= 1440 -> " · may stutter"; else -> "" }
            val label = "$res$hdrTag$size $ext$note"
            val audioForThis = if (ext.equals("WEBM", true)) webmAudioUrl else mp4AudioUrl
            if (adaptiveVariants.none { parseResolutionScore(it.label) == score && score > 0 }) {
              adaptiveVariants.add(QualityVariant(label = label, url = vs.content, audioUrl = audioForThis))
              if (codec != null) adaptiveCodecs[vs.content] = codec
            }
          }
      }

      // Ready-made files (picture and sound already in one file), kept for downloads up to 720p.
      singleFiles[videoId] =
        info.videoStreams
          .filter { !it.isVideoOnly() && it.isUrl && it.content.startsWith("http") }
          .map { parseResolutionScore(it.getResolution()) to it.content }
          .filter { it.first > 0 }
          .sortedByDescending { it.first }
      // 4. Muxed progressive streams (fast fallback/start at 360p)
      val muxedVariants = mutableListOf<QualityVariant>()
      info.videoStreams
        .filter { !it.isVideoOnly() && it.isUrl && it.content.startsWith("http") }
        .sortedByDescending { parseResolutionScore(it.getResolution()) }
        .forEach { vs ->
          val res = vs.getResolution()
          val ext = vs.format?.suffix?.uppercase() ?: "MP4"
          val score = parseResolutionScore(res)
          val label = "$res $ext"
          if (muxedVariants.none { parseResolutionScore(it.label) == score && score > 0 }) {
            muxedVariants.add(QualityVariant(label = label, url = vs.content))
          }
        }

      // Combine: HLS + sorted descending HD/2K/4K -> muxed 360p
      // Kept so the 8K lookup can run later without slowing the start.
      if (topHeight >= 2160) {
        highResContext[videoId] = HighResContext(
          topHeight, info.hlsUrl?.takeIf { it.startsWith("http") }, webmAudioUrl, mp4AudioUrl,
          runCatching { HighResFormats.visitorDataOf(extractor) }.getOrNull()
        )
      }
      val combinedQualities =
        (adaptiveVariants + muxedVariants)
          .distinctBy { it.label }
          .sortedByDescending { parseResolutionScore(it.label) }
      variants.addAll(combinedQualities)

      // 5. DASH MPD fallback if needed
      val dash = info.dashMpdUrl
      if (!dash.isNullOrBlank() && dash.startsWith("http")) {
        variants.add(QualityVariant(label = "Auto (DASH)", url = dash))
      }

      val distinctVariants = variants.distinctBy { it.label }
      // Start quickly via 1080p/720p or HLS/muxed without dropping 4K choices from the picker
      // With several languages on offer, start on a stream whose sound track we chose ourselves.
      // Start on the quick adaptive stream; the player is told which language is the original one.
      val isLive =
        info.streamType == org.schabi.newpipe.extractor.stream.StreamType.LIVE_STREAM ||
          info.streamType == org.schabi.newpipe.extractor.stream.StreamType.AUDIO_LIVE_STREAM
      // Normal videos start on the separate video + sound files (MP4, up to 1080p), fetched in short
      // pieces, which stays smooth. YouTube's HLS stream kept stopping to buffer, so it is only the
      // starting choice for live streams (and stays in the quality picker).
      val adaptiveStart =
        if (isLive) null
        else
          // Start on H.264 (hardware-decoded on every phone) up to 1080p, or 720p on low-end phones.
          adaptiveVariants
            .filter {
              val c = adaptiveCodecs[it.url]
              (c?.lowercase()?.startsWith("avc") ?: it.label.contains("MP4", ignoreCase = true)) &&
                parseResolutionScore(it.label) in 1..com.example.core.DeviceProfile.startCap
            }
            .maxByOrNull { parseResolutionScore(it.label) }
            ?: adaptiveVariants
              .filter { it.label.contains("MP4", ignoreCase = true) && parseResolutionScore(it.label) in 1..1080 }
              .maxByOrNull { parseResolutionScore(it.label) }
      val originalLanguageStart: QualityVariant? = null
      val preferredStart =
        originalLanguageStart
          ?: adaptiveStart
          ?: distinctVariants.firstOrNull { !it.label.contains("DASH") && it.audioUrl == null }
          ?: distinctVariants.firstOrNull()
          ?: return@runCatching (null to emptyList())

      val subtitles =
        info.subtitles
          .filter { it.isUrl && it.content.startsWith("http") }
          .take(8)
          .map { sub ->
            SubtitleTrack(
              label = sub.displayLanguageName.ifBlank { sub.languageTag.ifBlank { "CC" } },
              languageCode = sub.languageTag.ifBlank { "en" },
              url = sub.content,
              mimeType = sub.format?.mimeType?.ifBlank { "text/vtt" } ?: "text/vtt"
            )
          }

      val chapters =
        info.streamSegments.mapNotNull { seg ->
          val title = seg.title.trim()
          if (title.isBlank() || seg.startTimeSeconds < 0) null
          else VideoChapter(title = title, startMs = seg.startTimeSeconds.toLong() * 1000L)
        }

      val manifestForRelated = ownerManifest ?: StarterPluginsDirectory.createYouTubeManifest()
      val related =
        info.relatedItems
          .filterIsInstance<StreamInfoItem>()
          .mapNotNull { it.toMediaItem(manifestForRelated) }

      val bestThumb =
        info.thumbnails.maxByOrNull { it.width }?.url?.takeIf { it.startsWith("http") }
          ?: item.thumbnailPath

      val descText =
        runCatching {
          val d = info.description
          val text = d?.content.orEmpty()
          // HTML descriptions (the type constant moved in newer extractor versions, so look at the text).
          if (Regex("""<(br|a |/a|p|/p|b|/b|i|/i)[\s>/]""", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
            android.text.Html.fromHtml(text, android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim()
          } else text.trim()
        }.getOrNull()?.takeIf { it.isNotBlank() }
      val resolvedItem =
        item.copy(
          uri = preferredStart.url,
          audioUri = preferredStart.audioUrl,
          title = info.name.ifBlank { item.title },
          creator = info.uploaderName.ifBlank { item.creator },
          audioTracks = audioTracks,
          originalAudioLang = audioTracks.firstOrNull { it.original }?.lang,
          creatorAvatar = runCatching { info.uploaderAvatars.maxByOrNull { it.width }?.url }.getOrNull() ?: item.creatorAvatar,
          // The video's real channel link (subscribing uses it, never a name search).
          creatorUrl = runCatching { info.uploaderUrl }.getOrNull()?.takeIf { it.startsWith("http") } ?: item.creatorUrl,
          durationMs = if (info.duration > 0L) info.duration * 1000L else item.durationMs,
          thumbnailPath = bestThumb,
          qualityLabel = preferredStart.label,
          qualities = distinctVariants,
          subtitles = subtitles.ifEmpty { item.subtitles },
          chapters = chapters.ifEmpty { chaptersFromDescription(descText, if (info.duration > 0L) info.duration * 1000L else item.durationMs) }.ifEmpty { item.chapters },
          viewCount = info.viewCount.takeIf { it >= 0 } ?: item.viewCount,
          uploadedText = uploadedText(runCatching { info.uploadDate }.getOrNull(), runCatching { info.textualUploadDate }.getOrNull()) ?: item.uploadedText,
          storyboard = runCatching { pickStoryboard(info.previewFrames) }.getOrNull() ?: item.storyboard,
          description = descText ?: item.description
        )

      resolvedItem to related
    }.getOrElse { e ->
      // Kept so the message on screen can say why (helps fix YouTube changes quickly).
      lastResolveError = (e::class.java.simpleName + ": " + (e.message ?: "")).take(160)
      null to emptyList()
    }
  }

  /** Why the last video couldn't be read (shown with the "could not play" message). */
  @Volatile var lastResolveError: String? = null

  /** Seek-bar preview frames: the storyboard closest to 160 px wide. */
  private fun pickStoryboard(sets: List<org.schabi.newpipe.extractor.stream.Frameset>?): com.example.player.Storyboard? {
    val f =
      sets.orEmpty()
        .filter { it.urls.isNotEmpty() && it.frameWidth > 0 && it.totalCount > 0 && it.durationPerFrame > 0 }
        .minByOrNull { kotlin.math.abs(it.frameWidth - 160) } ?: return null
    return com.example.player.Storyboard(
      pages = f.urls,
      frameWidth = f.frameWidth,
      frameHeight = f.frameHeight,
      columns = f.framesPerPageX.coerceAtLeast(1),
      rows = f.framesPerPageY.coerceAtLeast(1),
      totalFrames = f.totalCount,
      msPerFrame = f.durationPerFrame.toLong()
    )
  }

  // ---- Comments: every page, plus replies, straight from YouTube ----

  private class CommentThread(val watchUrl: String) {
    @Volatile var next: org.schabi.newpipe.extractor.Page? = null
    @Volatile var total: Int = -1
    @Volatile var disabled: Boolean = false
  }

  private val commentThreads = java.util.concurrent.ConcurrentHashMap<String, CommentThread>()
  private val replyPages = java.util.concurrent.ConcurrentHashMap<String, org.schabi.newpipe.extractor.Page>()
  @Volatile private var commentsClient: OkHttpClient? = null

  private fun toComment(c: CommentsInfoItem, idx: Int): VideoComment? {
    val text = cleanCommentText(c.commentText?.content)
    if (text.isBlank()) return null
    val id = c.commentId.ifBlank { "np_c_${idx}_${text.hashCode()}" }
    val replies = runCatching { c.replies }.getOrNull()
    val key = replies?.let { p -> "r_$id".also { replyPages[it] = p } }
    return VideoComment(
      id = id,
      author = c.uploaderName.ifBlank { "Viewer" },
      text = text,
      publishedLabel = c.textualUploadDate.orEmpty(),
      likesCount = c.likeCount.coerceAtLeast(0),
      avatarUrl = runCatching { c.uploaderAvatars.maxByOrNull { it.width }?.url }.getOrNull(),
      pinned = runCatching { c.isPinned }.getOrDefault(false),
      hearted = runCatching { c.isHeartedByUploader }.getOrDefault(false),
      byCreator = runCatching { c.isChannelOwner }.getOrDefault(false),
      replyCount = runCatching { c.replyCount }.getOrDefault(0).coerceAtLeast(if (key != null) 1 else 0),
      repliesKey = key
    )
  }

  /** The first page of comments (YouTube sends about 20 at a time). */
  fun fetchComments(
    videoId: String,
    client: OkHttpClient
  ): List<VideoComment> {
    return runCatching {
      ensureInit(client)
      commentsClient = client
      val watchUrl = "https://www.youtube.com/watch?v=$videoId"
      val info = CommentsInfo.getInfo(ServiceList.YouTube, watchUrl)
      val t = CommentThread(watchUrl)
      t.next = info.nextPage?.takeIf { org.schabi.newpipe.extractor.Page.isValid(it) }
      t.total = runCatching { info.commentsCount }.getOrDefault(-1)
      t.disabled = runCatching { info.isCommentsDisabled }.getOrDefault(false)
      commentThreads[videoId] = t
      info.relatedItems
        .filterIsInstance<CommentsInfoItem>()
        .mapIndexedNotNull { idx, c -> toComment(c, idx) }
    }.getOrDefault(emptyList())
  }

  /** YouTube's own comment total for a video, if known (−1 if not). */
  fun commentTotal(videoId: String): Int = commentThreads[videoId]?.total ?: -1

  fun commentsDisabled(videoId: String): Boolean = commentThreads[videoId]?.disabled == true

  fun hasMoreComments(videoId: String): Boolean = commentThreads[videoId]?.next != null

  /** The next page of comments; an empty list when there are no more. Call off the main thread. */
  fun moreComments(videoId: String): List<VideoComment> {
    val t = commentThreads[videoId] ?: return emptyList()
    val page = t.next ?: return emptyList()
    val client = commentsClient ?: return emptyList()
    return runCatching {
      ensureInit(client)
      val res = CommentsInfo.getMoreItems(ServiceList.YouTube, t.watchUrl, page)
      t.next = res.nextPage?.takeIf { org.schabi.newpipe.extractor.Page.isValid(it) }
      res.items.mapIndexedNotNull { idx, c -> toComment(c, 1000 + idx) }
    }.getOrElse { emptyList() }
  }

  /**
   * One page of replies to a comment. Returns the replies and the key for the next page of
   * replies (null when that was the last page). Call off the main thread.
   */
  fun commentReplies(videoId: String, key: String): Pair<List<VideoComment>, String?> {
    val page = replyPages[key] ?: return emptyList<VideoComment>() to null
    val client = commentsClient ?: return emptyList<VideoComment>() to null
    return runCatching {
      ensureInit(client)
      val url = commentThreads[videoId]?.watchUrl ?: "https://www.youtube.com/watch?v=$videoId"
      val res = CommentsInfo.getMoreItems(ServiceList.YouTube, url, page)
      val list = res.items.mapIndexedNotNull { idx, c -> toComment(c, 5000 + idx) }
      val nextKey = res.nextPage?.takeIf { org.schabi.newpipe.extractor.Page.isValid(it) }?.let { p ->
        "${key}_n${list.size}_${System.nanoTime()}".also { replyPages[it] = p }
      }
      list to nextKey
    }.getOrElse { emptyList<VideoComment>() to null }
  }

  // ---- Channel pages ----

  private var channelTabs: List<org.schabi.newpipe.extractor.linkhandler.ListLinkHandler> = emptyList()
  private val channelNextPages = HashMap<Int, org.schabi.newpipe.extractor.Page?>()

  private fun tabLabel(h: org.schabi.newpipe.extractor.linkhandler.ListLinkHandler): String =
    when (h.contentFilters.firstOrNull()?.lowercase()) {
      "videos" -> "Videos"
      "shorts" -> "Shorts"
      "livestreams" -> "Live"
      "playlists" -> "Playlists"
      "albums" -> "Albums"
      "tracks" -> "Tracks"
      "channels" -> "Channels"
      else -> h.contentFilters.firstOrNull()?.replaceFirstChar { it.uppercase() } ?: "More"
    }

  /** Finds a channel's address from its name. */
  fun findChannelUrl(name: String, client: OkHttpClient): String? =
    runCatching {
      ensureInit(client)
      val ex = ServiceList.YouTube.getSearchExtractor(name, listOf("channels"), "")
      ex.fetchPage()
      val found = ex.initialPage.items.filterIsInstance<org.schabi.newpipe.extractor.channel.ChannelInfoItem>()
      // Only an exact name match (the biggest one if several): never a different channel with a similar name.
      fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
      found.filter { norm(it.name) == norm(name) }.maxByOrNull { runCatching { it.subscriberCount }.getOrDefault(0L) }?.url
    }.getOrNull()

  /** Just a channel's picture, found from its address or, failing that, its name. */
  fun channelAvatar(name: String, url: String?, client: OkHttpClient): String? =
    runCatching {
      ensureInit(client)
      val u = url?.takeIf { it.contains("youtube.com/") } ?: findChannelUrl(name, client) ?: return null
      org.schabi.newpipe.extractor.channel.ChannelInfo.getInfo(ServiceList.YouTube, u).avatars.maxByOrNull { it.width }?.url
    }.getOrNull()

  /** Opens a channel: its header details and the sections (tabs) it offers. */
  fun openChannel(url: String, client: OkHttpClient): com.example.player.ChannelHeader? =
    runCatching {
      ensureInit(client)
      val info = org.schabi.newpipe.extractor.channel.ChannelInfo.getInfo(ServiceList.YouTube, url)
      channelTabs = info.tabs
      channelNextPages.clear()
      com.example.player.ChannelHeader(
        name = info.name,
        url = info.url,
        avatar = info.avatars.maxByOrNull { it.width }?.url,
        banner = info.banners.maxByOrNull { it.width }?.url,
        subscribers = info.subscriberCount,
        tabs = channelTabs.map { tabLabel(it) },
        id = runCatching { info.id }.getOrNull().orEmpty(),
        description = runCatching { info.description }.getOrNull().orEmpty()
      )
    }.getOrNull()

  // ---- Subscriptions feed (kept apart from the open channel page, so both can load at once) ----

  private val subsPaging =
    java.util.concurrent.ConcurrentHashMap<String, Pair<org.schabi.newpipe.extractor.linkhandler.ListLinkHandler, org.schabi.newpipe.extractor.Page?>>()

  /** A subscribed channel's picture, banner and newest videos. */
  fun subscriptionChannel(
    url: String,
    manifest: PluginManifest,
    client: OkHttpClient
  ): Pair<com.example.player.ChannelHeader, List<PlexoMediaItem>>? =
    runCatching {
      ensureInit(client)
      val info = org.schabi.newpipe.extractor.channel.ChannelInfo.getInfo(ServiceList.YouTube, url)
      val header =
        com.example.player.ChannelHeader(
          name = info.name,
          url = info.url,
          avatar = info.avatars.maxByOrNull { it.width }?.url,
          banner = info.banners.maxByOrNull { it.width }?.url,
          subscribers = info.subscriberCount,
          tabs = emptyList(),
          id = runCatching { info.id }.getOrNull().orEmpty()
        )
      val videosTab = info.tabs.firstOrNull { it.contentFilters.firstOrNull()?.lowercase() == "videos" }
      val fromTab =
        if (videosTab == null) emptyList()
        else runCatching {
          val tab = org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo.getInfo(ServiceList.YouTube, videosTab)
          subsPaging[url] = videosTab to tab.nextPage
          tab.relatedItems.filterIsInstance<StreamInfoItem>().mapNotNull { it.toMediaItem(manifest) }
        }.getOrDefault(emptyList())
      // Fallback: the channel's simple feed of latest uploads (lighter and more reliable).
      val videos = fromTab.ifEmpty { channelFeed(url, manifest) }
        .map { if (it.creator.isBlank() || it.creator == "YouTube") it.copy(creator = info.name) else it }
      header to videos
    }.getOrNull()

  /** A channel's latest uploads from its simple feed (about 15 videos). */
  private fun channelFeed(url: String, manifest: PluginManifest): List<PlexoMediaItem> =
    runCatching {
      org.schabi.newpipe.extractor.feed.FeedInfo.getInfo(ServiceList.YouTube, url).relatedItems
        .filterIsInstance<StreamInfoItem>().mapNotNull { it.toMediaItem(manifest) }
    }.getOrDefault(emptyList())

  /** The next page of a subscribed channel's videos (empty when there are no more). */
  fun subscriptionMore(url: String, channelName: String, manifest: PluginManifest, client: OkHttpClient): List<PlexoMediaItem> =
    runCatching {
      ensureInit(client)
      val (handler, page) = subsPaging[url] ?: return@runCatching emptyList<PlexoMediaItem>()
      if (page == null) return@runCatching emptyList<PlexoMediaItem>()
      val next = org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo.getMoreItems(ServiceList.YouTube, handler, page)
      subsPaging[url] = handler to next.nextPage
      next.items.filterIsInstance<StreamInfoItem>().mapNotNull { it.toMediaItem(manifest) }
        .map { if (it.creator.isBlank() || it.creator == "YouTube") it.copy(creator = channelName) else it }
    }.getOrDefault(emptyList())

  fun subscriptionHasMore(url: String): Boolean = subsPaging[url]?.second != null

  /** One page of a channel section. [more] continues from where the last page ended. */
  fun channelTabItems(
    index: Int,
    more: Boolean,
    manifest: PluginManifest,
    client: OkHttpClient
  ): Pair<List<PlexoMediaItem>, List<com.example.player.ChannelPlaylist>> =
    runCatching {
      ensureInit(client)
      val handler = channelTabs.getOrNull(index) ?: return@runCatching (emptyList<PlexoMediaItem>() to emptyList<com.example.player.ChannelPlaylist>())
      val items: List<org.schabi.newpipe.extractor.InfoItem> =
        if (!more) {
          val tab = org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo.getInfo(ServiceList.YouTube, handler)
          channelNextPages[index] = tab.nextPage
          tab.relatedItems
        } else {
          val page = channelNextPages[index] ?: return@runCatching (emptyList<PlexoMediaItem>() to emptyList<com.example.player.ChannelPlaylist>())
          val next = org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo.getMoreItems(ServiceList.YouTube, handler, page)
          channelNextPages[index] = next.nextPage
          next.items
        }
      val isShorts = handler.contentFilters.firstOrNull()?.lowercase() == "shorts"
      val videos =
        items.filterIsInstance<StreamInfoItem>().mapNotNull { it.toMediaItem(manifest) }
          .map { if (isShorts) it.copy(kind = MediaKind.SHORT) else it }
      val playlists =
        items.filterIsInstance<org.schabi.newpipe.extractor.playlist.PlaylistInfoItem>().map {
          com.example.player.ChannelPlaylist(
            name = it.name,
            url = it.url,
            thumbnail = it.thumbnails.maxByOrNull { t -> t.width }?.url,
            count = it.streamCount
          )
        }
      videos to playlists
    }.getOrDefault(emptyList<PlexoMediaItem>() to emptyList())

  // ---- Study mode searches (Experimental Lab) ----

  /** A video found by Study mode, with the extra clues used to score it. */
  data class StudyVideo(val item: PlexoMediaItem, val uploadMs: Long, val description: String, val channel: String)

  /** A playlist found by Study mode (a possible full course). */
  data class StudyPlaylist(val name: String, val url: String, val channel: String, val thumbnail: String?, val count: Long)

  /** Videos for a study query: up to [pages] pages of YouTube results (videos only, no channels). */
  fun studyVideos(query: String, manifest: PluginManifest, client: OkHttpClient, pages: Int = 2): List<StudyVideo> =
    runCatching {
      ensureInit(client)
      val handler = ServiceList.YouTube.searchQHFactory.fromQuery(query.trim(), listOf("videos"), "")
      val info = org.schabi.newpipe.extractor.search.SearchInfo.getInfo(ServiceList.YouTube, handler)
      val all = info.relatedItems.toMutableList()
      var next = info.nextPage
      var n = 1
      while (next != null && n < pages) {
        val more = runCatching { org.schabi.newpipe.extractor.search.SearchInfo.getMoreItems(ServiceList.YouTube, handler, next) }.getOrNull() ?: break
        all += more.items
        next = more.nextPage
        n++
      }
      all.filterIsInstance<StreamInfoItem>().mapNotNull { s ->
        val m = s.toMediaItem(manifest) ?: return@mapNotNull null
        val up = runCatching { s.uploadDate?.offsetDateTime()?.toInstant()?.toEpochMilli() }.getOrNull() ?: 0L
        val desc = runCatching { s.shortDescription }.getOrNull().orEmpty()
        StudyVideo(m, up, desc, s.uploaderName.orEmpty())
      }
    }.getOrDefault(emptyList())

  /** Every playlist on a channel's Playlists tab (Binge Buddy looks there for a series' seasons). */
  fun channelPlaylistsOf(channelUrl: String, client: OkHttpClient): List<StudyPlaylist> =
    runCatching {
      ensureInit(client)
      val info = org.schabi.newpipe.extractor.channel.ChannelInfo.getInfo(ServiceList.YouTube, channelUrl)
      val tab = info.tabs.firstOrNull { it.contentFilters.firstOrNull()?.lowercase() == "playlists" } ?: return@runCatching emptyList<StudyPlaylist>()
      val first = org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo.getInfo(ServiceList.YouTube, tab)
      val items = first.relatedItems.toMutableList()
      var next = first.nextPage
      var guard = 0
      while (next != null && guard++ < 4) {
        val more = runCatching { org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo.getMoreItems(ServiceList.YouTube, tab, next) }.getOrNull() ?: break
        items += more.items
        next = more.nextPage
      }
      items.filterIsInstance<org.schabi.newpipe.extractor.playlist.PlaylistInfoItem>().map {
        StudyPlaylist(it.name, it.url, info.name, it.thumbnails.maxByOrNull { t -> t.width }?.url, it.streamCount)
      }
    }.getOrDefault(emptyList())

  /** Playlists for a study query (full courses). */
  fun studyPlaylists(query: String, client: OkHttpClient): List<StudyPlaylist> =
    runCatching {
      ensureInit(client)
      val handler = ServiceList.YouTube.searchQHFactory.fromQuery(query.trim(), listOf("playlists"), "")
      val info = org.schabi.newpipe.extractor.search.SearchInfo.getInfo(ServiceList.YouTube, handler)
      info.relatedItems.filterIsInstance<org.schabi.newpipe.extractor.playlist.PlaylistInfoItem>().map {
        StudyPlaylist(
          name = it.name,
          url = it.url,
          channel = it.uploaderName.orEmpty(),
          thumbnail = it.thumbnails.maxByOrNull { t -> t.width }?.url,
          count = it.streamCount
        )
      }
    }.getOrDefault(emptyList())

  /** Searches use this country's region and language for a moment (Study mode), then go back. */
  fun <T> withRegion(language: String, country: String, restoreLanguage: String, restoreCountry: String, block: () -> T): T {
    applyRegion(language, country)
    return try { block() } finally { applyRegion(restoreLanguage, restoreCountry) }
  }

  /** The videos inside a playlist. */
  fun playlistItems(url: String, manifest: PluginManifest, client: OkHttpClient): List<PlexoMediaItem> =
    runCatching {
      ensureInit(client)
      // The whole playlist, page after page (up to 2,000 videos).
      val info = org.schabi.newpipe.extractor.playlist.PlaylistInfo.getInfo(ServiceList.YouTube, url)
      val all = info.relatedItems.toMutableList()
      var next = info.nextPage
      var guard = 0
      while (next != null && guard++ < 20) {
        val more = runCatching { org.schabi.newpipe.extractor.playlist.PlaylistInfo.getMoreItems(ServiceList.YouTube, url, next) }.getOrNull() ?: break
        all += more.items
        next = more.nextPage
      }
      all.mapNotNull { it.toMediaItem(manifest) }
    }.getOrDefault(emptyList())

  private fun StreamInfoItem.toMediaItem(manifest: PluginManifest): PlexoMediaItem? {
    val vid = extractVideoIdFromUrl(url) ?: return null
    val durSec = duration.coerceAtLeast(0L)
    val isShort = streamType == StreamType.VIDEO_STREAM &&
      (url.contains("/shorts/", ignoreCase = true) || durSec in 1L..68L)
    val bestThumb =
      thumbnails.maxByOrNull { it.width }?.url?.takeIf { it.startsWith("http") }
        ?: "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
    return PlexoMediaItem(
      id = "${manifest.id}_$vid",
      uri = "youtube://$vid",
      title = name.ifBlank { "YouTube Video" },
      creator = uploaderName.ifBlank { "YouTube" },
      creatorAvatar = runCatching { uploaderAvatars.maxByOrNull { it.width }?.url }.getOrNull()?.takeIf { it.startsWith("http") },
      creatorUrl = runCatching { uploaderUrl }.getOrNull()?.takeIf { it.startsWith("http") },
      kind = if (isShort) MediaKind.SHORT else MediaKind.VIDEO,
      durationMs = durSec * 1000L,
      thumbnailPath = bestThumb,
      isLocalFile = false,
      sourceLabel = manifest.name,
      qualityLabel = "Auto",
      pluginId = manifest.id,
      category = manifest.categoryTag,
      viewCount = viewCount.takeIf { it >= 0 } ?: -1L,
      uploadedText = uploadedText(runCatching { uploadDate }.getOrNull(), runCatching { textualUploadDate }.getOrNull())
    )
  }

  /** "3 days ago" from YouTube's own text, or worked out from the upload date. */
  private fun uploadedText(date: org.schabi.newpipe.extractor.localization.DateWrapper?, textual: String?): String? {
    val t = textual?.trim().orEmpty()
    if (t.contains("ago", ignoreCase = true) || t.startsWith("Streamed", true) || t.startsWith("Premiered", true)) return t
    val whenMs = runCatching { date?.offsetDateTime()?.toInstant()?.toEpochMilli() }.getOrNull()
    if (whenMs != null && whenMs > 0) return com.example.player.relativeAgo(whenMs)
    return t.ifBlank { null }
  }

  private fun extractVideoIdFromUrl(rawUrl: String): String? {
    val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return null
    uri.getQueryParameter("v")?.takeIf { it.length >= 6 }?.let { return it }
    val segments = uri.pathSegments
    val shortsIdx = segments.indexOf("shorts")
    if (shortsIdx >= 0 && shortsIdx + 1 < segments.size) {
      return segments[shortsIdx + 1].takeIf { it.length >= 6 }
    }
    return if (uri.host?.contains("youtu.be", ignoreCase = true) == true) {
      segments.firstOrNull()?.takeIf { it.length >= 6 }
    } else {
      null
    }
  }

  /** "1080p60 MP4" -> 1080, "2160p (4K) WEBM" -> 2160 (the old digit-joining read 1080p60 as 108060). */
  private fun parseResolutionScore(label: String): Int {
    return Regex("""(\d{3,4})p""").find(label)?.groupValues?.get(1)?.toIntOrNull()
      ?: Regex("""(\d{3,4})""").find(label)?.groupValues?.get(1)?.toIntOrNull()
      ?: 0
  }
}

/** A channel found by search. Counts are -1 when YouTube doesn't show them. */
data class ChannelResult(
  val name: String,
  val url: String,
  val avatar: String?,
  val subscribers: Long,
  val videos: Long,
  val verified: Boolean,
  val pluginId: String,
  val sourceLabel: String
)

/**
 * YouTube's 8K versions (itags 402 and 571, AV1) and other new high sizes aren't in NewPipe
 * Extractor's list of known formats, so it drops them. This reads them from the same YouTube
 * answer the extractor already fetched and unlocks their links the same way it does.
 */
internal object HighResFormats {
  private fun field(o: Any, name: String): Any? =
    runCatching { o.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(o) }.getOrNull()

  // The extractor's JSON objects are plain maps and lists underneath.
  private fun Map<*, *>.str(k: String): String? = this[k]?.toString()
  private fun Map<*, *>.int(k: String, d: Int = 0): Int = (this[k] as? Number)?.toInt() ?: this[k]?.toString()?.toIntOrNull() ?: d
  private fun Map<*, *>.obj(k: String): Map<*, *> = this[k] as? Map<*, *> ?: emptyMap<String, Any>()

  private const val VR_VERSION = "1.65.10"
  private const val VR_UA = "com.google.android.apps.youtube.vr.oculus/$VR_VERSION (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"

  private fun toPlain(v: Any?): Any? = when (v) {
    is org.json.JSONObject -> v.keys().asSequence().associateWith { toPlain(v.opt(it)) }
    is org.json.JSONArray -> (0 until v.length()).map { toPlain(v.opt(it)) }
    else -> v
  }

  /** What the last 8K check found, for the report in the quality panel: video id to text. */
  @Volatile var report: Pair<String, String> = "" to ""

  private data class Client(val label: String, val name: String, val number: String, val version: String, val ua: String, val extra: Map<String, Any>)

  private val clients = listOf(
    // The current Vision Pro build: YouTube gives it every size (8K included) as direct links.
    // The older build NewPipe uses only gets a short list. Same values as Flow and yt-dlp.
    Client("Vision Pro app", "VISIONOS", "101", "1.02",
      "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
      mapOf("osName" to "visionOS", "osVersion" to "26.5.23O471", "deviceMake" to "Apple", "deviceModel" to "RealityDevice17,1")),
    Client("VR app", "ANDROID_VR", "28", "1.65.10",
      "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
      mapOf("deviceMake" to "Oculus", "deviceModel" to "Quest 3", "androidSdkVersion" to 32, "osName" to "Android", "osVersion" to "12L")),
    Client("TV app", "TVHTML5", "7", "7.20250923.13.00",
      "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version", emptyMap())
  )

  /** High sizes (above 4K) from YouTube's VR and TV app answers, with links ready to play. */
  @Volatile private var mintedVisitor: Pair<Long, String>? = null

  /** Asks YouTube for a fresh anonymous visitor id (kept for an hour). */
  private fun mintVisitor(http: okhttp3.OkHttpClient): String? {
    mintedVisitor?.let { (at, v) -> if (System.currentTimeMillis() - at < 3_600_000L) return v }
    val c = clients.first()
    val clientJson = org.json.JSONObject().put("clientName", c.name).put("clientVersion", c.version).put("hl", "en").put("gl", "US")
    c.extra.forEach { (k, v) -> clientJson.put(k, v) }
    val req = okhttp3.Request.Builder()
      .url("https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false")
      .post(org.json.JSONObject().put("context", org.json.JSONObject().put("client", clientJson)).toString().toRequestBody("application/json".toMediaTypeOrNull()))
      .header("User-Agent", c.ua)
      .header("X-YouTube-Client-Name", c.number)
      .header("X-YouTube-Client-Version", c.version)
      .header("X-Goog-Api-Format-Version", "1")
      .header("X-Origin", "https://www.youtube.com")
      .header("Referer", "https://www.youtube.com/")
      .build()
    val v = http.newCall(req).execute().use { r ->
      if (!r.isSuccessful) return null
      org.json.JSONObject(r.body?.string().orEmpty()).optJSONObject("responseContext")?.optString("visitorData")
    }?.takeIf { it.isNotEmpty() } ?: return null
    mintedVisitor = System.currentTimeMillis() to v
    return v
  }

  /** The anonymous visitor id YouTube gave the built-in request; other clients are refused without one. */
  fun visitorDataOf(extractor: Any): String? =
    ((field(extractor, "playerResponse") as? Map<*, *>)?.get("responseContext") as? Map<*, *>)?.get("visitorData")?.toString()

  fun fromOtherClients(videoId: String, http: okhttp3.OkHttpClient, before: String, visitor0: String?): List<org.schabi.newpipe.extractor.stream.VideoStream> {
    val lines = mutableListOf("Shorts player (built in): best $before")
    val visitor = visitor0?.takeIf { it.isNotEmpty() } ?: runCatching { mintVisitor(http) }.getOrNull()
    val quick = http.newBuilder().callTimeout(6, java.util.concurrent.TimeUnit.SECONDS).build()
    var found = emptyList<org.schabi.newpipe.extractor.stream.VideoStream>()
    for (c in clients) {
      val result = runCatching { ask(c, videoId, quick, visitor) }
      val (streams, note) = result.getOrElse { emptyList<org.schabi.newpipe.extractor.stream.VideoStream>() to "failed: ${it.javaClass.simpleName} ${it.message?.take(80).orEmpty()}" }
      lines += "${c.label}: $note"
      if (streams.isNotEmpty()) { found = streams; break }
    }
    lines += if (visitor.isNullOrEmpty()) "(no visitor id)" else if (visitor0.isNullOrEmpty()) "(fresh visitor id)" else "(visitor id from the built-in request)"
    report = videoId to lines.joinToString("\n")
    return found
  }

  private fun ask(c: Client, videoId: String, http: okhttp3.OkHttpClient, visitor: String?): Pair<List<org.schabi.newpipe.extractor.stream.VideoStream>, String> {
    val clientJson = org.json.JSONObject().put("clientName", c.name).put("clientVersion", c.version).put("hl", "en").put("gl", "US")
    c.extra.forEach { (k, v) -> clientJson.put(k, v) }
    if (!visitor.isNullOrEmpty()) clientJson.put("visitorData", visitor)
    val cpn = (1..16).map { "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_".random() }.joinToString("")
    val body = org.json.JSONObject()
      .put("videoId", videoId).put("contentCheckOk", true).put("racyCheckOk", true).put("cpn", cpn)
      .put("context", org.json.JSONObject().put("client", clientJson))
    // The TV app's links are locked; tell YouTube which unlock code we can handle.
    if (c.name == "TVHTML5") {
      runCatching { org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager.getSignatureTimestamp(videoId) }.getOrNull()?.let {
        body.put("playbackContext", org.json.JSONObject().put("contentPlaybackContext", org.json.JSONObject().put("signatureTimestamp", it)))
      }
    }
    val req = okhttp3.Request.Builder()
      .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
      .post(body.toString().toRequestBody("application/json".toMediaTypeOrNull()))
      .header("User-Agent", c.ua)
      .header("X-YouTube-Client-Name", c.number)
      .header("X-YouTube-Client-Version", c.version)
      .header("X-Origin", "https://www.youtube.com")
      .header("Referer", "https://www.youtube.com/")
      .header("X-Goog-Api-Format-Version", "1")
      .apply { if (!visitor.isNullOrEmpty()) header("X-Goog-Visitor-Id", visitor) }
      .build()
    val json = http.newCall(req).execute().use { r ->
      if (!r.isSuccessful) return emptyList<org.schabi.newpipe.extractor.stream.VideoStream>() to "HTTP ${r.code}"
      org.json.JSONObject(r.body?.string().orEmpty())
    }
    val ps = json.optJSONObject("playabilityStatus")
    val status = ps?.optString("status").orEmpty()
    if (status != "OK") return emptyList<org.schabi.newpipe.extractor.stream.VideoStream>() to "$status ${ps?.optString("reason").orEmpty().take(70)}".trim()
    val formats = (toPlain(json.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats")) as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
    val videos = formats.filter { it.str("mimeType").orEmpty().startsWith("video/") }
    val best = videos.maxOfOrNull { it.int("height") } ?: 0
    val out = mutableListOf<org.schabi.newpipe.extractor.stream.VideoStream>()
    val seen = HashSet<String>()
    var failed = 0
    // Prefer each size's normal (SDR) copy; HDR-only sizes still come through.
    for (f in videos.sortedBy { it["colorInfo"] != null }) {
      val height = f.int("height")
      val itag = f.int("itag", -1)
      if (itag < 0 || height <= 2160) continue
      if (!seen.add("$height-${f.int("fps", 30)}")) continue
      val s = runCatching { build(f, itag, f.str("mimeType").orEmpty(), height, videoId, cpn, null) }.getOrNull()
      if (s != null) out += s else failed++
    }
    val note = "OK, ${videos.size} video formats, best ${best}p" + (if (out.isNotEmpty()) ", added ${out.size} above 4K" else "") + (if (failed > 0) ", $failed couldn't be unlocked" else "")
    return out to note
  }

  /** One size from the HLS playlist: separate picture and sound playlists. */
  data class HlsHigh(val height: Int, val fps: Int, val codec: String, val video: String, val audio: String?)

  /**
   * The Vision Pro app's HLS playlist (the "Auto (HLS)" choice) can list sizes above 4K.
   * Returns them, best copy per size (normal colour before HDR), and adds a line to the report.
   */
  fun hlsHigh(videoId: String, master: String, http: okhttp3.OkHttpClient): List<HlsHigh> {
    val text = http.newBuilder().callTimeout(6, java.util.concurrent.TimeUnit.SECONDS).build()
      .newCall(okhttp3.Request.Builder().url(master).build()).execute().use { if (it.isSuccessful) it.body?.string() else null } ?: run {
        addReport(videoId, "Vision Pro (HLS): couldn't read the playlist"); return emptyList()
      }
    fun attr(line: String, k: String) = Regex("""(?:^|[:,])$k=("([^"]*)"|[^,]*)""").find(line)?.let { it.groupValues[2].ifEmpty { it.groupValues[1] } }
    fun abs(u: String) = if (u.startsWith("http")) u else java.net.URI(master).resolve(u).toString()
    val lines = text.lines()
    val audioByGroup = lines.filter { it.startsWith("#EXT-X-MEDIA:") && attr(it, "TYPE") == "AUDIO" && attr(it, "URI") != null }
      .groupBy { attr(it, "GROUP-ID").orEmpty() }
      .mapValues { (_, l) -> (l.firstOrNull { attr(it, "DEFAULT") == "YES" } ?: l.first()).let { abs(attr(it, "URI")!!) } }
    val all = mutableListOf<HlsHigh>()
    lines.forEachIndexed { i, l ->
      if (!l.startsWith("#EXT-X-STREAM-INF:")) return@forEachIndexed
      val h = attr(l, "RESOLUTION")?.substringAfter('x')?.toIntOrNull() ?: return@forEachIndexed
      val uri = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") } ?: return@forEachIndexed
      val fps = attr(l, "FRAME-RATE")?.toDoubleOrNull()?.let { kotlin.math.round(it).toInt() } ?: 30
      val codecs = attr(l, "CODECS").orEmpty()
      val vcodec = codecs.split(',').map { it.trim() }.firstOrNull { it.startsWith("av01") || it.startsWith("vp09") || it.startsWith("avc") || it.startsWith("hvc") || it.startsWith("hev") }.orEmpty()
      all += HlsHigh(h, fps, vcodec, abs(uri), attr(l, "AUDIO")?.let { audioByGroup[it] })
    }
    val best = all.maxOfOrNull { it.height } ?: 0
    addReport(videoId, "Vision Pro (HLS): ${all.size} sizes, best ${best}p")
    fun hdr(c: String) = c.startsWith("vp09.02") || Regex("""^av01\.\d\.\d+[MH]\.10""").containsMatchIn(c)
    return all.filter { it.height > 2160 }
      .sortedWith(compareByDescending<HlsHigh> { it.height }.thenBy { hdr(it.codec) }.thenByDescending { it.fps })
      .distinctBy { it.height }
  }

  private fun addReport(videoId: String, line: String) {
    report = if (report.first == videoId) videoId to (report.second + "\n" + line) else videoId to line
  }

  fun missing(extractor: Any, videoId: String): List<org.schabi.newpipe.extractor.stream.VideoStream> {
    val clients = listOf(
      Triple("androidStreamingData", "androidCpn", "androidStreamingUrlsPoToken"),
      Triple("visionOsStreamingData", "visionOsCpn", null),
      Triple("iosStreamingData", "iosCpn", "iosStreamingUrlsPoToken")
    )
    val out = mutableListOf<org.schabi.newpipe.extractor.stream.VideoStream>()
    val seen = HashSet<Int>()
    for ((dataName, cpnName, potName) in clients) {
      val data = field(extractor, dataName) as? Map<*, *> ?: continue
      val cpn = field(extractor, cpnName) as? String ?: continue
      val pot = potName?.let { field(extractor, it) as? String }
      val formats = data["adaptiveFormats"] as? List<*> ?: continue
      for (any in formats) {
        val f = any as? Map<*, *> ?: continue
        val itag = f.int("itag", -1)
        val mime = f.str("mimeType").orEmpty()
        val height = f.int("height")
        if (itag < 0 || !mime.startsWith("video/") || height < 1440 || itag in seen) continue
        if (org.schabi.newpipe.extractor.services.youtube.ItagItem.isSupported(itag)) continue
        val stream = runCatching { build(f, itag, mime, height, videoId, cpn, pot) }.getOrNull() ?: continue
        seen += itag
        out += stream
      }
    }
    return out
  }

  private fun build(f: Map<*, *>, itag: Int, mime: String, height: Int, videoId: String, cpn: String, pot: String?): org.schabi.newpipe.extractor.stream.VideoStream? {
    val js = org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager::class.java
    var url: String = f.str("url") ?: run {
      val cipherText = f.str("signatureCipher") ?: f.str("cipher") ?: return null
      val cipher = org.schabi.newpipe.extractor.utils.Parser.compatParseMap(cipherText)
      val sig = org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager.deobfuscateSignature(videoId, cipher["s"] ?: "")
      "${cipher["url"]}&${cipher["sp"] ?: "sig"}=$sig"
    }
    val unlocked = runCatching {
      org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager.getUrlWithThrottlingParameterDeobfuscated(videoId, url)
    }.getOrNull()
    // Links that carry no "n" check work as they are.
    url = unlocked ?: if (Regex("[?&]n=").containsMatchIn(url)) return null else url
    url += "&cpn=$cpn"
    if (!pot.isNullOrEmpty()) url += "&pot=$pot"
    if (js.name.isEmpty()) return null

    val fps = f.int("fps", 30)
    val res = "${height}p" + if (fps > 30) "$fps" else ""
    val format = if (mime.contains("webm")) org.schabi.newpipe.extractor.MediaFormat.WEBM else org.schabi.newpipe.extractor.MediaFormat.MPEG_4
    val codec = if (mime.contains("codecs")) mime.split("\"").getOrNull(1).orEmpty() else ""
    val item = org.schabi.newpipe.extractor.services.youtube.ItagItem(itag, org.schabi.newpipe.extractor.services.youtube.ItagItem.ItagType.VIDEO_ONLY, format, res, fps)
    item.setBitrate(f.int("bitrate"))
    item.setWidth(f.int("width"))
    item.setHeight(height)
    item.setFps(fps)
    item.setCodec(codec)
    item.setQuality(f.str("quality"))
    val init = f.obj("initRange")
    val index = f.obj("indexRange")
    item.setInitStart(init.int("start", -1))
    item.setInitEnd(init.int("end", -1))
    item.setIndexStart(index.int("start", -1))
    item.setIndexEnd(index.int("end", -1))
    f.str("contentLength")?.toLongOrNull()?.let { item.setContentLength(it) }
    f.str("approxDurationMs")?.toLongOrNull()?.let { item.setApproxDurationMs(it) }
    return org.schabi.newpipe.extractor.stream.VideoStream.Builder()
      .setId(itag.toString())
      .setContent(url, true)
      .setMediaFormat(format)
      .setIsVideoOnly(true)
      .setResolution(res)
      .setItagItem(item)
      .build()
  }
}
