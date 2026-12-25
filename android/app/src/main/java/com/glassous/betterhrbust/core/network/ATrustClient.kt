package com.glassous.betterhrbust.core.network

import android.webkit.CookieManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.io.IOException
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 哈理工深信服 aTrust 2.0 零信任网关无客户端（WebProxy）协议实现。
 *
 * 完整复现浏览器端登录链路：
 * 1. 直连 HTTPS 统一身份认证（`https://auth.hrbust.edu.cn`），使用金智 Wisedu AES-128-CBC 加密密码；
 * 2. 按需处理 CAS 图形验证码与短信二次认证（`reAuthType=3`）；
 * 3. 完成 `/passport/v1/auth/cas` 回调、`authConfig?mod=1`（严禁遗漏 `mod=1` 以免重置 `sid`）、
 *    `/controller/v1/public/reportEnv` 浏览器环境上报与 `authCheck` 在线确认；
 * 4. 沿泛域名教务入口自动跟进 `/controller/v1/public/verify` → `sdpAppCode` 换取 `sdp_user_token`。
 */
class ATrustClient(
    val cookieJar: ATrustCookieJar = ATrustCookieJar(),
    portalOrigin: String = DEFAULT_PORTAL_BASE,
    casOrigin: String = DEFAULT_CAS_BASE,
    academicBaseUrl: String = DEFAULT_WEBPROXY_BASE,
    private val sfDomain: String = DEFAULT_SF_DOMAIN
) {
    companion object {
        const val DEFAULT_PORTAL_HOST = "atrust.hrbust.edu.cn"
        const val DEFAULT_PORTAL_BASE = "https://atrust.hrbust.edu.cn"
        const val DEFAULT_CAS_BASE = "https://auth.hrbust.edu.cn"
        const val DEFAULT_WEBPROXY_HOST = "jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn"
        const val DEFAULT_WEBPROXY_BASE = "http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/academic/"
        const val DEFAULT_SF_DOMAIN = "cas98874"
        const val BROWSER_CLIENT_TYPE = "SDPBrowserClient"
        private const val CLIENT_QUERY = "clientType=$BROWSER_CLIENT_TYPE&platform=Windows&lang=zh-CN"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        private const val AES_CHARS = "ABCDEFGHJKMNPQRSTWXYZabcdefhijkmnprstwxyz2345678"

        private val REAUTH_PARAMS_REGEX = Regex(
            """var\s+reAuthParams\s*=\s*(\{[\s\S]*?\})\s*;""",
            RegexOption.IGNORE_CASE
        )
        private val SALT_SCRIPT_REGEX = Regex(
            """(?:pwdDefaultEncryptSalt|pwdEncryptSalt)\s*=\s*["']([^"']+)["']"""
        )
        private val MASKED_PHONE_REGEX = Regex("""1\d{2}\*{3,5}\d{3,4}""")

        fun isATrustHost(host: String): Boolean {
            val h = host.trim().lowercase()
            return h == DEFAULT_PORTAL_HOST || h.endsWith(".$DEFAULT_PORTAL_HOST")
        }

        fun isATrustBaseUrl(rawUrl: String): Boolean {
            val host = rawUrl.trim().toHttpUrlOrNull()?.host ?: return false
            return isATrustHost(host)
        }

        internal fun effectiveAuthority(url: HttpUrl): String = "${url.host.lowercase()}:${url.port}"

        fun isATrustPortalUrl(url: HttpUrl, portalBase: String = DEFAULT_PORTAL_BASE): Boolean {
            if (url.host.equals(DEFAULT_PORTAL_HOST, ignoreCase = true)) return true
            val portal = portalBase.trim().toHttpUrlOrNull() ?: return false
            return effectiveAuthority(url) == effectiveAuthority(portal)
        }

        fun isATrustVerifyUrl(url: HttpUrl, portalBase: String = DEFAULT_PORTAL_BASE): Boolean {
            if (!isATrustPortalUrl(url, portalBase)) return false
            return url.encodedPath.lowercase().startsWith("/controller/v1/public/verify")
        }

        fun isATrustLoginRedirect(
            url: HttpUrl,
            portalBase: String = DEFAULT_PORTAL_BASE,
            casBase: String = DEFAULT_CAS_BASE
        ): Boolean {
            val path = url.encodedPath.lowercase()
            val casParsed = casBase.trim().toHttpUrlOrNull()
            if (casParsed != null && effectiveAuthority(url) == effectiveAuthority(casParsed)) {
                if (path.contains("/authserver/login") || path.contains("/reauthcheck/")) return true
            }
            if (url.host.equals("auth.hrbust.edu.cn", ignoreCase = true) && path.contains("/authserver/")) {
                return true
            }
            if (!isATrustPortalUrl(url, portalBase)) return false
            if (path.startsWith("/portal/shortcut.html")) {
                val dest = url.queryParameter("dest").orEmpty().lowercase()
                if (dest.contains("login")) return true
                if (!url.queryParameter("appUrl").isNullOrEmpty() && url.queryParameter("source").isNullOrEmpty()) {
                    return true
                }
            }
            return path == "/portal" ||
                path == "/portal/" ||
                path.startsWith("/portal/index.html") ||
                path.startsWith("/passport/v1/auth/cas")
        }

        /** 判断 HTML 响应体是否为深信服 aTrust 门户壳页或统一身份认证登录页（非教务登录页）。 */
        fun looksLikeATrustPortalHtml(html: String): Boolean {
            if (html.isBlank()) return false
            // 教务原生登录页不属于 aTrust 门户壳
            if (html.contains("j_acegi_security_check", ignoreCase = true)) return false
            val lower = html.lowercase()
            return lower.contains("/portal/#!/login") ||
                lower.contains("sdpbrowserclient") ||
                lower.contains("passport/v1/public/authconfig") ||
                (lower.contains("atrust") && (lower.contains("portal") || lower.contains("sangfor") || lower.contains("深信服"))) ||
                (lower.contains("pwdencryptsalt") && lower.contains("authserver"))
        }

        /**
         * 金智（Wisedu）统一身份认证 AES-128-CBC 密码加密：
         * `Base64(AES_CBC_PKCS5(key=trim(salt), iv=rand16, plain=rand64 + password))`
         */
        fun encryptCasPassword(
            password: String,
            salt: String,
            random: SecureRandom = SecureRandom()
        ): String {
            val keyStr = salt.trim()
            if (keyStr.isEmpty()) {
                throw IllegalStateException("统一身份认证加密盐为空，拒绝以明文提交密码")
            }
            val keyBytes = keyStr.toByteArray(Charsets.UTF_8)
            require(keyBytes.size == 16 || keyBytes.size == 24 || keyBytes.size == 32) {
                "统一身份认证加密盐长度异常（${keyBytes.size} 字节）"
            }
            val prefix = randomAesString(64, random)
            val ivStr = randomAesString(16, random)
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                IvParameterSpec(ivStr.toByteArray(Charsets.UTF_8))
            )
            val encrypted = cipher.doFinal((prefix + password).toByteArray(Charsets.UTF_8))
            return Base64.getEncoder().encodeToString(encrypted)
        }

        private fun randomAesString(length: Int, random: SecureRandom): String {
            val sb = StringBuilder(length)
            repeat(length) {
                sb.append(AES_CHARS[random.nextInt(AES_CHARS.length)])
            }
            return sb.toString()
        }

        private fun randomTraceId(): String {
            val bytes = ByteArray(16)
            SecureRandom().nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }

    data class LoginChallenge(
        val serviceUrl: String,
        val loginUrl: String,
        val salt: String,
        val execution: String,
        val lt: String = "",
        val alreadyRedirectedCallbackUrl: String = ""
    )

    data class MfaChallenge(
        val service: String,
        val reAuthType: String,
        val isMultifactor: String,
        val username: String,
        val maskedPhone: String = "",
        val supportedSms: Boolean = false,
        val authCodeTypeName: String = "reAuthDynamicCodeType",
        val viewUrl: String = ""
    )

    data class SmsResult(
        val mobile: String,
        val message: String,
        val cooldownSeconds: Int
    )

    data class ATrustStatus(
        val connected: Boolean = false,
        val hasPortalSession: Boolean = false,
        val hasWebProxyToken: Boolean = false,
        val username: String = "",
        val detail: String = ""
    )

    sealed class LoginOutcome {
        data class Done(
            val status: ATrustStatus,
            val message: String = "校园 VPN（aTrust）已连接"
        ) : LoginOutcome()

        data class NeedCaptcha(
            val challenge: LoginChallenge,
            val captchaBytes: ByteArray,
            val message: String = "统一身份认证需要输入图片验证码"
        ) : LoginOutcome()

        data class NeedMfa(
            val challenge: MfaChallenge,
            val message: String = "统一身份认证要求短信验证码二次验证"
        ) : LoginOutcome()

        data class FallbackBrowser(
            val reason: String,
            val portalUrl: String
        ) : LoginOutcome()
    }

    private val portalBase = portalOrigin.trim().trimEnd('/').ifEmpty { DEFAULT_PORTAL_BASE }
    private val casBase = casOrigin.trim().trimEnd('/').ifEmpty { DEFAULT_CAS_BASE }
    private val webProxyBase = AcademicHttpClient.normalizeBaseUrl(academicBaseUrl)
    private val portalHost = portalBase.toHttpUrl().host
    private val webProxyHost = webProxyBase.toHttpUrl().host

    private val json = Json { ignoreUnknownKeys = true }

    /** 仅存活于单次 CAS 登录流程的临时 Cookie 容器，不污染持久化 `atrust_cookies.json`。 */
    private class EphemeralCookieJar : CookieJar {
        private data class Key(val name: String, val domain: String, val path: String)
        private val store = ConcurrentHashMap<Key, Cookie>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val now = System.currentTimeMillis()
            for (c in cookies) {
                val key = Key(c.name, ATrustCookieJar.normalizeDomain(c.domain), c.path)
                if (c.expiresAt <= now) store.remove(key) else store[key] = c
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            return store.values.filter { c ->
                c.expiresAt > now &&
                    (!c.secure || url.isHttps) &&
                    ATrustCookieJar.domainMatches(url.host, c.domain, c.hostOnly) &&
                    ATrustCookieJar.pathMatches(url.encodedPath, c.path)
            }.sortedByDescending { it.path.length }
        }

        fun clear() {
            store.clear()
        }
    }

    private val casJar = EphemeralCookieJar()

    private val compositeJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            if (isATrustPortalUrl(url, portalBase) || isATrustHost(url.host) || url.host.equals(webProxyHost, ignoreCase = true)) {
                val gateway = cookies.filter {
                    !it.name.equals("JSESSIONID", ignoreCase = true) &&
                        (isATrustPortalUrl(url, portalBase) || ATrustCookieJar.isGatewayCookieName(it.name))
                }
                if (gateway.isNotEmpty()) cookieJar.saveFromResponse(url, gateway)
            } else {
                casJar.saveFromResponse(url, cookies)
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val combined = LinkedHashMap<Triple<String, String, String>, Cookie>()
            for (c in casJar.loadForRequest(url)) {
                combined[Triple(c.name, c.domain, c.path)] = c
            }
            for (c in cookieJar.loadForRequest(url)) {
                combined[Triple(c.name, c.domain, c.path)] = c
            }
            return combined.values.toList()
        }
    }

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .cookieJar(compositeJar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val statusScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val disconnectCounter = AtomicLong(0L)

    private val _statusFlow = MutableStateFlow(
        if (cookieJar.isLoaded()) snapshotLocalStatus() else ATrustStatus()
    )
    val statusFlow: StateFlow<ATrustStatus> = _statusFlow.asStateFlow()

    init {
        if (!cookieJar.isLoaded()) {
            statusScope.launch {
                cookieJar.awaitLoaded()
                val loaded = snapshotLocalStatus()
                // Only apply initial disk snapshot if status has not already been updated explicitly
                _statusFlow.compareAndSet(ATrustStatus(), loaded)
            }
        }
    }

    fun disconnectEpoch(): Long = disconnectCounter.get()

    fun portalOrigin(): String = portalBase
    fun academicBaseUrl(): String = webProxyBase

    fun snapshotLocalStatus(detail: String = ""): ATrustStatus {
        val hasPortal = cookieJar.hasPortalSession(portalHost)
        val hasProxy = cookieJar.hasWebProxyToken(webProxyHost)
        return ATrustStatus(
            connected = hasPortal || hasProxy,
            hasPortalSession = hasPortal,
            hasWebProxyToken = hasProxy,
            username = cookieJar.username(),
            detail = detail
        )
    }

    fun refreshLocalStatus(detail: String = ""): ATrustStatus {
        val next = snapshotLocalStatus(detail)
        _statusFlow.value = next
        return next
    }

    fun markDisconnected(reason: String = "校外 aTrust 会话已过期，请重新连接") {
        disconnectCounter.incrementAndGet()
        _statusFlow.value = ATrustStatus(
            connected = false,
            hasPortalSession = false,
            hasWebProxyToken = false,
            username = cookieJar.username(),
            detail = reason
        )
    }

    private fun buildServiceUrl(): String {
        val parsed = portalBase.toHttpUrl()
        val hostPart = if (parsed.isHttps && parsed.port == 443) {
            "${parsed.host}:443"
        } else if ((parsed.scheme == "http" && parsed.port == 80) || (parsed.isHttps && parsed.port == 443)) {
            parsed.host
        } else {
            "${parsed.host}:${parsed.port}"
        }
        return "${parsed.scheme}://$hostPart/passport/v1/auth/cas?sfDomain=${urlEncode(sfDomain)}"
    }

    private fun currentTraceId(): String =
        cookieJar.cookieValue("straceid", portalHost)?.takeIf { it.isNotBlank() } ?: randomTraceId()

    private data class HttpResult(
        val code: Int,
        val location: String?,
        val contentType: String?,
        val csrfHeader: String?,
        val body: ByteArray
    )

    private fun execute(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        form: Map<String, String>? = null,
        jsonBody: String? = null
    ): HttpResult {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .header("Cache-Control", "no-store")
        for ((k, v) in headers) {
            builder.header(k, v)
        }
        when {
            method == "POST" && jsonBody != null -> {
                builder.post(jsonBody.toRequestBody("application/json; charset=UTF-8".toMediaType()))
            }
            method == "POST" -> {
                val formBuilder = FormBody.Builder()
                if (form != null) {
                    for ((k, v) in form) {
                        formBuilder.add(k, v)
                    }
                }
                builder.post(formBuilder.build())
            }
            else -> builder.get()
        }
        httpClient.newCall(builder.build()).execute().use { resp ->
            val bytes = resp.body?.bytes() ?: ByteArray(0)
            return HttpResult(
                code = resp.code,
                location = resp.header("Location"),
                contentType = resp.header("Content-Type"),
                csrfHeader = resp.header("x-csrf-token"),
                body = bytes
            )
        }
    }

    /** 初始化一次全新的 aTrust + CAS 登录流程，获取加密盐与 execution 参数。 */
    suspend fun beginLogin(): LoginChallenge = withContext(Dispatchers.IO) {
        casJar.clear()

        val initUrl = "$portalBase/passport/v1/public/authConfig?needTicket=1&$CLIENT_QUERY"
        try {
            execute(
                method = "GET",
                url = initUrl,
                headers = mapOf(
                    "x-sdp-traceid" to randomTraceId(),
                    "Accept" to "application/json, text/plain, */*"
                )
            )
        } catch (e: IOException) {
            throw IOException("无法连接校园 VPN 门户（$portalHost）：${e.message}", e)
        }

        val serviceUrl = buildServiceUrl()
        val loginUrl = "$casBase/authserver/login?service=${urlEncode(serviceUrl)}"
        val resp = try {
            execute(
                method = "GET",
                url = loginUrl,
                headers = mapOf("Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            )
        } catch (e: IOException) {
            throw IOException("无法连接统一身份认证中心（${casBase.toHttpUrl().host}）：${e.message}", e)
        }

        if (isRedirect(resp.code) && !resp.location.isNullOrBlank()) {
            val resolved = loginUrl.toHttpUrl().resolve(resp.location)?.toString().orEmpty()
            if (resolved.isNotEmpty()) {
                return@withContext LoginChallenge(
                    serviceUrl = serviceUrl,
                    loginUrl = loginUrl,
                    salt = "",
                    execution = "",
                    alreadyRedirectedCallbackUrl = resolved
                )
            }
        }
        if (resp.code >= 400) {
            throw IOException("统一身份认证登录页返回异常（HTTP ${resp.code}）")
        }
        parseCasLoginPage(resp.body.toString(Charsets.UTF_8), serviceUrl, loginUrl)
    }

    suspend fun checkNeedCaptcha(username: String): Boolean = withContext(Dispatchers.IO) {
        val user = username.trim()
        if (user.isEmpty()) return@withContext false
        val endpoint = "$casBase/authserver/checkNeedCaptcha.htl?username=${urlEncode(user)}&_=${System.currentTimeMillis()}"
        val resp = runCatching {
            execute(
                method = "GET",
                url = endpoint,
                headers = mapOf(
                    "X-Requested-With" to "XMLHttpRequest",
                    "Accept" to "application/json, text/javascript, */*; q=0.01"
                )
            )
        }.getOrNull() ?: return@withContext false
        if (resp.code >= 400) return@withContext false
        val text = resp.body.toString(Charsets.UTF_8).trim()
        if (text.equals("true", ignoreCase = true)) return@withContext true
        runCatching {
            json.parseToJsonElement(text).jsonObject["isNeed"]?.jsonPrimitive?.booleanOrNull == true
        }.getOrDefault(false)
    }

    suspend fun fetchCaptcha(): ByteArray = withContext(Dispatchers.IO) {
        val endpoint = "$casBase/authserver/getCaptcha.htl?_t=${System.currentTimeMillis()}"
        val resp = execute(
            method = "GET",
            url = endpoint,
            headers = mapOf("Accept" to "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
        )
        if (resp.code >= 400 || resp.body.isEmpty()) {
            throw IOException("获取统一身份认证验证码失败（HTTP ${resp.code}）")
        }
        resp.body
    }

    suspend fun submitPassword(
        username: String,
        password: String,
        captcha: String = "",
        challenge: LoginChallenge? = null
    ): LoginOutcome = withContext(Dispatchers.IO) {
        val user = username.trim()
        if (user.isEmpty()) throw IOException("请输入统一身份认证学工号")
        if (password.isEmpty()) throw IOException("请输入统一身份认证密码")

        val active = if (challenge == null || (challenge.execution.isEmpty() && challenge.alreadyRedirectedCallbackUrl.isEmpty())) {
            beginLogin()
        } else {
            challenge
        }

        if (active.alreadyRedirectedCallbackUrl.isNotEmpty()) {
            return@withContext followCasRedirect(active.loginUrl, active.alreadyRedirectedCallbackUrl, active.serviceUrl, user)
        }

        val trimmedCaptcha = captcha.trim()
        if (trimmedCaptcha.isEmpty() && checkNeedCaptcha(user)) {
            val img = fetchCaptcha()
            return@withContext LoginOutcome.NeedCaptcha(
                challenge = active,
                captchaBytes = img,
                message = "统一身份认证需要输入图片验证码"
            )
        }

        val encryptedPwd = encryptCasPassword(password, active.salt)
        val form = linkedMapOf(
            "username" to user,
            "password" to encryptedPwd,
            "captcha" to trimmedCaptcha,
            "_eventId" to "submit",
            "cllt" to "userNameLogin",
            "dllt" to "generalLogin",
            "lt" to active.lt,
            "execution" to active.execution
        )
        val resp = execute(
            method = "POST",
            url = active.loginUrl,
            headers = mapOf(
                "Origin" to casBase,
                "Referer" to active.loginUrl,
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
            ),
            form = form
        )

        if (isRedirect(resp.code) && !resp.location.isNullOrBlank()) {
            return@withContext followCasRedirect(active.loginUrl, resp.location, active.serviceUrl, user)
        }

        val html = resp.body.toString(Charsets.UTF_8)
        val refreshed = runCatching {
            parseCasLoginPage(html, active.serviceUrl, active.loginUrl)
        }.getOrDefault(active)
        val errTip = extractCasErrorTip(html)
        val needCaptcha = errTip.contains("验证码") || checkNeedCaptcha(user)
        if (needCaptcha) {
            val img = runCatching { fetchCaptcha() }.getOrDefault(ByteArray(0))
            return@withContext LoginOutcome.NeedCaptcha(
                challenge = refreshed,
                captchaBytes = img,
                message = errTip.ifBlank { "统一身份认证需要输入图片验证码" }
            )
        }
        throw IOException(errTip.ifBlank { "统一身份认证登录失败（HTTP ${resp.code}），请检查学工号与密码" })
    }

    internal fun followCasRedirect(
        baseUrl: String,
        location: String,
        serviceUrl: String,
        username: String
    ): LoginOutcome {
        val portalParsed = portalBase.toHttpUrlOrNull()
        val casParsed = casBase.toHttpUrlOrNull()
        val requireHttps = portalParsed?.isHttps == true || casParsed?.isHttps == true
        var currentBase = baseUrl
        var nextLoc = location.trim()
        repeat(6) {
            if (nextLoc.isEmpty()) return@repeat
            val resolved = currentBase.toHttpUrl().resolve(nextLoc)
                ?: throw IOException("解析认证跳转地址失败")
            if (requireHttps && !resolved.isHttps) {
                throw IOException("拒绝不安全的认证降级跳转（HTTP）")
            }
            val lowerPath = resolved.encodedPath.lowercase()
            val isPortal = portalParsed != null && effectiveAuthority(resolved) == effectiveAuthority(portalParsed)
            val isCas = casParsed != null && effectiveAuthority(resolved) == effectiveAuthority(casParsed)
            if (isCas && lowerPath.contains("/reauthcheck/")) {
                return loadMfaChallenge(resolved.toString(), serviceUrl, username)
            }
            if (isPortal && lowerPath.startsWith("/passport/v1/auth/cas")) {
                return completeATrustCallback(resolved.toString(), username)
            }
            if (!isPortal && !isCas) {
                return LoginOutcome.FallbackBrowser(
                    reason = "统一身份认证跳转至非预期域名（${resolved.host}），请改用内置浏览器完成登录",
                    portalUrl = portalBase
                )
            }
            val resp = execute(
                method = "GET",
                url = resolved.toString(),
                headers = mapOf("Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            )
            if (!isRedirect(resp.code)) {
                return LoginOutcome.FallbackBrowser(
                    reason = "统一身份认证跳转至未预期的验证页，请改用浏览器登录 aTrust",
                    portalUrl = portalBase
                )
            }
            currentBase = resolved.toString()
            nextLoc = resp.location.orEmpty().trim()
        }
        return LoginOutcome.FallbackBrowser(
            reason = "统一身份认证跳转至未预期的验证页，请改用浏览器登录 aTrust",
            portalUrl = portalBase
        )
    }

    private fun loadMfaChallenge(
        viewUrl: String,
        fallbackService: String,
        username: String
    ): LoginOutcome {
        val resp = execute(
            method = "GET",
            url = viewUrl,
            headers = mapOf("Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        )
        if (resp.code >= 400) {
            throw IOException("二次验证页面返回异常（HTTP ${resp.code}）")
        }
        val mfa = parseReAuthPage(resp.body.toString(Charsets.UTF_8), viewUrl, fallbackService, username)
        if (!mfa.supportedSms) {
            return LoginOutcome.FallbackBrowser(
                reason = "当前账号触发了非短信二次验证（类型 ${mfa.reAuthType.ifBlank { "未知" }}），请改用内置浏览器完成 aTrust 登录",
                portalUrl = portalBase
            )
        }
        return LoginOutcome.NeedMfa(challenge = mfa)
    }

    suspend fun sendSmsCode(challenge: MfaChallenge): SmsResult = withContext(Dispatchers.IO) {
        if (challenge.username.isBlank()) throw IOException("缺少二次验证上下文，请重新提交账号密码")
        if (!challenge.supportedSms) throw IOException("当前二次验证方式不是短信验证码，请改用浏览器登录")

        val authCodeType = challenge.authCodeTypeName.ifBlank { "reAuthDynamicCodeType" }
        val endpoint = "$casBase/authserver/dynamicCode/getDynamicCodeByReauth.do"
        val resp = execute(
            method = "POST",
            url = endpoint,
            headers = mapOf(
                "X-Requested-With" to "XMLHttpRequest",
                "Origin" to casBase,
                "Referer" to challenge.viewUrl.ifBlank { "$casBase/authserver/reAuthCheck/reAuthLoginView.do" },
                "Accept" to "application/json, text/javascript, */*; q=0.01"
            ),
            form = mapOf(
                "userName" to challenge.username.trim(),
                "authCodeTypeName" to authCodeType
            )
        )
        if (resp.code >= 400) {
            throw IOException("短信验证码接口返回异常（HTTP ${resp.code}）")
        }
        val obj = runCatching {
            json.parseToJsonElement(resp.body.toString(Charsets.UTF_8)).jsonObject
        }.getOrElse { throw IOException("解析短信接口响应失败", it) }

        val res = obj.stringField("res").lowercase()
        val returnMsg = obj.stringField("returnMessage").ifBlank { obj.stringField("msg") }
        if (res != "success" && res != "ok") {
            throw IOException(returnMsg.ifBlank { "短信验证码发送失败，请稍后重试" })
        }
        val mobile = obj.stringField("mobile").ifBlank { challenge.maskedPhone }
        val cooldown = obj["codeTime"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: 120
        SmsResult(
            mobile = mobile,
            message = returnMsg.ifBlank { "短信验证码已发送" },
            cooldownSeconds = cooldown
        )
    }

    suspend fun submitSmsCode(
        challenge: MfaChallenge,
        code: String,
        skipTmpReAuth: Boolean = true
    ): LoginOutcome = withContext(Dispatchers.IO) {
        val trimmedCode = code.trim()
        if (trimmedCode.isEmpty()) throw IOException("请输入短信验证码")

        val service = challenge.service.ifBlank { buildServiceUrl() }
        val submitUrl = "$casBase/authserver/reAuthCheck/reAuthSubmit.do"
        val resp = execute(
            method = "POST",
            url = submitUrl,
            headers = mapOf(
                "X-Requested-With" to "XMLHttpRequest",
                "Origin" to casBase,
                "Referer" to challenge.viewUrl.ifBlank { "$casBase/authserver/reAuthCheck/reAuthLoginView.do" },
                "Accept" to "application/json, text/javascript, */*; q=0.01"
            ),
            form = linkedMapOf(
                "service" to service,
                "reAuthType" to challenge.reAuthType.ifBlank { "3" },
                "isMultifactor" to challenge.isMultifactor.ifBlank { "true" },
                "password" to "",
                "dynamicCode" to trimmedCode,
                "uuid" to "",
                "answer1" to "",
                "answer2" to "",
                "otpCode" to "",
                "skipTmpReAuth" to if (skipTmpReAuth) "true" else "false"
            )
        )
        if (resp.code >= 400) {
            throw IOException("短信验证码校验接口返回异常（HTTP ${resp.code}）")
        }
        val obj = runCatching {
            json.parseToJsonElement(resp.body.toString(Charsets.UTF_8)).jsonObject
        }.getOrElse { throw IOException("解析短信验证响应失败", it) }

        val resultCode = obj.stringField("code")
        if (!resultCode.equals("reAuth_success", ignoreCase = true) &&
            !resultCode.contains("success", ignoreCase = true)
        ) {
            throw IOException(obj.stringField("msg").ifBlank { "短信验证码错误或已过期" })
        }

        val retryUrl = "$casBase/authserver/login?service=${urlEncode(service)}"
        val retryResp = execute(
            method = "GET",
            url = retryUrl,
            headers = mapOf("Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        )
        if (!isRedirect(retryResp.code) || retryResp.location.isNullOrBlank()) {
            throw IOException("短信认证已通过，但未能获取 aTrust 登录票据（HTTP ${retryResp.code}）")
        }
        followCasRedirect(retryUrl, retryResp.location, service, challenge.username)
    }

    internal fun completeATrustCallback(callbackUrl: String, username: String): LoginOutcome {
        val cbResp = execute(
            method = "GET",
            url = callbackUrl,
            headers = mapOf("Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        )
        if (cbResp.code >= 400) {
            throw IOException("aTrust 回调返回异常（HTTP ${cbResp.code}）")
        }

        var envTicket = ""
        if (!cbResp.location.isNullOrBlank()) {
            val resolved = callbackUrl.toHttpUrl().resolve(cbResp.location)
            if (resolved != null && isATrustLoginRedirect(resolved, portalBase, casBase)) {
                markDisconnected("aTrust 回调未完成登录，已跳转回门户登录页")
                throw VpnExpiredException("aTrust 登录回调失败，请重新登录")
            }
            val rawData = resolved?.queryParameter("data").orEmpty().trim()
            if (rawData.isNotEmpty()) {
                envTicket = runCatching {
                    json.parseToJsonElement(rawData).jsonObject.stringField("ticket")
                }.getOrDefault("")
            }
        }

        val traceId = currentTraceId()
        // 关键协议约束：必须携带 mod=1，否则 aTrust 会重置刚刚建立的 sid 会话！
        val authCfgUrl = "$portalBase/passport/v1/public/authConfig?mod=1&$CLIENT_QUERY"
        val cfgResp = execute(
            method = "GET",
            url = authCfgUrl,
            headers = mapOf(
                "x-sdp-traceid" to traceId,
                "Referer" to "$portalBase/portal/shortcut.html",
                "Accept" to "application/json, text/plain, */*"
            )
        )
        if (cfgResp.code >= 400) {
            throw IOException("读取 aTrust 会话配置异常（HTTP ${cfgResp.code}）")
        }
        val csrfToken = runCatching {
            json.parseToJsonElement(cfgResp.body.toString(Charsets.UTF_8))
                .jsonObject["data"]?.jsonObject?.stringField("csrfToken").orEmpty()
        }.getOrDefault("").ifBlank { cfgResp.csrfHeader.orEmpty().trim() }

        if (envTicket.isNotEmpty()) {
            val deviceId = cookieJar.deviceId()
            val envPayload = buildJsonObject {
                put("ticket", envTicket)
                put("deviceId", deviceId)
                put("env", buildJsonObject {
                    put("endpoint", buildJsonObject {
                        put("device_id", deviceId)
                        put("device", buildJsonObject { put("type", "browser") })
                    })
                })
            }.toString()
            val reportUrl = "$portalBase/controller/v1/public/reportEnv?$CLIENT_QUERY"
            val repResp = execute(
                method = "POST",
                url = reportUrl,
                headers = mapOf(
                    "x-csrf-token" to csrfToken,
                    "x-sdp-traceid" to traceId,
                    "Origin" to portalBase,
                    "Referer" to "$portalBase/portal/shortcut.html",
                    "Accept" to "application/json, text/plain, */*"
                ),
                jsonBody = envPayload
            )
            if (repResp.code >= 400) {
                throw IOException("上报 aTrust 浏览器环境失败（HTTP ${repResp.code}）")
            }
            val repObj = runCatching {
                json.parseToJsonElement(repResp.body.toString(Charsets.UTF_8)).jsonObject
            }.getOrElse {
                throw IOException("解析 aTrust 环境上报响应失败", it)
            }
            val repCode = repObj["code"]?.jsonPrimitive?.intOrNull ?: -1
            if (repCode != 0) {
                val msg = repObj.stringField("message").ifBlank { "请重试" }
                throw IOException("上报 aTrust 环境被拒绝（$repCode）：$msg")
            }
        }

        val checkUrl = "$portalBase/passport/v1/auth/authCheck?$CLIENT_QUERY"
        val chkResp = execute(
            method = "GET",
            url = checkUrl,
            headers = mapOf(
                "x-csrf-token" to csrfToken,
                "x-sdp-traceid" to traceId,
                "Referer" to "$portalBase/portal/shortcut.html",
                "Accept" to "application/json, text/plain, */*"
            )
        )
        if (chkResp.code >= 400) {
            throw IOException("aTrust 在线确认失败（HTTP ${chkResp.code}）")
        }
        val chkObj = runCatching {
            json.parseToJsonElement(chkResp.body.toString(Charsets.UTF_8)).jsonObject
        }.getOrElse { throw IOException("解析 aTrust 在线确认响应失败", it) }

        val chkCode = chkObj["code"]?.jsonPrimitive?.intOrNull ?: -1
        if (chkCode != 0) {
            val msg = chkObj.stringField("message").ifBlank { "请重试" }
            throw IOException("aTrust 认证确认失败（$chkCode）：$msg")
        }
        val dataObj = chkObj["data"]?.jsonObject
        val nextService = dataObj?.stringField("nextService").orEmpty()
        val isOnline = dataObj?.get("onlineInfo")?.jsonObject?.get("isOnline")?.jsonPrimitive?.booleanOrNull == true
        if (!isOnline) {
            if (nextService.isNotEmpty()) {
                return LoginOutcome.FallbackBrowser(
                    reason = "aTrust 网关要求额外认证步骤（$nextService），请改用内置浏览器完成登录",
                    portalUrl = portalBase
                )
            }
            throw IOException("aTrust 认证未处于在线状态，请重新登录或改用内置浏览器")
        }

        if (username.isNotBlank()) {
            cookieJar.setUsername(username)
        }
        ensureWebProxyTokenBlocking()
        val status = refreshLocalStatus("校园 VPN（aTrust）已连接")
        return LoginOutcome.Done(status = status)
    }

    /** 沿泛域名教务入口自动跟进 `/controller/v1/public/verify` 换取或续签 `sdp_user_token`。 */
    suspend fun ensureWebProxyToken(): Boolean = withContext(Dispatchers.IO) {
        ensureWebProxyTokenBlocking()
    }

    private fun ensureWebProxyTokenBlocking(): Boolean {
        var current = webProxyBase
        repeat(10) {
            val resp = execute(
                method = "GET",
                url = current,
                headers = mapOf("Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            )
            if (isRedirect(resp.code)) {
                val loc = resp.location.orEmpty().trim()
                if (loc.isEmpty()) return@repeat
                val resolved = current.toHttpUrl().resolve(loc)
                    ?: throw IOException("解析代理跳转地址失败")
                if (isATrustLoginRedirect(resolved, portalBase, casBase)) {
                    markDisconnected()
                    throw VpnExpiredException()
                }
                val host = resolved.host.lowercase()
                if (!isATrustPortalUrl(resolved, portalBase) &&
                    !host.equals(webProxyHost, ignoreCase = true) &&
                    !isATrustHost(host)
                ) {
                    throw IOException("代理跳转到未知域名（$host）")
                }
                current = resolved.toString()
            } else {
                val parsedCurrent = current.toHttpUrlOrNull()
                if (parsedCurrent != null && isATrustPortalUrl(parsedCurrent, portalBase)) {
                    markDisconnected()
                    throw VpnExpiredException()
                }
                if (looksLikeATrustPortalHtml(resp.body.toString(Charsets.UTF_8))) {
                    markDisconnected()
                    throw VpnExpiredException()
                }
                if (!cookieJar.hasAnyGatewaySession(portalHost, webProxyHost)) {
                    markDisconnected()
                    throw VpnExpiredException()
                }
                refreshLocalStatus()
                return cookieJar.hasWebProxyToken(webProxyHost)
            }
        }
        markDisconnected()
        throw VpnExpiredException()
    }

    /** 检查当前保存的 aTrust 会话是否仍在线（始终携带 `mod=1`，绝不重置会话）。 */
    suspend fun checkOnline(): ATrustStatus = withContext(Dispatchers.IO) {
        if (!cookieJar.hasAnyGatewaySession(portalHost, webProxyHost)) {
            val off = ATrustStatus(connected = false, username = cookieJar.username(), detail = "未连接校外 aTrust")
            _statusFlow.value = off
            return@withContext off
        }

        val authCfgUrl = "$portalBase/passport/v1/public/authConfig?mod=1&$CLIENT_QUERY"
        val resp = runCatching {
            execute(
                method = "GET",
                url = authCfgUrl,
                headers = mapOf(
                    "x-sdp-traceid" to currentTraceId(),
                    "Accept" to "application/json, text/plain, */*"
                )
            )
        }.getOrNull()

        if (resp != null && resp.code == 200) {
            val isLogin = runCatching {
                val el = json.parseToJsonElement(resp.body.toString(Charsets.UTF_8))
                    .jsonObject["data"]?.jsonObject?.get("isLogin")
                isTruthyLogin(el)
            }.getOrDefault(false)
            if (isLogin) {
                if (!cookieJar.hasWebProxyToken(webProxyHost)) {
                    try {
                        ensureWebProxyTokenBlocking()
                    } catch (_: VpnExpiredException) {
                        val off = ATrustStatus(connected = false, username = cookieJar.username(), detail = "aTrust 会话已过期")
                        _statusFlow.value = off
                        return@withContext off
                    }
                }
                val online = refreshLocalStatus("校园 VPN（aTrust）在线")
                return@withContext online
            }
        }

        if (cookieJar.hasWebProxyToken(webProxyHost)) {
            val ok = runCatching { ensureWebProxyTokenBlocking() }.isSuccess
            if (ok) {
                return@withContext refreshLocalStatus("校园 VPN（aTrust）在线")
            }
        }

        val expired = ATrustStatus(
            connected = false,
            hasPortalSession = false,
            hasWebProxyToken = false,
            username = cookieJar.username(),
            detail = "校外 aTrust 会话已过期，请重新连接"
        )
        _statusFlow.value = expired
        expired
    }

    /** 注销 aTrust 门户会话并清空本地网关 Cookie 与 WebView Cookie（不影响教务会话 Cookie）。 */
    suspend fun logout() = withContext(Dispatchers.IO) {
        disconnectCounter.incrementAndGet()
        try {
            if (cookieJar.hasPortalSession(portalHost)) {
                val traceId = currentTraceId()
                val csrf = runCatching {
                    val cfgResp = execute(
                        method = "GET",
                        url = "$portalBase/passport/v1/public/authConfig?mod=1&$CLIENT_QUERY",
                        headers = mapOf(
                            "x-sdp-traceid" to traceId,
                            "Accept" to "application/json, text/plain, */*"
                        )
                    )
                    json.parseToJsonElement(cfgResp.body.toString(Charsets.UTF_8))
                        .jsonObject["data"]?.jsonObject?.stringField("csrfToken").orEmpty()
                        .ifBlank { cfgResp.csrfHeader.orEmpty() }
                }.getOrDefault("")

                runCatching {
                    execute(
                        method = "POST",
                        url = "$portalBase/passport/v1/auth/logout?$CLIENT_QUERY",
                        headers = mapOf(
                            "x-csrf-token" to csrf,
                            "x-sdp-traceid" to traceId,
                            "Origin" to portalBase,
                            "Referer" to "$portalBase/portal/",
                            "Accept" to "application/json, text/plain, */*"
                        ),
                        jsonBody = "{}"
                    )
                }
            }
        } finally {
            casJar.clear()
            cookieJar.clear()
            clearWebViewATrustCookies()
            disconnectCounter.incrementAndGet()
            _statusFlow.value = ATrustStatus(connected = false, detail = "已断开校外 aTrust")
        }
    }

    internal fun clearWebViewATrustCookies() {
        val cookieNames = linkedSetOf(
            "sdp_user_token",
            "sid",
            "sid.sig",
            "sid-legacy",
            "sid-legacy.sig",
            "straceid",
            "straceid.sig"
        ).apply { addAll(ATrustCookieJar.GATEWAY_COOKIE_NAMES) }

        val origins = buildSet {
            add(portalBase.trimEnd('/') + "/")
            add(webProxyBase)
            webProxyBase.toHttpUrlOrNull()?.let { u ->
                val isDefaultPort = (u.scheme == "http" && u.port == 80) || (u.scheme == "https" && u.port == 443)
                add(if (isDefaultPort) "${u.scheme}://${u.host}/" else "${u.scheme}://${u.host}:${u.port}/")
                add("https://${u.host}/")
            }
            portalBase.toHttpUrlOrNull()?.let { u ->
                add("http://${u.host}/")
                add("https://${u.host}/")
            }
        }

        val domains = buildSet {
            val pHost = ATrustCookieJar.normalizeDomain(portalHost)
            val wHost = ATrustCookieJar.normalizeDomain(webProxyHost)
            if (pHost.isNotEmpty()) {
                add(pHost)
                add(".$pHost")
            }
            if (wHost.isNotEmpty()) {
                add(wHost)
            }
        }

        runCatching {
            val cookieManager = CookieManager.getInstance()
            for (origin in origins) {
                for (name in cookieNames) {
                    cookieManager.setCookie(origin, "$name=; Path=/; Max-Age=0")
                    cookieManager.setCookie(origin, "$name=; Path=/; Max-Age=0; Secure")
                    for (domain in domains) {
                        cookieManager.setCookie(origin, "$name=; Path=/; Domain=$domain; Max-Age=0")
                        cookieManager.setCookie(origin, "$name=; Path=/; Domain=$domain; Max-Age=0; Secure")
                    }
                }
            }
            cookieManager.flush()
        }
    }

    internal fun parseCasLoginPage(html: String, serviceUrl: String, loginUrl: String): LoginChallenge {
        val doc = Jsoup.parse(html, loginUrl)
        val form = doc.selectFirst("#pwdFromId")
            ?: doc.selectFirst("#casLoginForm")
            ?: doc.selectFirst("form[action*=login]")
            ?: doc.selectFirst("form")

        val casParsed = casBase.toHttpUrlOrNull()
        val action = form?.attr("action").orEmpty().trim()
        val postUrl = if (action.isNotEmpty()) {
            val resolved = loginUrl.toHttpUrl().resolve(action)
                ?: throw IOException("统一身份认证表单提交地址无效")
            if (resolved.username.isNotEmpty() || resolved.password.isNotEmpty()) {
                throw IOException("统一身份认证表单提交地址包含非法用户信息")
            }
            if (casParsed != null) {
                if (effectiveAuthority(resolved) != effectiveAuthority(casParsed)) {
                    throw IOException("统一身份认证表单提交地址非同源（${resolved.host}），已拒绝提交")
                }
                if (casParsed.isHttps && !resolved.isHttps) {
                    throw IOException("统一身份认证表单尝试降级为 HTTP，已拒绝提交")
                }
            }
            resolved.toString()
        } else {
            loginUrl
        }
        val salt = form?.selectFirst("input#pwdEncryptSalt")?.attr("value").orEmpty().trim()
            .ifEmpty { doc.selectFirst("input#pwdEncryptSalt")?.attr("value").orEmpty().trim() }
            .ifEmpty { SALT_SCRIPT_REGEX.find(html)?.groupValues?.getOrNull(1).orEmpty().trim() }
        val execution = form?.selectFirst("input[name=execution]")?.attr("value").orEmpty().trim()
            .ifEmpty { doc.selectFirst("input[name=execution]")?.attr("value").orEmpty().trim() }
        val lt = form?.selectFirst("input[name=lt]")?.attr("value").orEmpty().trim()
            .ifEmpty { doc.selectFirst("input[name=lt]")?.attr("value").orEmpty().trim() }

        if (salt.isEmpty()) {
            throw IOException("未能解析统一身份认证加密参数（pwdEncryptSalt），请稍后重试或改用浏览器登录")
        }
        if (execution.isEmpty()) {
            throw IOException("未能解析统一身份认证表单参数（execution），请稍后重试或改用浏览器登录")
        }
        return LoginChallenge(
            serviceUrl = serviceUrl,
            loginUrl = postUrl,
            salt = salt,
            execution = execution,
            lt = lt
        )
    }

    private fun extractCasErrorTip(html: String): String {
        val doc = Jsoup.parse(html)
        for (selector in listOf("#showErrorTip", "#formErrorTip", "#msg", ".auth_error")) {
            val text = doc.selectFirst(selector)?.text()?.trim().orEmpty()
            if (text.isNotEmpty()) return text
        }
        return ""
    }

    internal fun normalizeJsObjectToJson(rawJsObj: String): String {
        val sb = StringBuilder(rawJsObj.length + 16)
        var i = 0
        val n = rawJsObj.length
        while (i < n) {
            val ch = rawJsObj[i]
            when (ch) {
                '"' -> {
                    sb.append('"')
                    i++
                    while (i < n) {
                        val c = rawJsObj[i]
                        sb.append(c)
                        if (c == '\\' && i + 1 < n) {
                            i++
                            sb.append(rawJsObj[i])
                        } else if (c == '"') {
                            break
                        }
                        i++
                    }
                    i++
                }
                '\'' -> {
                    sb.append('"')
                    i++
                    while (i < n) {
                        val c = rawJsObj[i]
                        if (c == '\\' && i + 1 < n) {
                            val next = rawJsObj[i + 1]
                            if (next == '\'') {
                                sb.append('\'')
                            } else {
                                sb.append('\\').append(next)
                            }
                            i += 2
                        } else if (c == '"') {
                            sb.append("\\\"")
                            i++
                        } else if (c == '\'') {
                            break
                        } else {
                            sb.append(c)
                            i++
                        }
                    }
                    sb.append('"')
                    i++
                }
                '{', ',' -> {
                    sb.append(ch)
                    i++
                    val wsStart = i
                    while (i < n && rawJsObj[i].isWhitespace()) {
                        sb.append(rawJsObj[i])
                        i++
                    }
                    if (i < n && (rawJsObj[i].isLetter() || rawJsObj[i] == '_' || rawJsObj[i] == '$')) {
                        val idStart = i
                        while (i < n && (rawJsObj[i].isLetterOrDigit() || rawJsObj[i] == '_' || rawJsObj[i] == '$')) {
                            i++
                        }
                        var j = i
                        while (j < n && rawJsObj[j].isWhitespace()) j++
                        if (j < n && rawJsObj[j] == ':') {
                            sb.append('"').append(rawJsObj.substring(idStart, i)).append('"')
                            sb.append(rawJsObj.substring(i, j + 1))
                            i = j + 1
                        } else {
                            sb.append(rawJsObj.substring(idStart, i))
                        }
                    } else if (wsStart == i) {
                        // no-op
                    }
                }
                else -> {
                    sb.append(ch)
                    i++
                }
            }
        }
        return sb.toString()
    }

    internal fun parseReAuthPage(
        html: String,
        viewUrl: String,
        fallbackService: String,
        username: String
    ): MfaChallenge {
        val doc = Jsoup.parse(html, viewUrl)
        var service = fallbackService
        var reAuthType = ""
        var isMultifactor = "true"
        var parsedUser = username
        var authCodeType = "reAuthDynamicCodeType"

        val match = REAUTH_PARAMS_REGEX.find(html)
        if (match != null) {
            val rawJsObj = match.groupValues[1]
            val normalizedJson = normalizeJsObjectToJson(rawJsObj)
            runCatching {
                val obj = json.parseToJsonElement(normalizedJson).jsonObject
                obj.stringField("service").takeIf { it.isNotEmpty() }?.let { service = it }
                obj.stringField("reAuthType").takeIf { it.isNotEmpty() }?.let { reAuthType = it }
                obj.stringField("isMultifactor").takeIf { it.isNotEmpty() }?.let { isMultifactor = it }
                obj.stringField("userName").takeIf { it.isNotEmpty() }?.let { parsedUser = it }
                obj.stringField("authCodeTypeName").takeIf { it.isNotEmpty() }?.let { authCodeType = it }
            }
        }

        if (reAuthType.isEmpty()) {
            reAuthType = doc.selectFirst("input[name=reAuthType], #reAuthType")?.attr("value").orEmpty().trim()
        }
        val maskedPhone = doc.selectFirst("#phone, #mobile, .phone-num")?.text()?.trim().orEmpty()
            .ifEmpty { MASKED_PHONE_REGEX.find(html)?.value.orEmpty() }
        val supportsSms = reAuthType == "3" ||
            html.contains("getDynamicCodeByReauth", ignoreCase = true) ||
            doc.selectFirst("input[name=dynamicCode], #dynamicCode") != null

        return MfaChallenge(
            service = service,
            reAuthType = reAuthType.ifBlank { if (supportsSms) "3" else "" },
            isMultifactor = isMultifactor,
            username = parsedUser,
            maskedPhone = maskedPhone,
            supportedSms = supportsSms,
            authCodeTypeName = authCodeType,
            viewUrl = viewUrl
        )
    }

    private fun isRedirect(code: Int): Boolean = code in listOf(301, 302, 303, 307, 308)

    private fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun JsonObject.stringField(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

    private fun isTruthyLogin(element: JsonElement?): Boolean {
        val prim = element as? JsonPrimitive ?: return false
        prim.booleanOrNull?.let { return it }
        prim.intOrNull?.let { return it != 0 }
        val text = prim.contentOrNull?.trim()?.lowercase().orEmpty()
        return text == "true" || text == "1"
    }
}
