package com.glassous.betterhrbust.feature.portal

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.core.model.PortalListItem
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.data.repository.PortalCatalog
import com.glassous.betterhrbust.data.repository.Resource
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job

/** 三级「查看全部」页面支持的栏目 */
enum class PortalAllColumn(
    val columnId: Int,
    val title: String,
    val subtitle: String,
    /** 与二级页面首屏条数一致，用于行共享元素配对 */
    val previewCount: Int
) {
    NOTICES(
        columnId = 354,
        title = "全部公告",
        subtitle = "教务公告 · 按发布时间倒序",
        previewCount = 6
    ),
    NEWS(
        columnId = 355,
        title = "全部教学新闻",
        subtitle = "教学新闻 · 按发布时间倒序",
        previewCount = 5
    )
}

private const val PAGE_SIZE = 20

/**
 * 栏目全部文章（三级页面）。
 *
 * 由二级页「查看全部」压栈打开：标题与二级分区标题共享，
 * 首屏前 [PortalAllColumn.previewCount] 条与二级页显示的那几条共享元素连续形变。
 */
@Composable
fun PortalAllArticlesScreen(
    column: PortalAllColumn,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val english = isEnglish()
    val repository = remember { BetterHrbustApp.instance.portalRepository }
    val scope = rememberCoroutineScope()

    var paging by remember(column.columnId) { mutableStateOf(PortalPagingState(column.columnId)) }
    val requestGate = remember { PortalRequestGate() }
    var loadJob by remember { mutableStateOf<Job?>(null) }
    var selectedArticle by rememberSaveable(column.columnId) { mutableStateOf<String?>(null) }

    fun load(request: PortalPageRequest) {
        val retry = paging.failed == request || (!request.append && paging.page > 0)
        val begun = paging.begin(request)
        if (begun == paging) return
        paging = begun
        val ticket = requestGate.begin("page")
        loadJob?.cancel()
        loadJob = scope.launch {
            try {
                // Retry a failed target page from the server, not an earlier successful cache.
                repository.column(request.columnId, per = PAGE_SIZE, page = request.targetPage,
                    force = retry)
                    .collect { resource ->
                        if (requestGate.accepts(ticket)) {
                            paging = when (resource) {
                                Resource.Loading -> paging
                                is Resource.Success -> paging.accept(request, resource.data)
                                is Resource.Error -> paging.fail(request, resource.message)
                            }
                        }
                    }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                if (requestGate.accepts(ticket)) paging = paging.fail(request, failure.message ?: AppLocale.tr(context, "栏目读取失败", "Failed to load section"))
            }
        }
    }

    LaunchedEffect(column.columnId) {
        requestGate.invalidate("page")
        loadJob?.cancel()
        load(paging.initial())
    }
    val articles = paging.articles
    val pager = paging.pager
    val page = paging.page
    val loading = paging.loading
    val loadingMore = paging.loadingMore
    val error = paging.error

    fun openListItem(item: PortalListItem) {
        if (item.external || item.articleId.isBlank()) {
            ExternalLinks.open(context, item.href)
            return
        }
        selectedArticle = item.articleId
    }

    PortalReaderLayout(modifier, selectedArticle, onDismiss = { selectedArticle = null }) {
        val colTitle = if (english) when (column) {
            PortalAllColumn.NOTICES -> "All Notices"
            PortalAllColumn.NEWS -> "All News"
        } else column.title
        val colSubtitle = if (english) when (column) {
            PortalAllColumn.NOTICES -> "Academic notices · newest first"
            PortalAllColumn.NEWS -> "Teaching news · newest first"
        } else column.subtitle
        PageBackdropBox(
            modifier = Modifier.fillMaxSize(),
            topBar = { FixedPageTopBar(title = colTitle, onBack = onBack) }
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = pageTopBarTopPadding(),
                    bottom = LocalBottomContentInset.current + 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "summary") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = colSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = when {
                                    loading -> L("正在加载…", "Loading…")
                                    error.isNotBlank() && page == 0 -> L("尚未成功读取", "Not loaded yet")
                                    pager != null && pager.total >= articles.size && pager.total > 0 -> L("已读取 ${articles.size} / ${pager.total} 条", "Loaded ${articles.size} / ${pager.total}")
                                    else -> L("已读取 ${articles.size} 条", "Loaded ${articles.size}")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = {
                                ExternalLinks.open(
                                    context,
                                    "homepage/info.do?columnId=${column.columnId}"
                                )
                            }
                        ) {
                            Text(text = L("官网", "Website"), style = MaterialTheme.typography.labelMedium)
                            Icon(
                                imageVector = Icons.Outlined.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(start = 4.dp)
                                    .size(14.dp)
                            )
                        }
                    }
                }

                if (error.isNotBlank()) {
                    item(key = "error") {
                        Column {
                            PortalSectionError(error, onRetry = { paging.failed?.let(::load) })
                            if (paging.failed?.append == true) {
                                TextButton(onClick = { load(paging.initial()) },
                                    modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
                                    Text(L("重新读取第一页", "Reload Page 1"))
                                }
                            }
                        }
                    }
                }

                if (loading && articles.isEmpty()) {
                    item(key = "loading") {
                        TonalSurfaceCard(contentPadding = PaddingValues(18.dp)) {
                            PortalSectionSkeleton()
                        }
                    }
                }

                if (!loading && articles.isEmpty() && error.isBlank()) {
                    item(key = "empty") {
                        TonalSurfaceCard(contentPadding = PaddingValues(18.dp)) {
                            Text(
                                text = L("该栏目暂无可展示内容", "No articles in this section"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                items(articles.size, key = { index -> portalArticleIdentity(articles[index]) }) { index ->
                    val articleItem = articles[index]
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (index > 0) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                thickness = 0.5.dp
                            )
                        }
                        PortalArticleRow(
                            item = articleItem,
                            onOpen = { openListItem(articleItem) }
                        )
                    }
                }

                if (paging.hasMore && paging.failed == null) {
                    item(key = "more") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = { paging.next()?.let(::load) },
                                enabled = paging.pending == null,
                                shape = AppShapes.Pill,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                if (loadingMore) {
                                    CircularWavyProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text(text = if (loadingMore) L("正在加载", "Loading") else L("加载更多", "Load More"))
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = pager?.let { L("第 $page / ${it.pageCount} 页", "Page $page / ${it.pageCount}") } ?: L("已读取第 $page 页", "Page $page loaded"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Normal,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                item(key = "foot") {
                    PortalFootnote()
                }
            }

        }
    }
}
