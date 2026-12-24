package com.example.study

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.TextureView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

/**
 * The tiny person-finding model behind Clean board (the kind video calls use to blur backgrounds).
 * Not shipped inside the app: it is downloaded once, the first time Clean board is turned on,
 * and must be under 1 MB.
 */
object CleanBoardModel {
  /** MediaPipe's selfie segmenter: about 250 KB, 256×256 input, one "person" confidence per pixel. */
  private const val URL =
    "https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_segmenter/float16/latest/selfie_segmenter.tflite"
  private const val MAX_BYTES = 1_048_576L

  sealed class State {
    object Missing : State()
    object Downloading : State()
    object Ready : State()
    data class Failed(val why: String) : State()
  }

  private val _state = MutableStateFlow<State>(State.Missing)
  val state: StateFlow<State> = _state.asStateFlow()

  fun file(context: Context) = File(context.filesDir, "models/person_seg.tflite")

  fun refresh(context: Context) {
    val f = file(context)
    _state.value = if (f.exists() && f.length() in 1..MAX_BYTES) State.Ready else State.Missing
  }

  /** Downloads the model if it isn't on the phone yet. Safe to call more than once. */
  suspend fun ensure(context: Context): Boolean =
    withContext(Dispatchers.IO) {
      val f = file(context)
      if (f.exists() && f.length() in 1..MAX_BYTES) { _state.value = State.Ready; return@withContext true }
      _state.value = State.Downloading
      runCatching {
        val client = okhttp3.OkHttpClient()
        client.newCall(okhttp3.Request.Builder().url(URL).build()).execute().use { resp ->
          if (!resp.isSuccessful) error("download failed (${resp.code})")
          val body = resp.body ?: error("empty download")
          val len = body.contentLength()
          if (len > MAX_BYTES) error("model is larger than 1 MB")
          f.parentFile?.mkdirs()
          val tmp = File(f.parentFile, "person_seg.part")
          body.byteStream().use { input ->
            tmp.outputStream().use { out ->
              val buf = ByteArray(16 * 1024)
              var total = 0L
              while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > MAX_BYTES) error("model is larger than 1 MB")
                out.write(buf, 0, n)
              }
            }
          }
          if (tmp.length() < 20_000) error("download incomplete")
          tmp.renameTo(f)
        }
      }.onFailure { _state.value = State.Failed(it.message ?: "download failed") }
        .onSuccess { _state.value = State.Ready }
      _state.value == State.Ready
    }
}

/** What Clean board hands to the screen four times a second. */
data class BoardFrame(
  /** The remembered board, only over the teacher (transparent elsewhere): drawn on top of the video. */
  val patch: Bitmap,
  /** The whole remembered board (for Board peek and Board catcher). */
  val board: Bitmap,
  /** True when the person-finding model is used; false when the simpler motion fallback is used. */
  val usingModel: Boolean
)

/**
 * Clean board: finds the teacher in each frame, remembers every part of the board it has seen,
 * and patches the teacher's spot with the remembered board. Runs only while switched on, at about
 * 4 frames a second on small frames, to save battery. Drawing the result is done by the GPU.
 *
 * Board memory resets when the camera zooms or moves. Writing hidden behind the teacher appears
 * once they step aside.
 */
class CleanBoardEngine(private val context: Context) {
  private val _frame = MutableStateFlow<BoardFrame?>(null)
  val frame: StateFlow<BoardFrame?> = _frame.asStateFlow()

  /** Fires when Board catcher saved a board (for a short message). */
  private val _saved = MutableStateFlow(0)
  val saved: StateFlow<Int> = _saved.asStateFlow()

  private var interpreter: Any? = null // org.tensorflow.lite.Interpreter, created on first use
  private var inW = 256
  private var inH = 256
  private var outChannels = 1
  private var modelFailed = false

  private var w = 0
  private var h = 0
  private var mem: IntArray = IntArray(0)
  private var prevLum: IntArray = IntArray(0)
  /** How sure we are the teacher is on each pixel, held for a moment after they move away. */
  private var hold: FloatArray = FloatArray(0)
  /** Frames in a row each pixel has been uncovered: the board is only remembered once it's steady. */
  private var clear: ByteArray = ByteArray(0)
  private var moveStrikes = 0
  private var peakInk = 0f
  private var peakSnapshot: IntArray? = null
  private var flip = false
  private var patchA: Bitmap? = null
  private var patchB: Bitmap? = null
  private var boardA: Bitmap? = null
  private var boardB: Bitmap? = null

  /** Video id and title, so caught boards are filed under the right lecture. */
  @Volatile var videoId: String = ""
  @Volatile var videoTitle: String = ""

  fun reset() {
    mem = IntArray(0)
    peakInk = 0f
    peakSnapshot = null
    _frame.value = null
  }

  private fun loadModel() {
    if (interpreter != null || modelFailed) return
    val f = CleanBoardModel.file(context)
    if (!f.exists()) { modelFailed = true; return }
    runCatching {
      val opts = org.tensorflow.lite.Interpreter.Options().setNumThreads(2)
      val itp = org.tensorflow.lite.Interpreter(f, opts)
      val inShape = itp.getInputTensor(0).shape() // [1, h, w, 3]
      inH = inShape[1]; inW = inShape[2]
      val outShape = itp.getOutputTensor(0).shape()
      outChannels = if (outShape.size >= 4) outShape[3] else 1
      interpreter = itp
    }.onFailure { modelFailed = true } // 32-bit phones and unusual models use the motion fallback
  }

  fun close() {
    runCatching { (interpreter as? org.tensorflow.lite.Interpreter)?.close() }
    interpreter = null
  }

  /** The loop: grabs small frames from the video view while [active] says so. */
  suspend fun run(view: () -> TextureView?, videoW: () -> Int, videoH: () -> Int, active: () -> Boolean, catcherOn: () -> Boolean) =
    withContext(Dispatchers.Default) {
      loadModel()
      var grab: Bitmap? = null
      var small: Bitmap? = null
      val paint = Paint(Paint.FILTER_BITMAP_FLAG)
      while (coroutineContext.isActive) {
        val tv = view()
        val vw = videoW()
        val vh = videoH()
        if (active() && tv != null && tv.isAvailable && vw > 0 && vh > 0) {
          val fw = 576
          val fh = ((fw.toFloat() * vh / vw).toInt() / 2 * 2).coerceIn(64, 576)
          if (grab == null || grab.width != fw || grab.height != fh) {
            grab = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
            reset()
          }
          val got = withContext(Dispatchers.Main) { runCatching { tv.getBitmap(grab!!) }.getOrNull() }
          if (got != null) {
            if (small == null || small.width != inW || small.height != inH) small = Bitmap.createBitmap(inW, inH, Bitmap.Config.ARGB_8888)
            Canvas(small!!).drawBitmap(got, null, Rect(0, 0, inW, inH), paint)
            step(got, small!!, catcherOn())
          }
        }
        delay(250) // about 4 frames a second
      }
    }

  private fun step(frameBmp: Bitmap, small: Bitmap, catcher: Boolean) {
    val fw = frameBmp.width
    val fh = frameBmp.height
    val n = fw * fh
    val px = IntArray(n)
    frameBmp.getPixels(px, 0, fw, 0, 0, fw, fh)
    if (w != fw || h != fh || mem.size != n) {
      w = fw; h = fh
      mem = IntArray(n) // alpha 0 = not seen yet
      prevLum = IntArray(n)
      hold = FloatArray(n)
      clear = ByteArray(n)
      moveStrikes = 0
      peakInk = 0f
      peakSnapshot = null
    }
    val lum = IntArray(n) { i -> val c = px[i]; ((c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)) / 10 }

    // 1. Where is the teacher? The model's mask, or (fallback) what moved since the last frame.
    val person = BooleanArray(n)
    val itp = interpreter as? org.tensorflow.lite.Interpreter
    if (itp != null) {
      val sp = IntArray(inW * inH)
      small.getPixels(sp, 0, inW, 0, 0, inW, inH)
      val input = ByteBuffer.allocateDirect(4 * inW * inH * 3).order(ByteOrder.nativeOrder())
      for (c in sp) {
        input.putFloat((c shr 16 and 255) / 255f); input.putFloat((c shr 8 and 255) / 255f); input.putFloat((c and 255) / 255f)
      }
      input.rewind()
      val out = ByteBuffer.allocateDirect(4 * inW * inH * outChannels).order(ByteOrder.nativeOrder())
      val ok = runCatching { itp.run(input, out) }.isSuccess
      if (ok) {
        out.rewind()
        val fb = out.asFloatBuffer()
        for (y in 0 until fh) {
          val my = y * inH / fh
          for (x in 0 until fw) {
            val mx = x * inW / fw
            val base = (my * inW + mx) * outChannels
            val p = if (outChannels >= 2) fb.get(base + 1) else fb.get(base)
            // A teacher far from the camera scores lower than a selfie, so the bar is lower.
            person[y * fw + x] = p > 0.3f
          }
        }
        // Hands and chalk move fast and the model can miss them: add movement close to the teacher.
        val near = dilate(person, fw, fh, 26)
        val moved = BooleanArray(n)
        motionMask(lum, moved)
        for (k in 0 until n) if (moved[k] && near[k]) person[k] = true
      } else motionMask(lum, person)
    } else motionMask(lum, person)
    prevLum = lum

    // Hold the teacher's area for a moment, so the edges they just left aren't remembered blurred.
    for (k in 0 until n) {
      val v = if (person[k]) 1f else hold[k] * 0.55f
      hold[k] = v
      person[k] = v > 0.5f
    }

    // 2. Grow the teacher area so arms, chalk, shadows and the soft edge are covered too.
    val grown = dilate(person, fw, fh, 10)

    // 3. Did the camera move or zoom? Compare the remembered board with what is visible now.
    var diffSum = 0L
    var diffN = 0
    var i = 0
    while (i < n) {
      if (!grown[i] && (mem[i] ushr 24) != 0) {
        val m = mem[i]
        val ml = ((m shr 16 and 255) * 3 + (m shr 8 and 255) * 6 + (m and 255)) / 10
        diffSum += abs(ml - lum[i]); diffN++
      }
      i += 11
    }
    if (diffN > 200 && diffSum / diffN > 32) moveStrikes++ else moveStrikes = 0
    if (moveStrikes >= 2) {
      if (catcher) saveIfInked()
      mem = IntArray(n)
      moveStrikes = 0
      peakInk = 0f
      peakSnapshot = null
    }

    // 4. Remember every part of the board that has been uncovered and steady for two frames.
    //    New writing wins quickly (60 % new), so the memory follows the lecture.
    for (k in 0 until n) {
      if (grown[k]) { clear[k] = 0; continue }
      if (clear[k] < 3) clear[k] = (clear[k] + 1).toByte()
      if (clear[k] < 2) continue
      val c = px[k]
      val m = mem[k]
      mem[k] =
        if ((m ushr 24) == 0) c or (0xFF shl 24)
        else {
          val r = ((m shr 16 and 255) * 2 + (c shr 16 and 255) * 3) / 5
          val g = ((m shr 8 and 255) * 2 + (c shr 8 and 255) * 3) / 5
          val b = ((m and 255) * 2 + (c and 255) * 3) / 5
          (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    // 5. The patch: the remembered board, only where the teacher is (soft edge on the grown ring).
    val patchPx = IntArray(n)
    for (k in 0 until n) {
      if (!grown[k]) continue
      val m = mem[k]
      if ((m ushr 24) == 0) continue // never seen: the teacher stays visible here
      val a = if (person[k]) 255 else 170
      patchPx[k] = (a shl 24) or (m and 0xFFFFFF)
    }
    flip = !flip
    val patch = (if (flip) patchA else patchB)?.takeIf { it.width == fw && it.height == fh } ?: Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
    val board = (if (flip) boardA else boardB)?.takeIf { it.width == fw && it.height == fh } ?: Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
    patch.setPixels(patchPx, 0, fw, 0, 0, fw, fh)
    board.setPixels(mem, 0, fw, 0, 0, fw, fh)
    if (flip) { patchA = patch; boardA = board } else { patchB = patch; boardB = board }
    _frame.value = BoardFrame(patch, board, itp != null)

    // 6. Board catcher: when the board was full and is now being wiped, keep the full one.
    if (catcher) catchBoard()
  }

  /** Fallback without the model: pixels that changed a lot since the last frame belong to the teacher. */
  private fun motionMask(lum: IntArray, out: BooleanArray) {
    if (prevLum.size != lum.size) return
    for (k in lum.indices) out[k] = abs(lum[k] - prevLum[k]) > 26
  }

  private fun dilate(src: BooleanArray, fw: Int, fh: Int, r: Int): BooleanArray {
    val tmp = BooleanArray(src.size)
    for (y in 0 until fh) {
      var last = -10_000
      val row = y * fw
      for (x in 0 until fw) { if (src[row + x]) last = x; if (x - last <= r) tmp[row + x] = true }
      last = 10_000
      for (x in fw - 1 downTo 0) { if (src[row + x]) last = x; if (last - x <= r) tmp[row + x] = true }
    }
    val out = BooleanArray(src.size)
    for (x in 0 until fw) {
      var last = -10_000
      for (y in 0 until fh) { if (tmp[y * fw + x]) last = y; if (y - last <= r) out[y * fw + x] = true }
      last = 10_000
      for (y in fh - 1 downTo 0) { if (tmp[y * fw + x]) last = y; if (last - y <= r) out[y * fw + x] = true }
    }
    return out
  }

  /** How much of the remembered board is written on (0..1), against the board's own colour. */
  private fun inkAmount(): Float {
    val samples = ArrayList<Int>(mem.size / 16)
    var k = 0
    while (k < mem.size) {
      val m = mem[k]
      if ((m ushr 24) != 0) samples += ((m shr 16 and 255) * 3 + (m shr 8 and 255) * 6 + (m and 255)) / 10
      k += 16
    }
    if (samples.size < 300) return 0f
    val sorted = samples.sorted()
    val bg = sorted[sorted.size / 2]
    val inked = samples.count { abs(it - bg) > 45 }
    return inked.toFloat() / samples.size
  }

  private fun catchBoard() {
    val ink = inkAmount()
    if (ink >= peakInk) {
      peakInk = ink
      if (ink > 0.04f) peakSnapshot = mem.copyOf()
    } else if (peakInk > 0.05f && ink < peakInk * 0.45f) {
      // The board was being erased: save how it looked when it was full.
      peakSnapshot?.let { save(it) }
      peakInk = ink
      peakSnapshot = null
    }
  }

  private fun saveIfInked() {
    if (peakInk > 0.05f) peakSnapshot?.let { save(it) }
  }

  /** 📸 button: saves the board as it is right now. */
  fun catchNow(): Boolean {
    if (mem.isEmpty()) return false
    save(mem.copyOf())
    return true
  }

  private fun save(pixels: IntArray) {
    if (w == 0 || h == 0) return
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    // Never-seen spots become the board's own colour instead of see-through.
    val fill = pixels.firstOrNull { (it ushr 24) != 0 } ?: 0xFF202020.toInt()
    bmp.setPixels(IntArray(pixels.size) { k -> if ((pixels[k] ushr 24) == 0) fill else pixels[k] }, 0, w, 0, 0, w, h)
    BoardStore.save(context, bmp, videoId, videoTitle)
    _saved.value = _saved.value + 1
  }
}
