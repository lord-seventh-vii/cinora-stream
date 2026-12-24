package com.example.ui.study

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.player.PlexoMediaItem
import com.example.study.BoardStore
import com.example.study.CaughtBoard
import com.example.study.ScoredPlaylist
import com.example.study.ScoredVideo
import com.example.study.StudyAsk
import com.example.study.StudyData
import com.example.study.StudyGroup
import com.example.study.StudyPrefs
import com.example.study.StudyFeatures
import com.example.ui.components.ThumbImage
import com.example.ui.theme.FlowCyan
import com.example.ui.theme.PlexoSurfaceCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Everything the Study screen needs from the rest of the app. */
class StudyActions(
  val search: (StudyAsk) -> Unit,
  val play: (List<PlexoMediaItem>, Int) -> Unit,
  val playCourse: (url: String, name: String) -> Unit,
  val follow: (url: String, name: String, channel: String, autoDownload: Boolean) -> Unit,
  val unfollow: (url: String) -> Unit,
  val notes: () -> List<com.example.data.VideoNoteEntity>,
  val openNote: (com.example.data.VideoNoteEntity) -> Unit,
  val deleteNote: (Long) -> Unit,
  val clearMessage: () -> Unit,
  val playById: (id: String, title: String) -> Unit = { _, _ -> },
  val downloadCourse: (url: String, name: String, quality: String) -> Unit = { _, _, _ -> },
  val listenCourse: (url: String, name: String) -> Unit = { _, _ -> },
  /** Starts a Together study room (null when Together mode is off). */
  val startStudyRoom: (() -> Unit)? = null
)

private val schoolExamChips = listOf("Board exam revision", "NCERT solutions", "PYQs")
private val languages = listOf("Any", "English", "Hindi", "Hinglish")

/**
 * 🎓 Study mode: find the right lectures for your country, class and board, or for a
 * competitive exam. Results are scored on the phone and sorted into groups.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudyScreen(
  loading: Boolean,
  results: List<StudyGroup>,
  message: String?,
  actions: StudyActions,
  onClose: () -> Unit,
  modifier: Modifier = Modifier
) {
  val colors = MaterialTheme.colorScheme
  val context = LocalContext.current
  // Lists are normally read in the background at startup; this only waits if that hasn't finished.
  remember { com.example.study.StudyData.load(context.applicationContext) }
  val filters by StudyPrefs.filters.collectAsState()
  val school = featureOn("school")
  val comp = featureOn("competitive")
  val free = featureOn("free")
  val tabs = listOfNotNull("school".takeIf { school }, "comp".takeIf { comp }, "free".takeIf { free }, "mine")
  var tabKey by rememberSaveable { mutableStateOf(tabs.first()) }
  if (tabKey !in tabs) tabKey = tabs.first()
  BackHandler(onBack = onClose)

  LaunchedEffect(message) {
    if (message != null) {
      Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
      actions.clearMessage()
    }
  }

  Column(modifier.fillMaxSize().background(colors.background).statusBarsPadding()) {
    // Top bar
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = colors.onSurface)
      }
      Column(Modifier.weight(1f).padding(start = 4.dp)) {
        Text("Study mode 🎓", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = colors.onSurface)
        Text("Lectures that teach. Memes stay outside.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
      }
      if (featureOn("countdown")) Countdown()
    }
    // Tabs
    Row(
      Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()).clip(RoundedCornerShape(50)).background(colors.onSurface.copy(alpha = 0.08f)).padding(3.dp)
    ) {
      tabs.forEach { k ->
        Seg(when (k) { "school" -> "School"; "comp" -> "Competitive exams"; "free" -> "Free courses"; else -> "My study" }, tabKey == k) { tabKey = k }
      }
    }
    Spacer(Modifier.height(8.dp))

    LazyColumn(
      Modifier.fillMaxSize(),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      when (tabKey) {
        "school" -> item(key = "school") { SchoolPanel(filters, actions) }
        "comp" -> item(key = "comp") { CompetitivePanel(filters, actions) }
        "free" -> item(key = "free") { FreeCoursesPanel(actions) }
        else -> item(key = "mine") { MyStudyPanel(actions) }
      }
      if (tabKey != "mine") {
        if (loading) {
          item(key = "loading") {
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) { com.example.ui.components.CuteLoader() }
          }
        }
        results.forEach { g ->
          item(key = "g_" + g.key) { ResultGroup(g, actions) }
        }
      }
    }
  }
}

// ---------------- School ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SchoolPanel(f: com.example.study.StudyFilters, actions: StudyActions) {
  val colors = MaterialTheme.colorScheme
  val country = StudyData.country(f.country)
  val subjects = remember(f.country, f.klass, f.board) { StudyData.subjectsFor(country, f.klass, f.board) }
  var subject by rememberSaveable(f.country, f.klass, f.board) { mutableStateOf(subjects.keys.firstOrNull().orEmpty()) }
  var chapter by rememberSaveable { mutableStateOf("") }
  var examChip by rememberSaveable { mutableStateOf<String?>(null) }
  val chapters = subjects[subject].orEmpty()

  PlexoSurfaceCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Caption("WHERE YOU STUDY")
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Drop("Country", f.country, StudyData.countries.map { it.name }) { c ->
          val nc = StudyData.country(c)
          StudyPrefs.setFilters(f.copy(country = c, klass = nc.classes.getOrElse(nc.classes.size - 3) { nc.classes.last() }, board = nc.boards.first()))
        }
        Drop("Class", f.klass, country.classes) { StudyPrefs.setFilters(f.copy(klass = it)) }
        Drop("Board", f.board, country.boards) { StudyPrefs.setFilters(f.copy(board = it)) }
      }
      if (featureOn("langfilter")) {
        Caption("LANGUAGE")
        ChipRow(languages, f.language) { StudyPrefs.setFilters(f.copy(language = it)) }
      }
      Text("Saved: every study search uses these until you change them.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
  }

  Spacer(Modifier.height(14.dp))
  PlexoSurfaceCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Caption("SUBJECT")
      if (subjects.isEmpty()) Text("Type any subject and chapter below.", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
      else ChipRow(subjects.keys.toList(), subject) { subject = it; chapter = "" }
      SearchBox(chapter, "Type any chapter or topic") { chapter = it }
      if (chapters.isNotEmpty()) {
        Caption("CHAPTERS · ${f.klass.uppercase()}")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          chapters.forEach { c -> Chip(c, chapter == c) { chapter = if (chapter == c) "" else c } }
        }
      }
      Caption("EXAM HELP")
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        schoolExamChips.forEach { c -> Chip(c, examChip == c) { examChip = if (examChip == c) null else c } }
      }
      FindButton(enabled = subject.isNotBlank() || chapter.isNotBlank()) {
        StudyPrefs.setTrackExam(false)
        actions.search(StudyAsk.School(subject, chapter, examChip))
      }
    }
  }
}

// ---------------- Competitive exams ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompetitivePanel(f: com.example.study.StudyFilters, actions: StudyActions) {
  val colors = MaterialTheme.colorScheme
  val exam = StudyData.exam(f.exam) ?: StudyData.exams.firstOrNull()
  var subject by rememberSaveable(f.exam) { mutableStateOf(exam?.subjects?.keys?.firstOrNull().orEmpty()) }
  var topic by rememberSaveable(f.exam) { mutableStateOf("") }
  PlexoSurfaceCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Caption("EXAM")
      ExamPicker(exam?.name ?: "") { StudyPrefs.setFilters(f.copy(exam = it.name)) }
      if (exam != null) {
        Caption("SUBJECT")
        ChipRow(exam.subjects.keys.toList(), subject) { subject = it; topic = "" }
        Caption("TOPIC")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          exam.subjects[subject].orEmpty().forEach { t -> Chip(t, topic == t) { topic = if (topic == t) "" else t } }
        }
        SearchBox(topic, "Or type any topic") { topic = it }
      }
      if (featureOn("langfilter")) {
        Caption("LANGUAGE")
        ChipRow(languages, f.language) { StudyPrefs.setFilters(f.copy(language = it)) }
      }
      if (featureOn("onlyteaching")) Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text("Only teaching", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
          Text("Hides motivation, clickbait and \"how I cleared\" vlogs", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Switch(checked = f.onlyTeaching, onCheckedChange = { StudyPrefs.setFilters(f.copy(onlyTeaching = it)) })
      }
      FindButton(enabled = exam != null) { exam?.let { StudyPrefs.setTrackExam(true); actions.search(StudyAsk.Competitive(it.name, subject, topic)) } }
    }
  }
  if (exam?.currentAffairs == true) {
    Spacer(Modifier.height(14.dp))
    PlexoSurfaceCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
      Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Caption("CURRENT AFFAIRS · ${exam.name.uppercase()}")
        Text("Newest first.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("Daily", "Weekly", "Monthly").forEach { span -> Chip(span, false) { actions.search(StudyAsk.CurrentAffairs(exam.name, span)) } }
        }
      }
    }
  }
}

// ---------------- My study: courses, notes, boards ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MyStudyPanel(actions: StudyActions) {
  val colors = MaterialTheme.colorScheme
  val context = LocalContext.current
  val scope = androidx.compose.runtime.rememberCoroutineScope()
  val courses by StudyPrefs.courses.collectAsState()
  val notes = actions.notes()
  val boards by BoardStore.boards.collectAsState()
  var openBoard by remember { mutableStateOf<CaughtBoard?>(null) }

  var packFor by remember { mutableStateOf<com.example.study.FollowedCourse?>(null) }
  var flash by remember { mutableStateOf<Pair<String, List<CaughtBoard>>?>(null) }
  Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
    ProgressSection(actions)
    if (featureOn("studyroom") && actions.startStudyRoom != null) {
      PlexoSurfaceCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth(), onClick = actions.startStudyRoom) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
          Text("👥", style = MaterialTheme.typography.headlineSmall)
          Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text("Start a study room", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            Text("Friends join with a code: shared Pomodoro and walkie-talkie, each on their own lecture", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
          }
        }
      }
    }
    Caption("COURSES YOU FOLLOW")
    if (courses.isEmpty()) Hint("Tap Follow on a full course: it goes into your Library, and new lectures arrive by themselves while the app is open.")
    courses.forEach { c ->
      PlexoSurfaceCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth(), onClick = { actions.playCourse(c.url, c.name) }) {
       Column {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text(c.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = colors.onSurface)
            Text(listOfNotNull(c.channel.ifBlank { null }, "${c.knownIds.size} lectures", if (c.autoDownload) "downloads new ones" else null).joinToString(" · "),
              style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
          }
          TextButton(onClick = { actions.unfollow(c.url) }) { Text("Unfollow") }
        }
        if (featureOn("offline") || featureOn("audiorev")) {
          Row(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction(Icons.Rounded.PlayArrow, "Resume") { actions.playCourse(c.url, c.name) }
            if (featureOn("offline")) SmallAction(Icons.Rounded.Add, "Download course") { packFor = c }
            if (featureOn("audiorev")) SmallAction(Icons.Rounded.PlayArrow, "Listen") { actions.listenCourse(c.url, c.name) }
          }
        }
      }
       }
    }
    packFor?.let { c -> QualityDialog(c.name, onPick = { q -> actions.downloadCourse(c.url, c.name, q); packFor = null }, onDismiss = { packFor = null }) }
    flash?.let { (t, list) -> FlashcardsDialog(t, list) { flash = null } }

    Caption("✍️ NOTES")
    if (notes.isEmpty()) Hint("While a lecture plays, tap 🎓 → Note in the player to save a note at that exact second. Tap a note later to jump back there.")
    notes.filterNot { it.noteText.startsWith("❓") }.sortedWith(compareBy({ it.videoTitle }, { it.timestampMs })).groupBy { it.videoTitle }.forEach { (title, list) ->
      PlexoSurfaceCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(title.ifBlank { "Lecture" }, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis, color = colors.onSurface)
          list.forEach { n ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { actions.openNote(n) }.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
              Text(time(n.timestampMs), style = MaterialTheme.typography.labelLarge, color = FlowCyan, modifier = Modifier.width(64.dp))
              Text(n.noteText, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), color = colors.onSurface)
              Icon(Icons.Rounded.Close, "Delete note", tint = colors.onSurfaceVariant, modifier = Modifier.size(28.dp).clip(CircleShape).clickable { actions.deleteNote(n.id) }.padding(5.dp))
            }
          }
        }
      }
    }

    if (featureOn("doubt")) DoubtsSection(actions)

    if (com.example.core.Features.CLEAN_BOARD) Caption("📸 CAUGHT BOARDS")
    if (com.example.core.Features.CLEAN_BOARD && boards.isEmpty()) Hint("Turn on Clean board in Experimental Lab → Study mode. Board catcher saves a clean copy of the board each time it fills up, just before it's wiped.")
    (if (com.example.core.Features.CLEAN_BOARD) boards else emptyList()).groupBy { it.title }.forEach { (title, list) ->
      PlexoSurfaceCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(title.ifBlank { "Lecture" }, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis, color = colors.onSurface)
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.file }) { b ->
              coil.compose.AsyncImage(
                model = BoardStore.fileOf(context, b),
                contentDescription = "Board",
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.width(150.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).clickable { openBoard = b }
              )
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (featureOn("flashcards") && list.size >= 2) SmallAction(Icons.Rounded.PlayArrow, "Flashcards") { flash = title to list }
            SmallAction(Icons.Rounded.PhotoLibrary, "Save to gallery") {
              val n = BoardStore.saveToGallery(context, list)
              Toast.makeText(context, "Saved $n board" + (if (n == 1) "" else "s") + " to Pictures/Cinora Boards", Toast.LENGTH_SHORT).show()
            }
            SmallAction(Icons.Rounded.PictureAsPdf, "Export PDF") {
              scope.launch {
                val uri = withContext(Dispatchers.IO) { BoardStore.exportPdf(context, list, "$title notes") }
                if (uri == null) Toast.makeText(context, "Couldn't make the PDF", Toast.LENGTH_SHORT).show()
                else {
                  Toast.makeText(context, "PDF saved to Downloads/Cinora", Toast.LENGTH_SHORT).show()
                  runCatching { BoardStore.share(context, uri) }
                }
              }
            }
          }
        }
      }
    }
  }

  openBoard?.let { b ->
    AlertDialog(
      onDismissRequest = { openBoard = null },
      confirmButton = { TextButton(onClick = { openBoard = null }) { Text("Close") } },
      dismissButton = { TextButton(onClick = { BoardStore.delete(context, b); openBoard = null }) { Text("Delete") } },
      text = {
        coil.compose.AsyncImage(
          model = BoardStore.fileOf(context, b),
          contentDescription = "Board",
          modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        )
      }
    )
  }
}

// ---------------- Results ----------------

@Composable
internal fun ResultGroup(g: StudyGroup, actions: StudyActions) {
  val colors = MaterialTheme.colorScheme
  var follow by remember { mutableStateOf<ScoredPlaylist?>(null) }
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(g.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.onSurface)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      val binge = StudyFeatures.isOn("binge")
      val ask = StudyFeatures.isOn("askdl")
      items(g.playlists, key = { "p_" + it.p.url }) { p ->
        CourseCard(p, onPlay = { actions.playCourse(p.p.url, p.p.name) }, onFollow = if (!binge) null else ({ if (ask) { follow = p } else { actions.follow(p.p.url, p.p.name, p.p.channel, false) } }))
      }
      items(g.videos, key = { "v_" + it.v.item.id }) { v ->
        LectureCard(v) {
          val list = g.videos.map { it.v.item }
          actions.play(list, list.indexOfFirst { it.id == v.v.item.id }.coerceAtLeast(0))
        }
      }
    }
  }
  follow?.let { p ->
    AlertDialog(
      onDismissRequest = { follow = null },
      title = { Text("Follow this course?") },
      text = { Text("\"${p.p.name}\" goes into your Library as one series, in lecture order. New lectures arrive in their right place. Download the lectures too?") },
      confirmButton = { TextButton(onClick = { actions.follow(p.p.url, p.p.name, p.p.channel, true); follow = null }) { Text("Also download") } },
      dismissButton = { TextButton(onClick = { actions.follow(p.p.url, p.p.name, p.p.channel, false); follow = null }) { Text("Library only") } }
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LectureCard(v: ScoredVideo, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val item = v.v.item
  Column(Modifier.width(250.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)) {
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(colors.surfaceVariant)) {
      ThumbImage(item.thumbnailPath, item.title, Modifier.fillMaxSize())
      if (item.durationMs > 0) {
        Text(
          time(item.durationMs), color = Color.White, style = MaterialTheme.typography.labelSmall,
          modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 6.dp, vertical = 2.dp)
        )
      }
    }
    Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = colors.onSurface, modifier = Modifier.padding(top = 6.dp))
    Text(v.v.channel, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Badges(v.badges)
  }
}

@Composable
internal fun CourseCard(p: ScoredPlaylist, onPlay: () -> Unit, onFollow: (() -> Unit)?) {
  val colors = MaterialTheme.colorScheme
  Column(Modifier.width(250.dp)) {
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(colors.surfaceVariant).clickable(onClick = onPlay)) {
      ThumbImage(p.p.thumbnail, p.p.name, Modifier.fillMaxSize())
      Box(Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.34f).fillMaxHeight().background(Color.Black.copy(alpha = 0.62f)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(if (p.p.count > 0) "${p.p.count}" else "", color = Color.White, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
          Text("lectures", color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
      }
    }
    Text(p.p.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = colors.onSurface, modifier = Modifier.padding(top = 6.dp))
    Text(p.p.channel, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Badges(p.badges)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
      SmallAction(Icons.Rounded.PlayArrow, "Play", onPlay)
      if (onFollow != null) SmallAction(Icons.Rounded.Add, "Follow", onFollow)
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Badges(list: List<String>) {
  if (list.isEmpty()) return
  FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
    list.forEach { b ->
      val trusted = b == "Trusted"
      Text(
        if (trusted) "✓ Trusted" else b,
        style = MaterialTheme.typography.labelSmall,
        color = if (trusted) Color(0xFF16A34A) else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background((if (trusted) Color(0xFF22C55E) else MaterialTheme.colorScheme.onSurface).copy(alpha = 0.1f)).padding(horizontal = 6.dp, vertical = 2.dp)
      )
    }
  }
}

// ---------------- Exam countdown ----------------

@Composable
internal fun Countdown() {
  val colors = MaterialTheme.colorScheme
  val context = LocalContext.current
  val date by StudyPrefs.examDateMs.collectAsState()
  val label by StudyPrefs.examLabel.collectAsState()
  val filters by StudyPrefs.filters.collectAsState()
  val days = if (date > 0) ((date - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(0) + if ((date - System.currentTimeMillis()) % 86_400_000L > 0) 1 else 0 else -1
  Row(
    Modifier.clip(RoundedCornerShape(50))
      .background(Brush.horizontalGradient(listOf(FlowCyan.copy(alpha = 0.22f), colors.primary.copy(alpha = 0.22f))))
      .clickable {
        val cal = java.util.Calendar.getInstance()
        if (date > 0) cal.timeInMillis = date
        android.app.DatePickerDialog(
          context,
          { _, y, m, d ->
            val c = java.util.Calendar.getInstance().apply { set(y, m, d, 9, 0, 0) }
            StudyPrefs.setExamDate(c.timeInMillis, filters.exam)
          },
          cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH), cal.get(java.util.Calendar.DAY_OF_MONTH)
        ).apply { setButton(android.content.DialogInterface.BUTTON_NEUTRAL, "Clear") { _, _ -> StudyPrefs.setExamDate(0L, "") } }.show()
      }
      .padding(horizontal = 12.dp, vertical = 7.dp)
  ) {
    Text(
      when {
        days < 0 -> "⏳ Exam date"
        days == 0L -> "⏳ ${label.ifBlank { "Exam" }} today"
        else -> "⏳ ${label.ifBlank { "Exam" }} in $days d"
      },
      style = MaterialTheme.typography.labelLarge, color = colors.onSurface
    )
  }
}

// ---------------- Small parts ----------------

@Composable
internal fun Caption(t: String) = Text(t, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun Hint(t: String) = Text(t, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun Seg(label: String, on: Boolean, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Text(
    label,
    style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal),
    color = if (on) colors.onPrimary else colors.onSurface,
    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) colors.primary else Color.Transparent).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp)
  )
}

@Composable
internal fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Text(
    label,
    style = MaterialTheme.typography.labelLarge,
    color = if (on) colors.onPrimary else colors.onSurface,
    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) colors.primary else colors.onSurface.copy(alpha = 0.08f)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp)
  )
}

@Composable
internal fun ChipRow(options: List<String>, selected: String, onPick: (String) -> Unit) {
  Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    options.forEach { o -> Chip(o, o == selected) { onPick(o) } }
  }
}

@Composable
internal fun Drop(label: String, value: String, options: List<String>, onPick: (String) -> Unit) {
  val colors = MaterialTheme.colorScheme
  var open by remember { mutableStateOf(false) }
  Box {
    Row(
      Modifier.clip(RoundedCornerShape(14.dp)).border(1.dp, colors.onSurface.copy(alpha = 0.15f), RoundedCornerShape(14.dp)).clickable { open = true }.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, color = colors.onSurface, maxLines = 1)
      }
      Icon(Icons.Rounded.KeyboardArrowDown, null, tint = colors.onSurfaceVariant)
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = RoundedCornerShape(18.dp), containerColor = colors.surfaceContainerHigh) {
      options.forEach { o -> DropdownMenuItem(text = { Text(o) }, onClick = { onPick(o); open = false }) }
    }
  }
}

@Composable
internal fun SearchBox(value: String, hint: String, onChange: (String) -> Unit) {
  val colors = MaterialTheme.colorScheme
  TextField(
    value = value,
    onValueChange = onChange,
    placeholder = { Text(hint) },
    singleLine = true,
    leadingIcon = { Icon(Icons.Rounded.Search, null) },
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
    keyboardActions = KeyboardActions(),
    shape = RoundedCornerShape(50),
    colors = TextFieldDefaults.colors(
      focusedContainerColor = colors.onSurface.copy(alpha = 0.08f),
      unfocusedContainerColor = colors.onSurface.copy(alpha = 0.06f),
      focusedIndicatorColor = Color.Transparent,
      unfocusedIndicatorColor = Color.Transparent
    ),
    modifier = Modifier.fillMaxWidth()
  )
}

@Composable
internal fun FindButton(enabled: Boolean, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Row(
    Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(50))
      .background(if (enabled) Brush.horizontalGradient(listOf(FlowCyan, colors.primary)) else Brush.horizontalGradient(listOf(colors.onSurface.copy(alpha = 0.1f), colors.onSurface.copy(alpha = 0.1f))))
      .clickable(enabled = enabled, onClick = onClick),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(Icons.Rounded.Search, null, tint = Color.White)
    Text(" Find lectures", color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
  }
}

@Composable
internal fun SmallAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Row(
    Modifier.clip(RoundedCornerShape(50)).background(colors.onSurface.copy(alpha = 0.08f)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(icon, null, tint = colors.onSurface, modifier = Modifier.size(16.dp))
    Text(" $label", style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
  }
}

internal fun time(ms: Long): String {
  val s = ms / 1000
  val h = s / 3600
  val m = (s % 3600) / 60
  val sec = s % 60
  return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}
