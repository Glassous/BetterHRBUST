package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.feature.timetable.CourseTimeStatus
import com.glassous.betterhrbust.feature.timetable.agendaStartMinutes
import com.glassous.betterhrbust.feature.timetable.resolveAgendaCourseTimeStatus
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ExamPendingPresentationPolicyTest {
    private val monday = LocalDate.of(2026, 9, 7)
    private val scope = SemesterScope("2026-2", monday, monday.plusDays(13), monday.plusDays(30), 2)
    private fun exam(time: String) = ExamItem(courseId = "EX", courseName = "考试", time = time, location = "示例楼", property = "正常考试")
    private fun projected(time: String) = TimetableOverrides.buildExamTimetableCells(listOf(exam(time)), 1, {1}, scope).single()
    @Test fun pendingExamHasNoStartMinuteOrClockBasedHighlight() {
        val cell = projected("2026-09-07")
        assertNull(agendaStartMinutes(cell))
        for (minute in listOf(0, 480, 560, 1439)) {
            assertEquals(CourseTimeStatus.NONE, resolveAgendaCourseTimeStatus(cell, minute, 480))
        }
    }
    @Test fun dayAgendaUsesExamOwnTimeNotGridAnchor() {
        val cell = projected("2026-09-07 09:00-11:00")
        assertEquals(540, agendaStartMinutes(cell))
        assertEquals(CourseTimeStatus.UPCOMING, resolveAgendaCourseTimeStatus(cell, 530, 540))
        assertEquals(CourseTimeStatus.ONGOING, resolveAgendaCourseTimeStatus(cell, 620, null))
        assertEquals(CourseTimeStatus.FINISHED, resolveAgendaCourseTimeStatus(cell, 660, null))
    }
    @Test fun lessonTimeTextNeverShowsInventedClock() {
        for ((time, expected) in listOf("2026-09-07" to "时间待定", "2026-09-07 09:00-11:00" to "09:00 - 11:00")) {
            val card = LessonTimelineBuilder.build(
                emptyList(), TimetableOverridesPayload(), listOf(exam(time)),
                semesterTeachingWeeks = 2, firstWeekMonday = monday, weekForDate = {1},
                today = monday, isWinterHolidayOverride = false, semesterScope = scope
            ).filterIsInstance<LessonTimelineEntry.Lesson>().single()
            assertEquals(expected, card.displayTimeRange())
            assertEquals(expected.replace(" - ", "-"), card.displayTimeRange("-"))
        }
    }
}
