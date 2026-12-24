package com.example.ui.screens

import com.example.ui.components.PluginIcon
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.plugins.BlockerStats
import com.example.plugins.InstalledPlugin
import com.example.plugins.PluginCapability
import com.example.plugins.PluginManifest
import com.example.ui.theme.PlexoSurfaceCard

@Composable
fun PluginsHubScreen(
  installedPlugins: List<InstalledPlugin>,
  starterPlugins: List<PluginManifest>,
  blockerStats: BlockerStats,
  isLoading: Boolean,
  statusMessage: String?,
  onInstallFromUrl: (String) -> Unit,
  onImportRawJson: (String) -> Unit,
  onInstallStarterPlugin: (PluginManifest) -> Unit,
  onInstallAllStarters: () -> Unit,
  onOpenCustomWebsiteBuilder: () -> Unit,
  onOpenWebsiteBrowser: (InstalledPlugin) -> Unit,
  onExportPluginJson: (PluginManifest) -> String,
  onSetPluginEnabled: (String, Boolean) -> Unit,
  onToggleCapability: (String, PluginCapability) -> Unit,
  onSelectDefaultQuality: (String, String) -> Unit,
  onToggleSponsorBlock: (String, Boolean) -> Unit,
  onToggleSponsorCategory: (String, String) -> Unit,
  onOpenPluginLogin: (InstalledPlugin) -> Unit,
  onGoogleSignOut: (String) -> Unit,
  onUninstallPlugin: (String) -> Unit,
  pluginErrors: Map<String, String> = emptyMap(),
  store: List<com.example.ui.StoreAddon> = emptyList(),
  storeState: String = "",
  onLoadStore: () -> Unit = {},
  onInstallStore: (com.example.ui.StoreAddon) -> Unit = {},
  bottomContentPadding: Dp,
  modifier: Modifier = Modifier
) {
  val colors = MaterialTheme.colorScheme
  var urlInput by remember { mutableStateOf("") }
  var showPasteJsonDialog by remember { mutableStateOf(false) }
  var rawJsonInput by remember { mutableStateOf("") }
  var selectedDirectoryCategory by remember { mutableStateOf("All") }
  var inspectedPlugin by remember { mutableStateOf<InstalledPlugin?>(null) }

  inspectedPlugin?.let { plugin ->
    val fresh = installedPlugins.firstOrNull { it.manifest.id == plugin.manifest.id } ?: plugin
    val canBrowse =
      fresh.manifest.sourceUrl.startsWith("http") ||
        fresh.manifest.websiteConfig.catalogPageUrl.startsWith("http")
    PluginPermissionInspectorDialog(
      plugin = fresh,
      onToggleCapability = { cap -> onToggleCapability(fresh.manifest.id, cap) },
      onSelectDefaultQuality = { q -> onSelectDefaultQuality(fresh.manifest.id, q) },
      onToggleSponsorBlock = { en -> onToggleSponsorBlock(fresh.manifest.id, en) },
      onToggleSponsorCategory = { cat -> onToggleSponsorCategory(fresh.manifest.id, cat) },
      onOpenLogin = { onOpenPluginLogin(fresh) },
      onGoogleSignOut = { onGoogleSignOut(fresh.manifest.id) },
      onBrowseWebsite = if (canBrowse) { { onOpenWebsiteBrowser(fresh) } } else null,
      onExportJson = { onExportPluginJson(fresh.manifest) },
      onUninstall = { onUninstallPlugin(fresh.manifest.id) },
      onDismiss = { inspectedPlugin = null }
    )
  }

  if (showPasteJsonDialog) {
    AlertDialog(
      onDismissRequest = { showPasteJsonDialog = false },
      title = { Text("Paste Addon JSON Manifest") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Paste a Cinora plugin manifest JSON directly. You'll review its allowed domains before installation.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
          )
          OutlinedTextField(
            value = rawJsonInput,
            onValueChange = { rawJsonInput = it },
            placeholder = { Text("{\"id\": \"...\", \"name\": \"...\"}") },
            minLines = 5,
            maxLines = 8,
            modifier = Modifier.fillMaxWidth().testTag("paste_json_input")
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onImportRawJson(rawJsonInput)
            rawJsonInput = ""
            showPasteJsonDialog = false
          },
          modifier = Modifier.testTag("paste_json_confirm_btn")
        ) {
          Text("Inspect JSON")
        }
      },
      dismissButton = {
        TextButton(onClick = { showPasteJsonDialog = false }) { Text("Cancel") }
      }
    )
  }

  val installedIds = remember(installedPlugins) { installedPlugins.map { it.manifest.id }.toSet() }
  val notInstalled = remember(starterPlugins, installedIds) { starterPlugins.filter { it.id !in installedIds } }
  var showDirectory by remember { mutableStateOf(false) }
  val accent = colors.primary

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomContentPadding),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    // Header with a one-line summary
    item(key = "addons_header") {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("Add-ons", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
        Text(
          "${installedPlugins.count { it.enabled }} on · ${installedPlugins.size} installed",
          style = MaterialTheme.typography.bodyMedium,
          color = colors.onSurfaceVariant
        )
      }
    }

    // Add an add-on
    item(key = "addons_add") {
      PlexoSurfaceCard(cornerRadius = 24.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Box(
              modifier = Modifier.size(38.dp).androidxClip(12).androidxBg(accent.copy(alpha = 0.15f)),
              contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.AddLink, null, tint = accent) }
            Spacer(Modifier.width(12.dp))
            Column {
              Text("Add an add-on", style = MaterialTheme.typography.titleMedium)
              Text("Paste a link, an RSS feed or a JSON file address", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
          }
          OutlinedTextField(
            value = urlInput,
            onValueChange = { urlInput = it },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            placeholder = { Text("https://…") },
            modifier = Modifier.fillMaxWidth().testTag("plugin_url_input")
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
              onClick = { onInstallFromUrl(urlInput) },
              enabled = urlInput.isNotBlank() && !isLoading,
              modifier = Modifier.weight(1f).testTag("plugin_install_btn")
            ) {
              if (isLoading) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
              else Text("Add")
            }
            OutlinedButton(onClick = { showPasteJsonDialog = true }) {
              Icon(Icons.Filled.Code, null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("JSON")
            }
            OutlinedButton(onClick = onOpenCustomWebsiteBuilder) {
              Icon(Icons.Filled.Language, null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Build")
            }
          }
          if (!statusMessage.isNullOrBlank()) {
            Text(statusMessage, style = MaterialTheme.typography.bodySmall, color = accent)
          }
        }
      }
    }

    // Installed
    item(key = "addons_installed_title") {
      Text("INSTALLED", style = MaterialTheme.typography.labelMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp, top = 4.dp))
    }
    if (installedPlugins.isEmpty()) {
      item(key = "addons_none") {
        Text("Nothing installed yet. Add one above.", color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
      }
    }
    items(installedPlugins, key = { "installed_" + it.manifest.id }) { plugin ->
      val error = pluginErrors[plugin.manifest.id]
      PlexoSurfaceCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .androidxClickable { inspectedPlugin = plugin }
              .padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          PluginIcon(pluginId = plugin.manifest.id, fallbackName = plugin.manifest.name, size = 44.dp)
          Spacer(Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(plugin.manifest.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            val line =
              buildList {
                add(plugin.manifest.categoryTag)
                if (plugin.manifest.engineType == com.example.plugins.PluginEngineType.YOUTUBE) {
                  add(if (plugin.isGoogleSignedIn) "Signed in" else "Not signed in")
                }
                if (plugin.sponsorBlockEnabled) add("SponsorBlock")
              }.joinToString(" · ")
            Text(line, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
            if (error != null) {
              Text("⚠ " + error.take(80), style = MaterialTheme.typography.bodySmall, color = colors.error, maxLines = 2)
            }
          }
          Switch(
            checked = plugin.enabled,
            onCheckedChange = { onSetPluginEnabled(plugin.manifest.id, it) },
            modifier = Modifier.testTag("plugin_switch_${plugin.manifest.id}")
          )
        }
      }
    }

    // Add-on store, from the Plexo-addons repository
    item(key = "store_title") {
      androidx.compose.runtime.LaunchedEffect(Unit) { if (store.isEmpty()) onLoadStore() }
      Row(modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("ADD-ON STORE", style = MaterialTheme.typography.labelMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text("Refresh", style = MaterialTheme.typography.labelLarge, color = accent, modifier = Modifier.androidxClip(16).androidxClickable(onLoadStore).padding(horizontal = 10.dp, vertical = 6.dp))
      }
    }
    if (storeState.isNotBlank()) {
      item(key = "store_state") { Text(storeState, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp)) }
    }
    if (store.any { it.adult }) {
      item(key = "store_adult_note") {
        Text(
          "Some add-ons are for adults only (18+). Only add them if you are 18 or older.",
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
          modifier = Modifier.padding(start = 6.dp)
        )
      }
    }
    items(store, key = { "store_" + it.id }) { a ->
      val have = installedPlugins.firstOrNull { it.manifest.id == a.id }
      val newer = have != null && have.manifest.version != a.version
      PlexoSurfaceCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
          PluginIcon(pluginId = a.id, fallbackName = a.name, size = 40.dp)
          Spacer(Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(a.name, style = MaterialTheme.typography.titleMedium)
              if (a.adult) {
                Text(
                  "18+",
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.onError,
                  modifier = Modifier.padding(start = 8.dp).androidxClip(6).androidxBg(colors.error).padding(horizontal = 5.dp, vertical = 1.dp)
                )
              }
            }
            Text(a.site.ifBlank { a.category } + " · v" + a.version, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
          }
          when {
            have == null -> FilledTonalButton(onClick = { onInstallStore(a) }) { Text("Add") }
            newer -> FilledTonalButton(onClick = { onInstallStore(a) }) { Text("Update") }
            else -> Text("Added", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
          }
        }
      }
    }

    // More add-ons (built-in directory), folded away
    if (notInstalled.isNotEmpty()) {
      item(key = "addons_dir_toggle") {
        Row(
          modifier = Modifier.fillMaxWidth().androidxClip(16).androidxClickable { showDirectory = !showDirectory }.padding(horizontal = 6.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text("MORE ADD-ONS", style = MaterialTheme.typography.labelMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
          Text(if (showDirectory) "Hide" else "Show ${notInstalled.size}", style = MaterialTheme.typography.labelLarge, color = accent)
        }
      }
      if (showDirectory) {
        items(notInstalled, key = { "starter_" + it.id }) { starter ->
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            PluginIcon(pluginId = starter.id, fallbackName = starter.name, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(starter.name, style = MaterialTheme.typography.titleSmall)
              Text(starter.description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2)
            }
            FilledTonalButton(onClick = { onInstallStarterPlugin(starter) }, modifier = Modifier.testTag("install_starter_${starter.id}")) { Text("Add") }
          }
        }
      }
    }

    // Blocker, as one quiet line
    item(key = "addons_blocker") {
      Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Security, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
          "Blocked ${blockerStats.blockedAdsAndTrackers} ads and trackers, ${blockerStats.blockedPopupsAndRedirects} pop-ups",
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant
        )
      }
    }
  }
}

private fun Modifier.androidxClip(r: Int): Modifier = this.clip(RoundedCornerShape(r.dp))

private fun Modifier.androidxBg(c: androidx.compose.ui.graphics.Color): Modifier = this.background(c)

private fun Modifier.androidxClickable(onClick: () -> Unit): Modifier = this.clickable(onClick = onClick)
