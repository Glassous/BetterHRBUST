package com.glassous.betterhrbust.widget

import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.util.TimetableOverrides
import com.glassous.betterhrbust.feature.timetable.CombineSlots
import java.time.LocalDate
import java.time.LocalTime

object TimetableWidgetModel {
    /** 停课课程不参与「剩余 / 已上 / 总数」统计：本周这节课并不上。 */
    fun progress(courses: List<WidgetCourse>, now: LocalTime): WidgetDayProgress =
        DualDayAgendaPolicy.progress(courses, now)

    fun teachingWeek(referenceWeek: Int, referenceDate: String, today: LocalDate): Int? =
        com.glassous.betterhrbust.core.util.TeachingWeek.resolve(referenceWeek, referenceDate, today)

    fun dayCourses(cells: List<TimetableCell>, week: Int, today: LocalDate, now: LocalTime? = null): List<WidgetCourse> =
        cells.asSequence()
            .filter { !it.isMovedOut && it.day == today.dayOfWeek.value && AcademicParsers.isCourseActiveInWeek(it.weeks, week) }
            .mapNotNull { cell ->
                val range = TimetableOverrides.effectiveTimeRangeOf(cell)
                if (range == null && !cell.isExam) return@mapNotNull null
                Triple(range?.first, range?.second, cell)
            }
            .sortedWith(compareBy<Triple<LocalTime?, LocalTime?, TimetableCell>>({ it.first ?: LocalTime.MAX }).thenBy { it.third.courseName })
            .map { (start, end, cell) ->
                val timeLabel = if (start != null && end != null) {
                    "%02d:%02d–%02d:%02d".format(start.hour, start.minute, end.hour, end.minute)
                } else {
                    "时间待定"
                }
                val tag = when {
                    cell.isCancelled -> "停课"
                    cell.isExam -> "考试"
                    cell.customCategory == "lab" -> "实验"
                    cell.isCustomCourse -> "自定"
                    cell.isRescheduled -> "调课"
                    else -> ""
                }
                WidgetCourse(
                    name = cell.courseName,
                    location = cell.location.ifBlank { "地点待公布" },
                    time = timeLabel,
                    ongoing = !cell.isCancelled && now != null && start != null && end != null && !now.isBefore(start) && now.isBefore(end),
                    colorKey = com.glassous.betterhrbust.core.ui.theme.CourseColorPalette.keyOf(
                        cell.courseName,
                        cell.courseSeq,
                        cell.courseId,
                        cell.id
                    ),
                    tag = tag,
                    cancelled = cell.isCancelled
                )
            }
            .toList()

    fun remainingCourses(cells: List<TimetableCell>, week: Int, today: LocalDate, now: LocalTime): List<WidgetCourse> =
        progress(dayCourses(cells, week, today, now), now).remaining
}
