package com.glassous.betterhrbust.feature.portal

import androidx.compose.runtime.saveable.rememberSaveable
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
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.model.PortalDownloadsResult
import com.glassous.betterhrbust.core.model.PortalListItem
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.topbar.pageTopBarTopPadding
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

    var downloads by remember { mutableStateOf<Resource<PortalDownloadsResult>?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var loadingAll by remember { mutableStateOf(false) }
    var updatedAt by remember { mutableLongStateOf(0L) }

    var selectedArticle by rememberSaveable { mutableStateOf<String?>(null) }
    var majorsVisible by remember { mutableStateOf(false) }

    var selectedPage by rememberSaveable { mutableStateOf<String?>(null) }

    fun openStaticPage(page: PortalCatalog.StaticPage) {
        if (page.key == PortalCatalog.MAJORS_PAGE_KEY) {
            majorsVisible = true
        } else {
            selectedArticle = null
            selectedPage = page.key
        }
    }

    fun openListItem(item: PortalListItem) {
        if (item.external || item.articleId.isBlank()) {
            ExternalLinks.open(context, item.href)
            return
        }
        selectedPage = null
        selectedArticle = item.articleId
    }

    fun loadAll(force: Boolean = false) {
        if (loadingAll) return
        loadingAll = true
        if (force) {
            repository.clearCache()
            refreshing = true
        }
        scope.launch {
            try {
                repository.downloads().collect {
                    downloads = it
                    if (it is Resource.Success) updatedAt = System.currentTimeMillis()
                }
            } finally {
                refreshing = false
                loadingAll = false
            }
        }
    }

    LaunchedEffect(Unit) { loadAll() }

    PortalReaderLayout(
        modifier, selectedArticle,
        page = PortalCatalog.PAGES.firstOrNull { it.key == selectedPage },
        onDismiss = {
            selectedArticle = null
            selectedPage = null
        }
    ) {
        PageBackdropBox(
            modifier = Modifier.fillMaxSize(),
            topBar = { FixedPageTopBar(title = L("教务资料", "Resources"), onBack = onBack) }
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
                            title = L("教务资料", "Resources"),
                            subtitle = L("资料下载、常用资料与办事依据", "Downloads, references, and policies"),
                            updatedText = formatUpdatedAt(updatedAt),
                            refreshing = loadingAll,
                            onRefresh = { loadAll(force = true) },
                            pills = {
                                PortalQuickPill(
                                    text = L("教务动态", "News & Notices"),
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
                        PortalUsefulCard(onOpen = {
                            selectedPage = null
                            selectedArticle = it.id
                        })
                    }

                    item(key = "pages") {
                        PortalPagesCard(onOpen = { openStaticPage(it) })
                    }

                    item(key = "foot") {
                        PortalFootnote()
                    }
                }
            }


            if (majorsVisible) {
                PortalMajorsSheet(onDismiss = { majorsVisible = false })
            }
        }
    }
}
