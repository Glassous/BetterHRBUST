package com.glassous.betterhrbust.feature.portal

import androidx.compose.runtime.saveable.rememberSaveable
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
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.model.PortalColumnResult
import com.glassous.betterhrbust.core.model.PortalListItem
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.clearFocusOnTapOutside
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.navigation.LocalSecondaryPageNavigator
import com.glassous.betterhrbust.core.ui.components.AppSharedOrigin
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.data.repository.PortalCatalog
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.navigation.PortalAllNewsRoute
import com.glassous.betterhrbust.navigation.PortalAllNoticesRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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

    var searchInput by rememberSaveable { mutableStateOf("") }
    var searchKeyword by remember { mutableStateOf("") }
    var searchResource by remember { mutableStateOf<Resource<List<PortalListItem>>?>(null) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    val requestGate = remember { PortalRequestGate() }

    var selectedArticle by rememberSaveable { mutableStateOf<String?>(null) }

    fun openListItem(item: PortalListItem) {
        if (item.external || item.articleId.isBlank()) {
            ExternalLinks.open(context, item.href)
            return
        }
        selectedArticle = item.articleId
    }

    suspend fun collectBlock(key: String, loader: () -> Flow<Resource<PortalColumnResult>>) {
        val ticket = requestGate.begin(key)
        blocks[key] = Resource.Loading
        try {
            loader().collect { result ->
                if (requestGate.accepts(ticket)) {
                    blocks[key] = result
                    if (result is Resource.Success) updatedAt = System.currentTimeMillis()
                }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            if (requestGate.accepts(ticket)) blocks[key] = Resource.Error(failure.message ?: AppLocale.tr(context, "栏目读取失败", "Failed to load section"))
        }
    }

    fun loadBlock(key: String, loader: () -> Flow<Resource<PortalColumnResult>>) {
        scope.launch { collectBlock(key, loader) }
    }

    fun loadAll(force: Boolean = false) {
        if (loadingAll) return
        loadingAll = true
        refreshing = force
        if (force) repository.clearCache()
        scope.launch {
            try {
                loadPortalBatch(listOf(
                    "notices" to PortalCatalog.NOTICES, "news" to PortalCatalog.NEWS,
                    "achievements" to PortalCatalog.ACHIEVEMENTS, "innovation" to PortalCatalog.INNOVATION,
                    "hot" to PortalCatalog.HOT
                )) { (key, column) ->
                    collectBlock(key) { repository.column(column.id, column.per, force = force) }
                }
            } finally {
                // All children above run in this batch's structured scope.
                refreshing = false
                loadingAll = false
            }
        }
    }

    LaunchedEffect(Unit) { loadAll() }

    fun clearSearch() {
        requestGate.invalidate("search")
        searchJob?.cancel()
        searchJob = null
        searchKeyword = ""
        searchResource = null
    }

    fun runSearch(keyword: String = searchInput) {
        val text = keyword.trim()
        if (text.isEmpty()) {
            clearSearch()
            return
        }
        if (text == searchKeyword && searchResource is Resource.Loading) return
        val ticket = requestGate.begin("search")
        searchJob?.cancel()
        searchKeyword = text
        searchResource = Resource.Loading
        searchJob = scope.launch {
            try {
                repository.search(text, PortalCatalog.NOTICES.id).collect { result ->
                    if (requestGate.accepts(ticket)) searchResource = result
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                if (requestGate.accepts(ticket)) searchResource = Resource.Error(failure.message ?: AppLocale.tr(context, "公告搜索失败", "Notice search failed"))
            }
        }
    }

    PortalReaderLayout(modifier, selectedArticle, onDismiss = { selectedArticle = null }) {
        PageBackdropBox(
            modifier = Modifier
                .fillMaxSize()
                .clearFocusOnTapOutside(),
            topBar = { FixedPageTopBar(title = L("教务动态", "News & Notices"), onBack = onBack) }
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
                            title = L("教务动态", "News & Notices"),
                            subtitle = L("公告、新闻与教学成果 · 教务处公开信息", "Notices, news, and achievements · Public portal"),
                            updatedText = formatUpdatedAt(updatedAt),
                            refreshing = loadingAll,
                            onRefresh = { loadAll(force = true) },
                            showSearch = true,
                            searchInput = searchInput,
                            onSearchChange = {
                                searchInput = it
                                if (it.isBlank()) clearSearch()
                            },
                            onSearchSubmit = { runSearch() },
                            searching = searchResource is Resource.Loading && searchInput.trim() == searchKeyword,
                            searchEnabled = searchInput.isNotBlank() &&
                                (searchResource !is Resource.Loading || searchInput.trim() != searchKeyword),
                            onClearSearch = {
                                searchInput = ""
                                clearSearch()
                            },
                            pills = {
                                PortalQuickPill(
                                    text = L("教务公告", "Notices"),
                                    icon = Icons.Outlined.Campaign,
                                    onClick = { scope.launch { listState.animateScrollToItem(2 + searchOffset(searchKeyword)) } }
                                )
                                PortalQuickPill(
                                    text = L("教学新闻", "News"),
                                    icon = Icons.Outlined.Newspaper,
                                    onClick = { scope.launch { listState.animateScrollToItem(3 + searchOffset(searchKeyword)) } }
                                )
                                PortalQuickPill(
                                    text = L("教务资料", "Resources"),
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
                                onRetry = { runSearch(searchKeyword) },
                                onOpen = { openListItem(it) }
                            )
                        }
                    }

                    item(key = "useful") {
                        PortalUsefulCard(onOpen = { selectedArticle = it.id })
                    }

                    item(key = "notices") {
                        PortalSectionCard(
                            title = L("教务公告", "Academic Notices"),
                            subtitle = L("考试、选课、学籍与教学安排的最新通知", "Latest updates on exams, registration, and teaching"),
                            resource = blocks["notices"],
                            emptyText = L("教务处暂未发布公告", "No notices published yet"),
                            onRetry = {
                                loadBlock("notices") {
                                    repository.column(PortalCatalog.NOTICES.id, PortalCatalog.NOTICES.per, force = true)
                                }
                            },
                            onOpen = { openListItem(it) },
                            limit = NOTICE_PREVIEW,
                            onShowAll = {
                                navigator?.push(
                                    PortalAllNoticesRoute,
                                    AppSharedOrigin.PORTAL_NOTICES_ALL
                                )
                            },
                            origin = AppSharedOrigin.PORTAL_NOTICES_ALL
                        )
                    }

                    item(key = "news") {
                        PortalSectionCard(
                            title = L("教学新闻", "Teaching News"),
                            subtitle = L("教学改革、竞赛与校园教学活动", "Academic events, competitions, and news"),
                            resource = blocks["news"],
                            emptyText = L("暂无教学新闻", "No news available"),
                            onRetry = {
                                loadBlock("news") {
                                    repository.column(PortalCatalog.NEWS.id, PortalCatalog.NEWS.per, force = true)
                                }
                            },
                            onOpen = { openListItem(it) },
                            limit = NEWS_PREVIEW,
                            onShowAll = {
                                navigator?.push(
                                    PortalAllNewsRoute,
                                    AppSharedOrigin.PORTAL_NEWS_ALL
                                )
                            },
                            origin = AppSharedOrigin.PORTAL_NEWS_ALL
                        )
                    }

                    item(key = "achievements") {
                        PortalSectionCard(
                            title = L("教学成果", "Achievements"),
                            subtitle = L("教学改革与成果展示", "Teaching reforms and highlights"),
                            resource = blocks["achievements"],
                            emptyText = L("暂无成果展示", "No items available"),
                            onRetry = {
                                loadBlock("achievements") {
                                    repository.column(PortalCatalog.ACHIEVEMENTS.id, PortalCatalog.ACHIEVEMENTS.per, force = true)
                                }
                            },
                            onOpen = { openListItem(it) }
                        )
                    }

                    item(key = "innovation") {
                        PortalSectionCard(
                            title = L("创新创业", "Innovation"),
                            subtitle = L("大创项目、竞赛与双创通知", "Student innovation projects and competitions"),
                            resource = blocks["innovation"],
                            emptyText = L("该栏目暂无可展示内容", "No items in this section"),
                            onRetry = {
                                loadBlock("innovation") {
                                    repository.column(PortalCatalog.INNOVATION.id, PortalCatalog.INNOVATION.per, force = true)
                                }
                            },
                            onOpen = { openListItem(it) }
                        )
                    }

                    item(key = "hot") {
                        PortalSectionCard(
                            title = L("关于教务处", "About"),
                            subtitle = L("处室介绍与联系方式", "Office overview and contact info"),
                            resource = blocks["hot"],
                            emptyText = L("暂无介绍", "No info available"),
                            onRetry = {
                                loadBlock("hot") {
                                    repository.column(PortalCatalog.HOT.id, PortalCatalog.HOT.per, force = true)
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
                                    ClipData.newPlainText(AppLocale.tr(context, "教务处信箱", "Dean's Mailbox"), PortalCatalog.MAILBOX)
                                )
                                Toast.makeText(context, AppLocale.tr(context, "已复制邮箱地址", "Email copied"), Toast.LENGTH_SHORT).show()
                            },
                            onMail = { ExternalLinks.sendMail(context, PortalCatalog.MAILBOX) }
                        )
                    }

                    item(key = "foot") {
                        PortalFootnote()
                    }
                }
            }

        }
    }
}

/** 搜索结果区块会让下方分区整体下移一位 */
private fun searchOffset(keyword: String): Int = if (keyword.isNotBlank()) 1 else 0
