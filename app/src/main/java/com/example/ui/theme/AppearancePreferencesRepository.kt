package com.example.ui.theme

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.appearanceDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "plexo_appearance")

/** Stores the dark/light switch and the behaviour switches (auto-play, Wi-Fi-only downloads, SponsorBlock). */
class AppearancePreferencesRepository(private val context: Context) {

  private object Keys {
    val DARK_THEME = booleanPreferencesKey("dark_theme")
    val THEME_STYLE = stringPreferencesKey("theme_style")
    val LAST_DARK_STYLE = stringPreferencesKey("last_dark_style")
    val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
    val WIFI_ONLY_DOWNLOADS = booleanPreferencesKey("wifi_only_downloads")
    val SPONSORBLOCK_ENABLED = booleanPreferencesKey("sponsorblock_enabled")
  }

  val settingsFlow: Flow<AppearanceSettings> =
    context.appearanceDataStore.data.map { prefs ->
      val style = prefs[Keys.THEME_STYLE] ?: if (prefs[Keys.DARK_THEME] ?: true) "dark" else "light"
      AppearanceSettings(
        themeMode =
          when (style) {
            "light" -> ThemeMode.LIGHT
            "black" -> ThemeMode.TRUE_BLACK
            else -> ThemeMode.DARK
          },
        flatLook = style == "flat" || style == "black",
        themeStyle = style,
        autoPlayNext = prefs[Keys.AUTO_PLAY_NEXT] ?: false,
        wifiOnlyDownloads = prefs[Keys.WIFI_ONLY_DOWNLOADS] ?: true,
        sponsorBlockEnabled = prefs[Keys.SPONSORBLOCK_ENABLED] ?: true
      )
    }

  /** The moon / sun button: light, or back to whichever dark theme was used last. */
  suspend fun setDarkTheme(dark: Boolean) {
    context.appearanceDataStore.edit {
      it[Keys.DARK_THEME] = dark
      it[Keys.THEME_STYLE] = if (dark) it[Keys.LAST_DARK_STYLE] ?: "dark" else "light"
    }
  }

  /** Light, Dark, Flat dark or Pure black (AMOLED). */
  suspend fun setThemeStyle(style: String) {
    context.appearanceDataStore.edit {
      it[Keys.THEME_STYLE] = style
      it[Keys.DARK_THEME] = style != "light"
      if (style != "light") it[Keys.LAST_DARK_STYLE] = style
    }
  }

  suspend fun setAutoPlayNext(enabled: Boolean) {
    context.appearanceDataStore.edit { it[Keys.AUTO_PLAY_NEXT] = enabled }
  }

  suspend fun setWifiOnlyDownloads(enabled: Boolean) {
    context.appearanceDataStore.edit { it[Keys.WIFI_ONLY_DOWNLOADS] = enabled }
  }

  suspend fun setSponsorBlockEnabled(enabled: Boolean) {
    context.appearanceDataStore.edit { it[Keys.SPONSORBLOCK_ENABLED] = enabled }
  }

  suspend fun restoreSettings(settings: AppearanceSettings) {
    context.appearanceDataStore.edit { prefs ->
      prefs[Keys.DARK_THEME] = settings.themeMode != ThemeMode.LIGHT
      prefs[Keys.THEME_STYLE] = if (settings.themeMode == ThemeMode.LIGHT) "light" else settings.themeStyle.takeIf { it != "light" } ?: "dark"
      prefs[Keys.AUTO_PLAY_NEXT] = settings.autoPlayNext
      prefs[Keys.WIFI_ONLY_DOWNLOADS] = settings.wifiOnlyDownloads
      prefs[Keys.SPONSORBLOCK_ENABLED] = settings.sponsorBlockEnabled
    }
  }
}
