package com.glassous.betterhrbust.wear.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.glassous.betterhrbust.wear.WearMainActivity
import com.glassous.betterhrbust.wear.contract.WatchCourse
import com.glassous.betterhrbust.wear.contract.WatchSnapshot
import com.glassous.betterhrbust.wear.data.WatchScheduleEvaluator

/**
 * Wear OS 本地课前提醒管理器：
 * 每次收到新快照 / 跨天 / 开机后，为未来未停课课程排程「课前 15 分钟」提醒。
 */
object WearClassReminderManager {
    const val CHANNEL_ID = "wear_class_reminders"
    const val ACTION_CLASS_REMINDER = "com.glassous.betterhrbust.wear.ACTION_CLASS_REMINDER"
    const val EXTRA_COURSE_NAME = "course_name"
    const val EXTRA_LOCATION = "location"
    const val EXTRA_TIME_RANGE = "time_range"
    const val EXTRA_MINUTES_LEFT = "minutes_left"

    private const val LEAD_TIME_MS = 15 * 60_000L
    private const val ALARM_REQUEST_BASE = 4100
    private const val MAX_SCHEDULED_ALARMS = 12

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "上课提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "课前 15 分钟在手表上提醒下一节课的时间与教室"
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 180L, 90L, 180L)
        }
        manager.createNotificationChannel(channel)
    }

    fun hasNotificationPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    fun scheduleForSnapshot(context: Context, snapshot: WatchSnapshot?, nowEpochMs: Long = System.currentTimeMillis()) {
        val appContext = context.applicationContext
        ensureChannel(appContext)
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        cancelAll(appContext, alarmManager)
        if (snapshot == null) return

        val upcoming = (snapshot.today + snapshot.tomorrow)
            .asSequence()
            .filterNot { it.cancelled }
            .mapNotNull { course ->
                val start = course.startEpochMs ?: return@mapNotNull null
                val triggerAt = start - LEAD_TIME_MS
                if (triggerAt > nowEpochMs) course to triggerAt else null
            }
            .sortedBy { it.second }
            .take(MAX_SCHEDULED_ALARMS)
            .toList()

        upcoming.forEachIndexed { index, (course, triggerAt) ->
            val pendingIntent = buildAlarmPendingIntent(appContext, ALARM_REQUEST_BASE + index, course)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
                } else {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
                }
            } catch (_: SecurityException) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            }
        }
    }

    fun cancelAll(context: Context, alarmManager: AlarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager) {
        val appContext = context.applicationContext
        for (i in 0 until MAX_SCHEDULED_ALARMS) {
            val intent = Intent(appContext, WearClassReminderReceiver::class.java).apply {
                action = ACTION_CLASS_REMINDER
            }
            val pi = PendingIntent.getBroadcast(
                appContext,
                ALARM_REQUEST_BASE + i,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        }
    }

    fun showReminderNotification(
        context: Context,
        courseName: String,
        location: String,
        timeRange: String,
        minutesLeft: Int,
        notificationId: Int = (courseName + timeRange).hashCode()
    ) {
        val appContext = context.applicationContext
        ensureChannel(appContext)
        if (!hasNotificationPermission(appContext)) return

        val tapIntent = PendingIntent.getActivity(
            appContext,
            notificationId,
            Intent(appContext, WearMainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (minutesLeft > 0) "${minutesLeft}分钟后 · $courseName" else "即将上课 · $courseName"
        val body = "$timeRange · $location"

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(com.glassous.betterhrbust.wear.R.mipmap.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$body\n点击查看今日课表与考试安排"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setAutoCancel(true)
            .setContentIntent(tapIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(appContext).notify(notificationId, notification)
        }
    }

    private fun buildAlarmPendingIntent(
        context: Context,
        requestCode: Int,
        course: WatchCourse
    ): PendingIntent {
        val intent = Intent(context, WearClassReminderReceiver::class.java).apply {
            action = ACTION_CLASS_REMINDER
            putExtra(EXTRA_COURSE_NAME, course.name)
            putExtra(EXTRA_LOCATION, course.location)
            putExtra(EXTRA_TIME_RANGE, course.timeRange)
            putExtra(EXTRA_MINUTES_LEFT, 15)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun formatLeadSummary(course: WatchCourse): String =
        "${WatchScheduleEvaluator.startTimeText(course)} · ${course.location}"
}
