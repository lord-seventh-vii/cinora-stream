package com.example.core

import android.content.Context
import android.net.wifi.WifiManager
import com.example.player.PlexoMediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL

/**
 * Cast to smart TVs, Kodi and other players on the home network using DLNA / UPnP.
 * No Google services: the phone finds players on the Wi-Fi and tells them which video link to play.
 * The TV then fetches the video straight from YouTube.
 */
object DlnaCast {
  data class Device(val name: String, val location: String, val controlUrl: String, val model: String)

  data class State(
    val scanning: Boolean = false,
    val devices: List<Device> = emptyList(),
    val connected: Device? = null,
    val title: String = "",
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val message: String? = null
  )

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val _state = MutableStateFlow(State())
  val state: StateFlow<State> = _state.asStateFlow()
  private var pollJob: Job? = null

  private const val AVT = "urn:schemas-upnp-org:service:AVTransport:1"

  // ---- Finding players ----

  fun scan(context: Context) {
    if (_state.value.scanning) return
    _state.value = _state.value.copy(scanning = true, message = null)
    val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    scope.launch {
      val lock = runCatching { wifi?.createMulticastLock("cinora-cast")?.apply { setReferenceCounted(false); acquire() } }.getOrNull()
      val found = LinkedHashMap<String, Device>()
      try {
        val locations = LinkedHashSet<String>()
        MulticastSocket(null).use { sock ->
          sock.reuseAddress = true
          sock.bind(InetSocketAddress(0))
          sock.soTimeout = 700
          val group = InetAddress.getByName("239.255.255.250")
          listOf(AVT, "urn:schemas-upnp-org:device:MediaRenderer:1", "ssdp:all").forEach { st ->
            val msg =
              "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $st\r\n\r\n"
            val bytes = msg.toByteArray()
            repeat(2) { sock.send(DatagramPacket(bytes, bytes.size, group, 1900)) }
          }
          val until = System.currentTimeMillis() + 3500
          val buf = ByteArray(4096)
          while (System.currentTimeMillis() < until) {
            try {
              val p = DatagramPacket(buf, buf.size)
              sock.receive(p)
              val text = String(p.data, 0, p.length)
              Regex("(?im)^location:\\s*(\\S+)").find(text)?.groupValues?.get(1)?.let { locations += it }
            } catch (timeout: SocketTimeoutException) {
            }
          }
        }
        locations.forEach { loc ->
          describe(loc)?.let { d ->
            found[d.controlUrl] = d
            _state.value = _state.value.copy(devices = found.values.toList())
          }
        }
      } catch (e: Exception) {
        _state.value = _state.value.copy(message = "Couldn't search the network. Is Wi-Fi on?")
      } finally {
        runCatching { lock?.release() }
        _state.value =
          _state.value.copy(
            scanning = false,
            devices = found.values.toList(),
            message = if (found.isEmpty() && _state.value.message == null) "No TVs or players found on this Wi-Fi." else _state.value.message
          )
      }
    }
  }

  /** Reads a player's description and finds where to send play commands. */
  private fun describe(location: String): Device? =
    runCatching {
      val (code, xml) = lanHttp("GET", location, emptyMap(), null)
      if (code !in 200..299) return null
      val services = Regex("(?s)<service>(.*?)</service>").findAll(xml).map { it.groupValues[1] }
      val avt = services.firstOrNull { it.contains("AVTransport") } ?: return null
      val control = tag(avt, "controlURL") ?: return null
      val base = tag(xml, "URLBase")?.trimEnd('/') ?: URL(location).let { "${it.protocol}://${it.host}:${if (it.port > 0) it.port else 80}" }
      val controlUrl = if (control.startsWith("http")) control else base + (if (control.startsWith("/")) control else "/$control")
      Device(
        name = tag(xml, "friendlyName") ?: URL(location).host,
        location = location,
        controlUrl = controlUrl,
        model = tag(xml, "modelName").orEmpty()
      )
    }.getOrNull()

  private fun tag(xml: String, name: String): String? =
    Regex("(?s)<(?:\\w+:)?$name[^>]*>(.*?)</(?:\\w+:)?$name>").find(xml)?.groupValues?.get(1)?.trim()?.let(::unescape)

  // ---- Playing ----

  /**
   * The link a TV can play on its own: one file with picture and sound (YouTube offers this
   * up to 360p for most videos), or the live stream link for live videos.
   */
  fun castableUrl(item: PlexoMediaItem): String? {
    val muxed =
      item.qualities
        .filter { it.audioUrl == null && it.url.startsWith("http") && !it.label.contains("DASH") }
        .let { list ->
          list.filter { !it.label.contains("HLS") }.maxByOrNull { Regex("(\\d{3,4})p").find(it.label)?.groupValues?.get(1)?.toIntOrNull() ?: 0 }
            ?: list.firstOrNull { it.label.contains("HLS") }
        }
    return muxed?.url ?: item.uri.takeIf { it.startsWith("http") && item.audioUri == null }
  }

  fun cast(device: Device, item: PlexoMediaItem, startMs: Long) {
    val url = castableUrl(item)
    if (url == null) {
      _state.value = _state.value.copy(message = "This video can't be sent to a TV.")
      return
    }
    _state.value = _state.value.copy(connected = device, title = item.title, playing = false, positionMs = startMs, durationMs = item.durationMs, message = "Connecting…")
    scope.launch {
      val mime = if (url.contains(".m3u8")) "application/vnd.apple.mpegurl" else "video/mp4"
      val meta =
        """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">""" +
          """<item id="0" parentID="-1" restricted="1"><dc:title>${escape(item.title)}</dc:title><upnp:class>object.item.videoItem</upnp:class>""" +
          """<res protocolInfo="http-get:*:$mime:*">${escape(url)}</res></item></DIDL-Lite>"""
      val ok =
        soap(device, "SetAVTransportURI", "<CurrentURI>${escape(url)}</CurrentURI><CurrentURIMetaData>${escape(meta)}</CurrentURIMetaData>") &&
          soap(device, "Play", "<Speed>1</Speed>")
      if (!ok) {
        _state.value = _state.value.copy(message = "${device.name} didn't accept the video.")
        return@launch
      }
      if (startMs > 5_000) {
        delay(2500)
        seek(startMs)
      }
      _state.value = _state.value.copy(playing = true, message = null)
      startPolling(device)
    }
  }

  fun playPause() {
    val d = _state.value.connected ?: return
    val playing = _state.value.playing
    scope.launch {
      if (soap(d, if (playing) "Pause" else "Play", if (playing) "" else "<Speed>1</Speed>")) {
        _state.value = _state.value.copy(playing = !playing)
      }
    }
  }

  fun seek(ms: Long) {
    val d = _state.value.connected ?: return
    scope.launch {
      val s = (ms / 1000).coerceAtLeast(0)
      val t = "%02d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60)
      soap(d, "Seek", "<Unit>REL_TIME</Unit><Target>$t</Target>")
      _state.value = _state.value.copy(positionMs = ms)
    }
  }

  /** Stops on the TV. Returns where it got to, so the phone can carry on from there. */
  fun stop(): Long {
    val d = _state.value.connected
    val at = _state.value.positionMs
    pollJob?.cancel()
    if (d != null) scope.launch { soap(d, "Stop", "") }
    _state.value = _state.value.copy(connected = null, playing = false, message = null)
    return at
  }

  private fun startPolling(d: Device) {
    pollJob?.cancel()
    pollJob =
      scope.launch {
        while (isActive && _state.value.connected == d) {
          runCatching {
            val (code, xml) = soapRaw(d, "GetPositionInfo", "")
            if (code in 200..299) {
              val pos = hms(tag(xml, "RelTime"))
              val dur = hms(tag(xml, "TrackDuration"))
              _state.value =
                _state.value.copy(
                  positionMs = pos ?: _state.value.positionMs,
                  durationMs = dur?.takeIf { it > 0 } ?: _state.value.durationMs
                )
            }
          }
          delay(1000)
        }
      }
  }

  private fun hms(t: String?): Long? {
    val p = t?.split(":")?.takeIf { it.size == 3 } ?: return null
    val h = p[0].toLongOrNull() ?: return null
    val m = p[1].toLongOrNull() ?: return null
    val s = p[2].substringBefore('.').toLongOrNull() ?: return null
    return (h * 3600 + m * 60 + s) * 1000
  }

  fun clearMessage() { _state.value = _state.value.copy(message = null) }

  private fun soap(d: Device, action: String, args: String): Boolean = runCatching { soapRaw(d, action, args).first in 200..299 }.getOrDefault(false)

  private fun soapRaw(d: Device, action: String, args: String): Pair<Int, String> {
    val body =
      """<?xml version="1.0" encoding="utf-8"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">""" +
        """<s:Body><u:$action xmlns:u="$AVT"><InstanceID>0</InstanceID>$args</u:$action></s:Body></s:Envelope>"""
    return lanHttp(
      "POST", d.controlUrl,
      mapOf("Content-Type" to "text/xml; charset=\"utf-8\"", "SOAPACTION" to "\"$AVT#$action\""),
      body
    )
  }

  /**
   * A tiny HTTP client for players on the home network. Those speak plain (unencrypted) HTTP,
   * which the rest of the app never allows, so this talks to them directly instead.
   */
  private fun lanHttp(method: String, url: String, headers: Map<String, String>, body: String?): Pair<Int, String> {
    val u = URL(url)
    val port = if (u.port > 0) u.port else 80
    val path = (u.path.ifBlank { "/" }) + (u.query?.let { "?$it" } ?: "")
    Socket().use { s ->
      s.connect(InetSocketAddress(u.host, port), 4000)
      s.soTimeout = 6000
      val bytes = body?.toByteArray(Charsets.UTF_8)
      val req =
        buildString {
          append("$method $path HTTP/1.0\r\n")
          append("Host: ${u.host}:$port\r\n")
          append("User-Agent: ${AppInfo.NAME}/${AppInfo.VERSION} UPnP/1.0\r\n")
          append("Connection: close\r\n")
          headers.forEach { (k, v) -> append("$k: $v\r\n") }
          if (bytes != null) append("Content-Length: ${bytes.size}\r\n")
          append("\r\n")
        }
      val out = s.getOutputStream()
      out.write(req.toByteArray())
      if (bytes != null) out.write(bytes)
      out.flush()
      val raw = s.getInputStream().readBytes().toString(Charsets.UTF_8)
      val code = Regex("^HTTP/\\d\\.\\d\\s+(\\d{3})").find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 0
      return code to raw.substringAfter("\r\n\r\n", "")
    }
  }

  private fun escape(s: String) =
    s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

  private fun unescape(s: String) =
    s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
}
