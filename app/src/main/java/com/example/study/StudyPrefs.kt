package com.example.study

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** A course the student follows: new lectures in the playlist arrive in the Library by themselves. */
data class FollowedCourse(val name: String, val url: String, val channel: String, val autoDownload: Boolean, val knownIds: Set<String>)

/** The saved study filters, used by every study search until changed. */
data class StudyFilters(
  val country: String = "India",
  val klass: String = "Class 10",
  val board: String = "CBSE",
  val language: String = "Any",
  val exam: String = "NEET",
  val onlyTeaching: Boolean = true
)

/**
 * Everything Study mode remembers on the phone: the switch itself, filters, followed courses,
 * the exam date and the Clean board settings. Off by default. (✍️ notes use the app's own notes.)
 */
object StudyPrefs {
  private lateinit var sp: SharedPreferences

  private val _enabled = MutableStateFlow(false)
  val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
  private val _focus = MutableStateFlow(true)
  /** Focus mode: lectures opened from Study mode hide recommendations and comments. */
  val focus: StateFlow<Boolean> = _focus.asStateFlow()
  private val _filters = MutableStateFlow(StudyFilters())
  val filters: StateFlow<StudyFilters> = _filters.asStateFlow()
  private val _examDateMs = MutableStateFlow(0L)
  val examDateMs: StateFlow<Long> = _examDateMs.asStateFlow()
  private val _examLabel = MutableStateFlow("")
  val examLabel: StateFlow<String> = _examLabel.asStateFlow()
  private val _courses = MutableStateFlow<List<FollowedCourse>>(emptyList())
  val courses: StateFlow<List<FollowedCourse>> = _courses.asStateFlow()

  // Clean board
  private val _cleanBoard = MutableStateFlow(false)
  val cleanBoard: StateFlow<Boolean> = _cleanBoard.asStateFlow()
  private val _boardLook = MutableStateFlow("ghost")
  /** "ghost" (see-through teacher), "invisible" (teacher hidden) or "peek" (floating clean board). */
  val boardLook: StateFlow<String> = _boardLook.asStateFlow()
  private val _boardCatcher = MutableStateFlow(true)
  val boardCatcher: StateFlow<Boolean> = _boardCatcher.asStateFlow()

  private val _trackExam = MutableStateFlow(false)
  /** Syllabus tracker follows the exam (true) or the class (false): whichever tab was searched last. */
  val trackExam: StateFlow<Boolean> = _trackExam.asStateFlow()
  fun setTrackExam(v: Boolean) { _trackExam.value = v; if (::sp.isInitialized) sp.edit().putBoolean("track_exam", v).apply() }

  fun init(context: Context) {
    if (::sp.isInitialized) return
    sp = context.applicationContext.getSharedPreferences("study_mode", Context.MODE_PRIVATE)
    _enabled.value = sp.getBoolean("enabled", false)
    _focus.value = sp.getBoolean("focus", true)
    _trackExam.value = sp.getBoolean("track_exam", false)
    _examDateMs.value = sp.getLong("exam_date", 0L)
    _examLabel.value = sp.getString("exam_label", "").orEmpty()
    _cleanBoard.value = com.example.core.Features.CLEAN_BOARD && sp.getBoolean("clean_board", false)
    _boardLook.value = sp.getString("board_look", "ghost") ?: "ghost"
    _boardCatcher.value = sp.getBoolean("board_catcher", true)
    _filters.value =
      StudyFilters(
        country = sp.getString("f_country", "India") ?: "India",
        klass = sp.getString("f_class", "Class 10") ?: "Class 10",
        board = sp.getString("f_board", "CBSE") ?: "CBSE",
        language = sp.getString("f_lang", "Any") ?: "Any",
        exam = sp.getString("f_exam", "NEET") ?: "NEET",
        onlyTeaching = sp.getBoolean("f_only", true)
      )
    _courses.value = runCatching {
      val a = JSONArray(sp.getString("courses", "[]"))
      (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        val ids = o.optJSONArray("ids")
        FollowedCourse(o.getString("name"), o.getString("url"), o.optString("channel"), o.optBoolean("dl"),
          if (ids == null) emptySet() else (0 until ids.length()).map { ids.getString(it) }.toSet())
      }
    }.getOrDefault(emptyList())
  }

  fun setEnabled(v: Boolean) { _enabled.value = v; sp.edit().putBoolean("enabled", v).apply(); if (!v) setCleanBoard(false) }
  fun setFocus(v: Boolean) { _focus.value = v; sp.edit().putBoolean("focus", v).apply() }
  fun setCleanBoard(v0: Boolean) { val v = v0 && com.example.core.Features.CLEAN_BOARD; _cleanBoard.value = v; sp.edit().putBoolean("clean_board", v).apply() }
  fun setBoardLook(v: String) { _boardLook.value = v; sp.edit().putString("board_look", v).apply() }
  fun setBoardCatcher(v: Boolean) { _boardCatcher.value = v; sp.edit().putBoolean("board_catcher", v).apply() }
  fun setExamDate(ms: Long, label: String) {
    _examDateMs.value = ms; _examLabel.value = label
    sp.edit().putLong("exam_date", ms).putString("exam_label", label).apply()
  }

  fun setFilters(f: StudyFilters) {
    _filters.value = f
    sp.edit()
      .putString("f_country", f.country).putString("f_class", f.klass).putString("f_board", f.board)
      .putString("f_lang", f.language).putString("f_exam", f.exam).putBoolean("f_only", f.onlyTeaching)
      .apply()
  }

  fun follow(course: FollowedCourse) {
    _courses.value = _courses.value.filterNot { it.url == course.url } + course
    saveCourses()
  }

  fun unfollow(url: String) { _courses.value = _courses.value.filterNot { it.url == url }; saveCourses() }

  fun updateCourse(url: String, knownIds: Set<String>) {
    _courses.value = _courses.value.map { if (it.url == url) it.copy(knownIds = knownIds) else it }
    saveCourses()
  }

  private fun saveCourses() {
    val a = JSONArray()
    _courses.value.forEach { c ->
      a.put(JSONObject().put("name", c.name).put("url", c.url).put("channel", c.channel).put("dl", c.autoDownload).put("ids", JSONArray(c.knownIds.toList())))
    }
    sp.edit().putString("courses", a.toString()).apply()
  }

}
