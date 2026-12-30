package com.glassous.betterhrbust.feature.exams

import com.glassous.betterhrbust.core.ui.components.tabletEntrance
import com.glassous.betterhrbust.feature.onboarding.GuideHint
import com.glassous.betterhrbust.feature.onboarding.GuidePage
import com.glassous.betterhrbust.feature.onboarding.guideHighlight
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.CurrentCourseItem
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.betterhrbust.core.ui.components.EmptyView
import com.glassous.betterhrbust.core.ui.components.LoadingView
import com.glassous.betterhrbust.core.ui.components.PageHeaderTitle
import com.glassous.betterhrbust.core.ui.components.AppSharedOrigin
import com.glassous.glescompose.navigation.SharedCardOriginContainer
import com.glassous.glescompose.glass.SheetGlassSurface
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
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
    val isSyncing by syncManager.isSyncing.collectAsState()
    var isRefreshing by remember { mutableStateOf(false) }
    var examList by remember(prefs?.studentId) { mutableStateOf<List<ExamItem>>(emptyList()) }
    var revisionCourses by remember(prefs?.studentId, prefs?.lastLoginAt) { mutableStateOf<List<CurrentCourseItem>>(emptyList()) }
    LaunchedEffect(prefs?.studentId, prefs?.lastLoginAt, prefs?.lastFullSyncDate, isSyncing) {
        val owner = prefs?.studentId.orEmpty()
        val loginAt = prefs?.lastLoginAt
        if (owner.isNotEmpty() && !isSyncing) {
            try {
                val courses = academicRepo.getCachedCurrentCoursesOnce(owner).orEmpty()
                if (prefs?.studentId == owner && prefs?.lastLoginAt == loginAt) revisionCourses = courses
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { /* Exam schedule remains usable without course metadata. */ }
        }
    }
    var cacheLoaded by remember(prefs?.studentId) { mutableStateOf(false) }
    var cacheError by remember(prefs?.studentId) { mutableStateOf("") }
    val syncReport by syncManager.report.collectAsState()
    val syncFailure = syncReport?.takeIf { it.loginAt == prefs?.lastLoginAt }
        ?.failures?.get(com.glassous.betterhrbust.data.sync.AcademicSyncManager.Item.EXAMS)
    val emptyReason = syncFailure?.reason ?: cacheError
    val readingCache = prefs == null || (!prefs?.studentId.isNullOrBlank() && !cacheLoaded && emptyReason.isBlank())

    /** 读取本地缓存（离线只读，不联网） */
    fun loadCache() {
        val currentPrefs = prefs ?: return
        coroutineScope.launch {
            try {
                academicRepo.getExams(currentPrefs.studentId, cacheOnly = true).collect { res ->
                    when (res) {
                        is Resource.Success -> {
                            examList = res.data
                            cacheLoaded = true
                            cacheError = ""
                        }
                        is Resource.Error -> cacheError = res.message
                        else -> Unit
                    }
                }
            } catch (switched: AccountSwitchedException) {
                // 账号已切换：旧页面缓存读取作废，新页面会自行加载
            }
        }
    }

    /** 手动全量刷新：会话失效时要求重新登录 */
    fun refreshAll() {
        val snapshot = prefs
        if (snapshot != null && syncFailure != null && !authRepo.isSessionExpired.value) {
            syncManager.startAfterLogin(snapshot, setOf(com.glassous.betterhrbust.data.sync.AcademicSyncManager.Item.EXAMS))
            return
        }
        coroutineScope.launch {
            isRefreshing = true
            try {
                val outcome = syncManager.syncAll(manual = true)
                if (outcome.expired) {
                    authRepo.markSessionExpired(true)
                } else {
                    loadCache()
                }
            } finally {
                isRefreshing = false
            }
        }
    }

    LaunchedEffect(prefs?.studentId, prefs?.lastFullSyncDate) {
        if (prefs != null && prefs!!.studentId.isNotEmpty()) {
            loadCache()
        }
    }

    var wasSyncing by remember { mutableStateOf(false) }
    LaunchedEffect(isSyncing) {
        if (wasSyncing && !isSyncing && prefs?.studentId?.isNotEmpty() == true) {
            loadCache()
        }
        wasSyncing = isSyncing
    }

    val upcomingExams = remember(examList) {
        examList.filter { it.isUpcoming }
    }
    val finishedExams = remember(examList) {
        examList.filterNot { it.isUpcoming }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AppPullToRefreshBox(
            isRefreshing = isRefreshing || isSyncing,
            onRefresh = { refreshAll() },
            modifier = Modifier.fillMaxSize(),
            // 嵌入学业页时指示器需落在悬浮页头下方；独立页面则穿透状态栏不被裁切
            indicatorTopPadding = if (embedded) embeddedTopPadding else LocalTopContentInset.current,
            clipIndicatorAtTopPadding = embedded
        ) {
            GuideHint(GuidePage.EXAMS, when {
                isRefreshing || isSyncing -> "正在同步考试安排…"
                readingCache -> "正在读取考试日程…"
                emptyReason.isNotBlank() -> "考试日程读取失败，可下拉重试。"
                examList.isEmpty() -> "目前没有待考安排，考试公布后可在这里查看。"
                upcomingExams.isEmpty() -> "本期考试已结束，可在下方查看历史考试。"
                else -> null
            })
            if (examList.isEmpty() && (isRefreshing || isSyncing || readingCache)) {
                LoadingView(message = "正在获取考试安排...")
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(360.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize().tabletEntrance().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(
                        top = if (embedded) embeddedTopPadding else LocalTopContentInset.current + 32.dp,
                        bottom = LocalBottomContentInset.current + 24.dp
                    )
                ) {
                    if (!embedded) {
                        item(key = "title", span = { GridItemSpan(maxLineSpan) }) { PageHeaderTitle("考试日程", modifier = Modifier.animateItem(), emphasized = true) }
                    }

                    item(key = "revision-planner", span = { GridItemSpan(maxLineSpan) }) {
                        RevisionPlannerCard(
                            owner = prefs?.studentId.orEmpty(), loginAt = prefs?.lastLoginAt ?: 0L,
                            exams = examList, courses = revisionCourses, sourceReady = cacheLoaded && emptyReason.isBlank(),
                            modifier = Modifier.animateItem()
                        )
                    }
                    if (examList.isEmpty() && emptyReason.isNotBlank()) {
                        item(key = "revision-exam-error", span = { GridItemSpan(maxLineSpan) }) {
                            Text(emptyReason, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    // 顶部概览
                    item(key = "summary", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            modifier = Modifier.animateItem(),
                            text = "近期考试 (${upcomingExams.size} 门)",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (upcomingExams.isEmpty()) {
                        item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                            Card(
                                modifier = Modifier.animateItem().fillMaxWidth(),
                                shape = AppShapes.BentoCard,
                                colors = CardDefaults.cardColors(containerColor = defaultTonalCardColor())
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "近期暂无待考科目",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "当前已公布的 ${finishedExams.size} 门考试均已结束，可前往二级页查看与筛选历史考试。",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        // 首页主体铺开展示全部近期未来考试，齿轮倒计时随机分布于四角
                        items(upcomingExams, key = { "${it.courseId}_${it.courseName}_${it.time}" }) { exam ->
                            val days = exam.countdownDays
                            val isUrgent = (days ?: 99) <= 3
                            val containerColor = if (isUrgent) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                defaultTonalCardColor()
                            }
                            val contentColor = if (isUrgent) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                            val gearBgColor = if (isUrgent) {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
                            } else {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                            }
                            val gearTextColor = if (isUrgent) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            }
                            val cornerIndex = remember(exam.courseId, exam.courseName, exam.time) {
                                ("${exam.courseId}_${exam.courseName}_${exam.time}".hashCode() and 0x7fffffff) % 4
                            }
                            val gearAlignment = when (cornerIndex) {
                                0 -> Alignment.TopStart
                                1 -> Alignment.TopEnd
                                2 -> Alignment.BottomStart
                                else -> Alignment.BottomEnd
                            }
                            val gearOnLeft = cornerIndex == 0 || cornerIndex == 2
                            val gearOnTop = cornerIndex == 0 || cornerIndex == 1
                            val gearBleedX = 44.dp
                            val gearBleedY = 30.dp
                            val gearOffsetX = if (gearOnLeft) -gearBleedX else gearBleedX
                            val gearOffsetY = if (gearOnTop) -gearBleedY else gearBleedY

                            SheetGlassSurface(
                                shape = AppShapes.BentoCard,
                                color = containerColor,
                                contentColor = contentColor,
                                modifier = Modifier.animateItem().fillMaxWidth().then(
                                    if (exam === upcomingExams.firstOrNull()) Modifier.guideHighlight(GuidePage.EXAMS)
                                    else Modifier
                                )
                            ) {
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    // 加大圆润齿轮（CookieBadge）并向外偏移裁切，仅露出部分于卡片角落内
                                    Box(
                                        modifier = Modifier
                                            .align(gearAlignment)
                                            .offset(x = gearOffsetX, y = gearOffsetY)
                                            .size(156.dp)
                                            .clip(AppShapes.CookieBadge)
                                            .background(gearBgColor)
                                            .padding(
                                                start = if (gearOnLeft) gearBleedX else 0.dp,
                                                end = if (gearOnLeft) 0.dp else gearBleedX,
                                                top = if (gearOnTop) gearBleedY else 0.dp,
                                                bottom = if (gearOnTop) 0.dp else gearBleedY
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (days == 0) {
                                            Text(
                                                text = "今天",
                                                fontSize = 28.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = gearTextColor
                                            )
                                        } else if (days != null) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(
                                                    text = "$days",
                                                    fontSize = 38.sp,
                                                    lineHeight = 40.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = gearTextColor
                                                )
                                                Text(
                                                    text = "天后",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = gearTextColor.copy(alpha = 0.85f)
                                                )
                                            }
                                        } else {
                                            Text(
                                                text = exam.property.ifEmpty { "待考" },
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = gearTextColor
                                            )
                                        }
                                    }

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(
                                                start = if (gearOnLeft) 118.dp else 18.dp,
                                                end = if (gearOnLeft) 18.dp else 118.dp,
                                                top = 18.dp,
                                                bottom = 18.dp
                                            )
                                    ) {
                                        Text(
                                            text = exam.courseName,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = contentColor,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )

                                        Spacer(modifier = Modifier.height(12.dp))

                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Default.CalendarMonth,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                tint = if (isUrgent) contentColor else MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = exam.time.ifEmpty { "时间待定" },
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = contentColor.copy(alpha = 0.9f)
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(6.dp))

                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Default.Place,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                tint = if (isUrgent) contentColor else MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = exam.location.ifEmpty { "考场待定" },
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = contentColor.copy(alpha = 0.9f)
                                            )
                                        }

                                        if (exam.property.isNotEmpty() || exam.courseId.isNotEmpty()) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                text = listOf(exam.property, exam.courseId).filter { it.isNotEmpty() }.joinToString(" · "),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = contentColor.copy(alpha = 0.72f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 已结束考试降权收纳至底部轻量入口，点击进入二级筛选页（接入共享元素转场）
                    if (finishedExams.isNotEmpty()) {
                        item(key = "history", span = { GridItemSpan(maxLineSpan) }) {
                            SharedCardOriginContainer(
                                origin = AppSharedOrigin.EXAM_HISTORY,
                                shape = AppShapes.BentoCard,
                                modifier = Modifier.animateItem().fillMaxWidth()
                            ) { titleModifier ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .guideHighlight(GuidePage.EXAMS)
                                        .clickable(onClick = onOpenHistory),
                                    shape = AppShapes.BentoCard,
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 18.dp, vertical = 16.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "全部考试 (${examList.size} 门)",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = titleModifier
                                        )
                                        Icon(
                                            Icons.AutoMirrored.Filled.ArrowForward,
                                            contentDescription = "查看全部考试",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
