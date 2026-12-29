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
 * 表盘复杂功能：支持 SHORT_TEXT 与 LONG_TEXT 显示下一节课。
 */
class NextClassComplicationService : SuspendingComplicationDataSourceService() {
    override fun getPreviewData(type: ComplicationType): ComplicationData? = when (type) {
        ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
            text = PlainComplicationText.Builder("08:10").build(),
            contentDescription = PlainComplicationText.Builder("下一节课").build()
        ).setTitle(PlainComplicationText.Builder("高数").build()).build()

        ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
            text = PlainComplicationText.Builder("高等数学 · 东1-201 · 08:10").build(),
            contentDescription = PlainComplicationText.Builder("下一节课").build()
        ).build()

        else -> null
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val snapshot = WatchSnapshotStore.load(applicationContext)
        val status = WatchScheduleEvaluator.evaluateNextClass(snapshot, System.currentTimeMillis())
        val tapIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            Intent(applicationContext, WearMainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return when (request.complicationType) {
            ComplicationType.SHORT_TEXT -> buildShortText(status, tapIntent)
            ComplicationType.LONG_TEXT -> buildLongText(status, tapIntent)
            else -> null
        }
    }

    private fun buildShortText(status: NextClassStatus, tapAction: PendingIntent): ShortTextComplicationData {
        val (title, text) = when (status) {
            is NextClassStatus.Ongoing ->
                WatchScheduleEvaluator.shortCourseName(status.course.name, 4) to "${status.remainingMinutes}m"
            is NextClassStatus.Upcoming ->
                WatchScheduleEvaluator.shortCourseName(status.course.name, 4) to WatchScheduleEvaluator.startTimeText(status.course)
            is NextClassStatus.FinishedToday -> "课表" to "已完"
            is NextClassStatus.Holiday -> "课表" to "假期"
            is NextClassStatus.Empty -> "课表" to "--"
        }
        return ShortTextComplicationData.Builder(
            text = PlainComplicationText.Builder(text).build(),
            contentDescription = PlainComplicationText.Builder("下节课 $title $text").build()
        )
            .setTitle(PlainComplicationText.Builder(title).build())
            .setTapAction(tapAction)
            .build()
    }

    private fun buildLongText(status: NextClassStatus, tapAction: PendingIntent): LongTextComplicationData {
        val (title, body) = when (status) {
            is NextClassStatus.Ongoing ->
                status.course.name to
                    "剩${WatchScheduleEvaluator.formatMinutesCompact(status.remainingMinutes)} · ${status.course.location}"
            is NextClassStatus.Upcoming ->
                status.course.name to
                    "${WatchScheduleEvaluator.startTimeText(status.course)} · ${status.course.location}"
            is NextClassStatus.FinishedToday ->
                "今日已下课" to
                    (status.tomorrowFirst?.let { "明 ${WatchScheduleEvaluator.startTimeText(it)} ${it.name}" } ?: if (status.tomorrowUnknown) "明天待同步" else "明天无课")
            is NextClassStatus.Holiday -> status.label to "祝你假期愉快"
            is NextClassStatus.Empty -> "暂无课表" to status.message
        }
        return LongTextComplicationData.Builder(
            text = PlainComplicationText.Builder(body).build(),
            contentDescription = PlainComplicationText.Builder("$title $body").build()
        )
            .setTitle(PlainComplicationText.Builder(title).build())
            .setTapAction(tapAction)
            .build()
    }
}
