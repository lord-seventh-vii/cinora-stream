package com.example.together

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One Together mode feature switch, shown in Settings → Together mode with an ⓘ. */
data class TogetherSwitch(val key: String, val group: String, val title: String, val sub: String, val info: String, val default: Boolean = true)

/**
 * Settings → Together mode. Every room feature has its own switch. A switched-off feature leaves
 * nothing behind: no button, chip or menu item. Nothing here affects normal watching; room
 * features only appear inside a Together room, and each room type shows only its own features.
 */
object TogetherPrefs {
  const val GENERAL = "⚙️ General"
  const val VOICE = "🎙️ Voice and chat"
  const val COUPLE = "💞 Couple"
  const val FRIENDS = "🎉 Friends"
  const val FAMILY = "👨‍👩‍👧 Family"

  val groups = listOf(GENERAL, VOICE, COUPLE, FRIENDS, FAMILY)

  val all =
    listOf(
      TogetherSwitch("wait", GENERAL, "Waits for everyone", "Pauses for all while one phone loads",
        "If someone's video is still loading, the video pauses on every phone and carries on together once they're ready."),
      TogetherSwitch("syncbar", GENERAL, "Live sync bar", "Shows that everyone is at the same moment",
        "A thin bar under the video: green when everyone is in sync, amber while a phone catches up, with who is here."),
      TogetherSwitch("wallpaper", GENERAL, "Room wallpaper", "The room's colours and floating shapes behind the page",
        "Each room type has its own soft background behind the player page. Turn off for a plain page."),
      TogetherSwitch("silent", GENERAL, "Silent reactions", "Small reactions, no shower or buzz",
        "Reactions show as one small emoji instead of a shower across the screen, and never vibrate.", default = false),
      TogetherSwitch("walkie", VOICE, "Walkie-talkie", "Hold to talk, let go to send",
        "Hold the 🎙️ button, speak, and let go: everyone in the room hears it straight away. Clips are encrypted like the chat and kept on the relay only for a few hours. The microphone is used only while you hold the button."),
      TogetherSwitch("duck", VOICE, "Lower video while talking", "Video gets quieter while a voice clip plays",
        "While someone's walkie-talkie clip plays, the video's sound drops so you can hear them, then comes back."),
      TogetherSwitch("voicenotes", VOICE, "Voice notes", "Send voice messages into the chat",
        "Hold 🎙️ in the chat to leave a voice message. It appears in the chat to play whenever you like, instead of playing at once."),
      TogetherSwitch("romantic", COUPLE, "Romantic look", "Pink-gold glow and floating hearts",
        "Couple rooms get a soft pink-gold look with little hearts drifting behind the page."),
      TogetherSwitch("thinking", COUPLE, "Thinking of you", "Tap to send a heart; their phone buzzes gently",
        "A heart button in the Couple room. Your partner's phone gives a gentle buzz and shows 💗 with your name."),
      TogetherSwitch("memory", COUPLE, "Memory lane", "Everything you've watched together, with dates",
        "A timeline of every video watched in your Couple rooms, kept only on your phone."),
      TogetherSwitch("firstwatch", COUPLE, "First watch badge", "A ⭐ on the first video you watched together",
        "The very first video in Memory lane gets a special star."),
      TogetherSwitch("goodnight", COUPLE, "Goodnight mode", "Shared sleep timer for both phones",
        "Pick 15, 30 or 60 minutes: the video stops on both phones at the same moment."),
      TogetherSwitch("ourlist", COUPLE, "Our list", "A shared watchlist for later",
        "Either of you adds a video; it shows on both phones in this room, kept between visits."),
      TogetherSwitch("lovenotes", COUPLE, "Love notes", "Leave a note at a scene for your partner",
        "Write a note at the current moment. When your partner reaches that moment, it pops up on their screen."),
      TogetherSwitch("hold", COUPLE, "Hold to connect", "Both press the screen and a heart fills up",
        "Press and hold the heart. When you're both holding at the same time, it fills up and both phones buzz."),
      TogetherSwitch("party", FRIENDS, "Party look", "Bold colours and big reaction bursts",
        "Friends rooms get bright colours and bigger reaction showers."),
      TogetherSwitch("vote", FRIENDS, "What next? vote", "Everyone votes on the next video",
        "Pick from the videos up next; votes show live, and the host plays the winner."),
      TogetherSwitch("remote", FRIENDS, "Pass the remote", "The host can hand control to someone else",
        "The host sees everyone in the room and can give them the remote. Only the person with the remote changes the video when \"Anyone can change\" is off."),
      TogetherSwitch("stats", FRIENDS, "Fun stats", "Who reacts the most",
        "A small reaction leaderboard for this room."),
      TogetherSwitch("groupqueue", FRIENDS, "Group queue", "Everyone adds videos; they play in turn",
        "Anyone adds the video they're on, or one from up next. When a video ends, the person with the remote plays the next one for everyone."),
      TogetherSwitch("streaks", FRIENDS, "Watch streaks 🔥", "Days in a row watched together",
        "Five minutes watched together with someone else in the room counts the day. Kept on this phone."),
      TogetherSwitch("kidsafe", FAMILY, "Kid-safe filter", "Hides unsuitable videos in Family rooms",
        "In Family rooms, videos whose titles look unsuitable for children are hidden from Up next and aren't played if someone sends one."),
      TogetherSwitch("simple", FAMILY, "Simple mode", "Big, easy buttons for parents and grandparents",
        "Family rooms show fewer, bigger buttons: play or pause for everyone, talk, and a few reactions."),
      TogetherSwitch("whatsapp", FAMILY, "WhatsApp invite", "Send the room code on WhatsApp in one tap",
        "A WhatsApp button that sends the room code and simple joining steps."),
      TogetherSwitch("qrjoin", FAMILY, "QR join", "Others scan a code to join, no typing",
        "Shows a QR code with the room's link. Scanning it with the phone's camera opens Cinora straight into the room (or the download page if it isn't installed)."),
      TogetherSwitch("movienight", FAMILY, "Movie night reminders", "A weekly reminder for everyone, e.g. Sunday 8 PM",
        "Pick a day and time; every phone in the room gets a notification 15 minutes before."),
      TogetherSwitch("lowdata", FAMILY, "Low-data mode", "Plays at 480p in Family rooms",
        "Keeps Family room videos at 480p or lower, for slow internet or small data plans.", default = false),
      TogetherSwitch("festival", FAMILY, "Festival themes", "Diwali, Eid, Christmas and Holi decorations",
        "Around festivals, Family rooms get matching decorations: diyas, a crescent moon, Christmas lights or Holi colours.")
    )

  private lateinit var sp: SharedPreferences
  private val _on = MutableStateFlow<Map<String, Boolean>>(all.associate { it.key to it.default })
  val on: StateFlow<Map<String, Boolean>> = _on.asStateFlow()

  fun init(context: Context) {
    if (::sp.isInitialized) return
    sp = context.applicationContext.getSharedPreferences("together_features", Context.MODE_PRIVATE)
    _on.value = all.associate { it.key to sp.getBoolean(it.key, it.default) }
  }

  fun isOn(key: String): Boolean = _on.value[key] ?: (all.firstOrNull { it.key == key }?.default ?: false)

  fun set(key: String, value: Boolean) {
    _on.value = _on.value + (key to value)
    if (::sp.isInitialized) sp.edit().putBoolean(key, value).apply()
  }
}

/** A video watched together, for Memory lane (kept only on this phone). */
data class TogetherMemory(val videoId: String, val title: String, val at: Long, val mode: String)

/** Memory lane store. */
object TogetherHistory {
  private lateinit var sp: SharedPreferences
  private val _items = MutableStateFlow<List<TogetherMemory>>(emptyList())
  val items: StateFlow<List<TogetherMemory>> = _items.asStateFlow()

  fun init(context: Context) {
    if (::sp.isInitialized) return
    sp = context.applicationContext.getSharedPreferences("together_history", Context.MODE_PRIVATE)
    _items.value = runCatching {
      val a = org.json.JSONArray(sp.getString("items", "[]"))
      (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        TogetherMemory(o.getString("vid"), o.optString("title"), o.optLong("at"), o.optString("mode"))
      }
    }.getOrDefault(emptyList())
  }

  fun clear() {
    if (!::sp.isInitialized) return
    _items.value = emptyList()
    sp.edit().remove("items").apply()
  }

  fun add(videoId: String, title: String, mode: String) {
    if (!::sp.isInitialized || videoId.isBlank()) return
    val last = _items.value.lastOrNull()
    if (last != null && last.videoId == videoId && System.currentTimeMillis() - last.at < 6 * 3600_000L) return
    _items.value = (_items.value + TogetherMemory(videoId, title, System.currentTimeMillis(), mode)).takeLast(500)
    val a = org.json.JSONArray()
    _items.value.forEach { a.put(org.json.JSONObject().put("vid", it.videoId).put("title", it.title).put("at", it.at).put("mode", it.mode)) }
    sp.edit().putString("items", a.toString()).apply()
  }
}
