package com.example.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.WatchHistoryEntity
import com.example.player.PlexoMediaItem
import com.example.plugins.InstalledPlugin
import com.example.ui.components.PluginIcon
import com.example.ui.components.PreviewVideo
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.abs

private val ROW_TITLES =
  listOf("Popular Now", "Recommended For You", "Trending", "Fresh Picks", "Keep Exploring", "Worth A Watch")

private fun thumbModel(path: String?): Any? =
  when {
    path.isNullOrBlank() -> null
    path.startsWith("http") -> path
    else -> File(path)
  }

/** Edge-to-edge home: a carousel of playing hero posters that bleeds under the status bar, then poster rows. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HeroHome(
  items: List<PlexoMediaItem>,
  googleSubVideos: List<PlexoMediaItem> = emptyList(),
  continueWatching: List<WatchHistoryEntity>,
  isLoadingFeed: Boolean,
  isRefreshing: Boolean,
  isLoadingMore: Boolean,
  isDark: Boolean,
  feedSources: List<InstalledPlugin>,
  hiddenSources: Set<String>,
  onToggleSource: (String) -> Unit,
  onRefresh: () -> Unit,
  onLoadMore: () -> Unit,
  onOpenSearch: () -> Unit,
  onToggleTheme: () -> Unit,
  onToggleLayout: () -> Unit = {},
  onPlayQueue: (List<PlexoMediaItem>, Int) -> Unit,
  onResumeHistory: (WatchHistoryEntity) -> Unit,
  bottomContentPadding: Dp,
  scrollToTop: Int = 0,
  modifier: Modifier = Modifier
) {
  val recoOn by com.example.reco.Reco.enabled.collectAsState()
  val colors = MaterialTheme.colorScheme
  // Hero = your Google subscriptions' newest videos first (when signed in), then the personalised feed.
  val heroItems =
    remember(items, googleSubVideos) {
      (googleSubVideos.take(6) + items).distinctBy { it.id }.filter { !it.thumbnailPath.isNullOrBlank() }.take(10)
    }
  val heroIds = remember(heroItems) { heroItems.map { it.id }.toSet() }
  val rowItems = remember(items, heroIds) { items.filter { it.id !in heroIds } }
  val rows = remember(rowItems) { rowItems.chunked(8).filter { it.size >= 3 } }
  val listState = rememberLazyListState()
  // Tapping the open tab again scrolls back to the top.
  val seenScrollTop = androidx.compose.runtime.remember { intArrayOf(scrollToTop) }
  androidx.compose.runtime.LaunchedEffect(scrollToTop) {
    if (scrollToTop != seenScrollTop[0]) {
      seenScrollTop[0] = scrollToTop
      runCatching { listState.animateScrollToItem(0) }
    }
  }

  LaunchedEffect(listState, rows.size) {
    snapshotFlow {
      val info = listState.layoutInfo
      (info.visibleItemsInfo.lastOrNull()?.index ?: 0) to info.totalItemsCount
    }.collect { (last, total) -> if (total > 0 && last >= total - 3) onLoadMore() }
  }

  PullToRefreshBox(
    isRefreshing = isRefreshing,
    onRefresh = onRefresh,
    modifier = modifier.fillMaxSize()
  ) {
    Box(modifier = Modifier.fillMaxSize()) {
      LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomContentPadding + 12.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
      ) {
        item(key = "hero") {
          if (heroItems.isEmpty()) {
            Box(
              modifier = Modifier.fillMaxWidth().height(420.dp),
              contentAlignment = Alignment.Center
            ) {
              if (isLoadingFeed) CircularProgressIndicator(strokeWidth = 2.5.dp)
              else Text("Nothing to show yet. Pull down to refresh.", color = colors.onSurfaceVariant)
            }
          } else {
            HeroCarousel(heroItems = heroItems, onOpen = { idx -> onPlayQueue(heroItems, idx) })
          }
        }

        if (feedSources.size > 1) {
          item(key = "sources") {
            LazyRow(
              contentPadding = PaddingValues(horizontal = 16.dp),
              horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              items(feedSources, key = { "src_${it.manifest.id}" }) { plugin ->
                val on = plugin.manifest.id !in hiddenSources
                Box(
                  modifier =
                    Modifier
                      .size(44.dp)
                      .alpha(if (on) 1f else 0.38f)
                      .clip(CircleShape)
                      .border(2.dp, if (on) colors.primary else colors.outline.copy(alpha = 0.35f), CircleShape)
                      .clickable { onToggleSource(plugin.manifest.id) }
                      .padding(5.dp),
                  contentAlignment = Alignment.Center
                ) {
                  PluginIcon(plugin.manifest.id, plugin.manifest.name, size = 32.dp)
                }
              }
            }
          }
        }

        if (recoOn) item(key = "moods") { com.example.ui.reco.MoodChips() }

        item(key = "binge_row") { com.example.ui.binge.BingeHomeRow(onPlayQueue) }

        if (continueWatching.isNotEmpty() && com.example.core.Bloom.finishRow.value) {
          item(key = "continue") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
              SectionTitle("Continue watching")
              LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
              ) {
                items(continueWatching, key = { "cw_${it.mediaId}" }) { e ->
                  ContinueCard(e) { onResumeHistory(e) }
                }
              }
            }
          }
        }

        itemsIndexed(rows, key = { i, r -> "row_${i}_${r.first().id}" }) { i, row ->
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val title = remember(row) { com.example.reco.Reco.rowTitle(row) } ?: ROW_TITLES[i % ROW_TITLES.size]
            SectionTitle(title)
            LazyRow(
              contentPadding = PaddingValues(horizontal = 16.dp),
              horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              itemsIndexed(row, key = { _, it -> it.id }) { idx, it ->
                PosterCard(it) { onPlayQueue(row, idx) }
              }
            }
          }
        }

        item(key = "more") {
          Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
              modifier = Modifier.size(24.dp).alpha(if (isLoadingMore) 1f else 0.3f),
              strokeWidth = 2.dp
            )
          }
        }
      }

      // Floating search + theme buttons over the hero, below the status bar.
      Row(
        modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        GlassButton(onClick = onOpenSearch) { Icon(Icons.Filled.Search, "Search", tint = Color.White) }
        GlassButton(onClick = onToggleLayout) {
          Icon(androidx.compose.material.icons.Icons.Filled.ViewAgenda, "Classic list layout", tint = Color.White)
        }
        GlassButton(onClick = onToggleTheme) {
          Icon(if (isDark) Icons.Filled.LightMode else Icons.Filled.DarkMode, "Theme", tint = Color.White)
        }
      }
    }
  }
}

@Composable
private fun GlassButton(onClick: () -> Unit, content: @Composable () -> Unit) {
  Box(
    modifier = Modifier.size(42.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.38f)).clickable(onClick = onClick),
    contentAlignment = Alignment.Center
  ) { content() }
}

@Composable
private fun SectionTitle(text: String) {
  Text(
    text = text,
    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    color = MaterialTheme.colorScheme.onBackground,
    modifier = Modifier.padding(horizontal = 16.dp)
  )
}

@Composable
private fun HeroCarousel(heroItems: List<PlexoMediaItem>, onOpen: (Int) -> Unit) {
  val colors = MaterialTheme.colorScheme
  val pagerState = rememberPagerState(pageCount = { heroItems.size })
  val heroHeight = (LocalConfiguration.current.screenHeightDp * 0.66f).dp

  // Keep the carousel moving with a slow, soft cross-fade.
  // Keyed on the settled page: keying on the live page cancelled the slide half-way and left two posters mixed.
  LaunchedEffect(pagerState.settledPage, heroItems.size) {
    if (heroItems.size < 2) return@LaunchedEffect
    delay(8000)
    if (!pagerState.isScrollInProgress) {
      pagerState.animateScrollToPage(
        (pagerState.currentPage + 1) % heroItems.size,
        animationSpec = tween(650, easing = androidx.compose.animation.core.FastOutSlowInEasing)
      )
    }
  }

  heroItems.getOrNull(pagerState.settledPage)?.let { com.example.ui.components.PrefetchWhenShown(it, dwellMs = 600L) }
  Box(modifier = Modifier.fillMaxWidth().height(heroHeight)) {
    // The pictures live in one layer whose bottom melts away, so there is no box edge at all:
    // whatever is behind the page (the ambient glow) shows through.
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
          .drawWithContent {
            drawContent()
            drawRect(
              brush = Brush.verticalGradient(0.50f to Color.Black, 0.97f to Color.Transparent),
              blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
            )
          }
    ) {
      HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        key = { heroItems[it].id },
        modifier = Modifier.fillMaxSize()
      ) { page ->
        val item = heroItems[page]
        val isCurrent = pagerState.settledPage == page
        var playPreview by remember(item.id) { mutableStateOf(false) }
        LaunchedEffect(isCurrent, pagerState.isScrollInProgress) {
          playPreview = false
          if (isCurrent && !pagerState.isScrollInProgress) {
            delay(900)
            playPreview = true
          }
        }
        Box(
          modifier =
            Modifier
              .fillMaxSize()
              .graphicsLayer {
                // Pages stay stacked in place and dissolve into each other: no sliding rectangles.
                val offset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                translationX = offset * size.width
                // The poster being left stays solid underneath; the next one fades in on top of it,
                // so two posters are never both see-through at once.
                alpha = if (offset < 0f) (1f + offset).coerceIn(0f, 1f) else if (offset >= 1f) 0f else 1f
              }
              .pointerInput(item.id) { detectTapGestures(onTap = { onOpen(page) }) }
        ) {
          val (heroThumbTitle, heroThumb) = com.example.ui.components.rememberBranding(item)
          com.example.ui.components.ThumbImage(heroThumb, heroThumbTitle, Modifier.fillMaxSize())
          if (playPreview) PreviewVideo(item = item)
          // Soft dark top so the clock and icons stay readable.
          Box(
            Modifier.fillMaxSize().background(
              Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 0.2f to Color.Transparent)
            )
          )
        }
      }
    }

    androidx.compose.animation.AnimatedContent(
      targetState = pagerState.currentPage.coerceIn(0, heroItems.lastIndex),
      transitionSpec = {
        androidx.compose.animation.fadeIn(tween(500)) togetherWith androidx.compose.animation.fadeOut(tween(300))
      },
      modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 62.dp),
      label = "heroText"
    ) { page ->
      val item = heroItems[page]
      val (heroTitle, _) = com.example.ui.components.rememberBranding(item)
      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Text(
          text = heroTitle,
          style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 34.sp),
          color = colors.onBackground,
          textAlign = TextAlign.Center,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          PluginIcon(item.pluginId, item.sourceLabel, size = 18.dp)
          Text(
            text = listOf(item.creator, item.category.takeIf { it != "Local" }).filterNotNull().joinToString("  •  "),
            style = MaterialTheme.typography.titleSmall,
            color = colors.onBackground.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
        Box(
          modifier =
            Modifier
              .clip(RoundedCornerShape(50))
              .background(Color.White)
              .clickable { onOpen(page) }
              .padding(horizontal = 56.dp, vertical = 14.dp)
        ) {
          Text("Watch Now", color = Color.Black, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
        }
      }
    }

    Row(
      modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      heroItems.indices.forEach { i ->
        val w by animateDpAsState(if (i == pagerState.currentPage) 26.dp else 7.dp, tween(300), label = "dot")
        Box(
          Modifier
            .height(7.dp)
            .width(w)
            .clip(RoundedCornerShape(50))
            .background(colors.onBackground.copy(alpha = if (i == pagerState.currentPage) 0.95f else 0.45f))
        )
      }
    }
  }
}

@Composable
private fun PosterCard(item: PlexoMediaItem, onClick: () -> Unit) {
  var previewing by remember(item.id) { mutableStateOf(false) }
  com.example.ui.components.PrefetchWhenShown(item)
  Box(
    modifier =
      Modifier
        .width(150.dp)
        .height(210.dp)
        .clip(RoundedCornerShape(16.dp))
        .background(Color.DarkGray)
        .pointerInput(item.id) {
          detectTapGestures(
            onTap = { onClick() },
            onPress = {
              tryAwaitRelease()
              previewing = false
            },
            onLongPress = { previewing = true }
          )
        }
  ) {
    val (shownTitle, shownThumb) = com.example.ui.components.rememberBranding(item)
    com.example.ui.components.ThumbImage(shownThumb, shownTitle, Modifier.fillMaxSize())
    if (previewing) PreviewVideo(item = item)
    Box(
      Modifier.fillMaxSize().background(
        Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))
      )
    )
    PluginIcon(item.pluginId, item.sourceLabel, size = 18.dp, modifier = Modifier.align(Alignment.TopStart).padding(8.dp))
    var menu by remember(item.id) { mutableStateOf(false) }
    if (com.example.ui.components.LocalVideoActions.current != null) {
      Box(
        Modifier.align(Alignment.TopEnd).padding(4.dp).size(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).clickable { menu = true },
        contentAlignment = Alignment.Center
      ) { Text("⋮", color = Color.White, style = MaterialTheme.typography.titleMedium) }
    }
    if (menu) com.example.ui.components.VideoOptionsSheet(item, onDismiss = { menu = false })
    Text(
      text = shownTitle,
      color = Color.White,
      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
      maxLines = 3,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
    )
  }
}

@Composable
private fun ContinueCard(entry: WatchHistoryEntity, onClick: () -> Unit) {
  val progress =
    if (entry.durationMs > 0L) (entry.lastPositionMs.toFloat() / entry.durationMs).coerceIn(0.03f, 1f) else 0.1f
  val leftMs = (entry.durationMs - entry.lastPositionMs).coerceAtLeast(0L)
  val leftMin = leftMs / 60_000L
  val left = if (leftMin >= 60) "${leftMin / 60}h ${leftMin % 60}m left" else "${leftMin}m left"
  Box(
    modifier =
      Modifier
        .width(270.dp)
        .height(150.dp)
        .clip(RoundedCornerShape(18.dp))
        .background(Color.DarkGray)
        .clickable(onClick = onClick)
  ) {
    AsyncImage(
      model = thumbModel(entry.thumbnailPath),
      contentDescription = entry.title,
      contentScale = ContentScale.Crop,
      modifier = Modifier.fillMaxSize()
    )
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f))))
    if (entry.durationMs > 0L) {
      Text(
        left,
        color = Color.White,
        style = MaterialTheme.typography.labelMedium,
        modifier =
          Modifier.align(Alignment.TopEnd).padding(10.dp).clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 10.dp, vertical = 5.dp)
      )
    }
    Column(modifier = Modifier.align(Alignment.BottomStart).padding(14.dp)) {
      Text(entry.title, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(entry.creator, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
      Spacer(Modifier.height(6.dp))
      Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.25f))) {
        Box(Modifier.fillMaxWidth(progress).height(3.dp).background(Color.White))
      }
    }
  }
}
