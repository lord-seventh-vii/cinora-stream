package com.example.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI

/**
 * Proxy manager and YouTube language / region.
 *
 * The proxy is installed once, before anything else connects, as the app-wide default, so every
 * connection (feeds, search and the video player) goes through it. Home-network addresses
 * (casting) never use it.
 */
object NetSettings {
  data class ProxyConfig(val type: String = "Off", val host: String = "", val port: Int = 0) {
    val active: Boolean get() = type != "Off" && host.isNotBlank() && port in 1..65535
  }

  /** Language and country used for YouTube's feeds, search and titles. */
  data class Region(val language: String = "en", val country: String = "US")

  val regions: List<Pair<String, Region>> =
    listOf(
      "English (United States)" to Region("en", "US"),
      "English (India)" to Region("en", "IN"),
      "English (United Kingdom)" to Region("en", "GB"),
      "हिन्दी (भारत)" to Region("hi", "IN"),
      "தமிழ் (இந்தியா)" to Region("ta", "IN"),
      "తెలుగు (భారతదేశం)" to Region("te", "IN"),
      "मराठी (भारत)" to Region("mr", "IN"),
      "বাংলা (ভারত)" to Region("bn", "IN"),
      "ಕನ್ನಡ (ಭಾರತ)" to Region("kn", "IN"),
      "മലയാളം (ഇന്ത്യ)" to Region("ml", "IN"),
      "ગુજરાતી (ભારત)" to Region("gu", "IN"),
      "ਪੰਜਾਬੀ (ਭਾਰਤ)" to Region("pa", "IN"),
      "اردو (پاکستان)" to Region("ur", "PK"),
      "Español (España)" to Region("es", "ES"),
      "Español (México)" to Region("es", "MX"),
      "Português (Brasil)" to Region("pt", "BR"),
      "Français (France)" to Region("fr", "FR"),
      "Deutsch (Deutschland)" to Region("de", "DE"),
      "Italiano (Italia)" to Region("it", "IT"),
      "Русский (Россия)" to Region("ru", "RU"),
      "Türkçe (Türkiye)" to Region("tr", "TR"),
      "العربية (مصر)" to Region("ar", "EG"),
      "Bahasa Indonesia (Indonesia)" to Region("id", "ID"),
      "Tiếng Việt (Việt Nam)" to Region("vi", "VN"),
      "ภาษาไทย (ไทย)" to Region("th", "TH"),
      "日本語 (日本)" to Region("ja", "JP"),
      "한국어 (대한민국)" to Region("ko", "KR"),
      "中文 (台灣)" to Region("zh-TW", "TW")
    )

  private lateinit var sp: SharedPreferences
  private val _proxy = MutableStateFlow(ProxyConfig())
  val proxy: StateFlow<ProxyConfig> = _proxy.asStateFlow()
  private val _region = MutableStateFlow(Region())
  val region: StateFlow<Region> = _region.asStateFlow()

  fun init(context: Context) {
    if (::sp.isInitialized) return
    sp = context.applicationContext.getSharedPreferences("cinora_net", Context.MODE_PRIVATE)
    _proxy.value = ProxyConfig(sp.getString("proxy_type", "Off") ?: "Off", sp.getString("proxy_host", "") ?: "", sp.getInt("proxy_port", 0))
    _region.value = Region(sp.getString("lang", "en") ?: "en", sp.getString("country", "US") ?: "US")
    val previous = ProxySelector.getDefault()
    ProxySelector.setDefault(
      object : ProxySelector() {
        override fun select(uri: URI?): MutableList<Proxy> {
          val p = _proxy.value
          val host = uri?.host.orEmpty()
          if (!p.active || isLocal(host)) return previous?.select(uri) ?: mutableListOf(Proxy.NO_PROXY)
          val type = if (p.type == "SOCKS") Proxy.Type.SOCKS else Proxy.Type.HTTP
          return mutableListOf(Proxy(type, InetSocketAddress.createUnresolved(p.host, p.port)))
        }

        override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
          previous?.connectFailed(uri, sa, ioe)
        }
      }
    )
  }

  private fun isLocal(host: String): Boolean =
    host == "localhost" || host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.") ||
      Regex("^172\\.(1[6-9]|2\\d|3[01])\\.").containsMatchIn(host) || host.endsWith(".local")

  fun setProxy(p: ProxyConfig) {
    _proxy.value = p
    sp.edit().putString("proxy_type", p.type).putString("proxy_host", p.host.trim()).putInt("proxy_port", p.port).apply()
  }

  fun setRegion(r: Region) {
    _region.value = r
    sp.edit().putString("lang", r.language).putString("country", r.country).apply()
    com.example.plugins.NewPipeYouTubeBridge.applyRegion(r.language, r.country)
  }
}
