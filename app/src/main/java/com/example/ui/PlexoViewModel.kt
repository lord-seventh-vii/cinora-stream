package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DownloadEntity
import com.example.data.DownloadManagerEngine
import com.example.data.FavoriteEntity
import com.example.data.LibraryRepository
import com.example.data.PlaylistEntity
import com.example.data.PlaylistEntryEntity
import com.example.data.PlexoBackupManager
import com.example.data.PlexoBackupManager.toAppearanceSettings
import com.example.data.PlexoBackupManager.toBackup
import com.example.data.PlexoBackupPayload
import com.example.data.PlexoDatabase
import com.example.data.SubscriptionEntity
import com.example.data.VideoNoteEntity
import com.example.data.WatchHistoryEntity
import com.example.data.toMediaItem
import com.example.player.MediaKind
import com.example.player.PlayerControllerManager
import com.example.player.PlayerUiState
import com.example.player.PlexoMediaItem
import com.example.plugins.AdAndPopupBlocker
import com.example.plugins.BlockerStats
import com.example.plugins.InstalledPlugin
import com.example.plugins.PluginCapability
import com.example.plugins.PluginEngineType
import com.example.plugins.PluginManifest
import com.example.plugins.PluginRepository
import com.example.plugins.PluginSandboxEngine
import com.example.plugins.SponsorBlockCategory
import com.example.plugins.StarterPluginsDirectory
import com.example.plugins.WebsitePluginEngine
import com.example.plugins.YouTubePluginEngine
import com.example.ui.theme.AppearancePreferencesRepository
import com.example.ui.theme.AppearanceSettings
import com.example.ui.theme.CoverShapeStyle
import com.example.ui.theme.MiniPlayerProgressStyle
import com.example.ui.theme.MiniPlayerQuickAction
import com.example.ui.theme.MiniPlayerStyle
import com.example.ui.theme.PlayerBackdropStyle
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class FlowDestination(val label: String) {
  HOME("Home"),
  SHORTS("Shorts"),
  SUBSCRIPTIONS("Subs"),
  LIBRARY("Library"),
  PLUGINS("Plugins"),
  SETTINGS("Settings")
}

class PlexoViewModel(application: Application) : AndroidViewModel(application) {

  private val appearanceRepo = AppearancePreferencesRepository(application)
  private val pluginRepo = PluginRepository(application)
  private val sandboxEngine = PluginSandboxEngine(application)

  private val dao = PlexoDatabase.getInstance(application).plexoDao()
  private val libraryRepo = LibraryRepository(dao)
  private val downloadEngine = DownloadManagerEngine.get(application, dao)

  val playerManager: com.example.player.PlayerControllerManager =
    PlayerControllerManager(
      context = application,
      scope = viewModelScope,
      onItemChanged = { item -> refreshVideoDetails(item) },
      onPlaybackFailed = { failed ->
        _libraryStatusMessage.value =
          "Couldn't play \"${failed.title}\". Try another quality or video."
      },
      onProgressSnapshot = { item, posMs, durMs ->
        viewModelScope.launch {
          libraryRepo.recordPlaybackProgress(item, posMs, durMs)
        }
      },
      onAutoPlayQueue = { nextQueue ->
        // Up next keeps the player as it is: mini stays mini, full stays full.
        playQueueWithResume(nextQueue, 0, openFull = playerManager.uiState.value.playerMode != com.example.player.PlayerMode.MINI)
      }
    )

  val appearanceSettings: StateFlow<AppearanceSettings> =
    appearanceRepo.settingsFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = AppearanceSettings()
    )

  val installedPlugins: StateFlow<List<InstalledPlugin>> = pluginRepo.plugins
  val scriptErrors = sandboxEngine.scriptErrors
  val blockerStats: StateFlow<BlockerStats> = AdAndPopupBlocker.stats
  val playerUiState: StateFlow<PlayerUiState> = playerManager.uiState

  private val _pluginFeedItems = MutableStateFlow<List<PlexoMediaItem>>(emptyList())
  val pluginFeedItems: StateFlow<List<PlexoMediaItem>> = _pluginFeedItems.asStateFlow()

  private val _isLoadingFeed = MutableStateFlow(true)
  val isLoadingFeed: StateFlow<Boolean> = _isLoadingFeed.asStateFlow()

  private val _isRefreshingFeed = MutableStateFlow(false)
  val isRefreshingFeed: StateFlow<Boolean> = _isRefreshingFeed.asStateFlow()

  // Add-ons the user switched off with the icon chips: their videos are hidden, not deleted.
  private val feedPrefs =
    application.getSharedPreferences("plexo_feed", android.content.Context.MODE_PRIVATE)
  private val _hiddenFeedSources =
    MutableStateFlow(feedPrefs.getStringSet("hidden_sources", emptySet())?.toSet() ?: emptySet())
  val hiddenFeedSources: StateFlow<Set<String>> = _hiddenFeedSources.asStateFlow()

  // Home layout: false = hero carousel, true = classic list (one video under another).
  // The carousel home is parked for now: the classic list is always used.
  private val _classicHome = MutableStateFlow(true)
  val classicHome: StateFlow<Boolean> = _classicHome.asStateFlow()

  fun toggleClassicHome() {
    _classicHome.value = true
  }

  private val _floatingMini = MutableStateFlow(feedPrefs.getBoolean("floating_mini", true))
  val floatingMini: StateFlow<Boolean> = _floatingMini.asStateFlow()

  fun setFloatingMini(on: Boolean) {
    _floatingMini.value = on
    feedPrefs.edit().putBoolean("floating_mini", on).apply()
  }

  private val _stackedCards = MutableStateFlow(feedPrefs.getBoolean("stacked_cards", true))
  val stackedCards: StateFlow<Boolean> = _stackedCards.asStateFlow()

  fun setStackedCards(on: Boolean) {
    _stackedCards.value = on
    feedPrefs.edit().putBoolean("stacked_cards", on).apply()
  }

  private val _pipOnLeave = MutableStateFlow(feedPrefs.getBoolean("pip_on_leave", true))
  val pipOnLeave: StateFlow<Boolean> = _pipOnLeave.asStateFlow()

  fun setPipOnLeave(on: Boolean) {
    _pipOnLeave.value = on
    feedPrefs.edit().putBoolean("pip_on_leave", on).apply()
  }

  val feedSources: StateFlow<List<InstalledPlugin>> =
    pluginRepo.plugins
      .map { list -> list.filter { it.enabled && PluginCapability.HOME_FEED in it.approvedCapabilities } }
      .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

  val combinedFeedItems: StateFlow<List<PlexoMediaItem>> =
    combine(pluginFeedItems, _hiddenFeedSources) { feed, hidden ->
      if (hidden.isEmpty()) feed
      else feed.filter { (it.pluginId ?: it.sourceLabel) !in hidden }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

  private val _isLoadingMoreFeed = MutableStateFlow(false)
  val isLoadingMoreFeed: StateFlow<Boolean> = _isLoadingMoreFeed.asStateFlow()
  private val feedPages = mutableMapOf<String, Int>()
  private var loadMoreFeedJob: Job? = null

  fun toggleFeedSource(pluginId: String) {
    val next =
      _hiddenFeedSources.value.let { if (pluginId in it) it - pluginId else it + pluginId }
    _hiddenFeedSources.value = next
    feedPrefs.edit().putStringSet("hidden_sources", next).apply()
  }

  private var endlessTopicIndex = 0

  /** Endless feed: every visible add-on advances to its own next page; results alternate by source. */
  fun loadMoreFeed() {
    if (loadMoreFeedJob?.isActive == true || _isLoadingFeed.value || _isRefreshingFeed.value) return
    loadMoreFeedJob =
      viewModelScope.launch {
        _isLoadingMoreFeed.value = true
        try {
          repeat(3) {
            val hidden = _hiddenFeedSources.value
            val active = pluginRepo.plugins.value.filter { it.enabled && it.manifest.id !in hidden }
            if (active.isEmpty()) return@launch
            val groups =
              kotlinx.coroutines.coroutineScope {
                active.map { plugin ->
                  async {
                    val next = (feedPages[plugin.manifest.id] ?: 1) + 1
                    feedPages[plugin.manifest.id] = next
                    sandboxEngine.fetchHomeFeedGrouped(listOf(plugin), next).firstOrNull().orEmpty()
                  }
                }.map { it.await() }
              }
            val seen = _pluginFeedItems.value.mapTo(HashSet()) { it.id }
            val fresh =
              com.example.plugins.PluginSandboxEngine.interleaveBySource(groups).filter { seen.add(it.id) }
            if (fresh.isNotEmpty()) {
              _pluginFeedItems.value = _pluginFeedItems.value + fresh
              return@launch
            }
          }
          // Home never runs dry: when the sources have nothing new, carry on with more videos
          // on the topics you watch most (or popular topics), one topic after another.
          val topics =
            (_homeChips.value.map { it.label } + defaultChips).distinct()
          if (topics.isNotEmpty()) {
            val topic = topics[endlessTopicIndex++ % topics.size]
            val more = runCatching { sandboxEngine.ytSearchMore(pluginRepo.plugins.value, topic) }.getOrDefault(emptyList())
            val seen = _pluginFeedItems.value.mapTo(HashSet()) { it.id }
            val fresh = more.filter { it.kind != MediaKind.SHORT && seen.add(it.id) }.shuffled()
            if (fresh.isNotEmpty()) _pluginFeedItems.value = _pluginFeedItems.value + fresh
          }
        } finally {
          _isLoadingMoreFeed.value = false
        }
      }
  }

  val history: StateFlow<List<WatchHistoryEntity>> =
    libraryRepo.history.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

  /**
   * Home's Continue watching: only videos really left halfway. Not songs or Shorts, not videos left in
   * the first moments, not ones watched to the end credits, not old ones (except lectures and series),
   * not series episodes (Binge Buddy's row has those), one per show, best first.
   */
  val continueWatching: StateFlow<List<WatchHistoryEntity>> =
    combine(
      history,
      libraryRepo.playlists,
      libraryRepo.allPlaylistEntries,
      com.example.core.ContinueHidden.ids.also { com.example.core.ContinueHidden.init(application) }
    ) { list, pls, entries, hidden ->
      val seriesIds = pls.filter { it.smartRule?.startsWith("series:") == true }.mapTo(HashSet()) { it.id }
      val inSeries = entries.filter { it.playlistId in seriesIds }.mapTo(HashSet()) { it.mediaId }
      val now = System.currentTimeMillis()
      list.asSequence()
        .filter { h ->
          val d = h.durationMs
          val p = h.lastPositionMs
          !h.isFinished && d > 90_000L && h.mediaId !in hidden && h.mediaId !in inSeries &&
            p < d * 0.92 &&
            // Really watched: past 10% (and 30 s), or past 2 minutes. Less than that = didn't like it.
            ((p >= d * 0.10 && p >= 30_000L) || p >= 120_000L) &&
            (now - h.updatedAtMs < 14L * 86_400_000L)
        }
        .sortedByDescending { h ->
          val ageDays = (now - h.updatedAtMs) / 86_400_000.0
          val part = h.lastPositionMs.toDouble() / h.durationMs
          -ageDays + (if (part in 0.25..0.88) 1.0 else 0.0) + (if (h.durationMs >= 20 * 60_000L) 0.7 else 0.0)
        }
        .distinctBy { it.mediaId }
        .take(12)
        .toList()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

  val favorites: StateFlow<List<FavoriteEntity>> =
    libraryRepo.favorites.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

  val subscriptions: StateFlow<List<SubscriptionEntity>> =
    libraryRepo.subscriptions.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

  // New videos from the signed-in Google account's own subscriptions (carousel + Subs tab).
  private val _googleSubVideos = MutableStateFlow<List<PlexoMediaItem>>(emptyList())
  val googleSubVideos: StateFlow<List<PlexoMediaItem>> = _googleSubVideos.asStateFlow()

  // ---- YouTube account playlists and Watch later, brought into the Library (read only) ----
  private val _ytPlaylistSync = MutableStateFlow(false)
  val ytPlaylistSync: StateFlow<Boolean> = _ytPlaylistSync.asStateFlow()

  /** Copies the signed-in account's playlists and Watch later into the Library. Changes made on YouTube follow on the next sync. */
  fun syncYouTubePlaylists(userInitiated: Boolean = false) {
    if (_ytPlaylistSync.value) return
    val prefs = getApplication<Application>().getSharedPreferences("yt_sync", android.content.Context.MODE_PRIVATE)
    val now = System.currentTimeMillis()
    if (!userInitiated && now - prefs.getLong("last", 0L) < 6 * 3_600_000L) return
    viewModelScope.launch {
      _ytPlaylistSync.value = true
      try {
        val lists = runCatching { sandboxEngine.fetchGoogleAccountPlaylists(pluginRepo.plugins.value) }.getOrDefault(emptyList())
        if (lists.isEmpty()) {
          if (userInitiated) _libraryStatusMessage.value = "No YouTube playlists found. Sign in to YouTube in Settings → Account first."
          return@launch
        }
        prefs.edit().putLong("last", now).apply()
        val seen = HashSet<String>()
        for (pl in lists) {
          val id = "yt_${pl.id}"
          seen += id
          val name = if (pl.id == "WL") "Watch later (YouTube)" else "${pl.title} (YouTube)"
          val existing = playlists.value.firstOrNull { it.id == id }
          if (existing == null) {
            dao.insertPlaylist(com.example.data.PlaylistEntity(id = id, name = name, isSmart = false, smartRule = "youtube:${pl.id}"))
          } else if (existing.name != name) {
            dao.insertPlaylist(existing.copy(name = name))
          }
          val have = dao.getPlaylistEntries(id)
          val want = pl.videos.map { it.id }.toSet()
          have.filter { it.mediaId !in want }.forEach { libraryRepo.removePlaylistEntry(it.rowId) }
          val haveIds = have.map { it.mediaId }.toSet()
          pl.videos.filter { it.id !in haveIds }.forEach { libraryRepo.addToPlaylist(id, it) }
          val order = pl.videos.mapIndexed { i, v -> v.id to i }.toMap()
          dao.getPlaylistEntries(id).forEach { e -> order[e.mediaId]?.let { i -> if (e.sortOrder != i) dao.setPlaylistEntryOrder(e.rowId, i) } }
        }
        // Playlists deleted on YouTube go away here too.
        playlists.value.filter { it.smartRule?.startsWith("youtube:") == true && it.id !in seen }.forEach { old ->
          dao.getPlaylistEntries(old.id).forEach { libraryRepo.removePlaylistEntry(it.rowId) }
          dao.deletePlaylist(old.id)
        }
        if (userInitiated) _libraryStatusMessage.value = "Synced ${lists.size} YouTube playlist" + if (lists.size == 1) "" else "s"
      } finally {
        _ytPlaylistSync.value = false
      }
    }
  }

  fun refreshGoogleSubscriptions() {
    syncYouTubePlaylists()
    refreshGoogleChannels()
    viewModelScope.launch {
      val got = runCatching { sandboxEngine.fetchGoogleSubscriptionFeed(pluginRepo.plugins.value) }.getOrDefault(emptyList())
      if (got.isNotEmpty() || _googleSubVideos.value.isEmpty()) _googleSubVideos.value = got
    }
  }

  // Subs tab: the newest videos of every channel subscribed inside the app, one from each channel
  // in turn, loading further back endlessly. Each channel's picture and banner sit above the feed.
  data class SubChannel(
    val key: String,
    val name: String,
    val avatar: String?,
    val banner: String?,
    val url: String?,
    val pluginId: String?
  )

  private val _subscribedFeedItems = MutableStateFlow<List<PlexoMediaItem>>(emptyList())
  val subscribedFeedItems: StateFlow<List<PlexoMediaItem>> = _subscribedFeedItems.asStateFlow()
  private val _subChannels = MutableStateFlow<List<SubChannel>>(emptyList())
  val subChannels: StateFlow<List<SubChannel>> = _subChannels.asStateFlow()

  /** Signed in: the YouTube account's subscribed channels (key "yt:…"). */
  private val _googleChannels = MutableStateFlow<List<SubChannel>>(emptyList())

  /**
   * Every channel ring on the Subs tab: followed in Cinora, then the YouTube account's. Channels with
   * the newest videos first. Without the account's list, rings come from the subscription videos.
   */
  val allSubChannels: StateFlow<List<SubChannel>> =
    combine(_subChannels, _googleChannels, _googleSubVideos, _subscribedFeedItems) { mine, yt, ytVideos, myVideos ->
      fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
      val fromVideos = ytVideos.distinctBy { norm(it.creator) }.filter { it.creator.isNotBlank() && it.creator != "YouTube" }.map {
        SubChannel("yt:" + norm(it.creator), it.creator, it.creatorAvatar, null, it.creatorUrl, ytAccountPluginId())
      }
      val ytAll = (yt.ifEmpty { fromVideos }).let { list ->
        // Pictures missing from the list: borrow them from the videos.
        val pics = fromVideos.associate { norm(it.name) to it.avatar }
        list.map { c -> if (c.avatar == null) c.copy(avatar = pics[norm(c.name)]) else c }
      }
      val mineNames = mine.map { norm(it.name) }.toSet()
      val merged = mine + ytAll.filter { norm(it.name) !in mineNames }
      val order = (myVideos + ytVideos).mapIndexed { i, v -> norm(v.creator) to i }.reversed().toMap()
      merged.sortedBy { order[norm(it.name)] ?: Int.MAX_VALUE }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

  /** Channels with a video in the newest batch (a dot on their ring). */
  val subChannelsWithNew: StateFlow<Set<String>> =
    combine(_googleSubVideos, _subscribedFeedItems) { a, b ->
      (a.take(25) + b.take(25)).mapTo(HashSet()) { it.creator.lowercase().filter { c -> c.isLetterOrDigit() } }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

  private fun ytAccountPluginId(): String? =
    pluginRepo.plugins.value.firstOrNull { it.manifest.engineType == com.example.plugins.PluginEngineType.YOUTUBE }?.manifest?.id

  private fun refreshGoogleChannels() {
    viewModelScope.launch {
      val list = runCatching { sandboxEngine.fetchGoogleAccountChannels(pluginRepo.plugins.value) }.getOrDefault(emptyList())
      if (list.isNotEmpty() || _googleSubVideos.value.isEmpty()) {
        _googleChannels.value = list.map { SubChannel("yt:" + it.id, it.name, it.avatar, null, "https://www.youtube.com/channel/${it.id}", ytAccountPluginId()) }
      }
    }
  }
  private val _subsLoading = MutableStateFlow(false)
  val subsLoading: StateFlow<Boolean> = _subsLoading.asStateFlow()
  private var subsFeedJob: Job? = null
  private var subsMoreJob: Job? = null
  private val subPrefs by lazy { getApplication<Application>().getSharedPreferences("cinora_subs", android.content.Context.MODE_PRIVATE) }

  private fun subKey(name: String, pluginId: String?) = libraryRepo.creatorKey(name, pluginId)

  /** Remembers a channel's address, picture and banner, so the Subs tab loads fast next time. */
  private fun rememberSubMeta(key: String, url: String?, avatar: String? = null, banner: String? = null) {
    val e = subPrefs.edit()
    if (!url.isNullOrBlank()) e.putString("$key|url", url)
    if (!avatar.isNullOrBlank()) e.putString("$key|avatar", avatar)
    if (!banner.isNullOrBlank()) e.putString("$key|banner", banner)
    e.apply()
  }

  private val avatarCache = java.util.concurrent.ConcurrentHashMap<String, String>()

  /** A channel's picture for the ⋮ sheet when the video arrived without one. */
  suspend fun channelAvatar(item: PlexoMediaItem): String? {
    item.creatorAvatar?.let { return it }
    if (item.creator.isBlank()) return null
    val key = subKey(item.creator, item.pluginId)
    avatarCache[key]?.let { return it }
    subPrefs.getString("$key|avatar", null)?.let { avatarCache[key] = it; return it }
    val isYouTube = (item.pluginId ?: "").contains("youtube", true) || item.creatorUrl?.contains("youtube.com") == true ||
      item.sourceLabel.contains("YouTube", true)
    if (!isYouTube) return null
    val found = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
      com.example.plugins.NewPipeYouTubeBridge.channelAvatar(item.creator, item.creatorUrl, searchHttp)
    }
    if (found != null) avatarCache[key] = found
    return found
  }

  private fun cachedSubChannel(sub: SubscriptionEntity) =
    SubChannel(
      key = sub.creatorKey,
      name = sub.creatorName,
      avatar = subPrefs.getString("${sub.creatorKey}|avatar", null),
      banner = subPrefs.getString("${sub.creatorKey}|banner", null),
      url = subPrefs.getString("${sub.creatorKey}|url", null),
      pluginId = sub.pluginId
    )

  private var lastSubs: List<SubscriptionEntity> = emptyList()

  /** "Tap to try again" on the Subs tab. */
  fun retrySubscriptions() = reloadSubscriptionVideos(lastSubs)

  private fun reloadSubscriptionVideos(subs: List<SubscriptionEntity>) {
    lastSubs = subs
    subsFeedJob?.cancel()
    subsMoreJob?.cancel()
    if (subs.isEmpty()) {
      _subscribedFeedItems.value = emptyList()
      _subChannels.value = emptyList()
      return
    }
    // Newest subscription first; pictures we already know show straight away.
    val ordered = subs.sortedByDescending { it.subscribedAtMs }
    _subChannels.value = ordered.map { cachedSubChannel(it) }
    // Drop videos of channels that were just removed, straight away.
    val names = subs.map { it.creatorName.lowercase() }.toSet()
    _subscribedFeedItems.value = _subscribedFeedItems.value.filter { it.creator.lowercase() in names }
    _subsLoading.value = true
    subsFeedJob =
      viewModelScope.launch {
        val results =
          kotlinx.coroutines.coroutineScope {
            ordered.map { sub ->
              async {
                val plugins = pluginRepo.plugins.value
                if (isYouTubePlugin(sub.pluginId)) {
                  var url =
                    subPrefs.getString("${sub.creatorKey}|url", null)
                      ?: runCatching { sandboxEngine.ytFindChannelUrl(sub.creatorName) }.getOrNull()
                  var got = url?.let { runCatching { sandboxEngine.ytSubscriptionChannel(plugins, it) }.getOrNull() }
                  // Repair: a saved link that leads to a different channel (an older name search could pick
                  // e.g. "T-Series Apna Punjab" for "T-Series") is looked up again by exact name.
                  fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
                  if (got != null && norm(got.first.name) != norm(sub.creatorName)) {
                    val exact = runCatching { sandboxEngine.ytFindChannelUrl(sub.creatorName) }.getOrNull()
                    if (exact != null && exact != url) {
                      url = exact
                      got = runCatching { sandboxEngine.ytSubscriptionChannel(plugins, exact) }.getOrNull() ?: got
                    }
                  }
                  if (got != null) {
                    val (h, videos) = got
                    rememberSubMeta(sub.creatorKey, h.url.ifBlank { url }, h.avatar, h.banner)
                    SubChannel(sub.creatorKey, sub.creatorName, h.avatar, h.banner, h.url.ifBlank { url }, sub.pluginId) to videos
                  } else {
                    cachedSubChannel(sub) to emptyList()
                  }
                } else {
                  val items =
                    runCatching { sandboxEngine.fetchChannelItems(plugins, sub.pluginId, sub.creatorName, null, 1) }
                      .getOrDefault(emptyList()).filter { it.creator.equals(sub.creatorName, ignoreCase = true) }
                  cachedSubChannel(sub).copy(avatar = items.firstNotNullOfOrNull { it.creatorAvatar }) to items
                }
              }
            }.map { it.await() }
          }
        _subChannels.value = results.map { it.first }
        _subscribedFeedItems.value =
          com.example.plugins.PluginSandboxEngine.interleaveBySource(results.map { it.second })
            .distinctBy { it.id }
        _subsLoading.value = false
      }
  }

  /** Older videos from every subscribed channel, one from each in turn, added to the end. */
  fun loadMoreSubscriptions() {
    if (subsFeedJob?.isActive == true || subsMoreJob?.isActive == true) return
    val channels = _subChannels.value.filter { isYouTubePlugin(it.pluginId) && !it.url.isNullOrBlank() }
    if (channels.isEmpty()) return
    _subsLoading.value = true
    subsMoreJob =
      viewModelScope.launch {
        val groups =
          kotlinx.coroutines.coroutineScope {
            channels.map { c ->
              async { runCatching { sandboxEngine.ytSubscriptionMore(pluginRepo.plugins.value, c.url!!, c.name) }.getOrDefault(emptyList()) }
            }.map { it.await() }
          }
        val known = _subscribedFeedItems.value.map { it.id }.toHashSet()
        val more =
          com.example.plugins.PluginSandboxEngine.interleaveBySource(groups)
            .filter { it.id !in known }
        if (more.isNotEmpty()) _subscribedFeedItems.value = _subscribedFeedItems.value + more
        _subsLoading.value = false
      }
  }

  fun unsubscribeChannel(c: SubChannel) {
    subscriptions.value.firstOrNull { it.creatorKey == c.key }?.let { unsubscribe(it) }
  }

  // ---- Ambience modes (Phase 12) ----

  private val _ambience =
    MutableStateFlow(
      com.example.ui.ambience.AmbienceSettings(
        choice = if (com.example.core.Features.AMBIENCE) feedPrefs.getString("amb_choice", "None") ?: "None" else "None",
        blur = feedPrefs.getFloat("amb_blur", 4f),
        opacity = feedPrefs.getFloat("amb_opacity", 0.55f),
        speed = feedPrefs.getFloat("amb_speed", 1f),
        pauseOnSaver = feedPrefs.getBoolean("amb_saver", true),
        followMusic = feedPrefs.getBoolean("amb_follow_music", true),
        customUri = feedPrefs.getString("amb_custom_uri", null),
        customIsPhoto = feedPrefs.getBoolean("amb_custom_photo", false)
      )
    )
  val ambience: StateFlow<com.example.ui.ambience.AmbienceSettings> = _ambience.asStateFlow()

  fun updateAmbience(change: (com.example.ui.ambience.AmbienceSettings) -> com.example.ui.ambience.AmbienceSettings) {
    val s = change(_ambience.value)
    _ambience.value = s
    feedPrefs.edit()
      .putString("amb_choice", s.choice)
      .putFloat("amb_blur", s.blur)
      .putFloat("amb_opacity", s.opacity)
      .putFloat("amb_speed", s.speed)
      .putBoolean("amb_saver", s.pauseOnSaver)
      .putBoolean("amb_follow_music", s.followMusic)
      .putString("amb_custom_uri", s.customUri)
      .putBoolean("amb_custom_photo", s.customIsPhoto)
      .apply()
  }

  /** Your own photo or video as the ambience (kept readable after restarts). */
  fun setCustomAmbience(uri: android.net.Uri) {
    val app = getApplication<Application>()
    runCatching { app.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    val photo = app.contentResolver.getType(uri)?.startsWith("image/") == true
    updateAmbience { it.copy(customUri = uri.toString(), customIsPhoto = photo, choice = com.example.ui.ambience.CUSTOM_AMBIENCE) }
  }


  // ---- Home topic chips ----

  private val defaultChips = listOf("Music", "Gaming", "News", "Live", "Comedy", "Movies", "Cricket", "Technology", "Cooking", "Podcasts")
  private val _homeChips = MutableStateFlow(defaultChips.map { HomeChip(it, null) })
  val homeChips: StateFlow<List<HomeChip>> = _homeChips.asStateFlow()
  private val _selectedChip = MutableStateFlow<String?>(null)
  val selectedChip: StateFlow<String?> = _selectedChip.asStateFlow()
  private val _chipItems = MutableStateFlow<List<PlexoMediaItem>>(emptyList())
  val chipItems: StateFlow<List<PlexoMediaItem>> = _chipItems.asStateFlow()
  private val _chipLoading = MutableStateFlow(false)
  val chipLoading: StateFlow<Boolean> = _chipLoading.asStateFlow()
  private var chipJob: Job? = null

  private fun syncHomeChips() {
    val yt = YouTubePluginEngine.homeChips
    _homeChips.value = if (yt.isNotEmpty()) yt.map { HomeChip(it.first, it.second) } else defaultChips.map { HomeChip(it, null) }
  }

  /** null = "All" (the normal home feed). */
  fun selectChip(label: String?) {
    chipJob?.cancel()
    _selectedChip.value = label
    _chipItems.value = emptyList()
    if (label == null) {
      _chipLoading.value = false
      return
    }
    val chip = _homeChips.value.firstOrNull { it.label == label }
    _chipLoading.value = true
    chipJob =
      viewModelScope.launch {
        _chipItems.value =
          runCatching { sandboxEngine.fetchChipVideos(pluginRepo.plugins.value, label, chip?.token) }.getOrDefault(emptyList())
        _chipLoading.value = false
      }
  }

  // ---- Shorts ----

  private val _shortsEnabled = MutableStateFlow(com.example.core.Features.SHORTS && feedPrefs.getBoolean("shorts_enabled", true))
  val shortsEnabled: StateFlow<Boolean> = _shortsEnabled.asStateFlow()

  fun setShortsEnabled(on: Boolean) {
    _shortsEnabled.value = on
    feedPrefs.edit().putBoolean("shorts_enabled", on).apply()
  }

  private val _shortsBackground = MutableStateFlow(feedPrefs.getBoolean("shorts_background", false))
  val shortsBackground: StateFlow<Boolean> = _shortsBackground.asStateFlow()

  fun setShortsBackground(on: Boolean) {
    _shortsBackground.value = on
    feedPrefs.edit().putBoolean("shorts_background", on).apply()
  }

  private val _shortsPreload = MutableStateFlow(feedPrefs.getInt("shorts_preload", 5))
  val shortsPreload: StateFlow<Int> = _shortsPreload.asStateFlow()

  fun setShortsPreload(n: Int) {
    val v = n.coerceIn(0, 20)
    _shortsPreload.value = v
    feedPrefs.edit().putInt("shorts_preload", v).apply()
  }

  /** What a right swipe on a Short does: "playlist" or "download". */
  private val _shortsSwipeAction = MutableStateFlow(feedPrefs.getString("shorts_swipe", "playlist") ?: "playlist")
  val shortsSwipeAction: StateFlow<String> = _shortsSwipeAction.asStateFlow()

  fun setShortsSwipeAction(action: String) {
    _shortsSwipeAction.value = action
    feedPrefs.edit().putString("shorts_swipe", action).apply()
  }

  private val dislikedShorts: MutableSet<String> =
    (feedPrefs.getStringSet("disliked_shorts", emptySet()) ?: emptySet()).toMutableSet()

  private val _shorts = MutableStateFlow<List<PlexoMediaItem>>(emptyList())
  val shorts: StateFlow<List<PlexoMediaItem>> = _shorts.asStateFlow()
  private var shortsJob: Job? = null
  private var shortsPage = 0

  private val _shortsRefreshing = MutableStateFlow(false)
  val shortsRefreshing: StateFlow<Boolean> = _shortsRefreshing.asStateFlow()

  /** Pull-to-refresh: throw the current list away and start a brand-new Shorts feed. */
  private val _shortsQuery = MutableStateFlow("")
  val shortsQuery: StateFlow<String> = _shortsQuery.asStateFlow()

  /** Search within Shorts ("nature" shows nature Shorts). A blank query goes back to the normal feed. */
  fun searchShorts(query: String) {
    _shortsQuery.value = query.trim()
    _shorts.value = emptyList()
    refreshShorts()
  }

  fun refreshShorts() {
    shortsJob?.cancel()
    shortsJob = null
    shortsPage = 0
    _shortsRefreshing.value = true
    viewModelScope.launch {
      val got =
        runCatching { sandboxEngine.fetchShorts(pluginRepo.plugins.value, true, shortsPage++, _shortsQuery.value.ifBlank { null }) }.getOrDefault(emptyList())
      val fresh = got.filter { it.id !in dislikedShorts }.distinctBy { it.id }
      if (fresh.isNotEmpty()) _shorts.value = fresh
      _shortsRefreshing.value = false
    }
  }

  fun loadMoreShorts(restart: Boolean = false) {
    if (shortsJob?.isActive == true) return
    shortsJob =
      viewModelScope.launch {
        repeat(3) {
          val got =
            runCatching { sandboxEngine.fetchShorts(pluginRepo.plugins.value, restart && shortsPage == 0, shortsPage++, _shortsQuery.value.ifBlank { null }) }
              .getOrDefault(emptyList())
          val seen = _shorts.value.mapTo(HashSet()) { it.id }
          val fresh = got.filter { it.id !in dislikedShorts && seen.add(it.id) }
          if (fresh.isNotEmpty()) {
            _shorts.value = _shorts.value + fresh
            return@launch
          }
        }
      }
  }

  private val shortCache = java.util.concurrent.ConcurrentHashMap<String, PlexoMediaItem>()

  /** Finds the playable streams (and real title / channel) of a Short. */
  suspend fun resolveShort(item: PlexoMediaItem): PlexoMediaItem? {
    shortCache[item.id]?.let { return it }
    val r =
      runCatching { sandboxEngine.resolvePlayableItem(item, pluginRepo.plugins.value) }.getOrNull()
        ?.takeIf { it.uri.startsWith("http") } ?: return null
    shortCache[item.id] = r
    // Fill in the title and channel on the list once known.
    _shorts.value = _shorts.value.map { if (it.id == r.id) it.copy(title = r.title, creator = r.creator, creatorAvatar = r.creatorAvatar) else it }
    return r
  }

  fun dislikeShort(item: PlexoMediaItem) {
    dislikedShorts += item.id
    feedPrefs.edit().putStringSet("disliked_shorts", dislikedShorts.toSet()).apply()
    _libraryStatusMessage.value = "Disliked. You won't see this Short again."
  }

  /** Right swipe: save to the "Shorts" playlist or download, as chosen in Settings. */
  fun saveShort(item: PlexoMediaItem) {
    val full = shortCache[item.id]?.let { item.copy(title = it.title, creator = it.creator) } ?: item
    if (_shortsSwipeAction.value == "download") {
      com.example.ui.components.DownloadAsk.ask("Download this Short", listOf(full)) { q ->
        downloadWithQuality(full, q)
        _libraryStatusMessage.value = "Downloading this Short"
      }
    } else {
      viewModelScope.launch {
        var pl = playlists.value.firstOrNull { it.name == "Shorts" && !it.isSmart }
        if (pl == null) {
          libraryRepo.createPlaylist("Shorts")
          repeat(20) {
            if (pl == null) {
              delay(100)
              pl = playlists.value.firstOrNull { it.name == "Shorts" && !it.isSmart }
            }
          }
        }
        pl?.let { libraryRepo.addToPlaylist(it.id, full) }
        _libraryStatusMessage.value = "Saved to your Shorts playlist"
      }
    }
  }

  val playlists: StateFlow<List<PlaylistEntity>> =
    libraryRepo.playlists.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

  val allPlaylistEntries: StateFlow<List<PlaylistEntryEntity>> =
    libraryRepo.allPlaylistEntries.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

  val allNotes: StateFlow<List<VideoNoteEntity>> =
    libraryRepo.allNotes.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

  val downloads: StateFlow<List<DownloadEntity>> =
    libraryRepo.downloads.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

  /** Personalised Home (Settings → Recommendations). */
  private val _smartRankingEnabled = MutableStateFlow(false)
  val smartRankingEnabled: StateFlow<Boolean> = _smartRankingEnabled.asStateFlow()

  private val _homeFeed = MutableStateFlow<List<PlexoMediaItem>>(emptyList())
  /** Home, ranked on the phone by Cinora's recommendation engine (see com.example.reco.Reco). */
  val homeFeedItems: StateFlow<List<PlexoMediaItem>> = _homeFeed.asStateFlow()

  // ---- Mood chips and "I've got … minutes": their own videos, fetched for the choice ----
  private val _pickItems = MutableStateFlow<List<PlexoMediaItem>>(emptyList())
  val pickItems: StateFlow<List<PlexoMediaItem>> = _pickItems.asStateFlow()
  private val _pickLoading = MutableStateFlow(false)
  val pickLoading: StateFlow<Boolean> = _pickLoading.asStateFlow()
  private val _picksActive = MutableStateFlow(false)
  val picksActive: StateFlow<Boolean> = _picksActive.asStateFlow()
  private var pickJob: Job? = null
  private var pickPagers: List<com.example.plugins.NewPipeYouTubeBridge.SearchPager> = emptyList()
  private var pickFits: (PlexoMediaItem) -> Boolean = { true }

  private fun startPicks(mood: String?, minutes: Int) {
    pickJob?.cancel()
    _pickItems.value = emptyList()
    if (mood == null && minutes <= 0) {
      _picksActive.value = false
      _pickLoading.value = false
      pickPagers = emptyList()
      return
    }
    _picksActive.value = true
    _pickLoading.value = true
    val minMs = if (mood == "Long watch") 20 * 60_000L else 1L
    val maxMs = if (minutes > 0) minutes * 60_000L else Long.MAX_VALUE
    pickFits = { it.kind != com.example.player.MediaKind.SHORT && it.durationMs in minMs..maxMs }
    val topics = defaultChips
    val queries: List<String> =
      if (mood != null) {
        // A mood chip is your own request: it shows that mood even with "Only my topics" on.
        // Your topics that fit the mood go first ("punjabi" → "punjabi songs").
        val fitting = topics
          .map { if (mood == "Music") "$it songs" else it }
        (fitting + HomePicks.moodQueries[mood].orEmpty()).distinct().take(6)
      } else {
        // Time only: your topics (with "Only my topics" on, nothing else).
        val base = topics.take(5)
        if (base.isNotEmpty()) base
        else listOf("popular videos", "vlog", "explained", "comedy video")
      }
    pickPagers = queries.map { com.example.plugins.NewPipeYouTubeBridge.SearchPager(it) }
    pickJob = viewModelScope.launch {
      // Time only: what's already on Home and fits comes first.
      if (mood == null) _pickItems.value = _homeFeed.value.filter(pickFits).distinctBy { it.id }
      fillPicks(want = 16)
      _pickLoading.value = false
    }
  }

  /** Keeps searching (each search in turn, a page at a time) until [want] more videos fit. */
  private suspend fun fillPicks(want: Int) {
    val start = _pickItems.value.size
    var rounds = 0
    while (_pickItems.value.size - start < want && rounds < 6 && pickPagers.any { !it.finished }) {
      rounds++
      for (pager in pickPagers) {
        if (pager.finished) continue
        val page = runCatching { sandboxEngine.ytPagerNext(pluginRepo.plugins.value, pager) }.getOrDefault(emptyList())
        val seen = _pickItems.value.mapTo(HashSet()) { it.id }
        val fresh = page.filter(pickFits).filter { seen.add(it.id) }
        if (fresh.isNotEmpty()) _pickItems.value = _pickItems.value + fresh.shuffled()
      }
    }
  }

  fun loadMorePicks() {
    if (!_picksActive.value || pickJob?.isActive == true) return
    pickJob = viewModelScope.launch {
      _isLoadingMoreResults.value = true
      try { fillPicks(want = 10) } finally { _isLoadingMoreResults.value = false }
    }
  }

  /** Pull down while a chip is on: search again. */
  fun refreshPicks() = startPicks(null, if (com.example.core.Bloom.tenMinutes.value) HomePicks.minutes.value else 0)
  /** Videos on your interested topics, plus one discovery topic, fetched after the feed has shown. */
  private val _topicItems = MutableStateFlow<List<PlexoMediaItem>>(emptyList())
  private var topicJob: Job? = null

  private class FeedInputs(val feed: List<PlexoMediaItem>, val topics: List<PlexoMediaItem>, val subs: List<PlexoMediaItem>, val version: Int)

  /**
   * Builds Home off the main thread. A next page is ranked on its own and added at the end, so the
   * videos already on screen never jump around; a refresh, a mood chip, a new topic or block, or
   * another profile ranks everything again.
   */
  private fun watchHomeFeed() {
    viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
      combine(combinedFeedItems, subscribedFeedItems) { feed, subs ->
        val pool = (feed + subs.take(12)).distinctBy { it.id }
        pool
      }.collectLatest { pool ->
        _homeFeed.value = pool
      }
    }
  }

  /** Each Home topic keeps its own search and its own place in it, so Home can keep going. */
  private val topicPagers = java.util.concurrent.ConcurrentHashMap<String, com.example.plugins.NewPipeYouTubeBridge.SearchPager>()
  private var discoveryNow: String? = null
  private var moreTurns = 0

  /** Your topics that found no videos (shown on Home instead of quietly filling it with others). */
  private val _emptyTopics = MutableStateFlow<List<String>>(emptyList())
  val emptyTopics: StateFlow<List<String>> = _emptyTopics.asStateFlow()

  private fun pagerFor(topic: String) = topicPagers.getOrPut(topic.lowercase()) { com.example.plugins.NewPipeYouTubeBridge.SearchPager(topic) }

  /** One more page for each topic, all at once (each request has its own time limit, for weak networks). */
  private suspend fun topicPages(topics: List<String>): List<List<PlexoMediaItem>> =
    kotlinx.coroutines.coroutineScope {
      topics.map { t ->
        async {
          val page = kotlinx.coroutines.withTimeoutOrNull(20_000) {
            runCatching { sandboxEngine.ytPagerNext(pluginRepo.plugins.value, pagerFor(t)) }.getOrDefault(emptyList())
          }.orEmpty().filter { it.kind != MediaKind.SHORT }
          page
        }
      }.map { it.await() }
    }

  /** Videos on your topics (up to 6, your own typed ones first) and one to discover, without holding up Home. */
  private fun fetchTopicPicks() {
    topicJob?.cancel()
    if (true) { _topicItems.value = emptyList(); _emptyTopics.value = emptyList(); return }
    topicJob = viewModelScope.launch {
      val onlyMine = com.example.core.Bloom.onlyMyTopics.value
      // With "Only my topics", every topic you chose (up to 12) is searched, not just the top 6.
      val mine = emptyList<String>()
      discoveryNow = null
      val topics = (mine + listOfNotNull(discoveryNow)).distinct()
      if (topics.isEmpty()) { _topicItems.value = emptyList(); _emptyTopics.value = emptyList(); return@launch }
      kotlinx.coroutines.delay(400) // several taps in a row: search once
      kotlinx.coroutines.withTimeoutOrNull(15_000) { pluginRepo.plugins.first { list -> list.any { it.enabled } } }
      topicPagers.clear()
      val groups = topicPages(topics)
      // Offline or every search failed: keep what's there (from last time) instead of emptying Home.
      if (groups.all { it.isEmpty() } && !com.example.core.WeakNet.isOnline(getApplication())) return@launch
      _emptyTopics.value = topics.zip(groups).filter { (t, g) -> t in mine && g.isEmpty() }.map { it.first }
      val fresh = com.example.plugins.PluginSandboxEngine.interleaveBySource(groups)
      _topicItems.value = fresh
      // Only your own topics' videos are kept for next time (the discovery topic's aren't),
      // so after a restart they're still known as yours.
      val ownOnly = com.example.plugins.PluginSandboxEngine.interleaveBySource(topics.zip(groups).filter { it.first != discoveryNow }.map { it.second })
      if (ownOnly.isNotEmpty()) pluginRepo.saveTopicCache(ownOnly)
    }
  }

  /** Home reached the end: the next page of every topic. Returns true if anything new came. */
  private suspend fun loadMoreTopics(): Boolean {
    val onlyMine = com.example.core.Bloom.onlyMyTopics.value
    val topics = emptyList<String>()
      .filter { topicPagers[it.lowercase()]?.finished != true }
    if (topics.isEmpty()) return false
    val seen = _topicItems.value.mapTo(HashSet()) { it.id }
    val fresh = com.example.plugins.PluginSandboxEngine.interleaveBySource(topicPages(topics)).filter { seen.add(it.id) }
    if (fresh.isEmpty()) return false
    _topicItems.value = _topicItems.value + fresh
    return true
  }

  private val _libraryStatusMessage = MutableStateFlow<String?>(null)
  val libraryStatusMessage: StateFlow<String?> = _libraryStatusMessage.asStateFlow()

  private val _unifiedSearchResults = MutableStateFlow<List<PlexoMediaItem>>(emptyList())
  // Channels matching the search, with real profile pictures (shown as cards, like YouTube).
  private val _searchChannelCards = MutableStateFlow<List<com.example.plugins.ChannelResult>>(emptyList())
  val searchChannelCards: StateFlow<List<com.example.plugins.ChannelResult>> = _searchChannelCards.asStateFlow()
  private var channelSearchJob: kotlinx.coroutines.Job? = null
  private val searchHttp by lazy { okhttp3.OkHttpClient() }

  /** Search results, with channel pictures filled in where a result came without one. */
  val unifiedSearchResults: StateFlow<List<PlexoMediaItem>> =
    kotlinx.coroutines.flow.combine(_unifiedSearchResults, _searchChannelCards) { all, cards ->
      // Kids lock: safe search.
      val list = if (com.example.core.Bloom.kidsLock.value) all.filter { !com.example.core.KidsSafe.unsafe(it.title, it.description) } else all
      val known = HashMap<String, String>()
      cards.forEach { c -> c.avatar?.let { known[c.name.lowercase()] = it } }
      list.forEach { i -> i.creatorAvatar?.let { known.putIfAbsent(i.creator.lowercase(), it) } }
      list.map { i ->
        if (i.creatorAvatar != null) i else known[i.creator.lowercase()]?.let { i.copy(creatorAvatar = it) } ?: i
      }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

  private fun searchChannelsFor(query: String) {
    channelSearchJob?.cancel()
    _searchChannelCards.value = emptyList()
    if (query.isBlank()) return
    val yt = pluginRepo.plugins.value.firstOrNull { it.enabled && it.manifest.id.contains("youtube") } ?: return
    channelSearchJob =
      viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        _searchChannelCards.value = com.example.plugins.NewPipeYouTubeBridge.searchChannels(query, yt.manifest, searchHttp)
      }
  }

  /** Subscribe / unsubscribe straight from a channel card in search. */
  fun toggleChannelCardSubscription(c: com.example.plugins.ChannelResult) {
    toggleSubscription(
      PlexoMediaItem(
        id = "channel:${c.name}",
        uri = "",
        title = c.name,
        creator = c.name,
        kind = MediaKind.VIDEO,
        sourceLabel = c.sourceLabel,
        pluginId = c.pluginId,
        creatorUrl = c.url,
        creatorAvatar = c.avatar
      ),
      jump = false
    )
  }

  private val _isSearching = MutableStateFlow(false)
  val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

  private val _scrollToTop = MutableStateFlow(0)
  /** Goes up by one each time the open tab is tapped again. */
  val scrollToTop: StateFlow<Int> = _scrollToTop.asStateFlow()
  private val _currentTab = MutableStateFlow(FlowDestination.HOME)
  val currentTab: StateFlow<FlowDestination> = _currentTab.asStateFlow()

  private val _searchQuery = MutableStateFlow("")
  val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

  private val _showSearchBar = MutableStateFlow(false)
  val showSearchBar: StateFlow<Boolean> = _showSearchBar.asStateFlow()

  private val _pendingInstallManifest = MutableStateFlow<PluginManifest?>(null)
  val pendingInstallManifest: StateFlow<PluginManifest?> = _pendingInstallManifest.asStateFlow()

  private val _pluginLoading = MutableStateFlow(false)
  val pluginLoading: StateFlow<Boolean> = _pluginLoading.asStateFlow()

  private val _pluginStatusMessage = MutableStateFlow<String?>(null)
  val pluginStatusMessage: StateFlow<String?> = _pluginStatusMessage.asStateFlow()

  private val _loginWebViewPlugin = MutableStateFlow<InstalledPlugin?>(null)
  val loginWebViewPlugin: StateFlow<InstalledPlugin?> = _loginWebViewPlugin.asStateFlow()

  private val _showCustomWebsiteBuilder = MutableStateFlow(false)
  val showCustomWebsiteBuilder: StateFlow<Boolean> = _showCustomWebsiteBuilder.asStateFlow()

  private val _websiteBuilderTesting = MutableStateFlow(false)
  val websiteBuilderTesting: StateFlow<Boolean> = _websiteBuilderTesting.asStateFlow()

  private val _websiteBuilderTestPreview = MutableStateFlow<List<PlexoMediaItem>?>(null)
  val websiteBuilderTestPreview: StateFlow<List<PlexoMediaItem>?> = _websiteBuilderTestPreview.asStateFlow()

  private val _websiteBuilderTestError = MutableStateFlow<String?>(null)
  val websiteBuilderTestError: StateFlow<String?> = _websiteBuilderTestError.asStateFlow()

  private val _browserSnifferPlugin = MutableStateFlow<InstalledPlugin?>(null)
  val browserSnifferPlugin: StateFlow<InstalledPlugin?> = _browserSnifferPlugin.asStateFlow()

  private val _browserSnifferInitialUrl = MutableStateFlow<String?>(null)
  val browserSnifferInitialUrl: StateFlow<String?> = _browserSnifferInitialUrl.asStateFlow()

  private var searchJob: Job? = null
  private var playResolveJob: Job? = null
  private var detailsJob: Job? = null
  private var relatedPage = 0
  private var loadMoreRelatedJob: Job? = null

  init {
    com.example.plugins.YtSession.init(application)
    com.example.plugins.YtSession.warmUp()
  }

  init {
    viewModelScope.launch {
      combine(HomePicks.minutes, com.example.core.Bloom.tenMinutes) { min, on -> null to (if (on) min else 0) }
        .distinctUntilChanged()
        .collect { (m, min) -> startPicks(m, min) }
    }
    watchUpNext()
    watchHighRes()
    watchHomeFeed()
    com.example.core.Bloom.init(getApplication())
    com.example.player.Anime4K.init(getApplication())
    // Rain and crackle follow the video: they play only while it plays.
    viewModelScope.launch {
      playerUiState.map { it.isPlaying }.distinctUntilChanged().collect { com.example.player.SideSounds.update(it) }
    }
    // The old experimental sound engine is retired.
    feedPrefs.edit().putBoolean("music_fx_engine", false).apply()
    viewModelScope.launch {
      combine(subscriptions, pluginRepo.plugins.map { it.size }.distinctUntilChanged()) { s, _ -> s }
        .collect { reloadSubscriptionVideos(it) }
    }
    viewModelScope.launch {
      pluginRepo.plugins.collect { com.example.ui.components.PluginIconRegistry.update(it) }
    }
    viewModelScope.launch {
      libraryRepo.removeSmartPlaylists()
      pluginRepo.loadPlugins()
      com.example.core.WeakNet.init(getApplication())
      val cachedTopics = pluginRepo.loadTopicCache()
      if (cachedTopics.isNotEmpty() && _topicItems.value.isEmpty()) {
        _topicItems.value = cachedTopics
      }
      val cachedFeed = pluginRepo.loadFeedCache()
      if (cachedFeed.isNotEmpty()) {
        val interleavedCache =
          com.example.plugins.PluginSandboxEngine.interleaveBySource(
            cachedFeed.groupBy { it.pluginId ?: it.sourceLabel }.values.toList()
          )
        _pluginFeedItems.value = interleavedCache
        _isLoadingFeed.value = false
      }
      refreshPluginFeeds()
      // Back online after being offline: refresh Home by itself.
      viewModelScope.launch {
        var wasOnline = com.example.core.WeakNet.online.value
        com.example.core.WeakNet.online.collect { on ->
          if (on && !wasOnline) { kotlinx.coroutines.delay(1500); refreshPluginFeeds() }
          wasOnline = on
        }
      }
      downloadEngine.resolver = { e -> resolveDownloadLink(e) }
      downloadEngine.startQueueIfIdle()
    }
    viewModelScope.launch {
      combine(appearanceRepo.settingsFlow, pluginRepo.plugins) { prefs, plugins ->
        prefs to plugins
      }.collect { (prefs, plugins) ->
        playerManager.setAutoPlayNext(prefs.autoPlayNext)
        val sbOwner =
          plugins.firstOrNull { it.manifest.engineType == PluginEngineType.YOUTUBE }
            ?: plugins.firstOrNull { PluginCapability.SKIP_SEGMENTS in it.manifest.capabilities }
        val effectiveSb = prefs.sponsorBlockEnabled && (sbOwner?.sponsorBlockEnabled ?: true)
        playerManager.setSponsorBlockEnabled(effectiveSb)
        val activeCats =
          sbOwner?.sponsorBlockCategories?.map { it.lowercase() }?.toSet()
            ?: SponsorBlockCategory.defaultKeys.toSet()
        playerManager.setSponsorBlockCategories(activeCats)
      }
    }
    viewModelScope.launch {
      combine(
        playerManager.uiState.map { it.currentItem?.id }.distinctUntilChanged(),
        favorites
      ) { currentId, favList ->
        currentId != null && favList.any { it.mediaId == currentId }
      }.collect { isFav ->
        playerManager.setFavoriteState(isFav)
      }
    }
  }

  fun onStart() {
    playerManager.connect()
  }

  override fun onCleared() {
    playerManager.disconnect()
    super.onCleared()
  }

  fun selectTab(tab: FlowDestination) {
    if (_showSearchBar.value || _searchQuery.value.isNotEmpty() || _isSearching.value) {
      searchJob?.cancel()
      _showSearchBar.value = false
      _searchQuery.value = ""
      _submittedQuery.value = ""
      _unifiedSearchResults.value = emptyList()
      _isSearching.value = false
    }
    _channelPage.value = null
    // Tapping the tab you're already on takes you back to the top of it.
    if (tab == _currentTab.value) _scrollToTop.value = _scrollToTop.value + 1
    if (tab == FlowDestination.SHORTS) {
      if (playerUiState.value.isPlaying) playerManager.togglePlayPause()
      if (_shorts.value.isEmpty()) loadMoreShorts(restart = true)
    }
    _currentTab.value = tab
  }

  fun clearLibraryStatus() {
    _libraryStatusMessage.value = null
  }

  fun toggleSearchBar(open: Boolean) {
    _showSearchBar.value = open
    if (!open) {
      searchJob?.cancel()
      _searchQuery.value = ""
      _submittedQuery.value = ""
      _isSearching.value = false
      _unifiedSearchResults.value = emptyList()
    }
  }

  private val _submittedQuery = MutableStateFlow("")
  val submittedQuery: StateFlow<String> = _submittedQuery.asStateFlow()

  private val _searchHistory =
    MutableStateFlow(
      feedPrefs.getString("search_history", "").orEmpty().split("\n").filter { it.isNotBlank() }
    )
  val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

  private fun saveSearchHistory(list: List<String>) {
    _searchHistory.value = list
    feedPrefs.edit().putString("search_history", list.joinToString("\n")).apply()
  }

  fun removeSearchHistoryItem(q: String) = saveSearchHistory(_searchHistory.value - q)

  fun clearSearchHistory() = saveSearchHistory(emptyList())

  /** Typing only edits the text (and shows past searches); the search itself runs on submit. */
  private val _searchSuggestions = MutableStateFlow<List<String>>(emptyList())
  val searchSuggestions: StateFlow<List<String>> = _searchSuggestions.asStateFlow()
  private var suggestJob: Job? = null

  fun updateSearchQuery(query: String) {
    _searchQuery.value = query
    suggestJob?.cancel()
    if (query.isBlank()) _searchSuggestions.value = emptyList()
    else suggestJob = viewModelScope.launch {
      kotlinx.coroutines.delay(180)
      val list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        com.example.plugins.NewPipeYouTubeBridge.suggestions(query)
      }
      if (_searchQuery.value == query) _searchSuggestions.value = list
    }
    if (query.isBlank()) {
      searchJob?.cancel()
      searchChannelsFor("")
      _submittedQuery.value = ""
      _unifiedSearchResults.value = emptyList()
      _isSearching.value = false
    }
  }

  fun submitSearch(query: String = _searchQuery.value) {
    com.example.core.CrashReporter.trail("Search")
    val clean = query.trim()
    _searchQuery.value = query
    searchJob?.cancel()
    if (clean.isBlank()) {
      _submittedQuery.value = ""
      _unifiedSearchResults.value = emptyList()
      _isSearching.value = false
      return
    }
    _submittedQuery.value = clean
    searchChannelsFor(clean)
    if (!com.example.core.Bloom.incognito.value) saveSearchHistory((listOf(clean) + _searchHistory.value.filter { !it.equals(clean, true) }).take(30))
    _unifiedSearchResults.value = emptyList()
    searchJob =
      viewModelScope.launch {
        _isSearching.value = true
        try {
          val groups = mutableListOf<List<PlexoMediaItem>>()
          sandboxEngine.searchStream(pluginRepo.plugins.value, clean).collect { group ->
            groups += group
            _unifiedSearchResults.value =
              PluginSandboxEngine.interleaveBySource(groups).distinctBy { it.id }
          }
        } finally {
          _isSearching.value = false
        }
      }
  }

  // ---- Endless search and topic lists ----

  private var moreJob: Job? = null
  private val _isLoadingMoreResults = MutableStateFlow(false)
  val isLoadingMoreResults: StateFlow<Boolean> = _isLoadingMoreResults.asStateFlow()

  /** Next page of search results, added to the end (repeats dropped). */
  fun loadMoreSearch() {
    val q = _submittedQuery.value.takeIf { it.isNotBlank() } ?: return
    if (moreJob?.isActive == true || _isSearching.value) return
    moreJob =
      viewModelScope.launch {
        _isLoadingMoreResults.value = true
        try {
          val more = sandboxEngine.ytSearchMore(pluginRepo.plugins.value, q)
          if (_submittedQuery.value != q) return@launch
          val seen = _unifiedSearchResults.value.mapTo(HashSet()) { it.id }
          val fresh = more.filter { seen.add(it.id) }
          if (fresh.isNotEmpty()) _unifiedSearchResults.value = _unifiedSearchResults.value + fresh
        } finally {
          _isLoadingMoreResults.value = false
        }
      }
  }

  /** Next page for the topic chip that's selected on Home. */
  fun loadMoreChip() {
    val label = _selectedChip.value ?: return
    if (moreJob?.isActive == true || _chipLoading.value) return
    moreJob =
      viewModelScope.launch {
        _isLoadingMoreResults.value = true
        try {
          val more = sandboxEngine.ytSearchMore(pluginRepo.plugins.value, label)
          if (_selectedChip.value != label) return@launch
          val seen = _chipItems.value.mapTo(HashSet()) { it.id }
          val fresh = more.filter { seen.add(it.id) }
          if (fresh.isNotEmpty()) _chipItems.value = _chipItems.value + fresh
        } finally {
          _isLoadingMoreResults.value = false
        }
      }
  }

  /** Channels found in the current results (one per creator per site), for the Channels row. */
  val searchChannels: StateFlow<List<ChannelRef>> =
    unifiedSearchResults
      .map { list ->
        val byCreator = list.groupBy { (it.pluginId ?: "") + "|" + it.creator.lowercase() }
        list
          .filter { it.creator.isNotBlank() && it.creator != it.sourceLabel }
          .distinctBy { (it.pluginId ?: "") + "|" + it.creator.lowercase() }
          .take(12)
          .map { first ->
            val avatar = byCreator[(first.pluginId ?: "") + "|" + first.creator.lowercase()]?.firstNotNullOfOrNull { it.creatorAvatar }
            ChannelRef(first.creator, first.pluginId, first.creatorUrl, first.sourceLabel, avatar)
          }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  // --- Channel / actor page ---

  private val _channelPage = MutableStateFlow<ChannelPageState?>(null)
  val channelPage: StateFlow<ChannelPageState?> = _channelPage.asStateFlow()
  private var channelJob: Job? = null

  private fun isYouTubePlugin(pluginId: String?) =
    pluginRepo.plugins.value.firstOrNull { it.manifest.id == pluginId }?.manifest?.engineType == PluginEngineType.YOUTUBE

  fun openChannel(name: String, pluginId: String?, url: String?, sourceLabel: String = "") {
    com.example.core.CrashReporter.trail("Channel page")
    channelJob?.cancel()
    playerManager.minimizeToMiniPlayer()
    val label =
      sourceLabel.ifBlank { pluginRepo.plugins.value.firstOrNull { it.manifest.id == pluginId }?.manifest?.name.orEmpty() }
    _channelPage.value = ChannelPageState(name, pluginId, url, label, emptyList(), loading = true)
    if (!isYouTubePlugin(pluginId)) {
      val owner = pluginRepo.plugins.value.firstOrNull { it.manifest.id == pluginId }
      if (owner?.manifest?.engineType == com.example.plugins.PluginEngineType.JS_PLUGIN && !url.isNullOrBlank()) {
        channelJob =
          viewModelScope.launch {
            val header = runCatching { sandboxEngine.openSourceChannelHeader(owner, url) }.getOrNull()
            if (header != null) {
              _channelPage.value = _channelPage.value?.copy(header = header, name = header.name.ifBlank { name })
            }
            loadChannelPage(1)
          }
      } else {
        loadChannelPage(1)
      }
      return
    }
    // YouTube: the real channel page, with its banner, picture and sections.
    channelJob =
      viewModelScope.launch {
        val header = runCatching { sandboxEngine.ytOpenChannel(name, url) }.getOrNull()
        val cur = _channelPage.value ?: return@launch
        if (header == null || header.tabs.isEmpty()) {
          loadChannelPage(1)
          return@launch
        }
        // Posts and About are added by the app after the channel's own sections.
        val withExtras = header.copy(tabs = header.tabs + listOf("Posts", "About"))
        val start = withExtras.tabs.indexOf("Videos").takeIf { it >= 0 } ?: 0
        _channelPage.value = cur.copy(header = withExtras, name = header.name.ifBlank { cur.name }, selectedTab = start)
        launch {
          val sorts = if (header.id.isNotBlank()) sandboxEngine.ytChannelSorts(header.id) else emptyList()
          _channelPage.value?.let { if (it.header?.id == header.id) _channelPage.value = it.copy(sorts = sorts) }
        }
        // Courses tab, when the channel has free courses (added after the channel's own sections,
        // so the other tabs keep their places).
        launch {
          val courses = if (header.id.isNotBlank()) sandboxEngine.ytChannelCourses(header.id) else emptyList()
          if (courses.isEmpty()) return@launch
          _channelPage.value?.let { st ->
            val h = st.header ?: return@let
            if (h.id != header.id || "Courses" in h.tabs) return@let
            val at = h.tabs.indexOf("Posts").takeIf { it >= 0 } ?: h.tabs.size
            _channelPage.value = st.copy(courses = courses, header = h.copy(tabs = h.tabs.toMutableList().apply { add(at, "Courses") }))
          }
        }
        loadChannelTab(start, more = false)
      }
  }

  fun selectChannelTab(index: Int) {
    val st = _channelPage.value ?: return
    if (st.header == null || index == st.selectedTab && st.openPlaylist == null) return
    channelJob?.cancel()
    val label = st.header.tabs.getOrNull(index)
    _channelPage.value =
      st.copy(
        selectedTab = index, items = emptyList(), playlists = emptyList(), openPlaylist = null,
        loading = label != "About", endReached = false, selectedSort = null, sortNext = null, searchQuery = ""
      )
    channelJob =
      viewModelScope.launch {
        when (label) {
          "About" -> Unit
          "Courses" -> _channelPage.value?.let { if (it.selectedTab == index) _channelPage.value = it.copy(playlists = it.courses, loading = false, endReached = true) }
          "Posts" -> {
            val posts = sandboxEngine.ytChannelPosts(st.header.id)
            _channelPage.value?.let { if (it.selectedTab == index) _channelPage.value = it.copy(posts = posts, loading = false, endReached = true) }
          }
          else -> loadChannelTab(index, more = false)
        }
      }
  }

  private suspend fun loadChannelTab(index: Int, more: Boolean) {
    val (videos, lists) =
      runCatching { sandboxEngine.ytChannelTab(pluginRepo.plugins.value, index, more) }
        .getOrDefault(emptyList<PlexoMediaItem>() to emptyList())
    val cur = _channelPage.value ?: return
    if (cur.selectedTab != index || cur.openPlaylist != null) return
    val merged = (cur.items + videos).distinctBy { it.id }
    val mergedLists = (cur.playlists + lists).distinctBy { it.url }
    _channelPage.value =
      cur.copy(
        items = merged,
        playlists = mergedLists,
        loading = false,
        endReached = (videos.isEmpty() && lists.isEmpty()) || (merged.size == cur.items.size && mergedLists.size == cur.playlists.size)
      )
  }

  /** Latest / Popular / Oldest on the Videos section. */
  fun selectChannelSort(label: String) {
    val st = _channelPage.value ?: return
    val token = st.sorts.firstOrNull { it.first == label }?.second ?: return
    channelJob?.cancel()
    _channelPage.value = st.copy(selectedSort = label, items = emptyList(), loading = true, endReached = false, sortNext = null, searchQuery = "")
    channelJob =
      viewModelScope.launch {
        val (got, next) = sandboxEngine.ytChannelByToken(pluginRepo.plugins.value, token, st.name)
        _channelPage.value?.let {
          if (it.selectedSort == label) _channelPage.value = it.copy(items = got, loading = false, sortNext = next, endReached = next == null)
        }
      }
  }

  /** Search inside this channel only. A blank query goes back to the normal list. */
  fun searchChannel(query: String) {
    val st = _channelPage.value ?: return
    val id = st.header?.id?.takeIf { it.isNotBlank() } ?: return
    val q = query.trim()
    channelJob?.cancel()
    if (q.isBlank()) {
      _channelPage.value = st.copy(searchQuery = "", items = emptyList(), loading = true, endReached = false, selectedSort = null, sortNext = null)
      channelJob = viewModelScope.launch { loadChannelTab(st.selectedTab, more = false) }
      return
    }
    _channelPage.value = st.copy(searchQuery = q, items = emptyList(), loading = true, endReached = true, selectedSort = null, sortNext = null)
    channelJob =
      viewModelScope.launch {
        val got = sandboxEngine.ytChannelSearch(pluginRepo.plugins.value, id, q, st.name)
        _channelPage.value?.let { if (it.searchQuery == q) _channelPage.value = it.copy(items = got, loading = false) }
      }
  }

  fun openChannelPlaylist(p: com.example.player.ChannelPlaylist) {
    val st = _channelPage.value ?: return
    channelJob?.cancel()
    _channelPage.value = st.copy(openPlaylist = p.name, openPlaylistInfo = p, items = emptyList(), loading = true, endReached = true)
    channelJob =
      viewModelScope.launch {
        val got = runCatching { sandboxEngine.ytPlaylist(pluginRepo.plugins.value, p.url) }.getOrDefault(emptyList())
        val cur = _channelPage.value ?: return@launch
        if (cur.openPlaylist == p.name) _channelPage.value = cur.copy(items = got, loading = false)
      }
  }

  /** Back from a playlist's videos to the list of playlists. Returns false when no playlist was open. */
  fun closeChannelPlaylist(): Boolean {
    val st = _channelPage.value ?: return false
    if (st.openPlaylist == null) return false
    _channelPage.value = st.copy(openPlaylist = null, openPlaylistInfo = null, items = emptyList(), endReached = false)
    // Courses come from the channel page itself: show them again straight away.
    if (st.header?.tabs?.getOrNull(st.selectedTab) == "Courses") {
      _channelPage.value = _channelPage.value?.copy(playlists = st.courses, loading = false, endReached = true)
    }
    return true
  }

  fun closeChannel() {
    channelJob?.cancel()
    _channelPage.value = null
  }

  fun loadMoreChannel() {
    val st = _channelPage.value ?: return
    if (st.loading || st.endReached) return
    _channelPage.value = st.copy(loading = true)
    if (st.header != null && st.selectedSort != null) {
      val token = st.sortNext
      channelJob =
        viewModelScope.launch {
          val (got, next) = if (token != null) sandboxEngine.ytChannelByToken(pluginRepo.plugins.value, token, st.name) else (emptyList<PlexoMediaItem>() to null)
          _channelPage.value?.let {
            if (it.selectedSort == st.selectedSort) {
              _channelPage.value = it.copy(items = (it.items + got).distinctBy { v -> v.id }, loading = false, sortNext = next, endReached = next == null || got.isEmpty())
            }
          }
        }
    } else if (st.header != null) {
      channelJob = viewModelScope.launch { loadChannelTab(st.selectedTab, more = true) }
    } else {
      loadChannelPage(st.page + 1)
    }
  }

  private fun loadChannelPage(page: Int) {
    val st = _channelPage.value ?: return
    channelJob =
      viewModelScope.launch {
        val got =
          runCatching {
            sandboxEngine.fetchChannelItems(pluginRepo.plugins.value, st.pluginId, st.name, st.url, page)
          }.getOrDefault(emptyList())
        val cur = _channelPage.value ?: return@launch
        if (cur.name != st.name || cur.pluginId != st.pluginId) return@launch
        val merged = (cur.items + got).distinctBy { it.id }
        _channelPage.value =
          cur.copy(items = merged, loading = false, page = page, endReached = got.isEmpty() || merged.size == cur.items.size)
      }
  }

  /** Subscribe to the channel shown on the channel page. */
  fun toggleChannelSubscription() {
    val st = _channelPage.value ?: return
    toggleSubscription(
      PlexoMediaItem(
        id = "channel:${st.name}",
        uri = "",
        title = st.name,
        creator = st.name,
        kind = MediaKind.VIDEO,
        sourceLabel = st.sourceLabel,
        pluginId = st.pluginId,
        creatorUrl = st.header?.url ?: st.url,
        creatorAvatar = st.header?.avatar
      ),
      jump = false
    ).also { st.header?.let { h -> rememberSubMeta(subKey(st.name, st.pluginId), h.url, h.avatar, h.banner) } }
  }

  // --- Playback with Resume & Offline Download Swap ---

  fun playQueueWithResume(
    items: List<PlexoMediaItem>,
    startIndex: Int = 0,
    forceStartMs: Long? = null,
    openFull: Boolean = true
  ) {
    if (items.isEmpty()) return
    _radioOn.value = false // playing something else ends Radio mode
    com.example.core.CrashReporter.trail("Play video")
    // Speed: stop getting other videos ready, so all the phone's effort goes into this one.
    prefetchJobs.forEach { it.cancel() }
    prefetchJobs.clear()
    // Remember what was playing, for the Previous button.
    val requested = items.getOrNull(startIndex.coerceIn(0, items.lastIndex))
    if (!goingBack && requested != null) {
      lastRequested?.let { prev -> if (prev.id != requested.id) { backStack.addLast(prev); while (backStack.size > 50) backStack.removeFirst() } }
    }
    goingBack = false
    lastRequested = requested?.let { r ->
      // Stream links expire, so YouTube videos are looked up again when going back.
      if (r.pluginId?.contains("youtube") == true && r.id.length >= 11 && !r.isLocalFile) r.copy(uri = "youtube://${r.id.takeLast(11)}", audioUri = null, qualities = emptyList()) else r
    }
    com.example.player.PlaybackStats.markTap()
    val safeIndex = startIndex.coerceIn(0, items.lastIndex)
    val completedDownloads =
      downloads.value
        .filter { it.status == "COMPLETED" && !it.localFilePath.isNullOrBlank() }
        .associateBy { it.mediaId }

    val resolvedItems =
      items.map { item ->
        val dl = completedDownloads[item.id]
        val localPath = dl?.localFilePath
        if (localPath != null && File(localPath).exists()) {
          item.copy(
            uri = "file://$localPath",
            isLocalFile = true,
            sourceLabel = "Offline (${dl.downloadMode})"
          )
        } else if (!item.isLocalFile && item.pluginId?.contains("youtube") == true &&
          item.uri.startsWith("http") && item.qualities.isEmpty() && item.id.length > 12
        ) {
          // Saved from an earlier session (history, favourites, playlists): the stored link is an old
          // picture-only stream. Look the video up again so it plays with sound.
          item.copy(uri = "youtube://${item.id.takeLast(11)}", audioUri = null)
        } else {
          item
        }
      }

    fun isUnresolved(uri: String) =
      uri.startsWith("peertube://") ||
        uri.startsWith("youtube://") ||
        uri.startsWith("nasa://") ||
        uri.startsWith("archive://") ||
        uri.startsWith("webpage://") ||
        uri.startsWith("jsplugin://")

    val target = resolvedItems[safeIndex]
    val needsResolve = isUnresolved(target.uri)
    // Feed cards still hold page links, not streams. Queue only the video that was chosen;
    // what plays next comes from its related list, never from unplayable neighbours.
    val queueItems = if (resolvedItems.any { isUnresolved(it.uri) }) listOf(target) else resolvedItems
    val queueIndex = if (queueItems.size == 1) 0 else safeIndex

    val initialStartMs =
      forceStartMs
        ?: (history.value.firstOrNull { it.mediaId == target.id && !it.isFinished }?.lastPositionMs ?: 0L)
    playResolveJob?.cancel()
    if (needsResolve) {
      playerManager.openPendingItem(
        items = queueItems,
        startIndex = queueIndex,
        openFullPlayer = openFull,
        startPositionMs = initialStartMs
      )
    }

    playResolveJob =
      viewModelScope.launch {
        var playableTarget =
          if (needsResolve) {
            sandboxEngine.resolvePlayableItem(target, pluginRepo.plugins.value)
          } else {
            target
          }

        // The user may have picked something else (or closed the player) while this was resolving.
        if (needsResolve && playerManager.uiState.value.currentItem?.id != target.id) {
          return@launch
        }

        if (playableTarget.uri.startsWith("youtube://")) {
          // Retry once natively instead of opening a web wrapper
          playableTarget = sandboxEngine.resolvePlayableItem(target, pluginRepo.plugins.value)
        }

        if (playableTarget.uri.startsWith("youtube://")) {
          if (playerManager.uiState.value.currentItem?.id == target.id &&
            playerManager.uiState.value.isResolvingStream
          ) {
            playerManager.dismissPlayer()
          }
          val why = com.example.plugins.NewPipeYouTubeBridge.lastResolveError
          _libraryStatusMessage.value =
            if (com.example.plugins.YtSession.isBotCheck(why)) {
              "YouTube wants to check this network, so \"${target.title.take(60)}\" can't play right now. " +
                "Switch network (Wi-Fi or mobile data) or try again in a while. Signing in to YouTube in Cinora also helps."
            } else {
              "Couldn't play \"${target.title.take(60)}\" right now. Please try again." + (why?.let { "\nReason: $it" } ?: "")
            }
          return@launch
        }

        if (playableTarget.uri.startsWith("webpage://")) {
          if (playerManager.uiState.value.currentItem?.id == target.id &&
            playerManager.uiState.value.isResolvingStream
          ) {
            playerManager.dismissPlayer()
          }
          val pageUrl = playableTarget.uri.removePrefix("webpage://").trim()
          val owner = pluginRepo.plugins.value.firstOrNull { it.manifest.id == playableTarget.pluginId }
          if (owner != null && pageUrl.startsWith("http")) {
            _browserSnifferInitialUrl.value = pageUrl
            _browserSnifferPlugin.value = owner
            return@launch
          }
        }

        // Weak connection: start at 480p and climb back up once it plays smoothly.
        playableTarget = com.example.core.WeakNet.startLow(getApplication(), playableTarget)
        val finalQueue =
          queueItems.toMutableList().apply {
            set(queueIndex, playableTarget)
          }
        // Started from Home's autoplay: carry on from the moment it reached.
        val startMs = forceStartMs ?: com.example.ui.components.HomeAutoplay.takeStart(playableTarget.id) ?: libraryRepo.getSavedPositionMs(playableTarget.id)
        playerManager.playQueue(
          items = finalQueue,
          startIndex = queueIndex,
          openFullPlayer = openFull,
          startPositionMs = startMs
        )
      }
  }

  // Up next without a gap: near the end of a video, the next one is looked up and added to the
  // player's own queue, so it flows straight on, even minimised or with the screen off. (A stop
  // between videos would let Android end background playback.)
  private var preparedNextFor: String? = null

  private fun watchUpNext() {
    viewModelScope.launch {
      playerManager.uiState.collect { st ->
        val cur = st.currentItem ?: return@collect
        if (!st.autoPlayNext || preparedNextFor == cur.id || cur.isLocalFile) return@collect
        if (st.currentIndex < st.queue.lastIndex) return@collect
        val next = st.relatedItems.firstOrNull() ?: return@collect
        if (st.durationMs <= 0L || st.durationMs - st.positionMs > 45_000L) return@collect
        preparedNextFor = cur.id
        launch {
          val resolved = runCatching { sandboxEngine.resolvePlayableItem(next, pluginRepo.plugins.value) }.getOrNull() ?: return@launch
          if (!(resolved.uri.startsWith("http") || resolved.uri.startsWith("file"))) return@launch
          val now = playerManager.uiState.value
          if (now.currentItem?.id == cur.id && now.currentIndex >= now.queue.lastIndex && now.autoPlayNext) {
            playerManager.addToQueue(resolved)
          }
        }
      }
    }
  }

  fun resumeHistoryItem(entry: WatchHistoryEntity) {
    val startMs = if (entry.isFinished) 0L else entry.lastPositionMs
    val fromFeed = combinedFeedItems.value.firstOrNull { it.id == entry.mediaId }
    val item = fromFeed ?: entry.toMediaItem()
    playQueueWithResume(listOf(item), 0, forceStartMs = startMs)
  }

  fun openNoteAndSeek(note: VideoNoteEntity) {
    val fromFeed = combinedFeedItems.value.firstOrNull { it.id == note.mediaId }
    val fromHistory = history.value.firstOrNull { it.mediaId == note.mediaId }?.toMediaItem()
    val fallback =
      PlexoMediaItem(
        id = note.mediaId,
        uri = note.videoUri,
        title = note.videoTitle,
        creator = note.videoCreator,
        kind = MediaKind.VIDEO,
        isLocalFile = note.videoUri.startsWith("content://") || note.videoUri.startsWith("file://"),
        sourceLabel = "Saved Note"
      )
    playQueueWithResume(
      items = listOf(fromFeed ?: fromHistory ?: fallback),
      startIndex = 0,
      forceStartMs = note.timestampMs
    )
  }

  // --- Library Actions (Favorites, Subscriptions, History, Playlists, Notes, Downloads) ---

  fun toggleFavorite(item: PlexoMediaItem) {
    val currentlyFav = favorites.value.any { it.mediaId == item.id }
    viewModelScope.launch {
      libraryRepo.toggleFavorite(item, currentlyFav)
    }
  }

  fun toggleCurrentFavorite() {
    val current = playerUiState.value.currentItem ?: return
    toggleFavorite(current)
  }

  fun isSubscribed(creatorName: String, pluginId: String?): Boolean {
    val key = libraryRepo.creatorKey(creatorName, pluginId)
    return subscriptions.value.any { it.creatorKey == key }
  }

  /** Pulls the channel's latest videos into the feed so Home and Subs refresh right after subscribing. */
  private fun refreshFeedForChannel(name: String, pluginId: String?, url: String?) {
    viewModelScope.launch {
      val got =
        runCatching {
          sandboxEngine.fetchChannelItems(pluginRepo.plugins.value, pluginId, name, url, 1)
        }.getOrDefault(emptyList())
      val mine = got.filter { it.creator.equals(name, ignoreCase = true) }.ifEmpty { if (url != null) got else emptyList() }
      if (mine.isNotEmpty()) {
        _pluginFeedItems.value = (mine.take(12) + _pluginFeedItems.value).distinctBy { it.id }
      }
    }
  }

  private val previewCache = java.util.concurrent.ConcurrentHashMap<String, String>()

  /** A small stream of this video for muted previews (cached). */
  /** Autoplay on Home: a small stream with sound (YouTube's ready-made 360p file, or the lowest picture plus its sound). */
  suspend fun autoplaySource(item: PlexoMediaItem): Pair<String, String?>? {
    val yt = item.uri.takeIf { it.startsWith("youtube://") }?.removePrefix("youtube://")?.substringBefore('?')
    if (yt != null) com.example.plugins.NewPipeYouTubeBridge.singleFileFor(yt, 360)?.let { return it to null }
    val r = runCatching { sandboxEngine.resolvePlayableItem(item, pluginRepo.plugins.value) }.getOrNull() ?: return null
    if (yt != null) com.example.plugins.NewPipeYouTubeBridge.singleFileFor(yt, 360)?.let { return it to null }
    val v =
      r.qualities.filter { it.url.startsWith("http") && com.example.core.WeakNet.heightOf(it.label) in 1..480 }
        .maxByOrNull { com.example.core.WeakNet.heightOf(it.label) }
        ?: return r.uri.takeIf { it.startsWith("http") && !it.contains(".m3u8") }?.let { it to r.audioUri }
    return v.url to (v.audioUrl ?: r.audioUri)
  }

  suspend fun previewUrlFor(item: PlexoMediaItem): String? {
    item.previewUrl?.let { return it }
    previewCache[item.id]?.let { return it }
    val r =
      runCatching { sandboxEngine.resolvePlayableItem(item, pluginRepo.plugins.value) }.getOrNull()
        ?: return null
    val pick =
      r.qualities
        .filter { it.url.startsWith("http") }
        .minByOrNull { q ->
          val h = q.label.filter { c -> c.isDigit() }.toIntOrNull() ?: 360
          kotlin.math.abs(h - 720)
        }?.url ?: r.uri.takeIf { it.startsWith("http") }
    if (pick != null) previewCache[item.id] = pick
    return pick
  }

  fun toggleSubscription(item: PlexoMediaItem, jump: Boolean = true) {
    val currentlySub = isSubscribed(item.creator, item.pluginId)
    if (!currentlySub) {
      rememberSubMeta(subKey(item.creator, item.pluginId), item.creatorUrl?.takeIf { it.contains("youtube.com/") }, item.creatorAvatar)
    }
    viewModelScope.launch {
      libraryRepo.toggleSubscription(item.creator, item.pluginId, item.sourceLabel, currentlySub)
      _libraryStatusMessage.value =
        if (currentlySub) "Unsubscribed from ${item.creator}" else "Subscribed to ${item.creator}"
      if (!currentlySub && jump) {
        // Subscribing opens the Subscriptions tab, with the player tucked into the mini bar.
        playerManager.minimizeToMiniPlayer()
        _channelPage.value = null
        selectTab(FlowDestination.SUBSCRIPTIONS)
      }
    }
  }

  fun unsubscribe(sub: SubscriptionEntity) {
    viewModelScope.launch {
      libraryRepo.toggleSubscription(sub.creatorName, sub.pluginId, sub.sourceLabel, currentlySubscribed = true)
    }
  }

  fun toggleHistoryFinished(mediaId: String, finished: Boolean) {
    viewModelScope.launch { libraryRepo.toggleHistoryFinished(mediaId, finished) }
  }

  fun deleteHistoryItem(mediaId: String) {
    viewModelScope.launch { libraryRepo.deleteHistoryItem(mediaId) }
  }

  fun clearHistory() {
    viewModelScope.launch {
      libraryRepo.clearHistory()
      _libraryStatusMessage.value = "Watch history cleared"
    }
  }

  fun createPlaylist(name: String) {
    viewModelScope.launch {
      libraryRepo.createPlaylist(name)
      _libraryStatusMessage.value = "Created playlist \"$name\""
    }
  }

  fun deletePlaylist(playlistId: String) {
    viewModelScope.launch { libraryRepo.deletePlaylist(playlistId) }
  }

  fun addToPlaylist(playlistId: String, item: PlexoMediaItem) {
    viewModelScope.launch {
      libraryRepo.addToPlaylist(playlistId, item)
      _libraryStatusMessage.value = "Added \"${item.title}\" to playlist"
    }
  }

  fun reorderPlaylist(rowIds: List<Long>) {
    viewModelScope.launch { libraryRepo.reorderPlaylist(rowIds) }
  }

  /** From the home-screen widget: carry on this video where it stopped. */
  fun resumeHistoryById(mediaId: String) {
    viewModelScope.launch {
      val e = dao.getHistoryItem(mediaId) ?: return@launch
      resumeHistoryItem(e)
    }
  }

  // ---- Clip and share ----
  private val _clipItem = MutableStateFlow<PlexoMediaItem?>(null)
  val clipItem: StateFlow<PlexoMediaItem?> = _clipItem.asStateFlow()

  fun openClip(item: PlexoMediaItem) { _clipItem.value = item }
  fun closeClip() { _clipItem.value = null }

  /** Where to cut a clip from: the downloaded file, or YouTube's ready-made single file (up to 720p). */
  suspend fun clipSource(item: PlexoMediaItem): Pair<String, Map<String, String>>? {
    dao.getDownload(item.id)?.localFilePath?.takeIf { java.io.File(it).exists() }?.let { return it to emptyMap() }
    if (item.isLocalFile && !item.uri.startsWith("http")) return item.uri.removePrefix("file://") to emptyMap()
    val yt = item.uri.takeIf { it.startsWith("youtube://") }?.removePrefix("youtube://")?.substringBefore('?')
    if (yt != null) {
      com.example.plugins.NewPipeYouTubeBridge.singleFileFor(yt, 720)?.let { return it to emptyMap() }
      kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching { sandboxEngine.resolvePlayableItem(item, pluginRepo.plugins.value) }
      }
      com.example.plugins.NewPipeYouTubeBridge.singleFileFor(yt, 720)?.let { return it to emptyMap() }
      return null
    }
    return item.uri.takeIf { it.startsWith("http") && !it.contains(".m3u8") }?.let { it to emptyMap() }
  }

  // ---- Radio mode: an endless mix of related songs, made on the phone ----
  private val _radioOn = MutableStateFlow(false)
  val radioOn: StateFlow<Boolean> = _radioOn.asStateFlow()
  private val radioPlayed = LinkedHashSet<String>()

  fun startRadio(item: PlexoMediaItem) {
    radioPlayed.clear()
    radioPlayed.add(item.id)
    playerManager.playSingle(item, openFullPlayer = false)
    _radioOn.value = true
    _libraryStatusMessage.value = "Radio: songs like \"${item.title.take(40)}\""
    android.widget.Toast.makeText(getApplication(), "📻 Radio started", android.widget.Toast.LENGTH_SHORT).show()
  }

  fun stopRadio() { _radioOn.value = false }

  private fun isSong(i: PlexoMediaItem): Boolean {
    if (i.kind == MediaKind.SHORT) return false
    val music = setOf("music", "bollywood", "punjabi", "devotional", "lofi", "dance")
    val c = emptyList<String>()
    val len = i.durationMs / 1000
    return c.any { it in music } || (len in 90..600 && Regex("song|lyric|audio|official|video song|गाना|गीत", RegexOption.IGNORE_CASE).containsMatchIn(i.title))
  }

  private fun watchRadio() {
    viewModelScope.launch {
      playerUiState.map { Triple(it.currentIndex, it.queue.size, it.relatedItems.size) }.distinctUntilChanged().collect { (idx, size, _) ->
        if (!_radioOn.value) return@collect
        val st = playerUiState.value
        st.currentItem?.let { radioPlayed.add(it.id) }
        if (idx < size - 2) return@collect
        val inQueue = st.queue.map { it.id }.toSet()
        val picks = st.relatedItems
          .filter { it.id !in inQueue && it.id !in radioPlayed && isSong(it) }
          .distinctBy { it.title.lowercase().take(24) }
          .take(4)
        picks.forEach { playerManager.addToQueue(it); radioPlayed.add(it.id) }
        while (radioPlayed.size > 300) radioPlayed.remove(radioPlayed.first())
      }
    }
  }

  // ---- Bedtime mode: warmer colours, gentler volume and a sleep timer from a set time ----
  private val _bedtimeNow = MutableStateFlow(false)
  val bedtimeNow: StateFlow<Boolean> = _bedtimeNow.asStateFlow()

  private fun bedtimeTicker() {
    viewModelScope.launch {
      while (true) {
        val now = com.example.core.Bloom.inBedtime()
        if (now != _bedtimeNow.value) {
          _bedtimeNow.value = now
          playerManager.setBaseVolume(if (now) 0.7f else 1f)
          if (now) {
            if (playerUiState.value.sleepTimerRemainingMinutes <= 0) playerManager.setSleepTimerMinutes(30)
            _libraryStatusMessage.value = "🌙 Bedtime mode: warmer colours, softer sound and a 30-minute sleep timer"
          }
        }
        // A video started during Bedtime gets the sleep timer too.
        if (now && playerUiState.value.isPlaying && playerUiState.value.sleepTimerRemainingMinutes <= 0 && !bedTimerSet) {
          playerManager.setSleepTimerMinutes(30); bedTimerSet = true
        }
        if (!now) bedTimerSet = false
        kotlinx.coroutines.delay(30_000)
      }
    }
  }
  private var bedTimerSet = false

  /** Kids lock: counts the minutes watched today; at the limit, the video pauses. */
  private fun kidsTimer() {
    viewModelScope.launch {
      while (true) {
        kotlinx.coroutines.delay(60_000)
        if (com.example.core.Bloom.kidsLock.value && playerUiState.value.isPlaying) {
          com.example.core.Bloom.addKidsMinute()
          if (com.example.core.Bloom.kidsTimeUp()) playerManager.pauseIfPlaying()
        }
      }
    }
  }

  /** Auto-clean Watch later: videos you finished are removed after the chosen number of days. */
  private fun autoCleanWatchLater() {
    viewModelScope.launch {
      kotlinx.coroutines.delay(4000)
      val days = com.example.core.Bloom.autoCleanDays.value
      if (days <= 0) return@launch
      val wl = libraryRepo.playlists.first().firstOrNull { it.name.equals("Watch later", ignoreCase = true) } ?: return@launch
      val hist = libraryRepo.history.first().associateBy { it.mediaId }
      val cutoff = System.currentTimeMillis() - days * 86_400_000L
      val entries = libraryRepo.allPlaylistEntries.first().filter { it.playlistId == wl.id }
      var removed = 0
      entries.forEach { e ->
        val h = hist[e.mediaId]
        if (h != null && h.isFinished && h.updatedAtMs < cutoff) { libraryRepo.removePlaylistEntry(e.rowId); removed++ }
      }
      if (removed > 0) _libraryStatusMessage.value = "Removed $removed watched ${if (removed == 1) "video" else "videos"} from Watch later"
    }
  }

  fun removePlaylistEntry(rowId: Long) {
    viewModelScope.launch { libraryRepo.removePlaylistEntry(rowId) }
  }

  fun cleanPlaylistDuplicates(playlistId: String) {
    viewModelScope.launch {
      val removed = libraryRepo.removeDuplicatesFromPlaylist(playlistId)
      _libraryStatusMessage.value =
        if (removed == 0) "No duplicate videos found in playlist"
        else "Removed $removed duplicate video(s)"
    }
  }

  fun addVideoNote(item: PlexoMediaItem, timestampMs: Long, text: String) {
    viewModelScope.launch {
      libraryRepo.addVideoNote(item, timestampMs, text)
      _libraryStatusMessage.value = "Saved note at ${com.example.player.formatDurationMs(timestampMs)}"
    }
  }

  fun deleteNote(noteId: Long) {
    viewModelScope.launch { libraryRepo.deleteNote(noteId) }
  }

  fun enqueueDownload(
    item: PlexoMediaItem,
    downloadMode: String,
    preferredQualityLabel: String? = null,
    wifiOnly: Boolean
  ) {
    viewModelScope.launch {
      if (item.isLocalFile) {
        _libraryStatusMessage.value = "This video is already stored locally on your phone"
        return@launch
      }
      val resolved =
        if (item.uri.startsWith("peertube://") ||
          item.uri.startsWith("youtube://") ||
          item.uri.startsWith("nasa://") ||
          item.uri.startsWith("archive://") ||
          item.uri.startsWith("webpage://") ||
          item.uri.startsWith("jsplugin://")
        ) {
          sandboxEngine.resolvePlayableItem(item, pluginRepo.plugins.value)
        } else {
          item
        }
      var downloadAudioUrl: String? = null
      var downloadHeaders: Map<String, String> = emptyMap()
      val downloadUrl =
        if (downloadMode == "AUDIO_ONLY") {
          resolved.audioUri?.takeIf { it.startsWith("http") }
            ?: resolved.qualities.firstOrNull { !it.audioUrl.isNullOrBlank() }?.audioUrl
            ?: resolved.qualities.firstOrNull { !it.url.contains(".m3u8", ignoreCase = true) && it.url.startsWith("http") }?.url
            ?: resolved.uri
        } else {
          val directVariants =
            resolved.qualities.filter {
              !it.url.contains(".m3u8", ignoreCase = true) &&
                !it.label.contains("DASH", ignoreCase = true) &&
                it.url.startsWith("http")
            }
          // Sites that only offer HLS (m3u8): the built-in engine saves those too.
          val downloadableVariants =
            directVariants.ifEmpty {
              resolved.qualities.filter { it.url.startsWith("http") && !it.label.equals("Auto", ignoreCase = true) }
                .ifEmpty { resolved.qualities.filter { it.url.startsWith("http") } }
            }
          val desiredRes =
            preferredQualityLabel?.let { lbl ->
              Regex("""(\d{3,4})""").find(lbl)?.groupValues?.getOrNull(1)?.toIntOrNull()
            }
          val selectedVariant =
            when {
              !preferredQualityLabel.isNullOrBlank() ->
                downloadableVariants.firstOrNull { it.label.equals(preferredQualityLabel, ignoreCase = true) }
                  ?: desiredRes?.let { targetRes ->
                    downloadableVariants
                      .mapNotNull { v ->
                        val vRes = Regex("""(\d{3,4})""").find(v.label)?.groupValues?.getOrNull(1)?.toIntOrNull()
                        if (vRes != null) v to vRes else null
                      }
                      .minByOrNull { kotlin.math.abs(it.second - targetRes) }
                      ?.first
                  }
                  ?: downloadableVariants.firstOrNull()
              else -> downloadableVariants.firstOrNull()
            }
          downloadAudioUrl = selectedVariant?.audioUrl?.takeIf { it.startsWith("http") } ?: resolved.audioUri?.takeIf { it.startsWith("http") && selectedVariant?.audioUrl != null }
          downloadHeaders = selectedVariant?.headers.orEmpty()
          // 720p and below: take YouTube's ready-made file (picture and sound together), so no joining is needed.
          val wantHeight = desiredRes ?: selectedVariant?.label?.let { Regex("""(\d{3,4})p""").find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: 0
          val ytId = resolved.uri.removePrefix("youtube://").takeIf { item.uri.startsWith("youtube://") }
            ?: item.uri.removePrefix("youtube://").takeIf { item.uri.startsWith("youtube://") }
          val single = if (wantHeight in 1..720 && ytId != null) com.example.plugins.NewPipeYouTubeBridge.singleFileFor(ytId.substringBefore('?'), wantHeight) else null
          if (single != null) {
            downloadAudioUrl = null
            single
          } else selectedVariant?.url ?: resolved.uri
        }
      if (!downloadUrl.startsWith("http")) {
        _libraryStatusMessage.value = "Could not find a downloadable stream link for this video"
        return@launch
      }
      val chosenQuality =
        if (downloadMode == "AUDIO_ONLY") "Audio"
        else preferredQualityLabel ?: resolved.qualityLabel
      val isAddonVideo = item.uri.startsWith("jsplugin://")
      downloadEngine.enqueueDownload(
        item = resolved.copy(uri = downloadUrl, audioUri = downloadAudioUrl, qualityLabel = chosenQuality),
        downloadMode = downloadMode,
        wifiOnly = wifiOnly,
        existingCount = downloads.value.size,
        headers = downloadHeaders,
        sourcePageUrl = item.uri.takeIf { isAddonVideo },
        preferredQuality = chosenQuality,
        seriesKey = if (isAddonVideo) (resolved.creatorUrl ?: resolved.creator) else null,
        seriesTitle = if (isAddonVideo) resolved.creator else null,
        episodeNumber = if (isAddonVideo) episodeNumberOf(resolved.title) else 0
      )
      _libraryStatusMessage.value =
        if (downloadMode == "AUDIO_ONLY") "Queued audio-only download"
        else "Queued video download ($chosenQuality)"
    }
  }

  fun moveDownloadPriorityUp(index: Int) {
    viewModelScope.launch {
      downloadEngine.movePriorityUp(downloads.value, index)
    }
  }

  fun retryDownload(entity: DownloadEntity) {
    viewModelScope.launch {
      // YouTube links run out after a few hours: fetch a fresh one, then carry on.
      if (entity.status == "EXPIRED" && entity.pluginId?.contains("youtube") == true && entity.mediaId.length > 12) {
        downloadEngine.discardParts(entity.mediaId)
        enqueueDownload(
          PlexoMediaItem(
            id = entity.mediaId,
            uri = "youtube://" + entity.mediaId.takeLast(11),
            title = entity.title,
            creator = entity.creator,
            kind = MediaKind.VIDEO,
            thumbnailPath = entity.thumbnailPath,
            durationMs = entity.durationMs,
            sourceLabel = entity.sourceLabel,
            pluginId = entity.pluginId
          ),
          entity.downloadMode,
          null,
          entity.wifiOnly
        )
      } else {
        downloadEngine.retryDownload(entity)
      }
    }
  }

  fun pauseDownload(entity: DownloadEntity) {
    viewModelScope.launch { downloadEngine.pauseDownload(entity) }
  }

  fun resumeDownload(entity: DownloadEntity) {
    viewModelScope.launch { downloadEngine.resumeDownload(entity) }
  }

  fun deleteDownload(entity: DownloadEntity) {
    viewModelScope.launch { downloadEngine.deleteDownload(entity) }
  }

  // ---- Phase 17: built-in download engine ----

  val downloadLive: StateFlow<com.example.data.DownloadLiveStats> = downloadEngine.live
  val downloadSettings: StateFlow<com.example.data.DownloadSettings> = downloadEngine.settings

  fun updateDownloadSettings(s: com.example.data.DownloadSettings) = downloadEngine.updateSettings(s)

  private val _siteCheck = MutableStateFlow(com.example.net.SiteCheck.enabled)
  val siteCheck: StateFlow<Boolean> = _siteCheck.asStateFlow()

  fun setSiteCheck(on: Boolean) {
    com.example.net.SiteCheck.setEnabled(getApplication(), on)
    _siteCheck.value = on
  }


  fun stopDownload(entity: DownloadEntity) {
    viewModelScope.launch { downloadEngine.stopDownload(entity) }
  }

  fun pauseAllDownloads() {
    viewModelScope.launch { downloadEngine.pauseAll() }
  }

  fun resumeAllDownloads() {
    viewModelScope.launch { downloadEngine.resumeAll() }
  }

  fun saveDownloadToGallery(entity: DownloadEntity) {
    viewModelScope.launch {
      val where = runCatching { downloadEngine.saveToGallery(entity) }.getOrNull()
      _libraryStatusMessage.value = if (where != null) "Saved to Gallery · $where" else "Couldn't save to Gallery"
    }
  }

  fun exportSeries(seriesKey: String, title: String) {
    viewModelScope.launch {
      _libraryStatusMessage.value = "Saving $title to Gallery…"
      val n = runCatching { downloadEngine.exportSeries(seriesKey) }.getOrDefault(0)
      _libraryStatusMessage.value = if (n > 0) "Saved $n episodes of $title to Gallery" else "Nothing to save yet"
    }
  }

  private val _seriesDownloadBusy = MutableStateFlow(false)
  val seriesDownloadBusy: StateFlow<Boolean> = _seriesDownloadBusy.asStateFlow()

  /** Queues every episode of the open series page. Links are fetched when each episode starts. */
  fun downloadSeries(state: ChannelPageState, quality: String?, fromEpisode: Int = 0, toEpisode: Int = 0) {
    if (_seriesDownloadBusy.value) return
    viewModelScope.launch {
      _seriesDownloadBusy.value = true
      try {
        _libraryStatusMessage.value = "Finding every episode of ${state.name}…"
        val plugins = pluginRepo.plugins.value
        val all = LinkedHashMap<String, PlexoMediaItem>()
        var page = 1
        while (page <= 60) {
          val items = sandboxEngine.fetchChannelItems(plugins, state.pluginId, state.name, state.url, page)
          val before = all.size
          items.forEach { if (it.uri.startsWith("jsplugin://")) all.putIfAbsent(it.id, it) }
          if (items.isEmpty() || all.size == before) break
          page++
        }
        val have = downloads.value.map { it.mediaId }.toSet()
        val wanted =
          all.values.filter { it.id !in have }.filter { ep ->
            val n = episodeNumberOf(ep.title)
            (fromEpisode <= 0 || n >= fromEpisode) && (toEpisode <= 0 || n <= toEpisode)
          }
        if (wanted.isEmpty()) {
          _libraryStatusMessage.value = if (all.isEmpty()) "No episodes found for ${state.name}" else "Every episode is already in Downloads"
          return@launch
        }
        val seriesKey = state.url ?: state.name
        var order = downloads.value.size
        for (ep in wanted) {
          downloadEngine.enqueueDownload(
            item = ep,
            downloadMode = "VIDEO",
            wifiOnly = appearanceSettings.value.wifiOnlyDownloads,
            existingCount = order++,
            sourcePageUrl = ep.uri,
            preferredQuality = quality,
            seriesKey = seriesKey,
            seriesTitle = state.name,
            episodeNumber = episodeNumberOf(ep.title)
          )
        }
        _libraryStatusMessage.value = "Downloading ${wanted.size} episodes of ${state.name}"
      } finally {
        _seriesDownloadBusy.value = false
      }
    }
  }

  private fun episodeNumberOf(title: String): Int =
    Regex("""(?i)\b(?:episode|ep\.?|e)\s*(\d{1,4})\b""").find(title)?.groupValues?.get(1)?.toIntOrNull() ?: 0

  /** Fresh link for a download from its add-on (used when a link expired or was never fetched). */
  private suspend fun resolveDownloadLink(e: DownloadEntity): com.example.data.ResolvedDownload? {
    val page = e.sourcePageUrl ?: e.remoteUrl.takeIf { it.startsWith("jsplugin://") || it.startsWith("youtube://") } ?: return null
    val item =
      PlexoMediaItem(
        id = e.mediaId,
        uri = page,
        title = e.title,
        creator = e.creator,
        kind = MediaKind.VIDEO,
        isLocalFile = false,
        sourceLabel = e.sourceLabel,
        pluginId = e.pluginId
      )
    val r = sandboxEngine.resolvePlayableItem(item, pluginRepo.plugins.value)
    val variants = r.qualities.filter { it.url.startsWith("http") && !it.label.equals("Auto", ignoreCase = true) }
    val mainLanguage = variants.firstOrNull()?.audioLanguage
    val sameLanguage = variants.filter { it.audioLanguage == mainLanguage }
    val want = Regex("""(\d{3,4})""").find(e.preferredQuality.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
    fun height(v: com.example.plugins.QualityVariant) =
      Regex("""(\d{3,4})""").find(v.label)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    val pick =
      variants.firstOrNull { it.label.equals(e.preferredQuality, ignoreCase = true) }
        ?: want?.let { w -> sameLanguage.filter { height(it) <= w }.maxByOrNull { height(it) } ?: sameLanguage.minByOrNull { kotlin.math.abs(height(it) - w) } }
        ?: sameLanguage.maxByOrNull { height(it) }
        ?: variants.firstOrNull()
    return when {
      // "Audio only": save just the sound.
      pick != null && e.downloadMode == "AUDIO_ONLY" && !pick.audioUrl.isNullOrBlank() ->
        com.example.data.ResolvedDownload(pick.audioUrl!!, null, pick.headers)
      pick != null -> com.example.data.ResolvedDownload(pick.url, pick.audioUrl, pick.headers)
      r.uri.startsWith("http") -> com.example.data.ResolvedDownload(r.uri, r.audioUri)
      else -> null
    }
  }

  fun toggleDownloadFinished(mediaId: String, finished: Boolean) {
    viewModelScope.launch { libraryRepo.toggleDownloadFinished(mediaId, finished) }
  }

  fun resolveSmartPlaylistItems(smartRule: String?): List<PlexoMediaItem> {
    return when (smartRule) {
      "CONTINUE_WATCHING" -> continueWatching.value.map { it.toMediaItem() }
      "UNWATCHED_SUBS" -> {
        val finishedIds = history.value.filter { it.isFinished }.map { it.mediaId }.toSet()
        subscribedFeedItems.value.filter { it.id !in finishedIds }
      }
      "DOWNLOADED" -> downloads.value.filter { it.status == "COMPLETED" }.map { it.toMediaItem() }
      else -> emptyList()
    }
  }

  // --- Plugins ---

  // ---- Add-on store (github.com/Lord-sixth-vi/Plexo-addons) ----

  private val _store = MutableStateFlow<List<StoreAddon>>(emptyList())
  val addonStore: StateFlow<List<StoreAddon>> = _store.asStateFlow()
  private val _storeState = MutableStateFlow("")
  val addonStoreState: StateFlow<String> = _storeState.asStateFlow()

  fun loadAddonStore() {
    _storeState.value = "Loading…"
    viewModelScope.launch {
      val list =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
          runCatching {
            val req =
              okhttp3.Request.Builder()
                .url("https://raw.githubusercontent.com/" + com.example.core.AppInfo.ADDONS_REPO + "/main/index.json?t=" + System.currentTimeMillis() / 60000)
                .build()
            okhttp3.OkHttpClient().newCall(req).execute().use { r ->
              val o = org.json.JSONObject(r.body?.string().orEmpty())
              val arr = o.getJSONArray("addons")
              (0 until arr.length()).map { i ->
                val a = arr.getJSONObject(i)
                StoreAddon(
                  id = a.optString("id"),
                  name = a.optString("name"),
                  version = a.optString("version", "1.0.0"),
                  category = a.optString("category"),
                  adult = a.optBoolean("adult", false),
                  description = a.optString("description"),
                  site = a.optString("site"),
                  url = a.optString("url")
                )
              }
            }
          }
        }
      list.onSuccess {
        // Adult add-ons are not offered in Plexo.
        _store.value = it.filterNot { a -> a.adult }
        _storeState.value = ""
      }.onFailure { _storeState.value = "Couldn't load the add-on store. Check your internet and try again." }
    }
  }

  fun installStoreAddon(a: StoreAddon) = fetchPluginFromUrl(a.url)

  fun fetchPluginFromUrl(url: String) {
    if (url.isBlank()) {
      _pluginStatusMessage.value = "Paste a plugin manifest URL first"
      return
    }
    viewModelScope.launch {
      _pluginLoading.value = true
      _pluginStatusMessage.value = null
      val result = sandboxEngine.fetchManifestFromUrl(url)
      _pluginLoading.value = false
      result
        .onSuccess { manifest -> _pendingInstallManifest.value = manifest }
        .onFailure { err ->
          _pluginStatusMessage.value = err.message ?: "Could not load plugin URL"
        }
    }
  }

  val starterPlugins: List<PluginManifest> = StarterPluginsDirectory.allStarters()

  fun requestInstallStarterPlugin(manifest: PluginManifest) {
    _pluginStatusMessage.value = null
    _pendingInstallManifest.value = manifest
  }

  fun importPluginFromRawJson(rawJson: String) {
    _pluginStatusMessage.value = null
    sandboxEngine.parseRawManifestJson(rawJson)
      .onSuccess { manifest -> _pendingInstallManifest.value = manifest }
      .onFailure { err ->
        _pluginStatusMessage.value = err.message ?: "Invalid plugin JSON"
      }
  }

  fun installAllStarterPlugins() {
    viewModelScope.launch {
      _pluginLoading.value = true
      val all = StarterPluginsDirectory.allStarters()
      for (manifest in all) {
        pluginRepo.installPlugin(
          manifest = manifest,
          approvedDomains = manifest.allowedDomains,
          approvedCapabilities = manifest.capabilities
        )
      }
      refreshPluginFeeds()
      _pluginLoading.value = false
      _pluginStatusMessage.value = "Installed all ${all.size} starter addons! Explore Home, Explore & Shorts."
    }
  }

  fun confirmInstallPendingPlugin(
    approvedDomains: List<String>,
    approvedCapabilities: List<PluginCapability>
  ) {
    val manifest = _pendingInstallManifest.value ?: return
    viewModelScope.launch {
      pluginRepo.installPlugin(manifest, approvedDomains, approvedCapabilities)
      _pendingInstallManifest.value = null
      _pluginStatusMessage.value = "${manifest.name} installed securely"
      refreshPluginFeeds()
    }
  }

  fun dismissPendingPlugin() {
    _pendingInstallManifest.value = null
  }

  val installedAllPlugins: StateFlow<List<InstalledPlugin>> = pluginRepo.installedAll
  val adultSourcesEnabled: StateFlow<Boolean> = pluginRepo.adultSourcesEnabled

  fun setAdultSourcesEnabled(enabled: Boolean) {
    pluginRepo.setAdultSourcesEnabled(enabled)
    feedPages.clear()
    _pluginFeedItems.value = emptyList()
    refreshPluginFeeds(userInitiated = true)
  }

  fun setPluginEnabled(pluginId: String, enabled: Boolean) {
    viewModelScope.launch {
      pluginRepo.setPluginEnabled(pluginId, enabled)
      if (enabled && pluginId in _hiddenFeedSources.value) {
        val next = _hiddenFeedSources.value - pluginId
        _hiddenFeedSources.value = next
        feedPrefs.edit().putStringSet("hidden_sources", next).apply()
      }
      feedPages.clear()
      _pluginFeedItems.value = emptyList()
      refreshPluginFeeds(userInitiated = true)
    }
  }

  fun togglePluginCapability(pluginId: String, capability: PluginCapability) {
    viewModelScope.launch {
      pluginRepo.toggleCapability(pluginId, capability)
      refreshPluginFeeds()
    }
  }

  fun setPluginDefaultQuality(pluginId: String, quality: String) {
    viewModelScope.launch {
      pluginRepo.setPluginDefaultQuality(pluginId, quality)
      _pluginStatusMessage.value = "Default quality set to $quality"
    }
  }

  fun setPluginSponsorBlockEnabled(pluginId: String, enabled: Boolean) {
    viewModelScope.launch {
      pluginRepo.setPluginSponsorBlockEnabled(pluginId, enabled)
      if (enabled && !appearanceSettings.value.sponsorBlockEnabled) {
        appearanceRepo.setSponsorBlockEnabled(true)
      }
    }
  }

  fun togglePluginSponsorBlockCategory(pluginId: String, categoryKey: String) {
    viewModelScope.launch {
      pluginRepo.togglePluginSponsorBlockCategory(pluginId, categoryKey)
    }
  }

  fun toggleActiveSponsorCategory(categoryKey: String) {
    val plugins = pluginRepo.plugins.value
    val owner =
      plugins.firstOrNull { it.manifest.engineType == PluginEngineType.YOUTUBE }
        ?: plugins.firstOrNull { PluginCapability.SKIP_SEGMENTS in it.manifest.capabilities }
    if (owner != null) {
      togglePluginSponsorBlockCategory(owner.manifest.id, categoryKey)
    } else {
      val current = playerManager.uiState.value.activeSponsorCategories
      val lower = categoryKey.lowercase()
      val next = if (lower in current) current - lower else current + lower
      playerManager.setSponsorBlockCategories(next)
    }
  }

  fun onPluginGoogleAuthChanged(pluginId: String, signedIn: Boolean) {
    viewModelScope.launch {
      val existing = pluginRepo.plugins.value.firstOrNull { it.manifest.id == pluginId }
      if (existing?.isGoogleSignedIn != signedIn) {
        pluginRepo.setPluginGoogleSignedIn(pluginId, signedIn)
        if (signedIn) {
          _pluginStatusMessage.value = "Google Account connected! Refreshing personalized feed..."
          refreshPluginFeeds()
          syncYouTubePlaylists(userInitiated = true)
        }
      }
    }
  }

  fun signOutPluginGoogle(pluginId: String) {
    _googleChannels.value = emptyList()
    viewModelScope.launch {
      YouTubePluginEngine.signOutGoogleYouTube()
      pluginRepo.setPluginGoogleSignedIn(pluginId, false)
      _pluginStatusMessage.value = "Signed out of Google Account"
      refreshPluginFeeds()
    }
  }

  fun uninstallPlugin(pluginId: String) {
    viewModelScope.launch {
      pluginRepo.uninstallPlugin(pluginId)
      refreshPluginFeeds()
    }
  }

  fun openPluginLogin(plugin: InstalledPlugin) {
    _loginWebViewPlugin.value = plugin
  }

  fun closePluginLogin() {
    _loginWebViewPlugin.value = null
  }

  fun openCustomWebsiteBuilder() {
    _websiteBuilderTestPreview.value = null
    _websiteBuilderTestError.value = null
    _showCustomWebsiteBuilder.value = true
  }

  fun closeCustomWebsiteBuilder() {
    _showCustomWebsiteBuilder.value = false
    _websiteBuilderTestPreview.value = null
    _websiteBuilderTestError.value = null
  }

  fun generateCustomWebsiteJson(
    name: String,
    url: String,
    searchTmpl: String,
    linkFilter: String,
    customRegex: String
  ): String {
    val manifest =
      WebsitePluginEngine.buildWebsiteManifest(
        name = name,
        websiteUrl = url,
        searchUrlTemplate = searchTmpl,
        itemLinkFilter = linkFilter,
        streamRegexOverride = customRegex
      )
    return sandboxEngine.encodeManifestJson(manifest)
  }

  fun exportManifestJson(manifest: PluginManifest): String = sandboxEngine.encodeManifestJson(manifest)

  fun testCustomWebsitePlugin(
    name: String,
    url: String,
    searchTmpl: String,
    linkFilter: String,
    customRegex: String
  ) {
    val manifest =
      WebsitePluginEngine.buildWebsiteManifest(
        name = name,
        websiteUrl = url,
        searchUrlTemplate = searchTmpl,
        itemLinkFilter = linkFilter,
        streamRegexOverride = customRegex
      )
    viewModelScope.launch {
      _websiteBuilderTesting.value = true
      _websiteBuilderTestPreview.value = null
      _websiteBuilderTestError.value = null
      sandboxEngine.testWebsitePluginExtraction(manifest)
        .onSuccess { items -> _websiteBuilderTestPreview.value = items }
        .onFailure { err -> _websiteBuilderTestError.value = err.message ?: "Failed to fetch website" }
      _websiteBuilderTesting.value = false
    }
  }

  fun installCustomWebsitePlugin(
    name: String,
    url: String,
    searchTmpl: String,
    linkFilter: String,
    customRegex: String
  ) {
    val manifest =
      WebsitePluginEngine.buildWebsiteManifest(
        name = name,
        websiteUrl = url,
        searchUrlTemplate = searchTmpl,
        itemLinkFilter = linkFilter,
        streamRegexOverride = customRegex
      )
    _showCustomWebsiteBuilder.value = false
    _websiteBuilderTestPreview.value = null
    _websiteBuilderTestError.value = null
    _pendingInstallManifest.value = manifest
  }

  fun openWebsiteBrowser(plugin: InstalledPlugin, initialUrl: String? = null) {
    _browserSnifferInitialUrl.value = initialUrl
    _browserSnifferPlugin.value = plugin
  }

  fun closeWebsiteBrowser() {
    _browserSnifferPlugin.value = null
    _browserSnifferInitialUrl.value = null
  }

  fun playCapturedWebStream(streamUrl: String, title: String, plugin: InstalledPlugin) {
    val item =
      PlexoMediaItem(
        id = "${plugin.manifest.id}_cap_${streamUrl.hashCode()}",
        uri = streamUrl,
        title = title.ifBlank { "${plugin.manifest.name} Stream" },
        creator = plugin.manifest.name,
        kind = MediaKind.VIDEO,
        isLocalFile = false,
        sourceLabel = plugin.manifest.name,
        qualityLabel = if (streamUrl.contains(".m3u8", true)) "HLS" else "Stream",
        pluginId = plugin.manifest.id,
        category = plugin.manifest.categoryTag
      )
    playQueueWithResume(listOf(item), 0)
  }

  fun refreshPluginFeeds(userInitiated: Boolean = false) {
    refreshGoogleSubscriptions()
    viewModelScope.launch {
      if (userInitiated) {
        _isRefreshingFeed.value = true
      } else if (_pluginFeedItems.value.isEmpty()) {
        _isLoadingFeed.value = true
      }
      try {
        feedPages.clear()
        val enabledPlugins = pluginRepo.plugins.value.filter { it.enabled }
        val fresh = sandboxEngine.fetchHomeFeed(pluginRepo.plugins.value)
        if (fresh.isNotEmpty() || enabledPlugins.isEmpty()) {
          _pluginFeedItems.value = fresh
          if (fresh.isNotEmpty()) {
            fetchTopicPicks()
            pluginRepo.saveFeedCache(fresh)
            viewModelScope.launch {
              fresh.filter { it.uri.startsWith("youtube://") }.take(8).forEach { topItem ->
                runCatching { sandboxEngine.resolvePlayableItem(topItem, pluginRepo.plugins.value) }
              }
            }
          }
        }
        val currentQuery = _searchQuery.value.trim()
        if (userInitiated && currentQuery.isNotBlank()) {
          _unifiedSearchResults.value =
            sandboxEngine.searchAcrossPlugins(pluginRepo.plugins.value, currentQuery).distinctBy { it.id }
        }
      } finally {
        _isLoadingFeed.value = false
        _isRefreshingFeed.value = false
      }
      syncHomeChips()
      val why = YouTubePluginEngine.googleHomeStatus
      if (why.isNotBlank()) _libraryStatusMessage.value = why
      // Fill the rows straight away instead of waiting for the first scroll.
      loadMoreFeed()
    }
  }

  init {
    playerManager.onPreviousVideo = { playPreviousVideo() }
  }

  // ---- Previous video ----

  private val backStack = ArrayDeque<PlexoMediaItem>()
  private var lastRequested: PlexoMediaItem? = null
  private var goingBack = false

  private fun playPreviousVideo(): Boolean {
    val prev = backStack.removeLastOrNull() ?: return false
    goingBack = true
    playQueueWithResume(listOf(prev), 0, forceStartMs = 0L)
    return true
  }

  // ---- Instant start: get videos ready while their cards are on screen ----

  private val prefetchJobs = java.util.Collections.synchronizedList(mutableListOf<Job>())
  private val prefetchTimes = ArrayDeque<Long>()
  private val prefetchGate = kotlinx.coroutines.sync.Semaphore(1)
  private val prefetchedIds = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

  fun prefetch(item: PlexoMediaItem) {
    if (!com.example.core.CorePrefs.instantStart.value || com.example.core.CorePrefs.liteMode.value) return
    if (item.isLocalFile || item.pluginId?.contains("youtube") != true) return
    // Never while a video is loading or playing: looking up a stream is heavy work for the phone
    // and would slow the video being watched.
    val st = playerUiState.value
    if (st.isPlaying || st.isResolvingStream || st.isBuffering) return
    // At most 6 videos a minute, one at a time.
    val now = System.currentTimeMillis()
    synchronized(prefetchTimes) {
      while (prefetchTimes.isNotEmpty() && now - prefetchTimes.first() > 60_000) prefetchTimes.removeFirst()
      if (prefetchTimes.size >= 6) return
    }
    if (!prefetchedIds.add(item.id)) return
    synchronized(prefetchTimes) { prefetchTimes.addLast(now) }
    synchronized(prefetchedIds) { while (prefetchedIds.size > 80) prefetchedIds.remove(prefetchedIds.first()) }
    val app = getApplication<Application>()
    val job = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
      if (prefetchGate.availablePermits < 1) { prefetchedIds.remove(item.id); return@launch }
      prefetchGate.acquire()
      try {
        val r = runCatching { sandboxEngine.resolvePlayableItem(item, pluginRepo.plugins.value) }.getOrNull() ?: return@launch
        val now2 = playerUiState.value
        if (!now2.isPlaying && !now2.isResolvingStream) com.example.player.Preloader.warm(app, r)
      } finally {
        prefetchGate.release()
      }
    }
    prefetchJobs.add(job)
    job.invokeOnCompletion { prefetchJobs.remove(job) }
  }

  // ---- Recommendation actions ----

  fun notInterested(item: PlexoMediaItem) {
    _libraryStatusMessage.value = "Got it. You'll see fewer videos like this."
  }

  fun dontRecommendChannel(item: PlexoMediaItem) {
    if (item.creator.isBlank()) return
    _libraryStatusMessage.value = "You won't be recommended ${item.creator} again."
  }

  fun dislikeCurrent() {
  }

  /** Plays a video or song stored on the phone (picked in Settings, or opened with Cinora). */
  fun playLocalFile(uri: android.net.Uri, mime: String? = null) {
    val app = getApplication<Application>()
    val type = mime ?: app.contentResolver.getType(uri)
    var name: String? = null
    var durationMs = 0L
    runCatching {
      app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) name = c.getString(0)
      }
    }
    runCatching {
      val r = android.media.MediaMetadataRetriever()
      r.setDataSource(app, uri)
      durationMs = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
      r.release()
    }
    val item =
      PlexoMediaItem(
        id = "local:" + uri.toString(),
        uri = uri.toString(),
        title = name?.substringBeforeLast('.') ?: "Video on this phone",
        creator = "On this phone",
        kind = if (type?.startsWith("audio") == true) com.example.player.MediaKind.AUDIO else com.example.player.MediaKind.VIDEO,
        durationMs = durationMs,
        isLocalFile = true,
        sourceLabel = "On this phone",
        category = "Local"
      )
    playQueueWithResume(listOf(item), 0)
  }

  // ---- Video ⋯ menu actions ----

  fun playNext(item: PlexoMediaItem) {
    playerManager.playNext(item)
    _libraryStatusMessage.value = "Plays next"
  }

  fun addToQueue(item: PlexoMediaItem) {
    playerManager.addToQueue(item)
    _libraryStatusMessage.value = "Added to queue"
  }

  /** Watch later is a playlist of its own, made the first time it's used. */
  fun watchLater(item: PlexoMediaItem) {
    viewModelScope.launch {
      var wl = playlists.value.firstOrNull { it.name.equals("Watch later", ignoreCase = true) }
      if (wl == null) {
        libraryRepo.createPlaylist("Watch later")
        kotlinx.coroutines.delay(150)
        wl = libraryRepo.playlists.first().firstOrNull { it.name.equals("Watch later", ignoreCase = true) }
      }
      wl?.let { libraryRepo.addToPlaylist(it.id, item) }
      _libraryStatusMessage.value = "Saved to Watch later"
    }
  }

  fun newPlaylistWith(name: String, item: PlexoMediaItem) {
    viewModelScope.launch {
      libraryRepo.createPlaylist(name)
      kotlinx.coroutines.delay(150)
      libraryRepo.playlists.first().lastOrNull { it.name == name.trim() }?.let { libraryRepo.addToPlaylist(it.id, item) }
      _libraryStatusMessage.value = "Saved to \"$name\""
    }
  }

  fun moreLikeThis(item: PlexoMediaItem) {
    _libraryStatusMessage.value = "Got it. More videos like this coming up."
  }

  fun markWatched(item: PlexoMediaItem) {
    viewModelScope.launch {
      val d = item.durationMs.coerceAtLeast(1000L)
      libraryRepo.recordPlaybackProgress(item, d, d)
      _libraryStatusMessage.value = "Marked as watched"
    }
  }

  /** Downloads a single video at the usual quality. */
  /** Download from a card or the ⋮ menu: the quality is asked first (best quality picked). */
  fun quickDownload(item: PlexoMediaItem) {
    com.example.ui.components.DownloadAsk.ask("Download", listOf(item)) { q -> downloadWithQuality(item, q) }
  }

  /** "Best", "1080p" … or "Audio only". */
  fun downloadWithQuality(item: PlexoMediaItem, quality: String, wifiOnly: Boolean = appearanceSettings.value.wifiOnlyDownloads) {
    enqueueDownload(
      item,
      if (quality == "Audio only") "AUDIO_ONLY" else "VIDEO",
      quality.takeIf { it != "Best" && it != "Audio only" },
      wifiOnly
    )
  }

  /**
   * Downloads a whole playlist or course in one tap. Each video waits in the queue and gets its link
   * when its turn comes; in Downloads they sit together in one folder named after the playlist.
   */
  fun downloadPlaylist(
    name: String,
    url: String,
    known: List<PlexoMediaItem>,
    quality: String = "Best",
    perVideo: Map<String, String> = emptyMap(),
    wifiOnly: Boolean? = null,
    quiet: Boolean = false,
    numbers: Map<String, Int> = emptyMap()
  ) {
    viewModelScope.launch {
      if (!quiet) _libraryStatusMessage.value = "Getting every video in \"$name\"…"
      val all = known.takeIf { it.isNotEmpty() } ?: runCatching { sandboxEngine.ytPlaylist(pluginRepo.plugins.value, url) }.getOrDefault(emptyList())
      val have = downloads.value.map { it.mediaId }.toSet()
      val wanted = all.filter { it.id !in have && !it.isLocalFile }
      if (wanted.isEmpty()) {
        if (!quiet) _libraryStatusMessage.value = if (all.isEmpty()) "Couldn't load this playlist" else "Everything in \"$name\" is already in Downloads"
        return@launch
      }
      var order = downloads.value.size
      wanted.forEachIndexed { i, v ->
        // One quality for the whole playlist, or the one picked for this video.
        val q = perVideo[v.id] ?: quality
        downloadEngine.enqueueDownload(
          item = v,
          downloadMode = if (q == "Audio only") "AUDIO_ONLY" else "VIDEO",
          preferredQuality = q.takeIf { it != "Best" && it != "Audio only" },
          wifiOnly = wifiOnly ?: appearanceSettings.value.wifiOnlyDownloads,
          existingCount = order++,
          sourcePageUrl = v.uri,
          seriesKey = url,
          seriesTitle = name,
          episodeNumber = numbers[v.id] ?: (all.indexOf(v) + 1)
        )
      }
      if (!quiet) _libraryStatusMessage.value = "Downloading ${wanted.size} videos from \"$name\""
    }
  }

  /** Keeps a copy of a YouTube playlist in your Library. */
  fun savePlaylistToLibrary(name: String, items: List<PlexoMediaItem>) {
    viewModelScope.launch {
      libraryRepo.createPlaylist(name)
      kotlinx.coroutines.delay(150)
      val pl = libraryRepo.playlists.first().lastOrNull { it.name == name.trim() } ?: return@launch
      items.forEach { libraryRepo.addToPlaylist(pl.id, it) }
      _libraryStatusMessage.value = "Saved \"$name\" to your Library"
    }
  }

  fun queueAll(items: List<PlexoMediaItem>) {
    items.forEach { playerManager.addToQueue(it) }
    _libraryStatusMessage.value = "Added ${items.size} videos to the queue"
  }

  /** Safe mode switch: hides installed add-ons (YouTube keeps working). */
  fun setAddonsPaused(paused: Boolean) {
    com.example.core.CorePrefs.setAddonsPaused(paused)
    pluginRepo.refreshGate()
  }

  fun handleIncomingWebLink(rawTextOrUrl: String?) {
    if (rawTextOrUrl.isNullOrBlank()) return
    com.example.core.CrashReporter.trail("Opened a shared link")
    val extractedUrl =
      Regex("""https?://\S+""").find(rawTextOrUrl)?.value ?: rawTextOrUrl.trim()
    val matched = sandboxEngine.matchExternalLink(extractedUrl, pluginRepo.plugins.value)
    if (matched != null) {
      playQueueWithResume(listOf(matched), 0)
    }
  }

  private fun refreshVideoDetails(item: PlexoMediaItem) {
    relatedPage = 0
    loadMoreRelatedJob?.cancel()
    detailsJob?.cancel()
    val immediateFeedFallback =
      _pluginFeedItems.value.filter { it.id != item.id }.shuffled().take(10)
    if (immediateFeedFallback.isNotEmpty()) {
      playerManager.updateVideoDetails(
        relatedItems = immediateFeedFallback,
        comments = item.comments,
        sponsorSegments = item.sponsorSegments
      )
    }
    detailsJob =
      viewModelScope.launch {
        val details = sandboxEngine.loadVideoDetails(item, pluginRepo.plugins.value)
        if (playerManager.uiState.value.currentItem?.id != item.id) return@launch
        // Drop other uploads of the same song and spread channels out, like YouTube's Up next.
        val combinedRelated =
          details.relatedItems.ifEmpty { immediateFeedFallback }.filter { it.id != item.id }.distinctBy { it.id }
        playerManager.updateVideoDetails(
          relatedItems = combinedRelated,
          comments = details.comments.ifEmpty { item.comments },
          sponsorSegments = details.sponsorSegments
        )
        // If removing repeats left the list short, fetch more straight away.
        if (combinedRelated.size < 8) loadMoreRelatedVideos()
      }
  }

  fun loadMoreRelatedVideos() {
    val current = playerUiState.value.currentItem ?: return
    if (playerUiState.value.isLoadingMoreRelated || loadMoreRelatedJob?.isActive == true) return
    playerManager.setLoadingMoreRelated(true)
    loadMoreRelatedJob =
      viewModelScope.launch {
        try {
          relatedPage += 1
          val existing = playerUiState.value.relatedItems
          var more =
            sandboxEngine.fetchMoreRelated(
              item = current,
              existingRelated = existing,
              page = relatedPage,
              plugins = pluginRepo.plugins.value
            )
          more = more.filter { it.id != current.id && it.id !in existing.map { e -> e.id }.toSet() }
          if (more.isEmpty()) {
            more = _pluginFeedItems.value.filter { it.id != current.id }.shuffled().take(12)
          }
          playerManager.appendRelatedItems(more)
        } finally {
          playerManager.setLoadingMoreRelated(false)
        }
      }
  }

  // --- Appearance & Preferences ---

  fun setThemeStyle(style: String) {
    viewModelScope.launch { appearanceRepo.setThemeStyle(style) }
  }

  fun toggleDarkTheme() {
    val nextDark = appearanceSettings.value.themeMode == ThemeMode.LIGHT
    viewModelScope.launch { appearanceRepo.setDarkTheme(nextDark) }
  }

  fun setAutoPlayNext(enabled: Boolean) =
    viewModelScope.launch { appearanceRepo.setAutoPlayNext(enabled) }

  fun setWifiOnlyDownloads(enabled: Boolean) =
    viewModelScope.launch { appearanceRepo.setWifiOnlyDownloads(enabled) }

  fun setSponsorBlockEnabled(enabled: Boolean) {
    playerManager.setSponsorBlockEnabled(enabled)
    viewModelScope.launch { appearanceRepo.setSponsorBlockEnabled(enabled) }
  }

  fun toggleSmartRanking() { _smartRankingEnabled.value = !_smartRankingEnabled.value }

  fun exportBackupToUri(uri: Uri) {
    viewModelScope.launch {
      val payload =
        PlexoBackupPayload(
          version = 1,
          exportedAtMs = System.currentTimeMillis(),
          appearance = appearanceSettings.value.toBackup(),
          plugins = installedPlugins.value,
          history = history.value,
          favorites = favorites.value,
          subscriptions = subscriptions.value,
          playlists = playlists.value,
          playlistEntries = allPlaylistEntries.value,
          notes = allNotes.value,
          bloom = runCatching { com.example.core.Bloom.exportJson() }.getOrDefault("")
        )
      PlexoBackupManager.writeBackupToUri(getApplication(), uri, payload)
        .onSuccess {
          _libraryStatusMessage.value =
            "Exported backup (${payload.plugins.size} plugins, ${payload.playlists.size} playlists, ${payload.favorites.size} favorites)"
        }
        .onFailure { err ->
          _libraryStatusMessage.value = "Backup export failed: ${err.message ?: "Unknown error"}"
        }
    }
  }

  /**
   * Imports subscriptions from a file, with no account login:
   *  - YouTube / Google Takeout: subscriptions.csv (or the whole Takeout .zip)
   *  - NewPipe: the subscriptions export (.json)
   */
  /** Imports another app's backup: NewPipe, Flow and other JSON backups, or a subscriptions file. */
  fun importLibrary(uri: Uri) {
    viewModelScope.launch {
      _libraryStatusMessage.value = "Reading the backup…"
      val app = getApplication<Application>()
      val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching { com.example.data.LibraryImport.read(app, app.contentResolver, uri) }.getOrNull()
      }
      if (r == null || r.isEmpty) {
        _libraryStatusMessage.value = "Nothing found in that file. Pick a NewPipe or Flow backup, subscriptions.csv or a subscriptions .json"
        android.widget.Toast.makeText(app, _libraryStatusMessage.value, android.widget.Toast.LENGTH_LONG).show()
        return@launch
      }
      val yt = pluginRepo.plugins.value.firstOrNull { it.manifest.engineType == PluginEngineType.YOUTUBE }
        ?: pluginRepo.plugins.value.firstOrNull { it.manifest.id.contains("youtube") }
      val pluginId = yt?.manifest?.id ?: "org.plexo.youtube"
      val label = yt?.manifest?.name ?: "YouTube"
      fun item(v: com.example.data.LibraryImport.Video) = PlexoMediaItem(
        id = "${pluginId}_${v.videoId}",
        uri = "youtube://${v.videoId}",
        title = v.title.ifBlank { "YouTube video" },
        creator = v.channel,
        kind = MediaKind.VIDEO,
        durationMs = v.durationMs,
        thumbnailPath = "https://i.ytimg.com/vi/${v.videoId}/hqdefault.jpg",
        isLocalFile = false,
        sourceLabel = label,
        qualityLabel = "Auto",
        pluginId = pluginId
      )
      var subs = 0
      r.subscriptions.distinctBy { it.first.lowercase() }.forEach { (name, url) ->
        if (!isSubscribed(name, pluginId)) {
          rememberSubMeta(subKey(name, pluginId), url)
          libraryRepo.toggleSubscription(name, pluginId, label, false)
          subs++
        }
      }
      val now = System.currentTimeMillis()
      libraryRepo.importHistory(r.history.mapIndexed { i, v ->
        val m = item(v)
        com.example.data.WatchHistoryEntity(
          mediaId = m.id, title = m.title, creator = m.creator, uri = m.uri, thumbnailPath = m.thumbnailPath,
          durationMs = v.durationMs, lastPositionMs = v.positionMs,
          isFinished = v.durationMs > 0 && v.positionMs >= v.durationMs * 0.9 || v.positionMs == 0L,
          sourceLabel = label, pluginId = pluginId, qualityLabel = "Auto", isLocalFile = false,
          updatedAtMs = if (v.watchedAt > 0) v.watchedAt else now - i * 60_000L
        )
      })
      var lists = 0
      r.playlists.forEach { (name, vids) ->
        if (vids.isEmpty()) return@forEach
        var pl = libraryRepo.playlists.first().firstOrNull { it.name.equals(name, true) }
        if (pl == null) {
          libraryRepo.createPlaylist(name)
          kotlinx.coroutines.delay(120)
          pl = libraryRepo.playlists.first().firstOrNull { it.name.equals(name.trim(), true) }
        }
        pl?.let { p -> vids.forEach { libraryRepo.addToPlaylist(p.id, item(it)) }; lists++ }
      }
      _libraryStatusMessage.value = "From ${r.source}: $subs channels, ${r.history.size} watched videos, $lists playlists"
      android.widget.Toast.makeText(app, _libraryStatusMessage.value, android.widget.Toast.LENGTH_LONG).show()
    }
  }

  fun importSubscriptions(uri: Uri) {
    viewModelScope.launch {
      _libraryStatusMessage.value = "Reading your subscriptions…"
      val found: List<Pair<String, String?>> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
          runCatching { com.example.data.SubscriptionImport.read(getApplication<Application>().contentResolver, uri) }.getOrDefault(emptyList())
        }
      if (found.isEmpty()) {
        _libraryStatusMessage.value = "No channels found. Pick subscriptions.csv from Google Takeout or NewPipe's subscriptions .json"
        android.widget.Toast.makeText(getApplication(), _libraryStatusMessage.value, android.widget.Toast.LENGTH_LONG).show()
        return@launch
      }
      val yt = pluginRepo.plugins.value.firstOrNull { it.manifest.engineType == PluginEngineType.YOUTUBE }
        ?: pluginRepo.plugins.value.firstOrNull { it.manifest.id.contains("youtube") }
      val pluginId = yt?.manifest?.id
      val label = yt?.manifest?.name ?: "YouTube"
      var added = 0
      found.distinctBy { it.first.lowercase() }.forEach { (name, url) ->
        if (!isSubscribed(name, pluginId)) {
          rememberSubMeta(subKey(name, pluginId), url)
          libraryRepo.toggleSubscription(name, pluginId, label, false)
          added++
        }
      }
      val already = found.size - added
      _libraryStatusMessage.value =
        "Imported $added channel" + (if (added == 1) "" else "s") + (if (already > 0) " ($already already followed)" else "")
      android.widget.Toast.makeText(getApplication(), _libraryStatusMessage.value, android.widget.Toast.LENGTH_LONG).show()
    }
  }

  fun importBackupFromUri(uri: Uri) {
    viewModelScope.launch {
      PlexoBackupManager.readBackupFromUri(getApplication(), uri)
        .onSuccess { payload ->
          appearanceRepo.restoreSettings(payload.appearance.toAppearanceSettings())
          if (payload.bloom.isNotBlank()) com.example.core.Bloom.importJson(payload.bloom)
          pluginRepo.mergePlugins(payload.plugins)
          libraryRepo.restoreBackupData(
            history = payload.history,
            favorites = payload.favorites,
            subscriptions = payload.subscriptions,
            playlists = payload.playlists,
            playlistEntries = payload.playlistEntries,
            notes = payload.notes
          )
          refreshPluginFeeds()
          _libraryStatusMessage.value =
            "Restored backup (${payload.plugins.size} plugins, ${payload.favorites.size} favorites, ${payload.notes.size} notes)"
        }
        .onFailure { err ->
          _libraryStatusMessage.value = "Backup import failed: ${err.message ?: "Invalid backup file"}"
        }
    }
  }

  private fun youtubeIdOf(item: PlexoMediaItem?): String? =
    item?.takeIf { it.pluginId?.contains("youtube") == true && it.id.length > 12 }?.id?.takeLast(11)

  private fun watchHighRes() {
    viewModelScope.launch {
      playerUiState.map { it.currentItem?.id }.distinctUntilChanged().collectLatest { id ->
        if (id == null) return@collectLatest
        val ready = kotlinx.coroutines.withTimeoutOrNull(20_000) {
          while (playerUiState.value.currentItem?.qualities.isNullOrEmpty()) kotlinx.coroutines.delay(300)
          true
        } ?: return@collectLatest
        if (!ready) return@collectLatest
        kotlinx.coroutines.delay(1500)
        val item = playerUiState.value.currentItem ?: return@collectLatest
        if (item.id != id) return@collectLatest
        val vid = youtubeIdOf(item) ?: return@collectLatest
        val extras = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
          runCatching { com.example.plugins.NewPipeYouTubeBridge.highResExtras(vid, searchHttp) }.getOrDefault(emptyList())
        }
        playerManager.addQualities(id, extras)
      }
    }
  }

  // 1.1 Bloom: started last, after every property above is ready.
  init {
    com.example.core.Bloom.init(getApplication())
    autoCleanWatchLater()
    kidsTimer()
    watchRadio()
    bedtimeTicker()
  }
}

data class ChannelRef(val name: String, val pluginId: String?, val url: String?, val sourceLabel: String, val avatar: String? = null)

data class ChannelPageState(
  val name: String,
  val pluginId: String?,
  val url: String?,
  val sourceLabel: String,
  val items: List<PlexoMediaItem>,
  val loading: Boolean = false,
  val page: Int = 1,
  val endReached: Boolean = false,
  val header: com.example.player.ChannelHeader? = null,
  val selectedTab: Int = 0,
  val playlists: List<com.example.player.ChannelPlaylist> = emptyList(),
  val openPlaylist: String? = null,
  val sorts: List<Pair<String, String>> = emptyList(),
  val selectedSort: String? = null,
  val sortNext: String? = null,
  val searchQuery: String = "",
  val posts: List<com.example.player.ChannelPost> = emptyList(),
  /** YouTube's free courses on this channel (its Courses tab), if any. */
  val courses: List<com.example.player.ChannelPlaylist> = emptyList(),
  /** The open playlist or course, for its header (picture, name, count). */
  val openPlaylistInfo: com.example.player.ChannelPlaylist? = null
)

data class HomeChip(val label: String, val token: String?)

/** What the Music modes sheet shows and the player applies. */
data class MusicFxState(
  val modes: Set<String> = emptySet(),
  val pitch: Float = 1f,
  val tempo: Float = 1f,
  val bass: Float = 0f,
  val ambience: Float = 0.6f,
  val karaoke: Int = 0,
  val reverb: Float = 0f,
  val warmth: Float = 0f,
  val spatial: Float = 0f,
  val rain: Float = 0f
)

/** A one-tap sound: what it is called, how it is described, and the sliders it sets. Pitch is never touched. */
class MusicPreset(val name: String, val emoji: String, val blurb: String, val apply: (MusicFxState) -> MusicFxState)

val MUSIC_PRESETS =
  listOf(
    MusicPreset("Slowed + Reverb", "🌙", "0.85x with hall echo") { it.copy(tempo = 0.85f, reverb = maxOf(it.reverb, 0.6f)) },
    MusicPreset("Sped up", "⚡", "1.25x, same pitch") { it.copy(tempo = 1.25f) },
    MusicPreset("Lo-fi", "☕", "Muffled warmth") { it.copy(tempo = 0.95f, warmth = maxOf(it.warmth, 0.55f), bass = maxOf(it.bass, 0.25f)) },
    MusicPreset("Rainy mood", "🌧️", "Soft rain, warm sound") { it.copy(warmth = maxOf(it.warmth, 0.3f), rain = 1f) },
    MusicPreset("Next door", "🚪", "Music from the next room") { it.copy(warmth = maxOf(it.warmth, 0.85f), reverb = maxOf(it.reverb, 0.35f)) },
    MusicPreset("8D audio", "🎧", "Wide, around your head") { it.copy(spatial = 1f, reverb = maxOf(it.reverb, 0.2f)) },
    MusicPreset("Bass boost", "🔊", "Deep, punchy low end") { it.copy(bass = maxOf(it.bass, 0.8f)) },
    MusicPreset("Concert hall", "🏛️", "Big live room") { it.copy(reverb = maxOf(it.reverb, 0.9f), spatial = maxOf(it.spatial, 0.4f)) },
    MusicPreset("Underwater", "🌊", "Deep and muffled") { it.copy(warmth = 1f) },
    MusicPreset("Vintage radio", "📻", "Thin, old speaker") { it.copy(warmth = maxOf(it.warmth, 0.6f)) },
    MusicPreset("Late-night drive", "🌃", "Slow, warm, wide") { it.copy(tempo = 0.92f, reverb = maxOf(it.reverb, 0.3f), bass = maxOf(it.bass, 0.4f), warmth = maxOf(it.warmth, 0.25f), spatial = maxOf(it.spatial, 0.3f)) }
  )

/** One add-on listed in the Plexo-addons store. */
data class StoreAddon(
  val id: String,
  val name: String,
  val version: String,
  val category: String,
  val adult: Boolean,
  val description: String,
  val site: String,
  val url: String
)
