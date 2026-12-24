package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "watch_history")
data class WatchHistoryEntity(
  @PrimaryKey val mediaId: String,
  val title: String,
  val creator: String,
  val uri: String,
  val thumbnailPath: String?,
  val durationMs: Long,
  val lastPositionMs: Long,
  val isFinished: Boolean,
  val sourceLabel: String,
  val pluginId: String?,
  val qualityLabel: String,
  val isLocalFile: Boolean,
  val updatedAtMs: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "favorites")
data class FavoriteEntity(
  @PrimaryKey val mediaId: String,
  val title: String,
  val creator: String,
  val uri: String,
  val thumbnailPath: String?,
  val durationMs: Long,
  val sourceLabel: String,
  val pluginId: String?,
  val qualityLabel: String,
  val isLocalFile: Boolean,
  val addedAtMs: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
  @PrimaryKey val creatorKey: String,
  val creatorName: String,
  val pluginId: String?,
  val sourceLabel: String,
  val subscribedAtMs: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "playlists")
data class PlaylistEntity(
  @PrimaryKey val id: String,
  val name: String,
  val isSmart: Boolean = false,
  val smartRule: String? = null,
  val createdAtMs: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "playlist_entries")
data class PlaylistEntryEntity(
  @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
  val playlistId: String,
  val mediaId: String,
  val title: String,
  val creator: String,
  val uri: String,
  val thumbnailPath: String?,
  val durationMs: Long,
  val sourceLabel: String,
  val pluginId: String?,
  val isLocalFile: Boolean,
  val sortOrder: Int = 0,
  val addedAtMs: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "video_notes")
data class VideoNoteEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val mediaId: String,
  val videoTitle: String,
  val videoUri: String,
  val videoCreator: String,
  val timestampMs: Long,
  val noteText: String,
  val createdAtMs: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "downloads")
data class DownloadEntity(
  @PrimaryKey val mediaId: String,
  val title: String,
  val creator: String,
  val remoteUrl: String,
  val localFilePath: String?,
  val thumbnailPath: String?,
  val durationMs: Long,
  val sourceLabel: String,
  val pluginId: String?,
  val downloadMode: String = "VIDEO", // VIDEO or AUDIO_ONLY
  val status: String = "QUEUED", // QUEUED, DOWNLOADING, COMPLETED, PAUSED_WIFI, FAILED
  val progressPercent: Int = 0,
  val priorityOrder: Int = 0,
  val wifiOnly: Boolean = true,
  val isFinished: Boolean = false,
  val audioRemoteUrl: String? = null,
  val createdAtMs: Long = System.currentTimeMillis(),
  /** Series this episode belongs to (its page link, or its name), for grouping and one-tap export. */
  val seriesKey: String? = null,
  val seriesTitle: String? = null,
  @androidx.room.ColumnInfo(defaultValue = "0") val episodeNumber: Int = 0,
  @androidx.room.ColumnInfo(defaultValue = "0") val totalBytes: Long = 0L,
  @androidx.room.ColumnInfo(defaultValue = "0") val downloadedBytes: Long = 0L,
  /** Extra request headers the server needs, as JSON. */
  val headersJson: String? = null,
  /** The add-on's link for this video (jsplugin://…), used to fetch a fresh stream link. */
  val sourcePageUrl: String? = null,
  /** Wanted quality, e.g. "1080p". */
  val preferredQuality: String? = null,
  /** Where it was saved in the Gallery, once exported. */
  val exportedPath: String? = null,
  val errorMessage: String? = null
)
