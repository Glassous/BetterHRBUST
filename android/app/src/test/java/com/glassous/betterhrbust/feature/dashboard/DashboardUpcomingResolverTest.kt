package com.glassous.betterhrbust.feature.dashboard

import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.util.DebugScheduleMode
import com.glassous.betterhrbust.core.util.ScheduleAdvance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class DashboardUpcomingResolverTest {

    private fun sampleCell(
        id: String,
        day: Int,
        sectionIndex: Int,
        courseName: String,
        weeks: String = "1-16周"
    ) = TimetableCell(
        id = id,
        courseId = id.uppercase(),
        day = day,
        sectionIndex = sectionIndex,
        sectionLabel = "第${sectionIndex * 2 - 1},${sectionIndex * 2}节",
        courseName = courseName,
        courseSeq = "01",
        location = "东1-101",
        teacher = "张老师",
        weeks = weeks,
        hoursType = "理论"
    )

    @Test
    fun `returns today remaining courses when today still has classes`() {
        val monday = LocalDate.of(2026, 11, 9)
        val cells = listOf(
            sampleCell("c1", day = 1, sectionIndex = 1, courseName = "高等数学"),
            sampleCell("c2", day = 1, sectionIndex = 3, courseName = "大学物理"),
            sampleCell("c3", day = 2, sectionIndex = 1, courseName = "大学英语")
        )
        val advance = ScheduleAdvance.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 11,
            semesterTeachingWeeks = 19,
            today = monday,
            now = LocalTime.of(10, 0),
            weekForDate = { 11 }
        )

        val plan = DashboardUpcomingResolver.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 11,
            semesterTeachingWeeks = 19,
            today = monday,
            now = LocalTime.of(10, 0),
            weekForDate = { 11 },
            advance = advance,
            debugMockMode = DebugScheduleMode.NONE
        )

        assertNotNull(plan)
        plan!!
        assertTrue(plan.isToday)
        assertEquals(11, plan.targetWeek)
        assertEquals(1, plan.targetDay)
        assertEquals(listOf("大学物理"), plan.courses.map { it.courseName })
        assertEquals("下一节", plan.headerPrefix())
        assertEquals("1 节待上", plan.pillLabel())
    }

    @Test
    fun `returns tomorrow courses in same week when today finished`() {
        val monday = LocalDate.of(2026, 11, 9)
        val cells = listOf(
            sampleCell("c1", day = 1, sectionIndex = 1, courseName = "高等数学"),
            sampleCell("c2", day = 2, sectionIndex = 2, courseName = "数据结构")
        )
        val advance = ScheduleAdvance.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 11,
            semesterTeachingWeeks = 19,
            today = monday,
            now = LocalTime.of(20, 0),
            weekForDate = { 11 }
        )

        val plan = DashboardUpcomingResolver.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 11,
            semesterTeachingWeeks = 19,
            today = monday,
            now = LocalTime.of(20, 0),
            weekForDate = { 11 },
            advance = advance,
            debugMockMode = DebugScheduleMode.NONE
        )

        assertNotNull(plan)
        plan!!
        assertFalse(plan.isToday)
        assertTrue(plan.isTomorrow)
        assertFalse(plan.isNextWeek)
        assertEquals(11, plan.targetWeek)
        assertEquals(2, plan.targetDay)
        assertEquals("明日第一节", plan.headerPrefix())
        assertEquals("明日 1 节", plan.pillLabel())
    }

    @Test
    fun `skips empty tomorrow and finds later day in current week`() {
        val tuesday = LocalDate.of(2026, 11, 10)
        val cells = listOf(
            sampleCell("c1", day = 2, sectionIndex = 1, courseName = "高等数学"),
            sampleCell("c2", day = 4, sectionIndex = 1, courseName = "操作系统")
        )
        val advance = ScheduleAdvance.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 11,
            semesterTeachingWeeks = 19,
            today = tuesday,
            now = LocalTime.of(12, 0),
            weekForDate = { 11 }
        )

        val plan = DashboardUpcomingResolver.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 11,
            semesterTeachingWeeks = 19,
            today = tuesday,
            now = LocalTime.of(12, 0),
            weekForDate = { 11 },
            advance = advance,
            debugMockMode = DebugScheduleMode.NONE
        )

        assertNotNull(plan)
        plan!!
        assertFalse(plan.isToday)
        assertFalse(plan.isTomorrow)
        assertFalse(plan.isNextWeek)
        assertEquals(11, plan.targetWeek)
        assertEquals(4, plan.targetDay)
        assertEquals("周四第一节", plan.headerPrefix())
        assertEquals("周四 1 节", plan.pillLabel())
    }

    @Test
    fun `automatically shows next week first class when week finished on friday`() {
        val friday = LocalDate.of(2026, 11, 13)
        val cells = listOf(
            sampleCell("c1", day = 5, sectionIndex = 1, courseName = "高等数学"),
            sampleCell("c2", day = 1, sectionIndex = 2, courseName = "线性代数"),
            sampleCell("c3", day = 1, sectionIndex = 4, courseName = "计算机网络")
        )
        val advance = ScheduleAdvance.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 11,
            semesterTeachingWeeks = 19,
            today = friday,
            now = LocalTime.of(12, 0),
            weekForDate = { 11 }
        )

        val plan = DashboardUpcomingResolver.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 11,
            semesterTeachingWeeks = 19,
            today = friday,
            now = LocalTime.of(12, 0),
            weekForDate = { 11 },
            advance = advance,
            debugMockMode = DebugScheduleMode.NONE
        )

        assertNotNull(plan)
        plan!!
        assertTrue(advance.weekFinished)
        assertFalse(plan.isToday)
        assertFalse(plan.isTomorrow)
        assertTrue(plan.isNextWeek)
        assertEquals(12, plan.targetWeek)
        assertEquals(1, plan.targetDay)
        assertEquals(listOf("线性代数", "计算机网络"), plan.courses.map { it.courseName })
        assertEquals("下周一第一节", plan.headerPrefix())
        assertEquals("第 12 周 · 2 节", plan.pillLabel())
    }

    @Test
    fun `sunday evening marks tomorrow as next week monday`() {
        val sunday = LocalDate.of(2026, 11, 15)
        val cells = listOf(
            sampleCell("c1", day = 1, sectionIndex = 1, courseName = "编译原理")
        )
        val advance = ScheduleAdvance.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 11,
            semesterTeachingWeeks = 19,
            today = sunday,
            now = LocalTime.of(21, 0),
            weekForDate = { d -> if (d == sunday) 11 else 12 }
        )

        val plan = DashboardUpcomingResolver.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 11,
            semesterTeachingWeeks = 19,
            today = sunday,
            now = LocalTime.of(21, 0),
            weekForDate = { d -> if (d == sunday) 11 else 12 },
            advance = advance,
            debugMockMode = DebugScheduleMode.NONE
        )

        assertNotNull(plan)
        plan!!
        assertTrue(plan.isTomorrow)
        assertTrue(plan.isNextWeek)
        assertEquals(12, plan.targetWeek)
        assertEquals(1, plan.targetDay)
        assertEquals("下周 · 明日第一节", plan.headerPrefix())
        assertEquals("第 12 周 · 1 节", plan.pillLabel())
    }

    @Test
    fun `skips empty next week and finds subsequent active week`() {
        val friday = LocalDate.of(2026, 11, 13)
        val cells = listOf(
            sampleCell("c1", day = 5, sectionIndex = 1, courseName = "高等数学", weeks = "11周"),
            sampleCell("c2", day = 3, sectionIndex = 1, courseName = "实训课程", weeks = "13周")
        )
        val advance = ScheduleAdvance.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 11,
            semesterTeachingWeeks = 19,
            today = friday,
            now = LocalTime.of(12, 0),
            weekForDate = { 11 }
        )

        val plan = DashboardUpcomingResolver.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 11,
            semesterTeachingWeeks = 19,
            today = friday,
            now = LocalTime.of(12, 0),
            weekForDate = { 11 },
            advance = advance,
            debugMockMode = DebugScheduleMode.NONE
        )

        assertNotNull(plan)
        plan!!
        assertEquals(13, plan.targetWeek)
        assertEquals(3, plan.targetDay)
        assertEquals(2, plan.weeksAhead)
        assertEquals("第 13 周周三第一节", plan.headerPrefix())
        assertEquals("第 13 周 · 1 节", plan.pillLabel())
    }

    @Test
    fun `returns null when semester courses finished`() {
        val sunday = LocalDate.of(2026, 11, 22)
        val cells = listOf(
            sampleCell("c1", day = 5, sectionIndex = 1, courseName = "高等数学", weeks = "1-12周")
        )
        val advance = ScheduleAdvance.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 12,
            semesterTeachingWeeks = 19,
            today = sunday,
            now = LocalTime.of(20, 0),
            weekForDate = { d -> if (d == sunday) 12 else 13 }
        )

        val plan = DashboardUpcomingResolver.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 12,
            semesterTeachingWeeks = 19,
            today = sunday,
            now = LocalTime.of(20, 0),
            weekForDate = { d -> if (d == sunday) 12 else 13 },
            advance = advance,
            debugMockMode = DebugScheduleMode.NONE
        )

        assertTrue(advance.semesterCoursesFinished)
        assertNull(plan)
    }
}
