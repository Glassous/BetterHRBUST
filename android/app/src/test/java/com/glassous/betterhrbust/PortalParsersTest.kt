package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.model.PortalBlock
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.parser.PortalParsers
import com.glassous.betterhrbust.data.repository.EvaluationRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 门户解析与教务新增查询的解析测试。
 *
 * 覆盖 web 端 `services/portal/parser.js` 与 `test-portal-parser.mjs` 的关键语义：
 * 列表日期过滤、外链识别、分页、搜索行、详情装饰剥离、附件提取、正文块级结构、
 * 单篇栏目正文、等级考试表格，以及课程库表头漂移与评教结果链接。
 */
class PortalParsersTest {

    private val listHtml = """
        <html><body>
        <ul>
          <li><a href="/homepage/infoSingleArticle.do?articleId=1001&columnId=354">关于开展2026年春季选课的通知</a>
              <span>2026-11-30</span></li>
          <li><a href="https://news.hrbust.edu.cn/info/1002/12345.htm">校级新闻网报道教学改革</a>
              <span>2026-11-29</span></li>
          <li><a href="/homepage/infoSingleArticle.do?articleId=1003&columnId=354">没有日期的条目应被丢弃</a></li>
          <li><a href="/homepage/index.do">导航链接不应成为条目</a><span>2026-11-28</span></li>
        </ul>
        <div>共 <b>12</b> 条记录 当前第 <b>1</b> / <b>3</b> 页</div>
        <img src="/homepage/images/forward(on).gif">
        </body></html>
    """.trimIndent()

    @Test
    fun listKeepsArticleAndNewsAndDropsRowsWithoutDate() {
        val result = PortalParsers.parseList(listHtml)
        assertEquals(2, result.items.size)

        val first = result.items[0]
        assertEquals("1001", first.articleId)
        assertEquals("354", first.columnId)
        assertEquals("2026-11-30", first.date)
        assertFalse(first.external)
        assertTrue(first.href.startsWith("homepage/infoSingleArticle.do"))

        val second = result.items[1]
        assertTrue(second.external)
        assertTrue(second.href.startsWith("https://news.hrbust.edu.cn/"))

        assertEquals(12, result.pager?.total)
        assertEquals(3, result.pager?.pageCount)
        assertTrue(result.nextOn)
    }

    @Test
    fun searchReadsClassicLookRows() {
        val html = """
            <table>
              <tr class="classicLook1">
                <td><a href="/homepage/infoSingleArticle.do?articleId=2001&columnId=354">关于期末考试安排的通知</a></td>
                <td>教务公告</td><td>2026-11-28</td><td>88</td>
              </tr>
              <tr><td>无链接行</td></tr>
            </table>
        """.trimIndent()
        val items = PortalParsers.parseSearch(html)
        assertEquals(1, items.size)
        assertEquals("2001", items[0].articleId)
        assertEquals("教务公告", items[0].column)
        assertEquals("2026-11-28", items[0].date)
    }

    @Test
    fun articleStripsChromeAndBuildsBlocksAndAttachments() {
        val html = """
            <html><head><title>关于开展2026年春季选课的通知</title></head><body>
            <div id="thirdcontent">
              <div>您当前的位置：首页 &gt; 教务公告</div>
              <p>发布日期：2026-11-30</p>
              <p>浏览次数：128</p>
              <p>各学院：</p>
              <p><strong>一、选课时间</strong></p>
              <ul><li>第一轮：12月1日</li><li>第二轮：12月5日</li></ul>
              <table><tr><th>轮次</th><th>时间</th></tr><tr><td>第一轮</td><td>12月1日</td></tr></table>
              <p><img src="/homepage/downloadTheolFile.do?id=888" alt="选课流程"></p>
              <p><a href="/homepage/downloadTheolFile.do?id=999">附件1：选课手册.pdf</a></p>
              <script>alert('x')</script>
            </div>
            </body></html>
        """.trimIndent()

        val article = PortalParsers.parseArticle(html, sourceUrl = "homepage/infoSingleArticle.do?articleId=1001")
        assertEquals("关于开展2026年春季选课的通知", article.title)
        assertEquals("2026-11-30", article.date)
        assertEquals("128", article.views)
        assertTrue(article.blocks.isNotEmpty())

        // 面包屑与未知脚本都不应进入正文
        assertTrue(article.blocks.none { block ->
            block is PortalBlock.Paragraph && block.spans.any { it.text.contains("您当前的位置") }
        })
        assertTrue(article.blocks.none { block ->
            block is PortalBlock.Paragraph && block.spans.any { it.text.contains("alert") }
        })

        // 粗体行内片段保留
        assertTrue(article.blocks.any { block ->
            block is PortalBlock.Paragraph &&
                block.spans.any { it.bold && it.text.contains("选课时间") }
        })

        val list = article.blocks.filterIsInstance<PortalBlock.BulletList>().firstOrNull()
        assertNotNull(list)
        assertEquals(2, list!!.items.size)

        val table = article.blocks.filterIsInstance<PortalBlock.Table>().firstOrNull()
        assertNotNull(table)
        assertEquals(listOf("轮次", "时间"), table!!.header)
        assertEquals(1, table.rows.size)

        val image = article.blocks.filterIsInstance<PortalBlock.Image>().firstOrNull()
        assertNotNull(image)
        assertEquals("homepage/downloadTheolFile.do?id=888", image!!.src)
        assertEquals("选课流程", image.alt)

        assertEquals(1, article.attachments.size)
        assertTrue(article.attachments[0].name.contains("选课手册"))
        assertEquals("homepage/downloadTheolFile.do?id=999", article.attachments[0].href)
    }

    @Test
    fun singleColumnArticleReadsArticleBlock() {
        val html = """
            <html><body>
            <div id="article">
              <h2>专业设置</h2>
              <div id="articleInfo"><ul><li>发布日期：2025-06-29</li><li>浏览次数：560</li></ul></div>
              <hr>
              <div class="body"><p>学校现有本科专业 70 个。</p></div>
            </div>
            </body></html>
        """.trimIndent()

        val article = PortalParsers.parseColumnArticle(html)
        assertNotNull(article)
        assertEquals("专业设置", article!!.title)
        assertEquals("2025-06-29", article.date)
        assertEquals("560", article.views)
        assertTrue(article.blocks.any { it is PortalBlock.Paragraph })
    }

    @Test
    fun emptySingleColumnReturnsNull() {
        val html = """
            <div id="article"><h2>空栏目</h2>
            <div id="articleInfo"><ul><li>发布日期：2025-01-01</li></ul></div></div>
        """.trimIndent()
        assertNull(PortalParsers.parseColumnArticle(html))
    }

    @Test
    fun skillTestReadsFirstRealTable() {
        val html = """
            <table><tr><td>装饰表格</td></tr></table>
            <table class="datalist">
              <tr><th>考试名称</th><th>成绩</th><th>考试时间</th></tr>
              <tr><td>大学英语四级</td><td>512</td><td>2026-06-14</td></tr>
              <tr><td>全国计算机等级考试二级</td><td>合格</td><td>2026-09-20</td></tr>
            </table>
        """.trimIndent()

        val result = PortalParsers.parseSkillTestScores(html)
        assertEquals(listOf("考试名称", "成绩", "考试时间"), result.headers)
        assertEquals(2, result.rows.size)
        assertEquals("大学英语四级", result.rows[0][0])
    }

    @Test
    fun emptySkillTestTableIsNotAnError() {
        val result = PortalParsers.parseSkillTestScores("<html><body>暂无数据</body></html>")
        assertTrue(result.headers.isEmpty())
        assertTrue(result.rows.isEmpty())
    }

    @Test
    fun courseListMapsColumnsByHeaderNotPosition() {
        val html = """
            <table class="datalist">
              <tr><th>学分</th><th>课程名</th><th>课程号</th><th>总学时</th><th>开课院系</th></tr>
              <tr><td>3.5</td><td>高等数学</td><td>A0101</td><td>56</td><td>理学院</td></tr>
              <tr class="PagingTag"><td>1</td></tr>
            </table>
        """.trimIndent()

        val list = AcademicParsers.parseCourseList(html)
        assertEquals(1, list.size)
        assertEquals("A0101", list[0].courseId)
        assertEquals("高等数学", list[0].courseName)
        assertEquals(3.5, list[0].credit, 0.001)
        assertEquals(56, list[0].hours)
        assertEquals("理学院", list[0].department)
    }

    @Test
    fun evaluationResultTaskCarriesResultUrl() {
        val html = """
            <table class="infolist_tab">
              <tr><th>教师</th><th>课程</th><th>状态</th><th>操作</th></tr>
              <tr><td>教师甲</td><td>课程甲</td><td>已评价</td>
                  <td><a href="resultstat_user.jsdo?id=7">查看结果</a></td></tr>
              <tr><td>教师乙</td><td>课程乙</td><td>未评价</td>
                  <td><a href="form.jsdo?id=42">评价</a></td></tr>
            </table>
        """.trimIndent()

        val tasks = EvaluationRepository.parseTasks(html)
        assertEquals(2, tasks.size)
        assertTrue(tasks[0].completed)
        assertTrue(tasks[0].resultUrl.contains("resultstat_user.jsdo"))
        assertTrue(tasks[0].resultUrl.startsWith("http://jwzx.hrbust.edu.cn/academic/eva/"))
        assertTrue(tasks[1].pending)
        assertTrue(tasks[1].resultUrl.isEmpty())
    }

    @Test
    fun evaluationResultTableReadsHeadersAndFirstRow() {
        val html = """
            <table class="infolist_tab">
              <tr><th>评价项目</th><th>得分</th></tr>
              <tr><td>教学态度</td><td>95</td></tr>
              <tr><td>教学内容</td><td>92</td></tr>
            </table>
        """.trimIndent()

        val table = EvaluationRepository.parseResult(html)
        assertEquals(listOf("评价项目", "得分"), table.headers)
        assertEquals(listOf("教学态度", "95"), table.rows[0])
    }
}
