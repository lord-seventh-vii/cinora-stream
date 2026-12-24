package com.example.ui.reco

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.PlexoMediaItem
import com.example.reco.Block
import com.example.reco.Meaning
import com.example.reco.Reco
import com.example.ui.theme.PlexoSurfaceCard
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs

/** Whether the next import should replace what's here (set before opening the file picker). */
object RecoImportMode { @Volatile var replace: Boolean = false }

private val Green = Color(0xFF22C55E)
private val Red = Color(0xFFEF4444)

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(title.uppercase(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 14.dp))
    PlexoSurfaceCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
      Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
  }
}

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
  Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
      Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(checked = checked, onCheckedChange = onChange)
  }
}

@Composable
fun Pill(label: String, selected: Boolean, tint: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) {
  Text(
    label,
    style = MaterialTheme.typography.labelLarge,
    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (selected) tint else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
      .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp)
  )
}

@Composable
private fun Hint(t: String) = Text(t, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Interested topics as chips: tap to add or remove. Used in Settings and the first-launch tour. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TopicChips(tint: Color = MaterialTheme.colorScheme.primary, onlyChips: Boolean = true) {
  val p by Reco.profile.collectAsState()
  val chosen = p.interests.filter { it.strength > 0 }.map { it.key }.toSet()
  val ctx = LocalContext.current
  val all = remember { Meaning.load(ctx.applicationContext); Meaning.concepts }
  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    all.filter { !onlyChips || it.chip || "c:${it.id}" in chosen }.forEach { c ->
      val key = "c:${c.id}"
      Pill("${c.emoji} ${c.label}", key in chosen, tint) {
        if (key in chosen) Reco.removeInterest(key) else Reco.setInterest(key, c.label, 0.6f)
      }
    }
  }
}

/** Slider from "Less of this" (-1) to "More of this" (+1). */
@Composable
private fun StrengthSlider(value: Float, onChange: (Float) -> Unit) {
  var v by remember(value) { mutableStateOf(value) }
  Column {
    Slider(value = v, onValueChange = { v = it }, onValueChangeFinished = { onChange(v) }, valueRange = -1f..1f)
    Row(Modifier.fillMaxWidth()) {
      Text("Less of this", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
      Text("More of this", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

private val durations = listOf("1 day" to 86_400_000L, "1 week" to 7 * 86_400_000L, "Forever" to 0L)

private fun untilText(b: Block): String =
  if (b.until == 0L) "Forever" else "Until " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(b.until))

/** Settings → Recommendations. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecommendationsSettings(onExport: () -> Unit, onImport: () -> Unit, onOpenTaste: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val p by Reco.profile.collectAsState()
  val profiles by Reco.profiles.collectAsState()
  val enabled by Reco.enabled.collectAsState()
  val paused by Reco.paused.collectAsState()
  var newProfile by remember { mutableStateOf(false) }
  var editProfile by remember { mutableStateOf(false) }
  var askImport by remember { mutableStateOf(false) }
  var askReset by remember { mutableStateOf(false) }

  Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Hint("Everything Cinora learns stays on this phone. It works with no YouTube or Google account.")
    Section("Your feed") {
      SwitchRow("Personalised Home", "Order Home by what you like. Off: YouTube's order (blocks still apply)", enabled) { Reco.setEnabled(it) }
      val onlyMine by com.example.core.Bloom.onlyMyTopics.collectAsState()
      SwitchRow("Only my topics", "Home shows only videos found for the topics you chose below. No trending, no discovery, nothing else", onlyMine) {
        com.example.core.Bloom.setOnlyMyTopics(it)
      }
      SwitchRow("Pause learning", "Watch without teaching Cinora anything, like incognito", paused) { Reco.setPaused(it) }
      Row(Modifier.fillMaxWidth().clickable(onClick = onOpenTaste), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text("Your taste", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
          Text("See and adjust what Cinora thinks you like", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Text("›", fontSize = 24.sp, color = colors.onSurfaceVariant)
      }
    }

    Section("Interested topics") {
      val context = LocalContext.current
      var own by remember { mutableStateOf("") }
      fun addOwn() {
        val added = Reco.addInterestText(own)
        if (added != null) android.widget.Toast.makeText(context, "Added \"$added\". Home will show more of it.", android.widget.Toast.LENGTH_SHORT).show()
        own = ""
      }
      Text("Your own topic", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
      Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
          own, { own = it }, singleLine = true,
          placeholder = { Text("F1, Virat Kohli, ghazal, chess…") },
          keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
          keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (own.isNotBlank()) addOwn() }),
          modifier = Modifier.weight(1f)
        )
        TextButton(onClick = { addOwn() }, enabled = own.isNotBlank()) { Text("Add") }
      }
      Text("Or tap a topic", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
      TopicChips()
      if (p.interests.isNotEmpty()) {
        Text("Your topics", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
        Hint("Slide right for more of a topic, left for less.")
      }
      p.interests.sortedWith(compareByDescending<com.example.reco.Interest> { it.key.startsWith("w:") }.thenByDescending { it.strength }).forEach { i ->
        Column {
          Row(verticalAlignment = Alignment.CenterVertically) {
            val c = if (i.key.startsWith("c:")) Meaning.concept(i.key.removePrefix("c:")) else null
            Text((c?.emoji ?: "✏️") + "  " + i.label, style = MaterialTheme.typography.titleSmall, color = colors.onSurface, modifier = Modifier.weight(1f))
            if (c == null) Text("Your own", style = MaterialTheme.typography.labelSmall, color = colors.primary, modifier = Modifier.padding(end = 4.dp))
            Text("✕", color = colors.onSurfaceVariant, modifier = Modifier.clip(CircleShape).clickable { Reco.removeInterest(i.key) }.padding(8.dp))
          }
          StrengthSlider(i.strength) { Reco.setInterest(i.key, i.label, it) }
        }
      }
    }

    Section("Blocked") {
      Hint("Never shown in Home, Shorts, Up next or search suggestions. Topics also block their Hindi and Hinglish words.")
      var text by remember { mutableStateOf("") }
      var kind by remember { mutableStateOf("topic") }
      var dur by remember { mutableStateOf(0L) }
      OutlinedTextField(text, { text = it }, singleLine = true, placeholder = { Text("A word, topic, channel or #hashtag") }, modifier = Modifier.fillMaxWidth())
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("topic" to "Word or topic", "channel" to "Channel", "hashtag" to "#Hashtag").forEach { (k, l) -> Pill(l, kind == k) { kind = k } }
      }
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        durations.forEach { (l, ms) -> Pill(l, dur == ms, Red) { dur = ms } }
      }
      TextButton(
        onClick = { Reco.block(text, if (text.trim().startsWith("#")) "hashtag" else kind, dur); text = "" },
        enabled = text.isNotBlank()
      ) { Text("Block") }
      val active = p.blocks.filter { it.active() }
      if (active.isEmpty()) Hint("Nothing blocked.")
      active.forEach { b ->
        Row(verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text((if (b.kind == "hashtag") "#" else "") + b.text, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            Text((if (b.kind == "channel") "Channel" else if (b.kind == "hashtag") "Hashtag" else "Topic") + " · " + untilText(b), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
          }
          TextButton(onClick = { Reco.unblock(b) }) { Text("Unblock") }
        }
      }
    }

    Section("Profiles") {
      Hint("Separate feeds for study, entertainment or a family member, so they don't mix.")
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        profiles.forEach { (id, name, emoji) -> Pill("$emoji $name", id == p.id) { Reco.switchProfile(id) } }
        Pill("+ New profile", false) { newProfile = true }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { editProfile = true }) { Text("Rename") }
        if (profiles.size > 1) TextButton(onClick = { Reco.deleteProfile(p.id) }) { Text("Delete this profile", color = Red) }
      }
    }

    Section("What Cinora learned") {
      val s = p.signals
      Hint("From ${s["finished"] ?: 0} finished, ${s["liked"] ?: 0} liked, ${s["saved"] ?: 0} saved and ${s["skipped"] ?: 0} skipped videos in \"${p.name}\".")
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("Export to a file", false, onClick = onExport)
        Pill("Import", false) { askImport = true }
        Pill("Reset what Cinora learned", false, Red) { askReset = true }
      }
      Hint("The file has everything: topics, blocks, strengths, channels, watch signals and profiles. It's also in Settings → Backup.")
    }
  }

  if (newProfile || editProfile) {
    var name by remember { mutableStateOf(if (editProfile) p.name else "") }
    var emoji by remember { mutableStateOf(if (editProfile) p.emoji else "📚") }
    AlertDialog(
      onDismissRequest = { newProfile = false; editProfile = false },
      title = { Text(if (editProfile) "Rename profile" else "New profile") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(name, { name = it.take(20) }, singleLine = true, placeholder = { Text("Study, Family, Mum…") })
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("🙂", "📚", "🎮", "🎵", "👨‍👩‍👧", "🧒", "🍳", "⚽").forEach { e -> Pill(e, emoji == e) { emoji = e } }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = {
          if (editProfile) Reco.renameProfile(p.id, name.ifBlank { p.name }, emoji) else Reco.addProfile(name, emoji)
          newProfile = false; editProfile = false
        }) { Text(if (editProfile) "Save" else "Create") }
      },
      dismissButton = { TextButton(onClick = { newProfile = false; editProfile = false }) { Text("Cancel") } }
    )
  }
  if (askImport) {
    AlertDialog(
      onDismissRequest = { askImport = false },
      title = { Text("Import recommendations") },
      text = { Text("Merge the file with what Cinora learned here, or replace everything with the file?") },
      confirmButton = { TextButton(onClick = { RecoImportMode.replace = false; askImport = false; onImport() }) { Text("Merge") } },
      dismissButton = { TextButton(onClick = { RecoImportMode.replace = true; askImport = false; onImport() }) { Text("Replace", color = Red) } }
    )
  }
  if (askReset) {
    var all by remember { mutableStateOf(false) }
    AlertDialog(
      onDismissRequest = { askReset = false },
      title = { Text("Reset what Cinora learned?") },
      text = {
        Column {
          Text("Forgets watch history signals, channel likes and habits for \"${p.name}\".")
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { all = !all }) {
            Checkbox(all, { all = it })
            Text("Also clear my interested and blocked topics")
          }
        }
      },
      confirmButton = { TextButton(onClick = { Reco.reset(all); askReset = false }) { Text("Reset", color = Red) } },
      dismissButton = { TextButton(onClick = { askReset = false }) { Text("Cancel") } }
    )
  }
}

/** "Your taste": top topics as bubbles, each with a slider. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun YourTastePage() {
  val colors = MaterialTheme.colorScheme
  val p by Reco.profile.collectAsState()
  val topics = remember(p) { Reco.tasteTopics().take(16) }
  var selected by remember { mutableStateOf<String?>(null) }
  Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Hint("${p.emoji} ${p.name}: the bigger the bubble, the more Cinora thinks you like it. Tap one to adjust it.")
    if (topics.isEmpty()) {
      Hint("Nothing yet. Watch a few videos, or pick topics in Settings → Recommendations.")
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
      topics.forEach { (key, label, w) ->
        val size = (62 + 70 * abs(w)).dp
        val tint = if (w >= 0) colors.primary else Red
        Box(
          Modifier.size(size).clip(CircleShape).background(tint.copy(alpha = 0.14f + 0.5f * abs(w)))
            .border(if (selected == key) 3.dp else 0.dp, if (selected == key) colors.onSurface else Color.Transparent, CircleShape)
            .clickable { selected = if (selected == key) null else key },
          contentAlignment = Alignment.Center
        ) {
          Text(label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(6.dp))
        }
      }
    }
    selected?.let { key ->
      val t = topics.firstOrNull { it.first == key }
      if (t != null) {
        Section(t.second) {
          val current = p.interests.firstOrNull { it.key == key }?.strength ?: t.third
          StrengthSlider(current) { Reco.setInterest(key, t.second.substringAfter(' '), it) }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { Reco.block(t.second.substringAfter(' '), "topic", 0); selected = null }) { Text("Block this topic", color = Red) }
          }
        }
      }
    }
    val chans = remember(p) { Reco.topChannels(8) }
    if (chans.isNotEmpty()) {
      Section("Channels you watch most") {
        chans.forEach { (c, _) ->
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleSmall, color = colors.onSurface, modifier = Modifier.weight(1f))
            TextButton(onClick = { Reco.block(c, "channel", 0) }) { Text("Block") }
          }
        }
      }
    }
    val habits = remember(p) {
      listOf("morning" to "Mornings", "afternoon" to "Afternoons", "evening" to "Evenings", "night" to "Nights").mapNotNull { (part, label) ->
        val merged = HashMap<String, Float>()
        p.habits.filterKeys { it.endsWith(part) }.values.forEach { m -> m.forEach { (k, v) -> merged[k] = (merged[k] ?: 0f) + v } }
        val top = merged.entries.filter { it.value > 0.8f }.sortedByDescending { it.value }.take(2).mapNotNull { Meaning.concept(it.key.removePrefix("c:"))?.label }
        if (top.isEmpty()) null else "$label: ${top.joinToString(", ")}"
      }
    }
    if (habits.isNotEmpty()) Section("Your habits") { habits.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface) } }
  }
}

/** "Why am I seeing this?", with one tap to adjust. */
@Composable
fun WhyDialog(item: PlexoMediaItem, onDismiss: () -> Unit) {
  val reasons = remember(item.id) { Reco.explain(item) }
  val context = LocalContext.current
  fun toast(t: String) = android.widget.Toast.makeText(context, t, android.widget.Toast.LENGTH_SHORT).show()
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Why am I seeing this?") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        reasons.forEach { r ->
          Column {
            Text("• " + r.text, style = MaterialTheme.typography.bodyMedium)
            val key = r.topicKey
            if (key != null) {
              val label = if (key.startsWith("c:")) Meaning.concept(key.removePrefix("c:"))?.label ?: key else key.removePrefix("w:")
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                Pill("More $label", false, Green) { Reco.setInterest(key, label, 0.8f); toast("More $label coming up"); onDismiss() }
                Pill("Less $label", false, Red) { Reco.setInterest(key, label, -0.7f); toast("Less $label from now on"); onDismiss() }
              }
            }
            r.channel?.let { ch ->
              Row(Modifier.padding(top = 4.dp)) {
                Pill("Block $ch", false, Red) { Reco.block(ch, "channel", 0); toast("$ch blocked"); onDismiss() }
              }
            }
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = { Reco.notInterested(item); toast("Got it, fewer like this"); onDismiss() }) { Text("Not interested") } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
  )
}

/** ⋮ → Block this topic: pick the topic or word, and for how long. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlockTopicDialog(item: PlexoMediaItem, onDismiss: () -> Unit) {
  val f = remember(item.id) { Reco.features(item) }
  val options = remember(item.id) {
    (f.concepts.mapNotNull { Meaning.concept(it)?.label } + f.hashtags.map { "#$it" } + f.words.take(4)).distinct()
  }
  var pick by remember { mutableStateOf(options.firstOrNull().orEmpty()) }
  var dur by remember { mutableStateOf(0L) }
  val context = LocalContext.current
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Block a topic") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (options.isEmpty()) Text("Cinora couldn't find a topic in this video. Type one in Settings → Recommendations.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          options.forEach { o -> Pill(o, pick == o, Red) { pick = o } }
        }
        Text("For how long?", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { durations.forEach { (l, ms) -> Pill(l, dur == ms) { dur = ms } } }
        Hint("Handy for spoilers, exam time or a breakup.")
      }
    },
    confirmButton = {
      TextButton(enabled = pick.isNotBlank(), onClick = {
        Reco.block(pick, if (pick.startsWith("#")) "hashtag" else "topic", dur)
        android.widget.Toast.makeText(context, "\"$pick\" blocked", android.widget.Toast.LENGTH_SHORT).show()
        onDismiss()
      }) { Text("Block") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
  )
}

/** Mood chips on Home: Chill, Learn, Laugh, Music, Long watch. Tap to change the feed at once. */
@Composable
fun MoodChips(modifier: Modifier = Modifier) {
  val mood by Reco.mood.collectAsState()
  LazyRow(modifier = modifier, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    items(Reco.moods, key = { "mood_" + it.first }) { (m, e) ->
      val on = mood == m
      Text(
        "$e $m",
        style = MaterialTheme.typography.labelLarge,
        color = if (on) Color.White else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.clip(RoundedCornerShape(50))
          .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
          .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = if (on) 0f else 0.35f), RoundedCornerShape(50))
          .clickable { Reco.setMood(m) }
          .padding(horizontal = 14.dp, vertical = 8.dp)
      )
    }
  }
}

/** Swipe cards (as planned): swipe left to save to Watch later, right for Not interested. */
@Composable
fun SwipeFeedback(item: PlexoMediaItem, content: @Composable () -> Unit) {
  val offset = remember(item.id) { Animatable(0f) }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val actions = com.example.ui.components.LocalVideoActions.current
  var width by remember { mutableStateOf(1f) }
  Box(
    Modifier.fillMaxWidth()
      .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
      .pointerInput(item.id) {
        detectHorizontalDragGestures(
          onDragEnd = {
            val v = offset.value
            scope.launch {
              when {
                v > width * 0.32f -> {
                  offset.animateTo(width * 1.1f, tween(180))
                  Reco.notInterested(item)
                  android.widget.Toast.makeText(context, "Not interested. You'll see fewer like this", android.widget.Toast.LENGTH_SHORT).show()
                }
                v < -width * 0.32f -> {
                  actions?.watchLater?.invoke(item)
                  android.widget.Toast.makeText(context, "Saved to Watch later", android.widget.Toast.LENGTH_SHORT).show()
                  offset.animateTo(0f, spring())
                }
                else -> offset.animateTo(0f, spring())
              }
            }
          },
          onDragCancel = { scope.launch { offset.animateTo(0f, spring()) } }
        ) { change, dx ->
          change.consume()
          scope.launch { offset.snapTo((offset.value + dx).coerceIn(-width * 0.6f, width)) }
        }
      }
  ) {
    val v = offset.value
    if (v != 0f) {
      val right = v > 0
      Box(
        Modifier.matchParentSize().clip(RoundedCornerShape(18.dp)).background((if (right) Red else Color(0xFF3B82F6)).copy(alpha = (abs(v) / (width * 0.32f)).coerceIn(0f, 1f) * 0.9f)),
        contentAlignment = if (right) Alignment.CenterStart else Alignment.CenterEnd
      ) {
        Text(if (right) "🚫  Not interested" else "Watch later  🕒", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 24.dp))
      }
    }
    Box(Modifier.graphicsLayer { translationX = v }) { content() }
  }
}

