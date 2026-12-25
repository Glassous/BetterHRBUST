package com.glassous.betterhrbust.core.network

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch

/**
 * 教务会话 Cookie 容器。
 *
 * 当传入 [storageFile] 时，会将 Cookie（包括服务端未设置 Expires/Max-Age 的
 * `JSESSIONID` 会话 Cookie）原子持久化到应用私有目录，使冷启动后在教务在线
 * 数小时有效期内仍可保持登录状态。
 */
class SessionCookieJar(
    private val storageFile: File? = null
) : CookieJar {

    companion object {
        /**
         * 教务 `JSESSIONID` 为无 Expires/Max-Age 的会话 Cookie；
         * 本地兜底保留 7 天，避免长期不用的僵尸 Cookie 无限残留。
         */
        internal const val SESSION_COOKIE_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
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

    private val cookieStore = ConcurrentHashMap<Key, Entry>()
    private val ioLock = Any()
    private val loadLatch = CountDownLatch(1)
    private val json = Json { ignoreUnknownKeys = true }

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
            }, "SessionCookieJar-Load").apply { isDaemon = true }.start()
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

    private fun shouldIgnoreCookie(cookie: Cookie): Boolean {
        if (ATrustCookieJar.isGatewayCookieName(cookie.name)) return true
        if (cookie.name.equals("JSESSIONID", ignoreCase = true) &&
            cookie.path.startsWith("/homepage", ignoreCase = true)
        ) {
            return true
        }
        return false
    }

    private fun loadFromDisk() {
        val file = storageFile ?: return
        synchronized(ioLock) {
            if (!file.exists()) return
            val items = runCatching {
                json.decodeFromString<List<StoredCookie>>(file.readText(Charsets.UTF_8))
            }.getOrNull() ?: return
            val now = System.currentTimeMillis()
            var pruned = false
            for (item in items) {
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
                if (shouldIgnoreCookie(cookie)) {
                    pruned = true
                    continue
                }
                val entry = Entry(cookie = cookie, savedAt = item.savedAt)
                if (isExpired(entry, now)) {
                    pruned = true
                } else {
                    cookieStore[Key(cookie.name, cookie.domain, cookie.path)] = entry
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
            if (snapshot.isEmpty()) {
                if (file.exists()) file.delete()
                return
            }
            val parent = file.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val tmpFile = File(parent, "${file.name}.tmp")
            tmpFile.writeText(json.encodeToString(snapshot), Charsets.UTF_8)
            if (!tmpFile.renameTo(file)) {
                tmpFile.copyTo(file, overwrite = true)
                tmpFile.delete()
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
                if (shouldIgnoreCookie(cookie)) continue
                val key = Key(cookie.name, cookie.domain, cookie.path)
                if (cookie.expiresAt <= now) {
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

    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        validCookies().filter { it.matches(url) }.sortedByDescending { it.path.length }

    fun clear() {
        ensureLoaded()
        synchronized(ioLock) {
            cookieStore.clear()
            persistToDiskLocked()
        }
    }

    fun hasSession(host: String? = null): Boolean = getJSessionId(host) != null

    fun getJSessionId(host: String? = null): String? {
        val targetHost = host?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        return validCookies()
            .filter { it.name == "JSESSIONID" && !it.path.startsWith("/homepage", ignoreCase = true) }
            .filter { targetHost == null || it.domain.equals(targetHost, ignoreCase = true) }
            .sortedByDescending { it.path.length }
            .firstOrNull()?.value
    }

    fun setJSessionId(host: String, value: String) {
        ensureLoaded()
        synchronized(ioLock) {
            val cookie = Cookie.Builder().hostOnlyDomain(host).path("/academic")
                .name("JSESSIONID").value(value).build()
            cookieStore[Key(cookie.name, cookie.domain, cookie.path)] = Entry(
                cookie = cookie,
                savedAt = System.currentTimeMillis()
            )
            persistToDiskLocked()
        }
    }
}
