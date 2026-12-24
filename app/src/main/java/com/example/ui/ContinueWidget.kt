package com.example.ui

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.example.R
import com.example.data.PlexoDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Home-screen widget: Continue watching (three videos) and a quick Search button. */
class ContinueWidget : AppWidgetProvider() {
  override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
    val pending = goAsync()
    scope.launch {
      try { draw(context, manager, ids) } finally { pending.finish() }
    }
  }

  companion object {
    const val ACTION_RESUME = "app.cinora.RESUME"
    const val ACTION_SEARCH = "app.cinora.SEARCH"
    const val EXTRA_ID = "media_id"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Redraws every Cinora widget (after watching something). */
    fun refresh(context: Context) {
      val app = context.applicationContext
      val manager = AppWidgetManager.getInstance(app) ?: return
      val ids = runCatching { manager.getAppWidgetIds(ComponentName(app, ContinueWidget::class.java)) }.getOrNull() ?: return
      if (ids.isEmpty()) return
      scope.launch { runCatching { draw(app, manager, ids) } }
    }

    private suspend fun draw(context: Context, manager: AppWidgetManager, ids: IntArray) {
      // Incognito and App lock keep what you watch off the home screen.
      com.example.core.Bloom.init(context)
      val hidden = com.example.core.Bloom.incognito.value || com.example.core.Bloom.appLock.value || com.example.core.Bloom.kidsLock.value
      val list =
        if (hidden) emptyList()
        else runCatching { PlexoDatabase.getInstance(context).plexoDao().observeHistory().first() }.getOrDefault(emptyList())
          .filter { !it.isFinished && it.lastPositionMs > 0 && it.durationMs > 0 }
          .sortedByDescending { it.updatedAtMs }
          .take(3)
      val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
      for (id in ids) {
        val v = RemoteViews(context.packageName, R.layout.widget_continue)
        val search = Intent(launch).setAction(ACTION_SEARCH).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        v.setOnClickPendingIntent(R.id.widget_search, PendingIntent.getActivity(context, 9100, search, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        v.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, 9099, Intent(launch).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        val rows = listOf(
          Triple(R.id.widget_row0, R.id.widget_title0, R.id.widget_sub0) to R.id.widget_bar0,
          Triple(R.id.widget_row1, R.id.widget_title1, R.id.widget_sub1) to R.id.widget_bar1,
          Triple(R.id.widget_row2, R.id.widget_title2, R.id.widget_sub2) to R.id.widget_bar2
        )
        v.setViewVisibility(R.id.widget_empty, if (list.isEmpty()) View.VISIBLE else View.GONE)
        if (hidden) v.setTextViewText(R.id.widget_empty, "Hidden while Incognito, App lock or Kids lock is on.")
        rows.forEachIndexed { i, (r, bar) ->
          val e = list.getOrNull(i)
          if (e == null) { v.setViewVisibility(r.first, View.GONE); return@forEachIndexed }
          v.setViewVisibility(r.first, View.VISIBLE)
          v.setTextViewText(r.second, e.title)
          val left = ((e.durationMs - e.lastPositionMs) / 60_000L).coerceAtLeast(1)
          v.setTextViewText(r.third, e.creator + " · " + left + " min left")
          v.setProgressBar(bar, 100, (e.lastPositionMs * 100 / e.durationMs).toInt().coerceIn(0, 100), false)
          val open = Intent(launch).setAction(ACTION_RESUME).putExtra(EXTRA_ID, e.mediaId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
          v.setOnClickPendingIntent(r.first, PendingIntent.getActivity(context, 9200 + i, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        manager.updateAppWidget(id, v)
      }
    }
  }
}
