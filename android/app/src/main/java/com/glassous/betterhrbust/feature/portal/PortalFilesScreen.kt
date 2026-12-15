package com.glassous.betterhrbust.feature.portal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.model.PortalArticle
import com.glassous.betterhrbust.core.model.PortalDownloadGroup
import com.glassous.betterhrbust.core.model.PortalListItem
import com.glassous.betterhrbust.core.ui.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.betterhrbust.core.ui.components.FixedPageTopBar
import com.glassous.betterhrbust.core.ui.components.PageBackdropBox
import com.glassous.betterhrbust.core.ui.components.pageTopBarTopPadding
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.data.repository.PortalCatalog
import com.glassous.betterhrbust.data.repository.Resource
import kotlinx.coroutines.launch

/**
 * 教务资料（门户第二页）：资料下载、常用资料、机构与制度、处长信箱。
 *
 * 资料下载按子栏目逐项拉取（门户 344 是聚合栏目，直接查返回 0 条）。
 */
@Composable
fun PortalFilesScreen(
    onBack: () -> Unit,
    onOpenNews: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val repository = remember { BetterHrbustApp.instance.portalRepository }
    val scope = rememberCoroutineScope()

    var downloads by remember { mutableStateOf<Resource<List<PortalDownloadGroup>>?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var loadingAll by remember { mutableStateOf(false) }
    var updatedAt by remember { mutableLongStateOf(0L) }

    var articleVisible by remember { mutableStateOf(false) }
    var article by remember { mutableStateOf<PortalArticle?>(null) }
    var articleLoading by remember { mutableStateOf(false) }
    var articleError by remember { mutableStateOf("") }
    var lastPage by remember { mutableStateOf<PortalCatalog.StaticPage?>(null) }
    var lastArticleId by remember { mutableStateOf("") }
    var majorsVisible by remember { mutableStateOf(false) }

    fun openArticleById(articleId: String) {
        articleVisible = true
        article = null
        articleError = ""
        articleLoading = true
        lastArticleId = articleId
        lastPage = null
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

    fun openStaticPage(page: PortalCatalog.StaticPage) {
        if (page.key == PortalCatalog.MAJORS_PAGE_KEY) {
            majorsVisible = true
            return
        }
        articleVisible = true
        article = null
        articleError = ""
        articleLoading = true
        lastPage = page
        lastArticleId = ""
        scope.launch {
            repository.columnPage(page.columnId).collect { resource ->
                when (resource) {
                    Resource.Loading -> articleLoading = true
                    is Resource.Error -> {
                        articleError = resource.message
                        articleLoading = false
                    }

                    is Resource.Success -> {
                        val data = resource.data
                        val inline = data.article
                        val firstArticleId = data.items.firstOrNull()?.articleId.orEmpty()
                        when {
                            inline != null -> {
                                article = inline
                                articleLoading = false
                            }

                            firstArticleId.isNotBlank() -> openArticleById(firstArticleId)

                            else -> {
                                article = PortalArticle(
                                    title = page.name,
                                    note = "该栏目暂无独立文章，内容以教务处官网为准。",
                                    sourceUrl = "homepage/info.do?columnId=${page.columnId}"
                                )
                                articleLoading = false
                            }
                        }
                    }
                }
            }
        }
    }

    fun openListItem(item: PortalListItem) {
        if (item.external || item.articleId.isBlank()) {
            ExternalLinks.open(context, item.href)
            return
        }
        openArticleById(item.articleId)
    }

    fun loadAll(force: Boolean = false) {
        if (loadingAll) return
        loadingAll = true
        if (force) {
            repository.clearCache()
            refreshing = true
        }
        scope.launch {
            repository.downloads().collect { downloads = it }
            updatedAt = repository.lastSuccessAt
            refreshing = false
            loadingAll = false
        }
    }

    LaunchedEffect(Unit) { loadAll() }

    PageBackdropBox(
        modifier = modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = "教务资料", onBack = onBack) }
    ) {
        AppPullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { loadAll(force = true) },
            clipIndicatorAtTopPadding = false,
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = pageTopBarTopPadding(),
                    bottom = LocalBottomContentInset.current + 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "hero") {
                    PortalHeroCard(
                        title = "教务资料",
                        subtitle = "资料下载、常用资料与办事依据",
                        updatedText = formatUpdatedAt(updatedAt),
                        onRefresh = { loadAll(force = true) },
                        pills = {
                            PortalQuickPill(
                                text = "教务动态",
                                icon = Icons.Outlined.Campaign,
                                onClick = onOpenNews
                            )
                        }
                    )
                }

                item(key = "downloads") {
                    PortalDownloadsCard(
                        resource = downloads,
                        onRetry = { loadAll(force = true) },
                        onOpen = { openListItem(it) }
                    )
                }

                item(key = "useful") {
                    PortalUsefulCard(onOpen = { openArticleById(it.id) })
                }

                item(key = "pages") {
                    PortalPagesCard(onOpen = { openStaticPage(it) })
                }

                item(key = "foot") {
                    PortalFootnote()
                }
            }
        }

        if (articleVisible) {
            PortalArticleSheet(
                article = article,
                loading = articleLoading,
                error = articleError,
                onRetry = {
                    when {
                        lastArticleId.isNotBlank() -> openArticleById(lastArticleId)
                        lastPage != null -> openStaticPage(lastPage!!)
                    }
                },
                onDismiss = { articleVisible = false },
                onOpenExternal = { url -> ExternalLinks.open(context, url) }
            )
        }

        if (majorsVisible) {
            PortalMajorsSheet(onDismiss = { majorsVisible = false })
        }
    }
}
