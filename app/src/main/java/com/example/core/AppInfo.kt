package com.example.core

import com.example.BuildConfig

/** The app's name and addresses, kept in one place so a rename is a one-line change. */
object AppInfo {
  const val NAME = "Cinora Stream"
  val VERSION: String get() = BuildConfig.VERSION_NAME
  val CODENAME: String get() = BuildConfig.CODENAME
  val FULL_VERSION: String get() = "$VERSION $CODENAME"

  /** Public repo with the releases and landing page. The update checker reads it. */
  const val RELEASE_REPO = "Lord-sixth-vi/Cinora"
  const val RELEASE_PAGE = "https://github.com/$RELEASE_REPO"
  const val RELEASES_PAGE = "$RELEASE_PAGE/releases"
  const val ISSUES_NEW = "$RELEASE_PAGE/issues/new"

  /** Add-on store. */
  const val ADDONS_REPO = "Lord-sixth-vi/Plexo-addons"

  /** Developer's Telegram username (without @). Leave blank to hide the Telegram contact. */
  const val TELEGRAM_USERNAME = "Thelordsixth"

  data class Release(val version: String, val codename: String, val date: String, val notes: List<String>)

  /** Shown in Settings → About → What's new. Newest first. */
  val CHANGELOG =
    listOf(
      Release(
        "1.0", "Hyperstream", "2026",
        listOf(
          "Lean multi-source streaming fork of Cinora 1.3 (GPL-3.0)",
          "Source toggles in Settings drive the Home feed, search, and playback directly",
          "Source chips on Home to filter All or jump straight to any enabled site",
          "Upgraded plugin engine: related videos, comments, replies, subtitles, chapters, and channel/artist metadata for any supporting site",
          "Optional 18+ source category toggle in Settings (user-added plugins stay allowed)",
          "Removed Study/Clean Board, Binge Buddy, Reco, Equalizer, Together mode, Telegram/TDLib, and Smart Pause (zero Google Play Services)",
          "Kept Ambience, custom seek bars/sliders, Downloads, Library, Subscriptions, Shorts, SponsorBlock, Return YouTube Dislike, DeArrow, Dual Subtitles, PiP, and DLNA Cast"
        )
      ),
      Release(
        "1.3", "Dopamine", "2026",
        listOf(
          "Looks: new sliders, seek bars and scenes behind the player on one page, with a Random mix",
          "Binge Buddy: finds a whole series in order and downloads the next episode by itself",
          "All comments from YouTube, with replies, pinned comments and tappable times",
          "Smoother playback: Cinora keeps a trusted YouTube session and retries by itself when YouTube asks for a check",
          "Smart downloads: new videos from your channels, ready offline; downloads resume when the connection returns",
          "Smart pause (Experimental Lab): look away and the video waits",
          "Continue watching, tidier Settings and a better Subs tab"
        )
      ),
      Release(
        "1.2", "Cascade", "2026",
        listOf(
          "Your topics on Home: videos from topics you add now lead Home, and \"Only my topics\" shows nothing else",
          "Made for weak networks: videos start lower and get sharper as the signal improves; Home opens even offline",
          "Autoplay on Home: the video in the middle of the screen plays muted; tap it to keep watching",
          "Shorts tab",
          "No repeats: Home and Up next show each song once, not every re-upload",
          "Voice search, swipe cards and subtitle style"
        )
      ),
      Release(
        "1.1", "Bloom", "2026",
        listOf(
          "New recommendations made on your phone: interested and blocked topics, strength sliders, mood chips, profiles and \"Why am I seeing this?\"",
          "Settings reorganised, and colour themes for the whole app",
          "Home: big cards, list or grid; Continue watching; an \"I've got … minutes\" filter",
          "Library search, subscription groups and auto-clean for Watch later",
          "Binge Buddy keeps whole series and courses in order, with new episodes added by themselves",
          "Queue with drag to reorder, Radio mode, Clip and share, dual subtitles and Bedtime mode",
          "Incognito mode, App lock and Kids lock",
          "Import from NewPipe or Flow backups",
          "Together mode: Our list, Love notes, Hold to connect, Group queue, Watch streaks, QR join and Movie night",
          "Study mode: better Clean board and notes you can export",
          "Downloads join picture and sound much faster; Pause, Resume and Stop work properly",
          "Cinora Wrapped and a Continue watching home-screen widget",
          "Contact the developer on Telegram from About"
        )
      ),
      Release(
        "1.0", "Aurora", "2026",
        listOf(
          "First release: YouTube home feed, search, channels and a full video player",
          "Library: history, saved videos, playlists and backup",
          "Downloads with a fast built-in download engine, saved to your Gallery if you like",
          "Subs tab with the newest videos from the channels you follow",
          "Instant start, smooth playback and a cache of recently watched videos",
          "Seek previews, ambient fill for black bars, predictive back, Lite mode",
          "Return YouTube Dislike, DeArrow, lyrics, equalizer and break reminders",
          "Recommendations that learn on your phone: not interested, block channels and topics",
          "Search inside every channel tab, with Latest, Popular and Oldest",
          "Cast to smart TVs and Kodi on your Wi-Fi (DLNA)",
          "Proxy, YouTube language and region, play files from your phone",
          "Checks for updates by itself; crash reports stay on your phone; safe mode",
          "No tracking, no telemetry, no ads"
        )
      )
    )
}
