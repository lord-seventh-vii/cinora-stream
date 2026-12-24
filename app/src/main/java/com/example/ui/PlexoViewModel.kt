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
          // "Only my topics" with no topic yet: nothing to load.
          if (com.example.reco.Reco.onlyMineWithoutTopics()) return@launch
          // Your topics come first: their next pages. With "Only my topics", nothing else is loaded.
          if (com.example.reco.Reco.enabled.value && com.example.reco.Reco.hasInterests()) {
            val more = loadMoreTopics()
            // Topics lead; every other time the normal feed gets a page too, for a little variety.
            if (com.example.core.Bloom.onlyMyTopics.value || (more && moreTurns++ % 2 == 0)) return@launch
          }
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
            (com.example.reco.Reco.topTopics(8) + _homeChips.value.map { it.label } + defaultChips).distinct()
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
      val S = com.example.study.Series
      val seriesIds = pls.filter { it.smartRule?.startsWith("series:") == true }.mapTo(HashSet()) { it.id }
      val inSeries = entries.filter { it.playlistId in seriesIds }.mapTo(HashSet()) { it.mediaId }
      val now = System.currentTimeMillis()
      list.asSequence()
        .filter { h ->
          val d = h.durationMs
          val p = h.lastPositionMs
          !h.isFinished && d > 90_000L && h.mediaId !in hidden && h.mediaId !in inSeries &&
            !S.looksLikeSong(h.title) &&
            p < d * 0.92 &&
            // Really watched: past 10% (and 30 s), or past 2 minutes. Less than that = didn't like it.
            ((p >= d * 0.10 && p >= 30_000L) || p >= 120_000L) &&
            (now - h.updatedAtMs < 14L * 86_400_000L || S.isLecture(h.title) || S.episodeOf(h.title) != null)
        }
        .sortedByDescending { h ->
          val ageDays = (now - h.updatedAtMs) / 86_400_000.0
          val part = h.lastPositionMs.toDouble() / h.durationMs
          -ageDays + (if (part in 0.25..0.88) 1.0 else 0.0) + (if (h.durationMs >= 20 * 60_000L) 0.7 else 0.0)
        }
        .distinctBy { h -> if (S.episodeOf(h.title) != null) "show:" + S.showName(h.title).lowercase() else h.mediaId }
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
            .filterNot { com.example.reco.Reco.isBlocked(it) }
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
            .filterNot { com.example.reco.Reco.isBlocked(it) }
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

  // ---- Together mode (Phase 10) ----

  // Off until switched on in Settings → Together mode.
  private val _togetherEnabled = MutableStateFlow(com.example.core.Features.TOGETHER && feedPrefs.getBoolean("together_enabled", false))
  val togetherEnabled: StateFlow<Boolean> = _togetherEnabled.asStateFlow()

  fun setTogetherEnabled(on: Boolean) {
    _togetherEnabled.value = on
    feedPrefs.edit().putBoolean("together_enabled", on).apply()
    if (!on) together.leave()
  }

  private val _togetherName = MutableStateFlow(feedPrefs.getString("together_name", "") ?: "")
  val togetherName: StateFlow<String> = _togetherName.asStateFlow()

  fun setTogetherName(name: String) {
    val n = name.trim().take(20)
    _togetherName.value = n
    feedPrefs.edit().putString("together_name", n).apply()
    if (n.isNotBlank()) together.myName = n
  }

  private val _togetherReaction = MutableStateFlow<Pair<String, Long>?>(null)
  val togetherReaction: StateFlow<Pair<String, Long>?> = _togetherReaction.asStateFlow()

  fun clearTogetherReaction(stamp: Long) {
    if (_togetherReaction.value?.second == stamp) _togetherReaction.value = null
  }

  // While a change from the room is being applied, this phone's own player changes are not sent back.
  @Volatile private var togetherQuietUntil = 0L

  private fun youtubeIdOf(item: PlexoMediaItem?): String? =
    item?.takeIf { it.pluginId?.contains("youtube") == true && it.id.length > 12 }?.id?.takeLast(11)

  val together: com.example.together.TogetherManager =
    com.example.together.TogetherManager(
      onRemoteState = { s -> viewModelScope.launch { applyTogetherState(s) } },
      onReaction = { e -> _togetherReaction.value = e to System.nanoTime() },
      onVoice = { file, name, _ -> viewModelScope.launch { playTogetherVoice(file, name) } },
      onHeart = { name -> viewModelScope.launch { receiveHeart(name) } },
      cacheDir = { getApplication<Application>().cacheDir },
      onMovieNight = { code, at -> com.example.together.MovieNight.schedule(getApplication(), code, at) },
      currentState = {
        val st = playerUiState.value
        val vid = youtubeIdOf(st.currentItem)
        if (vid == null) null
        else
          com.example.together.TogetherState(
            videoId = vid,
            title = st.currentItem?.title.orEmpty(),
            positionMs = st.positionMs,
            playing = st.isPlaying || st.isBuffering || st.isResolvingStream,
            sentAtMs = System.currentTimeMillis()
          )
      }
    )
  val togetherRoom: StateFlow<com.example.together.TogetherRoom?> = together.room

  /** Short messages from the room shown as a toast ("💗 Ana is thinking of you"). */
  /** Ask the app to open the Together sheet (after joining from a link). */
  private val _openTogetherSheet = MutableStateFlow(0L)
  val openTogetherSheet: StateFlow<Long> = _openTogetherSheet.asStateFlow()

  private val _togetherNotice = MutableStateFlow<String?>(null)
  val togetherNotice: StateFlow<String?> = _togetherNotice.asStateFlow()
  fun clearTogetherNotice() { _togetherNotice.value = null }

  private val _togetherTalking = MutableStateFlow<String?>(null)
  /** Name of whoever's walkie-talkie clip is playing now. */
  val togetherTalking: StateFlow<String?> = _togetherTalking.asStateFlow()

  private fun tOn(key: String) = com.example.together.TogetherPrefs.isOn(key)

  private fun playTogetherVoice(file: java.io.File, name: String) {
    if (!tOn("walkie")) return
    _togetherTalking.value = name
    if (tOn("duck")) playerManager.setDuck(true)
    com.example.together.VoiceClip.play(file) {
      viewModelScope.launch {
        playerManager.setDuck(false)
        _togetherTalking.value = null
        runCatching { file.delete() }
      }
    }
  }

  private fun receiveHeart(name: String) {
    if (!tOn("thinking")) return
    _togetherNotice.value = "💗 $name is thinking of you"
    _togetherReaction.value = "💗" to System.nanoTime()
    runCatching {
      val app = getApplication<Application>()
      val v = if (android.os.Build.VERSION.SDK_INT >= 31)
        (app.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager).defaultVibrator
      else @Suppress("DEPRECATION") (app.getSystemService(android.content.Context.VIBRATOR_SERVICE) as android.os.Vibrator)
      v.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 40, 90, 60), -1))
    }
  }

  /** Walkie-talkie / voice note: start recording while the button is held. */
  fun startTogetherVoice(): Boolean = com.example.together.VoiceClip.start(getApplication())

  /** Button let go: send the clip ([walkie] = play at once for everyone). */
  fun stopTogetherVoice(walkie: Boolean) {
    val clip = com.example.together.VoiceClip.stopRecording() ?: return
    together.sendVoice(clip.first, clip.second, walkie)
  }

  fun playVoiceNote(path: String) {
    val f = java.io.File(path)
    if (!f.exists()) return
    if (tOn("duck")) playerManager.setDuck(true)
    com.example.together.VoiceClip.play(f) { viewModelScope.launch { playerManager.setDuck(false) } }
  }

  /**
   * Room extras while a room is open: Love notes pop up at their moment, the Group queue plays
   * in turn, and Watch streaks count days watched together.
   */
  private fun watchRoomExtras() {
    viewModelScope.launch {
      val shown = HashSet<String>()
      var lastQueuedFor = ""
      var watchedSec = 0
      while (true) {
        kotlinx.coroutines.delay(1000)
        val r = together.room.value ?: continue
        val st = playerUiState.value
        val vid = youtubeIdOf(st.currentItem) ?: continue
        // 💌 Love notes from the partner, at their moment.
        if (r.mode == "Couple" && tOn("lovenotes")) {
          r.loveNotes.firstOrNull { !it.mine && it.videoId == vid && it.id !in shown && kotlin.math.abs(st.positionMs - it.positionMs) < 1500 }?.let { n ->
            shown += n.id
            _togetherNotice.value = "💌 ${n.from} left a note here: ${n.text}"
            _togetherReaction.value = "💌" to System.nanoTime()
          }
        }
        // 🎶 Group queue: when a video ends, the host plays the next one for everyone.
        if (r.mode == "Friends" && tOn("groupqueue") && r.isHost && r.groupQueue.isNotEmpty() &&
          st.durationMs > 0 && st.positionMs >= st.durationMs - 1500 && lastQueuedFor != vid
        ) {
          lastQueuedFor = vid
          together.groupQueueNext()?.let { (id, title) -> playTogetherVideo(id, title) }
        }
        // 🔥 Watch streaks: five minutes watched together counts the day.
        if (r.people >= 2 && st.isPlaying) {
          watchedSec++
          if (watchedSec >= 300) { com.example.together.TogetherExtras.markToday(r.code); watchedSec = 0 }
        }
      }
    }
  }

  /** Hold to connect: both pressed until the heart filled. */
  fun holdConnected() {
    _togetherReaction.value = "💞" to System.nanoTime()
    runCatching {
      val app = getApplication<Application>()
      val v = if (android.os.Build.VERSION.SDK_INT >= 31)
        (app.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager).defaultVibrator
      else @Suppress("DEPRECATION") (app.getSystemService(android.content.Context.VIBRATOR_SERVICE) as android.os.Vibrator)
      v.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 60, 80, 60, 80, 120), -1))
    }
  }

  /** What next? vote winner, or any room video: plays it for everyone. */
  fun playTogetherVideo(videoId: String, title: String) {
    applyTogetherState(com.example.together.TogetherState(videoId, title, 0L, true, System.currentTimeMillis()))
    viewModelScope.launch {
      kotlinx.coroutines.delay(2500)
      together.sendState(force = true)
    }
  }

  /** Kid-safe filter (Family rooms): titles that look unsuitable for children. */
  fun kidSafeActive(): Boolean = together.room.value?.mode == "Family" && tOn("kidsafe")

  /**
   * What you watch teaches the recommendation engine: when one video gives way to another (or the
   * player closes), the last one is scored as finished, skipped in the first 10 s, or watched part-way.
   */
  private fun watchRecoSignals() {
    viewModelScope.launch {
      var last: PlexoMediaItem? = null
      var lastPos = 0L
      var lastDur = 0L
      playerUiState.collect { st ->
        val cur = st.currentItem
        val prev = last
        if (prev != null && prev.id != cur?.id) com.example.reco.Reco.watchEnded(prev, lastPos, lastDur)
        last = cur
        if (cur != null && st.durationMs > 0) { lastPos = st.positionMs; lastDur = st.durationMs }
        if (cur == null) { lastPos = 0L; lastDur = 0L }
      }
    }
    // New topics chosen: fetch their videos for Home.
    viewModelScope.launch {
      combine(com.example.reco.Reco.profile, com.example.core.Bloom.onlyMyTopics) { p, only -> "$only|" + p.id + p.interests.filter { it.strength > 0 }.joinToString { it.key } }
        .distinctUntilChanged().collect { fetchTopicPicks(); com.example.reco.Reco.refilter() }
    }
  }

  /** 8K and other sizes above 4K: looked up once the video has started, then added to its list. */
  private fun watchHighRes() {
    viewModelScope.launch {
      playerUiState.map { it.currentItem?.id }.distinctUntilChanged().collectLatest { id ->
        if (id == null) return@collectLatest
        // Wait for the video's own list, then give it a moment to start playing first.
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

  private fun watchTogetherExtras() {
    // Waits for everyone: tell the room when this phone is loading; pause while anyone else is.
    viewModelScope.launch {
      var lastLoading = false
      playerUiState.map { it.isBuffering || it.isResolvingStream }.distinctUntilChanged().collect { loading ->
        if (together.room.value != null && tOn("wait") && loading != lastLoading) together.sendWaiting(loading)
        lastLoading = loading
      }
    }
    viewModelScope.launch {
      var pausedForOthers = false
      together.room.map { it?.waiting ?: emptySet() }.distinctUntilChanged().collect { waiting ->
        if (!tOn("wait")) return@collect
        if (waiting.isNotEmpty() && playerUiState.value.isPlaying) {
          togetherQuietUntil = System.currentTimeMillis() + 2000L
          playerManager.pauseIfPlaying()
          pausedForOthers = true
        } else if (waiting.isEmpty() && pausedForOthers) {
          togetherQuietUntil = System.currentTimeMillis() + 2000L
          playerManager.playIfPaused()
          pausedForOthers = false
        }
      }
    }
    // Goodnight mode: the shared sleep timer.
    viewModelScope.launch {
      together.room.map { it?.sleepAtMs ?: 0L }.distinctUntilChanged().collectLatest { at ->
        if (at <= 0L) return@collectLatest
        kotlinx.coroutines.delay((at - System.currentTimeMillis()).coerceAtLeast(0L))
        if (together.room.value?.sleepAtMs == at) {
          togetherQuietUntil = System.currentTimeMillis() + 3000L
          playerManager.pauseIfPlaying()
          _togetherNotice.value = "🌙 Goodnight. The video stopped on both phones."
        }
      }
    }
    // Study room: tell everyone when the shared Pomodoro ends.
    viewModelScope.launch {
      together.room.map { (it?.pomoEndMs ?: 0L) to (it?.pomoPhase ?: "") }.distinctUntilChanged().collectLatest { (end, phase) ->
        if (end <= 0L) return@collectLatest
        kotlinx.coroutines.delay((end - System.currentTimeMillis()).coerceAtLeast(0L))
        if (together.room.value?.pomoEndMs == end) _togetherNotice.value = if (phase == "break") "☕ Break over. Back to studying." else "📚 Study time done. Take a break."
      }
    }
    // Memory lane: every video watched in a Couple room.
    viewModelScope.launch {
      playerUiState.map { it.currentItem }.distinctUntilChanged { a, b -> a?.id == b?.id }.collect { item ->
        val r = together.room.value ?: return@collect
        val vid = youtubeIdOf(item) ?: return@collect
        if (r.mode == "Couple" && tOn("memory")) com.example.together.TogetherHistory.add(vid, item?.title.orEmpty(), r.mode)
      }
    }
    // Low-data mode (Family rooms): keep videos at 480p or lower.
    viewModelScope.launch {
      playerUiState.map { (it.currentItem?.id ?: "") + "|" + it.selectedQuality + "|" + (it.currentItem?.qualities?.size ?: 0) }.distinctUntilChanged().collect {
        val r = together.room.value ?: return@collect
        if (r.mode != "Family" || !tOn("lowdata")) return@collect
        val st = playerUiState.value
        val h = Regex("""(\d{3,4})p""").find(st.selectedQuality)?.groupValues?.get(1)?.toIntOrNull() ?: return@collect
        if (h <= 480) return@collect
        val pick = st.currentItem?.qualities.orEmpty()
          .mapNotNull { q -> Regex("""(\d{3,4})p""").find(q.label)?.groupValues?.get(1)?.toIntOrNull()?.let { it to q } }
          .filter { it.first <= 480 }.maxByOrNull { it.first }?.second ?: return@collect
        playerManager.selectQuality(pick.label)
      }
    }
  }

  // ---- Telegram chat inside Together rooms ----
  val telegram = com.example.telegram.TelegramManager.also { tg ->
    tg.init(application)
    tg.onRoomMessage = { m ->
      together.addExternalChat(
        com.example.together.TogetherChat(
          from = m.senderKey,
          name = m.sender,
          text = m.text,
          mine = m.mine,
          at = m.dateMs,
          via = "telegram"
        )
      )
    }
  }
  val telegramUi: StateFlow<com.example.telegram.TgUi> = telegram.ui
  val telegramChats: StateFlow<List<com.example.telegram.TgChat>> = telegram.chats

  /** Room chat: goes to the linked Telegram chat when there is one, otherwise through Plexo. */
  fun sendTogetherChat(text: String) {
    if (text.isBlank()) return
    if (telegram.isLinked && telegram.sendText(text)) return
    together.sendChat(text)
  }

  fun sendTogetherInviteToTelegram() {
    val r = together.room.value ?: return
    telegram.sendText("🎬 Watch with me on Cinora! Open Cinora, tap Together on any video and enter the code ${r.code}")
  }

  private var lastTelegramRoom: String? = null
  private fun watchTelegramRoom() {
    viewModelScope.launch {
      together.room.collect { r ->
        val code = r?.code
        if (code != null && code != lastTelegramRoom) telegram.loadRecent()
        lastTelegramRoom = code
      }
    }
  }

  private fun applyTogetherState(s: com.example.together.TogetherState) {
    val now = System.currentTimeMillis()
    val st = playerUiState.value
    val target = s.positionMs + if (s.playing) (now - s.sentAtMs).coerceIn(0L, 8000L) else 0L
    // Kid-safe filter (Family rooms): don't play a video that looks unsuitable.
    if (kidSafeActive() && !com.example.together.KidSafe.ok(s.title)) {
      _togetherNotice.value = "The kid-safe filter skipped a video sent to the room."
      return
    }
    if (youtubeIdOf(st.currentItem) == s.videoId) together.reportSync(kotlin.math.abs(st.positionMs - target))
    if (youtubeIdOf(st.currentItem) != s.videoId) {
      val yt = pluginRepo.plugins.value.firstOrNull { it.manifest.engineType == PluginEngineType.YOUTUBE } ?: return
      togetherQuietUntil = now + 9000L
      playQueueWithResume(
        listOf(
          PlexoMediaItem(
            id = "${yt.manifest.id}_${s.videoId}",
            uri = "youtube://${s.videoId}",
            title = s.title.ifBlank { "Together video" },
            creator = "",
            kind = MediaKind.VIDEO,
            thumbnailPath = "https://i.ytimg.com/vi/${s.videoId}/hqdefault.jpg",
            sourceLabel = yt.manifest.name,
            pluginId = yt.manifest.id
          )
        ),
        0,
        forceStartMs = target
      )
    } else {
      togetherQuietUntil = now + 2500L
      if (kotlin.math.abs(st.positionMs - target) > 1500L) playerManager.seekTo(target)
      if (s.playing) playerManager.playIfPaused() else playerManager.pauseIfPlaying()
    }
  }

  // ---- Music modes (Phase 11) ----

  // The sound-effects engine sits inside the player, so the switch takes effect after the app restarts.
  private val _musicEngine = MutableStateFlow(com.example.core.Features.MUSIC_MODES && feedPrefs.getBoolean("music_fx_engine", false))
  val musicEngine: StateFlow<Boolean> = _musicEngine.asStateFlow()

  fun setMusicEngine(on: Boolean) {
    _musicEngine.value = on
    feedPrefs.edit().putBoolean("music_fx_engine", on).apply()
    _libraryStatusMessage.value = "Close Cinora fully and open it again for this to take effect."
  }

  private val _musicFx = MutableStateFlow(MusicFxState())
  val musicFx: StateFlow<MusicFxState> = _musicFx.asStateFlow()

  private fun applyMusicFx() {
    val s = _musicFx.value
    // Warmth 0..1 muffles the top end: off, then from about 16 kHz down to about 600 Hz.
    val lp = if (s.warmth > 0.01f) 16000f * Math.pow(0.04, s.warmth.toDouble()).toFloat() else 0f
    val hp = if ("Vintage radio" in s.modes) 420f else 0f
    // The phone's own effects for the sound itself, and a separate quiet track for rain and crackle.
    com.example.player.SystemSoundFx.apply(lp, hp, s.bass, s.spatial, s.reverb)
    com.example.player.SideSounds.rain = s.rain
    com.example.player.SideSounds.crackle = if ("Lo-fi" in s.modes || "Vintage radio" in s.modes) 0.8f else 0f
    com.example.player.SideSounds.volume = s.ambience
    com.example.player.SideSounds.update(playerUiState.value.isPlaying)
    playerManager.setTempoPitch(s.tempo, s.pitch)
  }

  fun toggleMusicMode(mode: String) {
    val s = _musicFx.value
    val preset = MUSIC_PRESETS.firstOrNull { it.name == mode } ?: return
    _musicFx.value =
      if (mode in s.modes) {
        // Turning a preset off puts back what it changed, then re-applies the others still on.
        val rest = s.modes - mode
        rest.fold(MusicFxState(pitch = s.pitch, karaoke = s.karaoke, ambience = s.ambience)) { acc, m ->
          MUSIC_PRESETS.first { it.name == m }.apply(acc).copy(modes = acc.modes + m)
        }
      } else {
        preset.apply(s).copy(modes = s.modes + mode)
      }
    applyMusicFx()
  }

  fun setMusicPitch(v: Float) { _musicFx.value = _musicFx.value.copy(pitch = v); applyMusicFx() }
  fun setMusicTempo(v: Float) { _musicFx.value = _musicFx.value.copy(tempo = v); applyMusicFx() }
  fun setMusicBass(v: Float) { _musicFx.value = _musicFx.value.copy(bass = v); applyMusicFx() }
  fun setMusicAmbience(v: Float) { _musicFx.value = _musicFx.value.copy(ambience = v); applyMusicFx() }
  fun setMusicKaraoke(v: Int) { _musicFx.value = _musicFx.value.copy(karaoke = v); applyMusicFx() }
  fun setMusicReverb(v: Float) { _musicFx.value = _musicFx.value.copy(reverb = v); applyMusicFx() }
  fun setMusicWarmth(v: Float) { _musicFx.value = _musicFx.value.copy(warmth = v); applyMusicFx() }
  fun setMusicSpatial(v: Float) { _musicFx.value = _musicFx.value.copy(spatial = v); applyMusicFx() }
  fun setMusicRain(v: Float) { _musicFx.value = _musicFx.value.copy(rain = v); applyMusicFx() }

  fun resetMusicFx() {
    _musicFx.value = MusicFxState()
    applyMusicFx()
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
      val fresh = got.filter { it.id !in dislikedShorts && !com.example.reco.Reco.isBlocked(it) }.distinctBy { it.id }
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
          val fresh = got.filter { it.id !in dislikedShorts && !com.example.reco.Reco.isBlocked(it) && seen.add(it.id) }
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
  val smartRankingEnabled: StateFlow<Boolean> = com.example.reco.Reco.enabled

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
    pickFits = { it.kind != com.example.player.MediaKind.SHORT && it.durationMs in minMs..maxMs && !com.example.reco.Reco.isBlocked(it) }
    val topics = com.example.reco.Reco.profile.value.interests.filter { it.strength > 0 }.sortedByDescending { it.strength }.map { it.label }
    val queries: List<String> =
      if (mood != null) {
        // A mood chip is your own request: it shows that mood even with "Only my topics" on.
        // Your topics that fit the mood go first ("punjabi" → "punjabi songs").
        val fitting = topics.filter { t -> com.example.reco.Reco.moodFits(mood, t) }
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
  fun refreshPicks() = startPicks(com.example.reco.Reco.mood.value, if (com.example.core.Bloom.tenMinutes.value) HomePicks.minutes.value else 0)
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
      var lastIds: Set<String> = emptySet()
      var lastVersion = -1
      var lastFullAt = 0L
      combine(combinedFeedItems, _topicItems, subscribedFeedItems, com.example.reco.Reco.version, com.example.reco.Reco.hideVersion) { feed, topics, subs, v, _ ->
        FeedInputs(feed, topics, subs, v)
      }.collectLatest { inp ->
        // A signed-in YouTube home feed keeps YouTube's own order; blocks still apply.
        // With your own topics (or "Only my topics"), it goes through ranking like everyone else's, so topics lead.
        if (inp.feed.firstOrNull()?.category == "For You" && !com.example.reco.Reco.hasInterests() && !com.example.reco.Reco.onlyMineWithoutTopics()) {
          _homeFeed.value = inp.feed.filterNot { com.example.reco.Reco.isBlocked(it) }.distinctBy { it.id }
          return@collectLatest
        }
        val subsNames = subscriptions.value.map { it.creatorName }.toSet()
        // New uploads from followed channels join the pool so "fresh first" can put them on top.
        val freshSubs = inp.subs.filter { com.example.reco.Reco.features(it).ageHours <= 72f }.take(20)
        val pool = (inp.feed + inp.topics + freshSubs).distinctBy { it.id }
        val ids = pool.mapTo(LinkedHashSet()) { it.id }
        val now = System.currentTimeMillis()
        // Your topics' videos arrive a few seconds after the feed. When they do and Home doesn't lead
        // with them yet, everything is ranked again so they come first (not added at the bottom).
        val topicsArrived =
          com.example.reco.Reco.hasInterests() && pool.any { it.id !in lastIds && com.example.reco.Reco.isFromTopic(it.id) } &&
            _homeFeed.value.take(12).count { com.example.reco.Reco.matchesInterest(it) } < 6
        val onlyAdded = inp.version == lastVersion && lastIds.isNotEmpty() && ids.containsAll(lastIds) && _homeFeed.value.isNotEmpty() && !topicsArrived
        _homeFeed.value =
          if (onlyAdded && now - lastFullAt > 4000) {
            val shown = _homeFeed.value.filterNot { com.example.reco.Reco.isBlocked(it) }
            com.example.reco.Reco.rankMore(shown, pool.filter { it.id !in lastIds }, subsNames)
          } else {
            lastFullAt = now
            com.example.reco.Reco.rank(pool, subsNames)
          }
        lastIds = ids
        lastVersion = inp.version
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
          if (t != discoveryNow) com.example.reco.Reco.markFromTopic(page.map { it.id }, t)
          page
        }
      }.map { it.await() }
    }

  /** Videos on your topics (up to 6, your own typed ones first) and one to discover, without holding up Home. */
  private fun fetchTopicPicks() {
    topicJob?.cancel()
    if (!com.example.reco.Reco.enabled.value) { _topicItems.value = emptyList(); _emptyTopics.value = emptyList(); return }
    topicJob = viewModelScope.launch {
      val onlyMine = com.example.core.Bloom.onlyMyTopics.value
      // With "Only my topics", every topic you chose (up to 12) is searched, not just the top 6.
      val mine = com.example.reco.Reco.topTopics(if (onlyMine) 12 else 6)
      discoveryNow = if (onlyMine) null else com.example.reco.Reco.discoveryTopic()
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
      com.example.reco.Reco.topicPool = fresh.filter { com.example.reco.Reco.isFromTopic(it.id) }
      // Only your own topics' videos are kept for next time (the discovery topic's aren't),
      // so after a restart they're still known as yours.
      val ownOnly = com.example.plugins.PluginSandboxEngine.interleaveBySource(topics.zip(groups).filter { it.first != discoveryNow }.map { it.second })
      if (ownOnly.isNotEmpty()) pluginRepo.saveTopicCache(ownOnly)
    }
  }

  /** Home reached the end: the next page of every topic. Returns true if anything new came. */
  private suspend fun loadMoreTopics(): Boolean {
    val onlyMine = com.example.core.Bloom.onlyMyTopics.value
    val topics = (com.example.reco.Reco.topTopics(if (onlyMine) 12 else 6) + listOfNotNull(discoveryNow.takeIf { !onlyMine })).distinct()
      .filter { topicPagers[it.lowercase()]?.finished != true }
    if (topics.isEmpty()) return false
    val seen = _topicItems.value.mapTo(HashSet()) { it.id }
    val fresh = com.example.plugins.PluginSandboxEngine.interleaveBySource(topicPages(topics)).filter { seen.add(it.id) }
    if (fresh.isEmpty()) return false
    _topicItems.value = _topicItems.value + fresh
    com.example.reco.Reco.topicPool = _topicItems.value.filter { com.example.reco.Reco.isFromTopic(it.id) }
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
    kotlinx.coroutines.flow.combine(_unifiedSearchResults, _searchChannelCards, com.example.reco.Reco.hideVersion) { all, cards, _ ->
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
      combine(com.example.reco.Reco.mood, HomePicks.minutes, com.example.core.Bloom.tenMinutes) { m, min, on -> m to (if (on) min else 0) }
        .distinctUntilChanged()
        .collect { (m, min) -> startPicks(m, min) }
    }
    watchTelegramRoom()
    watchUpNext()
    initStudyMode()
    com.example.together.TogetherPrefs.init(getApplication())
    com.example.together.TogetherHistory.init(getApplication())
    watchTogetherExtras()
    watchHighRes()
    watchHomeFeed()
    watchRecoSignals()
    com.example.core.Bloom.init(getApplication())
    com.example.player.Anime4K.init(getApplication())
    // Rain and crackle follow the video: they play only while it plays.
    viewModelScope.launch {
      playerUiState.map { it.isPlaying }.distinctUntilChanged().collect { com.example.player.SideSounds.update(it) }
    }
    // The old experimental sound engine is retired.
    feedPrefs.edit().putBoolean("music_fx_engine", false).apply()
    // Use the name saved earlier for Together rooms.
    _togetherName.value.takeIf { it.isNotBlank() }?.let { together.myName = it }
    // Together mode: tell the room when this phone plays, pauses, seeks or changes video.
    viewModelScope.launch {
      var lastId: String? = null
      var lastPlaying = false
      var lastPos = 0L
      var lastAt = 0L
      playerUiState.collect { st ->
        if (together.room.value == null) {
          lastAt = 0L
          return@collect
        }
        val now = System.currentTimeMillis()
        val id = st.currentItem?.id
        val playing = st.isPlaying || st.isBuffering || st.isResolvingStream
        val expected = lastPos + if (lastPlaying) (now - lastAt) else 0L
        val jumped = lastAt != 0L && id == lastId && kotlin.math.abs(st.positionMs - expected) > 3000L
        val changed = lastAt != 0L && (id != lastId || playing != lastPlaying || jumped)
        lastId = id; lastPlaying = playing; lastPos = st.positionMs; lastAt = now
        if (changed && now > togetherQuietUntil && !st.isResolvingStream) together.sendState()
      }
    }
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
        com.example.reco.Reco.markFromTopic(cachedTopics.map { it.id })
        _topicItems.value = cachedTopics
        com.example.reco.Reco.topicPool = cachedTopics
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
    // Lock other tabs while studying: Home, Shorts and Subscriptions wait for the Pomodoro block.
    if (tab in setOf(FlowDestination.HOME, FlowDestination.SHORTS, FlowDestination.SUBSCRIPTIONS) &&
      com.example.study.StudyFeatures.isOn("locktabs") && com.example.study.StudyPomodoro.studying()
    ) {
      val left = ((com.example.study.StudyPomodoro.endMs.value - System.currentTimeMillis()) / 60_000L) + 1
      _togetherNotice.value = "📚 Study block running: ${tab.label} unlocks in $left min."
      return
    }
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
      if (_searchQuery.value == query) _searchSuggestions.value = list.filter { com.example.reco.Reco.allowSuggestion(it) }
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
          val fresh = more.filter { seen.add(it.id) }.filterNot { com.example.reco.Reco.isBlocked(it) }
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
          val fresh = more.filter { seen.add(it.id) }.filterNot { com.example.reco.Reco.isBlocked(it) }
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
      loadChannelPage(1)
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
    items.getOrNull(startIndex)?.let { com.example.reco.Reco.opened(it) }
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
    if (!currentlyFav) com.example.reco.Reco.liked(item)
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
    com.example.reco.Reco.saved(item)
    viewModelScope.launch {
      libraryRepo.addToPlaylist(playlistId, item)
      _libraryStatusMessage.value = "Added \"${item.title}\" to playlist"
    }
  }

  fun reorderPlaylist(rowIds: List<Long>) {
    viewModelScope.launch { libraryRepo.reorderPlaylist(rowIds) }
  }

  // ---- Binge Buddy (Experimental Lab): a series in order, with the next episodes downloaded ----
  /** What was chosen in the "Add to Binge Buddy" dialog. [mode]: next · around · start · new. */
  data class BingePlan(val download: Boolean, val mode: String, val n: Int, val quality: String, val wifiOnly: Boolean)

  /** The Binge Buddy dialog on screen: choose · notSeries · unsure · confirm. */
  data class BingeAsk(
    val item: PlexoMediaItem,
    val stage: String,
    val offer: Boolean = false,
    val show: String = "",
    val candidates: List<PlexoMediaItem> = emptyList(),
    val found: List<PlexoMediaItem> = emptyList(),
    val plan: BingePlan? = null,
    val seriesId: String? = null,
    val toDownload: List<PlexoMediaItem> = emptyList()
  )
  private val _bingeAsk = MutableStateFlow<BingeAsk?>(null)
  val bingeAsk: StateFlow<BingeAsk?> = _bingeAsk.asStateFlow()
  private val _bingeBusy = MutableStateFlow(false)
  val bingeBusy: StateFlow<Boolean> = _bingeBusy.asStateFlow()
  private var bingePaused = false

  /** "Skip the intro in this series automatically?" */
  data class IntroOffer(val seriesId: String, val name: String, val from: Long, val to: Long)
  private val _introOffer = MutableStateFlow<IntroOffer?>(null)
  val introOffer: StateFlow<IntroOffer?> = _introOffer.asStateFlow()
  private val introSkipped = HashSet<String>()
  private val introSeekIds = HashMap<String, String>()
  @Volatile private var autoSeeking = false

  private fun isSeriesPlaylist(p: com.example.data.PlaylistEntity) = p.smartRule?.startsWith("series:") == true

  private fun seriesEntries(id: String) =
    allPlaylistEntries.value.filter { it.playlistId == id }.sortedWith(compareBy({ it.sortOrder }, { it.rowId }))

  private fun seriesOf(mediaId: String): com.example.data.PlaylistEntity? {
    val ids = allPlaylistEntries.value.filter { it.mediaId == mediaId }.mapTo(HashSet()) { it.playlistId }
    if (ids.isEmpty()) return null
    return playlists.value.firstOrNull { isSeriesPlaylist(it) && it.id in ids }
  }

  private fun watchedIds() = history.value.filter { it.isFinished }.mapTo(HashSet()) { it.mediaId }
  private fun downloadedOrQueued() = downloads.value.mapTo(HashSet()) { it.mediaId }
  private fun bingeToast(text: String) = android.widget.Toast.makeText(getApplication(), text, android.widget.Toast.LENGTH_LONG).show()
  private fun titleCase(s: String) = s.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

  /** The "Binge Buddy" button under the video: pause and ask. */
  fun addToBinge(item: PlexoMediaItem) {
    if (item.isLocalFile) return
    bingePaused = playerUiState.value.isPlaying
    playerManager.pauseIfPlaying()
    _bingeAsk.value = BingeAsk(item, "choose", show = com.example.study.Series.showName(item.title))
  }

  private fun resumeAfterBinge() {
    if (bingePaused) { bingePaused = false; playerManager.playIfPaused() }
  }

  fun bingeDismiss() {
    val a = _bingeAsk.value
    _bingeAsk.value = null
    if (a?.offer == true) com.example.core.Bloom.setBingeOffered(a.item.creator + "|" + a.show)
    resumeAfterBinge()
  }

  fun bingeNeverChannel() {
    _bingeAsk.value?.let { com.example.core.Bloom.setBingeNever(it.item.creator) }
    _bingeAsk.value = null
    resumeAfterBinge()
  }

  /** Watches what plays: offers Binge Buddy after an episode, keeps the next ones downloaded, skips intros. */
  private fun watchBinge() {
    com.example.core.BingeBuddy.init(getApplication())
    com.example.player.PlayerControllerManager.offlineCopy = { id ->
      if (!com.example.core.BingeBuddy.offlineSwitch.value) null
      else downloads.value.firstOrNull { it.mediaId == id && it.status == "COMPLETED" }?.localFilePath
    }
    com.example.player.PlayerControllerManager.onUserSeek = { id, from, to -> if (!autoSeeking) onBingeSeek(id, from, to) }
    watchBingeHome()
    viewModelScope.launch {
      var last: PlexoMediaItem? = null
      var lastPos = 0L
      var lastDur = 0L
      var intro: com.example.core.BingeBuddy.SeriesCfg? = null
      playerUiState.collect { st ->
        val cur = st.currentItem
        if (cur?.id != last?.id) {
          val ended = last
          if (ended != null && lastDur > 60_000 && lastPos >= lastDur * 0.8) {
            if (seriesOf(ended.id) != null) bingeAfterEpisode(ended) else maybeOfferSeries(ended)
          }
          if (ended != null) com.example.ui.ContinueWidget.refresh(getApplication())
          last = cur
          intro = cur?.let { c -> seriesOf(c.id)?.let { com.example.core.BingeBuddy.cfg(it.id) } }?.takeIf { it.introAuto && it.introTo > 0 }
        }
        if (cur != null && st.durationMs > 0) { lastPos = st.positionMs; lastDur = st.durationMs }
        // Skip intro: at the series' usual intro, jump to where it ends.
        val i = intro
        if (cur != null && i != null && com.example.core.BingeBuddy.skipIntro.value && cur.id !in introSkipped &&
          st.positionMs in i.introFrom..(i.introTo - 5_000)
        ) {
          introSkipped += cur.id
          autoSeeking = true
          playerManager.seekTo(i.introTo)
          autoSeeking = false
          android.widget.Toast.makeText(getApplication(), "Skipped intro", android.widget.Toast.LENGTH_SHORT).show()
        }
      }
    }
  }

  private suspend fun maybeOfferSeries(item: PlexoMediaItem) {
    if (!com.example.core.Bloom.bingeBuddy.value || com.example.core.Bloom.incognito.value || item.isLocalFile) return
    if (com.example.study.Series.episodeOf(item.title) == null) return
    if (item.creator.isBlank() || com.example.core.Bloom.bingeNever(item.creator)) return
    val show = com.example.study.Series.showName(item.title)
    if (com.example.core.Bloom.bingeOffered(item.creator + "|" + show)) return
    if (_bingeAsk.value != null) return
    _bingeAsk.value = BingeAsk(item, "choose", offer = true, show = show)
  }

  /** The user seeked forward near the start of an episode: maybe the intro. Twice the same way → offer to skip it. */
  private fun onBingeSeek(id: String, from: Long, to: Long) {
    if (!com.example.core.BingeBuddy.skipIntro.value) return
    if (from > 5 * 60_000L || (to - from) !in 20_000L..180_000L) return
    val pl = seriesOf(id) ?: return
    val c = com.example.core.BingeBuddy.cfg(pl.id)
    if (c.introAuto || c.introAsked) return
    // Only one skip per episode counts.
    if (introSeekIds[pl.id] == id) return
    introSeekIds[pl.id] = id
    val skips = (c.skips + to).takeLast(4)
    com.example.core.BingeBuddy.saveCfg(pl.id, c.copy(skips = skips))
    if (skips.size >= 2 && kotlin.math.abs(skips[skips.size - 1] - skips[skips.size - 2]) <= 10_000L) {
      _introOffer.value = IntroOffer(pl.id, pl.name, (from - 2_000L).coerceAtLeast(0L), (skips[skips.size - 1] + skips[skips.size - 2]) / 2)
    }
  }

  fun introAnswer(yes: Boolean) {
    val o = _introOffer.value ?: return
    _introOffer.value = null
    com.example.core.BingeBuddy.updateCfg(o.seriesId) { it.copy(introAsked = true, introAuto = yes, introFrom = o.from, introTo = o.to) }
    if (yes) bingeToast("Intro of \"${o.name}\" will be skipped from now on")
  }

  /** Save, or Save and download: finds every episode in the background while the video plays. */
  fun bingeStart(plan: BingePlan, nameOverride: String? = null) {
    val ask = _bingeAsk.value ?: return
    val item = ask.item
    _bingeAsk.value = null
    if (ask.offer) com.example.core.Bloom.setBingeOffered(item.creator + "|" + ask.show)
    resumeAfterBinge()
    viewModelScope.launch {
      _bingeBusy.value = true
      bingeToast(if (nameOverride != null) "Binge Buddy is searching for \"$nameOverride\"…" else "Binge Buddy is finding every episode…")
      val r = try { bingeFind(item, nameOverride) } finally { _bingeBusy.value = false }
      when {
        r.episodes.size <= 1 && r.unsure.isEmpty() -> _bingeAsk.value = BingeAsk(item, "notSeries", show = r.show, plan = plan)
        r.episodes.size <= 1 -> _bingeAsk.value = BingeAsk(item, "unsure", show = r.show, plan = plan, candidates = r.unsure, found = r.episodes)
        else -> {
          val id = bingeSave(item, r.show, r.episodes, plan, r.lecture)
          if (r.unsure.isNotEmpty()) _bingeAsk.value = BingeAsk(item, "unsure", show = r.show, plan = plan, candidates = r.unsure, found = r.episodes, seriesId = id)
          else bingeDownloadPlan(id, titleCase(r.show), item, plan)
        }
      }
    }
  }

  /** Picked from the "Are these episodes?" list. */
  fun bingeUnsureDone(selected: List<PlexoMediaItem>) {
    val a = _bingeAsk.value ?: return
    _bingeAsk.value = null
    val plan = a.plan ?: return
    viewModelScope.launch {
      val id = a.seriesId
      if (id == null) {
        val eps = sortEpisodes(a.found + selected)
        if (eps.size <= 1) {
          bingeToast("Nothing saved. Only this video was found")
          return@launch
        }
        val sid = bingeSave(a.item, a.show, eps, plan, com.example.study.Series.isLecture(a.item.title))
        bingeDownloadPlan(sid, titleCase(a.show), a.item, plan)
      } else {
        selected.forEach { libraryRepo.addToPlaylist(id, it) }
        kotlinx.coroutines.delay(300)
        sortSeries(id)
        if (selected.isNotEmpty()) bingeToast("Added ${selected.size} more episode" + if (selected.size == 1) "" else "s")
        bingeDownloadPlan(id, titleCase(a.show), a.item, plan)
      }
    }
  }

  /** Not a series: just download this video. */
  fun bingeDownloadOne() {
    val a = _bingeAsk.value ?: return
    _bingeAsk.value = null
    downloadWithQuality(a.item, a.plan?.quality ?: "Best")
    bingeToast("Downloading this video")
  }

  /** Not a series: follow the channel, its new uploads download by themselves (Smart downloads). */
  fun bingeFollowChannel() {
    val a = _bingeAsk.value ?: return
    _bingeAsk.value = null
    val subscribed = subscriptions.value.any { it.creatorName.equals(a.item.creator, true) }
    if (!subscribed) toggleSubscription(a.item)
    val app = getApplication<android.app.Application>()
    com.example.data.SmartDownloads.init(app)
    com.example.data.SmartDownloads.update(app, com.example.data.SmartDownloads.settings.value.copy(enabled = true))
    com.example.data.SmartDownloadJob.schedule(app)
    bingeToast("Following ${a.item.creator}. New videos download by themselves")
  }

  /** "It is a series": search with the name the user typed. */
  fun bingeSearchAs(name: String) {
    val a = _bingeAsk.value ?: return
    val plan = a.plan ?: BingePlan(false, "next", 1, "Best", false)
    _bingeAsk.value = a.copy(stage = "choose")
    bingeStart(plan, name.trim())
  }

  fun bingeConfirmDownload() {
    val a = _bingeAsk.value ?: return
    _bingeAsk.value = null
    val plan = a.plan ?: return
    bingeEnqueue(a.seriesId ?: return, titleCase(a.show), a.toDownload, plan.quality, plan.wifiOnly)
  }

  data class BingeFound(val episodes: List<PlexoMediaItem>, val unsure: List<PlexoMediaItem>, val show: String, val lecture: Boolean)

  private fun sortEpisodes(list: List<PlexoMediaItem>): List<PlexoMediaItem> {
    val all = list.distinctBy { it.id }
    val numbered = all.filter { com.example.study.Series.episodeOf(it.title) != null }
    if (numbered.size < 2 || numbered.size < all.size * 0.7) return all
    val eps = numbered.associateWith { com.example.study.Series.episodeOf(it.title)!! }
    // Numbers that carry on across seasons (#25 starts Season 2): order by number alone.
    val bySeason = eps.values.groupBy { it.season }
    val continuous = bySeason.size > 1 && bySeason.entries.sortedBy { it.key }.zipWithNext()
      .all { (x, y) -> x.value.maxOf { it.number } < y.value.minOf { it.number } }
    val noSeasonWords = bySeason.size == 1
    return if (continuous || noSeasonWords) numbered.sortedBy { eps[it]!!.number }.distinctBy { eps[it]!!.number }
    else numbered.sortedWith(compareBy({ eps[it]!!.season }, { eps[it]!!.number })).distinctBy { eps[it] }
  }

  private suspend fun sortSeries(id: String) {
    val entries = dao.getPlaylistEntries(id).sortedWith(compareBy({ it.sortOrder }, { it.rowId }))
    val numbered = entries.filter { com.example.study.Series.episodeOf(it.title) != null }
      .sortedWith(compareBy({ com.example.study.Series.episodeOf(it.title)?.season ?: 1 }, { com.example.study.Series.episodeOf(it.title)?.number ?: 0 }))
    val ordered = numbered + entries.filter { com.example.study.Series.episodeOf(it.title) == null }
    ordered.forEachIndexed { i, e -> if (e.sortOrder != i) dao.setPlaylistEntryOrder(e.rowId, i) }
  }

  /**
   * Finds a series' episodes, most trusted first: the uploader's own playlist, then the same channel,
   * then (asked first) missing episodes from other channels in the same language.
   */
  private suspend fun bingeFind(seed: PlexoMediaItem, nameOverride: String?, rejected: Set<String> = emptySet(), rejectedChannels: Set<String> = emptySet()): BingeFound {
    val BB = com.example.core.BingeBuddy
    val S = com.example.study.Series
    val plugins = pluginRepo.plugins.value
    val show = nameOverride?.takeIf { it.isNotBlank() } ?: S.showName(seed.title)
    val override = nameOverride?.takeIf { it.isNotBlank() }
    val hasNumber = S.episodeOf(seed.title) != null
    fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    fun sameChannel(it: PlexoMediaItem) = norm(it.creator) == norm(seed.creator)
    fun ok(it: PlexoMediaItem) = it.id !in rejected && norm(it.creator) !in rejectedChannels.map { c -> norm(c) }
    val found = LinkedHashMap<String, PlexoMediaItem>()
    found[seed.id] = seed
    // A song or music video with no episode number is never a series.
    if (override == null && !hasNumber && S.looksLikeSong(seed.title)) return BingeFound(listOf(seed), emptyList(), show, false)
    val showWords = S.words(show)
    fun nameFits(title: String): Boolean {
      val w = S.words(title)
      if (showWords.isEmpty() || w.isEmpty()) return false
      return showWords.count { it in w }.toFloat() / showWords.size >= 0.6f
    }
    /** A playlist is a series only when most videos are numbered episodes (or its name says so), never songs. */
    fun isSeriesList(name: String, items: List<PlexoMediaItem>): Boolean {
      if (items.size < 2) return false
      val numbered = items.count { S.episodeOf(it.title) != null }
      val songs = items.count { S.looksLikeSong(it.title) && S.episodeOf(it.title) == null }
      if (songs * 2 >= items.size) return false
      return numbered * 2 >= items.size || Regex("""(?i)\b(season|episodes?|series|anime|course|lectures?)\b""").containsMatchIn(name)
    }
    // 1. The uploader's own playlists (Season 1, Season 2…): the most complete list.
    var fromPlaylist = false
    val channelLists = runCatching { sandboxEngine.ytChannelPlaylists(seed.creator, seed.creatorUrl) }.getOrDefault(emptyList())
    val searchedLists = runCatching { sandboxEngine.ytPlaylistSearch("$show ${seed.creator}") }.getOrDefault(emptyList())
      .filter { norm(it.channel) == norm(seed.creator) }
    val candidates = (channelLists + searchedLists).distinctBy { it.url }
      .filter { nameFits(it.name) || override != null && S.words(it.name).containsAll(S.words(override)) }
      .take(6)
    for (pl in candidates) {
      val items = runCatching { sandboxEngine.ytPlaylist(plugins, pl.url) }.getOrDefault(emptyList())
      if (!isSeriesList(pl.name, items)) continue
      val good = items.filter { ok(it) && (it.id.takeLast(11) == seed.id.takeLast(11) || BB.accept(seed, it, override, needNumber = false)) }
      if (good.size >= 2) {
        good.forEach { if (it.id.takeLast(11) != seed.id.takeLast(11)) found.putIfAbsent(it.id, it) }
        fromPlaylist = true
      }
    }
    // 2. The same channel's uploads (only for numbered episodes, or a name the user typed).
    if (hasNumber || override != null) {
      val queries = listOf("$show ${seed.creator}", "$show episode", show).distinct()
      for (q in queries) {
        val pager = com.example.plugins.NewPipeYouTubeBridge.SearchPager(q)
        for (round in 0 until 3) {
          val page = runCatching { sandboxEngine.ytPagerNext(plugins, pager) }.getOrDefault(emptyList())
          page.filter { ok(it) && (sameChannel(it) || override != null) && BB.accept(seed, it, override, needNumber = true) }
            .forEach { found.putIfAbsent(it.id, it) }
          if (page.isEmpty() || pager.finished) break
        }
      }
    }
    fun missingOf(list: List<PlexoMediaItem>): List<com.example.study.Series.Ep> {
      val eps = list.mapNotNull { S.episodeOf(it.title) }
      val bySeason = eps.groupBy { it.season }
      // Numbers that carry on across seasons (#25 starts Season 2): one range for all.
      val continuous = bySeason.size > 1 && bySeason.entries.sortedBy { it.key }.zipWithNext().all { (a, b) -> (a.value.maxOf { it.number }) < (b.value.minOf { it.number }) }
      return if (continuous) {
        val have = eps.map { it.number }.toSet()
        val lo = 1
        val hi = have.maxOrNull() ?: 0
        if (hi > 300) emptyList() else (lo..hi).filter { it !in have }.map { n ->
          val s = bySeason.entries.sortedBy { it.key }.lastOrNull { e -> e.value.minOf { it.number } <= n }?.key ?: 1
          com.example.study.Series.Ep(s, n)
        }
      } else bySeason.flatMap { (s, l) ->
        val have = l.map { it.number }.toSet()
        val hi = have.maxOrNull() ?: 0
        if (hi > 300) emptyList() else (1..hi).filter { it !in have }.map { com.example.study.Series.Ep(s, it) }
      }
    }
    // 3. Gaps: look for each missing number on the same channel first.
    if (hasNumber || fromPlaylist) {
      val gaps = missingOf(found.values.toList()).take(15)
      for (m in gaps) {
        val q = "$show ${if (m.season > 1) "season ${m.season} " else ""}episode ${m.number} ${seed.creator}"
        val page = runCatching { sandboxEngine.ytPagerNext(plugins, com.example.plugins.NewPipeYouTubeBridge.SearchPager(q)) }.getOrDefault(emptyList())
        page.firstOrNull { ok(it) && sameChannel(it) && S.episodeOf(it.title)?.number == m.number && BB.accept(seed, it, override) }
          ?.let { found.putIfAbsent(it.id, it) }
      }
    }
    var episodes = sortEpisodes(found.values.toList())
    val unsure = ArrayList<PlexoMediaItem>()
    // Only one or two matches, with no playlist to confirm them: the user picks.
    if (!fromPlaylist && override == null && episodes.size in 2..3) {
      unsure += episodes.filter { it.id != seed.id }
      episodes = listOf(seed)
    }
    // 4. Still missing: other channels, same show, language and number (always asked first).
    if ((hasNumber || fromPlaylist) && BB.otherChannels.value && episodes.size >= 2) {
      for (m in missingOf(episodes).take(5)) {
        val q = if (m.season > 1) "$show season ${m.season} episode ${m.number}" else "$show episode ${m.number}"
        val page = runCatching { sandboxEngine.ytPagerNext(plugins, com.example.plugins.NewPipeYouTubeBridge.SearchPager(q)) }.getOrDefault(emptyList())
        page.firstOrNull { ok(it) && !sameChannel(it) && S.episodeOf(it.title)?.number == m.number && BB.accept(seed, it, override) }?.let { unsure += it }
      }
    }
    return BingeFound(episodes, unsure.distinctBy { it.id }, show, S.isLecture(seed.title))
  }

  /** Saves the series in the Library (or adds to the one already there). */
  private suspend fun bingeSave(seed: PlexoMediaItem, show: String, eps: List<PlexoMediaItem>, plan: BingePlan, lecture: Boolean): String {
    val name = titleCase(show)
    val existing = playlists.value.firstOrNull { isSeriesPlaylist(it) && it.name.equals(name, true) && it.smartRule?.endsWith(":" + seed.creator) == true }
    val id = existing?.id ?: "series_${java.util.UUID.randomUUID()}"
    if (existing == null) {
      dao.insertPlaylist(
        com.example.data.PlaylistEntity(id = id, name = name, isSmart = false, smartRule = "series:${if (lecture) "lecture" else "show"}:${seed.creator}")
      )
    }
    val have = dao.getPlaylistEntries(id).map { it.mediaId }.toSet()
    val c = com.example.core.BingeBuddy.cfg(id)
    eps.filter { it.id !in have && it.id !in c.rejected }.forEach { libraryRepo.addToPlaylist(id, it) }
    if (existing != null) sortSeries(id)
    com.example.core.BingeBuddy.saveCfg(
      id,
      c.copy(
        mode = if (plan.download) plan.mode else "save",
        n = plan.n, quality = plan.quality, wifiOnly = plan.wifiOnly,
        language = com.example.core.BingeBuddy.langTags(seed.title).joinToString(",")
      )
    )
    val gaps = com.example.study.Series.gaps(eps.map { it.title })
    val msg = "Saved \"$name\": ${eps.size} episodes" + if (gaps.isNotEmpty()) " (${gaps.size} not found yet)" else ""
    _libraryStatusMessage.value = msg
    bingeToast(msg)
    return id
  }

  /** Downloads what was chosen: next N, previous and next N, or everything from episode 1. */
  private fun bingeDownloadPlan(id: String, name: String, seed: PlexoMediaItem, plan: BingePlan) {
    if (!plan.download) return
    if (plan.mode == "new") { bingeToast("New episodes of \"$name\" will download as they come out"); return }
    viewModelScope.launch {
      kotlinx.coroutines.delay(400)
      val eps = dao.getPlaylistEntries(id).sortedWith(compareBy({ it.sortOrder }, { it.rowId })).map { it.toMediaItem() }
      val seedEp = com.example.study.Series.episodeOf(seed.title)
      val idx = eps.indexOfFirst { it.id == seed.id }.takeIf { it >= 0 }
        ?: eps.indexOfFirst { seedEp != null && com.example.study.Series.episodeOf(it.title) == seedEp }.coerceAtLeast(0)
      val have = downloadedOrQueued()
      val n = plan.n.coerceAtLeast(1)
      val list = when (plan.mode) {
        "start" -> eps
        "around" -> eps.subList((idx - n).coerceAtLeast(0), idx) + eps.drop(idx + 1).take(n)
        else -> eps.drop(idx + 1).take(n)
      }.filter { it.id !in have }
      when {
        list.isEmpty() -> bingeToast(if (idx >= eps.lastIndex) "You're on the latest episode. New ones download when they come out" else "Those episodes are already downloaded")
        list.size > 3 -> _bingeAsk.value = BingeAsk(seed, "confirm", show = name, plan = plan, seriesId = id, toDownload = list)
        else -> bingeEnqueue(id, name, list, plan.quality, plan.wifiOnly)
      }
    }
  }

  private fun bingeEnqueue(id: String, name: String, list: List<PlexoMediaItem>, quality: String, wifi: Boolean, quiet: Boolean = false) {
    if (list.isEmpty()) return
    val numbers = list.mapIndexed { i, it -> it.id to (com.example.study.Series.episodeOf(it.title)?.number ?: (i + 1)) }.toMap()
    downloadPlaylist(name, "series:$id", list, quality, wifiOnly = wifi || com.example.core.BingeBuddy.wifiOnly.value, quiet = true, numbers = numbers)
    if (quiet) return
    val what = if (list.size == 1) com.example.core.BingeBuddy.label(list[0].title).ifBlank { "1 episode" } else "${list.size} episodes"
    val size = com.example.core.BingeBuddy.sizeLabel(com.example.core.BingeBuddy.estimateBytes(list, quality))
    val wait = when {
      com.example.core.BingeBuddy.chargingOnly.value -> " (when charging)"
      wifi || com.example.core.BingeBuddy.wifiOnly.value -> " (on Wi-Fi)"
      else -> ""
    }
    bingeToast("Downloading $what of \"$name\" · about $size$wait")
  }

  /** An episode was finished: download the next ones, delete the watched ones (if chosen). */
  private fun bingeAfterEpisode(ended: PlexoMediaItem) {
    val pl = seriesOf(ended.id) ?: return
    val c = com.example.core.BingeBuddy.cfg(pl.id)
    val entries = seriesEntries(pl.id)
    val idx = entries.indexOfFirst { it.mediaId == ended.id }
    if (idx < 0) return
    viewModelScope.launch {
      if (c.downloads && c.mode != "new" && com.example.core.Features.DOWNLOADS) {
        val have = downloadedOrQueued()
        val wanted = entries.drop(idx + 1).take(c.n.coerceAtLeast(1)).map { it.toMediaItem() }.filter { it.id !in have }
        if (wanted.isNotEmpty()) bingeEnqueue(pl.id, pl.name, wanted, c.quality, c.wifiOnly)
      }
      if (com.example.core.BingeBuddy.autoDelete.value) {
        val watched = watchedIds() + ended.id
        val before = entries.take(idx).map { it.mediaId }.filter { it in watched }.toSet()
        downloads.value.filter { it.mediaId in before && it.status == "COMPLETED" && it.seriesKey == "series:${pl.id}" }
          .forEach { downloadEngine.deleteDownload(it) }
      }
    }
  }

  /** Home's "Pick up where you left off" row, and which episodes are downloaded. */
  private fun watchBingeHome() {
    viewModelScope.launch {
      combine(playlists, allPlaylistEntries, history, downloads) { pls, entries, hist, dls ->
        val done = dls.filter { it.status == "COMPLETED" }.mapTo(HashSet()) { it.mediaId }
        com.example.core.BingeBuddy.downloaded.value = done
        val finished = hist.filter { it.isFinished }.mapTo(HashSet()) { it.mediaId }
        val recent = hist.mapIndexed { i, h -> h.mediaId to i }.toMap()
        pls.filter { isSeriesPlaylist(it) }.mapNotNull { pl ->
          val list = entries.filter { it.playlistId == pl.id }.sortedWith(compareBy({ it.sortOrder }, { it.rowId }))
          val lastWatched = list.indexOfLast { it.mediaId in finished }
          if (lastWatched < 0 || lastWatched >= list.lastIndex) return@mapNotNull null
          val next = list[lastWatched + 1]
          val lecture = pl.smartRule?.startsWith("series:lecture") == true
          val order = list.mapNotNull { recent[it.mediaId] }.minOrNull() ?: Int.MAX_VALUE
          order to com.example.core.BingeBuddy.NextUp(
            pl.id, pl.name, next.toMediaItem(),
            com.example.core.BingeBuddy.label(next.title, lecture).ifBlank { "Next" },
            next.mediaId in done,
            list.drop(lastWatched + 1).map { it.toMediaItem() }
          )
        }.sortedBy { it.first }.map { it.second }.take(10)
      }.collect { com.example.core.BingeBuddy.homeRow.value = it }
    }
    com.example.core.BingeBuddy.actions = object : com.example.core.BingeBuddy.Actions {
      override fun removeWrong(seriesId: String, mediaId: String) = bingeRemoveWrong(seriesId, mediaId)
      override fun downloadSeason(seriesId: String, season: Int) = bingeDownloadSeason(seriesId, season)
      override fun setSeriesQuality(seriesId: String, quality: String) = com.example.core.BingeBuddy.updateCfg(seriesId) { it.copy(quality = quality) }
      override fun setSeriesWifi(seriesId: String, on: Boolean) = com.example.core.BingeBuddy.updateCfg(seriesId) { it.copy(wifiOnly = on) }
      override fun findAgain(seriesId: String) = bingeFindAgain(seriesId)
    }
  }

  /** "Wrong video? Remove": out of the series, and never picked again (nor that channel, if it was another one). */
  fun bingeRemoveWrong(seriesId: String, mediaId: String) {
    viewModelScope.launch {
      val pl = playlists.value.firstOrNull { it.id == seriesId } ?: return@launch
      val entry = dao.getPlaylistEntries(seriesId).firstOrNull { it.mediaId == mediaId } ?: return@launch
      libraryRepo.removePlaylistEntry(entry.rowId)
      val channel = pl.smartRule?.substringAfter("series:")?.substringAfter(':').orEmpty()
      com.example.core.BingeBuddy.updateCfg(seriesId) { c ->
        c.copy(
          rejected = c.rejected + mediaId,
          rejectedChannels = if (!entry.creator.equals(channel, true)) c.rejectedChannels + entry.creator else c.rejectedChannels
        )
      }
      downloads.value.firstOrNull { it.mediaId == mediaId && it.seriesKey == "series:$seriesId" }?.let { downloadEngine.deleteDownload(it) }
      bingeToast("Removed. Binge Buddy won't pick it again")
    }
  }

  /** Season pack: every episode of one season, quality asked first. */
  fun bingeDownloadSeason(seriesId: String, season: Int) {
    val pl = playlists.value.firstOrNull { it.id == seriesId } ?: return
    val have = downloadedOrQueued()
    val items = seriesEntries(seriesId).filter { (com.example.study.Series.episodeOf(it.title)?.season ?: 1) == season }
      .map { it.toMediaItem() }.filter { it.id !in have }
    if (items.isEmpty()) { bingeToast("Season $season is already downloaded"); return }
    val c = com.example.core.BingeBuddy.cfg(seriesId)
    com.example.ui.components.DownloadAsk.ask("Download Season $season", items) { q -> bingeEnqueue(seriesId, pl.name, items, q, c.wifiOnly) }
  }

  /** Looks for episodes again (e.g. after removing wrong ones). */
  fun bingeFindAgain(seriesId: String) {
    val pl = playlists.value.firstOrNull { it.id == seriesId } ?: return
    val entries = seriesEntries(seriesId)
    val seed = entries.firstOrNull()?.toMediaItem() ?: return
    val c = com.example.core.BingeBuddy.cfg(seriesId)
    viewModelScope.launch {
      bingeToast("Binge Buddy is looking for more episodes…")
      val r = bingeFind(seed, null, c.rejected, c.rejectedChannels)
      val have = entries.map { it.mediaId }.toSet()
      val fresh = r.episodes.filter { it.id !in have }
      fresh.forEach { libraryRepo.addToPlaylist(seriesId, it) }
      kotlinx.coroutines.delay(300)
      sortSeries(seriesId)
      bingeToast(if (fresh.isEmpty()) "No new episodes found for \"${pl.name}\"" else "Added ${fresh.size} episode" + (if (fresh.size == 1) "" else "s") + " to \"${pl.name}\"")
    }
  }

  /** New-episode check, at most twice a day: adds new uploads to each series, downloads them if chosen, and says so. */
  private fun checkNewEpisodes() {
    viewModelScope.launch {
      kotlinx.coroutines.delay(20_000)
      if (!com.example.core.Bloom.bingeBuddy.value) return@launch
      val now = System.currentTimeMillis()
      if (now - com.example.core.Bloom.lastEpisodeCheck < 12 * 3_600_000L) return@launch
      com.example.core.Bloom.lastEpisodeCheck = now
      val series = libraryRepo.playlists.first().filter { isSeriesPlaylist(it) }.take(8)
      val entries = libraryRepo.allPlaylistEntries.first()
      val news = ArrayList<String>()
      for (pl in series) {
        val have = entries.filter { it.playlistId == pl.id }.sortedWith(compareBy({ it.sortOrder }, { it.rowId }))
        val seed = have.lastOrNull()?.toMediaItem() ?: continue
        val c = com.example.core.BingeBuddy.cfg(pl.id)
        val channel = pl.smartRule!!.substringAfter("series:").substringAfter(':')
        val maxEp = have.mapNotNull { com.example.study.Series.episodeOf(it.title) }.maxWithOrNull(compareBy({ it.season }, { it.number })) ?: continue
        val pager = com.example.plugins.NewPipeYouTubeBridge.SearchPager("${pl.name} $channel")
        val page = runCatching { sandboxEngine.ytPagerNext(pluginRepo.plugins.value, pager) }.getOrDefault(emptyList())
        val ids = have.map { it.mediaId }.toSet()
        val fresh = page.filter {
          it.id !in ids && it.id !in c.rejected && it.creator.equals(channel, true) && com.example.core.BingeBuddy.accept(seed, it) &&
            com.example.study.Series.episodeOf(it.title)?.let { e -> e.season > maxEp.season || (e.season == maxEp.season && e.number > maxEp.number) } == true
        }.sortedWith(compareBy({ com.example.study.Series.episodeOf(it.title)?.season ?: 1 }, { com.example.study.Series.episodeOf(it.title)?.number ?: 0 }))
          .distinctBy { com.example.study.Series.episodeOf(it.title) }
        if (fresh.isEmpty()) continue
        fresh.forEach { libraryRepo.addToPlaylist(pl.id, it) }
        val lecture = pl.smartRule?.startsWith("series:lecture") == true
        val label = fresh.joinToString(", ") { com.example.core.BingeBuddy.label(it.title, lecture) }
        // New episodes download by themselves when the series downloads (or follows new releases).
        val dl = c.downloads && com.example.core.Features.DOWNLOADS && (c.mode == "new" || c.mode == "start" ||
          have.indexOfLast { it.mediaId in watchedIds() } >= have.lastIndex - c.n)
        if (dl) bingeEnqueue(pl.id, pl.name, fresh.filter { it.id !in downloadedOrQueued() }.take(if (c.mode == "next" || c.mode == "around") c.n else 50), c.quality, c.wifiOnly, quiet = true)
        news += "${pl.name}: $label is out" + if (dl) " · downloading" else ""
      }
      if (news.isNotEmpty()) {
        _libraryStatusMessage.value = "New episodes · " + news.joinToString(" · ")
        if (com.example.core.BingeBuddy.notify.value) com.example.core.BingeNotify.newEpisodes(getApplication(), news)
      }
    }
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
    val c = com.example.reco.Reco.features(i).concepts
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
          .filter { it.id !in inQueue && it.id !in radioPlayed && isSong(it) && !com.example.reco.Reco.isBlocked(it) }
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
            _togetherNotice.value = "🌙 Bedtime mode: warmer colours, softer sound and a 30-minute sleep timer"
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

  fun setPluginEnabled(pluginId: String, enabled: Boolean) {
    viewModelScope.launch {
      pluginRepo.setPluginEnabled(pluginId, enabled)
      refreshPluginFeeds()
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
    com.example.reco.Reco.notInterested(item)
    _libraryStatusMessage.value = "Got it. You'll see fewer videos like this."
  }

  fun dontRecommendChannel(item: PlexoMediaItem) {
    if (item.creator.isBlank()) return
    com.example.reco.Reco.block(item.creator, "channel", 0)
    _libraryStatusMessage.value = "You won't be recommended ${item.creator} again."
  }

  fun dislikeCurrent() {
    playerUiState.value.currentItem?.let { com.example.reco.Reco.disliked(it) }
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
    com.example.reco.Reco.saved(item)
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
    com.example.reco.Reco.moreLikeThis(item)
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
  // ================= Study mode (Experimental Lab) =================

  private val _studyLoading = MutableStateFlow(false)
  val studyLoading: StateFlow<Boolean> = _studyLoading.asStateFlow()
  private val _studyResults = MutableStateFlow<List<com.example.study.StudyGroup>>(emptyList())
  val studyResults: StateFlow<List<com.example.study.StudyGroup>> = _studyResults.asStateFlow()
  private val _studyMessage = MutableStateFlow<String?>(null)
  val studyMessage: StateFlow<String?> = _studyMessage.asStateFlow()
  /** Videos opened from Study mode: while one of these plays, Focus mode applies. */
  private val _studyIds = MutableStateFlow<Set<String>>(emptySet())
  val studyIds: StateFlow<Set<String>> = _studyIds.asStateFlow()
  private var studyJob: kotlinx.coroutines.Job? = null

  private fun initStudyMode() {
    val app = getApplication<Application>()
    com.example.study.StudyPrefs.init(app)
    com.example.study.StudyFeatures.init(app)
    com.example.study.StudyProgress.init(app)
    // The exam and course lists (about 90 KB of JSON) are read off the main thread, so they never slow startup.
    viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { com.example.study.StudyData.load(app) }
    viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
      kotlinx.coroutines.delay(20_000)
      if (com.example.study.StudyPrefs.enabled.value) runCatching { com.example.study.StudyData.refresh(app, searchHttp) }
    }
    watchStudyProgress()
    if (com.example.core.Features.CLEAN_BOARD) {
      com.example.study.BoardStore.load(app)
      com.example.study.CleanBoardModel.refresh(app)
    }
    // Followed courses: new lectures arrive in the Library while the app is open (checked every 6 hours).
    viewModelScope.launch {
      kotlinx.coroutines.delay(15_000)
      while (true) {
        if (com.example.study.StudyPrefs.enabled.value) runCatching { checkFollowedCourses() }
        kotlinx.coroutines.delay(6 * 3600_000L)
      }
    }
  }

  private fun youtubeManifest() =
    (pluginRepo.plugins.value.firstOrNull { it.manifest.engineType == PluginEngineType.YOUTUBE }
      ?: pluginRepo.plugins.value.firstOrNull { it.manifest.id.contains("youtube") })?.manifest

  fun clearStudyMessage() { _studyMessage.value = null }

  /** Which chapter the last search was for: lectures opened from it tick that chapter when finished. */
  private var lastStudyTag = ""
  private val studyTags = java.util.concurrent.ConcurrentHashMap<String, String>()
  private val _openStudy = MutableStateFlow(0L)
  /** Changes when something asks for the Study screen to open (Explain it differently). */
  val openStudy: StateFlow<Long> = _openStudy.asStateFlow()

  fun studySearch(ask: com.example.study.StudyAsk) {
    val f = com.example.study.StudyPrefs.filters.value
    lastStudyTag =
      when (ask) {
        is com.example.study.StudyAsk.School -> if (ask.chapter.isNotBlank()) "${f.klass}|${ask.subject}|${ask.chapter}" else ""
        is com.example.study.StudyAsk.Competitive -> if (ask.topic.isNotBlank()) "${ask.exam}|${ask.subject}|${ask.topic}" else ""
        else -> ""
      }
    val manifest = youtubeManifest() ?: run { _studyMessage.value = "YouTube isn't ready yet. Try again in a moment."; return }
    studyJob?.cancel()
    studyJob = viewModelScope.launch {
      _studyLoading.value = true
      _studyResults.value = emptyList()
      val res = runCatching { com.example.study.StudyEngine.search(ask, com.example.study.StudyPrefs.filters.value, manifest, searchHttp) }
      _studyResults.value = res.getOrDefault(emptyList())
      if (res.isFailure) _studyMessage.value = "Couldn't search right now. Check the connection and try again."
      else if (_studyResults.value.isEmpty()) _studyMessage.value = "No lectures matched. Try another chapter, or set language to Any."
      _studyLoading.value = false
    }
  }

  /** Plays lectures from Study mode (Focus mode then applies to them). */
  fun playFromStudy(items: List<PlexoMediaItem>, index: Int) {
    if (items.isEmpty()) return
    _studyIds.value = _studyIds.value + items.map { it.id }
    if (lastStudyTag.isNotBlank()) items.forEach { studyTags.putIfAbsent(it.id, lastStudyTag) }
    playQueueWithResume(items, index)
  }

  /** Explain it differently: other teachers on the same topic, shown in Study mode. */
  fun explainDifferently(item: PlexoMediaItem) {
    lastStudyTag = studyTags[item.id].orEmpty()
    studySearch(com.example.study.StudyAsk.Differently(item.title, item.creator))
    _openStudy.value = System.nanoTime()
  }

  /** Doubt marker: a note that says "❓ Doubt" at this second. */
  fun markDoubt(item: PlexoMediaItem, positionMs: Long, text: String = "") {
    viewModelScope.launch { libraryRepo.addVideoNote(item, positionMs, "❓ Doubt" + if (text.isNotBlank()) ": $text" else "") }
  }

  /** Is this video a study lecture (opened from Study mode)? */
  fun isStudyVideo(id: String?): Boolean = id != null && id in _studyIds.value

  private fun watchStudyProgress() {
    val F = com.example.study.StudyFeatures
    // Minutes studied and finished lectures: counted while a study lecture plays.
    viewModelScope.launch {
      var seconds = 0
      while (true) {
        kotlinx.coroutines.delay(10_000)
        if (!com.example.study.StudyPrefs.enabled.value) continue
        val st = playerUiState.value
        val item = st.currentItem ?: continue
        if (item.id !in _studyIds.value) continue
        if (st.isPlaying) {
          seconds += 10
          if (seconds >= 60) { seconds -= 60; com.example.study.StudyProgress.addMinute() }
        }
        if (st.durationMs > 120_000 && st.positionMs >= st.durationMs * 0.8) {
          com.example.study.StudyProgress.finished(item.id, item.title, if (F.isOn("tracker")) studyTags[item.id].orEmpty() else "")
        }
      }
    }
    // Distraction meter and Skip the fluff, on every change of video.
    viewModelScope.launch {
      var prev: PlexoMediaItem? = null
      playerUiState.map { it.currentItem }.distinctUntilChanged { a, b -> a?.id == b?.id }.collect { item ->
        val p = prev
        if (p != null && p.id in _studyIds.value && item != null && item.id !in _studyIds.value && F.isOn("distraction") &&
          lastPos[p.id].let { it == null || it.second <= 0 || it.first < it.second * 0.8 }
        ) com.example.study.StudyProgress.addDistraction()
        val study = item != null && item.id in _studyIds.value
        playerManager.setStudySkip(if (study && F.isOn("fluff")) setOf("intro", "selfpromo", "interaction") else emptySet())
        prev = item
      }
    }
    viewModelScope.launch {
      playerUiState.collect { st -> st.currentItem?.let { if (it.id in _studyIds.value && st.positionMs > 0) lastPos[it.id] = st.positionMs to st.durationMs } }
    }
    // Pomodoro: the lecture pauses when study time ends; a break follows.
    viewModelScope.launch {
      com.example.study.StudyPomodoro.endMs.collectLatest { end ->
        if (end <= 0L) return@collectLatest
        val phase = com.example.study.StudyPomodoro.phase.value
        kotlinx.coroutines.delay((end - System.currentTimeMillis()).coerceAtLeast(0L))
        if (com.example.study.StudyPomodoro.endMs.value != end) return@collectLatest
        if (phase == "study") {
          playerManager.pauseIfPlaying()
          _togetherNotice.value = "☕ Time for a 5-minute break. The lecture is paused."
          com.example.study.StudyPomodoro.start("break", 5)
        } else {
          com.example.study.StudyPomodoro.stop()
          _togetherNotice.value = "📚 Break over. Tap play to carry on."
        }
      }
    }
  }
  private val lastPos = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Long>>()

  /** Opens a course (playlist): all its lectures, in order, from the chosen one. */
  fun playStudyCourse(url: String, name: String) {
    val manifest = youtubeManifest() ?: return
    viewModelScope.launch {
      _studyMessage.value = "Opening \"$name\"…"
      val items = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        com.example.plugins.NewPipeYouTubeBridge.playlistItems(url, manifest, searchHttp)
      }
      if (items.isEmpty()) { _studyMessage.value = "This course couldn't be opened."; return@launch }
      _studyMessage.value = null
      // Binge Buddy: in lecture order, starting at the first lecture not finished yet.
      val ordered = if (com.example.study.StudyFeatures.isOn("binge")) com.example.study.LectureOrder.sort(items) { it.title } else items
      val finished = history.value.filter { it.isFinished }.map { it.mediaId }.toSet() + com.example.study.StudyProgress.done.value.map { it.id }
      val start = ordered.indexOfFirst { it.id !in finished }.let { if (it < 0) 0 else it }
      playFromStudy(ordered, start)
    }
  }

  /** Plays a lecture saved by id (revision list, syllabus tracker). */
  fun playStudyById(id: String, title: String) {
    val yt = pluginRepo.plugins.value.firstOrNull { it.manifest.engineType == PluginEngineType.YOUTUBE } ?: return
    val vid = id.takeLast(11)
    playFromStudy(
      listOf(
        PlexoMediaItem(
          id = id,
          uri = "youtube://$vid",
          title = title.ifBlank { "Lecture" },
          creator = "",
          kind = MediaKind.VIDEO,
          thumbnailPath = "https://i.ytimg.com/vi/$vid/hqdefault.jpg",
          sourceLabel = yt.manifest.name,
          pluginId = yt.manifest.id
        )
      ),
      0
    )
  }

  /** Audio revision: the course plays as sound only. */
  fun listenToCourse(url: String, name: String) {
    com.example.player.AudioOnly.set(true)
    playStudyCourse(url, name)
  }

  /** Offline study pack: the whole course downloaded at one quality. */
  fun downloadCourse(url: String, name: String, quality: String) {
    val manifest = youtubeManifest() ?: return
    viewModelScope.launch {
      _studyMessage.value = "Getting every lecture in \"$name\"…"
      val items = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        com.example.plugins.NewPipeYouTubeBridge.playlistItems(url, manifest, searchHttp)
      }
      if (items.isEmpty()) { _studyMessage.value = "This course couldn't be opened."; return@launch }
      downloadPlaylist("📚 $name", url, com.example.study.LectureOrder.sort(items) { it.title }, quality)
      _studyMessage.value = "Downloading ${items.size} lectures at $quality. See Downloads."
    }
  }

  /** "Follow course": the course goes into the Library now, and new lectures follow automatically. */
  fun followCourse(url: String, name: String, channel: String, autoDownload: Boolean) {
    val manifest = youtubeManifest() ?: return
    viewModelScope.launch {
      _studyMessage.value = "Following \"$name\"…"
      val items = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        com.example.plugins.NewPipeYouTubeBridge.playlistItems(url, manifest, searchHttp)
      }
      val playlistName = "📚 $name".take(60)
      libraryRepo.createPlaylist(playlistName)
      kotlinx.coroutines.delay(150)
      val pl = libraryRepo.playlists.first().lastOrNull { it.name == playlistName.trim() }
      if (pl != null) {
        items.forEach { libraryRepo.addToPlaylist(pl.id, it) }
        if (com.example.study.StudyFeatures.isOn("binge")) libraryRepo.sortPlaylistByLecture(pl.id)
      }
      if (autoDownload && com.example.core.Features.DOWNLOADS) downloadPlaylist(playlistName, url, com.example.study.LectureOrder.sort(items) { it.title })
      com.example.study.StudyPrefs.follow(com.example.study.FollowedCourse(name, url, channel, autoDownload, items.map { it.id }.toSet()))
      _studyMessage.value = "Following \"$name\": ${items.size} lectures are in your Library" + if (autoDownload) ", new ones will download too" else ""
    }
  }

  fun unfollowCourse(url: String) { com.example.study.StudyPrefs.unfollow(url) }

  /** Looks for new lectures in followed courses and adds them to the Library (and downloads them if asked). */
  suspend fun checkFollowedCourses() {
    val manifest = youtubeManifest() ?: return
    var added = 0
    com.example.study.StudyPrefs.courses.value.forEach { c ->
      val items = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        com.example.plugins.NewPipeYouTubeBridge.playlistItems(c.url, manifest, searchHttp)
      }
      if (items.isEmpty()) return@forEach
      val fresh = items.filter { it.id !in c.knownIds }
      if (fresh.isNotEmpty()) {
        val playlistName = "📚 ${c.name}".take(60)
        var pl = libraryRepo.playlists.first().lastOrNull { it.name == playlistName }
        if (pl == null) {
          libraryRepo.createPlaylist(playlistName)
          kotlinx.coroutines.delay(150)
          pl = libraryRepo.playlists.first().lastOrNull { it.name == playlistName }
        }
        pl?.let { p ->
          fresh.forEach { libraryRepo.addToPlaylist(p.id, it) }
          // New lectures go to their right place in the series.
          if (com.example.study.StudyFeatures.isOn("binge")) libraryRepo.sortPlaylistByLecture(p.id)
        }
        if (c.autoDownload && com.example.core.Features.DOWNLOADS) fresh.forEach { downloadWithQuality(it, "Best") }
        added += fresh.size
      }
      com.example.study.StudyPrefs.updateCourse(c.url, items.map { it.id }.toSet())
    }
    if (added > 0) _libraryStatusMessage.value = "$added new lecture" + (if (added == 1) "" else "s") + " from courses you follow"
  }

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
    // A Together room link (QR join or a shared invite): join the room straight away.
    Regex("""[?&]room=(CIN-[A-Z0-9]{4,8})""").find(extractedUrl)?.groupValues?.get(1)?.let { code ->
      together.join(code)
      _openTogetherSheet.value = System.nanoTime()
      _togetherNotice.value = "Joining room $code…"
      return
    }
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
      com.example.reco.Reco.upNext(item, _pluginFeedItems.value.shuffled()).take(10)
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
          com.example.reco.Reco.upNext(item, details.relatedItems.ifEmpty { immediateFeedFallback })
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
          more = com.example.reco.Reco.upNext(current, more, existing)
          if (more.isEmpty()) {
            more = com.example.reco.Reco.upNext(current, _pluginFeedItems.value.shuffled(), existing).take(12)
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

  fun toggleSmartRanking() = com.example.reco.Reco.setEnabled(!com.example.reco.Reco.enabled.value)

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
          recommendations = runCatching { com.example.reco.Reco.exportJson() }.getOrDefault(""),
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
          if (payload.recommendations.isNotBlank()) com.example.reco.Reco.importJson(payload.recommendations, replace = true)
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

  // 1.1 Bloom: started last, after every property above is ready.
  init {
    com.example.core.Bloom.init(getApplication())
    com.example.together.TogetherExtras.init(getApplication())
    com.example.together.MovieNight.rescheduleAll(getApplication())
    watchRoomExtras()
    autoCleanWatchLater()
    kidsTimer()
    watchRadio()
    watchBinge()
    checkNewEpisodes()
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
