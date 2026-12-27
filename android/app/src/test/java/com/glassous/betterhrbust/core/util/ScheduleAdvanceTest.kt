package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ScheduleAdvanceTest {
    private val cells = listOf(
        TimetableCell(
            id = "c1",
            courseId = "MATH101",
            day = 5,
            sectionIndex = 1,
            sectionLabel = "第1,2节",
            courseName = "高等数学",
            courseSeq = "01",
            location = "东1-101",
            teacher = "张老师",
            weeks = "1-12周",
            hoursType = "理论"
        ),
        TimetableCell(
            id = "c2",
            courseId = "ENG101",
            day = 1,
            sectionIndex = 2,
            sectionLabel = "第3,4节",
            courseName = "大学英语",
            courseSeq = "01",
            location = "东2-201",
            teacher = "李老师",
            weeks = "1-12周",
            hoursType = "理论"
        )
    )

    @Test
    fun `friday noon advances week to 12 when weekend has no classes`() {
        val friday = LocalDate.of(2026, 11, 13)
        val adv = ScheduleAdvance.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 11,
            semesterTeachingWeeks = 19,
            today = friday,
            now = LocalTime.of(12, 0),
            weekForDate = { d -> if (d == friday) 11 else 11 }
        )
        assertTrue(adv.todayFinished)
        assertTrue(adv.weekFinished)
        assertTrue(adv.hasNextWeek)
        assertEquals(12, adv.nextWeek)
        assertFalse(adv.semesterCoursesFinished)
    }

    @Test
    fun `friday morning keeps today active`() {
        val friday = LocalDate.of(2026, 11, 13)
        val adv = ScheduleAdvance.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 11,
            semesterTeachingWeeks = 19,
            today = friday,
            now = LocalTime.of(9, 0),
            weekForDate = { 11 }
        )
        assertFalse(adv.todayFinished)
        assertFalse(adv.weekFinished)
    }

    @Test
    fun `last active week sunday marks semester courses finished`() {
        val sunday = LocalDate.of(2026, 11, 22)
        val adv = ScheduleAdvance.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 12,
            semesterTeachingWeeks = 19,
            today = sunday,
            now = LocalTime.of(20, 0),
            weekForDate = { d -> if (d == sunday) 12 else 13 }
        )
        assertTrue(adv.todayFinished)
        assertTrue(adv.weekFinished)
        assertTrue(adv.semesterCoursesFinished)
        assertFalse(adv.hasNextWeek)
    }

    @Test
    fun `precomputed week respects cancellation and future courses`() {
        val friday = LocalDate.of(2026, 11, 13)
        val current = cells.map { it.copy(isCancelled = true) }
        val status = ScheduleAdvance.resolve(
            rawCells = cells,
            overrides = TimetableOverridesPayload(),
            exams = emptyList(),
            currentWeek = 11,
            semesterTeachingWeeks = 19,
            today = friday,
            now = LocalTime.of(9, 0),
            weekForDate = { 11 },
            currentWeekCells = current
        )
        assertTrue(status.todayFinished)
        assertTrue(status.weekFinished)
        assertFalse(status.semesterCoursesFinished)
    }

    @Test
    fun `festivals resolve fixed and dynamic dates unless mocked`() {
        DebugFestivalMock.selectedFestival = null
        assertEquals(FestivalId.NEW_YEAR, FestivalThemes.resolve(LocalDate.of(2026, 1, 1))?.id)
        assertEquals(FestivalId.SETSUBUN, FestivalThemes.resolve(LocalDate.of(2025, 2, 2))?.id)
        assertEquals(FestivalId.SETSUBUN, FestivalThemes.resolve(LocalDate.of(2026, 2, 3))?.id)
        assertEquals(FestivalId.CHUXI, FestivalThemes.resolve(LocalDate.of(2026, 2, 16))?.id)
        assertEquals(FestivalId.SPRING_FESTIVAL, FestivalThemes.resolve(LocalDate.of(2026, 2, 17))?.id)
        assertEquals(FestivalId.SPRING_FESTIVAL, FestivalThemes.resolve(LocalDate.of(2030, 2, 3))?.id)
        assertEquals(FestivalId.LANTERN_FESTIVAL, FestivalThemes.resolve(LocalDate.of(2026, 3, 3))?.id)
        assertEquals(FestivalId.EASTER, FestivalThemes.resolve(LocalDate.of(2026, 4, 5))?.id)
        assertEquals(FestivalId.EASTER, FestivalThemes.resolve(LocalDate.of(2027, 3, 28))?.id)
        assertEquals(FestivalId.DRAGON_BOAT, FestivalThemes.resolve(LocalDate.of(2026, 6, 19))?.id)
        assertEquals(FestivalId.MID_AUTUMN, FestivalThemes.resolve(LocalDate.of(2026, 9, 25))?.id)
        assertEquals(FestivalId.HALLOWEEN, FestivalThemes.resolve(LocalDate.of(2026, 10, 31))?.id)
        assertEquals(FestivalId.YI_PENG, FestivalThemes.resolve(LocalDate.of(2025, 11, 5))?.id)
        assertEquals(FestivalId.YI_PENG, FestivalThemes.resolve(LocalDate.of(2026, 11, 24))?.id)
        assertEquals(FestivalId.YI_PENG, FestivalThemes.resolve(LocalDate.of(2027, 11, 14))?.id)
        assertEquals(FestivalId.THANKSGIVING, FestivalThemes.resolve(LocalDate.of(2026, 11, 26))?.id)
        assertEquals(FestivalId.THANKSGIVING, FestivalThemes.resolve(LocalDate.of(2027, 11, 25))?.id)
        assertEquals(FestivalId.CHRISTMAS_EVE, FestivalThemes.resolve(LocalDate.of(2026, 12, 24))?.id)
        assertEquals(FestivalId.CHRISTMAS, FestivalThemes.resolve(LocalDate.of(2026, 12, 25))?.id)
        assertEquals(null, FestivalThemes.resolve(LocalDate.of(2026, 12, 26)))

        DebugFestivalMock.selectedFestival = FestivalId.EASTER
        assertEquals(FestivalId.EASTER, FestivalThemes.resolve(LocalDate.of(2026, 11, 13))?.id)
        DebugFestivalMock.selectedFestival = null
    }

    @Test
    fun `shouldHighlightTodayInWeek rejects shifted next week and mismatched weekStart`() {
        val sunday = LocalDate.of(2026, 12, 27)
        val currentWeekMonday = LocalDate.of(2026, 12, 21)
        val nextWeekMonday = LocalDate.of(2026, 12, 28)

        assertTrue(
            com.glassous.betterhrbust.feature.timetable.shouldHighlightTodayInWeek(
                highlightToday = true,
                weekStart = currentWeekMonday,
                today = sunday
            )
        )
        assertFalse(
            com.glassous.betterhrbust.feature.timetable.shouldHighlightTodayInWeek(
                highlightToday = false,
                weekStart = currentWeekMonday,
                today = sunday
            )
        )
        assertFalse(
            com.glassous.betterhrbust.feature.timetable.shouldHighlightTodayInWeek(
                highlightToday = true,
                weekStart = nextWeekMonday,
                today = sunday
            )
        )
        assertTrue(
            com.glassous.betterhrbust.feature.timetable.shouldHighlightTodayInWeek(
                highlightToday = true,
                weekStart = null,
                today = sunday
            )
        )
        assertFalse(
            com.glassous.betterhrbust.feature.timetable.shouldHighlightTodayInWeek(
                highlightToday = false,
                weekStart = null,
                today = sunday
            )
        )
    }
}
