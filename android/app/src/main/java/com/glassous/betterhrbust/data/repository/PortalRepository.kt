package com.glassous.betterhrbust.data.repository

import com.glassous.betterhrbust.core.model.PortalArticle
import com.glassous.betterhrbust.core.model.PortalColumnResult
import com.glassous.betterhrbust.core.model.PortalDownloadGroup
import com.glassous.betterhrbust.core.model.PortalListItem
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.core.network.CharsetDecoderHelper
import com.glassous.betterhrbust.core.parser.PortalParsers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * 教务处门户数据（`/homepage` 公开站）。
 *
 * 与其它 Repository 的差异只有两点，都是为了门户页的形态：
 * 1. **纯在线**：门户是公开信息，不落 Room、不进 `AcademicSyncManager`；
 * 2. **内存缓存 + 限流**：首屏一次铺开十几个栏目，必须把并发压到 4 条以内，
 *    否则弱网下 TTFB 叠加会让整页迟迟不出内容。单块失败可单独重试，互不影响。
 */
class PortalRepository(private val client: AcademicHttpClient) {

    companion object {
        /** 门户内容更新频率低，10 分钟内直接吃内存缓存 */
        private const val CACHE_TTL_MILLIS = 10 * 60 * 1000L

        /** 门户页首屏最多同时 4 条请求 */
        private const val MAX_CONCURRENCY = 4
    }

    private class CacheEntry(val at: Long, val value: Any)

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val semaphore = Semaphore(MAX_CONCURRENCY)

    @Volatile
    var lastSuccessAt: Long = 0L
        private set

    /**
     * 栏目分页列表；`infoArticleList` 无数据时回退到 `info.do` 取单篇栏目。
     *
     * [force] 供下拉刷新绕过 10 分钟内存缓存，避免手动刷新仍回放旧公告。
     */
    fun column(
        columnId: Int,
        per: Int = 12,
        page: Int = 1,
        force: Boolean = false
    ): Flow<Resource<PortalColumnResult>> = flow {
        emit(Resource.Loading)
        try {
            emit(Resource.Success(loadColumn(columnId, per, page, force)))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            emit(Resource.Error(friendlyMessage(e), e))
        }
    }

    /** 单篇栏目（info.do）：条目 + `#article` 正文 */
    fun columnPage(columnId: Int): Flow<Resource<PortalColumnResult>> = flow {
        emit(Resource.Loading)
        try {
            emit(Resource.Success(loadColumnPage(columnId)))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            emit(Resource.Error(friendlyMessage(e), e))
        }
    }

    /**
     * 资料下载：门户的 344 是聚合栏目，其 `infoArticleList` 返回 0 条，
     * 必须逐个子栏目拉取后再分组。单个子栏目失败不影响其它分组。
     */
    fun downloads(perGroup: Int = 4): Flow<Resource<List<PortalDownloadGroup>>> = flow {
        emit(Resource.Loading)
        try {
            emit(Resource.Success(loadDownloads(perGroup)))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            emit(Resource.Error(friendlyMessage(e), e))
        }
    }

    /** 文章详情 */
    fun article(articleId: String): Flow<Resource<PortalArticle>> = flow {
        require(articleId.isNotBlank()) { "文章编号为空" }
        emit(Resource.Loading)
        try {
            emit(Resource.Success(loadArticle(articleId)))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            emit(Resource.Error(friendlyMessage(e), e))
        }
    }

    /** 站内搜索：`domainColumnId` 必须给具体栏目，否则服务端返回 0 条 */
    fun search(keyword: String, columnId: Int = PortalCatalog.NOTICES.id): Flow<Resource<List<PortalListItem>>> = flow {
        val text = keyword.trim()
        if (text.isEmpty()) {
            emit(Resource.Success(emptyList()))
            return@flow
        }
        emit(Resource.Loading)
        try {
            emit(Resource.Success(loadSearch(text, columnId)))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            emit(Resource.Error(friendlyMessage(e), e))
        }
    }

    /** 手动刷新前清空缓存 */
    fun clearCache() {
        cache.clear()
    }

    // ------------------------------------------------------------ 内部实现

    private suspend fun loadColumn(
        columnId: Int,
        per: Int,
        page: Int,
        force: Boolean = false
    ): PortalColumnResult =
        cached("col:$columnId:$page:$per", force) {
            withRetry {
                semaphore.withPermit {
                    val query = buildString {
                        append("infoArticleList.do?sortColumn=publicationDate")
                        append("&pagingNumberPer=").append(per)
                        append("&columnId=").append(columnId)
                        append("&sortDirection=-1")
                        append("&pagingPage=").append(page).append('&')
                    }
                    val html = portalGet("homepage/$query")
                    val title = PortalParsers.parseColumnTitle(html)
                    val parsed = PortalParsers.parseList(html)
                    if (parsed.items.isNotEmpty()) {
                        parsed.copy(columnId = columnId, title = title)
                    } else {
                        // 热点新闻等单篇栏目在 infoArticleList 下可能没有条目，回退 info.do
                        val fallback = portalGet("homepage/info.do?columnId=$columnId")
                        PortalParsers.parseList(fallback).copy(
                            columnId = columnId,
                            title = title.ifBlank { PortalParsers.parseColumnTitle(fallback) },
                            fromSingleColumn = true
                        )
                    }
                }
            }
        }

    private suspend fun loadDownloads(perGroup: Int): List<PortalDownloadGroup> = coroutineScope {
        PortalCatalog.DOWNLOAD_GROUPS.map { group ->
            async {
                try {
                    val result = loadColumn(group.id, per = perGroup, page = 1)
                    if (result.items.isEmpty()) return@async null
                    PortalDownloadGroup(
                        columnId = group.id,
                        name = result.title.ifBlank { group.name },
                        items = result.items.take(perGroup)
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null // 单个子栏目失败不拖垮整页，其余分组照常展示
                }
            }
        }.awaitAll().filterNotNull()
    }

    private suspend fun loadColumnPage(columnId: Int): PortalColumnResult =
        cached("page:$columnId") {
            withRetry {
                semaphore.withPermit {
                    val html = portalGet("homepage/info.do?columnId=$columnId")
                    val article = PortalParsers.parseColumnArticle(html)
                    PortalParsers.parseList(html).copy(
                        columnId = columnId,
                        title = article?.title.orEmpty().ifBlank {
                            PortalParsers.parseColumnTitle(html)
                        },
                        article = article
                    )
                }
            }
        }

    private suspend fun loadArticle(articleId: String): PortalArticle =
        cached("article:$articleId") {
            withRetry {
                semaphore.withPermit {
                    val path = "homepage/infoSingleArticle.do?articleId=$articleId"
                    val html = portalGet(path)
                    PortalParsers.parseArticle(html, sourceUrl = path)
                }
            }
        }

    private suspend fun loadSearch(keyword: String, columnId: Int): List<PortalListItem> =
        cached("search:$columnId:$keyword") {
            withRetry {
                semaphore.withPermit {
                    val html = client.post(
                        "homepage/findArticleList.do",
                        formBody = mapOf(
                            "pubStatus" to "",
                            "domainColumnId" to columnId.toString(),
                            "includeSubColumn" to "1",
                            "keyword" to keyword
                        ),
                        preferredCharset = CharsetDecoderHelper.UTF_8,
                        sessionSensitive = false
                    )
                    PortalParsers.parseSearch(html)
                }
            }
        }

    private suspend fun portalGet(path: String): String = client.get(
        path,
        preferredCharset = CharsetDecoderHelper.UTF_8,
        sessionSensitive = false
    )

    private suspend fun <T : Any> cached(key: String, force: Boolean = false, loader: suspend () -> T): T {
        val hit = cache[key]
        val now = System.currentTimeMillis()
        if (!force && hit != null && now - hit.at < CACHE_TTL_MILLIS) {
            lastSuccessAt = hit.at
            @Suppress("UNCHECKED_CAST")
            return hit.value as T
        }
        val value = loader()
        val stamp = System.currentTimeMillis()
        cache[key] = CacheEntry(stamp, value)
        lastSuccessAt = stamp
        return value
    }

    /** 网络抖动与 5xx 重试一次；4xx 与 VPN 过期说明请求无法直接重试 */
    private suspend fun <T> withRetry(block: suspend () -> T): T = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (vpn: com.glassous.betterhrbust.core.network.VpnExpiredException) {
        throw vpn
    } catch (first: IOException) {
        if (isClientError(first)) throw first
        block()
    }

    private fun isClientError(error: IOException): Boolean =
        Regex("^HTTP 4\\d\\d").containsMatchIn(error.message.orEmpty())

    private fun friendlyMessage(error: Throwable): String {
        val raw = error.message.orEmpty()
        return when {
            raw.startsWith("HTTP ") -> "门户请求失败（$raw）"
            raw.contains("timeout", true) || raw.contains("timed out", true) ->
                "门户请求超时，请稍后重试"
            raw.contains("Unable to resolve host", true) ||
                raw.contains("Failed to connect", true) ||
                raw.contains("Connection", true) ->
                "无法连接教务处门户，请检查网络后重试"
            raw.isBlank() -> "门户加载失败，请稍后重试"
            else -> raw
        }
    }
}
