package com.glassous.betterhrbust.feature.courselibrary

import com.glassous.betterhrbust.core.model.CourseSearchItem
import com.glassous.betterhrbust.core.network.SessionExpiredException
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.data.repository.courseLibraryRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class CourseLibraryLookupTest {
    private val alice = CourseLookupOwner("A", "001", 5)
    private val bob = CourseLookupOwner("B", "002", 6)
    private val aliceAgain = alice.copy(loginAt = 7)
    private val math = CourseLookupQuery("高等数学", false)
    private val db = CourseLookupQuery("A01", true)
    private val headers = "<tr><th>课程号</th><th>课程名</th><th>学分</th><th>总学时</th></tr>"

    private fun courseTable(code: String, name: String): String =
        """<table class="datalist">$headers<tr><td>$code</td><td>$name</td><td>3.5</td><td>56</td></tr></table>"""

    @Test fun draftIsNotTheSubmittedQueryAndRetryKeepsOriginal() {
        assertNull(CourseLookupQuery.fromDraft("  ", true))
        val query = CourseLookupQuery.fromDraft("  高等数学  ", false)!!
        assertEquals(math, query)
        val state = CourseLookupState().begin(alice, query)
        assertEquals("课程名 · 高等数学", state.ticket!!.query.label)
        assertSame(state, state.begin(alice, math)) // duplicate keyboard press
        val failed = state.accept(state.ticket, alice, Resource.Error("timeout"))
        val retry = failed.begin(alice, failed.ticket!!.query)
        assertEquals("课程名 · 高等数学", retry.ticket!!.query.label)
        assertFalse(retry.ticket == failed.ticket)
        assertNotEquals(db, retry.ticket.query)
    }

    @Test fun newerGenerationWinsEvenWhenOldTransportFinishesLast() = runBlocking {
        withTimeout(2_000) {
            var state = CourseLookupState().begin(alice, math)
            val old = state.ticket!!
            val sent = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val oldJob = launch {
                courseLibraryRequest(old.query.text, old.query.byCourseCode, {}) { form ->
                    assertEquals("coursename", form["keyword"])
                    assertEquals("高等数学", form["keyvalue"])
                    sent.complete(Unit)
                    release.await()
                    courseTable("M01", "高等数学")
                }.collect { state = state.accept(old, alice, it) }
            }
            sent.await()
            state = state.begin(alice, db)
            val newer = state.ticket!!
            courseLibraryRequest(newer.query.text, newer.query.byCourseCode, {}) { form ->
                assertEquals("pcourseid", form["keyword"])
                assertEquals("课程号", form["keywordname"])
                assertEquals("A01", form["keyvalue"])
                courseTable("A01", "数据库系统")
            }.collect { state = state.accept(newer, alice, it) }
            release.complete(Unit)
            oldJob.join()
            assertEquals(db, state.ticket!!.query)
            assertEquals("数据库系统", (state.resource as Resource.Success).data.single().courseName)
        }
    }

    @Test fun accountOrLoginEpochRejectsAllOldResults() {
        val state = CourseLookupState().begin(alice, math)
        val t = state.ticket!!
        val result = Resource.Success(listOf(CourseSearchItem("A", "数学", 3.5, 56, "")))
        assertSame(state, state.accept(t, bob, result))
        assertSame(state, state.accept(t, aliceAgain, Resource.Error("timeout")))
        assertSame(state, state.accept(t, null, Resource.Loading))
        assertNotSame(state, state.accept(t, alice, result))
    }

    @Test fun openingLoginInvalidatesAnOlderInFlightSearch() {
        val active = CourseLookupState().begin(alice, math)
        val oldTicket = active.ticket!!
        val waiting = active.waitForLogin(alice, math)
        assertNotEquals(oldTicket, waiting.ticket)
        assertTrue(waiting.resource is Resource.Error)
        assertSame(waiting, waiting.accept(oldTicket, alice, Resource.Error("late timeout")))
        val anotherQuery = waiting.waitForLogin(alice, db)
        assertEquals(db, anotherQuery.ticket!!.query)
        assertSame(anotherQuery, anotherQuery.accept(waiting.ticket!!, alice, Resource.Loading))
    }

    @Test fun pendingLoginResumesOnlyAfterSameAccountFreshEpoch() {
        val pending = PendingCourseLookup(alice, math)
        assertEquals(ResumeLookup.WAIT, pending.decision(aliceAgain, false))
        val confirmed = pending.copy(loginSucceeded = true)
        assertEquals(ResumeLookup.WAIT, confirmed.decision(alice, false))
        assertEquals(ResumeLookup.WAIT, confirmed.decision(aliceAgain, true))
        assertEquals(ResumeLookup.RESUME, confirmed.decision(aliceAgain, false))
        assertEquals(ResumeLookup.DROP, confirmed.decision(bob, false))
        assertEquals(ResumeLookup.WAIT, confirmed.decision(null, false))
        assertEquals(ResumeLookup.RESUME, PendingCourseLookup(null, db, true).decision(bob, false))
        assertEquals(math, confirmed.query)
    }

    @Test fun requestUsesExactExistingFormAndValidEmptyTable() = runBlocking {
        val results = courseLibraryRequest("高等数学", false, {}) { form ->
            assertEquals(setOf("depid","depname","trgroup","trgroupname","keyword","keywordname",
                "keyvalue","roomsort","roomsortname","emanner","emannername","emode","emodename",
                "status","statusname","orderby","orderseq"), form.keys)
            assertEquals("课程名", form["keywordname"])
            assertEquals("coursename", form["keyword"])
            assertEquals("哈尔滨理工大学", form["depname"])
            "<table>$headers<tr class='PagingTag'><td colspan='4'>共0条</td></tr></table>"
        }.toList()
        assertEquals(listOf(Resource.Loading, Resource.Success(emptyList<CourseSearchItem>())), results)
    }

    @Test fun reorderedHeadersMapTeacherWithoutInventingExamMethod() {
        val html = """<table class="datalist"><tr><th>课程名</th><th>学分</th><th>课程代码</th><th>总学时</th><th>开课院系</th><th>任课教师</th></tr>
            <tr><td>数据库系统</td><td>0</td><td>A01</td><td>32</td><td>计算机</td><td>陈老师</td></tr></table>"""
        val item = AcademicParsers.parseCourseList(html).single()
        assertEquals("A01", item.courseId)
        assertEquals("数据库系统", item.courseName)
        assertEquals("陈老师", item.teacher)
        assertTrue(item.examWay.isBlank())
        assertTrue(item.creditKnown)
        assertEquals(0.0, item.credit, 0.0)
        assertEquals(32, item.hours)
    }

    @Test fun unrelatedTableCannotBeParsedAsACourseOrHideRealTable() {
        val unrelated = """<table class="datalist"><tr><th>模块</th><th>说明</th><th>数量</th><th>备注</th></tr><tr><td>1</td><td>连接失败</td><td>1</td><td>无</td></tr></table>"""
        assertThrows(IllegalArgumentException::class.java) { AcademicParsers.parseCourseList(unrelated) }
        assertEquals("数据库系统", AcademicParsers.parseCourseList(unrelated + courseTable("A01","数据库系统")).single().courseName)
    }

    @Test fun unknownCreditDoesNotBecomeAKnownZeroAndPagingIsIgnored() {
        val row = AcademicParsers.parseCourseList("""<table><tr><th>课程号</th><th>课程名</th><th>总学时</th></tr><tr><td>A</td><td>数据库</td><td>56</td></tr><tr class="PagingTag"><td colspan="3">1</td></tr></table>""").single()
        assertFalse(row.creditKnown)
        assertEquals(56, row.hours)
        for (unknown in listOf("", "NaN", "-1", "—")) {
            val item = AcademicParsers.parseCourseList(
                "<table>$headers<tr><td>A</td><td>数据库</td><td>$unknown</td><td>56</td></tr></table>"
            ).single()
            assertFalse(item.creditKnown)
        }
    }

    @Test fun missingOrIncompletePageIsErrorNotEmptySuccess() = runBlocking {
        val pages = listOf(
            "<html><body>Gateway temporarily unavailable</body></html>",
            "<table>$headers<tr><td colspan='4'>Error 502</td></tr></table>",
            "<table>$headers<tr><td></td><td>数据库</td><td>3</td><td>56</td></tr></table>"
        )
        for (page in pages) {
            val results = courseLibraryRequest("数据库", false, {}) { page }.toList()
            assertSame(Resource.Loading, results[0])
            assertTrue(results[1] is Resource.Error)
        }
    }

    @Test fun urpNoticeAndLoginPageStillUseTheirExistingErrorSemantics() = runBlocking {
        val notice = courseLibraryRequest("数据库", false, {}) {
            "<html><title>提示信息</title><div id='content_margin'>请缩短关键词</div></html>"
        }.toList()
        assertEquals("请缩短关键词", (notice.last() as Resource.Error).message)
        val failed = runCatching {
            courseLibraryRequest("数据库", false, {}) {
                "<form action='j_acegi_security_check'><input name='j_captcha'></form>"
            }.toList()
        }.exceptionOrNull()
        assertTrue(failed is SessionExpiredException)
    }

    @Test fun lateSuccessExpiredAndNetworkFailureCannotCrossAccountBoundary() = runBlocking {
        withTimeout(2_000) {
            for (outcome in listOf("success", "expired", "error")) {
                var active = alice
                val entered = CompletableDeferred<Unit>()
                val release = CompletableDeferred<Unit>()
                val done = async {
                    val messages = mutableListOf<Resource<List<CourseSearchItem>>>()
                    val failure = runCatching {
                        courseLibraryRequest("数学", false, {
                            if (active != alice) throw AccountSwitchedException()
                        }) {
                            entered.complete(Unit)
                            release.await()
                            when (outcome) {
                                "expired" -> throw SessionExpiredException()
                                "error" -> throw IllegalStateException("network failure")
                                else -> courseTable("A","数学")
                            }
                        }.collect { messages.add(it) }
                    }.exceptionOrNull()
                    assertEquals(listOf(Resource.Loading), messages)
                    assertTrue(failure is AccountSwitchedException)
                }
                entered.await()
                active = if (outcome == "expired") aliceAgain else bob
                release.complete(Unit)
                done.await()
            }
        }
    }

    @Test fun blankAndCancelledSearchDoNotEmitFakeSuccessOrError() = runBlocking {
        var posts = 0
        val blank = courseLibraryRequest(" ", false, {}) { posts++; "" }.toList()
        assertEquals(0, posts)
        assertTrue(blank.last() is Resource.Error)
        val entered = CompletableDeferred<Unit>()
        val messages = mutableListOf<Resource<List<CourseSearchItem>>>()
        val job = launch {
            courseLibraryRequest("数学", false, {}) {
                entered.complete(Unit)
                throw CancellationException("superseded")
            }.collect { messages.add(it) }
        }
        entered.await()
        job.cancelAndJoin()
        assertEquals(listOf(Resource.Loading), messages)
    }
}
