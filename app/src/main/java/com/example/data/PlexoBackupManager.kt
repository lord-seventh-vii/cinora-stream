package com.example.data

import android.content.Context
import android.net.Uri
import com.example.plugins.InstalledPlugin
import com.example.ui.theme.AppearanceSettings
import com.example.ui.theme.CoverShapeStyle
import com.example.ui.theme.MiniPlayerProgressStyle
import com.example.ui.theme.MiniPlayerQuickAction
import com.example.ui.theme.MiniPlayerStyle
import com.example.ui.theme.PlayerBackdropStyle
import com.example.ui.theme.SurfaceStyle
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class SerializableAppearanceBackup(
  val darkTheme: Boolean = true,
  val autoPlayNext: Boolean = true,
  val wifiOnlyDownloads: Boolean = true,
  val sponsorBlockEnabled: Boolean = true
)

@Serializable
data class PlexoBackupPayload(
  val version: Int = 1,
  val exportedAtMs: Long = System.currentTimeMillis(),
  val appearance: SerializableAppearanceBackup = SerializableAppearanceBackup(),
  val plugins: List<InstalledPlugin> = emptyList(),
  val history: List<WatchHistoryEntity> = emptyList(),
  val favorites: List<FavoriteEntity> = emptyList(),
  val subscriptions: List<SubscriptionEntity> = emptyList(),
  val playlists: List<PlaylistEntity> = emptyList(),
  val playlistEntries: List<PlaylistEntryEntity> = emptyList(),
  val notes: List<VideoNoteEntity> = emptyList(),
  /** Everything the recommendation engine learned (Reco.exportJson), so a restore feels the same. */
  val recommendations: String = "",
  /** 1.1 Bloom settings (layout, groups, switches); PINs are never included. */
  val bloom: String = ""
)

object PlexoBackupManager {

  private val json = Json {
    ignoreUnknownKeys = true
    prettyPrint = true
    encodeDefaults = true
  }

  fun AppearanceSettings.toBackup(): SerializableAppearanceBackup =
    SerializableAppearanceBackup(
      darkTheme = themeMode != ThemeMode.LIGHT,
      autoPlayNext = autoPlayNext,
      wifiOnlyDownloads = wifiOnlyDownloads,
      sponsorBlockEnabled = sponsorBlockEnabled
    )

  fun SerializableAppearanceBackup.toAppearanceSettings(): AppearanceSettings =
    AppearanceSettings(
      themeMode = if (darkTheme) ThemeMode.DARK else ThemeMode.LIGHT,
      autoPlayNext = autoPlayNext,
      wifiOnlyDownloads = wifiOnlyDownloads,
      sponsorBlockEnabled = sponsorBlockEnabled
    )

  suspend fun writeBackupToUri(
    context: Context,
    uri: Uri,
    payload: PlexoBackupPayload
  ): Result<Unit> =
    withContext(Dispatchers.IO) {
      runCatching {
        val serialized = json.encodeToString(payload)
        context.contentResolver.openOutputStream(uri)?.use { out ->
          out.write(serialized.toByteArray(Charsets.UTF_8))
          out.flush()
        } ?: error("Could not open selected file for writing")
      }
    }

  suspend fun readBackupFromUri(
    context: Context,
    uri: Uri
  ): Result<PlexoBackupPayload> =
    withContext(Dispatchers.IO) {
      runCatching {
        val raw =
          context.contentResolver.openInputStream(uri)?.use { input ->
            input.bufferedReader(Charsets.UTF_8).readText()
          } ?: error("Could not open selected backup file")
        json.decodeFromString<PlexoBackupPayload>(raw)
      }
    }
}
