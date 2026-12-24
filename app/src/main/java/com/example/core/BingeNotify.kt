package com.example.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Phone notifications for 1.1 features: new episodes (Binge Buddy) and Movie night reminders. */
object BingeNotify {
  private const val CHANNEL = "cinora_series"

  private fun channel(context: Context) {
    if (Build.VERSION.SDK_INT >= 26) {
      val nm = context.getSystemService(NotificationManager::class.java) ?: return
      if (nm.getNotificationChannel(CHANNEL) == null) {
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "New episodes and reminders", NotificationManager.IMPORTANCE_DEFAULT))
      }
    }
  }

  @android.annotation.SuppressLint("MissingPermission")
  fun show(context: Context, id: Int, title: String, text: String) {
    runCatching {
      channel(context)
      val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
      val pi = open?.let { PendingIntent.getActivity(context, id, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
      val n = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(android.R.drawable.ic_media_play)
        .setContentTitle(title)
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setAutoCancel(true)
        .apply { if (pi != null) setContentIntent(pi) }
        .build()
      NotificationManagerCompat.from(context).notify(id, n)
    }
  }

  fun newEpisodes(context: Context, lines: List<String>) =
    show(context, 7201, "New episodes in your Library", lines.joinToString("\n"))
}
