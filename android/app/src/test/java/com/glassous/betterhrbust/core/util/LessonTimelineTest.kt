package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.CancelledCourseEntry
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.RescheduleSourceMatch
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class LessonTimelineTest {

    private val firstMonday = LocalDate.of(2026, 9, 7) // 周一

    private fun weekForDate(date: LocalDate): Int? {
        val diff = java.time.temporal.ChronoUnit.DAYS.between(firstMonday, date)
        if (diff < 0) return null
        val w = (diff / 7L).toInt() + 1
        return w.takeIf { it in 1..2 }
    }

    private fun sampleCell(
        id: String,
        name: String,
        day: Int,
        section: Int,
        weeks: String
    ) = TimetableCell(
        id = id,
        courseId = id,
        day = day,
        sectionIndex = section,
        sectionLabel = "第${section}大节",
        courseName = name,
        courseSeq = "01",
        location = "东1-201",
        teacher = "王老师",
        weeks = weeks,
        hoursType = "理论"
    )

    @Test
    fun buildsChronologicalTimelineWithExamsAndHolidayTail() {
        val cells = listOf(
            sampleCell("c2", "数据结构", day = 3, section = 2, weeks = "1-2周"),
            sampleCell("c1", "高等数学", day = 1, section = 1, weeks = "1-2周")
        )
        val exams = listOf(
            ExamItem(
                courseId = "EX01",
                courseName = "高等数学期末考试",
                time = "2026-09-25 09:00-11:00",
                location = "西区1号楼301",
                property = "正常考试",
                isUpcoming = true,
                countdownDays = 10
            )
        )
        val overrides = TimetableOverridesPayload(
            cancelledCourses = listOf(
                CancelledCourseEntry(
                    id = "cancel_1",
                    week = 1,
                    sourceMatch = RescheduleSourceMatch(
                        cellId = "c2",
                        courseId = "c2",
                        courseName = "数据结构",
                        originDay = 3,
                        originCombineSection = 2
                    ),
                    reason = "停课",
                    semesterId = "2026-2"
                )
            )
        )

        val scope = SemesterScope(
            semesterId = "2026-2",
            startDate = firstMonday,
            teachingEndDate = firstMonday.plusDays(13),
            periodEndDate = firstMonday.plusDays(30),
            teachingWeeks = 2
        )
        val entries = LessonTimelineBuilder.build(
            rawCells = cells,
            overrides = overrides,
            exams = exams,
            semesterTeachingWeeks = 2,
            firstWeekMonday = firstMonday,
            weekForDate = ::weekForDate,
            today = firstMonday,
            isWinterHolidayOverride = true,
            semesterScope = scope
        )

        // 第1周高数 + 第2周高数 + 第2周数据结构 + 超出教学周的期末考试 + 末卡期末快乐课 = 5 张
        assertEquals(5, entries.size)
        val first = entries.first() as LessonTimelineEntry.Lesson
        assertEquals("高等数学", first.cell.courseName)
        assertEquals(1, first.week)

        val examEntry = entries[3] as LessonTimelineEntry.Lesson
        assertTrue(examEntry.cell.isExam)
        assertEquals("高等数学期末考试", examEntry.cell.courseName)
        assertEquals(LocalDate.of(2026, 9, 25), examEntry.date)

        val last = entries.last() as LessonTimelineEntry.Holiday
        assertTrue(last.isWinterHoliday)
        assertEquals(3, last.totalLessons)
        assertEquals(1, last.totalExams)
    }

    @Test
    fun resolvesInitialIndexForOngoingUpcomingAndFinished() {
        val cells = listOf(
            sampleCell("c1", "早八课", day = 1, section = 1, weeks = "1周"),
            sampleCell("c2", "下午课", day = 1, section = 3, weeks = "1周")
        )
        val entries = LessonTimelineBuilder.build(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            semesterTeachingWeeks = 1,
            firstWeekMonday = firstMonday,
            weekForDate = ::weekForDate,
            today = firstMonday,
            isWinterHolidayOverride = false
        )
        assertEquals(3, entries.size)

        // 正在上早八课 (08:30)
        assertEquals(
            0,
            LessonTimelineBuilder.resolveInitialIndex(
                entries = entries,
                today = firstMonday,
                now = LocalTime.of(8, 30)
            )
        )
        // 早八已下课、下午课未开始 (11:00) -> 指向下午课
        assertEquals(
            1,
            LessonTimelineBuilder.resolveInitialIndex(
                entries = entries,
                today = firstMonday,
                now = LocalTime.of(11, 0)
            )
        )
        // 全部课程已结束 (22:00) -> 指向末卡「期末快乐课」
        assertEquals(
            2,
            LessonTimelineBuilder.resolveInitialIndex(
                entries = entries,
                today = firstMonday,
                now = LocalTime.of(22, 0)
            )
        )
    }
}
