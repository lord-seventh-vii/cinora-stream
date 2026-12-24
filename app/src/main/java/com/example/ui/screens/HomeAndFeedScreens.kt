package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.alpha
import com.example.plugins.InstalledPlugin
import com.example.ui.ChannelRef
import com.example.ui.components.PluginIcon
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.SubscriptionEntity
import com.example.data.WatchHistoryEntity
import com.example.player.MediaKind
import com.example.player.PlexoMediaItem
import com.example.player.formatDurationMs
import com.example.ui.components.FlowVideoFeedCard
import com.example.ui.theme.FlowCyan
import com.example.ui.theme.PlexoSurfaceCard
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeFeedScreen(
  emptyTopics: List<String> = emptyList(),
  items: List<PlexoMediaItem>,
  continueWatching: List<WatchHistoryEntity>,
  smartRankingEnabled: Boolean,
  isLoadingFeed: Boolean,
  isRefreshing: Boolean,
  unifiedSearchResults: List<PlexoMediaItem>,
  isSearching: Boolean,
  searchQuery: String,
  homeChips: List<com.example.ui.HomeChip> = emptyList(),
  selectedChip: String? = null,
  chipItems: List<PlexoMediaItem> = emptyList(),
  chipLoading: Boolean = false,
  onSelectChip: (String?) -> Unit = {},
  topContentPadding: Dp = 0.dp,
  searchChannels: List<ChannelRef> = emptyList(),
  onOpenChannel: (ChannelRef) -> Unit = {},
  channelCards: List<com.example.plugins.ChannelResult> = emptyList(),
  subscribedNames: Set<String> = emptySet(),
  onToggleChannelSub: (com.example.plugins.ChannelResult) -> Unit = {},
  onRefreshFeed: () -> Unit,
  onOpenPluginsTab: () -> Unit,
  onToggleSmartRanking: () -> Unit,
  onResumeHistory: (WatchHistoryEntity) -> Unit,
  onPlayQueue: (List<PlexoMediaItem>, Int) -> Unit,
  onAddToQueue: (PlexoMediaItem) -> Unit,
  bottomContentPadding: Dp,
  feedSources: List<InstalledPlugin>,
  hiddenSources: Set<String>,
  onToggleSource: (String) -> Unit,
  isLoadingMore: Boolean,
  onLoadMore: () -> Unit,
  onLoadMoreSearch: () -> Unit = {},
  onLoadMoreChip: () -> Unit = {},
  scrollToTop: Int = 0,
  modifier: Modifier = Modifier
) {
  val colors = MaterialTheme.colorScheme
  var filter by remember { mutableStateOf("All") }
  val listState = rememberLazyListState()
  // Autoplay: after the list settles, the video card nearest the middle of the screen plays.
  val autoplayCtx = androidx.compose.ui.platform.LocalContext.current
  val autoplayMode by com.example.core.Bloom.autoplay.collectAsState()
  val autoplayBlocked by com.example.ui.components.HomeAutoplay.blocked.collectAsState()
  androidx.compose.runtime.LaunchedEffect(listState, autoplayMode, autoplayBlocked, searchQuery) {
    androidx.compose.runtime.snapshotFlow {
      val info = listState.layoutInfo
      val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2
      val center = info.visibleItemsInfo
        .filter { it.contentType == "media_card" || it.contentType == "compact_card" }
        .minByOrNull { kotlin.math.abs(it.offset + it.size / 2 - mid) }
      if (listState.isScrollInProgress) null else center?.key as? String
    }.collect { key ->
      com.example.ui.components.HomeAutoplay.activeId.value = null
      if (key == null || autoplayBlocked || searchQuery.isNotBlank() || !com.example.ui.components.HomeAutoplay.allowed(autoplayCtx)) return@collect
      kotlinx.coroutines.delay(700)
      com.example.ui.components.HomeAutoplay.activeId.value = key
    }
  }
  androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.example.ui.components.HomeAutoplay.activeId.value = null } }
  // Scrolling search results closes the keyboard, like other apps.
  val scrollFocus = androidx.compose.ui.platform.LocalFocusManager.current
  val scrollKeyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
  androidx.compose.runtime.LaunchedEffect(listState.isScrollInProgress) {
    if (listState.isScrollInProgress && searchQuery.isNotBlank()) { scrollKeyboard?.hide(); scrollFocus.clearFocus() }
  }
  // Tapping the open tab again scrolls back to the top.
  val seenScrollTop = androidx.compose.runtime.remember { intArrayOf(scrollToTop) }
  androidx.compose.runtime.LaunchedEffect(scrollToTop) {
    if (scrollToTop != seenScrollTop[0]) {
      seenScrollTop[0] = scrollToTop
      runCatching { listState.animateScrollToItem(0) }
    }
  }

  val chipActive = searchQuery.isBlank() && selectedChip != null
  val baseItems = if (searchQuery.isNotBlank()) unifiedSearchResults else if (chipActive) chipItems else items
  val homeLayout by com.example.core.Bloom.homeLayout.collectAsState()
  val finishRow by com.example.core.Bloom.finishRow.collectAsState()
  val minutesOn by com.example.core.Bloom.tenMinutes.collectAsState()
  // "I've got … minutes": only videos that fit in the time you have (0 = any length).
  val minutes by com.example.ui.HomePicks.minutes.collectAsState()
  val moodNow by com.example.reco.Reco.mood.collectAsState()
  val picksOn = searchQuery.isBlank() && selectedChip == null && (moodNow != null || (minutesOn && minutes > 0))
  val filteredItems =
    remember(baseItems, filter, minutes, minutesOn, searchQuery) {
      // Never the same video twice (repeated items would crash the list).
      baseItems.distinctBy { it.id }.filter { item ->
        val fits = !minutesOn || minutes == 0 || searchQuery.isNotBlank() || (item.durationMs in 1L..(minutes * 60_000L))
        fits && when (filter) {
          "Videos" -> item.kind == MediaKind.VIDEO
          "Shorts" -> item.kind == MediaKind.SHORT
          else -> true
        }
      }
    }
  // Continue watching (the view model already keeps only real, unfinished videos, best first).
  val finishItems = if (finishRow) continueWatching else emptyList()

  val filterChips = remember { listOf("All", "Videos", "Shorts") }

  // Endless feed: when the last few cards come into view, fetch the next page from every add-on.
  LaunchedEffect(listState, searchQuery, filteredItems.isNotEmpty()) {
    snapshotFlow {
      val info = listState.layoutInfo
      (info.visibleItemsInfo.lastOrNull()?.index ?: 0) to info.totalItemsCount
    }.collect { (last, total) ->
      // Every list is endless: Home, a topic chip, and search results.
      if (filteredItems.isNotEmpty() && total > 0 && last >= total - 6) {
        when {
          searchQuery.isNotBlank() -> onLoadMoreSearch()
          chipActive -> onLoadMoreChip()
          else -> onLoadMore()
        }
      }
    }
  }

  val recoOn by com.example.reco.Reco.enabled.collectAsState()
  val onlyMineSwitch by com.example.core.Bloom.onlyMyTopics.collectAsState()
  val recoProfile by com.example.reco.Reco.profile.collectAsState()
  val onlyNoTopics = onlyMineSwitch && recoOn && !com.example.reco.Reco.hasInterests(recoProfile)
  PullToRefreshBox(
    isRefreshing = isRefreshing,
    onRefresh = onRefreshFeed,
    modifier = modifier.fillMaxSize().testTag("home_pull_to_refresh")
  ) {
    LazyColumn(
      state = listState,
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(top = 8.dp + topContentPadding, bottom = bottomContentPadding),
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      if (searchQuery.isBlank() && homeChips.isNotEmpty()) {
        item(key = "home_chips", contentType = "chip_bar") {
          LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            item(key = "chip_all") {
              TopicChip("All", selectedChip == null) { onSelectChip(null) }
            }
            items(homeChips.distinctBy { it.label }, key = { "chip_" + it.label }) { chip ->
              TopicChip(chip.label, selectedChip == chip.label) { onSelectChip(chip.label) }
            }
          }
        }
      }
      if (searchQuery.isBlank() && !chipActive && !picksOn) item(key = "home_binge", contentType = "binge_row") { com.example.ui.binge.BingeHomeRow(onPlayQueue) }
      if (searchQuery.isBlank() && recoOn && !chipActive) item(key = "home_moods", contentType = "mood_bar") { com.example.ui.reco.MoodChips() }
      // "Only my topics" is on but no topic has been added: say so (Home shows nothing else).
      if (searchQuery.isBlank() && !chipActive && onlyNoTopics) {
        item(key = "home_only_no_topics", contentType = "notice") {
          Text(
            "\"Only my topics\" is on, but you haven't added a topic yet. Add one in Settings → Recommendations to see videos here.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
              .clip(RoundedCornerShape(16.dp)).background(colors.primary.copy(alpha = 0.10f)).padding(16.dp)
          )
        }
      }
      // A topic you chose found nothing: say so, instead of quietly showing other videos.
      if (searchQuery.isBlank() && !chipActive && emptyTopics.isNotEmpty()) {
        item(key = "home_empty_topics", contentType = "notice") {
          Text(
            "No videos found for " + emptyTopics.joinToString(", ") { "\"$it\"" } + " yet. Try another spelling or a broader word in Settings → Recommendations.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth()
              .clip(RoundedCornerShape(14.dp)).background(colors.onSurface.copy(alpha = 0.06f)).padding(12.dp)
          )
        }
      }
      if (searchQuery.isBlank() && minutesOn) {
        item(key = "home_minutes", contentType = "minutes_bar") {
          LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "min_label") {
              Text("⏱ I've got", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
            }
            items(listOf(5, 10, 20, 30, 60), key = { "min_$it" }) { m ->
              TopicChip(if (m == 60) "1 hour" else "$m min", minutes == m) { com.example.ui.HomePicks.minutes.value = if (minutes == m) 0 else m }
            }
          }
        }
      }

      // The "Unified Search across Plugins" header only appears once add-ons are released.
      if (searchQuery.isNotBlank() && com.example.core.Features.ADDONS) {
        item(key = "search_banner") {
          PlexoSurfaceCard(
            cornerRadius = 18.dp,
            highlighted = true,
            modifier = Modifier.padding(horizontal = 16.dp)
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text(
                text = "Unified Search across Plugins (${filteredItems.size})",
                style = MaterialTheme.typography.titleSmall
              )
              if (isSearching) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
              }
            }
          }
        }
        if (searchChannels.isNotEmpty()) {
          item(key = "search_channels", contentType = "channels_row") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text(
                text = "Channels",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp)
              )
              LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
              ) {
                items(searchChannels.distinctBy { it.pluginId + "|" + it.name }, key = { it.pluginId + "|" + it.name }) { ch ->
                  Column(
                    modifier = Modifier.width(76.dp).clickable { onOpenChannel(ch) },
                    horizontalAlignment = Alignment.CenterHorizontally
                  ) {
                    // The channel's own profile picture; the add-on logo only when there is none.
                    val pic = ch.avatar ?: channelCards.firstOrNull { it.name.equals(ch.name, true) }?.avatar
                    if (pic != null) {
                      AsyncImage(
                        model = pic,
                        contentDescription = ch.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                      )
                    } else {
                      PluginIcon(pluginId = ch.pluginId, fallbackName = ch.name, size = 56.dp)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                      ch.name,
                      style = MaterialTheme.typography.labelSmall,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis
                    )
                  }
                }
              }
            }
          }
        }
      } else {
        if (finishItems.isNotEmpty() && !chipActive && minutes == 0) {
          item(key = "continue_watching_section", contentType = "continue_row") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              com.example.ui.kit.SectionTitle(Icons.Rounded.History, "Continue watching")
              LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
              ) {
                items(finishItems.distinctBy { it.mediaId }, key = { "cw_${it.mediaId}" }) { entry ->
                  ContinueWatchingCard(
                    entry = entry,
                    onClick = { onResumeHistory(entry) }
                  )
                }
              }
            }
          }
        }
      }

      val loadingNow = (isLoadingFeed && searchQuery.isBlank()) || chipLoading || (isSearching && searchQuery.isNotBlank())
      if (filteredItems.isEmpty() && loadingNow) {
        // While loading: just a small happy animation, no text.
        item(key = "home_loading", contentType = "loading") {
          com.example.ui.components.CuteLoader(Modifier.fillMaxWidth().padding(top = 48.dp, bottom = 48.dp))
        }
      }
      if (filteredItems.isEmpty() && !loadingNow && !(onlyNoTopics && searchQuery.isBlank() && !chipActive)) {
        item(key = "home_empty", contentType = "empty") {
          PlexoSurfaceCard(
            cornerRadius = 24.dp,
            modifier = Modifier.padding(horizontal = 16.dp)
          ) {
            run {
              Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
              ) {
                Icon(
                  imageVector = Icons.Filled.VideoLibrary,
                  contentDescription = null,
                  tint = colors.primary,
                  modifier = Modifier.size(40.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                  text = if (searchQuery.isNotBlank()) "No matching results"
                    else if (picksOn) "No " + com.example.ui.HomePicks.describe(moodNow, if (minutesOn) minutes else 0) + " found"
                    else "Feed unavailable right now",
                  style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                  text =
                    if (searchQuery.isNotBlank()) "Check your connection and retry, or adjust your search."
                    else if (picksOn) "Pull down to try again, or pick another chip."
                    else "Swipe down to refresh, try Search above, or manage your addons on the Plugins tab.",
                  style = MaterialTheme.typography.bodySmall,
                  color = colors.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (searchQuery.isNotBlank()) {
                  OutlinedButton(onClick = onRefreshFeed, modifier = Modifier.testTag("search_retry_btn")) {
                    Text("Retry Search")
                  }
                } else if (picksOn) {
                  OutlinedButton(onClick = onRefreshFeed) { Text("Try again") }
                } else {
                  OutlinedButton(onClick = onOpenPluginsTab, modifier = Modifier.testTag("home_empty_plugins_btn")) {
                    Text("Open Plugins")
                  }
                }
              }
            }
          }
        }
      } else {
        // In search, matching channels appear as cards after the first video, like YouTube.
        val cardsHere = if (searchQuery.isNotBlank() && filteredItems.isNotEmpty()) channelCards.distinctBy { it.url }.take(3) else emptyList()
        val splitAt = if (cardsHere.isNotEmpty()) 1 else 0
        if (splitAt == 1) {
          item(key = filteredItems.first().id, contentType = "media_card") {
            FlowVideoFeedCard(
              item = filteredItems.first(),
              fullBleed = true,
              onPlay = { onPlayQueue(filteredItems, 0) },
              onAddToQueue = { onAddToQueue(filteredItems.first()) },
              onRemove = null
            )
          }
          items(cardsHere, key = { "chcard_" + it.url }, contentType = { "channel_card" }) { c ->
            SearchChannelCard(
              c = c,
              subscribed = c.name.lowercase() in subscribedNames,
              onSubscribe = { onToggleChannelSub(c) },
              onOpen = { onOpenChannel(ChannelRef(c.name, c.pluginId, c.url, c.sourceLabel, c.avatar)) }
            )
          }
        }
        if (homeLayout == "grid") {
          // Grid: two videos side by side.
          val rest = filteredItems.drop(splitAt)
          items(rest.chunked(2), key = { "grid_" + it.first().id }, contentType = { "grid_row" }) { pair ->
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              pair.forEach { item ->
                Box(Modifier.weight(1f)) {
                  com.example.ui.components.GridVideoCard(item) { onPlayQueue(filteredItems, filteredItems.indexOf(item).coerceAtLeast(0)) }
                }
              }
              if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
          }
        } else itemsIndexed(
          items = filteredItems.drop(splitAt),
          key = { _, item -> item.id },
          contentType = { _, _ -> if (homeLayout == "compact") "compact_card" else "media_card" }
        ) { index, item ->
          val card: @Composable () -> Unit = {
            if (homeLayout == "compact") {
              com.example.ui.components.CompactVideoRow(item) { onPlayQueue(filteredItems, index + splitAt) }
            } else FlowVideoFeedCard(
              item = item,
              fullBleed = true,
              onPlay = { onPlayQueue(filteredItems, index + splitAt) },
              onAddToQueue = { onAddToQueue(item) },
              onRemove = null
            )
          }
          if (searchQuery.isBlank()) com.example.ui.reco.SwipeFeedback(item) { card() } else card()
        }
        if (filteredItems.isNotEmpty()) {
          item(key = "home_loading_more", contentType = "loading_more") {
            Box(
              modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
              contentAlignment = Alignment.Center
            ) {
              CircularProgressIndicator(
                modifier = Modifier.size(26.dp).alpha(if (isLoadingMore) 1f else 0.35f),
                strokeWidth = 2.5.dp
              )
            }
          }
        }
      }

    }
    // 1.2 one-time tips: swipe cards first, then autoplay the first time a video plays by itself.
    val tipsSeen by com.example.ui.Tips.seen.collectAsState()
    val playingNow by com.example.ui.components.HomeAutoplay.activeId.collectAsState()
    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = bottomContentPadding + 12.dp)) {
      com.example.ui.TipOnce(
        "swipe", "Swipe a video left to save it to Watch later, or right for Not interested.",
        visible = searchQuery.isBlank() && filteredItems.isNotEmpty()
      )
      com.example.ui.TipOnce(
        "autoplay", "This video plays by itself, muted. Tap \"Tap for sound\" to hear it, tap the video to keep watching from here, or slide along its bottom edge to flip through it.",
        visible = "swipe" in tipsSeen && playingNow != null
      )
      com.example.ui.TipOnce(
        "binge", "New: tap Binge Buddy under any episode. It keeps the whole series in order and downloads the next episode when you finish one.",
        visible = "swipe" in tipsSeen && playingNow == null && searchQuery.isBlank() && com.example.core.Bloom.bingeBuddy.collectAsState().value
      )
    }
  }
}

@Composable
private fun ContinueWatchingCard(
  entry: WatchHistoryEntity,
  onClick: () -> Unit
) {
  val colors = MaterialTheme.colorScheme
  val progress =
    if (entry.durationMs > 0L) (entry.lastPositionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0.03f, 1f)
    else 0.1f

  PlexoSurfaceCard(
    cornerRadius = 20.dp,
    onClick = onClick,
    modifier = Modifier.width(210.dp).testTag("continue_card_${entry.mediaId}")
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(Brush.linearGradient(listOf(colors.primaryContainer, colors.secondaryContainer))),
        contentAlignment = Alignment.Center
      ) {
        if (!entry.thumbnailPath.isNullOrBlank()) {
          val model: Any =
            if (entry.thumbnailPath.startsWith("http")) entry.thumbnailPath
            else File(entry.thumbnailPath)
          AsyncImage(
            model = model,
            contentDescription = entry.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
          )
        } else {
          Icon(Icons.Filled.Videocam, contentDescription = null, tint = colors.onPrimaryContainer)
        }
        // × : take it out of this row.
        Box(
          modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp).clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable { com.example.core.ContinueHidden.hide(entry.mediaId) },
          contentAlignment = Alignment.Center
        ) {
          Icon(Icons.Filled.Close, contentDescription = "Remove from Continue watching", tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Box(
          modifier =
            Modifier
              .align(Alignment.BottomEnd)
              .padding(6.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(Color.Black.copy(alpha = 0.72f))
              .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
          Text(
            text = "${formatDurationMs(entry.lastPositionMs)} left off",
            style = MaterialTheme.typography.labelSmall,
            color = FlowCyan
          )
        }
      }
      LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth().height(3.dp),
        color = FlowCyan,
        trackColor = colors.surfaceVariant
      )
      Column(modifier = Modifier.padding(10.dp)) {
        Text(
          text = entry.title,
          style = MaterialTheme.typography.titleSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Text(
          text = entry.creator,
          style = MaterialTheme.typography.labelSmall,
          color = colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreAndSubsScreen(
  isExplore: Boolean,
  isRefreshing: Boolean,
  pluginItems: List<PlexoMediaItem>,
  subscriptions: List<SubscriptionEntity>,
  subscribedFeedItems: List<PlexoMediaItem>,
  onRefreshFeed: () -> Unit,
  onUnsubscribe: (SubscriptionEntity) -> Unit,
  onOpenPluginsTab: () -> Unit,
  onPlayQueue: (List<PlexoMediaItem>, Int) -> Unit,
  onAddToQueue: (PlexoMediaItem) -> Unit,
  bottomContentPadding: Dp,
  modifier: Modifier = Modifier
) {
  val colors = MaterialTheme.colorScheme
  val categories = remember(pluginItems) {
    listOf("All") + pluginItems.map { it.category }.distinct().filter { it.isNotBlank() }
  }
  var selectedCategory by remember { mutableStateOf("All") }
  var selectedCreatorFilter by remember { mutableStateOf<String?>(null) }

  val shown =
    remember(pluginItems, selectedCategory) {
      if (selectedCategory == "All") pluginItems else pluginItems.filter { it.category == selectedCategory }
    }

  val filteredSubFeed =
    remember(subscribedFeedItems, selectedCreatorFilter) {
      if (selectedCreatorFilter == null) subscribedFeedItems
      else subscribedFeedItems.filter { it.creator == selectedCreatorFilter }
    }

  PullToRefreshBox(
    isRefreshing = isRefreshing,
    onRefresh = onRefreshFeed,
    modifier = modifier.fillMaxSize().testTag(if (isExplore) "explore_pull_to_refresh" else "subs_pull_to_refresh")
  ) {
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomContentPadding),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      if (isExplore && shown.isNotEmpty()) {
        item(key = "explore_categories") {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(categories, key = { it }) { cat ->
              FilterChip(
                selected = selectedCategory == cat,
                onClick = { selectedCategory = cat },
                label = { Text(cat) }
              )
            }
          }
        }
        itemsIndexed(items = shown, key = { _, it -> "exp_${it.id}" }) { idx, item ->
          FlowVideoFeedCard(
            item = item,
            onPlay = { onPlayQueue(shown, idx) },
            onAddToQueue = { onAddToQueue(item) }
          )
        }
      } else if (!isExplore && subscriptions.isNotEmpty()) {
        item(key = "subs_creators_strip") {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = "Subscribed Creators (${subscriptions.size})",
              style = MaterialTheme.typography.titleMedium
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              item(key = "sub_all") {
                FilterChip(
                  selected = selectedCreatorFilter == null,
                  onClick = { selectedCreatorFilter = null },
                  label = { Text("All") },
                  modifier = Modifier.testTag("subs_filter_all")
                )
              }
              items(subscriptions, key = { it.creatorKey }) { sub ->
                FilterChip(
                  selected = selectedCreatorFilter == sub.creatorName,
                  onClick = {
                    selectedCreatorFilter =
                      if (selectedCreatorFilter == sub.creatorName) null else sub.creatorName
                  },
                  label = { Text(sub.creatorName) },
                  trailingIcon = {
                    Icon(
                      imageVector = Icons.Filled.Close,
                      contentDescription = "Unsubscribe",
                      modifier = Modifier.size(16.dp)
                    )
                  },
                  modifier = Modifier.testTag("subs_chip_${sub.creatorName}")
                )
              }
            }
            if (selectedCreatorFilter != null) {
              val activeSub = subscriptions.firstOrNull { it.creatorName == selectedCreatorFilter }
              if (activeSub != null) {
                OutlinedButton(
                  onClick = {
                    onUnsubscribe(activeSub)
                    selectedCreatorFilter = null
                  },
                  modifier = Modifier.testTag("unsubscribe_active_btn")
                ) {
                  Text("Unsubscribe from ${activeSub.creatorName}")
                }
              }
            }
          }
        }

        if (filteredSubFeed.isEmpty()) {
          item(key = "subs_feed_empty") {
            PlexoSurfaceCard(cornerRadius = 22.dp) {
              Text(
                text = "No active stream items found for your subscribed creators right now. Swipe down to refresh or check that their plugin is enabled on the Plugins tab.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(18.dp)
              )
            }
          }
        } else {
          itemsIndexed(items = filteredSubFeed, key = { _, it -> "sub_${it.id}" }) { idx, item ->
            FlowVideoFeedCard(
              item = item,
              onPlay = { onPlayQueue(filteredSubFeed, idx) },
              onAddToQueue = { onAddToQueue(item) }
            )
          }
        }
      } else {
        item {
          PlexoSurfaceCard(cornerRadius = 26.dp, highlighted = true) {
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
              Icon(
                imageVector = if (isExplore) Icons.Filled.Explore else Icons.Filled.Subscriptions,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(36.dp)
              )
              Spacer(modifier = Modifier.height(10.dp))
              Text(
                text = if (isExplore) "Explore & Trending" else "Cross-Plugin Subscriptions",
                style = MaterialTheme.typography.headlineSmall
              )
              Spacer(modifier = Modifier.height(6.dp))
              Text(
                text =
                  if (isExplore) {
                    "Swipe down to refresh trending streams, or install addons and custom website plugins on the Plugins tab."
                  } else {
                    "Open any video and tap Subscribe to follow creators from YouTube or any plugin in your private chronological feed."
                  },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
              )
              Spacer(modifier = Modifier.height(14.dp))
              Button(
                onClick = onOpenPluginsTab,
                modifier = Modifier.testTag(if (isExplore) "explore_plugins_btn" else "subs_plugins_btn")
              ) {
                Text("Open Plugins")
              }
            }
          }
        }
      }

      if (!isExplore) {
        val shownIds = filteredSubFeed.map { it.id }.toSet()
        val more = pluginItems.filter { it.id !in shownIds }
        if (more.isNotEmpty()) {
          item(key = "subs_more_header") {
            Text(
              text = "From your add-ons",
              style = MaterialTheme.typography.titleMedium,
              modifier = Modifier.padding(top = 4.dp)
            )
          }
          itemsIndexed(items = more, key = { _, it -> "more_${it.id}" }) { idx, item ->
            FlowVideoFeedCard(
              item = item,
              onPlay = { onPlayQueue(more, idx) },
              onAddToQueue = { onAddToQueue(item) }
            )
          }
        }
      }
    }
  }
}

/** Rounded outline chip for the home topics row. */
@Composable
private fun TopicChip(label: String, selected: Boolean, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Text(
    text = label,
    style = MaterialTheme.typography.titleSmall,
    color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
    maxLines = 1,
    modifier =
      Modifier
        .clip(RoundedCornerShape(14.dp))
        .background(if (selected) colors.primaryContainer else Color.Transparent)
        .border(1.5.dp, if (selected) Color.Transparent else colors.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 9.dp)
  )
}

private fun compactCount(n: Long): String =
  when {
    n >= 1_000_000_000 -> String.format(java.util.Locale.US, "%.1fB", n / 1e9).replace(".0B", "B")
    n >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", n / 1e6).replace(".0M", "M")
    n >= 1_000 -> String.format(java.util.Locale.US, "%.1fK", n / 1e3).replace(".0K", "K")
    else -> n.toString()
  }

/** A channel result in search: big profile picture, name, counts, Subscribe and View channel. */
@Composable
private fun SearchChannelCard(
  c: com.example.plugins.ChannelResult,
  subscribed: Boolean,
  onSubscribe: () -> Unit,
  onOpen: () -> Unit
) {
  val colors = MaterialTheme.colorScheme
  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .padding(vertical = 4.dp)
        .background(colors.primary.copy(alpha = 0.07f))
        .clickable(onClick = onOpen)
        .padding(horizontal = 16.dp, vertical = 18.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(
        modifier = Modifier.size(84.dp).clip(CircleShape).background(colors.onSurface.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center
      ) {
        Text(c.name.take(1).uppercase(), style = MaterialTheme.typography.headlineMedium, color = colors.onSurfaceVariant)
        if (c.avatar != null) {
          AsyncImage(model = c.avatar, contentDescription = c.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
      }
      Column(modifier = Modifier.weight(1f).padding(start = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            c.name,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
          )
          if (c.verified) Text("  ✓", color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
        }
        val facts =
          listOfNotNull(
            c.subscribers.takeIf { it >= 0 }?.let { compactCount(it) + " subscribers" },
            c.videos.takeIf { it >= 0 }?.let { compactCount(it) + " videos" }
          ).joinToString(" · ")
        if (facts.isNotBlank()) {
          Text(facts, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1)
        }
      }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      if (subscribed) {
        OutlinedButton(onClick = onSubscribe, modifier = Modifier.weight(1f).height(46.dp)) { Text("Subscribed") }
      } else {
        Button(
          onClick = onSubscribe,
          modifier = Modifier.weight(1f).height(46.dp),
          colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = colors.onSurface, contentColor = colors.surface)
        ) { Text("Subscribe") }
      }
      OutlinedButton(onClick = onOpen, modifier = Modifier.weight(1f).height(46.dp)) { Text("View channel") }
    }
  }
}
