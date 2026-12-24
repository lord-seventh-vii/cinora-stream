package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PlexoDao {

  // Watch History & Continue Watching
  @Query("SELECT * FROM watch_history ORDER BY updatedAtMs DESC")
  fun observeHistory(): Flow<List<WatchHistoryEntity>>

  @Query("SELECT * FROM watch_history WHERE mediaId = :mediaId LIMIT 1")
  suspend fun getHistoryItem(mediaId: String): WatchHistoryEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertHistory(entity: WatchHistoryEntity)

  @Query("UPDATE watch_history SET isFinished = :finished WHERE mediaId = :mediaId")
  suspend fun setHistoryFinished(mediaId: String, finished: Boolean)

  @Query("DELETE FROM watch_history WHERE mediaId = :mediaId")
  suspend fun deleteHistoryItem(mediaId: String)

  @Query("DELETE FROM watch_history")
  suspend fun clearHistory()

  // Favorites
  @Query("SELECT * FROM favorites ORDER BY addedAtMs DESC")
  fun observeFavorites(): Flow<List<FavoriteEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertFavorite(entity: FavoriteEntity)

  @Query("DELETE FROM favorites WHERE mediaId = :mediaId")
  suspend fun deleteFavorite(mediaId: String)

  // Subscriptions
  @Query("SELECT * FROM subscriptions ORDER BY subscribedAtMs DESC")
  fun observeSubscriptions(): Flow<List<SubscriptionEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSubscription(entity: SubscriptionEntity)

  @Query("DELETE FROM subscriptions WHERE creatorKey = :creatorKey")
  suspend fun deleteSubscription(creatorKey: String)

  // Playlists
  @Query("SELECT * FROM playlists ORDER BY isSmart DESC, createdAtMs DESC")
  fun observePlaylists(): Flow<List<PlaylistEntity>>

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertPlaylistIgnore(entity: PlaylistEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertPlaylist(entity: PlaylistEntity)

  @Query("DELETE FROM playlists WHERE id = :playlistId AND isSmart = 0")
  suspend fun deletePlaylist(playlistId: String)

  /** Removes the old automatic smart playlists (no longer used from 1.2). */
  @Query("DELETE FROM playlists WHERE isSmart = 1")
  suspend fun deleteSmartPlaylists()

  @Query("SELECT * FROM playlist_entries ORDER BY sortOrder ASC, addedAtMs DESC")
  fun observeAllPlaylistEntries(): Flow<List<PlaylistEntryEntity>>

  @Query("SELECT * FROM playlist_entries WHERE playlistId = :playlistId ORDER BY sortOrder ASC, addedAtMs DESC")
  suspend fun getPlaylistEntries(playlistId: String): List<PlaylistEntryEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertPlaylistEntry(entry: PlaylistEntryEntity)

  @Query("DELETE FROM playlist_entries WHERE rowId = :rowId")
  suspend fun deletePlaylistEntry(rowId: Long)

  @Query("UPDATE playlist_entries SET sortOrder = :order WHERE rowId = :rowId")
  suspend fun setPlaylistEntryOrder(rowId: Long, order: Int)

  // Video Notes
  @Query("SELECT * FROM video_notes ORDER BY createdAtMs DESC")
  fun observeAllNotes(): Flow<List<VideoNoteEntity>>

  @Query("SELECT * FROM video_notes WHERE mediaId = :mediaId ORDER BY timestampMs ASC")
  fun observeNotesForMedia(mediaId: String): Flow<List<VideoNoteEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertNote(note: VideoNoteEntity)

  @Query("DELETE FROM video_notes WHERE id = :noteId")
  suspend fun deleteNote(noteId: Long)

  // Downloads
  @Query("SELECT * FROM downloads ORDER BY priorityOrder ASC, createdAtMs DESC")
  fun observeDownloads(): Flow<List<DownloadEntity>>

  @Query("SELECT * FROM downloads WHERE status IN ('QUEUED', 'PAUSED_WIFI') ORDER BY priorityOrder ASC, createdAtMs ASC LIMIT 1")
  suspend fun getNextPendingDownload(): DownloadEntity?

  /** Downloads cut off when the app was closed go back in the queue. */
  @Query("UPDATE downloads SET status = 'QUEUED' WHERE status IN ('DOWNLOADING', 'JOINING')")
  suspend fun requeueInterruptedDownloads()

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertDownload(entity: DownloadEntity)

  @Query("UPDATE downloads SET status = :status, progressPercent = :progress, localFilePath = :localPath WHERE mediaId = :mediaId")
  suspend fun updateDownloadState(mediaId: String, status: String, progress: Int, localPath: String?)

  @Query("UPDATE downloads SET priorityOrder = :priority WHERE mediaId = :mediaId")
  suspend fun updateDownloadPriority(mediaId: String, priority: Int)

  @Query("UPDATE downloads SET isFinished = :finished WHERE mediaId = :mediaId")
  suspend fun setDownloadFinished(mediaId: String, finished: Boolean)

  @Query("DELETE FROM downloads WHERE mediaId = :mediaId")
  suspend fun deleteDownload(mediaId: String)

  @Query("SELECT * FROM downloads WHERE status IN ('QUEUED', 'PAUSED_WIFI') ORDER BY priorityOrder ASC, createdAtMs ASC")
  suspend fun getPendingDownloads(): List<DownloadEntity>

  @Query("SELECT * FROM downloads WHERE mediaId = :mediaId LIMIT 1")
  suspend fun getDownload(mediaId: String): DownloadEntity?

  @Query("SELECT * FROM downloads")
  suspend fun getAllDownloads(): List<DownloadEntity>

  @Query("UPDATE downloads SET status = :status, progressPercent = :progress, downloadedBytes = :done, totalBytes = :total WHERE mediaId = :mediaId")
  suspend fun updateDownloadProgress(mediaId: String, status: String, progress: Int, done: Long, total: Long)

  /** Progress only: never changes the status, so a Pause or Stop tapped meanwhile is kept. */
  @Query("UPDATE downloads SET progressPercent = :progress, downloadedBytes = :done, totalBytes = :total WHERE mediaId = :mediaId AND status IN ('DOWNLOADING', 'JOINING')")
  suspend fun updateDownloadBytes(mediaId: String, progress: Int, done: Long, total: Long)

  @Query("UPDATE downloads SET status = 'JOINING', progressPercent = 0 WHERE mediaId = :mediaId AND status = 'DOWNLOADING'")
  suspend fun markJoining(mediaId: String)

  @Query("UPDATE downloads SET status = :status, errorMessage = :error WHERE mediaId = :mediaId")
  suspend fun setDownloadStatus(mediaId: String, status: String, error: String?)

  @Query("UPDATE downloads SET status = 'COMPLETED', progressPercent = 100, localFilePath = :path, errorMessage = NULL WHERE mediaId = :mediaId")
  suspend fun markDownloadDone(mediaId: String, path: String)

  @Query("UPDATE downloads SET remoteUrl = :url, audioRemoteUrl = :audioUrl, headersJson = :headersJson WHERE mediaId = :mediaId")
  suspend fun updateDownloadSource(mediaId: String, url: String, audioUrl: String?, headersJson: String?)

  @Query("UPDATE downloads SET exportedPath = :path WHERE mediaId = :mediaId")
  suspend fun setDownloadExported(mediaId: String, path: String)

  @Query("UPDATE downloads SET status = 'PAUSED' WHERE status IN ('QUEUED', 'DOWNLOADING', 'JOINING', 'PAUSED_WIFI')")
  suspend fun pauseAllDownloads()

  @Query("UPDATE downloads SET status = 'QUEUED' WHERE status IN ('PAUSED', 'FAILED', 'STOPPED')")
  suspend fun resumeAllDownloads()

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAllHistory(items: List<WatchHistoryEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAllFavorites(items: List<FavoriteEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAllSubscriptions(items: List<SubscriptionEntity>)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertAllPlaylists(items: List<PlaylistEntity>)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertAllPlaylistEntries(items: List<PlaylistEntryEntity>)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertAllNotes(items: List<VideoNoteEntity>)
}
