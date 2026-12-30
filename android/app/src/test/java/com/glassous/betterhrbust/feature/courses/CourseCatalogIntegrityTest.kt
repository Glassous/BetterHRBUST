package com.glassous.betterhrbust.feature.courses

import com.glassous.betterhrbust.core.model.CurrentCourseItem
import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.util.MyCourseCatalog
import com.glassous.betterhrbust.core.util.MyCourseFilter
import org.junit.Assert.*
import org.junit.Test

class CourseCatalogIntegrityTest {
    private fun current(id:String="C01",seq:String="1",name:String="计算机基础",teacher:String="王老师",
        credit:Double=3.0,prop:String="必修",place:String="星期二 D301")=
        CurrentCourseItem(id,seq,name,teacher,credit,prop,"集中","正常考试",place)
    private fun score(id:String="C01",name:String="计算机基础",year:String="2026",term:String="秋",
        grade:String="88",passed:Boolean=true,pending:Boolean=false,seq:String="1",prop:String="必修")=
        ScoreItem(year,term,id,name,seq,"专业课",grade,3.0,48,prop,"","正常考试",
            if(passed)"及格" else "不及格",passed,pending)

    @Test fun realHtmlTableRowsWithSameCourseIdButDistinctOfferingSurvive() {
        fun row(seq:String,teacher:String,place:String)="""
          <tr class="infolist_common"><td>C01</td><td>$seq</td><td>数据库系统实验</td>
          <td>$teacher</td><td>3.0</td><td>必修</td><td>集中</td><td>正常考试</td><td></td><td>$place</td></tr>
        """.trimIndent()
        val html="""<html><body><a href="currcourse.jsdo?studentid=1234&year=46">课表</a>
          <select name="term"><option selected value="2">秋</option></select><table class="infolist_tab">
          ${row("01","王老师","星期二 D301")}
          ${row("02","陈老师","星期四 实验楼305")}
          ${row("02","陈老师","星期四 实验楼305")}
          </table></body></html>"""
        val parsed=AcademicParsers.parseStudentContext(html)
        assertEquals(3,parsed.courses.size)
        // Old seen(courseId) retained only row one; duplicate records should
        // dedupe, but the second instructor's real class cannot disappear.
        val catalog=MyCourseCatalog.build(parsed.courses,emptyList())
        assertEquals(1,catalog.size)
        assertEquals(listOf("01","02"),catalog.single().offerings.map{it.courseSeq})
        assertEquals(listOf("王老师","陈老师"),catalog.single().offerings.map{it.teacher})
        assertEquals(1,MyCourseCatalog.filter(catalog,"陈老师 实验楼305",MyCourseFilter.ALL).size)
        assertEquals(1,MyCourseCatalog.filter(catalog,"02 陈老师",MyCourseFilter.CURRENT).size)
    }

    @Test fun sameSequenceDifferentTeacherOrTimeIsNotAnExactDuplicate() {
        val a=current()
        val b=a.copy(teacher="刘老师",timeAndPlace="星期五 E002")
        val c=a.copy(timeAndPlace="星期三 H302")
        val result=MyCourseCatalog.build(listOf(a,b,c,a.copy(teacher=" 王老师 ")),emptyList()).single()
        assertEquals(3,result.offerings.size)
        assertTrue(result.teacher.contains("刘老师"))
        assertTrue(result.timeAndPlace.contains("H302"))
        assertEquals(1,MyCourseCatalog.filter(listOf(result),"H302",MyCourseFilter.ALL).size)
    }

    @Test fun currentRetakeKeepsOriginalAttemptsWithoutClaimingCurrentPassed() {
        val catalog=MyCourseCatalog.build(listOf(current(seq="5")),
            listOf(score(year="2024",term="秋",grade="55",passed=false),
                score(year="2025",term="春",grade="88")))
        val item=catalog.single()
        assertTrue(item.isCurrent)
        assertNull(item.passed)
        assertEquals("",item.latestScore)
        assertEquals(listOf("88","55"),item.attempts.map{it.score})
        assertEquals("本学期",CourseCatalogPresentation.status(item))
        assertEquals("5",item.offerings.single().courseSeq)
    }

    @Test fun historicalBestSummaryPreservedButAllDistinctAttemptsAccessible() {
        val earlier=score(year="2024",term="秋",grade="95")
        val newer=score(year="2026",term="春",grade="82")
        val result=MyCourseCatalog.build(emptyList(),listOf(earlier,newer,newer)).single()
        assertEquals("95",result.latestScore)
        assertEquals(listOf("82","95"),result.attempts.map{it.score})
        assertEquals("2024 秋",result.semester)
        assertEquals("已通过",CourseCatalogPresentation.status(result))
    }

    @Test fun unknownCurrentNatureIsNotInventedAsRequiredAndElectiveMatchesPolicy() {
        val unknown=current("U",prop="")
        val historical=score("U",prop="必修")
        val rows=MyCourseCatalog.build(listOf(unknown,current("E",prop="通识"),current("L",prop="专业选修")),listOf(historical))
        assertEquals("",rows.first{it.id=="U"}.property)
        assertTrue(MyCourseCatalog.filter(rows,"",MyCourseFilter.REQUIRED).isEmpty())
        assertEquals(setOf("E","L"),MyCourseCatalog.filter(rows,"",MyCourseFilter.ELECTIVE).map{it.id}.toSet())
    }

    @Test fun fallbackIdentityAndNameWhitespaceDoNotCreateDuplicateCatalogueEntries() {
        val current=current(id="",name="  软件工程基础  ")
        val history=score(id="",name="软件工程基础")
        val item=MyCourseCatalog.build(listOf(current),listOf(history)).single()
        assertEquals("软件工程基础",MyCourseCatalog.key(item))
        assertEquals("软件工程基础",MyCourseCatalog.displayName(item))
        assertEquals(1,item.attempts.size)
        assertEquals("C09",MyCourseCatalog.displayName(MyCourseCatalog.build(listOf(current("C09",name="")),emptyList()).single()))
    }

    @Test fun conflictingCreditsAreNotSummedOrSilentlyPromotedToCurrentFact() {
        val item=MyCourseCatalog.build(listOf(current(credit=2.0),current(seq="2",credit=3.0)),emptyList()).single()
        assertEquals(listOf(2.0,3.0),item.offerings.map{it.credit})
        assertEquals("学分详见课次",CourseCatalogPresentation.groupCredit(item))
        val incomplete=MyCourseCatalog.build(listOf(current(credit=0.0)),listOf(score())).single()
        assertEquals("历史参考 3 学分",CourseCatalogPresentation.groupCredit(incomplete))
    }

    @Test fun pendingHistoricalStatusIsNotFalseFailure() {
        val item=MyCourseCatalog.build(emptyList(),listOf(score(grade="缓考",passed=false,pending=true))).single()
        assertEquals("待确定",CourseCatalogPresentation.status(item))
    }

    @Test fun countAndEmptyStateRespectActualPartialSources() {
        val partial=CourseCatalogAvailability(true,false,true,"课程连接失败","",false)
        assertEquals("—",partial.countLabel(0,MyCourseFilter.CURRENT))
        assertEquals("本学期课程尚未同步",partial.emptyTitle(MyCourseFilter.CURRENT,true,false))
        assertEquals(listOf("本学期课程尚未同步"),partial.notices())
        val cache=CourseCatalogAvailability(true,true,true,"刷新失败","",false)
        assertEquals("本机暂无本学期课程",cache.emptyTitle(MyCourseFilter.CURRENT,true,false))
        assertEquals(listOf("本学期课程显示本机记录"),cache.notices())
        val loaded=CourseCatalogAvailability(true,true,true,"","",false)
        assertEquals("暂无课程记录",loaded.emptyTitle(MyCourseFilter.ALL,false,false))
        assertEquals("没有符合条件的课程",loaded.emptyTitle(MyCourseFilter.ALL,true,true))
        val loading=CourseCatalogAvailability(true,false,false,"","",true)
        assertEquals("正在同步课程名录",loading.emptyTitle(MyCourseFilter.ALL,false,false))
        val readingPartialEmpty=CourseCatalogAvailability(true,true,false,"","",false)
        assertTrue(readingPartialEmpty.reading)
        assertEquals("正在读取课程名录",readingPartialEmpty.emptyTitle(MyCourseFilter.ALL,false,false))
    }
}
