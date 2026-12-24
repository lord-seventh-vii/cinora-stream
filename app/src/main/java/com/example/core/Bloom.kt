package com.example.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Settings for the 1.1 Bloom features. Each feature has its own switch here; they live in normal
 * Settings pages (not the Experimental Lab).
 */
object Bloom {
  private const val FILE = "cinora_bloom"
  private var sp: SharedPreferences? = null

  private fun b(key: String, def: Boolean) = MutableStateFlow(def).also { flows[key] = it }
  private val flows = HashMap<String, MutableStateFlow<Boolean>>()

  // ---- Home and library ----
  /** "big", "compact" or "grid". */
  private val _homeLayout = MutableStateFlow("big")
  val homeLayout: StateFlow<String> = _homeLayout.asStateFlow()
  /** Split-screen layout: no screen turning beside another app; a short window shows just the video. On by default. */
  private val _splitLayout = MutableStateFlow(true)
  val splitLayout: StateFlow<Boolean> = _splitLayout.asStateFlow()
  fun setSplitLayout(v: Boolean) { _splitLayout.value = v; sp?.edit()?.putBoolean("splitLayout", v)?.apply() }


  /** Headset button: "next" (double press next video, triple previous), "seek" (double +10 s, triple -10 s) or "off". */
  private val _headset = MutableStateFlow("next")
  val headset: StateFlow<String> = _headset.asStateFlow()
  fun setHeadset(v: String) { _headset.value = v; sp?.edit()?.putString("headset", v)?.apply() }

  /** Lock screen and notification: back 10 s, forward 10 s and speed buttons. On by default. */
  private val _lockExtras = MutableStateFlow(true)
  val lockExtras: StateFlow<Boolean> = _lockExtras.asStateFlow()
  fun setLockExtras(v: Boolean) { _lockExtras.value = v; sp?.edit()?.putBoolean("lockExtras", v)?.apply() }

  /** Keyboard and Bluetooth remote keys in the player. On by default. */
  private val _remoteKeys = MutableStateFlow(true)
  val remoteKeys: StateFlow<Boolean> = _remoteKeys.asStateFlow()
  fun setRemoteKeys(v: Boolean) { _remoteKeys.value = v; sp?.edit()?.putBoolean("remoteKeys", v)?.apply() }

  /** Autoplay on Home: "always", "wifi" (default) or "off". */
  private val _autoplay = MutableStateFlow("wifi")
  val autoplay: StateFlow<String> = _autoplay.asStateFlow()
  fun setAutoplay(v: String) { _autoplay.value = v; sp?.edit()?.putString("autoplay", v)?.apply() }

  /** Weak network help: start low and step up, quiet retries. On by default. */
  private val _weakNetwork = b("weakNetwork", true)
  val weakNetwork: StateFlow<Boolean> = _weakNetwork
  fun setWeakNetwork(on: Boolean) = set("weakNetwork", on)

  /** Home shows only videos about the topics you chose (issue #1). */
  private val _onlyMyTopics = b("onlyMyTopics", false)
  val onlyMyTopics: StateFlow<Boolean> = _onlyMyTopics
  fun setOnlyMyTopics(on: Boolean) = set("onlyMyTopics", on)
  private val _finishRow = b("finishRow", true)
  val finishRow: StateFlow<Boolean> = _finishRow
  private val _tenMinutes = b("tenMinutes", true)
  /** Shows the "I've got … minutes" filter on Home. */
  val tenMinutes: StateFlow<Boolean> = _tenMinutes
  /** Days after which watched videos leave Watch later; 0 = off. */
  private val _autoCleanDays = MutableStateFlow(0)
  val autoCleanDays: StateFlow<Int> = _autoCleanDays.asStateFlow()
  /** Subscription groups: name → channel keys. */
  private val _subGroups = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
  val subGroups: StateFlow<Map<String, Set<String>>> = _subGroups.asStateFlow()

  // ---- Privacy and family ----
  private val _incognito = b("incognito", false)
  val incognito: StateFlow<Boolean> = _incognito
  private val _appLock = b("appLock", false)
  val appLock: StateFlow<Boolean> = _appLock
  private val _kidsLock = b("kidsLock", false)
  val kidsLock: StateFlow<Boolean> = _kidsLock
  /** Kids lock daily limit in minutes (0 = no limit). */
  private val _kidsLimit = MutableStateFlow(60)
  val kidsLimit: StateFlow<Int> = _kidsLimit.asStateFlow()
  private val _kidsUsedMin = MutableStateFlow(0)
  val kidsUsedMin: StateFlow<Int> = _kidsUsedMin.asStateFlow()

  // ---- Watching ----
  private val _radio = b("radio", true)
  val radio: StateFlow<Boolean> = _radio
  private val _dualSubs = b("dualSubs", false)
  val dualSubs: StateFlow<Boolean> = _dualSubs
  /** Dual subtitles: the language on top, e.g. "hi". */
  private val _firstLang = MutableStateFlow("hi")
  val firstLang: StateFlow<String> = _firstLang.asStateFlow()
  /** Second subtitle language (shown below the first), e.g. "en". */
  private val _secondLang = MutableStateFlow("en")
  val secondLang: StateFlow<String> = _secondLang.asStateFlow()
  private val _bedtime = b("bedtime", false)
  val bedtime: StateFlow<Boolean> = _bedtime
  /** Minutes after midnight when Bedtime mode starts and ends. */
  private val _bedStart = MutableStateFlow(22 * 60 + 30)
  val bedStart: StateFlow<Int> = _bedStart.asStateFlow()
  private val _bedEnd = MutableStateFlow(6 * 60)
  val bedEnd: StateFlow<Int> = _bedEnd.asStateFlow()
  private val _bingeBuddy = b("bingeBuddy", true)
  val bingeBuddy: StateFlow<Boolean> = _bingeBuddy
  private val _clip = b("clip", true)
  val clip: StateFlow<Boolean> = _clip
  private val _wrapped = b("wrapped", true)
  val wrapped: StateFlow<Boolean> = _wrapped

  @Synchronized
  fun init(context: Context) {
    if (sp != null) return
    val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    sp = p
    load(p)
  }

  private fun load(p: SharedPreferences) {
    flows.forEach { (k, f) -> f.value = p.getBoolean(k, f.value) }
    _homeLayout.value = p.getString("homeLayout", "big") ?: "big"
    _autoplay.value = p.getString("autoplay", "wifi") ?: "wifi"
    _splitLayout.value = p.getBoolean("splitLayout", true)
    _headset.value = p.getString("headset", "next") ?: "next"
    _lockExtras.value = p.getBoolean("lockExtras", true)
    _remoteKeys.value = p.getBoolean("remoteKeys", true)
    _autoCleanDays.value = p.getInt("autoCleanDays", 0)
    _kidsLimit.value = p.getInt("kidsLimit", 60)
    _secondLang.value = p.getString("secondLang", "en") ?: "en"
    _firstLang.value = p.getString("firstLang", "hi") ?: "hi"
    _bedStart.value = p.getInt("bedStart", 22 * 60 + 30)
    _bedEnd.value = p.getInt("bedEnd", 6 * 60)
    _subGroups.value = readGroups(p.getString("subGroups", null))
    rollKidsDay()
  }

  fun set(key: String, on: Boolean) {
    flows[key]?.value = on
    sp?.edit()?.putBoolean(key, on)?.apply()
  }

  fun setFinishRow(on: Boolean) = set("finishRow", on)
  fun setTenMinutes(on: Boolean) = set("tenMinutes", on)
  fun setIncognito(on: Boolean) = set("incognito", on)
  fun setRadio(on: Boolean) = set("radio", on)
  fun setDualSubs(on: Boolean) = set("dualSubs", on)
  fun setBedtime(on: Boolean) = set("bedtime", on)
  fun setBingeBuddy(on: Boolean) = set("bingeBuddy", on)
  fun setClip(on: Boolean) = set("clip", on)
  fun setWrapped(on: Boolean) = set("wrapped", on)

  fun setHomeLayout(v: String) { _homeLayout.value = v; sp?.edit()?.putString("homeLayout", v)?.apply() }
  fun setAutoCleanDays(d: Int) { _autoCleanDays.value = d; sp?.edit()?.putInt("autoCleanDays", d)?.apply() }
  fun setFirstLang(l: String) { _firstLang.value = l; sp?.edit()?.putString("firstLang", l)?.apply() }
  fun setSecondLang(l: String) { _secondLang.value = l; sp?.edit()?.putString("secondLang", l)?.apply() }
  fun setBedTimes(start: Int, end: Int) {
    _bedStart.value = start; _bedEnd.value = end
    sp?.edit()?.putInt("bedStart", start)?.putInt("bedEnd", end)?.apply()
  }

  /** Is it Bedtime now? */
  fun inBedtime(nowMin: Int = java.util.Calendar.getInstance().let { it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE) }): Boolean {
    if (!_bedtime.value) return false
    val s = _bedStart.value; val e = _bedEnd.value
    return if (s <= e) nowMin in s until e else nowMin >= s || nowMin < e
  }

  // ---- PINs (stored only as a salted hash) ----
  private fun hash(pin: String) =
    MessageDigest.getInstance("SHA-256").digest(("cinora:" + pin).toByteArray()).joinToString("") { "%02x".format(it) }

  fun hasPin(which: String) = sp?.getString("pin_$which", null) != null
  fun checkPin(which: String, pin: String) = sp?.getString("pin_$which", null) == hash(pin)
  fun setPin(which: String, pin: String?) {
    sp?.edit()?.apply { if (pin == null) remove("pin_$which") else putString("pin_$which", hash(pin)) }?.apply()
  }

  /** App lock: on with a PIN (fingerprint is offered too when the phone has one). */
  fun setAppLock(on: Boolean, pin: String? = null) {
    if (on && pin != null) setPin("app", pin)
    if (!on) setPin("app", null)
    set("appLock", on && hasPin("app"))
  }

  fun setKidsLock(on: Boolean, pin: String? = null) {
    if (on && pin != null) setPin("kids", pin)
    set("kidsLock", on && hasPin("kids"))
  }

  fun setKidsLimit(min: Int) { _kidsLimit.value = min; sp?.edit()?.putInt("kidsLimit", min)?.apply() }

  private fun today() = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())

  private fun rollKidsDay() {
    val p = sp ?: return
    if (p.getString("kidsDay", "") != today()) {
      p.edit().putString("kidsDay", today()).putInt("kidsUsed", 0).apply()
    }
    _kidsUsedMin.value = p.getInt("kidsUsed", 0)
  }

  /** Adds a minute of watching in Kids lock. */
  fun addKidsMinute() {
    rollKidsDay()
    val n = _kidsUsedMin.value + 1
    _kidsUsedMin.value = n
    sp?.edit()?.putInt("kidsUsed", n)?.apply()
  }

  /** A parent gives more time today. */
  fun giveKidsMinutes(n: Int) {
    val v = (_kidsUsedMin.value - n).coerceAtLeast(0)
    _kidsUsedMin.value = v
    sp?.edit()?.putInt("kidsUsed", v)?.apply()
  }

  fun kidsTimeUp(): Boolean = _kidsLock.value && _kidsLimit.value > 0 && _kidsUsedMin.value >= _kidsLimit.value

  // ---- Subscription groups ----
  private fun readGroups(json: String?): Map<String, Set<String>> =
    runCatching {
      val o = JSONObject(json ?: return emptyMap())
      o.keys().asSequence().associateWith { k -> val a = o.getJSONArray(k); (0 until a.length()).map { a.getString(it) }.toSet() }
    }.getOrDefault(emptyMap())

  private fun saveGroups(m: Map<String, Set<String>>) {
    _subGroups.value = m
    val o = JSONObject()
    m.forEach { (k, v) -> o.put(k, JSONArray(v.toList())) }
    sp?.edit()?.putString("subGroups", o.toString())?.apply()
  }

  fun addGroup(name: String) {
    val n = name.trim().take(24)
    if (n.isEmpty() || n in _subGroups.value) return
    saveGroups(_subGroups.value + (n to emptySet()))
  }

  fun deleteGroup(name: String) = saveGroups(_subGroups.value - name)

  fun renameGroup(old: String, new: String) {
    val n = new.trim().take(24)
    val v = _subGroups.value[old] ?: return
    if (n.isEmpty()) return
    saveGroups(_subGroups.value.filterKeys { it != old } + (n to v))
  }

  fun toggleInGroup(group: String, channelKey: String) {
    val cur = _subGroups.value[group] ?: return
    saveGroups(_subGroups.value + (group to (if (channelKey in cur) cur - channelKey else cur + channelKey)))
  }

  // ---- Binge Buddy ----
  private fun strSet(key: String): Set<String> = sp?.getStringSet(key, emptySet())?.toSet() ?: emptySet()
  private fun addTo(key: String, v: String) { sp?.edit()?.putStringSet(key, strSet(key) + v)?.apply() }
  fun bingeNever(channel: String) = channel.lowercase() in strSet("bingeNever")
  fun setBingeNever(channel: String) = addTo("bingeNever", channel.lowercase())
  fun bingeOffered(show: String) = show.lowercase() in strSet("bingeOffered")
  fun setBingeOffered(show: String) = addTo("bingeOffered", show.lowercase())
  var lastEpisodeCheck: Long
    get() = sp?.getLong("lastEpisodeCheck", 0L) ?: 0L
    set(v) { sp?.edit()?.putLong("lastEpisodeCheck", v)?.apply() }

  // ---- Backup ----
  /** Locks and PINs never travel in a backup (a lock without its PIN would shut you out). */
  private fun isPrivateKey(k: String) = k.startsWith("pin_") || k.startsWith("kids") || k == "appLock" || k == "lastEpisodeCheck"

  fun exportJson(): String {
    val p = sp ?: return "{}"
    val o = JSONObject()
    p.all.forEach { (k, v) ->
      if (isPrivateKey(k)) return@forEach
      if (v is Set<*>) o.put(k, JSONArray(v.toList())) else o.put(k, v)
    }
    return o.toString()
  }

  fun importJson(text: String) {
    val p = sp ?: return
    runCatching {
      val o = JSONObject(text)
      val e = p.edit()
      o.keys().forEach { k ->
        if (isPrivateKey(k)) return@forEach
        when (val v = o.get(k)) {
          is JSONArray -> e.putStringSet(k, (0 until v.length()).map { v.getString(it) }.toSet())
          is Boolean -> e.putBoolean(k, v)
          is Int -> e.putInt(k, v)
          is Long -> e.putLong(k, v)
          is String -> e.putString(k, v)
        }
      }
      e.apply()
      load(p)
    }
  }
}
