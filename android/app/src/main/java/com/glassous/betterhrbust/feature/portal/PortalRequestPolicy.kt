package com.glassous.betterhrbust.feature.portal

import com.glassous.betterhrbust.core.model.PortalColumnResult
import com.glassous.betterhrbust.core.model.PortalListItem
import com.glassous.betterhrbust.core.model.PortalPager
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** The UI accepts a response only if it still belongs to the latest action for that lane. */
internal class PortalRequestGate {
    data class Ticket(val lane: String, val sequence: Long)
    private var sequence = 0L
    private val latest = mutableMapOf<String, Long>()
    fun begin(lane: String): Ticket = Ticket(lane, ++sequence).also { latest[lane] = it.sequence }
    fun invalidate(lane: String) { latest.remove(lane) }
    fun accepts(ticket: Ticket): Boolean = latest[ticket.lane] == ticket.sequence
}

/** All launched children belong to this scope; refresh really waits until all requested blocks finish. */
internal suspend fun <T> loadPortalBatch(items: List<T>, load: suspend (T) -> Unit) = coroutineScope {
    items.forEach { item -> launch { load(item) } }
}

internal data class PortalPageRequest(val columnId: Int, val targetPage: Int, val append: Boolean)

internal fun portalArticleIdentity(item: PortalListItem): String = when {
    !item.external && item.articleId.isNotBlank() -> "article:${item.articleId}"
    item.href.isNotBlank() -> "url:${item.href}"
    else -> "text:${item.date}|${item.title}"
}

internal data class PortalPagingState(
    val columnId: Int,
    val articles: List<PortalListItem> = emptyList(),
    val pager: PortalPager? = null,
    val page: Int = 0,
    val nextOn: Boolean = false,
    val pending: PortalPageRequest? = null,
    val failed: PortalPageRequest? = null,
    val error: String = ""
) {
    val hasMore: Boolean get() = page > 0 && (pager?.let { page < it.pageCount } ?: nextOn)
    val loading: Boolean get() = pending?.append == false || (page == 0 && error.isBlank())
    val loadingMore: Boolean get() = pending?.append == true

    fun initial() = PortalPageRequest(columnId, 1, append = false)
    fun next(): PortalPageRequest? =
        if (hasMore && pending == null && failed == null) PortalPageRequest(columnId, page + 1, append = true) else null

    fun begin(request: PortalPageRequest): PortalPagingState {
        if (pending != null || request.columnId != columnId || request.targetPage < 1) return this
        if (request.append && request.targetPage != page + 1) return this
        return copy(pending = request, failed = null, error = "")
    }

    fun fail(request: PortalPageRequest, message: String): PortalPagingState =
        if (pending == request) copy(pending = null, failed = request, error = message) else this

    fun accept(request: PortalPageRequest, result: PortalColumnResult): PortalPagingState {
        if (pending != request) return this
        if ((result.columnId != 0 && result.columnId != columnId) ||
            (result.pager != null && result.pager.page != request.targetPage) ||
            (request.append && result.fromSingleColumn)) {
            return fail(request, "门户未返回所选栏目第 ${request.targetPage} 页，请重试。")
        }
        val combined = if (request.append) articles + result.items else result.items
        val distinct = combined.distinctBy(::portalArticleIdentity)
        if (request.append && result.items.isNotEmpty() && distinct.size == articles.size) {
            return fail(request, "这一页与已读取内容重复，请重试后再继续。")
        }
        return copy(articles = distinct, pager = result.pager, page = request.targetPage,
            nextOn = result.nextOn, pending = null, failed = null, error = "")
    }
}
