package com.example.data

import android.content.ContentResolver
import android.net.Uri
import org.json.JSONObject
import java.util.zip.ZipInputStream

/**
 * Reads channel subscriptions from export files. Returns (channel name, channel address) pairs.
 *  - Google Takeout: "subscriptions.csv" (Channel Id, Channel Url, Channel Title), or the Takeout .zip
 *  - NewPipe: subscriptions export JSON {"subscriptions":[{"service_id":0,"url":…,"name":…}]}
 */
object SubscriptionImport {

  fun read(resolver: ContentResolver, uri: Uri): List<Pair<String, String?>> {
    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return emptyList()
    // A Takeout .zip: find the subscriptions CSV inside it.
    if (bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
      ZipInputStream(bytes.inputStream()).use { zip ->
        while (true) {
          val e = zip.nextEntry ?: break
          val n = e.name.lowercase()
          if (!e.isDirectory && n.endsWith(".csv") && (n.contains("subscri") || n.contains("abonn") || n.contains("suscrip") || n.contains("iscri"))) {
            return parseCsv(zip.readBytes().toString(Charsets.UTF_8))
          }
        }
      }
      return emptyList()
    }
    val text = bytes.toString(Charsets.UTF_8).removePrefix("﻿").trim()
    return if (text.startsWith("{")) parseNewPipe(text) else parseCsv(text)
  }

  private fun parseNewPipe(text: String): List<Pair<String, String?>> {
    val arr = JSONObject(text).optJSONArray("subscriptions") ?: return emptyList()
    val out = ArrayList<Pair<String, String?>>()
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      // Service 0 is YouTube; other services (SoundCloud, PeerTube…) are skipped.
      if (o.optInt("service_id", 0) != 0) continue
      val name = o.optString("name").trim()
      val url = o.optString("url").trim().takeIf { it.startsWith("http") }
      if (name.isNotEmpty()) out.add(name to url)
    }
    return out
  }

  private fun parseCsv(text: String): List<Pair<String, String?>> {
    val out = ArrayList<Pair<String, String?>>()
    text.lineSequence().forEach { raw ->
      val line = raw.trim()
      if (line.isEmpty()) return@forEach
      val cells = splitCsv(line)
      val id = cells.firstOrNull { it.trim().matches(Regex("UC[0-9A-Za-z_-]{22}")) }?.trim() ?: return@forEach // also skips the header row
      val url = cells.firstOrNull { it.contains("youtube.com/") }?.trim()?.replaceFirst("http://", "https://")
        ?: "https://www.youtube.com/channel/$id"
      val name = cells.lastOrNull { c -> val t = c.trim(); t.isNotEmpty() && t != id && !t.contains("youtube.com/") }?.trim()
      if (!name.isNullOrEmpty()) out.add(name to url)
    }
    return out
  }

  private fun splitCsv(line: String): List<String> {
    val cells = ArrayList<String>()
    val sb = StringBuilder()
    var quoted = false
    var i = 0
    while (i < line.length) {
      val c = line[i]
      when {
        c == '"' && quoted && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
        c == '"' -> quoted = !quoted
        c == ',' && !quoted -> { cells.add(sb.toString()); sb.clear() }
        else -> sb.append(c)
      }
      i++
    }
    cells.add(sb.toString())
    return cells
  }
}
