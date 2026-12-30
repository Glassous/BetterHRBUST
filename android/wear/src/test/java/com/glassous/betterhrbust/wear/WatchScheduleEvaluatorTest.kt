package com.glassous.betterhrbust.wear

import com.glassous.betterhrbust.wear.contract.WatchCourse
import com.glassous.betterhrbust.wear.contract.WatchSnapshot
import com.glassous.betterhrbust.wear.data.NextClassStatus
import com.glassous.betterhrbust.wear.data.WatchScheduleEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchScheduleEvaluatorTest {
    private val course1 = WatchCourse(
        name = "高等数学",
        location = "东1-201",
        timeRange = "08:10–09:50",
        startEpochMs = 1_000_000L,
        endEpochMs = 1_000_000L + 100 * 60_000L
    )
    private val course2 = WatchCourse(
        name = "数据结构",
        location = "主楼305",
        timeRange = "10:10–11:50",
        startEpochMs = 1_000_000L + 120 * 60_000L,
        endEpochMs = 1_000_000L + 220 * 60_000L
    )
    private val cancelledCourse = WatchCourse(
        name = "大学英语",
        location = "东2-104",
        timeRange = "08:00–09:40",
        startEpochMs = 900_000L,
        endEpochMs = 1_000_000L + 90 * 60_000L,
        cancelled = true
    )

    @Test
    fun `returns empty when snapshot is null`() {
        val status = WatchScheduleEvaluator.evaluateNextClass(null, 0L)
        assertTrue(status is NextClassStatus.Empty)
    }

    @Test
    fun `returns holiday when winter holiday`() {
        val snapshot = WatchSnapshot(holidayState = WatchSnapshot.HOLIDAY_WINTER, examHistoryComplete = true)
        val status = WatchScheduleEvaluator.evaluateNextClass(snapshot, 0L)
        assertEquals(NextClassStatus.Holiday("寒假快乐"), status)
    }

    @Test
    fun `returns upcoming skipping cancelled course`() {
        val snapshot = WatchSnapshot(today = listOf(cancelledCourse, course1, course2))
        val status = WatchScheduleEvaluator.evaluateNextClass(snapshot, 1_000_000L - 10 * 60_000L)
        assertTrue(status is NextClassStatus.Upcoming)
        val upcoming = status as NextClassStatus.Upcoming
        assertEquals("高等数学", upcoming.course.name)
        assertEquals(10, upcoming.minutesUntilStart)
    }

    @Test
    fun `returns ongoing with progress`() {
        val snapshot = WatchSnapshot(today = listOf(course1, course2))
        val status = WatchScheduleEvaluator.evaluateNextClass(snapshot, 1_000_000L + 50 * 60_000L)
        assertTrue(status is NextClassStatus.Ongoing)
        val ongoing = status as NextClassStatus.Ongoing
        assertEquals("高等数学", ongoing.course.name)
        assertEquals(50, ongoing.remainingMinutes)
        assertEquals(0.5f, ongoing.progress, 0.01f)
    }

    @Test
    fun `returns finished today with tomorrow first`() {
        val tmr = course2.copy(name = "操作系统")
        val snapshot = WatchSnapshot(today = listOf(course1), tomorrow = listOf(tmr))
        val status = WatchScheduleEvaluator.evaluateNextClass(snapshot, 1_000_000L + 150 * 60_000L)
        assertTrue(status is NextClassStatus.FinishedToday)
        assertEquals("操作系统", (status as NextClassStatus.FinishedToday).tomorrowFirst?.name)
    }
}
