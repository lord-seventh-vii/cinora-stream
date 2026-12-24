package com.example.player

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import kotlinx.coroutines.launch

class PlaybackService : MediaSessionService() {

  companion object {
    /** The app's one player, for things a MediaController can't do (Anime4K video effects). */
    @Volatile var exoPlayer: ExoPlayer? = null
  }

  private var mediaSession: MediaSession? = null
  private var lockJob: kotlinx.coroutines.Job? = null

  @OptIn(UnstableApi::class)
  override fun onCreate() {
    super.onCreate()

    // Tuned for ultra-fast playback startup and minimal rebuffer latency
    val fastLoadControl =
      DefaultLoadControl.Builder()
        .setBufferDurationsMs(
          // Keep 30 seconds to 2 minutes loaded ahead. Start after ~0.8 s is ready, and after a stall
          // wait for 3 s so playback doesn't stop-start every few seconds.
          /* minBufferMs = */ 30_000,
          /* maxBufferMs = */ 120_000,
          /* bufferForPlaybackMs = */ 500,
          /* bufferForPlaybackAfterRebufferMs = */ 2_000
        )
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()

    com.example.net.StreamHeaders.init(this)
    val httpFactory =
      DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(8_000)
        .setReadTimeoutMs(15_000)
        // Set as a default header (not setUserAgent) so a site's own User-Agent can replace it.
        .setDefaultRequestProperties(mapOf("User-Agent" to com.example.net.StreamHeaders.FALLBACK_UA))
    // Adds the headers a server needs (Referer, site-check cookies) to every request, HLS pieces included.
    val headerFactory =
      androidx.media3.datasource.ResolvingDataSource.Factory(httpFactory) { spec ->
        val extra = com.example.net.StreamHeaders.forUrl(spec.uri.toString())
        if (extra.isEmpty()) spec else spec.withAdditionalHeaders(extra)
      }
    // YouTube files are fetched in short pieces so YouTube never slows the stream down.
    // Recently watched pieces are kept on the phone, so going back plays instantly.
    val dataSourceFactory =
      DefaultDataSource.Factory(this, StreamCache.wrap(this, YouTubeChunkedDataSource.Factory(headerFactory)))
    val baseMediaSourceFactory = DefaultMediaSourceFactory(this).setDataSourceFactory(dataSourceFactory)

    val plexoMediaSourceFactory =
      object : MediaSource.Factory {
        override fun setDrmSessionManagerProvider(
          drmSessionManagerProvider: DrmSessionManagerProvider
        ): MediaSource.Factory {
          baseMediaSourceFactory.setDrmSessionManagerProvider(drmSessionManagerProvider)
          return this
        }

        override fun setLoadErrorHandlingPolicy(
          loadErrorHandlingPolicy: LoadErrorHandlingPolicy
        ): MediaSource.Factory {
          baseMediaSourceFactory.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
          return this
        }

        override fun getSupportedTypes(): IntArray = baseMediaSourceFactory.supportedTypes

        override fun createMediaSource(mediaItem: MediaItem): MediaSource {
          val extraAudio = mediaItem.mediaMetadata.extras?.getString("plexo_audio_uri")
          // Audio only: fetch just the sound stream, never the picture.
          if (AudioOnly.on.value && !extraAudio.isNullOrBlank() && extraAudio.startsWith("http")) {
            return baseMediaSourceFactory.createMediaSource(mediaItem.buildUpon().setUri(Uri.parse(extraAudio)).build())
          }
          val videoSource = baseMediaSourceFactory.createMediaSource(mediaItem)
          if (!extraAudio.isNullOrBlank() && extraAudio.startsWith("http")) {
            val audioItem = MediaItem.Builder().setUri(Uri.parse(extraAudio)).build()
            val audioSource = baseMediaSourceFactory.createMediaSource(audioItem)
            return MergingMediaSource(/* adjustPeriodTimeOffsets = */ true, videoSource, audioSource)
          }
          return videoSource
        }
      }

    val audioAttributes =
      AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        // Dolby Atmos / spatial audio phones render surround sound in 3D.
        .setSpatializationBehavior(
          if (com.example.core.CorePrefs.dolbySound.value) C.SPATIALIZATION_BEHAVIOR_AUTO else C.SPATIALIZATION_BEHAVIOR_NEVER
        )
        .build()

    // Music modes: all sound passes through one extra processing step before it reaches the speaker.
    val renderersFactory =
      object : androidx.media3.exoplayer.DefaultRenderersFactory(this) {
        override fun buildAudioSink(
          context: android.content.Context,
          enableFloatOutput: Boolean,
          enableAudioTrackPlaybackParams: Boolean
        ): androidx.media3.exoplayer.audio.AudioSink =
          androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
            .setAudioProcessors(arrayOf<androidx.media3.common.audio.AudioProcessor>(MusicFxProcessor()))
            .build()
      }

    // Off unless switched on in Settings: with it off, playback is exactly as it was before Music modes.
    val soundEngineOn =
      getSharedPreferences("plexo_feed", android.content.Context.MODE_PRIVATE).getBoolean("music_fx_engine", false)
    val player =
      // The custom sound engine broke playback, so the player always uses the standard sound path.
      // Decoder fallback: if the phone's chip can't open a very large format (4K/8K), try the next decoder.
      ExoPlayer.Builder(this, androidx.media3.exoplayer.DefaultRenderersFactory(this).setEnableDecoderFallback(true))
        .setMediaSourceFactory(plexoMediaSourceFactory)
        .setLoadControl(fastLoadControl)
        // The notification's Previous button: restart after 10 s, like the app's own button.
        .setMaxSeekToPreviousPositionMs(10_000L)
        .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
        .setHandleAudioBecomingNoisy(true)
        // Keeps the phone awake enough to keep streaming with the screen off.
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()
        .also {
          // Lets Android match the screen to the video's frame rate when it can do so without a flicker.
          it.videoChangeFrameRateStrategy = C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS
          // Files with several sound tracks (films on the phone): pick the Dolby Atmos / surround one first.
          if (com.example.core.CorePrefs.dolbySound.value) {
            it.trackSelectionParameters =
              it.trackSelectionParameters.buildUpon()
                .setPreferredAudioMimeTypes(
                  androidx.media3.common.MimeTypes.AUDIO_E_AC3_JOC,
                  androidx.media3.common.MimeTypes.AUDIO_AC4,
                  androidx.media3.common.MimeTypes.AUDIO_TRUEHD,
                  androidx.media3.common.MimeTypes.AUDIO_E_AC3,
                  androidx.media3.common.MimeTypes.AUDIO_AC3
                )
                .build()
          }
          it.addAnalyticsListener(PlaybackStats.listener)
        }
    exoPlayer = player
    Anime4K.init(this)
    // Music modes through the phone's own sound effects (safe: they sit after the player).
    SystemSoundFx.attach(player)
    player.addListener(
      object : androidx.media3.common.Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
          SystemSoundFx.attach(player)
        }
      }
    )

    val launchIntent =
      Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val pendingIntent =
      PendingIntent.getActivity(
        this,
        0,
        launchIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
      )

    // The service can start before the app screen (headset button with the app closed).
    com.example.core.Bloom.init(this)
    mediaSession =
      MediaSession.Builder(this, player)
        .setSessionActivity(pendingIntent)
        .setCallback(sessionCallback)
        .setCustomLayout(extraButtons(player))
        .build()
    // The lock-screen buttons switch on and off straight away.
    lockJob = kotlinx.coroutines.MainScope().launch {
      com.example.core.Bloom.lockExtras.collect { mediaSession?.setCustomLayout(extraButtons(player)) }
    }
    // Keeps the speed button's label right.
    player.addListener(
      object : androidx.media3.common.Player.Listener {
        override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) {
          mediaSession?.setCustomLayout(extraButtons(player))
        }
      }
    )
  }

  // ---- 1.2 Cascade: lock-screen buttons and headset presses ----

  private val cmdBack = androidx.media3.session.SessionCommand("cinora.back10", android.os.Bundle.EMPTY)
  private val cmdFwd = androidx.media3.session.SessionCommand("cinora.fwd10", android.os.Bundle.EMPTY)
  private val cmdSpeed = androidx.media3.session.SessionCommand("cinora.speed", android.os.Bundle.EMPTY)

  /** Back 10 s, forward 10 s and speed, on the lock screen and in the notification. */
  private fun extraButtons(player: androidx.media3.common.Player): List<androidx.media3.session.CommandButton> {
    if (!com.example.core.Bloom.lockExtras.value) return emptyList()
    return listOf(
      androidx.media3.session.CommandButton.Builder().setDisplayName("Back 10 seconds").setIconResId(com.example.R.drawable.ic_cin_back10).setSessionCommand(cmdBack).build(),
      androidx.media3.session.CommandButton.Builder().setDisplayName("Forward 10 seconds").setIconResId(com.example.R.drawable.ic_cin_fwd10).setSessionCommand(cmdFwd).build(),
      androidx.media3.session.CommandButton.Builder()
        .setDisplayName("Speed " + RemoteKeys.speedLabel(player.playbackParameters.speed))
        .setIconResId(com.example.R.drawable.ic_cin_speed).setSessionCommand(cmdSpeed).build()
    )
  }

  private var presses = 0
  private val pressHandler = android.os.Handler(android.os.Looper.getMainLooper())
  private val pressDone = Runnable {
    val p = exoPlayer
    val n = presses
    presses = 0
    if (p == null) return@Runnable
    val seek = com.example.core.Bloom.headset.value == "seek"
    when {
      n <= 1 -> if (p.isPlaying) p.pause() else { if (p.playbackState == androidx.media3.common.Player.STATE_IDLE) p.prepare(); p.play() }
      n == 2 -> if (seek) RemoteKeys.seekBy(10_000) else if (!RemoteKeys.next()) p.seekToNext()
      else -> if (seek) RemoteKeys.seekBy(-10_000) else if (!RemoteKeys.previous()) p.seekToPrevious()
    }
  }

  @OptIn(UnstableApi::class)
  private val sessionCallback =
    object : MediaSession.Callback {
      override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
        val cmds = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(cmdBack).add(cmdFwd).add(cmdSpeed).build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(cmds).build()
      }

      override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: androidx.media3.session.SessionCommand,
        args: android.os.Bundle
      ): com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.SessionResult> {
        when (customCommand.customAction) {
          cmdBack.customAction -> RemoteKeys.seekBy(-10_000)
          cmdFwd.customAction -> RemoteKeys.seekBy(10_000)
          cmdSpeed.customAction -> RemoteKeys.setSpeed(RemoteKeys.nextSpeed(session.player.playbackParameters.speed))
        }
        return com.google.common.util.concurrent.Futures.immediateFuture(androidx.media3.session.SessionResult(androidx.media3.session.SessionResult.RESULT_SUCCESS))
      }

      /** Headset button: count presses (one: play or pause; two and three: as chosen in Settings). */
      override fun onMediaButtonEvent(session: MediaSession, controllerInfo: MediaSession.ControllerInfo, intent: Intent): Boolean {
        if (com.example.core.Bloom.headset.value == "off") return false
        @Suppress("DEPRECATION")
        val e = intent.getParcelableExtra<android.view.KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return false
        if (e.keyCode != android.view.KeyEvent.KEYCODE_HEADSETHOOK && e.keyCode != android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) return false
        if (e.action == android.view.KeyEvent.ACTION_DOWN && e.repeatCount == 0) {
          presses++
          pressHandler.removeCallbacks(pressDone)
          pressHandler.postDelayed(pressDone, if (presses >= 3) 0L else 450L)
        }
        return true
      }
    }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
    return mediaSession
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    val player = mediaSession?.player
    // Swiped away from recents: with Background play off, the video stops (like YouTube).
    if (player != null && !com.example.core.CorePrefs.backgroundPlay.value) {
      player.pause()
      player.stop()
      PlayerControllerManager.lastState = null
      stopSelf()
      return
    }
    if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
      stopSelf()
    }
  }

  override fun onDestroy() {
    lockJob?.cancel()
    pressHandler.removeCallbacks(pressDone)
    exoPlayer = null
    SystemSoundFx.detach()
    mediaSession?.run {
      player.release()
      release()
      mediaSession = null
    }
    super.onDestroy()
  }
}
