package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.PlexoMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One caption line and when it shows. */
private data class Cue(val startMs: Long, val endMs: Long, val text: String)

/**
 * Hindi + English subtitles together (Study mode). Uses the video's own Hindi and English tracks,
 * or YouTube's automatic translation when one of them is missing.
 */
@Composable
fun DualSubtitles(item: PlexoMediaItem, positionMs: Long, fullscreen: Boolean, modifier: Modifier = Modifier, top: String = "hi", bottom: String = "en") {
  val cues by produceState<Pair<List<Cue>, List<Cue>>?>(null, item.id, top, bottom) {
    value = withContext(Dispatchers.IO) { runCatching { load(item, top, bottom) }.getOrNull() }
  }
  val (hi, en) = cues ?: return
  val h = hi.lastOrNull { positionMs in it.startMs..it.endMs }?.text
  val e = en.lastOrNull { positionMs in it.startMs..it.endMs }?.text
  if (h == null && e == null) return
  // Follows Subtitle styling (size, colour, background); the second language keeps its own colour so the two stay apart.
  val st by com.example.core.SubStyle.style.collectAsState()
  val k = com.example.core.SubStyle.scale(st)
  val box = when (st.background) { 3 -> Color.Black; 2 -> Color.Black.copy(alpha = if (fullscreen) 0.35f else 0.5f); else -> Color.Transparent }
  val shadow = if (st.background < 2) androidx.compose.ui.graphics.Shadow(Color.Black, androidx.compose.ui.geometry.Offset(2f, 2f), 6f) else null
  Column(
    modifier.clip(RoundedCornerShape(12.dp)).background(box).padding(horizontal = 10.dp, vertical = 6.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(2.dp)
  ) {
    if (h != null) Text(h, color = Color(0xFFFFE08A), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium.copy(fontSize = (if (fullscreen) 19f else 15f).times(k).sp, fontWeight = FontWeight.SemiBold, shadow = shadow))
    if (e != null) Text(e, color = com.example.core.SubStyle.textColor(st), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium.copy(fontSize = (if (fullscreen) 17f else 14f).times(k).sp, fontWeight = if (st.bold) FontWeight.Bold else FontWeight.Normal, shadow = shadow))
  }
}

private val http = okhttp3.OkHttpClient()

/** Two languages: the video's own tracks where it has them, otherwise YouTube's automatic translation. */
private fun load(item: PlexoMediaItem, top: String, bottom: String): Pair<List<Cue>, List<Cue>> {
  val tracks = item.subtitles
  fun pick(lang: String) = tracks.firstOrNull { it.languageCode.startsWith(lang) && !it.label.contains("auto", true) } ?: tracks.firstOrNull { it.languageCode.startsWith(lang) }
  val a = pick(top)
  val b = pick(bottom)
  val base = b ?: a ?: tracks.first()
  return fetch(a?.url ?: translated(base.url, top)) to fetch(b?.url ?: translated(base.url, bottom))
}

/** YouTube caption links can be auto-translated with tlang. */
private fun translated(url: String, lang: String): String {
  val u = url.replace(Regex("([?&])tlang=[^&]*&?"), "$1").trimEnd('&', '?')
  return u + (if (u.contains('?')) "&" else "?") + "tlang=$lang"
}

private fun fetch(url0: String): List<Cue> {
  val url = if (url0.contains("youtube.com/api/timedtext") && !url0.contains("fmt=")) "$url0&fmt=vtt" else url0
  val body = http.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { if (it.isSuccessful) it.body?.string() else null } ?: return emptyList()
  return parseVtt(body)
}

private fun parseVtt(text: String): List<Cue> {
  val out = ArrayList<Cue>()
  val time = Regex("""(\d+:)?(\d{2}):(\d{2})[.,](\d{3})\s*-->\s*(\d+:)?(\d{2}):(\d{2})[.,](\d{3})""")
  val lines = text.replace("\r", "").split('\n')
  var i = 0
  while (i < lines.size) {
    val m = time.find(lines[i])
    if (m == null) { i++; continue }
    fun ms(h: String, mm: String, ss: String, f: String) = (h.trimEnd(':').toLongOrNull() ?: 0L) * 3_600_000 + mm.toLong() * 60_000 + ss.toLong() * 1000 + f.toLong()
    val g = m.groupValues
    val start = ms(g[1], g[2], g[3], g[4])
    val end = ms(g[5], g[6], g[7], g[8])
    i++
    val sb = StringBuilder()
    while (i < lines.size && lines[i].isNotBlank()) {
      val clean = lines[i].replace(Regex("<[^>]+>"), "").trim()
      if (clean.isNotEmpty()) { if (sb.isNotEmpty()) sb.append(' '); sb.append(clean) }
      i++
    }
    val t = sb.toString()
    // Auto captions repeat the previous line; keep only what's new.
    if (t.isNotBlank() && out.lastOrNull()?.text != t) out += Cue(start, end, t)
  }
  return out
}
