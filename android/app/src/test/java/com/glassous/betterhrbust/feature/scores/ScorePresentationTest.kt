package com.glassous.betterhrbust.feature.scores

import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.util.GpaCalculator
import org.junit.Assert.*
import org.junit.Test

class ScorePresentationTest {
    private fun item(id: String, score: String = "90", passed: Boolean = true, pending: Boolean = false,
        prop: String = "必修", year: String = "2027", term: String = "春") =
        ScoreItem(year,term,id,"测试课程 $id","1","",score,3.0,48,prop,"","正常考试",
            if (passed) "及格" else "不及格",passed,pending)

    @Test fun pendingNeverBecomesFailDespitePassedFalseOrFalseMarker() {
        val x = item("X","缓考",false,true)
        // Previous list/detail/filter all tested !item.passed and called this failed.
        assertTrue(!x.passed)
        assertEquals(ScorePhase.PENDING,ScorePresentation.phase(x))
        assertEquals("待确定",ScorePresentation.detailStatus(x))
        assertEquals("缓考",ScorePresentation.displayScore(x))
        assertEquals("—",ScorePresentation.displayScore(x.copy(score="")))
    }

    @Test fun passFiltersSeparateThreeActualStatesAndPreserveProperty() {
        val rows=listOf(item("A"),item("B","58",false),item("C","",false,true),
            item("D","良好",true,false,"公选"),item("E","及格",true,false,"专业选修"))
        fun filtered(pass:String, prop:String="全部", q:String="") =
            ScorePresentation.filter(rows,q,"2027 春",prop,pass).map { it.courseId }
        assertEquals(listOf("B"),filtered("未通过"))
        assertEquals(listOf("C"),filtered("待确定"))
        assertEquals(listOf("A","D","E"),filtered("仅及格"))
        assertEquals(listOf("D"),filtered("全部","任选"))
        assertEquals(listOf("E"),filtered("全部","限选"))
        assertEquals(listOf("A"),filtered("仅及格","必修"," a "))
        assertEquals(emptyList<String>(),ScorePresentation.filter(rows,"","2026 秋","全部","全部").map{it.courseId})
    }

    @Test fun zeroGpaFromMissingDenominatorIsNotRealZeroGrade() {
        val pending=item("U","",false,true)
        val raw=GpaCalculator.buildStats(listOf(pending))
        assertEquals(0.0,raw.gpa,0.0)
        val unknown=ScorePresentation.overview(listOf(pending),raw)
        assertEquals("—",unknown.gpa)
        assertEquals("—",unknown.average)
        assertEquals("—",unknown.failed)
        assertEquals(1,unknown.pendingCount)
        assertNull(unknown.degreeQualified)
        assertNull(unknown.recommendQualified)
        assertNull(unknown.riskClear)
        val fail=item("F","55",false)
        val actual=ScorePresentation.overview(listOf(fail),GpaCalculator.buildStats(listOf(fail)))
        assertEquals("0.00",actual.gpa)
        assertEquals("55.0",actual.average)
        assertEquals("1",actual.failed)
        assertEquals(false,actual.recommendQualified)
    }

    @Test fun validButOnlyElectiveRecordsDoNotFabricateRequiredStats() {
        val x=item("D","90",true,false,"任选")
        val overview=ScorePresentation.overview(listOf(x),GpaCalculator.buildStats(listOf(x)))
        assertEquals("—",overview.gpa)
        assertEquals("—",overview.credits)
        assertNull(overview.recommendQualified)
    }

    @Test fun pendingDoesNotClaimRecommendEligibilityYetKnownFailureDoes() {
        val rows=listOf(item("A"),item("U","",false,true))
        val waiting=ScorePresentation.overview(rows,GpaCalculator.buildStats(rows))
        assertEquals("4.00",waiting.gpa)
        assertEquals("0",waiting.failed)
        assertEquals("3/6",waiting.credits)
        assertNull(waiting.recommendQualified)
        val failed=rows+item("F","50",false)
        assertEquals(false,ScorePresentation.overview(failed,GpaCalculator.buildStats(failed)).recommendQualified)
        val passed=listOf(item("A"),item("B","85"))
        assertEquals(true,ScorePresentation.overview(passed,GpaCalculator.buildStats(passed)).recommendQualified)
    }

    @Test fun actualDedupeKeyConsistentWithTrimmedCourseIds() {
        val rows=listOf(item(" A ","50",false),item("A","96",true))
        val deduped=GpaCalculator.dedupeScores(rows)
        assertEquals(1,deduped.size)
        assertEquals("A",ScorePresentation.key(deduped.single().item))
        assertEquals(2,deduped.single().recordCount)
        assertEquals("96",ScorePresentation.displayScore(deduped.single().item))
    }

    @Test fun cacheAndFilteringEmptyStatesRemainDistinct() {
        fun label(a:Boolean,b:Boolean,c:Boolean,d:Boolean,e:Boolean)=ScorePresentation.emptyTitle(a,b,c,d,e)
        assertEquals("登录后同步成绩",label(false,false,false,false,false))
        assertEquals("正在同步成绩",label(true,false,true,true,false))
        assertEquals("尚无本机成绩",label(true,false,true,false,false))
        assertEquals("正在读取成绩",label(true,false,false,false,false))
        assertEquals("没有符合条件的课程",label(true,true,false,false,true))
        assertEquals("本机暂无成绩记录",label(true,true,true,false,false))
        assertEquals("暂无成绩记录",label(true,true,false,false,false))
    }

    @Test fun realContainerWidthAndFontDetermineLayout() {
        assertTrue(ScorePresentation.stackCard(240f,1f))
        assertFalse(ScorePresentation.stackCard(300f,1f))
        assertTrue(ScorePresentation.stackCard(400f,1.3f))
        assertEquals(4,ScorePresentation.statColumns(720f,1f))
        assertEquals(2,ScorePresentation.statColumns(400f,1f))
        assertEquals(1,ScorePresentation.statColumns(220f,1.5f))
        assertEquals(2,ScorePresentation.statColumns(256f,1.5f))
        assertEquals(2,ScorePresentation.statColumns(288f,1.5f))
    }

    @Test fun noDataOverviewIsNotFakeZeroNorFailure() {
        val overview=ScorePresentation.overview(emptyList(),null)
        assertEquals(listOf("—","—","—","—"),listOf(overview.gpa,overview.average,overview.credits,overview.failed))
        assertNull(overview.riskClear)
        assertNull(overview.recommendQualified)
        assertNull(overview.degreeQualified)
    }

    @Test fun sortDescendingPlacesNewestSemesterFirst() {
        val rows = listOf(
            item("B", year = "2024", term = "秋"),
            item("C", year = "2025", term = "春"),
            item("A", year = "2025", term = "春"),
            item("D", year = "2026", term = "春")
        )
        assertEquals(
            listOf("D", "A", "C", "B"),
            ScorePresentation.sortDescending(rows).map { it.courseId }
        )
    }
}
