package com.glassous.betterhrbust.feature.portal

import com.glassous.betterhrbust.core.model.PortalColumnResult
import com.glassous.betterhrbust.core.model.PortalListItem
import com.glassous.betterhrbust.core.model.PortalPager
import com.glassous.betterhrbust.data.repository.PortalMemoryCache
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class PortalRequestPolicyTest {
    private fun article(id:String)=PortalListItem(articleId=id,title="公告$id",date="2026-12-29",href="/homepage/infoSingleArticle.do?articleId=$id")
    private fun result(page:Int, vararg ids:String, column:Int=354,pages:Int=3) = PortalColumnResult(
        columnId=column,items=ids.map(::article),pager=PortalPager(total=60,page=page,pageCount=pages))

    @Test fun latestSearchOwnsResponseEvenIfPreviousReturnsLater() = runBlocking<Unit> {
        val gate=PortalRequestGate()
        val old=CompletableDeferred<String>()
        val next=CompletableDeferred<String>()
        var result=""
        val a=gate.begin("search")
        val first=launch {val value=old.await();if(gate.accepts(a))result=value}
        val b=gate.begin("search")
        val second=launch {val value=next.await();if(gate.accepts(b))result=value}
        next.complete("new");second.join()
        old.complete("old");first.join()
        assertEquals("new",result)
        gate.invalidate("search")
        assertFalse(gate.accepts(b))
    }

    @Test fun clearingSearchPreventsLateResponseAndDoesNotInvalidateOtherColumn() = runBlocking<Unit> {
        val gate=PortalRequestGate()
        val notice=gate.begin("notices")
        val search=gate.begin("search")
        val response=CompletableDeferred<String>()
        var shown:String?=null
        val request=launch {
            val result=response.await()
            if(gate.accepts(search))shown=result
        }
        gate.invalidate("search")
        response.complete("old keyword");request.join()
        assertNull(shown)
        assertTrue(gate.accepts(notice))
        val retry=gate.begin("notices")
        assertFalse(gate.accepts(notice));assertTrue(gate.accepts(retry))
    }

    @Test fun refreshBatchRemainsRunningUntilEveryRealChildCompletes() = runBlocking<Unit> {
        val slow=CompletableDeferred<Unit>()
        val first=CompletableDeferred<Unit>()
        var finished=false
        val refresh=launch {
            loadPortalBatch(listOf(1,2)) { if(it==1) first.complete(Unit) else slow.await() }
            finished=true
        }
        first.await();yield()
        val endedEarly=finished
        slow.complete(Unit);refresh.join()
        assertFalse(endedEarly)
        assertTrue(finished)
    }

    @Test fun retryOfPageTwoKeepsPageOneAndRequestsTheFailedPage() {
        val initial=PortalPagingState(354)
        val first=initial.initial()
        var state=initial.begin(first).accept(first,result(1,"A","B"))
        val second=state.next()!!
        state=state.begin(second).fail(second,"模拟网络超时")
        assertEquals(1,state.page)
        assertEquals(2,state.failed!!.targetPage)
        assertEquals(listOf("A","B"),state.articles.map{it.articleId})
        val retry=state.failed!!
        state=state.begin(retry).accept(retry,result(2,"B","C","D"))
        assertEquals(2,state.page)
        assertEquals(listOf("A","B","C","D"),state.articles.map{it.articleId})
        assertEquals(3,state.next()!!.targetPage)
    }

    @Test fun restartAfterPaginationFailureReplacesOlderRowsInsteadOfAppending() {
        val initial=PortalPagingState(354)
        val first=initial.initial()
        var state=initial.begin(first).accept(first,result(1,"old-A","old-B"))
        val second=state.next()!!
        state=state.begin(second).fail(second,"下一页异常")
        val restart=state.initial()
        val updated=state.begin(restart).accept(restart,result(1,"new-A","new-B"))
        assertEquals(1,updated.page)
        assertEquals(listOf("new-A","new-B"),updated.articles.map{it.articleId})
        assertNull(updated.failed)
        assertEquals(2,updated.next()!!.targetPage)
    }

    @Test fun mismatchedPageColumnAndSingleArticleFallbackDoNotAdvance() {
        val init=PortalPagingState(354)
        val first=init.initial()
        val state=init.begin(first).accept(first,result(1,"A"))
        val second=state.next()!!
        val pending=state.begin(second)
        for (bad in listOf(result(1,"A"),result(2,"B",column=355),
                result(2,"B").copy(fromSingleColumn=true))) {
            val failed=pending.accept(second,bad)
            assertEquals(1,failed.page)
            assertEquals(second,failed.failed)
            assertEquals("A",failed.articles.single().articleId)
        }
    }

    @Test fun duplicateOnlyPageWithoutPagerCannotSilentlyAdvanceForever() {
        val init=PortalPagingState(354)
        val first=init.initial()
        val noPager=PortalColumnResult(columnId=354,items=listOf(article("A")),nextOn=true)
        val state=init.begin(first).accept(first,noPager)
        assertTrue(state.hasMore)
        val next=state.next()!!
        val retry=state.begin(next).accept(next,noPager)
        assertEquals(1,retry.page)
        assertEquals(next,retry.failed)
        assertTrue(retry.error.contains("重复"))
        val good=retry.begin(next).accept(next,noPager.copy(items=listOf(article("B")),nextOn=false))
        assertEquals(2,good.page);assertFalse(good.hasMore)
    }

    @Test fun cacheRefreshInvalidatesInFlightOldValue() {
        val cache=PortalMemoryCache(600_000)
        val key=PortalMemoryCache.Key("school","notices")
        val old=(cache.begin(key,false,1) as PortalMemoryCache.Lookup.Miss).ticket
        cache.clear()
        val current=(cache.begin(key,true,2) as PortalMemoryCache.Lookup.Miss).ticket
        assertTrue(cache.publish(current,"new",3))
        assertFalse(cache.publish(old,"old",4))
        assertEquals("new",(cache.begin(key,false,5) as PortalMemoryCache.Lookup.Hit).value)
    }

    @Test fun latestSameResourceRequestWinsAndAnotherConnectionGetsItsOwnCache() {
        val cache=PortalMemoryCache(10)
        val a=PortalMemoryCache.Key("A","col")
        val b=PortalMemoryCache.Key("B","col")
        val t1=(cache.begin(a,true,1) as PortalMemoryCache.Lookup.Miss).ticket
        val t2=(cache.begin(a,true,2) as PortalMemoryCache.Lookup.Miss).ticket
        assertTrue(cache.publish(t2,"new",3))
        assertFalse(cache.publish(t1,"old",4))
        val tb=(cache.begin(b,false,4) as PortalMemoryCache.Lookup.Miss).ticket
        assertTrue(cache.publish(tb,"different route",5))
        assertEquals("new",(cache.begin(a,false,6) as PortalMemoryCache.Lookup.Hit).value)
        assertEquals("different route",(cache.begin(b,false,6) as PortalMemoryCache.Lookup.Hit).value)
        assertEquals(5L,cache.lastSuccessAt)
        assertTrue(cache.begin(a,false,16) is PortalMemoryCache.Lookup.Miss)
    }
}
