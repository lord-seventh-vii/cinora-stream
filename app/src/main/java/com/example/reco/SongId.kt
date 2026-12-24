package com.example.reco

/**
 * Tells when two videos are the same song (or the same video) uploaded again: re-uploads, lyrical
 * versions, "4K", "full song", other channels' copies, Hinglish spellings and Hindi script.
 *
 * A title is split into parts at "|", " - ", "–", "—", ":", "•" and "/". The first part with real
 * words is the song's name (the core); the rest is usually the artist, film or label.
 * Two titles are the same song when one's core is contained in the other title, and either the core
 * has two or more words or the titles also share another word (usually the artist).
 * Numbers that differ (Lecture 1 / Lecture 2, Episode 4 / 5) always mean different videos.
 * Pure Kotlin, so it can be checked without a phone.
 */
object SongId {
  data class Key(val core: Set<String>, val all: Set<String>, val nums: Set<String>, val parts: List<Set<String>>)

  private val noise = setOf(
    "official", "video", "videos", "audio", "lyrical", "lyrics", "lyric", "song", "songs", "full", "hd", "uhd", "hq", "4k", "8k", "1080p", "720p",
    "slowed", "reverb", "lofi", "remix", "cover", "8d", "sped", "status", "whatsapp", "new", "latest", "music", "ft", "feat", "featuring", "with",
    "visualizer", "unplugged", "version", "the", "and", "from", "film", "movie", "title", "track", "views", "million", "billion", "crore", "lakh",
    "trending", "viral", "hits", "superhit", "presents", "present", "present's", "presents:", "by",
    "of", "in", "on", "to", "for", "a", "an", "is", "mp3", "mp4", "karaoke", "instrumental", "reprise", "teaser", "promo", "clip", "edit", "short", "shorts",
    "ka", "ki", "ke", "se", "hai", "aur", "ft.", "vs", "x", "pt", "part"
  )

  private val splitter = Regex("\\s*(?:\\||｜|•|·|–|—|:|/|\\s-\\s|\\s-|-\\s)\\s*")
  private val brackets = Regex("[\\[(（{][^\\])）}]*[\\])）}]")
  private val numberRx = Regex("\\d+")
  private val wordRx = Regex("[^\\p{L}\\p{M}\\p{N}]+")

  private fun skeleton(word: String): String {
    if (word.any { it.code > 0x7F }) return word
    var w = word.lowercase()
      .replace("ph", "f").replace("kh", "k").replace("gh", "g").replace("bh", "b").replace("dh", "d").replace("th", "t")
      .replace("sh", "s").replace("ch", "c").replace("w", "v").replace("z", "j").replace("q", "k")
    w = w.filterNot { it in "aeiouyh" }
    val sb = StringBuilder()
    for (c in w) if (sb.isEmpty() || sb.last() != c) sb.append(c)
    return sb.toString().ifEmpty { word }
  }

  private fun words(part: String): List<String> =
    part.lowercase().split(wordRx).filter { it.length >= 2 && it !in noise && !it.any(Char::isDigit) }

  /** Numbers that tell episodes apart (not years, not quality like 4K or 1080p). */
  private fun numbers(title: String): Set<String> {
    val t = title.lowercase().replace(Regex("\\b(\\d{3,4}p|\\d+k|\\d+\\s*(million|billion|crore|lakh|m|b)\\b|\\d+\\s*views)"), " ")
    return numberRx.findAll(t).map { it.value.trimStart('0').ifEmpty { "0" } }
      .filter { n -> val v = n.toIntOrNull() ?: 0; !(v in 1950..2040) }
      .toSet()
  }

  fun key(title: String): Key {
    val noBrackets = title.replace(brackets, " ")
    val parts = noBrackets.split(splitter).map { words(it).map(::skeleton).toSet() }.filter { it.isNotEmpty() }
      .ifEmpty { listOf(words(title).map(::skeleton).toSet()).filter { it.isNotEmpty() } }
    val core = parts.firstOrNull().orEmpty()
    val all = parts.flatten().toSet()
    return Key(core, all, numbers(title), parts)
  }

  fun same(a: Key, b: Key): Boolean {
    if (a.core.isEmpty() || b.core.isEmpty()) return false
    if (a.nums.isNotEmpty() && b.nums.isNotEmpty() && a.nums != b.nums) return false
    // Nearly the same words overall (any kind of video).
    val inter = a.all.intersect(b.all).size
    val union = a.all.union(b.all).size
    if (union > 0 && inter >= 3 && inter.toFloat() / union >= 0.8f) return true
    // Every part of one title (song name, artist, film) is found in the other: the same song,
    // whatever the order ("Artist - Song" or "Song | Artist") and whatever extra parts the other has.
    fun covers(x: Key, y: Key): Boolean {
      if (x.parts.size == 1 && x.parts[0].size == 1) {
        // A one-word title ("Guzarish") must be a whole part of the other, not just one word in it.
        return y.parts.any { it == x.parts[0] }
      }
      return x.parts.all { px -> y.parts.any { py -> py.containsAll(px) } }
    }
    return covers(a, b) || covers(b, a)
  }

  fun same(a: String, b: String): Boolean = same(key(a), key(b))
}
