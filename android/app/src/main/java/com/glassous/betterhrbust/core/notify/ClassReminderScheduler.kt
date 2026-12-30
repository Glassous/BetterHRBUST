package com.glassous.betterhrbust.core.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.LocalDateTime

/**
 * 上课提示的系统闹钟调度器。
 *
 * - 提醒窗口外：仅注册下一节课前 20 分钟的单次唤醒，平时零轮询、零常驻开销；
 * - 提醒窗口内：注册下一整分跳变点（或上课到点收起时刻）的精确唤醒，作为窗口前台服务的双保险兜底。
 */
object ClassReminderScheduler {
    const val ACTION_REMINDER_TICK = "com.glassous.betterhrbust.action.CLASS_REMINDER_TICK"
    const val ACTION_REMINDER_DISMISS = "com.glassous.betterhrbust.action.CLASS_REMINDER_DISMISS"
    private const val REQUEST_CODE = 20261115
    private const val REQUEST_CODE_DISMISS = 20261116

    private val registration = ClassReminderAlarmRegistration()
    private val dismissRegistration = ClassReminderAlarmRegistration()

    fun schedule(context: Context, target: LocalDateTime?, force: Boolean = false) {
        if (target == null) {
            cancel(context)
            return
        }
        val appContext = context.applicationContext
        val manager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        val nowMillis = System.currentTimeMillis()
        val targetMillis = ClassReminderClock.epochMillis(target)
            .coerceAtLeast(nowMillis + 1_000L)

        val result = registration.schedule(targetMillis, exactAllowed, force) { exact ->
            val pending = pendingIntent(appContext)
            if (exact) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, targetMillis, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, targetMillis, pending)
            }
        }
        when (result) {
            ClassReminderAlarmRegistration.Result.Unchanged -> Unit
            is ClassReminderAlarmRegistration.Result.Registered ->
                islandLog(appContext, "已注册下次上课提醒闹钟：$target（精确=${result.exact}）")
            is ClassReminderAlarmRegistration.Result.Failed ->
                islandLog(appContext, "未能注册上课提醒闹钟，后续重算将重试：${result.cause.message}")
        }
    }

    fun cancel(context: Context) {
        val appContext = context.applicationContext
        registration.cancel {
            runCatching {
                appContext.getSystemService(AlarmManager::class.java)?.cancel(pendingIntent(appContext))
            }.onFailure {
                islandLog(appContext, "取消上课提醒闹钟失败：${it.message}")
            }
        }
    }

    /** 注册开课/开考时刻的独立到点取消闹钟：到达开始时间立即收起通知并停止前台服务。 */
    fun scheduleDismiss(context: Context, start: LocalDateTime?, force: Boolean = false) {
        if (start == null) {
            cancelDismiss(context)
            return
        }
        val appContext = context.applicationContext
        val manager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        val nowMillis = System.currentTimeMillis()
        val targetMillis = ClassReminderClock.epochMillis(start)
            .coerceAtLeast(nowMillis + 250L)

        val result = dismissRegistration.schedule(targetMillis, exactAllowed, force) { exact ->
            val pending = dismissPendingIntent(appContext)
            if (exact) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, targetMillis, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, targetMillis, pending)
            }
        }
        when (result) {
            ClassReminderAlarmRegistration.Result.Unchanged -> Unit
            is ClassReminderAlarmRegistration.Result.Registered ->
                islandLog(appContext, "已注册到点收起闹钟：$start（精确=${result.exact}）")
            is ClassReminderAlarmRegistration.Result.Failed ->
                islandLog(appContext, "未能注册到点收起闹钟：${result.cause.message}")
        }
    }

    fun cancelDismiss(context: Context) {
        val appContext = context.applicationContext
        dismissRegistration.cancel {
            runCatching {
                appContext.getSystemService(AlarmManager::class.java)?.cancel(dismissPendingIntent(appContext))
            }.onFailure {
                islandLog(appContext, "取消到点收起闹钟失败：${it.message}")
            }
        }
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ClassReminderReceiver::class.java).apply {
            action = ACTION_REMINDER_TICK
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun dismissPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ClassReminderReceiver::class.java).apply {
            action = ACTION_REMINDER_DISMISS
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_DISMISS,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
