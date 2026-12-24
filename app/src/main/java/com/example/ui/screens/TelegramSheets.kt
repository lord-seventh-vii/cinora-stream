package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.telegram.TgChat
import com.example.telegram.TgStage
import com.example.telegram.TgUi

val TelegramBlue = Color(0xFF2AABEE)

@Composable
private fun TgField(
  value: String,
  onChange: (String) -> Unit,
  placeholder: String,
  keyboard: KeyboardType = KeyboardType.Text,
  secret: Boolean = false,
  onDone: () -> Unit = {}
) {
  Box(
    modifier =
      Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).padding(horizontal = 16.dp),
    contentAlignment = Alignment.CenterStart
  ) {
    if (value.isEmpty()) Text(placeholder, color = MaterialTheme.colorScheme.onSurfaceVariant)
    BasicTextField(
      value = value,
      onValueChange = onChange,
      singleLine = true,
      textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
      cursorBrush = SolidColor(TelegramBlue),
      visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
      keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Done),
      keyboardActions = KeyboardActions(onDone = { onDone() }),
      modifier = Modifier.fillMaxWidth()
    )
  }
}

@Composable
private fun TgButton(label: String, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
  Button(
    onClick = onClick,
    enabled = enabled && !busy,
    modifier = Modifier.fillMaxWidth().height(50.dp),
    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = TelegramBlue, contentColor = Color.White)
  ) {
    if (busy) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White) else Text(label)
  }
}

@Composable
private fun Muted(text: String) {
  Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Settings → Account → Telegram: download, keys, phone, code, password, and log out. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelegramSheet(
  ui: TgUi,
  onDownload: () -> Unit,
  onSaveKeys: (String, String) -> Unit,
  onPhone: (String) -> Unit,
  onCode: (String) -> Unit,
  onPassword: (String) -> Unit,
  onEmail: (String) -> Unit,
  onEmailCode: (String) -> Unit,
  onRestart: () -> Unit,
  onLogOut: () -> Unit,
  onForgetKeys: () -> Unit,
  onPickChat: (() -> Unit)? = null,
  onDismiss: () -> Unit
) {
  val context = LocalContext.current
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(TelegramBlue), contentAlignment = Alignment.Center) {
          Text("✈", color = Color.White, style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.padding(start = 12.dp)) {
          Text("Telegram", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
          Text("Chat under the video in Together rooms", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }

      when (ui.stage) {
        TgStage.UNSUPPORTED -> Muted("Telegram isn't available on this phone's processor type.")
        TgStage.NEEDS_DOWNLOAD -> {
          Muted("Telegram needs a one-time download of about 20 MB. It stays on this phone, so the Cinora app itself stays small.")
          TgButton("Download Telegram (20 MB)", onClick = onDownload)
        }
        TgStage.DOWNLOADING -> {
          Muted("Downloading Telegram… ${(ui.progress * 100).toInt()}%")
          LinearProgressIndicator(progress = { ui.progress }, modifier = Modifier.fillMaxWidth(), color = TelegramBlue)
        }
        TgStage.NEEDS_KEYS -> {
          var id by remember { mutableStateOf("") }
          var hash by remember { mutableStateOf("") }
          Muted("One-time setup. Telegram gives every app its own key, free:")
          Text(
            "1. Open my.telegram.org and log in with your number\n2. Tap \"API development tools\"\n3. Fill in any app name (e.g. Cinora) and create\n4. Copy App api_id and App api_hash here",
            style = MaterialTheme.typography.bodyMedium
          )
          OutlinedButton(
            onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://my.telegram.org/apps"))) } },
            modifier = Modifier.fillMaxWidth()
          ) { Text("Open my.telegram.org") }
          TgField(id, { id = it.filter { c -> c.isDigit() }.take(12) }, "App api_id (numbers)", KeyboardType.Number)
          TgField(hash, { hash = it.trim().take(64) }, "App api_hash")
          TgButton("Save and continue", enabled = id.isNotBlank() && hash.length >= 16) { onSaveKeys(id, hash) }
        }
        TgStage.STARTING -> {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = TelegramBlue)
            Muted("Connecting to Telegram…")
          }
        }
        TgStage.WAIT_PHONE -> {
          var phone by remember { mutableStateOf("+") }
          Muted("Log in with your Telegram phone number.")
          TgField(phone, { phone = it.take(20) }, "+91 98765 43210", KeyboardType.Phone) { onPhone(phone) }
          TgButton("Send code", enabled = phone.length > 6, busy = ui.busy) { onPhone(phone) }
        }
        TgStage.WAIT_CODE -> {
          var code by remember { mutableStateOf("") }
          Muted(ui.hint.ifBlank { "Telegram sent you a code." })
          TgField(code, { code = it.filter { c -> c.isDigit() }.take(8) }, "Code", KeyboardType.Number) { onCode(code) }
          TgButton("Log in", enabled = code.length >= 4, busy = ui.busy) { onCode(code) }
          TextButton(onClick = onRestart) { Text("Wrong number? Start again") }
        }
        TgStage.WAIT_PASSWORD -> {
          var pw by remember { mutableStateOf("") }
          Muted("Your account has two-step verification. Enter your Telegram password." + if (ui.hint.isNotBlank()) "\nHint: ${ui.hint}" else "")
          TgField(pw, { pw = it }, "Password", KeyboardType.Password, secret = true) { onPassword(pw) }
          TgButton("Log in", enabled = pw.isNotBlank(), busy = ui.busy) { onPassword(pw) }
        }
        TgStage.WAIT_EMAIL -> {
          var email by remember { mutableStateOf("") }
          Muted("Telegram asks for an email address for this login.")
          TgField(email, { email = it.trim() }, "you@example.com", KeyboardType.Email) { onEmail(email) }
          TgButton("Continue", enabled = email.contains("@"), busy = ui.busy) { onEmail(email) }
        }
        TgStage.WAIT_EMAIL_CODE -> {
          var code by remember { mutableStateOf("") }
          Muted("Enter the code Telegram emailed you.")
          TgField(code, { code = it.trim().take(12) }, "Email code", KeyboardType.Number) { onEmailCode(code) }
          TgButton("Log in", enabled = code.isNotBlank(), busy = ui.busy) { onEmailCode(code) }
        }
        TgStage.WAIT_OTHER -> {
          TextButton(onClick = onRestart) { Text("Start again") }
        }
        TgStage.READY -> {
          Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(TelegramBlue.copy(alpha = 0.12f)).padding(14.dp)
          ) {
            Column {
              Text("Logged in", style = MaterialTheme.typography.labelLarge, color = TelegramBlue)
              Text(ui.me.ifBlank { "Telegram account" }, style = MaterialTheme.typography.titleMedium)
              if (ui.linkedChatTitle.isNotBlank()) {
                Text("Together chat: ${ui.linkedChatTitle}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
            }
          }
          if (onPickChat != null) TgButton(if (ui.linkedChatTitle.isBlank()) "Pick a chat for Together" else "Change Together chat", onClick = onPickChat)
          OutlinedButton(onClick = onLogOut, modifier = Modifier.fillMaxWidth(), enabled = !ui.busy) { Text("Log out / switch account") }
          TextButton(onClick = onForgetKeys) { Text("Log out and remove the api key") }
        }
      }
      ui.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
    }
  }
}

/** Pick which Telegram chat or group is used as the chat of Together rooms. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelegramChatPickerSheet(
  chats: List<TgChat>,
  linkedId: Long,
  onLoad: () -> Unit,
  onPick: (TgChat) -> Unit,
  onUnlink: () -> Unit,
  onDismiss: () -> Unit
) {
  LaunchedEffect(Unit) { onLoad() }
  var query by remember { mutableStateOf("") }
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Text("Pick a Telegram chat", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
      Muted("Room messages go to this chat and its replies show under the video. Friends can reply from the normal Telegram app.")
      TgField(query, { query = it }, "Search chats")
      val shown = chats.filter { query.isBlank() || it.title.contains(query, ignoreCase = true) }
      LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (chats.isEmpty()) item {
          Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = TelegramBlue)
            Muted("Loading your chats…")
          }
        }
        items(shown, key = { it.id }) { c ->
          val selected = c.id == linkedId
          Row(
            modifier =
              Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(if (selected) TelegramBlue.copy(alpha = 0.14f) else Color.Transparent)
                .clickable { onPick(c); onDismiss() }
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(TelegramBlue.copy(alpha = 0.85f)), contentAlignment = Alignment.Center) {
              Text(c.title.take(1).uppercase(), color = Color.White, style = MaterialTheme.typography.titleMedium)
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
              Text(c.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(c.kind, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) Text("✓", color = TelegramBlue, style = MaterialTheme.typography.titleLarge)
          }
        }
      }
      if (linkedId != 0L) {
        OutlinedButton(onClick = { onUnlink(); onDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Stop using Telegram for room chat") }
      }
    }
  }
}
