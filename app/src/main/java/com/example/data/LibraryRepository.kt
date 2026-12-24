package com.example.data

import com.example.player.MediaKind
import com.example.player.PlexoMediaItem
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class LibraryRepository(private val dao: PlexoDao) {

  val history: Flow<List<WatchHistoryEntity>> = dao.observeHistory()
  val favorites: Flow<List<FavoriteEntity>> = dao.observeFavorites()
  val subscriptions: Flow<List<SubscriptionEntity>> = dao.observeSubscriptions()
  val playlists: Flow<List<PlaylistEntity>> = dao.observePlaylists()
  val allPlaylistEntries: Flow<List<PlaylistEntryEntity>> = dao.observeAllPlaylistEntries()
  val allNotes: Flow<List<VideoNoteEntity>> = dao.observeAllNotes()
  val downloads: Flow<List<DownloadEntity>> = dao.observeDownloads()

  /** The old automatic "Smart:" playlists are gone (1.2): removes any left from earlier versions. */
  suspend fun removeSmartPlaylists() {
    runCatching { dao.deleteSmartPlaylists() }
  }

  /** Imported watch history (from another app's backup); keeps newer entries already here. */
  suspend fun importHistory(list: List<WatchHistoryEntity>) {
    list.forEach { e ->
      val have = dao.getHistoryItem(e.mediaId)
      if (have == null || have.updatedAtMs < e.updatedAtMs) dao.upsertHistory(e)
    }
  }

  suspend fun recordPlaybackProgress(item: PlexoMediaItem, positionMs: Long, durationMs: Long) {
    // Incognito: nothing goes into history.
    if (com.example.core.Bloom.incognito.value) return
    val existing = dao.getHistoryItem(item.id)
    val effectiveDuration = if (durationMs > 0L) durationMs else item.durationMs
    val finished =
      (effectiveDuration > 10_000L && positionMs >= (effectiveDuration * 0.90).toLong()) ||
        (existing?.isFinished == true && positionMs < 3_000L)
    dao.upsertHistory(
      WatchHistoryEntity(
        mediaId = item.id,
        title = item.title,
        creator = item.creator,
        uri = item.uri,
        thumbnailPath = item.thumbnailPath,
        durationMs = effectiveDuration,
        lastPositionMs = positionMs,
        isFinished = finished,
        sourceLabel = item.sourceLabel,
        pluginId = item.pluginId,
        qualityLabel = item.qualityLabel,
        isLocalFile = item.isLocalFile,
        updatedAtMs = System.currentTimeMillis()
      )
    )
    if (finished) {
      dao.setDownloadFinished(item.id, true)
    }
  }

  suspend fun getSavedPositionMs(mediaId: String): Long {
    val item = dao.getHistoryItem(mediaId) ?: return 0L
    return if (item.isFinished) 0L else item.lastPositionMs
  }

  suspend fun toggleHistoryFinished(mediaId: String, finished: Boolean) {
    dao.setHistoryFinished(mediaId, finished)
  }

  suspend fun deleteHistoryItem(mediaId: String) = dao.deleteHistoryItem(mediaId)

  suspend fun clearHistory() = dao.clearHistory()

  suspend fun toggleFavorite(item: PlexoMediaItem, currentlyFavorite: Boolean) {
    if (currentlyFavorite) {
      dao.deleteFavorite(item.id)
    } else {
      dao.insertFavorite(
        FavoriteEntity(
          mediaId = item.id,
          title = item.title,
          creator = item.creator,
          uri = item.uri,
          thumbnailPath = item.thumbnailPath,
          durationMs = item.durationMs,
          sourceLabel = item.sourceLabel,
          pluginId = item.pluginId,
          qualityLabel = item.qualityLabel,
          isLocalFile = item.isLocalFile
        )
      )
    }
  }

  suspend fun toggleSubscription(creatorName: String, pluginId: String?, sourceLabel: String, currentlySubscribed: Boolean) {
    val key = creatorKey(creatorName, pluginId)
    if (currentlySubscribed) {
      dao.deleteSubscription(key)
    } else {
      dao.insertSubscription(
        SubscriptionEntity(
          creatorKey = key,
          creatorName = creatorName,
          pluginId = pluginId,
          sourceLabel = sourceLabel
        )
      )
    }
  }

  suspend fun createPlaylist(name: String) {
    val clean = name.trim()
    if (clean.isBlank()) return
    dao.insertPlaylist(
      PlaylistEntity(
        id = "pl_${UUID.randomUUID()}",
        name = clean,
        isSmart = false
      )
    )
  }

  suspend fun deletePlaylist(playlistId: String) = dao.deletePlaylist(playlistId)

  suspend fun addToPlaylist(playlistId: String, item: PlexoMediaItem) {
    val existing = dao.getPlaylistEntries(playlistId)
    dao.insertPlaylistEntry(
      PlaylistEntryEntity(
        playlistId = playlistId,
        mediaId = item.id,
        title = item.title,
        creator = item.creator,
        uri = item.uri,
        thumbnailPath = item.thumbnailPath,
        durationMs = item.durationMs,
        sourceLabel = item.sourceLabel,
        pluginId = item.pluginId,
        isLocalFile = item.isLocalFile,
        sortOrder = existing.size
      )
    )
  }

  suspend fun removeDuplicatesFromPlaylist(playlistId: String): Int {
    val entries = dao.getPlaylistEntries(playlistId)
    val seenKeys = mutableSetOf<String>()
    var removedCount = 0
    for (entry in entries) {
      val dedupeKey = "${entry.mediaId}|${entry.title.lowercase().trim()}"
      if (!seenKeys.add(dedupeKey)) {
        dao.deletePlaylistEntry(entry.rowId)
        removedCount++
      }
    }
    return removedCount
  }

  suspend fun removePlaylistEntry(rowId: Long) = dao.deletePlaylistEntry(rowId)

  /** Binge Buddy: puts a course playlist in lecture order (Lecture 1, 2, 3…). */
  suspend fun sortPlaylistByLecture(playlistId: String) {
    val entries = dao.getPlaylistEntries(playlistId).sortedBy { it.sortOrder }
    val ordered = com.example.study.LectureOrder.sort(entries) { it.title }
    ordered.forEachIndexed { i, e -> if (e.sortOrder != i) dao.setPlaylistEntryOrder(e.rowId, i) }
  }

  /** Saves a new order after the user drags videos around. */
  suspend fun reorderPlaylist(rowIds: List<Long>) {
    rowIds.forEachIndexed { i, id -> dao.setPlaylistEntryOrder(id, i) }
  }

  suspend fun addVideoNote(item: PlexoMediaItem, timestampMs: Long, text: String) {
    val clean = text.trim()
    if (clean.isBlank()) return
    dao.insertNote(
      VideoNoteEntity(
        mediaId = item.id,
        videoTitle = item.title,
        videoUri = item.uri,
        videoCreator = item.creator,
        timestampMs = timestampMs.coerceAtLeast(0L),
        noteText = clean
      )
    )
  }

  suspend fun deleteNote(noteId: Long) = dao.deleteNote(noteId)

  suspend fun toggleDownloadFinished(mediaId: String, finished: Boolean) {
    dao.setDownloadFinished(mediaId, finished)
  }

  suspend fun restoreBackupData(
    history: List<WatchHistoryEntity>,
    favorites: List<FavoriteEntity>,
    subscriptions: List<SubscriptionEntity>,
    playlists: List<PlaylistEntity>,
    playlistEntries: List<PlaylistEntryEntity>,
    notes: List<VideoNoteEntity>
  ) {
    if (history.isNotEmpty()) dao.insertAllHistory(history)
    if (favorites.isNotEmpty()) dao.insertAllFavorites(favorites)
    if (subscriptions.isNotEmpty()) dao.insertAllSubscriptions(subscriptions)
    playlists.filterNot { it.isSmart }.let { if (it.isNotEmpty()) dao.insertAllPlaylists(it) }
    if (playlistEntries.isNotEmpty()) dao.insertAllPlaylistEntries(playlistEntries)
    if (notes.isNotEmpty()) dao.insertAllNotes(notes)
    removeSmartPlaylists()
  }

  fun creatorKey(creatorName: String, pluginId: String?): String =
    "${pluginId ?: "local"}::${creatorName.lowercase().trim()}"
}

fun WatchHistoryEntity.toMediaItem(): PlexoMediaItem =
  PlexoMediaItem(
    id = mediaId,
    uri = uri,
    title = title,
    creator = creator,
    kind = MediaKind.VIDEO,
    durationMs = durationMs,
    thumbnailPath = thumbnailPath,
    isLocalFile = isLocalFile,
    sourceLabel = sourceLabel,
    qualityLabel = qualityLabel,
    pluginId = pluginId
  )

fun FavoriteEntity.toMediaItem(): PlexoMediaItem =
  PlexoMediaItem(
    id = mediaId,
    uri = uri,
    title = title,
    creator = creator,
    kind = MediaKind.VIDEO,
    durationMs = durationMs,
    thumbnailPath = thumbnailPath,
    isLocalFile = isLocalFile,
    sourceLabel = sourceLabel,
    qualityLabel = qualityLabel,
    pluginId = pluginId
  )

fun PlaylistEntryEntity.toMediaItem(): PlexoMediaItem =
  PlexoMediaItem(
    id = mediaId,
    uri = uri,
    title = title,
    creator = creator,
    kind = MediaKind.VIDEO,
    durationMs = durationMs,
    thumbnailPath = thumbnailPath,
    isLocalFile = isLocalFile,
    sourceLabel = sourceLabel,
    pluginId = pluginId
  )

fun DownloadEntity.toMediaItem(): PlexoMediaItem =
  PlexoMediaItem(
    id = mediaId,
    uri = localFilePath?.let { "file://$it" } ?: remoteUrl,
    title = title,
    creator = creator,
    kind = MediaKind.VIDEO,
    durationMs = durationMs,
    thumbnailPath = thumbnailPath,
    isLocalFile = localFilePath != null,
    sourceLabel = "Downloaded ($downloadMode)",
    qualityLabel = if (downloadMode == "AUDIO_ONLY") "Audio Track" else "Offline HD",
    pluginId = pluginId
  )
