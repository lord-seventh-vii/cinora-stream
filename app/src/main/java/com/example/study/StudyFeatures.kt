package com.example.study

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** One Study mode switch, shown in Settings → Experimental Lab → Study mode with an ⓘ. */
data class StudySwitch(val key: String, val group: String, val title: String, val sub: String, val info: String, val default: Boolean = true)

/**
 * Every Study mode feature has its own switch. They only matter while Study mode itself is on;
 * with the master switch off nothing here runs.
 */
object StudyFeatures {
  const val SEARCH = "🔍 Search"
  const val COURSES = "🍿 Courses"
  const val FOCUS = "⏱️ Focus"
  const val NOTES = "✍️ Notes and board"
  const val PROGRESS = "📈 Progress"
  const val TOGETHER = "👥 Together"
  val groups = listOf(SEARCH, COURSES, FOCUS, NOTES, PROGRESS, TOGETHER)

  /** Keys handled by StudyPrefs' own switches (Focus mode, Clean board, Board catcher). */
  val builtIn = setOf("focus", "cleanboard", "catcher")

  val all get() = allSwitches.filter { com.example.core.Features.CLEAN_BOARD || it.key != "flashcards" }

  private val allSwitches =
    listOf(
      StudySwitch("school", SEARCH, "School tab", "Lectures by country, class, board and chapter",
        "The School tab finds lectures for your class and board, with chapter chips from the syllabus."),
      StudySwitch("competitive", SEARCH, "Competitive exams tab", "Over 150 exams with subjects and topics",
        "Find lectures, PYQs, mock test analysis and strategy for government jobs, entrance tests, professional and international exams."),
      StudySwitch("free", SEARCH, "Free courses tab", "NPTEL, SWAYAM, Khan Academy, MIT and more",
        "Browse full free courses from universities and free coaching channels, by subject and level."),
      StudySwitch("langfilter", SEARCH, "Language filter", "Pick English, Hindi or Hinglish lectures",
        "Shows the language chips. Turn off to always search in any language."),
      StudySwitch("onlyteaching", SEARCH, "Only teaching", "Hides motivation, clickbait and vlogs",
        "Leaves out \"how I cleared\" stories, motivation talks and reaction videos from study results."),
      StudySwitch("latest", SEARCH, "Latest syllabus only", "Prefers lectures from the last 3 years",
        "Older lectures may follow an old syllabus. This pushes recent uploads up and very old ones down."),
      StudySwitch("fluff", SEARCH, "Skip the fluff", "Skips intros, self-promotion and \"like and subscribe\"",
        "Uses SponsorBlock's community markers to jump over intros, self-promotion and subscribe reminders in study lectures only."),
      StudySwitch("binge", COURSES, "Follow course (Binge Buddy)", "A whole course saved in order, new lectures added",
        "Follow puts the whole course in your Library as one series, sorted by lecture number. It resumes where you stopped, plays the next lecture by itself, and new lectures arrive in their right place."),
      StudySwitch("askdl", COURSES, "Ask about background download", "Asks once: Library only, or download too",
        "When you follow a course, Cinora asks once whether to keep it in the Library only or also download every lecture."),
      StudySwitch("offline", COURSES, "Offline study pack", "Download a whole course at the quality you pick",
        "Adds a Download course button to followed courses, with one quality for every lecture."),
      StudySwitch("audiorev", COURSES, "Audio revision", "Listen to a course with the screen off",
        "Adds a Listen button to followed courses: lectures play as audio only, good for revision on the go."),
      StudySwitch("pomodoro", FOCUS, "Pomodoro timer", "25 minutes study, 5 minutes break",
        "A timer in the 🎓 player button. When study time ends the lecture pauses for your break."),
      StudySwitch("locktabs", FOCUS, "Lock other tabs while studying", "Home and Shorts wait until the timer ends",
        "While a Pomodoro study block runs, Home, Shorts and Subscriptions stay locked so you don't drift away."),
      StudySwitch("examday", FOCUS, "Exam-day mode", "Revision and PYQs first in the last week",
        "In the 7 days before your exam date, results put quick revision and previous year questions first."),
      StudySwitch("distraction", FOCUS, "Distraction meter", "Counts how often you leave a lecture",
        "Counts each time you switch from a lecture to a non-study video, and shows today's count in My study."),
      StudySwitch("splitnotes", FOCUS, "Split-screen notes button", "Write notes under the lecture as it plays",
        "Adds a notes panel under the video. Each note saves the exact second of the lecture."),
      StudySwitch("tsnotes", NOTES, "Timestamp notes", "Save a note at this exact second",
        "Notes remember the second of the lecture. Tap one later in My study to jump back."),
      StudySwitch("doubt", NOTES, "Doubt marker", "Mark the moment you didn't understand",
        "One tap marks a doubt at this second. Doubts are listed separately in My study so you can ask or revisit."),
      StudySwitch("explain", NOTES, "Explain it differently", "Same topic from other teachers",
        "Finds lectures on the same topic by other teachers, for when one explanation doesn't click."),
      StudySwitch("flashcards", NOTES, "Flashcards from the board", "Revise caught boards as flashcards",
        "Turns the boards caught from a lecture into a flashcard deck: try to recall, then tap Got it or Again."),
      StudySwitch("dualsubs", NOTES, "Hindi + English subtitles", "Two subtitle lines at once",
        "Shows Hindi and English subtitles together under study lectures that have captions (auto-translated if needed)."),
      StudySwitch("tracker", PROGRESS, "Syllabus tracker", "Tick chapters; lectures tick them by themselves",
        "Every chapter of your class or exam with a tick. Finishing a lecture opened from a chapter ticks it for you."),
      StudySwitch("plan", PROGRESS, "Smart study plan", "Spreads the chapters left until your exam",
        "Divides the chapters you haven't ticked across the days left before your exam date."),
      StudySwitch("revision", PROGRESS, "Revision reminders", "Revisit lectures after 1, 7 and 30 days",
        "Finished lectures come back for revision after 1, 7 and 30 days, the spacing that helps memory most."),
      StudySwitch("streak", PROGRESS, "Streak and daily goal", "Study every day to keep the streak",
        "A daily study goal in minutes. Reaching it keeps your streak alive."),
      StudySwitch("timestats", PROGRESS, "Time stats", "Minutes studied each day",
        "How long you studied today and in the last 7 days, counted only while a study lecture plays."),
      StudySwitch("dailycard", PROGRESS, "Daily target card", "Today's chapters and revisions in one card",
        "A card at the top of My study with today's plan, revisions due and your goal."),
      StudySwitch("badges", PROGRESS, "Study badges", "Small rewards for steady work",
        "Badges for your first lecture, streaks, hours studied and finished subjects."),
      StudySwitch("weekly", PROGRESS, "Weekly report card", "Your week in numbers",
        "Minutes, lectures finished, chapters ticked and your best day over the last 7 days."),
      StudySwitch("countdown", PROGRESS, "Exam countdown", "Days left to your exam at the top",
        "Set your exam date to see the days left at the top of Study mode."),
      StudySwitch("studyroom", TOGETHER, "Study room", "Study with friends: shared Pomodoro and walkie-talkie",
        "Everyone watches their own lecture while a shared Pomodoro and the walkie-talkie keep you together. Needs Together mode switched on in Settings.")
    )

  private lateinit var sp: SharedPreferences
  private val _on = MutableStateFlow<Map<String, Boolean>>(all.associate { it.key to it.default })
  val on: StateFlow<Map<String, Boolean>> = _on.asStateFlow()

  fun init(context: Context) {
    if (::sp.isInitialized) return
    sp = context.applicationContext.getSharedPreferences("study_features", Context.MODE_PRIVATE)
    _on.value = all.associate { it.key to sp.getBoolean(it.key, it.default) }
  }

  /** True only when Study mode itself is on and this feature's switch is on. */
  fun isOn(key: String): Boolean = StudyPrefs.enabled.value && (_on.value[key] ?: false)

  fun set(key: String, value: Boolean) {
    _on.value = _on.value + (key to value)
    if (::sp.isInitialized) sp.edit().putBoolean(key, value).apply()
  }
}

/** A finished lecture, kept for revision reminders and the weekly report. */
data class DoneLecture(val id: String, val title: String, val tag: String, val at: Long, val revised: Int = 0)

/**
 * Study progress, all on the phone: minutes per day, finished lectures, ticked chapters,
 * revision dates, distractions and the daily goal.
 */
object StudyProgress {
  private lateinit var sp: SharedPreferences
  private val day = SimpleDateFormat("yyyy-MM-dd", Locale.US)

  private val _minutes = MutableStateFlow<Map<String, Int>>(emptyMap())
  /** Minutes studied per day ("yyyy-MM-dd"). */
  val minutes: StateFlow<Map<String, Int>> = _minutes.asStateFlow()
  private val _done = MutableStateFlow<List<DoneLecture>>(emptyList())
  val done: StateFlow<List<DoneLecture>> = _done.asStateFlow()
  private val _ticked = MutableStateFlow<Set<String>>(emptySet())
  /** Ticked chapters as "scope|subject|chapter" (scope = class or exam). */
  val ticked: StateFlow<Set<String>> = _ticked.asStateFlow()
  private val _tickedAt = MutableStateFlow<Map<String, Long>>(emptyMap())
  private val _goal = MutableStateFlow(60)
  val goal: StateFlow<Int> = _goal.asStateFlow()
  private val _distractions = MutableStateFlow<Map<String, Int>>(emptyMap())
  val distractions: StateFlow<Map<String, Int>> = _distractions.asStateFlow()

  fun init(context: Context) {
    if (::sp.isInitialized) return
    sp = context.applicationContext.getSharedPreferences("study_progress", Context.MODE_PRIVATE)
    _minutes.value = readIntMap("minutes")
    _distractions.value = readIntMap("distractions")
    _goal.value = sp.getInt("goal", 60)
    _ticked.value = sp.getStringSet("ticked", emptySet()).orEmpty().toSet()
    _tickedAt.value = runCatching { val o = JSONObject(sp.getString("ticked_at", "{}")!!); o.keys().asSequence().associateWith { o.getLong(it) } }.getOrDefault(emptyMap())
    _done.value = runCatching {
      val a = JSONArray(sp.getString("done", "[]"))
      (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        DoneLecture(o.getString("id"), o.optString("title"), o.optString("tag"), o.optLong("at"), o.optInt("rev"))
      }
    }.getOrDefault(emptyList())
  }

  private fun readIntMap(key: String): Map<String, Int> =
    runCatching { val o = JSONObject(sp.getString(key, "{}")!!); o.keys().asSequence().associateWith { o.getInt(it) } }.getOrDefault(emptyMap())

  private fun writeIntMap(key: String, m: Map<String, Int>) {
    val o = JSONObject(); m.entries.sortedBy { it.key }.takeLast(120).forEach { o.put(it.key, it.value) }
    sp.edit().putString(key, o.toString()).apply()
  }

  fun today(): String = day.format(Date())
  fun dayKey(offsetDays: Int): String = day.format(Date(System.currentTimeMillis() - offsetDays * 86_400_000L))

  fun addMinute() {
    if (!::sp.isInitialized) return
    val k = today()
    _minutes.value = _minutes.value + (k to ((_minutes.value[k] ?: 0) + 1))
    writeIntMap("minutes", _minutes.value)
  }

  fun addDistraction() {
    if (!::sp.isInitialized) return
    val k = today()
    _distractions.value = _distractions.value + (k to ((_distractions.value[k] ?: 0) + 1))
    writeIntMap("distractions", _distractions.value)
  }

  fun setGoal(min: Int) { _goal.value = min.coerceIn(10, 600); if (::sp.isInitialized) sp.edit().putInt("goal", _goal.value).apply() }

  /** A lecture was watched to the end (80%+). [tag] is "scope|subject|chapter" when known. */
  fun finished(id: String, title: String, tag: String) {
    if (!::sp.isInitialized || _done.value.any { it.id == id }) return
    _done.value = (_done.value + DoneLecture(id, title, tag, System.currentTimeMillis())).takeLast(800)
    saveDone()
    if (tag.count { it == '|' } == 2) tick(tag, true)
  }

  /** Mark a revision as done: it moves on to the next step (1 → 7 → 30 days). */
  fun revised(id: String) {
    _done.value = _done.value.map { if (it.id == id) it.copy(revised = it.revised + 1) else it }
    saveDone()
  }

  private fun saveDone() {
    val a = JSONArray()
    _done.value.forEach { a.put(JSONObject().put("id", it.id).put("title", it.title).put("tag", it.tag).put("at", it.at).put("rev", it.revised)) }
    sp.edit().putString("done", a.toString()).apply()
  }

  fun tick(key: String, on: Boolean) {
    if (!::sp.isInitialized) return
    _ticked.value = if (on) _ticked.value + key else _ticked.value - key
    _tickedAt.value = if (on) _tickedAt.value + (key to System.currentTimeMillis()) else _tickedAt.value - key
    val o = JSONObject(); _tickedAt.value.forEach { (k, v) -> o.put(k, v) }
    sp.edit().putStringSet("ticked", _ticked.value).putString("ticked_at", o.toString()).apply()
  }

  /** Lectures due for revision today: 1, 7 and 30 days after finishing. */
  fun dueRevisions(): List<DoneLecture> {
    val now = System.currentTimeMillis()
    val steps = listOf(1, 7, 30)
    return _done.value.filter { d -> d.revised < steps.size && now - d.at >= steps[d.revised] * 86_400_000L }
  }

  /** Days in a row (up to today) that reached the goal; today counts once it's reached. */
  fun streak(): Int {
    val g = _goal.value
    var n = 0
    var i = if ((_minutes.value[today()] ?: 0) >= g) 0 else 1
    while ((_minutes.value[dayKey(i)] ?: 0) >= g) { n++; i++ }
    return n
  }

  fun lastDays(n: Int): List<Pair<String, Int>> = (n - 1 downTo 0).map { dayKey(it) to (_minutes.value[dayKey(it)] ?: 0) }

  /** The weekly report: minutes, lectures, chapters ticked and the best day. */
  data class Week(val minutes: Int, val lectures: Int, val chapters: Int, val bestDay: String, val bestMinutes: Int)

  fun week(): Week {
    val since = System.currentTimeMillis() - 7 * 86_400_000L
    val days = lastDays(7)
    val best = days.maxByOrNull { it.second }
    val label = best?.first?.let { runCatching { SimpleDateFormat("EEEE", Locale.getDefault()).format(day.parse(it)!!) }.getOrNull() }.orEmpty()
    return Week(days.sumOf { it.second }, _done.value.count { it.at >= since }, _tickedAt.value.count { it.value >= since }, label, best?.second ?: 0)
  }

  /** Earned badges, as emoji and name. */
  fun badges(): List<Pair<String, String>> {
    val total = _minutes.value.values.sum()
    val s = streak()
    val out = mutableListOf<Pair<String, String>>()
    if (_done.value.isNotEmpty()) out += "🌱" to "First lecture"
    if (_done.value.size >= 10) out += "📗" to "10 lectures"
    if (_done.value.size >= 50) out += "📚" to "50 lectures"
    if (_done.value.size >= 200) out += "🏛️" to "200 lectures"
    if (s >= 3) out += "🔥" to "3-day streak"
    if (s >= 7) out += "⚡" to "7-day streak"
    if (s >= 30) out += "🏆" to "30-day streak"
    if (total >= 600) out += "⏳" to "10 hours"
    if (total >= 6000) out += "🧠" to "100 hours"
    if (_ticked.value.size >= 10) out += "✅" to "10 chapters ticked"
    if (_done.value.count { it.revised >= 3 } >= 5) out += "🔁" to "Revision pro"
    return out
  }

  /** Days until a date, from today (0 = today). */
  fun daysUntil(ms: Long): Int {
    val c = Calendar.getInstance(); c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
    return ((ms - c.timeInMillis) / 86_400_000L).toInt()
  }
}

/** The personal Pomodoro timer (🎓 button in the player). */
object StudyPomodoro {
  private val _endMs = MutableStateFlow(0L)
  val endMs: StateFlow<Long> = _endMs.asStateFlow()
  private val _phase = MutableStateFlow("")
  /** "study", "break" or "" (off). */
  val phase: StateFlow<String> = _phase.asStateFlow()

  fun start(phase: String, minutes: Int) {
    _phase.value = if (minutes <= 0) "" else phase
    _endMs.value = if (minutes <= 0) 0L else System.currentTimeMillis() + minutes * 60_000L
  }

  fun stop() = start("", 0)

  /** A study block is running right now (used by Lock other tabs). */
  fun studying(): Boolean = _phase.value == "study" && _endMs.value > System.currentTimeMillis()
}
