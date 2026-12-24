package com.example.together

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.util.Calendar

/**
 * Movie night reminders (Family rooms): a weekly reminder on every phone in the room, 15 minutes
 * before (e.g. Sunday 8 PM). Uses a gentle (not exact) alarm, so no special permission is needed.
 */
object MovieNight {
  private const val EXTRA_CODE = "room"

  fun label(at: Int): String {
    if (at < 0) return "Off"
    val days = java.text.DateFormatSymbols.getInstance().weekdays
    val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, (at % 1440) / 60); set(Calendar.MINUTE, at % 60) }
    return (days.getOrNull(at / 1440) ?: "") + " " + java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(c.time)
  }

  /** Next time (15 minutes before the movie) for a weekly [at]. */
  private fun nextTrigger(at: Int, now: Long = System.currentTimeMillis()): Long {
    val c = Calendar.getInstance().apply {
      timeInMillis = now
      set(Calendar.DAY_OF_WEEK, at / 1440)
      set(Calendar.HOUR_OF_DAY, (at % 1440) / 60)
      set(Calendar.MINUTE, at % 60)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
      add(Calendar.MINUTE, -15)
    }
    while (c.timeInMillis <= now) c.add(Calendar.WEEK_OF_YEAR, 1)
    return c.timeInMillis
  }

  private fun pi(context: Context, code: String) =
    PendingIntent.getBroadcast(
      context, code.hashCode(),
      Intent(context, MovieNightReceiver::class.java).putExtra(EXTRA_CODE, code),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

  fun schedule(context: Context, code: String, at: Int) {
    val am = context.getSystemService(AlarmManager::class.java) ?: return
    val p = pi(context, code)
    am.cancel(p)
    if (at < 0) return
    val t = nextTrigger(at)
    runCatching { am.setWindow(AlarmManager.RTC_WAKEUP, t, 10 * 60_000L, p) }
  }

  /** After the phone restarts or the app opens: set every room's reminder again. */
  fun rescheduleAll(context: Context) {
    TogetherExtras.init(context)
    TogetherExtras.movieNights().forEach { (code, at) -> schedule(context, code, at) }
  }

  internal fun codeOf(i: Intent) = i.getStringExtra(EXTRA_CODE)
}

class MovieNightReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action == Intent.ACTION_BOOT_COMPLETED) { MovieNight.rescheduleAll(context); return }
    val code = MovieNight.codeOf(intent) ?: return
    TogetherExtras.init(context)
    val at = TogetherExtras.load(code).movieNight
    if (at < 0) return
    com.example.core.BingeNotify.show(context, 7300 + (code.hashCode() and 0xFF), "🍿 Movie night in 15 minutes", "Your family room $code. Open Cinora and tap Together to join.")
    MovieNight.schedule(context, code, at)
  }
}
