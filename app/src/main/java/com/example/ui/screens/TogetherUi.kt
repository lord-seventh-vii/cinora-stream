package com.example.ui.screens

import androidx.compose.ui.unit.sp
import com.example.player.formatDurationMs
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.together.TogetherChat
import com.example.together.TogetherHistory
import com.example.together.TogetherPrefs
import com.example.together.TogetherRoom
import com.example.ui.components.shareLink
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Each room type's colour. */
fun roomColor(mode: String): Color =
  when (mode) {
    "Couple" -> Color(0xFFFF4D8D)
    "Family" -> Color(0xFFFF9F1C)
    "Study" -> Color(0xFF14B8A6)
    else -> Color(0xFF6C63FF)
  }

private fun roomEmoji(mode: String) = when (mode) { "Couple" -> "💞"; "Family" -> "👨‍👩‍👧"; "Study" -> "🎓"; else -> "🎉" }

/** Everything the room screens can do, from the rest of the app. */
class TogetherActions(
  val setName: (String) -> Unit,
  val create: (String) -> Unit,
  val join: (String) -> Unit,
  val leave: () -> Unit,
  val sendChat: (String) -> Unit,
  val react: (String) -> Unit,
  val setAnyone: (Boolean) -> Unit,
  val heart: () -> Unit,
  val sleep: (Int) -> Unit,
  val vote: (String, String) -> Unit,
  val playVideo: (String, String) -> Unit,
  val passRemote: (String) -> Unit,
  val startVoice: () -> Boolean,
  val stopVoice: (Boolean) -> Unit,
  val playVoiceNote: (String) -> Unit,
  val togglePlay: () -> Unit,
  val pomodoro: (String, Int) -> Unit = { _, _ -> }
)

/** 1.1 room extras. */
class TogetherExtraActions(
  val ourListAdd: (String, String) -> Unit,
  val ourListRemove: (String) -> Unit,
  val loveNote: (String, Long, String) -> Unit,
  val hold: (Boolean) -> Unit,
  val holdDone: () -> Unit,
  val groupQueueAdd: (String, String) -> Unit,
  val setMovieNight: (Int) -> Unit
)

/** The room's join link: opens Cinora into the room, or the download page for anyone without it. */
fun roomLink(code: String) = "https://github.com/Lord-sixth-vi/Cinora?room=$code"

@Composable
private fun featureOn(key: String): Boolean {
  val map by TogetherPrefs.on.collectAsState()
  return map[key] ?: false
}

/** The room sheet: start or join a room, and inside a room, the tools for its type. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TogetherSheet(
  room: TogetherRoom?,
  myName: String,
  upNext: List<Pair<String, String>>,
  actions: TogetherActions,
  onDismiss: () -> Unit,
  current: Triple<String, String, Long>? = null,
  extras: TogetherExtraActions? = null
) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.background, shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)) {
    Column(
      modifier = Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 18.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      if (room == null) {
        var mode by remember { mutableStateOf("Couple") }
        var code by remember { mutableStateOf("") }
        var name by remember { mutableStateOf(myName) }
        Text("Watch together", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
        Text("Everyone in the room sees the same video at the same moment. Messages and voice are encrypted; no accounts.",
          style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        Text("Your name", style = MaterialTheme.typography.titleSmall)
        Field(name, "What should others call you?") { name = it.take(20); actions.setName(name) }
        Text("Room type", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("Couple", "Friends", "Family").forEach { m -> RoomPill("${roomEmoji(m)} $m", mode == m, roomColor(m)) { mode = m } }
        }
        Text(
          when (mode) {
            "Couple" -> "For two: a soft romantic room with hearts, Memory lane and Goodnight mode."
            "Family" -> "For everyone at home: kid-safe filter, simple big buttons and easy WhatsApp invites."
            else -> "For a group: party colours, What next? vote and passing the remote."
          },
          style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
        )
        Button(onClick = { actions.create(mode) }, enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Start a room") }
        Text("Or join one", style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Box(Modifier.weight(1f)) { Field(code, "Room code, e.g. CIN-4K7QD", ImeAction.Go, onGo = { actions.join(code) }) { code = it.uppercase().take(12) } }
          OutlinedButton(onClick = { actions.join(code) }, enabled = name.isNotBlank() && code.isNotBlank()) { Text("Join") }
        }
        return@Column
      }

      val tint = roomColor(room.mode)
      // Header
      Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text("${roomEmoji(room.mode)} ${room.mode} room", style = MaterialTheme.typography.labelLarge, color = tint)
          Text(room.code, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black))
          Text(
            (if (room.connected) "Connected" else "Connecting…") + " · ${room.people} here" + (if (room.isHost) " · you have the remote" else "") + " · encrypted",
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
          )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
          OutlinedButton(onClick = { shareLink(context, "", "Join my Cinora room: ${roomLink(room.code)}\nOr open Cinora, tap Together on any video, and enter this code: ${room.code}") }) { Text("Share") }
          if (room.mode == "Family" && featureOn("whatsapp")) {
            Text(
              "WhatsApp",
              style = MaterialTheme.typography.labelLarge, color = Color.White,
              modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF25D366)).clickable {
                val text = "👨‍👩‍👧 Join our family video room on Cinora!\nTap: ${roomLink(room.code)}\nOr open Cinora, tap Together under any video and enter the code: ${room.code}"
                val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).setPackage("com.whatsapp")
                runCatching { context.startActivity(i) }.onFailure { shareLink(context, "", text) }
              }.padding(horizontal = 14.dp, vertical = 8.dp)
            )
          }
        }
      }
      if (room.isHost && room.mode != "Study") {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("Anyone can change the video", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
          Switch(checked = room.anyoneCanControl, onCheckedChange = actions.setAnyone)
        }
      } else if (!room.anyoneCanControl) {
        Text("Only the person with the remote can change the video.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
      }

      // ---- Couple ----
      if (room.mode == "Couple") {
        if (featureOn("thinking")) {
          Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(tint.copy(alpha = 0.14f)).clickable { actions.heart() }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text("💗", style = MaterialTheme.typography.headlineSmall)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
              Text("Thinking of you", style = MaterialTheme.typography.titleSmall)
              Text("Tap to send a heart. Their phone buzzes gently.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
          }
        }
        if (featureOn("goodnight")) {
          Section("🌙 Goodnight mode")
          val left by produceState(0L, room.sleepAtMs) { while (true) { value = room.sleepAtMs - System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }
          if (room.sleepAtMs > 0 && left > 0) Text("Stopping on both phones in ${left / 60_000 + 1} min", style = MaterialTheme.typography.bodyMedium, color = tint)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(15, 30, 60).forEach { m -> RoomPill("$m min", false, tint) { actions.sleep(m) } }
            if (room.sleepAtMs > 0) RoomPill("Off", false, tint) { actions.sleep(0) }
          }
        }
        if (featureOn("memory")) {
          val memories by TogetherHistory.items.collectAsState()
          Section("📖 Memory lane")
          if (memories.isEmpty()) Text("Videos you watch together will appear here, with dates.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
          val fmt = remember { SimpleDateFormat("d MMM yyyy", Locale.getDefault()) }
          memories.reversed().take(30).forEach { m ->
            val first = featureOn("firstwatch") && m == memories.firstOrNull()
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { actions.playVideo(m.videoId, m.title) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
              Text(if (first) "⭐" else "♥", color = tint, modifier = Modifier.width(26.dp))
              Text(m.title.ifBlank { "Video" }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
              Text(fmt.format(Date(m.at)) + if (first) " · first watch" else "", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
          }
        }
      }

      if (room.mode == "Couple" && extras != null) {
        if (featureOn("hold")) {
          Section("💞 Hold to connect")
          HoldHeart(tint, room.partnerHolding, onHold = extras.hold, onFilled = extras.holdDone)
        }
        if (featureOn("lovenotes") && current != null) {
          Section("💌 Love notes")
          var note by remember { mutableStateOf("") }
          Text("Leave a note at ${formatDurationMs(current.third)}. It pops up when your partner reaches this moment.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { Field(note, "Write a little note…", ImeAction.Send, onGo = { extras.loveNote(current.first, current.third, note); note = "" }) { note = it.take(200) } }
            Button(onClick = { extras.loveNote(current.first, current.third, note); note = "" }, enabled = note.isNotBlank()) { Text("Leave") }
          }
          val here = room.loveNotes.filter { it.videoId == current.first }.sortedBy { it.positionMs }
          here.forEach { n -> Text("${formatDurationMs(n.positionMs)} · ${if (n.mine) "You" else n.from}: ${n.text}", style = MaterialTheme.typography.bodySmall) }
        }
        if (featureOn("ourlist")) {
          Section("📝 Our list")
          if (current != null && room.ourList.none { it.first == current.first }) {
            RoomPill("+ Add this video", false, tint) { extras.ourListAdd(current.first, current.second) }
          }
          if (room.ourList.isEmpty()) Text("Save videos to watch together later. They show on both phones.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
          room.ourList.reversed().forEach { (vid, title) ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { actions.playVideo(vid, title) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
              Text("▶", color = tint, modifier = Modifier.width(26.dp))
              Text(title.ifBlank { "Video" }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
              Text("✕", color = colors.onSurfaceVariant, modifier = Modifier.clip(CircleShape).clickable { extras.ourListRemove(vid) }.padding(6.dp))
            }
          }
        }
      }

      // ---- Friends ----
      if (room.mode == "Friends") {
        if (featureOn("streaks")) {
          val streak = remember(room.people) { com.example.together.TogetherExtras.streak(room.code) }
          Text(if (streak > 0) "🔥 $streak-day watch streak" else "🔥 Watch 5 minutes together today to start a streak", style = MaterialTheme.typography.titleSmall, color = tint)
        }
        if (featureOn("groupqueue") && extras != null) {
          Section("🎶 Group queue")
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            if (current != null) RoomPill("+ Add this video", false, tint) { extras.groupQueueAdd(current.first, current.second) }
            upNext.take(3).forEach { (vid, title) -> RoomPill("+ " + title.take(22), false, tint) { extras.groupQueueAdd(vid, title) } }
          }
          if (room.groupQueue.isEmpty()) Text("Add videos; they play in turn when each one ends.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
          room.groupQueue.forEachIndexed { i, (_, title) -> Text("${i + 1}. $title", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (featureOn("vote")) {
          Section("🗳️ What next?")
          val options = (upNext.take(4) + room.voteTitles.map { it.key to it.value }).distinctBy { it.first }
          if (options.isEmpty()) Text("Videos up next appear here to vote on.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
          options.forEach { (vid, title) ->
            val n = room.votes[vid]?.size ?: 0
            val mine = room.votes[vid]?.contains(room.myId) == true
            Row(
              Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (mine) tint.copy(alpha = 0.16f) else colors.onSurface.copy(alpha = 0.06f)).clickable { actions.vote(vid, title) }.padding(horizontal = 12.dp, vertical = 9.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
              Text(if (n > 0) "  $n 🗳️" else "", style = MaterialTheme.typography.labelLarge, color = tint)
            }
          }
          val top = room.votes.maxByOrNull { it.value.size }
          if (room.isHost && top != null) {
            Button(onClick = { actions.playVideo(top.key, room.voteTitles[top.key].orEmpty()) }, modifier = Modifier.fillMaxWidth()) { Text("Play the winner") }
          }
        }
        if (featureOn("remote") && room.isHost && room.members.size > 1) {
          Section("📺 Pass the remote")
          room.members.filterKeys { it != room.myId }.forEach { (id, name) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
              Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
              RoomPill("Give remote", false, tint) { actions.passRemote(id) }
            }
          }
        }
        if (featureOn("stats") && room.reactions.isNotEmpty()) {
          Section("🏆 Fun stats")
          room.reactions.entries.sortedByDescending { it.value }.take(5).forEachIndexed { i, (name, n) ->
            Text("${listOf("🥇", "🥈", "🥉", "4.", "5.")[i]} $name · $n reactions", style = MaterialTheme.typography.bodyMedium)
          }
        }
      }

      // ---- Study room ----
      if (room.mode == "Study") {
        Text("Everyone watches their own lecture; the timer and the walkie-talkie are shared.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Section("⏱️ Shared Pomodoro")
        val left by produceState(0L, room.pomoEndMs) { while (true) { value = room.pomoEndMs - System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }
        if (left > 0) Text((if (room.pomoPhase == "break") "☕ Break" else "📚 Study") + " · %d:%02d left".format(left / 60_000, (left / 1000) % 60), style = MaterialTheme.typography.titleMedium, color = tint)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          RoomPill("📚 25 min", false, tint) { actions.pomodoro("study", 25) }
          RoomPill("📚 50 min", false, tint) { actions.pomodoro("study", 50) }
          RoomPill("☕ 5 min", false, tint) { actions.pomodoro("break", 5) }
          if (left > 0) RoomPill("Stop", false, tint) { actions.pomodoro("", 0) }
        }
      }

      // ---- Family ----
      if (room.mode == "Family" && featureOn("qrjoin")) {
        Section("📷 QR join")
        Text("Point a phone's camera at this code to join.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        QrImage(roomLink(room.code), Modifier.align(Alignment.CenterHorizontally).size(200.dp))
      }
      if (room.mode == "Family" && featureOn("movienight") && extras != null) {
        Section("🍿 Movie night")
        Text(if (room.movieNight >= 0) "Every " + com.example.together.MovieNight.label(room.movieNight) + ". Everyone gets a reminder 15 minutes before." else "Pick a weekly time; everyone in the room gets a reminder.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        var day by remember { mutableStateOf(if (room.movieNight >= 0) room.movieNight / 1440 else java.util.Calendar.SUNDAY) }
        val names = java.text.DateFormatSymbols.getInstance().shortWeekdays
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          (1..7).forEach { d -> RoomPill(names[d], day == d, tint) { day = d } }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(18 * 60, 19 * 60, 20 * 60, 21 * 60, 22 * 60).forEach { mins ->
            val at = day * 1440 + mins
            RoomPill(com.example.together.MovieNight.label(at).substringAfter(' '), room.movieNight == at, tint) { extras.setMovieNight(at) }
          }
          if (room.movieNight >= 0) RoomPill("Off", false, tint) { extras.setMovieNight(-1) }
        }
      }
      if (room.mode == "Family" && featureOn("kidsafe")) {
        Text("🛡️ Kid-safe filter is on: unsuitable-looking videos are hidden in this room.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
      }

      // Reactions
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        reactionsFor(room.mode).forEach { e ->
          Text(e, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.clip(CircleShape).clickable { actions.react(e) }.padding(6.dp))
        }
      }
      // Chat
      ChatList(room, tint, actions)
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        var msg by remember { mutableStateOf("") }
        Box(Modifier.weight(1f)) { Field(msg, "Message", ImeAction.Send, onGo = { actions.sendChat(msg); msg = "" }) { msg = it } }
        if (featureOn("voicenotes")) HoldToTalk(tint, big = false, label = "🎙️", start = actions.startVoice) { actions.stopVoice(false) }
        Button(onClick = { actions.sendChat(msg); msg = "" }) { Text("Send") }
      }
      if (featureOn("voicenotes")) Text("Hold 🎙️ to record a voice note.", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
      OutlinedButton(onClick = actions.leave, modifier = Modifier.fillMaxWidth()) { Text("Leave room") }
    }
  }
}

private fun reactionsFor(mode: String) =
  when (mode) {
    "Couple" -> listOf("❤️", "😘", "🥰", "🌹", "😂")
    "Family" -> listOf("😂", "👏", "❤️", "🙏", "😮")
    else -> listOf("😂", "🔥", "👏", "😮", "❤️")
  }

@Composable
private fun ChatList(room: TogetherRoom, tint: Color, actions: TogetherActions) {
  val colors = MaterialTheme.colorScheme
  val listState = rememberLazyListState()
  LaunchedEffect(room.chat.size) { if (room.chat.isNotEmpty()) listState.animateScrollToItem(room.chat.lastIndex) }
  LazyColumn(
    state = listState,
    modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp, max = 230.dp).clip(RoundedCornerShape(16.dp)).background(colors.onSurface.copy(alpha = 0.06f)).padding(10.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    if (room.chat.isEmpty()) item { Text("No messages yet. Say hi!", color = colors.onSurfaceVariant) }
    items(room.chat.size) { i -> ChatBubble(room.chat[i], tint, actions) }
  }
}

@Composable
private fun ChatBubble(c: TogetherChat, tint: Color, actions: TogetherActions) {
  val colors = MaterialTheme.colorScheme
  Row(Modifier.fillMaxWidth(), horizontalArrangement = if (c.mine) Arrangement.End else Arrangement.Start) {
    Column(
      Modifier.clip(RoundedCornerShape(14.dp)).background(if (c.mine) tint else colors.onSurface.copy(alpha = 0.10f))
        .then(if (c.voiceFile != null) Modifier.clickable { actions.playVoiceNote(c.voiceFile) } else Modifier)
        .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
      if (!c.mine) Text(c.name, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
      Text(
        if (c.voiceFile != null) "▶ 🎙️ ${c.voiceMs / 1000}s voice note" else c.text,
        color = if (c.mine) Color.White else colors.onSurface
      )
    }
  }
}

/**
 * Hold-to-talk: records while pressed and sends on release. Asks for the microphone the
 * first time it's used; never records otherwise.
 */
@Composable
fun HoldToTalk(tint: Color, big: Boolean, label: String, start: () -> Boolean, stop: () -> Unit) {
  val context = LocalContext.current
  var recording by remember { mutableStateOf(false) }
  val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
  Box(
    Modifier
      .then(if (big) Modifier.height(56.dp).fillMaxWidth() else Modifier.size(44.dp))
      .clip(if (big) RoundedCornerShape(28.dp) else CircleShape)
      .background(if (recording) Color(0xFFEF4444) else tint)
      .pointerInput(Unit) {
        detectTapGestures(
          onPress = {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
              ask.launch(Manifest.permission.RECORD_AUDIO)
              return@detectTapGestures
            }
            recording = start()
            tryAwaitRelease()
            if (recording) { recording = false; stop() }
          }
        )
      },
    contentAlignment = Alignment.Center
  ) {
    Text(
      if (recording) (if (big) "🔴 Talking… let go to send" else "🔴") else label,
      color = Color.White,
      style = if (big) MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold) else MaterialTheme.typography.titleMedium
    )
  }
}

/**
 * Sits right under the video while in a room: who's here and in sync, the walkie-talkie,
 * quick reactions and a message box. Family rooms in Simple mode get a few big buttons instead.
 */
@Composable
fun TogetherBar(room: TogetherRoom, talking: String?, isPlaying: Boolean, actions: TogetherActions, onOpenRoom: () -> Unit) {
  val tint = roomColor(room.mode)
  val colors = MaterialTheme.colorScheme
  val walkie = featureOn("walkie")
  val simple = room.mode == "Family" && featureOn("simple")
  Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (featureOn("syncbar")) SyncBar(room, tint)
    if (talking != null) {
      Text("🎙️ $talking is talking…", style = MaterialTheme.typography.labelLarge, color = tint)
    }
    if (simple) {
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
          Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(28.dp)).background(tint).clickable(onClick = actions.togglePlay),
          contentAlignment = Alignment.Center
        ) { Text(if (isPlaying) "⏸ Pause for all" else "▶ Play for all", color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)) }
        Box(
          Modifier.weight(0.6f).height(56.dp).clip(RoundedCornerShape(28.dp)).background(colors.onSurface.copy(alpha = 0.10f)).clickable(onClick = onOpenRoom),
          contentAlignment = Alignment.Center
        ) { Text("${roomEmoji(room.mode)} Room", style = MaterialTheme.typography.titleMedium) }
      }
      if (walkie) HoldToTalk(tint, big = true, label = "🎙️ Hold to talk", start = actions.startVoice) { actions.stopVoice(true) }
      Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
        reactionsFor(room.mode).take(4).forEach { e ->
          Text(e, fontSize = TextUnit(34f, TextUnitType.Sp), modifier = Modifier.clip(CircleShape).clickable { actions.react(e) }.padding(6.dp))
        }
      }
      return@Column
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(
        "${roomEmoji(room.mode)} " + room.code + " · ${room.people}",
        style = MaterialTheme.typography.labelLarge,
        color = Color.White,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(tint).clickable(onClick = onOpenRoom).padding(horizontal = 12.dp, vertical = 7.dp)
      )
      Spacer(Modifier.weight(1f))
      reactionsFor(room.mode).forEach { e ->
        Text(e, style = MaterialTheme.typography.titleLarge, modifier = Modifier.clip(CircleShape).clickable { actions.react(e) }.padding(5.dp))
      }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      var msg by remember { mutableStateOf("") }
      Box(Modifier.weight(1f)) { Field(msg, "Say something…", ImeAction.Send, onGo = { actions.sendChat(msg); msg = "" }) { msg = it } }
      if (walkie) HoldToTalk(tint, big = false, label = "🎙️", start = actions.startVoice) { actions.stopVoice(true) }
      Text(
        "➤",
        color = Color.White,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.size(44.dp).clip(CircleShape).background(tint).clickable { actions.sendChat(msg); msg = "" }.padding(top = 10.dp, start = 15.dp)
      )
    }
  }
}

/** Live sync bar: green when everyone is together, amber while someone loads or catches up. */
@Composable
private fun SyncBar(room: TogetherRoom, tint: Color) {
  val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }
  val catching = room.lastSyncAt > 0 && now - room.lastSyncAt < 4000 && room.syncDiffMs > 1500
  val (color, text) =
    when {
      !room.connected -> Color(0xFF9CA3AF) to "Connecting…"
      room.waiting.isNotEmpty() -> Color(0xFFF59E0B) to "Waiting for ${room.waiting.joinToString()}…"
      catching -> Color(0xFFF59E0B) to "Catching up…"
      else -> Color(0xFF22C55E) to "In sync · ${room.members.values.joinToString().ifBlank { "${room.people} here" }}"
    }
  Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(color))
    Text("  $text", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    if (room.mode == "Study" && room.pomoEndMs > now) {
      val left = (room.pomoEndMs - now) / 1000
      Text("${if (room.pomoPhase == "break") "☕" else "📚"} %d:%02d".format(left / 60, left % 60), style = MaterialTheme.typography.labelLarge, color = tint)
    }
  }
  Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(color.copy(alpha = 0.6f)))
}

/** Which festival is near today, if any (Family rooms). */
private fun festivalNow(): String? {
  val c = Calendar.getInstance()
  val md = (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH)
  val y = c.get(Calendar.YEAR)
  // Diwali and Eid move each year: dates for the next few years, a few days either side.
  val diwali = mapOf(2026 to 1108, 2027 to 1029, 2028 to 1017, 2029 to 1105)
  val eid = mapOf(2027 to 310, 2028 to 227, 2029 to 215)
  val holi = mapOf(2027 to 322, 2028 to 311, 2029 to 301)
  fun near(d: Int?) = d != null && kotlin.math.abs(dayOfYear(md) - dayOfYear(d)) <= 3
  return when {
    near(diwali[y]) -> "diwali"
    near(eid[y]) -> "eid"
    near(holi[y]) -> "holi"
    md in 1218..1231 -> "christmas"
    else -> null
  }
}

private fun dayOfYear(md: Int) = (md / 100 - 1) * 31 + md % 100

/** The room's mood behind the page, by room type (and festivals for Family). */
@Composable
fun TogetherAmbience(mode: String, modifier: Modifier = Modifier) {
  val map by TogetherPrefs.on.collectAsState()
  if (map["wallpaper"] == false) return
  val festival = if (mode == "Family" && map["festival"] == true) festivalNow() else null
  val plain = (mode == "Couple" && map["romantic"] == false) || (mode == "Friends" && map["party"] == false)
  val wash =
    when {
      festival == "diwali" -> listOf(Color(0xFFFFB703).copy(alpha = 0.40f), Color(0xFFFB5607).copy(alpha = 0.26f), Color(0xFF8338EC).copy(alpha = 0.16f))
      festival == "eid" -> listOf(Color(0xFF2A9D8F).copy(alpha = 0.36f), Color(0xFF264653).copy(alpha = 0.26f), Color(0xFFE9C46A).copy(alpha = 0.16f))
      festival == "holi" -> listOf(Color(0xFFFF006E).copy(alpha = 0.32f), Color(0xFF3A86FF).copy(alpha = 0.26f), Color(0xFFFFBE0B).copy(alpha = 0.22f))
      festival == "christmas" -> listOf(Color(0xFFD62828).copy(alpha = 0.32f), Color(0xFF2B9348).copy(alpha = 0.26f), Color(0xFFFFFFFF).copy(alpha = 0.10f))
      plain -> listOf(roomColor(mode).copy(alpha = 0.16f), Color.Transparent)
      mode == "Couple" -> listOf(Color(0xFFFF5C93).copy(alpha = 0.42f), Color(0xFFFFC371).copy(alpha = 0.22f), Color(0xFF560BAD).copy(alpha = 0.16f))
      mode == "Family" -> listOf(Color(0xFFFF9F1C).copy(alpha = 0.32f), Color(0xFFFFBF69).copy(alpha = 0.20f), Color(0xFF2EC4B6).copy(alpha = 0.14f))
      mode == "Study" -> listOf(Color(0xFF14B8A6).copy(alpha = 0.26f), Color(0xFF0EA5E9).copy(alpha = 0.14f))
      else -> listOf(Color(0xFF00C2FF).copy(alpha = 0.34f), Color(0xFF7B61FF).copy(alpha = 0.24f), Color(0xFFFFB703).copy(alpha = 0.16f))
    }
  val symbol =
    when {
      festival == "diwali" -> "🪔"
      festival == "eid" -> "🌙"
      festival == "holi" -> "🎨"
      festival == "christmas" -> "🎄"
      plain -> null
      mode == "Couple" -> "♥"
      mode == "Family" -> "✿"
      mode == "Study" -> null
      else -> "✦"
    }
  val drift = rememberInfiniteTransition(label = "togetherDrift")
  val t by drift.animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "t")
  BoxWithConstraints(modifier = modifier.background(Brush.verticalGradient(wash))) {
    if (symbol == null) return@BoxWithConstraints
    val w = maxWidth
    val h = maxHeight
    val emoji = festival != null
    for (i in 0 until 9) {
      val p = (t + i / 9f) % 1f
      val x = w * (((i * 37) % 100) / 100f)
      Text(
        symbol,
        color = Color.White.copy(alpha = (if (emoji) 0.55f else 0.16f) * (1f - kotlin.math.abs(p - 0.5f) * 2f)),
        fontSize = TextUnit(18f + (i % 4) * 9f, TextUnitType.Sp),
        modifier = Modifier.graphicsLayer {
          alpha = if (emoji) 0.55f * (1f - kotlin.math.abs(p - 0.5f) * 2f) else 1f
          translationX = x.toPx() + 22f * density * kotlin.math.sin((p * 6.28f) + i)
          translationY = h.toPx() * (1f - p)
          rotationZ = 20f * kotlin.math.sin(p * 6.28f + i)
        }
      )
    }
  }
}

@Composable
private fun Section(t: String) = Text(t, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))

@Composable
private fun RoomPill(label: String, selected: Boolean, tint: Color, onClick: () -> Unit) {
  Text(
    label,
    style = MaterialTheme.typography.labelLarge,
    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (selected) tint else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp)
  )
}

@Composable
private fun Field(value: String, hint: String, ime: ImeAction = ImeAction.Done, onGo: () -> Unit = {}, onChange: (String) -> Unit) {
  val colors = MaterialTheme.colorScheme
  Box(
    Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(23.dp)).background(colors.onSurface.copy(alpha = 0.08f)).padding(horizontal = 16.dp),
    contentAlignment = Alignment.CenterStart
  ) {
    if (value.isEmpty()) Text(hint, color = colors.onSurfaceVariant)
    BasicTextField(
      value = value,
      onValueChange = onChange,
      singleLine = true,
      textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
      cursorBrush = SolidColor(colors.primary),
      keyboardOptions = KeyboardOptions(imeAction = ime),
      keyboardActions = KeyboardActions(onGo = { onGo() }, onSend = { onGo() }, onDone = { onGo() }),
      modifier = Modifier.fillMaxWidth()
    )
  }
}


/** Hold to connect: hold the heart; when both of you hold at once it fills up. */
@Composable
private fun HoldHeart(tint: Color, partnerHolding: Boolean, onHold: (Boolean) -> Unit, onFilled: () -> Unit) {
  var holding by remember { mutableStateOf(false) }
  val both = holding && partnerHolding
  val fill by androidx.compose.animation.core.animateFloatAsState(if (both) 1f else 0f, androidx.compose.animation.core.tween(if (both) 2200 else 400), label = "heart")
  var done by remember { mutableStateOf(false) }
  LaunchedEffect(fill) { if (fill >= 0.99f && !done) { done = true; onFilled() } else if (fill < 0.1f) done = false }
  Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
    Box(
      Modifier.size(110.dp).clip(CircleShape).background(tint.copy(alpha = 0.12f))
        .pointerInput(Unit) {
          detectTapGestures(onPress = {
            holding = true; onHold(true)
            tryAwaitRelease()
            holding = false; onHold(false)
          })
        },
      contentAlignment = Alignment.Center
    ) {
      Text("🤍", fontSize = 54.sp)
      Text("❤️", fontSize = 54.sp, modifier = Modifier.graphicsLayer { scaleX = fill; scaleY = fill; alpha = fill })
    }
    Text(
      when { done -> "Connected 💞"; both -> "Hold on…"; holding -> "Waiting for your partner to hold too"; partnerHolding -> "Your partner is holding. Hold the heart!"; else -> "Press and hold together" },
      style = MaterialTheme.typography.bodySmall, color = tint, modifier = Modifier.padding(top = 6.dp)
    )
  }
}

/** Draws a QR code. */
@Composable
private fun QrImage(text: String, modifier: Modifier) {
  val grid = remember(text) { com.example.together.QrCode.encode(text) } ?: return
  androidx.compose.foundation.Canvas(modifier.clip(RoundedCornerShape(12.dp)).background(Color.White).padding(10.dp)) {
    val n = grid.size
    val cell = size.minDimension / n
    for (y in 0 until n) for (x in 0 until n) if (grid[y][x]) drawRect(Color.Black, androidx.compose.ui.geometry.Offset(x * cell, y * cell), androidx.compose.ui.geometry.Size(cell + 0.5f, cell + 0.5f))
  }
}
