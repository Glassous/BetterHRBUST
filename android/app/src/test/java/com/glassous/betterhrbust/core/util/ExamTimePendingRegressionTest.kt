package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.notify.UpcomingClassResolver
import com.glassous.betterhrbust.feature.dashboard.DashboardUpcomingResolver
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ExamTimePendingRegressionTest {
    private val monday = LocalDate.of(2026, 9, 7)
    private val scope = SemesterScope("2026-2", monday, monday.plusDays(13), monday.plusDays(30), 2)
    private fun weekOf(date: LocalDate): Int? =
        ((date.toEpochDay() - monday.toEpochDay()).toInt() / 7 + 1).takeIf { date >= monday && it in 1..2 }
    private fun exam(id: String, time: String) = ExamItem(
        courseId = id, courseName = id, time = time, location = "示例楼", property = "正常考试"
    )
    private fun projected(exam: ExamItem) =
        TimetableOverrides.buildExamTimetableCells(listOf(exam), 1, ::weekOf, scope).single()
    private fun ordinary() = TimetableCell(
        id = "regular", courseId = "regular", day = 1, sectionIndex = 1, sectionLabel = "第1大节",
        courseName = "早课", courseSeq = "01", location = "示例楼", teacher = "教师",
        weeks = "1周", hoursType = "理论"
    )
    private fun timeline(exams: List<ExamItem>, cells: List<TimetableCell> = emptyList()) =
        LessonTimelineBuilder.build(
            rawCells = cells, overrides = TimetableOverridesPayload(), exams = exams,
            semesterTeachingWeeks = 2, firstWeekMonday = monday, weekForDate = ::weekOf,
            today = monday, isWinterHolidayOverride = false, semesterScope = scope
        )

    @Test fun dateOnlyExamHasNoFabricatedPeriodAndDoesNotFinishDuringSameDay() {
        val cell = projected(exam("date-only", "2026-09-07"))
        assertTrue(cell.isExam)
        assertEquals("时间待定", cell.customTimeText)
        assertEquals("时间待定", cell.sectionLabel)
        assertTrue(cell.customStartTime.isBlank())
        assertTrue(cell.customEndTime.isBlank())
        assertNull(TimetableOverrides.effectiveTimeRangeOf(cell))
        assertFalse(CourseSchedule.hasEnded(cell, LocalTime.of(23, 59)))
    }

    @Test fun malformedAndReversedRangesArePendingRatherThanInvented() {
        for (text in listOf("2026-09-07 14:00-99:00", "2026-09-07 18:00-16:00", "2026-09-07 10:00-10:00")) {
            val cell = projected(exam("bad-time", text))
            assertNull(text, TimetableOverrides.effectiveTimeRangeOf(cell))
            assertFalse(text, CourseSchedule.hasEnded(cell, LocalTime.of(20, 0)))
        }
    }

    @Test fun knownExamAndOrdinaryCourseKeepActualBoundaries() {
        val cell = projected(exam("valid", "2026-09-07 18:00-19:40"))
        assertEquals(LocalTime.of(18, 0) to LocalTime.of(19, 40), TimetableOverrides.effectiveTimeRangeOf(cell))
        assertFalse(CourseSchedule.hasEnded(cell, LocalTime.of(19, 39)))
        assertTrue(CourseSchedule.hasEnded(cell, LocalTime.of(19, 40)))
        assertEquals(LocalTime.of(8, 10) to LocalTime.of(9, 50), TimetableOverrides.effectiveTimeRangeOf(ordinary()))
        assertTrue(CourseSchedule.hasEnded(ordinary(), LocalTime.of(9, 50)))
    }

    @Test fun bothTeachingAndExamWeekCardsPreservePendingTime() {
        val entries = timeline(listOf(exam("teaching", "2026-09-07"), exam("examweek", "2026-09-25")))
            .filterIsInstance<LessonTimelineEntry.Lesson>()
        assertEquals(2, entries.size)
        assertEquals(monday, entries[0].date)
        assertEquals(LocalDate.of(2026, 9, 25), entries[1].date)
        entries.forEach { entry ->
            assertNull(entry.startTime)
            assertNull(entry.endTime)
            assertEquals("时间待定", entry.cell.customTimeText)
            assertEquals(LessonTemporalState.UPCOMING, LessonTimelineBuilder.temporalStateOf(entry, entry.date!!, LocalTime.of(23, 0)))
            assertEquals(LessonTemporalState.PAST, LessonTimelineBuilder.temporalStateOf(entry, entry.date.plusDays(1), LocalTime.MIDNIGHT))
        }
    }

    @Test fun pendingTodayRemainsSelectedAfterKnownLessonsAndBeforeHoliday() {
        val entries = timeline(listOf(exam("pending", "2026-09-07")), listOf(ordinary()))
        val lessons = entries.filterIsInstance<LessonTimelineEntry.Lesson>()
        assertEquals(listOf("早课", "pending"), lessons.map { it.cell.courseName })
        assertEquals(0, LessonTimelineBuilder.resolveInitialIndex(entries, monday, LocalTime.of(8, 30)))
        assertEquals(1, LessonTimelineBuilder.resolveInitialIndex(entries, monday, LocalTime.of(22, 0)))
        assertEquals(entries.lastIndex, LessonTimelineBuilder.resolveInitialIndex(entries, monday.plusDays(1), LocalTime.MIDNIGHT))
    }

    @Test fun scheduleAdvanceDoesNotDeclareTodayFinishedForPendingExam() {
        val pending = exam("pending", "2026-09-07")
        val advance = ScheduleAdvance.resolve(
            rawCells = emptyList(), overrides = TimetableOverridesPayload(), exams = listOf(pending),
            currentWeek = 1, semesterTeachingWeeks = 2, today = monday, now = LocalTime.of(22, 0),
            weekForDate = ::weekOf, semesterScope = scope
        )
        assertFalse(advance.todayFinished)
    }

    @Test fun unknownDateIsNotAssignedToAnyTeachingDay() {
        val exam = exam("unknown-date", "尚未安排")
        assertTrue(TimetableOverrides.buildExamTimetableCells(listOf(exam), 1, ::weekOf, scope).isEmpty())
        assertTrue(timeline(listOf(exam)).filterIsInstance<LessonTimelineEntry.Lesson>().isEmpty())
    }

    @Test fun midnightIsDateBoundaryForPendingButNotForTimedEarlyMorningExam() {
        val entries = timeline(listOf(exam("pending", "2026-09-07"), exam("early", "2026-09-08 00:10-01:00")))
            .filterIsInstance<LessonTimelineEntry.Lesson>()
        val pending = entries.single { it.cell.courseId == "pending" }
        val early = entries.single { it.cell.courseId == "early" }
        val tuesday = monday.plusDays(1)
        assertEquals(LessonTemporalState.UPCOMING, LessonTimelineBuilder.temporalStateOf(pending, monday, LocalTime.of(23, 59)))
        assertEquals(LessonTemporalState.PAST, LessonTimelineBuilder.temporalStateOf(pending, tuesday, LocalTime.MIDNIGHT))
        assertEquals(LessonTemporalState.UPCOMING, LessonTimelineBuilder.temporalStateOf(early, tuesday, LocalTime.MIDNIGHT))
        assertEquals(LessonTemporalState.ONGOING, LessonTimelineBuilder.temporalStateOf(early, tuesday, LocalTime.of(0, 10)))
    }

    @Test fun dateOnlyExamNeverCreatesAnEightAmReminder() {
        val unknown = exam("pending", "2026-09-07")
        assertNull(UpcomingClassResolver.resolve(emptyList(), monday, 1, LocalTime.of(7, 45),
            exams = listOf(unknown), semesterScope = scope))
        val known = exam("real", "2026-09-07 08:10-09:50")
        assertEquals("real", UpcomingClassResolver.resolve(emptyList(), monday, 1, LocalTime.of(7, 45),
            exams = listOf(known), semesterScope = scope)?.courseName)
    }

    @Test fun dashboardPrefersRealUpcomingClockThenKeepsPendingExam() {
        val exams = listOf(exam("pending", "2026-09-07"), exam("timed", "2026-09-07 18:00-19:40"))
        fun plan(now: LocalTime): List<String>? {
            val advance = ScheduleAdvance.resolve(emptyList(), TimetableOverridesPayload(), exams, 1, 2, monday, now, ::weekOf, semesterScope = scope)
            return DashboardUpcomingResolver.resolve(emptyList(), TimetableOverridesPayload(), exams, 1, 2, monday, now, ::weekOf, advance,
                semesterScope = scope)?.courses?.map { it.courseName }
        }
        assertEquals(listOf("timed", "pending"), plan(LocalTime.of(12, 0)))
        assertEquals(listOf("pending"), plan(LocalTime.of(22, 0)))
    }

    private fun assertNoSpecificReminder(text: String) {
        val exams = listOf(exam("pending", text))
        assertNull(text, UpcomingClassResolver.resolve(emptyList(), monday, 1,
            LocalTime.of(8, 15), exams = exams, semesterScope = scope))
        // Retain existing low-frequency daily check but do not arm any fabricated exam boundary.
        assertEquals(text, monday.plusDays(1).atTime(0, 5),
            UpcomingClassResolver.nextReminderWakeup(emptyList(), monday.atTime(7, 0),
                ::weekOf, exams = exams, semesterScope = scope))
    }

    @Test fun invalidEndNeverSchedulesPreciseReminder() = assertNoSpecificReminder("2026-09-07 08:30--25:00")
    @Test fun reversedRangeNeverSchedulesPreciseReminder() = assertNoSpecificReminder("2026-09-07 08:30-08:00")
    @Test fun zeroLengthRangeNeverSchedulesPreciseReminder() = assertNoSpecificReminder("2026-09-07 08:30-08:30")
    @Test fun dateOnlyNeverSchedulesPreciseReminder() = assertNoSpecificReminder("2026-09-07")

    @Test fun validExamKeepsActualReminderWindowAndEnd() {
        val exams = listOf(exam("real", "2026-09-07 08:30-09:40"))
        val upcoming = UpcomingClassResolver.resolve(emptyList(), monday, 1, LocalTime.of(8, 15),
            exams = exams, semesterScope = scope)
        assertEquals(monday.atTime(8, 30), upcoming?.start)
        assertEquals(monday.atTime(9, 40), upcoming?.end)
        assertEquals(monday.atTime(8, 0), UpcomingClassResolver.nextReminderWakeup(emptyList(),
            monday.atTime(7, 0), ::weekOf, exams = exams, semesterScope = scope))
        assertNull(UpcomingClassResolver.resolve(emptyList(), monday, 1, LocalTime.of(8, 30),
            exams = exams, semesterScope = scope))
    }
}
