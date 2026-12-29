package com.glassous.betterhrbust.wear.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.glassous.betterhrbust.wear.data.WatchSnapshotStore

/**
 * 接收手表端上课提醒闹钟与开机/跨天/改时间广播，触发通知并重排后续课程。
 */
class WearClassReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            WearClassReminderManager.ACTION_CLASS_REMINDER -> {
                val courseName = intent.getStringExtra(WearClassReminderManager.EXTRA_COURSE_NAME) ?: return
                val location = intent.getStringExtra(WearClassReminderManager.EXTRA_LOCATION).orEmpty()
                val timeRange = intent.getStringExtra(WearClassReminderManager.EXTRA_TIME_RANGE).orEmpty()
                val minutesLeft = intent.getIntExtra(WearClassReminderManager.EXTRA_MINUTES_LEFT, 15)
                WearClassReminderManager.showReminderNotification(
                    context = context,
                    courseName = courseName,
                    location = location,
                    timeRange = timeRange,
                    minutesLeft = minutesLeft
                )
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                val snapshot = WatchSnapshotStore.load(context)
                WearClassReminderManager.scheduleForSnapshot(context, snapshot)
            }
        }
    }
}
