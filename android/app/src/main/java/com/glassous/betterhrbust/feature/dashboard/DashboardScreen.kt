package com.glassous.betterhrbust.feature.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.model.*
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.ui.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.LocalTopContentInset
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.betterhrbust.core.ui.components.GpaCalculationHelp
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.pressClickable
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.navigation.ClassroomsRoute
import com.glassous.betterhrbust.navigation.CoursesRoute
import com.glassous.betterhrbust.navigation.EvaluationRoute
import com.glassous.betterhrbust.navigation.ExamsRoute
import com.glassous.betterhrbust.navigation.ProfileRoute
import com.glassous.betterhrbust.navigation.ProgramRoute
import com.glassous.betterhrbust.navigation.ResourcesRoute
import com.glassous.betterhrbust.navigation.ScoresRoute
import com.glassous.betterhrbust.navigation.TeachingProcessRoute
import com.glassous.betterhrbust.navigation.TimetableRoute
import kotlinx.coroutines.launch

private data class QuickNavGridItem(
    val title: String,
    val icon: ImageVector,
    val route: Any
)

private val WeekdayLabels = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onNavigate: (Any) -> Unit,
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

    var timetable by remember { mutableStateOf<TimetableResult?>(null) }
    var scoreResult by remember { mutableStateOf<ScoreResult?>(null) }
    var exams by remember { mutableStateOf<List<ExamItem>>(emptyList()) }

    fun loadCache() {
        val currentPrefs = prefs ?: return
        coroutineScope.launch {
            try {
                if (currentPrefs.studentId.isNotEmpty()) {
                    academicRepo.getTimetable(
                        currentPrefs.studentId,
                        currentPrefs.year,
                        currentPrefs.term,
                        cacheOnly = true
                    ).collect { res ->
                        if (res is Resource.Success) timetable = res.data
                    }
                    academicRepo.getScores(currentPrefs.studentId, cacheOnly = true).collect { res ->
                        if (res is Resource.Success) scoreResult = res.data
                    }
                    academicRepo.getExams(currentPrefs.studentId, cacheOnly = true).collect { res ->
                        if (res is Resource.Success) exams = res.data
                    }
                }
            } catch (_: AccountSwitchedException) {
            }
        }
    }

    fun refreshAll(fromPullDown: Boolean = false) {
        coroutineScope.launch {
            if (fromPullDown) isRefreshing = true
            try {
                val outcome = syncManager.syncAll(manual = true)
                if (outcome.expired) {
                    authRepo.markSessionExpired(true)
                } else {
                    loadCache()
                }
            } finally {
                if (fromPullDown) isRefreshing = false
            }
        }
    }

    LaunchedEffect(prefs?.studentId, prefs?.lastFullSyncDate) {
        if (prefs != null && prefs!!.studentId.isNotEmpty()) {
            loadCache()
        }
    }

    val stats = remember(scoreResult) {
        scoreResult?.scores?.let { AcademicParsers.calculateGpaStats(it) }
    }

    val clock by produceState(initialValue = java.time.LocalDateTime.now()) {
        while (true) {
            value = java.time.LocalDateTime.now()
            kotlinx.coroutines.delay(30_000)
        }
    }
    val today = clock.toLocalDate()
    val todayDayOfWeek = remember(today) { today.dayOfWeek.value }
    val currentWeek = prefs?.currentTeachingWeek ?: 1
    val activeTeachingWeek = prefs?.teachingWeekOn(today)

    val studentId = prefs?.studentId.orEmpty()
    val timetableOverrides by remember(studentId) {
        academicRepo.observeTimetableOverrides(studentId)
    }.collectAsState(initial = TimetableOverridesPayload())

    val todayCourses = remember(timetable, timetableOverrides, todayDayOfWeek, currentWeek, clock) {
        if (prefs?.teachingWeekOn(today) == null) emptyList()
        else {
            val effective = com.glassous.betterhrbust.core.util.TimetableOverrides.buildEffectiveTimetableCells(
                rawCells = timetable?.cells.orEmpty(),
                week = currentWeek,
                sectionMode = com.glassous.betterhrbust.feature.timetable.SectionMode.COMBINE,
                overrides = timetableOverrides
            )
            effective
                .filter { cell ->
                    !cell.isMovedOut &&
                        cell.day == todayDayOfWeek &&
                        AcademicParsers.isCourseActiveInWeek(cell.weeks, currentWeek) &&
                        !com.glassous.betterhrbust.core.util.CourseSchedule.hasEnded(cell, clock.toLocalTime())
                }
                .sortedBy { cell ->
                    com.glassous.betterhrbust.core.util.TimetableOverrides.effectiveTimeRangeOf(cell)?.first
                        ?: java.time.LocalTime.of(cell.sectionIndex.coerceIn(1, 23), 0)
                }
        }
    }

    val upcomingExam = remember(exams, today) {
        exams.firstOrNull { it.isUpcoming && (it.countdownDays ?: 0) >= 0 }
    }

    val quickNavItems = remember {
        listOf(
            QuickNavGridItem("空教室", Icons.Outlined.MeetingRoom, ClassroomsRoute),
            QuickNavGridItem("培养方案", Icons.Outlined.BookmarkBorder, ProgramRoute),
            QuickNavGridItem("教学进程", Icons.Outlined.EventNote, TeachingProcessRoute),
            QuickNavGridItem("课程名录", Icons.Outlined.MenuBook, CoursesRoute),
            QuickNavGridItem("教学评价", Icons.Outlined.RateReview, EvaluationRoute),
            QuickNavGridItem("资料查找", Icons.Outlined.FolderOpen, ResourcesRoute),
            QuickNavGridItem("成绩单", Icons.Outlined.Assessment, ScoresRoute),
            QuickNavGridItem("考试日程", Icons.Outlined.DateRange, ExamsRoute)
        )
    }

    val cardBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

    Box(modifier = modifier.fillMaxSize()) {
        AppPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { refreshAll(fromPullDown = true) },
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(
                    top = LocalTopContentInset.current + 20.dp,
                    bottom = LocalBottomContentInset.current + 24.dp
                )
            ) {
                // 1. 顶部栏：周次上下文 + 大标题 + 快捷同步与学籍入口
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (activeTeachingWeek != null) {
                                    "第 $activeTeachingWeek 周 · ${WeekdayLabels.getOrElse(todayDayOfWeek - 1) { "" }}"
                                } else {
                                    "假期中 · ${WeekdayLabels.getOrElse(todayDayOfWeek - 1) { "" }}"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "概览",
                                style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-0.6).sp),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalIconButton(
                                onClick = { refreshAll(fromPullDown = false) },
                                enabled = !isSyncing,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                                )
                            ) {
                                if (isSyncing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "同步教务数据",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            FilledTonalIconButton(
                                onClick = { onNavigate(ProfileRoute) },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Badge,
                                    contentDescription = "学籍档案",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // 2. 今日重点课程（置顶优先展示）
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "今日课程",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Surface(
                            shape = AppShapes.Pill,
                            color = if (todayCourses.isNotEmpty()) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            modifier = Modifier.pressClickable { onNavigate(TimetableRoute) }
                        ) {
                            Text(
                                text = if (todayCourses.isNotEmpty()) "${todayCourses.size} 节待上" else "查看课表",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = if (todayCourses.isNotEmpty()) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                if (todayCourses.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pressClickable { onNavigate(TimetableRoute) },
                            shape = AppShapes.Card,
                            border = cardBorder,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "今日已无待上课程",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                } else {
                    items(todayCourses.size) { index ->
                        val course = todayCourses[index]
                        val isNext = index == 0
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pressClickable { onNavigate(TimetableRoute) },
                            shape = AppShapes.Card,
                            border = if (isNext) null else cardBorder,
                            colors = CardDefaults.cardColors(
                                containerColor = if (isNext) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLowest
                                },
                                contentColor = if (isNext) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = AppShapes.IconTile,
                                    color = if (isNext) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "${course.sectionIndex}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isNext) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            }
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (isNext) {
                                            Surface(
                                                shape = AppShapes.Pill,
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = "下一节",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = course.courseName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (course.isCustomCourse) {
                                            CourseTagBadge(
                                                text = if (course.customCategory == "lab") "实验" else "自定",
                                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                            )
                                        } else if (course.isRescheduled) {
                                            CourseTagBadge(
                                                text = "调课",
                                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = buildString {
                                            append(course.location.ifBlank { "地点待定" })
                                            if (course.teacher.isNotBlank()) append(" · ${course.teacher}")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isNext) {
                                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = AppShapes.Pill,
                                    color = if (isNext) {
                                        MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    }
                                ) {
                                    Text(
                                        text = course.customTimeText.ifBlank { course.sectionLabel },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isNext) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. 高频工具快捷入口（上移至中段，无需翻到底部）
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = AppShapes.Card,
                        border = cardBorder,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                        )
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
                            for (row in quickNavItems.chunked(4)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    for (item in row) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .weight(1f)
                                                .pressClickable(pressedScale = 0.94f) {
                                                    onNavigate(item.route)
                                                }
                                                .padding(vertical = 2.dp)
                                        ) {
                                            Surface(
                                                shape = AppShapes.IconTile,
                                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                modifier = Modifier.size(46.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = item.icon,
                                                        contentDescription = item.title,
                                                        tint = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = item.title,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. 统一学业概览卡片（合并原 GPA Hero 与 成绩小卡）
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressClickable { onNavigate(ScoresRoute) },
                        shape = AppShapes.Card,
                        border = cardBorder,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                        )
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "学业概览",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    GpaCalculationHelp(
                                        iconOnly = true,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Icon(
                                        imageVector = Icons.Default.ChevronRight,
                                        contentDescription = "查看成绩",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                MiniStatColumn(
                                    label = "总 GPA",
                                    value = stats?.gpa?.let { String.format("%.2f", it) } ?: "--",
                                    highlightColor = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                MiniStatColumn(
                                    label = "学位绩点",
                                    value = stats?.degree?.gpa?.let { String.format("%.2f", it) } ?: "--",
                                    modifier = Modifier.weight(1f)
                                )
                                MiniStatColumn(
                                    label = "补考/重修",
                                    value = stats?.retakeCount?.toString() ?: "--",
                                    modifier = Modifier.weight(1f)
                                )
                                MiniStatColumn(
                                    label = "挂科学分",
                                    value = stats?.risk?.failedCredits?.let { trimNumber(it) } ?: "--",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // 5. 近期考试倒计时（如有）
                if (upcomingExam != null) {
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pressClickable { onNavigate(ExamsRoute) },
                            shape = AppShapes.Card,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "近期考试 · ${upcomingExam.courseName}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "${upcomingExam.time} · ${upcomingExam.location}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Surface(
                                    shape = AppShapes.Pill,
                                    color = MaterialTheme.colorScheme.tertiary
                                ) {
                                    Text(
                                        text = "还有 ${upcomingExam.countdownDays} 天",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onTertiary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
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

@Composable
private fun CourseTagBadge(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = AppShapes.Pill,
        color = containerColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

private fun trimNumber(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format("%.1f", value)

@Composable
private fun MiniStatColumn(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlightColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = highlightColor,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
