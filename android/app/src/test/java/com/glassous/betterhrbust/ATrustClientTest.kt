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
            val resp = """{"code":0,"data":{"csrfToken":"CSRF_TOK_1","isLogin":${cookie.contains("sid=PORTAL_SID_1")}}}""".toByteArray()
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
            assertEquals("TRACE_1", ex.requestHeaders.getFirst("x-sdp-traceid"))
            assertTrue(body.contains("ENV_TICKET_1"))
            assertTrue(body.contains("\"browser\""))
            reportEnvVerified.set(true)
            val resp = """{"code":0,"message":"ok"}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        portalServer.createContext("/passport/v1/auth/authCheck") { ex ->
            val resp = """{"code":0,"data":{"onlineInfo":{"isOnline":true,"userName":"测试同学"}}}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        portalServer.createContext("/controller/v1/public/verify") { ex ->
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
                val html = """
                    <html><body>
                    <form id="pwdFromId" action="/authserver/login?service=$portalBase/passport/v1/auth/cas?sfDomain=cas98874" method="post">
                      <input id="pwdEncryptSalt" value="0123456789abcdef" />
                      <input name="execution" value="e1s1" />
                      <input name="lt" value="LT-1" />
                    </form></body></html>
                """.trimIndent().toByteArray()
                ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
                ex.sendResponseHeaders(200, html.size.toLong())
                ex.responseBody.use { it.write(html) }
            } else {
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
            assertTrue(body.contains("dynamicCode=654321"))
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
                casBaseUrl = casBase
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
            assertFalse(acadClient.cookieJar.hasSession())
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
                portalBaseUrl = portalBase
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
}
