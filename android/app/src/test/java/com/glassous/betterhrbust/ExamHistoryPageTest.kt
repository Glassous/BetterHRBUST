package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.parser.AcademicParsers
import org.junit.Assert.*
import org.junit.Test

class ExamHistoryPageTest {
    @Test fun publishedAllExamFixtureContainsTenOfThirtyOneRecords() {
        val html = checkNotNull(javaClass.classLoader?.getResourceAsStream("fixtures/0038-exam.all.html"))
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        val page = checkNotNull(AcademicParsers.parseExamPage(html))
        assertEquals(10, page.exams.size)
        assertEquals(AcademicParsers.ExamPagination(31, 1, 4), page.pagination)
    }

    private fun page(body: String, summary: String = "") =
        "<table class='datalist'><tr><th>课程号</th><th>课程名称</th><th>考试时间</th><th>考试地点</th><th>考试性质</th></tr>$body</table>$summary"

    @Test fun anUnscheduledExamIsARealRecordNotAnEmptyPage() {
        val result = AcademicParsers.parseExamPage(
            page("<tr><td>C01</td><td>Fixture</td><td></td><td></td><td>正常考试</td></tr>")
        )
        assertNotNull(result)
        assertEquals(1, result!!.exams.size)
        assertTrue(result.exams.single().time.isBlank())
        assertTrue(result.exams.single().location.isBlank())
    }

    @Test fun knownEmptyAndMalformedRecordsRemainDifferent() {
        assertNull(AcademicParsers.parseExamPage(page("<tr><td>C01</td><td>Fixture</td></tr>")))
        assertTrue(checkNotNull(AcademicParsers.parseExamPage(page("<tr><td colspan='5'>暂无考试记录</td></tr>"))).exams.isEmpty())
        assertNull(AcademicParsers.parseExamPage("<table><tr><th>楼栋</th><th>座位</th><th>状态</th><th>容量</th></tr><tr><td>A</td><td>1</td><td>开放</td><td>40</td></tr></table>"))
    }

    @Test fun contradictoryPaginationIsNotEvidenceOfCompleteness() {
        val result = checkNotNull(AcademicParsers.parseExamPage(page(
            "<tr><td>C01</td><td>Fixture</td><td></td><td></td><td>正常考试</td></tr>",
            "<div class='Summary'>共1条, 1 / 1页</div><div class='Summary'>共2条, 1 / 2页</div>"
        )))
        assertEquals(1, result.exams.size)
        assertNull(result.pagination)
    }
}
