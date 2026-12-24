package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.SmartFeedRanker
import com.example.data.PlexoBackupPayload
import com.example.data.SubscriptionEntity
import com.example.player.MediaKind
import com.example.player.PlayerControllerManager
import com.example.player.PlayerMode
import com.example.player.PlexoMediaItem
import com.example.player.isVerticalVideo
import com.example.plugins.PluginSandboxEngine
import com.example.plugins.StarterPluginsDirectory
import com.example.ui.FlowDestination
import com.example.ui.PlexoViewModel
import com.example.ui.theme.AppearanceSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlexoFeaturesTest {

  @Test
  fun `starter addons contain only YouTube`() {
    val ids = StarterPluginsDirectory.allStarters().map { it.id }.toSet()
    assertEquals(setOf("org.plexo.youtube"), ids)
  }

  @Test
  fun `interleaveBySource alternates videos round robin across plugins`() {
    fun item(id: String, pluginId: String, creator: String = "Creator") =
      PlexoMediaItem(
        id = id,
        uri = "https://example.com/$id.mp4",
        title = id,
        creator = creator,
        kind = MediaKind.VIDEO,
        isLocalFile = false,
        sourceLabel = pluginId,
        pluginId = pluginId
      )

    val p1 = listOf(item("p1_a", "p1"), item("p1_b", "p1"), item("p1_c", "p1"))
    val p2 = listOf(item("p2_a", "p2"), item("p2_b", "p2"))
    val p3 = listOf(item("p3_a", "p3"))

    val interleaved = PluginSandboxEngine.interleaveBySource(listOf(p1, p2, p3))
    assertEquals(
      listOf("p1_a", "p2_a", "p3_a", "p1_b", "p2_b", "p1_c"),
      interleaved.map { it.id }
    )
  }

  @Test
  fun `smart feed ranker preserves alternating plugin order while ranking within plugin`() {
    fun item(id: String, pluginId: String, creator: String) =
      PlexoMediaItem(
        id = id,
        uri = "https://example.com/$id.mp4",
        title = id,
        creator = creator,
        kind = MediaKind.VIDEO,
        isLocalFile = false,
        sourceLabel = pluginId,
        pluginId = pluginId
      )

    val input =
      listOf(
        item("p1_1", "p1", "Normal"),
        item("p2_1", "p2", "Other"),
        item("p1_2", "p1", "FavCreator"),
        item("p2_2", "p2", "FavCreator2")
      )
    val subs =
      listOf(
        SubscriptionEntity(
          creatorKey = "p1|favcreator",
          creatorName = "FavCreator",
          pluginId = "p1",
          sourceLabel = "p1",
          subscribedAtMs = 100L
        )
      )

    val ranked = SmartFeedRanker.rankItems(input, emptyList(), emptyList(), subs)
    assertEquals(listOf("p1_2", "p2_1", "p1_1", "p2_2"), ranked.map { it.id })
  }

  @Test
  fun `behaviour switches default to on`() {
    val settings = AppearanceSettings()
    assertTrue(settings.autoPlayNext && settings.wifiOnlyDownloads && settings.sponsorBlockEnabled)
  }

  @Test
  fun `appendRelatedItems deduplicates and excludes current item`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    try {
      val manager = PlayerControllerManager(context = context, scope = scope)
      val current =
        PlexoMediaItem(
          id = "yt_1",
          uri = "https://example.com/1.mp4",
          title = "Current",
          creator = "Creator",
          kind = MediaKind.VIDEO,
          isLocalFile = false
        )
      val rel1 = current.copy(id = "yt_2", title = "Rel 1")
      val rel2 = current.copy(id = "yt_3", title = "Rel 2")

      manager.playSingle(current, openFullPlayer = true)
      manager.updateVideoDetails(relatedItems = listOf(rel1), comments = emptyList())
      manager.setLoadingMoreRelated(true)
      assertTrue(manager.uiState.value.isLoadingMoreRelated)

      manager.appendRelatedItems(listOf(current, rel1, rel2, rel2))
      assertFalse(manager.uiState.value.isLoadingMoreRelated)
      assertEquals(listOf("yt_2", "yt_3"), manager.uiState.value.relatedItems.map { it.id })
    } finally {
      scope.cancel()
    }
  }

  @Test
  fun `openPendingItem opens player immediately in resolving state and preserves preloaded related on playQueue`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    try {
      val manager = PlayerControllerManager(context = context, scope = scope)
      val pending =
        PlexoMediaItem(
          id = "yt_pending",
          uri = "youtube://dQw4w9WgXcQ",
          title = "Pending Video",
          creator = "Creator",
          kind = MediaKind.VIDEO,
          isLocalFile = false
        )
      val rel = pending.copy(id = "yt_rel", uri = "youtube://abc123", title = "Related")

      manager.openPendingItem(listOf(pending), 0, openFullPlayer = true)
      assertEquals(PlayerMode.VIDEO_FULL, manager.uiState.value.playerMode)
      assertTrue(manager.uiState.value.isResolvingStream)

      manager.updateVideoDetails(relatedItems = listOf(rel), comments = emptyList())
      manager.playQueue(listOf(pending.copy(uri = "https://example.com/stream.mp4")), 0, openFullPlayer = true)
      assertFalse(manager.uiState.value.isResolvingStream)
      assertEquals(listOf("yt_rel"), manager.uiState.value.relatedItems.map { it.id })
    } finally {
      scope.cancel()
    }
  }

  @Test
  fun `isVerticalVideo detects vertical video dimensions and shorts`() {
    assertTrue(isVerticalVideo(1080, 1920, MediaKind.VIDEO))
    assertTrue(isVerticalVideo(0, 0, MediaKind.SHORT))
    assertFalse(isVerticalVideo(1920, 1080, MediaKind.VIDEO))
    assertFalse(isVerticalVideo(0, 0, MediaKind.VIDEO))
  }

  @Test
  fun `selectTab cancels active search and switches destination`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val vm = PlexoViewModel(app)
    vm.toggleSearchBar(true)
    vm.updateSearchQuery("nasa")
    assertTrue(vm.showSearchBar.value)
    assertEquals("nasa", vm.searchQuery.value)

    vm.selectTab(FlowDestination.PLUGINS)
    assertEquals(FlowDestination.PLUGINS, vm.currentTab.value)
    assertFalse(vm.showSearchBar.value)
    assertEquals("", vm.searchQuery.value)
    assertFalse(vm.isSearching.value)
  }

  @Test
  fun `legacy backup json with localMediaEnabled deserializes cleanly`() {
    val legacyJson = """{"version":1,"appearance":{"themeMode":"TRUE_BLACK","localMediaEnabled":true}}"""
    val json = Json { ignoreUnknownKeys = true }
    val payload = json.decodeFromString<PlexoBackupPayload>(legacyJson)
    assertEquals(1, payload.version)
  }

  @Test
  fun `applyDefaultQuality selects 4K adaptive variant when preferred`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val engine = PluginSandboxEngine(context)
    val variants =
      listOf(
        com.example.plugins.QualityVariant("2160p (4K) MP4", "https://example.com/2160.mp4", audioUrl = "https://example.com/audio.m4a"),
        com.example.plugins.QualityVariant("1080p MP4", "https://example.com/1080.mp4", audioUrl = "https://example.com/audio.m4a"),
        com.example.plugins.QualityVariant("360p MP4", "https://example.com/360.mp4")
      )
    val item =
      PlexoMediaItem(
        id = "yt_4k",
        uri = "https://example.com/360.mp4",
        title = "4K Video",
        creator = "Creator",
        kind = MediaKind.VIDEO,
        isLocalFile = false,
        qualities = variants,
        qualityLabel = "360p MP4"
      )
    val updated = engine.applyDefaultQuality(item, "2160p (4K)")
    assertEquals("https://example.com/2160.mp4", updated.uri)
    assertEquals("https://example.com/audio.m4a", updated.audioUri)
    assertEquals("2160p (4K) MP4", updated.qualityLabel)
  }

  @Test
  fun `download entity preserves audioRemoteUrl for 4K muxing`() {
    val entity =
      com.example.data.DownloadEntity(
        mediaId = "yt_dl_4k",
        title = "4K Sample",
        creator = "Creator",
        remoteUrl = "https://example.com/video_4k.mp4",
        localFilePath = null,
        thumbnailPath = null,
        durationMs = 60_000L,
        sourceLabel = "YouTube",
        pluginId = "org.plexo.youtube",
        downloadMode = "VIDEO",
        status = "QUEUED",
        progressPercent = 0,
        priorityOrder = 0,
        wifiOnly = true,
        audioRemoteUrl = "https://example.com/audio.m4a",
        createdAtMs = 123L
      )
    assertEquals("https://example.com/audio.m4a", entity.audioRemoteUrl)
    assertEquals("https://example.com/video_4k.mp4", entity.remoteUrl)
  }

  @Test
  fun `sleep timer and seekTo clamp correctly on PlayerControllerManager`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    try {
      val manager = PlayerControllerManager(context = context, scope = scope)
      val item =
        PlexoMediaItem(
          id = "yt_seek",
          uri = "https://example.com/stream.mp4",
          title = "Seek Video",
          creator = "Creator",
          kind = MediaKind.VIDEO,
          durationMs = 60_000L,
          isLocalFile = false
        )
      manager.playSingle(item, openFullPlayer = true)
      manager.seekTo(45_000L)
      assertEquals(45_000L, manager.uiState.value.positionMs)
      manager.seekTo(120_000L)
      assertEquals(60_000L, manager.uiState.value.positionMs)

      manager.setSleepTimerMinutes(30)
      assertEquals(30, manager.uiState.value.sleepTimerRemainingMinutes)
      manager.setSleepTimerMinutes(0)
      assertEquals(0, manager.uiState.value.sleepTimerRemainingMinutes)
    } finally {
      scope.cancel()
    }
  }

  @Test
  fun `navigation destinations exclude explore tab`() {
    val labels = FlowDestination.entries.map { it.label }
    assertFalse("Explore" in labels)
    assertEquals(listOf("Home", "Subs", "Library", "Plugins"), labels)
  }
}
