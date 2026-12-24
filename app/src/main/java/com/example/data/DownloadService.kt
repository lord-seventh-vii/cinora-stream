package com.example.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/**
 * Keeps Plexo alive while downloads run, with a progress notification, so downloads finish even
 * when the app is closed or the screen is off.
 */
class DownloadService : Service() {
  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val n = build(this, "Downloading", "Getting ready", -1)
    runCatching {
      if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
      else startForeground(ID, n)
    }
    return START_NOT_STICKY
  }

  companion object {
    private const val ID = 4207
    private const val DONE_ID = 4208
    private const val CHANNEL = "plexo_downloads"

    private fun channel(ctx: Context) {
      if (Build.VERSION.SDK_INT >= 26) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
          nm.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        }
      }
    }

    private fun build(ctx: Context, title: String, text: String, pct: Int): Notification {
      channel(ctx)
      val open =
        PendingIntent.getActivity(
          ctx,
          0,
          Intent(ctx, com.example.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
          PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
      return NotificationCompat.Builder(ctx, CHANNEL)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(if (pct >= 0) "$title · $pct%" else title)
        .setContentText(text)
        .setOnlyAlertOnce(true)
        .setOngoing(true)
        .setContentIntent(open)
        .setProgress(100, pct.coerceAtLeast(0), pct < 0)
        .build()
    }

    fun start(ctx: Context) {
      runCatching {
        val i = Intent(ctx, DownloadService::class.java)
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
      }
    }

    fun update(ctx: Context, title: String, text: String, pct: Int) {
      runCatching { ctx.getSystemService(NotificationManager::class.java).notify(ID, build(ctx, title, text, pct)) }
    }

    fun done(ctx: Context, title: String) {
      runCatching {
        channel(ctx)
        val n =
          NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Downloaded")
            .setContentText(title)
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(DONE_ID, n)
      }
    }

    fun stop(ctx: Context) {
      runCatching { ctx.stopService(Intent(ctx, DownloadService::class.java)) }
    }
  }
}
