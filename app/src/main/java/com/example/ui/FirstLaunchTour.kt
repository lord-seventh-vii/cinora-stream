package com.example.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.GestureHud
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Whether the first-launch tour should show (once, or again from Settings → About). */
object TourPrefs {
  private val _show = MutableStateFlow(false)
  val show: StateFlow<Boolean> = _show.asStateFlow()
  private var ctx: Context? = null

  fun init(context: Context) {
    if (ctx != null) return
    ctx = context.applicationContext
    _show.value = !context.getSharedPreferences("cinora_tour", Context.MODE_PRIVATE).getBoolean("seen_v1", false)
  }

  fun replay() { _show.value = true }

  fun done() {
    _show.value = false
    ctx?.getSharedPreferences("cinora_tour", Context.MODE_PRIVATE)?.edit()?.putBoolean("seen_v1", true)?.apply()
  }
}

private data class TourPage(val bg: Color, val ink: Color, val eyebrow: String, val title: String, val body: String)

private val pages =
  listOf(
    TourPage(Color(0xFF07080D), Color.White, "WELCOME", "Meet Cinora.", "A smooth player up to 8K, downloads for offline viewing, and no ads."),
    TourPage(Color(0xFFFFE6EE), Color(0xFF2A0F1C), "TOGETHER AND STUDY", "Watch together. Study smarter.", "Watch in sync with family and friends, with a walkie-talkie. Study mode finds real lectures for your class or exam. Both are in Settings."),
    TourPage(Color(0xFFECE9FF), Color(0xFF16123A), "YOUR CHANNELS", "Bring your channels.", "Import your subscriptions in one tap. No sign-in needed.")
  )

@Composable
fun FirstLaunchTour(onDone: () -> Unit, onImport: (android.net.Uri) -> Unit = {}) {
  val state = rememberPagerState { pages.size }
  val scope = rememberCoroutineScope()
  BackHandler { if (state.currentPage > 0) scope.launch { state.animateScrollToPage(state.currentPage - 1) } else onDone() }
  // Colours flow between pages as you swipe.
  val pos = state.currentPage + state.currentPageOffsetFraction
  val i0 = pos.toInt().coerceIn(0, pages.lastIndex)
  val i1 = (i0 + 1).coerceAtMost(pages.lastIndex)
  val f = (pos - i0).coerceIn(0f, 1f)
  val bg = lerp(pages[i0].bg, pages[i1].bg, f)
  val ink = lerp(pages[i0].ink, pages[i1].ink, f)
  // Fades in over the app.
  val enter = remember { Animatable(0f) }
  LaunchedEffect(Unit) { enter.animateTo(1f, tween(500, easing = FastOutSlowInEasing)) }

  Box(
    Modifier.fillMaxSize().graphicsLayer { alpha = enter.value }.background(bg)
      .clickable(remember { MutableInteractionSource() }, indication = null) {}
  ) {
    // One file picker for both: Takeout's .csv / .zip and NewPipe's .json are told apart when read.
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) { onImport(uri); onDone() }
    }
    HorizontalPager(state = state, modifier = Modifier.fillMaxSize()) { page ->
      TourPageView(page, state) { picker.launch(arrayOf("*/*")) }
    }
    // Skip
    Text(
      if (state.currentPage == pages.lastIndex) "" else "Skip",
      color = ink.copy(alpha = 0.7f),
      fontSize = 15.sp,
      modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp).clip(RoundedCornerShape(50)).clickable(onClick = onDone).padding(horizontal = 14.dp, vertical = 8.dp)
    )
    // Dots and the button
    Row(
      Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 20.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
        pages.indices.forEach { i ->
          val near = (1f - abs(pos - i)).coerceIn(0f, 1f)
          Box(Modifier.height(8.dp).width((8 + 18 * near).dp).clip(CircleShape).background(ink.copy(alpha = 0.25f + 0.65f * near)))
        }
      }
      val last = state.currentPage == pages.lastIndex
      Box(
        Modifier.animateContentSize(spring(stiffness = 500f)).height(54.dp).clip(RoundedCornerShape(50)).background(ink)
          .clickable { if (last) onDone() else scope.launch { state.animateScrollToPage(state.currentPage + 1) } }
          .padding(horizontal = if (last) 28.dp else 22.dp),
        contentAlignment = Alignment.Center
      ) {
        Text(if (last) "Start fresh" else "Next  →", color = bg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
      }
    }
  }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun TourPageView(page: Int, state: PagerState, onPickFile: () -> Unit) {
  val p = pages[page]
  // -1..1: how far this page is from the middle of the screen.
  val offset = { (state.currentPage - page) + state.currentPageOffsetFraction }
  // The headline arrives word by word each time the page becomes the current one.
  val words = p.title.split(" ")
  val reveal = remember { Animatable(0f) }
  LaunchedEffect(state.settledPage == page) {
    if (state.settledPage == page && reveal.value < 1f) reveal.animateTo(1f, tween(380 + words.size * 90, easing = FastOutSlowInEasing))
  }
  val float = rememberInfiniteTransition(label = "float")
  val bob by float.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(5200, easing = LinearEasing)), label = "bob")

  Column(
    Modifier.fillMaxSize().statusBarsPadding().padding(top = 56.dp, bottom = 100.dp),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Text(
      p.eyebrow, color = p.ink.copy(alpha = 0.55f), fontSize = 12.sp, letterSpacing = 3.sp, fontWeight = FontWeight.SemiBold,
      modifier = Modifier.graphicsLayer { alpha = reveal.value; translationX = offset() * size.width * 0.5f }
    )
    Spacer(Modifier.height(10.dp))
    // Serif headline, word by word.
    androidx.compose.foundation.layout.FlowRow(
      horizontalArrangement = Arrangement.Center,
      modifier = Modifier.padding(horizontal = 26.dp).graphicsLayer { translationX = offset() * size.width * 0.3f }
    ) {
      words.forEachIndexed { i, w ->
        val wp = ((reveal.value * (words.size + 2) - i) / 2.2f).coerceIn(0f, 1f)
        Text(
          "$w ",
          fontFamily = FontFamily.Serif,
          fontSize = 38.sp,
          lineHeight = 44.sp,
          color = p.ink,
          modifier = Modifier.graphicsLayer { alpha = wp; translationY = (1f - wp) * 28.dp.toPx() }
        )
      }
    }
    Spacer(Modifier.height(12.dp))
    Text(
      p.body, color = p.ink.copy(alpha = 0.68f), fontSize = 15.sp, lineHeight = 21.sp, textAlign = TextAlign.Center,
      modifier = Modifier.padding(horizontal = 34.dp).graphicsLayer { alpha = ((reveal.value - 0.4f) / 0.6f).coerceIn(0f, 1f) }
    )
    Spacer(Modifier.height(22.dp))
    // The scene, with a slower parallax, a gentle tilt and a slow float.
    Box(
      Modifier.weight(1f).fillMaxWidth().graphicsLayer {
        val o = offset()
        translationX = o * size.width * 0.55f
        rotationY = o * -18f
        val s = 1f - 0.12f * abs(o).coerceAtMost(1f)
        scaleX = s; scaleY = s
        translationY = sin(bob) * 6.dp.toPx() + (1f - reveal.value) * 60.dp.toPx()
        alpha = reveal.value.coerceAtLeast(0.001f)
        cameraDistance = 14f * density
      },
      contentAlignment = Alignment.Center
    ) {
      when (page) {
        0 -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { WelcomeScene(wordmark = false); Phone { PlayerScene() } }
        1 -> TogetherScene()
        else -> ImportScene(p.ink, onPickFile)
      }
    }
  }
}

/** A phone drawn in code: frame, punch-hole camera and side buttons. */
@Composable
private fun Phone(width: Float = 0.56f, content: @Composable BoxScope.() -> Unit) {
  BoxWithConstraints(Modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
    val h = maxHeight.coerceAtMost(maxWidth * width / 0.48f)
    Box(Modifier.height(h).aspectRatio(0.48f)) {
      // Side buttons
      Box(Modifier.align(Alignment.CenterEnd).offset(x = 3.dp, y = (-h.value * 0.12f).dp).size(4.dp, h * 0.1f).clip(RoundedCornerShape(2.dp)).background(Color(0xFF9DA1A8)))
      Box(Modifier.align(Alignment.CenterStart).offset(x = (-3).dp, y = (-h.value * 0.18f).dp).size(4.dp, h * 0.08f).clip(RoundedCornerShape(2.dp)).background(Color(0xFF9DA1A8)))
      Box(
        Modifier.fillMaxSize().shadow(26.dp, RoundedCornerShape(34.dp)).clip(RoundedCornerShape(34.dp))
          .background(Brush.linearGradient(listOf(Color(0xFFE9EAEE), Color(0xFFB9BCC4), Color(0xFFF3F4F6))))
          .padding(5.dp).clip(RoundedCornerShape(30.dp)).background(Color.Black)
      ) {
        content()
        Box(Modifier.align(Alignment.TopCenter).padding(top = 8.dp).size(9.dp).clip(CircleShape).background(Color(0xFF1C1D22)).border(1.dp, Color(0xFF2E3038), CircleShape))
      }
    }
  }
}

@Composable
private fun loop(ms: Int, label: String): Float {
  val t = rememberInfiniteTransition(label = label)
  val v by t.animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing)), label = label)
  return v
}

// ---------------- Scenes ----------------

@Composable
private fun WelcomeScene(wordmark: Boolean = true) {
  val t = loop(9000, "aurora")
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) {
      val bands = listOf(Color(0xFF22D3EE), Color(0xFF8B5CF6), Color(0xFF34D399), Color(0xFFF472B6))
      bands.forEachIndexed { i, c ->
        val path = Path()
        val y0 = size.height * (0.30f + i * 0.09f)
        path.moveTo(0f, size.height)
        var x = 0f
        while (x <= size.width) {
          val y = y0 + sin(x / size.width * 6f + t * 2 * PI.toFloat() * (if (i % 2 == 0) 1 else -1) + i) * size.height * 0.06f
          path.lineTo(x, y)
          x += 8f
        }
        path.lineTo(size.width, size.height); path.close()
        drawPath(path, Brush.verticalGradient(listOf(c.copy(alpha = 0.42f), Color.Transparent), y0 - size.height * 0.08f, y0 + size.height * 0.35f))
      }
      // Stars
      for (i in 0 until 40) {
        val x = ((i * 73) % 100) / 100f * size.width
        val y = ((i * 41) % 100) / 100f * size.height * 0.5f
        val tw = 0.5f + 0.5f * sin(t * 2 * PI.toFloat() * 3 + i)
        drawCircle(Color.White.copy(alpha = 0.15f + 0.5f * tw), 1.2f + (i % 3), Offset(x, y))
      }
    }
    if (wordmark) Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text("Cinora", fontFamily = FontFamily.Serif, fontSize = 64.sp, color = Color.White)
      Text("1.0  ·  AURORA", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, letterSpacing = 5.sp)
    }
  }
}

@Composable
private fun BoxScope.FakeVideo() {
  val t = loop(12000, "video")
  Canvas(Modifier.matchParentSize()) {
    drawRect(Brush.linearGradient(listOf(Color(0xFF8FA6C4), Color(0xFF3B5B8C), Color(0xFF14284A)), Offset(0f, 0f), Offset(size.width, size.height)))
    drawCircle(Color(0xFFB6CBE0).copy(alpha = 0.55f), size.width * 0.55f, Offset(size.width * (0.55f + 0.05f * sin(t * 6.28f)), size.height * 0.45f))
    drawCircle(Color.White.copy(alpha = 0.10f), size.width * 0.9f, Offset(size.width * 0.9f, -size.height * 0.1f))
  }
}

@Composable
private fun PlayerScene() {
  val t = loop(5200, "dial")
  // Up, hold, down.
  val v = 0.25f + 0.55f * (0.5f - 0.5f * cos(t * 2 * PI.toFloat()))
  Column(Modifier.fillMaxSize().padding(top = 26.dp)) {
    Text("  Cinora", fontFamily = FontFamily.Serif, color = Color.White, fontSize = 18.sp, modifier = Modifier.padding(start = 6.dp, bottom = 10.dp))
    Box(Modifier.fillMaxWidth().weight(0.62f).padding(horizontal = 8.dp).clip(RoundedCornerShape(16.dp))) {
      FakeVideo()
      GestureHud("dial", brightness = t < 0.5f, value = v, haptics = false, modifier = Modifier.fillMaxSize())
    }
    Column(Modifier.weight(0.38f).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      listOf(0.9f, 0.6f, 0.75f).forEach { w ->
        Box(Modifier.fillMaxWidth(w).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color.White.copy(alpha = 0.16f)))
      }
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Like", "Share", "Save").forEach {
          Text(it, color = Color.White, fontSize = 9.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 4.dp))
        }
      }
    }
  }
}

@Composable
private fun TogetherScene() {
  val t = loop(3600, "together")
  BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    val w = maxWidth
    Row(horizontalArrangement = Arrangement.spacedBy(w * 0.06f), verticalAlignment = Alignment.CenterVertically) {
      listOf(-7f, 7f).forEach { tilt ->
        Box(Modifier.width(w * 0.36f).graphicsLayer { rotationZ = tilt }) {
          Phone(width = 1f) {
            Column(Modifier.fillMaxSize().padding(top = 22.dp)) {
              Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).padding(horizontal = 5.dp).clip(RoundedCornerShape(10.dp))) {
                FakeVideo()
                // Same moment on both phones.
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(0.1f + 0.85f * t).height(3.dp).background(Color(0xFFFF4D8D)))
              }
              Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF22C55E)))
                Text(" In sync", color = Color.White.copy(alpha = 0.8f), fontSize = 8.sp)
              }
              Box(Modifier.padding(horizontal = 8.dp).fillMaxWidth().height(22.dp).clip(RoundedCornerShape(50)).background(Color(0xFFFF4D8D)), contentAlignment = Alignment.Center) {
                Text("🎙️ Hold to talk", color = Color.White, fontSize = 7.sp)
              }
            }
          }
        }
      }
    }
    // Hearts rising between them.
    Canvas(Modifier.fillMaxSize()) {
      for (i in 0 until 7) {
        val p = (t + i / 7f) % 1f
        val x = size.width / 2f + sin(p * 9f + i) * size.width * 0.06f
        val y = size.height * (0.78f - 0.6f * p)
        val s = size.width * (0.018f + (i % 3) * 0.006f)
        val a = (1f - p) * 0.9f
        val heart = Path().apply {
          moveTo(x, y + s)
          cubicTo(x - s * 2.2f, y - s * 0.4f, x - s * 0.9f, y - s * 2f, x, y - s * 0.6f)
          cubicTo(x + s * 0.9f, y - s * 2f, x + s * 2.2f, y - s * 0.4f, x, y + s)
        }
        drawPath(heart, Color(0xFFFF4D8D).copy(alpha = a))
      }
    }
  }
}

/** The last screen: import subscriptions from YouTube (Takeout) or NewPipe, in one tap. */
@Composable
private fun ImportScene(ink: Color, onPick: () -> Unit) {
  Column(
    Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 26.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
  ) {
    Text("What do you like to watch?", color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    com.example.ui.reco.TopicChips(tint = Color(0xFF7C3AED))
    Text("Optional. Change it any time in Settings → Recommendations.", color = ink.copy(alpha = 0.6f), fontSize = 12.sp)
    ImportButton("▶", Color(0xFFFF0033), "Import from YouTube", "Google Takeout: subscriptions.csv or the .zip", ink, onPick)
    ImportButton("⬇", Color(0xFF7C3AED), "Import from NewPipe", "Subscriptions → ⋮ → Export to a file (.json)", ink, onPick)
    Text(
      "Your Google account is never used. You can also import later in Settings → Backup.",
      color = ink.copy(alpha = 0.6f), fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
    )
  }
}

@Composable
private fun ImportButton(icon: String, tint: Color, title: String, sub: String, ink: Color, onClick: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().shadow(10.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp)).background(Color.White)
      .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 16.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Box(Modifier.size(44.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
      Text(icon, color = Color.White, fontSize = 18.sp)
    }
    Column(Modifier.weight(1f).padding(start = 14.dp)) {
      Text(title, color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
      Text(sub, color = ink.copy(alpha = 0.6f), fontSize = 12.sp)
    }
    Text("›", color = ink.copy(alpha = 0.5f), fontSize = 26.sp)
  }
}
