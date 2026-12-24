package com.example.ui.screens

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress

import androidx.compose.ui.input.pointer.pointerInput

import androidx.compose.ui.graphics.graphicsLayer

import androidx.compose.ui.zIndex

import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search

import androidx.compose.material.icons.rounded.DragHandle

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.DownloadEntity
import com.example.data.FavoriteEntity
import com.example.data.PlaylistEntity
import com.example.data.PlaylistEntryEntity
import com.example.data.VideoNoteEntity
import com.example.data.WatchHistoryEntity
import com.example.data.toMediaItem
import com.example.player.PlexoMediaItem
import com.example.player.formatDurationMs
import com.example.ui.components.ThumbImage
import com.example.ui.theme.PlexoSurfaceCard

private enum class LibTab(val label: String) {
  OVERVIEW("Overview"),
  HISTORY("History"),
  LIKED("Liked"),
  PLAYLISTS("Playlists"),
  DOWNLOADS("Downloads"),
  NOTES("Notes")
}

/** The Library: one calm overview with shelves, and a page for each kind of thing you keep. */
@Composable
fun LibraryHubScreen(
  history: List<WatchHistoryEntity>,
  favorites: List<FavoriteEntity>,
  playlists: List<PlaylistEntity>,
  allPlaylistEntries: List<PlaylistEntryEntity>,
  downloads: List<DownloadEntity>,
  notes: List<VideoNoteEntity>,
  wifiOnlyDownloads: Boolean,
  statusMessage: String?,
  resolveSmartPlaylistItems: (String?) -> List<PlexoMediaItem>,
  onPlayQueue: (List<PlexoMediaItem>, Int) -> Unit,
  onAddToQueue: (PlexoMediaItem) -> Unit,
  onResumeHistory: (WatchHistoryEntity) -> Unit,
  onToggleHistoryFinished: (String, Boolean) -> Unit,
  onDeleteHistoryItem: (String) -> Unit,
  onClearHistory: () -> Unit,
  onToggleFavorite: (PlexoMediaItem) -> Unit,
  onCreatePlaylist: (String) -> Unit,
  onDeletePlaylist: (String) -> Unit,
  onCleanPlaylistDuplicates: (String) -> Unit,
  onRemovePlaylistEntry: (Long) -> Unit,
  onReorderPlaylist: (List<Long>) -> Unit = {},
  onSetWifiOnlyDownloads: (Boolean) -> Unit,
  onMoveDownloadPriorityUp: (Int) -> Unit,
  onRetryDownload: (DownloadEntity) -> Unit,
  onPauseDownload: (DownloadEntity) -> Unit = {},
  onResumeDownload: (DownloadEntity) -> Unit = {},
  onDeleteDownload: (DownloadEntity) -> Unit,
  onToggleDownloadFinished: (String, Boolean) -> Unit,
  downloadLive: com.example.data.DownloadLiveStats = com.example.data.DownloadLiveStats(),
  onStopDownload: (DownloadEntity) -> Unit = {},
  onPauseAllDownloads: () -> Unit = {},
  onResumeAllDownloads: () -> Unit = {},
  onSaveDownloadToGallery: (DownloadEntity) -> Unit = {},
  onExportSeries: (String, String) -> Unit = { _, _ -> },
  onOpenNoteAndSeek: (VideoNoteEntity) -> Unit,
  onDeleteNote: (Long) -> Unit,
  onExportBackup: () -> Unit,
  onImportBackup: () -> Unit,
  onClearStatus: () -> Unit,
  bottomContentPadding: Dp,
  modifier: Modifier = Modifier,
  openDownloadsTick: Int = 0
) {
  val colors = MaterialTheme.colorScheme
  var tab by rememberSaveable { mutableStateOf(LibTab.OVERVIEW) }
  var openPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
  val libListState = androidx.compose.foundation.lazy.rememberLazyListState()
  // The floating Downloads button jumps straight to Downloads.
  androidx.compose.runtime.LaunchedEffect(openDownloadsTick) {
    if (openDownloadsTick > 0) {
      openPlaylistId = null
      tab = LibTab.DOWNLOADS
      runCatching { libListState.animateScrollToItem(0) }
    }
  }
  var showNewPlaylist by remember { mutableStateOf(false) }
  var confirmClearHistory by remember { mutableStateOf(false) }
  var downloadFilter by rememberSaveable { mutableStateOf("All") }
  var expandedSeries by remember { mutableStateOf(setOf<String>()) }

  if (showNewPlaylist) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showNewPlaylist = false },
      title = { Text("New playlist") },
      text = { OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, singleLine = true, placeholder = { Text("Name") }) },
      confirmButton = {
        Button(enabled = name.isNotBlank(), onClick = { onCreatePlaylist(name.trim()); showNewPlaylist = false }) { Text("Create") }
      },
      dismissButton = { TextButton(onClick = { showNewPlaylist = false }) { Text("Cancel") } }
    )
  }
  if (confirmClearHistory) {
    AlertDialog(
      onDismissRequest = { confirmClearHistory = false },
      title = { Text("Clear watch history?") },
      text = { Text("This removes every video from your history and Continue watching.") },
      confirmButton = { Button(onClick = { onClearHistory(); confirmClearHistory = false }) { Text("Clear") } },
      dismissButton = { TextButton(onClick = { confirmClearHistory = false }) { Text("Cancel") } }
    )
  }

  val playlistItems: (PlaylistEntity) -> List<PlexoMediaItem> = { pl ->
    if (pl.isSmart) resolveSmartPlaylistItems(pl.smartRule)
    else allPlaylistEntries.filter { it.playlistId == pl.id }.sortedBy { it.sortOrder }.map { it.toMediaItem() }
  }

  val openPlaylist = playlists.firstOrNull { it.id == openPlaylistId }
  if (openPlaylist != null) {
    PlaylistDetail(
      playlist = openPlaylist,
      items = playlistItems(openPlaylist),
      entries = allPlaylistEntries.filter { it.playlistId == openPlaylist.id }.sortedBy { it.sortOrder },
      onBack = { openPlaylistId = null },
      onPlayQueue = onPlayQueue,
      onRemoveEntry = onRemovePlaylistEntry,
      onReorder = onReorderPlaylist,
      onCleanDuplicates = { onCleanPlaylistDuplicates(openPlaylist.id) },
      onDelete = {
        onDeletePlaylist(openPlaylist.id)
        openPlaylistId = null
      },
      bottomContentPadding = bottomContentPadding,
      modifier = modifier,
      watched = remember(history) { history.filter { it.isFinished }.map { it.mediaId }.toSet() }
    )
    androidx.activity.compose.BackHandler { openPlaylistId = null }
    return
  }

  val continueItems = remember(history) { history.filter { !it.isFinished && it.lastPositionMs > 0 } }
  val wrappedOn by com.example.core.Bloom.wrapped.collectAsState()
  var libQuery by rememberSaveable { mutableStateOf("") }
  // Search your library: history, liked, playlists and downloads, all on the phone (works offline).
  val libHits =
    remember(libQuery, history, favorites, allPlaylistEntries, downloads) {
      val q = libQuery.trim().lowercase()
      if (q.isEmpty()) emptyList()
      else {
        fun hit(t: String, c: String) = q.split(' ').filter { it.isNotBlank() }.all { w -> t.lowercase().contains(w) || c.lowercase().contains(w) }
        val out = LinkedHashMap<String, Pair<PlexoMediaItem, String>>()
        downloads.filter { it.status == "COMPLETED" && hit(it.title, it.creator) }.forEach { out.putIfAbsent(it.mediaId, it.toMediaItem() to "Downloaded") }
        favorites.filter { hit(it.title, it.creator) }.forEach { out.putIfAbsent(it.mediaId, it.toMediaItem() to "Liked") }
        allPlaylistEntries.filter { hit(it.title, it.creator) }.forEach { e ->
          out.putIfAbsent(e.mediaId, e.toMediaItem() to ("In " + (playlists.firstOrNull { it.id == e.playlistId }?.name ?: "a playlist")))
        }
        history.filter { hit(it.title, it.creator) }.forEach { out.putIfAbsent(it.mediaId, it.toMediaItem() to "Watched") }
        out.values.toList()
      }
    }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    state = libListState,
    contentPadding = PaddingValues(top = 4.dp, bottom = bottomContentPadding + 64.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
    item(key = "lib_title") {
      Column(modifier = Modifier.padding(horizontal = 16.dp)) {
        Text("Library", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
        Text(
          "${history.size} watched · ${favorites.size} liked · ${playlists.size} playlists · ${downloads.count { it.status == "COMPLETED" }} offline",
          style = MaterialTheme.typography.bodyMedium,
          color = colors.onSurfaceVariant
        )
        if (!statusMessage.isNullOrBlank()) {
          Text(
            statusMessage,
            style = MaterialTheme.typography.bodySmall,
            color = colors.primary,
            modifier = Modifier.padding(top = 4.dp).clickable(onClick = onClearStatus)
          )
        }
      }
    }
    item(key = "lib_search") {
      OutlinedTextField(
        value = libQuery,
        onValueChange = { libQuery = it },
        singleLine = true,
        placeholder = { Text("Search your library") },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = { if (libQuery.isNotEmpty()) Icon(Icons.Rounded.Close, "Clear", modifier = Modifier.clip(CircleShape).clickable { libQuery = "" }.padding(6.dp)) },
        shape = RoundedCornerShape(50),
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth()
      )
    }
    if (libQuery.isNotBlank()) {
      if (libHits.isEmpty()) item(key = "ls_empty") { Empty(Icons.Rounded.Search, "Nothing in your library matches \"${libQuery.trim()}\".") }
      val list = libHits.map { it.first }
      items(libHits.size, key = { "ls_" + libHits[it].first.id }) { i ->
        val m = libHits[i].first
        val where = libHits[i].second
        VideoRow(
          thumb = m.thumbnailPath,
          title = m.title,
          sub = m.creator + " · " + where,
          progress = null,
          onClick = { onPlayQueue(list, i) },
          menu = listOf("Add to queue" to { onAddToQueue(m) })
        )
      }
      return@LazyColumn
    }
    item(key = "lib_tabs") {
      LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(LibTab.entries.toList()) { t ->
          val on = t == tab
          Text(
            t.label,
            style = MaterialTheme.typography.labelLarge,
            color = if (on) colors.onPrimary else colors.onSurface,
            modifier =
              Modifier.clip(RoundedCornerShape(50))
                .background(if (on) colors.primary else colors.onSurface.copy(alpha = 0.08f))
                .clickable { tab = t }
                .padding(horizontal = 16.dp, vertical = 9.dp)
          )
        }
      }
    }

    when (tab) {
      LibTab.OVERVIEW -> {
        // Shortcut tiles with counts.
        item(key = "ov_tiles") {
          val done = downloads.count { it.status == "COMPLETED" }
          Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              com.example.ui.kit.ShortcutTile(Icons.Rounded.History, "History", history.size, Color(0xFF3B82F6), { tab = LibTab.HISTORY }, Modifier.weight(1f))
              com.example.ui.kit.ShortcutTile(Icons.Rounded.Favorite, "Liked", favorites.size, Color(0xFFF43F5E), { tab = LibTab.LIKED }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              com.example.ui.kit.ShortcutTile(Icons.Rounded.PlaylistPlay, "Playlists", playlists.size, Color(0xFF8B5CF6), { tab = LibTab.PLAYLISTS }, Modifier.weight(1f))
              com.example.ui.kit.ShortcutTile(Icons.Rounded.Download, "Downloads", done, Color(0xFF22C55E), { tab = LibTab.DOWNLOADS }, Modifier.weight(1f))
            }
          }
        }
        // Cinora Wrapped: from December to mid-January.
        val cal = java.util.Calendar.getInstance()
        val season = cal.get(java.util.Calendar.MONTH) == java.util.Calendar.DECEMBER ||
          (cal.get(java.util.Calendar.MONTH) == java.util.Calendar.JANUARY && cal.get(java.util.Calendar.DAY_OF_MONTH) <= 15)
        if (wrappedOn && season && history.size >= 5) {
          item(key = "ov_wrapped") {
            Box(
              Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF7C3AED), Color(0xFFDB2777))))
                .clickable { com.example.ui.components.WrappedState.open.value = true }
                .padding(18.dp)
            ) {
              Column {
                Text("🎁 Your ${if (cal.get(java.util.Calendar.MONTH) == java.util.Calendar.JANUARY) cal.get(java.util.Calendar.YEAR) - 1 else cal.get(java.util.Calendar.YEAR)} Wrapped", color = Color.White, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                Text("Your year in videos: top channels, hours and habits. Made on your phone.", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
              }
            }
          }
        }
        if (continueItems.isNotEmpty()) {
          item(key = "ov_cont") {
            Shelf("Continue watching", onSeeAll = { tab = LibTab.HISTORY }) {
              items(continueItems.take(12), key = { "c_" + it.mediaId }) { e ->
                PosterTile(e.thumbnailPath, e.title, e.creator, if (e.durationMs > 0) e.lastPositionMs.toFloat() / e.durationMs else null) { onResumeHistory(e) }
              }
            }
          }
        }
        if (favorites.isNotEmpty()) {
          item(key = "ov_liked") {
            val list = favorites.map { it.toMediaItem() }
            Shelf("Liked videos", onSeeAll = { tab = LibTab.LIKED }) {
              items(list.take(12).size) { i ->
                val m = list[i]
                PosterTile(m.thumbnailPath, m.title, m.creator, null) { onPlayQueue(list, i) }
              }
            }
          }
        }
        val seriesLists = playlists.filter { it.smartRule?.startsWith("series:show") == true }
        val courseLists = playlists.filter { it.smartRule?.startsWith("series:lecture") == true }
        if (seriesLists.isNotEmpty()) {
          item(key = "ov_series") {
            Shelf("Series", onSeeAll = { tab = LibTab.PLAYLISTS }) {
              items(seriesLists, key = { "s_" + it.id }) { pl ->
                val its = playlistItems(pl)
                PlaylistTile("📚 " + pl.name, its.size, its.mapNotNull { it.thumbnailPath }, false) { openPlaylistId = pl.id }
              }
            }
          }
        }
        if (courseLists.isNotEmpty()) {
          item(key = "ov_study") {
            Shelf("Study shelf", onSeeAll = { tab = LibTab.PLAYLISTS }) {
              items(courseLists, key = { "st_" + it.id }) { pl ->
                val its = playlistItems(pl)
                PlaylistTile("🎓 " + pl.name, its.size, its.mapNotNull { it.thumbnailPath }, false) { openPlaylistId = pl.id }
              }
            }
          }
        }
        item(key = "ov_playlists") {
          Shelf("Playlists", onSeeAll = { tab = LibTab.PLAYLISTS }) {
            item(key = "ov_newpl") { NewPlaylistTile { showNewPlaylist = true } }
            items(playlists, key = { "p_" + it.id }) { pl ->
              val its = playlistItems(pl)
              PlaylistTile(pl.name, its.size, its.mapNotNull { it.thumbnailPath }, pl.isSmart) { openPlaylistId = pl.id }
            }
          }
        }
        val offline = downloads.filter { it.status == "COMPLETED" }
        if (offline.isNotEmpty()) {
          item(key = "ov_dl") {
            val list = offline.map { it.toMediaItem() }
            Shelf("Downloads", onSeeAll = { tab = LibTab.DOWNLOADS }) {
              items(list.size) { i -> PosterTile(list[i].thumbnailPath, list[i].title, list[i].creator, null) { onPlayQueue(list, i) } }
            }
          }
        }
        item(key = "ov_backup") {
          PlexoSurfaceCard(cornerRadius = 22.dp, modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text("Back up your library", style = MaterialTheme.typography.titleMedium)
              Text("Everything here lives only on this phone.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onExportBackup, modifier = Modifier.weight(1f)) { Text("Export") }
                TextButton(onClick = onImportBackup, modifier = Modifier.weight(1f)) { Text("Import") }
              }
            }
          }
        }
      }

      LibTab.HISTORY -> {
        item(key = "h_head") {
          SectionHead("History", if (history.isNotEmpty()) "Clear all" else null) { confirmClearHistory = true }
        }
        if (history.isEmpty()) item(key = "h_empty") { Empty(Icons.Rounded.History, "Videos you watch show up here.") }
        items(history, key = { "h_" + it.mediaId }) { e ->
          VideoRow(
            thumb = e.thumbnailPath,
            title = e.title,
            sub = e.creator + if (e.isFinished) " · Watched" else "",
            progress = if (e.durationMs > 0) e.lastPositionMs.toFloat() / e.durationMs else null,
            onClick = { onResumeHistory(e) },
            menu =
              listOf(
                (if (e.isFinished) "Mark as not watched" else "Mark as watched") to { onToggleHistoryFinished(e.mediaId, !e.isFinished) },
                "Add to queue" to { onAddToQueue(e.toMediaItem()) },
                "Remove from history" to { onDeleteHistoryItem(e.mediaId) }
              )
          )
        }
      }

      LibTab.LIKED -> {
        item(key = "l_head") { SectionHead("Liked videos", if (favorites.isNotEmpty()) "Play all" else null) { onPlayQueue(favorites.map { it.toMediaItem() }, 0) } }
        if (favorites.isEmpty()) item(key = "l_empty") { Empty(Icons.Rounded.Favorite, "Tap the heart on a video to keep it here.") }
        val list = favorites.map { it.toMediaItem() }
        items(list.size, key = { "l_" + list[it].id }) { i ->
          val m = list[i]
          VideoRow(
            thumb = m.thumbnailPath,
            title = m.title,
            sub = m.creator,
            progress = null,
            onClick = { onPlayQueue(list, i) },
            menu = listOf("Add to queue" to { onAddToQueue(m) }, "Remove from liked" to { onToggleFavorite(m) })
          )
        }
      }

      LibTab.PLAYLISTS -> {
        item(key = "p_head") { SectionHead("Playlists", "New") { showNewPlaylist = true } }
        if (playlists.isEmpty()) item(key = "p_empty") { Empty(Icons.Rounded.PlaylistPlay, "Make a playlist with New, then save videos to it.") }
        items(playlists.chunked(2), key = { "pr_" + it.first().id }) { pair ->
          Row(modifier = Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { pl ->
              val its = playlistItems(pl)
              Box(Modifier.weight(1f)) { PlaylistTile(pl.name, its.size, its.mapNotNull { it.thumbnailPath }, pl.isSmart, fill = true) { openPlaylistId = pl.id } }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
          }
        }
      }

      LibTab.DOWNLOADS -> {
        item(key = "d_head") {
          Text("Downloads", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
        }
        downloadsPanel(
          downloads = downloads,
          live = downloadLive,
          wifiOnly = wifiOnlyDownloads,
          filter = downloadFilter,
          onFilter = { downloadFilter = it },
          expandedSeries = expandedSeries,
          onToggleSeries = { k -> expandedSeries = if (k in expandedSeries) expandedSeries - k else expandedSeries + k },
          actions =
            DownloadActions(
              onPause = onPauseDownload,
              onResume = onResumeDownload,
              onStop = onStopDownload,
              onRetry = onRetryDownload,
              onDelete = onDeleteDownload,
              onOpen = { d ->
                val ready = downloads.filter { it.status == "COMPLETED" && (d.seriesKey == null || it.seriesKey == d.seriesKey) }
                  .sortedWith(compareBy({ it.episodeNumber }, { it.title }))
                onPlayQueue(ready.map { it.toMediaItem() }, ready.indexOf(d).coerceAtLeast(0))
              },
              onSaveToGallery = onSaveDownloadToGallery,
              onExportSeries = onExportSeries,
              onPauseAll = onPauseAllDownloads,
              onResumeAll = onResumeAllDownloads,
              onSetWifiOnly = onSetWifiOnlyDownloads
            )
        )
      }

      LibTab.NOTES -> {
        item(key = "n_head") {
          val ctx = androidx.compose.ui.platform.LocalContext.current
          // Export notes as text: grouped by video, each with its time.
          SectionHead("Notes", if (notes.isNotEmpty()) "Export as text" else null) {
            val text = notes.groupBy { it.videoTitle }.entries.joinToString("\n\n") { (title, list) ->
              title + "\n" + list.sortedBy { it.timestampMs }.joinToString("\n") { "  " + formatDurationMs(it.timestampMs) + "  " + it.noteText }
            }
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
              type = "text/plain"
              putExtra(android.content.Intent.EXTRA_SUBJECT, "My Cinora notes")
              putExtra(android.content.Intent.EXTRA_TEXT, text)
            }
            runCatching { ctx.startActivity(android.content.Intent.createChooser(send, "Export notes")) }
          }
        }
        if (notes.isEmpty()) item(key = "n_empty") { Empty(Icons.Rounded.StickyNote2, "Notes you add while watching appear here.") }
        items(notes, key = { "n_" + it.id }) { n ->
          PlexoSurfaceCard(cornerRadius = 18.dp, modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
            Row(modifier = Modifier.clickable { onOpenNoteAndSeek(n) }.padding(14.dp), verticalAlignment = Alignment.Top) {
              Text(
                formatDurationMs(n.timestampMs),
                style = MaterialTheme.typography.labelLarge,
                color = colors.onPrimary,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(colors.primary).padding(horizontal = 8.dp, vertical = 3.dp)
              )
              Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(n.noteText, style = MaterialTheme.typography.bodyMedium)
                Text(n.videoTitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              Icon(Icons.Rounded.Delete, "Delete note", tint = colors.onSurfaceVariant, modifier = Modifier.clip(CircleShape).clickable { onDeleteNote(n.id) }.padding(4.dp))
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SectionHead(title: String, action: String?, onAction: () -> Unit) {
  Row(modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
    if (action != null) {
      Text(action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onAction).padding(horizontal = 10.dp, vertical = 6.dp))
    }
  }
}

@Composable
private fun Shelf(title: String, onSeeAll: () -> Unit, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val icon = when {
      title.startsWith("Continue") -> Icons.Rounded.History
      title.startsWith("Liked") -> Icons.Rounded.Favorite
      title.startsWith("Series") -> Icons.Rounded.VideoLibrary
      title.startsWith("Study") -> Icons.Rounded.School
      title.startsWith("Playlists") -> Icons.Rounded.PlaylistPlay
      title.startsWith("Downloads") -> Icons.Rounded.Download
      else -> null
    }
    com.example.ui.kit.SectionTitle(icon, title, onSeeAll)
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
  }
}

@Composable
private fun PosterTile(thumb: String?, title: String, sub: String, progress: Float?, onClick: () -> Unit) {
  Column(modifier = Modifier.width(176.dp).clickable(onClick = onClick)) {
    Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
      ThumbImage(thumb, title, Modifier.fillMaxSize())
      if (progress != null) {
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.3f))) {
          Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).height(3.dp).background(MaterialTheme.colorScheme.primary))
        }
      }
    }
    Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
    Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
  }
}

@Composable
private fun PlaylistTile(name: String, count: Int, thumbs: List<String>, smart: Boolean, fill: Boolean = false, onClick: () -> Unit) {
  val pics = thumbs.distinct()
  val colors = MaterialTheme.colorScheme
  Column(modifier = (if (fill) Modifier.fillMaxWidth() else Modifier.width(150.dp)).clickable(onClick = onClick)) {
    Box(
      modifier =
        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp))
          .background(Brush.linearGradient(listOf(colors.primary.copy(alpha = 0.35f), colors.tertiary.copy(alpha = 0.35f))))
    ) {
      // Four or more videos: a 2×2 collage of their pictures.
      if (pics.size >= 4) {
        Column(Modifier.fillMaxSize()) {
          for (r in 0 until 2) Row(Modifier.weight(1f).fillMaxWidth()) {
            for (c in 0 until 2) ThumbImage(pics[r * 2 + c], null, Modifier.weight(1f).fillMaxSize().padding(0.5.dp))
          }
        }
      } else ThumbImage(pics.firstOrNull(), name, Modifier.fillMaxSize())
      Row(
        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Icon(Icons.Rounded.PlaylistPlay, null, tint = Color.White, modifier = Modifier.size(16.dp))
        Text(" $count", color = Color.White, style = MaterialTheme.typography.labelMedium)
      }
    }
    Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
    Text(if (smart) "Smart playlist" else "Playlist", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
  }
}

@Composable
private fun NewPlaylistTile(onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Column(modifier = Modifier.width(150.dp).clickable(onClick = onClick)) {
    Box(
      modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp)).background(colors.onSurface.copy(alpha = 0.07f)),
      contentAlignment = Alignment.Center
    ) { Icon(Icons.Rounded.Add, "New playlist", tint = colors.primary, modifier = Modifier.size(40.dp)) }
    Text("New playlist", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
  }
}

@Composable
private fun VideoRow(thumb: String?, title: String, sub: String, progress: Float?, onClick: () -> Unit, menu: List<Pair<String, () -> Unit>>) {
  val colors = MaterialTheme.colorScheme
  var open by remember { mutableStateOf(false) }
  Row(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(modifier = Modifier.width(150.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(colors.surfaceVariant)) {
      ThumbImage(thumb, title, Modifier.fillMaxSize())
      if (progress != null) {
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.3f))) {
          Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).height(3.dp).background(colors.primary))
        }
      }
    }
    Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
      Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
      Text(sub, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
    }
    Box {
      Icon(Icons.Rounded.MoreVert, "More", tint = colors.onSurfaceVariant, modifier = Modifier.clip(CircleShape).clickable { open = true }.padding(8.dp))
      DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        menu.forEach { (label, act) -> DropdownMenuItem(text = { Text(label) }, onClick = { open = false; act() }) }
      }
    }
  }
}

@Composable
private fun Empty(icon: ImageVector, text: String) {
  Column(modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(52.dp))
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp, start = 32.dp, end = 32.dp))
  }
}

@Composable
private fun PlaylistDetail(
  playlist: PlaylistEntity,
  items: List<PlexoMediaItem>,
  entries: List<PlaylistEntryEntity>,
  onBack: () -> Unit,
  onPlayQueue: (List<PlexoMediaItem>, Int) -> Unit,
  onRemoveEntry: (Long) -> Unit,
  onReorder: (List<Long>) -> Unit,
  onCleanDuplicates: () -> Unit,
  onDelete: () -> Unit,
  bottomContentPadding: Dp,
  modifier: Modifier,
  watched: Set<String> = emptySet()
) {
  val colors = MaterialTheme.colorScheme
  val canEdit = !playlist.isSmart && entries.size == items.size
  // Binge Buddy series and courses.
  val seriesKind = playlist.smartRule?.takeIf { it.startsWith("series:") }?.substringAfter("series:")?.substringBefore(':')
  val isLecture = seriesKind == "lecture"
  // Drag to reorder: a local order while dragging, saved when the finger lifts.
  val listState = androidx.compose.foundation.lazy.rememberLazyListState()
  var order by remember(items, entries) { mutableStateOf(items.indices.toList()) }
  var dragging by remember { mutableStateOf<Int?>(null) }
  var dragOffset by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
  LazyColumn(
    modifier = modifier.fillMaxSize(),
    state = listState,
    contentPadding = PaddingValues(top = 4.dp, bottom = bottomContentPadding),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    item(key = "pd_head") {
      Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Rounded.ArrowBack, "Back", modifier = Modifier.clip(CircleShape).clickable(onClick = onBack).padding(6.dp))
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(22.dp)).background(colors.surfaceVariant)) {
          ThumbImage(items.firstOrNull()?.thumbnailPath, playlist.name, Modifier.fillMaxSize())
          Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))))
          Column(modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(playlist.name, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
            Text("${items.size} videos", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
          com.example.ui.kit.GlossButton("Play all", { onPlayQueue(items, 0) }, icon = Icons.Rounded.PlayArrow, arrows = true, enabled = items.isNotEmpty())
          if (!playlist.isSmart) {
            com.example.ui.kit.GlossButton("Duplicates", onCleanDuplicates, icon = Icons.Rounded.Refresh, primary = false, height = 42.dp)
          }
          Spacer(Modifier.weight(1f))
          Icon(Icons.Rounded.Delete, "Delete playlist", tint = colors.error, modifier = Modifier.clip(CircleShape).clickable(onClick = onDelete).padding(8.dp))
        }
      }
    }
    if (seriesKind != null && items.isNotEmpty()) {
      item(key = "pd_series") {
        val doneCount = items.count { it.id in watched }
        val next = items.indexOfFirst { it.id !in watched }.let { if (it < 0) 0 else it }
        val nextEp = com.example.study.Series.episodeOf(items[next].title)
        val gaps = remember(items) { com.example.study.Series.gaps(items.map { it.title }) }
        PlexoSurfaceCard(cornerRadius = 20.dp, modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
          Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              (if (isLecture) "🎓 " else "📚 ") + if (isLecture) "$doneCount of ${items.size} lectures done" else "$doneCount of ${items.size} episodes watched",
              style = MaterialTheme.typography.titleSmall
            )
            androidx.compose.material3.LinearProgressIndicator(progress = { doneCount / items.size.toFloat() }, modifier = Modifier.fillMaxWidth())
            if (doneCount < items.size) {
              com.example.ui.kit.GlossButton(
                "Continue " + (nextEp?.let { (if (isLecture) "Lecture " else "Ep ") + it.number } ?: "where you left off"),
                { onPlayQueue(items, next) }, icon = Icons.Rounded.PlayArrow, arrows = true
              )
            }
            if (gaps.isNotEmpty()) {
              Text("Not found: " + gaps.take(8).joinToString(", ") + if (gaps.size > 8) " and ${gaps.size - 8} more" else "", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Text("New episodes are added by themselves when the channel uploads them.", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            com.example.ui.binge.BingeSeriesPanel(playlist.id, items)
          }
        }
      }
    }
    if (items.isEmpty()) item(key = "pd_empty") { Empty(Icons.Rounded.PlaylistPlay, "Nothing here yet. Save videos to this playlist from the player.") }
    if (canEdit && items.size > 1) item(key = "pd_hint") {
      Text(
        "Hold ☰ and drag to reorder · ✕ removes",
        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp)
      )
    }
    items(order, key = { "pd_$it" }) { i ->
      val m = items[i]
      val bingeDone by com.example.core.BingeBuddy.downloaded.collectAsState()
      val entry = entries.getOrNull(i)
      val isDragged = dragging == i
      Row(
        Modifier
          .zIndex(if (isDragged) 1f else 0f)
          .graphicsLayer {
            translationY = if (isDragged) dragOffset else 0f
            scaleX = if (isDragged) 1.02f else 1f
            scaleY = if (isDragged) 1.02f else 1f
            shadowElevation = if (isDragged) 16f else 0f
          },
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(Modifier.weight(1f)) {
          VideoRow(
            thumb = m.thumbnailPath,
            title = m.title,
            sub = (if (m.id in watched) "✓ Watched · " else "") + (if (seriesKind != null && m.id in bingeDone) "⬇ Downloaded · " else "") + m.creator,
            progress = null,
            onClick = { onPlayQueue(order.map { items[it] }, order.indexOf(i)) },
            menu = when {
              entry != null && seriesKind != null -> listOf(
                "Wrong video? Remove" to { com.example.core.BingeBuddy.actions?.removeWrong(playlist.id, m.id) ?: onRemoveEntry(entry.rowId) },
                "Remove from series" to { onRemoveEntry(entry.rowId) }
              )
              entry != null && !playlist.isSmart -> listOf("Remove from playlist" to { onRemoveEntry(entry.rowId) })
              else -> emptyList()
            }
          )
        }
        if (canEdit && entry != null) {
          Icon(
            Icons.Rounded.Close, "Remove",
            tint = colors.onSurfaceVariant,
            modifier = Modifier.clip(CircleShape).clickable { onRemoveEntry(entry.rowId) }.padding(8.dp).size(18.dp)
          )
          Icon(
            Icons.Rounded.DragHandle, "Drag to reorder",
            tint = colors.onSurfaceVariant,
            modifier =
              Modifier.padding(end = 10.dp).size(40.dp).padding(8.dp)
                .pointerInput(i) {
                  detectDragGesturesAfterLongPress(
                    onDragStart = { dragging = i; dragOffset = 0f },
                    onDrag = { change, amount ->
                      change.consume()
                      dragOffset += amount.y
                      val info = listState.layoutInfo.visibleItemsInfo
                      val cur = info.firstOrNull { it.key == "pd_$i" } ?: return@detectDragGesturesAfterLongPress
                      val pos = order.indexOf(i)
                      val neighbour = if (dragOffset > 0) order.getOrNull(pos + 1) else order.getOrNull(pos - 1)
                      val other = neighbour?.let { n -> info.firstOrNull { it.key == "pd_$n" } }
                      if (other != null) {
                        val distance = (other.offset - cur.offset).toFloat()
                        if ((dragOffset > 0 && dragOffset > distance / 2f) || (dragOffset < 0 && dragOffset < distance / 2f)) {
                          order = order.toMutableList().apply { val t = this[pos]; this[pos] = this[order.indexOf(neighbour)]; this[order.indexOf(neighbour)] = t }
                          dragOffset -= distance
                        }
                      }
                    },
                    onDragEnd = {
                      dragging = null
                      dragOffset = 0f
                      val ids = order.mapNotNull { entries.getOrNull(it)?.rowId }
                      if (ids.size == entries.size) onReorder(ids)
                    },
                    onDragCancel = { dragging = null; dragOffset = 0f }
                  )
                }
          )
        }
      }
    }
  }
}
