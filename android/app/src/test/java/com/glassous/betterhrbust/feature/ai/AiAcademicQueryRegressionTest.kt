package com.glassous.betterhrbust.feature.ai

import com.glassous.betterhrbust.core.model.CurrentCourseItem
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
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

class AiAcademicQueryRegressionTest {
    private val quality = "软件质量保证与测试技术"
    private val architecture = "软件体系结构与设计模式"
    private val python = "Python程序设计（双语）"
    private val courseNames = listOf(quality, architecture, python)
    private val examContext = AiAcademicContext(AiAcademicIntent.ExamCourse, quality)
    private fun snapshot(now: String = "2026-12-30T14:00:00", qualityAssessment: String = "平时20%+期末60%+实验20%") = AcademicAssistantSnapshot(
        studentId = "fixture-student", username = "fixture-student", today = LocalDateTime.parse(now).toLocalDate(),
        currentWeek = 18, maxTeachingWeeks = 20, semesterName = "2026 秋", firstMonday = LocalDate.of(2026, 8, 31),
        lastSyncText = "2026-12-28 19:00", sendMaskedProfile = false, timetable = null,
        overrides = TimetableOverridesPayload(), scores = null,
        // Deliberately shuffled and stale countdown/flags, as an old cache can be.
        exams = listOf(
            ExamItem("a", architecture, "2027-01-05 10:10–11:50", "测试考场 G", "正常考试", 8, true),
            ExamItem("p", python, "2026-12-28 18:00--19:40", "测试考场 E", "正常考试", 0, true),
            ExamItem("q", quality, "2026-12-30 15:30--17:10", "测试考场 H", "正常考试", 2, false)
        ), curriculum = null, currentCourses = listOf(
            CurrentCourseItem("q", "01", quality, "测试教师", 2.0, "必修", qualityAssessment, "考试", ""),
            CurrentCourseItem("a", "01", architecture, "测试教师", 2.0, "必修", "考试", "", ""),
            CurrentCourseItem("p", "01", python, "测试教师", 2.0, "必修", "考试", "", "")
        ), profile = null, notices = emptyList(), campusNow = LocalDateTime.parse(now)
    )

    @Test fun realThreeTurnRegressionUsesCampusTimeAndCorrectAssessmentTool() {
        val snap = snapshot()
        val next = checkNotNull(answerAiAcademicQuestion("下个考试几点开", snap, null))
        assertEquals("query_exams", next.toolName)
        assertTrue(next.text, next.text.contains(quality))
        assertTrue(next.text, next.text.contains("今天（2026-12-30）"))
        assertTrue(next.text, next.text.contains("15:30 开考"))
        assertFalse(next.text.contains("12-28"))
        val course = checkNotNull(answerAiAcademicQuestion("软件质量几点开", snap, next.context))
        assertEquals(quality, course.context.courseName)
        assertTrue(course.text.contains("今天（2026-12-30）"))
        assertFalse(course.text.contains("2 天"))
        val assessment = checkNotNull(answerAiAcademicQuestion("成绩分成", snap, course.context))
        assertEquals("query_my_courses", assessment.toolName)
        assertTrue(assessment.text, assessment.text.contains("平时20%+期末60%+实验20%"))
    }

    @Test fun endedExamIsExcludedAtExactEndAndOngoingExamIsNotTheNextStart() {
        for (time in listOf("2026-12-30T15:30:00", "2026-12-30T17:10:00", "2026-12-30T23:59:59")) {
            val snap = snapshot(time)
            val next = checkNotNull(answerAiAcademicQuestion("下个考试几点", snap, null))
            assertTrue("$time ${next.text}", next.text.contains(architecture))
        }
        val ongoing = checkNotNull(answerAiAcademicQuestion("软件质量考试几点开", snapshot("2026-12-30T16:00:00"), null))
        assertTrue(ongoing.text.contains("正在考试"))
        val ended = checkNotNull(answerAiAcademicQuestion("软件质量考试几点开", snapshot("2026-12-30T17:10:00"), null))
        assertTrue(ended.text.contains("已结束"))
    }

    @Test fun actualToolSortsAndRecomputesDatesInsteadOfUsingStaleRawFlags() {
        val res = AiAssistantToolset.invoke("query_exams", buildJsonObject { put("upcoming_only", true) }, snapshot())
        val root = Json.parseToJsonElement(res.jsonOutput).jsonObject
        val rows = root["exams"]!!.jsonArray.map { it.jsonObject }
        assertEquals(2, rows.size)
        assertEquals(quality, rows[0]["courseName"]!!.jsonPrimitive.content)
        assertEquals("0", rows[0]["daysFromToday"]!!.jsonPrimitive.content)
        assertEquals("2026-12-30T14:00", root["campusNow"]!!.jsonPrimitive.content)
        assertEquals("15:30", rows[0]["startTime"]!!.jsonPrimitive.content)
    }

    @Test fun onlyRecordedAssessmentIsReturnedNeverFabricatedPercentages() {
        val unknown = checkNotNull(answerAiAcademicQuestion("软件质量成绩构成", snapshot(qualityAssessment = "考试"), null))
        assertTrue(unknown.text.contains("没有给出"))
        assertFalse(unknown.text.contains("20%"))
        val res = AiAssistantToolset.invoke("query_my_courses", buildJsonObject {
            put("keyword", quality); put("assessment_only", true)
        }, snapshot())
        assertTrue(res.jsonOutput.contains("平时20%"))
        assertFalse(res.jsonOutput.contains("teacher"))
        assertFalse(res.jsonOutput.contains("pastCourses"))
    }

    @Test fun missingExamsOrCoursesDoNotInventData() {
        val missing = snapshot().copy(exams = null, currentCourses = null)
        assertTrue(checkNotNull(answerAiAcademicQuestion("下个考试几点开", missing, null)).text.contains("考试缓存"))
        val noCourse = checkNotNull(answerAiAcademicQuestion("成绩分成", missing, null))
        assertTrue(noCourse.text.contains("在修课程缓存"))
    }

    @Test fun bareCourseNameAfterClarificationGoesToTheRequestedLocalTool() {
        val snap = snapshot()
        val question = checkNotNull(answerAiAcademicQuestion("成绩分成", snap, null))
        assertEquals(AiAcademicIntent.ClarifyAssessment, question.context.intent)
        val named = checkNotNull(answerAiAcademicQuestion("软件质量", snap, question.context))
        assertEquals("query_my_courses", named.toolName)
        assertTrue(named.text.contains("平时20%"))
        assertNull(answerAiAcademicQuestion("怎么写算法", snap, question.context))
    }

    @Test fun fortyParaphrasesAndAmbiguitiesUseConservativeRouting() {
        data class Case(val text: String, val expected: AiAcademicIntent?, val context: AiAcademicContext? = null)
        val cases = listOf(
            Case("下个考试几点开", AiAcademicIntent.NextExam), Case("下一场考试什么时候", AiAcademicIntent.NextExam),
            Case("下一个考试是几点", AiAcademicIntent.NextExam), Case("下一门考试哪天", AiAcademicIntent.NextExam),
            Case("最早的考试是哪一门", AiAcademicIntent.NextExam), Case("下次考什么", AiAcademicIntent.NextExam),
            Case("最近一场考试几点", AiAcademicIntent.NextExam), Case("考试还有哪些", AiAcademicIntent.UpcomingExams),
            Case("近期考试安排", AiAcademicIntent.UpcomingExams), Case("还有几场考试", AiAcademicIntent.UpcomingExams),
            Case("我的考试日程", AiAcademicIntent.UpcomingExams), Case("还剩几门考试", AiAcademicIntent.UpcomingExams),
            Case("软件质量保证与测试技术考试时间", AiAcademicIntent.ExamCourse),
            Case("软件质量考试几点开", AiAcademicIntent.ExamCourse),
            Case("软件质量几点开", AiAcademicIntent.ExamCourse, examContext),
            Case("软件质量在哪考", AiAcademicIntent.ExamCourse),
            Case("软件体系结构考试什么时候", AiAcademicIntent.ExamCourse),
            Case("Python考试几点", AiAcademicIntent.ExamCourse),
            Case("几号开", AiAcademicIntent.ExamCourse, examContext),
            Case("几点结束", AiAcademicIntent.ExamCourse, examContext),
            Case("成绩分成", AiAcademicIntent.Assessment, examContext),
            Case("成绩构成", AiAcademicIntent.Assessment, examContext),
            Case("软件质量成绩构成", AiAcademicIntent.Assessment),
            Case("软件质量考核方式", AiAcademicIntent.Assessment),
            Case("软件质量考核权重", AiAcademicIntent.Assessment),
            Case("软件质量平时分占多少", AiAcademicIntent.Assessment),
            Case("软件质量期末占多少", AiAcademicIntent.Assessment),
            Case("软件质量实验占比", AiAcademicIntent.Assessment),
            Case("软件体系结构与设计模式总评怎么算", AiAcademicIntent.Assessment),
            Case("Python成绩比例", AiAcademicIntent.Assessment),
            Case("成绩分成", AiAcademicIntent.ClarifyAssessment),
            Case("高等数学成绩构成", AiAcademicIntent.ClarifyAssessment, examContext),
            Case("软件质量几点开", null), Case("GPA多少", null),
            Case("我的成绩单", null), Case("软件质量考了多少分", null),
            Case("考试怎么复习", null), Case("软件质量考试范围", null),
            Case("帮我准备一下 Python 考试", null), Case("给我出道模拟考试题", null)
        )
        assertEquals(40, cases.size)
        for (case in cases) assertEquals(case.text, case.expected,
            routeAiAcademicQuestion(case.text, courseNames, courseNames, case.context)?.intent)
    }
}
