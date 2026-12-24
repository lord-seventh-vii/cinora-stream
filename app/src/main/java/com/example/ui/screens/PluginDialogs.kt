package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.plugins.AdAndPopupBlocker
import com.example.plugins.InstalledPlugin
import com.example.plugins.PluginCapability
import com.example.plugins.PluginEngineType
import com.example.plugins.PluginManifest
import com.example.plugins.SponsorBlockCategory
import com.example.plugins.YouTubePluginEngine
import com.example.ui.theme.PlexoSurfaceCard
import java.io.ByteArrayInputStream

@Composable
fun PluginApprovalDialog(
  manifest: PluginManifest,
  onApprove: (List<String>, List<PluginCapability>) -> Unit,
  onDismiss: () -> Unit
) {
  val colors = MaterialTheme.colorScheme
  var selectedCapabilities by remember(manifest.id) { mutableStateOf(manifest.capabilities.toSet()) }

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Icon(Icons.Filled.Shield, contentDescription = null, tint = colors.primary) },
    title = { Text("Approve Plugin: ${manifest.name}") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Text(
          text = manifest.description.ifBlank { "External plugin manifest v${manifest.version}" },
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant
        )
        PlexoSurfaceCard(cornerRadius = 16.dp, highlighted = true) {
          Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Filled.Public, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
              Text("Allowed Domains Only", style = MaterialTheme.typography.titleSmall)
            }
            Spacer(modifier = Modifier.height(4.dp))
            manifest.allowedDomains.forEach { domain ->
              Text(if (domain == "*") "• Any website (this plugin asks to reach any site)" else "• $domain", style = MaterialTheme.typography.bodySmall, color = colors.onSurface)
            }
          }
        }
        Text("Requested Capabilities", style = MaterialTheme.typography.titleSmall)
        manifest.capabilities.forEach { cap ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Checkbox(
              checked = cap in selectedCapabilities,
              onCheckedChange = { checked ->
                selectedCapabilities =
                  if (checked) selectedCapabilities + cap else selectedCapabilities - cap
              }
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(cap.label, style = MaterialTheme.typography.labelLarge)
              Text(cap.description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
          }
        }
        Text(
          text = "Strict Sandbox: This plugin cannot read your phone files, contacts, or unapproved websites.",
          style = MaterialTheme.typography.labelSmall,
          color = colors.primary
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onApprove(manifest.allowedDomains, selectedCapabilities.toList()) },
        modifier = Modifier.testTag("plugin_approve_confirm_btn")
      ) {
        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Install")
      }
    },
    dismissButton = {
      OutlinedButton(onClick = onDismiss, modifier = Modifier.testTag("plugin_approve_cancel_btn")) {
        Text("Cancel")
      }
    }
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PluginPermissionInspectorDialog(
  plugin: InstalledPlugin,
  onToggleCapability: (PluginCapability) -> Unit,
  onSelectDefaultQuality: (String) -> Unit,
  onToggleSponsorBlock: (Boolean) -> Unit,
  onToggleSponsorCategory: (String) -> Unit,
  onOpenLogin: () -> Unit,
  onGoogleSignOut: () -> Unit,
  onBrowseWebsite: (() -> Unit)? = null,
  onExportJson: () -> String,
  onUninstall: () -> Unit,
  onDismiss: () -> Unit
) {
  val colors = MaterialTheme.colorScheme
  val clipboard = LocalClipboardManager.current
  var copiedJson by remember(plugin.manifest.id) { mutableStateOf(false) }
  val qualityOptions = remember { listOf("Auto", "2160p (4K)", "1440p (2K)", "1080p", "720p", "480p", "360p") }
  val supportsSponsorBlock =
    PluginCapability.SKIP_SEGMENTS in plugin.manifest.capabilities ||
      plugin.manifest.engineType == PluginEngineType.YOUTUBE
  val isYouTube = plugin.manifest.engineType == PluginEngineType.YOUTUBE

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Icon(Icons.Filled.Settings, contentDescription = null, tint = colors.primary) },
    title = { Text("${plugin.manifest.name} Settings") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Text(
          text = "Version ${plugin.manifest.version} • by ${plugin.manifest.author}",
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant
        )

        // Default Video Quality for every addon
        Text("Default Video Quality", style = MaterialTheme.typography.titleSmall)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          qualityOptions.forEach { quality ->
            FilterChip(
              selected = plugin.defaultQuality == quality,
              onClick = { onSelectDefaultQuality(quality) },
              label = { Text(quality) },
              modifier = Modifier.testTag("plugin_quality_chip_$quality")
            )
          }
        }

        // Google Account Sign-In for YouTube personalized feed
        if (isYouTube) {
          HorizontalDivider()
          Text("Google Account & Personalized Feed", style = MaterialTheme.typography.titleSmall)
          PlexoSurfaceCard(cornerRadius = 16.dp, highlighted = plugin.isGoogleSignedIn) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                Icon(
                  imageVector = Icons.Filled.AccountCircle,
                  contentDescription = null,
                  tint = if (plugin.isGoogleSignedIn) colors.primary else colors.onSurfaceVariant
                )
                Text(
                  text =
                    if (plugin.isGoogleSignedIn) "Google Account Connected • Personalized feed active"
                    else "Not signed in • Showing trending/public feed",
                  style = MaterialTheme.typography.bodySmall,
                  color = colors.onSurface
                )
              }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = {
                    onDismiss()
                    onOpenLogin()
                  },
                  modifier = Modifier.weight(1f).testTag("youtube_google_signin_btn")
                ) {
                  Text(if (plugin.isGoogleSignedIn) "Switch Account" else "Sign in with Google", maxLines = 1)
                }
                if (plugin.isGoogleSignedIn) {
                  OutlinedButton(
                    onClick = onGoogleSignOut,
                    modifier = Modifier.testTag("youtube_google_signout_btn")
                  ) {
                    Icon(Icons.Filled.Logout, contentDescription = "Sign out", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Sign Out", maxLines = 1)
                  }
                }
              }
            }
          }
        }

        // SponsorBlock & Category Toggles
        if (supportsSponsorBlock) {
          HorizontalDivider()
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("SponsorBlock", style = MaterialTheme.typography.titleSmall)
              Text(
                text = "Auto-skip & color-mark segments on seekbar",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
              )
            }
            Switch(
              checked = plugin.sponsorBlockEnabled,
              onCheckedChange = onToggleSponsorBlock,
              modifier = Modifier.testTag("plugin_sponsorblock_master_switch")
            )
          }

          if (plugin.sponsorBlockEnabled) {
            Text("SponsorBlock Categories", style = MaterialTheme.typography.labelLarge)
            SponsorBlockCategory.entries.forEach { cat ->
              val isEnabled = cat.apiKey in plugin.sponsorBlockCategories
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
              ) {
                Row(
                  modifier = Modifier.weight(1f),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Box(
                    modifier =
                      Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(Color(cat.colorHex))
                  )
                  Text(cat.label, style = MaterialTheme.typography.bodySmall)
                }
                Switch(
                  checked = isEnabled,
                  onCheckedChange = { onToggleSponsorCategory(cat.apiKey) },
                  modifier = Modifier.testTag("plugin_sb_cat_${cat.apiKey}")
                )
              }
            }
          }
        }

        HorizontalDivider()
        Text("Approved Domains", style = MaterialTheme.typography.titleSmall)
        plugin.approvedDomains.forEach { domain ->
          Text("• $domain", style = MaterialTheme.typography.bodySmall)
        }

        Text("Capability Switches", style = MaterialTheme.typography.titleSmall)
        plugin.manifest.capabilities.forEach { cap ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Text(cap.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(
              checked = cap in plugin.approvedCapabilities,
              onCheckedChange = { onToggleCapability(cap) }
            )
          }
        }

        if (onBrowseWebsite != null) {
          OutlinedButton(
            onClick = {
              onDismiss()
              onBrowseWebsite()
            },
            modifier = Modifier.fillMaxWidth().testTag("plugin_open_browser_sniffer_btn")
          ) {
            Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Browse Site & Capture Streams")
          }
        }
        if (!isYouTube &&
          PluginCapability.ACCOUNT_LOGIN in plugin.approvedCapabilities &&
          !plugin.manifest.endpoints.loginUrl.isNullOrBlank()
        ) {
          OutlinedButton(
            onClick = {
              onDismiss()
              onOpenLogin()
            },
            modifier = Modifier.fillMaxWidth().testTag("plugin_open_login_btn")
          ) {
            Text("Open Sandboxed Sign-In")
          }
        }
        OutlinedButton(
          onClick = {
            clipboard.setText(AnnotatedString(onExportJson()))
            copiedJson = true
          },
          modifier = Modifier.fillMaxWidth().testTag("plugin_copy_json_btn")
        ) {
          Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(if (copiedJson) "Copied Addon JSON!" else "Copy Addon JSON")
        }
      }
    },
    confirmButton = {
      Button(onClick = onDismiss) { Text("Done") }
    },
    dismissButton = {
      OutlinedButton(
        onClick = {
          onUninstall()
          onDismiss()
        },
        modifier = Modifier.testTag("plugin_uninstall_btn")
      ) {
        Text("Uninstall")
      }
    }
  )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PluginLoginWebViewDialog(
  plugin: InstalledPlugin,
  onAuthStatusChanged: (Boolean) -> Unit = {},
  onDismiss: () -> Unit
) {
  val loginUrl = plugin.manifest.endpoints.loginUrl ?: return
  val colors = MaterialTheme.colorScheme
  var isGoogleConnected by remember(plugin.manifest.id) {
    mutableStateOf(
      plugin.isGoogleSignedIn || YouTubePluginEngine.hasGoogleYouTubeSession()
    )
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false)
  ) {
    Surface(
      modifier = Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.88f),
      shape = RoundedCornerShape(28.dp),
      color = colors.surface
    ) {
      Column {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(Icons.Filled.Shield, contentDescription = null, tint = colors.primary)
            Column {
              Text("${plugin.manifest.name} Sign-In", style = MaterialTheme.typography.titleSmall)
              Text(
                text =
                  if (isGoogleConnected) "Google Account Connected • Personalized Feed Ready"
                  else "Sandboxed Sign-In • Ad & Pop-Up Blocker Active",
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary
              )
            }
          }
          if (isGoogleConnected) {
            Button(
              onClick = {
                onAuthStatusChanged(true)
                onDismiss()
              },
              modifier = Modifier.testTag("login_webview_done_btn")
            ) {
              Text("Done")
            }
          } else {
            IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
              Icon(Icons.Filled.Close, contentDescription = "Close login")
            }
          }
        }

        AndroidView(
          factory = { ctx ->
            WebView(ctx).apply {
              val cm = CookieManager.getInstance()
              cm.setAcceptCookie(true)
              cm.setAcceptThirdPartyCookies(this, true)

              settings.javaScriptEnabled = true
              settings.domStorageEnabled = true
              settings.setSupportMultipleWindows(false)
              settings.javaScriptCanOpenWindowsAutomatically = false
              settings.allowFileAccess = false
              settings.allowContentAccess = false
              // Strip "; wv" token so Google Sign-In works cleanly inside sandboxed WebView
              settings.userAgentString =
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36"

              webViewClient =
                object : WebViewClient() {
                  override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                  ): Boolean {
                    val target = request?.url?.toString().orEmpty()
                    val host = request?.url?.host?.lowercase().orEmpty()
                    val googleOwned =
                      listOf("google.", "youtube.", "gstatic.", "ggpht.", "googleusercontent.", "ytimg.")
                        .any { host.contains(it) }
                    if (request?.url?.scheme != "https" || (!googleOwned &&
                        (AdAndPopupBlocker.isAdOrTrackerUrl(target) ||
                          !AdAndPopupBlocker.isDomainAllowed(target, plugin.approvedDomains)))
                    ) {
                      AdAndPopupBlocker.recordPopupBlocked(request?.url?.host)
                      return true
                    }
                    return false
                  }

                  override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    CookieManager.getInstance().flush()
                    if (YouTubePluginEngine.hasGoogleYouTubeSession()) {
                      isGoogleConnected = true
                      onAuthStatusChanged(true)
                    }
                  }

                  override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                  ): WebResourceResponse? {
                    val url = request?.url?.toString().orEmpty()
                    val h = request?.url?.host?.lowercase().orEmpty()
                    val ours = listOf("google.", "youtube.", "gstatic.", "ggpht.", "googleusercontent.").any { h.contains(it) }
                    if (!ours && AdAndPopupBlocker.isAdOrTrackerUrl(url)) {
                      return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }
                    return super.shouldInterceptRequest(view, request)
                  }
                }
              loadUrl(loginUrl)
            }
          },
          modifier = Modifier.weight(1f).fillMaxWidth()
        )
      }
    }
  }
}
