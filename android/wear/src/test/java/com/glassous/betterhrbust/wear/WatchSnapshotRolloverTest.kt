package com.glassous.betterhrbust.wear

import com.glassous.betterhrbust.wear.contract.WatchCourse
import com.glassous.betterhrbust.wear.contract.WatchExam
import com.glassous.betterhrbust.wear.contract.WatchSnapshot
import com.glassous.betterhrbust.wear.data.NextClassStatus
import com.glassous.betterhrbust.wear.data.WatchScheduleEvaluator
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class WatchSnapshotRolloverTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    private fun epoch(value: String): Long =
        LocalDateTime.parse(value).atZone(zone).toInstant().toEpochMilli()

    private fun fixture(tomorrowUnknown: Boolean = false): WatchSnapshot {
        val snapshot = WatchSnapshot(
            updatedAtEpochMs = epoch("2026-12-29T20:00"),
            dateIso = "2026-12-29",
            teachingWeek = 18,
            today = listOf(WatchCourse("昨天课程", "示例A", "08:10–09:50",
                epoch("2026-12-29T08:10"), epoch("2026-12-29T09:50"))),
            tomorrow = listOf(WatchCourse("今日课程", "示例B", "08:10–09:50",
                epoch("2026-12-30T08:10"), epoch("2026-12-30T09:50"))),
            tomorrowUnknown = tomorrowUnknown,
            upcomingExams = listOf(
                WatchExam("旧考试", "2026-12-29 18:00--19:40", "示例C", countdownDays = 0),
                WatchExam("新考试", "2026-12-31 08:10--09:50", "示例D", countdownDays = 2)
            )
        )
        // Exercise the exact JSON contract used by the phone and watch.
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        return json.decodeFromString<WatchSnapshot>(json.encodeToString(snapshot))
    }

    @Test
    fun `offline watch uses cached tomorrow as today after midnight`() {
        val status = WatchScheduleEvaluator.evaluateNextClass(fixture(), epoch("2026-12-30T07:50"), zone)
        assertTrue("Expected a current-day upcoming class, got $status", status is NextClassStatus.Upcoming)
        status as NextClassStatus.Upcoming
        assertEquals("今日课程", status.course.name)
        assertEquals(20, status.minutesUntilStart)
    }

    @Test
    fun `two-day-old watch timetable is not displayed as fresh tomorrow`() {
        val status = WatchScheduleEvaluator.evaluateNextClass(fixture(), epoch("2026-12-31T07:50"), zone)
        assertTrue("Expected stale data message, got $status", status is NextClassStatus.Empty)
    }

    @Test
    fun `display projection updates all day buckets and exam counts without persisting them`() {
        val original = fixture()
        val now = epoch("2026-12-30T08:30")
        val display = WatchScheduleEvaluator.snapshotForDisplay(original, now, zone)!!
        assertEquals("2026-12-30", display.dateIso)
        assertEquals(listOf("今日课程"), display.today.map { it.name })
        assertTrue(display.tomorrow.isEmpty())
        assertTrue(display.tomorrowUnknown)
        assertEquals(null, display.teachingWeek)
        assertEquals(original.updatedAtEpochMs, display.updatedAtEpochMs)
        assertEquals(listOf("新考试"), display.upcomingExams.map { it.courseName })
        assertEquals(1, display.upcomingExams.single().countdownDays)
        assertEquals(listOf("昨天课程"), original.today.map { it.name })
        assertEquals(2, original.upcomingExams.size)
        assertEquals(display, WatchScheduleEvaluator.snapshotForDisplay(display, now, zone))
        assertTrue(WatchScheduleEvaluator.evaluateNextClass(display, now, zone) is NextClassStatus.Ongoing)
        val finished = WatchScheduleEvaluator.evaluateNextClass(original, epoch("2026-12-30T10:10"), zone)
        assertTrue(finished is NextClassStatus.FinishedToday && finished.tomorrowUnknown)
    }

    @Test
    fun `unknown tomorrow never becomes a fake class list`() {
        val unknown = fixture(tomorrowUnknown = true)
        val sameDay = WatchScheduleEvaluator.snapshotForDisplay(unknown, epoch("2026-12-29T21:00"), zone)!!
        assertTrue(sameDay.tomorrow.isEmpty())
        val afterRollover = WatchScheduleEvaluator.snapshotForDisplay(unknown, epoch("2026-12-30T07:50"), zone)!!
        assertTrue(afterRollover.today.isEmpty())
        assertTrue(WatchScheduleEvaluator.evaluateNextClass(afterRollover, epoch("2026-12-30T07:50"), zone) is NextClassStatus.Empty)
    }

    @Test
    fun `stale or future snapshots cannot masquerade as current-day courses or holidays`() {
        val stale = fixture().copy(holidayState = WatchSnapshot.HOLIDAY_WINTER)
        val now = epoch("2026-12-31T07:50")
        val display = WatchScheduleEvaluator.snapshotForDisplay(stale, now, zone)!!
        assertTrue(display.today.isEmpty())
        assertTrue(display.tomorrow.isEmpty())
        assertEquals(WatchSnapshot.HOLIDAY_NONE, display.holidayState)
        assertEquals(0, display.upcomingExams.single().countdownDays)
        val future = WatchScheduleEvaluator.snapshotForDisplay(stale, epoch("2026-12-28T07:50"), zone)!!
        assertTrue(future.today.isEmpty() && future.upcomingExams.isEmpty())
    }
}
