package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.feature.timetable.SectionMode
import java.time.LocalDate
import java.time.LocalTime

data class ScheduleAdvanceStatus(
    val todayFinished: Boolean,
    val weekFinished: Boolean,
    val semesterCoursesFinished: Boolean,
    val tomorrow: LocalDate,
    val tomorrowDay: Int,
    val tomorrowWeek: Int?,
    val nextWeek: Int,
    val hasNextWeek: Boolean
)

object ScheduleAdvance {
    fun resolve(
        rawCells: List<TimetableCell>,
        overrides: TimetableOverridesPayload,
        exams: List<ExamItem>,
        currentWeek: Int?,
        semesterTeachingWeeks: Int,
        today: LocalDate,
        now: LocalTime,
        weekForDate: (LocalDate) -> Int?
    ): ScheduleAdvanceStatus {
        val tomorrow = today.plusDays(1)
        val tomorrowDay = tomorrow.dayOfWeek.value
        val maxWeeks = semesterTeachingWeeks.coerceAtLeast(1)
        if (currentWeek == null) {
            return ScheduleAdvanceStatus(
                todayFinished = true,
                weekFinished = true,
                semesterCoursesFinished = true,
                tomorrow = tomorrow,
                tomorrowDay = tomorrowDay,
                tomorrowWeek = null,
                nextWeek = 1,
                hasNextWeek = false
            )
        }

        val todayDay = today.dayOfWeek.value
        val currentCells = TimetableOverrides.buildEffectiveTimetableCells(
            rawCells = rawCells,
            week = currentWeek,
            sectionMode = SectionMode.COMBINE,
            overrides = overrides,
            exams = exams,
            weekForDate = weekForDate
        ).filter { !it.isMovedOut && !it.isCancelled && AcademicParsers.isCourseActiveInWeek(it.weeks, currentWeek) }

        val todayRemaining = currentCells.count { it.day == todayDay && !CourseSchedule.hasEnded(it, now) }
        val todayFinished = todayRemaining == 0
        val weekFinished = todayFinished && currentCells.none { it.day > todayDay }

        var hasFutureWeekCourses = !weekFinished
        if (weekFinished && currentWeek < maxWeeks) {
            for (w in (currentWeek + 1)..maxWeeks) {
                val cells = TimetableOverrides.buildEffectiveTimetableCells(
                    rawCells = rawCells,
                    week = w,
                    sectionMode = SectionMode.COMBINE,
                    overrides = overrides,
                    exams = exams,
                    weekForDate = weekForDate
                )
                if (cells.any { !it.isMovedOut && !it.isCancelled && AcademicParsers.isCourseActiveInWeek(it.weeks, w) }) {
                    hasFutureWeekCourses = true
                    break
                }
            }
        }

        val semesterFinished = weekFinished && !hasFutureWeekCourses
        val tomorrowWeek = weekForDate(tomorrow)?.takeIf { it in 1..maxWeeks }
        val hasNextWeek = weekFinished && !semesterFinished && currentWeek < maxWeeks

        return ScheduleAdvanceStatus(
            todayFinished = todayFinished,
            weekFinished = weekFinished,
            semesterCoursesFinished = semesterFinished,
            tomorrow = tomorrow,
            tomorrowDay = tomorrowDay,
            tomorrowWeek = tomorrowWeek,
            nextWeek = if (hasNextWeek) currentWeek + 1 else currentWeek,
            hasNextWeek = hasNextWeek
        )
    }
}
