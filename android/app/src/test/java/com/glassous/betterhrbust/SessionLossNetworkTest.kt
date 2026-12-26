package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.core.network.ATrustClient
import com.glassous.betterhrbust.core.network.SessionExpiredException
import com.glassous.betterhrbust.core.network.VpnExpiredException
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

/**
 * 会话失效识别回归测试。
 *
 * 业务请求（非登录 / 登出流程）落到登录页、或返回 401 时，必须抛出
 * [SessionExpiredException] 并触发 onSessionExpired 回调 —— 数据层据此保留
 * 本地缓存并提示"重新登录（可忽略）"，而不是把登录页解析成空数据后覆盖旧数据。
 *
 * 登录流程内的登录页跳转（密码错误回到登录页）则不能被误判为会话失效。
 */
class SessionLossNetworkTest {

    private val loginPageHtml = """
        <html><body>
        <form action="j_acegi_security_check" method="post">
          <input name="j_username">
          <input name="j_password">
          <input name="j_captcha">
        </form>
        </body></html>
    """.trimIndent()

    private fun serveLoginPage(server: HttpServer, hits: AtomicInteger) {
        server.createContext("/academic/common/security/login.jsp") { exchange ->
            hits.incrementAndGet()
            val bytes = loginPageHtml.toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    private fun withProxyServer(test: suspend (HttpServer, AcademicHttpClient) -> Unit) = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
        try {
            val client = AcademicHttpClient(
                baseUrl = "http://127.0.0.1:${server.address.port}/academic/",
                aTrustModeOverride = true
            )
            test(server, client)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun proxyDomainInAcademicUrlDoesNotExpireVpn() = withProxyServer { server, client ->
        server.createContext("/academic/showPersonalInfo.do") { exchange ->
            val body = "<p>profile</p>".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        val expired = AtomicInteger()
        client.onVpnExpired = { expired.incrementAndGet() }

        // 回环服务器不能使用真实代理主机名，用查询参数复现旧版对整个 URL 的子串匹配。
        val html = client.get("showPersonalInfo.do?from=${ATrustClient.DEFAULT_WEBPROXY_HOST}")
        assertEquals("<p>profile</p>", html)
        assertEquals(0, expired.get())
    }

    @Test
    fun proxyLoginKeepsCookieWithoutVisitingUntrustedLandingPage() = withProxyServer { server, client ->
        val landing = "http://localhost:${server.address.port}/landing"
        val posts = AtomicInteger()
        val landingHits = AtomicInteger()
        server.createContext("/academic/j_acegi_security_check") { exchange ->
            posts.incrementAndGet()
            exchange.requestBody.readBytes()
            exchange.responseHeaders.add("Set-Cookie", "JSESSIONID=fresh; Path=/academic")
            exchange.responseHeaders.add("Location", landing)
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/landing") { exchange ->
            landingHits.incrementAndGet()
            exchange.sendResponseHeaders(500, -1)
            exchange.close()
        }
        server.createContext("/academic/showPersonalInfo.do") { exchange ->
            val body = exchange.requestHeaders.getFirst("Cookie").orEmpty().toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }

        client.login("test", "test", "1234")
        assertEquals("JSESSIONID=fresh", client.get("showPersonalInfo.do"))
        assertEquals(1, posts.get())
        val denied = runCatching { client.get(landing) }.exceptionOrNull()
        assertEquals("拒绝请求非同源教务地址", denied?.message)
        assertEquals(0, landingHits.get())
    }

    @Test
    fun proxyLoginStillReadsLoginErrorsAndDetectsExpiredAcademicSession() = withProxyServer { server, client ->
        val loginHits = AtomicInteger()
        val expired = AtomicInteger()
        val vpnExpired = AtomicInteger()
        client.onSessionExpired = { expired.incrementAndGet() }
        client.onVpnExpired = { vpnExpired.incrementAndGet() }
        serveLoginPage(server, loginHits)
        for (path in listOf("j_acegi_security_check", "showPersonalInfo.do")) {
            server.createContext("/academic/$path") { exchange ->
                exchange.requestBody.readBytes()
                exchange.responseHeaders.add("Location", "/academic/common/security/login.jsp")
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
            }
        }

        assertTrue(AcademicParsers.isLoginPage(client.login("test", "wrong", "1234")))
        assertEquals(0, expired.get())
        val failure = runCatching { client.get("showPersonalInfo.do") }.exceptionOrNull()
        assertTrue(failure is SessionExpiredException)
        assertEquals(2, loginHits.get())
        assertEquals(1, expired.get())
        assertEquals(0, vpnExpired.get())
    }

    @Test
    fun proxyLoginDoesNotHideGatewayExpiryOrReplayCredentials() = withProxyServer { server, client ->
        val redirects = listOf(
            302 to "${ATrustClient.DEFAULT_PORTAL_BASE}/portal/#!/login",
            302 to "${ATrustClient.DEFAULT_CAS_BASE}/authserver/login",
            302 to "${ATrustClient.DEFAULT_PORTAL_BASE}/controller/v1/public/verify",
            307 to "/academic/index_new.jsp",
            308 to "/academic/index_new.jsp"
        )
        val posts = AtomicInteger()
        val expired = AtomicInteger()
        client.onVpnExpired = { expired.incrementAndGet() }
        server.createContext("/academic/j_acegi_security_check") { exchange ->
            exchange.requestBody.readBytes()
            val (code, location) = redirects[posts.getAndIncrement()]
            exchange.responseHeaders.add("Location", location)
            exchange.sendResponseHeaders(code, -1)
            exchange.close()
        }

        for ((code, location) in redirects) {
            val failure = runCatching { client.login("test", "test", "1234") }.exceptionOrNull()
            if (code == 302) {
                assertTrue(location, failure is VpnExpiredException)
            } else {
                assertTrue("HTTP $code", failure?.message.orEmpty().contains("避免重复提交"))
            }
        }
        assertEquals(3, expired.get())
        assertEquals(redirects.size, posts.get())
    }

    @Test
    fun businessRequestRedirectedToLoginPageReportsSessionLoss() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        val loginPageHits = AtomicInteger()
        server.createContext("/academic/showPersonalInfo.do") { exchange ->
            exchange.responseHeaders.add("Location", "/academic/common/security/login.jsp")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        serveLoginPage(server, loginPageHits)
        server.start()
        try {
            val client = AcademicHttpClient(baseUrl = "http://127.0.0.1:$port/academic/")
            val expiredCallbacks = AtomicInteger()
            client.onSessionExpired = { expiredCallbacks.incrementAndGet() }

            try {
                client.get("showPersonalInfo.do")
                fail("业务请求被跳转到登录页必须视为会话失效")
            } catch (error: SessionExpiredException) {
                assertTrue(error.message!!.contains("重新登录"))
            }
            assertEquals("会话失效必须通知上层（用于提示重新登录）", 1, expiredCallbacks.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun businessRequestReturningLoginPageWithoutRedirectReportsSessionLoss() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        server.createContext("/academic/listLeft.do") { exchange ->
            val bytes = loginPageHtml.toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val client = AcademicHttpClient(baseUrl = "http://127.0.0.1:$port/academic/")
            val expiredCallbacks = AtomicInteger()
            client.onSessionExpired = { expiredCallbacks.incrementAndGet() }

            try {
                client.get("listLeft.do")
                fail("HTTP 200 但内容为登录页同样视为会话失效")
            } catch (error: SessionExpiredException) {
                assertTrue(error.message!!.contains("重新登录"))
            }
            assertEquals(1, expiredCallbacks.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun businessRequestUnauthorizedReportsSessionLoss() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        server.createContext("/academic/manager/score/studentOwnScore.do") { exchange ->
            exchange.requestBody.readBytes()
            exchange.sendResponseHeaders(401, -1)
            exchange.close()
        }
        server.start()
        try {
            val client = AcademicHttpClient(baseUrl = "http://127.0.0.1:$port/academic/")
            val expiredCallbacks = AtomicInteger()
            client.onSessionExpired = { expiredCallbacks.incrementAndGet() }

            try {
                client.post("manager/score/studentOwnScore.do", mapOf("para" to "0"))
                fail("业务请求返回 401 必须视为会话失效")
            } catch (error: SessionExpiredException) {
                assertTrue(error.message!!.contains("重新登录"))
            }
            assertEquals(1, expiredCallbacks.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun loginFlowLandingOnLoginPageStillReturnsHtml() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        val loginPageHits = AtomicInteger()
        server.createContext("/academic/j_acegi_security_check") { exchange ->
            exchange.requestBody.readBytes()
            exchange.responseHeaders.add("Location", "/academic/common/security/login.jsp")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        serveLoginPage(server, loginPageHits)
        server.start()
        try {
            val client = AcademicHttpClient(baseUrl = "http://127.0.0.1:$port/academic/")
            val expiredCallbacks = AtomicInteger()
            client.onSessionExpired = { expiredCallbacks.incrementAndGet() }

            val html = client.login("2021001", "wrong-password", "1234")
            assertTrue("登录失败跳回登录页属于流程内预期", AcademicParsers.isLoginPage(html))
            assertEquals("登录流程内的登录页不能误判为会话失效", 0, expiredCallbacks.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun logoutRequestIsNotTreatedAsSessionLoss() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        val loginPageHits = AtomicInteger()
        server.createContext("/academic/j_acegi_logout") { exchange ->
            exchange.responseHeaders.add("Location", "/academic/common/security/login.jsp")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        serveLoginPage(server, loginPageHits)
        server.start()
        try {
            val client = AcademicHttpClient(baseUrl = "http://127.0.0.1:$port/academic/")
            val expiredCallbacks = AtomicInteger()
            client.onSessionExpired = { expiredCallbacks.incrementAndGet() }

            client.logout()
            assertEquals("主动登出的登录页跳转不应触发失效提示", 0, expiredCallbacks.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun officialAndATrustHostsShareSessionWhileMirrorsStayIsolated() {
        val jar = com.glassous.betterhrbust.core.network.SessionCookieJar()
        jar.setJSessionId("jwzx.hrbust.edu.cn", "OFFICIAL_SID")
        val client = AcademicHttpClient(cookieJar = jar, baseUrl = AcademicHttpClient.ATRUST_BASE_URL)
        assertTrue("切换到官方 aTrust 代理时应识别校园网直连会话", client.hasActiveSession())
        assertTrue(client.hasActiveSession(ATrustClient.DEFAULT_WEBPROXY_HOST))
        assertTrue(client.hasActiveSession("jwzx.hrbust.edu.cn"))
        assertFalse("自定义第三方镜像绝不能复用官方 JSESSIONID", client.hasActiveSession("mirror.example.edu.cn"))
    }

    @Test
    fun proxyLoginFollowsLoginJspWithJSessionIdMatrixParam() = withProxyServer { server, client ->
        val loginHits = AtomicInteger()
        server.createContext("/academic/j_acegi_security_check") { exchange ->
            exchange.requestBody.readBytes()
            exchange.responseHeaders.add("Location", "/academic/common/security/login.jsp;jsessionid=ABC123")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/academic/common/security/login.jsp") { exchange ->
            loginHits.incrementAndGet()
            val bytes = loginPageHtml.toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }

        val html = client.login("test", "wrong", "1234")
        assertTrue("带 ;jsessionid 的 login.jsp 跳转仍应读取失败原因页", AcademicParsers.isLoginPage(html))
        assertEquals(1, loginHits.get())
    }

    @Test
    fun aTrustCallbackPersistsVerifyTokenIssuedOnPortalHostAndAllowsOffDomainPostTokenRedirect() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val base = "http://127.0.0.1:${server.address.port}"
        server.createContext("/passport/v1/auth/cas") { ex ->
            ex.responseHeaders.add("Set-Cookie", "sid=SID_OK; Path=/")
            ex.responseHeaders.add("Location", "$base/portal/shortcut.html")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        server.createContext("/passport/v1/public/authConfig") { ex ->
            val body = """{"code":0,"data":{"isLogin":true,"security":{"csrfToken":"CSRF_OK"}}}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/passport/v1/auth/authCheck") { ex ->
            val body = """{"code":0,"data":{"nextService":""}}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/passport/v1/user/onlineInfo") { ex ->
            val body = """{"code":0,"data":{"isOnline":true}}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/academic/") { ex ->
            val cookie = ex.requestHeaders.getFirst("Cookie").orEmpty()
            if (cookie.contains("sdp_user_token=TOK_PERSISTED")) {
                // 通票已签发后若后端 302 跳往原始校内域名，必须视为通票就绪而非报错断开
                ex.responseHeaders.add("Location", "http://jwzx.hrbust.edu.cn/academic/common/security/login.jsp")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            } else {
                ex.responseHeaders.add("Location", "$base/controller/v1/public/verify?app=jwzx")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
        }
        server.createContext("/controller/v1/public/verify") { ex ->
            // /verify 在门户域直接签发 sdp_user_token，portalStaging 必须已关闭以免截留到临时 casJar
            ex.responseHeaders.add("Set-Cookie", "sdp_user_token=TOK_PERSISTED; Path=/")
            ex.responseHeaders.add("Location", "$base/academic/?sdpAppCode=CODE1")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        server.start()
        try {
            val jar = com.glassous.betterhrbust.core.network.ATrustCookieJar()
            val client = ATrustClient(
                cookieJar = jar,
                portalOrigin = base,
                casOrigin = base,
                academicBaseUrl = "$base/academic/"
            )
            val outcome = client.completeATrustCallback("$base/passport/v1/auth/cas?ticket=ST-1", "20240001")
            assertTrue("应完成连接并返回 Done", outcome is ATrustClient.LoginOutcome.Done)
            assertTrue("门户 /verify 签发的 sdp_user_token 必须落盘到持久化 ATrustCookieJar", jar.hasWebProxyToken("127.0.0.1"))
            assertTrue(client.statusFlow.value.connected)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun aTrustReAuthNullMultifactorTraceIdAndJsVerifyRedirectWorkEndToEnd() = runBlocking {
        val portalServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val acadServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val portalBase = "http://127.0.0.1:${portalServer.address.port}"
        val acadBase = "http://127.0.0.1:${acadServer.address.port}"
        portalServer.createContext("/authserver/reAuthCheck/reAuthSubmit.do") { ex ->
            val body = ex.requestBody.bufferedReader().readText()
            val ok = body.contains("isMultifactor=&") && !body.contains("skipTmpReAuth=")
            val resp = if (ok) """{"code":"reAuth_success","msg":"认证成功"}""" else """{"code":"reAuth_failed","msg":"认证失败"}"""
            val bytes = resp.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        portalServer.createContext("/authserver/login") { ex ->
            ex.responseHeaders.add("Location", "$portalBase/passport/v1/auth/cas?sfDomain=cas98874&ticket=ST-999")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        portalServer.createContext("/passport/v1/auth/cas") { ex ->
            ex.responseHeaders.add("Set-Cookie", "sid=SID_LIVE; Path=/")
            ex.responseHeaders.add("Set-Cookie", "straceid=41d841ab-6e1e-4e22-8ab2-074e1688e549_4453aa0a-ff71-4ba8-963c-92a442d61234; Path=/")
            ex.responseHeaders.add("Location", "$portalBase/portal/shortcut.html?source=auth_cas")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        portalServer.createContext("/passport/v1/public/authConfig") { ex ->
            val tid = ex.requestHeaders.getFirst("x-sdp-traceid").orEmpty()
            if (!tid.matches(Regex("[0-9a-f]{16}"))) {
                ex.sendResponseHeaders(401, -1)
                ex.close()
                return@createContext
            }
            val bytes = """{"code":0,"data":{"isLogin":1,"security":{"csrfToken":"CSRF_LIVE"}}}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        portalServer.createContext("/passport/v1/auth/authCheck") { ex ->
            val bytes = """{"code":0,"data":{"nextService":""}}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        portalServer.createContext("/passport/v1/user/onlineInfo") { ex ->
            val bytes = """{"code":0,"data":{"isOnline":true}}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        portalServer.createContext("/controller/v1/public/verify") { ex ->
            ex.responseHeaders.add("Set-Cookie", "sdp_user_token=TOK_JS; Path=/")
            ex.responseHeaders.add("Location", "$acadBase/academic/?sdpAppCode=CODE_JS")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        acadServer.createContext("/academic/") { ex ->
            val cookie = ex.requestHeaders.getFirst("Cookie").orEmpty()
            val bytes = if (cookie.contains("sdp_user_token=TOK_JS")) {
                """<html><body><form action="j_acegi_security_check"></form></body></html>""".toByteArray()
            } else {
                """<html><head><script>var sfDomainParam = ""; var locationUrl = "$portalBase/controller/v1/public/verify?t=JWT_1"; location.replace(locationUrl + sfDomainParam);</script></head></html>""".toByteArray()
            }
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        portalServer.start()
        acadServer.start()
        try {
            val jar = com.glassous.betterhrbust.core.network.ATrustCookieJar()
            val client = ATrustClient(
                cookieJar = jar,
                portalOrigin = portalBase,
                casOrigin = portalBase,
                academicBaseUrl = "$acadBase/academic/"
            )
            val reAuthHtml = """<html><script>var reAuthParams = {"reAuthType":"3","isMultifactor":null,"isSleepAccount":"1","reAuthUserId":"20240001","service":"$portalBase/passport/v1/auth/cas?sfDomain=cas98874"};</script><input name="dynamicCode"/></html>"""
            val mfa = client.parseReAuthPage(reAuthHtml, "$portalBase/authserver/reAuthCheck/reAuthLoginView.do", "fallback", "")
            assertEquals("", mfa.isMultifactor)
            assertEquals("1", mfa.isSleepAccount)
            assertEquals("20240001", mfa.username)

            val outcome = client.submitSmsCode(mfa, "123456", skipTmpReAuth = true)
            assertTrue("完整原生链路（空 isMultifactor + 16位 traceid + HTTP 200 JS verify 跳转）应返回 Done", outcome is ATrustClient.LoginOutcome.Done)
            assertTrue("sdp_user_token 必须落盘", jar.hasWebProxyToken("127.0.0.1"))
            assertTrue(client.statusFlow.value.connected)
        } finally {
            portalServer.stop(0)
            acadServer.stop(0)
        }
    }
}
