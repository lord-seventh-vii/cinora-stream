package com.example.ui.components

import android.content.Intent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.WatchHistoryEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.Calendar

/** Opens Cinora Wrapped. */
object WrappedState { val open = MutableStateFlow(false) }

/** The year's numbers, worked out on the phone from watch history. Nothing is uploaded. */
data class WrappedStats(
  val year: Int,
  val videos: Int,
  val hours: Int,
  val topChannels: List<Pair<String, Int>>,
  val topTopics: List<String>,
  val nightShare: Int,
  val busiestMonth: String?,
  val longestTitle: String?
)

fun wrappedStats(history: List<WatchHistoryEntity>, year: Int = Calendar.getInstance().get(Calendar.YEAR)): WrappedStats {
  val cal = Calendar.getInstance()
  val mine = history.filter { cal.timeInMillis = it.updatedAtMs; cal.get(Calendar.YEAR) == year && !it.isLocalFile }
  val watchedMs = mine.sumOf { if (it.isFinished) it.durationMs else it.lastPositionMs }
  val channels = mine.filter { it.creator.isNotBlank() }.groupingBy { it.creator }.eachCount().entries.sortedByDescending { it.value }.take(5).map { it.key to it.value }
  val night = mine.count { cal.timeInMillis = it.updatedAtMs; val h = cal.get(Calendar.HOUR_OF_DAY); h >= 23 || h < 4 }
  val months = mine.groupingBy { cal.timeInMillis = it.updatedAtMs; cal.get(Calendar.MONTH) }.eachCount()
  val busiest = months.maxByOrNull { it.value }?.key?.let { m ->
    java.text.DateFormatSymbols.getInstance().months.getOrNull(m)
  }
  val topics = com.example.reco.Reco.tasteTopics().filter { it.third > 0 }.take(4).map { it.second }
  return WrappedStats(
    year, mine.size, (watchedMs / 3_600_000L).toInt(), channels, topics,
    if (mine.isEmpty()) 0 else night * 100 / mine.size, busiest,
    mine.filter { it.isFinished }.maxByOrNull { it.durationMs }?.title
  )
}

private val looks =
  listOf(
    listOf(Color(0xFF7C3AED), Color(0xFFDB2777)),
    listOf(Color(0xFF0EA5E9), Color(0xFF6366F1)),
    listOf(Color(0xFFF97316), Color(0xFFE11D48)),
    listOf(Color(0xFF10B981), Color(0xFF0EA5E9)),
    listOf(Color(0xFF1E1B4B), Color(0xFF7C3AED)),
    listOf(Color(0xFFDB2777), Color(0xFFF59E0B))
  )

/** Cinora Wrapped: a swipeable year-end recap, made only on the phone. */
@Composable
fun WrappedScreen(history: List<WatchHistoryEntity>, onClose: () -> Unit) {
  val s = remember(history) {
    val c = Calendar.getInstance()
    // Early January still shows the year that just ended.
    wrappedStats(history, if (c.get(Calendar.MONTH) == Calendar.JANUARY) c.get(Calendar.YEAR) - 1 else c.get(Calendar.YEAR))
  }
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val pages = buildList {
    add(Triple("Your ${s.year} on Cinora", "${s.videos}", "videos watched"))
    add(Triple("That's about", "${s.hours} h", "of watching" + if (s.busiestMonth != null) ", most of it in ${s.busiestMonth}" else ""))
    s.topChannels.firstOrNull()?.let { add(Triple("Your top channel", it.first, "${it.second} videos together")) }
    if (s.topChannels.size > 1) add(Triple("Your top 5", s.topChannels.mapIndexed { i, c -> "${i + 1}. ${c.first}" }.joinToString("\n"), "channels"))
    if (s.topTopics.isNotEmpty()) add(Triple("You were into", s.topTopics.joinToString("\n"), "topics"))
    add(Triple(if (s.nightShare >= 25) "Night owl 🦉" else "Early bird 🐦", "${s.nightShare}%", "of your videos after 11 PM"))
    s.longestTitle?.let { add(Triple("Longest one you finished", it, "respect 🫡")) }
  }
  val pager = rememberPagerState { pages.size }
  Box(Modifier.fillMaxSize().background(Color.Black).clickable(enabled = true, onClick = {})) {
    HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
      val (top, big, sub) = pages[i]
      val shown by animateFloatAsState(if (pager.currentPage == i) 1f else 0.85f, tween(500), label = "wrap")
      Box(
        Modifier.fillMaxSize().background(Brush.linearGradient(looks[i % looks.size])).padding(28.dp),
        contentAlignment = Alignment.Center
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.graphicsLayer { scaleX = shown; scaleY = shown; alpha = shown }) {
          Text(top, color = Color.White.copy(alpha = 0.85f), fontSize = 20.sp, textAlign = TextAlign.Center)
          Spacer(Modifier.height(14.dp))
          Text(big, color = Color.White, fontSize = if (big.length > 24) 26.sp else 54.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, lineHeight = if (big.length > 24) 34.sp else 60.sp)
          Spacer(Modifier.height(10.dp))
          Text(sub, color = Color.White.copy(alpha = 0.85f), fontSize = 18.sp, textAlign = TextAlign.Center)
        }
      }
    }
    // Progress bars at the top, like stories.
    Row(Modifier.statusBarsPadding().padding(12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      pages.indices.forEach { i ->
        Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = if (i <= pager.currentPage) 0.95f else 0.3f)))
      }
    }
    Row(Modifier.align(Alignment.BottomCenter).padding(24.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      TextButton(onClick = onClose) { Text("Close", color = Color.White) }
      TextButton(onClick = {
        val text = buildString {
          append("My ${s.year} on Cinora: ${s.videos} videos, about ${s.hours} hours.")
          s.topChannels.firstOrNull()?.let { append(" Top channel: ${it.first}.") }
          if (s.topTopics.isNotEmpty()) append(" Into: ${s.topTopics.joinToString(", ")}.")
        }
        runCatching {
          context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }, "Share your Wrapped"))
        }
      }) { Text("Share", color = Color.White) }
      TextButton(onClick = { scope.launch { if (pager.currentPage < pages.size - 1) pager.animateScrollToPage(pager.currentPage + 1) else onClose() } }) {
        Text(if (pager.currentPage < pages.size - 1) "Next" else "Done", color = Color.White)
      }
    }
    Text(
      "Made on your phone. Never uploaded.",
      color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp,
      modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
    )
  }
}
