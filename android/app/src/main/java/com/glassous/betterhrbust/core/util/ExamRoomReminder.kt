package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.parser.AcademicParsers
import java.time.Instant
import java.time.ZoneId

object ExamRoomReminder {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val missing = setOf("", "-", "--", "—", "/", "待定","未定","待通知","待公布","暂无","未安排","待安排","未公布")

    fun needed(rows: List<ExamItem>, cacheAt: Long, failed: Boolean, now: Long): Boolean {
        if (failed || cacheAt <= 0 || now < cacheAt || now-cacheAt > 72L*3_600_000) return false
        val local = Instant.ofEpochMilli(now).atZone(zone).toLocalDateTime()
        val today = local.toLocalDate()
        val outstanding = mutableMapOf<Triple<String,java.time.LocalDate,java.time.LocalTime?>,Boolean>()
        for (row in rows) {
            val id = row.courseId.trim().ifEmpty { row.courseName.trim() }; if (id.isEmpty()) continue
            val time = AcademicParsers.parseExamDateTime(row.time) ?: continue
            if (time.date < today || time.date > today.plusDays(1)) continue
            val start = time.start
            if (start != null) { if (start <= local || time.end == null || time.end <= start) continue }
            else if (time.date == today) continue
            val key = Triple(id,time.date,start?.toLocalTime())
            outstanding[key] = (outstanding[key] ?: true) && row.location.trim() in missing
        }
        return outstanding.containsValue(true)
    }
}
