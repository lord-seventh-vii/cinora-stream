package com.example.together

/**
 * Kid-safe filter for Family rooms: a simple on-phone check of the title. It's a safety net,
 * not a guarantee; YouTube doesn't tell apps which videos are for children.
 */
object KidSafe {
  private val words =
    listOf(
      "18+", "adult", "nsfw", "sexy", "hot girl", "bikini", "kiss scene", "romance scene", "bold scene", "uncensored",
      "horror", "scary", "gore", "blood", "murder", "killer", "crime scene", "violence", "fight compilation", "war footage",
      "drunk", "alcohol", "beer", "weed", "drugs", "smoking", "vape", "gambling", "casino", "betting",
      "abuse", "gaali", "double meaning", "item song", "explicit", "creepy", "jumpscare", "jump scare", "prank gone wrong"
    )

  fun ok(title: String?): Boolean {
    val t = title.orEmpty().lowercase()
    if (t.isBlank()) return true
    return words.none { w -> Regex("(^|[^a-z0-9])" + Regex.escape(w) + "($|[^a-z0-9])").containsMatchIn(t) }
  }
}
