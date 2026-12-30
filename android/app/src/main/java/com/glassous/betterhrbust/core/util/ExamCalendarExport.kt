package com.glassous.betterhrbust.core.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Calendar events preserve only the dates and clock times published by the school. */
object ExamCalendarExport {
    data class Exam(val courseName: String, val time: String, val location: String = "", val property: String = "")
    data class Event(val exam: Exam, val day: LocalDate?, val start: Instant?, val end: Instant?)
    data class Result(val calendar: String, val exported: Int, val skipped: Int)

    private val school = ZoneOffset.ofHours(8)
    private val datePattern = Regex("""^(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})(?:日|(?!\d))""")
    private val weekday = Regex("""^(?:[（(]\s*(?:星期|周)[一二三四五六日天]\s*[）)]|(?:星期|周)[一二三四五六日天])\s*""")
    private val clock = Regex("""^(\d{1,2}):(\d{2})$""")
    private val separator = Regex("""\s*(?:[-–—~～]+|至|to)\s*""")
    private val unknown = Regex("""^(?:时间)?(?:待定|待通知|未定)$""")
    private val utc = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'", Locale.ROOT).withZone(ZoneOffset.UTC)

    private data class DatePart(val day: LocalDate, val tail: String)
    private fun readDate(raw: String): DatePart? {
        val m = datePattern.find(raw) ?: return null
        val (y, mo, d) = m.destructured
        if (y.toInt() < 100) return null
        val day = runCatching { LocalDate.of(y.toInt(), mo.toInt(), d.toInt()) }.getOrNull() ?: return null
        val tail = raw.substring(m.range.last + 1).trim().replaceFirst(weekday, "")
        return DatePart(day, tail)
    }
    private fun atSchool(day: LocalDate, text: String): Instant? {
        val m = clock.matchEntire(text) ?: return null
        val (h, min) = m.destructured
        val time = runCatching { LocalTime.of(h.toInt(), min.toInt()) }.getOrNull() ?: return null
        return day.atTime(time).toInstant(school)
    }

    fun event(exam: Exam): Event? {
        val p = readDate(exam.time.trim().replace('：', ':')) ?: return null
        if (p.tail.isEmpty() || unknown.matches(p.tail)) return Event(exam, p.day, null, null)
        val sep = separator.find(p.tail)
        val first = if (sep != null) p.tail.substring(0, sep.range.first) else p.tail
        val start = atSchool(p.day, first) ?: return null
        if (sep == null) return Event(exam, null, start, null)
        var last = p.tail.substring(sep.range.last + 1)
        if (last.isEmpty() || unknown.matches(last)) return Event(exam, null, start, null)
        var endDay = p.day
        if (last.startsWith("次日")) {
            endDay = endDay.plusDays(1)
            last = last.removePrefix("次日").trim()
        } else if (Regex("""^\d{4}[-/.年]""").containsMatchIn(last)) {
            val explicit = readDate(last) ?: return null
            endDay = explicit.day
            last = explicit.tail
        }
        val end = atSchool(endDay, last) ?: return null
        return if (end > start) Event(exam, null, start, end) else null
    }

    fun escape(value: String): String = value.replace("\\", "\\\\").replace(";", "\\;")
        .replace(",", "\\,").replace(Regex("\r\n|\r|\n")) { "\\n" }

    /** RFC 5545 folds at 75 UTF-8 octets; a continuation's space occupies one octet. */
    private fun fold(line: String): String {
        val result = StringBuilder()
        var i = 0
        var used = 0
        while (i < line.length) {
            val cp = line.codePointAt(i)
            val part = String(Character.toChars(cp))
            val size = part.toByteArray(Charsets.UTF_8).size
            if (used + size > 75) { result.append("\r\n "); used = 1 }
            result.append(part)
            used += size
            i += Character.charCount(cp)
        }
        return result.toString()
    }

    private fun stableUid(title: String, event: Event): String {
        // Match the Web event identity: date-only uses the civil day at UTC midnight.
        val millis = event.day?.atStartOfDay()?.toInstant(ZoneOffset.UTC)?.toEpochMilli() ?: event.start!!.toEpochMilli()
        var hash = 5381u
        for (unit in "$title|$millis") hash = hash * 33u + unit.code.toUInt()
        return hash.toString(36) + "@betterhrbust"
    }

    fun build(exams: List<Exam>, now: Instant = Instant.now()): Result {
        val events = exams.mapNotNull(::event)
        val lines = mutableListOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//BetterHRBUST//Exams//ZH", "CALSCALE:GREGORIAN")
        for (e in events) {
            val title = "考试: " + e.exam.courseName + if (e.day != null) "（时间待定）" else ""
            lines += listOf("BEGIN:VEVENT", "UID:${stableUid(title,e)}", "DTSTAMP:${utc.format(now)}")
            if (e.day != null) {
                lines += "DTSTART;VALUE=DATE:${DateTimeFormatter.BASIC_ISO_DATE.format(e.day)}"
                lines += "TRANSP:TRANSPARENT"
            } else {
                lines += "DTSTART:${utc.format(e.start!!)}"
                e.end?.let { lines += "DTEND:${utc.format(it)}" }
            }
            lines += listOf("SUMMARY:${escape(title)}", "LOCATION:${escape(e.exam.location)}",
                "DESCRIPTION:${escape("${e.exam.property} 时间:${e.exam.time}".trim())}")
            if (e.day == null) {
                lines += listOf("BEGIN:VALARM", "ACTION:DISPLAY", "TRIGGER:-PT30M", "DESCRIPTION:${escape(title)}", "END:VALARM")
            }
            lines += "END:VEVENT"
        }
        lines += "END:VCALENDAR"
        return Result(lines.joinToString("\r\n", postfix = "\r\n", transform = ::fold), events.size, exams.size - events.size)
    }
}
