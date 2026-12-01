package com.glassous.betterhrbust.feature.portal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.model.PortalArticle
import com.glassous.betterhrbust.core.model.PortalColumnResult
import com.glassous.betterhrbust.core.model.PortalListItem
import com.glassous.betterhrbust.core.ui.AppTextFieldShape
import com.glassous.betterhrbust.core.ui.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.clearFocusOnTapOutside
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.betterhrbust.core.ui.components.BentoAccentCard
import com.glassous.betterhrbust.core.ui.components.FixedPageTopBar
import com.glassous.betterhrbust.core.ui.components.MetricPill
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.pressClickable
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.data.repository.PortalCatalog
import com.glassous.betterhrbust.data.repository.Resource
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 教务处门户（免登录）。
 *
 * 首屏一次铺开 11 个栏目，每个区块独立 `Resource` 状态、独立失败重试；
 * 数据纯在线（10 分钟内存缓存），不落 Room，也不参与全量同步。
 */
@Composable
fun PortalScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val repository = remember { BetterHrbustApp.instance.portalRepository }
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
    var lastRequest by remember { mutableStateOf<ArticleRequest?>(null) }
    var majorsVisible by remember { mutableStateOf(false) }

    suspend fun applyArticleFlow(flow: kotlinx.coroutines.flow.Flow<Resource<PortalArticle>>) {
        flow.collect { resource ->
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

    fun openArticleById(articleId: String) {
        articleVisible = true
        article = null
        articleError = ""
        articleLoading = true
        val request = ArticleRequest.Article(articleId)
        lastRequest = request
        scope.launch { applyArticleFlow(repository.article(articleId)) }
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
        val request = ArticleRequest.Page(page)
        lastRequest = request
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

                            firstArticleId.isNotBlank() -> {
                                lastRequest = ArticleRequest.Article(firstArticleId)
                                applyArticleFlow(repository.article(firstArticleId))
                            }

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
            // 校级新闻网条目门户只收录标题与日期，直接交给浏览器
            ExternalLinks.open(context, item.href)
            return
        }
        openArticleById(item.articleId)
    }

    fun loadBlock(key: String, loader: () -> kotlinx.coroutines.flow.Flow<Resource<PortalColumnResult>>) {
        scope.launch {
            loader().collect { blocks[key] = it }
        }
    }

    fun loadAll(force: Boolean = false) {
        if (loadingAll) return
        loadingAll = true
        // 首屏不显示下拉指示器（各区块自带骨架），只有用户主动下拉才转圈
        if (force) {
            repository.clearCache()
            refreshing = true
        }

        // 各区块由 Repository 的 Semaphore(4) 限流，这里只需等待全部收敛再结束下拉动画
        scope.launch {
            kotlinx.coroutines.coroutineScope {
                fun start(
                    key: String,
                    loader: () -> kotlinx.coroutines.flow.Flow<Resource<PortalColumnResult>>
                ) {
                    launch { loader().collect { blocks[key] = it } }
                }

                start("notices") {
                    repository.column(PortalCatalog.NOTICES.id, PortalCatalog.NOTICES.per)
                }
                start("news") {
                    repository.column(PortalCatalog.NEWS.id, PortalCatalog.NEWS.per)
                }
                start("hot") {
                    repository.column(PortalCatalog.HOT.id, PortalCatalog.HOT.per)
                }
                start("achievements") {
                    repository.column(PortalCatalog.ACHIEVEMENTS.id, PortalCatalog.ACHIEVEMENTS.per)
                }
                start("innovation") {
                    repository.column(PortalCatalog.INNOVATION.id, PortalCatalog.INNOVATION.per)
                }
                start("downloads") {
                    repository.column(PortalCatalog.DOWNLOADS_COLUMN_ID, per = 80)
                }
                // 机构与制度（含专业设置）按需加载：点击时再取，命中 10 分钟缓存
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

    val searchOffset = if (searchKeyword.isNotBlank()) 1 else 0

    Box(
        modifier = modifier
            .fillMaxSize()
            .clearFocusOnTapOutside()
    ) {
        AppPullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { loadAll(force = true) },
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
                        updatedText = formatUpdatedAt(updatedAt),
                        searchInput = searchInput,
                        onSearchChange = { searchInput = it },
                        onSearchSubmit = { runSearch() },
                        searching = searchResource is Resource.Loading,
                        onClearSearch = {
                            searchInput = ""
                            searchKeyword = ""
                            searchResource = null
                        },
                        onQuick = { target ->
                            scope.launch {
                                val index = if (target == "notices") 1 else 3
                                listState.animateScrollToItem(index + searchOffset)
                            }
                        },
                        onRefresh = { loadAll(force = true) }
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
                        onOpen = { openListItem(it) }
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
                        onOpen = { openListItem(it) }
                    )
                }

                item(key = "downloads") {
                    PortalDownloadsCard(
                        resource = blocks["downloads"],
                        groups = groupDownloads(blocks["downloads"]),
                        onRetry = {
                            loadBlock("downloads") {
                                repository.column(PortalCatalog.DOWNLOADS_COLUMN_ID, per = 80)
                            }
                        },
                        onOpen = { openListItem(it) }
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
                        emptyText = "暂无双创通知",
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

                item(key = "useful") {
                    PortalUsefulCard(onOpen = { openArticleById(it.id) })
                }

                item(key = "pages") {
                    PortalPagesCard(onOpen = { openStaticPage(it) })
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
                        onMail = {
                            ExternalLinks.sendMail(context, PortalCatalog.MAILBOX)
                        }
                    )
                }

                item(key = "foot") {
                    PortalFootnote()
                }
            }
        }

        FixedPageTopBar(title = "教务处门户", onBack = onBack)

        if (articleVisible) {
            PortalArticleSheet(
                article = article,
                loading = articleLoading,
                error = articleError,
                onRetry = {
                    when (val request = lastRequest) {
                        is ArticleRequest.Article -> openArticleById(request.id)
                        is ArticleRequest.Page -> openStaticPage(request.page)
                        null -> Unit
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

/** 详情请求来源，用于失败重试 */
private sealed interface ArticleRequest {
    data class Article(val id: String) : ArticleRequest
    data class Page(val page: PortalCatalog.StaticPage) : ArticleRequest
}

/** 资料下载聚合栏目按子栏目分组，每组最多 4 条 */
private fun groupDownloads(
    resource: Resource<PortalColumnResult>?
): List<Pair<PortalCatalog.DownloadGroup, List<PortalListItem>>> {
    val items = (resource as? Resource.Success)?.data?.items.orEmpty()
    if (items.isEmpty()) return emptyList()

    val buckets = LinkedHashMap<Int, MutableList<PortalListItem>>()
    PortalCatalog.DOWNLOAD_GROUPS.forEach { buckets[it.id] = mutableListOf() }
    val byId = PortalCatalog.DOWNLOAD_GROUPS.associateBy { it.id }
    val fallbackId = PortalCatalog.DOWNLOAD_GROUPS.last().id

    for (item in items) {
        val targetId = byId[item.columnId.toIntOrNull()]?.id ?: fallbackId
        val bucket = buckets[targetId] ?: continue
        if (bucket.size < 4) bucket.add(item)
    }

    return PortalCatalog.DOWNLOAD_GROUPS.mapNotNull { group ->
        val bucket = buckets[group.id].orEmpty()
        if (bucket.isEmpty()) null else group to bucket.toList()
    }
}

private fun formatUpdatedAt(stamp: Long): String {
    if (stamp <= 0L) return "尚未更新"
    return SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(stamp))
}

@Composable
private fun PortalHeroCard(
    updatedText: String,
    searchInput: String,
    onSearchChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    searching: Boolean,
    onClearSearch: () -> Unit,
    onQuick: (String) -> Unit,
    onRefresh: () -> Unit
) {
    BentoAccentCard(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = AppShapes.Hero,
        decorShape = AppShapes.SoftBurst,
        decorSize = 132.dp,
        contentPadding = PaddingValues(20.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "教务处门户",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "公告、新闻与教学资源，免登录可查看",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                FastRefreshButton(onClick = onRefresh)
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MetricPill(
                    text = "更新于 $updatedText",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                MetricPill(
                    text = "免登录",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            OutlinedTextField(
                value = searchInput,
                onValueChange = onSearchChange,
                placeholder = { Text("搜索教务公告关键词") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    when {
                        searching -> CircularWavyProgressIndicator(modifier = Modifier.size(18.dp))
                        searchInput.isNotEmpty() -> IconButton(onClick = onClearSearch) {
                            Icon(Icons.Outlined.Close, contentDescription = "清空搜索")
                        }
                    }
                },
                singleLine = true,
                shape = AppTextFieldShape,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .registerInputField()
            )

            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PortalQuickPill(
                    text = "教务公告",
                    icon = Icons.Outlined.Campaign,
                    onClick = { onQuick("notices") }
                )
                PortalQuickPill(
                    text = "资料下载",
                    icon = Icons.Outlined.FolderOpen,
                    onClick = { onQuick("downloads") }
                )
            }
        }
    }
}

@Composable
private fun FastRefreshButton(onClick: () -> Unit) {
    Surface(
        shape = AppShapes.Pill,
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
            .size(40.dp)
            .pressClickable(pressedScale = 0.9f, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = "刷新门户",
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun PortalQuickPill(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(
        shape = AppShapes.Pill,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.pressClickable(pressedScale = 0.94f, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text(text = text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun PortalSearchResultCard(
    keyword: String,
    resource: Resource<List<PortalListItem>>?,
    onRetry: () -> Unit,
    onOpen: (PortalListItem) -> Unit
) {
    TonalSurfaceCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)) {
        PortalSectionHeader(title = "搜索结果", subtitle = "关键词：$keyword")
        Spacer(modifier = Modifier.height(10.dp))
        when (resource) {
            null, Resource.Loading -> PortalSectionSkeleton()

            is Resource.Error -> PortalSectionError(resource.message, onRetry)

            is Resource.Success -> {
                val items = resource.data
                if (items.isEmpty()) {
                    Text(
                        text = "未找到匹配的公告，试试更短的关键词。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    items.forEachIndexed { index, item ->
                        if (index > 0) {
                            androidx.compose.material3.HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                thickness = 0.5.dp
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pressClickable(pressedScale = 0.985f) { onOpen(item) }
                                .padding(vertical = 11.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2
                                )
                                if (item.column.isNotBlank()) {
                                    Text(
                                        text = item.column,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (item.date.isNotBlank()) {
                                Text(
                                    text = item.date.takeLast(5),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PortalMailboxCard(
    onCopy: () -> Unit,
    onMail: () -> Unit
) {
    TonalSurfaceCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)) {
        PortalSectionHeader(
            title = "教务处处长信箱",
            subtitle = "对教学工作有建议或意见，可直接来信"
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "教务处会尽快答复，或将问题转交上级部门处理。来信可实名也可匿名。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressClickable(pressedScale = 0.985f, onClick = onCopy)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Mail,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = PortalCatalog.MAILBOX,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "复制",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        TextButton(onClick = onMail) {
            Text(text = "打开邮件应用写信", style = MaterialTheme.typography.labelLarge)
        }
    }
}
