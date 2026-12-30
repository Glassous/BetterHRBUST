package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.parser.AcademicParsers
import java.time.LocalDateTime

data class CourseExamBrief(
    val state: String, val time: String = "", val location: String = "",
    val dateOnly: Boolean = false, val conflict: Boolean = false,
    val order: LocalDateTime = LocalDateTime.MAX
) {
    fun label(): String = when (state) {
        "undated" -> "已列入考试日程，时间待定"
        "ambiguous" -> "同名课程缺少课程号，请核对考试日程"
        else -> listOfNotNull(
            (if (state == "ongoing") "正在考试：" else "下一场考试：") + time,
            "时段待定".takeIf { dateOnly },
            if (conflict) "同一时间的考场记录不一致" else location.ifBlank { "考场待定" }
        ).joinToString(" · ")
    }

    companion object {
        fun index(identities: List<Pair<String, String>>, exams: List<ExamItem>, now: LocalDateTime): Map<String, CourseExamBrief> {
            val ids = identities.map { it.first.trim() }.filter(String::isNotEmpty).toSet()
            val byName = identities.filter { it.first.isNotBlank() && it.second.isNotBlank() }
                .groupBy({ it.second.trim() }, { it.first.trim() }).mapValues { it.value.toSet() }
            val result = mutableMapOf<String, CourseExamBrief>()
            val ambiguous = mutableSetOf<String>()
            for (exam in exams) {
                val parsed = AcademicParsers.parseExamDateTime(exam.time)
                val end = parsed?.let { it.end ?: it.date.plusDays(1).atStartOfDay() }
                if (end != null && end <= now) continue
                val start = parsed?.start
                val entry = CourseExamBrief(
                    when { parsed == null -> "undated"; start != null && start <= now -> "ongoing"; else -> "next" },
                    exam.time, exam.location.trim(), parsed != null && start == null,
                    order = start ?: end?.minusMinutes(1) ?: LocalDateTime.MAX
                )
                var id = exam.courseId.trim()
                if (id.isEmpty()) {
                    val matches = byName[exam.courseName.trim()].orEmpty()
                    if (matches.size != 1) { ambiguous += matches; continue }
                    id = matches.first()
                }
                if (id !in ids) continue
                val prior = result[id]
                if (prior == null || entry.order < prior.order) result[id] = entry
                else if (entry.order == prior.order && entry.state != "undated" && entry.location != prior.location)
                    result[id] = prior.copy(conflict = true)
            }
            for (id in ambiguous) result.putIfAbsent(id, CourseExamBrief("ambiguous"))
            return result
        }
    }
}
