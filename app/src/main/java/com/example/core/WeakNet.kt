package com.example.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.player.PlexoMediaItem
import com.example.plugins.QualityVariant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Weak networks: videos start at a lower quality and step up as the signal improves, playback
 * retries quietly, and Home keeps the last feed when offline. Measures nothing about you; it only
 * reads what Android says about the current connection.
 */
object WeakNet {
  private val _online = MutableStateFlow(true)
  /** Is the phone online right now (as far as Android knows)? */
  val online: StateFlow<Boolean> = _online.asStateFlow()

  /** Video → the quality it should climb back to once the signal allows. */
  val stepUpTarget = ConcurrentHashMap<String, Int>()

  private var registered = false

  fun init(context: Context) {
    if (registered) return
    registered = true
    val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return
    _online.value = isOnline(context)
    runCatching {
      cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: android.net.Network) { _online.value = true }
        override fun onLost(network: android.net.Network) { _online.value = isOnline(context) }
        override fun onCapabilitiesChanged(network: android.net.Network, caps: NetworkCapabilities) {
          _online.value = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
      })
    }
  }

  fun isOnline(context: Context): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
  }

  /** A slow or unproven connection: mobile data with a low estimated speed, or no confirmed internet. */
  fun isWeak(context: Context): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return true
    if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return true
    val kbps = caps.linkDownstreamBandwidthKbps
    val cellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    return (kbps in 1 until 4_000) || (cellular && kbps in 1 until 8_000)
  }

  fun heightOf(label: String): Int = Regex("""(\d{3,4})p""").find(label)?.groupValues?.get(1)?.toIntOrNull() ?: 0

  /**
   * On a weak connection, a video that would start above 480p starts at 480p (or the nearest below)
   * and remembers where to climb back to.
   */
  fun startLow(context: Context, item: PlexoMediaItem): PlexoMediaItem {
    if (!Bloom.weakNetwork.value || item.isLocalFile || !isWeak(context)) return item
    val cur = heightOf(item.qualityLabel)
    if (cur <= 480 || item.uri.contains(".m3u8")) return item
    val low: QualityVariant =
      item.qualities
        .filter { heightOf(it.label) in 1..480 && it.url.startsWith("http") }
        .maxByOrNull { heightOf(it.label) } ?: return item
    stepUpTarget[item.id] = cur
    return item.copy(uri = low.url, audioUri = low.audioUrl ?: item.audioUri, qualityLabel = low.label)
  }
}
