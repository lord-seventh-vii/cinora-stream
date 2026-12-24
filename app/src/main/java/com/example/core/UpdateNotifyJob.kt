package com.example.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 1.2 Cascade: once a day, in the background, asks GitHub whether a new version is out and shows a
 * phone notification (once per version). Uses the "Check for updates automatically" switch.
 */
class UpdateNotifyJob : JobService() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var work: Job? = null

  override fun onStartJob(params: JobParameters): Boolean {
    work = scope.launch {
      runCatching {
        val app = applicationContext
        CorePrefs.init(app)
        if (!CorePrefs.autoUpdateCheck.value) return@runCatching
        val u = UpdateChecker.fetchLatest() ?: return@runCatching
        val p = app.getSharedPreferences("cinora_update_notify", Context.MODE_PRIVATE)
        if (p.getString("notified", null) == u.version || CorePrefs.skippedVersion == u.version) return@runCatching
        notify(app, u)
        p.edit().putString("notified", u.version).apply()
      }
      jobFinished(params, false)
    }
    return true
  }

  override fun onStopJob(params: JobParameters): Boolean {
    work?.cancel()
    return true
  }

  companion object {
    private const val ID = 7201
    private const val CHANNEL = "cinora_updates"
    const val EXTRA_OPEN_UPDATE = "cinora_open_update"

    fun schedule(context: Context) {
      runCatching {
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        if (js.allPendingJobs.any { it.id == ID }) return
        js.schedule(
          JobInfo.Builder(ID, ComponentName(context, UpdateNotifyJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(24L * 60 * 60 * 1000)
            .setPersisted(true)
            .build()
        )
      }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun notify(context: Context, u: UpdateChecker.Update) {
      if (Build.VERSION.SDK_INT >= 26) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm?.getNotificationChannel(CHANNEL) == null) {
          nm?.createNotificationChannel(NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT))
        }
      }
      val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)?.putExtra(EXTRA_OPEN_UPDATE, true)
      val pi = open?.let { PendingIntent.getActivity(context, ID, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
      val name = listOf(AppInfo.NAME, u.version, u.codename).filter { it.isNotBlank() }.joinToString(" ")
      val n = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(android.R.drawable.stat_sys_download_done)
        .setContentTitle("$name is available")
        .setContentText("Tap to see what's new and update.")
        .setAutoCancel(true)
        .apply { if (pi != null) setContentIntent(pi) }
        .build()
      runCatching { NotificationManagerCompat.from(context).notify(ID, n) }
    }
  }
}
