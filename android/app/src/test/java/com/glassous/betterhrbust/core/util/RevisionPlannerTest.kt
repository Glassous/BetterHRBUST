package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.wear.contract.WatchRevisionSummary
import com.glassous.betterhrbust.wear.contract.WatchSnapshot
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.Instant

class RevisionPlannerTest {
    private val json=Json{ignoreUnknownKeys=true;encodeDefaults=true}
    private fun fixture():JsonArray {
        val file=System.getProperty("revision.fixture")?.let(::File)
            ?: listOf(File("../../shared/revision-planner-vectors.json"),File("../shared/revision-planner-vectors.json"),File("shared/revision-planner-vectors.json")).first{it.exists()}
        return json.parseToJsonElement(file.readText()).jsonObject.getValue("cases").jsonArray
    }
    @Test fun sharedVectors(){
        for(row in fixture()){
            val c=row.jsonObject
            val now=java.time.OffsetDateTime.parse(c.getValue("now").jsonPrimitive.content).toInstant()
            val exams=json.decodeFromJsonElement<List<RevisionExamInput>>(c.getValue("exams"))
            val courses=json.decodeFromJsonElement<List<RevisionCourseInput>>(c.getValue("courses"))
            val actual=RevisionPlanner.exams(exams,courses,now)
            val expected=c.getValue("expected").jsonObject
            assertEquals(expected.getValue("examNames").jsonArray,JsonArray(actual.map{JsonPrimitive(it.name)}))
            val plan=RevisionPlan(budget=c.getValue("budget").jsonPrimitive.int)
            val allocated=RevisionPlanner.allocate(actual,plan,now)
            assertEquals(expected.getValue("dates").jsonArray,JsonArray(allocated.days.map{JsonArray(listOf(JsonPrimitive(it.day.toString()),JsonPrimitive(it.total)))}))
            assertEquals(expected.getValue("unallocated").jsonArray,JsonArray(allocated.unallocated.map{JsonArray(listOf(JsonPrimitive(it.course),JsonPrimitive(it.minutes)))}))
        }
    }
    @Test fun actualMetadataAndStableReschedule(){
        val now=Instant.parse("2026-12-27T02:00:00Z")
        val exam=RevisionExamInput("A","算法","2026-12-30 15:30-17:10")
        val moved=exam.copy(time="2027-01-05 10:10-11:50")
        val course=RevisionCourseInput("A","算法",2.0,"平时20%+期末80%")
        val first=RevisionPlanner.exams(listOf(exam,exam),listOf(course),now).single()
        val next=RevisionPlanner.exams(listOf(moved),listOf(course),now).single()
        assertEquals(first.key,next.key)
        assertEquals("平时20%+期末80%",next.assessment)
        assertNull(RevisionPlanner.exams(listOf(exam),listOf(course.copy(courseId="B")),now).single().credit)
        assertNull(RevisionPlanner.parse("2026-02-30 08:10-09:50"))
        assertNull(RevisionPlanner.parse("2026-12-30 10:00-09:00")?.second)
        val duplicate=RevisionPlanner.exams(listOf(exam,moved),listOf(course),now)
        assertEquals(2,duplicate.map{it.key}.toSet().size)
        assertEquals(duplicate.map{it.key},RevisionPlanner.exams(listOf(moved,exam),listOf(course),now).map{it.key})
    }
    @Test fun taskProgressRoundTripAndMalformedStorage(){
        val now=Instant.parse("2026-12-27T02:00:00Z")
        val exam=RevisionPlanner.exams(listOf(RevisionExamInput("A","算法","2026-12-30")),emptyList(),now).single()
        var plan=RevisionPlanner.update(RevisionPlan(),RevisionAction("add",exam,title="补做黑盒题"))
        assertEquals("补做黑盒题",RevisionPlanner.tasks(plan,exam).last().title)
        val action=RevisionAction("progress",exam,"outline",minutes=15,expectedDone=0)
        plan=RevisionPlanner.update(plan,action)
        assertFailsWithIllegalArgument{RevisionPlanner.update(plan,action)}
        plan=RevisionPlanner.update(plan,RevisionAction("edit",exam,"outline",title="复习重点",value=10))
        assertEquals(10,RevisionPlanner.tasks(plan,exam).first().done)
        assertEquals(plan,RevisionPlanner.decode(RevisionPlanner.encode(plan)))
        assertNull(RevisionPlanner.decode("{\"version\":99,\"exams\":{}}"))
    }
    private fun assertFailsWithIllegalArgument(block:()->Unit){
        try{block();fail("expected stale update rejected")}catch(_:IllegalArgumentException){}
    }
    @Test fun wearSummaryExpiresBeforeExamAndAcrossMidnight(){
        val now=Instant.parse("2026-12-30T05:08:00Z")
        val exam=RevisionPlanner.exams(listOf(RevisionExamInput("Q","软件质量","2026-12-30 15:30-17:10")),listOf(RevisionCourseInput("Q","软件质量",2.0)),now).single()
        val digest=RevisionPlanner.digest(listOf(exam),RevisionPlan(),now)!!
        assertEquals(112,digest.todayMinutes)
        val summary=WatchRevisionSummary(digest.dateIso,digest.todayMinutes,digest.nextCourse,digest.expiresAtEpochMs)
        assertTrue(summary.isCurrent(now.toEpochMilli()))
        assertFalse(summary.isCurrent(Instant.parse("2026-12-30T07:00:00Z").toEpochMilli()))
        assertFalse(summary.isCurrent(Instant.parse("2026-12-30T16:00:00Z").toEpochMilli()))
        val snap=WatchSnapshot(revision=summary)
        assertEquals(snap,json.decodeFromString<WatchSnapshot>(json.encodeToString(snap)))
        assertNull(json.decodeFromString<WatchSnapshot>("{}").revision)
    }
}
