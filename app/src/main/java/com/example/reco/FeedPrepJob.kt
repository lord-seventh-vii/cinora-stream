package com.example.reco

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.example.plugins.PluginRepository
import com.example.plugins.PluginSandboxEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Prepares the Home feed in the background while the phone is charging or on Wi-Fi,
 * so Home opens with fresh videos at once. Nothing runs on mobile data on battery.
 */
class FeedPrepJob : JobService() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var work: Job? = null

  override fun onStartJob(params: JobParameters): Boolean {
    work = scope.launch {
      runCatching {
        val app = applicationContext
        com.example.core.CorePrefs.init(app)
        com.example.core.NetSettings.init(app)
        com.example.core.ExtrasPrefs.init(app)
        Reco.init(app)
        var waited = 0
        while (!Reco.loaded && waited < 50) { kotlinx.coroutines.delay(100); waited++ }
        if (!Reco.enabled.value) return@runCatching
        withTimeoutOrNull(90_000) {
          val repo = PluginRepository(app)
          repo.loadPlugins()
          val fresh = PluginSandboxEngine(app).fetchHomeFeed(repo.plugins.value)
          if (fresh.isNotEmpty()) {
            // Warm the meaning model for these videos, then save them for the next launch.
            fresh.forEach { Reco.features(it) }
            repo.saveFeedCache(fresh)
          }
        }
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
    private const val CHARGING = 7101
    private const val WIFI = 7102
    private const val EVERY = 4L * 60 * 60 * 1000

    fun schedule(context: Context) {
      runCatching {
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        val cn = ComponentName(context, FeedPrepJob::class.java)
        if (js.allPendingJobs.none { it.id == CHARGING }) {
          js.schedule(
            JobInfo.Builder(CHARGING, cn).setRequiresCharging(true)
              .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(EVERY).setPersisted(false).build()
          )
        }
        if (js.allPendingJobs.none { it.id == WIFI }) {
          js.schedule(
            JobInfo.Builder(WIFI, cn).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
              .setRequiresBatteryNotLow(true).setPeriodic(EVERY).setPersisted(false).build()
          )
        }
      }
    }

    fun cancel(context: Context) {
      runCatching {
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        js.cancel(CHARGING); js.cancel(WIFI)
      }
    }
  }
}
