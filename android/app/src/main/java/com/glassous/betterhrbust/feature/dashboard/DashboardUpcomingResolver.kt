package com.glassous.betterhrbust.feature.dashboard

import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.util.CourseSchedule
import com.glassous.betterhrbust.core.util.DebugScheduleMock
import com.glassous.betterhrbust.core.util.DebugScheduleMode
import com.glassous.betterhrbust.core.util.ScheduleAdvanceStatus
import com.glassous.betterhrbust.core.util.TimetableOverrides
import com.glassous.betterhrbust.feature.timetable.SectionMode
import java.time.LocalDate
import java.time.LocalTime

private val ChineseWeekdays = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

internal fun weekdayLabel(day: Int): String = ChineseWeekdays.getOrElse(day - 1) { "周$day" }

/**
 * 概览页「下节课」区域的统一解析结果：
 * 今日有课则展示今日剩余课程；今日已结束则自动顺延至本周后续有课日或下周（及更后教学周）最近有课日。
 */
data class DashboardUpcomingPlan(
    val courses: List<TimetableCell>,
    val targetWeek: Int,
    val targetDay: Int,
    val isToday: Boolean,
    val isTomorrow: Boolean,
    val isNextWeek: Boolean,
    val weeksAhead: Int
) {
    fun headerPrefix(): String = when {
        isToday -> "下一节"
        weeksAhead == 0 && isTomorrow -> "明日第一节"
        weeksAhead == 0 -> "${weekdayLabel(targetDay)}第一节"
        weeksAhead == 1 && isTomorrow -> "下周 · 明日第一节"
        weeksAhead == 1 -> "下${weekdayLabel(targetDay)}第一节"
        isTomorrow -> "第 $targetWeek 周 · 明日第一节"
        else -> "第 $targetWeek 周${weekdayLabel(targetDay)}第一节"
    }

    fun pillLabel(): String = when {
        isToday -> "${courses.size} 节待上"
        weeksAhead == 0 && isTomorrow -> "明日 ${courses.size} 节"
        weeksAhead == 0 -> "${weekdayLabel(targetDay)} ${courses.size} 节"
        else -> "第 $targetWeek 周 · ${courses.size} 节"
    }
}

object DashboardUpcomingResolver {
    fun resolve(
        rawCells: List<TimetableCell>,
        overrides: TimetableOverridesPayload,
        exams: List<ExamItem>,
        currentWeek: Int?,
        semesterTeachingWeeks: Int,
        today: LocalDate,
        now: LocalTime,
        weekForDate: (LocalDate) -> Int?,
        advance: ScheduleAdvanceStatus,
        currentWeekCells: List<TimetableCell>? = null,
        debugMockMode: DebugScheduleMode = DebugScheduleMock.mode,
        semesterScope: com.glassous.betterhrbust.core.util.SemesterScope? = null
    ): DashboardUpcomingPlan? {
        if (advance.semesterCoursesFinished) return null
        if (currentWeek == null && debugMockMode == DebugScheduleMode.NONE) return null

        val maxWeeks = semesterTeachingWeeks.coerceAtLeast(1)
        val todayDay = today.dayOfWeek.value

        fun cellsFor(week: Int): List<TimetableCell> {
            if (week == currentWeek && currentWeekCells != null) return currentWeekCells
            return TimetableOverrides.buildEffectiveTimetableCells(
                rawCells, week, SectionMode.COMBINE, overrides, exams, weekForDate, semesterScope
            )
        }

        fun coursesOn(
            cells: List<TimetableCell>,
            week: Int,
            day: Int,
            filterEndedAt: LocalTime? = null
        ): List<TimetableCell> = cells.filter { cell ->
            cell.day == day && !cell.isMovedOut && !cell.isCancelled &&
                AcademicParsers.isCourseActiveInWeek(cell.weeks, week) &&
                (filterEndedAt == null || !CourseSchedule.hasEnded(cell, filterEndedAt))
        }.sortedBy { cell ->
            TimetableOverrides.effectiveTimeRangeOf(cell)?.first
                ?: if (cell.isExam) LocalTime.MAX else LocalTime.of(cell.sectionIndex.coerceIn(1, 23), 0)
        }

        // 1. 今日尚未结束的课程
        if (debugMockMode == DebugScheduleMode.NONE && currentWeek != null) {
            val todayCells = cellsFor(currentWeek)
            val todayList = coursesOn(todayCells, currentWeek, todayDay, filterEndedAt = now)
            if (todayList.isNotEmpty()) {
                return DashboardUpcomingPlan(
                    courses = todayList,
                    targetWeek = currentWeek,
                    targetDay = todayDay,
                    isToday = true,
                    isTomorrow = false,
                    isNextWeek = false,
                    weeksAhead = 0
                )
            }
        }

        // 2. 今日已结束，但本周后续几天仍有课（或 TODAY_FINISHED 调试模式）
        if (debugMockMode == DebugScheduleMode.TODAY_FINISHED) {
            val tmWeek = advance.tomorrowWeek ?: currentWeek ?: 1
            val tmDay = advance.tomorrowDay
            val real = coursesOn(cellsFor(tmWeek), tmWeek, tmDay)
            val courses = real.ifEmpty { DebugScheduleMock.sampleTomorrowCells(tmDay) }
            val weeksAhead = (tmWeek - (currentWeek ?: tmWeek)).coerceAtLeast(0)
            return DashboardUpcomingPlan(
                courses = courses,
                targetWeek = tmWeek,
                targetDay = tmDay,
                isToday = false,
                isTomorrow = true,
                isNextWeek = weeksAhead == 1,
                weeksAhead = weeksAhead
            )
        }

        if (!advance.weekFinished && currentWeek != null && debugMockMode != DebugScheduleMode.WEEK_FINISHED) {
            val currentCells = cellsFor(currentWeek)
            for (day in (todayDay + 1)..7) {
                val list = coursesOn(currentCells, currentWeek, day)
                if (list.isNotEmpty()) {
                    val isTomorrow = advance.tomorrowWeek == currentWeek && advance.tomorrowDay == day
                    return DashboardUpcomingPlan(
                        courses = list,
                        targetWeek = currentWeek,
                        targetDay = day,
                        isToday = false,
                        isTomorrow = isTomorrow,
                        isNextWeek = false,
                        weeksAhead = 0
                    )
                }
            }
        }

        // 3. 本周课程已全部结束：自动向后查找下周（及后续教学周）最近有课的一天
        val baseWeek = currentWeek ?: 1
        val startWeek = if (debugMockMode == DebugScheduleMode.WEEK_FINISHED) {
            advance.nextWeek.coerceIn(1, maxWeeks)
        } else {
            (baseWeek + 1).coerceAtMost(maxWeeks)
        }
        if (debugMockMode == DebugScheduleMode.WEEK_FINISHED || baseWeek < maxWeeks) {
            for (week in startWeek..maxWeeks) {
                val weekCells = cellsFor(week)
                for (day in 1..7) {
                    val list = coursesOn(weekCells, week, day)
                    if (list.isNotEmpty()) {
                        val isTomorrow = advance.tomorrowWeek == week && advance.tomorrowDay == day
                        val weeksAhead = (week - baseWeek).coerceAtLeast(1)
                        return DashboardUpcomingPlan(
                            courses = list,
                            targetWeek = week,
                            targetDay = day,
                            isToday = false,
                            isTomorrow = isTomorrow,
                            isNextWeek = weeksAhead == 1,
                            weeksAhead = weeksAhead
                        )
                    }
                }
            }
        }

        if (debugMockMode == DebugScheduleMode.WEEK_FINISHED) {
            return DashboardUpcomingPlan(
                courses = DebugScheduleMock.sampleTomorrowCells(1),
                targetWeek = startWeek,
                targetDay = 1,
                isToday = false,
                isTomorrow = advance.tomorrowWeek == startWeek && advance.tomorrowDay == 1,
                isNextWeek = true,
                weeksAhead = 1
            )
        }

        return null
    }
}
