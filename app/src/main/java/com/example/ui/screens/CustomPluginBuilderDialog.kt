package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.player.PlexoMediaItem
import com.example.plugins.AdAndPopupBlocker
import com.example.plugins.InstalledPlugin
import com.example.plugins.WebsitePluginEngine
import com.example.ui.theme.PlexoSurfaceCard
import java.io.ByteArrayInputStream

private data class WebsiteTemplatePreset(
  val label: String,
  val name: String,
  val websiteUrl: String,
  val searchTemplate: String,
  val linkFilter: String,
  val streamRegex: String
)

private val websiteTemplatePresets =
  listOf(
    WebsiteTemplatePreset(
      label = "HTML5 / OpenGraph Site",
      name = "Sample Open Video",
      websiteUrl = "https://peach.blender.org/download/",
      searchTemplate = "",
      linkFilter = "",
      streamRegex = ""
    ),
    WebsiteTemplatePreset(
      label = "Video Article Index",
      name = "Archive Feature Films",
      websiteUrl = "https://archive.org/details/feature_films",
      searchTemplate = "https://archive.org/search?query={query}",
      linkFilter = "/details/",
      streamRegex = ""
    ),
    WebsiteTemplatePreset(
      label = "Directory / MP4 Page",
      name = "Media Directory",
      websiteUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/",
      searchTemplate = "",
      linkFilter = ".mp4",
      streamRegex = ""
    )
  )

@Composable
fun CustomWebsitePluginBuilderDialog(
  isTesting: Boolean,
  testPreviewItems: List<PlexoMediaItem>?,
  testError: String?,
  onTestExtract: (name: String, url: String, searchTmpl: String, linkFilter: String, customRegex: String) -> Unit,
  onInstallWebsitePlugin: (name: String, url: String, searchTmpl: String, linkFilter: String, customRegex: String) -> Unit,
  onGenerateJson: (name: String, url: String, searchTmpl: String, linkFilter: String, customRegex: String) -> String,
  onDismiss: () -> Unit
) {
  val colors = MaterialTheme.colorScheme
  val clipboardManager = LocalClipboardManager.current

  var name by remember { mutableStateOf("") }
  var websiteUrl by remember { mutableStateOf("") }
  var searchTemplate by remember { mutableStateOf("") }
  var linkFilter by remember { mutableStateOf("") }
  var streamRegex by remember { mutableStateOf("") }
  var selectedTemplateLabel by remember { mutableStateOf<String?>(null) }
  var copiedFeedback by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Icon(Icons.Filled.Language, contentDescription = null, tint = colors.primary) },
    title = { Text("Create Custom Website Addon") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Text(
          text = "Turn any video website into a Cinora addon with ad/pop-up blocking, or test live video extraction.",
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant
        )

        Text("Quick Starter Templates", style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          items(websiteTemplatePresets, key = { it.label }) { preset ->
            FilterChip(
              selected = selectedTemplateLabel == preset.label,
              onClick = {
                selectedTemplateLabel = preset.label
                name = preset.name
                websiteUrl = preset.websiteUrl
                searchTemplate = preset.searchTemplate
                linkFilter = preset.linkFilter
                streamRegex = preset.streamRegex
                copiedFeedback = false
              },
              label = { Text(preset.label) },
              modifier = Modifier.testTag("web_template_${preset.label}")
            )
          }
        }

        OutlinedTextField(
          value = name,
          onValueChange = { name = it; copiedFeedback = false },
          label = { Text("Addon Name") },
          placeholder = { Text("My Video Website") },
          singleLine = true,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth().testTag("web_builder_name_input")
        )

        OutlinedTextField(
          value = websiteUrl,
          onValueChange = { websiteUrl = it; copiedFeedback = false },
          label = { Text("Website URL *") },
          placeholder = { Text("https://example.com/videos") },
          singleLine = true,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth().testTag("web_builder_url_input")
        )

        OutlinedTextField(
          value = searchTemplate,
          onValueChange = { searchTemplate = it; copiedFeedback = false },
          label = { Text("Optional Search URL ({query})") },
          placeholder = { Text("https://site.com/search?q={query}") },
          singleLine = true,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth().testTag("web_builder_search_input")
        )

        OutlinedTextField(
          value = linkFilter,
          onValueChange = { linkFilter = it; copiedFeedback = false },
          label = { Text("Optional Page Link Filter") },
          placeholder = { Text("e.g. /watch or /video or /details/") },
          singleLine = true,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth().testTag("web_builder_filter_input")
        )

        OutlinedTextField(
          value = streamRegex,
          onValueChange = { streamRegex = it; copiedFeedback = false },
          label = { Text("Optional Custom Stream Regex") },
          placeholder = { Text("Leave blank for MP4 / HLS / JSON-LD / OG") },
          singleLine = true,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth().testTag("web_builder_regex_input")
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = { onTestExtract(name, websiteUrl, searchTemplate, linkFilter, streamRegex) },
            enabled = websiteUrl.isNotBlank() && !isTesting,
            modifier = Modifier.weight(1f).testTag("web_builder_test_btn")
          ) {
            if (isTesting) {
              CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
              Spacer(modifier = Modifier.width(6.dp))
            }
            Text(if (isTesting) "Testing..." else "Test Extract", maxLines = 1)
          }

          OutlinedButton(
            onClick = {
              val json = onGenerateJson(name, websiteUrl, searchTemplate, linkFilter, streamRegex)
              clipboardManager.setText(AnnotatedString(json))
              copiedFeedback = true
            },
            enabled = websiteUrl.isNotBlank(),
            modifier = Modifier.testTag("web_builder_copy_json_btn")
          ) {
            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(if (copiedFeedback) "Copied" else "Copy JSON", maxLines = 1)
          }
        }

        if (!testError.isNullOrBlank()) {
          PlexoSurfaceCard(cornerRadius = 14.dp) {
            Text(
              text = testError,
              style = MaterialTheme.typography.bodySmall,
              color = colors.error,
              modifier = Modifier.padding(10.dp)
            )
          }
        }

        if (testPreviewItems != null) {
          PlexoSurfaceCard(cornerRadius = 14.dp, highlighted = true) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
              if (testPreviewItems.isEmpty()) {
                Text(
                  text = "0 direct links extracted from raw HTML. Install it anyway and tap the Globe (Browse) icon to use Cinora's Ad-Free Browser Stream Sniffer on JS-heavy sites!",
                  style = MaterialTheme.typography.bodySmall,
                  color = colors.onSurfaceVariant
                )
              } else {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                  Text(
                    text = "Extracted ${testPreviewItems.size} item(s):",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary
                  )
                }
                testPreviewItems.take(4).forEach { sample ->
                  Text(
                    text = "• ${sample.title} (${sample.qualityLabel})",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onInstallWebsitePlugin(name, websiteUrl, searchTemplate, linkFilter, streamRegex) },
        enabled = websiteUrl.isNotBlank(),
        modifier = Modifier.testTag("web_builder_install_btn")
      ) {
        Text("Install Website Addon")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, modifier = Modifier.testTag("web_builder_cancel_btn")) {
        Text("Cancel")
      }
    }
  )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebsiteBrowserSnifferDialog(
  plugin: InstalledPlugin,
  initialUrlOverride: String? = null,
  onPlayCapturedStream: (streamUrl: String, title: String, plugin: InstalledPlugin) -> Unit,
  onDismiss: () -> Unit
) {
  val colors = MaterialTheme.colorScheme
  val startUrl =
    initialUrlOverride?.takeIf { it.startsWith("http") }
      ?: plugin.manifest.websiteConfig.catalogPageUrl
        .ifBlank { plugin.manifest.sourceUrl }
        .ifBlank { "https://${plugin.approvedDomains.firstOrNull().orEmpty()}" }

  val capturedStreams = remember(plugin.manifest.id) { mutableStateListOf<Pair<String, String>>() }
  var currentPageTitle by remember(plugin.manifest.id) { mutableStateOf(plugin.manifest.name) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false)
  ) {
    Surface(
      modifier = Modifier.fillMaxWidth(0.96f).fillMaxHeight(0.9f),
      shape = RoundedCornerShape(28.dp),
      color = colors.surface
    ) {
      Column {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            IconButton(
              onClick = {
                val wv = webViewRef
                if (wv != null && wv.canGoBack()) wv.goBack() else onDismiss()
              },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("sniffer_back_btn")
            ) {
              Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
            }
            Icon(Icons.Filled.Shield, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = currentPageTitle,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              Text(
                text = "Ad & Pop-Up Blocker • Sniffing MP4/HLS streams",
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = { webViewRef?.reload() },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("sniffer_refresh_btn")
            ) {
              Icon(Icons.Filled.Refresh, contentDescription = "Reload page")
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("sniffer_close_btn")
            ) {
              Icon(Icons.Filled.Close, contentDescription = "Close browser")
            }
          }
        }

        AndroidView(
          factory = { ctx ->
            WebView(ctx).apply {
              settings.javaScriptEnabled = true
              settings.domStorageEnabled = true
              settings.mediaPlaybackRequiresUserGesture = false
              settings.setSupportMultipleWindows(false)
              settings.javaScriptCanOpenWindowsAutomatically = false
              settings.allowFileAccess = false
              settings.allowContentAccess = false
              webViewClient =
                object : WebViewClient() {
                  override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    val title = view?.title?.trim().orEmpty()
                    if (title.isNotBlank()) currentPageTitle = title
                  }

                  override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                  ): Boolean {
                    val target = request?.url?.toString().orEmpty()
                    if (AdAndPopupBlocker.isAdOrTrackerUrl(target) ||
                      !AdAndPopupBlocker.isDomainAllowed(target, plugin.approvedDomains)
                    ) {
                      AdAndPopupBlocker.recordPopupBlocked(request?.url?.host)
                      return true
                    }
                    return false
                  }

                  override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                  ): WebResourceResponse? {
                    val url = request?.url?.toString().orEmpty()
                    if (AdAndPopupBlocker.isAdOrTrackerUrl(url)) {
                      return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }
                    if (isSniffableStreamUrl(url)) {
                      val clean = AdAndPopupBlocker.stripTrackingParams(url)
                      val badge =
                        when {
                          clean.contains(".m3u8", true) -> "HLS"
                          clean.contains(".mpd", true) -> "DASH"
                          clean.contains(".webm", true) -> "WebM"
                          else -> "MP4"
                        }
                      val label = "${currentPageTitle.take(36)} ($badge)"
                      post {
                        if (capturedStreams.none { it.first == clean }) {
                          capturedStreams.add(0, clean to label)
                        }
                      }
                    }
                    return super.shouldInterceptRequest(view, request)
                  }
                }
              webViewRef = this
              loadUrl(startUrl)
            }
          },
          modifier = Modifier.weight(1f).fillMaxWidth()
        )

        if (capturedStreams.isNotEmpty()) {
          val latest = capturedStreams.first()
          PlexoSurfaceCard(
            cornerRadius = 22.dp,
            highlighted = true,
            modifier = Modifier.fillMaxWidth().padding(12.dp)
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                Icon(Icons.Filled.VideoFile, contentDescription = null, tint = colors.primary)
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Captured ${capturedStreams.size} video stream(s)",
                    style = MaterialTheme.typography.titleSmall
                  )
                  Text(
                    text = latest.first,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }
              }

              if (capturedStreams.size > 1) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  items(capturedStreams.take(5), key = { it.first }) { (url, label) ->
                    FilterChip(
                      selected = url == latest.first,
                      onClick = {
                        onPlayCapturedStream(url, label, plugin)
                        onDismiss()
                      },
                      label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                  }
                }
              }

              Button(
                onClick = {
                  onPlayCapturedStream(latest.first, latest.second, plugin)
                  onDismiss()
                },
                modifier = Modifier.fillMaxWidth().testTag("sniffer_play_captured_btn")
              ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Play in Cinora Player (PiP / 2x / Download)")
              }
            }
          }
        } else {
          Surface(
            color = colors.surfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth()
          ) {
            Text(
              text = "Browse the page and tap any video to play — Cinora will automatically sniff & capture its stream link here.",
              style = MaterialTheme.typography.labelSmall,
              color = colors.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
          }
        }
      }
    }
  }
}

private fun isSniffableStreamUrl(url: String): Boolean {
  if (!url.startsWith("http", ignoreCase = true)) return false
  val lower = url.substringBefore("?").lowercase()
  if (lower.contains("googlevideo.com/videoplayback")) {
    return !url.contains("mime=audio", ignoreCase = true)
  }
  if (lower.contains("manifest.googlevideo.com")) return true
  return lower.endsWith(".mp4") ||
    lower.endsWith(".m3u8") ||
    lower.endsWith(".webm") ||
    lower.endsWith(".mpd") ||
    url.contains(".m3u8?", ignoreCase = true) ||
    url.contains(".mp4?", ignoreCase = true)
}
