package com.glassous.betterhrbust.feature.timetable

/** Pure day-agenda presentation decisions; no database reads and no fabricated dates/times. */
internal object DayAgendaPolicy {
    data class Range(val start: Int, val end: Int) {
        private fun label(minutes: Int) = (minutes / 60).toString().padStart(2, '0') + ":" +
            (minutes % 60).toString().padStart(2, '0')
        val startLabel: String get() = label(start)
        val endLabel: String get() = label(end)
    }
    enum class Phase { NONE, ONGOING, UPCOMING, FINISHED }

    private val timePattern = Regex("""^\s*(\d{1,2})[:：](\d{2})\s*$""")
    private val rangePattern = Regex("""^\s*(\d{1,2}[:：]\d{2})\s*[-–—~～至]+\s*(\d{1,2}[:：]\d{2})\s*$""")
    fun minute(text: String?): Int? {
        val m = timePattern.matchEntire(text.orEmpty()) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        return if (h in 0..23 && min in 0..59) h * 60 + min else null
    }

    fun range(start: String?, end: String?): Range? {
        val s = minute(start) ?: return null
        val e = minute(end) ?: return null
        return if (e > s) Range(s, e) else null
    }

    /**
     * Exam cells can contain a nominal grid anchor even when the true exam time is unknown.
     * Only the real parsed exam interval may be shown as an examination time.
     */
    fun resolve(
        isExam: Boolean,
        realExamStart: String?, realExamEnd: String?,
        customStart: String, customEnd: String, customText: String,
        slotStart: String?, slotEnd: String?,
    ): Range? {
        if (isExam) return range(realExamStart, realExamEnd)
        if (customStart.isNotBlank() || customEnd.isNotBlank()) return range(customStart, customEnd)
        if (customText.isNotBlank()) {
            val m = rangePattern.matchEntire(customText) ?: return null
            return range(m.groupValues[1], m.groupValues[2])
        }
        return range(slotStart, slotEnd)
    }

    fun nextStart(now: Int, ranges: List<Range?>): Int? =
        ranges.filterNotNull().map { it.start }.filter { it > now }.minOrNull()

    fun phase(range: Range?, now: Int, nextStart: Int?, today: Boolean, active: Boolean): Phase {
        if (!today || !active || range == null || now !in 0..1439) return Phase.NONE
        return when {
            now >= range.end -> Phase.FINISHED
            now >= range.start -> Phase.ONGOING
            range.start == nextStart -> Phase.UPCOMING
            else -> Phase.NONE
        }
    }

    fun overlap(a: Range, b: Range): Boolean = minOf(a.end, b.end) > maxOf(a.start, b.start)

    fun firstFreeSlot(slots: List<Range?>, occupied: List<Range?>, unknownAnchors: Set<Int>): Int? {
        return slots.indices.firstOrNull { index ->
            val slot = slots[index] ?: return@firstOrNull false
            index + 1 !in unknownAnchors && occupied.filterNotNull().none { overlap(it, slot) }
        }?.plus(1)
    }

    fun summary(courses: Int, exams: Int, personal: Int, inactive: Int, cancelled: Int): String {
        val items = buildList {
            if (courses > 0) add("${courses} 节课程")
            if (exams > 0) add("${exams} 场考试")
            if (personal > 0) add("${personal} 项个人安排")
            if (isEmpty()) add("本日无有效安排")
            if (inactive > 0) add("${inactive} 项非本周")
            if (cancelled > 0) add("${cancelled} 项已取消")
        }
        return items.joinToString(" · ")
    }

    data class Layout(val inlineTime: Boolean, val timeColumnWidth: Float,
                      val cardContentWidth: Float, val stackTitle: Boolean, val stackInfo: Boolean)
    fun layout(contentWidth: Float, fontScale: Float): Layout {
        val inline = contentWidth < 320f || fontScale >= 1.3f
        val time = if (inline) 0f else 46f * fontScale.coerceIn(1f,1.25f)
        val card = (contentWidth - 12f - (if (inline) 10f else 20f + time) - 32f).coerceAtLeast(0f)
        return Layout(inline,time,card,inline || card < 224f,inline || card < 240f || fontScale >= 1.15f)
    }
}
