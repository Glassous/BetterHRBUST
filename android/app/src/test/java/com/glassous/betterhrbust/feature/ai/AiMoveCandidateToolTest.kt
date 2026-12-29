package com.glassous.betterhrbust.feature.ai

import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableResult
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class AiMoveCandidateToolTest {
    private fun source(id: String, day: Int, period: Int, room: String, teacher: String) = TimetableCell(
        id = id, courseId = "fixture-course", day = day, sectionIndex = period,
        sectionLabel = "第${period}大节", courseName = "示例课程", courseSeq = id,
        location = room, teacher = teacher, weeks = "1-16周", hoursType = "讲课"
    )

    private fun snapshot(cells: List<TimetableCell>) = AcademicAssistantSnapshot(
        studentId = "fixture-student", username = "fixture-student", today = LocalDate.of(2026, 11, 30),
        currentWeek = 14, maxTeachingWeeks = 20, semesterName = "2026 秋",
        firstMonday = LocalDate.of(2026, 8, 31), lastSyncText = "", sendMaskedProfile = false,
        timetable = TimetableResult(cells), overrides = TimetableOverridesPayload(), scores = null,
        exams = null, curriculum = null, currentCourses = null, profile = null, notices = emptyList()
    )

    private val a = source("a", 2, 1, "教室 A", "教师 A")
    private val b = source("b", 4, 5, "教室 B", "教师 B")

    @Test fun toolRejectsAmbiguousTargetDayAndPeriodRatherThanUsingFirstSource() {
        val result = AiAssistantToolset.invoke("propose_move_course", buildJsonObject {
            put("course_name", "示例课程")
            put("source_week", 14)
        }, snapshot(listOf(a,b)))
        assertTrue(result.jsonOutput, result.isError)
        assertNull(result.proposal)
        assertTrue(result.jsonOutput.contains("目标日期或星期"))
        assertTrue(result.jsonOutput.contains("目标节次"))
    }

    @Test fun toolPreservesUnsetMetadataUntilUserSelectsCandidate() {
        val result = AiAssistantToolset.invoke("propose_move_course", buildJsonObject {
            put("course_name", "示例课程"); put("source_week", 14); put("target_day", 5); put("target_combine_section", 2)
        }, snapshot(listOf(a,b)))
        assertFalse(result.jsonOutput, result.isError)
        val move = result.proposal as TimetableActionProposal.MoveCourse
        assertNull(move.sourceCell); assertEquals(2, move.candidates.size)
        assertEquals("", move.location); assertEquals("", move.teacher)
        assertTrue(move.sourceSummary.contains("待选原排课"))
        assertTrue(move.targetSummary.contains("沿用所选原课程教室"))
        assertEquals("教室 B", resolveMoveField(move.location, b.location))
        assertEquals("教师 B", resolveMoveField(move.teacher, b.teacher))
    }

    @Test fun toolStillKeepsExplicitRoomAndUnambiguousSource() {
        val result = AiAssistantToolset.invoke("propose_move_course", buildJsonObject {
            put("course_name", "示例课程"); put("source_cell_id", "b"); put("source_week", 14); put("location", "新教室")
        }, snapshot(listOf(a,b)))
        assertFalse(result.jsonOutput, result.isError)
        val move = result.proposal as TimetableActionProposal.MoveCourse
        assertEquals("b", move.sourceCell?.id); assertEquals("新教室", move.location)
        assertEquals("教师 B", move.teacher); assertEquals(4, move.targetDay)
        assertEquals(5, move.targetCombineSection)
    }
}
