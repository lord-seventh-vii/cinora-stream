package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.player.ChannelPlaylist
import com.example.player.PlexoMediaItem
import com.example.ui.ChannelPageState
import com.example.ui.components.FlowVideoFeedCard
import com.example.ui.components.PluginIcon
import com.example.ui.components.ThumbImage
import com.example.ui.components.shareLink
import com.example.ui.components.shareUrl
import com.example.player.formatDurationMs

private fun shortCount(n: Long): String =
  when {
    n >= 1_000_000 -> "%.1fM".format(n / 1_000_000.0).replace(".0M", "M")
    n >= 1_000 -> "%.0fK".format(n / 1_000.0)
    else -> n.toString()
  }

/**
 * A channel page. The top of the screen is a soft, blurred wash of the channel's cover (or its
 * picture) that bleeds up under the status bar and fades into the page.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ChannelScreen(
  state: ChannelPageState,
  isSubscribed: Boolean,
  onBack: () -> Unit,
  onToggleSubscribe: () -> Unit,
  onLoadMore: () -> Unit,
  onPlayQueue: (List<PlexoMediaItem>, Int) -> Unit,
  onAddToQueue: (PlexoMediaItem) -> Unit,
  onSelectTab: (Int) -> Unit = {},
  onOpenPlaylist: (ChannelPlaylist) -> Unit = {},
  onSelectSort: (String) -> Unit = {},
  onSearch: (String) -> Unit = {},
  /** Set for series pages of add-ons: queues every episode (quality, from episode, to episode). */
  onDownloadSeries: ((String?, Int, Int) -> Unit)? = null,
  seriesDownloadBusy: Boolean = false,
  /** Playlist / course actions: download all, save to Library, add all to the queue. */
  onDownloadPlaylist: (String, String, List<PlexoMediaItem>, String, Map<String, String>) -> Unit = { _, _, _, _, _ -> },
  onSavePlaylist: (String, List<PlexoMediaItem>) -> Unit = { _, _ -> },
  onQueueAll: (List<PlexoMediaItem>) -> Unit = {},
  modifier: Modifier = Modifier
) {
  BackHandler(onBack = onBack)
  val colors = MaterialTheme.colorScheme
  val header = state.header
  val listState = rememberLazyListState()

  // ---- Search inside the open tab (e.g. only this channel's live streams, or only its playlists) ----
  var tabQuery by androidx.compose.runtime.saveable.rememberSaveable(state.selectedTab, state.openPlaylist) { androidx.compose.runtime.mutableStateOf("") }
  var tabSort by androidx.compose.runtime.saveable.rememberSaveable(state.selectedTab) { androidx.compose.runtime.mutableStateOf(0) }
  val q = tabQuery.trim().lowercase()
  var playlistSort by androidx.compose.runtime.saveable.rememberSaveable(state.openPlaylist) { androidx.compose.runtime.mutableStateOf("Manual") }
  val shownItems =
    androidx.compose.runtime.remember(state.items, q, tabSort, playlistSort, state.openPlaylist) {
      val words = q.split(" ").filter { it.isNotBlank() }
      val hits = if (words.isEmpty()) state.items else state.items.filter { i -> words.all { w -> i.title.lowercase().contains(w) } }
      if (state.openPlaylist != null) {
        when (playlistSort) {
          "Reverse" -> hits.reversed()
          "Most popular" -> hits.sortedByDescending { it.viewCount }
          "Longest" -> hits.sortedByDescending { it.durationMs }
          "Shortest" -> hits.sortedBy { it.durationMs }
          "A–Z" -> hits.sortedBy { it.title.lowercase() }
          else -> hits
        }
      } else when (tabSort) {
        1 -> hits.sortedByDescending { it.viewCount }
        2 -> hits.reversed()
        else -> hits
      }
    }
  val shownPlaylists =
    androidx.compose.runtime.remember(state.playlists, q, tabSort) {
      val words = q.split(" ").filter { it.isNotBlank() }
      val hits = if (words.isEmpty()) state.playlists else state.playlists.filter { p -> words.all { w -> p.name.lowercase().contains(w) } }
      when (tabSort) {
        1 -> hits.sortedByDescending { it.count }
        2 -> hits.reversed()
        else -> hits
      }
    }
  // The bar tucks away while scrolling down and comes back when scrolling up.
  var tabBarShown by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
  LaunchedEffect(listState) {
    var lastIndex = 0
    var lastOffset = 0
    snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }.collect { (i, o) ->
      val down = i > lastIndex || (i == lastIndex && o > lastOffset + 6)
      val up = i < lastIndex || (i == lastIndex && o < lastOffset - 6)
      if (down) tabBarShown = false else if (up) tabBarShown = true
      lastIndex = i
      lastOffset = o
    }
  }

  LaunchedEffect(listState, state.items.size, state.playlists.size, state.selectedTab) {
    snapshotFlow {
      val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
      last >= listState.layoutInfo.totalItemsCount - 4
    }.collect { near -> if (near && (state.items.isNotEmpty() || state.playlists.isNotEmpty())) onLoadMore() }
  }
  val context = androidx.compose.ui.platform.LocalContext.current
  var cardLayout by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
  var searching by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
  var searchText by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
  val tabLabel = header?.tabs?.getOrNull(state.selectedTab)
  val wash = header?.banner ?: header?.avatar ?: state.items.firstOrNull()?.thumbnailPath

  Box(modifier = modifier.fillMaxSize().background(colors.background)) {
    if (wash != null && !com.example.core.CorePrefs.liteMode.value) {
      AsyncImage(
        model = wash,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxWidth().height(460.dp).blur(70.dp).alpha(0.9f)
      )
      Box(
        Modifier.fillMaxWidth().height(462.dp).background(
          Brush.verticalGradient(
            0f to colors.background.copy(alpha = 0.10f),
            0.55f to colors.background.copy(alpha = 0.45f),
            1f to colors.background
          )
        )
      )
    }

    LazyColumn(
      state = listState,
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(bottom = 120.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      item(key = "channel_header") {
        Column(modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp)) {
          Row(modifier = Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TopButton(Icons.Filled.ArrowBack, "Back", onBack)
            Spacer(Modifier.weight(1f))
            if (header != null && header.id.isNotBlank()) {
              TopButton(Icons.Rounded.Search, "Search this channel") {
                searching = !searching
                if (!searching && state.searchQuery.isNotBlank()) {
                  searchText = ""
                  onSearch("")
                }
              }
            }
            TopButton(if (cardLayout) Icons.Rounded.ViewList else Icons.Rounded.ViewAgenda, "Switch layout") { cardLayout = !cardLayout }
            if (header != null) {
              TopButton(Icons.Rounded.Share, "Share channel") { shareLink(context, state.name, header.url) }
            }
          }
          if (searching) {
            val focus = androidx.compose.ui.platform.LocalFocusManager.current
            val wholeFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
            val kb = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
            LaunchedEffect(Unit) {
              kotlinx.coroutines.delay(60)
              runCatching { wholeFocus.requestFocus() }
              kb?.show()
            }
            Row(
              modifier =
                Modifier.padding(top = 10.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp))
                  .background(Color(0xFF1E1E22).copy(alpha = 0.92f))
                  .clickable { runCatching { wholeFocus.requestFocus() }; kb?.show() }
                  .padding(horizontal = 14.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Icon(Icons.Rounded.Search, null, tint = Color.White, modifier = Modifier.size(22.dp))
              androidx.compose.foundation.text.BasicTextField(
                value = searchText,
                onValueChange = { searchText = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions =
                  androidx.compose.foundation.text.KeyboardActions(
                    onSearch = {
                      onSearch(searchText)
                      focus.clearFocus()
                    }
                  ),
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp).focusRequester(wholeFocus),
                decorationBox = { inner ->
                  if (searchText.isEmpty()) Text("Search this channel's videos", color = Color.White.copy(alpha = 0.6f))
                  inner()
                }
              )
            }
          }
          Spacer(Modifier.height(12.dp))
          if (header?.banner != null) {
            AsyncImage(
              model = header.banner,
              contentDescription = null,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxWidth().aspectRatio(6.2f).clip(RoundedCornerShape(16.dp))
            )
            Spacer(Modifier.height(14.dp))
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(84.dp).clip(CircleShape).background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
              if (header?.avatar != null) {
                AsyncImage(model = header.avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
              } else {
                PluginIcon(pluginId = state.pluginId, fallbackName = state.name, size = 48.dp)
              }
            }
            Spacer(Modifier.weight(1f))
            if (isSubscribed) OutlinedButton(onClick = onToggleSubscribe) { Text("Subscribed") }
            else Button(onClick = onToggleSubscribe) { Text("Subscribe") }
          }
          Spacer(Modifier.height(12.dp))
          Text(
            state.name,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
          )
          val sub =
            listOfNotNull(
              header?.subscribers?.takeIf { it > 0 }?.let { "${shortCount(it)} subscribers" },
              state.sourceLabel.takeIf { it.isNotBlank() }
            ).joinToString("  ·  ")
          if (sub.isNotBlank()) {
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
          }
          if (onDownloadSeries != null) {
            var ask by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            Spacer(Modifier.height(10.dp))
            Button(onClick = { ask = true }, enabled = !seriesDownloadBusy) {
              androidx.compose.material3.Icon(Icons.Rounded.Download, null)
              Spacer(Modifier.size(8.dp))
              Text(if (seriesDownloadBusy) "Finding episodes…" else "Download series")
            }
            if (ask) {
              var quality by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("Best") }
              var from by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
              var to by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
              androidx.compose.material3.AlertDialog(
                onDismissRequest = { ask = false },
                title = { Text("Download ${state.name}") },
                text = {
                  androidx.compose.foundation.layout.Column {
                    Text("Quality", style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.padding(vertical = 6.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState())) {
                      listOf("Best", "1080p", "720p", "480p", "360p").forEach { q ->
                        androidx.compose.material3.FilterChip(
                          selected = quality == q,
                          onClick = { quality = q },
                          label = { Text(q) },
                          modifier = Modifier.padding(end = 6.dp)
                        )
                      }
                    }
                    Text("Episodes (leave empty for all)", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                    Row {
                      androidx.compose.material3.OutlinedTextField(
                        value = from, onValueChange = { from = it.filter(Char::isDigit).take(4) },
                        label = { Text("From") }, singleLine = true, modifier = Modifier.weight(1f).padding(end = 6.dp)
                      )
                      androidx.compose.material3.OutlinedTextField(
                        value = to, onValueChange = { to = it.filter(Char::isDigit).take(4) },
                        label = { Text("To") }, singleLine = true, modifier = Modifier.weight(1f)
                      )
                    }
                  }
                },
                confirmButton = {
                  androidx.compose.material3.TextButton(onClick = {
                    ask = false
                    onDownloadSeries(if (quality == "Best") null else quality, from.toIntOrNull() ?: 0, to.toIntOrNull() ?: 0)
                  }) { Text("Download") }
                },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { ask = false }) { Text("Cancel") } }
              )
            }
          }
        }
      }

      if (header != null && header.tabs.size > 1) {
        item(key = "channel_tabs") {
          LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(header.tabs) { i, label ->
              val on = i == state.selectedTab
              Column(
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onSelectTab(i) }.padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
              ) {
                Text(
                  label,
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Normal),
                  color = if (on) colors.onBackground else colors.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Box(Modifier.width(28.dp).height(3.dp).clip(RoundedCornerShape(50)).background(if (on) colors.primary else Color.Transparent))
              }
            }
          }
        }
      }

      val tabSearchable =
        header != null && tabLabel != "About" && tabLabel != "Posts" && state.searchQuery.isBlank() &&
          (state.items.isNotEmpty() || state.playlists.isNotEmpty() || tabQuery.isNotEmpty())
      if (tabSearchable) {
        stickyHeader(key = "tab_search") {
          androidx.compose.animation.AnimatedVisibility(
            visible = tabBarShown || tabQuery.isNotEmpty(),
            enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut()
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().background(colors.background.copy(alpha = 0.94f)).padding(horizontal = 16.dp, vertical = 6.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              val tabFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
              val tabKb = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
              Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                  .background(colors.surfaceContainerHigh.copy(alpha = 0.96f))
                  .border(1.dp, colors.onSurface.copy(alpha = 0.10f), RoundedCornerShape(50))
                  .clickable { runCatching { tabFocus.requestFocus() }; tabKb?.show() }
                  .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Icon(Icons.Rounded.Search, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                  androidx.compose.foundation.text.BasicTextField(
                    value = tabQuery,
                    onValueChange = { tabQuery = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.primary),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { tabKb?.hide() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(tabFocus)
                  )
                  if (tabQuery.isEmpty()) {
                    Text(
                      if (state.openPlaylist != null) "Search this playlist" else "Search ${tabLabel ?: "this tab"}",
                      color = colors.onSurfaceVariant,
                      style = MaterialTheme.typography.bodyLarge
                    )
                  }
                }
                if (tabQuery.isNotEmpty()) {
                  Icon(
                    Icons.Rounded.Close, "Clear",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp).clip(CircleShape).clickable { tabQuery = "" }
                  )
                }
              }
              val serverSorts = tabLabel == "Videos" && state.sorts.isNotEmpty() && tabQuery.isEmpty()
              if (serverSorts) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.sorts.forEachIndexed { i, sort ->
                  val on = state.selectedSort == sort.first || (state.selectedSort == null && i == 0)
                  Text(
                    sort.first,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) colors.onPrimary else colors.onSurface,
                    modifier =
                      Modifier.clip(RoundedCornerShape(50))
                        .background(if (on) colors.primary else colors.onSurface.copy(alpha = 0.10f))
                        .clickable { onSelectSort(sort.first) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                  )
                }
              } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Latest", "Popular", "Oldest").forEachIndexed { i, label ->
                  val on = tabSort == i
                  Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) colors.onPrimary else colors.onSurface,
                    modifier =
                      Modifier.clip(RoundedCornerShape(50))
                        .background(if (on) colors.primary else colors.onSurface.copy(alpha = 0.10f))
                        .clickable { tabSort = i }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                  )
                }
              }
            }
          }
        }
        if (q.isNotEmpty()) {
          item(key = "tab_no_results") {
            Column(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              // Always offered while typing; the "no results" line only when this tab has none.
              if (shownItems.isEmpty() && shownPlaylists.isEmpty()) {
                Text(
                  if (state.loading) "Looking further in this tab…" else "No results in this tab",
                  style = MaterialTheme.typography.titleSmall
                )
              }
              Text(
                "Search the whole channel for \"${tabQuery.trim()}\"",
                style = MaterialTheme.typography.labelLarge,
                color = colors.onPrimary,
                modifier =
                  Modifier.clip(RoundedCornerShape(50)).background(colors.primary)
                    .clickable {
                      val text = tabQuery.trim()
                      tabQuery = ""
                      searchText = text
                      onSearch(text)
                    }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
              )
            }
          }
        }
      }

      if (!tabSearchable && tabLabel == "Videos" && state.sorts.isNotEmpty() && state.searchQuery.isBlank() && tabQuery.isEmpty()) {
        item(key = "channel_sorts") {
          LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(state.sorts) { i, sort ->
              val on = state.selectedSort == sort.first || (state.selectedSort == null && i == 0)
              Text(
                sort.first,
                style = MaterialTheme.typography.labelLarge,
                color = if (on) colors.onPrimary else colors.onSurface,
                modifier =
                  Modifier.clip(RoundedCornerShape(50))
                    .background(if (on) colors.primary else colors.onSurface.copy(alpha = 0.10f))
                    .clickable { onSelectSort(sort.first) }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
              )
            }
          }
        }
      }
      if (state.searchQuery.isNotBlank()) {
        item(key = "channel_search_title") {
          Text(
            "Results for \"${state.searchQuery}\" in this channel",
            style = MaterialTheme.typography.titleSmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp)
          )
        }
      }

      if (tabLabel == "About" && header != null) {
        item(key = "channel_about") {
          Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (header.subscribers > 0) Text("${shortCount(header.subscribers)} subscribers", style = MaterialTheme.typography.titleMedium)
            Text(
              header.description.ifBlank { "This channel has no description." },
              style = MaterialTheme.typography.bodyMedium,
              color = colors.onSurface
            )
            Text(header.url, style = MaterialTheme.typography.bodySmall, color = colors.primary)
          }
        }
      }

      if (tabLabel == "Posts") {
        items(state.posts.size, key = { "post_$it" }) { i ->
          val post = state.posts[i]
          Column(
            modifier =
              Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(colors.onSurface.copy(alpha = 0.07f)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            if (post.time.isNotBlank()) Text(post.time, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            if (post.text.isNotBlank()) Text(post.text, style = MaterialTheme.typography.bodyMedium)
            if (post.image != null) {
              AsyncImage(
                model = post.image,
                contentDescription = null,
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
              )
            }
          }
        }
      }

      if (state.openPlaylist != null) {
        item(key = "playlist_header") {
          var askQuality by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
          if (askQuality) {
            PlaylistDownloadSheet(
              name = state.openPlaylist,
              items = state.items,
              onDismiss = { askQuality = false },
              onDownload = { q, per ->
                askQuality = false
                onDownloadPlaylist(state.openPlaylist, state.openPlaylistInfo?.url ?: "", state.items, q, per)
              }
            )
          }
          PlaylistHeader(
            name = state.openPlaylist,
            info = state.openPlaylistInfo,
            channel = header?.name ?: state.name,
            items = state.items,
            loading = state.loading,
            sort = playlistSort,
            onSort = { playlistSort = it },
            onPlayAll = { if (shownItems.isNotEmpty()) onPlayQueue(shownItems, 0) },
            onShuffle = { if (shownItems.isNotEmpty()) onPlayQueue(shownItems.shuffled(), 0) },
            onDownloadAll = { askQuality = true },
            onSave = { onSavePlaylist(state.openPlaylist, state.items) },
            onQueueAll = { onQueueAll(shownItems) },
            onShare = { shareLink(context, state.openPlaylist, state.openPlaylistInfo?.url ?: "") }
          )
        }
      }

      if (state.openPlaylist == null) {
        items(shownPlaylists, key = { "pl_" + it.url }) { p ->
          Row(
            modifier = Modifier.fillMaxWidth().clickable { onOpenPlaylist(p) }.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Box(modifier = Modifier.width(160.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(colors.surfaceVariant)) {
              ThumbImage(p.thumbnail, p.name, Modifier.fillMaxSize())
              Row(
                modifier =
                  Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.75f)).padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Icon(Icons.Rounded.PlaylistPlay, null, tint = Color.White, modifier = Modifier.size(16.dp))
                if (p.count > 0) Text(" ${p.count}", color = Color.White, style = MaterialTheme.typography.labelSmall)
              }
            }
            Text(
              p.name,
              style = MaterialTheme.typography.titleSmall,
              maxLines = 3,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f).padding(start = 12.dp)
            )
            Icon(
              Icons.Rounded.Share,
              "Share playlist",
              tint = colors.onSurfaceVariant,
              modifier = Modifier.clip(CircleShape).clickable { shareLink(context, p.name, p.url) }.padding(8.dp).size(20.dp)
            )
          }
        }
      }

      if (header != null && !cardLayout) {
        itemsIndexed(shownItems, key = { _, it -> it.id }) { index, item ->
          Row(
            modifier = Modifier.fillMaxWidth().clickable { onPlayQueue(shownItems, index) }.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.Top
          ) {
            Box(modifier = Modifier.width(160.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(colors.surfaceVariant)) {
              ThumbImage(item.thumbnailPath, item.title, Modifier.fillMaxSize())
              if (item.durationMs > 0L) {
                Text(
                  formatDurationMs(item.durationMs),
                  color = Color.White,
                  style = MaterialTheme.typography.labelSmall,
                  modifier =
                    Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(6.dp))
                      .background(Color.Black.copy(alpha = 0.78f)).padding(horizontal = 5.dp, vertical = 2.dp)
                )
              }
            }
            Text(
              item.title,
              style = MaterialTheme.typography.titleSmall,
              maxLines = 3,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f).padding(start = 12.dp, top = 2.dp)
            )
            var sheet by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            Icon(
              androidx.compose.material.icons.Icons.Rounded.MoreVert,
              "More options",
              tint = colors.onSurfaceVariant,
              modifier = Modifier.clip(CircleShape).clickable { sheet = true }.padding(8.dp).size(20.dp)
            )
            if (sheet) com.example.ui.components.VideoOptionsSheet(item = item, onDismiss = { sheet = false })
          }
        }
      } else {
        itemsIndexed(shownItems, key = { _, it -> it.id }) { index, item ->
          FlowVideoFeedCard(
            item = item,
            fullBleed = true,
            onPlay = { onPlayQueue(shownItems, index) },
            onAddToQueue = { onAddToQueue(item) }
          )
        }
      }

      item(key = "channel_footer") {
        Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
          when {
            state.loading -> CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
            tabLabel == "About" -> Unit
            tabLabel == "Posts" && state.posts.isNotEmpty() -> Unit
            state.items.isEmpty() && state.playlists.isEmpty() ->
              Text("Nothing in this section.", color = colors.onSurfaceVariant)
          }
        }
      }
    }
  }
}

@Composable
private fun TopButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
  Box(
    modifier = Modifier.size(42.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.28f)).clickable(onClick = onClick),
    contentAlignment = Alignment.Center
  ) { Icon(icon, contentDescription = label, tint = Color.White) }
}

/** The top of an open playlist or course: picture, name, count and length, Play all / Shuffle, actions and sort. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PlaylistHeader(
  name: String,
  info: ChannelPlaylist?,
  channel: String,
  items: List<PlexoMediaItem>,
  loading: Boolean,
  sort: String,
  onSort: (String) -> Unit,
  onPlayAll: () -> Unit,
  onShuffle: () -> Unit,
  onDownloadAll: () -> Unit,
  onSave: () -> Unit,
  onQueueAll: () -> Unit,
  onShare: () -> Unit
) {
  val colors = MaterialTheme.colorScheme
  val totalMs = items.sumOf { it.durationMs.coerceAtLeast(0L) }
  val hours = totalMs / 3_600_000
  val mins = (totalMs / 60_000) % 60
  val count = if (items.isNotEmpty()) items.size.toLong() else info?.count ?: 0L
  var sortOpen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
  val cover = info?.thumbnail ?: items.firstOrNull()?.thumbnailPath
  Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    // Cover with a soft glow of its own colours behind it.
    Box(Modifier.fillMaxWidth().padding(top = 6.dp)) {
      ThumbImage(
        cover, null,
        Modifier.matchParentSize().padding(horizontal = 18.dp).padding(top = 14.dp)
          .blur(36.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded).alpha(0.55f)
      )
      Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(24.dp)).background(colors.surfaceVariant)) {
        ThumbImage(cover, name, Modifier.fillMaxSize())
        if (count > 0) {
          Text(
            "$count videos",
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).clip(RoundedCornerShape(50))
              .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 10.dp, vertical = 4.dp)
          )
        }
      }
    }
    Text(name, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
    Text(
      listOfNotNull(
        channel.takeIf { it.isNotBlank() },
        if (count > 0) "$count videos" else null,
        if (totalMs > 0) (if (hours > 0) "$hours hr $mins min" else "$mins min") else null
      ).joinToString(" · "),
      style = MaterialTheme.typography.bodyMedium,
      color = colors.onSurfaceVariant
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(50))
          .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(com.example.ui.theme.FlowCyan, colors.primary)))
          .clickable(enabled = !loading, onClick = onPlayAll),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Icon(androidx.compose.material.icons.Icons.Rounded.PlayArrow, null, tint = Color.White)
        Text(" Play all", color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold))
      }
      com.example.ui.theme.PlexoSurfaceCard(
        modifier = Modifier.weight(1f).height(50.dp),
        cornerRadius = 25.dp,
        onClick = { if (!loading) onShuffle() }
      ) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
          Icon(androidx.compose.material.icons.Icons.Rounded.Shuffle, null, tint = colors.onSurface)
          Text(" Shuffle", color = colors.onSurface, style = MaterialTheme.typography.titleMedium)
        }
      }
    }
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      item { PlaylistAction(androidx.compose.material.icons.Icons.Rounded.Download, "Download all", Color(0xFF22C55E), onDownloadAll) }
      item { PlaylistAction(androidx.compose.material.icons.Icons.Rounded.BookmarkBorder, "Save", Color(0xFF6366F1), onSave) }
      item { PlaylistAction(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.PlaylistAdd, "Queue all", Color(0xFFF59E0B), onQueueAll) }
      item { PlaylistAction(androidx.compose.material.icons.Icons.Rounded.Share, "Share", Color(0xFFEC4899), onShare) }
      item { PlaylistAction(androidx.compose.material.icons.Icons.Rounded.KeyboardArrowDown, "Sort: $sort", com.example.ui.theme.FlowCyan) { sortOpen = !sortOpen } }
    }
    androidx.compose.animation.AnimatedVisibility(visible = sortOpen) {
      androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Manual", "Reverse", "Most popular", "Longest", "Shortest", "A–Z").forEach { o ->
          val on = o == sort
          Text(
            o,
            style = MaterialTheme.typography.labelLarge,
            color = if (on) colors.onPrimary else colors.onSurface,
            modifier = Modifier.clip(RoundedCornerShape(50))
              .background(if (on) colors.primary else colors.onSurface.copy(alpha = 0.10f))
              .clickable { onSort(o); sortOpen = false }
              .padding(horizontal = 14.dp, vertical = 7.dp)
          )
        }
      }
    }
  }
}

@Composable
private fun PlaylistAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color, onClick: () -> Unit) {
  com.example.ui.theme.PlexoSurfaceCard(cornerRadius = 50.dp, onClick = onClick) {
    Row(Modifier.padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.size(28.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
      }
      Text(" $label", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    }
  }
}

private val DL_QUALITIES = listOf("Best", "1080p", "720p", "480p", "360p", "Audio only")

/** Pick one quality for the whole playlist, or a quality for each video. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PlaylistDownloadSheet(
  name: String,
  items: List<PlexoMediaItem>,
  onDismiss: () -> Unit,
  onDownload: (String, Map<String, String>) -> Unit
) {
  val colors = MaterialTheme.colorScheme
  var group by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("720p") }
  var each by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
  val per = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
  androidx.compose.material3.ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = colors.background,
    shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
  ) {
    androidx.compose.foundation.lazy.LazyColumn(
      Modifier.fillMaxWidth().padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
      contentPadding = PaddingValues(bottom = 24.dp)
    ) {
      item {
        Text("Download playlist", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        Text(
          if (items.isNotEmpty()) "$name · ${items.size} videos" else name,
          style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant
        )
      }
      item {
        Text("QUALITY FOR ALL", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = colors.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          DL_QUALITIES.forEach { q -> QualityChip(q, group == q) { group = q } }
        }
        Text(
          "If a video doesn't have this quality, the closest lower one is saved.",
          style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
          modifier = Modifier.padding(top = 6.dp)
        )
      }
      if (items.isNotEmpty()) {
        item {
          com.example.ui.theme.PlexoSurfaceCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth(), onClick = { each = !each }) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
              Column(Modifier.weight(1f)) {
                Text("Choose for each video", style = MaterialTheme.typography.titleMedium)
                Text("Videos you don't change use the quality above", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
              }
              androidx.compose.material3.Switch(checked = each, onCheckedChange = { each = it })
            }
          }
        }
      }
      if (each) {
        items(items, key = { "dlq_" + it.id }) { v ->
          var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
          val mine = per[v.id] ?: group
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(96.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(colors.surfaceVariant)) {
              com.example.ui.components.ThumbImage(v.thumbnailPath, v.title, Modifier.fillMaxSize())
            }
            Text(
              v.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
              overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
            )
            Box {
              QualityChip(mine + " ▾", per.containsKey(v.id)) { open = true }
              androidx.compose.material3.DropdownMenu(
                expanded = open, onDismissRequest = { open = false },
                shape = RoundedCornerShape(18.dp), containerColor = colors.surfaceContainerHigh
              ) {
                DL_QUALITIES.forEach { q ->
                  androidx.compose.material3.DropdownMenuItem(text = { Text(q) }, onClick = { per[v.id] = q; open = false })
                }
              }
            }
          }
        }
      }
      item {
        Row(
          Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(50))
            .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(com.example.ui.theme.FlowCyan, colors.primary)))
            .clickable { onDownload(group, if (each) per.toMap() else emptyMap()) },
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Icon(androidx.compose.material.icons.Icons.Rounded.Download, null, tint = Color.White)
          Text(
            if (items.isNotEmpty()) " Download ${items.size} videos" else " Download all",
            color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
          )
        }
      }
    }
  }
}

@Composable
private fun QualityChip(label: String, on: Boolean, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Text(
    label,
    style = MaterialTheme.typography.labelLarge,
    color = if (on) colors.onPrimary else colors.onSurface,
    modifier = Modifier.clip(RoundedCornerShape(50))
      .background(if (on) colors.primary else colors.onSurface.copy(alpha = 0.10f))
      .clickable(onClick = onClick)
      .padding(horizontal = 14.dp, vertical = 8.dp)
  )
}
