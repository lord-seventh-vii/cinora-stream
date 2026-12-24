package com.example.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Tutorials for 1.3 Dopamine: a "What's new" tour shown once after updating, and one-time tips
 * the first time you meet each new feature. Both can be replayed from Settings → About.
 */
object WhatsNew {
  private const val KEY = "seen_1_3"
  private val _show = MutableStateFlow(false)
  val show: StateFlow<Boolean> = _show.asStateFlow()
  private var ctx: Context? = null

  fun init(context: Context) {
    if (ctx != null) return
    ctx = context.applicationContext
    Tips.init(context)
    val p = context.getSharedPreferences("cinora_tour", Context.MODE_PRIVATE)
    // A fresh install gets the welcome tour instead; the 1.2 tour is for people who updated.
    if (!p.getBoolean("seen_v1", false)) { p.edit().putBoolean(KEY, true).apply(); return }
    _show.value = !p.getBoolean(KEY, false)
  }

  fun replay() { _show.value = true }

  fun done() {
    _show.value = false
    ctx?.getSharedPreferences("cinora_tour", Context.MODE_PRIVATE)?.edit()?.putBoolean(KEY, true)?.apply()
  }
}

/** One-time tips: each shows once, the first time its feature appears. */
object Tips {
  private var sp: android.content.SharedPreferences? = null
  private val _seen = MutableStateFlow<Set<String>>(emptySet())
  val seen: StateFlow<Set<String>> = _seen.asStateFlow()

  fun init(context: Context) {
    if (sp != null) return
    val p = context.applicationContext.getSharedPreferences("cinora_tips", Context.MODE_PRIVATE)
    sp = p
    _seen.value = p.getStringSet("seen", emptySet())!!.toSet()
  }

  fun markSeen(key: String) {
    if (key in _seen.value) return
    _seen.value = _seen.value + key
    sp?.edit()?.putStringSet("seen", _seen.value)?.apply()
  }

  /** Shows every tip again. */
  fun reset() {
    _seen.value = emptySet()
    sp?.edit()?.remove("seen")?.apply()
  }
}

/**
 * A small tip card that shows once (for [key]) while [visible] is true. It closes with "Got it",
 * or by itself after a while; either way it won't show again.
 */
@Composable
fun TipOnce(key: String, text: String, modifier: Modifier = Modifier, visible: Boolean = true, autoHideMs: Long = 9000) {
  val seen by Tips.seen.collectAsState()
  var open by remember(key) { mutableStateOf(false) }
  LaunchedEffect(key, visible, key in seen) {
    if (visible && key !in seen) {
      delay(600)
      open = true
      delay(autoHideMs)
      open = false
      Tips.markSeen(key)
    }
  }
  AnimatedVisibility(open && visible, modifier = modifier, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
    Row(
      Modifier.padding(horizontal = 14.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xF0222634))
        .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text("💡", fontSize = 18.sp)
      Spacer(Modifier.width(10.dp))
      Text(text, color = Color.White, fontSize = 13.5.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f))
      Text(
        "Got it", color = Color(0xFF8AB4FF), fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable { open = false; Tips.markSeen(key) }.padding(horizontal = 12.dp, vertical = 8.dp)
      )
    }
  }
}

private data class NewPage(val emoji: String, val eyebrow: String, val title: String, val body: String, val where: String, val c1: Color, val c2: Color)

private val newPages =
  listOf(
    NewPage("✨", "CINORA 1.3 DOPAMINE", "What's new", "The main new things, in a few swipes. See this again in Settings → About and updates.", "", Color(0xFF2A1440), Color(0xFF0A0710)),
    NewPage("🎨", "LOOKS", "Make it yours", "Dozens of new sliders, seek bars and scenes behind the player, all on one page. Tap Random for a surprise mix.", "Settings → Looks", Color(0xFF3B1E54), Color(0xFF140A22)),
    NewPage("🍿", "BINGE BUDDY", "Never wait for the next episode", "Tap Binge Buddy under any episode. It keeps the whole series in order, and when you finish one, the next one downloads by itself.", "Under the video", Color(0xFF12305A), Color(0xFF060F1E)),
    NewPage("💊", "NEW STYLES", "A bar in your style", "Liquid glass, Neumorphism, Clay, Material You or Minimal, in your colours. The mini player can take the video's colours too.", "Settings → Bottom bar and display", Color(0xFF1F3A4A), Color(0xFF08141A)),
    NewPage("📥", "SMART DOWNLOADS", "New videos, ready offline", "New videos from your channels download by themselves, on Wi-Fi or mobile data, and downloads carry on when the connection comes back.", "Settings → Downloads and storage", Color(0xFF173A2A), Color(0xFF08160F)),
    NewPage("💬", "ALL COMMENTS", "Every comment, like on YouTube", "Tap the Comments card under a video. Scroll and more keep loading, open replies, see pinned and hearted comments, and tap a time like 3:45 to jump there.", "Under the video", Color(0xFF4A2A12), Color(0xFF1A0E05)),
    NewPage("👀", "SMART PAUSE", "Look away, it waits", "Look away from the screen and the video pauses. Look back and it plays. Uses the front camera on your phone only; nothing is recorded.", "Settings → Experimental Lab → Playback", Color(0xFF3A1F5C), Color(0xFF120A1F))
  )

/** The "What's new" tour, over the app. */
@Composable
fun WhatsNewOverlay(appReady: Boolean) {
  val show by WhatsNew.show.collectAsState()
  AnimatedVisibility(show && appReady, enter = fadeIn(tween(400)), exit = fadeOut(tween(350))) {
    WhatsNewTour(onDone = { WhatsNew.done() })
  }
}

@Composable
private fun WhatsNewTour(onDone: () -> Unit) {
  val state = rememberPagerState { newPages.size }
  val scope = rememberCoroutineScope()
  BackHandler { if (state.currentPage > 0) scope.launch { state.animateScrollToPage(state.currentPage - 1) } else onDone() }
  Box(Modifier.fillMaxSize().background(Color(0xFF0A0D14)).clickable(remember { MutableInteractionSource() }, indication = null) {}) {
    HorizontalPager(state = state, modifier = Modifier.fillMaxSize()) { i ->
      val p = newPages[i]
      Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.c1, p.c2))).statusBarsPadding().padding(top = 70.dp, bottom = 110.dp, start = 28.dp, end = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
      ) {
        Box(Modifier.size(120.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
          Text(p.emoji, fontSize = 56.sp)
        }
        Spacer(Modifier.height(28.dp))
        Text(p.eyebrow, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, letterSpacing = 3.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        Text(p.title, color = Color.White, fontFamily = FontFamily.Serif, fontSize = 32.sp, lineHeight = 38.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Text(p.body, color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp, lineHeight = 23.sp, textAlign = TextAlign.Center)
        if (p.where.isNotEmpty()) {
          Spacer(Modifier.height(18.dp))
          Text(
            p.where, color = Color.White, fontSize = 13.sp,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 14.dp, vertical = 7.dp)
          )
        }
      }
    }
    val last = state.currentPage == newPages.lastIndex
    if (!last) {
      Text(
        "Skip", color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp,
        modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp).clip(RoundedCornerShape(50)).clickable(onClick = onDone).padding(horizontal = 14.dp, vertical = 8.dp)
      )
    }
    Row(
      Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 22.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.weight(1f)) {
        newPages.indices.forEach { i ->
          val on = i == state.currentPage
          Box(Modifier.height(7.dp).width(if (on) 20.dp else 7.dp).clip(CircleShape).background(Color.White.copy(alpha = if (on) 0.95f else 0.3f)))
        }
      }
      Box(
        Modifier.height(52.dp).clip(RoundedCornerShape(50)).background(Color.White)
          .clickable { if (last) onDone() else scope.launch { state.animateScrollToPage(state.currentPage + 1) } }
          .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
      ) {
        Text(if (last) "Done" else "Next  →", color = Color(0xFF0A0D14), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
      }
    }
  }
}
