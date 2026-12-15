package com.glassous.betterhrbust.feature.portal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.model.PortalArticle
import com.glassous.betterhrbust.core.model.PortalColumnResult
import com.glassous.betterhrbust.core.model.PortalListItem
import com.glassous.betterhrbust.core.ui.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.clearFocusOnTapOutside
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.betterhrbust.core.ui.components.FixedPageTopBar
import com.glassous.betterhrbust.core.ui.components.PageBackdropBox
import com.glassous.betterhrbust.core.ui.components.LocalSecondaryPageNavigator
import com.glassous.betterhrbust.core.ui.components.SecondarySharedOrigin
import com.glassous.betterhrbust.core.ui.components.pageTopBarTopPadding
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.data.repository.PortalCatalog
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.navigation.PortalAllNewsRoute
import com.glassous.betterhrbust.navigation.PortalAllNoticesRoute
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** 首屏展示条数与三级页保持一致，确保共享元素能按同一批行配对 */
private val NOTICE_PREVIEW = PortalAllColumn.NOTICES.previewCount
private val NEWS_PREVIEW = PortalAllColumn.NEWS.previewCount

/**
 * 教务动态（门户第一页）：公告、新闻、成果、双创与教务处介绍。
 *
 * 公告 / 新闻各带「查看全部」，压栈打开三级页面，标题与前 N 条行接入共享元素。
 */
@Composable
fun PortalNewsScreen(
    onBack: () -> Unit,
    onOpenFiles: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val repository = remember { BetterHrbustApp.instance.portalRepository }
    val navigator = LocalSecondaryPageNavigator.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val blocks = remember { mutableStateMapOf<String, Resource<PortalColumnResult>?>() }
    var refreshing by remember { mutableStateOf(false) }
    var loadingAll by remember { mutableStateOf(false) }
    var updatedAt by remember { mutableLongStateOf(0L) }

    var searchInput by remember { mutableStateOf("") }
    var searchKeyword by remember { mutableStateOf("") }
    var searchResource by remember { mutableStateOf<Resource<List<PortalListItem>>?>(null) }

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

    fun openListItem(item: PortalListItem) {
        if (item.external || item.articleId.isBlank()) {
            ExternalLinks.open(context, item.href)
            return
        }
        openArticleById(item.articleId)
    }

    fun loadBlock(
        key: String,
        loader: () -> Flow<Resource<PortalColumnResult>>
    ) {
        scope.launch { loader().collect { blocks[key] = it } }
    }

    fun loadAll(force: Boolean = false) {
        if (loadingAll) return
        loadingAll = true
        if (force) {
            repository.clearCache()
            refreshing = true
        }
        scope.launch {
            coroutineScope {
                loadBlock("notices") {
                    repository.column(PortalCatalog.NOTICES.id, PortalCatalog.NOTICES.per)
                }
                loadBlock("news") {
                    repository.column(PortalCatalog.NEWS.id, PortalCatalog.NEWS.per)
                }
                loadBlock("achievements") {
                    repository.column(PortalCatalog.ACHIEVEMENTS.id, PortalCatalog.ACHIEVEMENTS.per)
                }
                loadBlock("innovation") {
                    repository.column(PortalCatalog.INNOVATION.id, PortalCatalog.INNOVATION.per)
                }
                loadBlock("hot") {
                    repository.column(PortalCatalog.HOT.id, PortalCatalog.HOT.per)
                }
            }
            updatedAt = repository.lastSuccessAt
            refreshing = false
            loadingAll = false
        }
    }

    LaunchedEffect(Unit) { loadAll() }

    fun runSearch() {
        val text = searchInput.trim()
        searchKeyword = text
        if (text.isEmpty()) {
            searchResource = null
            return
        }
        scope.launch {
            repository.search(text, PortalCatalog.NOTICES.id).collect { searchResource = it }
        }
    }



    PageBackdropBox(
        modifier = modifier
            .fillMaxSize()
            .clearFocusOnTapOutside(),
        topBar = { FixedPageTopBar(title = "教务动态", onBack = onBack) }
    ) {
        AppPullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { loadAll(force = true) },
            clipIndicatorAtTopPadding = false,
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                state = listState,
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
                        title = "教务动态",
                        subtitle = "公告、新闻与教学成果，免登录可查看",
                        updatedText = formatUpdatedAt(updatedAt),
                        onRefresh = { loadAll(force = true) },
                        showSearch = true,
                        searchInput = searchInput,
                        onSearchChange = { searchInput = it },
                        onSearchSubmit = { runSearch() },
                        searching = searchResource is Resource.Loading,
                        onClearSearch = {
                            searchInput = ""
                            searchKeyword = ""
                            searchResource = null
                        },
                        pills = {
                            PortalQuickPill(
                                text = "教务公告",
                                icon = Icons.Outlined.Campaign,
                                onClick = { scope.launch { listState.animateScrollToItem(2 + searchOffset(searchKeyword)) } }
                            )
                            PortalQuickPill(
                                text = "教学新闻",
                                icon = Icons.Outlined.Newspaper,
                                onClick = { scope.launch { listState.animateScrollToItem(3 + searchOffset(searchKeyword)) } }
                            )
                            PortalQuickPill(
                                text = "教务资料",
                                icon = Icons.Outlined.FolderOpen,
                                onClick = onOpenFiles
                            )
                        }
                    )
                }

                if (searchKeyword.isNotBlank()) {
                    item(key = "search") {
                        PortalSearchResultCard(
                            keyword = searchKeyword,
                            resource = searchResource,
                            onRetry = { runSearch() },
                            onOpen = { openListItem(it) }
                        )
                    }
                }

                item(key = "useful") {
                    PortalUsefulCard(onOpen = { openArticleById(it.id) })
                }

                item(key = "notices") {
                    PortalSectionCard(
                        title = "教务公告",
                        subtitle = "考试、选课、学籍与教学安排的最新通知",
                        resource = blocks["notices"],
                        emptyText = "教务处暂未发布公告",
                        onRetry = {
                            loadBlock("notices") {
                                repository.column(PortalCatalog.NOTICES.id, PortalCatalog.NOTICES.per)
                            }
                        },
                        onOpen = { openListItem(it) },
                        limit = NOTICE_PREVIEW,
                        onShowAll = {
                            navigator?.push(
                                PortalAllNoticesRoute,
                                SecondarySharedOrigin.PORTAL_NOTICES_ALL
                            )
                        },
                        origin = SecondarySharedOrigin.PORTAL_NOTICES_ALL
                    )
                }

                item(key = "news") {
                    PortalSectionCard(
                        title = "教学新闻",
                        subtitle = "教学改革、竞赛与校园教学活动",
                        resource = blocks["news"],
                        emptyText = "暂无教学新闻",
                        onRetry = {
                            loadBlock("news") {
                                repository.column(PortalCatalog.NEWS.id, PortalCatalog.NEWS.per)
                            }
                        },
                        onOpen = { openListItem(it) },
                        limit = NEWS_PREVIEW,
                        onShowAll = {
                            navigator?.push(
                                PortalAllNewsRoute,
                                SecondarySharedOrigin.PORTAL_NEWS_ALL
                            )
                        },
                        origin = SecondarySharedOrigin.PORTAL_NEWS_ALL
                    )
                }

                item(key = "achievements") {
                    PortalSectionCard(
                        title = "教学成果",
                        subtitle = "教学改革与成果展示",
                        resource = blocks["achievements"],
                        emptyText = "暂无成果展示",
                        onRetry = {
                            loadBlock("achievements") {
                                repository.column(PortalCatalog.ACHIEVEMENTS.id, PortalCatalog.ACHIEVEMENTS.per)
                            }
                        },
                        onOpen = { openListItem(it) }
                    )
                }

                item(key = "innovation") {
                    PortalSectionCard(
                        title = "创新创业",
                        subtitle = "大创项目、竞赛与双创通知",
                        resource = blocks["innovation"],
                        emptyText = "该栏目暂无可展示内容",
                        onRetry = {
                            loadBlock("innovation") {
                                repository.column(PortalCatalog.INNOVATION.id, PortalCatalog.INNOVATION.per)
                            }
                        },
                        onOpen = { openListItem(it) }
                    )
                }

                item(key = "hot") {
                    PortalSectionCard(
                        title = "关于教务处",
                        subtitle = "处室介绍与联系方式",
                        resource = blocks["hot"],
                        emptyText = "暂无介绍",
                        onRetry = {
                            loadBlock("hot") {
                                repository.column(PortalCatalog.HOT.id, PortalCatalog.HOT.per)
                            }
                        },
                        onOpen = { openListItem(it) }
                    )
                }

                item(key = "mailbox") {
                    PortalMailboxCard(
                        onCopy = {
                            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE)
                                as? ClipboardManager
                            manager?.setPrimaryClip(
                                ClipData.newPlainText("教务处信箱", PortalCatalog.MAILBOX)
                            )
                            Toast.makeText(context, "已复制邮箱地址", Toast.LENGTH_SHORT).show()
                        },
                        onMail = { ExternalLinks.sendMail(context, PortalCatalog.MAILBOX) }
                    )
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
                onRetry = { if (lastArticleId.isNotBlank()) openArticleById(lastArticleId) },
                onDismiss = { articleVisible = false },
                onOpenExternal = { url -> ExternalLinks.open(context, url) }
            )
        }
    }
}

/** 搜索结果区块会让下方分区整体下移一位 */
private fun searchOffset(keyword: String): Int = if (keyword.isNotBlank()) 1 else 0
