package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.util.CourseExamBrief
import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.json.*
import java.io.File
import java.time.OffsetDateTime

class CourseExamBriefTest {
    private val ids = listOf("A" to "课程甲", "OLD" to "课程甲", "B" to "课程乙")
    private fun row(id: String, name: String, time: String, room: String = "") = ExamItem(id, name, time, room, "考试")
    @Test fun matchesTheWholeDirectoryRatherThanAFilteredList() {
        val rows = listOf(row("","课程甲","2027-01-02"), row("A","课程甲","2026-12-30 15:30--17:10","H407"), row("","课程乙","待定"), row("X","课程乙","2026-12-30","错误教室"))
        val now = LocalDateTime.parse("2026-12-30T16:00")
        val result = CourseExamBrief.index(ids, rows, now)
        assertEquals("ongoing", result["A"]?.state)
        assertEquals("undated", result["B"]?.state)
        assertEquals("ambiguous", result["OLD"]?.state)
        assertEquals("ambiguous", CourseExamBrief.index(ids, rows, now.withHour(18))["A"]?.state)
        val conflict = CourseExamBrief.index(ids, rows + rows[1].copy(location = "H408"), now)
        assertTrue(conflict["A"]!!.conflict)
    }
    @Test fun readsSharedCourseCases() {
        val fixture = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
            .map { File(it,"shared/parity/scenarios/course-study-brief.json") }.first { it.isFile }
        val f = Json.parseToJsonElement(fixture.readText()).jsonObject
        val ids = f.getValue("courses").jsonArray.map { val v=it.jsonArray; v[0].jsonPrimitive.content to v[1].jsonPrimitive.content }
        val rows = f.getValue("exams").jsonArray.map { val v=it.jsonObject
            fun str(k:String) = v.getValue(k).jsonPrimitive.content
            row(str("courseId"),str("courseName"),str("time"),str("location"))
        }
        val now=OffsetDateTime.parse(f.getValue("now").jsonPrimitive.content).toLocalDateTime()
        val got=CourseExamBrief.index(ids,rows,now)
        for ((id,want) in f.getValue("expected").jsonObject) {
            val v=got[id];val spec=want.jsonArray
            assertEquals(id,spec[0].jsonPrimitive.content,v?.state ?: "none")
            assertEquals(id,spec[1].jsonPrimitive.boolean,v?.dateOnly ?: false)
            assertEquals(id,spec[2].jsonPrimitive.boolean,v?.conflict ?: false)
        }
    }
}
