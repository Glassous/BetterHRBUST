package com.glassous.betterhrbust.feature.ai

import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class RecommendAiFactsTest {
    private val passed=ScoreItem("2026","秋","SYN-A","合成课程甲","SYN-SEQ","","83",2.0,0,"必修","","正常考试","",true)
    private fun snap(profile:PersonalInfo?,records:List<ScoreItem>)=AcademicAssistantSnapshot(
        studentId="SYNTHETIC-INTERNAL",username="SYNTHETIC-ID",today=LocalDate.of(2026,11,13),
        currentWeek=11,maxTeachingWeeks=19,semesterName="2026 秋",firstMonday=LocalDate.of(2026,8,31),
        lastSyncText="合成缓存",sendMaskedProfile=false,timetable=null,overrides=TimetableOverridesPayload(),
        scores=records,exams=null,curriculum=null,currentCourses=null,profile=profile,notices=emptyList()
    )
    private fun stats(snapshot:AcademicAssistantSnapshot):JsonObject {
        val result=AiAssistantToolset.invoke("query_scores_and_gpa",buildJsonObject{},snapshot)
        return Json.parseToJsonElement(result.jsonOutput).jsonObject["stats"]!!.jsonObject
    }
    @Test fun onlyVerifiedUndergraduateProfileGetsPublishedCondition() {
        val known=PersonalInfo(studentNumber="SYNTHETIC-ID",college="计算机科学与技术学院",grade="2024级",studentType="本科")
        val confirmed=stats(snap(known,listOf(passed)))
        assertEquals(JsonPrimitive(true),confirmed["recommendQualified"])
        assertEquals(JsonPrimitive("met"),confirmed["recommendStatus"])
        assertEquals(JsonPrimitive("hrbust-cs-2024"),confirmed["recommendPolicy"])
        assertEquals(JsonPrimitive(2),confirmed["recommendRetakeLimit"])
        for(profile in listOf(null,known.copy(studentType=""),known.copy(studentNumber="SYNTHETIC-OLD-ID"))) {
            val actual=stats(snap(profile,listOf(passed.copy(score="0",passed=false))))
            assertEquals(JsonNull,actual["recommendQualified"])
            assertEquals(JsonNull,actual["recommendRetakeLimit"])
            assertEquals(JsonPrimitive("rule-unknown"),actual["recommendStatus"])
        }
    }
}
