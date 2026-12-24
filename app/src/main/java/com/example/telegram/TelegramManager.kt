package com.example.telegram

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/** Where the Telegram sign-in has got to. */
enum class TgStage {
  NEEDS_DOWNLOAD, DOWNLOADING, NEEDS_KEYS, STARTING,
  WAIT_PHONE, WAIT_CODE, WAIT_PASSWORD, WAIT_EMAIL, WAIT_EMAIL_CODE, WAIT_OTHER,
  READY, UNSUPPORTED
}

data class TgUi(
  val stage: TgStage = TgStage.NEEDS_DOWNLOAD,
  val progress: Float = 0f,
  val busy: Boolean = false,
  val error: String? = null,
  val hint: String = "",
  val me: String = "",
  val linkedChatId: Long = 0L,
  val linkedChatTitle: String = ""
)

data class TgChat(val id: Long, val title: String, val kind: String)

data class TgMessage(val id: Long, val chatId: Long, val sender: String, val senderKey: String, val text: String, val mine: Boolean, val dateMs: Long)

/**
 * Telegram, built in with Telegram's own TDLib library.
 *
 * The TDLib native library is about 15-20 MB, so it is not inside the APK: it is downloaded once,
 * checked, and kept in the app's private folder the first time someone turns Telegram on.
 * The Java side (org.drinkless.tdlib) is pinned to the very same TDLib build.
 */
object TelegramManager {
  // TDLib build from github.com/tdlibx/td, pinned to one commit so the native library always
  // matches the TdApi.java inside Plexo.
  private const val TD_COMMIT = "77439c09d316e17a55a1e6a490c537084380288a"
  private val NATIVE =
    mapOf(
      "arm64-v8a" to Pair(21735672L, "7c1751197b35a64261e3b3f21764874c9ee8795e4b6118c23a74499426c44b91"),
      "armeabi-v7a" to Pair(15383664L, "56bcd646dae3442a2aeefee3ce28b72c14dc257488d267d4ed76e7e01e08f158")
    )

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private lateinit var app: Context
  private val prefs by lazy { app.getSharedPreferences("plexo_telegram", Context.MODE_PRIVATE) }

  private val _ui = MutableStateFlow(TgUi())
  val ui: StateFlow<TgUi> = _ui.asStateFlow()
  private val _chats = MutableStateFlow<List<TgChat>>(emptyList())
  val chats: StateFlow<List<TgChat>> = _chats.asStateFlow()

  /** Called for every new message in the chat linked to Together rooms. */
  @Volatile var onRoomMessage: ((TgMessage) -> Unit)? = null

  @Volatile private var client: Client? = null
  @Volatile private var nativeLoaded = false
  @Volatile private var restartAfterClose = false
  private val chatTitles = ConcurrentHashMap<Long, String>()
  private val chatKinds = ConcurrentHashMap<Long, String>()
  private val userNames = ConcurrentHashMap<Long, String>()
  private val delivered = java.util.Collections.newSetFromMap(ConcurrentHashMap<Long, Boolean>())
  private var myUserId = 0L

  private val abi: String? get() = Build.SUPPORTED_ABIS.firstOrNull { NATIVE.containsKey(it) }
  private val dir: File get() = File(app.filesDir, "telegram")
  private val libFile: File get() = File(dir, "native/libtdjni.so")

  fun init(context: Context) {
    if (::app.isInitialized) return
    app = context.applicationContext
    _ui.value =
      TgUi(
        stage = initialStage(),
        linkedChatId = prefs.getLong("linked_id", 0L),
        linkedChatTitle = prefs.getString("linked_title", "") ?: ""
      )
    // Signed in before: reconnect quietly so Together chat works straight away.
    if (prefs.getBoolean("active", false) && _ui.value.stage == TgStage.STARTING) start()
  }

  private fun initialStage(): TgStage =
    when {
      abi == null -> TgStage.UNSUPPORTED
      !libReady() -> TgStage.NEEDS_DOWNLOAD
      apiId() == 0 || apiHash().isBlank() -> TgStage.NEEDS_KEYS
      else -> TgStage.STARTING
    }

  private fun libReady(): Boolean {
    val a = abi ?: return false
    return libFile.exists() && libFile.length() == NATIVE[a]!!.first
  }

  private fun apiId(): Int = prefs.getInt("api_id", 0)
  private fun apiHash(): String = prefs.getString("api_hash", "") ?: ""

  private fun update(f: (TgUi) -> TgUi) { _ui.value = f(_ui.value) }

  // ---------- one-time library download ----------

  fun downloadLibrary() {
    val a = abi ?: return update { it.copy(stage = TgStage.UNSUPPORTED) }
    if (_ui.value.stage == TgStage.DOWNLOADING) return
    update { it.copy(stage = TgStage.DOWNLOADING, progress = 0f, error = null) }
    scope.launch {
      val (size, sha) = NATIVE[a]!!
      val url = "https://raw.githubusercontent.com/tdlibx/td/$TD_COMMIT/libtd/src/main/libs/$a/libtdjni.so"
      val part = File(dir, "native/libtdjni.so.part")
      val ok =
        runCatching {
          part.parentFile?.mkdirs()
          val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
          http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val body = resp.body ?: error("empty")
            val md = MessageDigest.getInstance("SHA-256")
            var done = 0L
            body.byteStream().use { input ->
              part.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                  val n = input.read(buf)
                  if (n < 0) break
                  out.write(buf, 0, n)
                  md.update(buf, 0, n)
                  done += n
                  update { it.copy(progress = (done.toFloat() / size).coerceIn(0f, 1f)) }
                }
              }
            }
            val got = md.digest().joinToString("") { "%02x".format(it) }
            if (got != sha) error("checksum")
          }
          libFile.delete()
          part.renameTo(libFile)
        }.isSuccess
      if (!ok) {
        part.delete()
        update { it.copy(stage = TgStage.NEEDS_DOWNLOAD, error = "Download failed. Check your internet and try again.") }
        return@launch
      }
      update { it.copy(stage = initialStage(), progress = 1f) }
      if (_ui.value.stage == TgStage.STARTING) start()
    }
  }

  // ---------- keys from my.telegram.org ----------

  fun saveKeys(id: String, hash: String) {
    val n = id.trim().toIntOrNull()
    val h = hash.trim()
    if (n == null || n <= 0 || h.length < 16) {
      update { it.copy(error = "Check the App api_id (numbers only) and App api_hash (32 letters and numbers).") }
      return
    }
    prefs.edit().putInt("api_id", n).putString("api_hash", h).apply()
    update { it.copy(stage = TgStage.STARTING, error = null) }
    start()
  }

  // ---------- TDLib client ----------

  private fun start() {
    if (client != null) return
    if (!libReady()) return update { it.copy(stage = TgStage.NEEDS_DOWNLOAD) }
    if (!nativeLoaded) {
      val loaded = runCatching { System.load(libFile.absolutePath) }.isSuccess
      if (!loaded) {
        libFile.delete()
        return update { it.copy(stage = TgStage.NEEDS_DOWNLOAD, error = "Telegram library could not start. Download it again.") }
      }
      nativeLoaded = true
      runCatching { Client.execute(TdApi.SetLogVerbosityLevel(1)) }
    }
    update { it.copy(stage = TgStage.STARTING, error = null) }
    client = Client.create({ obj -> onUpdate(obj) }, null, null)
  }

  private suspend fun q(fn: TdApi.Function<*>): TdApi.Object? {
    val c = client ?: return null
    return withTimeoutOrNull(30_000) {
      suspendCancellableCoroutine { cont -> c.send(fn) { r -> if (cont.isActive) cont.resume(r) } }
    }
  }

  private fun fire(fn: TdApi.Function<*>) { client?.send(fn, null) }

  /** Send a sign-in step and show the error (if any) on the sheet. */
  private fun authStep(fn: TdApi.Function<*>) {
    update { it.copy(busy = true, error = null) }
    scope.launch {
      val r = q(fn)
      update { it.copy(busy = false, error = (r as? TdApi.Error)?.let { e -> friendly(e.message) }) }
    }
  }

  fun submitPhone(phone: String) {
    val p = phone.filter { it.isDigit() || it == '+' }
    if (p.length < 7) return update { it.copy(error = "Enter your number with the country code, e.g. +91 98765 43210") }
    authStep(TdApi.SetAuthenticationPhoneNumber(p, null))
  }

  fun submitCode(code: String) = authStep(TdApi.CheckAuthenticationCode(code.filter { it.isDigit() }))
  fun submitPassword(pw: String) = authStep(TdApi.CheckAuthenticationPassword(pw))
  fun submitEmail(email: String) = authStep(TdApi.SetAuthenticationEmailAddress(email.trim()))
  fun submitEmailCode(code: String) = authStep(TdApi.CheckAuthenticationEmailCode(TdApi.EmailAddressAuthenticationCode(code.trim())))

  /** Go back to the phone-number step (wrong number typed). */
  fun restartLogin() {
    if (client == null) return start()
    restartAfterClose = true
    fire(TdApi.LogOut())
  }

  fun logOut() {
    prefs.edit().putBoolean("active", false).remove("linked_id").remove("linked_title").apply()
    update { it.copy(linkedChatId = 0L, linkedChatTitle = "", me = "", busy = true) }
    _chats.value = emptyList()
    if (client == null) {
      update { it.copy(busy = false) }
      return
    }
    restartAfterClose = true
    fire(TdApi.LogOut())
  }

  /** Also forget the api keys, so a different Telegram app key can be entered. */
  fun forgetKeys() {
    logOut()
    prefs.edit().remove("api_id").remove("api_hash").apply()
    restartAfterClose = false
    if (client == null) update { it.copy(stage = initialStage()) }
  }

  private fun friendly(msg: String): String =
    when {
      msg.contains("PHONE_NUMBER_INVALID") -> "That number doesn't look right. Include the country code, e.g. +91."
      msg.contains("PHONE_CODE_INVALID") -> "Wrong code. Check the message from Telegram and try again."
      msg.contains("PHONE_CODE_EXPIRED") -> "That code expired. Go back and send a new one."
      msg.contains("PASSWORD_HASH_INVALID") -> "Wrong password."
      msg.contains("API_ID_INVALID") || msg.contains("API_ID_PUBLISHED_FLOOD") -> "Telegram rejected the api_id / api_hash. Enter them again."
      msg.contains("FLOOD_WAIT") -> "Too many tries. Telegram asks you to wait a while before trying again."
      msg.contains("PHONE_NUMBER_BANNED") -> "Telegram says this number is banned."
      msg.contains("EMAIL") -> "Email problem: $msg"
      else -> msg
    }

  private fun onUpdate(obj: TdApi.Object) {
    when (obj) {
      is TdApi.UpdateAuthorizationState -> onAuth(obj.authorizationState)
      is TdApi.UpdateNewChat -> {
        chatTitles[obj.chat.id] = obj.chat.title
        chatKinds[obj.chat.id] = kindOf(obj.chat.type)
      }
      is TdApi.UpdateChatTitle -> chatTitles[obj.chatId] = obj.title
      is TdApi.UpdateUser -> userNames[obj.user.id] = nameOf(obj.user)
      is TdApi.UpdateNewMessage -> {
        val m = obj.message
        if (m.chatId == _ui.value.linkedChatId && m.chatId != 0L) scope.launch { deliver(m) }
      }
      else -> Unit
    }
  }

  private fun onAuth(s: TdApi.AuthorizationState) {
    when (s) {
      is TdApi.AuthorizationStateWaitTdlibParameters -> {
        val id = apiId()
        val hash = apiHash()
        val ver = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull() ?: "1.0"
        scope.launch {
          val r =
            q(
              TdApi.SetTdlibParameters(
                false,
                File(dir, "db").absolutePath,
                File(dir, "files").absolutePath,
                ByteArray(0),
                false, // no file database: Plexo shows text only for now
                true,
                true,
                false,
                id,
                hash,
                java.util.Locale.getDefault().language.ifBlank { "en" },
                (Build.MANUFACTURER + " " + Build.MODEL).trim(),
                "Android " + Build.VERSION.RELEASE,
                "Cinora $ver"
              )
            )
          if (r is TdApi.Error) {
            prefs.edit().remove("api_id").remove("api_hash").apply()
            update { it.copy(stage = TgStage.NEEDS_KEYS, error = friendly(r.message)) }
          }
        }
      }
      is TdApi.AuthorizationStateWaitPhoneNumber -> update { it.copy(stage = TgStage.WAIT_PHONE, busy = false) }
      is TdApi.AuthorizationStateWaitCode -> {
        val where =
          when (s.codeInfo.type) {
            is TdApi.AuthenticationCodeTypeTelegramMessage -> "Telegram sent a code to your Telegram app."
            is TdApi.AuthenticationCodeTypeSms -> "Telegram sent a code by SMS."
            is TdApi.AuthenticationCodeTypeCall -> "Telegram will call you with the code."
            else -> "Telegram sent you a code."
          }
        update { it.copy(stage = TgStage.WAIT_CODE, hint = where, busy = false) }
      }
      is TdApi.AuthorizationStateWaitPassword ->
        update { it.copy(stage = TgStage.WAIT_PASSWORD, hint = s.passwordHint.orEmpty(), busy = false) }
      is TdApi.AuthorizationStateWaitEmailAddress -> update { it.copy(stage = TgStage.WAIT_EMAIL, busy = false) }
      is TdApi.AuthorizationStateWaitEmailCode -> update { it.copy(stage = TgStage.WAIT_EMAIL_CODE, busy = false) }
      is TdApi.AuthorizationStateWaitOtherDeviceConfirmation,
      is TdApi.AuthorizationStateWaitRegistration,
      is TdApi.AuthorizationStateWaitPremiumPurchase ->
        update {
          it.copy(
            stage = TgStage.WAIT_OTHER,
            busy = false,
            error = "This number needs to finish signing up in the Telegram app first. Do that, then come back and log in."
          )
        }
      is TdApi.AuthorizationStateReady -> {
        prefs.edit().putBoolean("active", true).apply()
        update { it.copy(stage = TgStage.READY, busy = false, error = null) }
        scope.launch {
          (q(TdApi.GetMe()) as? TdApi.User)?.let { u ->
            myUserId = u.id
            userNames[u.id] = nameOf(u)
            update { it.copy(me = nameOf(u) + (u.usernames?.activeUsernames?.firstOrNull()?.let { n -> " · @$n" } ?: "")) }
          }
          val linked = _ui.value.linkedChatId
          if (linked != 0L) fire(TdApi.OpenChat(linked))
        }
      }
      is TdApi.AuthorizationStateClosed -> {
        client = null
        if (restartAfterClose) {
          restartAfterClose = false
          // The old session folder is stale after a log out; start fresh.
          File(dir, "db").deleteRecursively()
          update { it.copy(stage = initialStage(), busy = false, me = "") }
          if (_ui.value.stage == TgStage.STARTING) start()
        }
      }
      else -> Unit
    }
  }

  private fun nameOf(u: TdApi.User): String = listOf(u.firstName, u.lastName).filter { !it.isNullOrBlank() }.joinToString(" ").ifBlank { "Telegram user" }

  private fun kindOf(t: TdApi.ChatType): String =
    when (t) {
      is TdApi.ChatTypePrivate -> "Person"
      is TdApi.ChatTypeBasicGroup -> "Group"
      is TdApi.ChatTypeSupergroup -> if (t.isChannel) "Channel" else "Group"
      is TdApi.ChatTypeSecret -> "Secret chat"
      else -> "Chat"
    }

  // ---------- chats ----------

  fun loadChats() {
    if (_ui.value.stage != TgStage.READY) return
    scope.launch {
      q(TdApi.LoadChats(TdApi.ChatListMain(), 100))
      val ids = (q(TdApi.GetChats(TdApi.ChatListMain(), 100)) as? TdApi.Chats)?.chatIds ?: return@launch
      val list =
        ids.map { id ->
          if (!chatTitles.containsKey(id)) {
            (q(TdApi.GetChat(id)) as? TdApi.Chat)?.let { c ->
              chatTitles[c.id] = c.title
              chatKinds[c.id] = kindOf(c.type)
            }
          }
          TgChat(id, chatTitles[id].orEmpty().ifBlank { "Chat" }, chatKinds[id] ?: "Chat")
        }
      // Channels only let their admins post, so they are listed last.
      _chats.value = list.sortedBy { if (it.kind == "Channel") 1 else 0 }
    }
  }

  fun linkChat(chat: TgChat) {
    val old = _ui.value.linkedChatId
    if (old != 0L && old != chat.id) fire(TdApi.CloseChat(old))
    prefs.edit().putLong("linked_id", chat.id).putString("linked_title", chat.title).apply()
    update { it.copy(linkedChatId = chat.id, linkedChatTitle = chat.title) }
    fire(TdApi.OpenChat(chat.id))
    loadRecent()
  }

  fun unlinkChat() {
    val old = _ui.value.linkedChatId
    if (old != 0L) fire(TdApi.CloseChat(old))
    prefs.edit().remove("linked_id").remove("linked_title").apply()
    update { it.copy(linkedChatId = 0L, linkedChatTitle = "") }
  }

  val isLinked: Boolean get() = _ui.value.stage == TgStage.READY && _ui.value.linkedChatId != 0L

  /** Show the last few messages of the linked chat (e.g. when a room opens). */
  fun loadRecent(count: Int = 15) {
    val chatId = _ui.value.linkedChatId
    if (chatId == 0L || _ui.value.stage != TgStage.READY) return
    scope.launch {
      // TDLib often returns only one message on the first call, so ask until we have enough.
      val got = ArrayList<TdApi.Message>()
      var from = 0L
      repeat(4) {
        if (got.size >= count) return@repeat
        val batch = (q(TdApi.GetChatHistory(chatId, from, 0, count, false)) as? TdApi.Messages)?.messages ?: return@repeat
        if (batch.isEmpty()) return@repeat
        got += batch
        from = batch.last().id
      }
      got.distinctBy { it.id }.sortedBy { it.id }.takeLast(count).forEach { deliver(it) }
    }
  }

  private suspend fun deliver(m: TdApi.Message) {
    if (!delivered.add(m.id)) return
    val (key, name) =
      when (val s = m.senderId) {
        is TdApi.MessageSenderUser -> {
          val n =
            userNames[s.userId]
              ?: (q(TdApi.GetUser(s.userId)) as? TdApi.User)?.let { u -> nameOf(u).also { userNames[u.id] = it } }
              ?: "Telegram user"
          ("tg:u" + s.userId) to n
        }
        is TdApi.MessageSenderChat -> ("tg:c" + s.chatId) to (chatTitles[s.chatId] ?: "Telegram")
        else -> "tg" to "Telegram"
      }
    val text = describe(m.content) ?: return
    onRoomMessage?.invoke(TgMessage(m.id, m.chatId, name, key, text, m.isOutgoing, m.date * 1000L))
  }

  private fun describe(c: TdApi.MessageContent): String? {
    fun cap(label: String, t: TdApi.FormattedText?): String = t?.text?.takeIf { it.isNotBlank() }?.let { "$label · $it" } ?: label
    return when (c) {
      is TdApi.MessageText -> c.text.text
      is TdApi.MessageAnimatedEmoji -> c.emoji
      is TdApi.MessagePhoto -> cap("📷 Photo", c.caption)
      is TdApi.MessageVideo -> cap("🎬 Video", c.caption)
      is TdApi.MessageAnimation -> cap("GIF", c.caption)
      is TdApi.MessageSticker -> (c.sticker.emoji.ifBlank { "🙂" }) + " Sticker"
      is TdApi.MessageVoiceNote -> "🎤 Voice message"
      is TdApi.MessageVideoNote -> "⭕ Video message"
      is TdApi.MessageDocument -> cap("📎 File", c.caption)
      is TdApi.MessageAudio -> cap("🎵 Audio", c.caption)
      is TdApi.MessageLocation -> "📍 Location"
      is TdApi.MessagePoll -> "📊 Poll"
      is TdApi.MessageContact -> "👤 Contact"
      is TdApi.MessageChatAddMembers, is TdApi.MessageChatJoinByLink, is TdApi.MessageChatDeleteMember,
      is TdApi.MessageChatChangeTitle, is TdApi.MessageChatChangePhoto, is TdApi.MessagePinMessage -> null
      else -> "Message"
    }
  }

  // ---------- sending ----------

  fun sendText(text: String): Boolean {
    val chatId = _ui.value.linkedChatId
    val t = text.trim()
    if (chatId == 0L || t.isBlank() || client == null) return false
    fire(TdApi.SendMessage(chatId, null, null, null, null, TdApi.InputMessageText(TdApi.FormattedText(t.take(4000), emptyArray()), null, true)))
    return true
  }
}
