package com.example.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Videos taken out of Home's Continue watching row with × (kept out until watched again). */
object ContinueHidden {
  private var prefs: SharedPreferences? = null
  private val _ids = MutableStateFlow<Set<String>>(emptySet())
  val ids: StateFlow<Set<String>> = _ids

  fun init(context: Context) {
    if (prefs != null) return
    val p = context.applicationContext.getSharedPreferences("continue_hidden", Context.MODE_PRIVATE)
    prefs = p
    _ids.value = p.getStringSet("ids", emptySet())?.toSet() ?: emptySet()
  }

  fun hide(id: String) {
    val s = (_ids.value + id).toList().takeLast(300).toSet()
    _ids.value = s
    prefs?.edit()?.putStringSet("ids", s)?.apply()
  }
}
