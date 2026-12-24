package com.example.core

import android.content.Context
import android.content.SharedPreferences
import com.example.player.PlexoMediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Settings for the YouTube extras (each has its own switch in Settings). */
object ExtrasPrefs {
  private lateinit var sp: SharedPreferences
  // Declared first: the switches below register themselves here to be loaded in init().
  private val pending = mutableListOf<() -> Unit>()
  private fun flow(key: String, def: Boolean) = MutableStateFlow(def).also { f -> pending += { f.value = sp.getBoolean(key, def) } }

  private val _ryd = flow("ryd", true)
  val returnDislikes: StateFlow<Boolean> = _ryd.asStateFlow()
  private val _deArrow = flow("dearrow", false)
  val deArrow: StateFlow<Boolean> = _deArrow.asStateFlow()
  private val _lyrics = flow("lyrics", true)
  val lyrics: StateFlow<Boolean> = _lyrics.asStateFlow()
  private val _breaks = flow("break_reminder", false)
  val breakReminder: StateFlow<Boolean> = _breaks.asStateFlow()
  private val _bedtime = flow("bedtime_reminder", false)
  val bedtimeReminder: StateFlow<Boolean> = _bedtime.asStateFlow()
  private val _eq = flow("equalizer", false)
  val equalizer: StateFlow<Boolean> = _eq.asStateFlow()
  // Quiet mode 🤫: watch without sound, with captions (or lyrics) floating over the video.
  private val _quiet = flow("quiet_mode", false)
  val quietMode: StateFlow<Boolean> = _quiet.asStateFlow()
  private val _quietAsk = flow("quiet_ask", true)
  /** Offer Quiet mode when the volume is turned all the way down. */
  val quietAsk: StateFlow<Boolean> = _quietAsk.asStateFlow()
  private val _quietAutoOff = flow("quiet_auto_off", true)
  // Superpowers added after the first 1.0 test builds; all on by default.
  private val _pageGlow = MutableStateFlow("Soft").also { f -> pending += { f.value = sp.getString("page_glow", "Soft") ?: "Soft" } }
  /** Glow behind the player page: "Soft" (slow colour wash) or "Live" (blurred copy following the video). */
  val pageGlow: StateFlow<String> = _pageGlow.asStateFlow()
  fun setPageGlow(v: String) { _pageGlow.value = v; sp.edit().putString("page_glow", v).apply() }
  private val _sliderStyle = MutableStateFlow("Classic").also { f -> pending += { f.value = sp.getString("slider_style", "Classic") ?: "Classic" } }
  /** Player seek-bar look (Settings → Appearance → Player slider). */
  val sliderStyle: StateFlow<String> = _sliderStyle.asStateFlow()
  fun setSliderStyle(v: String) { _sliderStyle.value = v; sp.edit().putString("slider_style", v).apply() }
  private val _audioOnlyPower = flow("power_audio_only", true)
  /** 🎧 Audio only button in the player. */
  val audioOnlyPower: StateFlow<Boolean> = _audioOnlyPower.asStateFlow()
  private val _extraThemes = flow("power_extra_themes", true)
  /** Flat dark and Pure black themes. */
  val extraThemes: StateFlow<Boolean> = _extraThemes.asStateFlow()
  private val _playlistEditor = flow("power_playlist_editor", true)
  /** Long-press to save to a playlist, drag to reorder, ✕ to remove. */
  val playlistEditor: StateFlow<Boolean> = _playlistEditor.asStateFlow()
  private val _subsImport = flow("power_subs_import", true)
  /** Import subscriptions from Google Takeout or NewPipe. */
  val subsImport: StateFlow<Boolean> = _subsImport.asStateFlow()
  private val _chapters = flow("power_chapters", true)
  /** Chapter marks on the seek bar, the current chapter's name and the chapter list. */
  val chapters: StateFlow<Boolean> = _chapters.asStateFlow()
  /** Raising the volume switches Quiet mode off. */
  val quietAutoOff: StateFlow<Boolean> = _quietAutoOff.asStateFlow()
  private val _quietLow = flow("quiet_low", false)
  /** false = muted, true = very low volume. */
  val quietVeryLow: StateFlow<Boolean> = _quietLow.asStateFlow()
  // Settings rows show a short funny line under each name, unless the clean look is chosen.
  private val _rowSubtitles = flow("row_subtitles", true)
  val rowSubtitles: StateFlow<Boolean> = _rowSubtitles.asStateFlow()

  /** Player buttons that can be shown or hidden. */
  val playerButtonKeys = listOf("audio", "quiet", "cast", "subtitles", "pip", "autoplay", "sleep", "lyrics", "equalizer")
  private val _buttons = MutableStateFlow(playerButtonKeys.toSet())
  val playerButtons: StateFlow<Set<String>> = _buttons.asStateFlow()

  private val _breakMinutes = MutableStateFlow(60)
  val breakMinutes: StateFlow<Int> = _breakMinutes.asStateFlow()
  private val _bedtimeHour = MutableStateFlow(23)
  val bedtimeHour: StateFlow<Int> = _bedtimeHour.asStateFlow()

  fun init(context: Context) {
    if (::sp.isInitialized) return
    sp = context.applicationContext.getSharedPreferences("cinora_extras", Context.MODE_PRIVATE)
    pending.forEach { it() }
    _buttons.value = sp.getStringSet("player_buttons", null)?.toSet() ?: playerButtonKeys.toSet()
    // Buttons added in an update start out shown, even for people who customised the list before.
    if (!sp.getBoolean("btn_quiet_added", false)) {
      _buttons.value = _buttons.value + "quiet"
      sp.edit().putBoolean("btn_quiet_added", true).putStringSet("player_buttons", _buttons.value).apply()
    }
    if (!sp.getBoolean("btn_audio_added", false)) {
      _buttons.value = _buttons.value + "audio"
      sp.edit().putBoolean("btn_audio_added", true).putStringSet("player_buttons", _buttons.value).apply()
    }
    _breakMinutes.value = sp.getInt("break_minutes", 60)
    _bedtimeHour.value = sp.getInt("bedtime_hour", 23)
  }

  private fun put(key: String, f: MutableStateFlow<Boolean>, v: Boolean) { f.value = v; sp.edit().putBoolean(key, v).apply() }
  fun setReturnDislikes(v: Boolean) = put("ryd", _ryd, v)
  fun setDeArrow(v: Boolean) = put("dearrow", _deArrow, v)
  fun setLyrics(v: Boolean) = put("lyrics", _lyrics, v)
  fun setBreakReminder(v: Boolean) = put("break_reminder", _breaks, v)
  fun setBedtimeReminder(v: Boolean) = put("bedtime_reminder", _bedtime, v)
  fun setEqualizer(v: Boolean) = put("equalizer", _eq, v)
  fun setQuietMode(v: Boolean) = put("quiet_mode", _quiet, v)
  fun setQuietAsk(v: Boolean) = put("quiet_ask", _quietAsk, v)
  fun setQuietAutoOff(v: Boolean) = put("quiet_auto_off", _quietAutoOff, v)
  fun setAudioOnlyPower(v: Boolean) = put("power_audio_only", _audioOnlyPower, v)
  fun setExtraThemes(v: Boolean) = put("power_extra_themes", _extraThemes, v)
  fun setPlaylistEditor(v: Boolean) = put("power_playlist_editor", _playlistEditor, v)
  fun setSubsImport(v: Boolean) = put("power_subs_import", _subsImport, v)
  fun setChapters(v: Boolean) = put("power_chapters", _chapters, v)
  fun setQuietVeryLow(v: Boolean) = put("quiet_low", _quietLow, v)
  fun setRowSubtitles(v: Boolean) = put("row_subtitles", _rowSubtitles, v)
  fun setBreakMinutes(v: Int) { _breakMinutes.value = v; sp.edit().putInt("break_minutes", v).apply() }
  fun setBedtimeHour(v: Int) { _bedtimeHour.value = v; sp.edit().putInt("bedtime_hour", v).apply() }
  fun setPlayerButton(key: String, shown: Boolean) {
    val s = if (shown) _buttons.value + key else _buttons.value - key
    _buttons.value = s
    sp.edit().putStringSet("player_buttons", s).apply()
  }
}

private val extrasHttp: OkHttpClient by lazy {
  OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
}

private fun sha256Hex(text: String): String =
  MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

/** The 11-character YouTube ID of an item, if it is a YouTube video. */
fun youTubeIdOf(item: PlexoMediaItem): String? {
  if (item.pluginId?.contains("youtube") != true) return null
  val id = item.id.takeLast(11)
  return id.takeIf { Regex("[A-Za-z0-9_-]{11}").matches(it) }
}

/**
 * Return YouTube Dislike: shows dislike counts again, from returnyoutubedislikeapi.com.
 * That service receives the ID of the video being watched.
 */
object ReturnDislike {
  data class Votes(val likes: Long, val dislikes: Long)
  private val cache = ConcurrentHashMap<String, Votes>()

  fun fetch(videoId: String): Votes? {
    cache[videoId]?.let { return it }
    return runCatching {
      extrasHttp.newCall(Request.Builder().url("https://returnyoutubedislikeapi.com/votes?videoId=$videoId").build()).execute().use { r ->
        if (!r.isSuccessful) return null
        val o = JSONObject(r.body?.string().orEmpty())
        Votes(o.optLong("likes", -1), o.optLong("dislikes", -1)).also { cache[videoId] = it }
      }
    }.getOrNull()
  }
}

/**
 * DeArrow: crowd-sourced honest titles and thumbnails instead of clickbait.
 * Titles are looked up privately: the service only gets 4 characters of a scrambled video ID
 * and answers for every video sharing them. Replacement thumbnails come from DeArrow's image
 * server, which does see the video ID.
 */
object DeArrow {
  data class Branding(val title: String?, val thumbnailUrl: String?)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val gate = Semaphore(3)
  private val asked = ConcurrentHashMap.newKeySet<String>()
  private val prefixDone = ConcurrentHashMap.newKeySet<String>()
  private val _map = MutableStateFlow<Map<String, Branding>>(emptyMap())
  val branding: StateFlow<Map<String, Branding>> = _map.asStateFlow()

  fun request(item: PlexoMediaItem) {
    if (!ExtrasPrefs.deArrow.value) return
    val id = youTubeIdOf(item) ?: return
    if (!asked.add(id)) return
    val prefix = sha256Hex(id).take(4)
    if (prefixDone.contains(prefix)) return
    scope.launch {
      gate.withPermit {
        if (!prefixDone.add(prefix)) return@withPermit
        runCatching {
          extrasHttp.newCall(Request.Builder().url("https://sponsor.ajay.app/api/branding/$prefix").build()).execute().use { r ->
            if (!r.isSuccessful) return@use
            val o = JSONObject(r.body?.string().orEmpty())
            val found = HashMap<String, Branding>()
            o.keys().forEach { vid ->
              val v = o.optJSONObject(vid) ?: return@forEach
              val title = pickTitle(v.optJSONArray("titles"))
              val thumb = pickThumb(vid, v.optJSONArray("thumbnails"))
              if (title != null || thumb != null) found[vid] = Branding(title, thumb)
            }
            if (found.isNotEmpty()) _map.value = _map.value + found
          }
        }
      }
    }
  }

  private fun pickTitle(a: JSONArray?): String? {
    a ?: return null
    for (i in 0 until a.length()) {
      val t = a.optJSONObject(i) ?: continue
      if (t.optBoolean("original")) return null
      if (t.optInt("votes", 0) >= 0 || t.optBoolean("locked")) {
        // DeArrow marks words that should stay as typed with ">"; drop the marks.
        return t.optString("title").replace(">", "").trim().takeIf { it.isNotBlank() }
      }
    }
    return null
  }

  private fun pickThumb(videoId: String, a: JSONArray?): String? {
    a ?: return null
    for (i in 0 until a.length()) {
      val t = a.optJSONObject(i) ?: continue
      if (t.optBoolean("original")) return null
      if (t.optInt("votes", 0) >= 0 || t.optBoolean("locked")) {
        val time = t.optDouble("timestamp", -1.0)
        if (time < 0) return null
        return "https://dearrow-thumb.ajay.app/api/v1/getThumbnail?videoID=$videoId&time=$time"
      }
    }
    return null
  }

  fun titleFor(item: PlexoMediaItem, map: Map<String, Branding>): String =
    if (!ExtrasPrefs.deArrow.value) item.title else youTubeIdOf(item)?.let { map[it]?.title } ?: item.title

  fun thumbFor(item: PlexoMediaItem, map: Map<String, Branding>): String? =
    if (!ExtrasPrefs.deArrow.value) item.thumbnailPath else youTubeIdOf(item)?.let { map[it]?.thumbnailUrl } ?: item.thumbnailPath
}

/**
 * Lyrics for music videos, from LRCLIB (lrclib.net, free and open). Only asked when the user
 * opens Lyrics; it receives the song and artist name.
 */
object Lyrics {
  data class Line(val timeMs: Long, val text: String)
  data class Result(val title: String, val artist: String, val synced: List<Line>, val plain: String)

  /** Turns "Artist - Song (Official Video) [4K]" into artist and song names. */
  fun guess(item: PlexoMediaItem): Pair<String, String> {
    var t = item.title
      .replace(Regex("""[\(\[][^\)\]]*(official|video|audio|lyric|lyrics|visuali[sz]er|4k|hd|mv|remaster|live)[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE), "")
      .replace(Regex("""\b(official (music )?video|lyrics?|audio)\b""", RegexOption.IGNORE_CASE), "")
      .trim()
    var artist = item.creator.removeSuffix(" - Topic").replace(Regex("VEVO$", RegexOption.IGNORE_CASE), "").trim()
    val dash = Regex("""\s[-–—]\s""").find(t)
    if (dash != null) {
      artist = t.substring(0, dash.range.first).trim()
      t = t.substring(dash.range.last + 1).trim()
    }
    t = t.replace(Regex("""\s+(ft\.?|feat\.?)\s.*$""", RegexOption.IGNORE_CASE), "").trim()
    return artist to t
  }

  fun fetch(item: PlexoMediaItem): Result? {
    val (artist, song) = guess(item)
    val durationS = item.durationMs / 1000
    return runCatching {
      val url =
        okhttp3.HttpUrl.Builder().scheme("https").host("lrclib.net").addPathSegments("api/search")
          .addQueryParameter("track_name", song)
          .apply { if (artist.isNotBlank()) addQueryParameter("artist_name", artist) }
          .build()
      extrasHttp.newCall(
        Request.Builder().url(url).header("User-Agent", "${AppInfo.NAME}/${AppInfo.VERSION} (${AppInfo.RELEASE_PAGE})").build()
      ).execute().use { r ->
        if (!r.isSuccessful) return null
        val arr = JSONArray(r.body?.string().orEmpty())
        if (arr.length() == 0) return null
        // Prefer a match of about the same length, with synced lyrics.
        val best =
          (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .sortedWith(
              compareBy<JSONObject> { if (durationS > 0) kotlin.math.abs(it.optDouble("duration", 0.0) - durationS) > 4 else false }
                .thenBy { it.optString("syncedLyrics").isBlank() }
            ).first()
        Result(
          title = best.optString("trackName"),
          artist = best.optString("artistName"),
          synced = parseLrc(best.optString("syncedLyrics")),
          plain = best.optString("plainLyrics")
        )
      }
    }.getOrNull()
  }

  private fun parseLrc(lrc: String): List<Line> {
    if (lrc.isBlank() || lrc == "null") return emptyList()
    val rx = Regex("""\[(\d+):(\d+(?:\.\d+)?)\](.*)""")
    return lrc.lines().mapNotNull { l ->
      val m = rx.find(l) ?: return@mapNotNull null
      val ms = m.groupValues[1].toLong() * 60_000 + (m.groupValues[2].toDouble() * 1000).toLong()
      Line(ms, m.groupValues[3].trim())
    }.sortedBy { it.timeMs }
  }
}
