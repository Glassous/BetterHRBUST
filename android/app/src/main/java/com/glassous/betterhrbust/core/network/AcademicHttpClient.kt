package com.glassous.betterhrbust.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

/** Store endpoint paths without query parameters or credentials. */
class AcademicAccessDeniedException(val endpoint: String) : IOException("教务接口拒绝访问：您的权限不够")

class AcademicHttpClient(
    val cookieJar: SessionCookieJar = SessionCookieJar(),
    baseUrl: String = BASE_URL,
    val atrustCookieJar: ATrustCookieJar? = null,
    private val portalBaseUrl: String = ATrustClient.DEFAULT_PORTAL_BASE,
    private val casBaseUrl: String = ATrustClient.DEFAULT_CAS_BASE,
    private val aTrustModeOverride: Boolean? = null
) {
    companion object {
        const val BASE_URL = "http://jwzx.hrbust.edu.cn/academic/"
        const val OFFICIAL_BASE_URL = BASE_URL
        const val ATRUST_BASE_URL = ATrustClient.DEFAULT_WEBPROXY_BASE

        /** 教务在线登录后的门户入口页；直接请求 `/academic/` 会无条件 302 跳转至登录页。 */
        const val INDEX_URL = "${BASE_URL}index_new.jsp"

        /**
         * 教务处门户前缀：与教务同 host、不同 path。
         *
         * 门户是公开站（公告 / 新闻 / 资料下载），不需要登录态，正文为 UTF-8。
         * 复用同一个客户端是为了共用 Cookie 存储与重定向处理，而不是再开一条链路。
         */
        const val PORTAL_PATH_PREFIX = "/homepage/"

        private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        fun isATrustBase(raw: String): Boolean {
            val normalized = raw.trim()
            if (normalized.isEmpty()) return false
            val withScheme = if (normalized.startsWith("http://", true) || normalized.startsWith("https://", true)) {
                normalized
            } else {
                "http://$normalized"
            }
            val host = withScheme.toHttpUrlOrNull()?.host ?: return false
            return ATrustClient.isATrustHost(host)
        }

        fun isOfficialBase(raw: String): Boolean {
            val normalized = normalizeBaseUrl(raw)
            return normalized.equals(OFFICIAL_BASE_URL, ignoreCase = true)
        }

        /**
         * 规范化自定义教务根地址；若地址非法、协议非 HTTP(S) 或携带 userinfo（`user:pass@`）则返回 `null`。
         */
        fun normalizeBaseUrlOrNull(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            if (trimmed.contains("://") &&
                !trimmed.startsWith("http://", true) &&
                !trimmed.startsWith("https://", true)
            ) {
                return null
            }
            val candidate = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                trimmed
            } else {
                "http://$trimmed"
            }
            val parsed = candidate.toHttpUrlOrNull() ?: return null
            if (parsed.scheme != "http" && parsed.scheme != "https") return null
            if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
            if (parsed.host.isBlank()) return null
            if (parsed.host.equals(ATrustClient.DEFAULT_WEBPROXY_HOST, ignoreCase = true)) {
                return ATRUST_BASE_URL
            }
            val path = parsed.encodedPath
            val normalizedPath = when {
                path.isEmpty() || path == "/" -> "/academic/"
                path == "/academic" -> "/academic/"
                path.endsWith("/") -> path
                else -> "$path/"
            }
            return parsed.newBuilder()
                .username("")
                .password("")
                .encodedPath(normalizedPath)
                .query(null)
                .fragment(null)
                .build()
                .toString()
        }

        /**
         * 规范化教务根地址：
         * - 空串回退到校园网直连默认地址；
         * - 裸写或 HTTPS 的 `jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn` 强制收敛为 `http://...:1080/academic/`；
         * - 自动剔除 userinfo（`user:pass@`）；
         * - 其余自定义地址保证以 `/academic/`（或非空末尾 `/`）收尾。
         */
        fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return OFFICIAL_BASE_URL
            val candidate = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                trimmed
            } else {
                "http://$trimmed"
            }
            val parsed = candidate.toHttpUrlOrNull() ?: return OFFICIAL_BASE_URL
            if (parsed.host.equals(ATrustClient.DEFAULT_WEBPROXY_HOST, ignoreCase = true)) {
                return ATRUST_BASE_URL
            }
            val path = parsed.encodedPath
            val normalizedPath = when {
                path.isEmpty() || path == "/" -> "/academic/"
                path == "/academic" -> "/academic/"
                path.endsWith("/") -> path
                else -> "$path/"
            }
            return parsed.newBuilder()
                .username("")
                .password("")
                .encodedPath(normalizedPath)
                .query(null)
                .fragment(null)
                .build()
                .toString()
        }
        /** 校园网直连与官方 aTrust 代理指向同一台教务后端，互为配对官方主机；第三方自定义镜像返回 null。 */
        internal fun pairedOfficialAcademicHost(host: String): String? = when {
            host.equals(ATrustClient.DEFAULT_WEBPROXY_HOST, ignoreCase = true) -> "jwzx.hrbust.edu.cn"
            host.equals("jwzx.hrbust.edu.cn", ignoreCase = true) -> ATrustClient.DEFAULT_WEBPROXY_HOST
            else -> null
        }
    }

    // 接入地址与轮次作为同一个对象发布。A → B → A 即便最终地址相同，
    // 也属于两次连接切换。
    private data class RequestScope(val baseUrl: String, val generation: Long)
    private val requestScopeLock = Any()
    @Volatile private var activeScope = RequestScope(normalizeBaseUrl(baseUrl), 0L)
    private val executingScope = ThreadLocal<RequestScope?>()
    private val activeBaseUrl: String get() = activeScope.baseUrl

    private fun requireCurrentRequest(): RequestScope {
        val scope = executingScope.get()
        if (scope == null || scope !== activeScope) {
            throw IOException("教务连接或登录轮次已切换，旧请求已丢弃")
        }
        return scope
    }

    // 本客户端使用同步 execute()，拦截器和 CookieJar 在调用者 IO 线程上运行。
    // 在进入 Dispatchers.IO 前捕获轮次，即便重定向、读响应或执行失败也恢复线程变量。
    private fun <T> withRequestScope(scope: RequestScope, action: () -> T): T {
        val previous = executingScope.get()
        executingScope.set(scope)
        try {
            requireCurrentRequest()
            val value = action()
            requireCurrentRequest()
            return value
        } finally {
            if (previous == null) executingScope.remove() else executingScope.set(previous)
        }
    }

    private suspend fun <T> withCurrentRequest(action: (String) -> T): T {
        val scope = activeScope
        return withContext(Dispatchers.IO) { withRequestScope(scope) { action(scope.baseUrl) } }
    }

    /** 保留当前 Cookie，但让新登录开始之前尚未返回的旧请求失效。 */
    internal fun invalidateSessionRequests() {
        synchronized(requestScopeLock) {
            activeScope = RequestScope(activeScope.baseUrl, activeScope.generation + 1L)
        }
    }

    private fun notifyCurrentSessionExpired() {
        synchronized(requestScopeLock) {
            if (executingScope.get() === activeScope) onSessionExpired?.invoke()
        }
    }

    private fun notifyCurrentVpnExpired() {
        synchronized(requestScopeLock) {
            if (executingScope.get() === activeScope) onVpnExpired?.invoke()
        }
    }

    /** 接入路线变化时，应用可同时使正在运行的全量同步失效。 */
    internal var onConnectionChanged: (() -> Unit)? = null

    fun currentBaseUrl(): String = activeBaseUrl

    fun currentOrigin(): String {
        val u = activeBaseUrl.toHttpUrl()
        val isDefaultPort = (u.scheme == "http" && u.port == 80) || (u.scheme == "https" && u.port == 443)
        return if (isDefaultPort) "${u.scheme}://${u.host}/" else "${u.scheme}://${u.host}:${u.port}/"
    }

    fun currentIndexUrl(): String = "${activeBaseUrl}index_new.jsp"

    fun currentHomepageBaseUrl(): String = "${currentOrigin()}homepage/"

    fun currentHost(): String = activeBaseUrl.toHttpUrl().host

    private fun isATrustContext(baseUrlSnapshot: String): Boolean =
        aTrustModeOverride ?: isATrustBase(baseUrlSnapshot)

    fun isUsingATrust(): Boolean = isATrustContext(activeBaseUrl)

    fun setBaseUrl(raw: String) {
        val normalized = normalizeBaseUrl(raw)
        synchronized(requestScopeLock) {
            if (activeScope.baseUrl == normalized) return
            activeScope = RequestScope(normalized, activeScope.generation + 1L)
            onConnectionChanged?.invoke()
        }
    }

    fun hasActiveSession(host: String = currentHost()): Boolean {
        if (cookieJar.hasSession(host)) return true
        val paired = pairedOfficialAcademicHost(host) ?: return false
        return cookieJar.hasSession(paired)
    }

    private data class CookieKey(val name: String, val domain: String, val path: String, val hostOnly: Boolean)

    private val gatewayAwareCookieJar: CookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            synchronized(requestScopeLock) {
                val scope = executingScope.get() ?: return
                if (scope !== activeScope || cookies.isEmpty()) return
                val gwJar = atrustCookieJar
                val inATrust = isATrustContext(scope.baseUrl)
                if (gwJar == null || !inATrust) {
                    cookieJar.saveFromResponse(url, cookies)
                    return
                }
                if (ATrustClient.isATrustPortalUrl(url, portalBaseUrl)) {
                    gwJar.saveFromResponse(url, cookies)
                    return
                }
                val gatewayCookies = mutableListOf<Cookie>()
                val academicCookies = mutableListOf<Cookie>()
                for (c in cookies) {
                    if (ATrustCookieJar.isGatewayCookieName(c.name)) {
                        gatewayCookies.add(c)
                    } else {
                        academicCookies.add(c)
                    }
                }
                if (gatewayCookies.isNotEmpty()) gwJar.saveFromResponse(url, gatewayCookies)
                if (academicCookies.isNotEmpty()) cookieJar.saveFromResponse(url, academicCookies)
            }
        }

        private fun loadAcademicCookiesWithOfficialPair(url: HttpUrl): List<Cookie> {
            val direct = cookieJar.loadForRequest(url)
            if (direct.any { it.name.equals("JSESSIONID", ignoreCase = true) }) return direct
            // 校园网直连（jwzx.hrbust.edu.cn）与官方 aTrust 代理（jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn）
            // 指向同一台教务服务器，仅在两者之间复用有效 JSESSIONID；第三方自定义镜像绝不共享。
            val pairedHost = pairedOfficialAcademicHost(url.host) ?: return direct
            val pairedUrl = url.newBuilder().host(pairedHost).build()
            val paired = cookieJar.loadForRequest(pairedUrl)
            if (paired.isEmpty()) return direct
            if (direct.isEmpty()) return paired
            val merged = LinkedHashMap<CookieKey, Cookie>()
            for (c in paired) merged[CookieKey(c.name, c.domain, c.path, c.hostOnly)] = c
            for (c in direct) merged[CookieKey(c.name, c.domain, c.path, c.hostOnly)] = c
            return merged.values.sortedByDescending { it.path.length }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            synchronized(requestScopeLock) {
                val scope = requireCurrentRequest()
                val gwJar = atrustCookieJar
                val inATrust = isATrustContext(scope.baseUrl)
                if (gwJar == null || !inATrust) {
                    return loadAcademicCookiesWithOfficialPair(url)
                }
                if (ATrustClient.isATrustPortalUrl(url, portalBaseUrl)) {
                    return gwJar.loadForRequest(url)
                }
                val academic = loadAcademicCookiesWithOfficialPair(url)
                val gateway = gwJar.loadForRequest(url)
                if (gateway.isEmpty()) return academic
                val merged = LinkedHashMap<CookieKey, Cookie>()
                for (c in gateway) merged[CookieKey(c.name, c.domain, c.path, c.hostOnly)] = c
                for (c in academic) merged[CookieKey(c.name, c.domain, c.path, c.hostOnly)] = c
                return merged.values.sortedByDescending { it.path.length }
            }
        }
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .cookieJar(gatewayAwareCookieJar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .addInterceptor(Interceptor { chain ->
            val original = chain.request()
            val baseSnapshot = requireCurrentRequest().baseUrl
            val isPortalTarget = ATrustClient.isATrustPortalUrl(original.url, portalBaseUrl)
            // 门户与教务同 host，Referer 必须跟着路径走，否则部分门户栏目会返回空列表；
            // 跳转至 aTrust /verify 续签时不伪造教务 Referer。
            val defaultReferer = when {
                isPortalTarget -> null
                original.url.encodedPath.startsWith(PORTAL_PATH_PREFIX) ->
                    original.url.newBuilder().encodedPath(PORTAL_PATH_PREFIX).query(null).build().toString()
                else -> baseSnapshot
            }
            val requestBuilder = original.newBuilder()
                .header("User-Agent", USER_AGENT)
                .header("Accept-Language", "zh-CN,zh;q=0.9")
                .header("Cache-Control", "no-store")
            if (original.header("Accept") == null) {
                requestBuilder.header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
            }
            if (isPortalTarget) {
                requestBuilder.removeHeader("Referer")
            } else {
                val effectiveReferer = original.header("Referer") ?: defaultReferer
                if (effectiveReferer != null) {
                    requestBuilder.header("Referer", effectiveReferer)
                }
            }
            chain.proceed(requestBuilder.build())
        })
        .build()

    private fun resolveUrl(path: String, baseUrlSnapshot: String = activeBaseUrl): String {
        val base = baseUrlSnapshot.toHttpUrl()
        val aTrustContext = isATrustContext(baseUrlSnapshot)
        val url = when {
            path.startsWith("http://") || path.startsWith("https://") -> {
                val parsed = path.toHttpUrl()
                // aTrust 模式下若教务页面内嵌了官方 `jwzx.hrbust.edu.cn` 绝对链接，改写为当前代理源站
                if (aTrustContext && parsed.host.equals("jwzx.hrbust.edu.cn", ignoreCase = true) &&
                    isAllowedPath(parsed.encodedPath, base)
                ) {
                    parsed.newBuilder()
                        .scheme(base.scheme)
                        .host(base.host)
                        .port(base.port)
                        .build()
                } else {
                    parsed
                }
            }
            // 门户相对路径按 origin 根解析：base 是 /academic/，直接 resolve 会拼成 /academic/homepage/…
            path.removePrefix("/").startsWith("homepage/") ->
                base.newBuilder().encodedPath("/").build().resolve(path.removePrefix("/"))
                    ?: throw IOException("门户地址无效")
            else -> base.resolve(path.removePrefix("/academic/")) ?: throw IOException("教务地址无效")
        }
        if (url.host != base.host || url.username.isNotEmpty() || url.password.isNotEmpty() ||
            !isAllowedPath(url.encodedPath, base)
        ) throw IOException("拒绝请求非同源教务地址")
        return url.newBuilder().scheme(base.scheme).port(base.port).build().toString()
    }

    /** 同源白名单：教务 `/academic/` 或教务处门户 `/homepage/`，其它路径一律拒绝。 */
    private fun isAllowedPath(path: String, base: HttpUrl): Boolean =
        path.startsWith(base.encodedPath) || path.startsWith(PORTAL_PATH_PREFIX)

    /**
     * 解析重定向目标：除常规同源教务/门户路径外，在处于 aTrust 代理模式时允许跟进
     * `/controller/v1/public/verify` 票据续签及其携带 `sdpAppCode` 回跳，
     * 若被重定向至 aTrust 门户登录页或统一身份认证页则立即抛出 [VpnExpiredException]。
     */
    private fun resolveRedirectTarget(target: HttpUrl, baseUrlSnapshot: String): String {
        val base = baseUrlSnapshot.toHttpUrl()
        val aTrustContext = isATrustContext(baseUrlSnapshot)
        if (aTrustContext && ATrustClient.isATrustLoginRedirect(target, portalBaseUrl, casBaseUrl)) {
            notifyCurrentVpnExpired()
            throw VpnExpiredException()
        }
        if (aTrustContext && ATrustClient.isATrustVerifyUrl(target, portalBaseUrl)) {
            return target.toString()
        }
        // aTrust verify 换票后回跳 `http://<webproxy>:1080/...?...&sdpAppCode=...`
        if (aTrustContext && target.host == base.host && target.queryParameter("sdpAppCode") != null) {
            return target.newBuilder().scheme(base.scheme).port(base.port).build().toString()
        }
        return resolveUrl(target.toString(), baseUrlSnapshot)
    }

    /** 原始响应：门户图片等二进制场景直接取字节，不做字符集解码。 */
    private class RawResponse(val bytes: ByteArray, val contentType: String?, val finalUrl: String)

    /**
     * 执行一次请求并处理手动重定向。
     *
     * @param sessionSensitive 为 false 时跳过登录页 / 401 / 403 的会话失效判定。
     *        教务处门户是公开站，未登录也能浏览，若沿用判定会在 302 到登录页时
     *        误触发全局 onSessionExpired 把用户踢回登录界面。
     */
    private fun executeRaw(
        request: Request,
        sessionSensitive: Boolean,
        baseUrlSnapshot: String
    ): RawResponse? {
        val aTrustContext = isATrustContext(baseUrlSnapshot)
        // 记录最初请求的地址：只有业务请求（非登录/登出/验证码流程）落到登录页才代表会话失效
        val originUrl = request.url.toString()
        var current = request
        repeat(10) {
            requireCurrentRequest()
            val response = client.newCall(current).execute()
            try {
                requireCurrentRequest()
                if (response.code in listOf(301, 302, 303, 307, 308)) {
                    val location = response.header("Location")
                    val target = location?.let { current.url.resolve(it) }
                    if (target != null && aTrustContext) {
                        if (ATrustClient.isATrustLoginRedirect(target, portalBaseUrl, casBaseUrl)) {
                            notifyCurrentVpnExpired()
                            throw VpnExpiredException()
                        }
                        if (current.method == "POST" && ATrustClient.isATrustVerifyUrl(target, portalBaseUrl)) {
                            notifyCurrentVpnExpired()
                            throw VpnExpiredException("校外 aTrust 通票需要续签，请先重新连接或刷新后再提交")
                        }
                    }
                    if (current.method == "POST" && response.code in listOf(307, 308)) {
                        throw IOException("教务要求重新提交表单，已停止以避免重复提交")
                    }
                    if (current.method == "POST" && current.url.encodedPath.startsWith("/academic/eva/")) {
                        return null // 评价提交后由调用方重新读取列表核对，302 不代表完成。
                    }
                    if (location == null) throw IOException("教务跳转缺少目标地址")
                    if (target == null) throw IOException("教务跳转地址无效")
                    // 校外登录的 302 可能指向代理之外的门户。Cookie 已由 OkHttp 接收，
                    // 只跟进教务登录页以读取失败原因，其余落地页交给 AuthRepository 用个人资料核验。
                    val targetPathNoMatrix = target.encodedPath.substringBefore(';')
                    if (aTrustContext && current.method == "POST" &&
                        current.url.encodedPath == "/academic/j_acegi_security_check" &&
                        !targetPathNoMatrix.endsWith("/login.jsp", ignoreCase = true)
                    ) return null
                    val nextUrl = resolveRedirectTarget(target, baseUrlSnapshot)
                    val nextParsed = nextUrl.toHttpUrlOrNull()
                    val nextBuilder = current.newBuilder().url(nextUrl).get()
                    if (nextParsed != null && (
                            ATrustClient.effectiveAuthority(nextParsed) != ATrustClient.effectiveAuthority(current.url) ||
                                ATrustClient.isATrustVerifyUrl(nextParsed, portalBaseUrl)
                            )
                    ) {
                        nextBuilder.removeHeader("Referer")
                    }
                    current = nextBuilder.build()
                } else {
                    if (aTrustContext && ATrustClient.isATrustPortalUrl(current.url, portalBaseUrl)) {
                        notifyCurrentVpnExpired()
                        throw VpnExpiredException()
                    }
                    if (!response.isSuccessful) {
                        if (sessionSensitive && isSessionLostByCode(originUrl, response.code)) {
                            notifyCurrentSessionExpired()
                            throw SessionExpiredException("会话已过期，请重新登录")
                        }
                        if (sessionSensitive && response.code == 403) {
                            throw AcademicAccessDeniedException(current.url.encodedPath)
                        }
                        throw IOException("HTTP ${response.code}: ${response.message}")
                    }
                    val bytes = response.body?.bytes() ?: throw IOException("教务响应为空")
                    // 深信服 WebProxy 在通票需要续签时可能返回 HTTP 200 + JS locationUrl=/controller/v1/public/verify
                    if (aTrustContext && bytes.size <= 32_768) {
                        val jsVerify = ATrustClient.extractVerifyJsRedirect(
                            bytes.toString(Charsets.UTF_8),
                            current.url,
                            portalBaseUrl
                        )
                        if (jsVerify != null) {
                            if (current.method == "POST") {
                                notifyCurrentVpnExpired()
                                throw VpnExpiredException("校外 aTrust 通票需要续签，请先重新连接或刷新后再提交")
                            }
                            current = current.newBuilder().url(jsVerify).get().removeHeader("Referer").build()
                            return@repeat
                        }
                    }
                    return RawResponse(bytes, response.header("Content-Type"), current.url.toString())
                }
            } finally {
                response.close()
            }
        }
        throw IOException("教务重定向次数过多")
    }

    private fun executeAcademic(
        request: Request,
        preferredCharset: Charset?,
        sessionSensitive: Boolean = true,
        baseUrlSnapshot: String
    ): String {
        val aTrustContext = isATrustContext(baseUrlSnapshot)
        val raw = executeRaw(request, sessionSensitive, baseUrlSnapshot) ?: return ""
        val html = CharsetDecoderHelper.decode(raw.bytes, raw.contentType, preferredCharset)
        if (aTrustContext && ATrustClient.looksLikeATrustPortalHtml(html)) {
            notifyCurrentVpnExpired()
            throw VpnExpiredException()
        }
        if (sessionSensitive) checkSessionExpiration(request.url.toString(), raw.finalUrl, html)
        if (sessionSensitive && !isAuthEndpoint(request.url.toString()) && html.contains("您的权限不够")) {
            throw AcademicAccessDeniedException(raw.finalUrl.toHttpUrl().encodedPath)
        }
        return html
    }

    var onSessionExpired: (() -> Unit)? = null

    /** 当 aTrust 网关重定向至门户登录页或返回门户壳页时回调通知上层更新连接状态。 */
    var onVpnExpired: (() -> Unit)? = null

    /** 登录 / 登出 / 验证码等认证流程端点：其中的登录页跳转属于流程内的预期行为 */
    private fun isAuthEndpoint(url: String): Boolean =
        url.contains("login") || url.contains("logout") ||
            url.contains("getCaptcha") || url.contains("j_acegi_security_check")

    /** 401 表示需要身份认证；403 可能是已登录账号没有对应模块权限。 */
    private fun isSessionLostByCode(originUrl: String, code: Int): Boolean =
        !isAuthEndpoint(originUrl) && code == 401

    /**
     * 会话失效判定。
     *
     * 业务请求（非登录/登出流程）无论是被 302 跳转到登录页，还是直接返回登录页内容，
     * 都视为会话已失效：回调通知上层（提示重新登录），并抛出 [SessionExpiredException]
     * 让数据层走缓存回退，避免把登录页解析成空数据后覆盖本地缓存。
     */
    private fun checkSessionExpiration(originUrl: String, finalUrl: String, html: String) {
        if (isAuthEndpoint(originUrl)) return
        // 网关跳转、门户地址和壳页已在 executeRaw / executeAcademic 中判定。
        // 正常教务代理也是 aTrust 子域，这里只判断教务会话。
        if (finalUrl.contains("login") ||
            com.glassous.betterhrbust.core.parser.AcademicParsers.isLoginPage(html)
        ) {
            notifyCurrentSessionExpired()
            throw SessionExpiredException("会话已过期，请重新登录")
        }
    }

    suspend fun get(
        path: String,
        preferredCharset: Charset? = null,
        headers: Map<String, String> = emptyMap(),
        sessionSensitive: Boolean = true
    ): String = withCurrentRequest { baseSnapshot ->
        val fullUrl = resolveUrl(path, baseSnapshot)
        val requestBuilder = Request.Builder().url(fullUrl)
        for ((k, v) in headers) {
            requestBuilder.header(k, v)
        }
        val request = requestBuilder.build()
        executeAcademic(request, preferredCharset, sessionSensitive, baseSnapshot)
    }

    /**
     * 二进制 GET：门户正文图片与教务证件照共用，避免先解码再回编码造成画质与内存浪费。
     *
     * [sessionSensitive] 为 true 时会校验会话：被重定向到登录页时按会话失效抛出，
     * 其余文本页（错误提示页）按「未返回图片」处理。
     */
    suspend fun getBytes(
        path: String,
        headers: Map<String, String> = emptyMap(),
        sessionSensitive: Boolean = false
    ): ByteArray = withCurrentRequest { baseSnapshot ->
        val aTrustContext = isATrustContext(baseSnapshot)
        val requestBuilder = Request.Builder().url(resolveUrl(path, baseSnapshot))
        for ((k, v) in headers) {
            requestBuilder.header(k, v)
        }
        val raw = executeRaw(requestBuilder.build(), sessionSensitive, baseSnapshot)
            ?: throw IOException("图片请求被重定向，未取得内容")
        if (raw.bytes.isEmpty()) throw IOException("图片返回为空")
        val looksLikeHtml = raw.contentType.orEmpty().startsWith("text/html", ignoreCase = true)
        if (looksLikeHtml && aTrustContext) {
            val decoded = CharsetDecoderHelper.decode(raw.bytes, raw.contentType)
            if (ATrustClient.looksLikeATrustPortalHtml(decoded)) {
                notifyCurrentVpnExpired()
                throw VpnExpiredException()
            }
        }
        if (sessionSensitive) {
            val loginPage = looksLikeHtml &&
                com.glassous.betterhrbust.core.parser.AcademicParsers.isLoginPage(
                    CharsetDecoderHelper.decode(raw.bytes, raw.contentType)
                )
            if (raw.finalUrl.contains("login", ignoreCase = true) || loginPage) {
                notifyCurrentSessionExpired()
                throw SessionExpiredException("会话已过期，请重新登录")
            }
            if (looksLikeHtml) {
                throw IOException("图片接口返回了网页，可能缺少访问权限")
            }
        }
        raw.bytes
    }

    suspend fun post(
        path: String,
        formBody: Map<String, String>,
        preferredCharset: Charset? = null,
        encodeFormWithGbk: Boolean = false,
        headers: Map<String, String> = emptyMap(),
        sessionSensitive: Boolean = true
    ): String = withCurrentRequest { baseSnapshot ->
        val fullUrl = resolveUrl(path, baseSnapshot)
        val requestBuilder = Request.Builder().url(fullUrl)
        for ((k, v) in headers) {
            requestBuilder.header(k, v)
        }

        val body = if (encodeFormWithGbk) {
            val encodedQuery = formBody.entries.joinToString("&") { (key, value) ->
                "${URLEncoder.encode(key, "GBK")}=${URLEncoder.encode(value, "GBK")}"
            }
            encodedQuery.toRequestBody("application/x-www-form-urlencoded; charset=GBK".toMediaType())
        } else {
            val formBuilder = FormBody.Builder()
            for ((key, value) in formBody) {
                formBuilder.add(key, value)
            }
            formBuilder.build()
        }

        requestBuilder.post(body)
        executeAcademic(requestBuilder.build(), preferredCharset, sessionSensitive, baseSnapshot)
    }

    suspend fun postEncoded(path: String, encodedBody: String, referrer: String): String = withCurrentRequest { baseSnapshot ->
        val request = Request.Builder().url(resolveUrl(path, baseSnapshot))
            .header("Referer", resolveUrl(referrer, baseSnapshot))
            .post(encodedBody.toRequestBody("application/x-www-form-urlencoded; charset=GBK".toMediaType()))
            .build()
        executeAcademic(request, CharsetDecoderHelper.GBK, baseUrlSnapshot = baseSnapshot)
    }

    suspend fun downloadCaptcha(): ByteArray = withCurrentRequest { baseSnapshot ->
        val aTrustContext = isATrustContext(baseSnapshot)
        var request = Request.Builder()
            .url(resolveUrl("getCaptcha.do?_t=${System.currentTimeMillis()}", baseSnapshot))
            .header("Referer", resolveUrl("common/security/login.jsp", baseSnapshot))
            .build()
        repeat(10) {
            requireCurrentRequest()
            client.newCall(request).execute().use { response ->
                requireCurrentRequest()
                if (response.code in listOf(301, 302, 303, 307, 308)) {
                    val location = response.header("Location") ?: throw IOException("验证码跳转缺少目标地址")
                    val target = request.url.resolve(location) ?: throw IOException("验证码跳转地址无效")
                    val nextUrl = resolveRedirectTarget(target, baseSnapshot)
                    val nextParsed = nextUrl.toHttpUrlOrNull()
                    val nextBuilder = request.newBuilder().url(nextUrl).get()
                    if (nextParsed != null && (
                            ATrustClient.effectiveAuthority(nextParsed) != ATrustClient.effectiveAuthority(request.url) ||
                                ATrustClient.isATrustVerifyUrl(nextParsed, portalBaseUrl)
                            )
                    ) {
                        nextBuilder.removeHeader("Referer")
                    }
                    request = nextBuilder.build()
                } else {
                    if (aTrustContext && ATrustClient.isATrustPortalUrl(request.url, portalBaseUrl)) {
                        notifyCurrentVpnExpired()
                        throw VpnExpiredException()
                    }
                    if (!response.isSuccessful) {
                        val hint = if (response.code in listOf(502, 503, 504))
                            "，教务服务或网络网关暂时不可用，请在手机浏览器检查 HTTP 教务网址，或切换网络后重试" else ""
                        throw IOException("获取验证码失败: HTTP ${response.code}$hint")
                    }
                    val body = response.body ?: throw IOException("验证码返回为空")
                    val bytes = body.bytes()
                    if (body.contentType()?.type != "image") {
                        if (aTrustContext &&
                            ATrustClient.looksLikeATrustPortalHtml(
                                CharsetDecoderHelper.decode(bytes, response.header("Content-Type"))
                            )
                        ) {
                            notifyCurrentVpnExpired()
                            throw VpnExpiredException()
                        }
                        throw IOException("教务未返回验证码图片，请检查网络或重新获取")
                    }
                    if (bytes.isEmpty()) throw IOException("验证码返回为空")
                    return@withCurrentRequest bytes
                }
            }
        }
        throw IOException("验证码重定向次数过多")
    }

    suspend fun checkCaptcha(code: String): Boolean = withCurrentRequest { baseSnapshot ->
        try {
            val url = resolveUrl("checkCaptcha.do", baseSnapshot).toHttpUrl().newBuilder().addQueryParameter("captchaCode", code).build()
            val request = Request.Builder().url(url).post(FormBody.Builder().build()).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) true // 预校验异常时交给主登录判断。
                else response.body?.string()?.trim()?.lowercase() != "false"
            }
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (_: Exception) {
            true // 预校验网络异常时不阻塞主登录
        }
    }

    suspend fun login(username: String, password: String, captcha: String): String {
        invalidateSessionRequests()
        val form = mapOf(
            "j_username" to username,
            "j_password" to password,
            "j_captcha" to captcha
        )
        // Submit login to Acegi security check
        return post("j_acegi_security_check", form, preferredCharset = CharsetDecoderHelper.GBK)
    }

    suspend fun logout() {
        val scope = synchronized(requestScopeLock) {
            // 切号前取消旧业务请求，避免迟到的响应重写会话 Cookie。
            invalidateSessionRequests()
            client.dispatcher.cancelAll()
            activeScope
        }
        withContext(Dispatchers.IO) {
            try {
                withRequestScope(scope) {
                    val request = Request.Builder().url(resolveUrl("logout_security_check", scope.baseUrl)).build()
                    executeAcademic(request, null, true, scope.baseUrl)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                // 网络失败时仍丢弃本轮 Cookie；下一次验证码请求会建立独立会话。
            } finally {
                // 不让迟到的登出清除新连接/登录的 Cookie；始终保留独立 aTrust 网关会话。
                synchronized(requestScopeLock) {
                    if (scope === activeScope) cookieJar.clear()
                }
            }
        }
    }
}
