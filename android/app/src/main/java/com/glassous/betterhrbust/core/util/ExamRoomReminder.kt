package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.parser.AcademicParsers
import java.time.Instant
import java.time.ZoneId

object ExamRoomReminder {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val missing = setOf("", "-", "--", "—", "/", "待定","未定","待通知","待公布","暂无","未安排","待安排","未公布")

    data class Overlap(val first:String, val second:String, val start:java.time.LocalDateTime, val end:java.time.LocalDateTime) {
        val label:String get() = "${first}、${second}：${start.monthValue}月${start.dayOfMonth}日 ${start.toLocalTime()}–${end.toLocalTime()} 重叠"
        val until:Long get() = start.atZone(zone).toInstant().toEpochMilli()
    }

    fun overlap(rows:List<ExamItem>, cacheAt:Long, failed:Boolean, now:Long):Overlap? {
        if (failed || cacheAt <= 0 || now < cacheAt || now-cacheAt > 72L*3_600_000) return null
        val at = Instant.ofEpochMilli(now).atZone(zone).toLocalDateTime()
        val today = at.toLocalDate()
        data class Span(val id:String,val name:String,val start:java.time.LocalDateTime,val end:java.time.LocalDateTime)
        val spans = rows.mapNotNull { row ->
            val t=AcademicParsers.parseExamDateTime(row.time) ?: return@mapNotNull null
            val a=t.start ?: return@mapNotNull null
            val b=t.end ?: return@mapNotNull null
            val name=row.courseName.trim()
            if (name.isEmpty() || t.date < today || t.date >= today.plusDays(7) || a >= b || b <= at) null
            else Span(row.courseId.trim(),name,a,b)
        }.sortedWith(compareBy<Span> {it.start}.thenBy {it.id}.thenBy {it.name})
        for ((j,b) in spans.withIndex()) {
            if (b.start<=at) continue
            for (i in 0 until j) {
                val a=spans[i]
                if (a.end>b.start && a.name!=b.name && (a.id.isEmpty() || a.id!=b.id))
                    return Overlap(a.name,b.name,b.start,minOf(a.end,b.end))
            }
        }
        return null
    }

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
            val end = time.end
            if (start != null) { if (start <= local || end == null || end <= start) continue }
            else if (time.date == today) continue
            val key = Triple(id,time.date,start?.toLocalTime())
            outstanding[key] = (outstanding[key] ?: true) && row.location.trim() in missing
        }
        return outstanding.containsValue(true)
    }
}
