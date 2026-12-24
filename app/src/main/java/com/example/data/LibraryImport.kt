package com.example.data

import android.content.ContentResolver
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Reads another app's backup: NewPipe's backup .zip (its newpipe.db database), Flow and other
 * JSON backups, and subscription files (Google Takeout CSV, NewPipe subscriptions JSON).
 * Brings in subscriptions, watch history and playlists. Everything stays on the phone.
 */
object LibraryImport {
  data class Video(val videoId: String, val title: String, val channel: String, val durationMs: Long, val watchedAt: Long, val positionMs: Long = 0L)

  data class Result(
    val source: String,
    val subscriptions: List<Pair<String, String?>> = emptyList(),
    val history: List<Video> = emptyList(),
    val playlists: Map<String, List<Video>> = emptyMap()
  ) {
    val isEmpty get() = subscriptions.isEmpty() && history.isEmpty() && playlists.isEmpty()
  }

  private val ytId = Regex("""(?:v=|youtu\.be/|/shorts/|/embed/|/live/)([0-9A-Za-z_-]{11})""")

  fun videoId(url: String?): String? {
    if (url.isNullOrBlank()) return null
    if (url.matches(Regex("[0-9A-Za-z_-]{11}"))) return url
    return ytId.find(url)?.groupValues?.get(1)
  }

  fun read(context: Context, resolver: ContentResolver, uri: Uri): Result {
    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return Result("")
    if (bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) return readZip(context, bytes, resolver, uri)
    if (bytes.size > 16 && String(bytes, 0, 15, Charsets.US_ASCII) == "SQLite format 3") return readDb(context, bytes, "a backup database")
    val text = bytes.toString(Charsets.UTF_8).removePrefix("﻿").trim()
    if (text.startsWith("{") || text.startsWith("[")) {
      val r = readJson(text)
      if (!r.isEmpty) return r
    }
    // Plain subscription files.
    return Result("a subscriptions file", subscriptions = runCatching { SubscriptionImport.read(resolver, uri) }.getOrDefault(emptyList()))
  }

  private fun readZip(context: Context, bytes: ByteArray, resolver: ContentResolver, uri: Uri): Result {
    var db: ByteArray? = null
    var json: String? = null
    ZipInputStream(bytes.inputStream()).use { zip ->
      while (true) {
        val e = zip.nextEntry ?: break
        if (e.isDirectory) continue
        val n = e.name.lowercase()
        when {
          n.endsWith(".db") && db == null -> db = zip.readBytes()
          n.endsWith(".json") && !n.contains("settings") && !n.contains("preferences") && json == null -> json = zip.readBytes().toString(Charsets.UTF_8)
        }
      }
    }
    db?.let { val r = readDb(context, it, "the backup"); if (!r.isEmpty) return r }
    json?.let { val r = readJson(it); if (!r.isEmpty) return r }
    // A Google Takeout .zip with a subscriptions CSV.
    return Result("Google Takeout", subscriptions = runCatching { SubscriptionImport.read(resolver, uri) }.getOrDefault(emptyList()))
  }

  /** NewPipe's database (also used by apps built on it); other layouts are matched by column names. */
  private fun readDb(context: Context, bytes: ByteArray, label: String): Result {
    val f = File(context.cacheDir, "import_${System.currentTimeMillis()}.db")
    f.writeBytes(bytes)
    return try {
      val db = SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READONLY)
      db.use {
        val tables = HashSet<String>()
        db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c -> while (c.moveToNext()) tables.add(c.getString(0)) }
        val isNewPipe = "streams" in tables && "subscriptions" in tables
        val subs = ArrayList<Pair<String, String?>>()
        val history = ArrayList<Video>()
        val playlists = LinkedHashMap<String, MutableList<Video>>()
        if (isNewPipe) {
          runCatching {
            db.rawQuery("SELECT name, url FROM subscriptions WHERE service_id = 0", null).use { c ->
              while (c.moveToNext()) { val n = c.getString(0)?.trim().orEmpty(); if (n.isNotEmpty()) subs.add(n to c.getString(1)) }
            }
          }
          runCatching {
            val hasState = "stream_state" in tables
            val sql =
              "SELECT s.url, s.title, s.uploader, s.duration, MAX(h.access_date)" + (if (hasState) ", MAX(st.progress_time)" else ", 0") +
                " FROM stream_history h JOIN streams s ON s.uid = h.stream_id" +
                (if (hasState) " LEFT JOIN stream_state st ON st.stream_id = s.uid" else "") +
                " WHERE s.service_id = 0 GROUP BY s.uid ORDER BY MAX(h.access_date) DESC LIMIT 2000"
            db.rawQuery(sql, null).use { c ->
              while (c.moveToNext()) {
                val id = videoId(c.getString(0)) ?: continue
                history.add(Video(id, c.getString(1).orEmpty(), c.getString(2).orEmpty(), c.getLong(3) * 1000L, c.getLong(4), c.getLong(5)))
              }
            }
          }
          runCatching {
            db.rawQuery(
              "SELECT p.name, s.url, s.title, s.uploader, s.duration FROM playlist_stream_join j JOIN playlists p ON p.uid = j.playlist_id JOIN streams s ON s.uid = j.stream_id WHERE s.service_id = 0 ORDER BY p.uid, j.join_index",
              null
            ).use { c ->
              while (c.moveToNext()) {
                val id = videoId(c.getString(1)) ?: continue
                playlists.getOrPut(c.getString(0) ?: "Imported") { ArrayList() }.add(Video(id, c.getString(2).orEmpty(), c.getString(3).orEmpty(), c.getLong(4) * 1000L, 0L))
              }
            }
          }
          return Result("NewPipe", subs, history, playlists)
        }
        // Other apps: look for tables whose columns look like channels or videos.
        for (t in tables) {
          if (t.startsWith("sqlite_") || t.startsWith("android_") || t.startsWith("room_")) continue
          val cols = ArrayList<String>()
          runCatching { db.rawQuery("PRAGMA table_info(`$t`)", null).use { c -> while (c.moveToNext()) cols.add(c.getString(1).lowercase()) } }
          val lt = t.lowercase()
          fun col(vararg names: String) = names.firstOrNull { it in cols }
          if (lt.contains("subscri") || lt.contains("channel")) {
            val name = col("name", "channel_name", "channelname", "title") ?: continue
            val url = col("url", "channel_url", "channelurl")
            runCatching {
              db.rawQuery("SELECT `$name`" + (url?.let { ", `$it`" } ?: "") + " FROM `$t`", null).use { c ->
                while (c.moveToNext()) { val n = c.getString(0)?.trim().orEmpty(); if (n.isNotEmpty()) subs.add(n to if (url != null) c.getString(1) else null) }
              }
            }
          } else if (lt.contains("history")) {
            val idc = col("video_id", "videoid", "url", "id") ?: continue
            val title = col("title", "video_title", "name") ?: continue
            val ch = col("uploader", "channel", "channel_name", "author", "creator")
            runCatching {
              db.rawQuery("SELECT `$idc`, `$title`" + (ch?.let { ", `$it`" } ?: "") + " FROM `$t` LIMIT 2000", null).use { c ->
                while (c.moveToNext()) {
                  val id = videoId(c.getString(0)) ?: continue
                  history.add(Video(id, c.getString(1).orEmpty(), if (ch != null) c.getString(2).orEmpty() else "", 0L, 0L))
                }
              }
            }
          }
        }
        return Result(label, subs, history, playlists)
      }
    } catch (_: Throwable) {
      Result(label)
    } finally {
      f.delete()
    }
  }

  /** JSON backups (Flow and others): finds subscriptions, history and playlists by their names. */
  fun readJson(text: String): Result {
    val root: Any = runCatching { if (text.startsWith("[")) JSONArray(text) else JSONObject(text) }.getOrNull() ?: return Result("")
    val subs = ArrayList<Pair<String, String?>>()
    val history = ArrayList<Video>()
    val playlists = LinkedHashMap<String, MutableList<Video>>()

    fun str(o: JSONObject, vararg keys: String) = keys.firstNotNullOfOrNull { k -> o.optString(k).takeIf { it.isNotBlank() && it != "null" } }

    fun video(o: JSONObject): Video? {
      val id = videoId(str(o, "videoId", "video_id", "id", "url", "link", "videoUrl")) ?: return null
      val dur = o.optLong("duration", o.optLong("durationMs", 0L)).let { if (it in 1..86_400) it * 1000L else it }
      return Video(
        id,
        str(o, "title", "name", "videoTitle").orEmpty(),
        str(o, "channel", "channelName", "uploader", "uploaderName", "author", "creator").orEmpty(),
        dur,
        o.optLong("watchedAt", o.optLong("timestamp", o.optLong("date", 0L))),
        o.optLong("position", o.optLong("progress", o.optLong("positionMs", 0L)))
      )
    }

    fun videos(a: JSONArray): List<Video> = (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { video(it) ?: it.optJSONObject("video")?.let(::video) } }

    fun walk(key: String, v: Any?, depth: Int) {
      if (depth > 4 || v == null) return
      val k = key.lowercase()
      when (v) {
        is JSONArray -> {
          when {
            k.contains("subscri") || k == "channels" -> for (i in 0 until v.length()) {
              val o = v.optJSONObject(i) ?: continue
              if (o.has("service_id") && o.optInt("service_id", 0) != 0) continue
              val n = str(o, "name", "title", "channelName", "channel") ?: continue
              val u: String? = str(o, "url", "channelUrl", "link")
              subs.add(Pair(n, u))
            }
            k.contains("history") -> history.addAll(videos(v))
            k.contains("playlist") -> for (i in 0 until v.length()) {
              val o = v.optJSONObject(i) ?: continue
              val name = str(o, "name", "title") ?: "Imported playlist"
              val arr = listOf("videos", "items", "streams", "entries").firstNotNullOfOrNull { o.optJSONArray(it) } ?: continue
              playlists.getOrPut(name) { ArrayList() }.addAll(videos(arr))
            }
            k.contains("favorite") || k.contains("liked") || k.contains("watchlater") || k.contains("watch_later") ->
              playlists.getOrPut(if (k.contains("later")) "Watch later" else "Liked (imported)") { ArrayList() }.addAll(videos(v))
            else -> for (i in 0 until v.length()) walk(key, v.opt(i), depth + 1)
          }
        }
        is JSONObject -> v.keys().forEach { kk -> walk(kk, v.opt(kk), depth + 1) }
      }
    }
    walk("", root, 0)
    val src = if (text.contains("\"app_version\"") && text.contains("newpipe", true)) "NewPipe" else if (text.contains("flow", true)) "Flow" else "the backup"
    return Result(src, subs.distinctBy { it.first.lowercase() }, history.distinctBy { it.videoId }, playlists)
  }
}
