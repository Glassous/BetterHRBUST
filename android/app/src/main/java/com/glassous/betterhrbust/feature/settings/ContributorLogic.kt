package com.glassous.betterhrbust.feature.settings

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * GitHub 贡献者（仅使用公开信息）。
 */
@Serializable
internal data class Contributor(
    val login: String = "",
    @SerialName("avatar_url") val avatarUrl: String = "",
    val contributions: Int = 0,
    val type: String = ""
) {
    /** GitHub 主页地址。 */
    fun profileUrl(): String {
        val name = login.trim()
        return if (name.isEmpty()) "https://github.com/" else "https://github.com/$name"
    }

    /** 96px 缩小头像地址，节省流量。 */
    fun smallAvatarUrl(): String {
        val url = avatarUrl.trim()
        if (url.isEmpty()) {
            val name = login.trim()
            return if (name.isEmpty()) "" else "https://github.com/$name.png?size=96"
        }
        val separator = if (url.contains("?")) "&" else "?"
        return "$url${separator}s=96"
    }

    /** 机器人账号：type == Bot 或 login 以 [bot] 结尾（忽略大小写）。 */
    fun isBot(): Boolean =
        type.trim().equals("Bot", ignoreCase = true) ||
            login.trim().endsWith("[bot]", ignoreCase = true)
}

/** 本地持久化的贡献者缓存。 */
@Serializable
internal data class ContributorCache(
    val fetchedAt: Long = 0L,
    val contributors: List<Contributor> = emptyList()
)

/** 一次贡献者加载结果。 */
internal data class ContributorLoadResult(
    val contributors: List<Contributor>,
    val fetchedAt: Long,
    val fromCache: Boolean,
    val stale: Boolean
)

/**
 * 贡献者名单的纯逻辑：解析、过滤机器人、去重、排序、分页抓取与缓存判定。
 * 不依赖 Android，便于 JVM 单元测试。
 */
internal object ContributorLogic {
    const val PER_PAGE = 100
    const val MAX_PAGES = 10
    const val CACHE_TTL_MS = 6L * 60L * 60L * 1000L
    private const val MAX_BODY_CHARS = 2_000_000

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** 解析单页 JSON 数组。 */
    fun parsePage(body: String): List<Contributor> {
        if (body.length > MAX_BODY_CHARS) error("贡献者列表数据过大")
        return json.decodeFromString(body)
    }

    /** 过滤机器人 / 空用户名，按 login 去重，并按贡献数降序（同数按用户名升序）排序。 */
    fun normalize(raw: List<Contributor>): List<Contributor> {
        val seen = HashSet<String>()
        val filtered = ArrayList<Contributor>(raw.size)
        for (item in raw) {
            val login = item.login.trim()
            if (login.isEmpty() || item.isBot()) continue
            if (!seen.add(login.lowercase())) continue
            filtered += item.copy(login = login, avatarUrl = item.avatarUrl.trim())
        }
        return filtered.sortedWith(
            compareByDescending<Contributor> { it.contributions }
                .thenBy { it.login.lowercase() }
        )
    }

    /** 自动翻页抓取：每页 [PER_PAGE] 条，返回不足一页停止，最多 [MAX_PAGES] 页。 */
    suspend fun fetchAll(fetchPage: suspend (Int) -> List<Contributor>): List<Contributor> {
        val all = ArrayList<Contributor>()
        for (page in 1..MAX_PAGES) {
            val batch = fetchPage(page)
            all += batch
            if (batch.size < PER_PAGE) break
        }
        return normalize(all)
    }

    fun encodeCache(cache: ContributorCache): String = json.encodeToString(cache)

    /** 缓存解析失败（空文件 / 损坏 JSON / 时间戳非法）时安全返回 null。 */
    fun decodeCache(raw: String?): ContributorCache? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<ContributorCache>(raw) }
            .getOrNull()
            ?.takeIf { it.fetchedAt > 0L }
            ?.let { it.copy(contributors = normalize(it.contributors)) }
    }

    fun isCacheFresh(cache: ContributorCache, now: Long, ttl: Long = CACHE_TTL_MS): Boolean =
        ttl > 0L && now >= cache.fetchedAt && now - cache.fetchedAt < ttl

    /**
     * 加载策略：
     * 1. 本地缓存未过期 → 直接使用缓存，不请求网络；
     * 2. 缓存过期或不存在 → 抓取网络并写回缓存；
     * 3. 网络失败 → 有缓存时回退任意最近一次成功缓存（stale = true），无缓存时抛出异常。
     */
    suspend fun load(
        now: Long,
        ttl: Long = CACHE_TTL_MS,
        readCache: () -> String?,
        writeCache: (String) -> Unit,
        fetch: suspend () -> List<Contributor>
    ): ContributorLoadResult {
        val cached = decodeCache(readCache())
        if (cached != null && isCacheFresh(cached, now, ttl)) {
            return ContributorLoadResult(
                contributors = cached.contributors,
                fetchedAt = cached.fetchedAt,
                fromCache = true,
                stale = false
            )
        }
        return try {
            val fresh = normalize(fetch())
            runCatching {
                writeCache(encodeCache(ContributorCache(fetchedAt = now, contributors = fresh)))
            }
            ContributorLoadResult(
                contributors = fresh,
                fetchedAt = now,
                fromCache = false,
                stale = false
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (cached != null) {
                ContributorLoadResult(
                    contributors = cached.contributors,
                    fetchedAt = cached.fetchedAt,
                    fromCache = true,
                    stale = true
                )
            } else {
                throw e
            }
        }
    }
}
