package com.glassous.betterhrbust.widget

import androidx.compose.ui.graphics.Color
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.util.SemesterScope
import com.glassous.betterhrbust.core.util.TimetableOverrides
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class NarrowWidgetPendingExamTest {
    private val monday = LocalDate.of(2026, 9, 7)
    private val scope = SemesterScope("2026-2", monday, monday.plusDays(13), monday.plusDays(30), 2)
    private val c = Color.Unspecified
    private val colors = WidgetCardColors(c,c,c,c,c,c,c,c)
    private fun course(id: String, section: Int) = TimetableCell(
        id = id, courseId = id, day = 1, sectionIndex = section, sectionLabel = "第${section}大节",
        courseName = id, courseSeq = "01", location = "示例楼", teacher = "教师",
        weeks = "1周", hoursType = "理论"
    )
    private fun data(shifted: Boolean = false): TimetableWidgetData {
        val pending = TimetableOverrides.buildExamTimetableCells(
            listOf(ExamItem(courseId = "pending", courseName = "pending", time = "2026-09-07",
                location = "示例楼", property = "正常考试")), 1, {1}, scope
        ).single()
        return TimetableWidgetData(
            hasSession = true, hasTimetable = true, currentWeek = 1, todayDay = 1,
            weekRows = emptyList(), todayRows = listOf(
                WidgetDaySlot(1, listOf(WidgetCell(course("ended", 1), true, colors), WidgetCell(pending, true, colors))),
                WidgetDaySlot(3, listOf(WidgetCell(course("future", 3), true, colors))),
                WidgetDaySlot(4, listOf(WidgetCell(course("inactive", 4), false, colors)))
            ), updatedAt = LocalTime.NOON, isDayShiftedToTomorrow = shifted
        )
    }

    @Test fun pendingExamIsNotHiddenByEndedCourseInSamePlaceholderRow() {
        assertEquals(listOf("future", "pending"), data().remainingNarrowCells().map { it.second.course.courseName })
    }

    @Test fun tomorrowShowsRealTimesBeforeUntimedButExcludesInactiveCells() {
        assertEquals(listOf("ended", "future", "pending"), data(shifted = true).remainingNarrowCells().map { it.second.course.courseName })
    }
}
