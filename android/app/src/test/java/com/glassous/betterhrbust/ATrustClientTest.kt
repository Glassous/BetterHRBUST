package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.network.ATrustClient
import com.glassous.betterhrbust.core.network.ATrustCookieJar
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.core.network.SessionCookieJar
import com.glassous.betterhrbust.core.network.VpnExpiredException
import com.glassous.betterhrbust.data.repository.EvaluationRepository
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.nio.file.Files
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class ATrustClientTest {

    @Test
    fun wiseduAesEncryptProducesValidRandomizedCiphertext() {
        val salt = "0123456789abcdef"
        val password = "ExamplePassword!2026"
        val enc1 = ATrustClient.encryptCasPassword(password, salt)
        val enc2 = ATrustClient.encryptCasPassword(password, salt)
        assertNotEquals("每次加密必须随机化前缀与 IV", enc1, enc2)
        val raw = Base64.getDecoder().decode(enc1)
        assertEquals(0, raw.size % 16)
        assertTrue(raw.size >= 80)

        // 使用固定种子可精确验证明文结构为 64 位随机串 + 原密码
        val fixedSeed = byteArrayOf(1, 2, 3, 4)
        val r1 = SecureRandom.getInstance("SHA1PRNG").apply { setSeed(fixedSeed) }
        val r2 = SecureRandom.getInstance("SHA1PRNG").apply { setSeed(fixedSeed) }
        val encrypted = ATrustClient.encryptCasPassword(password, salt, r1)
        val chars = "ABCDEFGHJKMNPQRSTWXYZabcdefhijkmnprstwxyz2345678"
        val expectedPrefix = buildString { repeat(64) { append(chars[r2.nextInt(chars.length)]) } }
        val expectedIv = buildString { repeat(16) { append(chars[r2.nextInt(chars.length)]) } }

        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(salt.toByteArray(Charsets.UTF_8), "AES"),
            IvParameterSpec(expectedIv.toByteArray(Charsets.UTF_8))
        )
        val decrypted = String(cipher.doFinal(Base64.getDecoder().decode(encrypted)), Charsets.UTF_8)
        assertEquals(expectedPrefix + password, decrypted)
    }

    @Test
    fun cookieJarIsolationAndParentDomainMatching() {
        val tempDir = Files.createTempDirectory("atrust-jar-test").toFile()
        val atrustFile = File(tempDir, "datastore/atrust_cookies.json")
        val sessionFile = File(tempDir, "datastore/session_cookies.json")
        try {
            val atrustJar = ATrustCookieJar(atrustFile)
            val sessionJar = SessionCookieJar(sessionFile)

            val portalUrl = "https://atrust.hrbust.edu.cn/passport/v1/auth/cas".toHttpUrl()
            val proxyUrl = "http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/academic/showPersonalInfo.do".toHttpUrl()
            val homepageUrl = "http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/homepage/index.do".toHttpUrl()

            val sid = Cookie.Builder().name("sid").value("SID_VAL")
                .hostOnlyDomain("atrust.hrbust.edu.cn").path("/").secure().httpOnly().build()
            val token = Cookie.Builder().name("sdp_user_token").value("TOKEN_VAL")
                .domain("atrust.hrbust.edu.cn").path("/").httpOnly().build()
            val acadSid = Cookie.Builder().name("JSESSIONID").value("ACAD_SID")
                .hostOnlyDomain("jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn").path("/academic").build()
            val homepageSid = Cookie.Builder().name("JSESSIONID").value("HOMEPAGE_SID")
                .hostOnlyDomain("jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn").path("/homepage").build()

            atrustJar.saveFromResponse(portalUrl, listOf(sid, token, acadSid))
            sessionJar.saveFromResponse(proxyUrl, listOf(token, sid, acadSid))
            sessionJar.saveFromResponse(homepageUrl, listOf(homepageSid))

            // ATrustCookieJar 拒绝 JSESSIONID，且按 Secure/Domain 正确隔离发送
            assertTrue(atrustJar.hasPortalSession())
            assertTrue(atrustJar.hasWebProxyToken())
            assertEquals(listOf("sid", "sdp_user_token").sorted(), atrustJar.loadForRequest(portalUrl).map { it.name }.sorted())
            assertEquals(listOf("sdp_user_token"), atrustJar.loadForRequest(proxyUrl).map { it.name })

            // SessionCookieJar 拒绝网关 Cookie 与 /homepage JSESSIONID
            assertEquals("ACAD_SID", sessionJar.getJSessionId("jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn"))
            assertNull(sessionJar.getJSessionId("jwzx.hrbust.edu.cn"))
            assertEquals(listOf("JSESSIONID"), sessionJar.loadForRequest(proxyUrl).map { it.name })

            // 冷启动恢复后 deviceId 与网关 Cookie 均保持一致
            val dev1 = atrustJar.deviceId()
            assertEquals(32, dev1.length)
            val atrustReloaded = ATrustCookieJar(atrustFile)
            assertEquals(dev1, atrustReloaded.deviceId())
            assertTrue(atrustReloaded.hasPortalSession())
            assertTrue(atrustReloaded.hasWebProxyToken())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun baseUrlNormalizationAndEvaluationUrlOnATrustPort() {
        assertEquals(AcademicHttpClient.OFFICIAL_BASE_URL, AcademicHttpClient.normalizeBaseUrl(""))
        assertEquals(
            AcademicHttpClient.ATRUST_BASE_URL,
            AcademicHttpClient.normalizeBaseUrl("https://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn")
        )
        assertEquals(
            AcademicHttpClient.ATRUST_BASE_URL,
            AcademicHttpClient.normalizeBaseUrl("jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn/academic")
        )
        assertTrue(AcademicHttpClient.isATrustBase(AcademicHttpClient.ATRUST_BASE_URL))
        assertFalse(AcademicHttpClient.isATrustBase(AcademicHttpClient.OFFICIAL_BASE_URL))

        val evalUrl = EvaluationRepository.evaluationUrl(
            "form.jsdo?id=99",
            "eva/index/resultlist.jsdo",
            AcademicHttpClient.ATRUST_BASE_URL
        )
        assertEquals(
            "http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/academic/eva/index/form.jsdo?id=99",
            evalUrl
        )
    }

    @Test
    fun fullCasSmsCallbackMod1AndVerifyAutoRenewalFlow() = runBlocking {
        val portalServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val casServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val academicServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

        val portalBase = "http://127.0.0.1:${portalServer.address.port}"
        val casBase = "http://127.0.0.1:${casServer.address.port}"
        val academicBase = "http://127.0.0.1:${academicServer.address.port}/academic/"

        val mod1Verified = AtomicBoolean(false)
        val reportEnvVerified = AtomicBoolean(false)
        val smsPassed = AtomicBoolean(false)
        val verifyCount = AtomicInteger(0)

        portalServer.createContext("/passport/v1/public/authConfig") { ex ->
            val q = ex.requestURI.rawQuery.orEmpty()
            val cookie = ex.requestHeaders.getFirst("Cookie").orEmpty()
            if (cookie.contains("sid=PORTAL_SID_1")) {
                if (!q.contains("mod=1")) {
                    // 回归守卫：若漏传 mod=1 模拟真实 aTrust 重置会话并报错
                    ex.responseHeaders.add("Set-Cookie", "sid=; Path=/; Max-Age=0")
                    val err = """{"code":1,"message":"missing mod=1"}""".toByteArray()
                    ex.sendResponseHeaders(500, err.size.toLong())
                    ex.responseBody.use { it.write(err) }
                    return@createContext
                }
                mod1Verified.set(true)
            }
            val resp = """{"code":0,"data":{"security":{"csrfToken":"CSRF_TOK_1"},"isLogin":${cookie.contains("sid=PORTAL_SID_1")}}}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        portalServer.createContext("/passport/v1/auth/cas") { ex ->
            val q = ex.requestURI.rawQuery.orEmpty()
            assertTrue("回调必须携带 CAS ST 票据", q.contains("ticket=ST-TEST-1"))
            ex.responseHeaders.add("Set-Cookie", "sid=PORTAL_SID_1; Path=/")
            ex.responseHeaders.add("Set-Cookie", "sid.sig=SIG_1; Path=/")
            ex.responseHeaders.add("Set-Cookie", "straceid=TRACE_1; Path=/")
            val dataJson = java.net.URLEncoder.encode("""{"ticket":"ENV_TICKET_1"}""", "UTF-8")
            ex.responseHeaders.add("Location", "/portal/shortcut.html?source=cas&data=$dataJson")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        portalServer.createContext("/controller/v1/public/reportEnv") { ex ->
            val body = ex.requestBody.bufferedReader().readText()
            assertEquals("CSRF_TOK_1", ex.requestHeaders.getFirst("x-csrf-token"))
            val traceHeader = ex.requestHeaders.getFirst("x-sdp-traceid").orEmpty()
            assertTrue("x-sdp-traceid 应为 16 位十六进制随机串且不得复用 straceid Cookie，实际=$traceHeader",
                traceHeader.matches(Regex("[0-9a-f]{16}")))
            assertTrue(body.contains("ENV_TICKET_1"))
            assertTrue(body.contains("\"browser\""))
            reportEnvVerified.set(true)
            val resp = """{"code":0,"message":"ok"}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        portalServer.createContext("/passport/v1/auth/authCheck") { ex ->
            assertEquals("CSRF_TOK_1", ex.requestHeaders.getFirst("x-csrf-token"))
            assertTrue(ex.requestURI.rawQuery.orEmpty().contains("clientType=${ATrustClient.BROWSER_CLIENT_TYPE}"))
            val resp = """{"code":0,"data":{"nextService":"","currentService":"auth/cas"}}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        portalServer.createContext("/passport/v1/user/onlineInfo") { ex ->
            val resp = """{"code":0,"data":{"isOnline":true,"userName":"测试同学"}}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        portalServer.createContext("/controller/v1/public/verify") { ex ->
            assertNull("跨源跳转到 /verify 不得携带教务 Referer", ex.requestHeaders.getFirst("Referer"))
            val cookie = ex.requestHeaders.getFirst("Cookie").orEmpty()
            if (!cookie.contains("sid=PORTAL_SID_1")) {
                ex.responseHeaders.add("Location", "$portalBase/portal/#!/login")
                ex.sendResponseHeaders(302, -1)
                ex.close()
                return@createContext
            }
            val n = verifyCount.incrementAndGet()
            val target = URLDecoder.decode(
                ex.requestURI.rawQuery.orEmpty().substringAfter("target=", academicBase),
                "UTF-8"
            )
            val sep = if (target.contains("?")) "&" else "?"
            ex.responseHeaders.add("Location", "$target${sep}sdpAppCode=CODE_$n")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }

        casServer.createContext("/authserver/login") { ex ->
            if (ex.requestMethod == "GET") {
                if (smsPassed.get()) {
                    ex.responseHeaders.add("Location", "$portalBase/passport/v1/auth/cas?sfDomain=cas98874&ticket=ST-TEST-1")
                    ex.sendResponseHeaders(302, -1)
                    ex.close()
                    return@createContext
                }
                // 贴近线上真实 HTML：action 不带 ?service（由官方 login.js 运行时拼接）
                val html = """
                    <html><body>
                    <form id="pwdFromId" action="/authserver/login" method="post">
                      <input id="pwdEncryptSalt" value="0123456789abcdef" />
                      <input name="execution" value="e1s1" />
                      <input name="lt" value="LT-1" />
                    </form></body></html>
                """.trimIndent().toByteArray()
                ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
                ex.sendResponseHeaders(200, html.size.toLong())
                ex.responseBody.use { it.write(html) }
            } else {
                val serviceParam = ex.requestURI.rawQuery.orEmpty()
                    .split('&')
                    .firstOrNull { it.startsWith("service=") }
                    ?.substringAfter("service=")
                    ?.let { URLDecoder.decode(it, "UTF-8") }
                assertEquals("$portalBase/passport/v1/auth/cas?sfDomain=cas98874", serviceParam)
                val form = ex.requestBody.bufferedReader().readText()
                assertFalse("提交到 CAS 的密码必须是 AES 密文而非明文", form.contains("SecretPass123"))
                ex.responseHeaders.add("Location", "$casBase/authserver/reAuthCheck/reAuthLoginView.do?service=$portalBase/passport/v1/auth/cas?sfDomain=cas98874")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
        }
        casServer.createContext("/authserver/checkNeedCaptcha.htl") { ex ->
            val resp = """{"isNeed":false}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        casServer.createContext("/authserver/reAuthCheck/reAuthLoginView.do") { ex ->
            val html = """
                <html><body>
                <span id="phone">138****5678</span>
                <script>var reAuthParams = {service:'$portalBase/passport/v1/auth/cas?sfDomain=cas98874', reAuthType:'3', isMultifactor:'true'};</script>
                <input type="hidden" name="execution" value="re-e1s1" />
                <input type="hidden" name="lt" value="LT-re" />
                <input name="dynamicCode" />
                </body></html>
            """.trimIndent().toByteArray()
            ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            ex.sendResponseHeaders(200, html.size.toLong())
            ex.responseBody.use { it.write(html) }
        }
        casServer.createContext("/authserver/dynamicCode/getDynamicCodeByReauth.do") { ex ->
            ex.requestBody.readBytes()
            val resp = """{"res":"success","mobile":"138****5678","returnMessage":"短信已发送","codeTime":120}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        casServer.createContext("/authserver/reAuthCheck/reAuthSubmit.do") { ex ->
            val body = ex.requestBody.bufferedReader().readText()
            assertTrue("应提交 reAuth 页面的 execution", body.contains("execution=re-e1s1"))
            assertTrue("应提交 reAuth 页面的 lt", body.contains("lt=LT-re"))
            assertTrue(body.contains("dynamicCode=654321"))
            if (body.contains("skipTmpReAuth=true")) {
                // 模拟部分部署不接受免二次验证：客户端应以 skipTmpReAuth=false 自动重试
                val resp = """{"code":"reAuth_fail","msg":"当前环境不支持免二次验证"}""".toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, resp.size.toLong())
                ex.responseBody.use { it.write(resp) }
                return@createContext
            }
            smsPassed.set(true)
            val resp = """{"code":"reAuth_success","msg":"ok"}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }

        val currentValidToken = AtomicInteger(0)
        academicServer.createContext("/academic/") { ex ->
            val q = ex.requestURI.rawQuery.orEmpty()
            val cookie = ex.requestHeaders.getFirst("Cookie").orEmpty()
            if (q.contains("sdpAppCode=CODE_")) {
                val n = q.substringAfter("sdpAppCode=CODE_").substringBefore("&").toInt()
                currentValidToken.set(n)
                ex.responseHeaders.add("Set-Cookie", "sdp_user_token=TOKEN_$n; Path=/")
                // 还原真实 Sangfor aTrust 行为：写完 sdp_user_token 后 302 去掉 sdpAppCode 回到原业务路径
                ex.responseHeaders.add("Location", ex.requestURI.rawPath)
                ex.sendResponseHeaders(302, -1)
                ex.close()
                return@createContext
            }
            val expected = "sdp_user_token=TOKEN_${currentValidToken.get()}"
            if (currentValidToken.get() == 0 || !cookie.contains(expected)) {
                val reqUrl = "http://127.0.0.1:${academicServer.address.port}${ex.requestURI.rawPath}"
                val encoded = java.net.URLEncoder.encode(reqUrl, "UTF-8")
                ex.responseHeaders.add("Location", "$portalBase/controller/v1/public/verify?target=$encoded")
                ex.sendResponseHeaders(302, -1)
                ex.close()
                return@createContext
            }
            val body = "<html><body>个人资料页 OK</body></html>".toByteArray()
            ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }

        portalServer.start()
        casServer.start()
        academicServer.start()
        try {
            val atrustJar = ATrustCookieJar()
            val atrustClient = ATrustClient(
                cookieJar = atrustJar,
                portalOrigin = portalBase,
                casOrigin = casBase,
                academicBaseUrl = academicBase
            )

            val step1 = atrustClient.submitPassword("2024000001", "SecretPass123")
            assertTrue("应触发短信二次认证", step1 is ATrustClient.LoginOutcome.NeedMfa)
            val mfa = (step1 as ATrustClient.LoginOutcome.NeedMfa).challenge
            assertEquals("138****5678", mfa.maskedPhone)

            val sms = atrustClient.sendSmsCode(mfa)
            assertEquals(120, sms.cooldownSeconds)

            val done = atrustClient.submitSmsCode(mfa, "654321", skipTmpReAuth = true)
            assertTrue("短信验证后应完成 aTrust 登录", done is ATrustClient.LoginOutcome.Done)
            assertTrue("authConfig 必须携带 mod=1", mod1Verified.get())
            assertTrue("必须完成 reportEnv 浏览器环境上报", reportEnvVerified.get())
            assertEquals("TOKEN_1", atrustJar.cookieValue("sdp_user_token"))

            // 用同一份 ATrustCookieJar 驱动 AcademicHttpClient，并验证 token 过期后透明 /verify 自动续签
            val acadClient = AcademicHttpClient(
                cookieJar = SessionCookieJar(),
                baseUrl = academicBase,
                atrustCookieJar = atrustJar,
                portalBaseUrl = portalBase,
                casBaseUrl = casBase,
                aTrustModeOverride = true
            )
            assertTrue(acadClient.get("showPersonalInfo.do").contains("个人资料页 OK"))

            // 模拟旧 sdp_user_token 失效（服务端期待 TOKEN_99），但 sid 仍有效 → 自动触发第 2 次 /verify 续签
            currentValidToken.set(99)
            assertTrue(acadClient.get("showPersonalInfo.do").contains("个人资料页 OK"))
            assertEquals(2, verifyCount.get())
            assertEquals("TOKEN_2", atrustJar.cookieValue("sdp_user_token"))

            // 退出教务登录不会清空 ATrustCookieJar
            acadClient.cookieJar.setJSessionId("127.0.0.1", "JSESS_1")
            acadClient.logout()
            assertFalse(acadClient.cookieJar.hasSession("127.0.0.1"))
            assertEquals("TOKEN_2", atrustJar.cookieValue("sdp_user_token"))
        } finally {
            portalServer.stop(0)
            casServer.stop(0)
            academicServer.stop(0)
        }
    }

    @Test
    fun academicHttpClientThrowsVpnExpiredWithoutFiringSessionExpired() = runBlocking {
        val portalServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val academicServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val portalBase = "http://127.0.0.1:${portalServer.address.port}"
        val academicBase = "http://127.0.0.1:${academicServer.address.port}/academic/"

        academicServer.createContext("/academic/showPersonalInfo.do") { ex ->
            ex.responseHeaders.add("Location", "$portalBase/portal/#!/login")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        academicServer.createContext("/academic/getCaptcha.do") { ex ->
            val shell = "<html><body><script>window.clientType='SDPBrowserClient';</script></body></html>".toByteArray()
            ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            ex.sendResponseHeaders(200, shell.size.toLong())
            ex.responseBody.use { it.write(shell) }
        }
        academicServer.createContext("/academic/eva/index/save.jsdo") { ex ->
            ex.requestBody.readBytes()
            ex.responseHeaders.add("Location", "$portalBase/portal/#!/login")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        academicServer.createContext("/academic/eva/index/saveVerify.jsdo") { ex ->
            ex.requestBody.readBytes()
            ex.responseHeaders.add("Location", "$portalBase/controller/v1/public/verify?t=1")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        portalServer.start()
        academicServer.start()
        try {
            val sessionExpiredCount = AtomicInteger(0)
            val vpnExpiredCount = AtomicInteger(0)
            val client = AcademicHttpClient(
                cookieJar = SessionCookieJar(),
                baseUrl = academicBase,
                atrustCookieJar = ATrustCookieJar(),
                portalBaseUrl = portalBase,
                aTrustModeOverride = true
            )
            client.onSessionExpired = { sessionExpiredCount.incrementAndGet() }
            client.onVpnExpired = { vpnExpiredCount.incrementAndGet() }

            try {
                client.get("showPersonalInfo.do")
                fail("重定向到 aTrust 门户登录页必须抛出 VpnExpiredException")
            } catch (_: VpnExpiredException) {
                // expected
            }
            try {
                client.downloadCaptcha()
                fail("验证码返回 aTrust 门户壳页必须抛出 VpnExpiredException")
            } catch (_: VpnExpiredException) {
                // expected
            }
            try {
                client.post("eva/index/save.jsdo", mapOf("score" to "100"))
                fail("eva/ POST 重定向到 aTrust 登录页必须抛出 VpnExpiredException，不得静默返回空串")
            } catch (_: VpnExpiredException) {
                // expected
            }
            try {
                client.post("eva/index/saveVerify.jsdo", mapOf("score" to "100"))
                fail("eva/ POST 重定向到 aTrust /verify 必须抛出 VpnExpiredException，不得将 POST 降级为 GET")
            } catch (_: VpnExpiredException) {
                // expected
            }
            assertEquals("VPN 过期不得误触发教务会话过期回调", 0, sessionExpiredCount.get())
            assertEquals(4, vpnExpiredCount.get())
        } finally {
            portalServer.stop(0)
            academicServer.stop(0)
        }
    }

    @Test
    fun directModeIsolationWhenATrustCookieJarIsAttached() = runBlocking {
        val academicServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val receivedCookies = StringBuilder()
        val academicBase = "http://127.0.0.1:${academicServer.address.port}/academic/"

        academicServer.createContext("/academic/notice.do") { ex ->
            receivedCookies.append(ex.requestHeaders.getFirst("Cookie").orEmpty())
            ex.responseHeaders.add("Set-Cookie", "sid=SHOULD_NOT_GO_TO_ATRUST; Path=/")
            ex.responseHeaders.add("Set-Cookie", "JSESSIONID=DIRECT_JSESS; Path=/academic")
            val body = "<html><body><h1>关于深信服 aTrust portal 升级维护的通知</h1></body></html>".toByteArray()
            ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        academicServer.start()
        try {
            val atrustJar = ATrustCookieJar()
            atrustJar.saveFromResponse(
                "http://127.0.0.1:${academicServer.address.port}/".toHttpUrl(),
                listOf(
                    Cookie.Builder().name("sdp_user_token").value("LEAK_GUARD")
                        .hostOnlyDomain("127.0.0.1").path("/").build()
                )
            )
            val sessionJar = SessionCookieJar()
            val directClient = AcademicHttpClient(
                cookieJar = sessionJar,
                baseUrl = academicBase,
                atrustCookieJar = atrustJar
            )
            assertFalse("直连/自定义地址即使挂载了 atrustCookieJar 也不得进入 aTrust 上下文", directClient.isUsingATrust())

            val html = directClient.get("notice.do", sessionSensitive = false)
            assertTrue("包含 aTrust/深信服 字样的普通公告在直连模式下不得被误判为 VpnExpiredException", html.contains("升级维护的通知"))
            assertFalse("直连模式不得发送 sdp_user_token", receivedCookies.toString().contains("sdp_user_token"))
            assertNull("直连模式响应中的 sid 不得写入 atrustCookieJar", atrustJar.cookieValue("sid", "127.0.0.1"))
            assertEquals("DIRECT_JSESS", sessionJar.getJSessionId("127.0.0.1"))
        } finally {
            academicServer.stop(0)
        }
    }

    @Test
    fun logoutClearsStateAndCookiesCleanly() = runBlocking {
        val jar = ATrustCookieJar()
        val portalUrl = "https://atrust.hrbust.edu.cn/".toHttpUrl()
        jar.saveFromResponse(
            portalUrl,
            listOf(
                Cookie.Builder().name("sid").value("SID_ACTIVE").hostOnlyDomain("atrust.hrbust.edu.cn").path("/").secure().build(),
                Cookie.Builder().name("sdp_user_token").value("TOK_ACTIVE").domain("atrust.hrbust.edu.cn").path("/").build()
            )
        )
        jar.setUsername("2024000001")
        val client = ATrustClient(cookieJar = jar)
        client.refreshLocalStatus("connected")
        assertTrue(client.statusFlow.value.connected)
        val epochBefore = client.disconnectEpoch()

        client.logout()

        assertFalse(client.statusFlow.value.connected)
        assertFalse(jar.hasPortalSession())
        assertFalse(jar.hasWebProxyToken())
        assertEquals("", jar.username())
        assertTrue("logout 应递增 disconnectEpoch 以防止 WebView onDispose 回写复活 Cookie", client.disconnectEpoch() > epochBefore)
    }

    @Test
    fun emptySaltThrowsIllegalStateException() {
        try {
            ATrustClient.encryptCasPassword("SecretPass", "")
            fail("空 salt 必须抛出 IllegalStateException，严禁明文回退")
        } catch (_: IllegalStateException) {
            // expected
        }
        try {
            ATrustClient.encryptCasPassword("SecretPass", "   ")
            fail("纯空白 salt 必须抛出 IllegalStateException，严禁明文回退")
        } catch (_: IllegalStateException) {
            // expected
        }
    }

    @Test
    fun parseCasLoginPageRejectsCrossOriginFormActionAndMissingSaltAndDowngrade() {
        val client = ATrustClient(
            portalOrigin = "https://atrust.hrbust.edu.cn",
            casOrigin = "https://auth.hrbust.edu.cn"
        )
        val loginUrl = "https://auth.hrbust.edu.cn/authserver/login?service=https%3A%2F%2Fatrust.hrbust.edu.cn"

        // Cross-origin form action
        val crossOriginHtml = """
            <html><body>
            <form id="pwdFromId" action="https://evil.example.com/steal" method="post">
              <input id="pwdEncryptSalt" value="0123456789abcdef" />
              <input name="execution" value="e1s1" />
            </form></body></html>
        """.trimIndent()
        try {
            client.parseCasLoginPage(crossOriginHtml, "https://atrust.hrbust.edu.cn/passport/v1/auth/cas", loginUrl)
            fail("跨源 form action 必须被拒绝")
        } catch (e: java.io.IOException) {
            assertTrue(e.message.orEmpty().contains("非同源"))
        }

        // HTTPS-to-HTTP downgrade form action
        val downgradeHtml = """
            <html><body>
            <form id="pwdFromId" action="http://auth.hrbust.edu.cn/authserver/login" method="post">
              <input id="pwdEncryptSalt" value="0123456789abcdef" />
              <input name="execution" value="e1s1" />
            </form></body></html>
        """.trimIndent()
        try {
            client.parseCasLoginPage(downgradeHtml, "https://atrust.hrbust.edu.cn/passport/v1/auth/cas", loginUrl)
            fail("HTTPS 到 HTTP 的 form action 降级必须被拒绝")
        } catch (_: java.io.IOException) {
            // expected
        }

        // Missing salt
        val missingSaltHtml = """
            <html><body>
            <form id="pwdFromId" action="/authserver/login" method="post">
              <input name="execution" value="e1s1" />
            </form></body></html>
        """.trimIndent()
        try {
            client.parseCasLoginPage(missingSaltHtml, "https://atrust.hrbust.edu.cn/passport/v1/auth/cas", loginUrl)
            fail("缺少 pwdEncryptSalt 必须被拒绝")
        } catch (e: java.io.IOException) {
            assertTrue(e.message.orEmpty().contains("pwdEncryptSalt"))
        }
    }

    @Test
    fun followCasRedirectRejectsHttpsDowngradeAndArbitrarySubdomain() {
        val client = ATrustClient(
            portalOrigin = "https://atrust.hrbust.edu.cn",
            casOrigin = "https://auth.hrbust.edu.cn"
        )
        val loginUrl = "https://auth.hrbust.edu.cn/authserver/login"
        val serviceUrl = "https://atrust.hrbust.edu.cn/passport/v1/auth/cas?sfDomain=cas98874"

        // HTTPS -> HTTP downgrade
        try {
            client.followCasRedirect(loginUrl, "http://atrust.hrbust.edu.cn/passport/v1/auth/cas?ticket=ST-1", serviceUrl, "2024000001")
            fail("HTTPS 到 HTTP 的认证重定向降级必须被拒绝")
        } catch (e: java.io.IOException) {
            assertTrue(e.message.orEmpty().contains("降级"))
        }

        // Arbitrary subdomain jump outside portalOrigin/casOrigin
        val outcome = client.followCasRedirect(
            loginUrl,
            "https://sub.atrust.hrbust.edu.cn/some/other/page",
            serviceUrl,
            "2024000001"
        )
        assertTrue("portalOrigin/casOrigin 之外的子域名跳转必须拒绝自动跟进并回退浏览器", outcome is ATrustClient.LoginOutcome.FallbackBrowser)
    }

    @Test
    fun evaluationUrlRejectsOpaqueUriWithIllegalArgumentException() {
        for (opaque in listOf("javascript:alert(1)", "mailto:test@example.com", "data:text/html,<script>alert(1)</script>")) {
            try {
                EvaluationRepository.evaluationUrl(opaque, "eva/index/resultlist.jsdo")
                fail("不透明 URI ($opaque) 必须抛出 IllegalArgumentException")
            } catch (_: IllegalArgumentException) {
                // expected (NOT NullPointerException)
            }
        }
    }

    @Test
    fun cookieJarHardeningHostOnlyHttpOnlySidAndBoundaries() {
        val jar = ATrustCookieJar()
        val portalUrl = "https://atrust.hrbust.edu.cn/".toHttpUrl()

        // hasPortalSession requires sid, not sid.sig alone
        jar.saveFromResponse(
            portalUrl,
            listOf(Cookie.Builder().name("sid.sig").value("SIG_ONLY").hostOnlyDomain("atrust.hrbust.edu.cn").path("/").build())
        )
        assertFalse("仅有 sid.sig 不得视为有效门户会话", jar.hasPortalSession())

        jar.saveFromResponse(
            portalUrl,
            listOf(Cookie.Builder().name("sid").value("SID_OK").hostOnlyDomain("atrust.hrbust.edu.cn").path("/").build())
        )
        assertTrue(jar.hasPortalSession())

        // hostOnly included in Key: host-only and domain cookie coexist
        jar.saveFromResponse(
            portalUrl,
            listOf(
                Cookie.Builder().name("straceid").value("HOST_ONLY").hostOnlyDomain("atrust.hrbust.edu.cn").path("/").build(),
                Cookie.Builder().name("straceid").value("DOMAIN_WIDE").domain("atrust.hrbust.edu.cn").path("/").build()
            )
        )
        val both = jar.exportCookies().filter { it.name == "straceid" }
        assertEquals("hostOnly 与非 hostOnly 的同名 Cookie 应作为独立键共存", 2, both.size)

        // importFromCookieHeader preserves HttpOnly
        val jar2 = ATrustCookieJar()
        val imported = jar2.importFromCookieHeader(
            portalUrl,
            "sid=SID_HTTPONLY; Path=/; HttpOnly; Secure"
        )
        assertEquals(1, imported)
        val sidCookie = jar2.exportCookies().first { it.name == "sid" }
        assertTrue("importFromCookieHeader 必须保留 HttpOnly 属性", sidCookie.httpOnly)
        assertTrue(sidCookie.secure)

        // Domain boundary: evilatrust.hrbust.edu.cn must NOT match atrust.hrbust.edu.cn
        val domainToken = Cookie.Builder().name("sdp_user_token").value("TOK_DOM")
            .domain("atrust.hrbust.edu.cn").path("/").build()
        jar2.saveFromResponse(portalUrl, listOf(domainToken))
        assertTrue(jar2.loadForRequest("http://evilatrust.hrbust.edu.cn/academic/".toHttpUrl()).isEmpty())

        // Path boundary: /academic2 must NOT match /academic
        val acadPathCookie = Cookie.Builder().name("straceid").value("ACAD_PATH")
            .hostOnlyDomain("jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn").path("/academic").build()
        jar2.saveFromResponse("http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/academic/".toHttpUrl(), listOf(acadPathCookie))
        assertTrue(jar2.loadForRequest("http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/academic2/foo".toHttpUrl()).none { it.name == "straceid" })
        assertTrue(jar2.loadForRequest("http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/academic/foo".toHttpUrl()).any { it.name == "straceid" })
    }

    @Test
    fun normalizeBaseUrlStripsUserinfoAndOrNullRejectsIt() {
        val stripped = AcademicHttpClient.normalizeBaseUrl("https://user:pass@example.edu.cn/academic")
        assertEquals("https://example.edu.cn/academic/", stripped)
        assertNull(AcademicHttpClient.normalizeBaseUrlOrNull("https://user:pass@example.edu.cn/academic"))
        assertNull(AcademicHttpClient.normalizeBaseUrlOrNull("ftp://example.edu.cn/academic"))
        assertEquals(
            "https://example.edu.cn/academic/",
            AcademicHttpClient.normalizeBaseUrlOrNull("https://example.edu.cn/academic")
        )
    }

    @Test
    fun parseReAuthPageHandlesApostrophesInAttributeValues() {
        val client = ATrustClient()
        val html = """
            <html><body>
            <script>var reAuthParams = {service: "https://atrust.hrbust.edu.cn/passport/v1/auth/cas?note=student's", userName: 'O\'Brien', reAuthType: '3', isMultifactor: 'true'};</script>
            <input name="dynamicCode" />
            </body></html>
        """.trimIndent()
        val challenge = client.parseReAuthPage(html, "https://auth.hrbust.edu.cn/authserver/reAuthCheck/reAuthLoginView.do", "fallback", "defaultUser")
        assertEquals("https://atrust.hrbust.edu.cn/passport/v1/auth/cas?note=student's", challenge.service)
        assertEquals("O'Brien", challenge.username)
        assertEquals("3", challenge.reAuthType)
        assertTrue(challenge.supportedSms)
    }

    @Test
    fun completeATrustCallbackRejectsBadReportEnvAndOfflineAuthCheck() {
        val portalServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val portalBase = "http://127.0.0.1:${portalServer.address.port}"
        val reportEnvMode = AtomicInteger(0) // 0 = bad json, 1 = ok
        val authCheckOnline = AtomicBoolean(false)

        portalServer.createContext("/passport/v1/auth/cas") { ex ->
            if (ex.requestURI.rawQuery.orEmpty().contains("ST-common-err")) {
                val errInfo = java.net.URLEncoder.encode(
                    """{"errorTitle":"认证失败","errorMessage":"获取关键信息失败","errorCode":75500000}""",
                    "UTF-8"
                )
                ex.responseHeaders.add(
                    "Location",
                    "/portal/shortcut.html?dest=%23!%2Fcommon_info&type=common_error&source=logout_cas&err_info=$errInfo"
                )
                ex.sendResponseHeaders(302, -1)
                ex.close()
                return@createContext
            }
            ex.responseHeaders.add("Set-Cookie", "sid=SID_CB; Path=/")
            val dataJson = java.net.URLEncoder.encode("""{"ticket":"T1"}""", "UTF-8")
            ex.responseHeaders.add("Location", "/portal/shortcut.html?source=cas&data=$dataJson")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        portalServer.createContext("/passport/v1/public/authConfig") { ex ->
            val resp = """{"code":0,"data":{"security":{"csrfToken":"CSRF"}}}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        portalServer.createContext("/controller/v1/public/reportEnv") { ex ->
            ex.requestBody.readBytes()
            val resp = if (reportEnvMode.get() == 0) {
                "not-json".toByteArray()
            } else {
                """{"code":0}""".toByteArray()
            }
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        portalServer.createContext("/passport/v1/auth/authCheck") { ex ->
            assertEquals("CSRF", ex.requestHeaders.getFirst("x-csrf-token"))
            val resp = """{"code":0,"data":{"nextService":""}}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        portalServer.createContext("/passport/v1/user/onlineInfo") { ex ->
            val resp = """{"code":0,"data":{"isOnline":${authCheckOnline.get()}}}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        portalServer.start()
        try {
            val client = ATrustClient(
                cookieJar = ATrustCookieJar(),
                portalOrigin = portalBase,
                casOrigin = portalBase,
                academicBaseUrl = "$portalBase/academic/"
            )
            // Unparseable reportEnv JSON must fail
            try {
                client.completeATrustCallback("$portalBase/passport/v1/auth/cas?ticket=ST", "2024000001")
                fail("无法解析的 reportEnv 响应必须抛出 IOException")
            } catch (_: java.io.IOException) {
                // expected
            }
            // reportEnv ok, but authCheck isOnline == false must fail
            reportEnvMode.set(1)
            authCheckOnline.set(false)
            try {
                client.completeATrustCallback("$portalBase/passport/v1/auth/cas?ticket=ST", "2024000001")
                fail("authCheck isOnline=false 必须抛出 IOException")
            } catch (e: java.io.IOException) {
                assertTrue(e.message.orEmpty().contains("在线"))
            }
            // common_error 跳转必须透出网关 errorMessage 而不是笼统认证失败
            try {
                client.completeATrustCallback("$portalBase/passport/v1/auth/cas?ticket=ST-common-err", "2024000001")
                fail("common_error 跳转必须抛出携带 err_info 的 IOException")
            } catch (e: java.io.IOException) {
                assertTrue(e.message.orEmpty().contains("获取关键信息失败"))
                assertTrue(e.message.orEmpty().contains("75500000"))
            }
        } finally {
            portalServer.stop(0)
        }
    }

    @Test
    fun rewriteWebViewAuthUrlAvoidsCleartextWebProxyCasRedirect() {
        val client = ATrustClient(
            portalOrigin = "https://atrust.hrbust.edu.cn",
            casOrigin = "https://auth.hrbust.edu.cn"
        )
        val expectedService = "https://atrust.hrbust.edu.cn:443/passport/v1/auth/cas?sfDomain=cas98874"

        // 1. 门户「登录」按钮：casLogin 会 302 到明文 http://auth-hrbust-edu-cn-s.atrust.hrbust.edu.cn:1080/...
        assertEquals(
            "https://auth.hrbust.edu.cn/authserver/login?service=" + java.net.URLEncoder.encode(expectedService, "UTF-8"),
            client.directCasLoginUrl()
        )
        val casLogin = client.rewriteWebViewAuthUrl(
            "https://atrust.hrbust.edu.cn/passport/v1/public/casLogin?sfDomain=cas98874"
        )
        assertNotNull(casLogin)
        val casLoginUrl = casLogin!!.toHttpUrl()
        assertEquals("https", casLoginUrl.scheme)
        assertEquals("auth.hrbust.edu.cn", casLoginUrl.host)
        assertEquals("/authserver/login", casLoginUrl.encodedPath)
        assertEquals(expectedService, casLoginUrl.queryParameter("service"))

        // 2. 已被 WebProxy 改写的明文 CAS 地址：重写为直连 HTTPS 同路径同参数
        val proxyCas = "http://auth-hrbust-edu-cn-s.atrust.hrbust.edu.cn:1080/authserver/login?service=" +
            java.net.URLEncoder.encode(expectedService, "UTF-8")
        val rewrittenProxy = client.rewriteWebViewAuthUrl(proxyCas)
        assertNotNull(rewrittenProxy)
        val proxyUrl = rewrittenProxy!!.toHttpUrl()
        assertEquals("https", proxyUrl.scheme)
        assertEquals("auth.hrbust.edu.cn", proxyUrl.host)
        assertEquals("/authserver/login", proxyUrl.encodedPath)
        assertEquals(expectedService, proxyUrl.queryParameter("service"))

        // 3. 明文 HTTP 的 CAS 地址升级为 HTTPS
        val httpCas = "http://auth.hrbust.edu.cn/authserver/login?service=" +
            java.net.URLEncoder.encode(expectedService, "UTF-8")
        assertEquals(
            "https://auth.hrbust.edu.cn/authserver/login?service=" + java.net.URLEncoder.encode(expectedService, "UTF-8"),
            client.rewriteWebViewAuthUrl(httpCas)
        )

        // 4. 门户首页、外部站点不改写
        assertNull(client.rewriteWebViewAuthUrl("https://atrust.hrbust.edu.cn/"))
        assertNull(client.rewriteWebViewAuthUrl("https://atrust.hrbust.edu.cn/portal/shortcut.html?dest=login"))
        assertNull(client.rewriteWebViewAuthUrl("https://www.hrbust.edu.cn/"))
        assertNull(client.rewriteWebViewAuthUrl("javascript:void(0)"))
    }

    @Test
    fun parseCasLoginPageKeepsServiceQueryWhenHtmlActionOmitsIt() {
        val client = ATrustClient(
            portalOrigin = "https://atrust.hrbust.edu.cn",
            casOrigin = "https://auth.hrbust.edu.cn"
        )
        val serviceUrl = "https://atrust.hrbust.edu.cn:443/passport/v1/auth/cas?sfDomain=cas98874"
        val loginUrl = "https://auth.hrbust.edu.cn/authserver/login?service=" +
            java.net.URLEncoder.encode(serviceUrl, "UTF-8")
        // 与线上完全一致：action="/authserver/login" 不带 query
        val html = """
            <form id="pwdFromId" method="post" action="/authserver/login">
              <input type="hidden" name="execution" value="e1s1" />
              <input type="hidden" id="pwdEncryptSalt" value="0123456789abcdef" />
            </form>
        """.trimIndent()
        val ch = client.parseCasLoginPage(html, serviceUrl, loginUrl)
        assertEquals(serviceUrl, ch.loginUrl.toHttpUrl().queryParameter("service"))
        assertEquals(serviceUrl, ch.serviceUrl)
    }

    @Test
    fun submitPasswordRecoversFromExceptionMessageRedirectAnd401Challenge() = runBlocking {
        val casServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val portalServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val casBase = "http://127.0.0.1:${casServer.address.port}"
        val portalBase = "http://127.0.0.1:${portalServer.address.port}"
        val postCount = AtomicInteger(0)

        portalServer.createContext("/passport/v1/public/authConfig") { ex ->
            val resp = """{"code":0,"data":{"security":{"csrfToken":"CSRF"}}}""".toByteArray()
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        casServer.createContext("/authserver/login") { ex ->
            if (ex.requestMethod == "POST") {
                val n = postCount.incrementAndGet()
                if (n == 1) {
                    val loc = "$casBase/authserver/login?service=" + java.net.URLEncoder.encode("$portalBase/passport/v1/auth/cas", "UTF-8") +
                        "&exception.message=" + java.net.URLEncoder.encode("A problem occurred restoring the flow execution with key 'e1s1'", "UTF-8")
                    ex.responseHeaders.add("Location", loc)
                    ex.sendResponseHeaders(302, -1)
                    ex.close()
                    return@createContext
                }
                val html401 = """
                    <html><body><span id="showErrorTip">该账号非常用账号或用户名密码有误</span>
                    <form id="pwdFromId" action="/authserver/login"><input id="pwdEncryptSalt" value="0123456789abcdef"/><input name="execution" value="e3s3"/></form>
                    </body></html>
                """.trimIndent().toByteArray()
                ex.sendResponseHeaders(401, html401.size.toLong())
                ex.responseBody.use { it.write(html401) }
                return@createContext
            }
            val execution = if (postCount.get() == 0) "e1s1" else "e2s2"
            val html = """
                <html><body>
                <form id="pwdFromId" action="/authserver/login" method="post">
                  <input id="pwdEncryptSalt" value="0123456789abcdef" />
                  <input name="execution" value="$execution" />
                </form></body></html>
            """.trimIndent().toByteArray()
            ex.responseHeaders.add("Content-Type", "text/html;charset=UTF-8")
            ex.sendResponseHeaders(200, html.size.toLong())
            ex.responseBody.use { it.write(html) }
        }
        casServer.createContext("/authserver/checkNeedCaptcha.htl") { ex ->
            val resp = """{"isNeed":false}""".toByteArray()
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        portalServer.start()
        casServer.start()
        try {
            val client = ATrustClient(
                cookieJar = ATrustCookieJar(),
                portalOrigin = portalBase,
                casOrigin = casBase,
                academicBaseUrl = "$portalBase/academic/"
            )
            val ch = client.beginLogin()
            assertEquals("e1s1", ch.execution)
            assertTrue(ch.loginUrl.toHttpUrl().queryParameter("service")!!.contains("sfDomain"))

            // 第一次 POST 302 回 login?exception.message -> 自动刷新 challenge 并给出明确原因
            try {
                client.submitPassword("2024000001", "SecretPass123", challenge = ch)
                fail("exception.message 回跳应抛出 LoginFailedException")
            } catch (e: ATrustClient.LoginFailedException) {
                assertEquals("e2s2", e.challenge?.execution)
                assertTrue(e.message.orEmpty().contains("会话"))
                assertTrue(e.challenge!!.loginUrl.toHttpUrl().queryParameter("service")!!.contains("sfDomain"))
            }

            // 第二次 POST 401 密码错误 -> 抛出 LoginFailedException 并携带 e3s3 新 challenge，不会把旧 execution 再用一次
            val refreshed = client.beginLogin().copy(execution = "e2s2")
            try {
                client.submitPassword("2024000001", "SecretPass123", challenge = refreshed)
                fail("401 密码错误应抛出 LoginFailedException")
            } catch (e: ATrustClient.LoginFailedException) {
                assertEquals("e3s3", e.challenge?.execution)
                assertTrue(e.message.orEmpty().contains("用户名密码有误"))
            }
        } finally {
            portalServer.stop(0)
            casServer.stop(0)
        }
    }

    @Test
    fun mergedCookieOrderFollowsRfc6265DescendingPathLength() = runBlocking {
        val academicServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var capturedHeader = ""
        val academicBase = "http://127.0.0.1:${academicServer.address.port}/academic/"

        academicServer.createContext("/academic/sub/page.do") { ex ->
            capturedHeader = ex.requestHeaders.getFirst("Cookie").orEmpty()
            val body = "ok".toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        academicServer.start()
        try {
            val gwJar = ATrustCookieJar()
            val sessJar = SessionCookieJar()
            val target = "http://127.0.0.1:${academicServer.address.port}/academic/sub/page.do".toHttpUrl()
            gwJar.saveFromResponse(
                target,
                listOf(
                    Cookie.Builder().name("sdp_user_token").value("ROOT").hostOnlyDomain("127.0.0.1").path("/").build(),
                    Cookie.Builder().name("straceid").value("DEEP").hostOnlyDomain("127.0.0.1").path("/academic/sub").build()
                )
            )
            sessJar.saveFromResponse(
                target,
                listOf(
                    Cookie.Builder().name("JSESSIONID").value("MID").hostOnlyDomain("127.0.0.1").path("/academic").build()
                )
            )
            val client = AcademicHttpClient(
                cookieJar = sessJar,
                baseUrl = academicBase,
                atrustCookieJar = gwJar,
                aTrustModeOverride = true
            )
            assertEquals("ok", client.get("sub/page.do", sessionSensitive = false))
            val deepIdx = capturedHeader.indexOf("straceid=DEEP")
            val midIdx = capturedHeader.indexOf("JSESSIONID=MID")
            val rootIdx = capturedHeader.indexOf("sdp_user_token=ROOT")
            assertTrue("期望 DEEP(/academic/sub) < MID(/academic) < ROOT(/)，实际: $capturedHeader", deepIdx in 0 until midIdx && midIdx < rootIdx)
        } finally {
            academicServer.stop(0)
        }
    }

    @Test
    fun failedLoginDoesNotPersistUnauthenticatedSidAndOfflineCheckClearsStaleCookies() = runBlocking {
        val portalServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val portalBase = "http://127.0.0.1:${portalServer.address.port}"
        val portalHost = "127.0.0.1"

        portalServer.createContext("/passport/v1/public/authConfig") { ex ->
            ex.responseHeaders.add("Set-Cookie", "sid=PREAUTH_SID; Path=/")
            ex.responseHeaders.add("Content-Type", "application/json")
            val body = """{"code":0,"data":{"isLogin":false,"security":{"csrfToken":"CSRF_1"}}}""".toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        portalServer.createContext("/authserver/login") { ex ->
            ex.sendResponseHeaders(500, -1)
            ex.close()
        }
        portalServer.start()
        try {
            val jar = ATrustCookieJar()
            val client = ATrustClient(
                cookieJar = jar,
                portalOrigin = portalBase,
                casOrigin = portalBase,
                academicBaseUrl = "$portalBase/academic/"
            )

            // 1. beginLogin 在 CAS 失败时不得把未认证 sid 写入持久化 jar
            try {
                client.beginLogin()
                fail("Expected IOException when CAS login page returns 500")
            } catch (_: java.io.IOException) {
                // expected
            }
            assertFalse("失败的 beginLogin 不得持久化未认证 sid", jar.hasPortalSession(portalHost))
            assertFalse("失败的 beginLogin 后本地状态不得为已连接", client.snapshotLocalStatus().connected)

            // 2. 历史残留的未认证 sid 经过 checkOnline() 发现 isLogin=false 后必须被清除
            jar.saveFromResponse(
                "$portalBase/".toHttpUrl(),
                listOf(Cookie.Builder().name("sid").value("STALE_SID").hostOnlyDomain(portalHost).path("/").build())
            )
            jar.setUsername("2024000001")
            assertTrue(client.snapshotLocalStatus().connected)

            val checked = client.checkOnline()
            assertFalse("checkOnline 收到 isLogin=false 应返回未连接", checked.connected)
            assertFalse("checkOnline 离线后应清除残留 sid", jar.hasPortalSession(portalHost))
            assertFalse("后续 snapshotLocalStatus 不得再误判为已连接", client.snapshotLocalStatus().connected)
            assertEquals("清除过期 Cookie 时应保留账号名便于重试", "2024000001", jar.username())
        } finally {
            portalServer.stop(0)
        }
    }
}
