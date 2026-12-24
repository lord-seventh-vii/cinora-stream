package com.example.plugins

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class BlockerStats(
  val blockedAdsAndTrackers: Int = 0,
  val blockedPopupsAndRedirects: Int = 0,
  val blockedSandboxViolations: Int = 0,
  val lastBlockedHost: String? = null
)

object AdAndPopupBlocker {

  private val blockedDomains =
    setOf(
      "doubleclick.net",
      "googlesyndication.com",
      "googleadservices.com",
      "google-analytics.com",
      "googletagmanager.com",
      "adservice.google.com",
      "pagead2.googlesyndication.com",
      "taboola.com",
      "outbrain.com",
      "popads.net",
      "popcash.net",
      "propellerads.com",
      "adnxs.com",
      "adsrvr.org",
      "rubiconproject.com",
      "pubmatic.com",
      "openx.net",
      "criteo.com",
      "scorecardresearch.com",
      "quantserve.com",
      "moatads.com",
      "ads-twitter.com",
      "facebook.net",
      "connect.facebook.net",
      "amazon-adsystem.com",
      "exoclick.com",
      "juicyads.com",
      "trafficjunky.net",
      "clickadu.com",
      "hilltopads.net",
      "richpush.co",
      "mixpanel.com",
      "segment.io",
      "amplitude.com",
      "appsflyer.com",
      "adjust.com",
      "branch.io"
    )

  private val blockedPathKeywords =
    listOf(
      "/ads/",
      "/adserver",
      "/pagead/",
      "/popunder",
      "/popup",
      "/track?",
      "/beacon",
      "/telemetry",
      "/analytics",
      "doubleclick",
      "prebid"
    )

  private val trackingQueryParams =
    setOf("utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "fbclid", "gclid", "mc_cid")

  private val _stats = MutableStateFlow(BlockerStats())
  val stats: StateFlow<BlockerStats> = _stats.asStateFlow()

  fun isAdOrTrackerUrl(url: String): Boolean {
    val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return false
    val host = parsed.host?.lowercase().orEmpty()
    if (host.isBlank()) return false

    val domainHit =
      blockedDomains.any { blocked -> host == blocked || host.endsWith(".$blocked") }
    if (domainHit) {
      recordAdBlocked(host)
      return true
    }

    val lowerUrl = url.lowercase()
    val keywordHit = blockedPathKeywords.any { lowerUrl.contains(it) }
    if (keywordHit) {
      recordAdBlocked(host)
      return true
    }
    return false
  }

  fun isDomainAllowed(url: String, approvedDomains: List<String>): Boolean {
    val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return false
    val scheme = parsed.scheme?.lowercase().orEmpty()
    if (scheme != "https" && scheme != "http") {
      recordSandboxBlocked(scheme.ifBlank { "unknown" })
      return false
    }
    val host = parsed.host?.lowercase().orEmpty()
    if (host.isBlank()) return false
    val allowed =
      approvedDomains.any { domain ->
        val clean = domain.lowercase().trim()
        host == clean || host.endsWith(".$clean")
      }
    if (!allowed) {
      recordSandboxBlocked(host)
    }
    return allowed
  }

  fun stripTrackingParams(url: String): String {
    val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return url
    if (parsed.queryParameterNames.none { it.lowercase() in trackingQueryParams }) return url
    val builder = parsed.buildUpon().clearQuery()
    for (param in parsed.queryParameterNames) {
      if (param.lowercase() !in trackingQueryParams) {
        parsed.getQueryParameters(param).forEach { value ->
          builder.appendQueryParameter(param, value)
        }
      }
    }
    return builder.build().toString()
  }

  fun recordPopupBlocked(host: String?) {
    _stats.update {
      it.copy(
        blockedPopupsAndRedirects = it.blockedPopupsAndRedirects + 1,
        lastBlockedHost = host ?: it.lastBlockedHost
      )
    }
  }

  private fun recordAdBlocked(host: String) {
    _stats.update {
      it.copy(
        blockedAdsAndTrackers = it.blockedAdsAndTrackers + 1,
        lastBlockedHost = host
      )
    }
  }

  private fun recordSandboxBlocked(host: String) {
    _stats.update {
      it.copy(
        blockedSandboxViolations = it.blockedSandboxViolations + 1,
        lastBlockedHost = host
      )
    }
  }
}
