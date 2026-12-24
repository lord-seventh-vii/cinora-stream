package com.example.plugins

import android.content.Context
import com.example.player.PlexoMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class PluginRepository(context: Context) {

  private val prefs = context.applicationContext.getSharedPreferences("cinora_sources", Context.MODE_PRIVATE)
  private val json = Json {
    ignoreUnknownKeys = true
    prettyPrint = true
  }
  private val storageFile = File(context.filesDir, "installed_plugins.json")
  private val seededMarkerFile = File(context.filesDir, ".yt_default_seeded")
  private val feedCacheFile = File(context.cacheDir, "plugin_feed_cache.json")

  // Master toggle for showing/activating 18+-tagged user-installed sources.
  private val _adultSourcesEnabled = MutableStateFlow(prefs.getBoolean("adult_sources_enabled", false))
  val adultSourcesEnabled: StateFlow<Boolean> = _adultSourcesEnabled.asStateFlow()

  // Everything installed (what gets saved).
  private val allPlugins = MutableStateFlow<List<InstalledPlugin>>(emptyList())
  val installedAll: StateFlow<List<InstalledPlugin>> = allPlugins.asStateFlow()
  private val _plugins = object {
    var value: List<InstalledPlugin>
      get() = allPlugins.value
      set(v) { allPlugins.value = v; _visible.value = gate(v) }
  }
  // What the feed, search, and chips see: respects safe mode and the 18+ source toggle.
  private val _visible = MutableStateFlow<List<InstalledPlugin>>(emptyList())
  val plugins: StateFlow<List<InstalledPlugin>> = _visible.asStateFlow()

  private fun gate(list: List<InstalledPlugin>): List<InstalledPlugin> {
    if (com.example.core.CorePrefs.addonsPaused.value) {
      return list.filter { it.manifest.engineType == PluginEngineType.YOUTUBE }
    }
    return if (_adultSourcesEnabled.value) list else list.filterNot { it.manifest.isAdult }
  }

  fun setAdultSourcesEnabled(enabled: Boolean) {
    _adultSourcesEnabled.value = enabled
    prefs.edit().putBoolean("adult_sources_enabled", enabled).apply()
    _visible.value = gate(allPlugins.value)
  }

  /** Re-applies the add-on/18+ gate (e.g. after safe mode is turned off). */
  fun refreshGate() { _visible.value = gate(allPlugins.value) }

  suspend fun loadPlugins() {
    withContext(Dispatchers.IO) {
      val parsed =
        if (storageFile.exists()) {
          runCatching { json.decodeFromString<List<InstalledPlugin>>(storageFile.readText()) }.getOrDefault(emptyList())
        } else {
          emptyList()
        }

      if (!seededMarkerFile.exists() && parsed.isEmpty()) {
        val ytManifest = StarterPluginsDirectory.createYouTubeManifest()
        val defaultYouTube =
          InstalledPlugin(
            manifest = ytManifest,
            enabled = true,
            approvedDomains = ytManifest.allowedDomains,
            approvedCapabilities = ytManifest.capabilities
          )
        val initial = listOf(defaultYouTube)
        _plugins.value = initial
        save(initial)
        runCatching { seededMarkerFile.createNewFile() }
      } else {
        // Keep all user-installed plugins (including JS/custom/18+ sources); drop only retired engines.
        val upgraded =
          parsed
            .filterNot {
              it.manifest.engineType == PluginEngineType.GRAYJAY ||
                it.manifest.engineType == PluginEngineType.STREMIO ||
                it.manifest.engineType == PluginEngineType.NUVIO
            }
            .map { plugin ->
              if (plugin.manifest.id == "org.plexo.youtube") {
                val latest = StarterPluginsDirectory.createYouTubeManifest()
                val needsUpgrade =
                  PluginCapability.SKIP_SEGMENTS !in plugin.approvedCapabilities ||
                    "accounts.google.com" !in plugin.approvedDomains ||
                    plugin.manifest.endpoints.loginUrl != latest.endpoints.loginUrl
                if (needsUpgrade) {
                  plugin.copy(
                    manifest = latest,
                    approvedDomains = (plugin.approvedDomains + latest.allowedDomains).distinct(),
                    approvedCapabilities = (plugin.approvedCapabilities + PluginCapability.SKIP_SEGMENTS).distinct()
                  )
                } else {
                  plugin
                }
              } else {
                plugin
              }
            }
        _plugins.value = upgraded
        if (upgraded != parsed) save(upgraded)
        if (!seededMarkerFile.exists()) runCatching { seededMarkerFile.createNewFile() }
      }
    }
  }

  suspend fun loadFeedCache(): List<PlexoMediaItem> =
    withContext(Dispatchers.IO) {
      if (!feedCacheFile.exists()) return@withContext emptyList()
      runCatching {
        json.decodeFromString<List<PlexoMediaItem>>(feedCacheFile.readText())
      }.getOrDefault(emptyList())
    }

  suspend fun saveFeedCache(items: List<PlexoMediaItem>) {
    withContext(Dispatchers.IO) {
      runCatching {
        feedCacheFile.writeText(json.encodeToString(items.take(60)))
      }
    }
  }

  /** Home's topic videos, kept so Home (and "Only my topics") works offline too. */
  private val topicCacheFile get() = java.io.File(feedCacheFile.parentFile, "topic_cache.json")

  suspend fun loadTopicCache(): List<PlexoMediaItem> =
    withContext(Dispatchers.IO) {
      runCatching { json.decodeFromString<List<PlexoMediaItem>>(topicCacheFile.readText()) }.getOrDefault(emptyList())
    }

  suspend fun saveTopicCache(items: List<PlexoMediaItem>) {
    withContext(Dispatchers.IO) { runCatching { topicCacheFile.writeText(json.encodeToString(items.take(120))) } }
  }

  suspend fun installPlugin(
    manifest: PluginManifest,
    approvedDomains: List<String>,
    approvedCapabilities: List<PluginCapability>
  ) {
    withContext(Dispatchers.IO) {
      val record =
        InstalledPlugin(
          manifest = manifest,
          enabled = true,
          approvedDomains = approvedDomains,
          approvedCapabilities = approvedCapabilities
        )
      val updated = listOf(record) + _plugins.value.filterNot { it.manifest.id == manifest.id }
      _plugins.value = updated
      save(updated)
    }
  }

  suspend fun setPluginEnabled(pluginId: String, enabled: Boolean) {
    withContext(Dispatchers.IO) {
      val updated =
        _plugins.value.map {
          if (it.manifest.id == pluginId) it.copy(enabled = enabled) else it
        }
      _plugins.value = updated
      save(updated)
    }
  }

  suspend fun toggleCapability(pluginId: String, capability: PluginCapability) {
    withContext(Dispatchers.IO) {
      val updated =
        _plugins.value.map { plugin ->
          if (plugin.manifest.id != pluginId) plugin
          else {
            val next =
              if (capability in plugin.approvedCapabilities) {
                plugin.approvedCapabilities - capability
              } else {
                plugin.approvedCapabilities + capability
              }
            plugin.copy(approvedCapabilities = next)
          }
        }
      _plugins.value = updated
      save(updated)
    }
  }

  suspend fun setPluginDefaultQuality(pluginId: String, quality: String) {
    withContext(Dispatchers.IO) {
      val updated =
        _plugins.value.map {
          if (it.manifest.id == pluginId) it.copy(defaultQuality = quality) else it
        }
      _plugins.value = updated
      save(updated)
    }
  }

  suspend fun setPluginSponsorBlockEnabled(pluginId: String, enabled: Boolean) {
    withContext(Dispatchers.IO) {
      val updated =
        _plugins.value.map {
          if (it.manifest.id == pluginId) it.copy(sponsorBlockEnabled = enabled) else it
        }
      _plugins.value = updated
      save(updated)
    }
  }

  suspend fun togglePluginSponsorBlockCategory(pluginId: String, categoryKey: String) {
    withContext(Dispatchers.IO) {
      val updated =
        _plugins.value.map { plugin ->
          if (plugin.manifest.id != pluginId) plugin
          else {
            val next =
              if (categoryKey in plugin.sponsorBlockCategories) {
                plugin.sponsorBlockCategories - categoryKey
              } else {
                plugin.sponsorBlockCategories + categoryKey
              }
            plugin.copy(sponsorBlockCategories = next)
          }
        }
      _plugins.value = updated
      save(updated)
    }
  }

  suspend fun setPluginGoogleSignedIn(pluginId: String, signedIn: Boolean) {
    withContext(Dispatchers.IO) {
      val updated =
        _plugins.value.map {
          if (it.manifest.id == pluginId) it.copy(isGoogleSignedIn = signedIn) else it
        }
      _plugins.value = updated
      save(updated)
    }
  }

  suspend fun uninstallPlugin(pluginId: String) {
    withContext(Dispatchers.IO) {
      val updated = _plugins.value.filterNot { it.manifest.id == pluginId }
      _plugins.value = updated
      save(updated)
    }
  }

  suspend fun mergePlugins(imported: List<InstalledPlugin>) {
    withContext(Dispatchers.IO) {
      val existingById = _plugins.value.associateBy { it.manifest.id }.toMutableMap()
      imported.forEach { existingById[it.manifest.id] = it }
      val merged = existingById.values.toList()
      _plugins.value = merged
      save(merged)
    }
  }

  private fun save(list: List<InstalledPlugin>) {
    runCatching { storageFile.writeText(json.encodeToString(list)) }
  }
}
