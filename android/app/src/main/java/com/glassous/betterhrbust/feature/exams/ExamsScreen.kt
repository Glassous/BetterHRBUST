package com.glassous.betterhrbust.feature.exams

import com.glassous.betterhrbust.core.ui.components.tabletEntrance
import com.glassous.betterhrbust.feature.onboarding.GuideHint
import com.glassous.betterhrbust.feature.onboarding.GuidePage
import com.glassous.betterhrbust.feature.onboarding.guideHighlight
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.betterhrbust.core.ui.components.PageHeaderTitle
import com.glassous.betterhrbust.core.ui.components.AppSharedOrigin
import com.glassous.glescompose.navigation.SharedCardOriginContainer
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.data.sync.AcademicSyncManager
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamsScreen(
    embedded: Boolean = false,
    onOpenHistory: () -> Unit = {},
    embeddedTopPadding: Dp = 8.dp,
    modifier: Modifier = Modifier
) {
    val app = remember { BetterHrbustApp.instance }
    val academicRepo = remember { app.academicRepository }
    val authRepo = remember { app.authRepository }
    val prefsManager = remember { app.preferencesManager }
    val syncManager = remember { app.syncManager }
    val coroutineScope = rememberCoroutineScope()

    val prefs by prefsManager.preferencesFlow.collectAsState(initial = null)
    val account = prefs?.studentId
    val loginAt = prefs?.lastLoginAt
    val isSyncing by syncManager.isSyncing.collectAsState()
    var isRefreshing by remember(account, loginAt) { mutableStateOf(false) }
    var examList by remember(account, loginAt) { mutableStateOf<List<ExamItem>>(emptyList()) }
    var cacheLoaded by remember(account, loginAt) { mutableStateOf(false) }
    var cacheError by remember(account, loginAt) { mutableStateOf("") }
    var reload by remember(account, loginAt) { mutableIntStateOf(0) }
    val syncReport by syncManager.report.collectAsState()
    val syncFailure = syncReport?.takeIf { it.loginAt == loginAt }
        ?.failures?.get(AcademicSyncManager.Item.EXAMS)
    val reason = syncFailure?.reason ?: cacheError
    val readingCache = prefs == null || (!account.isNullOrBlank() && !cacheLoaded && reason.isBlank())
    val refreshing = isRefreshing || isSyncing

    fun refreshAll() {
        if (refreshing) return
        val snapshot = prefs ?: return
        if (syncFailure != null && !authRepo.isSessionExpired.value) {
            syncManager.startAfterLogin(snapshot, setOf(AcademicSyncManager.Item.EXAMS))
            return
        }
        coroutineScope.launch {
            isRefreshing = true
            try {
                val outcome = syncManager.syncAll(manual = true)
                if (outcome.expired) authRepo.markSessionExpired(true) else reload++
            } finally {
                isRefreshing = false
            }
        }
    }

    // Structured collection cancels an old account/login's cache job when its
    // key changes, instead of starting another detached job from LaunchedEffect.
    LaunchedEffect(account, loginAt, prefs?.lastFullSyncDate, reload) {
        val currentId = account.orEmpty()
        if (currentId.isEmpty()) return@LaunchedEffect
        try {
            academicRepo.getExams(currentId, cacheOnly = true).collect { result ->
                when (result) {
                    is Resource.Success -> {
                        examList = result.data
                        cacheLoaded = true
                        cacheError = ""
                    }
                    is Resource.Error -> {
                        cacheLoaded = false
                        cacheError = result.message
                    }
                    else -> Unit
                }
            }
        } catch (_: AccountSwitchedException) {
            // The next account has its own state and collection.
        }
    }

    var wasSyncing by remember(account, loginAt) { mutableStateOf(false) }
    LaunchedEffect(isSyncing, account, loginAt) {
        if (wasSyncing && !isSyncing && !account.isNullOrBlank()) reload++
        wasSyncing = isSyncing
    }

    val agenda = rememberExamAgenda(examList)
    val upcoming = remember(agenda) { agenda.filterNot { it.finished } }

    AppPullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { refreshAll() },
        modifier = modifier.fillMaxSize(),
        indicatorTopPadding = if (embedded) embeddedTopPadding else LocalTopContentInset.current,
        clipIndicatorAtTopPadding = embedded
    ) {
        GuideHint(GuidePage.EXAMS, when {
            refreshing -> L("正在同步考试安排…", "Syncing exam schedule…")
            readingCache -> L("正在读取考试日程…", "Loading exam schedule…")
            reason.isNotBlank() -> L("考试日程读取失败，可重试。", "Failed to load exams. Pull to retry.")
            examList.isEmpty() -> L("目前没有待考安排。", "No upcoming exams.")
            upcoming.isEmpty() -> L("本机没有待考记录，可查看全部考试。", "No upcoming exams cached. View All Exams.")
            else -> null
        })
        LazyVerticalGrid(
            columns = GridCells.Adaptive(360.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(
                top = if (embedded) embeddedTopPadding else LocalTopContentInset.current + 32.dp,
                bottom = LocalBottomContentInset.current + 24.dp
            ),
            modifier = Modifier.fillMaxSize().tabletEntrance().padding(horizontal = 16.dp)
        ) {
            if (!embedded) {
                item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
                    PageHeaderTitle(L("考试日程", "Exams"), modifier = Modifier.animateItem(), emphasized = true)
                }
            }

            if (agenda.isNotEmpty()) {
                item(key = "summary", span = { GridItemSpan(maxLineSpan) }) {
                    ExamOverviewHeader(
                        heading = ExamAgendaPolicy.overviewHeading(agenda, reason.isNotBlank()),
                        upcomingCount = upcoming.size,
                        allCount = agenda.size,
                        onOpenHistory = onOpenHistory,
                        modifier = Modifier.animateItem()
                    )
                }
            }

            if (refreshing || readingCache) {
                item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.animateItem()) {
                        Text(
                            text = if (refreshing) L("正在同步教务数据", "Syncing academic data") else L("正在读取本机考试日程", "Loading cached exams"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            } else if (reason.isNotBlank()) {
                item(key = "sync-result", span = { GridItemSpan(maxLineSpan) }) {
                    ExamResultNotice(
                        title = when {
                            agenda.isEmpty() -> L("考试日程尚未同步", "Exams not synced yet")
                            upcoming.isEmpty() -> L("考试同步未完成", "Exam sync incomplete")
                            else -> L("显示本机考试安排", "Showing cached exams")
                        },
                        detail = if (agenda.isNotEmpty() && upcoming.isEmpty())
                            L("本机暂无待考记录。\n$reason", "No upcoming exams cached.\n$reason") else reason,
                        onRetry = { refreshAll() },
                        modifier = Modifier.animateItem()
                    )
                }
            }

            if (upcoming.isNotEmpty()) {
                itemsIndexed(
                    upcoming,
                    key = { _, item -> item.stableKey }
                ) { index, item ->
                    ExamAgendaCard(
                        item = item,
                        showHistoryDetails = false,
                        modifier = Modifier.animateItem().then(
                            if (index == 0) Modifier.guideHighlight(GuidePage.EXAMS) else Modifier
                        )
                    )
                }
            } else if (agenda.isEmpty() && !refreshing && !readingCache && reason.isBlank()) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    ExamResultNotice(
                        title = if (account.isNullOrBlank()) L("登录后查看考试日程", "Sign in to view exams") else L("暂无考试安排", "No exams scheduled"),
                        detail = if (account.isNullOrBlank()) "" else L("教务暂未公布考试安排", "No exam schedule published yet"),
                        onRetry = if (!account.isNullOrBlank()) ({ refreshAll() }) else null,
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }
}

@Composable
private fun ExamOverviewHeader(
    heading: String,
    upcomingCount: Int,
    allCount: Int,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val stack = maxWidth < 320.dp || LocalDensity.current.fontScale >= 1.25f
        val title: @Composable (Modifier) -> Unit = { m ->
            Text(
                heading,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = m
            )
        }
        val history: @Composable (Modifier) -> Unit = { historyModifier ->
            SharedCardOriginContainer(
                origin = AppSharedOrigin.EXAM_HISTORY,
                shape = AppShapes.Pill,
                modifier = historyModifier
            ) { titleModifier ->
                TextButton(onClick = onOpenHistory, modifier = if (upcomingCount == 0) Modifier.guideHighlight(GuidePage.EXAMS) else Modifier) {
                    Text(L("全部考试 ($allCount)", "All Exams ($allCount)"), modifier = titleModifier)
                }
            }
        }
        if (stack) {
            Column {
                title(Modifier.fillMaxWidth())
                history(Modifier.wrapContentWidth())
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                title(Modifier.weight(1f))
                history(Modifier.widthIn(max = 160.dp).wrapContentWidth())
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExamResultNotice(
    title: String,
    detail: String,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.BentoCard,
        colors = CardDefaults.cardColors(containerColor = defaultTonalCardColor())
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            var expanded by remember(detail) { mutableStateOf(false) }
            if (detail.isNotBlank()) {
                Text(detail, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expanded || detail.length <= 45) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis)
            }
            if (detail.length > 45 || onRetry != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (onRetry != null) TextButton(onClick = onRetry) { Text(L("重试同步", "Retry Sync")) }
                    if (detail.length > 45) TextButton(onClick = { expanded = !expanded }) {
                        Text(if (expanded) L("收起", "Collapse") else L("详细原因", "Details"))
                    }
                }
            }
        }
    }
}
