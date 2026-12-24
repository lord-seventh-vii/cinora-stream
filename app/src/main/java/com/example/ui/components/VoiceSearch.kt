package com.example.ui.components

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Voice search with the phone's own speech recogniser (no microphone permission needed in Cinora).
 * Returns null when the phone has no speech recogniser, so the mic button can stay hidden.
 */
@Composable
fun rememberVoiceSearch(onResult: (String) -> Unit): (() -> Unit)? {
  val context = LocalContext.current
  val intent = remember {
    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
      .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
      .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say what you want to watch")
      .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
  }
  val available = remember { runCatching { intent.resolveActivity(context.packageManager) != null }.getOrDefault(false) }
  val launcher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
      if (r.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
      val said = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
      if (!said.isNullOrBlank()) onResult(said)
    }
  if (!available) return null
  return {
    runCatching { launcher.launch(intent) }.onFailure { Toast.makeText(context, "Voice search isn't available on this phone", Toast.LENGTH_SHORT).show() }
  }
}
