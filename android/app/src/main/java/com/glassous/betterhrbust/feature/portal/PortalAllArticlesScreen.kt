package com.glassous.betterhrbust.feature.portal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.mutableIntStateOf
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
import com.glassous.betterhrbust.core.model.PortalArticle
import com.glassous.betterhrbust.core.model.PortalListItem
import com.glassous.betterhrbust.core.model.PortalPager
import com.glassous.betterhrbust.core.ui.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.FixedPageTopBar
import com.glassous.betterhrbust.core.ui.components.PageBackdropBox
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.data.repository.PortalCatalog
import com.glassous.betterhrbust.data.repository.Resource
import kotlinx.coroutines.launch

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
    val repository = remember { BetterHrbustApp.instance.portalRepository }
    val scope = rememberCoroutineScope()

    var articles by remember { mutableStateOf(emptyList<PortalListItem>()) }
    var pager by remember { mutableStateOf<PortalPager?>(null) }
    var page by remember { mutableIntStateOf(1) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    var articleVisible by remember { mutableStateOf(false) }
    var article by remember { mutableStateOf<PortalArticle?>(null) }
    var articleLoading by remember { mutableStateOf(false) }
    var articleError by remember { mutableStateOf("") }
    var lastArticleId by remember { mutableStateOf("") }

    fun openArticleById(articleId: String) {
        articleVisible = true
        article = null
        articleError = ""
        articleLoading = true
        lastArticleId = articleId
        scope.launch {
            repository.article(articleId).collect { resource ->
                when (resource) {
                    Resource.Loading -> articleLoading = true
                    is Resource.Success -> {
                        article = resource.data
                        articleLoading = false
                    }

                    is Resource.Error -> {
                        articleError = resource.message
                        articleLoading = false
                    }
                }
            }
        }
    }

    fun load(targetPage: Int, append: Boolean) {
        if (append) loadingMore = true else loading = true
        error = ""
        scope.launch {
            repository.column(column.columnId, per = PAGE_SIZE, page = targetPage)
                .collect { resource ->
                    when (resource) {
                        Resource.Loading -> Unit
                        is Resource.Success -> {
                            articles = if (append) {
                                articles + resource.data.items
                            } else {
                                resource.data.items
                            }
                            pager = resource.data.pager
                            page = targetPage
                            loading = false
                            loadingMore = false
                        }

                        is Resource.Error -> {
                            error = resource.message
                            loading = false
                            loadingMore = false
                        }
                    }
                }
        }
    }

    LaunchedEffect(column) { load(1, append = false) }

    fun openListItem(item: PortalListItem) {
        if (item.external || item.articleId.isBlank()) {
            ExternalLinks.open(context, item.href)
            return
        }
        openArticleById(item.articleId)
    }

    PageBackdropBox(
        modifier = modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = column.title, onBack = onBack) }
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
                            text = column.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val total = pager?.total ?: articles.size
                        Text(
                            text = if (loading) "正在加载…" else "共 $total 条",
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
                        Text(text = "官网", style = MaterialTheme.typography.labelMedium)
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
                    PortalSectionError(error, onRetry = { load(page, append = articles.isNotEmpty()) })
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
                            text = "该栏目暂无可展示内容",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            items(articles.size) { index ->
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

            if (pager != null && page < (pager?.pageCount ?: 1)) {
                item(key = "more") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = { load(page + 1, append = true) },
                            enabled = !loadingMore,
                            shape = AppShapes.Pill,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (loadingMore) {
                                CircularWavyProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(text = if (loadingMore) "正在加载" else "加载更多")
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "第 $page / ${pager?.pageCount ?: 1} 页",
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

        if (articleVisible) {
            PortalArticleSheet(
                article = article,
                loading = articleLoading,
                error = articleError,
                onRetry = { if (lastArticleId.isNotBlank()) openArticleById(lastArticleId) },
                onDismiss = { articleVisible = false },
                onOpenExternal = { url -> ExternalLinks.open(context, url) }
            )
        }
    }
}
