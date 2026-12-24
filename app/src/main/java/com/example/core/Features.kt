package com.example.core

/**
 * Release switches. Every finished feature is in the code, but a release only shows the groups
 * that have been announced. To ship the next update, flip that group to `true`, bump the version
 * in app/build.gradle.kts, and publish a release.
 *
 *   1.0 Aurora  – YouTube, Library and Downloads
 *   1.1 Bloom   – (Library moved into 1.0)
 *   1.2 Cascade – Shorts
 *   1.3 Drift   – (Downloads moved into 1.0)
 *   1.4 Echo    – Ambience
 *   1.5 Flare   – Music modes
 *   1.6 Glow    – Add-ons
 *   1.7 Halo    – Together
 *   1.8 Iris    – Telegram chat
 *   1.9 Jade    – Anime4K
 */
object Features {
  // 1.0 Aurora extras (each also has its own on/off switch in Settings)
  const val EQUALIZER = true
  const val CASTING = true
  const val LYRICS = true
  const val SUBSCRIPTIONS = true // Subs tab with the newest videos of channels you subscribe to

  const val LIBRARY = true // 1.0 Aurora: Library tab (history, saved, playlists), backup
  const val SHORTS = true // 1.2 Cascade
  const val DOWNLOADS = true // 1.0 Aurora: Downloads (built-in download engine)
  const val AMBIENCE = true // 1.3 Dopamine
  const val MUSIC_MODES = false // 1.5 Flare
  const val ADDONS = false // 1.6 Glow: Add-ons tab, store, installing from links
  const val TOGETHER = true // 1.0 Aurora (off until switched on in Settings → Together mode)
  const val TELEGRAM = false // 1.8 Iris
  const val ANIME4K = false // 1.9 Jade
  const val CLEAN_BOARD = true // 1.1 Bloom: Study mode's Clean board (better teacher removal), Board catcher and board flashcards
}
