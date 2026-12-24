package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.plugins.NewPipeYouTubeBridge
import com.example.plugins.VideoComment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "1.2K", "38", "3.4M": a count the way YouTube writes it. */
fun shortCount(n: Int): String =
  when {
    n >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000f).replace(".0M", "M")
    n >= 10_000 -> "${n / 1000}K"
    n >= 1_000 -> String.format(java.util.Locale.US, "%.1fK", n / 1000f).replace(".0K", "K")
    else -> n.toString()
  }

/** How many comments the video has: YouTube's own total when known, else what we have. */
fun commentTotalLabel(videoId: String?, loaded: Int): String {
  val total = videoId?.let { NewPipeYouTubeBridge.commentTotal(it) } ?: -1
  return shortCount(if (total > 0) total else loaded)
}

@Composable
fun CommentAvatar(comment: VideoComment?, size: Int = 32) {
  Box(
    Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
    contentAlignment = Alignment.Center
  ) {
    Text(
      (comment?.author?.trimStart('@')?.firstOrNull()?.uppercase() ?: "C"),
      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
      color = MaterialTheme.colorScheme.onSurface
    )
    if (!comment?.avatarUrl.isNullOrBlank()) {
      AsyncImage(
        model = comment?.avatarUrl,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(size.dp).clip(CircleShape)
      )
    }
  }
}

private val TIME = Regex("""(?<![\d:])(\d{1,2}:)?\d{1,2}:\d{2}(?![\d:])""")

private fun timeMs(raw: String): Long? {
  val p = raw.split(":").mapNotNull { it.toLongOrNull() }
  return when (p.size) {
    2 -> (p[0] * 60 + p[1]) * 1000
    3 -> (p[0] * 3600 + p[1] * 60 + p[2]) * 1000
    else -> null
  }
}

/** The comment's text with every time in it (like 3:45) as a tappable link to that moment. */
private fun linked(text: String, link: Color, onSeek: (Long) -> Unit): AnnotatedString =
  buildAnnotatedString {
    var last = 0
    for (m in TIME.findAll(text)) {
      val ms = timeMs(m.value) ?: continue
      append(text.substring(last, m.range.first))
      withLink(
        LinkAnnotation.Clickable(
          tag = "t$ms",
          styles = TextLinkStyles(SpanStyle(color = link, fontWeight = FontWeight.Medium)),
          linkInteractionListener = { onSeek(ms) }
        )
      ) { append(m.value) }
      last = m.range.last + 1
    }
    append(text.substring(last))
  }

@Composable
private fun CommentItem(
  c: VideoComment,
  onSeek: (Long) -> Unit,
  onReplies: (() -> Unit)?,
  small: Boolean = false
) {
  val colors = MaterialTheme.colorScheme
  var expanded by remember(c.id) { mutableStateOf(false) }
  var overflows by remember(c.id) { mutableStateOf(false) }
  val body = remember(c.text, colors.primary) { linked(c.text, colors.primary, onSeek) }
  Row(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    CommentAvatar(c, if (small) 26 else 34)
    Column(Modifier.weight(1f).animateContentSize()) {
      if (c.pinned) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          Icon(Icons.Filled.PushPin, null, Modifier.size(12.dp), tint = colors.onSurfaceVariant)
          Text("Pinned", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
        Spacer(Modifier.height(2.dp))
      }
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val name = if (c.author.startsWith("@")) c.author else "@${c.author.replace(" ", "")}"
        Text(
          name,
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          color = if (c.byCreator) colors.onPrimary else colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier =
            Modifier.weight(1f, fill = false).then(
              if (c.byCreator) Modifier.clip(RoundedCornerShape(50)).background(colors.onSurfaceVariant).padding(horizontal = 6.dp, vertical = 1.dp)
              else Modifier
            )
        )
        if (c.publishedLabel.isNotBlank()) {
          Text("· ${c.publishedLabel}", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1)
        }
      }
      Spacer(Modifier.height(3.dp))
      Text(
        body,
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurface,
        maxLines = if (expanded) Int.MAX_VALUE else 4,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
        modifier = Modifier.clickable(enabled = overflows || expanded) { expanded = !expanded }
      )
      if (overflows || expanded) {
        Text(
          if (expanded) "Show less" else "Read more",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          color = colors.onSurfaceVariant,
          modifier = Modifier.padding(top = 2.dp).clickable { expanded = !expanded }
        )
      }
      Spacer(Modifier.height(6.dp))
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          Icon(Icons.Outlined.ThumbUp, null, Modifier.size(14.dp), tint = colors.onSurfaceVariant)
          if (c.likesCount > 0) Text(shortCount(c.likesCount), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
        if (c.hearted) {
          Icon(Icons.Filled.Favorite, "Liked by the creator", Modifier.size(14.dp), tint = Color(0xFFE53935))
        }
      }
      if (onReplies != null && c.repliesKey != null) {
        Text(
          if (c.replyCount > 1) "${shortCount(c.replyCount)} replies" else if (c.replyCount == 1) "1 reply" else "Replies",
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
          color = colors.primary,
          modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(50)).clickable { onReplies() }.padding(vertical = 4.dp, horizontal = 2.dp)
        )
      }
    }
  }
}

/**
 * All of a video's comments, like YouTube: loads page after page as you scroll, with replies,
 * pinned and hearted comments, likes, and tappable times.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsSheet(
  videoId: String?,
  initial: List<VideoComment>,
  onSeekTo: (Long) -> Unit,
  onDismiss: () -> Unit
) {
  val colors = MaterialTheme.colorScheme
  val scope = rememberCoroutineScope()
  val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = false)
  val list = remember(videoId) { mutableStateListOf<VideoComment>().apply { addAll(initial) } }
  var loading by remember(videoId) { mutableStateOf(false) }
  var hasMore by remember(videoId) { mutableStateOf(videoId != null && NewPipeYouTubeBridge.hasMoreComments(videoId)) }
  var thread by remember(videoId) { mutableStateOf<VideoComment?>(null) }
  val state = rememberLazyListState()

  // If the first page arrived after the sheet opened, take it.
  LaunchedEffect(initial) {
    if (list.isEmpty() && initial.isNotEmpty()) {
      list.addAll(initial)
      hasMore = videoId != null && NewPipeYouTubeBridge.hasMoreComments(videoId)
    }
  }

  fun loadMore() {
    if (loading || !hasMore || videoId == null) return
    loading = true
    scope.launch {
      val more = withContext(Dispatchers.IO) { NewPipeYouTubeBridge.moreComments(videoId) }
      val seen = list.map { it.id }.toHashSet()
      list.addAll(more.filter { it.id !in seen })
      hasMore = NewPipeYouTubeBridge.hasMoreComments(videoId) && more.isNotEmpty()
      loading = false
    }
  }

  val nearEnd by remember { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 4 } }
  LaunchedEffect(state, videoId) {
    snapshotFlow { nearEnd }.distinctUntilChanged().collect { if (it) loadMore() }
  }

  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = colors.surface) {
    AnimatedContent(targetState = thread, label = "comments") { open ->
      if (open == null) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
          Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Comments", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.onSurface)
            Spacer(Modifier.width(8.dp))
            Text(commentTotalLabel(videoId, list.size), style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Close", tint = colors.onSurface) }
          }
          HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
          LazyColumn(state = state, contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxWidth()) {
            if (list.isEmpty() && !loading) {
              item {
                Text(
                  if (videoId != null && NewPipeYouTubeBridge.commentsDisabled(videoId)) "Comments are turned off for this video."
                  else "No comments yet.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = colors.onSurfaceVariant,
                  modifier = Modifier.padding(20.dp)
                )
              }
            }
            items(list, key = { it.id }) { c ->
              CommentItem(c, onSeekTo, onReplies = if (videoId != null) ({ thread = c }) else null)
            }
            if (hasMore || loading) {
              item(key = "more") {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                  CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                }
              }
            }
          }
        }
      } else {
        RepliesPane(videoId!!, open, onSeekTo, onBack = { thread = null })
      }
    }
  }
}

@Composable
private fun RepliesPane(videoId: String, parent: VideoComment, onSeekTo: (Long) -> Unit, onBack: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val scope = rememberCoroutineScope()
  val replies = remember(parent.id) { mutableStateListOf<VideoComment>() }
  var nextKey by remember(parent.id) { mutableStateOf(parent.repliesKey) }
  var loading by remember(parent.id) { mutableStateOf(false) }
  val state = rememberLazyListState()
  // The same comment can come back on more than one page; keep each once.
  val seen = remember(parent.id) { mutableStateMapOf<String, Boolean>() }

  fun load() {
    val key = nextKey ?: return
    if (loading) return
    loading = true
    scope.launch {
      val (got, next) = withContext(Dispatchers.IO) { NewPipeYouTubeBridge.commentReplies(videoId, key) }
      got.forEach { if (seen.put(it.id, true) == null) replies.add(it) }
      nextKey = if (got.isEmpty()) null else next
      loading = false
    }
  }
  LaunchedEffect(parent.id) { load() }
  val nearEnd by remember { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 3 } }
  LaunchedEffect(state) { snapshotFlow { nearEnd }.distinctUntilChanged().collect { if (it) load() } }

  Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = colors.onSurface) }
      Text("Replies", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.onSurface)
    }
    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
    LazyColumn(state = state, contentPadding = PaddingValues(bottom = 24.dp)) {
      item(key = "parent") {
        Box(Modifier.fillMaxWidth().background(colors.surfaceVariant.copy(alpha = 0.35f))) {
          CommentItem(parent, onSeekTo, onReplies = null)
        }
      }
      items(replies, key = { "r_" + it.id }) { r ->
        Box(Modifier.padding(start = 30.dp)) { CommentItem(r, onSeekTo, onReplies = null, small = true) }
      }
      if (nextKey != null || loading) {
        item(key = "more") {
          Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
          }
        }
      } else if (replies.isEmpty()) {
        item { Text("No replies could be loaded.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(20.dp)) }
      }
    }
  }
}
