package com.glassous.betterhrbust.feature.program

import com.glassous.betterhrbust.core.util.programPresentation
import com.glassous.betterhrbust.core.util.PlanCourseStatus
import com.glassous.betterhrbust.core.util.curriculumCreditSummary
import com.glassous.betterhrbust.core.model.*
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.util.GpaCalculator
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class ProgramPresentationTest {
    private fun course(code: String, name: String = "数学") =
        PlanCourseDetail(code, name, 4.0, 64, "必修")
    private fun group(id: String, name: String, vararg courses: PlanCourseDetail, known: Boolean? = true) =
        CurriculumGroup(id, name, "必修", 4.0, 1, courses = courses.toList(), requirementsKnown = known)
    private fun score(code: String, name: String = "数学", passed: Boolean = true,
                      pending: Boolean = false, group: String = "", credit: Double = 4.0) =
        ScoreItem("2026", "2", code, name, "1", group, if (passed) "90" else "55",
            credit, 64, "必修", "", "正常考试", "60", passed, pending)
    private val header = "<tr><th>课程号</th><th>课程名</th><th>考核方式</th><th>学分</th><th>学时</th><th>课程类别</th><th>课组</th><th>课组要求</th></tr>"
    private fun row(code: String, name: String, group: String) =
        "<tr><td>$code</td><td>$name</td><td>考试</td><td>4</td><td>64</td><td>学位课</td><td>$group</td><td>必修</td></tr>"
    private fun table(rows: String) = "<table id='output_ctx'>$header$rows</table>"

    @Test fun tableOnlyKeepsEveryRealGroupAndDoesNotInventRequirements() {
        val plan = AcademicParsers.parseCurriculumPlan(
            "<p>方案总学分：160</p>"+table(row("A","高数","通识")+row("B","数据库","专业")+row("C","离散","通识"))
        )
        assertEquals(listOf("通识","专业"),plan.groups.map { it.name })
        assertEquals(listOf("A","C"),plan.groups[0].courses.map { it.code })
        assertEquals("B",plan.groups[1].courses.single().code)
        assertTrue(plan.groups.all { it.requirementsKnown == false })
        assertEquals(160.0,plan.totalRequiredCredits!!,0.0)
    }

    @Test fun missingDropdownGroupAndUnlabelledRowAreNotPutInFirstGroup() {
        val plan=AcademicParsers.parseCurriculumPlan(
            "<select id='syt12'><option value='G1'>通识 选课属性：必修 学分要求=4 门数要求=1</option></select>"+
                table(row("A","高数","通识")+row("B","数据库","专业")+row("C","实验",""))
        )
        assertEquals(listOf("通识","专业","未归类课程"),plan.groups.map { it.name })
        assertEquals(true,plan.groups.first().requirementsKnown)
        assertEquals("C",plan.groups.last().courses.single().code)
        assertEquals(false,plan.groups.last().requirementsKnown)
    }

    @Test fun oldPlanCacheDecodesWithoutRequirementMetadataAndNewFlagRoundTrips() {
        val legacy=Json.decodeFromString<CurriculumGroup>(
            """{"id":"A","name":"通识","property":"必修","requiredCredits":4.0,"requiredCourses":1}"""
        )
        assertNull(legacy.requirementsKnown)
        assertEquals(4.0,programPresentation(CurriculumPlanResult(listOf(legacy)),null).groups.single().requiredCredits!!,0.0)
        val parsed=legacy.copy(requirementsKnown=false,requiredCredits=0.0,requiredCourses=0)
        assertEquals(parsed,Json.decodeFromString<CurriculumGroup>(Json.encodeToString(parsed)))
    }

    @Test fun matchingGroupIdsWinEvenWithIdenticalDisplayNames() {
        val plan=AcademicParsers.parseCurriculumPlan(
            """<select id='syt12'><option value='G1'>实验 选课属性：必修 学分要求=4 门数要求=1</option><option value='G2'>实验 选课属性：必修 学分要求=4 门数要求=1</option></select>"""+
                table(row("A","实验一","<a href='x?sgid=G1'>实验</a>")+row("B","实验二","<a href='x?sgid=G2'>实验</a>"))
        )
        val page=programPresentation(plan,ScoreResult(listOf(score("B","实验二"))))
        assertEquals(listOf("G1","G2"),page.groups.map { it.group.id })
        assertEquals(listOf(0.0,4.0),page.groups.map { it.earnedCredits })
        assertEquals(4.0,page.earnedCredits!!,0.0)
    }

    @Test fun scoreMissingIsNotZeroOrFailed() {
        val page=programPresentation(CurriculumPlanResult(listOf(group("G","通识",course("A"))),160.0),null)
        assertNull(page.earnedCredits)
        assertEquals(160.0,page.requiredCredits!!,0.0)
        assertNull(page.completionPercent)
        val g=page.groups.single()
        assertEquals("成绩待同步",g.status)
        assertNull(g.fraction)
        assertEquals(PlanCourseStatus.UNKNOWN,g.courseStatuses.values.single())
    }

    @Test fun successfulEmptyScoreCacheIsAnActualZeroNotUnknown() {
        val page=programPresentation(CurriculumPlanResult(listOf(group("G","通识",course("A"))),160.0),ScoreResult())
        assertEquals(0.0,page.earnedCredits!!,0.0)
        assertEquals(0,page.completionPercent)
        assertEquals(0f,page.groups.single().fraction!!,0f)
        assertEquals(PlanCourseStatus.UNRECORDED,page.groups.single().courseStatuses.values.single())
    }

    @Test fun compactDashboardSummarySharesMissingAndKnownCreditStatesWithProgram() {
        val plan=CurriculumPlanResult(listOf(group("G","通识",course("A"))),160.0)
        for(scores in listOf(null,ScoreResult(),ScoreResult(listOf(score("A"))))) {
            val full=programPresentation(plan,scores)
            val compact=curriculumCreditSummary(plan,scores)
            assertEquals(full.earnedCredits,compact.earnedCredits)
            assertEquals(full.requiredCredits,compact.requiredCredits)
            assertEquals(full.completionPercent,compact.completionPercent)
        }
        assertNull(curriculumCreditSummary(null,ScoreResult()).completionPercent)
    }

    @Test fun scoreOnlyCanShowEarnedButNotInventGraduationRequirement() {
        val page=programPresentation(null,ScoreResult(listOf(score("A"))))
        assertEquals(4.0,page.earnedCredits!!,0.0)
        assertNull(page.requiredCredits)
        assertNull(page.completionPercent)
        assertTrue(page.groups.isEmpty())
        assertEquals(4.0,page.extraCategories.sumOf { it.earned },0.0)
    }

    @Test fun partialPlanWithUnknownGroupCannotClaimFullRequirement() {
        val partial=group("B","专业",course("B"),known=false).copy(requiredCredits=0.0,requiredCourses=0)
        val page=programPresentation(CurriculumPlanResult(listOf(group("A","通识",course("A")),partial)),ScoreResult(listOf(score("A"))))
        assertNull(page.requiredCredits)
        assertNull(page.completionPercent)
        val unknown=page.groups.last()
        assertEquals("要求待同步",unknown.status)
        assertNull(unknown.requiredCredits)
        assertNull(unknown.requiredCourses)
        assertNull(unknown.fraction)
    }

    @Test fun explicitlyZeroRequirementIsDifferentFromLegacyUnknown() {
        val explicit=group("A","通识",course("A")).copy(requiredCredits=0.0,requiredCourses=0)
        val legacy=explicit.copy(id="B",name="专业",requirementsKnown=null)
        val page=programPresentation(CurriculumPlanResult(listOf(explicit,legacy)),ScoreResult())
        assertEquals(0.0,page.groups[0].requiredCredits!!,0.0)
        assertEquals("不设最低学分",page.groups[0].status)
        assertNull(page.groups[1].requiredCredits)
        assertEquals("要求待同步",page.groups[1].status)
    }

    @Test fun sameNameDifferentKnownIdDoesNotQualifyAnotherCourse() {
        val a=group("A","通识",course("OLD"))
        val page=programPresentation(CurriculumPlanResult(listOf(a),160.0),ScoreResult(listOf(score("NEW"))))
        assertEquals(4.0,page.earnedCredits!!,0.0)
        assertEquals(0.0,page.groups.single().earnedCredits!!,0.0)
        assertEquals(PlanCourseStatus.UNRECORDED,page.groups.single().courseStatuses.values.single())
        assertEquals(4.0,page.extraCategories.single().earned,0.0)
    }

    @Test fun exactCourseCodeWinsOverEarlierFuzzyGroupAndSameName() {
        val a=group("A","专业基础一",course("OLD"))
        val b=group("B","专业基础二",course("NEW"))
        val page=programPresentation(CurriculumPlanResult(listOf(a,b)),ScoreResult(listOf(score("NEW",group="专业基础"))))
        assertEquals(listOf(0.0,4.0),page.groups.map { it.earnedCredits })
        assertEquals("学分达标",page.groups[1].status)
        assertEquals(PlanCourseStatus.PASSED,page.groups[1].courseStatuses.values.single())
    }

    @Test fun ambiguousMissingCodeCannotCountAgainstTwoSameNamedGroups() {
        val a=group("A","通识",course("A"))
        val b=group("B","专业",course("B"))
        val page=programPresentation(CurriculumPlanResult(listOf(a,b)),ScoreResult(listOf(score(""))))
        assertEquals(listOf(0.0,0.0),page.groups.map { it.earnedCredits })
        assertTrue(page.groups.all { it.courseStatuses.values.single()==PlanCourseStatus.AMBIGUOUS })
        assertEquals(4.0,page.extraCategories.single().earned,0.0)
        val single=programPresentation(CurriculumPlanResult(listOf(a)),ScoreResult(listOf(score(""))))
        assertEquals(4.0,single.groups.single().earnedCredits!!,0.0)
        assertEquals(PlanCourseStatus.PASSED,single.groups.single().courseStatuses.values.single())
    }

    @Test fun duplicateBlankCodesAcrossGroupsCannotBothBePassed() {
        val a=group("A","通识",course(""))
        val b=group("B","专业",course(""))
        val noGroup=programPresentation(CurriculumPlanResult(listOf(a,b)),ScoreResult(listOf(score(""))))
        assertTrue(noGroup.groups.all { it.courseStatuses.values.single()==PlanCourseStatus.AMBIGUOUS })
        assertEquals(listOf(0.0,0.0),noGroup.groups.map { it.earnedCredits })
        val sourced=programPresentation(CurriculumPlanResult(listOf(a,b)),ScoreResult(listOf(score("",group="专业"))))
        assertEquals(listOf(0.0,4.0),sourced.groups.map { it.earnedCredits })
        assertEquals(PlanCourseStatus.AMBIGUOUS,sourced.groups[0].courseStatuses.values.single())
        assertEquals(PlanCourseStatus.PASSED,sourced.groups[1].courseStatuses.values.single())
    }

    @Test fun pendingAndFailedAttemptsAreSeparateAndCompletedPassIsPreserved() {
        val a=group("A","通识",course("A"))
        val pending=score("A",pending=true)
        val failed=score("A",passed=false)
        for((records,status) in listOf(listOf(pending) to PlanCourseStatus.PENDING,listOf(failed) to PlanCourseStatus.FAILED)) {
            val page=programPresentation(CurriculumPlanResult(listOf(a)),ScoreResult(records))
            assertEquals(0.0,page.earnedCredits!!,0.0)
            assertEquals(status,page.groups.single().courseStatuses.values.single())
        }
        val passed=score("A")
        val page=programPresentation(CurriculumPlanResult(listOf(a)),ScoreResult(listOf(pending,failed,passed)))
        assertEquals(4.0,page.earnedCredits!!,0.0)
        assertEquals(PlanCourseStatus.PASSED,page.groups.single().courseStatuses.values.single())
    }

    @Test fun existingProfessionalElectivePolicyIsNotChanged() {
        val g=CurriculumGroup("X","专业限选","限选",10.0,8,requirementsKnown=true)
        val page=programPresentation(CurriculumPlanResult(listOf(g)),ScoreResult())
        assertEquals(4,page.groups.single().requiredCourses)
        assertEquals(10.0,page.requiredCredits!!,0.0)
        assertEquals(4,GpaCalculator.planGroupRequiredCourses(g))
    }
}
