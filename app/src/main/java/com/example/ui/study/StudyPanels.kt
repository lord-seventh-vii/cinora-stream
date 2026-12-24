package com.example.ui.study

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.example.study.BoardStore
import com.example.study.CaughtBoard
import com.example.study.StudyAsk
import com.example.study.StudyData
import com.example.study.StudyExam
import com.example.study.StudyFeatures
import com.example.study.StudyPrefs
import com.example.study.StudyProgress
import com.example.ui.theme.FlowCyan
import com.example.ui.theme.PlexoSurfaceCard

@Composable
internal fun featureOn(key: String): Boolean {
  val map by StudyFeatures.on.collectAsState()
  val enabled by StudyPrefs.enabled.collectAsState()
  return enabled && (map[key] ?: false)
}

// ---------------- Full exam list ----------------

/** Every exam, with a search box and category chips (Group A–D, Central govt, PSU…). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExamPicker(selected: String, onPick: (StudyExam) -> Unit) {
  val colors = MaterialTheme.colorScheme
  var open by remember { mutableStateOf(false) }
  Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.onSurface.copy(alpha = 0.07f)).clickable { open = true }.padding(horizontal = 14.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(Modifier.weight(1f)) {
      Text("Exam", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
      Text(selected.ifBlank { "Pick an exam" }, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
    }
    Text("${StudyData.exams.size} exams ▾", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
  }
  if (!open) return
  var query by remember { mutableStateOf("") }
  var chip by remember { mutableStateOf<String?>(null) }
  val list = StudyData.exams.filter { e ->
    (chip == null || chip in e.chips) &&
      (query.isBlank() || e.name.contains(query, true) || e.category.contains(query, true))
  }
  AlertDialog(
    onDismissRequest = { open = false },
    confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } },
    title = { Text("Choose your exam") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SearchBox(query, "Search exams, e.g. SSC, NEET, Railways") { query = it }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Chip("All", chip == null) { chip = null }
          StudyData.examChips.forEach { c -> Chip(c, chip == c) { chip = if (chip == c) null else c } }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
          val grouped = list.groupBy { it.category }
          grouped.forEach { (cat, exams) ->
            item(key = "h_$cat") { Text(cat.uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)) }
            items(exams, key = { "e_" + it.name }) { e ->
              Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (e.name == selected) colors.primary.copy(alpha = 0.14f) else Color.Transparent)
                  .clickable { onPick(e); open = false }.padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text(e.name, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface, modifier = Modifier.weight(1f))
                Text(e.chips.take(2).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
              }
            }
          }
          if (list.isEmpty()) item { Hint("No exam matched. Try another word, or pick All.") }
        }
      }
    }
  )
}

// ---------------- Free courses tab ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FreeCoursesPanel(actions: StudyActions) {
  var subject by rememberSaveable { mutableStateOf(StudyData.freeSubjects.firstOrNull().orEmpty()) }
  var level by rememberSaveable { mutableStateOf("College") }
  var source by rememberSaveable { mutableStateOf<String?>(null) }
  var typed by rememberSaveable { mutableStateOf("") }
  PlexoSurfaceCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Caption("SUBJECT")
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StudyData.freeSubjects.forEach { s -> Chip(s, subject == s && typed.isBlank()) { subject = s; typed = "" } }
      }
      SearchBox(typed, "Or type any subject") { typed = it }
      Caption("LEVEL")
      ChipRow(StudyData.freeLevels, level) { level = it }
      Caption("FROM")
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("All free sources", source == null) { source = null }
        StudyData.freeSources.forEach { s -> Chip(s.name, source == s.name) { source = if (source == s.name) null else s.name } }
      }
      StudyData.freeSources.firstOrNull { it.name == source }?.let { Hint(it.note) }
      FindButton(enabled = (typed.ifBlank { subject }).isNotBlank()) {
        actions.search(StudyAsk.FreeCourse(typed.ifBlank { subject }, level, source))
      }
    }
  }
}

// ---------------- My study: progress ----------------

@Composable
internal fun ProgressSection(actions: StudyActions) {
  val colors = MaterialTheme.colorScheme
  val minutes by StudyProgress.minutes.collectAsState()
  val done by StudyProgress.done.collectAsState()
  val ticked by StudyProgress.ticked.collectAsState()
  val goal by StudyProgress.goal.collectAsState()
  val distractions by StudyProgress.distractions.collectAsState()
  val examDate by StudyPrefs.examDateMs.collectAsState()
  val filters by StudyPrefs.filters.collectAsState()
  val today = minutes[StudyProgress.today()] ?: 0
  val due = remember(done) { StudyProgress.dueRevisions() }
  val chapters = remember(filters, ticked) { syllabusChapters(filters) }
  val left = chapters.filter { it.key !in ticked }
  val daysLeft = if (examDate > 0) StudyProgress.daysUntil(examDate).coerceAtLeast(1) else 0
  val perDay = if (daysLeft > 0) ((left.size + daysLeft - 1) / daysLeft).coerceAtLeast(1) else 2

  Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
    // Daily target card
    if (featureOn("dailycard")) {
      PlexoSurfaceCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
          Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(FlowCyan.copy(alpha = 0.18f), colors.primary.copy(alpha = 0.14f)))).padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Text("🎯 Today", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.onSurface)
          if (featureOn("streak")) {
            val p = (today.toFloat() / goal).coerceIn(0f, 1f)
            Text("$today of $goal min" + if (today >= goal) " · goal reached ✅" else "", style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
            Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(colors.onSurface.copy(alpha = 0.1f))) {
              Box(Modifier.fillMaxWidth(p).height(8.dp).clip(RoundedCornerShape(4.dp)).background(FlowCyan))
            }
          }
          if (featureOn("plan") && left.isNotEmpty()) {
            Text("Chapters for today:", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            left.take(perDay).forEach { c -> Text("• ${c.subject}: ${c.chapter}", style = MaterialTheme.typography.bodyMedium, color = colors.onSurface) }
          }
          if (featureOn("revision") && due.isNotEmpty()) Text("🔁 ${due.size} lecture" + (if (due.size == 1) "" else "s") + " to revise today", style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
        }
      }
    }

    // Streak and goal
    if (featureOn("streak")) {
      PlexoSurfaceCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
          Text("🔥", style = MaterialTheme.typography.headlineMedium)
          Column(Modifier.weight(1f).padding(start = 12.dp)) {
            val s = StudyProgress.streak()
            Text("$s-day streak", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.onSurface)
            Text("Daily goal: $goal minutes", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
          }
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallAction(Icons.Rounded.Remove, "") { StudyProgress.setGoal(goal - 10) }
            SmallAction(Icons.Rounded.Add, "") { StudyProgress.setGoal(goal + 10) }
          }
        }
      }
    }

    // Time stats
    if (featureOn("timestats")) {
      Caption("⏱️ TIME STUDIED · LAST 7 DAYS")
      val days = StudyProgress.lastDays(7)
      val max = (days.maxOfOrNull { it.second } ?: 0).coerceAtLeast(30)
      Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        days.forEach { (d, m) ->
          Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (m > 0) "$m" else "", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            Box(Modifier.fillMaxWidth().height((70f * m / max).dp.coerceAtLeast(3.dp)).clip(RoundedCornerShape(6.dp)).background(if (d == StudyProgress.today()) FlowCyan else colors.primary.copy(alpha = 0.55f)))
            Text(dayLetter(d), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
          }
        }
      }
      if (featureOn("distraction")) Hint("Distractions today: ${distractions[StudyProgress.today()] ?: 0} (times you left a lecture for another video)")
    } else if (featureOn("distraction")) {
      Hint("Distractions today: ${distractions[StudyProgress.today()] ?: 0}")
    }

    // Weekly report card
    if (featureOn("weekly")) {
      val w = remember(minutes, done, ticked) { StudyProgress.week() }
      PlexoSurfaceCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("📋 Weekly report card", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = colors.onSurface)
          Row(Modifier.fillMaxWidth()) {
            Stat("${w.minutes / 60}h ${w.minutes % 60}m", "studied", Modifier.weight(1f))
            Stat("${w.lectures}", "lectures", Modifier.weight(1f))
            Stat("${w.chapters}", "chapters", Modifier.weight(1f))
          }
          if (w.bestMinutes > 0) Hint("Best day: ${w.bestDay} with ${w.bestMinutes} minutes")
        }
      }
    }

    // Badges
    if (featureOn("badges")) {
      val b = remember(minutes, done, ticked) { StudyProgress.badges() }
      Caption("🏅 BADGES")
      if (b.isEmpty()) Hint("Finish your first lecture to earn a badge.")
      else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        b.forEach { (e, n) ->
          Column(
            Modifier.width(88.dp).clip(RoundedCornerShape(16.dp)).background(colors.onSurface.copy(alpha = 0.06f)).padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
          ) {
            Text(e, style = MaterialTheme.typography.headlineSmall)
            Text(n, style = MaterialTheme.typography.labelSmall, color = colors.onSurface, maxLines = 2)
          }
        }
      }
    }

    // Revision reminders
    if (featureOn("revision")) {
      Caption("🔁 REVISION DUE")
      if (due.isEmpty()) Hint("Finished lectures come back here after 1, 7 and 30 days.")
      due.take(12).forEach { d ->
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { actions.playById(d.id, d.title) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(listOf("Day 1", "Day 7", "Day 30").getOrElse(d.revised) { "" }, style = MaterialTheme.typography.labelLarge, color = FlowCyan, modifier = Modifier.width(56.dp))
          Text(d.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), color = colors.onSurface)
          TextButton(onClick = { StudyProgress.revised(d.id) }) { Text("Done") }
        }
      }
    }

    // Syllabus tracker
    if (featureOn("tracker")) {
      Caption("✅ SYLLABUS · ${scopeOf(filters).uppercase()}")
      if (chapters.isEmpty()) Hint("Pick your class in the School tab, or an exam in the Competitive tab, to see its chapters.")
      else {
        val pct = 100 * (chapters.size - left.size) / chapters.size
        Text("$pct% done · ${chapters.size - left.size} of ${chapters.size} chapters" + if (featureOn("plan") && daysLeft > 0) " · about $perDay a day to finish by the exam" else "",
          style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
        var openSubject by remember { mutableStateOf<String?>(null) }
        chapters.groupBy { it.subject }.forEach { (subj, list) ->
          val n = list.count { it.key in ticked }
          Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { openSubject = if (openSubject == subj) null else subj }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(subj, style = MaterialTheme.typography.titleSmall, color = colors.onSurface, modifier = Modifier.weight(1f))
            Text("$n/${list.size} " + if (openSubject == subj) "▴" else "▾", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
          }
          if (openSubject == subj) list.forEach { c ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
              Checkbox(checked = c.key in ticked, onCheckedChange = { StudyProgress.tick(c.key, it) })
              Text(c.chapter, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
  Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    Text(value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

private fun dayLetter(d: String): String =
  runCatching { java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault()).format(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(d)!!).take(2) }.getOrDefault("")

internal data class SyllabusChapter(val subject: String, val chapter: String, val key: String)

/** The syllabus being tracked: the chosen exam if one was searched last, otherwise the class. */
internal fun scopeOf(f: com.example.study.StudyFilters): String = if (StudyPrefs.trackExam.value) f.exam else f.klass

internal fun syllabusChapters(f: com.example.study.StudyFilters): List<SyllabusChapter> {
  val scope = scopeOf(f)
  val subjects =
    if (StudyPrefs.trackExam.value) StudyData.exam(f.exam)?.subjects.orEmpty()
    else StudyData.subjectsFor(StudyData.country(f.country), f.klass, f.board)
  return subjects.flatMap { (s, list) -> list.map { c -> SyllabusChapter(s, c, "$scope|$s|$c") } }
}

// ---------------- Doubts ----------------

@Composable
internal fun DoubtsSection(actions: StudyActions) {
  val colors = MaterialTheme.colorScheme
  val doubts = actions.notes().filter { it.noteText.startsWith("❓") }
  Caption("❓ DOUBTS")
  if (doubts.isEmpty()) Hint("Tap 🎓 → Doubt in the player when something doesn't make sense. It's saved at that second.")
  doubts.sortedByDescending { it.id }.forEach { n ->
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { actions.openNote(n) }.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
      Text(time(n.timestampMs), style = MaterialTheme.typography.labelLarge, color = Color(0xFFF59E0B), modifier = Modifier.width(64.dp))
      Column(Modifier.weight(1f)) {
        Text(n.noteText.removePrefix("❓ Doubt").removePrefix(":").trim().ifBlank { "Doubt" }, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
        Text(n.videoTitle, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      TextButton(onClick = { actions.deleteNote(n.id) }) { Text("Solved") }
    }
  }
}

// ---------------- Flashcards from boards ----------------

@Composable
internal fun FlashcardsDialog(title: String, boards: List<CaughtBoard>, onClose: () -> Unit) {
  val context = LocalContext.current
  var i by remember { mutableIntStateOf(0) }
  var shown by remember { mutableStateOf(false) }
  var again by remember { mutableStateOf(listOf<CaughtBoard>()) }
  val deck = remember { mutableStateOf(boards) }
  val b = deck.value.getOrNull(i)
  AlertDialog(
    onDismissRequest = onClose,
    title = { Text(if (b == null) "Deck done 🎉" else "Card ${i + 1} of ${deck.value.size}") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (b == null) {
          Text(if (again.isEmpty()) "You knew every board." else "${again.size} card" + (if (again.size == 1) "" else "s") + " to go again.")
        } else {
          Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Color(0xFF1F2937)).clickable { shown = true }, contentAlignment = Alignment.Center) {
            if (shown) coil.compose.AsyncImage(model = BoardStore.fileOf(context, b), contentDescription = "Board", modifier = Modifier.fillMaxWidth())
            else Text("Recall what was on this board.\nTap to check.", color = Color.White, style = MaterialTheme.typography.bodyMedium)
          }
        }
      }
    },
    confirmButton = {
      if (b == null) {
        if (again.isNotEmpty()) TextButton(onClick = { deck.value = again; again = emptyList(); i = 0; shown = false }) { Text("Go again") }
        else TextButton(onClick = onClose) { Text("Close") }
      } else TextButton(onClick = { i++; shown = false }, enabled = shown) { Text("Got it") }
    },
    dismissButton = {
      if (b != null) TextButton(onClick = { again = again + b; i++; shown = false }, enabled = shown) { Text("Again") }
      else TextButton(onClick = onClose) { Text("Close") }
    }
  )
}

/** Offline study pack quality picker. */
@Composable
internal fun QualityDialog(name: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Download \"$name\"") },
    text = {
      Column {
        Hint("One quality for every lecture. Lower uses less storage.")
        Spacer(Modifier.height(8.dp))
        listOf("360p" to "Smallest, fine for board work", "480p" to "Good balance", "720p" to "Clear text on the board", "Best" to "Highest available").forEach { (q, sub) ->
          Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(q) }.padding(vertical = 10.dp, horizontal = 6.dp)) {
            Text(q, style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(64.dp))
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
  )
}
