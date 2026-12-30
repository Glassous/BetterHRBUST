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
import com.glassous.betterhrbust.wear.data.WatchScheduleEvaluator
import com.glassous.betterhrbust.wear.data.WatchSnapshotStore

/**
 * 表盘复杂功能：显示下次考试倒计时。
 */
class NextExamComplicationService : SuspendingComplicationDataSourceService() {
    override fun getPreviewData(type: ComplicationType): ComplicationData? = when (type) {
        ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
            text = PlainComplicationText.Builder("2天").build(),
            contentDescription = PlainComplicationText.Builder("下次考试").build()
        ).setTitle(PlainComplicationText.Builder("考·OS").build()).build()

        ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
            text = PlainComplicationText.Builder("考 · 操作系统 · 2天后").build(),
            contentDescription = PlainComplicationText.Builder("下次考试").build()
        ).build()

        else -> null
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val snapshot = WatchScheduleEvaluator.snapshotForDisplay(
            WatchSnapshotStore.load(applicationContext), System.currentTimeMillis()
        )
        val exam = snapshot?.upcomingExams?.firstOrNull { (it.countdownDays ?: 0) >= 0 }
        val tapIntent = PendingIntent.getActivity(
            applicationContext,
            2,
            Intent(applicationContext, WearMainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return when (request.complicationType) {
            ComplicationType.SHORT_TEXT -> {
                val (title, text) = if (exam != null) {
                    val d = when (exam.countdownDays) {
                        null -> "--"
                        0 -> "今天"
                        else -> "${exam.countdownDays}天"
                    }
                    "考·${WatchScheduleEvaluator.shortCourseName(exam.courseName, 2)}" to d
                } else {
                    "考试" to WatchScheduleEvaluator.examEmptyLabel(snapshot, compact = true)
                }
                ShortTextComplicationData.Builder(
                    text = PlainComplicationText.Builder(text).build(),
                    contentDescription = PlainComplicationText.Builder("$title $text").build()
                ).setTitle(PlainComplicationText.Builder(title).build()).setTapAction(tapIntent).build()
            }

            ComplicationType.LONG_TEXT -> {
                val line = if (exam != null) {
                    val d = when (exam.countdownDays) {
                        null -> ""
                        0 -> " · 今天"
                        else -> " · ${exam.countdownDays}天后"
                    }
                    "考 · ${WatchScheduleEvaluator.shortCourseName(exam.courseName, 6)}$d"
                } else {
                    WatchScheduleEvaluator.examEmptyLabel(snapshot)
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
