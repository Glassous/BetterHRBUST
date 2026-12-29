package com.glassous.betterhrbust.feature.ai

import com.glassous.betterhrbust.core.model.CancelledCourseEntry
import com.glassous.betterhrbust.core.model.CustomCourseEntry
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.RescheduleSourceMatch
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.model.TimetableRescheduleEntry
import com.glassous.betterhrbust.core.model.TimetableResult
import com.glassous.betterhrbust.core.util.SemesterScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class AiCalendarQueryRegressionTest {
    private val semester = SemesterScope("2026-2", LocalDate.of(2026,8,31),
        LocalDate.of(2027,1,8), LocalDate.of(2027,1,17), 19)
    private fun cell(id:String, day:Int, section:Int, name:String) =
        TimetableCell(id,id,day,section,"第${section}大节",name,"01","教室$id","教师","1-19周","理论")
    private val cancelled=cell("cancel",3,1,"已停课示例")
    private val moved=cell("move",3,3,"已调走示例")
    private val ordinary=cell("ordinary",3,2,"普通示例")
    private val tomorrow=cell("tomorrow",4,1,"明天示例")
    private fun source(c:TimetableCell) = RescheduleSourceMatch(cellId=c.id,courseId=c.courseId,
        courseName=c.courseName,courseSeq=c.courseSeq,originDay=c.day,originCombineSection=c.sectionIndex)
    private fun snap(now:String="2026-12-30T14:00:00")= AcademicAssistantSnapshot(
        studentId="fixture",username="fixture",today=LocalDateTime.parse(now).toLocalDate(),
        currentWeek=18,maxTeachingWeeks=19,semesterName="2026 秋",firstMonday=semester.startDate,
        lastSyncText="2026-12-28 19:00",sendMaskedProfile=false,
        timetable=TimetableResult(listOf(cancelled,moved,ordinary,tomorrow)),
        overrides=TimetableOverridesPayload(
          reschedules=listOf(TimetableRescheduleEntry("resched",18,18,source(moved),4,
              "combine",2,3,"调入教室",semesterId="2026-2")),
          customCourses=listOf(CustomCourseEntry("custom","custom","自定义夜课","教室C",
              week=18,day=3,timeMode="custom",startTime="14:15",endTime="15:00",semesterId="2026-2")),
          cancelledCourses=listOf(CancelledCourseEntry("cancelled",18,source(cancelled),semesterId="2026-2"))
        ),scores=null,
        exams=listOf(ExamItem("ended","今天考试","2026-12-30 08:10--09:50","考场A","正常考试"),
          ExamItem("future","下月考试","2027-01-05 10:10--11:50","考场B","正常考试")),
        curriculum=null,currentCourses=null,profile=null,notices=emptyList(),semesterScope=semester,
        campusNow=LocalDateTime.parse(now)
    )
    private fun names(result:ToolExecutionResult, field:String="courses")=Json.parseToJsonElement(result.jsonOutput)
        .jsonObject[field]!!.jsonArray.map{it.jsonObject["courseName"]!!.jsonPrimitive.content}

    @Test fun todayExamQuestionsStayOnTodayRatherThanPickingNextMonthsExam() {
        val s=snap()
        val a=checkNotNull(answerAiAcademicQuestion("今天考试几点",s,null))
        assertTrue(a.text,a.text.contains("今天考试"))
        assertTrue(a.text,a.text.contains("已结束"))
        assertFalse(a.text,a.text.contains("下月考试"))
        val b=checkNotNull(answerAiAcademicQuestion("今天还有考试吗",s,null))
        assertFalse(b.text,b.text.contains("下月考试"))
        assertTrue(b.text,b.text.contains("没有") || b.text.contains("暂无"))
    }

    @Test fun queryTimetableRejectsInvalidDateAndOutOfTermInsteadOfFallingBack() {
        for(date in listOf("2026-02-30","2027-02-15","2027-01-10")){
            val result=AiAssistantToolset.invoke("query_timetable",buildJsonObject{put("date",date)},snap())
            assertTrue(date+" "+result.jsonOutput,result.isError)
        }
    }

    @Test fun queryTimetableExcludesCancelledAndMovedOutButKeepsActualOverrides() {
        val result=AiAssistantToolset.invoke("query_timetable",buildJsonObject{put("date","2026-12-30")},snap())
        val names=names(result)
        assertEquals(setOf("普通示例","自定义夜课"),names.toSet())
        assertTrue(result.jsonOutput.contains("cancelledInWeek"))
    }

    @Test fun overviewDoesNotCountCancelledClassesAsActive() {
        val result=AiAssistantToolset.invoke("query_overview",buildJsonObject{},snap())
        assertEquals(setOf("普通示例","自定义夜课"),names(result,"todayCourses").toSet())
    }

    @Test fun localTodayTomorrowReadsActualTimetableWithoutCallingModel() {
        val a=checkNotNull(answerAiAcademicQuestion("今天和明天都有什么课？几点在哪个教室？",snap(),null))
        assertEquals("query_timetable",a.toolName)
        assertTrue(a.text,a.text.contains("普通示例"))
        assertTrue(a.text,a.text.contains("明天示例"))
        assertTrue(a.text,a.text.contains("已调走示例"))
        assertFalse(a.text,a.text.contains("已停课示例"))
        assertTrue(a.text,a.text.contains("14:15"))
    }

    @Test fun directNextClassUsesActualCustomStartTimesNotSectionOrder() {
        val a=checkNotNull(answerAiAcademicQuestion("下节课几点在哪",snap(),null))
        assertEquals("query_timetable",a.toolName)
        assertTrue(a.text,a.text.contains("自定义夜课"))
        assertTrue(a.text,a.text.contains("14:15"))
        val b=checkNotNull(answerAiAcademicQuestion("下一节课什么时候",snap("2026-12-30T14:15:00"),null))
        assertTrue(b.text,b.text.contains("明天示例"))
        assertFalse(b.text,b.text.contains("已停课示例"))
    }

    @Test fun timetableDateAndExplicitWeekCannotContradictEachOther() {
        val r=AiAssistantToolset.invoke("query_timetable",buildJsonObject{put("date","2026-12-30");put("week",1)},snap())
        assertTrue(r.jsonOutput,r.isError)
    }

    @Test fun monthDayAcrossNewYearResolvesFromActualExamAndSelectedTerm() {
        val exam=checkNotNull(answerAiAcademicQuestion("1月5日考试几点",snap(),null))
        assertTrue(exam.text,exam.text.contains("2027-01-05"))
        assertTrue(exam.text,exam.text.contains("10:10 开考"))
        val timetable=checkNotNull(answerAiAcademicQuestion("1月7日有什么课",snap(),null))
        assertTrue(timetable.text,timetable.text.contains("2027-01-07"))
        assertTrue(timetable.text,timetable.text.contains("明天示例"))
    }

    @Test fun invalidFullAndPartialDatesDoNotTurnIntoCurrentWeekOrNextExam() {
        for(q in listOf("2026-02-30有什么课","2月30号考试几点")) {
            val answer=checkNotNull(answerAiAcademicQuestion(q,snap(),null))
            assertTrue(answer.text,answer.text.contains("日期无效"))
            assertFalse(answer.text.contains("下月考试"))
            assertNull(answer.toolName)
        }
    }

    @Test fun explicitAfternoonAndMorningRespectActualStarts() {
        val afternoon=checkNotNull(answerAiAcademicQuestion("今天下午有什么课",snap(),null))
        assertTrue(afternoon.text,afternoon.text.contains("自定义夜课"))
        assertFalse(afternoon.text,afternoon.text.contains("普通示例"))
        val morning=checkNotNull(answerAiAcademicQuestion("明早有课吗",snap(),null))
        assertTrue(morning.text,morning.text.contains("明天示例"))
        val evening=checkNotNull(answerAiAcademicQuestion("今晚还有课吗",snap(),null))
        assertTrue(evening.text,evening.text.contains("没有记录"))
        assertFalse(evening.text.contains("普通示例"))
    }

    @Test fun todayNextExamSkipsOngoingButTodayRemainingIncludesIt() {
        val s=snap().copy(exams=listOf(
            ExamItem("ongoing","正在考试示例","2026-12-30 13:30--15:00","A","正常考试"),
            ExamItem("later","下午考试示例","2026-12-30 15:30--17:10","B","正常考试"),
            ExamItem("other","明天考试示例","2026-12-31 08:10--09:50","C","正常考试")
        ))
        val next=checkNotNull(answerAiAcademicQuestion("今天下一场考试几点",s,null))
        assertTrue(next.text,next.text.contains("下午考试示例"))
        assertFalse(next.text,next.text.contains("正在考试示例"))
        assertFalse(next.text,next.text.contains("明天考试示例"))
        val remaining=checkNotNull(answerAiAcademicQuestion("今天还有考试吗",s,null))
        assertTrue(remaining.text,remaining.text.contains("正在考试示例"))
        assertTrue(remaining.text,remaining.text.contains("下午考试示例"))
        assertFalse(remaining.text,remaining.text.contains("明天考试示例"))
        val afternoon=checkNotNull(answerAiAcademicQuestion("今天下午下一场考试几点",s,null))
        assertTrue(afternoon.text,afternoon.text.contains("下午考试示例"))
        assertFalse(afternoon.text,afternoon.text.contains("正在考试示例"))
    }

    @Test fun unknownDatesDiscardedByTermFilterRemainUncertainNotZero() {
        val s=snap().copy(exams=emptyList(),unknownScopedExamDateCount=2)
        val result=checkNotNull(answerAiAcademicQuestion("今天还有考试吗",s,null))
        assertTrue(result.text,result.text.contains("日期待定"))
        val next=checkNotNull(answerAiAcademicQuestion("下个考试几点",s,null))
        assertTrue(next.text,next.text.contains("时间待定"))
    }

    @Test fun explicitOutOfRangeDayAndWeekReturnErrorsInsteadOfCoercion() {
        for(args in listOf(buildJsonObject{put("week",0)},buildJsonObject{put("day",9)},
            buildJsonObject{put("date","2026-12-30");put("day",4)},
            buildJsonObject{put("date","12-30")})) {
            assertTrue(AiAssistantToolset.invoke("query_timetable",args,snap()).isError)
        }
        val exam=AiAssistantToolset.invoke("query_exams",buildJsonObject{put("date","2026-02-30")},snap())
        assertTrue(exam.jsonOutput,exam.isError)
    }

    @Test fun lastPartialWeekOutsideTermAndMissingCacheDoNotBecomeZeroClasses() {
        val s=snap("2027-01-10T10:00:00")
        val outside=AiAssistantToolset.invoke("query_overview",buildJsonObject{},s)
        val root=Json.parseToJsonElement(outside.jsonOutput).jsonObject
        assertEquals("outside_teaching_days",root["todayTimetableState"]!!.jsonPrimitive.content)
        assertTrue(AiAssistantToolset.invoke("query_timetable",buildJsonObject{},s).isError)
        val missing=checkNotNull(answerAiAcademicQuestion("今天有课吗",snap().copy(timetable=null),null))
        assertTrue(missing.text,missing.text.contains("课表缓存"))
        val noRows=checkNotNull(answerAiAcademicQuestion("今天有课吗",snap().copy(timetable=TimetableResult(),overrides=TimetableOverridesPayload()),null))
        assertTrue(noRows.text,noRows.text.contains("没有记录"))
    }

    @Test fun nextClassSearchCrossesActualSundayMidnightToNewWeek() {
        val monday=cell("nextweek",1,1,"新周课程").copy(weeks="第19周")
        val f=snap("2027-01-03T23:59:00").copy(timetable=TimetableResult(listOf(monday)),overrides=TimetableOverridesPayload())
        val r=checkNotNull(answerAiAcademicQuestion("下一节课几点",f,null))
        assertTrue(r.text,r.text.contains("2027-01-04"))
        assertTrue(r.text,r.text.contains("08:10"))
        assertTrue(r.text,r.text.contains("新周课程"))
    }

    @Test fun selectedTermAnchorAndCampusMidnightOverrideStaleSnapshotFields() {
        val s=snap().copy(firstMonday=LocalDate.of(2027,2,1),currentWeek=1,today=LocalDate.of(2026,12,28))
        val r=AiAssistantToolset.invoke("query_timetable",buildJsonObject{put("date","2026-12-30")},s)
        assertEquals("18",Json.parseToJsonElement(r.jsonOutput).jsonObject["week"]!!.jsonPrimitive.content)
        val today=checkNotNull(answerAiAcademicQuestion("今天有课吗",s,null))
        assertTrue(today.text,today.text.contains("2026-12-30"))
        assertFalse(today.text,today.text.contains("2026-12-28"))
        val overview=Json.parseToJsonElement(AiAssistantToolset.invoke("query_overview",buildJsonObject{},s).jsonOutput).jsonObject
        assertEquals("2026-12-30",overview["today"]!!.jsonPrimitive.content)
    }

    @Test fun twentyFourNewNaturalQuestionsKeepLocalLookupsConservative() {
        val cases = listOf(
            "今天有什么课" to AiAcademicIntent.TimetableDays, "明天有课吗" to AiAcademicIntent.TimetableDays,
            "今天和明天的课表" to AiAcademicIntent.TimetableDays, "明早有课吗" to AiAcademicIntent.TimetableDays,
            "今天还有几节课" to AiAcademicIntent.TimetableDays, "今天下午有啥课" to AiAcademicIntent.TimetableDays,
            "后天上什么课" to AiAcademicIntent.TimetableDays, "1月7日有哪些课" to AiAcademicIntent.TimetableDays,
            "2027-01-07课表" to AiAcademicIntent.TimetableDays, "下节课几点" to AiAcademicIntent.NextClass,
            "下一堂课在哪" to AiAcademicIntent.NextClass, "今天下一节课几点" to AiAcademicIntent.NextClass,
            "今天考试几点" to AiAcademicIntent.ExamsOnDay, "明天考什么" to AiAcademicIntent.ExamsOnDay,
            "后天有没有考试" to AiAcademicIntent.ExamsOnDay, "1月5号考试几点" to AiAcademicIntent.ExamsOnDay,
            "今天下一场考试几点" to AiAcademicIntent.ExamsOnDay, "今晚有考试吗" to AiAcademicIntent.ExamsOnDay,
            "今天的课表和考试" to null, "今天怎么复习考试" to null,
            "帮我调课明天下午" to null, "给我加课" to null,
            "明天中午有课吗" to null, "2026-02-30有什么课" to AiAcademicIntent.InvalidDate
        )
        assertEquals(24,cases.size)
        for ((question,expected) in cases) {
            assertEquals(question,expected,routeAiAcademicQuestion(question,emptyList(),emptyList(),null)?.intent)
        }
    }

    @Test fun pendingAndInvalidExamRangesNeverEmitAConfirmedStartTime() {
        val s=snap().copy(exams=listOf(
            ExamItem("badEnd","部分无效考试","2027-01-02 08:30--25:00","A","正常考试"),
            ExamItem("reverse","反向时段考试","2027-01-03 18:00--10:00","B","正常考试"),
            ExamItem("pending","日期已定考试","2027-01-04","C","正常考试"),
            ExamItem("known","实际下一场考试","2027-01-05 10:10--11:50","D","正常考试")
        ))
        val next=checkNotNull(answerAiAcademicQuestion("下个考试几点开",s,null))
        assertTrue(next.text,next.text.contains("实际下一场考试"))
        assertFalse(next.text,next.text.contains("08:30"))
        assertTrue(next.text,next.text.contains("时间待定"))
        for(course in listOf("部分无效考试","反向时段考试","日期已定考试")) {
            val answer=checkNotNull(answerAiAcademicQuestion(course+"几点开",s,null))
            assertTrue(answer.text,answer.text.contains("时间待定"))
            assertFalse(answer.text,answer.text.contains("08:30") || answer.text.contains("18:00") || answer.text.contains("10:00"))
            val query=AiAssistantToolset.invoke("query_exams",buildJsonObject{put("course_keyword",course)},s)
            val row=Json.parseToJsonElement(query.jsonOutput).jsonObject["exams"]!!.jsonArray.single().jsonObject
            assertFalse(row.containsKey("startTime"))
            assertFalse(row.containsKey("endTime"))
        }
    }

    @Test fun todayDateOnlyExamIsUncertainNotConfirmedRemainingOrUnderway() {
        val s=snap().copy(exams=listOf(ExamItem("pending","时间待定考试","2026-12-30","待定考场","正常考试")))
        val query=AiAssistantToolset.invoke("query_exams",buildJsonObject{
            put("date","2026-12-30");put("upcoming_only",true)
        },s)
        val root=Json.parseToJsonElement(query.jsonOutput).jsonObject
        assertEquals("0",root["total"]!!.jsonPrimitive.content)
        assertEquals("1",root["unknownTimeCount"]!!.jsonPrimitive.content)
        val answer=checkNotNull(answerAiAcademicQuestion("今天还有考试吗",s,null))
        assertTrue(answer.text,answer.text.contains("时间待定"))
        assertFalse(answer.text,answer.text.contains("正在考试"))
    }
}
