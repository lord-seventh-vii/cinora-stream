package com.example.study

import com.example.player.MediaKind
import com.example.plugins.NewPipeYouTubeBridge
import com.example.plugins.PluginManifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A video with its study score and the badges shown on its card. */
data class ScoredVideo(val v: NewPipeYouTubeBridge.StudyVideo, val score: Int, val badges: List<String>)

/** A playlist (course) with its score and badges. */
data class ScoredPlaylist(val p: NewPipeYouTubeBridge.StudyPlaylist, val score: Int, val badges: List<String>)

/** One result group, e.g. "📚 Full courses". */
data class StudyGroup(val key: String, val title: String, val videos: List<ScoredVideo> = emptyList(), val playlists: List<ScoredPlaylist> = emptyList())

/** What the student asked for, from either tab. */
sealed class StudyAsk {
  /** School tab: subject plus a chapter (from a chip or typed), and an optional exam chip. */
  data class School(val subject: String, val chapter: String, val examChip: String?) : StudyAsk()
  /** Competitive tab: exam, subject and topic. */
  data class Competitive(val exam: String, val subject: String, val topic: String) : StudyAsk()
  /** Current affairs, newest first: "Daily", "Weekly" or "Monthly". */
  data class CurrentAffairs(val exam: String, val span: String) : StudyAsk()
  /** Free courses tab: subject and level, optionally one source (e.g. NPTEL). */
  data class FreeCourse(val subject: String, val level: String, val source: String?) : StudyAsk()
  /** Explain it differently: the same topic from other teachers. */
  data class Differently(val title: String, val excludeChannel: String) : StudyAsk()
}

/**
 * Study mode's search: builds a smart query behind the scenes, searches YouTube with the chosen
 * country's region and language, then scores every result on the phone (no extra servers) and
 * sorts them into groups. YouTube doesn't label class or teacher country, so clues are used:
 * class/chapter/board words, the trusted educator list, language and script, playlist size and length.
 */
object StudyEngine {

  private val noise =
    listOf("reaction", "react", "meme", "funny", "prank", "roast", "comedy", "#shorts", "shorts", "teacher vs student",
      "funny teacher", "vlog", "spoof", "parody", "status", "whatsapp")
  private val notTeaching =
    listOf("motivation", "motivational", "how i cleared", "how i cracked", "my story", "vlog", "day in the life", "day in my life",
      "result reaction", "emotional", "podcast", "life of a", "shocking", "you won't believe", "exposed")
  private val hinglishWords = setOf("kya", "hai", "kaise", "samjho", "padhai", "sabse", "aasan", "ekdum", "bilkul", "karo", "hoga", "wala", "bhi", "aur", "ke", "ki")

  suspend fun search(ask: StudyAsk, filters0: StudyFilters, manifest: PluginManifest, client: OkHttpClient): List<StudyGroup> =
    withContext(Dispatchers.IO) {
      val filters = filters0.copy(
        language = if (StudyFeatures.isOn("langfilter")) filters0.language else "Any",
        onlyTeaching = StudyFeatures.isOn("onlyteaching") && filters0.onlyTeaching
      )
      val country = StudyData.country(filters.country)
      val lang = when (filters.language) { "Hindi", "Hinglish" -> "hi"; else -> country.langs.firstOrNull() ?: "en" }
      val home = com.example.core.NetSettings.region.value
      NewPipeYouTubeBridge.withRegion(lang, country.code, home.language, home.country) {
        kotlinx.coroutines.runBlocking { run(ask, filters, country, manifest, client) }
      }
    }

  private suspend fun run(ask: StudyAsk, f: StudyFilters, country: StudyCountry, manifest: PluginManifest, client: OkHttpClient): List<StudyGroup> =
    coroutineScope {
      val langWord = when (f.language) { "Hindi" -> " in hindi"; "Hinglish" -> " hindi"; "English" -> " in english"; else -> "" }
      val examDay = StudyFeatures.isOn("examday") && StudyPrefs.examDateMs.value > 0 && StudyProgress.daysUntil(StudyPrefs.examDateMs.value) in 0..7
      val groups = when (ask) {
        is StudyAsk.School -> {
          val k = f.klass.lowercase()
          val board = f.board.takeIf { it != "Any" && it != "State board" }?.lowercase().orEmpty()
          val chip =
            when (ask.examChip) {
              "Board exam revision" -> " board exam important questions revision"
              "NCERT solutions" -> " ncert solutions exercise"
              "PYQs" -> " previous year questions"
              else -> ""
            }
          val base = "$k ${ask.subject} ${ask.chapter}".replace(Regex("\\s+"), " ").trim()
          val lectures = async { NewPipeYouTubeBridge.studyVideos("$base $board full chapter$chip$langWord", manifest, client, pages = 2) }
          val quick = async { NewPipeYouTubeBridge.studyVideos("$base one shot revision$chip$langWord", manifest, client, pages = 1) }
          val courses = async { NewPipeYouTubeBridge.studyPlaylists("$k ${ask.subject} $board full course$langWord", client) }
          val vids = (lectures.await() + quick.await()).distinctBy { it.item.id }
          val terms = Terms(f.klass, listOf(ask.subject, ask.chapter), f.board, country, f.language, f.onlyTeaching)
          val scored = vids.mapNotNull { scoreVideo(it, terms) }
          val pls = courses.await().mapNotNull { scorePlaylist(it, terms) }.sortedByDescending { it.score }
          val oneShot = scored.filter { isQuick(it) }
          val chapter = scored.filter { it !in oneShot && it.v.item.durationMs >= 10 * 60_000L }
          val longCourse = scored.filter { isFullCourseVideo(it) }
          listOf(
            StudyGroup("courses", "📚 Full courses", videos = longCourse.sortedByDescending { it.score }.take(6), playlists = pls.take(12)),
            StudyGroup("chapter", "🎯 Chapter lectures", videos = (chapter - longCourse.toSet()).sortedByDescending { it.score }.take(24)),
            StudyGroup("quick", "⚡ Quick revision / one-shots", videos = oneShot.sortedByDescending { it.score }.take(16))
          ).filter { it.videos.isNotEmpty() || it.playlists.isNotEmpty() }
        }
        is StudyAsk.Competitive -> {
          val e = ask.exam
          val t = "${ask.subject} ${ask.topic}".trim()
          val terms = Terms(null, listOf(e, ask.subject, ask.topic), null, country, f.language, f.onlyTeaching)
          val qs =
            listOf(
              "lecture" to "$e $t lecture$langWord",
              "pyq" to "$e ${ask.topic} pyq previous year questions solutions$langWord",
              "mock" to "$e mock test analysis$langWord",
              "strategy" to "$e ${ask.subject} preparation strategy toppers$langWord"
            ).map { (key, q) -> key to async { NewPipeYouTubeBridge.studyVideos(q, manifest, client, pages = if (key == "lecture") 2 else 1) } }
          val courses = async { NewPipeYouTubeBridge.studyPlaylists("$e ${ask.subject} full course$langWord", client) }
          val byKey = qs.associate { (k, d) -> k to d.await().mapNotNull { scoreVideo(it, terms) } }
          val all = byKey.values.flatten().distinctBy { it.v.item.id }
          fun has(s: ScoredVideo, words: List<String>) = words.any { s.v.item.title.lowercase().contains(it) }
          val pyq = all.filter { has(it, listOf("pyq", "previous year", "solved paper", "paper solution", "answer key", "solutions")) }
          val mock = all.filter { it !in pyq && has(it, listOf("mock", "analysis", "test series", "memory based")) }
          val strategy =
            all.filter { it !in pyq && it !in mock && has(it, listOf("strategy", "topper", "how to prepare", "roadmap", "booklist", "book list", "time table", "timetable", "plan")) }
              .filter { !f.onlyTeaching || !has(it, notTeaching) }
          val lectures = all.filter { it !in pyq && it !in mock && it !in strategy && it.v.item.durationMs >= 8 * 60_000L }
          listOf(
            StudyGroup("courses", "📚 Full courses", videos = all.filter { isFullCourseVideo(it) }.take(6), playlists = courses.await().mapNotNull { scorePlaylist(it, terms) }.sortedByDescending { it.score }.take(12)),
            StudyGroup("topic", "🎯 Topic lectures", videos = lectures.sortedByDescending { it.score }.take(24)),
            StudyGroup("pyq", "📝 PYQs and solutions", videos = pyq.sortedByDescending { it.score }.take(16)),
            StudyGroup("mock", "🧪 Mock test analysis", videos = mock.sortedByDescending { it.score }.take(12)),
            StudyGroup("strategy", "🧭 Strategy and toppers' talks", videos = strategy.sortedByDescending { it.score }.take(12))
          ).filter { it.videos.isNotEmpty() || it.playlists.isNotEmpty() }
        }
        is StudyAsk.CurrentAffairs -> {
          val now = Date()
          val day = SimpleDateFormat("d MMMM yyyy", Locale.ENGLISH).format(now)
          val month = SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(now)
          val q =
            when (ask.span) {
              "Daily" -> "${ask.exam} daily current affairs $day$langWord"
              "Weekly" -> "${ask.exam} weekly current affairs $month$langWord"
              else -> "${ask.exam} monthly current affairs $month$langWord"
            }
          val maxAge = when (ask.span) { "Daily" -> 3L; "Weekly" -> 16L; else -> 45L } * 24 * 3600_000L
          val terms = Terms(null, listOf("current affairs"), null, country, f.language, true)
          val vids =
            NewPipeYouTubeBridge.studyVideos(q, manifest, client, pages = 2)
              .mapNotNull { scoreVideo(it, terms) }
              .filter { it.v.uploadMs == 0L || System.currentTimeMillis() - it.v.uploadMs <= maxAge }
              // Newest first; videos without a known date go to the end.
              .sortedWith(compareByDescending<ScoredVideo> { it.v.uploadMs }.thenByDescending { it.score })
          listOf(StudyGroup("ca", "🗞️ ${ask.span} current affairs · newest first", videos = vids.take(30))).filter { it.videos.isNotEmpty() }
        }
        is StudyAsk.FreeCourse -> {
          val sources = StudyData.freeSources.filter { ask.source == null || it.name == ask.source }
            .filter { ask.source != null || it.levels.isEmpty() || ask.level in it.levels }
            .ifEmpty { StudyData.freeSources.filter { ask.source == null || it.name == ask.source } }
          val terms = Terms(null, listOf(ask.subject), null, country, f.language, false)
          val levelWord = when (ask.level) { "Beginner" -> " for beginners"; "School" -> " class"; "Advanced" -> " advanced"; else -> "" }
          val found =
            sources.take(8).map { src ->
              async { src to NewPipeYouTubeBridge.studyPlaylists("${src.query} ${ask.subject}$levelWord full course", client) }
            }.awaitAll()
          val pls =
            found.flatMap { (src, list) ->
              list.filter { p -> StudyData.freeSourceFor(p.channel)?.name == src.name }.mapNotNull { scorePlaylist(it, terms) }
                .map { it.copy(badges = (listOf(src.name) + it.badges).distinct().take(4), score = it.score + 6) }
            }.distinctBy { it.p.url }.sortedByDescending { it.score }
          // Also single long lectures from the same sources.
          val vids =
            NewPipeYouTubeBridge.studyVideos("${ask.subject}$levelWord full course lecture", manifest, client, pages = 1)
              .filter { StudyData.freeSourceFor(it.channel) != null }
              .mapNotNull { scoreVideo(it, terms) }
              .map { it.copy(badges = (listOfNotNull(StudyData.freeSourceFor(it.v.channel)?.name) + it.badges).distinct().take(4)) }
          listOf(
            StudyGroup("free", "🎓 Free courses · ${ask.subject} · ${ask.level}", playlists = pls.take(24)),
            StudyGroup("freev", "🎯 Full lectures", videos = vids.sortedByDescending { it.score }.take(12))
          ).filter { it.videos.isNotEmpty() || it.playlists.isNotEmpty() }
        }
        is StudyAsk.Differently -> {
          val core = ask.title.lowercase()
            .replace(Regex("\\[.*?\\]|\\(.*?\\)|#\\S+|\\|.*$"), " ")
            .replace(Regex("(?i)\\b(lecture|lec|part|chapter|ch|class|one shot|full|complete|in hindi|in english|hindi|english|by|sir|mam|ma'am|live|\\d+)\\b"), " ")
            .replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim().split(' ').take(7).joinToString(" ")
          val terms = Terms(null, core.split(' ').filter { it.length > 3 }.take(4), null, country, f.language, true)
          val vids = (NewPipeYouTubeBridge.studyVideos("$core explained$langWord", manifest, client, pages = 2) +
            NewPipeYouTubeBridge.studyVideos("$core concept easy$langWord", manifest, client, pages = 1))
            .distinctBy { it.item.id }
            .filter { !it.channel.equals(ask.excludeChannel, true) }
            .mapNotNull { scoreVideo(it, terms) }
            .groupBy { it.v.channel }.map { (_, l) -> l.maxByOrNull { it.score }!! } // one per teacher
          listOf(StudyGroup("diff", "🔁 The same topic, other teachers", videos = vids.sortedByDescending { it.score }.take(20))).filter { it.videos.isNotEmpty() }
        }
      }
      // Exam-day mode: revision and PYQs first in the last week before the exam.
      if (examDay) groups.sortedBy { g -> when (g.key) { "quick", "pyq" -> 0; "mock" -> 1; else -> 2 } } else groups
    }

  private data class Terms(
    val klass: String?,
    val words: List<String>,
    val board: String?,
    val country: StudyCountry,
    val language: String,
    val onlyTeaching: Boolean
  )

  /** Language from the title and description: Devanagari script, the word "hindi", or common Hinglish words. */
  fun languageOf(text: String): String {
    if (text.any { it in 'ऀ'..'ॿ' }) return "Hindi"
    val low = text.lowercase()
    if (Regex("\\bhinglish\\b").containsMatchIn(low)) return "Hinglish"
    val words = low.split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
    val hits = words.count { it in hinglishWords }
    if (Regex("\\bhindi\\b").containsMatchIn(low)) return if (hits >= 2) "Hinglish" else "Hindi"
    return if (hits >= 3) "Hinglish" else "English"
  }

  private fun classNumberIn(text: String): Int? {
    val m =
      Regex("(?:class|grade|std\\.?|standard|year|kaksha)\\s*(\\d{1,2})\\b|\\b(\\d{1,2})(?:st|nd|rd|th)\\b", RegexOption.IGNORE_CASE).find(text)
        ?: return null
    return (m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull()?.takeIf { it in 1..13 }
  }

  private fun scoreVideo(sv: NewPipeYouTubeBridge.StudyVideo, t: Terms): ScoredVideo? {
    val item = sv.item
    // Pushed out: Shorts and very short clips.
    if (item.kind == MediaKind.SHORT || (item.durationMs in 1..150_000L)) return null
    val title = item.title
    val text = (title + " " + sv.description).lowercase()
    if (noise.any { text.contains(it) }) return null
    if (t.onlyTeaching && notTeaching.any { title.lowercase().contains(it) }) return null
    var score = 0
    val badges = mutableListOf<String>()
    // Class
    val want = t.klass?.filter { it.isDigit() }?.toIntOrNull()
    val found = classNumberIn(title) ?: classNumberIn(sv.description)
    if (want != null) {
      if (found == want) { score += 4; badges += t.klass!! } else if (found != null) score -= 5
    } else if (found != null) badges += "Class $found"
    // Subject / chapter / topic words
    val wordHits =
      t.words.filter { it.isNotBlank() }.sumOf { w ->
        val parts = w.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length > 2 }
        if (parts.isEmpty()) 0 else if (text.contains(w.lowercase())) 5 else (parts.count { text.contains(it) } * 3) / parts.size
      }
    score += wordHits
    // Board
    t.board?.lowercase()?.takeIf { it != "any" && it.isNotBlank() }?.let { b ->
      if (text.contains(b) || (b == "cbse" && text.contains("ncert"))) score += 2
    }
    // Trusted educator; country of the channel from the list
    val edu = StudyData.educatorFor(sv.channel)
    if (edu != null) {
      score += 4
      badges += "Trusted"
      if (edu.country == t.country.code) score += 2
    }
    // Country clues from the syllabus words people use there
    if (t.country.code == "IN" && (text.contains("ncert") || text.contains("cbse") || text.contains("icse"))) score += 1
    if (t.country.code == "GB" && listOf("gcse", "aqa", "edexcel", "ocr", "a level", "a-level").any { text.contains(it) }) score += 2
    if (t.country.code == "US" && listOf("ap ", "sat", "common core").any { text.contains(it) }) score += 1
    // Language
    val lang = languageOf(title + " " + sv.description.take(200))
    when (t.language) {
      "Any" -> Unit
      "English" -> if (lang != "English") return null
      "Hindi" -> if (lang == "English") return null
      "Hinglish" -> if (lang == "English" && !text.contains("hindi")) return null
    }
    if (lang != "English") badges += lang
    // Real lecture length
    val min = item.durationMs / 60_000L
    when {
      min >= 120 -> { score += 2; badges += "${min / 60} h+" }
      min >= 15 -> score += 3
      min >= 6 -> score += 1
      min in 1..5 -> score -= 2
    }
    if (text.contains("one shot") || text.contains("oneshot")) badges += "One shot"
    // Latest syllabus only: recent uploads up, very old ones down.
    if (StudyFeatures.isOn("latest") && sv.uploadMs > 0) {
      val years = (System.currentTimeMillis() - sv.uploadMs) / (365L * 86_400_000L)
      when {
        years < 1 -> { score += 3; badges += "New" }
        years < 3 -> score += 1
        years >= 5 -> score -= 4
        else -> score -= 1
      }
    }
    return ScoredVideo(sv, score, badges.distinct().take(4))
  }

  private fun scorePlaylist(p: NewPipeYouTubeBridge.StudyPlaylist, t: Terms): ScoredPlaylist? {
    val text = (p.name + " " + p.channel).lowercase()
    if (noise.any { text.contains(it) }) return null
    if (p.count in 0..2) return null
    var score = 0
    val badges = mutableListOf<String>()
    val want = t.klass?.filter { it.isDigit() }?.toIntOrNull()
    val found = classNumberIn(p.name)
    if (want != null) { if (found == want) { score += 4; badges += t.klass!! } else if (found != null) score -= 5 }
    score += t.words.count { w -> w.isNotBlank() && w.lowercase().split(' ').any { it.length > 2 && text.contains(it) } } * 2
    if (listOf("full course", "complete", "all chapters", "full syllabus", "batch").any { text.contains(it) }) score += 2
    StudyData.educatorFor(p.channel)?.let { score += 4; badges += "Trusted" }
    val lang = languageOf(p.name)
    if (t.language == "English" && lang != "English") return null
    if (t.language == "Hindi" && lang == "English" && !text.contains("hindi")) score -= 2
    if (lang != "English") badges += lang
    if (p.count > 0) badges += "${p.count} videos"
    return ScoredPlaylist(p, score, badges.distinct().take(4))
  }

  private fun isQuick(s: ScoredVideo): Boolean {
    val t = s.v.item.title.lowercase()
    val min = s.v.item.durationMs / 60_000L
    return listOf("one shot", "oneshot", "revision", "in 10 minutes", "in 15 minutes", "quick", "mind map", "in one video", "full chapter in", "marathon", "crash course")
      .any { t.contains(it) } || min in 3..14
  }

  private fun isFullCourseVideo(s: ScoredVideo): Boolean {
    val t = s.v.item.title.lowercase()
    return s.v.item.durationMs >= 3 * 3600_000L && listOf("full course", "complete course", "full syllabus", "all chapters").any { t.contains(it) }
  }
}
