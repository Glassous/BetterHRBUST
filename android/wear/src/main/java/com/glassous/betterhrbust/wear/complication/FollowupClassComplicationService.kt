package com.glassous.betterhrbust.wear.complication

import android.app.PendingIntent
import android.content.Intent
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.glassous.betterhrbust.wear.WearMainActivity
import com.glassous.betterhrbust.wear.data.NextClassStatus
import com.glassous.betterhrbust.wear.data.WatchScheduleEvaluator
import com.glassous.betterhrbust.wear.data.WatchSnapshotStore

/**
 * 表盘复杂功能：预告再下一节课（或明日首节）。
 */
class FollowupClassComplicationService : SuspendingComplicationDataSourceService() {
    override fun getPreviewData(type: ComplicationType): ComplicationData? = when (type) {
        ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
            text = PlainComplicationText.Builder("10:10").build(),
            contentDescription = PlainComplicationText.Builder("下节预告").build()
        ).setTitle(PlainComplicationText.Builder("编译原理").build()).build()

        ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
            text = PlainComplicationText.Builder("下节 10:10 编译原理 · 东1-201").build(),
            contentDescription = PlainComplicationText.Builder("下节预告").build()
        ).build()

        else -> null
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val nowMs = System.currentTimeMillis()
        val snapshot = WatchScheduleEvaluator.snapshotForDisplay(WatchSnapshotStore.load(applicationContext), nowMs)
        val status = WatchScheduleEvaluator.evaluateNextClass(snapshot, nowMs)
        val upcomingToday = snapshot?.today.orEmpty().filter { !it.cancelled && (it.startEpochMs ?: 0L) > nowMs }
        val followup = when (status) {
            is NextClassStatus.Ongoing -> upcomingToday.firstOrNull() ?: snapshot?.tomorrow?.firstOrNull { !it.cancelled }
            is NextClassStatus.Upcoming -> upcomingToday.drop(1).firstOrNull() ?: snapshot?.tomorrow?.firstOrNull { !it.cancelled }
            is NextClassStatus.FinishedToday -> status.tomorrowFirst
            else -> null
        }

        val tapIntent = PendingIntent.getActivity(
            applicationContext,
            1,
            Intent(applicationContext, WearMainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return when (request.complicationType) {
            ComplicationType.SHORT_TEXT -> {
                val (title, text) = if (followup != null) {
                    WatchScheduleEvaluator.shortCourseName(followup.name, 4) to WatchScheduleEvaluator.startTimeText(followup)
                } else {
                    "下节" to (if (status is NextClassStatus.Empty || snapshot?.tomorrowUnknown == true) "待同步" else "无")
                }
                ShortTextComplicationData.Builder(
                    text = PlainComplicationText.Builder(text).build(),
                    contentDescription = PlainComplicationText.Builder("下节 $title $text").build()
                ).setTitle(PlainComplicationText.Builder(title).build()).setTapAction(tapIntent).build()
            }

            ComplicationType.LONG_TEXT -> {
                val line = if (followup != null) {
                    "下节 ${WatchScheduleEvaluator.startTimeText(followup)} ${followup.name} · ${followup.location}"
                } else if (status is NextClassStatus.Empty) {
                    status.message
                } else if (snapshot?.tomorrowUnknown == true) {
                    "后续课表待同步"
                } else {
                    "后续暂无排课"
                }
                LongTextComplicationData.Builder(
                    text = PlainComplicationText.Builder(line).build(),
                    contentDescription = PlainComplicationText.Builder(line).build()
                ).setTapAction(tapIntent).build()
            }

            else -> null
        }
    }
}
