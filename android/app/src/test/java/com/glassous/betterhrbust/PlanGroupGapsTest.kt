package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.model.CurriculumGroup
import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.util.PlanGroupGaps
import com.glassous.betterhrbust.core.util.VerifiedGroupGap
import java.io.File
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Test

class PlanGroupGapsTest {
 @Test fun parsedGroupIdentityIsNotInferredFromFirstOption() {
    val fixture=generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
        .map { File(it, "shared/parity/scenarios/plan-group-membership.html") }.first { it.isFile }
    val parsed=com.glassous.betterhrbust.core.parser.AcademicParsers.parseCurriculumPlan(fixture.readText())
    assertEquals(mapOf("G" to listOf("A","B"),"H" to listOf("X"),"P" to listOf("LAB"), "专业选修" to listOf("NO-DUP"), "Z" to listOf("NO-MATCH"), "未归类课程" to listOf("NO-GROUP")),
        parsed.groups.associate { g -> PlanGroupGaps.key(g) to g.courses.map { it.code } })
 }
 @Test fun knownCourseCodesAndSeparateTargets() {
    val f=generateSequence(File(System.getProperty("user.dir")).absoluteFile){it.parentFile}
      .map{File(it,"shared/parity/scenarios/plan-group-gaps.json")}.first{it.isFile}
    val json=Json{ignoreUnknownKeys=true}
    for(row in json.parseToJsonElement(f.readText()).jsonObject.getValue("cases").jsonArray){
      val r=row.jsonObject;val groups=json.decodeFromJsonElement<List<CurriculumGroup>>(r.getValue("groups"))
      val scores=json.decodeFromJsonElement<List<ScoreItem>>(r.getValue("scores"))
      val expected=r.getValue("rows").jsonObject.mapValues{(_,x)->x.jsonObject.let{
        VerifiedGroupGap(it.getValue("state").jsonPrimitive.content,it["creditGap"]?.jsonPrimitive?.doubleOrNull,it["countGap"]?.jsonPrimitive?.intOrNull)
      }}
      assertEquals(r.getValue("label").jsonPrimitive.content,expected,PlanGroupGaps.compare(groups,scores,r["major"]?.jsonPrimitive?.content.orEmpty()))
    }
 }
}
