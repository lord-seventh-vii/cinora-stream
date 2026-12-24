package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.example.plugins.InstalledPlugin

/** Knows which website each add-on belongs to, so its logo can be shown instead of its name. */
object PluginIconRegistry {
  private var domains by mutableStateOf<Map<String, String>>(emptyMap())

  fun update(plugins: List<InstalledPlugin>) {
    domains =
      plugins.associate { p ->
        val fromUrl =
          runCatching { android.net.Uri.parse(p.manifest.platformUrl.ifBlank { p.manifest.sourceUrl }).host }.getOrNull()
        val host =
          (fromUrl?.takeIf { it.isNotBlank() } ?: p.manifest.allowedDomains.firstOrNull().orEmpty())
            .removePrefix("www.")
        p.manifest.id to host
      }
  }

  fun domainFor(pluginId: String?): String? {
    if (pluginId == null) return null
    domains[pluginId]?.takeIf { it.isNotBlank() }?.let { return it }
    // Built-in script add-ons are named org.plexo.js.<site>.
    return pluginId.removePrefix("org.plexo.js.").takeIf { it != pluginId }?.let { "$it.com" }
  }
}

/** The add-on's website logo (favicon), falling back to a round letter badge. */
@Composable
fun PluginIcon(
  pluginId: String?,
  fallbackName: String,
  modifier: Modifier = Modifier,
  size: Dp = 20.dp
) {
  val domain = PluginIconRegistry.domainFor(pluginId)
  val letter = fallbackName.trim().firstOrNull()?.uppercase() ?: "?"
  Box(
    modifier = modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
    contentAlignment = Alignment.Center
  ) {
    val badge: @Composable () -> Unit = {
      Text(
        text = letter,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = (size.value * 0.5f).sp
      )
    }
    if (domain == null) {
      badge()
    } else {
      SubcomposeAsyncImage(
        // Privacy: the icon comes from the add-on's own site, never from a Google lookup service.
        model = "https://$domain/favicon.ico",
        contentDescription = fallbackName,
        contentScale = ContentScale.Crop,
        loading = { badge() },
        error = { badge() },
        modifier = Modifier.size(size)
      )
    }
  }
}
