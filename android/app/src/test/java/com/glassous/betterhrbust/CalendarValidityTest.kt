package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.parser.AcademicParsers
import org.junit.Assert.*
import org.junit.Test

class CalendarValidityTest {
    @Test fun unknownCalendarIsNotFirstWeekAndNotEmptyAnnouncementList() {
        val unknown = AcademicParsers.parseCalendarInfo("<html>系统维护中</html>")
        assertEquals(0, unknown.currentWeek)
        assertFalse(unknown.noticesKnown)
        assertTrue(unknown.notices.isEmpty())
    }

    @Test fun anExplicitFirstWeekAndEmptyAnnouncementContainerAreValid() {
        val empty = AcademicParsers.parseCalendarInfo(
            "<div class='curweek'>2026 秋 第<strong>1</strong>周</div><div id='textwrapper'></div>"
        )
        assertEquals(1, empty.currentWeek)
        assertEquals("2026 秋", empty.semesterName)
        assertTrue(empty.noticesKnown)
        assertTrue(empty.notices.isEmpty())
    }

    @Test fun dateAndAnnouncementWeekAreNotCurrentWeekMarkers() {
        assertEquals(0, AcademicParsers.parseTeachingWeek("<div id='date'>12月30日</div>"))
        assertEquals(0, AcademicParsers.parseTeachingWeek("<div id='textwrapper'>第9周</div>"))
        assertEquals(0, AcademicParsers.parseTeachingWeek("<div id='textwrapper'><p>第9周作业</p></div>"))
    }

    @Test fun noticeWrapperIsNotAnExtraAnnouncement() {
        val page = AcademicParsers.parseCalendarInfo(
            "<div id='textwrapper'><p>公告甲</p><p>公告乙</p></div>"
        )
        assertTrue(page.noticesKnown)
        assertEquals(listOf("公告甲", "公告乙"), page.notices.map { it.content })
        assertEquals(0, page.currentWeek)
    }

    @Test fun explicitCalendarSemesterTakesPrecedenceOverNavigationText() {
        val page = AcademicParsers.parseCalendarInfo(
            "<div id='date'>2026春 第2周</div><div class='curweek'>2026 秋 第8周</div>"
        )
        assertEquals("2026 秋", page.semesterName)
        assertEquals(8, page.currentWeek)
    }
}
