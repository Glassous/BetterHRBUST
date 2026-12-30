package com.glassous.betterhrbust.core.notify

import com.glassous.betterhrbust.core.model.TimetableCell
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ClassReminderClockTest {
    @Test
    fun schoolDateAndWeekdayAreStableAcrossDeviceTimeZones() {
        // At this instant campus is Monday 07:55, Los Angeles is Sunday afternoon.
        val instant = Instant.parse("2026-11-08T23:55:00Z")
        val expected = LocalDateTime.of(2026, 11, 9, 7, 55)
        for (zone in listOf("Asia/Tokyo", "America/Los_Angeles", "UTC", "Asia/Shanghai")) {
            assertEquals(zone, expected, ClassReminderClock.now(Clock.fixed(instant, ZoneId.of(zone))))
        }
    }

    @Test
    fun reminderOpeningAndNotificationStartUseSchoolTimeAsEpoch() {
        val opening = LocalDateTime.of(2026, 11, 9, 7, 50)
        val start = LocalDateTime.of(2026, 11, 9, 8, 10)
        assertEquals(Instant.parse("2026-11-08T23:50:00Z").toEpochMilli(), ClassReminderClock.epochMillis(opening))
        assertEquals(Instant.parse("2026-11-09T00:10:00Z").toEpochMilli(), ClassReminderClock.epochMillis(start))
        assertEquals(20 * 60_000L, ClassReminderClock.epochMillis(start) - ClassReminderClock.epochMillis(opening))
    }

    @Test
    fun realCourseResolverSelectsMondayCourseEvenOnSundayDeviceClock() {
        val instant = Instant.parse("2026-11-08T23:55:00Z")
        val cell = TimetableCell(
            id = "clock-demo", courseId = "demo", day = 1, sectionIndex = 1,
            sectionLabel = "第1大节", courseName = "示例课程", courseSeq = "01",
            location = "示例楼", teacher = "测试教师", weeks = "1-20", hoursType = ""
        )
        val deviceClock = Clock.fixed(instant, ZoneId.of("America/Los_Angeles"))
        val campusNow = ClassReminderClock.now(deviceClock)
        val upcoming = UpcomingClassResolver.resolve(listOf(cell), campusNow.toLocalDate(), 5, campusNow.toLocalTime())
        assertNotNull(upcoming)
        assertEquals(15L, upcoming!!.minutesUntil(campusNow))
        assertEquals(Instant.parse("2026-11-09T00:10:00Z").toEpochMilli(), ClassReminderClock.epochMillis(upcoming.start))
    }

    @Test
    fun midnightRolloverUsesCampusDateNotDeviceDate() {
        val instant = Instant.parse("2026-11-08T16:00:00Z")
        val deviceZone = ZoneId.of("America/Los_Angeles")
        val before = ClassReminderClock.now(Clock.fixed(instant.minusMillis(1), deviceZone))
        val after = ClassReminderClock.now(Clock.fixed(instant, deviceZone))
        assertEquals("2026-11-08T23:59:59.999", before.toString())
        assertEquals("2026-11-09T00:00", after.toString())
    }
}
