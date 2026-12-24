package com.example.study

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A country's school setup: its classes, boards and which syllabus book they follow. */
data class StudyCountry(
  val name: String,
  val code: String,
  val langs: List<String>,
  val classes: List<String>,
  val boards: List<String>,
  val syllabus: String
)

/** A competitive exam: its subjects, each with topic chips, and whether it needs current affairs. */
data class StudyExam(val name: String, val category: String, val currentAffairs: Boolean, val subjects: Map<String, List<String>>, val chips: List<String> = emptyList())

/** A free course source (NPTEL, Khan Academy…) and the channel names it publishes under. */
data class FreeSource(val name: String, val channels: List<String>, val levels: List<String>, val query: String, val note: String)

/** A teacher or coaching channel on the trusted list (matched by channel name). */
data class Educator(val name: String, val country: String, val tags: List<String>)

/**
 * Study mode's small built-in data (about 30 KB): countries, syllabus chapters, exams and the
 * trusted educator list. Loaded once from the app's assets; no server is needed.
 */
object StudyData {
  @Volatile private var loaded = false
  var countries: List<StudyCountry> = emptyList(); private set
  var exams: List<StudyExam> = emptyList(); private set
  var educators: List<Educator> = emptyList(); private set
  private var syllabus: JSONObject = JSONObject()
  var freeSources: List<FreeSource> = emptyList(); private set
  var freeSubjects: List<String> = emptyList(); private set
  var freeLevels: List<String> = emptyList(); private set

  /** Category chips for the full exam list. */
  val examChips = listOf("Group A", "Group B", "Group C", "Group D", "Central govt", "State govt", "PSU", "Private jobs", "Entrance", "Professional", "International")

  @Synchronized
  fun load(context: Context) {
    if (loaded) return
    // A newer copy fetched from GitHub (see refresh) is used when present.
    fun read(name: String): String {
      val f = java.io.File(context.filesDir, "study/$name")
      if (f.exists()) runCatching { f.readText().also { if (it.trimStart().startsWith("{") || it.trimStart().startsWith("[")) return it } }
      return context.assets.open("study/$name").bufferedReader().use { it.readText() }
    }
    runCatching {
      val c = JSONArray(read("countries.json"))
      countries = (0 until c.length()).map { i ->
        val o = c.getJSONObject(i)
        StudyCountry(
          name = o.getString("name"),
          code = o.getString("code"),
          langs = o.getJSONArray("langs").strings(),
          classes = o.getJSONArray("classes").strings(),
          boards = o.getJSONArray("boards").strings(),
          syllabus = o.getString("syllabus")
        )
      }
      syllabus = JSONObject(read("syllabus.json"))
      val e = JSONArray(read("exams.json"))
      exams = (0 until e.length()).map { i ->
        val o = e.getJSONObject(i)
        val subj = o.getJSONObject("subjects")
        StudyExam(
          name = o.getString("name"),
          category = o.getString("cat"),
          currentAffairs = o.optBoolean("ca"),
          subjects = subj.keys().asSequence().associateWith { subj.getJSONArray(it).strings() },
          chips = o.optJSONArray("chips")?.strings().orEmpty()
        )
      }
      val ed = JSONObject(read("educators.json")).getJSONArray("channels")
      educators = (0 until ed.length()).map { i ->
        val o = ed.getJSONObject(i)
        Educator(o.getString("name"), o.optString("country"), o.optJSONArray("tags")?.strings().orEmpty())
      }
      runCatching {
        val fc = JSONObject(read("free_courses.json"))
        freeLevels = fc.getJSONArray("levels").strings()
        freeSubjects = fc.getJSONArray("subjects").strings()
        val srcs = fc.getJSONArray("sources")
        freeSources = (0 until srcs.length()).map { i ->
          val o = srcs.getJSONObject(i)
          FreeSource(o.getString("name"), o.getJSONArray("channels").strings(), o.optJSONArray("levels")?.strings().orEmpty(), o.optString("query"), o.optString("note"))
        }
      }
      loaded = true
    }
  }

  /**
   * The exam and free-course lists live in a GitHub file too, so new exams and sources can be
   * added without an app update. Fetched at most once a week; the built-in copy is the fallback.
   */
  fun refresh(context: Context, client: okhttp3.OkHttpClient) {
    val sp = context.getSharedPreferences("study_mode", Context.MODE_PRIVATE)
    if (System.currentTimeMillis() - sp.getLong("lists_fetched", 0L) < 7 * 86_400_000L) return
    var changed = false
    listOf("exams.json", "free_courses.json").forEach { name ->
      runCatching {
        val req = okhttp3.Request.Builder().url("https://raw.githubusercontent.com/Lord-sixth-vi/Cinora/main/study/$name").build()
        client.newCall(req).execute().use { r ->
          val body = r.body?.string().orEmpty()
          if (r.isSuccessful && body.length > 200) {
            // Only keep it if it reads correctly.
            if (name == "exams.json") JSONArray(body) else JSONObject(body)
            val dir = java.io.File(context.filesDir, "study").apply { mkdirs() }
            java.io.File(dir, name).writeText(body)
            changed = true
          }
        }
      }
    }
    sp.edit().putLong("lists_fetched", System.currentTimeMillis()).apply()
    if (changed) { loaded = false; load(context) }
  }

  /** The free source a channel belongs to, if any. */
  fun freeSourceFor(channel: String): FreeSource? {
    val c = channel.trim().lowercase()
    if (c.isEmpty()) return null
    return freeSources.firstOrNull { s -> s.channels.any { n -> val l = n.lowercase(); c == l || (l.length >= 5 && c.startsWith(l)) } }
  }

  fun country(name: String?): StudyCountry = countries.firstOrNull { it.name == name } ?: countries.firstOrNull() ?: StudyCountry("India", "IN", listOf("en", "hi"), listOf("Class 10"), listOf("CBSE"), "india")

  fun exam(name: String?): StudyExam? = exams.firstOrNull { it.name == name }

  /**
   * Subjects and their chapters for a country, class and board. India uses NCERT chapters by class;
   * the UK picks GCSE or A-level by year; the US uses AP topics for the AP board; IB uses the IB list.
   */
  fun subjectsFor(country: StudyCountry, klass: String, board: String): Map<String, List<String>> {
    val book =
      when {
        board.equals("IB", true) -> syllabus.optJSONObject("ib")?.optJSONObject("IB")
        country.syllabus == "india" -> syllabus.optJSONObject("india")?.optJSONObject(klass.filter { it.isDigit() }.ifEmpty { "10" })
        country.syllabus == "uk" -> {
          val yr = klass.filter { it.isDigit() }.toIntOrNull() ?: 10
          val aLevel = board.contains("A-level", true) || board.contains("HSC", true) || yr >= 12 || klass.startsWith("JC") || klass.startsWith("SS 3")
          syllabus.optJSONObject("uk")?.optJSONObject(if (aLevel) "A-level" else "GCSE")
        }
        else -> syllabus.optJSONObject("us")?.optJSONObject(if (board.equals("AP", true)) "AP" else "School")
      } ?: return emptyMap()
    return book.keys().asSequence().associateWith { book.getJSONArray(it).strings() }
  }

  /** The trusted educator a channel name matches, if any. */
  fun educatorFor(channel: String): Educator? {
    val c = channel.trim().lowercase()
    if (c.isEmpty()) return null
    return educators.firstOrNull { e -> val n = e.name.lowercase(); c == n || (n.length >= 6 && c.startsWith(n)) }
  }

  private fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }
}
