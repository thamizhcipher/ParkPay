package com.parkpay.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.parkpay.core.notifications.DueReminderPlanner
import java.time.ZonedDateTime

/**
 * Schedules the next local 11:00 AM / 9:30 PM due-date reminder check via [AlarmManager].
 * Uses inexact Doze-friendly wakeup so no SCHEDULE_EXACT_ALARM permission is required.
 */
object DueReminderScheduler {

    const val ACTION_CHECK_DUE_REMINDERS = "com.parkpay.action.CHECK_DUE_REMINDERS"
    private const val REQUEST_CODE = 4401

    fun scheduleNext(context: Context, now: ZonedDateTime = ZonedDateTime.now()) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerAtMs = DueReminderPlanner.nextSlotTriggerEpochMs(now)
        val intent = Intent(context, DueReminderReceiver::class.java).apply {
            action = ACTION_CHECK_DUE_REMINDERS
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAtMs,
            pendingIntent
        )
    }
}
