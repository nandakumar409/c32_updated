package com.classroom32.app.reminder

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.classroom32.app.C32App
import com.classroom32.app.MainActivity
import com.classroom32.app.core.common.Settings
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * The "school bell": one optional daily reminder. The text never contains scores, topics or commitments,
 * so nothing private shows on the lock screen. The alarm is inexact and needs no special permission.
 */
object Reminders {
    private const val CHANNEL = "school_bell"
    private const val REQUEST = 3201

    private fun pending(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, REQUEST, Intent(ctx, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun nextTriggerMillis(minuteOfDay: Int, now: LocalDateTime = LocalDateTime.now()): Long {
        var t = now.toLocalDate().atTime(LocalTime.of((minuteOfDay / 60) % 24, minuteOfDay % 60))
        if (!t.isAfter(now)) t = t.plusDays(1)
        return t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    fun schedule(ctx: Context, settings: Settings) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (!settings.reminderEnabled) {
            am.cancel(pending(ctx))
            return
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTriggerMillis(settings.reminderMinute), pending(ctx))
    }

    fun cancel(ctx: Context) {
        (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(ctx))
    }

    fun canPost(ctx: Context): Boolean =
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled()

    fun post(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.areNotificationsEnabled()) return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "School bell", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            ctx, REQUEST + 1, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Classroom 32")
            .setContentText("The bell has rung. Time for your next lesson.")
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        nm.notify(REQUEST, n)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val settings = (context.applicationContext as C32App).container.settings
        if (!settings.reminderEnabled) return
        Reminders.post(context)
        Reminders.schedule(context, settings)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val settings = (context.applicationContext as C32App).container.settings
        if (settings.reminderEnabled) Reminders.schedule(context, settings)
    }
}
