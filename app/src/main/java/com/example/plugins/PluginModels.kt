package com.example.plugins

import kotlinx.serialization.Serializable

@Serializable
enum class PluginEngineType {
  STANDARD_MANIFEST,
  PEERTUBE,
  YOUTUBE,
  NASA_PUBLIC,
  ARCHIVE_ORG,
  WIKIMEDIA_COMMONS,
  RSS_MEDIA,
  WEBSITE_HTML,
  JS_PLUGIN,
  /** GRAYJAY, STREMIO and NUVIO are no longer supported. Kept only so older saved add-on lists
   *  still load; such add-ons are removed on start. */
  GRAYJAY,
  STREMIO,
  NUVIO
}

@Serializable
data class WebsiteScraperConfig(
  val catalogPageUrl: String = "",
  val searchUrlTemplate: String? = null,
  val itemLinkFilter: String = "",
  val streamRegexOverride: String = ""
)

@Serializable
enum class PluginCapability(val label: String, val description: String) {
  HOME_FEED("Home Feed", "Provide videos for your Home and Explore feeds"),
  SEARCH("Search", "Allow unified search across this source"),
  SHORTS("Shorts", "Provide vertical short-form clips"),
  COMMENTS("Comments", "Fetch video comments and timestamps"),
  RELATED_VIDEOS("Recommendations", "Fetch related videos while watching"),
  SUBTITLES("Subtitles", "Fetch caption tracks (VTT/SRT)"),
  ACCOUNT_LOGIN("Account Sign-In", "Open a sandboxed login screen for this domain"),
  SKIP_SEGMENTS("Skip Hooks", "Optional intro/sponsor chapter timestamps"),
  DOWNLOADS("Downloads", "Allow offline saving from approved domains")
}

@Serializable
data class VideoChapter(
  val title: String,
  val startMs: Long
)

@Serializable
data class SubtitleTrack(
  val label: String,
  val languageCode: String,
  val url: String,
  val mimeType: String = "text/vtt"
)

@Serializable
data class QualityVariant(
  val label: String,
  val url: String,
  val audioUrl: String? = null,
  /** Extra request headers this stream needs (e.g. Referer). */
  val headers: Map<String, String> = emptyMap(),
  /** Spoken language of this copy, e.g. "Japanese" or "English". */
  val audioLanguage: String? = null
)

@Serializable
data class VideoComment(
  val id: String,
  val author: String,
  val text: String,
  val publishedLabel: String = "",
  val likesCount: Int = 0,
  val avatarUrl: String? = null,
  val pinned: Boolean = false,
  /** The video's creator gave this comment a heart. */
  val hearted: Boolean = false,
  /** Written by the video's own creator. */
  val byCreator: Boolean = false,
  val replyCount: Int = 0,
  /** Opaque key for loading this comment's replies (YouTube only). */
  val repliesKey: String? = null
)

@Serializable
data class PluginVideoEntry(
  val id: String,
  val title: String,
  val creator: String,
  val streamUrl: String,
  val thumbnailUrl: String? = null,
  val durationMs: Long = 0L,
  val isShort: Boolean = false,
  val category: String = "Featured",
  val qualities: List<QualityVariant> = emptyList(),
  val subtitles: List<SubtitleTrack> = emptyList(),
  val chapters: List<VideoChapter> = emptyList(),
  val comments: List<VideoComment> = emptyList(),
  val relatedIds: List<String> = emptyList(),
  val webUrl: String? = null
)

@Serializable
data class PluginEndpoints(
  val homeFeedUrl: String? = null,
  val searchUrlTemplate: String? = null,
  val loginUrl: String? = null
)

@Serializable
data class PluginManifest(
  val id: String,
  val name: String,
  val version: String = "1.0.0",
  val author: String = "Community",
  val description: String = "",
  val sourceUrl: String = "",
  val allowedDomains: List<String> = emptyList(),
  val urlPatterns: List<String> = emptyList(),
  val capabilities: List<PluginCapability> = listOf(PluginCapability.HOME_FEED, PluginCapability.SEARCH),
  val engineType: PluginEngineType = PluginEngineType.STANDARD_MANIFEST,
  val categoryTag: String = "Open Video",
  val endpoints: PluginEndpoints = PluginEndpoints(),
  val websiteConfig: WebsiteScraperConfig = WebsiteScraperConfig(),
  val catalog: List<PluginVideoEntry> = emptyList(),
  val script: String = "",
  val scriptAsset: String = "",
  /** Raw config JSON of an add-on (unused today). */
  val rawConfig: String = "",
  /** The site the add-on is for (used for its logo). */
  val platformUrl: String = "",
  val iconUrl: String = ""
) {
  /** True when the manifest declares an adult / 18+ category tag. */
  val isAdult: Boolean
    get() =
      categoryTag.contains("adult", ignoreCase = true) ||
        categoryTag.contains("18+") ||
        categoryTag.contains("nsfw", ignoreCase = true)
}

@Serializable
enum class SponsorBlockCategory(
  val apiKey: String,
  val label: String,
  val colorHex: Long
) {
  SPONSOR("sponsor", "Sponsor", 0xFF00D400),
  SELFPROMO("selfpromo", "Unpaid / Self-Promo", 0xFFFFD600),
  INTERACTION("interaction", "Interaction Reminder", 0xFFCC00FF),
  INTRO("intro", "Intro / Intermission", 0xFF00E5FF),
  OUTRO("outro", "Endcards / Credits", 0xFF3D5AFE),
  PREVIEW("preview", "Preview / Recap", 0xFF008FD6),
  FILLER("filler", "Tangent / Jokes", 0xFF9C27B0);

  companion object {
    val defaultKeys: List<String> = entries.map { it.apiKey }

    fun fromApiKey(key: String): SponsorBlockCategory =
      entries.firstOrNull { it.apiKey.equals(key, ignoreCase = true) } ?: SPONSOR
  }
}

@Serializable
data class InstalledPlugin(
  val manifest: PluginManifest,
  val enabled: Boolean = true,
  val approvedDomains: List<String> = manifest.allowedDomains,
  val approvedCapabilities: List<PluginCapability> = manifest.capabilities,
  val installedAtMs: Long = System.currentTimeMillis(),
  val defaultQuality: String = "Auto",
  val sponsorBlockEnabled: Boolean = true,
  val sponsorBlockCategories: List<String> = SponsorBlockCategory.defaultKeys,
  val isGoogleSignedIn: Boolean = false
)

@Serializable
data class SponsorBlockSegment(
  val uuid: String,
  val category: String,
  val startMs: Long,
  val endMs: Long
)

data class VideoDetailsBundle(
  val relatedItems: List<com.example.player.PlexoMediaItem> = emptyList(),
  val comments: List<VideoComment> = emptyList(),
  val chapters: List<VideoChapter> = emptyList(),
  val qualities: List<QualityVariant> = emptyList(),
  val subtitles: List<SubtitleTrack> = emptyList(),
  val sponsorSegments: List<SponsorBlockSegment> = emptyList(),
  val activePluginName: String? = null,
  val usedFallbackMirror: Boolean = false
)
