package com.example.studytimer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import java.util.Calendar

/** Reminder scheduling is independent of the profile screen and survives reboot. */
object ReminderScheduler {
    private fun alarm(context: Context) = requireNotNull(context.getSystemService(AlarmManager::class.java))

    private fun pending(context: Context, receiver: Class<*>, code: Int) = PendingIntent.getBroadcast(
        context, code, Intent(context, receiver),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun startSedentary(context: Context, minutes: Int) {
        val interval = minutes.coerceIn(15, 720) * 60_000L
        alarm(context).setInexactRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + interval, interval,
            pending(context, SedentaryReminderReceiver::class.java, 100))
    }

    fun stopSedentary(context: Context) {
        alarm(context).cancel(pending(context, SedentaryReminderReceiver::class.java, 100))
    }

    /** Schedule the next local-calendar occurrence; avoids DST drift from a fixed 24h interval. */
    fun startDaily(context: Context, hour: Int, minute: Int) {
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        val manager = alarm(context)
        val intent = pending(context, ScheduleStartReminderReceiver::class.java, 200)
        if (android.os.Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()) {
            try {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, intent)
                return
            } catch (_: SecurityException) {}
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, intent)
    }

    fun stopDaily(context: Context) {
        alarm(context).cancel(pending(context, ScheduleStartReminderReceiver::class.java, 200))
    }

    fun restore(context: Context, includeSedentary: Boolean = true) {
        val prefs = context.getSharedPreferences("study_timer_profile", Context.MODE_PRIVATE)
        if (includeSedentary) {
            if (prefs.getBoolean("sedentary_enabled", false)) startSedentary(context, prefs.getInt("sedentary_minutes", 60))
            else stopSedentary(context)
        }
        if (prefs.getBoolean("schedule_enabled", false)) startDaily(context, prefs.getInt("schedule_hour", 9), prefs.getInt("schedule_minute", 0))
        else stopDaily(context)
    }
}

class ReminderRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> ReminderScheduler.restore(context)
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> ReminderScheduler.restore(context, false)
        }
    }
}
