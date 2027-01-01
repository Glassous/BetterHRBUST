package com.glassous.betterhrbust.feature.scores

import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeOut
import androidx.compose.animation.AnimatedContent
import com.glassous.betterhrbust.core.ui.components.AdaptiveDetailLayout
import com.glassous.betterhrbust.core.ui.components.DetailSurface
import androidx.compose.runtime.saveable.rememberSaveable
import com.glassous.betterhrbust.feature.onboarding.GuideHint
import com.glassous.betterhrbust.feature.onboarding.GuidePage
import com.glassous.betterhrbust.feature.onboarding.guideHighlight
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.model.ScoreResult
import com.glassous.betterhrbust.core.ui.AppTextFieldShape
import com.glassous.betterhrbust.core.ui.bringIntoViewOnFocus
import com.glassous.betterhrbust.core.ui.clearFocusOnTapOutside
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.glass.SheetGlassSurface
import com.glassous.glescompose.sheet.FloatingSheetSectionPosition
import com.glassous.glescompose.sheet.LocalFloatingSheetMetrics
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import com.glassous.betterhrbust.core.ui.components.PageHeaderTitle
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.glescompose.motion.GlesMotion
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.util.GpaCalculator
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.data.sync.AcademicSyncManager
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScoresScreen(
    embedded: Boolean = false,
    embeddedTopPadding: Dp = 8.dp,
    modifier: Modifier = Modifier
) {
    val app = remember { BetterHrbustApp.instance }
    val academicRepo = remember { app.academicRepository }
    val authRepo = remember { app.authRepository }
    val prefsManager = remember { app.preferencesManager }
    val syncManager = remember { app.syncManager }
    val coroutineScope = rememberCoroutineScope()

    val prefs by prefsManager.preferencesFlow.collectAsState(initial = prefsManager.latest)
    val account = prefs?.studentId
    val loginAt = prefs?.lastLoginAt
    val isSyncing by syncManager.isSyncing.collectAsState()
    var isRefreshing by remember(account, loginAt) { mutableStateOf(false) }
    var scoreResult by remember(account, loginAt) { mutableStateOf<ScoreResult?>(null) }
    var cacheError by remember(account, loginAt) { mutableStateOf("") }
    var reload by remember(account, loginAt) { mutableIntStateOf(0) }
    val syncReport by syncManager.report.collectAsState()
    val syncFailure = syncReport?.takeIf { it.loginAt == loginAt }
        ?.failures?.get(AcademicSyncManager.Item.SCORES)
    val emptyReason = syncFailure?.reason ?: cacheError
    val refreshing = isRefreshing || isSyncing
    val english = isEnglish()
    fun localizedFilterLabel(value: String): String = when {
        !english -> value
        value == ScorePresentation.ALL -> "All"
        value == "通过" -> "Passed"
        value == "未通过" -> "Failed"
        value == "待确定" -> "Pending"
        else -> AppLocale.localizedCourseProperty(value, true)
    }
    GuideHint(GuidePage.SCORES, when {
        refreshing -> L("正在同步教务数据…", "Syncing academic data…")
        emptyReason.isNotBlank() -> L("成绩读取失败，可重试。", "Failed to load grades. Pull to retry.")
        else -> null
    })

    var searchQuery by rememberSaveable(account, loginAt) { mutableStateOf("") }
    var selectedSemester by rememberSaveable(account, loginAt) { mutableStateOf(ScorePresentation.ALL) }
    var selectedProperty by rememberSaveable(account, loginAt) { mutableStateOf(ScorePresentation.ALL) }
    var selectedPassStatus by rememberSaveable(account, loginAt) { mutableStateOf(ScorePresentation.ALL) }
    // Only retain a course identity, never a detached record from an old login.
    var selectedCourseKey by rememberSaveable(account, loginAt) { mutableStateOf<String?>(null) }
    var showStatsSheet by remember(account, loginAt) { mutableStateOf(false) }
    var showFilterSheet by remember(account, loginAt) { mutableStateOf(false) }
    var isSearchFocused by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val imeVisible = imeBottomPx > 0
    val imeBottomDp = with(density) { imeBottomPx.toDp() }

    fun clearFilters() {
        searchQuery = ""
        selectedSemester = ScorePresentation.ALL
        selectedProperty = ScorePresentation.ALL
        selectedPassStatus = ScorePresentation.ALL
    }

    fun refreshAll() {
        if (refreshing) return
        val snapshot = prefs ?: return
        if (syncFailure != null && !authRepo.isSessionExpired.value) {
            syncManager.startAfterLogin(snapshot, setOf(AcademicSyncManager.Item.SCORES))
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

    LaunchedEffect(account, loginAt, prefs?.lastFullSyncDate, reload) {
        val currentId = account.orEmpty()
        if (currentId.isEmpty()) return@LaunchedEffect
        try {
            academicRepo.getScores(currentId, cacheOnly = true).collect { res ->
                when (res) {
                    is Resource.Success -> {
                        scoreResult = res.data
                        cacheError = ""
                    }
                    is Resource.Error -> cacheError = res.message
                    else -> Unit
                }
            }
        } catch (_: AccountSwitchedException) { }
    }

    var wasSyncing by remember(account, loginAt) { mutableStateOf(false) }
    LaunchedEffect(isSyncing, account, loginAt) {
        if (wasSyncing && !isSyncing && !account.isNullOrBlank()) reload++
        wasSyncing = isSyncing
    }

    // 同一门课的重修/补考记录合并去重后展示
    val dedupedScores = remember(scoreResult) {
        scoreResult?.scores?.let { GpaCalculator.dedupeScores(it) } ?: emptyList()
    }
    val stats = remember(scoreResult) {
        scoreResult?.scores?.let { GpaCalculator.buildStatsFromDeduped(dedupedScores, it.size) }
    }

    val recordCountMap = remember(dedupedScores) {
        dedupedScores.associate { ScorePresentation.key(it.item) to it.recordCount }
    }

    // 学期筛选项：各学期按时间先后倒序（最新在前），排序口径与 Web 端 semesterSortKey 一致
    val scoreItems = remember(dedupedScores) {
        ScorePresentation.sortDescending(dedupedScores.map { it.item })
    }
    val semesterOptions = remember(scoreItems) {
        scoreItems
            .distinctBy { GpaCalculator.semesterLabel(it.year, it.term) }
            .sortedByDescending { GpaCalculator.semesterSortKey(it.year, it.term) }
            .map { GpaCalculator.semesterLabel(it.year, it.term) }
    }

    val selectedItem = scoreItems.firstOrNull { ScorePresentation.key(it) == selectedCourseKey }
    val overview = remember(scoreItems, stats) { ScorePresentation.overview(scoreItems, stats) }

    LaunchedEffect(semesterOptions, scoreResult) {
        if (scoreResult != null && selectedSemester != ScorePresentation.ALL && selectedSemester !in semesterOptions) {
            selectedSemester = ScorePresentation.ALL
        }
        if (scoreResult != null && selectedItem == null) selectedCourseKey = null
    }
    val filteredScores = remember(scoreItems, searchQuery, selectedSemester, selectedProperty, selectedPassStatus) {
        ScorePresentation.filter(scoreItems, searchQuery, selectedSemester, selectedProperty, selectedPassStatus)
    }
    val activeFilters = listOf(selectedSemester, selectedProperty, selectedPassStatus)
        .filter { it != ScorePresentation.ALL }
    val hasFilters = activeFilters.isNotEmpty() || searchQuery.isNotBlank()
    val searchBarItemIndex = remember(embedded, scoreItems.isNotEmpty(), emptyReason.isNotBlank()) {
        if (scoreItems.isEmpty()) -1
        else (if (!embedded) 1 else 0) + (if (emptyReason.isNotBlank()) 1 else 0) + 2
    }
    LaunchedEffect(isSearchFocused, imeVisible, searchBarItemIndex) {
        if (isSearchFocused && imeVisible && searchBarItemIndex >= 0) {
            gridState.animateScrollToItem(searchBarItemIndex)
        }
    }

    AdaptiveDetailLayout(
        selection = selectedItem,
        modifier = modifier.clearFocusOnTapOutside(),
        minMain = 500.dp,
        detail = { item, inPane ->
            DetailSurface(
                inPane, L("成绩详情", "Grade Details"), onDismiss = { selectedCourseKey = null },
                topInset = if (embedded) embeddedTopPadding else LocalTopContentInset.current + 16.dp
            ) { _, top ->
                ScoreDetailContent(
                    item = item,
                    inSheet = !inPane,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                        .padding(top = top, bottom = 20.dp)
                )
            }
        },
        main = {
            AppPullToRefreshBox(
                isRefreshing = isRefreshing || isSyncing,
                onRefresh = { refreshAll() },
                modifier = Modifier.fillMaxSize().imePadding(),
                // 嵌入学业页时指示器需落在悬浮页头下方；独立页面则穿透状态栏不被裁切
                indicatorTopPadding = if (embedded) embeddedTopPadding else LocalTopContentInset.current,
                clipIndicatorAtTopPadding = embedded
            ) {
                val baseBottomPadding = LocalBottomContentInset.current + 24.dp
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(400.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(
                        top = if (embedded) embeddedTopPadding else LocalTopContentInset.current + 32.dp,
                        bottom = (baseBottomPadding - imeBottomDp).coerceAtLeast(16.dp)
                    )
                ) {
                    if (!embedded) {
                        item(key = "header", contentType = "header", span = { GridItemSpan(maxLineSpan) }) {
                            PageHeaderTitle(L("成绩单", "Grades"), emphasized = true)
                        }
                    }

                    if (scoreItems.isEmpty()) {
                        item(key = "empty-state", contentType = "state", span = { GridItemSpan(maxLineSpan) }) {
                            ScoreStateCard(
                                title = ScorePresentation.emptyTitle(
                                    accountPresent = !account.isNullOrBlank(),
                                    cacheLoaded = scoreResult != null,
                                    failed = emptyReason.isNotBlank(),
                                    syncing = refreshing,
                                    filtered = false
                                ),
                                detail = emptyReason.takeIf { it.isNotBlank() },
                                busy = refreshing || (scoreResult == null && emptyReason.isBlank() && !account.isNullOrBlank()),
                                action = if (!account.isNullOrBlank() && !refreshing && emptyReason.isNotBlank()) L("重试同步", "Retry Sync") else null,
                                onAction = { refreshAll() },
                                modifier = Modifier.guideHighlight(GuidePage.SCORES)
                            )
                        }
                        item(key = "grade-forecast", contentType = "forecast", span = { GridItemSpan(maxLineSpan) }) {
                            GradeForecastCard()
                        }
                    } else {
                        if (emptyReason.isNotBlank()) {
                            item(key = "cache-warning", contentType = "state", span = { GridItemSpan(maxLineSpan) }) {
                                ScoreStateCard(L("显示本机成绩", "Showing cached grades"), emptyReason, refreshing,
                                    if (refreshing) null else L("重试同步", "Retry Sync"), { refreshAll() })
                            }
                        }

                        item(key = "overview", contentType = "overview", span = { GridItemSpan(maxLineSpan) }) {
                            ScoreOverviewCard(
                                overview = overview,
                                stats = stats,
                                onOpenStats = { showStatsSheet = true },
                                modifier = Modifier.guideHighlight(GuidePage.SCORES)
                            )
                        }

                        item(key = "grade-forecast", contentType = "forecast", span = { GridItemSpan(maxLineSpan) }) {
                            GradeForecastCard()
                        }

                        item(key = "search-bar", contentType = "search", span = { GridItemSpan(maxLineSpan) }) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .bringIntoViewOnFocus(extraBottomPadding = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(Modifier.fillMaxWidth()) {
                                    val search: @Composable (Modifier) -> Unit = { fieldModifier ->
                                        OutlinedTextField(
                                            value = searchQuery,
                                            onValueChange = { searchQuery = it },
                                            placeholder = { Text(L("搜索课程", "Search courses")) },
                                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = L("搜索课程名或课号", "Search course name or code")) },
                                            trailingIcon = {
                                                if (searchQuery.isNotEmpty()) IconButton(onClick = { searchQuery = "" }) {
                                                    Icon(Icons.Default.Close, contentDescription = L("清除搜索", "Clear search"))
                                                }
                                            },
                                            singleLine = true,
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedContainerColor = defaultTonalCardColor(),
                                                unfocusedContainerColor = defaultTonalCardColor()
                                            ),
                                            modifier = fieldModifier
                                                .onFocusChanged { isSearchFocused = it.isFocused }
                                                .registerInputField(),
                                            shape = AppTextFieldShape
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        search(Modifier.weight(1f))
                                        BadgedBox(badge = {
                                            if (activeFilters.isNotEmpty()) Badge { Text(activeFilters.size.toString()) }
                                        }) {
                                            FilledTonalIconButton(
                                                onClick = { showFilterSheet = true },
                                                modifier = Modifier.size(52.dp).guideHighlight(GuidePage.SCORES),
                                                shape = AppShapes.InnerCard
                                            ) {
                                                Icon(Icons.Default.Tune, contentDescription = L("筛选成绩", "Filter Grades"))
                                            }
                                        }
                                    }
                                }
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    item {
                                        FilterChip(
                                            selected = selectedSemester != ScorePresentation.ALL,
                                            onClick = { showFilterSheet = true },
                                            label = { Text(if (selectedSemester == ScorePresentation.ALL) L("学期：全部", "Term: All") else selectedSemester) },
                                            shape = AppShapes.Pill
                                        )
                                    }
                                    item {
                                        val options = ScorePresentation.propertyOptions
                                        FilterChip(
                                            selected = selectedProperty != ScorePresentation.ALL,
                                            onClick = { selectedProperty = options[(options.indexOf(selectedProperty) + 1) % options.size] },
                                            label = { Text(if (selectedProperty == ScorePresentation.ALL) L("性质：全部", "Type: All") else localizedFilterLabel(selectedProperty)) },
                                            shape = AppShapes.Pill
                                        )
                                    }
                                    item {
                                        val options = ScorePresentation.passOptions
                                        FilterChip(
                                            selected = selectedPassStatus != ScorePresentation.ALL,
                                            onClick = { selectedPassStatus = options[(options.indexOf(selectedPassStatus) + 1) % options.size] },
                                            label = { Text(if (selectedPassStatus == ScorePresentation.ALL) L("状态：全部", "Status: All") else localizedFilterLabel(selectedPassStatus)) },
                                            shape = AppShapes.Pill
                                        )
                                    }
                                    if (activeFilters.isNotEmpty()) {
                                        item {
                                            AssistChip(onClick = {
                                                selectedSemester = ScorePresentation.ALL
                                                selectedProperty = ScorePresentation.ALL
                                                selectedPassStatus = ScorePresentation.ALL
                                            }, label = { Text(L("重置", "Reset")) }, shape = AppShapes.Pill)
                                        }
                                    }
                                }
                                AnimatedContent(
                                    targetState = filteredScores.size,
                                    transitionSpec = {
                                        (fadeIn(tween(GlesMotion.SmoothMillis)) + slideInVertically(tween(GlesMotion.SmoothMillis)) { it / 2 })
                                            .togetherWith(fadeOut(tween(120)))
                                    },
                                    label = "gradeResultCount"
                                ) { count ->
                                    Text(
                                        if (hasFilters) L("找到 $count 门课程", "$count courses found")
                                        else L("$count 门课程", "$count courses"),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (filteredScores.isEmpty()) {
                            item(key = "filtered-empty", contentType = "state", span = { GridItemSpan(maxLineSpan) }) {
                                ScoreStateCard(
                                    title = ScorePresentation.emptyTitle(true, true, false, false, filtered = true),
                                    detail = null, busy = false, action = L("清除筛选", "Clear Filters"),
                                    onAction = { clearFilters() }
                                )
                            }
                        } else {
                            items(
                                items = filteredScores,
                                key = { ScorePresentation.key(it) },
                                contentType = { "score-card" }
                            ) { item ->
                                ScoreCourseCard(
                                    item,
                                    recordCountMap[ScorePresentation.key(item)] ?: 1,
                                    onClick = { selectedCourseKey = ScorePresentation.key(item) }
                                )
                            }
                        }
                    }

                }
            }
        }
    )

    if (showStatsSheet && scoreItems.isNotEmpty()) {
        FloatingBottomSheet(
            onDismissRequest = { showStatsSheet = false },
            sheetState = rememberFloatingBottomSheetState(skipPartiallyExpanded = true),
            containerColor = defaultTonalCardColor()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = handleTopInset, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = L("统计与自检", "Stats & Checks"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(onClick = { dismiss() }) {
                        Text(L("关闭", "Close"))
                    }
                }
                ScoreStatsSheetContent(
                    overview = overview,
                    stats = stats,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (showFilterSheet && scoreItems.isNotEmpty()) {
        FloatingBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = handleTopInset, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = L("筛选成绩", "Filter Grades"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(
                        onClick = { clearFilters() }
                    ) {
                        Text(L("全部重置", "Reset All"))
                    }
                }

                if (semesterOptions.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = L("学期", "Semester"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = selectedSemester == "全部",
                                onClick = { selectedSemester = "全部" },
                                label = { Text(L("全部学期", "All Semesters")) },
                                shape = AppShapes.Pill
                            )
                            semesterOptions.forEach { label ->
                                FilterChip(
                                    selected = selectedSemester == label,
                                    onClick = { selectedSemester = label },
                                    label = { Text(label) },
                                    shape = AppShapes.Pill
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = L("课程性质", "Course Type"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ScorePresentation.propertyOptions.forEach { value ->
                            FilterChip(selected = selectedProperty == value,
                                onClick = { selectedProperty = value }, label = { Text(localizedFilterLabel(value)) }, shape = AppShapes.Pill)
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = L("通过状态", "Status"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ScorePresentation.passOptions.forEach { value ->
                            FilterChip(selected = selectedPassStatus == value,
                                onClick = { selectedPassStatus = value }, label = { Text(localizedFilterLabel(value)) }, shape = AppShapes.Pill)
                        }
                    }
                }

                Button(
                    onClick = { dismiss() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = AppShapes.Pill
                ) {
                    Text(L("完成（${filteredScores.size} 门）", "Done (${filteredScores.size})"))
                }
            }
        }
    }
}

/**
 * 成绩明细内容：手机端放入 bottom sheet，平板端放入双栏 detail pane。
 * 各分区错峰淡入，不使用分割线，靠分组卡片与间距表达层级。
 */
@Composable
private fun ScoreDetailContent(
    item: ScoreItem,
    inSheet: Boolean,
    modifier: Modifier = Modifier
) {
    var contentVisible by remember(item) { mutableStateOf(false) }
    LaunchedEffect(item) { contentVisible = true }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        DetailSection(visible = contentVisible, index = 0) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.courseName, style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                val identity = listOf(item.courseId, item.courseSeq).filter { it.isNotBlank() }.joinToString(" · ")
                if (identity.isNotEmpty()) Text(identity, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        DetailSection(visible = contentVisible, index = 1) {
            val english = isEnglish()
            val scoreLabel = L("总评分数", "Final Grade")
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val metrics = listOf(scoreLabel to AppLocale.localizedScoreText(ScorePresentation.displayScore(item), english),
                    L("学分", "Credits") to ScorePresentation.credit(item.credit), L("学时", "Hours") to item.hours.toString())
                val scale = LocalDensity.current.fontScale
                val columns = if (maxWidth >= 300.dp && scale < 1.3f) 3 else
                    if (maxWidth >= 200.dp && scale < 1.5f) 2 else 1
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    metrics.chunked(columns).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { (label, value) ->
                                ScoreMetricTile(label,value,Modifier.weight(1f), highlighted = label == scoreLabel)
                            }
                            repeat(columns-row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        val sheetMetrics = LocalFloatingSheetMetrics.current
        val englishDetail = isEnglish()
        DetailSection(visible = contentVisible, index = 2) {
            DetailGroup(
                title = L("修读信息", "Course Info"),
                shape = if (inSheet) {
                    sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Middle, insetPadding = 20.dp)
                } else {
                    AppShapes.Card
                }
            ) {
                ScoreDetailRow(L("修读学年学期", "Semester"), L("${item.year} 学年 第 ${item.term} 学期", "${item.year} Term ${item.term}"))
                ScoreDetailRow(L("选课属性", "Course Type"), AppLocale.localizedCourseProperty(item.property, englishDetail))
                ScoreDetailRow(L("所属课组", "Course Group"), item.courseGroup.ifEmpty { L("无", "None") })
                ScoreDetailRow(L("考试性质", "Exam Type"), item.examType)
            }
        }

        DetailSection(visible = contentVisible, index = 3) {
            DetailGroup(
                title = L("成绩信息", "Grade Info"),
                shape = if (inSheet) {
                    sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Bottom, insetPadding = 20.dp)
                } else {
                    AppShapes.Card
                }
            ) {
                ScoreDetailRow(
                    label = L("及格状态", "Result"),
                    value = ScorePresentation.detailStatus(item),
                    valueColor = if (ScorePresentation.phase(item) == ScorePhase.FAILED)
                        MaterialTheme.colorScheme.error else Color.Unspecified
                )
                ScoreDetailRow(L("备注", "Note"), item.remark.ifEmpty { L("无", "None") })
            }
        }
    }
}

@Composable
private fun DetailSection(
    visible: Boolean,
    index: Int,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(
            tween(
                durationMillis = GlesMotion.SmoothMillis,
                delayMillis = GlesMotion.stagger(index)
            )
        ) + slideInVertically(
            tween(
                durationMillis = 320,
                delayMillis = GlesMotion.stagger(index)
            )
        ) { it / 6 }
    ) {
        Column { content() }
    }
}

@Composable
private fun ScoreMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false
) {
    SheetGlassSurface(
        modifier = modifier,
        shape = AppShapes.InnerCard,
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        glassAlpha = if (highlighted) 0.60f else null
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = if (highlighted) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlighted) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                } else {
                    MaterialTheme.colorScheme.outline
                }
            )
        }
    }
}

@Composable
private fun DetailGroup(
    title: String,
    shape: androidx.compose.ui.graphics.Shape = AppShapes.Card,
    content: @Composable () -> Unit
) {
    SheetGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = { content() }
            )
        }
    }
}

@Composable
private fun ScoreDetailRow(
    label: String,
    value: String,
    valueColor: Color = Color.Unspecified
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = if (valueColor == Color.Unspecified) {
                MaterialTheme.colorScheme.onSurface
            } else {
                valueColor
            }
        )
    }
}
