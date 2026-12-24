package com.example.study

/**
 * Binge Buddy: spots episodes of a series, cartoon, anime or lecture course from the title
 * ("Episode 7", "Ep 07", "S01E07", "Part 3", "भाग 3", "Lecture 5", "Lec-07", "Class 3",
 * "Day 12", "Chapter 4", "क्लास 5") and finds the show's name.
 */
object Series {
  data class Ep(val season: Int, val number: Int)

  private val seasonEp = Regex("""(?i)\bS(?:eason)?\s*0*(\d{1,2})\s*[-:. ]?\s*E(?:p(?:isode)?)?\s*0*(\d{1,4})\b""")
  private val single =
    Regex(
      """(?i)(?:\bepisode|\bepi|\bep|\bpart|\bpt|\blecture|\blect|\blec|\bclass|\bday|\bchapter|\bch|\blesson|\bsession|\bmodule|भाग|एपिसोड|क्लास|अध्याय|पाठ)\s*[-#:.]?\s*0*(\d{1,4})\b"""
    )
  private val lectureWords = Regex("""(?i)\b(lecture|lect|lec|class|chapter|lesson|session|module|day\s*\d|course|tutorial)\b|क्लास|अध्याय|पाठ""")

  /** "#03" (Muse, Ani-One…): a number right after #, never a hashtag word. */
  private val hashNum = Regex("""#\s?0*(\d{1,4})(?![\p{L}\d])""")
  /** "E03" on its own. */
  private val eNum = Regex("""(?i)\bE0*(\d{1,4})\b""")
  /** "- 03 -", "| 03 |", "… - 03" at the end. */
  private val sepNum = Regex("""(?:[-|–—:])\s*0*(\d{1,3})\s*(?=[-|–—\[(]|$)""")
  private val seasonWords = listOf(
    Regex("""(?i)\bseason\s*0*(\d{1,2})\b"""),
    Regex("""(?i)\b(\d{1,2})(?:st|nd|rd|th)\s+season\b"""),
    Regex("""(?i)\bS0*(\d{1,2})\b""")
  )

  private fun seasonOf(title: String): Int =
    seasonWords.firstNotNullOfOrNull { it.find(title)?.groupValues?.get(1)?.toIntOrNull() } ?: 1

  /** The match that holds the episode number (used to cut it out of the show name too). */
  private fun numberMatch(title: String): MatchResult? =
    single.find(title) ?: hashNum.find(title) ?: eNum.find(title) ?: sepNum.find(title)

  fun episodeOf(title: String): Ep? {
    seasonEp.find(title)?.let { m ->
      val s = m.groupValues[1].toIntOrNull() ?: 1
      val e = m.groupValues[2].toIntOrNull() ?: return null
      return Ep(s, e)
    }
    val m = numberMatch(title) ?: return null
    val n = m.groupValues[1].toIntOrNull() ?: return null
    if (n == 0 || n > 2000) return null
    return Ep(seasonOf(title), n)
  }

  /** A song or music video (never a series by itself). */
  private val songWords = Regex("""(?i)\b(song|songs|music video|lyrics?|lyrical|audio|jukebox|full video|remix|mashup|unplugged|cover|ringtone|गाना|गीत)\b""")
  fun looksLikeSong(title: String) = songWords.containsMatchIn(title)

  /** Words that say nothing about which show it is. */
  private val stop = setOf(
    "8k", "4k", "2k", "hd", "fhd", "uhd", "hdr", "1080p", "720p", "480p", "music", "video", "videos", "official", "song", "songs",
    "full", "hindi", "dub", "dubbed", "sub", "subbed", "english", "japanese", "tamil", "telugu", "lyrics", "lyrical", "audio",
    "new", "latest", "the", "a", "an", "of", "and", "in", "episode", "episodes", "ep", "part", "season", "anime", "series",
    "official", "trailer", "4k60", "60fps", "with", "eng", "esp", "ft", "feat"
  )

  fun isLecture(title: String) = lectureWords.containsMatchIn(title)

  /** The show's name: the title without the episode part and anything after a separator. */
  fun showName(title: String): String {
    var t = title
    val m = seasonEp.find(t) ?: numberMatch(t)
    if (m != null) {
      val before = t.substring(0, m.range.first).trim()
      val after = t.substring(m.range.last + 1).trim()
      t = if (before.length >= 3) before else after
    }
    t = t.replace(Regex("""(?i)\bseason\s*\d{1,2}\b|\b\d{1,2}(?:st|nd|rd|th)\s+season\b"""), " ")
      .replace(Regex("""[|｜•·]+.*$"""), " ")
      .replace(Regex("""\(.*?\)|\[.*?]"""), " ")
      .replace(Regex("""(?i)\b(full|hd|4k|1080p|720p|official|new|latest|hindi|english|dubbed|subbed)\b"""), " ")
      .replace(Regex("""[-–—:,#]+\s*$"""), " ")
      .replace(Regex("""^\s*[-–—:,#]+"""), " ")
      .replace(Regex("""\s+"""), " ")
      .trim()
    return t.ifBlank { title.take(40) }
  }

  /** The words that name the show (generic ones like "8K", "Music", "Hindi Dub" left out). */
  fun words(s: String) = s.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.length >= 2 && it !in stop && it.toIntOrNull() == null }.toSet()

  /** Two titles belong to the same show. */
  fun sameShow(a: String, b: String): Boolean {
    val x = words(showName(a)); val y = words(showName(b))
    if (x.isEmpty() || y.isEmpty()) return false
    val common = x.intersect(y).size
    return common.toFloat() / minOf(x.size, y.size) >= 0.6f
  }

  /** Episode numbers missing between the first and the last one, per season. */
  fun gaps(titles: List<String>): List<String> {
    val eps = titles.mapNotNull { episodeOf(it) }
    return eps.groupBy { it.season }.flatMap { (s, list) ->
      val have = list.map { it.number }.toSet()
      val lo = have.minOrNull() ?: return@flatMap emptyList()
      val hi = have.maxOrNull() ?: return@flatMap emptyList()
      if (hi - lo > 300) return@flatMap emptyList()
      (lo..hi).filter { it !in have }.map { if (eps.any { e -> e.season != 1 }) "S$s Ep $it" else "Ep $it" }
    }
  }
}
