package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.parser.AcademicParsers
import org.junit.Assert.*
import org.junit.Test

class ClassroomResponseScopeTest {
    private fun fixture() = requireNotNull(javaClass.getResource("/fixtures/0043-classroom.week.html")).readText()

    @Test fun matchingResponsePreservesKnownOccupancy() {
        val parsed = AcademicParsers.parseClassroomDaySchedule(fixture(), 1, expectedWeek = 10)
        assertEquals(10, parsed.week)
        assertEquals(1, parsed.day)
        assertEquals(6, parsed.rooms.size)
        assertEquals(6, parsed.rooms.first { it.id == "665" }.occupancy.size)
    }

    @Test fun mismatchedWeekIsNotAccepted() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            AcademicParsers.parseClassroomDaySchedule(fixture(), 1, expectedWeek = 11)
        }
        assertTrue(error.message.orEmpty().contains("第10周"))
    }

    @Test fun mismatchedDayIsNotAccepted() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            AcademicParsers.parseClassroomDaySchedule(fixture(), 2, expectedWeek = 10)
        }
        assertTrue(error.message.orEmpty().contains("周一"))
    }

    @Test fun weekdayWithoutDateIsStillValidated() {
        val html = fixture().replace("周一(11-02)", "周一")
        assertThrows(IllegalArgumentException::class.java) {
            AcademicParsers.parseClassroomDaySchedule(html, 2, expectedWeek = 10)
        }
        assertEquals(1, AcademicParsers.parseClassroomDaySchedule(html, 1, expectedWeek = 10).day)

        val alternate = fixture().replace("第10周&nbsp;&nbsp;周一(11-02)", "第10周，星期一")
        assertNotEquals(fixture(), alternate)
        assertThrows(IllegalArgumentException::class.java) {
            AcademicParsers.parseClassroomDaySchedule(alternate, 2, expectedWeek = 10)
        }
        assertEquals(1, AcademicParsers.parseClassroomDaySchedule(alternate, 1, expectedWeek = 10).day)
    }

    @Test fun unspecifiedWeekdayKeepsTheRequestFallback() {
        val html = fixture().replace("周一(11-02)", "")
        val parsed = AcademicParsers.parseClassroomDaySchedule(html, 2, expectedWeek = 10)
        assertEquals(2, parsed.day)
        assertTrue(parsed.rooms.flatMap { it.occupancy }.all { it.day == 2 })
    }

    @Test fun legacyParserCallRemainsCompatible() {
        val parsed = AcademicParsers.parseClassroomDaySchedule(fixture(), 2)
        assertEquals(1, parsed.day)
        assertEquals(10, parsed.week)
    }
}
