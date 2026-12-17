package com.glassous.betterhrbust.core.util

import java.time.LocalDate

/** 由 shared/school-calendar.json 生成；请勿手动编辑。 */
internal object SchoolCalendarData {
    const val SOURCE = "http://jwzx.hrbust.edu.cn/homepage/infoSingleArticle.do?articleId=416"
    val semesters: List<SchoolCalendar.Semester> = listOf(
        SchoolCalendar.Semester("2026 秋", LocalDate.parse("2026-08-31"), LocalDate.parse("2027-01-10"), LocalDate.parse("2027-02-24"), 19),
        SchoolCalendar.Semester("2027 春", LocalDate.parse("2027-03-01"), LocalDate.parse("2027-07-11"), LocalDate.parse("2027-08-25"), 19)
    )
}
