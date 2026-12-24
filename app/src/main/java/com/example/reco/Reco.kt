package com.example.reco

import android.content.Context
import com.example.player.MediaKind
import com.example.player.PlexoMediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

/** A topic you chose: a meaning-model topic ("c:cricket") or your own word ("w:f1"). [strength] is -1 (less) to +1 (more). */
data class Interest(val key: String, val label: String, val strength: Float)

/** Something never to show. [kind] is "topic", "channel" or "hashtag"; [until] 0 means forever. */
data class Block(val text: String, val kind: String, val until: Long) {
  fun active(now: Long = System.currentTimeMillis()) = until == 0L || until > now
}

/** One person's (or one use's) feed: everything Cinora learned for it. */
data class RecoProfile(
  val id: String,
  val name: String,
  val emoji: String,
  val interests: List<Interest> = emptyList(),
  val blocks: List<Block> = emptyList(),
  /** Channel → liking, -10..10. */
  val channels: Map<String, Float> = emptyMap(),
  /** Long-term taste: "c:topic" or "w:word" → -10..10. Changes slowly. */
  val longTaste: Map<String, Float> = emptyMap(),
  /** Short-term taste: key → (value, when). Fades within the hour. */
  val shortTaste: Map<String, Pair<Float, Long>> = emptyMap(),
  /** Time-of-day habits: slot ("weekday-morning") → key → weight. */
  val habits: Map<String, Map<String, Float>> = emptyMap(),
  /** Usual video length per slot, as ln(minutes). */
  val slotLength: Map<String, Float> = emptyMap(),
  /** Words learned to mean a topic: word → topic → count. */
  val learnedWords: Map<String, Map<String, Float>> = emptyMap(),
  /** Videos marked "Not interested" or swiped away. */
  val hidden: Set<String> = emptySet(),
  /** Video → when it was last watched to the end. */
  val finished: Map<String, Long> = emptyMap(),
  /** Counts of what was learned from (finished, liked, skipped…). */
  val signals: Map<String, Int> = emptyMap()
)

/** Why a video is in the feed, for "Why am I seeing this?". */
data class Reason(val text: String, val topicKey: String? = null, val channel: String? = null)

/**
 * Cinora's recommendation engine. Everything is learned and kept on the phone, with no account:
 * what you finish, rewatch, like, save and skip; your chosen and blocked topics; time-of-day
 * habits; separate profiles. Ranking runs off the main thread and only ever reorders and filters
 * videos already fetched, so it never slows the feed.
 */
object Reco {
  private lateinit var dir: File
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var saveJob: Job? = null

  private val _profile = MutableStateFlow(RecoProfile("me", "Me", "🙂"))
  val profile: StateFlow<RecoProfile> = _profile.asStateFlow()
  private val _profiles = MutableStateFlow(listOf(_profile.value.let { Triple(it.id, it.name, it.emoji) }))
  /** All profiles: id, name, emoji. */
  val profiles: StateFlow<List<Triple<String, String, String>>> = _profiles.asStateFlow()
  private val _enabled = MutableStateFlow(true)
  /** Personalised Home on or off (blocks always apply). */
  val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
  private val _paused = MutableStateFlow(false)
  /** Pause learning: watch like incognito. */
  val paused: StateFlow<Boolean> = _paused.asStateFlow()
  private val _mood = MutableStateFlow<String?>(null)
  /** Home mood chip: Chill, Learn, Laugh, Music, Long watch (null = none). */
  val mood: StateFlow<String?> = _mood.asStateFlow()
  private val _version = MutableStateFlow(0)
  /** Bumped when something that changes the feed's order changes (topics, blocks, mood, profile). */
  val version: StateFlow<Int> = _version.asStateFlow()
  private val _hideVersion = MutableStateFlow(0)
  /** Bumped when a video is hidden, so the feed drops it without reordering. */
  val hideVersion: StateFlow<Int> = _hideVersion.asStateFlow()

  /** Re-check every video against the filters (e.g. after Kids lock is turned on or off). */
  fun refilter() { _hideVersion.value++; _version.value++ }
  @Volatile var loaded = false; private set

  /** Why each video in the last ranking is there. */
  private val reasons = ConcurrentHashMap<String, Reason>()
  private val discovery = ConcurrentHashMap.newKeySet<String>()

  val moods = listOf("Chill" to "😌", "Learn" to "📚", "Laugh" to "😂", "Music" to "🎵", "Long watch" to "🍿")
  private val moodTopics =
    mapOf(
      "Chill" to setOf("lofi", "nature", "travel", "vlogs", "music", "spiritual"),
      "Learn" to setOf("study", "science", "maths", "competitive", "coding", "tech", "ai", "space", "history", "language", "finance", "podcasts"),
      "Laugh" to setOf("comedy", "kids", "anime"),
      "Music" to setOf("music", "bollywood", "punjabi", "devotional", "lofi", "dance")
    )

  // ---------------- Loading and saving ----------------

  /** Reads what was learned, in the background; the feed uses it as soon as it's ready. */
  fun init(context: Context) {
    if (::dir.isInitialized) return
    dir = File(context.applicationContext.filesDir, "reco").apply { mkdirs() }
    scope.launch {
      Meaning.load(context.applicationContext)
      runCatching {
        val idx = File(dir, "index.json").takeIf { it.exists() }?.readText()?.let { JSONObject(it) }
        if (idx != null) {
          _enabled.value = idx.optBoolean("enabled", true)
          _paused.value = idx.optBoolean("paused", false)
          val ps = idx.optJSONArray("profiles")
          if (ps != null && ps.length() > 0) _profiles.value = (0 until ps.length()).map { val o = ps.getJSONObject(it); Triple(o.getString("id"), o.getString("name"), o.optString("emoji", "🙂")) }
          val cur = idx.optString("current", "me")
          _profile.value = readProfile(cur) ?: _profiles.value.firstOrNull { it.first == cur }?.let { RecoProfile(it.first, it.second, it.third) } ?: _profile.value
        } else {
          // Coming from 1.0: keep its blocked channels and topics.
          migrateOld(context)
        }
      }
      loaded = true
      _version.value++
    }
  }

  private fun migrateOld(context: Context) {
    val sp = context.getSharedPreferences("cinora_taste", Context.MODE_PRIVATE)
    val text = sp.getString("profile", null) ?: return
    runCatching {
      val o = JSONObject(text)
      fun set(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
      val blocks = set("blockedChannels").map { Block(it, "channel", 0) } + set("blockedTopics").map { Block(it, "topic", 0) }
      _profile.value = _profile.value.copy(blocks = blocks, hidden = set("hiddenVideos").toSet())
      saveSoon()
    }
    sp.edit().remove("profile").apply()
  }

  private fun file(id: String) = File(dir, "profile_$id.json")

  private fun readProfile(id: String): RecoProfile? = runCatching { profileFromJson(JSONObject(file(id).readText())) }.getOrNull()

  private fun saveSoon() {
    if (!::dir.isInitialized) return
    saveJob?.cancel()
    saveJob = scope.launch {
      delay(1500)
      saveNow()
    }
  }

  @Synchronized
  private fun saveNow() {
    if (!::dir.isInitialized) return
    runCatching {
      val p = _profile.value
      file(p.id).writeText(profileToJson(p).toString())
      val idx = JSONObject()
        .put("enabled", _enabled.value).put("paused", _paused.value).put("current", p.id)
        .put("profiles", JSONArray(_profiles.value.map { JSONObject().put("id", it.first).put("name", it.second).put("emoji", it.third) }))
      File(dir, "index.json").writeText(idx.toString())
    }
  }

  private fun change(reorder: Boolean = false, f: (RecoProfile) -> RecoProfile) {
    _profile.value = trim(f(_profile.value))
    saveSoon()
    if (reorder) _version.value++
  }

  private fun trim(p: RecoProfile): RecoProfile =
    p.copy(
      channels = p.channels.entries.sortedByDescending { abs(it.value) }.take(400).associate { it.key to it.value },
      longTaste = p.longTaste.entries.sortedByDescending { abs(it.value) }.take(800).associate { it.key to it.value },
      shortTaste = p.shortTaste.filterValues { System.currentTimeMillis() - it.second < 3 * 3_600_000L },
      learnedWords = if (p.learnedWords.size > 900) p.learnedWords.entries.sortedByDescending { it.value.values.sum() }.take(700).associate { it.key to it.value } else p.learnedWords,
      hidden = if (p.hidden.size > 3000) p.hidden.toList().takeLast(2500).toSet() else p.hidden,
      finished = if (p.finished.size > 3000) p.finished.entries.sortedBy { it.value }.takeLast(2500).associate { it.key to it.value } else p.finished
    )

  // ---------------- Settings ----------------

  fun setEnabled(on: Boolean) { _enabled.value = on; saveSoon(); _version.value++ }
  fun setPaused(on: Boolean) { _paused.value = on; saveSoon() }
  fun setMood(m: String?) { _mood.value = if (_mood.value == m) null else m; _version.value++ }

  fun setInterest(key: String, label: String, strength: Float) = change(reorder = true) { p ->
    p.copy(interests = p.interests.filterNot { it.key == key } + Interest(key, label, strength.coerceIn(-1f, 1f)))
  }

  fun removeInterest(key: String) = change(reorder = true) { p -> p.copy(interests = p.interests.filterNot { it.key == key }) }

  /** Adds your own topic by typing: known words become a meaning-model topic. */
  /**
   * Your own topic, kept exactly as typed ("F1", "Virat Kohli", "ghazal"). Only a topic that is
   * one of the chips by name ("Cricket") becomes that chip. Returns the label that was added.
   */
  fun addInterestText(text: String): String? {
    val t = text.trim().removePrefix("#").replace(Regex("\\s+"), " ").take(40)
    if (t.isEmpty()) return null
    val chip = Meaning.concepts.firstOrNull { it.label.equals(t, true) || it.id.equals(t, true) }
    if (chip != null) setInterest("c:${chip.id}", chip.label, 0.7f) else setInterest("w:" + t.lowercase(), t, 0.7f)
    return chip?.label ?: t
  }

  /** Does this video match your own typed topic? Whole phrase, or every word of it (spelling-proof for Hinglish). */
  private fun matchesOwn(phrase: String, f: Features): Boolean {
    if (phrase in f.hashtags || phrase.replace(" ", "") in f.hashtags) return true
    val parts = Meaning.words(phrase)
    if (parts.isEmpty()) return false
    if (parts.size > 1 && (f.text.contains(phrase) || f.channel.contains(phrase))) return true
    // Near matches count too: plurals and endings ("recipe" finds "recipes"), Hinglish spellings,
    // and for longer topics most of the words are enough.
    fun has(w: String) =
      w in f.all || (w.length >= 4 && Meaning.skeleton(w) in f.allSkeletons) ||
        (w.length >= 4 && f.all.any { a -> a.length >= 4 && (a.startsWith(w) || w.startsWith(a)) && kotlin.math.abs(a.length - w.length) <= 3 })
    val hit = parts.count { has(it) }
    return if (parts.size >= 3) hit * 3 >= parts.size * 2 else hit == parts.size
  }

  fun block(text: String, kind: String, forMs: Long) {
    val t = text.trim().removePrefix("#").let { if (kind == "channel") it else it.lowercase() }
    if (t.isEmpty()) return
    val until = if (forMs <= 0) 0L else System.currentTimeMillis() + forMs
    change(reorder = true) { p -> p.copy(blocks = p.blocks.filterNot { it.text.equals(t, true) && it.kind == kind } + Block(t, kind, until)) }
  }

  fun unblock(b: Block) = change(reorder = true) { p -> p.copy(blocks = p.blocks.filterNot { it.text == b.text && it.kind == b.kind }) }

  /** Forget what was learned (keeps chosen and blocked topics unless [everything]). */
  fun reset(everything: Boolean) = change(reorder = true) { p ->
    RecoProfile(p.id, p.name, p.emoji, interests = if (everything) emptyList() else p.interests, blocks = if (everything) emptyList() else p.blocks)
  }

  fun addProfile(name: String, emoji: String) {
    saveNow()
    val id = "p" + System.currentTimeMillis().toString(36)
    _profiles.value = _profiles.value + Triple(id, name.trim().ifBlank { "Profile" }, emoji)
    _profile.value = RecoProfile(id, name.trim().ifBlank { "Profile" }, emoji)
    saveSoon(); _version.value++
  }

  fun switchProfile(id: String) {
    if (id == _profile.value.id) return
    saveNow()
    val meta = _profiles.value.firstOrNull { it.first == id } ?: return
    _profile.value = readProfile(id) ?: RecoProfile(meta.first, meta.second, meta.third)
    reasons.clear()
    saveSoon(); _version.value++
  }

  fun renameProfile(id: String, name: String, emoji: String) {
    _profiles.value = _profiles.value.map { if (it.first == id) Triple(id, name, emoji) else it }
    if (_profile.value.id == id) _profile.value = _profile.value.copy(name = name, emoji = emoji)
    saveSoon()
  }

  fun deleteProfile(id: String) {
    if (_profiles.value.size <= 1) return
    _profiles.value = _profiles.value.filterNot { it.first == id }
    runCatching { file(id).delete() }
    if (_profile.value.id == id) switchProfile(_profiles.value.first().first) else saveSoon()
  }

  // ---------------- Learning ----------------

  private fun slot(at: Long = System.currentTimeMillis()): String {
    val c = Calendar.getInstance().apply { timeInMillis = at }
    val wd = c.get(Calendar.DAY_OF_WEEK).let { if (it == Calendar.SATURDAY || it == Calendar.SUNDAY) "weekend" else "weekday" }
    val part = when (c.get(Calendar.HOUR_OF_DAY)) { in 5..11 -> "morning"; in 12..16 -> "afternoon"; in 17..20 -> "evening"; else -> "night" }
    return "$wd-$part"
  }

  private fun learn(item: PlexoMediaItem, amount: Float, signal: String, lengthToo: Boolean = false) {
    if (_paused.value || com.example.core.Bloom.incognito.value || item.isLocalFile || !loaded) return
    val f = features(item)
    val now = System.currentTimeMillis()
    val sl = slot(now)
    change { p ->
      val keys = f.concepts.map { "c:$it" } + f.words.take(5).map { "w:$it" }
      val lt = p.longTaste.toMutableMap()
      val st = p.shortTaste.toMutableMap()
      keys.forEach { k ->
        // Long-term moves slowly, so one random video never ruins the feed.
        val rate = if (k.startsWith("c:")) 0.35f else 0.15f
        lt[k] = ((lt[k] ?: 0f) * 0.995f + amount * rate).coerceIn(-10f, 10f)
        val prev = st[k]?.let { decayed(it, now) } ?: 0f
        st[k] = (prev + amount).coerceIn(-6f, 6f) to now
      }
      val ch = p.channels.toMutableMap()
      if (f.channel.isNotEmpty()) ch[f.channel] = ((ch[f.channel] ?: 0f) + amount * 0.8f).coerceIn(-10f, 10f)
      val hb = p.habits.toMutableMap()
      if (amount > 0) {
        val m = (hb[sl] ?: emptyMap()).toMutableMap()
        f.concepts.forEach { c -> m["c:$c"] = ((m["c:$c"] ?: 0f) * 0.98f + amount * 0.25f).coerceIn(-5f, 5f) }
        hb[sl] = m.entries.sortedByDescending { it.value }.take(40).associate { it.key to it.value }
      }
      val sLen = p.slotLength.toMutableMap()
      if (lengthToo && f.minutes > 0.5f) sLen[sl] = (sLen[sl] ?: ln(f.minutes)) * 0.85f + ln(f.minutes) * 0.15f
      // Words that keep turning up with a topic become words for that topic.
      val lw = p.learnedWords.toMutableMap()
      if (amount > 0 && f.concepts.isNotEmpty()) {
        f.words.take(6).forEach { w ->
          val m = (lw[w] ?: emptyMap()).toMutableMap()
          f.concepts.forEach { c -> m[c] = (m[c] ?: 0f) + 1f }
          lw[w] = m
        }
      }
      p.copy(longTaste = lt, shortTaste = st, channels = ch, habits = hb, slotLength = sLen, learnedWords = lw,
        signals = p.signals + (signal to ((p.signals[signal] ?: 0) + 1)))
    }
  }

  private fun decayed(v: Pair<Float, Long>, now: Long) = v.first * exp(-(now - v.second) / 2_400_000.0).toFloat() // ~40 min

  /** A video was opened. */
  fun opened(item: PlexoMediaItem) = learn(item, 0.3f, "opened")

  /**
   * A video stopped or another started: finished (80%+), skipped in the first 10 s ("not
   * interested"), or watched part-way.
   */
  fun watchEnded(item: PlexoMediaItem, positionMs: Long, durationMs: Long) {
    if (item.isLocalFile || durationMs <= 0) return
    val frac = positionMs.toFloat() / durationMs
    when {
      positionMs in 1..10_000 && durationMs > 30_000 -> learn(item, -1.2f, "skipped")
      frac >= 0.8f -> {
        val again = _profile.value.finished.containsKey(item.id)
        learn(item, if (again) 2.2f else 1.5f, if (again) "rewatched" else "finished", lengthToo = true)
        if (!_paused.value && !com.example.core.Bloom.incognito.value) change { it.copy(finished = it.finished + (item.id to System.currentTimeMillis())) }
      }
      frac >= 0.3f -> learn(item, 0.6f * frac, "watched")
    }
  }

  fun liked(item: PlexoMediaItem) = learn(item, 2.5f, "liked")
  fun saved(item: PlexoMediaItem) = learn(item, 1.8f, "saved")
  fun disliked(item: PlexoMediaItem) = learn(item, -3f, "disliked")

  /** ⋮ More like this, or swipe right. */
  fun moreLikeThis(item: PlexoMediaItem) {
    learn(item, 3f, "more")
    val c = features(item).concepts.firstOrNull()
    if (c != null) {
      val cur = _profile.value.interests.firstOrNull { it.key == "c:$c" }?.strength ?: 0f
      setInterest("c:$c", Meaning.concept(c)?.label ?: c, (cur + 0.3f).coerceAtMost(1f))
    }
  }

  /** ⋮ Not interested, or swipe left: hides the video and leans away from it. */
  fun notInterested(item: PlexoMediaItem) {
    learn(item, -3f, "not_interested")
    change { it.copy(hidden = it.hidden + item.id) }
    _hideVersion.value++
  }

  // ---------------- Understanding a video ----------------

  data class Features(
    val concepts: Set<String>,
    val words: List<String>,
    val channel: String,
    val hashtags: Set<String>,
    val text: String,
    val minutes: Float,
    val ageHours: Float,
    val song: SongId.Key,
    /** Every word of the title, description start and channel, for your own typed topics. */
    val all: Set<String> = emptySet(),
    val allSkeletons: Set<String> = emptySet()
  )

  private val featureCache = object : java.util.LinkedHashMap<String, Features>(512, 0.75f, true) {
    override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Features>) = size > 1500
  }

  fun features(item: PlexoMediaItem): Features {
    synchronized(featureCache) { featureCache[item.id]?.let { return it } }
    val desc = item.description.orEmpty().take(300)
    val text = (item.title + " " + desc).lowercase()
    val learned = _profile.value.learnedWords
    val titleWords = Meaning.words(item.title)
    val allWords = (titleWords + Meaning.words(desc).take(30) + Meaning.words(item.creator))
    val tags = Meaning.hashtags(item.title + " " + desc).toSet()
    val concepts = LinkedHashSet<String>()
    // Title words count first, then hashtags, then the description and channel name.
    (titleWords + tags + allWords).forEach { w -> concepts.addAll(Meaning.conceptsOf(w, learned)) }
    val plain = titleWords.filter { Meaning.conceptsOf(it, learned).isEmpty() && it.length >= 3 }.distinct().take(8)
    val f = Features(
      concepts = concepts.take(5).toSet(),
      words = plain,
      channel = item.creator.lowercase().trim(),
      hashtags = tags,
      text = text + " " + item.creator.lowercase(),
      minutes = item.durationMs / 60_000f,
      ageHours = ageHours(item.uploadedText),
      song = SongId.key(item.title),
      all = allWords.toHashSet(),
      allSkeletons = allWords.filter { it.length >= 4 }.mapTo(HashSet()) { Meaning.skeleton(it) }
    )
    synchronized(featureCache) { featureCache[item.id] = f }
    return f
  }

  /** "3 hours ago" → 3, "2 days ago" → 48; unknown = very old. */
  private fun ageHours(t: String?): Float {
    val s = t?.lowercase() ?: return 1e6f
    val n = Regex("(\\d+)").find(s)?.value?.toFloatOrNull() ?: 1f
    return when {
      "sec" in s || "min" in s || "just" in s -> 0.2f
      "hour" in s || "hr" in s -> n
      "day" in s -> n * 24
      "week" in s -> n * 168
      "month" in s -> n * 720
      "year" in s -> n * 8760
      else -> 1e6f
    }
  }

  /** The same song or video uploaded again (re-uploads, lyrical, 4K, other channels): see [SongId]. */
  private fun sameSong(a: Features, b: Features): Boolean = SongId.same(a.song, b.song)

  // ---------------- Blocking ----------------

  fun isBlocked(item: PlexoMediaItem, p: RecoProfile = _profile.value): Boolean {
    if (item.id in p.hidden) return true
    if (com.example.core.Bloom.kidsLock.value && com.example.core.KidsSafe.unsafe(item.title, item.description)) return true
    val now = System.currentTimeMillis()
    val active = p.blocks.filter { it.active(now) }
    if (active.isEmpty()) return false
    val f = features(item)
    return active.any { b -> blockHits(b, f) }
  }

  private fun blockHits(b: Block, f: Features): Boolean =
    when (b.kind) {
      "channel" -> f.channel == b.text.lowercase().trim()
      "hashtag" -> b.text in f.hashtags
      else -> {
        val w = b.text
        // The word itself, and every other word that means the same topic (cricket = क्रिकेट).
        Regex("(^|[^\\p{L}\\p{N}])" + Regex.escape(w) + "($|[^\\p{L}\\p{N}])").containsMatchIn(f.text) ||
          w in f.hashtags ||
          blockConcepts(w).any { it in f.concepts }
      }
    }

  private val blockConceptCache = ConcurrentHashMap<String, Set<String>>()
  private fun blockConcepts(text: String): Set<String> =
    blockConceptCache.getOrPut(text) {
      val ws = Meaning.words(text)
      val byLabel = Meaning.concepts.filter { it.label.equals(text, true) }.map { it.id }
      // A one-word block that is a topic word blocks that topic; longer phrases only block their own words.
      (byLabel + if (ws.size == 1) Meaning.conceptsOf(ws[0]) else emptySet()).toSet()
    }

  /** Search suggestions without blocked words or topics. */
  fun allowSuggestion(s: String): Boolean {
    val now = System.currentTimeMillis()
    val active = _profile.value.blocks.filter { it.active(now) && it.kind != "channel" }
    if (active.isEmpty()) return true
    val ws = Meaning.words(s)
    val cs = ws.flatMap { Meaning.conceptsOf(it) }.toSet()
    return active.none { b -> b.text in ws || s.lowercase().contains(b.text) || blockConcepts(b.text).any { it in cs } }
  }

  // ---------------- Ranking ----------------

  private fun interestOf(p: RecoProfile, key: String) = p.interests.firstOrNull { it.key == key }?.strength

  private data class Scored(val item: PlexoMediaItem, val f: Features, val score: Float, val reason: Reason, val familiar: Boolean, val fresh: Boolean)

  private fun score(item: PlexoMediaItem, index: Int, p: RecoProfile, subs: Set<String>, now: Long, sl: String, mood: String?): Scored {
    val f = features(item)
    var s = -index * 0.04f
    var best = 0f
    var reason = Reason("Popular right now")
    var familiar = false
    fun note(v: Float, r: Reason) { if (v > best) { best = v; reason = r } }
    val habit = p.habits[sl].orEmpty()
    for (c in f.concepts) {
      val label = Meaning.concept(c)?.label ?: c
      val key = "c:$c"
      interestOf(p, key)?.let { v -> s += v * 5f; if (v > 0) { familiar = true; note(v * 5f, Reason("You chose $label", key)) } }
      val lt = p.longTaste[key] ?: 0f
      s += lt * 0.6f
      if (lt > 1f) { familiar = true; note(lt * 0.6f, Reason("You often watch $label", key)) }
      val st = p.shortTaste[key]?.let { decayed(it, now) } ?: 0f
      s += st * 1.3f
      if (st > 0.8f) note(st * 1.3f, Reason("Like what you just watched: $label", key))
      val h = habit[key] ?: 0f
      s += h * 0.8f
      if (h > 0.8f) note(h * 0.8f, Reason("You usually watch $label around this time", key))
    }
    for (w in f.words) {
      s += (p.longTaste["w:$w"] ?: 0f) * 0.25f
      s += (p.shortTaste["w:$w"]?.let { decayed(it, now) } ?: 0f) * 0.5f
    }
    // Your own typed topics: matched in the title, description, tags and channel.
    p.interests.filter { it.key.startsWith("w:") }.forEach { i ->
      if (matchesOwn(i.key.removePrefix("w:"), f)) {
        s += i.strength * 5f
        if (i.strength > 0) { familiar = true; note(i.strength * 5f, Reason("You chose \"${i.label}\"", i.key)) }
      }
    }
    val chv = p.channels[f.channel] ?: 0f
    s += chv * 0.5f
    if (chv > 1.5f) { familiar = true; note(chv * 0.5f, Reason("You often watch ${item.creator}", channel = item.creator)) }
    val subscribed = f.channel in subs
    if (subscribed) { s += 3f; familiar = true; note(3f, Reason("From ${item.creator}, a channel you follow", channel = item.creator)) }
    // Already watched to the end: further down.
    if (p.finished.containsKey(item.id)) s -= 6f
    // Usual length at this time of day.
    p.slotLength[sl]?.let { usual -> if (f.minutes > 0.5f) s -= abs(ln(f.minutes) - usual) * 0.4f }
    if (mood != null) {
      val m = moodScore(mood, f)
      s += m
      if (m > 0) note(m, Reason("Matches your mood: $mood"))
    }
    val fresh = f.ageHours <= 48f && (subscribed || chv > 2f)
    if (fresh) note(10f, Reason("New from ${item.creator}"))
    return Scored(item, f, s, reason, familiar, fresh)
  }

  /** Whether one of your topics belongs to a mood (e.g. "punjabi" to Music). */
  fun moodFits(mood: String, topic: String): Boolean {
    val t = topic.lowercase()
    return moodTopics[mood].orEmpty().any { it in t || t in it }
  }

  private fun moodScore(mood: String, f: Features): Float =
    if (mood == "Long watch") when { f.minutes >= 20f -> 6f; f.minutes in 0.1f..8f -> -4f; else -> 0f }
    else if (f.concepts.any { it in moodTopics[mood].orEmpty() }) 6f else -2f

  /**
   * Orders a feed: blocked and hidden videos out, repeats (and re-uploads of the same song) out,
   * new uploads from favourite channels first, then by taste, with variety rules and about one
   * video in eight as something new to discover.
   */
  /** Videos found by searching for one of your topics (YouTube's own search is a good judge). */
  private val fromTopicSearch = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

  fun markFromTopic(ids: Collection<String>, topic: String? = null) {
    fromTopicSearch.addAll(ids)
    if (topic != null) ids.forEach { topicOfId[it] = topic.lowercase() }
    if (fromTopicSearch.size > 4000) { fromTopicSearch.clear(); topicOfId.clear() }
  }

  /** Which of your topics found each video, so topics take turns on Home. */
  private val topicOfId = ConcurrentHashMap<String, String>()

  /** Videos found for your own topics (set by the app), used to fill Up next with "Only my topics". */
  @Volatile var topicPool: List<PlexoMediaItem> = emptyList()

  /** Do you have any topics you like (chips or your own)? */
  fun hasInterests(p: RecoProfile = _profile.value) = p.interests.any { it.strength > 0 }

  fun isFromTopic(id: String) = id in fromTopicSearch

  /**
   * "Only my topics": strict. A video counts only if it was found by searching one of your topics,
   * or its title, channel or hashtags contain a topic's full name. No near matches, no guesses.
   */
  fun matchesInterestStrict(item: PlexoMediaItem, p: RecoProfile = _profile.value): Boolean {
    if (item.id in fromTopicSearch) return true
    val f = features(item)
    return p.interests.any { i ->
      if (i.strength <= 0) return@any false
      val name = i.label.lowercase().trim()
      if (name.length < 3) return@any false
      val tag = name.replace(" ", "")
      tag in f.hashtags || Regex("(^|[^\\p{L}\\p{N}])" + Regex.escape(name) + "($|[^\\p{L}\\p{N}])").let { r -> r.containsMatchIn(item.title.lowercase()) || r.containsMatchIn(f.channel) }
    }
  }

  /** "Only my topics" is on and there are topics to show. */
  fun onlyMineActive(p: RecoProfile = _profile.value) = com.example.core.Bloom.onlyMyTopics.value && _enabled.value && hasInterests(p)

  /** "Only my topics" is on but no topic has been added yet: Home stays empty and says so. */
  fun onlyMineWithoutTopics(p: RecoProfile = _profile.value) = com.example.core.Bloom.onlyMyTopics.value && _enabled.value && !hasInterests(p)

  /** Is this video about one of the topics you like? */
  fun matchesInterest(item: PlexoMediaItem, p: RecoProfile = _profile.value): Boolean {
    if (item.id in fromTopicSearch) return true
    val f = features(item)
    return p.interests.any { i ->
      i.strength > 0 && if (i.key.startsWith("c:")) i.key.removePrefix("c:") in f.concepts else matchesOwn(i.key.removePrefix("w:"), f)
    }
  }

  fun rank(items: List<PlexoMediaItem>, subscribed: Set<String>): List<PlexoMediaItem> {
    val p = _profile.value
    // "Only my topics": nothing but videos about the topics you chose.
    val onlyMine = onlyMineActive(p)
    if (onlyMineWithoutTopics(p)) return emptyList()
    val visible = dedupe(items.filterNot { isBlocked(it, p) }.let { l -> if (onlyMine) l.filter { matchesInterestStrict(it, p) } else l })
    if (!_enabled.value || !loaded) {
      visible.forEach { reasons[it.id] = Reason("Popular right now") }
      return visible
    }
    val now = System.currentTimeMillis()
    val sl = slot(now)
    val mood = _mood.value
    val subs = subscribed.map { it.lowercase().trim() }.toSet()
    val scored = visible.mapIndexed { i, it -> score(it, i, p, subs, now, sl, mood) }
    val fresh = scored.filter { it.fresh }.sortedBy { it.f.ageHours }.take(3)
    val freshIds = fresh.map { it.item.id }.toSet()
    val rest = scored.filter { it.item.id !in freshIds }
    // Discovery: unfamiliar videos that still look interesting (not leaning away from them).
    val explore =
      if (onlyMine) ArrayList()
      else rest.filter { !it.familiar && it.score > -2f }.shuffled(java.util.Random(now / 3_600_000L)).toMutableList()
    val main = rest.sortedByDescending { it.score }.toMutableList()
    // With topics chosen, they lead: at least three of every four videos are about them, while there are any.
    val mine = if (hasInterests(p)) main.filter { matchesInterest(it.item, p) }.toMutableList() else ArrayList()
    val mineIds = mine.mapTo(HashSet()) { it.item.id }
    val out = ArrayList<Scored>(scored.size)
    out.addAll(fresh)
    var picks = 0
    while (main.isNotEmpty()) {
      if (mine.isNotEmpty() && mine.size < main.size) {
        val other = main.filter { it.item.id !in mineIds }
        val takeOther = picks % 4 == 3 && other.isNotEmpty()
        val next = pickVaried(if (takeOther) other else mine, out)
        main.remove(next); mine.remove(next); explore.remove(next)
        out.add(next)
        picks++
        continue
      }
      if (out.size % 8 == 7 && explore.isNotEmpty()) {
        val d = explore.removeAt(0)
        if (main.remove(d)) {
          discovery.add(d.item.id)
          out.add(d.copy(reason = Reason("Something new to try")))
          continue
        }
      }
      val next = pickVaried(main, out)
      main.remove(next)
      explore.remove(next)
      out.add(next)
    }
    out.forEach { reasons[it.item.id] = it.reason }
    return out.map { it.item }
  }

  /** Ranks videos added at the end (next page) without moving the ones already shown. */
  fun rankMore(shown: List<PlexoMediaItem>, more: List<PlexoMediaItem>, subscribed: Set<String>): List<PlexoMediaItem> {
    val ids = shown.mapTo(HashSet()) { it.id }
    val songs = shown.map { features(it) }
    val fresh = more.filter { it.id !in ids }.filterNot { m -> val f = features(m); songs.any { sameSong(it, f) } }
    return shown + rank(fresh, subscribed)
  }

  /** The best next video that keeps variety: ≤2 from one channel in a row, topics and lengths mixed. */
  private fun pickVaried(pool: List<Scored>, out: List<Scored>): Scored {
    val last = out.takeLast(3)
    fun okChannel(s: Scored) = !(last.size >= 2 && last.takeLast(2).all { it.f.channel == s.f.channel && s.f.channel.isNotEmpty() })
    fun okTopic(s: Scored) = s.f.concepts.isEmpty() || !(last.size >= 3 && last.all { it.f.concepts.firstOrNull() == s.f.concepts.first() })
    fun bucket(m: Float) = when { m <= 0f -> 0; m < 5f -> 1; m < 20f -> 2; else -> 3 }
    fun okLength(s: Scored) = !(last.size >= 3 && last.all { bucket(it.f.minutes) == bucket(s.f.minutes) && bucket(s.f.minutes) != 0 })
    // Your topics take turns: not the same topic as the video just before, when there's a choice.
    val lastTopic = out.lastOrNull()?.let { topicOfId[it.item.id] }
    fun okTurn(s: Scored) = lastTopic == null || topicOfId[s.item.id].let { it == null || it != lastTopic }
    val window = pool.take(12)
    return window.firstOrNull { okChannel(it) && okTopic(it) && okLength(it) && okTurn(it) }
      ?: window.firstOrNull { okChannel(it) && okTurn(it) }
      ?: window.firstOrNull { okChannel(it) && okTopic(it) && okLength(it) }
      ?: window.firstOrNull { okChannel(it) && okTopic(it) }
      ?: window.firstOrNull { okChannel(it) }
      ?: pool.first()
  }

  /** No repeats: the same video, or the same song uploaded again by others, shows once. */
  fun dedupe(items: List<PlexoMediaItem>): List<PlexoMediaItem> {
    val seenIds = HashSet<String>()
    val kept = ArrayList<Pair<PlexoMediaItem, Features>>(items.size)
    for (it in items) {
      if (!seenIds.add(it.id)) continue
      val f = features(it)
      if (kept.any { k -> sameSong(k.second, f) }) continue
      kept += it to f
    }
    return kept.map { it.first }
  }

  /** Up next: blocked videos and repeats out, channels spread (at most two from one channel in any eight). */
  fun upNext(current: PlexoMediaItem?, candidates0: List<PlexoMediaItem>, existing: List<PlexoMediaItem> = emptyList()): List<PlexoMediaItem> {
    val p = _profile.value
    // "Only my topics": Up next too shows only videos from your topics (related ones that are, then your topics' videos).
    val candidates =
      if (onlyMineActive(p)) candidates0.filter { matchesInterestStrict(it, p) } + topicPool.shuffled(java.util.Random((current?.id ?: "").hashCode().toLong()))
      else candidates0
    val before = (listOfNotNull(current) + existing)
    val ids = before.mapTo(HashSet()) { it.id }
    val songs = before.map { features(it) }
    val fresh = candidates.filter { it.id !in ids && !isBlocked(it, p) }
      .filterNot { c -> val f = features(c); songs.any { sameSong(it, f) } }
    val unique = dedupe(fresh)
    val out = ArrayList<PlexoMediaItem>(unique.size)
    val waiting = unique.toMutableList()
    val recent = ArrayDeque<String>()
    existing.takeLast(7).forEach { recent.addLast(features(it).channel) }
    while (waiting.isNotEmpty()) {
      val pick = waiting.firstOrNull { c -> val ch = features(c).channel; ch.isEmpty() || recent.count { it == ch } < 2 } ?: waiting.first()
      waiting.remove(pick)
      out += pick
      recent.addLast(features(pick).channel)
      while (recent.size > 7) recent.removeFirst()
    }
    return out
  }

  /** "Why am I seeing this?" for a video in the feed. */
  fun explain(item: PlexoMediaItem): List<Reason> {
    val f = features(item)
    val out = mutableListOf<Reason>()
    reasons[item.id]?.let { out += it }
    if (item.id in discovery && out.none { it.text.startsWith("Something new") }) out += Reason("Something new to try")
    val p = _profile.value
    f.concepts.forEach { c ->
      val label = Meaning.concept(c)?.label ?: c
      val key = "c:$c"
      if (out.none { it.topicKey == key }) {
        val i = interestOf(p, key)
        out += when {
          i != null && i > 0 -> Reason("You chose $label", key)
          (p.longTaste[key] ?: 0f) > 1f -> Reason("You often watch $label", key)
          else -> Reason("It's about $label", key)
        }
      }
    }
    if (f.channel.isNotEmpty() && out.none { it.channel != null }) out += Reason("From ${item.creator}", channel = item.creator)
    if (out.isEmpty()) out += Reason("Popular right now")
    return out.distinctBy { it.text }.take(4)
  }

  /** Top topics to keep the feed going when the sources run dry (and to fetch topic picks). */
  fun topTopics(n: Int): List<String> {
    val p = _profile.value
    val fromInterests = p.interests.filter { it.strength > 0 }
      .sortedWith(compareByDescending<Interest> { it.key.startsWith("w:") }.thenByDescending { it.strength }).map { it.label }
    val learned = p.longTaste.entries.filter { it.key.startsWith("c:") && it.value > 0.5f }.sortedByDescending { it.value }
      .mapNotNull { Meaning.concept(it.key.removePrefix("c:"))?.label }
    return (fromInterests + learned).distinct().take(n)
  }

  /** A topic close to your taste that you rarely watch, for the discovery picks. */
  fun discoveryTopic(): String? {
    val p = _profile.value
    val known = p.longTaste.keys.filter { it.startsWith("c:") }.map { it.removePrefix("c:") }.toSet() + p.interests.map { it.key.removePrefix("c:") }
    val blocked = p.blocks.filter { it.active() }.flatMap { blockConcepts(it.text) }.toSet()
    return Meaning.concepts.filter { it.id !in known && it.id !in blocked }.randomOrNull()?.label
  }

  /** A title for a Home row made of these videos ("More Cricket"), or null. */
  fun rowTitle(row: List<PlexoMediaItem>): String? {
    val counts = row.flatMap { features(it).concepts.take(1) }.groupingBy { it }.eachCount()
    val top = counts.maxByOrNull { it.value } ?: return null
    if (top.value < row.size / 2) return null
    val label = Meaning.concept(top.key)?.label ?: return null
    val p = _profile.value
    return if ((interestOf(p, "c:${top.key}") ?: 0f) > 0 || (p.longTaste["c:${top.key}"] ?: 0f) > 1f) "Because you like $label" else "$label picks"
  }

  /** Your taste: topics with their strength (chosen + learned), strongest first. */
  fun tasteTopics(): List<Triple<String, String, Float>> {
    val p = _profile.value
    val m = HashMap<String, Float>()
    p.longTaste.filterKeys { it.startsWith("c:") }.forEach { (k, v) -> m[k] = v / 10f }
    p.interests.forEach { m[it.key] = max(m[it.key] ?: -1f, it.strength) }
    return m.entries.filter { it.value > 0.02f || p.interests.any { i -> i.key == it.key } }
      .sortedByDescending { it.value }
      .map { (k, v) -> Triple(k, if (k.startsWith("c:")) (Meaning.concept(k.removePrefix("c:"))?.let { it.emoji + " " + it.label } ?: k) else k.removePrefix("w:"), v.coerceIn(-1f, 1f)) }
  }

  fun topChannels(n: Int): List<Pair<String, Float>> = _profile.value.channels.entries.filter { it.value > 1f }.sortedByDescending { it.value }.take(n).map { it.key to it.value }

  // ---------------- Export and import ----------------

  /** Everything learned, every profile, as one readable file. */
  fun exportJson(): String {
    saveNow()
    val ps = JSONArray()
    _profiles.value.forEach { (id, _, _) ->
      val p = if (id == _profile.value.id) _profile.value else readProfile(id)
      if (p != null) ps.put(profileToJson(p))
    }
    return JSONObject()
      .put("app", "Cinora").put("kind", "cinora-recommendations").put("version", 1)
      .put("exportedAt", System.currentTimeMillis())
      .put("enabled", _enabled.value).put("paused", _paused.value).put("current", _profile.value.id)
      .put("profiles", ps)
      .toString(2)
  }

  /** Loads an exported file. [replace] = start from the file; otherwise merge it into what's here. */
  fun importJson(text: String, replace: Boolean): Boolean = runCatching {
    val o = JSONObject(text)
    val ps = o.optJSONArray("profiles") ?: return false
    if (o.optString("kind") != "cinora-recommendations") return false
    saveNow()
    val incoming = (0 until ps.length()).map { profileFromJson(ps.getJSONObject(it)) }
    if (incoming.isEmpty()) return false
    val result = LinkedHashMap<String, RecoProfile>()
    if (!replace) _profiles.value.forEach { (id, _, _) -> (if (id == _profile.value.id) _profile.value else readProfile(id))?.let { result[id] = it } }
    incoming.forEach { inc -> result[inc.id] = result[inc.id]?.let { merge(it, inc) } ?: inc }
    if (replace) runCatching { dir.listFiles()?.filter { it.name.startsWith("profile_") }?.forEach { it.delete() } }
    result.values.forEach { runCatching { file(it.id).writeText(profileToJson(trim(it)).toString()) } }
    _profiles.value = result.values.map { Triple(it.id, it.name, it.emoji) }
    val cur = o.optString("current").takeIf { result.containsKey(it) && replace } ?: _profile.value.id.takeIf { result.containsKey(it) } ?: result.keys.first()
    _profile.value = result[cur]!!
    if (replace) { _enabled.value = o.optBoolean("enabled", true); _paused.value = o.optBoolean("paused", false) }
    reasons.clear()
    synchronized(featureCache) { featureCache.clear() }
    saveNow()
    _version.value++
    true
  }.getOrDefault(false)

  private fun merge(a: RecoProfile, b: RecoProfile): RecoProfile {
    fun mm(x: Map<String, Float>, y: Map<String, Float>) = (x.keys + y.keys).associateWith { k -> ((x[k] ?: 0f) + (y[k] ?: 0f)).coerceIn(-10f, 10f) }
    return a.copy(
      interests = (a.interests.filterNot { i -> b.interests.any { it.key == i.key } } + b.interests),
      blocks = (a.blocks + b.blocks).distinctBy { it.kind + "|" + it.text },
      channels = mm(a.channels, b.channels),
      longTaste = mm(a.longTaste, b.longTaste),
      habits = (a.habits.keys + b.habits.keys).associateWith { mm(a.habits[it].orEmpty(), b.habits[it].orEmpty()) },
      slotLength = a.slotLength + b.slotLength,
      learnedWords = (a.learnedWords.keys + b.learnedWords.keys).associateWith { mm(a.learnedWords[it].orEmpty(), b.learnedWords[it].orEmpty()) },
      hidden = a.hidden + b.hidden,
      finished = a.finished + b.finished,
      signals = (a.signals.keys + b.signals.keys).associateWith { (a.signals[it] ?: 0) + (b.signals[it] ?: 0) }
    )
  }

  private fun fmap(m: Map<String, Float>) = JSONObject().also { o -> m.forEach { (k, v) -> o.put(k, v.toDouble()) } }
  private fun JSONObject.floats(k: String): Map<String, Float> = optJSONObject(k)?.let { o -> o.keys().asSequence().associateWith { o.optDouble(it).toFloat() } }.orEmpty()

  private fun profileToJson(p: RecoProfile): JSONObject =
    JSONObject()
      .put("id", p.id).put("name", p.name).put("emoji", p.emoji)
      .put("interests", JSONArray(p.interests.map { JSONObject().put("key", it.key).put("label", it.label).put("strength", it.strength.toDouble()) }))
      .put("blocks", JSONArray(p.blocks.map { JSONObject().put("text", it.text).put("kind", it.kind).put("until", it.until) }))
      .put("channels", fmap(p.channels))
      .put("longTaste", fmap(p.longTaste))
      .put("shortTaste", JSONObject().also { o -> p.shortTaste.forEach { (k, v) -> o.put(k, JSONArray(listOf(v.first.toDouble(), v.second))) } })
      .put("habits", JSONObject().also { o -> p.habits.forEach { (k, v) -> o.put(k, fmap(v)) } })
      .put("slotLength", fmap(p.slotLength))
      .put("learnedWords", JSONObject().also { o -> p.learnedWords.forEach { (k, v) -> o.put(k, fmap(v)) } })
      .put("hidden", JSONArray(p.hidden.toList()))
      .put("finished", JSONObject().also { o -> p.finished.forEach { (k, v) -> o.put(k, v) } })
      .put("signals", JSONObject().also { o -> p.signals.forEach { (k, v) -> o.put(k, v) } })

  private fun profileFromJson(o: JSONObject): RecoProfile {
    fun arr(k: String) = o.optJSONArray(k) ?: JSONArray()
    val ints = arr("interests").let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { Interest(it.getString("key"), it.optString("label"), it.optDouble("strength").toFloat()) } }
    val blocks = arr("blocks").let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { Block(it.getString("text"), it.optString("kind", "topic"), it.optLong("until")) } }
    val st = o.optJSONObject("shortTaste")?.let { s -> s.keys().asSequence().associateWith { k -> s.getJSONArray(k).let { it.getDouble(0).toFloat() to it.getLong(1) } } }.orEmpty()
    val habits = o.optJSONObject("habits")?.let { h -> h.keys().asSequence().associateWith { h.floats(it) } }.orEmpty()
    val lw = o.optJSONObject("learnedWords")?.let { h -> h.keys().asSequence().associateWith { h.floats(it) } }.orEmpty()
    val fin = o.optJSONObject("finished")?.let { h -> h.keys().asSequence().associateWith { h.getLong(it) } }.orEmpty()
    val sig = o.optJSONObject("signals")?.let { h -> h.keys().asSequence().associateWith { h.getInt(it) } }.orEmpty()
    return RecoProfile(
      id = o.optString("id", "me"), name = o.optString("name", "Me"), emoji = o.optString("emoji", "🙂"),
      interests = ints, blocks = blocks, channels = o.floats("channels"), longTaste = o.floats("longTaste"), shortTaste = st,
      habits = habits, slotLength = o.floats("slotLength"), learnedWords = lw,
      hidden = arr("hidden").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() },
      finished = fin, signals = sig
    )
  }

  /** Is this a Short (Shorts feed filter uses the same blocks)? */
  fun isShort(item: PlexoMediaItem) = item.kind == MediaKind.SHORT
}
