package com.glassous.betterhrbust.feature.ai

import com.glassous.betterhrbust.core.model.CancelledCourseEntry
import com.glassous.betterhrbust.core.model.CustomCourseEntry
import com.glassous.betterhrbust.core.model.RescheduleSourceMatch
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.model.TimetableRescheduleEntry
import com.glassous.betterhrbust.core.model.TimetableResult
import com.glassous.betterhrbust.core.util.SchoolCalendar
import com.glassous.betterhrbust.core.util.TimetableOverrides
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class AiSemesterProposalPolicyTest {
    private val scope = checkNotNull(SchoolCalendar.scopeFor("2026", "2"))
    private val source = TimetableCell(
        "source-cell", "fixture-course", 2, 1, "第1大节", "示例课程", "01",
        "测试教室", "测试教师", "1-16周", "讲课"
    )
    private val custom = CustomCourseEntry(id = "custom-id", courseName = "示例自定义课程",
        semesterId = scope.semesterId, week = 14, day = 3)
    private fun snapshot() = AcademicAssistantSnapshot(
        studentId="fixture", username="fixture", today=LocalDate.of(2026,11,30), currentWeek=14, maxTeachingWeeks=19,
        semesterName="2026 秋", firstMonday=scope.startDate, lastSyncText="", sendMaskedProfile=false,
        timetable=TimetableResult(listOf(source)), overrides=TimetableOverridesPayload(customCourses=listOf(custom)),
        scores=null, exams=null, curriculum=null, currentCourses=null, profile=null, notices=emptyList(),
        semesterScope=scope
    )
    private fun add() = checkNotNull(AiAssistantToolset.invoke("propose_add_course", buildJsonObject {
        put("course_name", "示例新增"); put("date","2026-12-03"); put("combine_section",3)
    }, snapshot()).proposal) as TimetableActionProposal.AddCourse

    @Test fun actualToolBindsEveryMutationToTheSnapshotSemester() {
        val snap = snapshot()
        assertEquals("2026-2", add().semesterId)
        val move = AiAssistantToolset.invoke("propose_move_course", buildJsonObject {
            put("course_name","示例课程"); put("source_cell_id","source-cell"); put("source_week",14)
            put("target_day",4); put("target_combine_section",2)
        }, snap)
        assertFalse(move.jsonOutput, move.isError)
        assertEquals("2026-2", move.proposal?.semesterId)
        val delete = AiAssistantToolset.invoke("propose_delete_or_restore_course", buildJsonObject {
            put("action","delete_custom"); put("course_name","示例自定义课程"); put("week",14)
        }, snap)
        assertFalse(delete.jsonOutput, delete.isError)
        assertEquals("2026-2", delete.proposal?.semesterId)
    }

    @Test fun unknownSemesterCannotCreateExecutableProposal() {
        val snap = snapshot().copy(semesterScope = null, semesterId = "")
        val result = AiAssistantToolset.invoke("propose_add_course", buildJsonObject {
            put("course_name","示例新增"); put("date","2026-12-03"); put("combine_section",3)
        }, snap)
        assertTrue(result.isError)
        assertNull(result.proposal)
    }

    @Test fun generatedPlanCanOnlyExecuteForExactBoundSemester() {
        val proposal = add()
        assertTrue(aiProposalSemesterMatches(proposal.semesterId,"2026-2"))
        assertFalse(aiProposalSemesterMatches(proposal.semesterId,"2027-1"))
        assertFalse(aiProposalSemesterMatches(proposal.semesterId,null))
        assertFalse(aiProposalSemesterMatches("",""))
        assertFalse(aiProposalSemesterMatches("2026-autumn","2026-autumn"))
    }

    @Test fun storedProposalRoundTripPreservesSemesterAndLegacyPendingIsReadOnly() {
        val bound = add()
        val legacy = bound.copy(id="legacy", semesterId="")
        val applied = legacy.copy(id="legacy-applied",status=ProposalStatus.APPLIED,statusMessage="已保存")
        val message = AiChatMessage.Assistant(markdown="测试方案", proposals=listOf(bound,legacy,applied))
        val serialized = AiChatHistoryStore.encodeMessagesForTest(listOf(message))
        assertTrue(serialized.contains("2026-2"))
        // Simulate pre-migration JSON genuinely missing the new field.
        val legacyFormat = serialized.replace(",\"semesterId\":\"\"", "")
        val restored = (AiChatHistoryStore.decodeMessagesForTest(legacyFormat).single() as AiChatMessage.Assistant).proposals
        assertEquals("2026-2", restored[0].semesterId)
        assertEquals(ProposalStatus.PENDING, restored[0].status)
        assertEquals(ProposalStatus.DISMISSED, restored[1].status)
        assertTrue(restored[1].statusMessage.contains("重新生成"))
        assertEquals(ProposalStatus.APPLIED, restored[2].status)
        assertFalse(aiProposalSemesterMatches(restored[2].semesterId, "2026-2"))
    }

    @Test fun sameIdInDifferentSemestersNeverDeletesOtherRecord() {
        val match = RescheduleSourceMatch(courseName="示例课程")
        val fallCustom=custom.copy(id="same")
        val springCustom=fallCustom.copy(semesterId="2027-1")
        val fallReschedule=TimetableRescheduleEntry(id="same",sourceMatch=match,semesterId="2026-2")
        val springReschedule=fallReschedule.copy(semesterId="2027-1")
        val fallCancelled=CancelledCourseEntry(id="same",sourceMatch=match,semesterId="2026-2")
        val springCancelled=fallCancelled.copy(semesterId="2027-1")
        val all=TimetableOverridesPayload(
            customCourses=listOf(fallCustom,springCustom),
            reschedules=listOf(fallReschedule,springReschedule),
            cancelledCourses=listOf(fallCancelled,springCancelled)
        )
        assertEquals(listOf(springCustom), TimetableOverrides.removeCustomCourse(all,"same","2026-2").customCourses)
        assertEquals(listOf(springReschedule), TimetableOverrides.removeReschedule(all,"same","2026-2").reschedules)
        assertEquals(listOf(springCancelled), TimetableOverrides.removeCancelledCourse(all,"same","2026-2").cancelledCourses)
        assertEquals(all,TimetableOverrides.removeCustomCourse(all,"same","2025-2"))
        assertTrue(TimetableOverrides.removeCustomCourse(all,"same").customCourses.isEmpty()) // pre-existing caller behavior
    }

    @Test fun coalescingCannotCombineProposalsFromDifferentSemesters() {
        val one=add()
        assertEquals(2,AiAssistantToolset.coalesceProposals(listOf(one,one.copy(id="different",semesterId="2027-1"))).size)
        assertEquals(1,AiAssistantToolset.coalesceProposals(listOf(one,one.copy(id="same"))).size)
    }
}
