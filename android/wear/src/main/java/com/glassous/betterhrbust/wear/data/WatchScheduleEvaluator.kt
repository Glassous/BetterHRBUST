package com.glassous.betterhrbust.wear.data

import com.glassous.betterhrbust.wear.contract.WatchCourse
import com.glassous.betterhrbust.wear.contract.WatchSnapshot
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

sealed class NextClassStatus {
    data class Ongoing(
        val course: WatchCourse,
        val remainingMinutes: Int,
        val progress: Float
    ) : NextClassStatus()

    data class Upcoming(
        val course: WatchCourse,
        val minutesUntilStart: Int
    ) : NextClassStatus()

    data class FinishedToday(val tomorrowFirst: WatchCourse?, val tomorrowUnknown: Boolean = false) : NextClassStatus()
    data class Holiday(val label: String) : NextClassStatus()
    data class Empty(val message: String) : NextClassStatus()
}

object WatchScheduleEvaluator {
    private const val STALE_SCHEDULE_MESSAGE = "课表快照已过期，请从手机刷新"

    fun examHistoryKnown(
        snapshot: WatchSnapshot?,
        nowEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean = snapshot?.examHistoryComplete == true &&
        runCatching { LocalDate.parse(snapshot.dateIso) }.getOrNull() ==
        Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()

    fun examEmptyLabel(
        snapshot: WatchSnapshot?,
        compact: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String = if (examHistoryKnown(snapshot, nowEpochMs, zoneId)) {
        if (compact) "无" else "暂无近期考试"
    } else {
        if (compact) "待同步" else "考试待同步"
    }

    /**
     * Resolve relative day buckets and exam countdowns at display time without
     * changing the persisted phone snapshot or its last-synced timestamp.
     */
    fun snapshotForDisplay(
        snapshot: WatchSnapshot?,
        nowEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): WatchSnapshot? {
        if (snapshot == null) return null
        // Undated snapshots are also used for the signed-out / not-yet-synced message.
        if (snapshot.dateIso.isBlank()) return snapshot
        val currentDate = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()
        val snapshotDate = runCatching { LocalDate.parse(snapshot.dateIso) }.getOrNull()
        val daysElapsed = snapshotDate?.let { ChronoUnit.DAYS.between(it, currentDate) }
        if (daysElapsed == 0L) {
            return if (snapshot.tomorrowUnknown) snapshot.copy(tomorrow = emptyList()) else snapshot
        }
        val usableTomorrow = daysElapsed == 1L && !snapshot.tomorrowUnknown
        val exams = if (daysElapsed != null && daysElapsed >= 0L) {
            snapshot.upcomingExams.mapNotNull { exam ->
                val oldDays = exam.countdownDays ?: return@mapNotNull exam
                val remaining = oldDays.toLong() - daysElapsed
                if (remaining < 0L) null else exam.copy(countdownDays = remaining.toInt())
            }
        } else {
            emptyList()
        }
        return snapshot.copy(
            dateIso = currentDate.toString(),
            teachingWeek = null, // The previous day's week does not establish today's week.
            today = if (usableTomorrow) snapshot.tomorrow else emptyList(),
            tomorrow = emptyList(),
            tomorrowUnknown = true,
            upcomingExams = exams,
            examHistoryComplete = false,
            holidayState = WatchSnapshot.HOLIDAY_NONE,
            message = if (usableTomorrow) "" else STALE_SCHEDULE_MESSAGE
        )
    }

    fun evaluateNextClass(
        rawSnapshot: WatchSnapshot?,
        nowEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): NextClassStatus {
        val snapshot = snapshotForDisplay(rawSnapshot, nowEpochMs, zoneId)
        if (snapshot == null) {
            return NextClassStatus.Empty("请打开手机端同步课表")
        }
        if (snapshot.holidayState == WatchSnapshot.HOLIDAY_WINTER) {
            return NextClassStatus.Holiday(if (snapshot.examHistoryComplete) "寒假快乐" else "本学期课程已结束")
        }
        if (snapshot.holidayState == WatchSnapshot.HOLIDAY_SUMMER) {
            return NextClassStatus.Holiday(if (snapshot.examHistoryComplete) "暑假快乐" else "本学期课程已结束")
        }
        if (snapshot.holidayState == WatchSnapshot.HOLIDAY_FINISHED) {
            return NextClassStatus.Holiday("本学期课程已结束")
        }

        val effectiveToday = snapshot.today.filterNot { it.cancelled }
        if (effectiveToday.isEmpty()) {
            return if (snapshot.message.isNotBlank()) {
                NextClassStatus.Empty(snapshot.message)
            } else {
                NextClassStatus.FinishedToday(snapshot.tomorrow.firstOrNull { !it.cancelled }, snapshot.tomorrowUnknown)
            }
        }

        for (course in effectiveToday) {
            val start = course.startEpochMs ?: continue
            val end = course.endEpochMs ?: continue
            if (nowEpochMs in start until end) {
                val total = (end - start).coerceAtLeast(1L).toFloat()
                val elapsed = (nowEpochMs - start).coerceAtLeast(0L).toFloat()
                val remainingMin = (((end - nowEpochMs) + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
                return NextClassStatus.Ongoing(
                    course = course,
                    remainingMinutes = remainingMin,
                    progress = (elapsed / total).coerceIn(0f, 1f)
                )
            }
        }

        val next = effectiveToday.firstOrNull { course ->
            val start = course.startEpochMs ?: return@firstOrNull false
            nowEpochMs < start
        }
        if (next != null) {
            val start = next.startEpochMs!!
            val minutes = (((start - nowEpochMs) + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
            return NextClassStatus.Upcoming(course = next, minutesUntilStart = minutes)
        }

        return NextClassStatus.FinishedToday(snapshot.tomorrow.firstOrNull { !it.cancelled }, snapshot.tomorrowUnknown)
    }

    fun isCourseEnded(course: WatchCourse, nowEpochMs: Long): Boolean {
        val end = course.endEpochMs ?: return false
        return nowEpochMs >= end
    }

    fun isCourseOngoing(course: WatchCourse, nowEpochMs: Long): Boolean {
        if (course.cancelled) return false
        val start = course.startEpochMs ?: return false
        val end = course.endEpochMs ?: return false
        return nowEpochMs in start until end
    }

    fun formatMinutesCompact(minutes: Int): String = when {
        minutes < 60 -> "${minutes}分钟"
        minutes % 60 == 0 -> "${minutes / 60}小时"
        else -> "${minutes / 60}时${minutes % 60}分"
    }

    fun shortCourseName(name: String, maxChars: Int = 4): String {
        val trimmed = name.trim()
        return if (trimmed.length <= maxChars) trimmed else trimmed.take(maxChars)
    }

    fun startTimeText(course: WatchCourse): String =
        course.timeRange.substringBefore('–').substringBefore('-').trim()
}
