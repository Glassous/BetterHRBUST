package com.glassous.betterhrbust.wear

import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.wear.contract.WatchCourse
import com.glassous.betterhrbust.wear.contract.WatchExam
import com.glassous.betterhrbust.wear.contract.WatchSnapshot
import com.glassous.betterhrbust.widget.WidgetCourse
import com.glassous.betterhrbust.widget.WidgetSnapshot
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * 将手机端已核验的 [WidgetSnapshot] 映射为推送给 Wear OS 的轻量化 [WatchSnapshot]。
 */
object WatchSnapshotMapper {
    private const val MAX_EXAMS = 10

    fun fromWidgetSnapshot(
        snapshot: WidgetSnapshot,
        nowEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.of("Asia/Shanghai"),
        locale: String = ""
    ): WatchSnapshot {
        val holidayState = when {
            snapshot.isHolidayEgg && snapshot.examHistoryComplete && snapshot.isWinterHoliday ->
                WatchSnapshot.HOLIDAY_WINTER
            snapshot.isHolidayEgg && snapshot.examHistoryComplete ->
                WatchSnapshot.HOLIDAY_SUMMER
            snapshot.semesterCoursesFinished ->
                WatchSnapshot.HOLIDAY_FINISHED
            else ->
                WatchSnapshot.HOLIDAY_NONE
        }
        val tomorrowDate = snapshot.date.plusDays(1)
        return WatchSnapshot(
            schemaVersion = 1,
            updatedAtEpochMs = nowEpochMs,
            dateIso = snapshot.date.toString(),
            teachingWeek = snapshot.week,
            today = snapshot.dualToday.map { it.toWatchCourse(snapshot.date, zoneId) },
            tomorrow = snapshot.dualTomorrow.map { it.toWatchCourse(tomorrowDate, zoneId) },
            tomorrowUnknown = snapshot.dualTomorrowUnknown,
            upcomingExams = snapshot.upcomingExams.toWatchExams(),
            examOverlap = snapshot.examOverlap?.takeIf { it.visibleAt(nowEpochMs) },
            holidayState = holidayState,
            message = snapshot.message,
            locale = locale,
            examHistoryComplete = snapshot.examHistoryComplete
        )
    }

    private fun WidgetCourse.toWatchCourse(date: LocalDate, zoneId: ZoneId): WatchCourse {
        val (startMs, endMs) = parseRangeEpochMs(time, date, zoneId)
        return WatchCourse(
            name = name,
            location = location,
            timeRange = time,
            startEpochMs = startMs,
            endEpochMs = endMs,
            tag = tag,
            cancelled = cancelled,
            colorKey = colorKey
        )
    }

    private fun List<ExamItem>.toWatchExams(): List<WatchExam> =
        asSequence()
            .filter { it.isUpcoming }
            .sortedWith(compareBy<ExamItem> { it.countdownDays ?: Int.MAX_VALUE }.thenBy { it.time })
            .take(MAX_EXAMS)
            .map {
                WatchExam(
                    courseName = it.courseName,
                    timeText = it.time,
                    location = it.location.ifBlank { "考场待公布" },
                    property = it.property,
                    countdownDays = it.countdownDays
                )
            }
            .toList()

    internal fun parseRangeEpochMs(
        timeRange: String,
        date: LocalDate,
        zoneId: ZoneId
    ): Pair<Long?, Long?> {
        val separator = when {
            '–' in timeRange -> '–'
            '-' in timeRange -> '-'
            else -> return null to null
        }
        val parts = timeRange.split(separator, limit = 2)
        if (parts.size != 2) return null to null
        val start = runCatching { LocalTime.parse(parts[0].trim()) }.getOrNull() ?: return null to null
        val end = runCatching { LocalTime.parse(parts[1].trim()) }.getOrNull() ?: return null to null
        val startMs = date.atTime(start).atZone(zoneId).toInstant().toEpochMilli()
        val endMs = date.atTime(end).atZone(zoneId).toInstant().toEpochMilli()
        return startMs to endMs
    }
}
