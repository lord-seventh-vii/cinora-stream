package com.example.core

import android.content.Context
import android.content.SharedPreferences
import com.example.player.MediaKind
import com.example.player.PlexoMediaItem
import com.example.study.Series
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Binge Buddy (Experimental Lab): keeps a series in order and the next episodes downloaded.
 * Settings, per-series choices and the checks that keep wrong videos out.
 */
object BingeBuddy {
  private var prefs: SharedPreferences? = null

  private val _nextCount = MutableStateFlow(1)
  /** How many episodes after the last one watched stay downloaded (default 1: watch one, get the next). */
  val nextCount: StateFlow<Int> = _nextCount
  private val _quality = MutableStateFlow("Best")
  val quality: StateFlow<String> = _quality
  private val _autoDelete = MutableStateFlow(true)
  /** Deletes the download of an episode once a later one is finished. */
  val autoDelete: StateFlow<Boolean> = _autoDelete
  private val _notify = MutableStateFlow(true)
  val notify: StateFlow<Boolean> = _notify
  private val _wifiOnly = MutableStateFlow(false)
  val wifiOnly: StateFlow<Boolean> = _wifiOnly
  private val _chargingOnly = MutableStateFlow(false)
  val chargingOnly: StateFlow<Boolean> = _chargingOnly
  private val _offlineSwitch = MutableStateFlow(true)
  /** When the connection drops mid-episode, carry on from the downloaded copy. */
  val offlineSwitch: StateFlow<Boolean> = _offlineSwitch
  private val _homeRow = MutableStateFlow(true)
  val homeRowOn: StateFlow<Boolean> = _homeRow
  private val _langLock = MutableStateFlow(true)
  val langLock: StateFlow<Boolean> = _langLock
  private val _skipIntro = MutableStateFlow(true)
  val skipIntro: StateFlow<Boolean> = _skipIntro
  private val _storageGuard = MutableStateFlow(true)
  val storageGuard: StateFlow<Boolean> = _storageGuard
  private val _otherChannels = MutableStateFlow(true)
  /** Missing episodes may be looked for on other channels (always asked before adding). */
  val otherChannels: StateFlow<Boolean> = _otherChannels

  fun init(context: Context) {
    if (prefs != null) return
    val p = context.getSharedPreferences("binge_buddy", Context.MODE_PRIVATE)
    prefs = p
    StorageGuard.init(context)
    _nextCount.value = p.getInt("next", 1)
    _quality.value = p.getString("quality", "Best") ?: "Best"
    _autoDelete.value = p.getBoolean("autoDelete", true)
    _notify.value = p.getBoolean("notify", true)
    _wifiOnly.value = p.getBoolean("wifiOnly", false)
    _chargingOnly.value = p.getBoolean("chargingOnly", false)
    _offlineSwitch.value = p.getBoolean("offlineSwitch", true)
    _homeRow.value = p.getBoolean("homeRow", true)
    _langLock.value = p.getBoolean("langLock", true)
    _skipIntro.value = p.getBoolean("skipIntro", true)
    _storageGuard.value = p.getBoolean("storageGuard", true)
    _otherChannels.value = p.getBoolean("otherChannels", true)
  }

  private fun put(key: String, v: Any) {
    val e = prefs?.edit() ?: return
    when (v) {
      is Boolean -> e.putBoolean(key, v)
      is Int -> e.putInt(key, v)
      is String -> e.putString(key, v)
    }
    e.apply()
  }

  fun setNextCount(n: Int) { _nextCount.value = n.coerceIn(1, 10); put("next", _nextCount.value) }
  fun setQuality(q: String) { _quality.value = q; put("quality", q) }
  fun setAutoDelete(on: Boolean) { _autoDelete.value = on; put("autoDelete", on) }
  fun setNotify(on: Boolean) { _notify.value = on; put("notify", on) }
  fun setWifiOnly(on: Boolean) { _wifiOnly.value = on; put("wifiOnly", on) }
  fun setChargingOnly(on: Boolean) { _chargingOnly.value = on; put("chargingOnly", on) }
  fun setOfflineSwitch(on: Boolean) { _offlineSwitch.value = on; put("offlineSwitch", on) }
  fun setHomeRow(on: Boolean) { _homeRow.value = on; put("homeRow", on) }
  fun setLangLock(on: Boolean) { _langLock.value = on; put("langLock", on) }
  fun setSkipIntro(on: Boolean) { _skipIntro.value = on; put("skipIntro", on) }
  fun setStorageGuard(on: Boolean) { _storageGuard.value = on; put("storageGuard", on) }
  fun setOtherChannels(on: Boolean) { _otherChannels.value = on; put("otherChannels", on) }

  // ---- Per series ----

  /**
   * What was chosen for one series. [mode]: "save" (no downloads), "next" (keep the next [n] downloaded,
   * rolling), "around" (n before and after, then rolling), "start" (everything), "new" (only new releases).
   */
  data class SeriesCfg(
    val mode: String = "next",
    val n: Int = 1,
    val quality: String = "Best",
    val wifiOnly: Boolean = false,
    val language: String = "",
    val rejected: Set<String> = emptySet(),
    val rejectedChannels: Set<String> = emptySet(),
    val introFrom: Long = -1,
    val introTo: Long = -1,
    val introAuto: Boolean = false,
    val introAsked: Boolean = false,
    val skips: List<Long> = emptyList()
  ) {
    val downloads get() = mode != "save"
  }

  fun cfg(seriesId: String): SeriesCfg {
    val raw = prefs?.getString("s_$seriesId", null) ?: return SeriesCfg(n = _nextCount.value, quality = _quality.value)
    return runCatching {
      val o = JSONObject(raw)
      fun set(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
      SeriesCfg(
        mode = o.optString("mode", "next"),
        n = o.optInt("n", 1),
        quality = o.optString("quality", "Best"),
        wifiOnly = o.optBoolean("wifi", false),
        language = o.optString("lang", ""),
        rejected = set("rejected"),
        rejectedChannels = set("rejChannels"),
        introFrom = o.optLong("introFrom", -1),
        introTo = o.optLong("introTo", -1),
        introAuto = o.optBoolean("introAuto", false),
        introAsked = o.optBoolean("introAsked", false),
        skips = o.optJSONArray("skips")?.let { a -> (0 until a.length()).map { a.getLong(it) } } ?: emptyList()
      )
    }.getOrDefault(SeriesCfg())
  }

  fun saveCfg(seriesId: String, c: SeriesCfg) {
    val o = JSONObject()
      .put("mode", c.mode).put("n", c.n).put("quality", c.quality).put("wifi", c.wifiOnly).put("lang", c.language)
      .put("rejected", JSONArray(c.rejected.toList())).put("rejChannels", JSONArray(c.rejectedChannels.toList()))
      .put("introFrom", c.introFrom).put("introTo", c.introTo).put("introAuto", c.introAuto).put("introAsked", c.introAsked)
      .put("skips", JSONArray(c.skips.takeLast(6)))
    put("s_$seriesId", o.toString())
  }

  fun updateCfg(seriesId: String, change: (SeriesCfg) -> SeriesCfg) = saveCfg(seriesId, change(cfg(seriesId)))

  // ---- Shared with the screens ----

  /** Episodes with a finished download. */
  val downloaded = MutableStateFlow<Set<String>>(emptySet())

  /** "Pick up where you left off" on Home: each series' next episode. */
  data class NextUp(val seriesId: String, val series: String, val item: PlexoMediaItem, val label: String, val ready: Boolean, val queue: List<PlexoMediaItem>)
  val homeRow = MutableStateFlow<List<NextUp>>(emptyList())

  /** Actions the series page uses (set by the app). */
  interface Actions {
    fun removeWrong(seriesId: String, mediaId: String)
    fun downloadSeason(seriesId: String, season: Int)
    fun setSeriesQuality(seriesId: String, quality: String)
    fun setSeriesWifi(seriesId: String, on: Boolean)
    fun findAgain(seriesId: String)
  }
  @Volatile var actions: Actions? = null

  // ---- Checks: never a wrong video ----

  private val junk = Regex(
    """(?i)\b(trailer|teaser|promo|preview|reaction|reacting|reacts|react|recap|review|explained|amv|edit|status|shorts|#shorts|clip|clips|scene|scenes|bts|behind the scenes|making of|whatsapp|fanmade|fan made|spoof|parody|ending song|opening song|ost|lyrics|lyrical|compilation|best moments|highlights)\b"""
  )
  private val languages = listOf(
    "hindi", "english", "japanese", "tamil", "telugu", "bengali", "bangla", "marathi", "korean", "urdu",
    "punjabi", "malayalam", "kannada", "gujarati", "chinese", "spanish", "indonesian"
  )

  /** Language words in a title ("Hindi", "Eng Sub", Devanagari letters), plus "dub" / "sub". */
  fun langTags(title: String): Set<String> {
    val t = title.lowercase()
    val out = HashSet<String>()
    languages.forEach { if (Regex("""\b$it\b""").containsMatchIn(t)) out += if (it == "bangla") "bengali" else it }
    if (Regex("""\b(eng|en)\s*(sub|dub)""").containsMatchIn(t)) out += "english"
    if (title.any { it in 'ऀ'..'ॿ' }) out += "hindi"
    if (Regex("""\b(dub|dubbed|डब)""").containsMatchIn(t)) out += "dub"
    if (Regex("""\b(sub|subbed|subtitles?)\b""").containsMatchIn(t)) out += "sub"
    return out
  }

  /** Same language as the episode being watched. */
  fun sameLanguage(seed: String, cand: String): Boolean {
    val a = langTags(seed)
    val b = langTags(cand)
    val la = a - setOf("dub", "sub")
    val lb = b - setOf("dub", "sub")
    if (la.isNotEmpty() && lb.isNotEmpty() && la.intersect(lb).isEmpty()) return false
    if (la.isEmpty() && lb.isNotEmpty() && "dub" in b) return false
    if (("dub" in a) != ("dub" in b) && (la.isNotEmpty() || lb.isNotEmpty())) return false
    return true
  }

  /** Lengths close enough to be episodes of the same show (unknown lengths pass). */
  fun lengthFits(seed: PlexoMediaItem, cand: PlexoMediaItem): Boolean {
    if (seed.durationMs <= 0 || cand.durationMs <= 0) return true
    val r = cand.durationMs.toDouble() / seed.durationMs
    return r in 0.45..2.2
  }

  /** Every check a found video must pass to join a series. */
  fun accept(seed: PlexoMediaItem, cand: PlexoMediaItem, showName: String? = null, needNumber: Boolean = true): Boolean {
    if (cand.kind == MediaKind.SHORT || cand.isLocalFile) return false
    if (cand.durationMs in 1..90_000) return false
    val seedJunk = junk.findAll(seed.title).map { it.value.lowercase() }.toSet()
    val candJunk = junk.findAll(cand.title).map { it.value.lowercase() }.toSet()
    if ((candJunk - seedJunk).isNotEmpty()) return false
    val showOk = if (showName != null) Series.sameShow(cand.title, showName + " episode 1") || showWords(showName).all { it in cand.title.lowercase() }
      else Series.sameShow(cand.title, seed.title)
    if (!showOk) return false
    if (needNumber && Series.episodeOf(cand.title) == null) return false
    if (_langLock.value && !sameLanguage(seed.title, cand.title)) return false
    if (!lengthFits(seed, cand)) return false
    return true
  }

  private fun showWords(s: String) = s.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.length >= 2 }

  /** "Ep 7", "S2 Ep 3", "Lecture 4" for a title. */
  fun label(title: String, lecture: Boolean = false): String {
    val e = Series.episodeOf(title) ?: return ""
    val w = if (lecture) "Lecture" else "Ep"
    return if (e.season > 1) "S${e.season} $w ${e.number}" else "$w ${e.number}"
  }

  /** Rough size of a download: megabytes per minute of video at each quality. */
  fun estimateBytes(items: List<PlexoMediaItem>, quality: String): Long {
    val mbPerMin = when {
      quality.contains("Audio", true) -> 1.0
      quality.contains("360") -> 3.0
      quality.contains("480") -> 5.0
      quality.contains("720") -> 10.0
      quality.contains("1080") -> 18.0
      quality.contains("1440") -> 30.0
      quality.contains("2160") || quality.contains("4K", true) -> 50.0
      else -> 22.0
    }
    return items.sumOf { ((it.durationMs.takeIf { d -> d > 0 } ?: 20 * 60_000L) / 60_000.0 * mbPerMin * 1_048_576).toLong() }
  }

  fun sizeLabel(bytes: Long): String =
    if (bytes >= 1_073_741_824) String.format(java.util.Locale.US, "%.1f GB", bytes / 1_073_741_824.0)
    else "${(bytes / 1_048_576).coerceAtLeast(1)} MB"
}

/** Storage guard: downloads pause when the phone is almost full, instead of failing halfway. */
object StorageGuard {
  private var dir: java.io.File? = null
  private var warned = 0L
  const val MIN_FREE = 600L * 1024 * 1024

  fun init(context: Context) {
    dir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES) ?: context.filesDir
  }

  fun freeBytes(): Long = runCatching { dir?.usableSpace ?: Long.MAX_VALUE }.getOrDefault(Long.MAX_VALUE)

  /** True when downloads should wait. */
  fun low(): Boolean = BingeBuddy.storageGuard.value && freeBytes() < MIN_FREE

  /** Says so once an hour at most. */
  fun shouldWarn(): Boolean {
    val now = System.currentTimeMillis()
    if (now - warned < 3_600_000L) return false
    warned = now
    return true
  }
}
