package com.example.player

import com.example.plugins.QualityVariant
import com.example.plugins.SponsorBlockCategory
import com.example.plugins.SponsorBlockSegment
import com.example.plugins.SubtitleTrack
import com.example.plugins.VideoChapter
import com.example.plugins.VideoComment
import kotlinx.serialization.Serializable

@Serializable
enum class MediaKind {
  VIDEO,
  AUDIO,
  SHORT
}

@Serializable
data class AudioTrackOption(val label: String, val url: String, val original: Boolean = false, val lang: String? = null)

/** What a channel page shows at the top, and the sections it offers. */
data class ChannelHeader(
  val name: String,
  val url: String,
  val avatar: String?,
  val banner: String?,
  val subscribers: Long,
  val tabs: List<String>,
  val id: String = "",
  val description: String = ""
)

data class ChannelPost(val text: String, val image: String?, val time: String)

data class ChannelPlaylist(val name: String, val url: String, val thumbnail: String?, val count: Long)

@Serializable
data class ActorLink(val name: String, val url: String)

@Serializable
data class PlexoMediaItem(
  val id: String,
  val uri: String,
  val audioUri: String? = null,
  val title: String,
  val creator: String,
  val creatorUrl: String? = null,
  val creatorAvatar: String? = null,
  val audioTracks: List<AudioTrackOption> = emptyList(),
  val originalAudioLang: String? = null,
  val previewUrl: String? = null,
  val actors: List<ActorLink> = emptyList(),
  val kind: MediaKind,
  val durationMs: Long = 0L,
  val thumbnailPath: String? = null,
  val isLocalFile: Boolean = true,
  val sourceLabel: String = "Local Phone",
  val qualityLabel: String = "Original",
  val pluginId: String? = null,
  val category: String = "Local",
  val qualities: List<QualityVariant> = emptyList(),
  val subtitles: List<SubtitleTrack> = emptyList(),
  val chapters: List<VideoChapter> = emptyList(),
  val comments: List<VideoComment> = emptyList(),
  val relatedIds: List<String> = emptyList(),
  val sponsorSegments: List<SponsorBlockSegment> = emptyList(),
  /** View count, or -1 when unknown. */
  val viewCount: Long = -1L,
  /** When it was uploaded, as the site says it ("2 days ago", "3 weeks ago"). */
  val uploadedText: String? = null,
  /** Small frames shown above the seek bar while dragging. */
  val storyboard: Storyboard? = null,
  /** The video's description, as plain text. */
  val description: String? = null,
  /** Original page URL on the source site (kept after stream resolution for comments/related/chapters). */
  val sourcePageUrl: String? = null
)

/** A grid of small frames in each page image; frame n shows the video at n * msPerFrame. */
@Serializable
data class Storyboard(
  val pages: List<String>,
  val frameWidth: Int,
  val frameHeight: Int,
  val columns: Int,
  val rows: Int,
  val totalFrames: Int,
  val msPerFrame: Long
) {
  data class Frame(val url: String, val column: Int, val row: Int)

  fun frameAt(positionMs: Long): Frame? {
    if (pages.isEmpty() || msPerFrame <= 0) return null
    val perPage = columns * rows
    val index = (positionMs / msPerFrame).toInt().coerceIn(0, (totalFrames - 1).coerceAtLeast(0))
    val page = (index / perPage).coerceAtMost(pages.lastIndex)
    val inPage = index - page * perPage
    return Frame(pages[page], inPage % columns, inPage / columns)
  }
}

enum class PlayerMode {
  HIDDEN,
  MINI,
  VIDEO_FULL
}

data class PlayerUiState(
  val currentItem: PlexoMediaItem? = null,
  val queue: List<PlexoMediaItem> = emptyList(),
  val currentIndex: Int = 0,
  val playerMode: PlayerMode = PlayerMode.HIDDEN,
  val isPlaying: Boolean = false,
  val isBuffering: Boolean = false,
  val isResolvingStream: Boolean = false,
  val videoWidth: Int = 0,
  val videoHeight: Int = 0,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val playbackSpeed: Float = 1.0f,
  val isHoldBoostActive: Boolean = false,
  val shuffleEnabled: Boolean = false,
  val repeatOne: Boolean = false,
  val autoPlayNext: Boolean = false,
  val subtitlesEnabled: Boolean = false,
  /** The caption track picked from the CC list (its label), or null for automatic. */
  val subtitleLabel: String? = null,
  val selectedQuality: String = "Auto",
  val isFavorite: Boolean = false,
  val relatedItems: List<PlexoMediaItem> = emptyList(),
  val isLoadingMoreRelated: Boolean = false,
  val activeComments: List<VideoComment> = emptyList(),
  val sponsorSegments: List<SponsorBlockSegment> = emptyList(),
  val sponsorBlockEnabled: Boolean = true,
  val activeSponsorCategories: Set<String> = SponsorBlockCategory.defaultKeys.toSet(),
  val lastSkippedSponsorCategory: String? = null,
  val sleepTimerRemainingMinutes: Int = 0,
  val usedMirrorFallback: Boolean = false
)

fun isVerticalVideo(videoWidth: Int, videoHeight: Int, kind: MediaKind): Boolean =
  (videoHeight > videoWidth && videoWidth > 0) || kind == MediaKind.SHORT


/** "5 minutes ago", "3 days ago", "2 years ago". */
fun relativeAgo(epochMs: Long, now: Long = System.currentTimeMillis()): String {
  val s = ((now - epochMs) / 1000).coerceAtLeast(0)
  fun p(n: Long, u: String) = "$n $u" + (if (n == 1L) "" else "s") + " ago"
  return when {
    s < 60 -> "just now"
    s < 3600 -> p(s / 60, "minute")
    s < 86_400 -> p(s / 3600, "hour")
    s < 7 * 86_400 -> p(s / 86_400, "day")
    s < 30 * 86_400 -> p(s / (7 * 86_400), "week")
    s < 365 * 86_400 -> p(s / (30 * 86_400), "month")
    else -> p(s / (365 * 86_400), "year")
  }
}

/** "1.2M views" style. */
fun compactViews(n: Long): String {
  if (n < 0) return ""
  fun f(v: Double, u: String) = String.format(java.util.Locale.US, if (v < 10) "%.1f" else "%.0f", v).removeSuffix(".0") + u
  val num =
    when {
      n >= 1_000_000_000 -> f(n / 1e9, "B")
      n >= 1_000_000 -> f(n / 1e6, "M")
      n >= 1_000 -> f(n / 1e3, "K")
      else -> n.toString()
    }
  return num + if (n == 1L) " view" else " views"
}

/** Parse YouTube's "1,234,567 views" / "1.2M views" / "No views" text into a number. */
fun parseViewText(text: String?): Long {
  val t = text?.trim()?.lowercase() ?: return -1L
  if (t.isBlank()) return -1L
  if (t.startsWith("no view")) return 0L
  val m = Regex("""([\d.,]+)\s*([kmb]|lakh|crore)?""").find(t) ?: return -1L
  val raw = m.groupValues[1]
  val unit = m.groupValues[2]
  return if (unit.isEmpty()) raw.replace(",", "").substringBefore('.').toLongOrNull() ?: -1L
  else {
    val v = raw.replace(",", "").toDoubleOrNull() ?: return -1L
    val mult = when (unit) { "k" -> 1e3; "m" -> 1e6; "b" -> 1e9; "lakh" -> 1e5; "crore" -> 1e7; else -> 1.0 }
    (v * mult).toLong()
  }
}
