package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.core.network.ATrustClient
import com.glassous.betterhrbust.core.network.SessionCookieJar
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class NetworkEpochLoopbackTest {
    private suspend fun waitFor(latch: CountDownLatch) {
        assertTrue(withContext(Dispatchers.IO) { latch.await(5, TimeUnit.SECONDS) })
    }

    @Test fun late401AfterRouteRoundTripMustNotExpireOrOverwriteNewSession() = runBlocking {
        val sent = CountDownLatch(1)
        val release = CountDownLatch(1)
        val a = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val b = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        a.createContext("/academic/delayed") { ex ->
            sent.countDown()
            try {
                check(release.await(10, TimeUnit.SECONDS))
                ex.responseHeaders.add("Set-Cookie","JSESSIONID=late-old; Path=/academic")
                ex.sendResponseHeaders(401, -1)
            } finally { ex.close() }
        }
        b.createContext("/academic/fresh") { ex ->
            ex.responseHeaders.add("Set-Cookie","JSESSIONID=fresh-b; Path=/academic")
            val body = "new".toByteArray()
            ex.sendResponseHeaders(200,body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        a.start(); b.start()
        try {
            val baseA = "http://127.0.0.1:${a.address.port}/academic/"
            val baseB = "http://127.0.0.1:${b.address.port}/academic/"
            val jar = SessionCookieJar()
            val client = AcademicHttpClient(cookieJar = jar, baseUrl = baseA)
            val expiry = AtomicInteger(0)
            client.onSessionExpired = { expiry.incrementAndGet() }
            val old = async { runCatching { client.get("delayed") } }
            waitFor(sent)
            client.setBaseUrl(baseB)
            assertEquals("new", client.get("fresh"))
            assertEquals("fresh-b", jar.getJSessionId("127.0.0.1"))
            client.setBaseUrl(baseA) // current URL identical to the old request, but the epoch changed twice
            release.countDown()
            assertTrue(withTimeout(10_000) { old.await() }.isFailure)
            assertEquals("旧401不能过期当前登录",0,expiry.get())
            assertEquals("迟到响应不能覆盖新的会话 Cookie","fresh-b",jar.getJSessionId("127.0.0.1"))
        } finally { release.countDown(); a.stop(0); b.stop(0) }
    }
    @Test fun lateSuccessfulResponseCannotOverwriteCurrentCookie() = runBlocking {
        val sent=CountDownLatch(1); val release=CountDownLatch(1)
        val a=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        val b=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        a.createContext("/academic/old") { ex ->
            sent.countDown()
            try {
                check(release.await(10,TimeUnit.SECONDS))
                ex.responseHeaders.add("Set-Cookie","JSESSIONID=old; Path=/academic")
                val body="old body".toByteArray()
                ex.sendResponseHeaders(200,body.size.toLong())
                ex.responseBody.use { it.write(body) }
            } finally { ex.close() }
        }
        b.createContext("/academic/fresh") { ex ->
            ex.responseHeaders.add("Set-Cookie","JSESSIONID=new; Path=/academic")
            val body="new body".toByteArray()
            ex.sendResponseHeaders(200,body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        a.start(); b.start()
        try {
            val baseA="http://127.0.0.1:${a.address.port}/academic/"
            val baseB="http://127.0.0.1:${b.address.port}/academic/"
            val jar=SessionCookieJar()
            val client=AcademicHttpClient(cookieJar=jar,baseUrl=baseA)
            val old=async { runCatching { client.get("old") } }
            waitFor(sent)
            client.setBaseUrl(baseB)
            assertEquals("new body",client.get("fresh"))
            client.setBaseUrl(baseA)
            release.countDown()
            val out=withTimeout(10_000) { old.await() }
            assertEquals("旧成功响应的 Set-Cookie 也必须丢弃","new",jar.getJSessionId("127.0.0.1"))
            assertTrue("旧成功正文不能继续被视作当前会话的数据",out.isFailure)
        } finally { release.countDown();a.stop(0);b.stop(0) }
    }

    @Test fun sameConnectionLoginMustRetireEarlierRequests() = runBlocking {
        val sent=CountDownLatch(1);val release=CountDownLatch(1)
        val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        val executor=Executors.newCachedThreadPool()
        server.executor=executor
        server.createContext("/academic/old") { ex ->
            sent.countDown()
            try {
                check(release.await(10,TimeUnit.SECONDS))
                ex.responseHeaders.add("Set-Cookie","JSESSIONID=old; Path=/academic")
                ex.sendResponseHeaders(401,-1)
            } finally { ex.close() }
        }
        server.createContext("/academic/j_acegi_security_check") { ex ->
            ex.requestBody.close()
            ex.responseHeaders.add("Set-Cookie","JSESSIONID=relogin; Path=/academic")
            val body="logged in".toByteArray()
            ex.sendResponseHeaders(200,body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val jar=SessionCookieJar()
            val client=AcademicHttpClient(cookieJar=jar,baseUrl="http://127.0.0.1:${server.address.port}/academic/")
            val expiry=AtomicInteger(0)
            client.onSessionExpired={expiry.incrementAndGet()}
            val old=async { runCatching { client.get("old") } }
            waitFor(sent)
            // Synthetic values go only to this test server.
            assertEquals("logged in",client.login("fixture","fixture","1234"))
            release.countDown();withTimeout(10_000) { old.await() }
            assertEquals("relogin",jar.getJSessionId("127.0.0.1"))
            assertEquals(0,expiry.get())
        } finally { release.countDown();server.stop(0);executor.shutdownNow() }
    }

    @Test fun selectingSameNormalizedConnectionDoesNotExpireInFlightWork() = runBlocking {
        val sent=CountDownLatch(1);val release=CountDownLatch(1)
        val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        server.createContext("/academic/normal") { ex ->
            sent.countDown()
            try {
                check(release.await(10,TimeUnit.SECONDS))
                val body="still current".toByteArray()
                ex.sendResponseHeaders(200,body.size.toLong())
                ex.responseBody.use { it.write(body) }
            } finally { ex.close() }
        }
        server.start()
        try {
            val base="http://127.0.0.1:${server.address.port}/academic/"
            val client=AcademicHttpClient(baseUrl=base)
            val pending=async { client.get("normal") }
            waitFor(sent)
            client.setBaseUrl(base.trimEnd('/'))
            release.countDown()
            assertEquals("still current",withTimeout(10_000) { pending.await() })
        } finally { release.countDown();server.stop(0) }
    }

    @Test fun lateLogoutMustNotClearNewLoginCookies() = runBlocking {
        val sent=CountDownLatch(1);val release=CountDownLatch(1)
        val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        val executor=Executors.newCachedThreadPool()
        server.executor=executor
        server.createContext("/academic/logout_security_check") { ex ->
            sent.countDown()
            try {
                check(release.await(10,TimeUnit.SECONDS))
                ex.responseHeaders.add("Set-Cookie","JSESSIONID=; Path=/academic; Max-Age=0")
                ex.sendResponseHeaders(200,-1)
            } finally { ex.close() }
        }
        server.createContext("/academic/j_acegi_security_check") { ex ->
            ex.requestBody.close()
            ex.responseHeaders.add("Set-Cookie","JSESSIONID=new-login; Path=/academic")
            val body="ok".toByteArray()
            ex.sendResponseHeaders(200,body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val jar=SessionCookieJar()
            val client=AcademicHttpClient(cookieJar=jar,baseUrl="http://127.0.0.1:${server.address.port}/academic/")
            val old=async { client.logout() }
            waitFor(sent)
            assertEquals("ok",client.login("fixture","fixture","1234"))
            release.countDown(); withTimeout(10_000) { old.await() }
            assertEquals("new-login",jar.getJSessionId("127.0.0.1"))
        } finally { release.countDown();server.stop(0);executor.shutdownNow() }
    }

    @Test fun staleVpnRedirectMustNotDisconnectCurrentGateway() = runBlocking {
        val sent=CountDownLatch(1);val release=CountDownLatch(1)
        val a=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        val b=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        a.createContext("/academic/old") { ex ->
            sent.countDown()
            try {
                check(release.await(10,TimeUnit.SECONDS))
                // A known terminal portal redirect; never followed off loopback.
                ex.responseHeaders.add("Location","${ATrustClient.DEFAULT_PORTAL_BASE}/portal/#!/login")
                ex.sendResponseHeaders(302,-1)
            } finally { ex.close() }
        }
        a.start();b.start()
        try {
            val baseA="http://127.0.0.1:${a.address.port}/academic/"
            val client=AcademicHttpClient(baseUrl=baseA,aTrustModeOverride=true)
            val expired=AtomicInteger(0)
            client.onVpnExpired={expired.incrementAndGet()}
            val old=async { runCatching { client.get("old") } }
            waitFor(sent)
            client.setBaseUrl("http://127.0.0.1:${b.address.port}/academic/")
            client.setBaseUrl(baseA)
            release.countDown()
            assertTrue(withTimeout(10_000) { old.await() }.isFailure)
            assertEquals(0,expired.get())
        } finally { release.countDown();a.stop(0);b.stop(0) }
    }

}
