package com.example.ui.study

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.study.BoardFrame

/**
 * Draws Clean board over the video (the GPU does the drawing):
 *  - ghost: the remembered board laid over the teacher at 65%, so they look see-through
 *  - invisible: the remembered board fully over the teacher
 *  - peek: a floating window with the last clean board
 * Spots never seen behind the teacher stay as they are until the teacher steps aside.
 */
@Composable
fun CleanBoardLayer(
  frame: BoardFrame?,
  look: String,
  videoWidth: Int,
  videoHeight: Int,
  scaleX: Float,
  scaleY: Float,
  modifier: Modifier = Modifier
) {
  if (frame == null || videoWidth <= 0 || videoHeight <= 0) return
  when (look) {
    "peek" -> {
      var big by remember { mutableStateOf(false) }
      Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
        Column(
          Modifier.padding(top = 46.dp, end = 10.dp)
            .fillMaxWidth(if (big) 0.62f else 0.36f)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.55f))
            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .clickable { big = !big }
        ) {
          Image(
            bitmap = frame.board.asImageBitmap(),
            contentDescription = "Clean board",
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.Medium,
            modifier = Modifier.fillMaxWidth().aspectRatio(videoWidth.toFloat() / videoHeight)
          )
          Text("🖼️ Board peek · tap to resize", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
        }
      }
    }
    else -> {
      val alpha = if (look == "invisible") 1f else 0.65f
      Canvas(modifier.fillMaxSize().graphicsLayer { this.scaleX = scaleX; this.scaleY = scaleY }) {
        // Where the video sits inside the view (fitted, centred), like the player draws it.
        val va = videoWidth.toFloat() / videoHeight
        val sa = size.width / size.height
        val dw = if (va > sa) size.width else size.height * va
        val dh = if (va > sa) size.width / va else size.height
        val left = (size.width - dw) / 2f
        val top = (size.height - dh) / 2f
        drawImage(
          image = frame.patch.asImageBitmap(),
          srcOffset = IntOffset.Zero,
          srcSize = IntSize(frame.patch.width, frame.patch.height),
          dstOffset = IntOffset(left.toInt(), top.toInt()),
          dstSize = IntSize(dw.toInt(), dh.toInt()),
          alpha = alpha,
          filterQuality = FilterQuality.Medium
        )
      }
    }
  }
}
