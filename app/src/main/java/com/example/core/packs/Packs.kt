package com.example.core.packs

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * Looks and packs (1.3 Dopamine): volume/brightness slider styles and ambiences that are
 * downloaded separately, to keep the app light.
 *
 * The drawing code for every style is inside the app; a pack only brings its settings (colours,
 * sizes, which drawing to use) and its artwork. Packs and their list live in the public Cinora
 * repo, on the "packs" branch, so new packs can be added without an app update.
 */
object Packs {
  /** The list of packs. */
  const val INDEX_URL = "https://raw.githubusercontent.com/Lord-sixth-vi/Cinora/packs/index.json"

  /** One volume/brightness style inside a pack. */
  data class SliderDef(
    val id: String,
    val name: String,
    val sub: String,
    /** Which drawing to use (built into the app), e.g. "crescent". */
    val renderer: String,
    val brightColor: Long,
    val volumeColor: Long,
    /** Extra numbers for the drawing (sizes, glow strength). */
    val params: Map<String, Float> = emptyMap(),
    /** Artwork file names inside the pack, if the style uses pictures. */
    val brightArt: String? = null,
    val volumeArt: String? = null
  )

  /** One seek-bar look inside a pack. */
  data class SeekDef(val id: String, val name: String, val renderer: String, val from: Long, val to: Long, val params: Map<String, Float> = emptyMap())

  /** One ambience inside a pack (used from 1.3 batch C). */
  data class AmbienceDef(val id: String, val name: String, val sub: String, val renderer: String, val colors: List<Long>, val art: List<String> = emptyList())

  data class PackInfo(
    val id: String,
    val name: String,
    val description: String,
    val version: Int,
    /** Download size in bytes. */
    val size: Long,
    /** The pack file (a zip). */
    val url: String,
    /** Kinds of video it suits: "anime", "movie", "music"… */
    val forTypes: List<String>,
    /** Oldest app version (versionCode) that can use it. */
    val minApp: Int,
    val accent: Long,
    val sliders: List<SliderDef>,
    val ambiences: List<AmbienceDef>,
    val seekbars: List<SeekDef> = emptyList()
  )

  /** A pack saved on the phone. */
  data class Installed(val info: PackInfo, val dir: File)

  sealed class Job {
    data class Downloading(val progress: Float) : Job()
    data class Failed(val reason: String) : Job()
  }

  private val _index = MutableStateFlow<List<PackInfo>>(emptyList())
  /** Every pack you can get (from the list online, or the last copy saved). */
  val index: StateFlow<List<PackInfo>> = _index.asStateFlow()

  private val _installed = MutableStateFlow<Map<String, Installed>>(emptyMap())
  val installed: StateFlow<Map<String, Installed>> = _installed.asStateFlow()

  private val _jobs = MutableStateFlow<Map<String, Job>>(emptyMap())
  /** Downloads in progress or failed, by pack id. */
  val jobs: StateFlow<Map<String, Job>> = _jobs.asStateFlow()

  private val _loading = MutableStateFlow(false)
  val loading: StateFlow<Boolean> = _loading.asStateFlow()

  private var root: File? = null
  private var sp: SharedPreferences? = null
  private var appCode = 0

  private val http by lazy {
    OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).retryOnConnectionFailure(true).build()
  }

  fun init(context: Context) {
    if (root != null) return
    val app = context.applicationContext
    root = File(app.filesDir, "packs").apply { mkdirs() }
    sp = app.getSharedPreferences("packs", Context.MODE_PRIVATE)
    appCode = runCatching {
      val pi = app.packageManager.getPackageInfo(app.packageName, 0)
      if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else @Suppress("DEPRECATION") pi.versionCode
    }.getOrDefault(0)
    // The last list we saw, so the store opens offline too.
    runCatching { File(root, "index.json").takeIf { it.exists() }?.readText()?.let { _index.value = parseIndex(it) } }
    loadInstalled()
  }

  private fun loadInstalled() {
    val r = root ?: return
    val map = LinkedHashMap<String, Installed>()
    r.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
      runCatching { parsePack(JSONObject(File(dir, "pack.json").readText())) }.getOrNull()?.let { map[it.id] = Installed(it, dir) }
    }
    _installed.value = map
  }

  /** Gets the latest list of packs. Keeps the saved list if there's no connection. */
  suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
    _loading.value = true
    try {
      val text = http.newCall(Request.Builder().url(INDEX_URL).header("Cache-Control", "no-cache").build()).execute().use { r ->
        if (!r.isSuccessful) return@withContext false
        r.body?.string() ?: return@withContext false
      }
      val list = parseIndex(text)
      if (list.isEmpty()) return@withContext false
      _index.value = list
      runCatching { File(root, "index.json").writeText(text) }
      true
    } catch (_: Exception) {
      false
    } finally {
      _loading.value = false
    }
  }

  /** True when this app is too old for the pack. */
  fun needsUpdate(p: PackInfo) = appCode in 1 until p.minApp

  /** A newer version of an installed pack is in the list. */
  fun hasUpdate(id: String): Boolean {
    val have = _installed.value[id]?.info?.version ?: return false
    val online = _index.value.firstOrNull { it.id == id }?.version ?: return false
    return online > have
  }

  /**
   * Downloads and unpacks a pack. Picks up where it stopped if the connection drops,
   * and retries a few times on a weak network.
   */
  suspend fun download(p: PackInfo): Boolean = withContext(Dispatchers.IO) {
    val r = root ?: return@withContext false
    if (_jobs.value[p.id] is Job.Downloading) return@withContext false
    setJob(p.id, Job.Downloading(0f))
    val part = File(r, "${p.id}.zip.part")
    var tries = 0
    while (true) {
      try {
        val have = if (part.exists()) part.length() else 0L
        val req = Request.Builder().url(p.url).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
        http.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) throw IllegalStateException("The pack couldn't be downloaded (${resp.code})")
          val resumed = resp.code == 206
          val body = resp.body ?: throw IllegalStateException("Empty download")
          val total = if (resumed) have + body.contentLength() else body.contentLength().takeIf { it > 0 } ?: p.size
          java.io.FileOutputStream(part, resumed).use { out ->
            body.byteStream().use { input ->
              val buf = ByteArray(16 * 1024)
              var done = if (resumed) have else 0L
              var lastShown = 0L
              while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                done += n
                if (done - lastShown > 32 * 1024) {
                  lastShown = done
                  if (total > 0) setJob(p.id, Job.Downloading((done.toFloat() / total).coerceIn(0f, 1f)))
                }
              }
            }
          }
        }
        break
      } catch (e: Exception) {
        tries++
        if (tries >= 4) {
          setJob(p.id, Job.Failed(if (com.example.core.WeakNet.online.value) "Download stopped. Tap to try again" else "No connection. Tap to try again"))
          return@withContext false
        }
        kotlinx.coroutines.delay(2000L * tries)
      }
    }
    // Unpack into a fresh folder, then swap it in.
    val tmp = File(r, "${p.id}.new").apply { deleteRecursively(); mkdirs() }
    val ok = runCatching { unzip(part, tmp) }.isSuccess && File(tmp, "pack.json").exists()
    part.delete()
    if (!ok) {
      tmp.deleteRecursively()
      setJob(p.id, Job.Failed("The pack file was damaged. Tap to try again"))
      return@withContext false
    }
    val dir = File(r, p.id)
    dir.deleteRecursively()
    tmp.renameTo(dir)
    clearJob(p.id)
    loadInstalled()
    true
  }

  /** Removes a pack. Styles from it go back to the default. */
  fun delete(id: String) {
    val r = root ?: return
    File(r, id).deleteRecursively()
    File(r, "$id.zip.part").delete()
    clearJob(id)
    loadInstalled()
    val style = com.example.ui.components.HudStyle.style.value
    if (style.startsWith("pack:$id/")) com.example.ui.components.HudStyle.setStyle("dial")
    if (com.example.core.ExtrasPrefs.sliderStyle.value.startsWith("pack:$id/")) com.example.core.ExtrasPrefs.setSliderStyle("Classic")
  }

  /** Every slider style from installed packs, as "pack:<pack>/<style>" keys. */
  fun sliderStyles(): List<Pair<String, SliderDef>> =
    _installed.value.values.flatMap { inst -> inst.info.sliders.map { "pack:${inst.info.id}/${it.id}" to it } }

  /** Finds a pack style by its key (from an installed pack, or the online list for previews). */
  fun slider(key: String): Pair<SliderDef, File?>? {
    if (!key.startsWith("pack:")) return null
    val (packId, styleId) = key.removePrefix("pack:").split('/', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
    _installed.value[packId]?.let { inst -> inst.info.sliders.firstOrNull { it.id == styleId }?.let { return it to inst.dir } }
    _index.value.firstOrNull { it.id == packId }?.sliders?.firstOrNull { it.id == styleId }?.let { return it to null }
    return null
  }

  /** Every seek-bar look from installed packs, as "pack:<pack>/<look>" keys. */
  fun seekStyles(): List<Pair<String, SeekDef>> =
    _installed.value.values.flatMap { inst -> inst.info.seekbars.map { "pack:${inst.info.id}/${it.id}" to it } }

  fun seek(key: String): SeekDef? = findIn(key) { it.seekbars.map { s -> s.id to s } }

  /** Every ambience from installed packs. */
  fun ambienceStyles(): List<Pair<String, AmbienceDef>> =
    _installed.value.values.flatMap { inst -> inst.info.ambiences.map { "pack:${inst.info.id}/${it.id}" to it } }

  fun ambience(key: String): Pair<AmbienceDef, File?>? {
    if (!key.startsWith("pack:")) return null
    val (packId, id) = key.removePrefix("pack:").split('/', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
    _installed.value[packId]?.let { inst -> inst.info.ambiences.firstOrNull { it.id == id }?.let { return it to inst.dir } }
    _index.value.firstOrNull { it.id == packId }?.ambiences?.firstOrNull { it.id == id }?.let { return it to null }
    return null
  }

  private fun <T> findIn(key: String, pick: (PackInfo) -> List<Pair<String, T>>): T? {
    if (!key.startsWith("pack:")) return null
    val (packId, id) = key.removePrefix("pack:").split('/', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
    val pack = _installed.value[packId]?.info ?: _index.value.firstOrNull { it.id == packId } ?: return null
    return pick(pack).firstOrNull { it.first == id }?.second
  }

  /** Name of any pack look (slider, seek bar or ambience) by its key, for Settings. */
  fun nameOf(key: String): String? =
    slider(key)?.first?.name ?: seek(key)?.name ?: ambience(key)?.first?.name

  private fun setJob(id: String, j: Job) { _jobs.value = _jobs.value + (id to j) }
  private fun clearJob(id: String) { _jobs.value = _jobs.value - id }

  /** Unzips safely (no file can land outside the pack's folder). */
  private fun unzip(zip: File, into: File) {
    val base = into.canonicalPath + File.separator
    ZipInputStream(zip.inputStream().buffered()).use { z ->
      while (true) {
        val e = z.nextEntry ?: break
        val out = File(into, e.name)
        if (!out.canonicalPath.startsWith(base)) throw SecurityException("Bad entry")
        if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { z.copyTo(it) } }
      }
    }
  }

  // ---- Reading the list and pack files ----

  private fun color(s: String?, fallback: Long): Long =
    s?.removePrefix("#")?.let { h -> runCatching { (if (h.length == 6) "FF$h" else h).toLong(16) }.getOrNull() } ?: fallback

  private fun parseIndex(text: String): List<PackInfo> =
    runCatching { JSONObject(text).optJSONArray("packs") ?: JSONArray() }.getOrDefault(JSONArray()).let { a ->
      (0 until a.length()).mapNotNull { runCatching { parsePack(a.getJSONObject(it)) }.getOrNull() }
    }

  private fun parsePack(o: JSONObject): PackInfo {
    fun strs(a: JSONArray?) = a?.let { arr -> (0 until arr.length()).map { arr.getString(it) } }.orEmpty()
    val sliders = o.optJSONArray("sliders")?.let { a ->
      (0 until a.length()).map { i ->
        val s = a.getJSONObject(i)
        val params = s.optJSONObject("params")?.let { p -> p.keys().asSequence().associateWith { k -> p.optDouble(k).toFloat() } }.orEmpty()
        SliderDef(
          id = s.getString("id"), name = s.getString("name"), sub = s.optString("sub"),
          renderer = s.getString("renderer"),
          brightColor = color(s.optString("brightColor", null), 0xFFFFA040), volumeColor = color(s.optString("volumeColor", null), 0xFF9B5CFF),
          params = params,
          brightArt = s.optString("brightArt").takeIf { it.isNotBlank() }, volumeArt = s.optString("volumeArt").takeIf { it.isNotBlank() }
        )
      }
    }.orEmpty()
    val ambiences = o.optJSONArray("ambiences")?.let { a ->
      (0 until a.length()).map { i ->
        val s = a.getJSONObject(i)
        AmbienceDef(s.getString("id"), s.getString("name"), s.optString("sub"), s.getString("renderer"),
          s.optJSONArray("colors")?.let { c -> (0 until c.length()).map { color(c.getString(it), 0xFFFFFFFF) } }.orEmpty(), strs(s.optJSONArray("art")))
      }
    }.orEmpty()
    val seekbars = o.optJSONArray("seekbars")?.let { a ->
      (0 until a.length()).map { i ->
        val s = a.getJSONObject(i)
        val params = s.optJSONObject("params")?.let { p -> p.keys().asSequence().associateWith { k -> p.optDouble(k).toFloat() } }.orEmpty()
        SeekDef(s.getString("id"), s.getString("name"), s.getString("renderer"), color(s.optString("from", null), 0xFFFF9A3C), color(s.optString("to", null), 0xFF9B5CFF), params)
      }
    }.orEmpty()
    return PackInfo(
      id = o.getString("id"), name = o.getString("name"), description = o.optString("description"),
      version = o.optInt("version", 1), size = o.optLong("size", 0), url = o.optString("url"),
      forTypes = strs(o.optJSONArray("forTypes")), minApp = o.optInt("minApp", 0),
      accent = color(o.optString("accent", null), 0xFFFF8A3D),
      sliders = sliders, ambiences = ambiences, seekbars = seekbars
    )
  }
}
