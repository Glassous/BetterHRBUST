package com.glassous.betterhrbust.core.util

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 已确认的当前学期范围（由教务学年学期 + 校历共同确定）。 */
data class SemesterScope(
    val semesterId: String,
    val startDate: LocalDate,
    val teachingEndDate: LocalDate,
    val periodEndDate: LocalDate,
    val teachingWeeks: Int
) {
    /** 含教学周与期末考试周/假期边界（用于过滤本学期考试）。 */
    fun containsDate(date: LocalDate): Boolean =
        !date.isBefore(startDate) && !date.isAfter(periodEndDate)

    /** 仅在当前学期教学周范围内映射教学周（1..teachingWeeks），非教学周/跨学期返回 null。 */
    fun teachingWeekOn(date: LocalDate): Int? {
        if (date.isBefore(startDate) || date.isAfter(teachingEndDate)) return null
        return (ChronoUnit.DAYS.between(startDate, date) / 7L + 1L).toInt()
    }
}

/** 由 shared/school-calendar.json 生成；更新校历时运行 tools/generate-school-calendar.mjs。 */
object SchoolCalendar {
    const val SOURCE = "http://jwzx.hrbust.edu.cn/homepage/infoSingleArticle.do?articleId=416"
    data class Semester(val label: String, val start: LocalDate, val teachingEnd: LocalDate, val periodEnd: LocalDate, val weeks: Int)
    private val semesters = listOf(
        Semester("2026 秋", LocalDate.parse("2026-08-31"), LocalDate.parse("2027-01-10"), LocalDate.parse("2027-02-24"), 19),
        Semester("2027 春", LocalDate.parse("2027-03-01"), LocalDate.parse("2027-07-11"), LocalDate.parse("2027-08-25"), 19)
    )

    /** 将教务学年（如 `46` 或 `2026`）与学期（`1`=春，`2`=秋）规范化为 `YYYY-T`（如 `2026-2`）。 */
    fun normalizeSemesterId(year: String, term: String): String? {
        val rawYear = year.trim().toIntOrNull() ?: return null
        if (rawYear <= 0) return null
        val calendarYear = if (rawYear in 1..199) 1980 + rawYear else rawYear
        val t = term.trim()
        if (t != "1" && t != "2") return null
        return "$calendarYear-$t"
    }

    fun semesterIdOf(label: String): String? {
        val match = Regex("""^(\d{4})\s*([春秋])$""").matchEntire(label.trim()) ?: return null
        val calendarYear = match.groupValues[1]
        val termCode = if (match.groupValues[2] == "春") "1" else "2"
        return "$calendarYear-$termCode"
    }

    fun semesterFor(year: String, term: String): Semester? {
        val targetId = normalizeSemesterId(year, term) ?: return null
        return semesters.firstOrNull { semesterIdOf(it.label) == targetId }
    }

    fun scopeFor(year: String, term: String): SemesterScope? {
        val targetId = normalizeSemesterId(year, term) ?: return null
        val semester = semesters.firstOrNull { semesterIdOf(it.label) == targetId } ?: return null
        return SemesterScope(
            semesterId = targetId,
            startDate = semester.start,
            teachingEndDate = semester.teachingEnd,
            periodEndDate = semester.periodEnd,
            teachingWeeks = semester.weeks
        )
    }

    fun semesterOn(date: LocalDate): Semester? = semesters.firstOrNull { !date.isBefore(it.start) && !date.isAfter(it.periodEnd) }
    fun weekOn(date: LocalDate): Int? {
        val semester = semesterOn(date) ?: return null
        if (date.isAfter(semester.teachingEnd)) return null
        return (ChronoUnit.DAYS.between(semester.start, date) / 7 + 1).toInt()
    }
}
