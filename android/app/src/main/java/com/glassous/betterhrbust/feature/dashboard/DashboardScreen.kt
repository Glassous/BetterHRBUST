package com.glassous.betterhrbust.feature.dashboard

import androidx.compose.ui.MotionDurationScale
import com.glassous.betterhrbust.feature.onboarding.GuidePage
import com.glassous.betterhrbust.feature.onboarding.LocalGuidePage
import com.glassous.betterhrbust.feature.onboarding.guideHighlight
import kotlin.coroutines.coroutineContext
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.R
import com.glassous.betterhrbust.core.model.CreditsProgress
import com.glassous.betterhrbust.core.model.CurriculumPlanResult
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.NoticeItem
import com.glassous.betterhrbust.core.model.ScoreResult
import com.glassous.betterhrbust.core.model.ScoreStats
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.model.TimetableResult
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.ui.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.LocalTopContentInset
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.betterhrbust.core.ui.components.BentoAccentCard
import com.glassous.betterhrbust.core.ui.components.DashboardTopSnowfallOverlay
import com.glassous.betterhrbust.core.ui.components.DashboardWinterSkyBackdrop
import com.glassous.betterhrbust.core.ui.components.FloatingBottomSheet
import com.glassous.betterhrbust.core.ui.components.GpaCalculationHelp
import com.glassous.betterhrbust.core.ui.components.LocalLiquidGlassEnabled
import com.glassous.betterhrbust.core.ui.components.MetricPill
import com.glassous.betterhrbust.core.ui.components.OrganicIconBadge
import com.glassous.betterhrbust.core.ui.components.SeasonalFestivalHeaderBar
import com.glassous.betterhrbust.core.ui.components.SecondarySharedOrigin
import com.glassous.betterhrbust.core.ui.components.SharedCardOriginContainer
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.WinterFrostedHeroCardContainer
import com.glassous.betterhrbust.core.ui.components.WinterGroundedFestivalHeaderWithHero
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.components.rememberFloatingBottomSheetState
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.CourseColorPalette
import com.glassous.betterhrbust.core.ui.theme.Emerald500
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.glassous.betterhrbust.core.ui.theme.pressClickable
import com.glassous.betterhrbust.core.util.CourseSchedule
import com.glassous.betterhrbust.core.util.DebugWinterSnowMock
import com.glassous.betterhrbust.core.util.DebugWinterSnowMode
import com.glassous.betterhrbust.core.util.FestivalId
import com.glassous.betterhrbust.core.util.GpaCalculator
import com.glassous.betterhrbust.core.util.TimetableOverrides
import com.glassous.betterhrbust.core.util.WinterSnowSeason
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.feature.timetable.SectionMode
import com.glassous.betterhrbust.navigation.ClassroomsRoute
import com.glassous.betterhrbust.navigation.CourseLibraryRoute
import com.glassous.betterhrbust.navigation.CoursesRoute
import com.glassous.betterhrbust.navigation.EvaluationRoute
import com.glassous.betterhrbust.navigation.ExamsRoute
import com.glassous.betterhrbust.navigation.NekoHubRoute
import com.glassous.betterhrbust.navigation.PortalNewsRoute
import com.glassous.betterhrbust.navigation.ProgramRoute
import com.glassous.betterhrbust.navigation.ResourcesRoute
import com.glassous.betterhrbust.navigation.ScoresRoute
import com.glassous.betterhrbust.navigation.TeachingProcessRoute
import com.glassous.betterhrbust.navigation.TimetableRoute
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.LocalTime

private data class CompactToolItem(
    val title: String,
    val icon: ImageVector,
    val route: Any,
    val sharedOrigin: SecondarySharedOrigin? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onNavigate: (Any, SecondarySharedOrigin?) -> Unit,
    /** 本周课程已全部结束时，概览首页卡直接定位到指定教学周的课表 */
    onOpenTimetableWeek: (week: Int, day: Int) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
    resetRequest: Int = 0
) {
    val app = remember { BetterHrbustApp.instance }
    val academicRepo = remember { app.academicRepository }
    val authRepo = remember { app.authRepository }
    val prefsManager = remember { app.preferencesManager }
    val syncManager = remember { app.syncManager }
    val coroutineScope = rememberCoroutineScope()
    val isDark = LocalDarkTheme.current

    val prefs by prefsManager.preferencesFlow.collectAsState(initial = null)
    val isSyncing by syncManager.isSyncing.collectAsState()
    var isRefreshing by remember { mutableStateOf(false) }

    var timetable by remember { mutableStateOf<TimetableResult?>(null) }
    var scoreResult by remember { mutableStateOf<ScoreResult?>(null) }
    var exams by remember { mutableStateOf<List<ExamItem>>(emptyList()) }
    var curriculumPlan by remember { mutableStateOf<CurriculumPlanResult?>(null) }
    var notices by remember { mutableStateOf<List<NoticeItem>>(emptyList()) }
    var activeNotice by remember { mutableStateOf<NoticeItem?>(null) }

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
                    academicRepo.getCurriculumPlan(currentPrefs.studentId, cacheOnly = true).collect { res ->
                        if (res is Resource.Success) curriculumPlan = res.data
                    }
                }
                academicRepo.getNotices(forceRefresh = false, cacheOnly = true).collect { res ->
                    if (res is Resource.Success) notices = res.data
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

    var wasSyncing by remember { mutableStateOf(false) }
    LaunchedEffect(isSyncing) {
        if (wasSyncing && !isSyncing && prefs?.studentId?.isNotEmpty() == true) {
            loadCache()
        }
        wasSyncing = isSyncing
    }

    // 注册全量课程色相，保证概览页与课表页配色完全一致
    remember(timetable) {
        val keys = timetable?.cells.orEmpty().map { cell ->
            CourseColorPalette.keyOf(cell.courseName, cell.courseSeq, cell.courseId, cell.id)
        }
        CourseColorPalette.register(keys)
    }

    val stats = remember(scoreResult) {
        scoreResult?.scores?.let { AcademicParsers.calculateGpaStats(it) }
    }

    val creditsProgress = remember(scoreResult, curriculumPlan) {
        if (curriculumPlan == null && scoreResult == null) null
        else GpaCalculator.computeCreditsProgress(
            scores = scoreResult?.scores.orEmpty(),
            groups = curriculumPlan?.groups.orEmpty(),
            planTotalCredits = curriculumPlan?.totalRequiredCredits
        )
    }

    val clock by produceState(initialValue = LocalDateTime.now()) {
        while (true) {
            value = LocalDateTime.now()
            delay(30_000)
        }
    }
    val today = clock.toLocalDate()
    val todayDayOfWeek = remember(today) { today.dayOfWeek.value }
    val totalTeachingWeeks = (prefs?.semesterTeachingWeeks ?: 20).coerceAtLeast(1)
    val activeTeachingWeek = prefs?.teachingWeekOn(today)

    val studentId = prefs?.studentId.orEmpty()
    val timetableOverrides by remember(studentId) {
        academicRepo.observeTimetableOverrides(studentId)
    }.collectAsState(initial = TimetableOverridesPayload())

    val debugMockMode = com.glassous.betterhrbust.core.util.DebugScheduleMock.mode
    val isScheduleDataReady = (prefs != null && timetable != null) ||
        debugMockMode != com.glassous.betterhrbust.core.util.DebugScheduleMode.NONE
    val weekCells = remember(timetable, timetableOverrides, exams, activeTeachingWeek, prefs) {
        val week = activeTeachingWeek ?: return@remember emptyList<TimetableCell>()
        TimetableOverrides.buildEffectiveTimetableCells(
            timetable?.cells.orEmpty(), week, SectionMode.COMBINE, timetableOverrides, exams,
            prefs?.let { it::teachingWeekOn }
        )
    }
    val todayCourses = remember(weekCells, todayDayOfWeek, activeTeachingWeek, clock, debugMockMode) {
        if (activeTeachingWeek == null || debugMockMode != com.glassous.betterhrbust.core.util.DebugScheduleMode.NONE) {
            emptyList()
        } else {
            dashboardCourses(weekCells, activeTeachingWeek, todayDayOfWeek, clock.toLocalTime())
        }
    }

    val scheduleAdvance = remember(prefs, timetable, timetableOverrides, exams, activeTeachingWeek, totalTeachingWeeks, today, clock, debugMockMode) {
        com.glassous.betterhrbust.core.util.ScheduleAdvance.resolve(
            rawCells = timetable?.cells.orEmpty(),
            overrides = timetableOverrides,
            exams = exams,
            currentWeek = activeTeachingWeek,
            semesterTeachingWeeks = totalTeachingWeeks,
            today = today,
            now = clock.toLocalTime(),
            weekForDate = { d -> prefs?.teachingWeekOn(d) },
            currentWeekCells = weekCells
        )
    }

    val tomorrowCourses = remember(prefs, timetable, timetableOverrides, exams, scheduleAdvance, activeTeachingWeek, debugMockMode) {
        if (scheduleAdvance.semesterCoursesFinished) return@remember emptyList()
        if (activeTeachingWeek == null && debugMockMode == com.glassous.betterhrbust.core.util.DebugScheduleMode.NONE) return@remember emptyList()
        val nextWeek = scheduleAdvance.tomorrowWeek ?: return@remember emptyList()
        val effective = if (nextWeek == activeTeachingWeek) weekCells else {
            TimetableOverrides.buildEffectiveTimetableCells(
                timetable?.cells.orEmpty(), nextWeek, SectionMode.COMBINE, timetableOverrides, exams,
                prefs?.let { it::teachingWeekOn }
            )
        }
        val real = dashboardCourses(effective, nextWeek, scheduleAdvance.tomorrowDay)
        if (real.isEmpty() && debugMockMode == com.glassous.betterhrbust.core.util.DebugScheduleMode.TODAY_FINISHED) {
            com.glassous.betterhrbust.core.util.DebugScheduleMock.sampleTomorrowCells(scheduleAdvance.tomorrowDay)
        } else {
            real
        }
    }

    // 本周已结课但学期未完：概览卡片切到「本周课程已全部结束」，并把点击导向下一周课表
    val nextWeekForOverview = scheduleAdvance.nextWeek.takeIf {
        scheduleAdvance.weekFinished && scheduleAdvance.hasNextWeek
    }
    val openTimetableFromHero: () -> Unit = {
        val targetWeek = nextWeekForOverview
        if (targetWeek != null) {
            onOpenTimetableWeek(targetWeek, todayDayOfWeek)
        } else {
            onNavigate(TimetableRoute, null)
        }
    }

    val upcomingExam = remember(exams, today) {
        exams.firstOrNull { it.isUpcoming && (it.countdownDays ?: 0) >= 0 }
    }
    val latestNotice = remember(notices) { notices.firstOrNull() }

    val greeting = remember(clock.hour) {
        when (clock.hour) {
            in 5..8 -> "早上好"
            in 9..11 -> "上午好"
            in 12..13 -> "中午好"
            in 14..17 -> "下午好"
            else -> "晚上好"
        }
    }

    val compactTools = remember {
        listOf(
            CompactToolItem("课程名录", Icons.Outlined.MenuBook, CoursesRoute, SecondarySharedOrigin.DASHBOARD_COURSES),
            CompactToolItem("教学评价", Icons.Outlined.RateReview, EvaluationRoute, SecondarySharedOrigin.DASHBOARD_EVALUATION),
            CompactToolItem("资料查找", Icons.Outlined.FolderOpen, ResourcesRoute, SecondarySharedOrigin.DASHBOARD_RESOURCES),
            CompactToolItem(
                "课程库",
                Icons.Outlined.Search,
                CourseLibraryRoute,
                SecondarySharedOrigin.DASHBOARD_COURSE_LIBRARY
            )
        )
    }

    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val gridCells = remember(screenWidthDp) {
        if (screenWidthDp >= 600) {
            StaggeredGridCells.Adaptive(minSize = 180.dp)
        } else {
            StaggeredGridCells.Fixed(2)
        }
    }

    val activeFestival = scheduleAdvance.activeFestival
    val isSpringFestivalHero = activeFestival?.id == FestivalId.CHUXI ||
        activeFestival?.id == FestivalId.SPRING_FESTIVAL
    val isLiquidGlassEnabled = LocalLiquidGlassEnabled.current
    val isFestivalEnhanced = activeFestival != null && isLiquidGlassEnabled
    val isWinterGroundedFestival = activeFestival != null &&
        isFestivalEnhanced &&
        activeFestival.id.isWinterSnowSeason &&
        DebugWinterSnowMock.mode != DebugWinterSnowMode.FORCE_OFF
    val isWinterSnowActive = (WinterSnowSeason.isActive(today) || isWinterGroundedFestival) &&
        isLiquidGlassEnabled
    val topInset = LocalTopContentInset.current
    val gridState = rememberLazyStaggeredGridState()
    LaunchedEffect(resetRequest) {
        if (resetRequest > 0) gridState.scrollToItem(0)
    }
    val guideNekoHub = LocalGuidePage.current == GuidePage.NEKOHUB
    val winterFestival = activeFestival?.takeIf { isWinterGroundedFestival }
    LaunchedEffect(guideNekoHub, winterFestival != null) {
        if (guideNekoHub) {
            // There are nine tools after the one winter header or the two regular header items.
            val nekoHubIndex = if (winterFestival != null) 10 else 11
            if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
                gridState.scrollToItem(nekoHubIndex)
            } else {
                gridState.animateScrollToItem(nekoHubIndex)
            }
        }
    }
    val snowScrollFade by remember(gridState) {
        derivedStateOf {
            if (gridState.firstVisibleItemIndex > 0) {
                0f
            } else {
                (1f - gridState.firstVisibleItemScrollOffset / 220f).coerceIn(0f, 1f)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (isWinterSnowActive) {
            DashboardWinterSkyBackdrop(
                isDark = isDark,
                scrollFade = snowScrollFade,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .height(topInset + 190.dp)
            )
        }

        AppPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { refreshAll(fromPullDown = true) },
            modifier = Modifier.fillMaxSize()
        ) {
            LazyVerticalStaggeredGrid(
                state = gridState,
                columns = gridCells,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalItemSpacing = 12.dp,
                contentPadding = PaddingValues(
                    top = topInset + 24.dp,
                    bottom = LocalBottomContentInset.current + 28.dp
                )
            ) {
                val seasonalFestival = activeFestival?.takeIf {
                    isFestivalEnhanced && !isWinterGroundedFestival && !it.id.isWinterSnowSeason
                }
                if (winterFestival != null) {
                    // 12–2 月冬季节日深度适配：顶栏高度与普通态完全一致（首卡顶沿仍位于 112dp），人物与节日场景直接站在首卡积雪地面上
                    item(key = "winter_festival_header_hero", span = StaggeredGridItemSpan.FullLine) {
                        WinterGroundedFestivalHeaderWithHero(
                            festivalId = winterFestival.id,
                            drawableRes = winterFestival.drawableRes,
                            contentDescription = winterFestival.title,
                            isDark = isDark,
                            syncButton = {
                                DashboardSyncButton(
                                    isSyncing = isSyncing,
                                    onSyncClick = { refreshAll(fromPullDown = false) }
                                )
                            },
                            heroCard = {
                                WinterFrostedHeroCardContainer(
                                    enabled = true,
                                    isDark = isDark,
                                    springFestivalPaperCut = isSpringFestivalHero
                                ) {
                                    TodayCourseHeroCard(
                                        todayCourses = todayCourses,
                                        tomorrowCourses = tomorrowCourses,
                                        isDataReady = isScheduleDataReady,
                                        isVacation = activeTeachingWeek == null,
                                        isSemesterFinished = scheduleAdvance.semesterCoursesFinished,
                                        isWeekFinished = nextWeekForOverview != null,
                                        nextWeek = nextWeekForOverview,
                                        hasUpcomingExams = scheduleAdvance.hasUpcomingExams,
                                        isWinterHoliday = scheduleAdvance.isWinterHoliday,
                                        springFestivalId = winterFestival.id.takeIf { isSpringFestivalHero },
                                        isDark = isDark,
                                        extraTopPadding = 6.dp,
                                        onOpenTimetable = openTimetableFromHero
                                    )
                                }
                            }
                        )
                    }
                } else {
                    // 1. 顶部问候栏（FullLine：非冬季节日使用独立强化顶栏，节能模式或常规态使用默认 DashboardHeaderBar）
                    item(key = "header", span = StaggeredGridItemSpan.FullLine) {
                        if (seasonalFestival != null) {
                            SeasonalFestivalHeaderBar(
                                festivalId = seasonalFestival.id,
                                drawableRes = seasonalFestival.drawableRes,
                                contentDescription = seasonalFestival.title,
                                isDark = isDark,
                                syncButton = {
                                    DashboardSyncButton(
                                        isSyncing = isSyncing,
                                        onSyncClick = { refreshAll(fromPullDown = false) }
                                    )
                                }
                            )
                        } else {
                            DashboardHeaderBar(
                                greeting = greeting,
                                activeFestival = activeFestival,
                                isSyncing = isSyncing,
                                onSyncClick = { refreshAll(fromPullDown = false) }
                            )
                        }
                    }

                    // 2. 今日课程 Hero 焦点卡（FullLine，12-2月叠加顶部积雪与略微冰封效果）
                    item(key = "today_hero", span = StaggeredGridItemSpan.FullLine) {
                        WinterFrostedHeroCardContainer(
                            enabled = isWinterSnowActive,
                            isDark = isDark,
                            springFestivalPaperCut = isSpringFestivalHero
                        ) {
                            TodayCourseHeroCard(
                                todayCourses = todayCourses,
                                tomorrowCourses = tomorrowCourses,
                                isDataReady = isScheduleDataReady,
                                isVacation = activeTeachingWeek == null,
                                isSemesterFinished = scheduleAdvance.semesterCoursesFinished,
                                isWeekFinished = nextWeekForOverview != null,
                                nextWeek = nextWeekForOverview,
                                hasUpcomingExams = scheduleAdvance.hasUpcomingExams,
                                isWinterHoliday = scheduleAdvance.isWinterHoliday,
                                springFestivalId = activeFestival?.id?.takeIf { isSpringFestivalHero },
                                isDark = isDark,
                                extraTopPadding = if (isWinterSnowActive) 6.dp else 0.dp,
                                onOpenTimetable = openTimetableFromHero
                            )
                        }
                    }
                }

                // 3. 左高卡：GPA 与绩点仪表卡（瀑布流非对称起点）
                item(key = "gpa_bento") {
                    GpaBentoCard(
                        stats = stats,
                        onClick = { onNavigate(ScoresRoute, null) }
                    )
                }

                // 4. 右中卡：学期周次脉冲卡
                item(key = "week_bento") {
                    SemesterWeekBentoCard(
                        activeWeek = activeTeachingWeek,
                        totalWeeks = totalTeachingWeeks,
                        onClick = { onNavigate(TimetableRoute, null) }
                    )
                }

                // 5. 近期考试倒计时卡（自然落入较短列）
                item(key = "exam_bento") {
                    ExamCountdownBentoCard(
                        upcomingExam = upcomingExam,
                        onClick = { onNavigate(ExamsRoute, null) }
                    )
                }

                // 6. 教务动态（免登录，公告 / 新闻 / 成果；资料下载在「我的」或页内切换）
                item(key = "portal_bento") {
                    QuickFeatureBentoCard(
                        title = "教务动态",
                        subtitle = "公告、新闻与教学成果，免登录可查看",
                        icon = Icons.Outlined.Campaign,
                        iconShape = AppShapes.Clover,
                        iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        sharedOrigin = SecondarySharedOrigin.DASHBOARD_PORTAL,
                        onClick = {
                            onNavigate(PortalNewsRoute, SecondarySharedOrigin.DASHBOARD_PORTAL)
                        }
                    )
                }

                // 7. 空教室高频入口卡
                item(key = "classroom_bento") {
                    QuickFeatureBentoCard(
                        title = "空教室",
                        subtitle = prefs?.classroomDefaultBuildingName?.ifBlank { "查找当前空闲自习室" }
                            ?: "查找当前空闲自习室",
                        badgeText = if (!prefs?.classroomDefaultBuildingName.isNullOrBlank()) "默认教学楼" else "自习推荐",
                        icon = Icons.Outlined.MeetingRoom,
                        iconShape = AppShapes.Arch,
                        iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        sharedOrigin = SecondarySharedOrigin.DASHBOARD_CLASSROOMS,
                        onClick = {
                            onNavigate(ClassroomsRoute, SecondarySharedOrigin.DASHBOARD_CLASSROOMS)
                        }
                    )
                }

                // 7. 培养方案与学分完成度卡
                item(key = "credits_bento") {
                    CreditsProgressBentoCard(
                        creditsProgress = creditsProgress,
                        stats = stats,
                        sharedOrigin = SecondarySharedOrigin.DASHBOARD_PROGRAM,
                        onClick = {
                            onNavigate(ProgramRoute, SecondarySharedOrigin.DASHBOARD_PROGRAM)
                        }
                    )
                }

                // 8. 教学进程入口卡
                item(key = "teaching_process_bento") {
                    QuickFeatureBentoCard(
                        title = "教学进程",
                        subtitle = prefs?.teachingProcessClass?.ifBlank { "校历周次与学期安排" }
                            ?: "校历周次与学期安排",
                        badgeText = if (!prefs?.teachingProcessClass.isNullOrBlank()) "我的班级" else "校历视图",
                        icon = Icons.Outlined.EventNote,
                        iconShape = AppShapes.CookieBadge,
                        iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        sharedOrigin = SecondarySharedOrigin.DASHBOARD_TEACHING_PROCESS,
                        onClick = {
                            onNavigate(TeachingProcessRoute, SecondarySharedOrigin.DASHBOARD_TEACHING_PROCESS)
                        }
                    )
                }

                // 9. 教务工具紧凑 2×2 轻卡（课程名录 / 教学评价 / 资料查找 / 课程库）
                item(key = "more_tools_bento") {
                    CompactToolsBentoCard(
                        items = compactTools,
                        onNavigate = onNavigate
                    )
                }

                // 10. 成绩单独立卡片（与工具组并列，不再混在大容器里）
                item(key = "scores_bento") {
                    QuickFeatureBentoCard(
                        title = "成绩单",
                        subtitle = "GPA、学分与成绩明细",
                        badgeText = "学业",
                        icon = Icons.Outlined.Assessment,
                        iconShape = AppShapes.Arch,
                        iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        sharedOrigin = null,
                        onClick = { onNavigate(ScoresRoute, null) }
                    )
                }

                // 11. NekoHub 校园社区入口卡
                item(key = "nekohub_bento") {
                    Box(Modifier.guideHighlight(GuidePage.NEKOHUB, shape = AppShapes.BentoCard)) {
                        QuickFeatureBentoCard(
                            title = "NekoHub",
                            subtitle = "学习资料共享平台",
                            badgeText = "校园社区",
                            icon = Icons.Outlined.Pets,
                            iconRes = R.drawable.ic_nekohub,
                            iconShape = AppShapes.Clover,
                            iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            sharedOrigin = SecondarySharedOrigin.DASHBOARD_NEKOHUB,
                            onClick = {
                                onNavigate(NekoHubRoute, SecondarySharedOrigin.DASHBOARD_NEKOHUB)
                            }
                        )
                    }
                }

                // 10. 最新教务通知轻卡（有缓存时展示）
                if (latestNotice != null) {
                    item(key = "notice_bento") {
                        LatestNoticeBentoCard(
                            notice = latestNotice,
                            totalCount = notices.size,
                            onClick = { activeNotice = latestNotice }
                        )
                    }
                }
            }
        }

        if (isWinterSnowActive) {
            DashboardTopSnowfallOverlay(
                isDark = isDark,
                scrollFade = snowScrollFade,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .height(topInset + 230.dp)
            )
        }

        // 通知详情 FloatingBottomSheet
        val selectedNotice = activeNotice
        if (selectedNotice != null) {
            val sheetState = rememberFloatingBottomSheetState()
            FloatingBottomSheet(
                onDismissRequest = { activeNotice = null },
                sheetState = sheetState,
                containerColor = defaultTonalCardColor()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp)
                        .padding(top = handleTopInset, bottom = 22.dp)
                ) {
                    MetricPill(
                        text = selectedNotice.date.ifBlank { "教务公告" },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        leadingIcon = Icons.Outlined.Campaign
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = selectedNotice.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = selectedNotice.content.ifBlank { "暂无正文内容" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 22.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun DashboardHeaderBar(
    greeting: String,
    activeFestival: com.glassous.betterhrbust.core.util.FestivalTheme? = null,
    isSyncing: Boolean,
    onSyncClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = if (activeFestival != null) Alignment.CenterVertically else Alignment.Bottom
    ) {
        if (activeFestival != null) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Image(
                    painter = androidx.compose.ui.res.painterResource(id = activeFestival.drawableRes),
                    contentDescription = activeFestival.title,
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier = Modifier
                        .width(76.dp)
                        .height(70.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeFestival.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = activeFestival.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = greeting,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "概览",
                    style = MaterialTheme.typography.displayMedium.copy(
                        letterSpacing = (-1.2).sp,
                        lineHeight = 52.sp
                    ),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        DashboardSyncButton(
            isSyncing = isSyncing,
            onSyncClick = onSyncClick,
            modifier = Modifier.padding(bottom = 4.dp)
        )
    }
}

@Composable
private fun DashboardSyncButton(
    isSyncing: Boolean,
    onSyncClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilledTonalIconButton(
        onClick = onSyncClick,
        enabled = !isSyncing,
        modifier = modifier.size(48.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = defaultTonalCardColor(),
            contentColor = MaterialTheme.colorScheme.onSurface
        )
    ) {
        if (isSyncing) {
            LoadingIndicator(modifier = Modifier.size(22.dp))
        } else {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "同步教务数据",
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun TodayCourseHeroCard(
    todayCourses: List<TimetableCell>,
    tomorrowCourses: List<TimetableCell>,
    isDataReady: Boolean,
    isVacation: Boolean,
    isSemesterFinished: Boolean,
    /** 本周课程已全部结束且下周仍有课（此时 [nextWeek] 为下一教学周） */
    isWeekFinished: Boolean,
    nextWeek: Int?,
    hasUpcomingExams: Boolean,
    isWinterHoliday: Boolean,
    springFestivalId: FestivalId? = null,
    isDark: Boolean,
    extraTopPadding: Dp = 0.dp,
    onOpenTimetable: () -> Unit
) {
    val cardPadding = PaddingValues(
        start = 20.dp,
        top = 20.dp + extraTopPadding,
        end = 20.dp,
        bottom = 20.dp
    )
    if (springFestivalId == FestivalId.CHUXI || springFestivalId == FestivalId.SPRING_FESTIVAL) {
        TonalSurfaceCard(
            shape = AppShapes.Hero,
            onClick = onOpenTimetable,
            contentPadding = cardPadding
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 64.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 104.dp)
                ) {
                    Text(
                        text = "假期快乐",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) Color(0xFFFDE68A) else Color(0xFF991B1B)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (springFestivalId == FestivalId.CHUXI) {
                            "辞旧迎新，除夕团圆平安"
                        } else {
                            "新春大吉，万事顺遂安康"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        return
    }
    if (!isDataReady) {
        TonalSurfaceCard(
            shape = AppShapes.Hero,
            onClick = onOpenTimetable,
            contentPadding = cardPadding
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OrganicIconBadge(
                    icon = Icons.Outlined.WbSunny,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary,
                    shape = AppShapes.Clover,
                    size = 48.dp,
                    iconSize = 24.dp
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = "正在加载今日课程…",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "正在读取本地课表与校历缓存",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        return
    }
    // 本周已结课时不再把「明日课程」前置：优先展示本周结课状态与下周课表入口
    val showWeekFinished = isWeekFinished && nextWeek != null && !isVacation && !isSemesterFinished
    val isTomorrowMode = todayCourses.isEmpty() && !isVacation && !isSemesterFinished &&
        !showWeekFinished && tomorrowCourses.isNotEmpty()
    val displayCourses = if (todayCourses.isNotEmpty()) todayCourses else if (isTomorrowMode) tomorrowCourses else emptyList()
    val isHolidayEgg = displayCourses.isEmpty() && (isVacation || isSemesterFinished) && !hasUpcomingExams

    if (displayCourses.isEmpty()) {
        TonalSurfaceCard(
            shape = AppShapes.Hero,
            onClick = onOpenTimetable,
            contentPadding = cardPadding
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isHolidayEgg) {
                        Image(
                            painter = androidx.compose.ui.res.painterResource(
                                id = if (isWinterHoliday) com.glassous.betterhrbust.R.drawable.holiday_winter
                                else com.glassous.betterhrbust.R.drawable.holiday_summer
                            ),
                            contentDescription = if (isWinterHoliday) "寒假快乐" else "暑假快乐",
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                            modifier = Modifier
                                .width(88.dp)
                                .height(70.dp)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                        )
                    } else {
                        OrganicIconBadge(
                            icon = Icons.Outlined.WbSunny,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.primary,
                            shape = AppShapes.Clover,
                            size = 48.dp,
                            iconSize = 24.dp
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = when {
                                isHolidayEgg || isVacation || isSemesterFinished -> "假期快乐"
                                showWeekFinished -> "本周课程已全部结束"
                                else -> "今日课程已全部结束"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = when {
                                isHolidayEgg -> if (isWinterHoliday) "去享受寒假吧" else "去享受暑假吧"
                                isVacation -> "当前不在教学周内，好好休息"
                                isSemesterFinished -> "本学期课程已全部结束，祝你假期快乐！"
                                showWeekFinished -> "点此浏览第 $nextWeek 周课表"
                                else -> "放松一下，或提前浏览本周课表"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                MetricPill(
                    text = if (showWeekFinished) "看下周" else "看课表",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.primary
                )
            }
        }
        return
    }

    val nextCourse = displayCourses.first()
    val upcomingRest = displayCourses.drop(1)
    val courseKey = CourseColorPalette.keyOf(
        nextCourse.courseName,
        nextCourse.courseSeq,
        nextCourse.courseId,
        nextCourse.id
    )
    val colors = CourseColorPalette.cardColors(courseKey, dark = isDark)

    BentoAccentCard(
        containerColor = colors.container,
        contentColor = colors.content,
        shape = AppShapes.Hero,
        decorShape = AppShapes.SoftBurst,
        decorColor = colors.accent.copy(alpha = if (isDark) 0.16f else 0.14f),
        decorSize = 128.dp,
        decorOffsetX = 32.dp,
        decorOffsetY = (-26).dp,
        contentPadding = cardPadding,
        onClick = onOpenTimetable
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 顶栏：状态指示 + 时间段 + 今日剩余节数
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(colors.accent)
                    )
                    Text(
                        text = if (isTomorrowMode) "明日第一节" else "下一节",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.content
                    )
                    MetricPill(
                        text = nextCourse.customTimeText.ifBlank { nextCourse.sectionLabel },
                        containerColor = colors.content.copy(alpha = 0.10f),
                        contentColor = colors.content,
                        leadingIcon = Icons.Outlined.Schedule
                    )
                }

                MetricPill(
                    text = if (isTomorrowMode) "明日 ${displayCourses.size} 节" else "${displayCourses.size} 节待上",
                    containerColor = colors.accent.copy(alpha = if (isDark) 0.28f else 0.20f),
                    contentColor = colors.content
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 课程大标题与特殊徽标
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = nextCourse.courseName,
                    style = MaterialTheme.typography.headlineSmall.copy(letterSpacing = (-0.4).sp),
                    fontWeight = FontWeight.Bold,
                    color = colors.content,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (nextCourse.isExam) {
                    MetricPill(
                        text = "考试",
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                } else if (nextCourse.isCustomCourse) {
                    MetricPill(
                        text = if (nextCourse.customCategory == "lab") "实验" else "自定",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                } else if (nextCourse.isRescheduled) {
                    MetricPill(
                        text = "调课",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 地点与教师
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Place,
                        contentDescription = null,
                        tint = colors.content.copy(alpha = 0.78f),
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = nextCourse.location.ifBlank { "地点待定" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.content.copy(alpha = 0.88f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (nextCourse.teacher.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Person,
                            contentDescription = null,
                            tint = colors.content.copy(alpha = 0.78f),
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = nextCourse.teacher,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.content.copy(alpha = 0.82f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 若今日还有后续课程，底部内嵌紧凑预告条
            if (upcomingRest.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = colors.content.copy(alpha = 0.12f))
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    upcomingRest.take(2).forEach { later ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = later.customTimeText.ifBlank { later.sectionLabel },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.content.copy(alpha = 0.72f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = later.courseName,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.content.copy(alpha = 0.92f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (later.location.isNotBlank()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = later.location,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.content.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (upcomingRest.size > 2) {
                        Text(
                            text = "还有 ${upcomingRest.size - 2} 节课程 · 点击查看完整课表",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.content.copy(alpha = 0.68f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GpaBentoCard(
    stats: ScoreStats?,
    onClick: () -> Unit
) {
    val gpa = stats?.gpa
    val progress = ((gpa ?: 0.0) / 5.0).toFloat().coerceIn(0f, 1f)

    BentoAccentCard(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        decorShape = AppShapes.CookieBadge,
        decorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
        decorSize = 96.dp,
        decorAlignment = Alignment.BottomEnd,
        decorOffsetX = 24.dp,
        decorOffsetY = 24.dp,
        onClick = onClick
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "总 GPA",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
                GpaCalculationHelp(
                    iconOnly = true,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = gpa?.let { String.format("%.2f", it) } ?: "--",
                    style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-1.2).sp),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "/ 5.0",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            LinearWavyProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
            )

            Spacer(modifier = Modifier.height(14.dp))

            MetricPill(
                text = "均分 ${stats?.weightedAvg?.let { String.format("%.1f", it) } ?: "--"}",
                containerColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.10f),
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = AppShapes.BentoTag
            )
        }
    }
}

@Composable
private fun SemesterWeekBentoCard(
    activeWeek: Int?,
    totalWeeks: Int,
    onClick: () -> Unit
) {
    val progress = if (activeWeek != null) {
        (activeWeek.toFloat() / totalWeeks.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    BentoAccentCard(
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        decorShape = AppShapes.SoftBurst,
        decorColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
        decorSize = 86.dp,
        decorAlignment = Alignment.TopEnd,
        decorOffsetX = 22.dp,
        decorOffsetY = (-18).dp,
        onClick = onClick
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "学期进度",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = if (activeWeek != null) "第 $activeWeek 周" else "假期中",
                style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = (-0.6).sp),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = if (activeWeek != null) {
                    "共 $totalWeeks 教学周 · ${(progress * 100).toInt()}%"
                } else {
                    "本学期共 $totalWeeks 教学周"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.74f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(10.dp))

            LinearWavyProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.secondary,
                trackColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f)
            )
        }
    }
}

@Composable
private fun ExamCountdownBentoCard(
    upcomingExam: ExamItem?,
    onClick: () -> Unit
) {
    if (upcomingExam == null) {
        TonalSurfaceCard(onClick = onClick) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OrganicIconBadge(
                    icon = Icons.Outlined.EventAvailable,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    shape = AppShapes.Clover,
                    size = 38.dp,
                    iconSize = 18.dp
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "考试日程",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "近期暂无待考科目",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val days = upcomingExam.countdownDays ?: 0
    val isUrgent = days <= 3
    val container = if (isUrgent) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val content = if (isUrgent) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }

    BentoAccentCard(
        containerColor = container,
        contentColor = content,
        decorShape = AppShapes.Clover,
        decorColor = content.copy(alpha = 0.09f),
        decorSize = 84.dp,
        decorAlignment = Alignment.BottomEnd,
        decorOffsetX = 20.dp,
        decorOffsetY = 20.dp,
        onClick = onClick
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "近期考试",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = content.copy(alpha = 0.85f)
                )
                if (isUrgent) {
                    MetricPill(
                        text = "临近",
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = if (days == 0) "今天" else "$days",
                    style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-1).sp),
                    fontWeight = FontWeight.Bold,
                    color = content,
                    maxLines = 1
                )
                if (days > 0) {
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "天后",
                        style = MaterialTheme.typography.labelMedium,
                        color = content.copy(alpha = 0.75f),
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = upcomingExam.courseName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = content,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = upcomingExam.location.ifBlank { upcomingExam.time },
                style = MaterialTheme.typography.labelSmall,
                color = content.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CreditsProgressBentoCard(
    creditsProgress: CreditsProgress?,
    stats: ScoreStats?,
    sharedOrigin: SecondarySharedOrigin? = null,
    onClick: () -> Unit
) {
    val earned = creditsProgress?.earnedTotal ?: stats?.earnedCredits
    val required = creditsProgress?.requiredTotal
    val percent = creditsProgress?.completionPercent

    val cardContent: @Composable (Modifier) -> Unit = { titleModifier ->
        TonalSurfaceCard(onClick = onClick) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OrganicIconBadge(
                    icon = Icons.Outlined.BookmarkBorder,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary,
                    shape = AppShapes.Arch,
                    size = 38.dp,
                    iconSize = 18.dp
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "培养方案学分",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = titleModifier
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = earned?.let { trimNumber(it) } ?: "--",
                    style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = (-0.6).sp),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                if (required != null && required > 0.0) {
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "/ ${trimNumber(required)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }

            if (percent != null) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearWavyProgressIndicator(
                    progress = { (percent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "已完成 $percent%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (sharedOrigin != null) {
        SharedCardOriginContainer(origin = sharedOrigin, shape = AppShapes.BentoCard) { titleModifier ->
            cardContent(titleModifier)
        }
    } else {
        cardContent(Modifier)
    }
}

@Composable
private fun QuickFeatureBentoCard(
    title: String,
    subtitle: String,
    badgeText: String = "",
    icon: ImageVector,
    iconRes: Int? = null,
    iconShape: androidx.compose.ui.graphics.Shape,
    iconContainerColor: Color,
    iconContentColor: Color,
    sharedOrigin: SecondarySharedOrigin? = null,
    onClick: () -> Unit
) {
    val cardContent: @Composable (Modifier) -> Unit = { titleModifier ->
        val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
        TonalSurfaceCard(
            onClick = onClick,
            contentPadding = PaddingValues(horizontal = if (largeText) 10.dp else 18.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (iconRes != null) {
                    Surface(
                        shape = iconShape,
                        color = iconContainerColor,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Image(
                                painter = painterResource(id = iconRes),
                                contentDescription = title,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                } else {
                    OrganicIconBadge(
                        icon = icon,
                        containerColor = iconContainerColor,
                        contentColor = iconContentColor,
                        shape = iconShape,
                        size = 40.dp,
                        iconSize = 20.dp
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = titleModifier
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (badgeText.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                MetricPill(
                    text = badgeText,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    shape = AppShapes.BentoTag
                )
            }
        }
    }

    if (sharedOrigin != null) {
        SharedCardOriginContainer(origin = sharedOrigin, shape = AppShapes.BentoCard) { titleModifier ->
            cardContent(titleModifier)
        }
    } else {
        cardContent(Modifier)
    }
}

@Composable
private fun CompactToolsBentoCard(
    items: List<CompactToolItem>,
    onNavigate: (Any, SecondarySharedOrigin?) -> Unit
) {
    val tileColors = listOf(
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer,
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer,
        MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.primary
    )

    TonalSurfaceCard(contentPadding = PaddingValues(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items.chunked(2).forEachIndexed { rowIdx, rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEachIndexed { colIdx, tool ->
                        val colorIdx = (rowIdx * 2 + colIdx) % tileColors.size
                        val (bg, fg) = tileColors[colorIdx]
                        val tileContent: @Composable (Modifier) -> Unit = { titleModifier ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(AppShapes.InnerCard)
                                    .pressClickable(pressedScale = 0.94f) {
                                        onNavigate(tool.route, tool.sharedOrigin)
                                    },
                                shape = AppShapes.InnerCard,
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 16.dp, horizontal = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(AppShapes.IconTile)
                                            .background(bg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = tool.icon,
                                            contentDescription = tool.title,
                                            tint = fg,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = tool.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = titleModifier
                                    )
                                }
                            }
                        }

                        val tileOrigin = tool.sharedOrigin
                        if (tileOrigin != null) {
                            SharedCardOriginContainer(
                                origin = tileOrigin,
                                shape = AppShapes.InnerCard,
                                modifier = Modifier.weight(1f)
                            ) { titleModifier ->
                                tileContent(titleModifier)
                            }
                        } else {
                            Box(modifier = Modifier.weight(1f)) {
                                tileContent(Modifier)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LatestNoticeBentoCard(
    notice: NoticeItem,
    totalCount: Int,
    onClick: () -> Unit
) {
    TonalSurfaceCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MetricPill(
                text = "教务通知",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                leadingIcon = Icons.Outlined.Campaign
            )
            if (totalCount > 1) {
                Text(
                    text = "$totalCount 条",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = notice.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 20.sp
        )
        if (notice.date.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = notice.date,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun trimNumber(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format("%.1f", value)

private fun dashboardCourses(
    cells: List<TimetableCell>,
    week: Int,
    day: Int,
    now: LocalTime? = null
): List<TimetableCell> = cells.filter { cell ->
    cell.day == day && !cell.isMovedOut && !cell.isCancelled &&
        AcademicParsers.isCourseActiveInWeek(cell.weeks, week) &&
        (now == null || !CourseSchedule.hasEnded(cell, now))
}.sortedBy { cell ->
    TimetableOverrides.effectiveTimeRangeOf(cell)?.first
        ?: LocalTime.of(cell.sectionIndex.coerceIn(1, 23), 0)
}
