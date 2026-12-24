package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.ui.theme.FlowCyan

/** A round button that floats above the bottom bar, within easy reach of the thumb. */
@Composable
fun ThumbFab(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val primary = MaterialTheme.colorScheme.primary
  Box(
    modifier =
      modifier
        .size(58.dp)
        .shadow(14.dp, CircleShape, ambientColor = primary, spotColor = primary)
        .clip(CircleShape)
        .background(Brush.linearGradient(listOf(FlowCyan, primary)))
        .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
        .clickable(onClick = onClick),
    contentAlignment = Alignment.Center
  ) {
    Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(26.dp))
  }
}
