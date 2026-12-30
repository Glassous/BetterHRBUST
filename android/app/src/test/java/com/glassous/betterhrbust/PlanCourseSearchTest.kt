package com.glassous.betterhrbust

import java.io.File
import java.time.LocalDate
import com.glassous.betterhrbust.core.model.*
import com.glassous.betterhrbust.core.util.searchPlanCourses
import com.glassous.betterhrbust.feature.ai.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class PlanCourseSearchTest {
    private val sample = generateSequence(File(".").absoluteFile){it.parentFile}.map {File(it, "shared/parity/scenarios/plan-search.json")}.first {it.isFile}
    private val json = Json {ignoreUnknownKeys=true}
    private val input = json.parseToJsonElement(sample.readText()).jsonObject
    private val groups = json.decodeFromJsonElement<List<CurriculumGroup>>(input.getValue("groups"))
    @Test fun sharedLookup() {
        for (entry in input.getValue("cases").jsonArray) {
            val args=entry.jsonObject
            val keyword=args.getValue("keyword").jsonPrimitive.content
            val expected=json.decodeFromJsonElement<Map<String,List<String>>>(args.getValue("rows"))
            assertEquals(keyword,expected,searchPlanCourses(groups,keyword).associate {hit -> hit.group.id to hit.courses.map { it.code }})
        }
    }
    private val snapshot = AcademicAssistantSnapshot("","",LocalDate.of(2026,12,1),1,20,"",null,"",false,null,TimetableOverridesPayload(),emptyList(),null,CurriculumPlanResult(groups=groups,totalRequiredCredits=155.0),null,null,emptyList())
    @Test fun toolUsesWholePlanAndReturnsOnlyMatchingCourses() {
        fun call(s: String)=json.parseToJsonElement(AiAssistantToolset.invoke("query_curriculum_and_credits",buildJsonObject {put("group_keyword",s)},snapshot).jsonOutput).jsonObject
        val all=call(""); val db=call(" cs207 ")
        assertEquals(155.0,db.getValue("requiredTotal").jsonPrimitive.double,0.001)
        assertEquals(all["earnedTotal"],db["earnedTotal"])
        assertEquals(all["completionPercent"],db["completionPercent"])
        assertEquals(listOf("CS207","cs207L"),db.getValue("matches").jsonArray.flatMap {r->r.jsonObject.getValue("courses").jsonArray.map {it.jsonObject.getValue("code").jsonPrimitive.content}})
        assertEquals(0,call("不存在")["matchCount"]?.jsonPrimitive?.int)
        assertFalse(all.containsKey("matches"))
    }
}
