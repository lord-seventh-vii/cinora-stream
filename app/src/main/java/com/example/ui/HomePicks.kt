package com.example.ui

import kotlinx.coroutines.flow.MutableStateFlow

/** Home's "I've got … minutes" choice (0 = any length), shared by the screen and the view model. */
object HomePicks {
  val minutes = MutableStateFlow(0)

  /** Search words for each mood chip. Videos come from these searches, not from reordering the feed. */
  val moodQueries = mapOf(
    "Music" to listOf("new hindi songs", "new punjabi songs", "official music video", "romantic songs", "lofi songs"),
    "Chill" to listOf("lofi chill music", "relaxing nature video", "travel vlog", "calm evening music"),
    "Learn" to listOf("explained", "science explained", "history documentary", "how it works"),
    "Laugh" to listOf("comedy video", "funny videos", "stand up comedy", "comedy sketch"),
    "Long watch" to listOf("full documentary", "full movie", "podcast full episode", "long video")
  )

  /** What the chips ask for, in words ("music videos under 20 min"). */
  fun describe(mood: String?, minutes: Int): String {
    val what = when (mood) {
      null -> "videos"
      "Long watch" -> "long videos"
      else -> mood.lowercase() + " videos"
    }
    val len = when {
      minutes <= 0 -> ""
      minutes >= 60 -> " under 1 hour"
      else -> " under $minutes min"
    }
    return what + len
  }
}
