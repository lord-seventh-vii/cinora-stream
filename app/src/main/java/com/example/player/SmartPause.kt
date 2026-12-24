package com.example.player

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.Executors

/**
 * Smart pause (Experimental Lab): the front camera checks a few times a second whether you are
 * looking at the screen. Look away and the video pauses; look back and it plays again.
 * Nothing is recorded or saved, and nothing leaves the phone.
 */
object SmartPause {
  private var prefs: SharedPreferences? = null
  private val _enabled = MutableStateFlow(false)
  val enabled: StateFlow<Boolean> = _enabled
  private val _eyes = MutableStateFlow(true)
  /** Also pause when the eyes stay closed (falling asleep). */
  val eyes: StateFlow<Boolean> = _eyes
  private val _agreed = MutableStateFlow(false)
  /** The pros and cons were shown and accepted once. */
  val agreed: StateFlow<Boolean> = _agreed

  /** Paused by Smart pause right now ("away" or "eyes"), for the note on screen. */
  val pausedReason = MutableStateFlow<String?>(null)

  /** Shown when Smart pause can't see a face yet, or stepped back for this video. */
  val note = MutableStateFlow<String?>(null)

  fun init(context: Context) {
    if (prefs != null) return
    val p = context.applicationContext.getSharedPreferences("smart_pause", Context.MODE_PRIVATE)
    prefs = p
    _enabled.value = p.getBoolean("on", false)
    _eyes.value = p.getBoolean("eyes", true)
    _agreed.value = p.getBoolean("agreed", false)
  }

  fun setEnabled(on: Boolean) { _enabled.value = on; prefs?.edit()?.putBoolean("on", on)?.apply(); if (!on) pausedReason.value = null }
  fun setEyes(on: Boolean) { _eyes.value = on; prefs?.edit()?.putBoolean("eyes", on)?.apply() }
  fun setAgreed() { _agreed.value = true; prefs?.edit()?.putBoolean("agreed", true)?.apply() }

  fun hasCamera(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

  const val AWAY_MS = 1_000L
  const val EYES_MS = 3_000L
  const val BACK_MS = 350L
  const val REWIND_MS = 2_000L
  /** After you press play yourself, Smart pause waits this long before it may pause. */
  const val GRACE_MS = 3_000L
  /** Paused this many times soon after you pressed play: it steps back for this video. */
  const val GIVE_UP_PAUSES = 3
  const val GIVE_UP_WINDOW_MS = 30_000L
}

/**
 * Runs while [active] (full player open, on screen). Calls [onPause] when you look away or your
 * eyes stay closed, and [onResume] when you look back, only if Smart pause did the pausing.
 */
@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
@Composable
fun SmartPauseWatcher(active: Boolean, isPlaying: Boolean, onPause: () -> Unit, onResume: () -> Unit) {
  val context = LocalContext.current
  SmartPause.init(context)
  val on by SmartPause.enabled.collectAsState()
  val eyesOn by SmartPause.eyes.collectAsState()
  val reason by SmartPause.pausedReason.collectAsState()
  val run = active && on && SmartPause.hasCamera(context)
  val playing by rememberUpdatedState(isPlaying)
  val pause by rememberUpdatedState(onPause)
  val resume by rememberUpdatedState(onResume)
  val eyesCheck by rememberUpdatedState(eyesOn)

  // Pressed play by hand: Smart pause lets go and gives a few seconds before it may pause again.
  val playedAt = remember { longArrayOf(0L) }
  val stepBack = remember { mutableStateOf(false) }
  LaunchedEffect(isPlaying) {
    if (isPlaying) {
      SmartPause.pausedReason.value = null
      playedAt[0] = System.currentTimeMillis()
    }
  }
  LaunchedEffect(run) { if (!run) { SmartPause.pausedReason.value = null; SmartPause.note.value = null; stepBack.value = false } }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(run, lifecycleOwner) {
    if (!run) return@DisposableEffect onDispose { }
    // If face detection can't start on this phone, Smart pause turns itself off instead of crashing.
    val detector = runCatching {
      FaceDetection.getClient(
        FaceDetectorOptions.Builder()
          .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
          .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
          .setMinFaceSize(0.08f)
          .build()
      )
    }.getOrNull()
    if (detector == null) {
      SmartPause.setEnabled(false)
      android.widget.Toast.makeText(context, "Smart pause couldn't start on this phone, so it was turned off", android.widget.Toast.LENGTH_LONG).show()
      return@DisposableEffect onDispose { }
    }
    val executor = Executors.newSingleThreadExecutor()
    val startedAt = System.currentTimeMillis()
    var lastLooking = startedAt
    var lookingSince = 0L
    var eyesClosedSince = 0L
    var lastFrame = 0L
    var provider: ProcessCameraProvider? = null
    var disposed = false
    // Smart pause never pauses until it has actually seen your face in this session.
    var seenFace = false
    var warned = false
    val recentPauses = ArrayDeque<Long>()
    stepBack.value = false
    SmartPause.note.value = null
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    fun post(block: () -> Unit) = main.post { if (!disposed) block() }

    fun mayPause(now: Long): Boolean {
      if (!seenFace || stepBack.value) return false
      if (now - playedAt[0] < SmartPause.GRACE_MS) return false
      return playing && SmartPause.pausedReason.value == null
    }

    fun didPause(now: Long) {
      // Paused again and again right after you pressed play: it is getting it wrong, so step back.
      while (recentPauses.isNotEmpty() && now - recentPauses.first() > SmartPause.GIVE_UP_WINDOW_MS) recentPauses.removeFirst()
      recentPauses.addLast(now)
      if (recentPauses.size >= SmartPause.GIVE_UP_PAUSES) {
        stepBack.value = true
        SmartPause.note.value = "Smart pause is having trouble seeing you, so it's off for this video"
      }
    }

    fun onResult(looking: Boolean, eyesClosed: Boolean, dark: Boolean) {
      val now = System.currentTimeMillis()
      if (looking) {
        if (!seenFace) SmartPause.note.value = null
        seenFace = true
      } else if (!seenFace && !warned && now - startedAt > 6_000) {
        warned = true
        SmartPause.note.value = "Smart pause can't see your face yet, so it won't pause"
      }
      // Too dark to see: never pause by guesswork.
      if (dark) { lastLooking = now; eyesClosedSince = 0L; return }
      if (looking && !eyesClosed) {
        lastLooking = now
        eyesClosedSince = 0L
        if (lookingSince == 0L) lookingSince = now
        if (SmartPause.pausedReason.value != null && now - lookingSince >= SmartPause.BACK_MS) {
          SmartPause.pausedReason.value = null
          resume()
        }
        return
      }
      lookingSince = 0L
      if (looking && eyesClosed) {
        lastLooking = now
        if (!eyesCheck) return
        if (eyesClosedSince == 0L) eyesClosedSince = now
        if (mayPause(now) && now - eyesClosedSince >= SmartPause.EYES_MS) {
          SmartPause.pausedReason.value = "eyes"
          didPause(now)
          pause()
        }
        return
      }
      eyesClosedSince = 0L
      if (mayPause(now) && now - lastLooking >= SmartPause.AWAY_MS && now - playedAt[0] >= SmartPause.GRACE_MS + SmartPause.AWAY_MS - 1) {
        SmartPause.pausedReason.value = "away"
        didPause(now)
        pause()
      }
    }

    val analysis = ImageAnalysis.Builder()
      .setResolutionSelector(
        ResolutionSelector.Builder()
          .setResolutionStrategy(ResolutionStrategy(android.util.Size(320, 240), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
          .build()
      )
      .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
      .build()
    // Follow the screen's turn (portrait or full-screen landscape), so your face reaches the
    // detector the right way up.
    fun displayRotation(): Int =
      runCatching {
        @Suppress("DEPRECATION")
        (context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.rotation
      }.getOrDefault(android.view.Surface.ROTATION_0)
    analysis.targetRotation = displayRotation()
    val turnWatch = object : android.view.OrientationEventListener(context) {
      override fun onOrientationChanged(o: Int) {
        val r = displayRotation()
        if (analysis.targetRotation != r) analysis.targetRotation = r
      }
    }
    runCatching { if (turnWatch.canDetectOrientation()) turnWatch.enable() }
    analysis.setAnalyzer(executor) { proxy ->
      val now = System.currentTimeMillis()
      val media = proxy.image
      // About 3 checks a second is enough, and kind to the battery.
      if (media == null || now - lastFrame < 300) { proxy.close(); return@setAnalyzer }
      lastFrame = now
      // Brightness of the picture (sampled), to know when it's too dark to judge.
      val dark = runCatching {
        val buf = proxy.planes[0].buffer
        var sum = 0L; var n = 0
        var i = 0
        while (i < buf.limit()) { sum += (buf.get(i).toInt() and 0xFF); n++; i += 97 }
        n > 0 && sum / n < 35
      }.getOrDefault(false)
      val input = runCatching { InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees) }.getOrNull()
      if (input == null) { proxy.close(); return@setAnalyzer }
      val task = runCatching { detector.process(input) }.getOrNull()
      if (task == null) { proxy.close(); return@setAnalyzer }
      task
        .addOnSuccessListener { faces ->
          if (disposed) return@addOnSuccessListener
          val f = faces.maxByOrNull { it.boundingBox.width() }
          val looking = f != null && kotlin.math.abs(f.headEulerAngleY) < 40f && kotlin.math.abs(f.headEulerAngleX) < 35f
          val l = f?.leftEyeOpenProbability
          val r = f?.rightEyeOpenProbability
          val closed = l != null && r != null && l < 0.15f && r < 0.15f
          val d = dark && f == null
          post { onResult(looking, closed, d) }
        }
        // The face model may still be downloading: no answer means no pause.
        .addOnCompleteListener { runCatching { proxy.close() } }
    }
    val future = ProcessCameraProvider.getInstance(context)
    future.addListener({
      if (disposed) return@addListener
      runCatching {
        val p = future.get()
        provider = p
        p.unbind(analysis)
        p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
      }
    }, ContextCompat.getMainExecutor(context))
    onDispose {
      disposed = true
      runCatching { turnWatch.disable() }
      SmartPause.note.value = null
      runCatching { provider?.unbind(analysis) }
      runCatching { analysis.clearAnalyzer() }
      runCatching { detector.close() }
      executor.shutdown()
    }
  }

  val note by SmartPause.note.collectAsState()
  if (run && reason == null && note != null) {
    LaunchedEffect(note) { kotlinx.coroutines.delay(4_000); SmartPause.note.value = null }
    Popup(alignment = Alignment.TopCenter) {
      Row(
        Modifier.padding(top = 56.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Icon(Icons.Rounded.Visibility, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text("  " + note!!, color = Color.White, style = MaterialTheme.typography.labelLarge)
      }
    }
  }

  // The note on screen while Smart pause has paused the video.
  if (run && reason != null) {
    Popup(alignment = Alignment.TopCenter) {
      Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 56.dp)) {
        Row(
          Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 14.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Icon(Icons.Rounded.Visibility, null, tint = Color.White, modifier = Modifier.size(18.dp))
          Text(
            if (reason == "eyes") "  Paused · eyes closed. Open them to play" else "  Paused · look back to play",
            color = Color.White, style = MaterialTheme.typography.labelLarge
          )
        }
        com.example.ui.TipOnce(
          "smartpause",
          "Smart pause paused the video because you looked away. Look at the screen and it plays again, 2 seconds back. Turn it off in the player menu.",
          modifier = Modifier.padding(top = 8.dp)
        )
      }
    }
  }
}

/** The Experimental Lab card: switch, pros and cons shown before turning on, then the camera permission. */
@Composable
fun SmartPauseSettings() {
  val context = LocalContext.current
  SmartPause.init(context)
  val on by SmartPause.enabled.collectAsState()
  val eyes by SmartPause.eyes.collectAsState()
  var explain by remember { mutableStateOf(false) }
  var denied by remember { mutableStateOf(false) }
  val colors = MaterialTheme.colorScheme
  val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) { SmartPause.setAgreed(); SmartPause.setEnabled(true); denied = false } else denied = true
  }
  com.example.ui.theme.PlexoSurfaceCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF8B5CF6).copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
          Icon(Icons.Rounded.Visibility, null, tint = Color(0xFF8B5CF6), modifier = Modifier.size(22.dp))
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
          Text("Smart pause", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
          Text("Look away and the video pauses. Look back and it plays", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Switch(checked = on, onCheckedChange = { want -> if (!want) SmartPause.setEnabled(false) else explain = true })
      }
      if (on) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text("Pause when my eyes close", style = MaterialTheme.typography.bodyLarge)
            Text("Eyes closed for about 3 seconds, for falling asleep while watching", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
          }
          Switch(checked = eyes, onCheckedChange = { SmartPause.setEyes(it) })
        }
        Text("Turn it on or off quickly from the player menu.", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
      }
      if (denied) Text("Camera access was not allowed, so Smart pause stays off. You can allow it in Android Settings → Apps → Cinora → Permissions.", style = MaterialTheme.typography.bodySmall, color = colors.error)
    }
  }
  if (explain) {
    AlertDialog(
      onDismissRequest = { explain = false },
      title = { Text("Before you turn on Smart pause") },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("What it does", style = MaterialTheme.typography.titleSmall)
          Text("While the full player is open, the front camera checks a few times a second whether you're looking at the screen. Look away for about 1 second and the video pauses. Look back and it plays again, 2 seconds back. It can also pause when your eyes stay closed for about 3 seconds.", style = MaterialTheme.typography.bodySmall)
          Text("Privacy", style = MaterialTheme.typography.titleSmall)
          Text("Nothing is recorded or saved, and nothing leaves your phone. The camera is only used while the full player is open, never in the mini player, picture-in-picture, background play or with the screen off.", style = MaterialTheme.typography.bodySmall)
          Text("Good to know", style = MaterialTheme.typography.titleSmall)
          listOf(
            "Android shows a green camera dot while it's on. That's normal.",
            "It uses a little extra battery.",
            "It needs light on your face. In a dark room it doesn't pause at all.",
            "When watching with others, it may pause if you look away even though they're watching. Turn it off from the player menu.",
            "It needs Google Play services. The face model downloads once, in the background.",
            "Cinora asks for camera access next."
          ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        }
      },
      confirmButton = {
        Button(onClick = {
          explain = false
          if (SmartPause.hasCamera(context)) { SmartPause.setAgreed(); SmartPause.setEnabled(true) }
          else ask.launch(Manifest.permission.CAMERA)
        }) { Text("Turn on") }
      },
      dismissButton = { TextButton(onClick = { explain = false }) { Text("Not now") } }
    )
  }
}
