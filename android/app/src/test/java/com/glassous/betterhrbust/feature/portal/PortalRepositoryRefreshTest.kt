package com.glassous.betterhrbust.feature.portal

import com.glassous.betterhrbust.core.model.PortalColumnResult
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.data.repository.PortalRepository
import com.glassous.betterhrbust.data.repository.PortalCatalog
import com.glassous.betterhrbust.data.repository.Resource
import com.sun.net.httpserver.HttpServer
import com.sun.net.httpserver.HttpHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class PortalRepositoryRefreshTest {
    private fun Resource<PortalColumnResult>.titles() =
        (this as Resource.Success).data.items.map { it.title }

    @Test fun delayedRealReadCannotOverwriteTheCacheAfterManualRefresh() = runBlocking<Unit> {
        val entered=CountDownLatch(1)
        val release=CountDownLatch(1)
        Fixture { n ->
            if(n==1) {
                entered.countDown()
                check(release.await(8,TimeUnit.SECONDS))
                "old"
            } else "new"
        }.use { fixture ->
            val repo=PortalRepository(AcademicHttpClient(baseUrl=fixture.base))
            val older=async(Dispatchers.IO) { repo.column(354).last() }
            try {
                assertTrue(entered.await(5,TimeUnit.SECONDS))
                repo.clearCache()
                assertEquals(listOf("new"),repo.column(354,force=true).last().titles())
            } finally { release.countDown() }
            assertEquals(listOf("old"),older.await().titles())
            assertEquals(listOf("new"),repo.column(354).last().titles())
            assertEquals(2,fixture.gets.get())
        }
    }

    @Test fun portalCacheIsSeparatedByActualConnectionEndpoint() = runBlocking<Unit> {
        Fixture { "A" }.use { a -> Fixture { "B" }.use { b ->
            val client=AcademicHttpClient(baseUrl=a.base)
            val repo=PortalRepository(client)
            assertEquals(listOf("A"),repo.column(354).last().titles())
            client.setBaseUrl(b.base)
            assertEquals(listOf("B"),repo.column(354).last().titles())
            assertEquals(1,b.gets.get())
            client.setBaseUrl(a.base)
            assertEquals(listOf("A"),repo.column(354).last().titles())
            assertEquals(1,a.gets.get())
        } }
    }

    @Test fun publicPortal403DoesNotExpirePrivateAcademicSession() = runBlocking<Unit> {
        Fixture(status=403) { "forbidden" }.use { school ->
            val client=AcademicHttpClient(baseUrl=school.base)
            val expired=AtomicInteger()
            client.onSessionExpired={ expired.incrementAndGet() }
            val value=PortalRepository(client).column(354).last()
            assertTrue(value is Resource.Error)
            assertEquals(0,expired.get())
        }
    }

    @Test fun allDownloadColumnsFailingIsAnErrorNotAnEmptySuccess() = runBlocking<Unit> {
        Fixture(status=403) { "forbidden" }.use { school ->
            val client=AcademicHttpClient(baseUrl=school.base)
            val expired=AtomicInteger()
            client.onSessionExpired={expired.incrementAndGet()}
            val result=PortalRepository(client).downloads().last()
            assertTrue(result is Resource.Error)
            assertEquals(PortalCatalog.DOWNLOAD_GROUPS.size,school.gets.get())
            assertEquals(0,expired.get())
        }
    }

    @Test fun partialDownloadsPreserveSuccessfulGroupAndReportFailedGroups() = runBlocking<Unit> {
        val success=PortalCatalog.DOWNLOAD_GROUPS.first()
        Fixture(statusForColumn={id->if(id==success.id)200 else 403}) { "available" }.use { school ->
            val result=PortalRepository(AcademicHttpClient(baseUrl=school.base)).downloads().last()
            assertTrue(result is Resource.Success)
            val data=(result as Resource.Success).data
            assertEquals(listOf(success.id),data.groups.map{it.columnId})
            assertEquals(listOf("available"),data.groups.single().items.map{it.title})
            assertEquals(PortalCatalog.DOWNLOAD_GROUPS.drop(1).map{it.name},data.failedGroups)
        }
    }

    @Test fun publicHttp200LoginPageIsErrorWithoutExpiringAcademicSession() = runBlocking<Unit> {
        val login="<html><form action='/academic/j_acegi_security_check'><input name='j_captcha'></form></html>"
        Fixture(rawHtml=login) { "unavailable" }.use { school ->
            val client=AcademicHttpClient(baseUrl=school.base)
            val expired=AtomicInteger()
            client.onSessionExpired={expired.incrementAndGet()}
            val value=PortalRepository(client).column(354).last()
            assertTrue(value is Resource.Error)
            assertEquals(0,expired.get())
            assertEquals(1,school.gets.get())
        }
    }

    @Test fun announcementAboutExpiredLoginIsStillAnOrdinaryPublicArticle() = runBlocking<Unit> {
        Fixture { "登录信息失效处理指引" }.use { school ->
            assertEquals(listOf("登录信息失效处理指引"),
                PortalRepository(AcademicHttpClient(baseUrl=school.base)).column(354).last().titles())
        }
    }

    private class Fixture(private val status:Int=200, private val statusForColumn: ((Int)->Int)?=null,
                          private val rawHtml: String? = null,
                          private val supplier:(Int)->String):AutoCloseable {
        private val pool=Executors.newCachedThreadPool()
        private val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        val gets=AtomicInteger()
        val base:String get()="http://127.0.0.1:${server.address.port}/academic/"
        init {
            server.executor=pool
            val handler=HttpHandler { ex ->
                val title=supplier(gets.incrementAndGet())
                val html=rawHtml ?: """<html><body><ul><li><a href="/homepage/infoSingleArticle.do?articleId=1001&columnId=354">$title</a>
                    <span>2026-12-29</span></li></ul><div>共 1 条记录 当前第 1 / 1 页</div></body></html>"""
                val bytes=html.toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type","text/html; charset=UTF-8")
                val columnId=ex.requestURI.query.orEmpty().split("&")
                    .firstOrNull { it.startsWith("columnId=") }?.substringAfter("=")?.toIntOrNull() ?: 0
                ex.sendResponseHeaders(statusForColumn?.invoke(columnId) ?: status,bytes.size.toLong())
                ex.responseBody.use{it.write(bytes)}
            }
            server.createContext("/homepage/infoArticleList.do",handler)
            server.createContext("/homepage/info.do",handler)
            server.start()
        }
        override fun close(){server.stop(0);pool.shutdownNow()}
    }
}
