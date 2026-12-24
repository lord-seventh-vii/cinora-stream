package com.example.study

/**
 * Binge Buddy's lecture order: reads "Lecture 12", "Lec-3", "Part 4", "Chapter 2", "Day 5",
 * "L12", "Ep 3" or "#7" from titles. When most lectures carry a number they're sorted by it;
 * the rest keep the course's own order.
 */
object LectureOrder {
  private val pattern =
    Regex("""(?i)(?:\blecture|\blect?\b|\blec(?=\s*[-#:.]?\s*\d)|\bpart|\bchapter|\bch\b|\bday|\bepisode|\bep\b|\bsession|\bmodule|\bunit|\bvideo|#|\bl(?=\d))\s*[-#:.]?\s*(\d{1,3})(?:\s*[.\-]\s*(\d{1,2}))?""")

  fun numberOf(title: String): Double? {
    val m = pattern.find(title) ?: return null
    val a = m.groupValues[1].toIntOrNull() ?: return null
    val b = m.groupValues.getOrNull(2)?.toIntOrNull()
    return a + (b?.let { it / 100.0 } ?: 0.0)
  }

  fun <T> sort(items: List<T>, title: (T) -> String): List<T> {
    if (items.size < 2) return items
    val nums = items.map { numberOf(title(it)) }
    if (nums.count { it != null } < items.size / 2) return items
    // Items without a number stay right after the lecture before them.
    var last = 0.0
    val keys = nums.mapIndexed { i, n -> if (n != null) { last = n; n } else last + 0.001 * (i + 1) / items.size }
    return items.indices.sortedWith(compareBy({ keys[it] }, { it })).map { items[it] }
  }
}
