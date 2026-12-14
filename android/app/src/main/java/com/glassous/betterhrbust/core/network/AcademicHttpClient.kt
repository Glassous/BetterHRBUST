package com.glassous.betterhrbust.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

/** Store endpoint paths without query parameters or credentials. */
class AcademicAccessDeniedException(val endpoint: String) : IOException("教务接口拒绝访问：您的权限不够")

class AcademicHttpClient(
    val cookieJar: SessionCookieJar = SessionCookieJar(),
    private val baseUrl: String = BASE_URL
) {
    companion object {
        const val BASE_URL = "http://jwzx.hrbust.edu.cn/academic/"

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
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .cookieJar(cookieJar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .addInterceptor(Interceptor { chain ->
            val original = chain.request()
            // 门户与教务同 host，Referer 必须跟着路径走，否则部分门户栏目会返回空列表
            val defaultReferer = if (original.url.encodedPath.startsWith(PORTAL_PATH_PREFIX)) {
                original.url.newBuilder().encodedPath(PORTAL_PATH_PREFIX).query(null).build().toString()
            } else {
                baseUrl
            }
            val requestBuilder = original.newBuilder()
                .header("User-Agent", USER_AGENT)
                .header("Referer", original.header("Referer") ?: defaultReferer)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9")
                .header("Cache-Control", "no-store")
            chain.proceed(requestBuilder.build())
        })
        .build()

    private fun resolveUrl(path: String): String {
        val base = baseUrl.toHttpUrl()
        val url = when {
            path.startsWith("http://") || path.startsWith("https://") -> path.toHttpUrl()
            // 门户相对路径按 origin 根解析：base 是 /academic/，直接 resolve 会拼成 /academic/homepage/…
            path.removePrefix("/").startsWith("homepage/") ->
                base.newBuilder().encodedPath("/").build().resolve(path.removePrefix("/"))
                    ?: throw IOException("门户地址无效")
            else -> base.resolve(path.removePrefix("/academic/")) ?: throw IOException("教务地址无效")
        }
        if (url.host != base.host || url.username.isNotEmpty() || url.password.isNotEmpty() ||
            !isAllowedPath(url.encodedPath)
        ) throw IOException("拒绝请求非同源教务地址")
        return url.newBuilder().scheme(base.scheme).port(base.port).build().toString()
    }

    /** 同源白名单：教务 `/academic/` 或教务处门户 `/homepage/`，其它路径一律拒绝。 */
    private fun isAllowedPath(path: String): Boolean =
        path.startsWith(baseUrl.toHttpUrl().encodedPath) || path.startsWith(PORTAL_PATH_PREFIX)

    /** 原始响应：门户图片等二进制场景直接取字节，不做字符集解码。 */
    private class RawResponse(val bytes: ByteArray, val contentType: String?, val finalUrl: String)

    /**
     * 执行一次请求并处理手动重定向。
     *
     * @param sessionSensitive 为 false 时跳过登录页 / 401 / 403 的会话失效判定。
     *        教务处门户是公开站，未登录也能浏览，若沿用判定会在 302 到登录页时
     *        误触发全局 onSessionExpired 把用户踢回登录界面。
     */
    private fun executeRaw(request: Request, sessionSensitive: Boolean): RawResponse? {
        // 记录最初请求的地址：只有业务请求（非登录/登出/验证码流程）落到登录页才代表会话失效
        val originUrl = request.url.toString()
        var current = request
        repeat(6) {
            val response = client.newCall(current).execute()
            try {
                if (response.code in listOf(301, 302, 303, 307, 308)) {
                    if (current.method == "POST" && response.code in listOf(307, 308)) {
                        throw IOException("教务要求重新提交表单，已停止以避免重复提交")
                    }
                    if (current.method == "POST" && current.url.encodedPath.startsWith("/academic/eva/")) {
                        return null // 评价提交后由调用方重新读取列表核对，302 不代表完成。
                    }
                    val location = response.header("Location") ?: throw IOException("教务跳转缺少目标地址")
                    val target = current.url.resolve(location) ?: throw IOException("教务跳转地址无效")
                    current = current.newBuilder().url(resolveUrl(target.toString())).get().build()
                } else {
                    if (!response.isSuccessful) {
                        if (sessionSensitive && isSessionLostByCode(originUrl, response.code)) {
                            onSessionExpired?.invoke()
                            throw SessionExpiredException("会话已过期，请重新登录")
                        }
                        if (sessionSensitive && response.code == 403) {
                            throw AcademicAccessDeniedException(current.url.encodedPath)
                        }
                        throw IOException("HTTP ${response.code}: ${response.message}")
                    }
                    val bytes = response.body?.bytes() ?: throw IOException("教务响应为空")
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
        sessionSensitive: Boolean = true
    ): String {
        val raw = executeRaw(request, sessionSensitive) ?: return ""
        val html = CharsetDecoderHelper.decode(raw.bytes, raw.contentType, preferredCharset)
        if (sessionSensitive) checkSessionExpiration(request.url.toString(), raw.finalUrl, html)
        if (sessionSensitive && !isAuthEndpoint(request.url.toString()) && html.contains("您的权限不够")) {
            throw AcademicAccessDeniedException(raw.finalUrl.toHttpUrl().encodedPath)
        }
        return html
    }

    var onSessionExpired: (() -> Unit)? = null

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
        if (finalUrl.contains("login") ||
            com.glassous.betterhrbust.core.parser.AcademicParsers.isLoginPage(html)
        ) {
            onSessionExpired?.invoke()
            throw SessionExpiredException("会话已过期，请重新登录")
        }
    }

    suspend fun get(
        path: String,
        preferredCharset: Charset? = null,
        headers: Map<String, String> = emptyMap(),
        sessionSensitive: Boolean = true
    ): String = withContext(Dispatchers.IO) {
        val fullUrl = resolveUrl(path)
        val requestBuilder = Request.Builder().url(fullUrl)
        for ((k, v) in headers) {
            requestBuilder.header(k, v)
        }
        val request = requestBuilder.build()
        executeAcademic(request, preferredCharset, sessionSensitive)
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
    ): ByteArray = withContext(Dispatchers.IO) {
        val requestBuilder = Request.Builder().url(resolveUrl(path))
        for ((k, v) in headers) {
            requestBuilder.header(k, v)
        }
        val raw = executeRaw(requestBuilder.build(), sessionSensitive)
            ?: throw IOException("图片请求被重定向，未取得内容")
        if (raw.bytes.isEmpty()) throw IOException("图片返回为空")
        if (sessionSensitive) {
            val looksLikeHtml = raw.contentType.orEmpty().startsWith("text/html", ignoreCase = true)
            val loginPage = looksLikeHtml &&
                com.glassous.betterhrbust.core.parser.AcademicParsers.isLoginPage(
                    CharsetDecoderHelper.decode(raw.bytes, raw.contentType)
                )
            if (raw.finalUrl.contains("login", ignoreCase = true) || loginPage) {
                onSessionExpired?.invoke()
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
    ): String = withContext(Dispatchers.IO) {
        val fullUrl = resolveUrl(path)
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
        executeAcademic(requestBuilder.build(), preferredCharset, sessionSensitive)
    }

    suspend fun postEncoded(path: String, encodedBody: String, referrer: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(resolveUrl(path))
            .header("Referer", resolveUrl(referrer))
            .post(encodedBody.toRequestBody("application/x-www-form-urlencoded; charset=GBK".toMediaType()))
            .build()
        executeAcademic(request, CharsetDecoderHelper.GBK)
    }

    suspend fun downloadCaptcha(): ByteArray = withContext(Dispatchers.IO) {
        var request = Request.Builder()
            .url(resolveUrl("getCaptcha.do?_t=${System.currentTimeMillis()}"))
            .header("Referer", resolveUrl("common/security/login.jsp"))
            .build()
        repeat(6) {
            client.newCall(request).execute().use { response ->
                if (response.code in listOf(301, 302, 303, 307, 308)) {
                    val location = response.header("Location") ?: throw IOException("验证码跳转缺少目标地址")
                    val target = request.url.resolve(location) ?: throw IOException("验证码跳转地址无效")
                    request = request.newBuilder().url(resolveUrl(target.toString())).get().build()
                } else {
                    if (!response.isSuccessful) {
                        val hint = if (response.code in listOf(502, 503, 504))
                            "，教务服务或网络网关暂时不可用，请在手机浏览器检查 HTTP 教务网址，或切换网络后重试" else ""
                        throw IOException("获取验证码失败: HTTP ${response.code}$hint")
                    }
                    val body = response.body ?: throw IOException("验证码返回为空")
                    if (body.contentType()?.type != "image") throw IOException("教务未返回验证码图片，请检查网络或重新获取")
                    val bytes = body.bytes()
                    if (bytes.isEmpty()) throw IOException("验证码返回为空")
                    return@withContext bytes
                }
            }
        }
        throw IOException("验证码重定向次数过多")
    }

    suspend fun checkCaptcha(code: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val url = resolveUrl("checkCaptcha.do").toHttpUrl().newBuilder().addQueryParameter("captchaCode", code).build()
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

    suspend fun login(username: String, password: String, captcha: String): String = withContext(Dispatchers.IO) {
        val form = mapOf(
            "j_username" to username,
            "j_password" to password,
            "j_captcha" to captcha
        )
        // Submit login to Acegi security check
        val html = post("j_acegi_security_check", form, preferredCharset = CharsetDecoderHelper.GBK)
        html
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        // 切号前取消旧业务请求，避免迟到的响应重写会话 Cookie。
        client.dispatcher.cancelAll()
        try {
            get("logout_security_check")
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            // 网络失败时仍丢弃旧 Cookie；下一次验证码请求会建立独立会话。
        } finally {
            cookieJar.clear()
        }
    }
}
