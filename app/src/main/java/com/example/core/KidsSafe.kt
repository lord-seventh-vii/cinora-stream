package com.example.core

/** Kids lock's safe filter: hides videos whose title or description suggest grown-up content. */
object KidsSafe {
  private val words =
    listOf(
      "18+", "adult", "nsfw", "sexy", "sex", "nude", "naked", "hot scene", "kiss scene", "romance scene", "bikini", "lingerie",
      "uncensored", "explicit", "gore", "blood", "murder", "killing", "crime patrol", "horror", "scary", "ghost", "bhoot", "chudail",
      "drugs", "drunk", "alcohol", "daru", "sharab", "smoking", "cigarette", "weed", "gun fight", "shooting", "war footage",
      "prank gone wrong", "gaali", "abuse", "roast", "dirty", "double meaning", "a certificate", "web series hot", "ullu", "kooku"
    )
  private val pattern = Regex(words.joinToString("|") { "(?<![\\p{L}])" + Regex.escape(it) + "(?![\\p{L}])" }, RegexOption.IGNORE_CASE)

  fun unsafe(title: String, description: String? = null): Boolean =
    pattern.containsMatchIn(title) || (description != null && pattern.containsMatchIn(description.take(300)))
}
