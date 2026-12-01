package com.youssef.yawmiyat

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import java.util.Calendar

/** Daily reminder at a user-chosen time on user-chosen days, per the report.
 *  Inexact alarm: a reminder is not an alarm clock, and exact alarms need a
 *  special permission. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReminderScheduler.onAlarm(context)
    }
}

/** Alarms are cleared by a reboot and by an app update: arm the reminder again. */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try { ReminderScheduler.schedule(context) } catch (_: Exception) {}
    }
}

object ReminderScheduler {
    private const val CHANNEL = "daily_reminder"
    private const val NOTIF_ID = 42

    private fun pendingIntent(c: Context): PendingIntent =
        PendingIntent.getBroadcast(c, 0, Intent(c, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** Next local occurrence of the configured time, today or tomorrow. */
    private fun nextTrigger(c: Context): Long {
        val mins = Prefs.reminderMinutes(c)
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, mins / 60)
            set(Calendar.MINUTE, mins % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    fun schedule(c: Context) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (!Prefs.reminderEnabled(c)) { cancel(c); return }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTrigger(c), pendingIntent(c))
    }

    fun cancel(c: Context) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pendingIntent(c))
    }

    /** Alarm fired: notify when today is one of the chosen days and we have
     *  not already notified today, then arm the next day. */
    fun onAlarm(c: Context) {
        try {
            if (Prefs.reminderEnabled(c)) {
                val now = Calendar.getInstance()
                val dayBit = 1 shl (now.get(Calendar.DAY_OF_WEEK) - 1)
                val todayKey = now.get(Calendar.YEAR) * 1000 + now.get(Calendar.DAY_OF_YEAR)
                if (Prefs.reminderDays(c) and dayBit != 0 && Prefs.reminderLastFired(c) != todayKey) {
                    Prefs.setReminderLastFired(c, todayKey)
                    notifyNow(c)
                }
            }
        } finally {
            schedule(c)
        }
    }

    private fun notifyNow(c: Context) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, c.getString(R.string.reminder),
                NotificationManager.IMPORTANCE_DEFAULT))
        // with the app lock on, the notification hides what it is about
        val text = c.getString(
            if (Prefs.lockEnabled(c)) R.string.reminder_text_private else R.string.reminder_text)
        val open = PendingIntent.getActivity(c, 1, Intent(c, OnboardingActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_leaf)
            .setContentTitle(c.getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { nm.notify(NOTIF_ID, n) } catch (_: SecurityException) {}
    }
}
