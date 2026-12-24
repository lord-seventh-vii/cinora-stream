package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.AddToQueue
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.player.PlexoMediaItem
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.rounded.Radio
import com.example.player.formatDurationMs

/** Everything a video's ⋮ menu can do. Provided once by the app root. */
class VideoActions(
  val playNext: (PlexoMediaItem) -> Unit,
  val addToQueue: (PlexoMediaItem) -> Unit,
  val watchLater: (PlexoMediaItem) -> Unit,
  val playlists: () -> List<Pair<String, String>>,
  val addToPlaylist: (String, PlexoMediaItem) -> Unit,
  val newPlaylistWith: (String, PlexoMediaItem) -> Unit,
  val isSubscribed: (PlexoMediaItem) -> Boolean,
  val toggleSubscribe: (PlexoMediaItem) -> Unit,
  val openChannel: (PlexoMediaItem) -> Unit,
  val moreLikeThis: (PlexoMediaItem) -> Unit,
  val notInterested: (PlexoMediaItem) -> Unit,
  val markWatched: (PlexoMediaItem) -> Unit,
  val blockChannel: (PlexoMediaItem) -> Unit,
  val download: (PlexoMediaItem) -> Unit,
  val canDownload: Boolean,
  val channelAvatar: suspend (PlexoMediaItem) -> String? = { it.creatorAvatar },
  /** Radio mode: an endless mix of songs like this one. */
  val startRadio: ((PlexoMediaItem) -> Unit)? = null,
  /** Clip and share: cut a short clip of this video. */
  val clip: ((PlexoMediaItem) -> Unit)? = null
)

val LocalVideoActions = staticCompositionLocalOf<VideoActions?> { null }

/**
 * The ⋮ sheet for a video: Save / Watch later / Share, then Playback, Channel, Your feed and Options.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoOptionsSheet(item: PlexoMediaItem, onDismiss: () -> Unit) {
  val actions = LocalVideoActions.current ?: return
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  var picker by remember { mutableStateOf(false) }
  var details by remember { mutableStateOf(false) }
  var why by remember { mutableStateOf(false) }
  var blockTopic by remember { mutableStateOf(false) }
  var avatar by remember(item.id) { mutableStateOf(item.creatorAvatar) }
  androidx.compose.runtime.LaunchedEffect(item.id) {
    if (avatar == null) avatar = runCatching { actions.channelAvatar(item) }.getOrNull()
  }
  fun done(block: () -> Unit) {
    block()
    onDismiss()
  }
  // The quick menu card comes first (all options one tap away).
  val nb by com.example.core.NavBar.glassValues.collectAsState()
  var full by remember(item.id) { mutableStateOf(!com.example.core.NavBar.bool(nb, "menuCard")) }
  if (!full) QuickMenuCard(
    item = item,
    avatar = avatar,
    canDownload = actions.canDownload && !item.isLocalFile,
    subscribed = actions.isSubscribed(item),
    onDismiss = onDismiss,
    onChannel = { done { actions.openChannel(item) } },
    onSubscribe = { actions.toggleSubscribe(item) },
    onSave = { picker = true },
    onWatchLater = { done { actions.watchLater(item) } },
    onDownload = { done { actions.download(item) } },
    onShare = { done { shareLink(context, item.title, item.shareUrl()) } },
    onMoreLike = { done { actions.moreLikeThis(item) } },
    onNotInterested = { done { actions.notInterested(item) } },
    onCopy = {
      done {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Video link", item.shareUrl()))
        Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
      }
    },
    onClip = actions.clip?.takeIf { com.example.core.Bloom.clip.value && !item.isLocalFile }?.let { c -> { done { c(item) } } },
    onPlayNext = { done { actions.playNext(item) } },
    onQueue = { done { actions.addToQueue(item) } },
    onAll = { full = true }
  ) else ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
    containerColor = colors.background,
    scrimColor = Color.Black.copy(alpha = 0.45f),
    shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    dragHandle = {
      Box(Modifier.padding(top = 10.dp, bottom = 6.dp).width(40.dp).height(4.dp).clip(RoundedCornerShape(50)).background(colors.onSurface.copy(alpha = 0.22f)))
    }
  ) {
    Column(
      Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding(),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      // Video
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(124.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(colors.surfaceVariant)) {
          ThumbImage(item.thumbnailPath, item.title, Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
          Text(item.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
          if (item.creator.isNotBlank()) Text(item.creator, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1)
        }
      }
      // Save · Watch later · Share
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BigButton(Icons.AutoMirrored.Rounded.PlaylistAdd, "Save", C_INDIGO) { picker = true }
        BigButton(Icons.Rounded.Schedule, "Watch later", C_ORANGE) { done { actions.watchLater(item) } }
        if (actions.canDownload && !item.isLocalFile) BigButton(Icons.Rounded.Download, "Download", C_GREEN) { done { actions.download(item) } }
        BigButton(Icons.Rounded.Share, "Share", C_PINK) { done { shareLink(context, item.title, item.shareUrl()) } }
        val clipIt = actions.clip
        if (clipIt != null && com.example.core.Bloom.clip.collectAsState().value && !item.isLocalFile) BigButton(Icons.Rounded.ContentCut, "Clip", C_INDIGO) { done { clipIt?.invoke(item) } }
      }

      Label("Playback")
      Group {
        OptionRow(Icons.Rounded.AddToQueue, "Play next", "Plays after the current video", tint = C_CYAN) { done { actions.playNext(item) } }
        Divide()
        OptionRow(Icons.AutoMirrored.Rounded.PlaylistAdd, "Add to queue", "Add to end of video queue", tint = C_BLUE) { done { actions.addToQueue(item) } }
        val radio = actions.startRadio
        if (radio != null && com.example.core.Bloom.radio.collectAsState().value) {
          Divide()
          OptionRow(Icons.Rounded.Radio, "Start radio", "An endless mix of songs like this one", tint = C_PINK) { done { radio?.invoke(item) } }
        }
      }

      if (item.creator.isNotBlank()) {
        Label("Channel")
        Group {
          val subscribed = actions.isSubscribed(item)
          Row(
            Modifier.fillMaxWidth().clickable { done { actions.openChannel(item) } }.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
              Text(item.creator.take(1).uppercase(), color = colors.onSurfaceVariant)
              if (avatar != null) {
                AsyncImage(model = avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
              }
            }
            Text(item.creator, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
            Row(
              Modifier.clip(RoundedCornerShape(50))
                .background(if (subscribed) colors.onSurface.copy(alpha = 0.10f) else colors.primary)
                .clickable { actions.toggleSubscribe(item) }
                .padding(horizontal = 14.dp, vertical = 9.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              if (subscribed) Icon(Icons.Rounded.NotificationsOff, null, modifier = Modifier.size(18.dp).padding(end = 2.dp), tint = colors.onSurface)
              Text(
                if (subscribed) " Subscribed" else "Subscribe",
                style = MaterialTheme.typography.labelLarge,
                color = if (subscribed) colors.onSurface else colors.onPrimary
              )
            }
          }
        }
      }

      Label("Your feed")
      Group {
        OptionRow(Icons.Rounded.ThumbUp, "More like this", null, tint = C_GREEN) { done { actions.moreLikeThis(item) } }
        Divide()
        OptionRow(Icons.Rounded.ThumbDown, "Not interested", null, tint = C_SLATE) { done { actions.notInterested(item) } }
        Divide()
        OptionRow(Icons.Rounded.Info, "Why am I seeing this?", null, tint = C_INDIGO, chevron = true) { why = true }
        Divide()
        OptionRow(Icons.Rounded.Visibility, "Mark as watched", null, tint = C_BLUE) { done { actions.markWatched(item) } }
        if (item.creator.isNotBlank()) {
          Divide()
          OptionRow(Icons.Rounded.Block, "Block this channel", "Never show ${item.creator}", tint = C_RED, danger = true) { done { actions.blockChannel(item) } }
        }
        Divide()
        OptionRow(Icons.Rounded.Block, "Block this topic", "For 1 day, 1 week or forever", tint = C_RED, danger = true, chevron = true) { blockTopic = true }
      }

      Label("More")
      Group {
        OptionRow(Icons.Rounded.ContentCopy, "Copy video link", null, tint = C_INDIGO) {
          done {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Video link", item.shareUrl()))
            Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
          }
        }
        Divide()
        OptionRow(Icons.Rounded.Info, "Details", null, tint = C_SLATE, chevron = true) { details = true }
      }
      Spacer(Modifier.height(18.dp))
    }
  }

  if (why) com.example.ui.reco.WhyDialog(item, onDismiss = { why = false; onDismiss() })
  if (blockTopic) com.example.ui.reco.BlockTopicDialog(item, onDismiss = { blockTopic = false; onDismiss() })
  if (picker) {
    PlaylistPicker(
      lists = actions.playlists(),
      onPick = { id -> actions.addToPlaylist(id, item); picker = false; onDismiss() },
      onNew = { name -> actions.newPlaylistWith(name, item); picker = false; onDismiss() },
      onDismiss = { picker = false }
    )
  }
  if (details) {
    AlertDialog(
      onDismissRequest = { details = false },
      title = { Text("Details") },
      text = {
        androidx.compose.foundation.text.selection.SelectionContainer {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleSmall)
            DetailLine("Channel", item.creator)
            if (item.viewCount >= 0) DetailLine("Views", "%,d".format(item.viewCount))
            item.uploadedText?.let { DetailLine("Uploaded", it) }
            if (item.durationMs > 0) DetailLine("Length", formatDurationMs(item.durationMs))
            DetailLine("Link", item.shareUrl())
          }
        }
      },
      confirmButton = { TextButton(onClick = { details = false }) { Text("Close") } }
    )
  }
}

@Composable
private fun DetailLine(label: String, value: String) {
  Row {
    Text("$label: ", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
    Text(value, style = MaterialTheme.typography.bodyMedium)
  }
}

private val C_CYAN = Color(0xFF38BDF8)
private val C_BLUE = Color(0xFF3B82F6)
private val C_INDIGO = Color(0xFF6366F1)
private val C_GREEN = Color(0xFF22C55E)
private val C_ORANGE = Color(0xFFF59E0B)
private val C_PINK = Color(0xFFEC4899)
private val C_RED = Color(0xFFEF4444)
private val C_SLATE = Color(0xFF64748B)

@Composable
private fun Label(text: String) {
  Text(
    text.uppercase(),
    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 14.dp, top = 6.dp)
  )
}

@Composable
private fun Group(content: @Composable () -> Unit) {
  com.example.ui.theme.PlexoSurfaceCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.fillMaxWidth()) { content() }
  }
}

@Composable
private fun Divide() {
  Box(Modifier.fillMaxWidth().padding(start = 62.dp).height(1.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)))
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.BigButton(
  icon: ImageVector,
  label: String,
  tint: Color,
  onClick: () -> Unit
) {
  com.example.ui.theme.PlexoSurfaceCard(cornerRadius = 20.dp, modifier = Modifier.weight(1f), onClick = onClick) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Box(Modifier.size(38.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(21.dp))
      }
      Spacer(Modifier.height(6.dp))
      Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun OptionRow(icon: ImageVector, title: String, subtitle: String?, tint: Color = C_SLATE, danger: Boolean = false, chevron: Boolean = false, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 11.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(tint), contentAlignment = Alignment.Center) {
      Icon(icon, null, tint = Color.White, modifier = Modifier.size(21.dp))
    }
    Column(Modifier.weight(1f).padding(start = 12.dp)) {
      Text(title, style = MaterialTheme.typography.titleMedium, color = if (danger) C_RED else colors.onSurface)
      if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
    if (chevron) Icon(Icons.Rounded.ChevronRight, null, tint = colors.onSurfaceVariant)
  }
}

/** Long-press shortcut: straight to "Save to playlist" for this video. */
@Composable
fun SaveToPlaylistPicker(item: PlexoMediaItem, onDismiss: () -> Unit) {
  val actions = LocalVideoActions.current ?: run { onDismiss(); return }
  val context = LocalContext.current
  PlaylistPicker(
    lists = actions.playlists(),
    onPick = { id ->
      actions.addToPlaylist(id, item)
      Toast.makeText(context, "Saved to playlist", Toast.LENGTH_SHORT).show()
      onDismiss()
    },
    onNew = { name ->
      actions.newPlaylistWith(name, item)
      Toast.makeText(context, "Saved to \"$name\"", Toast.LENGTH_SHORT).show()
      onDismiss()
    },
    onDismiss = onDismiss
  )
}

/** Pick one of your playlists, or make a new one with this video in it. */
@Composable
fun PlaylistPicker(lists: List<Pair<String, String>>, onPick: (String) -> Unit, onNew: (String) -> Unit, onDismiss: () -> Unit) {
  var name by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Save to playlist") },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lists.forEach { (id, n) ->
          Text(
            n,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(id) }.padding(vertical = 12.dp, horizontal = 8.dp)
          )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            singleLine = true,
            placeholder = { Text("New playlist") },
            modifier = Modifier.weight(1f)
          )
          TextButton(onClick = { if (name.isNotBlank()) onNew(name.trim()) }) { Text("Create") }
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
  )
}


/**
 * The quick menu card: the video at the top, the main actions as rows, a row of round quick actions,
 * and Play next | Add to queue at the bottom. The screen behind is dimmed and blurred.
 */
@Composable
private fun QuickMenuCard(
  item: PlexoMediaItem,
  avatar: String?,
  canDownload: Boolean,
  subscribed: Boolean,
  onDismiss: () -> Unit,
  onChannel: () -> Unit,
  onSubscribe: () -> Unit,
  onSave: () -> Unit,
  onWatchLater: () -> Unit,
  onDownload: () -> Unit,
  onShare: () -> Unit,
  onMoreLike: () -> Unit,
  onNotInterested: () -> Unit,
  onCopy: () -> Unit,
  onClip: (() -> Unit)?,
  onPlayNext: () -> Unit,
  onQueue: () -> Unit,
  onAll: () -> Unit
) {
  val colors = MaterialTheme.colorScheme
  val accent = com.example.ui.kit.Kit.accent()
  var sub by remember(item.id) { mutableStateOf(subscribed) }
  androidx.compose.ui.window.Dialog(
    onDismissRequest = onDismiss,
    properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
  ) {
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
      (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.let { w ->
        w.setDimAmount(0.45f)
        if (android.os.Build.VERSION.SDK_INT >= 31) {
          w.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
          w.attributes = w.attributes.apply { blurBehindRadius = 48 }
        }
      }
    }
    Column(
      Modifier.fillMaxWidth(0.9f).clip(RoundedCornerShape(28.dp)).background(colors.surfaceContainerHigh)
        .verticalScroll(rememberScrollState())
    ) {
      // The video.
      Row(
        Modifier.fillMaxWidth().clickable(onClick = onChannel).background(colors.onSurface.copy(alpha = 0.04f)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(Modifier.width(96.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(colors.surfaceVariant)) {
          ThumbImage(item.thumbnailPath, item.title, Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
          Text(item.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
          if (item.creator.isNotBlank()) Text(item.creator, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Open channel", tint = colors.onSurfaceVariant)
      }
      Box(Modifier.fillMaxWidth().height(1.dp).background(colors.onSurface.copy(alpha = 0.07f)))
      if (item.creator.isNotBlank()) {
        CardRow(Icons.Rounded.AccountCircle, "Go to channel", item.creator, onChannel) {
          Text(
            if (sub) "Subscribed" else "Subscribe",
            style = MaterialTheme.typography.labelLarge,
            color = if (sub) colors.onSurfaceVariant else accent,
            modifier = Modifier.clip(RoundedCornerShape(50)).clickable { sub = !sub; onSubscribe() }.padding(horizontal = 10.dp, vertical = 6.dp)
          )
        }
      }
      CardRow(Icons.AutoMirrored.Rounded.PlaylistAdd, "Save to playlist", null, onSave)
      CardRow(Icons.Rounded.Schedule, "Watch later", null, onWatchLater)
      if (canDownload) CardRow(Icons.Rounded.Download, "Download", "Pick the quality", onDownload)
      CardRow(Icons.Rounded.Share, "Share", null, onShare)
      // Round quick actions.
      Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        RoundAction(Icons.Rounded.ThumbUp, "More like this", onMoreLike)
        RoundAction(Icons.Rounded.ThumbDown, "Not interested", onNotInterested)
        RoundAction(Icons.Rounded.ContentCopy, "Copy link", onCopy)
        if (onClip != null) RoundAction(Icons.Rounded.ContentCut, "Clip", onClip)
        RoundAction(Icons.Rounded.MoreHoriz, "All options", onAll)
      }
      Box(Modifier.fillMaxWidth().height(1.dp).background(colors.onSurface.copy(alpha = 0.07f)))
      // Play next | Add to queue.
      Row(Modifier.fillMaxWidth().height(56.dp)) {
        Row(Modifier.weight(1f).fillMaxSize().clickable(onClick = onPlayNext), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Rounded.AddToQueue, null, tint = accent, modifier = Modifier.size(20.dp))
          Text("  Play next", style = MaterialTheme.typography.labelLarge)
        }
        Box(Modifier.width(1.dp).fillMaxSize().padding(vertical = 12.dp).background(colors.onSurface.copy(alpha = 0.1f)))
        Row(Modifier.weight(1f).fillMaxSize().clickable(onClick = onQueue), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = accent, modifier = Modifier.size(20.dp))
          Text("  Add to queue", style = MaterialTheme.typography.labelLarge)
        }
      }
    }
  }
}

@Composable
private fun CardRow(icon: ImageVector, title: String, sub: String?, onClick: () -> Unit, end: (@Composable () -> Unit)? = null) {
  val colors = MaterialTheme.colorScheme
  Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(icon, null, tint = colors.onSurface.copy(alpha = 0.8f), modifier = Modifier.size(22.dp))
    Column(Modifier.weight(1f).padding(start = 14.dp)) {
      Text(title, style = MaterialTheme.typography.bodyLarge)
      if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
    }
    end?.invoke()
  }
}

@Composable
private fun RoundAction(icon: ImageVector, label: String, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Box(
    Modifier.size(46.dp).clip(CircleShape).background(colors.onSurface.copy(alpha = 0.07f)).clickable(onClick = onClick),
    contentAlignment = Alignment.Center
  ) { Icon(icon, label, tint = colors.onSurface.copy(alpha = 0.85f), modifier = Modifier.size(21.dp)) }
}
