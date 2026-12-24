package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.player.PlexoMediaItem
import com.example.ui.PlexoViewModel
import com.example.ui.components.FlowVideoFeedCard

/**
 * Subs tab: your channels as round pictures (or one big banner when you follow just one), and below
 * them the newest videos, one from each channel in turn, carrying on further back as you scroll.
 * Tap a channel to see only its videos; hold it to open the channel or unsubscribe.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SubscriptionsScreen(
  allChannels: List<PlexoViewModel.SubChannel>,
  newChannels: Set<String> = emptySet(),
  items: List<PlexoMediaItem>,
  loading: Boolean,
  onLoadMore: () -> Unit,
  onRefresh: () -> Unit,
  onRetry: () -> Unit = onRefresh,
  onPlayQueue: (List<PlexoMediaItem>, Int) -> Unit,
  onAddToQueue: (PlexoMediaItem) -> Unit,
  onOpenChannel: (PlexoViewModel.SubChannel) -> Unit,
  onUnsubscribe: (PlexoViewModel.SubChannel) -> Unit,
  bottomContentPadding: Dp,
  topContentPadding: Dp = 0.dp,
  scrollToTop: Int = 0,
  modifier: Modifier = Modifier
) {
  val colors = MaterialTheme.colorScheme
  // Subscription groups (Study, Music, Comedy…): each one is its own feed.
  val groups by com.example.core.Bloom.subGroups.collectAsState()
  var group by rememberSaveable { mutableStateOf<String?>(null) }
  LaunchedEffect(groups) { if (group != null && group !in groups) group = null }
  val channels = remember(allChannels, groups, group) {
    val g = group?.let { groups[it] }
    if (g == null) allChannels else allChannels.filter { it.key in g }
  }
  var newGroup by remember { mutableStateOf(false) }
  var editGroup by remember { mutableStateOf<String?>(null) }
  var pickFor by remember { mutableStateOf<PlexoViewModel.SubChannel?>(null) }
  var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
  LaunchedEffect(channels) { if (selectedKey != null && channels.none { it.key == selectedKey }) selectedKey = null }
  val selected = channels.firstOrNull { it.key == selectedKey }
  val shown =
    remember(items, selected, channels, group) {
      if (selected != null) items.filter { it.creator.equals(selected.name, ignoreCase = true) }
      else if (group != null) { val names = channels.map { it.name.lowercase() }.toSet(); items.filter { it.creator.lowercase() in names } }
      else items
    }
  val list = rememberLazyListState()
  // Tapping the open tab again scrolls back to the top.
  val seenScrollTop = androidx.compose.runtime.remember { intArrayOf(scrollToTop) }
  androidx.compose.runtime.LaunchedEffect(scrollToTop) {
    if (scrollToTop != seenScrollTop[0]) {
      seenScrollTop[0] = scrollToTop
      runCatching { list.animateScrollToItem(0) }
    }
  }
  // Endless: near the bottom, fetch older videos from every channel.
  LaunchedEffect(list, shown.size) {
    snapshotFlow {
      val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
      last >= list.layoutInfo.totalItemsCount - 5
    }.collect { near -> if (near && items.isNotEmpty()) onLoadMore() }
  }

  LazyColumn(
    state = list,
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(top = topContentPadding, bottom = bottomContentPadding),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    if (allChannels.size > 1) {
      item(key = "subs_groups") {
        LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          item(key = "g_all") { GroupChip("All channels", group == null, onClick = { group = null; selectedKey = null }, onLong = null) }
          items(groups.keys.sorted(), key = { "g_$it" }) { g ->
            GroupChip("$g · ${groups[g]?.size ?: 0}", group == g, onClick = { group = if (group == g) null else g; selectedKey = null }, onLong = { editGroup = g })
          }
          item(key = "g_new") { GroupChip("+ New group", false, onClick = { newGroup = true }, onLong = null) }
        }
      }
    }
    if (group != null && channels.isEmpty()) {
      item(key = "g_empty") {
        Text(
          "No channels in \"$group\" yet. Go to All channels, hold a channel's picture and tap Add to group.",
          color = colors.onSurfaceVariant, textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth().padding(24.dp)
        )
      }
    }
    // Big banner: the only channel you follow, or the one picked below.
    val bannerChannel = selected ?: channels.singleOrNull()
    if (bannerChannel != null) {
      item(key = "subs_banner") {
        AnimatedContent(targetState = bannerChannel, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "subsBanner") { c ->
          ChannelBanner(c, onOpen = { onOpenChannel(c) })
        }
      }
    }
    if (channels.size > 1) {
      item(key = "subs_circles") {
        LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
          item(key = "all") {
            ChannelCircle(
              label = "All",
              image = null,
              letter = "★",
              selected = selectedKey == null,
              onClick = { selectedKey = null },
              collage = channels.mapNotNull { it.avatar }.take(4),
              menu = null
            )
          }
          items(channels, key = { it.key }) { c ->
            val fromYouTube = c.key.startsWith("yt:")
            val context = androidx.compose.ui.platform.LocalContext.current
            ChannelCircle(
              label = c.name,
              image = c.avatar ?: c.banner,
              letter = c.name.trim().firstOrNull()?.uppercase() ?: "?",
              selected = selectedKey == c.key,
              onClick = { selectedKey = if (selectedKey == c.key) null else c.key },
              hasNew = c.name.lowercase().filter { it.isLetterOrDigit() } in newChannels,
              menu = { dismiss ->
                DropdownMenuItem(text = { Text("Open channel") }, onClick = { dismiss(); onOpenChannel(c) })
                DropdownMenuItem(text = { Text("Add to group…") }, onClick = { dismiss(); pickFor = c })
                if (fromYouTube) {
                  // Cinora only reads the YouTube account; subscriptions are changed on YouTube.
                  DropdownMenuItem(text = { Text("Manage on YouTube") }, onClick = {
                    dismiss()
                    runCatching {
                      context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(c.url ?: "https://www.youtube.com/feed/channels")))
                    }
                  })
                } else DropdownMenuItem(text = { Text("Unsubscribe") }, onClick = { dismiss(); onUnsubscribe(c) })
              }
            )
          }
        }
      }
    }

    if (shown.isEmpty()) {
      item(key = "subs_empty") {
        Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
          if (loading) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.5.dp)
          else Text(
            if (allChannels.isNotEmpty()) "Couldn't load videos from your channels. Tap to try again."
            else "No videos yet. Pull down on Home or come back in a moment.",
            textAlign = TextAlign.Center,
            color = if (allChannels.isNotEmpty()) colors.primary else colors.onSurfaceVariant,
            modifier = if (allChannels.isNotEmpty()) Modifier.clickable(onClick = onRetry) else Modifier
          )
        }
      }
    }
    itemsIndexed(shown, key = { _, it -> "sub_" + it.id }) { i, item ->
      FlowVideoFeedCard(
        item = item,
        onPlay = { onPlayQueue(shown, i) },
        onAddToQueue = { onAddToQueue(item) },
        modifier = Modifier.padding(horizontal = 12.dp)
      )
    }
    if (shown.isNotEmpty()) {
      item(key = "subs_footer") {
        Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
          if (loading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
      }
    }
  }

  if (newGroup || editGroup != null) {
    val old = editGroup
    var name by remember { mutableStateOf(old ?: "") }
    androidx.compose.material3.AlertDialog(
      onDismissRequest = { newGroup = false; editGroup = null },
      title = { Text(if (old == null) "New group" else "Edit group") },
      text = { androidx.compose.material3.OutlinedTextField(name, { name = it.take(24) }, singleLine = true, placeholder = { Text("Study, Music, Comedy…") }) },
      confirmButton = {
        androidx.compose.material3.TextButton(enabled = name.isNotBlank(), onClick = {
          if (old == null) com.example.core.Bloom.addGroup(name) else com.example.core.Bloom.renameGroup(old, name)
          newGroup = false; editGroup = null
        }) { Text(if (old == null) "Create" else "Save") }
      },
      dismissButton = {
        androidx.compose.material3.TextButton(onClick = {
          if (old != null) com.example.core.Bloom.deleteGroup(old)
          newGroup = false; editGroup = null
        }) { Text(if (old == null) "Cancel" else "Delete group") }
      }
    )
  }
  pickFor?.let { c ->
    androidx.compose.material3.AlertDialog(
      onDismissRequest = { pickFor = null },
      title = { Text("Groups for ${c.name}") },
      text = {
        Column {
          if (groups.isEmpty()) Text("No groups yet. Tap + New group first.", color = colors.onSurfaceVariant)
          groups.keys.sorted().forEach { g ->
            Row(Modifier.fillMaxWidth().combinedClickable(onClick = { com.example.core.Bloom.toggleInGroup(g, c.key) }).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
              androidx.compose.material3.Checkbox(checked = c.key in (groups[g] ?: emptySet()), onCheckedChange = { com.example.core.Bloom.toggleInGroup(g, c.key) })
              Text(g)
            }
          }
        }
      },
      confirmButton = { androidx.compose.material3.TextButton(onClick = { pickFor = null }) { Text("Done") } }
    )
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupChip(label: String, selected: Boolean, onClick: () -> Unit, onLong: (() -> Unit)?) {
  val colors = MaterialTheme.colorScheme
  Text(
    label,
    style = MaterialTheme.typography.labelLarge,
    color = if (selected) colors.onPrimary else colors.onSurface,
    modifier = Modifier.clip(RoundedCornerShape(50))
      .background(if (selected) colors.primary else colors.onSurface.copy(alpha = 0.08f))
      .combinedClickable(onClick = onClick, onLongClick = onLong)
      .padding(horizontal = 14.dp, vertical = 8.dp)
  )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelBanner(c: PlexoViewModel.SubChannel, onOpen: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
    Box(
      Modifier.fillMaxWidth().aspectRatio(3.2f).clip(RoundedCornerShape(22.dp))
        .background(Brush.linearGradient(listOf(colors.primary.copy(alpha = 0.5f), colors.tertiary.copy(alpha = 0.5f))))
    ) {
      if (c.banner != null) {
        AsyncImage(model = c.banner, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
      }
      Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.65f))))
      Row(
        Modifier.align(Alignment.BottomStart).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
          Modifier.size(46.dp).clip(CircleShape).background(colors.surfaceVariant).border(2.dp, Color.White, CircleShape),
          contentAlignment = Alignment.Center
        ) {
          if (c.avatar != null) AsyncImage(model = c.avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
          else Text(c.name.take(1).uppercase(), color = colors.onSurfaceVariant)
        }
        Text(
          c.name,
          color = Color.White,
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(start = 10.dp).weight(1f, fill = false)
        )
        Spacer(Modifier.width(10.dp))
        Text(
          "View channel",
          color = Color.Black,
          style = MaterialTheme.typography.labelLarge,
          modifier =
            Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.92f))
              .combinedClickable(onClick = onOpen)
              .padding(horizontal = 12.dp, vertical = 6.dp)
        )
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelCircle(
  label: String,
  image: String?,
  letter: String,
  selected: Boolean,
  onClick: () -> Unit,
  hasNew: Boolean = false,
  collage: List<String> = emptyList(),
  menu: (@Composable (dismiss: () -> Unit) -> Unit)?
) {
  val colors = MaterialTheme.colorScheme
  var open by remember { mutableStateOf(false) }
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = Modifier.width(72.dp)
  ) {
    Box {
      Box(
        Modifier.size(64.dp)
          .border(if (selected) 3.dp else 1.dp, if (selected) colors.primary else colors.onSurface.copy(alpha = 0.15f), CircleShape)
          .padding(if (selected) 4.dp else 2.dp)
          .clip(CircleShape)
          .background(colors.surfaceVariant)
          .combinedClickable(onClick = onClick, onLongClick = { if (menu != null) open = true }),
        contentAlignment = Alignment.Center
      ) {
        if (collage.size >= 4) {
          // "All": a small collage of your channels.
          Column(Modifier.fillMaxSize()) {
            for (r in 0 until 2) Row(Modifier.weight(1f).fillMaxWidth()) {
              for (c in 0 until 2) AsyncImage(model = collage[r * 2 + c], contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxSize())
            }
          }
        } else if (image != null) AsyncImage(model = image, contentDescription = label, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Text(letter, style = MaterialTheme.typography.titleLarge, color = colors.onSurfaceVariant)
      }
      // New videos: a small dot.
      if (hasNew && !selected) Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(12.dp).clip(CircleShape).background(colors.surface).padding(2.dp).clip(CircleShape).background(colors.primary))
      if (menu != null) {
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) { menu { open = false } }
      }
    }
    Spacer(Modifier.height(6.dp))
    Text(
      label,
      style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal),
      color = if (selected) colors.onSurface else colors.onSurfaceVariant,
      maxLines = 2,
      lineHeight = 14.sp,
      overflow = TextOverflow.Ellipsis,
      textAlign = TextAlign.Center
    )
  }
}
