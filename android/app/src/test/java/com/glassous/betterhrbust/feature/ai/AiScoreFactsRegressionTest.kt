package com.glassous.betterhrbust.feature.ai

import com.glassous.betterhrbust.core.model.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class AiScoreFactsRegressionTest {
    private val pending=ScoreItem("2026","2","U","待出分必修","01","专业基础","",4.0,64,"必修","","正常考试","",false,true)
    private val failed=pending.copy(courseId="F",courseName="已明确挂科",score="55",passed=false,pending=false)
    private val passed=pending.copy(courseId="P",courseName="已出分课程",score="90",passed=true,pending=false)
    private val elective=passed.copy(courseId="E",courseName="任选课",property="任选")
    private fun snap(scores:List<ScoreItem>?)= AcademicAssistantSnapshot(
        studentId="SYNTHETIC-INTERNAL",username="SYNTHETIC-ID",today=LocalDate.of(2026,12,30),
        currentWeek=18,maxTeachingWeeks=19,semesterName="2026 秋",firstMonday=LocalDate.of(2026,8,31),
        lastSyncText="本地",sendMaskedProfile=false,timetable=null,overrides=TimetableOverridesPayload(),
        scores=scores,exams=null,curriculum=null,currentCourses=null,profile=null,notices=emptyList()
    )
    private fun query(scores:List<ScoreItem>?,args:JsonObject=buildJsonObject{}):JsonObject {
        val result=AiAssistantToolset.invoke("query_scores_and_gpa",args,snap(scores))
        return Json.parseToJsonElement(result.jsonOutput).jsonObject
    }
    private fun stats(scores:List<ScoreItem>)=query(scores)["stats"]!!.jsonObject

    @Test fun pendingRequiredCourseHasNoKnownGpaOrConfirmedRecommendEligibility() {
        val actual=stats(listOf(pending))
        assertEquals(JsonNull,actual["requiredGpa"])
        assertEquals(JsonNull,actual["weightedAvg"])
        assertEquals(JsonNull,actual["degreeGpa"])
        assertEquals(JsonNull,actual["recommendQualified"])
        assertEquals(JsonNull,actual["failedCount"])
        assertEquals(JsonPrimitive(1),actual["requiredPendingCount"])
    }

    @Test fun knownZeroGradeIsNotUnknownAndFailedRecordIsDefinite() {
        val actual=stats(listOf(failed))
        assertEquals(JsonPrimitive(0.0),actual["requiredGpa"])
        assertEquals(JsonPrimitive(55.0),actual["weightedAvg"])
        assertEquals(JsonPrimitive(1),actual["failedCount"])
        assertEquals(JsonNull,actual["recommendQualified"])
        assertEquals(JsonPrimitive("rule-unknown"),actual["recommendStatus"])
        assertEquals(JsonNull,actual["recommendRetakeLimit"])
    }

    @Test fun mixedKnownGradeAndPendingRetainsNumericGpaButEligibilityPending() {
        val actual=stats(listOf(passed,pending))
        assertEquals(JsonPrimitive(4.0),actual["requiredGpa"])
        assertEquals(JsonNull,actual["recommendQualified"])
        assertEquals(JsonNull,actual["degreeQualified"])
        assertEquals(JsonPrimitive(1),actual["requiredPendingCount"])
        val mixedFailure=stats(listOf(failed,pending))
        assertEquals(JsonNull,mixedFailure["recommendQualified"])
    }

    @Test fun emptyOrOnlyElectiveDoesNotCreateRequiredGpaOrEligibility() {
        for(items in listOf(emptyList(),listOf(elective))) {
            val actual=stats(items)
            assertEquals(JsonNull,actual["requiredGpa"])
            assertEquals(JsonNull,actual["totalRequiredCredits"])
            assertEquals(JsonNull,actual["recommendQualified"])
        }
    }

    @Test fun pendingCourseGradePointAndPassStateAreNotFalseOrZero() {
        val row=query(listOf(pending))["courses"]!!.jsonArray.single().jsonObject
        assertEquals(JsonPrimitive(true),row["pending"])
        assertEquals(JsonNull,row["gradePoint"])
        assertEquals(JsonNull,row["passed"])
        assertEquals(JsonPrimitive("待确定"),row["status"])
    }

    @Test fun semesterBreakdownDoesNotGivePendingOnlyTermZeroGrade() {
        val row=query(listOf(pending))["semesterBreakdown"]!!.jsonArray.single().jsonObject
        assertEquals(JsonNull,row["requiredGpa"])
        assertEquals(JsonNull,row["weightedAvg"])
        assertEquals(JsonPrimitive(1),row["requiredPendingCount"])
    }

    @Test fun overviewDistinguishesMissingEmptyAndPendingScoreCaches() {
        fun overview(items:List<ScoreItem>?):JsonObject = Json.parseToJsonElement(
            AiAssistantToolset.invoke("query_overview",buildJsonObject{},snap(items)).jsonOutput).jsonObject
        assertEquals(JsonPrimitive("missing"),overview(null)["scoresCacheState"])
        val empty=overview(emptyList())
        assertEquals(JsonPrimitive("empty"),empty["scoresCacheState"])
        assertEquals(JsonNull,empty["stats"]!!.jsonObject["requiredGpa"])
        val notReleased=overview(listOf(pending))
        assertEquals(JsonPrimitive("present"),notReleased["scoresCacheState"])
        assertEquals(JsonNull,notReleased["stats"]!!.jsonObject["recommendQualified"])
    }

    @Test fun pastCoursesKeepPendingStateRatherThanTreatingAnEmptyMarkAsFinal() {
        val result=AiAssistantToolset.invoke("query_my_courses",buildJsonObject{
            put("current_only",false)
        },snap(listOf(pending)))
        val row=Json.parseToJsonElement(result.jsonOutput).jsonObject["pastCourses"]!!.jsonArray.single().jsonObject
        assertEquals(JsonPrimitive(true),row["pending"])
        assertEquals(JsonPrimitive("待确定"),row["status"])
    }

    @Test fun completeKnownMarksKeepDegreeButUnknownPolicyStaysUnknown() {
        val actual=stats(listOf(passed))
        assertEquals(JsonPrimitive(4.0),actual["requiredGpa"])
        assertEquals(JsonPrimitive(4.0),actual["degreeGpa"])
        assertEquals(JsonPrimitive(true),actual["degreeQualified"])
        assertEquals(JsonNull,actual["recommendQualified"])
        assertEquals(JsonPrimitive(0),actual["failedCount"])
    }

    @Test fun knownRetakeCountDoesNotInventAnUnmatchedPolicyLimit() {
        val records=listOf(1,2,3).map {
            passed.copy(courseId="R"+it,courseName="补考"+it,examType="补考")
        }+pending
        val actual=stats(records)
        assertEquals(JsonPrimitive(3),actual["recommendRetakeCount"])
        assertEquals(JsonNull,actual["recommendQualified"])
        assertEquals(JsonPrimitive("rule-unknown"),actual["recommendStatus"])
        assertEquals(JsonNull,actual["recommendRetakeLimit"])
    }

    @Test fun pendingRetakeDoesNotOverrideAlreadyPassedSameCourse() {
        val record=pending.copy(courseId=passed.courseId,courseName=passed.courseName,examType="补考")
        val actual=stats(listOf(passed,record))
        assertEquals(JsonPrimitive(4.0),actual["requiredGpa"])
        assertEquals(JsonPrimitive(0),actual["requiredPendingCount"])
        assertEquals(JsonNull,actual["recommendQualified"])
    }

    @Test fun scoreQueryDistinguishesMissingAndKnownEmptyAndKeepsOverallScopeWhenFiltering() {
        val missing=AiAssistantToolset.invoke("query_scores_and_gpa",buildJsonObject{},snap(null))
        assertTrue(missing.isError)
        val empty=query(emptyList())
        assertEquals(JsonPrimitive("empty"),empty["scoresCacheState"])
        assertEquals(JsonPrimitive(0),empty["stats"]!!.jsonObject["scoreRecordCount"])
        val filtered=query(listOf(passed,failed),buildJsonObject{put("course_keyword",passed.courseName)})
        assertEquals(1,filtered["courses"]!!.jsonArray.size)
        assertEquals(JsonPrimitive(1),filtered["stats"]!!.jsonObject["failedCount"])
        assertTrue(filtered["statsScope"]!!.jsonPrimitive.content.contains("整体"))
    }

    @Test fun pastScoreRecordsDistinguishNotSyncedFromAnActualEmptyCache() {
        fun past(scores:List<ScoreItem>?):JsonObject=Json.parseToJsonElement(
            AiAssistantToolset.invoke("query_my_courses",buildJsonObject{put("current_only",false)},snap(scores)).jsonOutput
        ).jsonObject
        assertEquals(JsonPrimitive(false),past(null)["pastScoresAvailable"])
        assertEquals(JsonPrimitive(true),past(emptyList())["pastScoresAvailable"])
        assertTrue(past(emptyList())["pastCourses"]!!.jsonArray.isEmpty())
    }
    @Test fun explicitVerifiedRuleIsTransportedButNotInvented() {
        val data=com.glassous.betterhrbust.core.util.GpaCalculator.buildStats(listOf(passed))
        val rule=AiRecommendRuleFacts("published-rule", "https://example.invalid/rule", "met", true,1,2,1,0,0,0)
        val actual=aiScoreFactsPayload(data,listOf(passed),rule).json
        assertEquals(JsonPrimitive(true),actual["recommendQualified"])
        assertEquals(JsonPrimitive("met"),actual["recommendStatus"])
        assertEquals(JsonPrimitive(2),actual["recommendRetakeLimit"])
        assertEquals(JsonPrimitive("published-rule"),actual["recommendPolicy"])
        assertEquals(JsonNull,aiScoreFactsPayload(data,listOf(passed)).json["recommendQualified"])
    }

}
