package com.glassous.betterhrbust.core.network

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.io.File
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch

/**
 * 校外 aTrust 网关独立 Cookie 容器。
 *
 * 与教务 [SessionCookieJar] 严格隔离：
 * - 持久化到应用私有目录 `datastore/atrust_cookies.json`（自动排除在系统云备份与换机迁移之外）；
 * - 不保存教务 `JSESSIONID`，退出教务登录也不会断开 aTrust 网关连接；
 * - 完整支持 RFC 6265 父域（`.atrust.hrbust.edu.cn`）、Path 与 Secure 匹配，
 *   确保 `sdp_user_token` 能随请求发送到 `http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/`。
 */
class ATrustCookieJar(
    private val storageFile: File? = null
) : CookieJar {

    companion object {
        internal const val SESSION_COOKIE_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000

        /** 属于 aTrust 网关层的核心 Cookie 名（大小写不敏感匹配） */
        private val GATEWAY_COOKIE_NAMES = setOf(
            "sid",
            "sid.sig",
            "sid-legacy",
            "sid-legacy.sig",
            "sdp_user_token",
            "straceid",
            "straceid.sig",
            "sdp_limit_auth_tag",
            "sdp_limit_auth_tag.sig",
            "csrftoken",
            "sdp_app_token",
            "sdp_csrf_token"
        )

        /** 属于 aTrust 网关且允许跨 `*.atrust.hrbust.edu.cn` 共享的通票 Cookie */
        private val PARENT_DOMAIN_COOKIE_NAMES = setOf(
            "sdp_user_token"
        )

        fun isGatewayCookieName(name: String): Boolean =
            name.trim().lowercase() in GATEWAY_COOKIE_NAMES

        internal fun generateDeviceId(random: SecureRandom = SecureRandom()): String {
            val bytes = ByteArray(16)
            random.nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }

        internal fun normalizeDomain(raw: String): String =
            raw.trim().trimStart('.').lowercase()

        internal fun domainMatches(host: String, cookieDomain: String, hostOnly: Boolean): Boolean {
            val h = normalizeDomain(host)
            val d = normalizeDomain(cookieDomain)
            if (h.isEmpty() || d.isEmpty()) return false
            if (hostOnly) return h == d
            return h == d || h.endsWith(".$d")
        }

        internal fun pathMatches(urlPath: String, cookiePath: String): Boolean {
            val p = cookiePath.ifEmpty { "/" }
            val u = urlPath.ifEmpty { "/" }
            if (u == p) return true
            if (!u.startsWith(p)) return false
            return p.endsWith("/") || u[p.length] == '/'
        }
    }

    private data class Key(val name: String, val domain: String, val path: String)
    private data class Entry(val cookie: Cookie, val savedAt: Long)

    @Serializable
    private data class StoredCookie(
        val name: String,
        val value: String,
        val expiresAt: Long,
        val domain: String,
        val path: String,
        val secure: Boolean = false,
        val httpOnly: Boolean = false,
        val hostOnly: Boolean = true,
        val persistent: Boolean = false,
        val savedAt: Long = 0L
    )

    @Serializable
    private data class StoredPayload(
        val version: Int = 1,
        val deviceId: String = "",
        val username: String = "",
        val cookies: List<StoredCookie> = emptyList()
    )

    private val cookieStore = ConcurrentHashMap<Key, Entry>()
    private val ioLock = Any()
    private val loadLatch = CountDownLatch(1)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var persistedDeviceId: String = ""

    @Volatile
    private var persistedUsername: String = ""

    init {
        if (storageFile == null) {
            loadLatch.countDown()
        } else {
            Thread({
                try {
                    loadFromDisk()
                } finally {
                    loadLatch.countDown()
                }
            }, "ATrustCookieJar-Load").apply { isDaemon = true }.start()
        }
    }

    private fun ensureLoaded() {
        loadLatch.await()
    }

    private fun isExpired(entry: Entry, now: Long): Boolean {
        if (entry.cookie.expiresAt <= now) return true
        if (!entry.cookie.persistent && entry.savedAt > 0L &&
            (now - entry.savedAt) >= SESSION_COOKIE_MAX_AGE_MS
        ) {
            return true
        }
        return false
    }

    private fun loadFromDisk() {
        val file = storageFile ?: return
        synchronized(ioLock) {
            if (!file.exists()) return
            val payload = runCatching {
                json.decodeFromString<StoredPayload>(file.readText(Charsets.UTF_8))
            }.getOrNull() ?: return
            persistedDeviceId = payload.deviceId.trim()
            persistedUsername = payload.username.trim()
            val now = System.currentTimeMillis()
            var pruned = false
            for (item in payload.cookies) {
                if (item.name.equals("JSESSIONID", ignoreCase = true)) {
                    pruned = true
                    continue
                }
                val cookie = runCatching {
                    val builder = Cookie.Builder()
                        .name(item.name)
                        .value(item.value)
                        .path(item.path.ifEmpty { "/" })
                    if (item.hostOnly) builder.hostOnlyDomain(item.domain) else builder.domain(item.domain)
                    if (item.persistent) builder.expiresAt(item.expiresAt)
                    if (item.secure) builder.secure()
                    if (item.httpOnly) builder.httpOnly()
                    builder.build()
                }.getOrNull() ?: continue
                val entry = Entry(cookie = cookie, savedAt = item.savedAt)
                if (isExpired(entry, now)) {
                    pruned = true
                } else {
                    cookieStore[Key(cookie.name, normalizeDomain(cookie.domain), cookie.path)] = entry
                }
            }
            if (pruned) persistToDiskLocked()
        }
    }

    private fun persistToDiskLocked() {
        val file = storageFile ?: return
        val snapshot = cookieStore.values.map { (cookie, savedAt) ->
            StoredCookie(
                name = cookie.name,
                value = cookie.value,
                expiresAt = cookie.expiresAt,
                domain = cookie.domain,
                path = cookie.path,
                secure = cookie.secure,
                httpOnly = cookie.httpOnly,
                hostOnly = cookie.hostOnly,
                persistent = cookie.persistent,
                savedAt = savedAt
            )
        }
        runCatching {
            if (snapshot.isEmpty() && persistedDeviceId.isEmpty() && persistedUsername.isEmpty()) {
                if (file.exists()) file.delete()
                return
            }
            val parent = file.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val tmpFile = File(parent, "${file.name}.tmp")
            val payload = StoredPayload(
                version = 1,
                deviceId = persistedDeviceId,
                username = persistedUsername,
                cookies = snapshot
            )
            tmpFile.writeText(json.encodeToString(payload), Charsets.UTF_8)
            if (!tmpFile.renameTo(file)) {
                tmpFile.copyTo(file, overwrite = true)
                tmpFile.delete()
            }
        }
    }

    /** 获取或生成持久化的 32 位十六进制设备标识（用于 aTrust reportEnv）。 */
    fun deviceId(): String {
        ensureLoaded()
        val existing = persistedDeviceId
        if (existing.isNotEmpty()) return existing
        synchronized(ioLock) {
            if (persistedDeviceId.isEmpty()) {
                persistedDeviceId = generateDeviceId()
                persistToDiskLocked()
            }
            return persistedDeviceId
        }
    }

    fun username(): String {
        ensureLoaded()
        return persistedUsername
    }

    fun setUsername(value: String) {
        ensureLoaded()
        val trimmed = value.trim()
        synchronized(ioLock) {
            if (persistedUsername != trimmed) {
                persistedUsername = trimmed
                persistToDiskLocked()
            }
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        ensureLoaded()
        synchronized(ioLock) {
            val now = System.currentTimeMillis()
            var changed = false
            for (cookie in cookies) {
                // 教务后端会话由 SessionCookieJar 独占管理，绝不混入网关容器
                if (cookie.name.equals("JSESSIONID", ignoreCase = true)) continue
                val key = Key(cookie.name, normalizeDomain(cookie.domain), cookie.path)
                if (cookie.expiresAt <= now || cookie.value.isEmpty()) {
                    if (cookieStore.remove(key) != null) changed = true
                } else {
                    cookieStore[key] = Entry(cookie = cookie, savedAt = now)
                    changed = true
                }
            }
            if (changed) persistToDiskLocked()
        }
    }

    private fun validCookies(): List<Cookie> {
        ensureLoaded()
        val now = System.currentTimeMillis()
        val hasExpired = cookieStore.values.any { isExpired(it, now) }
        if (hasExpired) {
            synchronized(ioLock) {
                var pruned = false
                val iterator = cookieStore.entries.iterator()
                while (iterator.hasNext()) {
                    val (_, entry) = iterator.next()
                    if (isExpired(entry, now)) {
                        iterator.remove()
                        pruned = true
                    }
                }
                if (pruned) persistToDiskLocked()
            }
        }
        return cookieStore.values
            .filter { !isExpired(it, now) }
            .map { it.cookie }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val isHttps = url.isHttps
        return validCookies()
            .filter { cookie ->
                if (cookie.secure && !isHttps) return@filter false
                domainMatches(url.host, cookie.domain, cookie.hostOnly) &&
                    pathMatches(url.encodedPath, cookie.path)
            }
            .sortedByDescending { it.path.length }
    }

    fun cookieValue(name: String, host: String? = null): String? {
        val targetHost = host?.let { normalizeDomain(it) }
        return validCookies()
            .filter { it.name.equals(name, ignoreCase = true) }
            .filter { targetHost.isNullOrEmpty() || domainMatches(targetHost, it.domain, it.hostOnly) }
            .sortedByDescending { it.path.length }
            .firstOrNull()?.value
    }

    fun hasPortalSession(portalHost: String = ATrustClient.DEFAULT_PORTAL_HOST): Boolean {
        val host = normalizeDomain(portalHost)
        return validCookies().any { cookie ->
            (cookie.name == "sid" || cookie.name == "sid.sig") &&
                cookie.value.isNotEmpty() &&
                domainMatches(host, cookie.domain, cookie.hostOnly)
        }
    }

    fun hasWebProxyToken(academicHost: String = ATrustClient.DEFAULT_WEBPROXY_HOST): Boolean {
        val host = normalizeDomain(academicHost)
        return validCookies().any { cookie ->
            cookie.name == "sdp_user_token" &&
                cookie.value.isNotEmpty() &&
                domainMatches(host, cookie.domain, cookie.hostOnly)
        }
    }

    fun hasAnyGatewaySession(
        portalHost: String = ATrustClient.DEFAULT_PORTAL_HOST,
        academicHost: String = ATrustClient.DEFAULT_WEBPROXY_HOST
    ): Boolean = hasPortalSession(portalHost) || hasWebProxyToken(academicHost)

    /** 导出全部有效网关 Cookie，供同步至内置 WebView CookieManager。 */
    fun exportCookies(): List<Cookie> = validCookies()

    /**
     * 从 Android `CookieManager.getCookie(url)` 返回的 `k1=v1; k2=v2` 串导入已知网关 Cookie。
     * 跳过 `JSESSIONID`，并按 aTrust 实际作用域补齐父域与 Secure 属性。
     */
    fun importFromCookieHeader(
        sourceUrl: HttpUrl,
        cookieHeader: String?,
        parentDomain: String = ATrustClient.DEFAULT_PORTAL_HOST
    ): Int {
        if (cookieHeader.isNullOrBlank()) return 0
        ensureLoaded()
        val parsed = mutableListOf<Cookie>()
        val host = normalizeDomain(sourceUrl.host)
        val parent = normalizeDomain(parentDomain)
        for (pair in cookieHeader.split(";")) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val name = pair.substring(0, idx).trim()
            val value = pair.substring(idx + 1).trim()
            if (name.isEmpty() || value.isEmpty()) continue
            if (name.equals("JSESSIONID", ignoreCase = true)) continue
            if (!isGatewayCookieName(name)) continue
            val lower = name.lowercase()
            val cookie = runCatching {
                val builder = Cookie.Builder()
                    .name(name)
                    .value(value)
                    .path("/")
                if (lower in PARENT_DOMAIN_COOKIE_NAMES && parent.isNotEmpty()) {
                    // sdp_user_token 必须在 HTTP :1080 教务泛域名上携带，不能标 Secure
                    builder.domain(parent)
                } else {
                    builder.hostOnlyDomain(host)
                    if (sourceUrl.isHttps) builder.secure()
                }
                builder.build()
            }.getOrNull() ?: continue
            parsed.add(cookie)
        }
        if (parsed.isNotEmpty()) {
            saveFromResponse(sourceUrl, parsed)
        }
        return parsed.size
    }

    /** 清除全部网关 Cookie（保留持久化 deviceId 便于下一次复用可信设备）。 */
    fun clear() {
        ensureLoaded()
        synchronized(ioLock) {
            cookieStore.clear()
            persistedUsername = ""
            persistToDiskLocked()
        }
    }
}
