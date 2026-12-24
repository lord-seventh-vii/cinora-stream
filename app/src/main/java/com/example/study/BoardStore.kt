package com.example.study

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A board saved by Board catcher. */
data class CaughtBoard(val file: String, val videoId: String, val title: String, val savedMs: Long)

/**
 * 📸 Board catcher's notebook: clean boards saved on the phone, grouped by lecture,
 * ready to save to the gallery or export as a PDF of notes.
 */
object BoardStore {
  private val _boards = MutableStateFlow<List<CaughtBoard>>(emptyList())
  val boards: StateFlow<List<CaughtBoard>> = _boards.asStateFlow()

  private fun dir(context: Context) = File(context.filesDir, "boards").apply { mkdirs() }
  private fun index(context: Context) = File(dir(context), "index.json")

  fun load(context: Context) {
    _boards.value = runCatching {
      val a = JSONArray(index(context).readText())
      (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        CaughtBoard(o.getString("file"), o.optString("vid"), o.optString("title"), o.optLong("ms"))
      }.filter { File(dir(context), it.file).exists() }
    }.getOrDefault(emptyList())
  }

  @Synchronized
  fun save(context: Context, bmp: Bitmap, videoId: String, title: String) {
    val name = "board_${System.currentTimeMillis()}.jpg"
    runCatching {
      File(dir(context), name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
      _boards.value = _boards.value + CaughtBoard(name, videoId, title, System.currentTimeMillis())
      write(context)
    }
  }

  fun delete(context: Context, b: CaughtBoard) {
    File(dir(context), b.file).delete()
    _boards.value = _boards.value.filterNot { it.file == b.file }
    write(context)
  }

  fun fileOf(context: Context, b: CaughtBoard) = File(dir(context), b.file)

  private fun write(context: Context) {
    val a = JSONArray()
    _boards.value.forEach { a.put(JSONObject().put("file", it.file).put("vid", it.videoId).put("title", it.title).put("ms", it.savedMs)) }
    index(context).writeText(a.toString())
  }

  /** Copies boards into the phone's gallery (Pictures/Cinora Boards). Returns how many were saved. */
  fun saveToGallery(context: Context, list: List<CaughtBoard>): Int {
    var ok = 0
    list.forEach { b ->
      runCatching {
        val src = fileOf(context, b)
        if (Build.VERSION.SDK_INT >= 29) {
          val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, b.file)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Cinora Boards")
          }
          val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("no gallery")
          context.contentResolver.openOutputStream(uri)?.use { out -> src.inputStream().use { it.copyTo(out) } }
        } else {
          val outDir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "Cinora Boards").apply { mkdirs() }
          src.copyTo(File(outDir, b.file), overwrite = true)
        }
        ok++
      }
    }
    return ok
  }

  /**
   * Makes a PDF of notes: one landscape page per board, with the lecture title and time.
   * Saved to Downloads (Android 10+) and offered to share; returns the file to share, or null.
   */
  fun exportPdf(context: Context, list: List<CaughtBoard>, name: String): Uri? =
    runCatching {
      val doc = PdfDocument()
      val pageW = 842
      val pageH = 595
      val text = Paint().apply { isAntiAlias = true; textSize = 14f; color = android.graphics.Color.DKGRAY }
      val fmt = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault())
      list.forEachIndexed { i, b ->
        val bmp = BitmapFactory.decodeFile(fileOf(context, b).absolutePath) ?: return@forEachIndexed
        val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, i + 1).create())
        val c = page.canvas
        c.drawText("${b.title.ifBlank { "Lecture" }} · board ${i + 1} · ${fmt.format(Date(b.savedMs))}", 24f, 30f, text)
        val room = RectF(24f, 44f, pageW - 24f, pageH - 24f)
        val scale = minOf(room.width() / bmp.width, room.height() / bmp.height)
        val dw = bmp.width * scale
        val dh = bmp.height * scale
        val left = room.left + (room.width() - dw) / 2
        c.drawBitmap(bmp, null, RectF(left, room.top, left + dw, room.top + dh), Paint(Paint.FILTER_BITMAP_FLAG))
        doc.finishPage(page)
        bmp.recycle()
      }
      val safe = name.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "Board notes" }.take(60)
      val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
      val out = File(outDir, "$safe.pdf")
      out.outputStream().use { doc.writeTo(it) }
      doc.close()
      if (Build.VERSION.SDK_INT >= 29) {
        runCatching {
          val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "$safe.pdf")
            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Cinora")
          }
          context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)?.let { uri ->
            context.contentResolver.openOutputStream(uri)?.use { o -> out.inputStream().use { it.copyTo(o) } }
          }
        }
      }
      FileProvider.getUriForFile(context, context.packageName + ".files", out)
    }.getOrNull()

  fun share(context: Context, uri: Uri) {
    val send = Intent(Intent.ACTION_SEND).apply {
      type = "application/pdf"
      putExtra(Intent.EXTRA_STREAM, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share board notes").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }
}
