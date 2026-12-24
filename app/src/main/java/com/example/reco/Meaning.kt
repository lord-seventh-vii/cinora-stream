package com.example.reco

import android.content.Context
import org.json.JSONObject

/** A topic the meaning model knows, with its words in English, Hindi and Hinglish. */
data class Concept(val id: String, val label: String, val emoji: String, val chip: Boolean, val terms: List<String>)

/**
 * Cinora's small on-phone meaning model. It turns a video's title, description, hashtags and
 * channel into topics, so that different words for the same thing count as one topic:
 * "recipe", "रेसिपी", "khana banane ka tarika" are all Cooking. Hinglish spellings are matched by
 * a spelling-proof skeleton ("gaana", "gana", "gaane" → the same), and new words are linked to
 * topics as you watch (a word that keeps showing up in Cricket videos becomes a Cricket word).
 */
object Meaning {
  @Volatile var concepts: List<Concept> = emptyList(); private set
  private val byId = HashMap<String, Concept>()
  /** Exact word → topics. */
  private val exact = HashMap<String, MutableSet<String>>()
  /** Spelling skeleton → topics (Hinglish spellings). */
  private val fuzzy = HashMap<String, MutableSet<String>>()

  private val stop =
    setOf(
      "the", "and", "for", "with", "this", "that", "you", "your", "are", "was", "from", "how", "what", "why", "new", "video",
      "official", "full", "part", "best", "top", "episode", "live", "hindi", "english", "shorts", "short", "viral", "trending",
      "ka", "ki", "ke", "ko", "se", "me", "mein", "hai", "hain", "aur", "kya", "kaise", "ye", "yeh", "wo", "woh", "bhi", "par",
      "का", "की", "के", "को", "से", "में", "है", "हैं", "और", "क्या", "कैसे", "यह", "वह", "भी", "पर", "एक"
    )

  @Synchronized
  fun load(context: Context) {
    if (concepts.isNotEmpty()) return
    val text = runCatching { context.assets.open("reco/meaning.json").bufferedReader().use { it.readText() } }.getOrNull() ?: return
    val arr = JSONObject(text).getJSONArray("concepts")
    val list = (0 until arr.length()).map { i ->
      val o = arr.getJSONObject(i)
      val t = o.getJSONArray("terms")
      Concept(o.getString("id"), o.getString("label"), o.optString("emoji"), o.optBoolean("chip"), (0 until t.length()).map { t.getString(it) })
    }
    list.forEach { c ->
      byId[c.id] = c
      c.terms.forEach { w ->
        exact.getOrPut(w) { HashSet() }.add(c.id)
        val sk = skeleton(w)
        if (sk.length >= 3 && w.length >= 4) fuzzy.getOrPut(sk) { HashSet() }.add(c.id)
      }
    }
    concepts = list
  }

  fun concept(id: String): Concept? = byId[id]

  /** Words of a text: letters and digits in any script, lower case, without filler words. */
  fun words(text: String): List<String> =
    text.lowercase()
      .split(Regex("[^\\p{L}\\p{M}\\p{N}#]+"))
      .map { it.trim('#') }
      .filter { it.length >= 2 && it !in stop && !it.all(Char::isDigit) }

  /** Hashtags written in a text (#cricket → cricket). */
  fun hashtags(text: String): List<String> = Regex("#([\\p{L}\\p{M}\\p{N}_]{2,})").findAll(text.lowercase()).map { it.groupValues[1] }.toList()

  /**
   * A spelling-proof skeleton for Roman-script Hindi: lower case, vowels and doubled letters
   * dropped, common sound swaps joined ("kh"/"k", "ph"/"f", "w"/"v", "z"/"j").
   */
  fun skeleton(word: String): String {
    if (word.any { it.code > 0x7F }) return word
    var w = word.lowercase()
      .replace("ph", "f").replace("kh", "k").replace("gh", "g").replace("bh", "b").replace("dh", "d").replace("th", "t")
      .replace("sh", "s").replace("ch", "c").replace("w", "v").replace("z", "j").replace("q", "k")
    w = w.filterNot { it in "aeiouyh" }
    val sb = StringBuilder()
    for (c in w) if (sb.isEmpty() || sb.last() != c) sb.append(c)
    return sb.toString()
  }

  /** Topics a single word means (exact, learned, then spelling-proof). */
  fun conceptsOf(word: String, learned: Map<String, Map<String, Float>> = emptyMap()): Set<String> {
    exact[word]?.let { return it }
    learned[word]?.filterValues { it >= 2f }?.keys?.takeIf { it.isNotEmpty() }?.let { return it }
    if (word.length >= 4) fuzzy[skeleton(word)]?.let { return it }
    return emptySet()
  }
}
