package com.example.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.plugins.QualityVariant
import com.example.plugins.SponsorBlockSegment
import com.example.plugins.VideoComment
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class PlayerControllerManager(
  private val context: Context,
  private val scope: CoroutineScope,
  private val onItemChanged: (PlexoMediaItem) -> Unit = {},
  private val onPlaybackFailed: (PlexoMediaItem) -> Unit = {},
  private val onProgressSnapshot: (PlexoMediaItem, Long, Long) -> Unit = { _, _, _ -> },
  private val onAutoPlayQueue: (List<PlexoMediaItem>) -> Unit = {}
) {

  init {
    // Headset presses, lock-screen extras and remote keys reach this player.
    RemoteKeys.attach(this)
  }

  private val _uiState = MutableStateFlow(PlayerUiState())
  val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

  private var controllerFuture: ListenableFuture<MediaController>? = null
  private var controller: MediaController? = null
  private var progressJob: Job? = null
  private var sleepTimerJob: Job? = null
  private var basePlaybackSpeed: Float = 1.0f
  private var lastSkippedSegmentUuid: String? = null
  private var lastSkipBannerTicks: Int = 0
  // Stream links already tried for the current video, so a failing link falls back to the next quality.
  private val triedVariantUrls = mutableSetOf<String>()

  // Quality changes: remember what last played fine, so a failed pick can go back to it.
  private var lastGoodVariantUrl: String? = null
  private var manualSwitchFrom: QualityVariant? = null
  // Smart step-down: a video that keeps stalling drops one quality step by itself.
  private val stallTimes = ArrayDeque<Long>()
  private var reachedReady = false
  private var ignoreStallsUntil = 0L

  private val _activePlayer = MutableStateFlow<Player?>(null)
  val activePlayer: StateFlow<Player?> = _activePlayer.asStateFlow()

  private val playerListener =
    object : Player.Listener {
      override fun onIsPlayingChanged(isPlaying: Boolean) {
        _uiState.update { it.copy(isPlaying = isPlaying) }
        if (!isPlaying) {
          emitCurrentProgressSnapshot()
        }
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        val nowMs = android.os.SystemClock.elapsedRealtime()
        if (playbackState == Player.STATE_READY) {
          reachedReady = true
          lastGoodVariantUrl = _uiState.value.currentItem?.uri
          manualSwitchFrom = null
        } else if (playbackState == Player.STATE_BUFFERING && reachedReady && nowMs > ignoreStallsUntil) {
          stallTimes.addLast(nowMs)
          while (stallTimes.isNotEmpty() && nowMs - stallTimes.first() > 90_000L) stallTimes.removeFirst()
          if (stallTimes.size >= 3) {
            stallTimes.clear()
            stepDownQuality()
          }
        }
        _uiState.update {
          it.copy(
            isBuffering = playbackState == Player.STATE_BUFFERING,
            durationMs = controller?.duration?.coerceAtLeast(0L) ?: it.durationMs
          )
        }
        if (playbackState == Player.STATE_ENDED) {
          val endedItem = _uiState.value.currentItem
          val totalDur = controller?.duration?.coerceAtLeast(0L) ?: _uiState.value.durationMs
          if (endedItem != null && totalDur > 0L) {
            onProgressSnapshot(endedItem, totalDur, totalDur)
          }
          val state = _uiState.value
          if (state.autoPlayNext && !(controller?.hasNextMediaItem() ?: false)) {
            val nextRelated = state.relatedItems.firstOrNull()
            if (nextRelated != null) {
              onAutoPlayQueue(listOf(nextRelated) + state.relatedItems.drop(1))
            }
          }
        }
      }

      override fun onPlayerError(error: PlaybackException) {
        val current = _uiState.value.currentItem ?: return
        // The connection dropped, but this episode is downloaded: carry on from the copy, same moment.
        if (!current.isLocalFile && isNetworkError(error)) {
          val local = runCatching { offlineCopy?.invoke(current.id) }.getOrNull()
          if (local != null && java.io.File(local).exists()) {
            switchQualityVariant(com.example.plugins.QualityVariant("Offline", "file://$local"), manual = false)
            android.widget.Toast.makeText(context, "No connection. Playing your downloaded copy", android.widget.Toast.LENGTH_SHORT).show()
            return
          }
        }
        // A weak or dropped connection: try the same video again quietly, from the same moment,
        // waiting for the network to come back, before giving up on this quality.
        if (com.example.core.Bloom.weakNetwork.value && isNetworkError(error) && netRetries < 5) {
          netRetries++
          val tries = netRetries
          _uiState.update { it.copy(isBuffering = true) }
          scope.launch {
            var waited = 0
            while (!com.example.core.WeakNet.isOnline(context) && waited < 120) { delay(1000); waited++ }
            delay(800L * tries)
            val mc = controller ?: return@launch
            if (_uiState.value.currentItem?.id != current.id) return@launch
            mc.prepare()
            mc.play()
          }
          return
        }
        if (isNetworkError(error) && netRetries >= 5) {
          netRetries = 0
          // Still failing on this connection: a lower quality is more likely to get through.
          val before = _uiState.value.currentItem?.qualityLabel
          stepDownQuality()
          if (_uiState.value.currentItem?.qualityLabel != before) return
        }
        triedVariantUrls.add(current.uri)
        // A quality the user just picked failed: go back to the one that was playing.
        val back = manualSwitchFrom
        if (back != null && back.url != current.uri) {
          manualSwitchFrom = null
          switchQualityVariant(back, manual = false)
          return
        }
        // Never jump to a different video: retry the SAME video with its next quality,
        // and if nothing is left, say so instead of playing something else.
        val next = current.qualities.firstOrNull { it.url !in triedVariantUrls }
        if (next != null) {
          switchQualityVariant(next)
        } else {
          _uiState.update { it.copy(isBuffering = false, isResolvingStream = false) }
          onPlaybackFailed(current)
        }
      }

      override fun onVideoSizeChanged(videoSize: VideoSize) {
        if (videoSize.width > 0 && videoSize.height > 0) {
          _uiState.update {
            it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
          }
        }
      }

      override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        // A null item is just the playlist being cleared; it must never change what the UI shows.
        val mediaId = mediaItem?.mediaId ?: return
        val state = _uiState.value
        val idx = state.queue.indexOfFirst { it.id == mediaId }
        if (idx < 0) return
        val nextItem = state.queue[idx]
        if (nextItem.id == state.currentItem?.id && idx == state.currentIndex) return
        resetQualityWatch()
        _uiState.update {
          it.copy(
            currentIndex = idx,
            currentItem = nextItem,
            positionMs = 0L,
            durationMs = controller?.duration?.coerceAtLeast(0L) ?: nextItem.durationMs,
            videoWidth = 0,
            videoHeight = 0,
            isResolvingStream = false,
            usedMirrorFallback = false
          )
        }
        Anime4K.applyFor(nextItem)
        onItemChanged(nextItem)
      }
    }

  private var remembering = false

  companion object {
    /** What was playing, kept for as long as the app's process lives (outlasts the screen). */
    @Volatile var lastState: PlayerUiState? = null
    /** Binge Buddy: the downloaded copy of a video, to carry on offline when the connection drops. */
    @Volatile var offlineCopy: ((String) -> String?)? = null
    /** Binge Buddy: a seek (video id, from, to), used to learn where a series' intro ends. */
    @Volatile var onUserSeek: ((String, Long, Long) -> Unit)? = null
  }

  fun connect() {
    if (controllerFuture != null) return
    val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
    val future = MediaController.Builder(context, token).buildAsync()
    controllerFuture = future
    future.addListener(
      {
        runCatching {
          val mc = future.get()
          controller = mc
          _activePlayer.value = mc
          mc.addListener(playerListener)
          // The app was closed from recents while a video kept playing: show it again (mini player),
          // at the same moment, instead of sound with no picture or controls.
          val saved = lastState
          if (_uiState.value.currentItem == null && saved?.currentItem != null && mc.mediaItemCount > 0) {
            _uiState.value = saved.copy(
              playerMode = PlayerMode.MINI,
              isPlaying = mc.isPlaying,
              isBuffering = false,
              isResolvingStream = false,
              positionMs = mc.currentPosition,
              durationMs = mc.duration.takeIf { it > 0 } ?: saved.durationMs
            )
          }
          if (!remembering) {
            remembering = true
            scope.launch { _uiState.collect { if (it.currentItem != null) lastState = it } }
          }
          startProgressTicker()
        }
      },
      ContextCompat.getMainExecutor(context)
    )
  }

  fun disconnect() {
    progressJob?.cancel()
    progressJob = null
    controller?.removeListener(playerListener)
    controllerFuture?.let { MediaController.releaseFuture(it) }
    controllerFuture = null
    controller = null
    _activePlayer.value = null
  }

  fun openPendingItem(
    items: List<PlexoMediaItem>,
    startIndex: Int = 0,
    openFullPlayer: Boolean = true,
    startPositionMs: Long = 0L
  ) {
    if (items.isEmpty()) return
    emitCurrentProgressSnapshot()
    val safeIndex = startIndex.coerceIn(0, items.lastIndex)
    val targetItem = items[safeIndex]
    // Automatic streams carry several languages: ask for the video's original one, not a dub.
    targetItem.originalAudioLang?.let { lang ->
      controller?.let { mc ->
        mc.trackSelectionParameters = mc.trackSelectionParameters.buildUpon().setPreferredAudioLanguage(lang).build()
      }
    }
    val mode = if (openFullPlayer) PlayerMode.VIDEO_FULL else PlayerMode.MINI

    controller?.pause()
    controller?.clearMediaItems()
    resetQualityWatch()
    lastSkippedSegmentUuid = null
    lastSkipBannerTicks = 0
    _uiState.update {
      it.copy(
        currentItem = targetItem,
        queue = items,
        currentIndex = safeIndex,
        playerMode = mode,
        isPlaying = false,
        isBuffering = false,
        isResolvingStream = true,
        videoWidth = 0,
        videoHeight = 0,
        positionMs = startPositionMs.coerceAtLeast(0L),
        durationMs = targetItem.durationMs,
        selectedQuality = targetItem.qualities.firstOrNull { it.url == targetItem.uri }?.label ?: targetItem.qualities.firstOrNull()?.label ?: targetItem.qualityLabel,
        usedMirrorFallback = false,
        relatedItems = emptyList(),
        isLoadingMoreRelated = false,
        activeComments = targetItem.comments,
        sponsorSegments = targetItem.sponsorSegments,
        lastSkippedSponsorCategory = null
      )
    }
    onItemChanged(targetItem)
  }

  fun playQueue(
    items: List<PlexoMediaItem>,
    startIndex: Int = 0,
    openFullPlayer: Boolean = true,
    startPositionMs: Long = 0L
  ) {
    if (items.isEmpty()) return
    if (!_uiState.value.isResolvingStream) {
      emitCurrentProgressSnapshot()
    }
    val safeIndex = startIndex.coerceIn(0, items.lastIndex)
    val targetItem = items[safeIndex]
    val mode = if (openFullPlayer) PlayerMode.VIDEO_FULL else PlayerMode.MINI
    val sameItemPending =
      _uiState.value.currentItem?.id == targetItem.id && _uiState.value.isResolvingStream

    if (!sameItemPending) resetQualityWatch()
    lastSkippedSegmentUuid = null
    lastSkipBannerTicks = 0
    _uiState.update {
      it.copy(
        currentItem = targetItem,
        queue = items,
        currentIndex = safeIndex,
        playerMode = mode,
        isResolvingStream = false,
        videoWidth = if (sameItemPending) it.videoWidth else 0,
        videoHeight = if (sameItemPending) it.videoHeight else 0,
        positionMs = startPositionMs.coerceAtLeast(0L),
        durationMs = targetItem.durationMs,
        selectedQuality = targetItem.qualities.firstOrNull { it.url == targetItem.uri }?.label ?: targetItem.qualities.firstOrNull()?.label ?: targetItem.qualityLabel,
        usedMirrorFallback = false,
        relatedItems = if (sameItemPending) it.relatedItems else emptyList(),
        isLoadingMoreRelated = if (sameItemPending) it.isLoadingMoreRelated else false,
        activeComments = if (sameItemPending && it.activeComments.isNotEmpty()) it.activeComments else targetItem.comments,
        sponsorSegments =
          if (targetItem.sponsorSegments.isNotEmpty()) targetItem.sponsorSegments
          else if (sameItemPending) it.sponsorSegments
          else emptyList(),
        lastSkippedSponsorCategory = null
      )
    }
    if (!sameItemPending) {
      onItemChanged(targetItem)
    }

    val mc = controller ?: return
    val media3Items = items.map { it.toMedia3Item() }
    // Anime4K: set up before the player prepares, so the GPU step is ready for animated videos.
    Anime4K.applyFor(targetItem)
    mc.setMediaItems(media3Items, safeIndex, startPositionMs.coerceAtLeast(0L))
    mc.prepare()
    mc.play()
  }

  fun playSingle(
    item: PlexoMediaItem,
    openFullPlayer: Boolean = true,
    startPositionMs: Long = 0L
  ) {
    playQueue(listOf(item), 0, openFullPlayer, startPositionMs)
  }

  /** Puts a video straight after the one playing. */
  fun playNext(item: PlexoMediaItem) {
    val st = _uiState.value
    if (st.queue.isEmpty()) {
      playSingle(item, openFullPlayer = false)
      return
    }
    val at = (st.currentIndex + 1).coerceIn(0, st.queue.size)
    _uiState.update { it.copy(queue = it.queue.toMutableList().apply { add(at, item) }) }
    controller?.addMediaItem(at, item.toMedia3Item())
  }

  /** Queue: drag a video to a new place. The one playing keeps playing. */
  fun moveQueueItem(from: Int, to: Int) {
    val st = _uiState.value
    if (from !in st.queue.indices || to !in st.queue.indices || from == to) return
    val q = st.queue.toMutableList()
    q.add(to, q.removeAt(from))
    val cur = st.currentIndex
    val newCur =
      when {
        from == cur -> to
        from < cur && to >= cur -> cur - 1
        from > cur && to <= cur -> cur + 1
        else -> cur
      }
    _uiState.update { it.copy(queue = q, currentIndex = newCur) }
    controller?.let { mc -> if (from < mc.mediaItemCount && to < mc.mediaItemCount) mc.moveMediaItem(from, to) }
  }

  /** Queue: take a video out (not the one playing). */
  fun removeQueueItem(index: Int) {
    val st = _uiState.value
    if (index !in st.queue.indices || index == st.currentIndex) return
    val q = st.queue.toMutableList().apply { removeAt(index) }
    _uiState.update { it.copy(queue = q, currentIndex = if (index < st.currentIndex) st.currentIndex - 1 else st.currentIndex) }
    controller?.let { mc -> if (index < mc.mediaItemCount) mc.removeMediaItem(index) }
  }

  /** Queue: play this one now. */
  fun playQueueIndex(index: Int) {
    val mc = controller ?: return
    if (index !in _uiState.value.queue.indices || index >= mc.mediaItemCount) return
    mc.seekTo(index, 0L)
    mc.play()
  }

  fun addToQueue(item: PlexoMediaItem) {
    val currentQueue = _uiState.value.queue
    if (currentQueue.isEmpty()) {
      playSingle(item, openFullPlayer = false)
      return
    }
    _uiState.update { it.copy(queue = it.queue + item) }
    controller?.addMediaItem(item.toMedia3Item())
  }

  /** Switches the spoken language, keeping the picture quality (and the position). */
  fun switchAudioTrack(audioUrl: String) {
    val current = _uiState.value.currentItem ?: return
    val picked = current.audioTracks.firstOrNull { it.url == audioUrl }
    // On the automatic stream the languages are inside it: just ask the player for the chosen one.
    if (current.audioUri == null && picked?.lang != null) {
      controller?.let { mc ->
        mc.trackSelectionParameters = mc.trackSelectionParameters.buildUpon().setPreferredAudioLanguage(picked.lang).build()
      }
      return
    }
    val withSound = current.qualities.filter { it.audioUrl != null }
    val base =
      withSound.firstOrNull { it.label == _uiState.value.selectedQuality }
        ?: withSound.firstOrNull { it.url == current.uri }
        ?: withSound.firstOrNull { q -> Regex("(\\d{3,4})p").find(q.label)?.groupValues?.get(1)?.toIntOrNull()?.let { it <= 1080 } == true }
        ?: withSound.firstOrNull()
        ?: return
    // Remember the choice for later quality changes too.
    val requalified = current.qualities.map { if (it.audioUrl != null) it.copy(audioUrl = audioUrl) else it }
    _uiState.update { it.copy(currentItem = current.copy(qualities = requalified)) }
    switchQualityVariant(base.copy(audioUrl = audioUrl))
  }

  /** Audio only on/off: rebuild the queue's streams (sound only, or picture and sound) and carry on. */
  fun setAudioOnly(on: Boolean) {
    if (AudioOnly.on.value == on) return
    AudioOnly.set(on)
    val mc = controller ?: return
    mc.trackSelectionParameters =
      mc.trackSelectionParameters.buildUpon().setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_VIDEO, on).build()
    val count = mc.mediaItemCount
    if (count == 0) return
    val idx = mc.currentMediaItemIndex.coerceIn(0, count - 1)
    val pos = mc.currentPosition
    val wasPlaying = mc.playWhenReady
    val items = (0 until count).map { mc.getMediaItemAt(it) }
    mc.setMediaItems(items, idx, pos)
    mc.prepare()
    if (wasPlaying) mc.play()
  }

  fun switchQualityVariant(variant: QualityVariant, manual: Boolean = true) {
    val current = _uiState.value.currentItem ?: return
    val pos = controller?.currentPosition ?: _uiState.value.positionMs
    if (variant.url == current.uri && variant.audioUrl == current.audioUri) return
    if (manual) {
      manualSwitchFrom =
        current.qualities.firstOrNull { it.url == (lastGoodVariantUrl ?: current.uri) }
          ?: QualityVariant(current.qualityLabel, current.uri, audioUrl = current.audioUri)
    }
    reachedReady = false
    stallTimes.clear()
    ignoreStallsUntil = android.os.SystemClock.elapsedRealtime() + 8_000L
    triedVariantUrls.add(variant.url)
    val updatedItem = current.copy(uri = variant.url, audioUri = variant.audioUrl, qualityLabel = variant.label)
    val updatedQueue =
      _uiState.value.queue.toMutableList().apply {
        val idx = _uiState.value.currentIndex
        if (idx in indices) set(idx, updatedItem)
      }
    _uiState.update {
      it.copy(
        currentItem = updatedItem,
        queue = updatedQueue,
        selectedQuality = variant.label
      )
    }
    val mc = controller ?: return
    val idx = mc.currentMediaItemIndex
    // Swap only this video's stream and keep its place, instead of replacing the whole queue.
    if (mc.mediaItemCount > 0 && idx in 0 until mc.mediaItemCount) {
      mc.replaceMediaItem(idx, updatedItem.toMedia3Item())
      mc.seekTo(idx, pos)
    } else {
      mc.setMediaItem(updatedItem.toMedia3Item(), pos)
    }
    mc.prepare()
    mc.play()
  }

  private var netRetries = 0

  private fun isNetworkError(e: PlaybackException) =
    e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
      e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
      e.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
      e.errorCode == PlaybackException.ERROR_CODE_TIMEOUT

  /**
   * Started low on a weak connection: once playback has been smooth for a while with plenty
   * loaded ahead, climb one quality step at a time back to the usual quality.
   */
  private fun maybeStepUp() {
    val st = _uiState.value
    val cur = st.currentItem ?: return
    val target = com.example.core.WeakNet.stepUpTarget[cur.id] ?: return
    val mc = controller ?: return
    if (!mc.isPlaying || stallTimes.isNotEmpty()) return
    if (mc.totalBufferedDuration < 25_000L || com.example.core.WeakNet.isWeak(context)) return
    val now = resOf(cur.qualityLabel)
    if (now >= target) { com.example.core.WeakNet.stepUpTarget.remove(cur.id); return }
    val up =
      cur.qualities
        .filter { resOf(it.label) in (now + 1)..target && it.url !in triedVariantUrls }
        .minByOrNull { resOf(it.label) } ?: run { com.example.core.WeakNet.stepUpTarget.remove(cur.id); return }
    switchQualityVariant(up, manual = false)
  }

  private fun resetQualityWatch() {
    netRetries = 0
    triedVariantUrls.clear()
    lastGoodVariantUrl = null
    manualSwitchFrom = null
    stallTimes.clear()
    reachedReady = false
  }

  private fun resOf(label: String): Int =
    Regex("""(\d{3,4})p""").find(label)?.groupValues?.get(1)?.toIntOrNull() ?: 0

  /** Drop one quality step (e.g. 1080p -> 720p) after repeated stalls. HLS adapts by itself. */
  private fun stepDownQuality() {
    val current = _uiState.value.currentItem ?: return
    if (current.uri.contains(".m3u8") || current.qualityLabel.contains("HLS") || current.qualityLabel.contains("DASH")) return
    val curRes = resOf(current.qualityLabel).takeIf { it > 0 } ?: return
    val lower =
      current.qualities
        .filter { resOf(it.label) in 1 until curRes && it.url !in triedVariantUrls }
        .sortedWith(compareByDescending<QualityVariant> { resOf(it.label) }.thenByDescending { it.label.contains("MP4", true) })
        .firstOrNull() ?: return
    switchQualityVariant(lower, manual = false)
  }

  fun updateVideoDetails(
    relatedItems: List<PlexoMediaItem>,
    comments: List<VideoComment>,
    sponsorSegments: List<SponsorBlockSegment> = emptyList()
  ) {
    _uiState.update {
      it.copy(
        relatedItems = relatedItems,
        isLoadingMoreRelated = false,
        activeComments = comments,
        sponsorSegments = if (sponsorSegments.isNotEmpty()) sponsorSegments else it.sponsorSegments
      )
    }
  }

  /** Adds sizes found after the video started (8K) to the quality list of [itemId], if still playing. */
  fun addQualities(itemId: String, extra: List<QualityVariant>) {
    if (extra.isEmpty()) return
    _uiState.update { st ->
      val cur = st.currentItem ?: return@update st
      if (cur.id != itemId) return@update st
      // In front of the biggest size so far; "Auto" choices stay where they are.
      val at = cur.qualities.indexOfFirst { resOf(it.label) > 0 }.let { if (it < 0) cur.qualities.size else it }
      val merged = (cur.qualities.take(at) + extra + cur.qualities.drop(at)).distinctBy { it.label }
      st.copy(currentItem = cur.copy(qualities = merged))
    }
  }

  fun setLoadingMoreRelated(loading: Boolean) {
    _uiState.update { it.copy(isLoadingMoreRelated = loading) }
  }

  fun appendRelatedItems(more: List<PlexoMediaItem>) {
    _uiState.update { state ->
      val existingIds = state.relatedItems.map { it.id }.toSet()
      val filtered = more.filter { it.id != state.currentItem?.id && it.id !in existingIds }
      state.copy(
        relatedItems = (state.relatedItems + filtered).distinctBy { it.id },
        isLoadingMoreRelated = false
      )
    }
  }

  fun setSponsorBlockEnabled(enabled: Boolean) {
    _uiState.update { it.copy(sponsorBlockEnabled = enabled) }
  }

  /** Study mode "Skip the fluff": extra segments skipped for study lectures only. */
  @Volatile private var studySkip: Set<String> = emptySet()
  fun setStudySkip(categories: Set<String>) { studySkip = categories }

  fun setSponsorBlockCategories(categories: Set<String>) {
    _uiState.update { it.copy(activeSponsorCategories = categories) }
  }

  fun setAutoPlayNext(enabled: Boolean) {
    _uiState.update { it.copy(autoPlayNext = enabled) }
  }

  fun togglePlayPause() {
    val mc = controller ?: return
    if (mc.isPlaying) mc.pause() else mc.play()
  }

  fun setSleepTimerMinutes(minutes: Int) {
    sleepTimerJob?.cancel()
    if (minutes <= 0) {
      _uiState.update { it.copy(sleepTimerRemainingMinutes = 0) }
      return
    }
    _uiState.update { it.copy(sleepTimerRemainingMinutes = minutes) }
    sleepTimerJob =
      scope.launch(Dispatchers.Main) {
        var remaining = minutes
        while (remaining > 0 && isActive) {
          delay(60_000L)
          remaining -= 1
          _uiState.update { it.copy(sleepTimerRemainingMinutes = remaining) }
        }
        if (isActive) {
          controller?.pause()
          _uiState.update { it.copy(sleepTimerRemainingMinutes = 0) }
        }
      }
  }

  fun seekTo(positionMs: Long) {
    val maxDur =
      controller?.duration?.takeIf { it > 0L }
        ?: _uiState.value.durationMs.takeIf { it > 0L }
    val clamped =
      if (maxDur != null) positionMs.coerceIn(0L, maxDur)
      else positionMs.coerceAtLeast(0L)
    lastSkippedSegmentUuid = null
    ignoreStallsUntil = android.os.SystemClock.elapsedRealtime() + 4_000L
    val from = controller?.currentPosition ?: _uiState.value.positionMs
    _uiState.value.currentItem?.id?.let { id -> runCatching { onUserSeek?.invoke(id, from, clamped) } }
    controller?.seekTo(clamped)
    _uiState.update { it.copy(positionMs = clamped) }
  }

  fun seekBy(deltaMs: Long) {
    val mc = controller ?: return
    val next = (mc.currentPosition + deltaMs).coerceIn(0L, mc.duration.coerceAtLeast(0L))
    seekTo(next)
  }

  fun skipNext() {
    controller?.let {
      if (it.hasNextMediaItem()) {
        it.seekToNextMediaItem()
      } else {
        val related = _uiState.value.relatedItems.firstOrNull()
        if (related != null) {
          onAutoPlayQueue(listOf(related) + _uiState.value.relatedItems.drop(1))
        }
      }
    }
  }

  /** Set by the app: plays the video watched before this one. Returns false if there is none. */
  var onPreviousVideo: (() -> Boolean)? = null

  /**
   * Previous: after 10 seconds it restarts this video; in the first 10 seconds it goes back to
   * the video watched before (or restarts this one when there isn't one).
   */
  fun skipPrevious() {
    val mc = controller ?: return
    when {
      mc.currentPosition > 10_000L -> mc.seekTo(0L)
      mc.hasPreviousMediaItem() -> mc.seekToPreviousMediaItem()
      onPreviousVideo?.invoke() == true -> Unit
      else -> mc.seekTo(0L)
    }
  }

  /** Music modes: speed (tempo) and pitch are set separately, so slowing down does not deepen the voice. */
  fun setTempoPitch(tempo: Float, pitch: Float) {
    basePlaybackSpeed = tempo
    controller?.playbackParameters = androidx.media3.common.PlaybackParameters(tempo, pitch)
    _uiState.update { it.copy(playbackSpeed = tempo, isHoldBoostActive = false) }
  }

  fun pauseIfPlaying() {
    controller?.let { if (it.isPlaying) it.pause() }
  }

  fun playIfPaused() {
    controller?.let { if (!it.isPlaying) it.play() }
  }

  fun setPlaybackSpeed(speed: Float) {
    basePlaybackSpeed = speed
    controller?.setPlaybackSpeed(speed)
    _uiState.update { it.copy(playbackSpeed = speed, isHoldBoostActive = false) }
  }

  fun setHoldBoost(active: Boolean) {
    if (active == _uiState.value.isHoldBoostActive) return
    val targetSpeed = if (active) 2.0f else basePlaybackSpeed
    controller?.setPlaybackSpeed(targetSpeed)
    _uiState.update { it.copy(playbackSpeed = targetSpeed, isHoldBoostActive = active) }
  }

  fun toggleShuffle() {
    val next = !_uiState.value.shuffleEnabled
    controller?.shuffleModeEnabled = next
    _uiState.update { it.copy(shuffleEnabled = next) }
  }

  fun toggleRepeatOne() {
    val next = !_uiState.value.repeatOne
    controller?.repeatMode = if (next) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    _uiState.update { it.copy(repeatOne = next) }
  }

  fun toggleSubtitles() {
    val next = !_uiState.value.subtitlesEnabled
    controller?.let { mc ->
      val params =
        mc.trackSelectionParameters
          .buildUpon()
          .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !next)
          .apply {
            // Captions are no longer picked automatically, so name one when the CC button turns them on.
            if (next) {
              setPreferredTextLanguage(_uiState.value.currentItem?.subtitles?.firstOrNull()?.languageCode)
              setSelectUndeterminedTextLanguage(true)
            }
          }
          .build()
      mc.trackSelectionParameters = params
    }
    _uiState.update { it.copy(subtitlesEnabled = next) }
  }

  // ---- Quiet mode 🤫 ----

  private var quietOn = false
  private var subtitlesBeforeQuiet = false

  /**
   * Quiet mode: the video plays muted (or very low) and captions are switched on so they can float
   * over the picture. Turning it off brings the sound and the caption setting back as they were.
   */
  private var ducked = false
  /** Normal loudness: 1, or gentler in Bedtime mode. */
  private var baseVolume = 1f

  /** Bedtime mode: a gentler volume. */
  fun setBaseVolume(v: Float) {
    baseVolume = v.coerceIn(0.1f, 1f)
    val mc = controller ?: return
    if (!quietOn && !ducked) mc.volume = baseVolume
  }

  /** Together walkie-talkie: lower the video's sound while someone's voice clip plays. */
  fun setDuck(on: Boolean) {
    val mc = controller ?: return
    if (on == ducked) return
    ducked = on
    if (quietOn) return
    mc.volume = if (on) 0.22f * baseVolume else baseVolume
  }

  fun applyQuiet(on: Boolean, veryLow: Boolean) {
    val mc = controller ?: return
    if (on) {
      if (!quietOn) subtitlesBeforeQuiet = _uiState.value.subtitlesEnabled
      quietOn = true
      mc.volume = if (veryLow) 0.08f else 0f
      if (!_uiState.value.subtitlesEnabled) setSubtitles(true)
    } else if (quietOn) {
      quietOn = false
      mc.volume = baseVolume
      if (!subtitlesBeforeQuiet && _uiState.value.subtitlesEnabled) setSubtitles(false)
    }
  }

  /** Captions on or off, preferring the language chosen for YouTube, then English, then any. */
  fun setSubtitles(on: Boolean) {
    if (_uiState.value.subtitlesEnabled == on) return
    val subs = _uiState.value.currentItem?.subtitles.orEmpty()
    val wanted = com.example.core.NetSettings.region.value.language.substringBefore('-')
    val pick =
      subs.firstOrNull { it.languageCode.startsWith(wanted) && !it.label.contains("auto", true) }
        ?: subs.firstOrNull { it.languageCode.startsWith(wanted) }
        ?: subs.firstOrNull { it.languageCode.startsWith("en") }
        ?: subs.firstOrNull()
    controller?.let { mc ->
      mc.trackSelectionParameters =
        mc.trackSelectionParameters.buildUpon()
          .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !on)
          .apply {
            if (on) {
              setPreferredTextLanguage(pick?.languageCode)
              setSelectUndeterminedTextLanguage(true)
            }
          }
          .build()
    }
    _uiState.update { it.copy(subtitlesEnabled = on) }
  }

  /** Picks one caption track from the CC list (null = captions off). */
  fun selectSubtitle(track: com.example.plugins.SubtitleTrack?) {
    if (track == null) {
      setSubtitles(false)
      _uiState.update { it.copy(subtitleLabel = null) }
      return
    }
    controller?.let { mc ->
      val b =
        mc.trackSelectionParameters.buildUpon()
          .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
          .clearOverridesOfType(C.TRACK_TYPE_TEXT)
          .setPreferredTextLanguage(track.languageCode)
          .setSelectUndeterminedTextLanguage(true)
      // Captions in the same language (e.g. English and English auto) are told apart by their label.
      for (g in mc.currentTracks.groups) {
        if (g.type != C.TRACK_TYPE_TEXT) continue
        val i = (0 until g.length).firstOrNull { g.getTrackFormat(it).label == track.label } ?: continue
        b.setOverrideForType(androidx.media3.common.TrackSelectionOverride(g.mediaTrackGroup, i))
        break
      }
      mc.trackSelectionParameters = b.build()
    }
    _uiState.update { it.copy(subtitlesEnabled = true, subtitleLabel = track.label) }
  }

  fun selectQuality(quality: String) {
    val current = _uiState.value.currentItem
    val matched = current?.qualities?.firstOrNull { it.label == quality }
    if (matched != null) {
      switchQualityVariant(matched)
    } else {
      _uiState.update { it.copy(selectedQuality = quality) }
    }
  }

  fun setFavoriteState(isFavorite: Boolean) {
    _uiState.update { it.copy(isFavorite = isFavorite) }
  }

  fun toggleFavorite() {
    _uiState.update { it.copy(isFavorite = !it.isFavorite) }
  }

  fun setPlayerMode(mode: PlayerMode) {
    _uiState.update { it.copy(playerMode = mode) }
  }

  fun expandCurrentPlayer() {
    if (_uiState.value.currentItem != null) {
      setPlayerMode(PlayerMode.VIDEO_FULL)
    }
  }

  fun minimizeToMiniPlayer() {
    if (_uiState.value.currentItem != null) {
      setPlayerMode(PlayerMode.MINI)
    }
  }

  fun dismissPlayer() {
    emitCurrentProgressSnapshot()
    sleepTimerJob?.cancel()
    sleepTimerJob = null
    controller?.pause()
    controller?.clearMediaItems()
    _uiState.update {
      it.copy(
        currentItem = null,
        queue = emptyList(),
        currentIndex = 0,
        playerMode = PlayerMode.HIDDEN,
        isPlaying = false,
        isBuffering = false,
        isResolvingStream = false,
        videoWidth = 0,
        videoHeight = 0,
        positionMs = 0L,
        durationMs = 0L,
        sleepTimerRemainingMinutes = 0,
        relatedItems = emptyList(),
        isLoadingMoreRelated = false,
        activeComments = emptyList()
      )
    }
  }

  private fun emitCurrentProgressSnapshot() {
    val item = _uiState.value.currentItem ?: return
    val pos = controller?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.positionMs
    val dur = controller?.duration?.coerceAtLeast(0L) ?: _uiState.value.durationMs
    if (pos > 0L || dur > 0L) {
      onProgressSnapshot(item, pos, dur)
    }
  }

  private fun startProgressTicker() {
    progressJob?.cancel()
    progressJob =
      scope.launch(Dispatchers.Main) {
        var tickCount = 0
        while (isActive) {
          val mc = controller
          if (mc != null && _uiState.value.playerMode != PlayerMode.HIDDEN) {
            val pos = mc.currentPosition.coerceAtLeast(0L)
            val dur = mc.duration.coerceAtLeast(0L)
            val stateSnap = _uiState.value
            val extraSkip = studySkip
            if (mc.isPlaying && (stateSnap.sponsorBlockEnabled || extraSkip.isNotEmpty()) && stateSnap.sponsorSegments.isNotEmpty()) {
              val hit =
                stateSnap.sponsorSegments.firstOrNull { seg ->
                  seg.uuid != lastSkippedSegmentUuid &&
                    ((stateSnap.sponsorBlockEnabled && seg.category.lowercase() in stateSnap.activeSponsorCategories) || seg.category.lowercase() in extraSkip) &&
                    pos in seg.startMs until (seg.endMs - 400L).coerceAtLeast(seg.startMs)
                }
              if (hit != null) {
                lastSkippedSegmentUuid = hit.uuid
                lastSkipBannerTicks = 10
                mc.seekTo(hit.endMs)
                _uiState.update {
                  it.copy(
                    positionMs = hit.endMs,
                    lastSkippedSponsorCategory = formatSponsorCategory(hit.category)
                  )
                }
                delay(250L)
                continue
              }
            }
            if (lastSkipBannerTicks > 0) {
              lastSkipBannerTicks--
              if (lastSkipBannerTicks == 0) {
                _uiState.update { it.copy(lastSkippedSponsorCategory = null) }
              }
            }
            _uiState.update {
              it.copy(
                positionMs = pos,
                durationMs = if (dur > 0L) dur else it.durationMs
              )
            }
            tickCount++
            if (tickCount % 12 == 0 && mc.isPlaying) {
              emitCurrentProgressSnapshot()
            }
            // Every 20 s: started low on a weak connection? Climb back up when it's smooth.
            if (tickCount % 80 == 0) maybeStepUp()
            // Playing smoothly again: the next network hiccup gets its full set of quiet retries.
            if (tickCount % 40 == 0 && mc.isPlaying) netRetries = 0
          }
          delay(250L)
        }
      }
  }

  private fun formatSponsorCategory(raw: String): String =
    when (raw.lowercase()) {
      "sponsor" -> "Sponsor"
      "selfpromo" -> "Self-Promo"
      "interaction" -> "Like/Sub Reminder"
      "intro" -> "Intro"
      "outro" -> "Outro"
      "preview" -> "Preview"
      "filler" -> "Tangent/Filler"
      else -> "Sponsor Segment"
    }

  private fun PlexoMediaItem.toMedia3Item(): MediaItem {
    val metadataBuilder =
      MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(creator)
    if (!audioUri.isNullOrBlank()) {
      metadataBuilder.setExtras(
        android.os.Bundle().apply { putString("plexo_audio_uri", audioUri) }
      )
    }
    if (!thumbnailPath.isNullOrBlank()) {
      val artUri =
        if (thumbnailPath.startsWith("http")) Uri.parse(thumbnailPath)
        else Uri.parse("file://$thumbnailPath")
      metadataBuilder.setArtworkUri(artUri)
    }
    val subtitleConfigs =
      subtitles.map { sub ->
        MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
          .setMimeType(sub.mimeType)
          .setLanguage(sub.languageCode)
          .setLabel(sub.label)
          .build()
      }
    val parsedUri = Uri.parse(uri)
    return MediaItem.Builder()
      .setMediaId(id)
      .setUri(parsedUri)
      .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(parsedUri).build())
      .setMediaMetadata(metadataBuilder.build())
      .setSubtitleConfigurations(subtitleConfigs)
      .build()
  }
}

fun formatDurationMs(ms: Long): String {
  if (ms <= 0L) return "0:00"
  val totalSeconds = ms / 1000L
  val hours = totalSeconds / 3600L
  val minutes = (totalSeconds % 3600L) / 60L
  val seconds = totalSeconds % 60L
  return if (hours > 0L) {
    "%d:%02d:%02d".format(hours, minutes, seconds)
  } else {
    "%d:%02d".format(minutes, seconds)
  }
}
