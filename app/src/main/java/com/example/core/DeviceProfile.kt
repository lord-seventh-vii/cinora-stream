package com.example.core

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodecList
import android.os.Build

/**
 * What this phone can do: whether it's a low-end phone, and which video formats it decodes in
 * hardware. Used to pick streams that play smoothly and save battery.
 */
object DeviceProfile {
  @Volatile var isLowEnd: Boolean = false
    private set
  @Volatile var hwAv1: Boolean = false
    private set
  @Volatile var hwVp9: Boolean = false
    private set
  @Volatile var hwHevc: Boolean = false
    private set
  /** The screen shows HDR and a hardware decoder plays an HDR format (VP9 Profile 2 or 10-bit AV1). */
  @Volatile var hdrCapable: Boolean = false
    private set
  /** A Dolby Digital Plus decoder is present (Atmos phones have one). */
  @Volatile var dolbyDecoder: Boolean = false
    private set
  private var ready = false
  private var app: Context? = null

  fun init(context: Context) {
    if (ready) return
    ready = true
    app = context.applicationContext
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    val totalGb = mem.totalMem / (1024.0 * 1024 * 1024)
    val cores = Runtime.getRuntime().availableProcessors()
    isLowEnd = am.isLowRamDevice || totalGb < 3.2 || cores <= 4
    runCatching {
      val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
      fun hw(mime: String) =
        infos.any { info ->
          !info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) } && isHardware(info)
        }
      hwAv1 = hw("video/av01")
      hwVp9 = hw("video/x-vnd.on2.vp9")
      hwHevc = hw("video/hevc")
      dolbyDecoder = infos.any { i -> !i.isEncoder && i.supportedTypes.any { it.equals("audio/eac3", true) || it.equals("audio/eac3-joc", true) } }
      fun hdrDecoder(mime: String, profiles: Set<Int>) =
        infos.any { info ->
          !info.isEncoder && isHardware(info) &&
            info.supportedTypes.any { it.equals(mime, true) } &&
            runCatching { info.getCapabilitiesForType(mime).profileLevels.any { it.profile in profiles } }.getOrDefault(false)
        }
      val pc = android.media.MediaCodecInfo.CodecProfileLevel::class.java
      fun f(n: String) = runCatching { pc.getField(n).getInt(null) }.getOrNull()
      val vp9Hdr = setOfNotNull(f("VP9Profile2HDR"), f("VP9Profile2HDR10Plus"), f("VP9Profile3HDR"))
      val av1Hdr = setOfNotNull(f("AV1ProfileMain10HDR10"), f("AV1ProfileMain10HDR10Plus"))
      val decoderOk = hdrDecoder("video/x-vnd.on2.vp9", vp9Hdr) || hdrDecoder("video/av01", av1Hdr)
      val screenOk = runCatching {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager
        val d = dm.getDisplay(android.view.Display.DEFAULT_DISPLAY)
        if (Build.VERSION.SDK_INT >= 26) d.isHdr else (d.hdrCapabilities?.supportedHdrTypes?.isNotEmpty() == true)
      }.getOrDefault(false)
      hdrCapable = Build.VERSION.SDK_INT >= 24 && decoderOk && screenOk
    }
  }

  private fun isHardware(info: android.media.MediaCodecInfo): Boolean {
    if (Build.VERSION.SDK_INT >= 29) return info.isHardwareAccelerated && !info.isSoftwareOnly
    val n = info.name.lowercase()
    return !(n.startsWith("omx.google.") || n.startsWith("c2.android.") || n.contains(".sw.") || n.endsWith(".sw"))
  }

  /**
   * Highest resolution to start videos at: 720p on low-end phones and on mobile data, so the
   * first frame comes quickly; 1080p on Wi-Fi. Higher qualities are always in the picker.
   */
  val startCap: Int
    get() {
      if (isLowEnd) return 720
      val cm = app?.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
      return if (cm?.isActiveNetworkMetered == true) 720 else 1080
    }

  /**
   * How well this phone plays a codec: higher is better. H.264 is hardware-decoded everywhere,
   * so it wins up to 1080p. Above that, use AV1 or VP9 only when the phone has a hardware decoder;
   * a software AV1 decoder stutters and drains the battery.
   */
  private val allCodecs: List<android.media.MediaCodecInfo> by lazy {
    runCatching { android.media.MediaCodecList(android.media.MediaCodecList.ALL_CODECS).codecInfos.toList() }.getOrDefault(emptyList())
  }

  /**
   * True when any decoder on this phone (hardware or software) can play [mime] at [w]×[h].
   * Used to label very large formats (4K/8K) that may stutter or not play at all.
   */
  fun canDecodeSize(mime: String, w: Int, h: Int, hardwareOnly: Boolean = false): Boolean =
    runCatching {
      allCodecs.any { info ->
        !info.isEncoder && (!hardwareOnly || isHardware(info)) &&
          info.supportedTypes.any { it.equals(mime, true) } &&
          runCatching { info.getCapabilitiesForType(mime).videoCapabilities?.isSizeSupported(w, h) == true }.getOrDefault(false)
      }
    }.getOrDefault(true)

  /** Decoder name for a YouTube codec string ("av01…", "vp09…", "avc1…"). */
  fun mimeOf(codec: String?): String? {
    val c = codec?.lowercase().orEmpty()
    return when {
      c.startsWith("av01") -> "video/av01"
      c.startsWith("vp9") || c.startsWith("vp09") -> "video/x-vnd.on2.vp9"
      c.startsWith("avc") -> "video/avc"
      c.startsWith("hev") || c.startsWith("hvc") -> "video/hevc"
      else -> null
    }
  }

  fun codecScore(codec: String?, height: Int): Int {
    val c = codec?.lowercase().orEmpty()
    return when {
      c.startsWith("avc") -> if (height <= 1080) 4 else 1
      c.startsWith("av01") -> if (hwAv1) 3 else 0
      c.startsWith("vp9") || c.startsWith("vp09") -> if (hwVp9) 3 else if (isLowEnd) 0 else 1
      c.isBlank() -> 2
      else -> 1
    }
  }
}

/** True for HDR video formats (VP9 Profile 2/3, 10-bit AV1) or a quality label marked HDR. */
fun isHdrFormat(codec: String?, label: String?): Boolean {
  val c = codec?.lowercase().orEmpty()
  return label.orEmpty().contains("HDR", true) || c.startsWith("vp09.02") || c.startsWith("vp09.03") ||
    (c.startsWith("av01") && c.split('.').getOrNull(3) == "10")
}
