package com.example.core

/**
 * Feature switches for Cinora Stream (focused multi-source streaming fork).
 * Add-ons/Sources are permanently enabled; Study/CleanBoard, BingeBuddy, Reco,
 * Equalizer, Together mode, Telegram/TDLib, and Smart Pause have been removed.
 */
object Features {
  const val EQUALIZER = false
  const val CASTING = true
  const val LYRICS = true
  const val SUBSCRIPTIONS = true

  const val LIBRARY = true
  const val SHORTS = true
  const val DOWNLOADS = true
  const val AMBIENCE = true
  const val MUSIC_MODES = false
  const val ADDONS = true
  const val TOGETHER = false
  const val TELEGRAM = false
  const val ANIME4K = false
  const val CLEAN_BOARD = false
}
