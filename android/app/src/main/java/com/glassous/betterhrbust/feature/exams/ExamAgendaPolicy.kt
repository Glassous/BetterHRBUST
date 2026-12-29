package com.glassous.betterhrbust.feature.exams

import com.glassous.betterhrbust.core.model.ExamItem
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.time.Duration

/** Presentation uses real parsed dates, not cached countdown fields. */
internal data class ExamTiming(
    val date: LocalDate,
    val start: LocalDateTime?,
    val end: LocalDateTime?
)

internal enum class ExamPhase { UNSCHEDULED, UPCOMING, TODAY, RUNNING, FINISHED }

internal data class ExamAgendaItem(
    val exam: ExamItem,
    val stableKey: String,
    val phase: ExamPhase,
    val countdownDays: Int?,
    val sortTime: LocalDateTime?,
    val exactStart: LocalDateTime?,
    val timeLabel: String?,
    val locationLabel: String,
    val primaryDetail: String?,
    val historicalDetail: String?
) {
    val finished: Boolean get() = phase == ExamPhase.FINISHED
    val urgent: Boolean get() = !finished && (countdownDays ?: Int.MAX_VALUE) in 0..3
    val statusLabel: String get() = when (phase) {
        ExamPhase.UNSCHEDULED -> "时间待定"
        ExamPhase.RUNNING -> "考试中"
        ExamPhase.TODAY -> "今天"
        ExamPhase.UPCOMING -> "${countdownDays} 天后"
        ExamPhase.FINISHED -> "已结束"
    }
}

internal object ExamAgendaPolicy {
    // Reserve the whole line for large type or genuinely narrow cards.
    const val STACK_HEADER_BELOW_DP = 280
    const val STACK_HEADER_AT_FONT_SCALE = 1.35f
    private val timeSeparator = Regex("""([:：]\d{2})\s*(?:[-–—~～]+|至|to)\s*(?=\d{1,2}[:：])""")

    fun stackHeader(innerWidthDp: Float, fontScale: Float): Boolean =
        innerWidthDp < STACK_HEADER_BELOW_DP || fontScale >= STACK_HEADER_AT_FONT_SCALE

    // Dashboard should prefer a real scheduled exam in the current academic
    // scope, but undated records still exist and must not masquerade as today.
    fun dashboardFocus(items: List<ExamAgendaItem>, inScope: (LocalDate) -> Boolean): ExamAgendaItem? =
        items.firstOrNull { !it.finished && it.sortTime?.toLocalDate()?.let(inScope) == true }
            // A future date outside the currently mapped semester is still a
            // real announced exam. Do not claim that there are no records.
            ?: items.firstOrNull { !it.finished && it.sortTime != null }
            ?: items.firstOrNull { it.phase == ExamPhase.UNSCHEDULED }

    fun confirmedSoon(item: ExamAgendaItem?, now: LocalDateTime): Boolean {
        val start = item?.exactStart ?: return false
        return !item.finished && start.isAfter(now) && Duration.between(now, start) <= Duration.ofHours(72)
    }

    fun dashboardEmptyLabel(
        accountPresent: Boolean, cacheLoaded: Boolean, refreshFailed: Boolean, syncPending: Boolean = false
    ): String =
        when {
            !accountPresent -> "登录后同步"
            !cacheLoaded && syncPending -> "正在同步"
            !cacheLoaded && refreshFailed -> "尚未同步"
            !cacheLoaded -> "正在读取"
            refreshFailed -> "本机暂无待考"
            else -> "暂无待考安排"
        }

    fun overviewHeading(items: List<ExamAgendaItem>, cachedWarning: Boolean): String {
        val remaining = items.count { !it.finished }
        val prefix = if (cachedWarning) "本机" else ""
        return if (remaining > 0) "${prefix}未结束 $remaining 门"
        else "${prefix}已结束 ${items.size} 门"
    }

    fun present(
        exams: List<ExamItem>,
        now: LocalDateTime,
        parse: (String) -> ExamTiming?
    ): List<ExamAgendaItem> {
        val occurrences = mutableMapOf<String, Int>()
        return exams.map { exam ->
            val identity = listOf(exam.courseId, exam.courseName, exam.time, exam.location, exam.property).joinToString("\u0000")
            val ordinal = occurrences.getOrDefault(identity, 0)
            occurrences[identity] = ordinal + 1
            val parsed = parse(exam.time)
            val days = parsed?.let { ChronoUnit.DAYS.between(now.toLocalDate(), it.date).toInt() }
            val start = parsed?.start
            val end = parsed?.end
            val exact = parsed != null && start != null && end != null &&
                start.toLocalDate() == parsed.date && end.toLocalDate() == parsed.date &&
                end.isAfter(start)
            val phase = when {
                days == null -> ExamPhase.UNSCHEDULED
                days < 0 -> ExamPhase.FINISHED
                days > 0 -> ExamPhase.UPCOMING
                exact && !now.isBefore(end!!) -> ExamPhase.FINISHED
                exact && !now.isBefore(start!!) -> ExamPhase.RUNNING
                else -> ExamPhase.TODAY
            }
            val rawTime = exam.time.trim()
            val timeLabel = when {
                rawTime.isEmpty() || (phase == ExamPhase.UNSCHEDULED && rawTime in listOf("待定", "时间待定")) -> null
                parsed != null && !exact -> "$rawTime · 时段待核对"
                else -> if (exact) timeSeparator.replace(rawTime) { it.groupValues[1] + "–" } else rawTime
            }
            val property = exam.property.trim()
            val primary = property.takeIf { it.isNotEmpty() && it != "正常考试" }
            val detail = listOf(property, exam.courseId.trim()).filter { it.isNotEmpty() }
                .joinToString(" · ").ifEmpty { null }
            ExamAgendaItem(
                exam = exam,
                stableKey = "$identity\u0000$ordinal",
                phase = phase,
                countdownDays = days,
                sortTime = if (exact) start else parsed?.date?.atTime(23, 59),
                exactStart = if (exact) start else null,
                timeLabel = timeLabel,
                locationLabel = exam.location.trim().ifEmpty { "考场待定" },
                primaryDetail = primary,
                historicalDetail = detail
            )
        }.sortedWith(compareBy<ExamAgendaItem> { it.finished }
            .thenComparator { a, b ->
                // Unscheduled entries follow genuinely scheduled upcoming exams.
                val l = a.sortTime ?: LocalDateTime.MAX
                val r = b.sortTime ?: LocalDateTime.MAX
                if (a.finished && b.finished) r.compareTo(l) else l.compareTo(r)
            })
    }
}
