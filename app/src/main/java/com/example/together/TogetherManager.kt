package com.example.together

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** One chat line. Voice notes carry a local audio file to play. */
data class TogetherChat(
  val from: String,
  val name: String,
  val text: String,
  val mine: Boolean,
  val at: Long = System.currentTimeMillis(),
  val via: String = "",
  val voiceFile: String? = null,
  val voiceMs: Long = 0L
)

data class TogetherRoom(
  val code: String,
  /** "Couple", "Friends", "Family" or "Study". */
  val mode: String,
  val isHost: Boolean,
  val anyoneCanControl: Boolean = true,
  val people: Int = 1,
  val chat: List<TogetherChat> = emptyList(),
  val connected: Boolean = false,
  /** Everyone here: id → name. */
  val members: Map<String, String> = emptyMap(),
  val myId: String = "",
  /** Phones still loading (Waits for everyone): their names. */
  val waiting: Set<String> = emptySet(),
  /** Shared sleep timer: when the video stops on every phone (0 = off). */
  val sleepAtMs: Long = 0L,
  /** What next? vote: video id → voters, plus each video's title. */
  val votes: Map<String, Set<String>> = emptyMap(),
  val voteTitles: Map<String, String> = emptyMap(),
  /** Fun stats: reactions per person. */
  val reactions: Map<String, Int> = emptyMap(),
  /** How far this phone was from the room at the last sync (Live sync bar). */
  val syncDiffMs: Long = 0L,
  val lastSyncAt: Long = 0L,
  /** Study room: shared Pomodoro end time and phase ("study" / "break"). */
  val pomoEndMs: Long = 0L,
  val pomoPhase: String = "",
  /** Couple: Our list, the shared watchlist (video id, title). */
  val ourList: List<Pair<String, String>> = emptyList(),
  /** Couple: Love notes left at a moment of a video. */
  val loveNotes: List<LoveNote> = emptyList(),
  /** Couple: Hold to connect — is the partner pressing right now? */
  val partnerHolding: Boolean = false,
  /** Friends: Group queue, played in turn. */
  val groupQueue: List<Pair<String, String>> = emptyList(),
  /** Family: Movie night reminder, as day of week (1 = Sunday) * 1440 + minutes; -1 = none. */
  val movieNight: Int = -1
)

/** A note left at a scene; it pops up when the partner reaches that moment. */
data class LoveNote(val videoId: String, val positionMs: Long, val text: String, val from: String, val mine: Boolean, val id: String)

/** What is playing in the room, as sent between phones. */
data class TogetherState(
  val videoId: String,
  val title: String,
  val positionMs: Long,
  val playing: Boolean,
  val sentAtMs: Long
)

/**
 * Watch-together rooms. Every phone plays the video itself; only tiny messages (play, pause,
 * seek, which video, chat, voice clips) travel between phones, through the free public relay
 * ntfy.sh. A room is a private channel named after a scrambled form of its code, and every
 * message and voice clip is encrypted with a key made from the code, which never leaves the
 * phones in the room. No accounts.
 */
class TogetherManager(
  private val onRemoteState: (TogetherState) -> Unit,
  private val onReaction: (String) -> Unit,
  private val currentState: () -> TogetherState?,
  /** A voice clip arrived: file to play, sender's name, true if it's a walkie-talkie clip (play now). */
  private val onVoice: (File, String, Boolean) -> Unit = { _, _, _ -> },
  /** "Thinking of you" heart from this name. */
  private val onHeart: (String) -> Unit = {},
  private val cacheDir: () -> File? = { null },
  /** Movie night changed for this room: (room code, when) — the app schedules the reminder. */
  private val onMovieNight: (String, Int) -> Unit = { _, _ -> }
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val http =
    OkHttpClient.Builder()
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(0, TimeUnit.SECONDS) // the listening connection stays open
      .build()
  private val myId = java.util.UUID.randomUUID().toString().take(8)
  @Volatile var myName = "Guest " + (10..99).random()

  private val _room = MutableStateFlow<TogetherRoom?>(null)
  val room: StateFlow<TogetherRoom?> = _room.asStateFlow()
  private var listenJob: Job? = null
  private var beatJob: Job? = null
  private val seen = HashSet<String>()

  // Privacy: the relay (ntfy.sh) only ever sees a scrambled topic name and encrypted messages.
  private fun topic(code: String): String =
    "cin_" + sha256("cinora-topic:" + code.uppercase()).take(16).joinToString("") { "%02x".format(it) }

  private fun sha256(text: String): ByteArray =
    java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray())

  private fun roomKey(code: String): javax.crypto.spec.SecretKeySpec {
    val f = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
    val spec = javax.crypto.spec.PBEKeySpec(code.uppercase().toCharArray(), sha256("cinora-salt:" + code.uppercase()), 20_000, 256)
    return javax.crypto.spec.SecretKeySpec(f.generateSecret(spec).encoded, "AES")
  }

  private val keyCache = java.util.concurrent.ConcurrentHashMap<String, javax.crypto.spec.SecretKeySpec>()
  private fun keyFor(code: String) = keyCache.getOrPut(code) { roomKey(code) }

  private fun encryptBytes(code: String, plain: ByteArray): ByteArray {
    val iv = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
    val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
    c.init(javax.crypto.Cipher.ENCRYPT_MODE, keyFor(code), javax.crypto.spec.GCMParameterSpec(128, iv))
    return iv + c.doFinal(plain)
  }

  private fun decryptBytes(code: String, all: ByteArray): ByteArray? = runCatching {
    val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
    c.init(javax.crypto.Cipher.DECRYPT_MODE, keyFor(code), javax.crypto.spec.GCMParameterSpec(128, all.copyOfRange(0, 12)))
    c.doFinal(all.copyOfRange(12, all.size))
  }.getOrNull()

  private fun encrypt(code: String, plain: String): String =
    android.util.Base64.encodeToString(encryptBytes(code, plain.toByteArray()), android.util.Base64.NO_WRAP)

  private fun decrypt(code: String, box: String): String? = runCatching {
    decryptBytes(code, android.util.Base64.decode(box, android.util.Base64.NO_WRAP))?.let { String(it) }
  }.getOrNull()

  fun create(mode: String) {
    val letters = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    val code = "CIN-" + (1..5).map { letters.random() }.joinToString("")
    enter(TogetherRoom(code = code, mode = mode, isHost = true))
  }

  fun join(rawCode: String) {
    var code = rawCode.trim().uppercase().substringAfterLast("/").replace(" ", "")
    if (code.isBlank()) return
    if (!code.startsWith("CIN-")) code = "CIN-" + code.removePrefix("CIN")
    enter(TogetherRoom(code = code, mode = "Friends", isHost = false))
  }

  private fun enter(r: TogetherRoom) {
    leave()
    seen.clear()
    val saved = TogetherExtras.load(r.code)
    _room.value = r.copy(members = mapOf(myId to myName), myId = myId, ourList = saved.ourList, loveNotes = saved.notes, movieNight = saved.movieNight)
    listenJob = scope.launch { listen(r.code) }
    scope.launch {
      delay(700)
      send(JSONObject().put("t", "hello").put("name", myName))
    }
    // A gentle reminder of where the video is, so anyone who drifted can catch up.
    beatJob =
      scope.launch {
        while (isActive) {
          delay(90_000)
          if (_room.value?.isHost == true) sendState(force = true)
        }
      }
  }

  fun leave() {
    val r = _room.value
    if (r != null) scope.launch { runCatching { post(r.code, JSONObject().put("t", "bye").put("from", myId).toString()) } }
    listenJob?.cancel()
    beatJob?.cancel()
    _room.value = null
  }

  fun setAnyoneCanControl(on: Boolean) {
    val r = _room.value ?: return
    if (!r.isHost) return
    _room.value = r.copy(anyoneCanControl = on)
    sendState(force = true)
  }

  fun sendChat(text: String) {
    val t = text.trim().take(300)
    if (t.isBlank()) return
    send(JSONObject().put("t", "chat").put("name", myName).put("text", t))
  }

  /** Show a message that came from outside the room (e.g. the linked Telegram chat). */
  fun addExternalChat(c: TogetherChat) {
    val cur = _room.value ?: return
    _room.value = cur.copy(chat = (cur.chat + c).sortedBy { it.at }.takeLast(200))
  }

  fun sendReaction(emoji: String) {
    send(JSONObject().put("t", "react").put("e", emoji).put("name", myName))
    onReaction(emoji)
  }

  /** 💗 Thinking of you (Couple rooms). */
  fun sendHeart() = send(JSONObject().put("t", "heart").put("name", myName))

  /** Waits for everyone: tell the room this phone is loading (true) or ready again (false). */
  fun sendWaiting(loading: Boolean) = send(JSONObject().put("t", "wait").put("on", loading).put("name", myName))

  /** Goodnight mode: stop the video on every phone in [minutes] (0 cancels). */
  fun setSleepTimer(minutes: Int) {
    val at = if (minutes <= 0) 0L else System.currentTimeMillis() + minutes * 60_000L
    send(JSONObject().put("t", "sleep").put("at", at))
  }

  /** What next? vote for a video. */
  fun vote(videoId: String, title: String) = send(JSONObject().put("t", "vote").put("vid", videoId).put("title", title))

  /** Pass the remote: the host hands control to someone else. */
  fun passRemote(toId: String) {
    val r = _room.value ?: return
    if (!r.isHost || toId == myId) return
    send(JSONObject().put("t", "remote").put("to", toId))
  }

  /** Study room: start a shared Pomodoro phase for everyone. */
  fun startPomodoro(phase: String, minutes: Int) {
    val end = if (minutes <= 0) 0L else System.currentTimeMillis() + minutes * 60_000L
    send(JSONObject().put("t", "pomo").put("phase", phase).put("end", end))
  }

  /** How far this phone was from the room at the last sync. */
  fun reportSync(diffMs: Long) {
    val r = _room.value ?: return
    _room.value = r.copy(syncDiffMs = diffMs, lastSyncAt = System.currentTimeMillis())
  }

  // ---- 1.1 Bloom room extras ----

  /** Our list: add a video to the shared watchlist. */
  fun ourListAdd(videoId: String, title: String) {
    if (videoId.length != 11) return
    send(JSONObject().put("t", "list").put("op", "add").put("vid", videoId).put("title", title))
  }

  fun ourListRemove(videoId: String) = send(JSONObject().put("t", "list").put("op", "del").put("vid", videoId))

  /** Love note at this moment of this video. */
  fun loveNote(videoId: String, positionMs: Long, text: String) {
    val t = text.trim().take(200)
    if (t.isBlank() || videoId.length != 11) return
    send(JSONObject().put("t", "note").put("vid", videoId).put("pos", positionMs).put("text", t).put("name", myName).put("nid", java.util.UUID.randomUUID().toString().take(8)))
  }

  /** Hold to connect: pressing (true) or let go (false). */
  fun hold(on: Boolean) = send(JSONObject().put("t", "hold").put("on", on))

  /** Group queue: everyone adds; the host plays them in turn. */
  fun groupQueueAdd(videoId: String, title: String) {
    if (videoId.length != 11) return
    send(JSONObject().put("t", "gq").put("op", "add").put("vid", videoId).put("title", title).put("name", myName))
  }

  /** Host: takes the next video off the group queue (and tells everyone). */
  fun groupQueueNext(): Pair<String, String>? {
    val r = _room.value ?: return null
    val next = r.groupQueue.firstOrNull() ?: return null
    _room.value = r.copy(groupQueue = r.groupQueue.drop(1))
    send(JSONObject().put("t", "gq").put("op", "pop").put("vid", next.first))
    return next
  }

  /** Movie night (Family): weekly reminder for everyone, or -1 to remove it. */
  fun setMovieNight(at: Int) = send(JSONObject().put("t", "movie").put("at", at))

  /** When someone new arrives, share what this phone keeps for the room. */
  private fun shareExtras() {
    val r = _room.value ?: return
    if (r.ourList.isNotEmpty()) send(JSONObject().put("t", "list_all").put("items", org.json.JSONArray().apply { r.ourList.forEach { put(JSONObject().put("vid", it.first).put("title", it.second)) } }))
    val notes = r.loveNotes.filter { it.mine }
    if (notes.isNotEmpty()) send(JSONObject().put("t", "note_all").put("name", myName).put("items", org.json.JSONArray().apply { notes.forEach { put(JSONObject().put("vid", it.videoId).put("pos", it.positionMs).put("text", it.text).put("nid", it.id)) } }))
    if (r.isHost && r.groupQueue.isNotEmpty()) send(JSONObject().put("t", "gq_all").put("items", org.json.JSONArray().apply { r.groupQueue.forEach { put(JSONObject().put("vid", it.first).put("title", it.second)) } }))
    if (r.isHost && r.movieNight >= 0) send(JSONObject().put("t", "movie").put("at", r.movieNight))
  }

  private fun saveExtras() {
    val r = _room.value ?: return
    TogetherExtras.save(r.code, TogetherExtras.Saved(r.ourList, r.loveNotes, r.movieNight))
  }

  /** May this phone change what the room is watching? */
  fun canControl(): Boolean = _room.value?.let { it.isHost || it.anyoneCanControl } ?: false

  /** Tell the room what this phone is now playing. Study rooms don't share the video. */
  fun sendState(force: Boolean = false) {
    val r = _room.value ?: return
    if (r.mode == "Study") return
    if (!force && !canControl()) return
    val s = currentState() ?: return
    send(
      JSONObject()
        .put("t", "state")
        .put("vid", s.videoId)
        .put("title", s.title)
        .put("pos", s.positionMs)
        .put("playing", s.playing)
        .put("ts", System.currentTimeMillis())
        .put("any", r.anyoneCanControl)
        .put("mode", r.mode)
        .put("host", r.isHost)
    )
  }

  /**
   * Sends a recorded voice clip (encrypted) to the room. [walkie] clips play at once on every
   * phone; otherwise it's a voice note that waits in the chat.
   */
  fun sendVoice(file: File, durationMs: Long, walkie: Boolean) {
    val r = _room.value ?: return
    scope.launch {
      runCatching {
        val bytes = file.readBytes()
        if (bytes.isEmpty() || bytes.size > 2_000_000) return@runCatching
        val meta = JSONObject().put("t", "voice").put("walkie", walkie).put("ms", durationMs).put("name", myName)
          .put("from", myId).put("mid", java.util.UUID.randomUUID().toString().take(10))
        val req =
          Request.Builder()
            .url("https://ntfy.sh/" + topic(r.code))
            .put(encryptBytes(r.code, bytes).toRequestBody("application/octet-stream".toMediaType()))
            .header("Filename", "v.bin")
            .header("X-Message", encrypt(r.code, meta.toString()))
            .build()
        http.newCall(req).execute().close()
        // Show my own voice note in the chat straight away.
        if (!walkie) {
          val cur = _room.value ?: return@runCatching
          _room.value = cur.copy(chat = (cur.chat + TogetherChat(myId, myName, "🎙️ Voice note", true, voiceFile = file.absolutePath, voiceMs = durationMs)).takeLast(200))
        }
      }
    }
  }

  private fun send(o: JSONObject) {
    val r = _room.value ?: return
    o.put("from", myId).put("mid", java.util.UUID.randomUUID().toString().take(10))
    scope.launch { runCatching { post(r.code, o.toString()) } }
  }

  private fun post(code: String, body: String) {
    val req =
      Request.Builder()
        .url("https://ntfy.sh/" + topic(code))
        .post(encrypt(code, body).toRequestBody("text/plain".toMediaType()))
        .build()
    http.newCall(req).execute().close()
  }

  private suspend fun listen(code: String) {
    while (scope.isActive && _room.value?.code == code) {
      runCatching {
        val req = Request.Builder().url("https://ntfy.sh/" + topic(code) + "/json?since=20s").build()
        http.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) return@use
          _room.value?.let { if (it.code == code) _room.value = it.copy(connected = true) }
          val src = resp.body?.source() ?: return@use
          while (_room.value?.code == code) {
            val line = src.readUtf8Line() ?: break
            if (line.isBlank()) continue
            val outer = runCatching { JSONObject(line) }.getOrNull() ?: continue
            if (outer.optString("event") != "message") continue
            val plain = decrypt(code, outer.optString("message")) ?: continue
            val msg = runCatching { JSONObject(plain) }.getOrNull() ?: continue
            val attachment = outer.optJSONObject("attachment")?.optString("url")
            handle(code, msg, attachment)
          }
        }
      }
      _room.value?.let { if (it.code == code) _room.value = it.copy(connected = false) }
      delay(2500)
    }
  }

  private fun handle(code: String, m: JSONObject, attachmentUrl: String?) {
    val mid = m.optString("mid")
    if (mid.isNotBlank() && !seen.add(mid)) return
    val from = m.optString("from")
    val mine = from == myId
    var r = _room.value ?: return
    val name = m.optString("name")
    if (from.isNotBlank() && (from !in r.members || (name.isNotBlank() && r.members[from] != name))) {
      val members = r.members + (from to (name.ifBlank { r.members[from] ?: "Guest" }))
      r = r.copy(members = members, people = members.size)
      _room.value = r
    }
    when (m.optString("t")) {
      "hello" -> if (!mine) {
        // The host tells newcomers the room type and rules straight away, even before a video plays.
        if (r.isHost) {
          send(JSONObject().put("t", "room").put("mode", r.mode).put("any", r.anyoneCanControl))
          sendState(force = true)
        }
        shareExtras()
      }
      "room" -> if (!mine && !r.isHost) {
        val mode = m.optString("mode", r.mode).ifBlank { r.mode }
        _room.value = r.copy(mode = mode, anyoneCanControl = m.optBoolean("any", r.anyoneCanControl))
      }
      "list" -> {
        val vid = m.optString("vid")
        val list = if (m.optString("op") == "del") r.ourList.filter { it.first != vid } else (r.ourList.filter { it.first != vid } + (vid to m.optString("title")))
        _room.value = r.copy(ourList = list.takeLast(200)); saveExtras()
      }
      "list_all" -> {
        val a = m.optJSONArray("items") ?: return
        val add = (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let { o -> o.optString("vid") to o.optString("title") } }
        _room.value = r.copy(ourList = (r.ourList + add).distinctBy { it.first }.takeLast(200)); saveExtras()
      }
      "note" -> {
        val n = LoveNote(m.optString("vid"), m.optLong("pos"), m.optString("text"), name.ifBlank { "Your partner" }, mine, m.optString("nid"))
        _room.value = r.copy(loveNotes = (r.loveNotes.filter { it.id != n.id } + n).takeLast(300)); saveExtras()
      }
      "note_all" -> {
        if (mine) return
        val a = m.optJSONArray("items") ?: return
        val add = (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let { o -> LoveNote(o.optString("vid"), o.optLong("pos"), o.optString("text"), name.ifBlank { "Your partner" }, false, o.optString("nid")) } }
        _room.value = r.copy(loveNotes = (r.loveNotes + add).distinctBy { it.id }.takeLast(300)); saveExtras()
      }
      "hold" -> if (!mine) _room.value = r.copy(partnerHolding = m.optBoolean("on"))
      "gq" -> {
        val vid = m.optString("vid")
        when (m.optString("op")) {
          "add" -> _room.value = r.copy(groupQueue = (r.groupQueue.filter { it.first != vid } + (vid to m.optString("title"))).take(50))
          "pop" -> if (!mine) _room.value = r.copy(groupQueue = r.groupQueue.filter { it.first != vid })
        }
      }
      "gq_all" -> {
        if (mine) return
        val a = m.optJSONArray("items") ?: return
        _room.value = r.copy(groupQueue = (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let { o -> o.optString("vid") to o.optString("title") } })
      }
      "movie" -> { _room.value = r.copy(movieNight = m.optInt("at", -1)); saveExtras(); onMovieNight(r.code, m.optInt("at", -1)) }
      "bye" -> {
        val members = r.members - from
        _room.value = r.copy(members = members, people = members.size.coerceAtLeast(1), waiting = r.waiting - (r.members[from] ?: ""))
      }
      "chat" -> {
        val line = TogetherChat(from, name.ifBlank { "Guest" }, m.optString("text"), mine)
        _room.value = r.copy(chat = (r.chat + line).takeLast(200))
      }
      "react" -> {
        val who = name.ifBlank { r.members[from] ?: "Guest" }
        _room.value = r.copy(reactions = r.reactions + (who to ((r.reactions[who] ?: 0) + 1)))
        if (!mine) onReaction(m.optString("e"))
      }
      "heart" -> if (!mine) onHeart(name.ifBlank { "Your partner" })
      "wait" -> {
        val who = name.ifBlank { r.members[from] ?: "Guest" }
        if (!mine) _room.value = r.copy(waiting = if (m.optBoolean("on")) r.waiting + who else r.waiting - who)
      }
      "sleep" -> _room.value = r.copy(sleepAtMs = m.optLong("at", 0L))
      "vote" -> {
        val vid = m.optString("vid")
        if (vid.isBlank()) return
        // One vote per person: move it to the new choice.
        val cleared = r.votes.mapValues { (_, v) -> v - from }.filterValues { it.isNotEmpty() }
        _room.value = r.copy(votes = cleared + (vid to ((cleared[vid] ?: emptySet()) + from)), voteTitles = r.voteTitles + (vid to m.optString("title")))
      }
      "remote" -> {
        val to = m.optString("to")
        _room.value = r.copy(isHost = to == myId)
      }
      "pomo" -> _room.value = r.copy(pomoEndMs = m.optLong("end", 0L), pomoPhase = m.optString("phase"))
      "voice" -> {
        if (mine || attachmentUrl.isNullOrBlank()) return
        val walkie = m.optBoolean("walkie")
        val ms = m.optLong("ms")
        scope.launch {
          runCatching {
            val bytes = http.newCall(Request.Builder().url(attachmentUrl).build()).execute().use { it.body?.bytes() } ?: return@runCatching
            val plain = decryptBytes(code, bytes) ?: return@runCatching
            val dir = File(cacheDir() ?: return@runCatching, "together_voice").apply { mkdirs() }
            val f = File(dir, "v_${System.currentTimeMillis()}.m4a")
            f.writeBytes(plain)
            if (walkie) onVoice(f, name.ifBlank { "Someone" }, true)
            else {
              val cur = _room.value ?: return@runCatching
              _room.value = cur.copy(chat = (cur.chat + TogetherChat(from, name.ifBlank { "Guest" }, "🎙️ Voice note", false, voiceFile = f.absolutePath, voiceMs = ms)).takeLast(200))
            }
          }
        }
      }
      "state" -> {
        if (mine) return
        val fromHost = m.optBoolean("host", false)
        // The host's messages carry the room rules.
        if (fromHost && !r.isHost) {
          r = r.copy(anyoneCanControl = m.optBoolean("any", true), mode = m.optString("mode", r.mode))
          _room.value = r
        }
        if (r.mode == "Study") return
        // When only the host may control, ignore everyone else's changes.
        val allowed = fromHost || r.anyoneCanControl
        if (!allowed) return
        val vid = m.optString("vid")
        if (vid.length != 11) return
        // A new video clears the vote.
        if (r.votes.isNotEmpty() && vid in r.votes) _room.value = r.copy(votes = emptyMap(), voteTitles = emptyMap())
        onRemoteState(
          TogetherState(
            videoId = vid,
            title = m.optString("title"),
            positionMs = m.optLong("pos", 0L),
            playing = m.optBoolean("playing", true),
            sentAtMs = m.optLong("ts", System.currentTimeMillis())
          )
        )
      }
    }
  }
}


/** What a room keeps on this phone between visits: Our list, Love notes and Movie night. */
object TogetherExtras {
  data class Saved(val ourList: List<Pair<String, String>> = emptyList(), val notes: List<LoveNote> = emptyList(), val movieNight: Int = -1)

  private var sp: android.content.SharedPreferences? = null

  fun init(context: android.content.Context) {
    if (sp == null) sp = context.applicationContext.getSharedPreferences("together_extras", android.content.Context.MODE_PRIVATE)
  }

  fun load(code: String): Saved =
    runCatching {
      val o = JSONObject(sp?.getString(code, null) ?: return Saved())
      val l = o.optJSONArray("list") ?: org.json.JSONArray()
      val n = o.optJSONArray("notes") ?: org.json.JSONArray()
      Saved(
        (0 until l.length()).map { l.getJSONObject(it).let { x -> x.optString("vid") to x.optString("title") } },
        (0 until n.length()).map { n.getJSONObject(it).let { x -> LoveNote(x.optString("vid"), x.optLong("pos"), x.optString("text"), x.optString("from"), x.optBoolean("mine"), x.optString("id")) } },
        o.optInt("movie", -1)
      )
    }.getOrDefault(Saved())

  fun save(code: String, s: Saved) {
    val o = JSONObject()
      .put("list", org.json.JSONArray().apply { s.ourList.forEach { put(JSONObject().put("vid", it.first).put("title", it.second)) } })
      .put("notes", org.json.JSONArray().apply { s.notes.forEach { put(JSONObject().put("vid", it.videoId).put("pos", it.positionMs).put("text", it.text).put("from", it.from).put("mine", it.mine).put("id", it.id)) } })
      .put("movie", s.movieNight)
    sp?.edit()?.putString(code, o.toString())?.apply()
  }

  /** Every room with a Movie night set: code → when. */
  fun movieNights(): Map<String, Int> =
    sp?.all?.keys?.associateWith { load(it).movieNight }?.filterValues { it >= 0 } ?: emptyMap()

  // ---- Watch streaks 🔥: days in a row watched together in this room ----
  private fun day(t: Long = System.currentTimeMillis()) = t / 86_400_000L

  fun streak(code: String): Int {
    val p = sp ?: return 0
    val last = p.getLong("streak_last_$code", -10)
    val n = p.getInt("streak_n_$code", 0)
    return if (day() - last <= 1) n else 0
  }

  /** Counts today for this room (once a day). */
  fun markToday(code: String) {
    val p = sp ?: return
    val today = day()
    val last = p.getLong("streak_last_$code", -10)
    if (last == today) return
    val n = if (today - last == 1L) p.getInt("streak_n_$code", 0) + 1 else 1
    p.edit().putLong("streak_last_$code", today).putInt("streak_n_$code", n).apply()
  }
}
