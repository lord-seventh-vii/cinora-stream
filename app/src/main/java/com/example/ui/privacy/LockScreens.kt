package com.example.ui.privacy

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.Bloom
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** App lock: locks when the app opens, and again after it has been away for 30 seconds. */
object AppLockState {
  private val _locked = MutableStateFlow(false)
  val locked: StateFlow<Boolean> = _locked.asStateFlow()
  private var stoppedAt = 0L
  private var started = false

  fun onStart() {
    if (!Bloom.appLock.value) { _locked.value = false; started = true; return }
    if (!started || System.currentTimeMillis() - stoppedAt > 30_000L) _locked.value = true
    started = true
  }

  fun onStop() { stoppedAt = System.currentTimeMillis() }

  fun unlock() { _locked.value = false }
}

/** Fingerprint (or face) with the phone's own prompt, Android 9 and newer. */
fun askBiometric(activity: Activity, title: String, onOk: () -> Unit) {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
  runCatching {
    val exec = activity.mainExecutor
    val prompt =
      android.hardware.biometrics.BiometricPrompt.Builder(activity)
        .setTitle(title)
        .setNegativeButton("Use PIN", exec) { _, _ -> }
        .build()
    prompt.authenticate(
      android.os.CancellationSignal(),
      exec,
      object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) { onOk() }
      }
    )
  }
}

/** Four-digit PIN pad. */
@Composable
fun PinPad(dark: Boolean = true, error: Boolean = false, onPin: (String) -> Unit) {
  var pin by remember { mutableStateOf("") }
  val ink = if (dark) Color.White else MaterialTheme.colorScheme.onSurface
  LaunchedEffect(error) { if (error) pin = "" }
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
      repeat(4) { i ->
        Box(
          Modifier.size(14.dp).clip(CircleShape)
            .background(if (i < pin.length) ink else Color.Transparent)
            .border(1.5.dp, if (error) Color(0xFFEF4444) else ink.copy(alpha = 0.7f), CircleShape)
        )
      }
    }
    Spacer(Modifier.height(24.dp))
    val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫")
    keys.chunked(3).forEach { row ->
      Row(horizontalArrangement = Arrangement.spacedBy(18.dp), modifier = Modifier.padding(vertical = 7.dp)) {
        row.forEach { k ->
          Box(
            Modifier.size(68.dp).clip(CircleShape)
              .background(if (k.isEmpty()) Color.Transparent else ink.copy(alpha = 0.09f))
              .clickable(enabled = k.isNotEmpty()) {
                if (k == "⌫") pin = pin.dropLast(1)
                else if (pin.length < 4) {
                  pin += k
                  if (pin.length == 4) { val p = pin; pin = ""; onPin(p) }
                }
              },
            contentAlignment = Alignment.Center
          ) { Text(k, color = ink, fontSize = 24.sp, fontWeight = FontWeight.Medium) }
        }
      }
    }
  }
}

/** Full-screen lock shown over the app. */
@Composable
fun AppLockScreen() {
  val context = LocalContext.current
  var wrong by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) { (context as? Activity)?.let { askBiometric(it, "Unlock Cinora") { AppLockState.unlock() } } }
  LaunchedEffect(wrong) { if (wrong) { delay(700); wrong = false } }
  Box(Modifier.fillMaxSize().background(Color(0xFF0B0E14)).clickable(enabled = true, onClick = {}), contentAlignment = Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text("🔒", fontSize = 40.sp)
      Spacer(Modifier.height(10.dp))
      Text("Cinora is locked", color = Color.White, style = MaterialTheme.typography.titleLarge)
      Text(if (wrong) "Wrong PIN, try again" else "Enter your PIN", color = if (wrong) Color(0xFFEF4444) else Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(top = 4.dp, bottom = 26.dp))
      PinPad(error = wrong) { p -> if (Bloom.checkPin("app", p)) AppLockState.unlock() else wrong = true }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        TextButton(onClick = { (context as? Activity)?.let { askBiometric(it, "Unlock Cinora") { AppLockState.unlock() } } }, modifier = Modifier.padding(top = 12.dp)) {
          Text("Use fingerprint", color = Color.White)
        }
      }
    }
  }
}

/** Kids lock: today's time is used up. A parent's PIN gives more time or turns Kids lock off. */
@Composable
fun KidsTimeUpScreen() {
  var wrong by remember { mutableStateOf(false) }
  var askPin by remember { mutableStateOf(false) }
  LaunchedEffect(wrong) { if (wrong) { delay(700); wrong = false } }
  Box(Modifier.fillMaxSize().background(Color(0xFF14213D)).clickable(enabled = true, onClick = {}), contentAlignment = Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
      Text("🌙", fontSize = 46.sp)
      Spacer(Modifier.height(10.dp))
      Text("That's all for today", color = Color.White, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
      Text("Today's watching time is used up. See you tomorrow!", color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, bottom = 26.dp))
      if (askPin) {
        Text(if (wrong) "Wrong PIN" else "Parent PIN for 30 more minutes", color = if (wrong) Color(0xFFEF4444) else Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(bottom = 16.dp))
        PinPad(error = wrong) { p -> if (Bloom.checkPin("kids", p)) Bloom.giveKidsMinutes(30) else wrong = true }
      } else {
        TextButton(onClick = { askPin = true }) { Text("I'm a parent", color = Color.White) }
      }
    }
  }
}

/** Asks for a PIN before something protected (Settings in Kids lock, turning a lock off). */
@Composable
fun PinGateDialog(which: String, title: String, onDismiss: () -> Unit, onOk: () -> Unit) {
  var wrong by remember { mutableStateOf(false) }
  LaunchedEffect(wrong) { if (wrong) { delay(700); wrong = false } }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 8.dp)) {
        if (wrong) Text("Wrong PIN", color = Color(0xFFEF4444), modifier = Modifier.padding(bottom = 8.dp))
        PinPad(dark = false, error = wrong) { p -> if (Bloom.checkPin(which, p)) onOk() else wrong = true }
      }
    },
    confirmButton = {},
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
  )
}

/** Choose a new four-digit PIN: type it, then type it again. */
@Composable
fun PinSetupDialog(title: String, onDismiss: () -> Unit, onSet: (String) -> Unit) {
  var first by remember { mutableStateOf<String?>(null) }
  var mismatch by remember { mutableStateOf(false) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 8.dp)) {
        Text(
          when { mismatch -> "Those didn't match. Start again."; first == null -> "Choose a 4-digit PIN"; else -> "Type it again" },
          color = if (mismatch) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(bottom = 12.dp)
        )
        PinPad(dark = false, error = mismatch) { p ->
          val f = first
          if (f == null) { first = p; mismatch = false }
          else if (f == p) onSet(p)
          else { first = null; mismatch = true }
        }
      }
    },
    confirmButton = {},
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
  )
}
