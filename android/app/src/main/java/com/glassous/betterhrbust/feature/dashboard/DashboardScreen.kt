package com.glassous.betterhrbust.feature.dashboard

import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.core.ui.components.tabletEntrance
import com.glassous.betterhrbust.core.datastore.Landscape
import androidx.compose.ui.MotionDurationScale
import com.glassous.betterhrbust.feature.onboarding.GuidePage
import com.glassous.betterhrbust.feature.onboarding.LocalGuidePage
import com.glassous.betterhrbust.feature.onboarding.guideHighlight
import kotlin.coroutines.coroutineContext
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import androidx.activity.compose.BackHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.R
import com.glassous.betterhrbust.core.model.CurriculumPlanResult
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.NoticeItem
import com.glassous.betterhrbust.core.model.ScoreResult
import com.glassous.betterhrbust.core.model.ScoreStats
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.model.TimetableResult
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.betterhrbust.core.ui.components.BentoAccentCard
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.dialog.LocalLiquidGlassDialogDismiss
import com.glassous.betterhrbust.core.ui.components.GpaCalculationHelp
import com.glassous.betterhrbust.core.ui.components.MetricPill
import com.glassous.betterhrbust.core.ui.components.OrganicIconBadge
import com.glassous.betterhrbust.core.ui.components.AppSharedOrigin
import com.glassous.glescompose.navigation.SecondarySharedOrigin
import com.glassous.glescompose.navigation.SharedCardOriginContainer
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.CourseColorPalette
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.glassous.glescompose.motion.pressClickable
import com.glassous.betterhrbust.core.util.FestivalThemes
import com.glassous.betterhrbust.core.util.DebugWinterSnowMock
import com.glassous.glescompose.glass.LocalLiquidGlassEnabled
import com.glassous.betterhrbust.core.util.curriculumCreditSummary
import com.glassous.betterhrbust.core.util.CurriculumCreditSummary
import com.glassous.betterhrbust.core.util.TimetableOverrides
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.feature.timetable.SectionMode
import com.glassous.betterhrbust.feature.exams.localizedStatusLabel
import com.glassous.betterhrbust.feature.exams.ExamAgendaItem
import com.glassous.betterhrbust.feature.exams.ExamAgendaPolicy
import com.glassous.betterhrbust.feature.exams.ExamPhase
import com.glassous.betterhrbust.feature.exams.ExamTiming
import com.glassous.betterhrbust.data.sync.AcademicSyncManager
import com.glassous.betterhrbust.navigation.ClassroomsRoute
import com.glassous.betterhrbust.navigation.CourseLibraryRoute
import com.glassous.betterhrbust.navigation.CoursesRoute
import com.glassous.betterhrbust.navigation.EvaluationRoute
import com.glassous.betterhrbust.navigation.ExamsRoute
import com.glassous.betterhrbust.navigation.CampusServicesRoute
import com.glassous.betterhrbust.navigation.NekoHubRoute
import com.glassous.betterhrbust.navigation.PortalNewsRoute
import com.glassous.betterhrbust.navigation.ProgramRoute
import com.glassous.betterhrbust.navigation.ResourcesRoute
import com.glassous.betterhrbust.navigation.ScoresRoute
import com.glassous.betterhrbust.navigation.TeachingProcessRoute
import com.glassous.betterhrbust.navigation.TimetableRoute
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId

internal val DashboardHorizontalPadding = 8.dp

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
    isSelected: Boolean = true,
    resetRequest: Int = 0,
    onCoverEditing: (Boolean) -> Unit = {},
    onCustomizingChange: (Boolean) -> Unit = {}
) {
    val app = remember { BetterHrbustApp.instance }
    val academicRepo = remember { app.academicRepository }
    val authRepo = remember { app.authRepository }
    val prefsManager = remember { app.preferencesManager }
    val syncManager = remember { app.syncManager }
    val coroutineScope = rememberCoroutineScope()
    val isDark = LocalDarkTheme.current

    val prefs by prefsManager.preferencesFlow.collectAsState(initial = prefsManager.latest)
    val isSyncing by syncManager.isSyncing.collectAsState()
    val examAccount = prefs?.studentId
    val examLoginAt = prefs?.lastLoginAt
    val academicYear = prefs?.year
    val academicTerm = prefs?.term
    var isRefreshing by remember(examAccount, examLoginAt) { mutableStateOf(false) }

    // A failed cache read for a different account/login must not leave the
    // previous student's grades, timetable or exam records in view.
    var timetable by remember(examAccount, examLoginAt, academicYear, academicTerm) { mutableStateOf<TimetableResult?>(null) }
    var scoreResult by remember(examAccount, examLoginAt) { mutableStateOf<ScoreResult?>(null) }
    var exams by remember(examAccount, examLoginAt) { mutableStateOf<List<ExamItem>>(emptyList()) }
    var examCacheLoaded by remember(examAccount, examLoginAt) { mutableStateOf(false) }
    var examCacheError by remember(examAccount, examLoginAt) { mutableStateOf(false) }
    var curriculumPlan by remember(examAccount, examLoginAt) { mutableStateOf<CurriculumPlanResult?>(null) }
    var notices by remember { mutableStateOf<List<NoticeItem>>(emptyList()) }
    var activeNotice by remember { mutableStateOf<NoticeItem?>(null) }
    var initialCacheLoaded by remember(examAccount, examLoginAt, academicYear, academicTerm) { mutableStateOf(false) }
    var cacheReload by remember(examAccount, examLoginAt, academicYear, academicTerm) { mutableIntStateOf(0) }
    val examSyncReport by syncManager.report.collectAsState()
    val currentExamReport = examSyncReport?.takeIf { it.loginAt == examLoginAt }
    val examRefreshFailed = examCacheError || currentExamReport?.failures?.containsKey(AcademicSyncManager.Item.EXAMS) == true
    val examSyncPending = currentExamReport?.let {
        it.running && (AcademicSyncManager.Item.EXAMS in it.pending || AcademicSyncManager.Item.EXAMS in it.successes)
    } == true

    LaunchedEffect(examAccount, examLoginAt, academicYear, academicTerm, prefs?.lastFullSyncDate, cacheReload) {
        val currentPrefs = prefs ?: return@LaunchedEffect
        try {
            if (currentPrefs.studentId.isNotEmpty()) {
                academicRepo.getTimetable(
                    currentPrefs.studentId, currentPrefs.year, currentPrefs.term, cacheOnly = true
                ).collect { res ->
                    when (res) {
                        is Resource.Success -> timetable = res.data
                        is Resource.Error -> timetable = null
                        else -> Unit
                    }
                }
                academicRepo.getScores(currentPrefs.studentId, cacheOnly = true).collect { res ->
                    if (res is Resource.Success) scoreResult = res.data
                }
                academicRepo.getExams(currentPrefs.studentId, cacheOnly = true).collect { res ->
                    when (res) {
                        is Resource.Success -> {
                            exams = res.data
                            examCacheLoaded = true
                            examCacheError = false
                        }
                        is Resource.Error -> examCacheError = true
                        else -> Unit
                    }
                }
                academicRepo.getCurriculumPlan(currentPrefs.studentId, cacheOnly = true).collect { res ->
                    if (res is Resource.Success) curriculumPlan = res.data
                }
            }
            academicRepo.getNotices(forceRefresh = false, cacheOnly = true).collect { res ->
                if (res is Resource.Success) notices = res.data
            }
        } catch (_: AccountSwitchedException) {
            // Effect and remembered data are scoped to this login.
        } finally {
            initialCacheLoaded = true
        }
    }

    val toastContext = androidx.compose.ui.platform.LocalContext.current
    fun refreshAll(fromPullDown: Boolean = false) {
        coroutineScope.launch {
            if (fromPullDown) isRefreshing = true
            try {
                val outcome = syncManager.syncAll(manual = true)
                if (outcome.expired) {
                    authRepo.markSessionExpired(true)
                } else {
                    cacheReload++
                    if (!outcome.success && !outcome.skipped && outcome.message.isNotBlank()) {
                        android.widget.Toast.makeText(
                            toastContext,
                            outcome.message,
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } finally {
                if (fromPullDown) isRefreshing = false
            }
        }
    }

    var wasSyncing by remember(examAccount, examLoginAt) { mutableStateOf(false) }
    LaunchedEffect(isSyncing, examAccount, examLoginAt) {
        if (wasSyncing && !isSyncing && !examAccount.isNullOrBlank()) cacheReload++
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
        curriculumCreditSummary(curriculumPlan, scoreResult)
    }

    val academicZone = remember { ZoneId.of("Asia/Shanghai") }
    val academicLifecycle = LocalLifecycleOwner.current.lifecycle
    val clock by produceState(
        initialValue = LocalDateTime.now(academicZone),
        key1 = isSelected,
        key2 = academicLifecycle
    ) {
        if (isSelected) academicLifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                value = LocalDateTime.now(academicZone)
                delay(30_000L)
            }
        }
    }
    val today = clock.toLocalDate()
    val todayDayOfWeek = remember(today) { today.dayOfWeek.value }
    val totalTeachingWeeks = (prefs?.semesterTeachingWeeks ?: 20).coerceAtLeast(1)
    val activeTeachingWeek = prefs?.teachingWeekOn(today)

    val studentId = prefs?.studentId.orEmpty()
    val timetableOverrides = key(studentId, examLoginAt) {
        remember(studentId) { academicRepo.observeTimetableOverrides(studentId) }
            .collectAsState(initial = TimetableOverridesPayload()).value
    }

    val debugMockMode = com.glassous.betterhrbust.core.util.DebugScheduleMock.mode
    val isScheduleDataReady = (prefs != null && timetable != null) ||
        debugMockMode != com.glassous.betterhrbust.core.util.DebugScheduleMode.NONE
    val semesterScope = prefs?.currentSemesterScope()
    val examAgenda = remember(exams, clock) {
        ExamAgendaPolicy.present(exams, clock) { raw ->
            AcademicParsers.parseExamDateTime(raw)?.let { ExamTiming(it.date, it.start, it.end) }
        }
    }
    val currentExams = remember(examAgenda) {
        examAgenda.map { it.exam.copy(countdownDays = it.countdownDays, isUpcoming = !it.finished) }
    }
    val weekCells = remember(timetable, timetableOverrides, currentExams, activeTeachingWeek, prefs, semesterScope) {
        val week = activeTeachingWeek ?: return@remember emptyList<TimetableCell>()
        TimetableOverrides.buildEffectiveTimetableCells(
            timetable?.cells.orEmpty(), week, SectionMode.COMBINE, timetableOverrides, currentExams,
            prefs?.let { it::teachingWeekOn }, semesterScope
        )
    }
    val scheduleAdvance = remember(prefs, timetable, timetableOverrides, currentExams, activeTeachingWeek, totalTeachingWeeks, today, clock, debugMockMode, semesterScope) {
        com.glassous.betterhrbust.core.util.ScheduleAdvance.resolve(
            rawCells = timetable?.cells.orEmpty(),
            overrides = timetableOverrides,
            exams = currentExams,
            currentWeek = activeTeachingWeek,
            semesterTeachingWeeks = totalTeachingWeeks,
            today = today,
            now = clock.toLocalTime(),
            weekForDate = { d -> prefs?.teachingWeekOn(d) },
            currentWeekCells = weekCells,
            semesterScope = semesterScope
        )
    }

    val upcomingPlan = remember(
        prefs, timetable, timetableOverrides, currentExams, activeTeachingWeek,
        totalTeachingWeeks, today, clock, scheduleAdvance, weekCells, debugMockMode, semesterScope
    ) {
        DashboardUpcomingResolver.resolve(
            rawCells = timetable?.cells.orEmpty(),
            overrides = timetableOverrides,
            exams = currentExams,
            currentWeek = activeTeachingWeek,
            semesterTeachingWeeks = totalTeachingWeeks,
            today = today,
            now = clock.toLocalTime(),
            weekForDate = { d -> prefs?.teachingWeekOn(d) },
            advance = scheduleAdvance,
            currentWeekCells = weekCells,
            debugMockMode = debugMockMode,
            semesterScope = semesterScope
        )
    }

    val openTimetableFromHero: () -> Unit = {
        val plan = upcomingPlan
        if (plan != null && !plan.isToday) {
            onOpenTimetableWeek(plan.targetWeek, plan.targetDay)
        } else {
            onNavigate(TimetableRoute, null)
        }
    }

    val upcomingExam = remember(examAgenda, semesterScope) {
        ExamAgendaPolicy.dashboardFocus(examAgenda) { date -> semesterScope?.containsDate(date) ?: true }
    }
    val examEmptyLabel = ExamAgendaPolicy.dashboardEmptyLabel(
        accountPresent = !examAccount.isNullOrBlank(),
        cacheLoaded = examCacheLoaded,
        refreshFailed = examRefreshFailed,
        syncPending = examSyncPending
    )
    val latestNotice = remember(notices) { notices.firstOrNull() }

    val observation = rememberHarbinObservation(prefs?.landscape != Landscape.CUSTOM && isSelected && LocalLiquidGlassEnabled.current).value
    val visualTime = observation.localTime
    val english = isEnglish()
    val greeting = remember(visualTime.hour, english) {
        if (english) {
            when (visualTime.hour) {
                in 5..11 -> "Good morning"
                in 12..17 -> "Good afternoon"
                else -> "Good evening"
            }
        } else {
            when (visualTime.hour) {
                in 5..8 -> "早上好"
                in 9..11 -> "上午好"
                in 12..13 -> "中午好"
                in 14..17 -> "下午好"
                else -> "晚上好"
            }
        }
    }

    val compactTools = remember(english) {
        listOf(
            CompactToolItem(if (english) "Courses" else "课程名录", Icons.Outlined.MenuBook, CoursesRoute, AppSharedOrigin.DASHBOARD_COURSES),
            CompactToolItem(if (english) "Evaluate" else "教学评价", Icons.Outlined.RateReview, EvaluationRoute, AppSharedOrigin.DASHBOARD_EVALUATION),
            CompactToolItem(if (english) "Files" else "资料查找", Icons.Outlined.FolderOpen, ResourcesRoute, AppSharedOrigin.DASHBOARD_RESOURCES),
            CompactToolItem(
                if (english) "Library" else "课程库",
                Icons.Outlined.Search,
                CourseLibraryRoute,
                AppSharedOrigin.DASHBOARD_COURSE_LIBRARY
            )
        )
    }

    val config = LocalConfiguration.current
    val screenWidthDp = config.screenWidthDp
    val screenHeightDp = config.screenHeightDp
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val isTabletLayout = screenWidthDp >= 600
    val minHeaderExtraDp = remember(screenHeightDp, isTabletLayout) {
        DashboardHeaderHeightDefaults.minExtraDpForScreen(screenHeightDp, isTabletLayout)
    }
    val maxHeaderExtraDp = remember(screenHeightDp) {
        DashboardHeaderHeightDefaults.maxExtraDpForScreen(screenHeightDp)
    }
    val persistedCardOrder = remember(prefs?.dashboardCardOrder) {
        DashboardCardId.parseOrder(prefs?.dashboardCardOrder)
    }
    val persistedHiddenItems = remember(prefs?.dashboardHiddenItems) {
        DashboardHiddenItems.parse(prefs?.dashboardHiddenItems)
    }
    val persistedHeaderExtraDp = remember(prefs?.dashboardHeaderExtraHeightDp, minHeaderExtraDp, maxHeaderExtraDp) {
        DashboardHeaderHeightDefaults.clamp(
            prefs?.dashboardHeaderExtraHeightDp ?: 0f,
            minHeaderExtraDp,
            maxHeaderExtraDp
        )
    }

    // 确认保存时的乐观提交态：在 DataStore 异步回写发射前保持新顺序、隐藏项与新高度，避免先弹回旧值再弹向新值
    var committedCardOrder by remember { mutableStateOf<List<DashboardCardId>?>(null) }
    var committedHiddenItems by remember { mutableStateOf<Set<String>?>(null) }
    var committedHeaderExtraDp by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(persistedCardOrder) {
        if (committedCardOrder != null && persistedCardOrder == committedCardOrder) {
            committedCardOrder = null
        }
    }
    LaunchedEffect(persistedHiddenItems) {
        if (committedHiddenItems != null && persistedHiddenItems == committedHiddenItems) {
            committedHiddenItems = null
        }
    }
    LaunchedEffect(persistedHeaderExtraDp) {
        val committed = committedHeaderExtraDp
        if (committed != null && DashboardHeaderHeightDefaults.roughlyEqual(persistedHeaderExtraDp, committed)) {
            committedHeaderExtraDp = null
        }
    }

    val savedCardOrder = committedCardOrder ?: persistedCardOrder
    val savedHiddenItems = committedHiddenItems ?: persistedHiddenItems
    val savedHeaderExtraDp = committedHeaderExtraDp ?: persistedHeaderExtraDp
    val latestSavedCardOrder by rememberUpdatedState(savedCardOrder)
    val latestSavedHiddenItems by rememberUpdatedState(savedHiddenItems)
    val latestSavedHeaderExtraDp by rememberUpdatedState(savedHeaderExtraDp)
    val latestMinHeaderExtraDp by rememberUpdatedState(minHeaderExtraDp)
    val latestMaxHeaderExtraDp by rememberUpdatedState(maxHeaderExtraDp)

    var isCustomizing by remember { mutableStateOf(false) }
    var animateCancelReturn by remember { mutableStateOf(false) }
    var showExitCustomizeDialog by remember { mutableStateOf(false) }
    var draftCardOrder by remember { mutableStateOf(savedCardOrder) }
    var draftHiddenItems by remember { mutableStateOf(savedHiddenItems) }
    var removingCardKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var draftHeaderExtraDp by remember { mutableFloatStateOf(savedHeaderExtraDp) }
    var rawHeaderDragExtraDp by remember { mutableFloatStateOf(savedHeaderExtraDp) }
    var isHeaderResizing by remember { mutableStateOf(false) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var gridOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var gridWidthPx by remember { mutableIntStateOf(0) }
    var libraryPeekHeightPx by remember { mutableFloatStateOf(0f) }
    val slotPositionsInRoot = remember { mutableMapOf<String, Offset>() }

    LaunchedEffect(animateCancelReturn) {
        if (animateCancelReturn) {
            delay(450L)
            animateCancelReturn = false
        }
    }

    var coverPreviewExtraDp by remember { mutableFloatStateOf(savedHeaderExtraDp) }
    var coverMaxExtraDp by remember { mutableFloatStateOf(maxHeaderExtraDp) }
    var isCoverResizing by remember { mutableStateOf(false) }
    var showThemes by remember { mutableStateOf(false) }

    val largeText = density.fontScale > 1.2f
    val minCard = if (largeText) 320.dp else 264.dp
    val gridCells = remember(isTabletLayout, largeText) {
        if (isTabletLayout) {
            StaggeredGridCells.Adaptive(minSize = minCard)
        } else {
            StaggeredGridCells.Fixed(if (largeText) 1 else 2)
        }
    }
    val gridWidthDp = if (gridWidthPx > 0) with(density) { gridWidthPx.toDp() } else screenWidthDp.dp
    val dashboardCardWidthDp = remember(gridWidthDp, isTabletLayout, largeText) {
        val innerWidth = (gridWidthDp - DashboardHorizontalPadding * 2).coerceAtLeast(180.dp)
        val cols = if (isTabletLayout) {
            ((innerWidth + 12.dp) / (minCard + 12.dp)).toInt().coerceAtLeast(1)
        } else if (largeText) 1 else 2
        ((innerWidth - 12.dp * (cols - 1)) / cols).coerceAtLeast(140.dp)
    }

    val activeFestival = FestivalThemes.resolve(visualTime.toLocalDate())
    val activeVacation = if (activeFestival == null && isScheduleDataReady &&
        (activeTeachingWeek == null || scheduleAdvance.semesterCoursesFinished) &&
        !scheduleAdvance.hasUpcomingExams
    ) {
        if (scheduleAdvance.isWinterHoliday) VacationTheme.WINTER else VacationTheme.SUMMER
    } else {
        null
    }
    val scene = sceneFor(
        visualTime, activeFestival?.id, DebugWinterSnowMock.mode,
        isDark, LocalLiquidGlassEnabled.current, observation.sky,
        vacation = activeVacation,
        landscape = prefs?.landscape ?: Landscape.AUTO
    )
    val gridState = rememberLazyStaggeredGridState()
    LaunchedEffect(resetRequest) {
        if (resetRequest > 0) gridState.scrollToItem(0)
    }
    val activeCardOrder = if (isCustomizing) draftCardOrder else savedCardOrder
    val activeHiddenItems = if (isCustomizing) draftHiddenItems else savedHiddenItems
    val showHeaderGreeting = DashboardHiddenItems.isHeaderGreetingVisible(activeHiddenItems)
    val showHeaderCourses = DashboardHiddenItems.isHeaderCoursesVisible(activeHiddenItems)
    val guideNekoHub = LocalGuidePage.current == GuidePage.NEKOHUB
    val revealNekoHub = guideNekoHub && !isCustomizing
    val visibleCards = remember(activeCardOrder, activeHiddenItems, latestNotice != null, revealNekoHub) {
        DashboardCardId.visibleOrder(activeCardOrder, activeHiddenItems, latestNotice != null, revealNekoHub)
    }
    LaunchedEffect(revealNekoHub, visibleCards) {
        if (revealNekoHub) {
            val nekoHubIndex = DashboardCardId.nekoHubGridIndex(visibleCards) ?: return@LaunchedEffect
            if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
                gridState.scrollToItem(nekoHubIndex)
            } else {
                gridState.animateScrollToItem(nekoHubIndex)
            }
        }
    }
    val controls = remember { CoverControls() }
    val store = remember { DashboardCoverStore(app, prefsManager) }
    val backdrop = rememberLayerBackdrop()
    LoadCoverPhoto(prefs, store, controls)
    val pending = controls.pending
    val frame = controls.frame
    val hasFrame = frame.width > 0 && frame.height > 0
    val editor = remember(pending, hasFrame) {
        if (pending != null && hasFrame) CoverEditor(pending, frame) else null
    }
    LaunchedEffect(editor, frame) {
        if (editor != null && frame.width > 0 && frame.height > 0) {
            editor.updateFrame(frame)
        }
    }
    // 非封面预览态时始终保持 coverPreviewExtraDp 与已保存高度同步，
    // 确保进入封面预览首帧即保持当前高度，绝不先回落到 0 再跳回。
    LaunchedEffect(savedHeaderExtraDp, editor == null) {
        if (editor == null) {
            coverPreviewExtraDp = savedHeaderExtraDp
            isCoverResizing = false
        }
    }
    LaunchedEffect(editor != null, showThemes, isSelected) {
        if (editor != null || !isSelected) showThemes = false
        onCoverEditing((editor != null || showThemes) && isSelected)
    }
    LaunchedEffect(editor != null, isSelected) {
        if (editor != null && isSelected) {
            if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
                gridState.scrollToItem(0)
            } else {
                gridState.animateScrollToItem(0)
            }
        }
        if (!isSelected) {
            controls.draftGeneration++
            store.discardPending(controls.pending)
            controls.pending = null
        }
    }

    val reorderState = rememberDashboardReorderState(
        gridState = gridState,
        getBottomInsetPx = { libraryPeekHeightPx },
        onMove = { fromKey, toKey ->
            draftCardOrder = DashboardCardId.moveByKey(draftCardOrder, fromKey, toKey)
        }
    )

    val libraryDragState = rememberDashboardLibraryDragState(
        gridState = gridState,
        getGridOriginInRoot = { gridOriginInRoot },
        getCancelZoneTopYInRoot = {
            controls.root.y + rootSize.height - libraryPeekHeightPx - with(density) { 8.dp.toPx() }
        },
        getSlotPosInRoot = { key -> slotPositionsInRoot[key] },
        getVisibleCardsWithout = { cardId ->
            draftCardOrder.filter {
                it != cardId && it.key !in draftHiddenItems && (it != DashboardCardId.NOTICE || latestNotice != null)
            }
        },
        onInsertCardPreview = { cardId, targetVisibleIdx ->
            val without = draftCardOrder.filter {
                it != cardId && it.key !in draftHiddenItems && (it != DashboardCardId.NOTICE || latestNotice != null)
            }
            draftCardOrder = DashboardCardId.moveToVisibleIndex(draftCardOrder, cardId, without, targetVisibleIdx)
            draftHiddenItems = draftHiddenItems - cardId.key
        },
        onRemoveCardPreview = { cardId ->
            draftHiddenItems = draftHiddenItems + cardId.key
        },
        onMoveCard = { fromKey, toKey ->
            draftCardOrder = DashboardCardId.moveByKey(draftCardOrder, fromKey, toKey)
        },
        onRestoreHeader = { headerId ->
            draftHiddenItems = draftHiddenItems - headerId.key
        }
    )

    val removedLibraryItems = remember(draftHiddenItems) {
        DashboardHiddenItems.removedLibraryItems(draftHiddenItems)
    }
    val libraryDisplayItems = remember(removedLibraryItems, libraryDragState.draggingItem) {
        val dragging = libraryDragState.draggingItem
        if (dragging != null && removedLibraryItems.none { it.key == dragging.key }) {
            removedLibraryItems + dragging
        } else {
            removedLibraryItems
        }
    }
    val showLibrarySheet = isCustomizing && editor == null && !showThemes && libraryDisplayItems.isNotEmpty()

    fun removeCardWithAnimation(cardId: DashboardCardId) {
        if (cardId.key in removingCardKeys || cardId.key in draftHiddenItems) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        removingCardKeys = removingCardKeys + cardId.key
        coroutineScope.launch {
            delay(175L)
            if (isCustomizing) {
                draftHiddenItems = draftHiddenItems + cardId.key
            }
            removingCardKeys = removingCardKeys - cardId.key
        }
    }

    fun removeHeaderItem(headerId: DashboardHeaderItemId) {
        if (headerId.key in draftHiddenItems) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        draftHiddenItems = draftHiddenItems + headerId.key
    }

    fun restoreLibraryItemByTap(item: DashboardLibraryItem) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        when (item) {
            is DashboardLibraryItem.Card -> {
                draftHiddenItems = draftHiddenItems - item.cardId.key
                draftCardOrder = DashboardCardId.moveToEnd(draftCardOrder, item.cardId)
            }
            is DashboardLibraryItem.Header -> {
                draftHiddenItems = draftHiddenItems - item.headerId.key
            }
        }
    }

    // 非自定义态时同步草稿值，避免长按卡片等路径触发时读到旧值
    LaunchedEffect(savedHeaderExtraDp, savedHiddenItems, isCustomizing) {
        if (!isCustomizing) {
            draftHeaderExtraDp = savedHeaderExtraDp
            rawHeaderDragExtraDp = savedHeaderExtraDp
            draftHiddenItems = savedHiddenItems
            removingCardKeys = emptySet()
        }
    }

    val enterCustomizeMode: () -> Unit = remember {
        {
            draftCardOrder = latestSavedCardOrder
            draftHiddenItems = latestSavedHiddenItems
            removingCardKeys = emptySet()
            draftHeaderExtraDp = latestSavedHeaderExtraDp
            rawHeaderDragExtraDp = latestSavedHeaderExtraDp
            isHeaderResizing = false
            isCustomizing = true
        }
    }

    fun resetCustomizeToDefaults() {
        reorderState.cancelAll()
        libraryDragState.cancelAll()
        removingCardKeys = emptySet()
        isHeaderResizing = false
        draftCardOrder = DashboardCardId.DefaultOrder
        draftHiddenItems = emptySet()
        draftHeaderExtraDp = DashboardHeaderHeightDefaults.DefaultExtraDp
        rawHeaderDragExtraDp = DashboardHeaderHeightDefaults.DefaultExtraDp
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun cancelCustomizeMode() {
        val layoutChanged = draftCardOrder != latestSavedCardOrder || draftHiddenItems != latestSavedHiddenItems
        reorderState.cancelAll()
        libraryDragState.cancelAll()
        removingCardKeys = emptySet()
        isHeaderResizing = false
        showExitCustomizeDialog = false
        if (layoutChanged) animateCancelReturn = true
        isCustomizing = false
    }

    fun confirmCustomizeMode() {
        reorderState.cancelAll()
        libraryDragState.cancelAll()
        removingCardKeys = emptySet()
        isHeaderResizing = false
        showExitCustomizeDialog = false
        val finalOrderList = draftCardOrder
        val finalHiddenSet = draftHiddenItems
        val finalOrder = DashboardCardId.serializeOrder(finalOrderList)
        val finalHidden = DashboardHiddenItems.serialize(finalHiddenSet)
        val finalExtra = DashboardHeaderHeightDefaults.clamp(
            draftHeaderExtraDp,
            latestMinHeaderExtraDp,
            latestMaxHeaderExtraDp
        )
        // 先同步写入乐观提交态，再退出自定义模式，彻底消除等待 DataStore 回写期间的弹跳
        committedCardOrder = finalOrderList
        committedHiddenItems = finalHiddenSet
        committedHeaderExtraDp = finalExtra
        animateCancelReturn = false
        isCustomizing = false
        coroutineScope.launch {
            prefsManager.saveDashboardCustomization(finalOrder, finalExtra, finalHidden)
        }
    }

    LaunchedEffect(isCustomizing, isSelected) {
        onCustomizingChange(isCustomizing && isSelected)
        if (!isSelected && isCustomizing) {
            cancelCustomizeMode()
        }
    }

    BackHandler(enabled = isCustomizing && isSelected && editor == null && !showExitCustomizeDialog) {
        showExitCustomizeDialog = true
    }

    val targetExtraHeightDp = when {
        editor != null -> coverPreviewExtraDp
        isCustomizing -> draftHeaderExtraDp
        else -> savedHeaderExtraDp
    }
    val settledExtraHeightDp by animateDpAsState(
        targetValue = targetExtraHeightDp.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 400f),
        label = "dashboardHeaderExtraHeight"
    )
    val effectiveExtraHeightDp = when {
        // 封面预览拖动时直接严格钳制在合法区间内（不越界拉伸），防止接近底部时回弹或震荡
        editor != null && isCoverResizing -> coverPreviewExtraDp.dp
        isCustomizing && isHeaderResizing -> DashboardHeaderHeightDefaults.withRubberBand(
            rawHeaderDragExtraDp, minHeaderExtraDp, maxHeaderExtraDp
        ).dp
        else -> settledExtraHeightDp
    }

    val renderBentoCard: @Composable (DashboardCardId, Boolean) -> Unit = { cardId, interactive ->
        val guardClick: (() -> Unit) -> () -> Unit = { action ->
            { if (interactive && !isCustomizing) action() }
        }
        when (cardId) {
            DashboardCardId.GPA -> GpaBentoCard(
                stats = stats,
                onClick = guardClick { onNavigate(ScoresRoute, null) }
            )
            DashboardCardId.WEEK -> SemesterWeekBentoCard(
                activeWeek = activeTeachingWeek,
                totalWeeks = totalTeachingWeeks,
                onClick = guardClick { onNavigate(TimetableRoute, null) }
            )
            DashboardCardId.EXAM -> ExamCountdownBentoCard(
                upcomingExam = upcomingExam,
                emptyLabel = examEmptyLabel,
                cachedWarning = examRefreshFailed,
                onClick = guardClick { onNavigate(ExamsRoute, null) }
            )
            DashboardCardId.PORTAL -> QuickFeatureBentoCard(
                title = L("教务动态", "News & Notices"),
                subtitle = L("公告、新闻与教学成果，免登录可查看", "Notices, news, and achievements. No sign-in required"),
                icon = Icons.Outlined.Campaign,
                iconShape = AppShapes.Clover,
                iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                sharedOrigin = if (interactive) AppSharedOrigin.DASHBOARD_PORTAL else null,
                onClick = guardClick {
                    onNavigate(PortalNewsRoute, AppSharedOrigin.DASHBOARD_PORTAL)
                }
            )
            DashboardCardId.CLASSROOM -> QuickFeatureBentoCard(
                title = L("空教室", "Classrooms"),
                subtitle = prefs?.classroomDefaultBuildingName?.ifBlank { L("查找当前空闲自习室", "Find available study rooms") }
                    ?: L("查找当前空闲自习室", "Find available study rooms"),
                badgeText = if (!prefs?.classroomDefaultBuildingName.isNullOrBlank()) L("默认教学楼", "Default") else L("自习推荐", "Study"),
                icon = Icons.Outlined.MeetingRoom,
                iconShape = AppShapes.Arch,
                iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                sharedOrigin = if (interactive) AppSharedOrigin.DASHBOARD_CLASSROOMS else null,
                onClick = guardClick {
                    onNavigate(ClassroomsRoute, AppSharedOrigin.DASHBOARD_CLASSROOMS)
                }
            )
            DashboardCardId.CREDITS -> CreditsProgressBentoCard(
                creditsProgress = creditsProgress,
                sharedOrigin = if (interactive) AppSharedOrigin.DASHBOARD_PROGRAM else null,
                onClick = guardClick {
                    onNavigate(ProgramRoute, AppSharedOrigin.DASHBOARD_PROGRAM)
                }
            )
            DashboardCardId.TEACHING_PROCESS -> QuickFeatureBentoCard(
                title = L("教学进程", "Calendar"),
                subtitle = prefs?.teachingProcessClass?.ifBlank { L("校历周次与学期安排", "Term phases and teaching weeks") }
                    ?: L("校历周次与学期安排", "Term phases and teaching weeks"),
                badgeText = if (!prefs?.teachingProcessClass.isNullOrBlank()) L("我的班级", "My Class") else L("校历视图", "Calendar"),
                icon = Icons.Outlined.EventNote,
                iconShape = AppShapes.CookieBadge,
                iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                sharedOrigin = if (interactive) AppSharedOrigin.DASHBOARD_TEACHING_PROCESS else null,
                onClick = guardClick {
                    onNavigate(TeachingProcessRoute, AppSharedOrigin.DASHBOARD_TEACHING_PROCESS)
                }
            )
            DashboardCardId.MORE_TOOLS -> CompactToolsBentoCard(
                items = compactTools,
                onNavigate = { route, origin ->
                    if (interactive && !isCustomizing) onNavigate(route, origin)
                }
            )
            DashboardCardId.SCORES -> QuickFeatureBentoCard(
                title = L("成绩单", "Grades"),
                subtitle = L("GPA、学分与成绩明细", "GPA, credits, and course grades"),
                badgeText = L("学业", "Academics"),
                icon = Icons.Outlined.Assessment,
                iconShape = AppShapes.Arch,
                iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                sharedOrigin = null,
                onClick = guardClick { onNavigate(ScoresRoute, null) }
            )
            DashboardCardId.NEKOHUB -> {
                val nekoModifier = if (interactive) {
                    Modifier.guideHighlight(GuidePage.NEKOHUB, shape = AppShapes.BentoCard)
                } else {
                    Modifier
                }
                Box(nekoModifier) {
                    QuickFeatureBentoCard(
                        title = "NekoHub",
                        subtitle = L("学习资料共享平台", "Shared study materials"),
                        badgeText = L("校园社区", "Community"),
                        icon = Icons.Outlined.Pets,
                        iconRes = R.drawable.ic_nekohub,
                        iconShape = AppShapes.Clover,
                        iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        sharedOrigin = if (interactive) AppSharedOrigin.DASHBOARD_NEKOHUB else null,
                        onClick = guardClick {
                            onNavigate(NekoHubRoute, AppSharedOrigin.DASHBOARD_NEKOHUB)
                        }
                    )
                }
            }
            DashboardCardId.NOTICE -> {
                val noticeItem = latestNotice ?: NoticeItem(
                    title = L("最新教务公告", "Latest Notice"),
                    date = L("教务动态", "News & Notices"),
                    content = ""
                )
                LatestNoticeBentoCard(
                    notice = noticeItem,
                    totalCount = notices.size.coerceAtLeast(1),
                    onClick = guardClick { latestNotice?.let { activeNotice = it } }
                )
            }
            DashboardCardId.CAMPUS_SERVICES -> QuickFeatureBentoCard(
                title = L("校园服务", "Campus Services"),
                subtitle = L("学校官网、网上办事大厅、教师主页与图书馆", "Website, eHall, faculty directory, and library"),
                badgeText = L("校内直达", "Campus"),
                icon = Icons.Outlined.Public,
                iconShape = AppShapes.CookieBadge,
                iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                sharedOrigin = if (interactive) AppSharedOrigin.DASHBOARD_CAMPUS_SERVICES else null,
                onClick = guardClick {
                    onNavigate(
                        CampusServicesRoute,
                        AppSharedOrigin.DASHBOARD_CAMPUS_SERVICES
                    )
                }
            )
        }
    }

    val headerPreviewBaseColor = remember(scene) { sceneColors(scene).base }
    val staticProgress = remember { mutableFloatStateOf(0f) }
    val renderLibraryItem: @Composable (DashboardLibraryItem) -> Unit = { item ->
        when (item) {
            is DashboardLibraryItem.Card -> renderBentoCard(item.cardId, false)
            is DashboardLibraryItem.Header -> {
                val previewShape = RoundedCornerShape(24.dp)
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(previewShape)
                            .background(headerPreviewBaseColor)
                            .padding(horizontal = 24.dp, vertical = 20.dp)
                    ) {
                        when (item.headerId) {
                            DashboardHeaderItemId.GREETING -> HeaderGreeting(
                                clock = visualTime,
                                festival = activeFestival,
                                greeting = greeting,
                                progress = staticProgress,
                                modifier = Modifier.fillMaxWidth()
                            )
                            DashboardHeaderItemId.COURSES -> Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 92.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                DashboardCourseContent(
                                    upcomingPlan = upcomingPlan,
                                    ready = isScheduleDataReady,
                                    vacation = activeTeachingWeek == null,
                                    finished = scheduleAdvance.semesterCoursesFinished,
                                    exams = scheduleAdvance.hasUpcomingExams,
                                    winterHoliday = scheduleAdvance.isWinterHoliday
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    DashboardSurface(
        modifier
            .fillMaxSize()
            .onGloballyPositioned {
                controls.root = it.positionInRoot()
                rootSize = it.size
            },
        editor, controls.previewMonet,
        initialSeed = prefs?.coverSeed
    ) {
        AppPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { refreshAll(fromPullDown = true) },
            enabled = !isCustomizing && editor == null,
            clipIndicatorAtTopPadding = false,
            modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)
        ) {
            LazyVerticalStaggeredGrid(
                state = gridState,
                userScrollEnabled = editor == null && !reorderState.isDragging && !libraryDragState.isDragging && !isHeaderResizing,
                columns = gridCells,
                modifier = Modifier.tabletEntrance()
                    .fillMaxSize()
                    .onGloballyPositioned {
                        gridOriginInRoot = it.positionInRoot()
                        gridWidthPx = it.size.width
                    },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalItemSpacing = 12.dp,
                contentPadding = PaddingValues(
                    start = DashboardHorizontalPadding, end = DashboardHorizontalPadding,
                    bottom = LocalBottomContentInset.current + 28.dp +
                        if (showLibrarySheet || showThemes) LibrarySheetPeekContentHeight + 16.dp else 0.dp
                )
            ) {
                item(key = "header", span = StaggeredGridItemSpan.FullLine) {
                    Column {
                        DashboardScenicHeader(
                            clock = visualTime, festival = activeFestival, greeting = greeting,
                            gridState = gridState, isSelected = isSelected, spec = scene,
                            cover = pending ?: controls.photo.takeIf { prefs?.landscape == Landscape.CUSTOM }, editor = editor, controls = controls,
                            onOpen = openTimetableFromHero,
                            extraHeightDp = effectiveExtraHeightDp,
                            powerSavingMode = prefs?.powerSavingMode == true,
                            openEnabled = !isCustomizing && editor == null,
                            isCustomizing = isCustomizing && editor == null,
                            showGreeting = showHeaderGreeting,
                            showCourses = showHeaderCourses,
                            onRemoveGreeting = { removeHeaderItem(DashboardHeaderItemId.GREETING) },
                            onRemoveCourses = { removeHeaderItem(DashboardHeaderItemId.COURSES) }
                        ) {
                            DashboardCourseContent(
                                upcomingPlan = upcomingPlan,
                                ready = isScheduleDataReady,
                                vacation = activeTeachingWeek == null,
                                finished = scheduleAdvance.semesterCoursesFinished,
                                exams = scheduleAdvance.hasUpcomingExams,
                                winterHoliday = scheduleAdvance.isWinterHoliday
                            )
                        }
                        AnimatedVisibility(
                            visible = isCustomizing && editor == null,
                            enter = expandVertically(spring(dampingRatio = 0.78f, stiffness = 360f)) + fadeIn(tween(180)),
                            exit = shrinkVertically(spring(dampingRatio = 0.85f, stiffness = 420f)) + fadeOut(tween(140))
                        ) {
                            DashboardHeaderResizeHandle(
                                atMinBound = draftHeaderExtraDp <= minHeaderExtraDp + 0.5f,
                                atMaxBound = draftHeaderExtraDp >= maxHeaderExtraDp - 0.5f,
                                requireLongPress = true,
                                onDragStart = {
                                    rawHeaderDragExtraDp = draftHeaderExtraDp
                                    isHeaderResizing = true
                                },
                                onDragDeltaPx = { deltaPx ->
                                    val deltaDp = with(density) { deltaPx.toDp().value }
                                    rawHeaderDragExtraDp += deltaDp
                                    draftHeaderExtraDp = DashboardHeaderHeightDefaults.clamp(
                                        rawHeaderDragExtraDp, minHeaderExtraDp, maxHeaderExtraDp
                                    )
                                },
                                onDragEnd = {
                                    rawHeaderDragExtraDp = draftHeaderExtraDp
                                    isHeaderResizing = false
                                }
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }

                if (initialCacheLoaded) {
                    items(
                        items = visibleCards,
                        key = { it.key }
                    ) { cardId ->
                        DashboardReorderableCard(
                            cardKey = cardId.key,
                            isCustomizing = isCustomizing,
                            dragEnabled = editor == null && !libraryDragState.isDragging,
                            onEnterCustomize = enterCustomizeMode,
                            reorderState = reorderState,
                            isRemoving = cardId.key in removingCardKeys,
                            hideVisuals = libraryDragState.hiddenGridCardKey == cardId.key,
                            onRemove = { removeCardWithAnimation(cardId) },
                            onSlotPlaced = { key, pos, _ -> slotPositionsInRoot[key] = pos },
                            modifier = if (isCustomizing || animateCancelReturn) {
                                Modifier.animateItem(
                                    fadeInSpec = tween(220),
                                    placementSpec = spring(dampingRatio = 0.78f, stiffness = 380f),
                                    fadeOutSpec = tween(160)
                                )
                            } else {
                                Modifier
                            }
                        ) {
                            renderBentoCard(cardId, true)
                        }
                    }
                }
            }
        }

        // 底部液态玻璃悬浮组件库 BottomSheet（存在已移除组件时显示，无已移除组件时自动隐藏）
        DashboardComponentLibrarySheet(
            visible = showLibrarySheet,
            backdrop = backdrop,
            items = libraryDisplayItems,
            removedCount = removedLibraryItems.size,
            isTablet = isTabletLayout,
            dashboardCardWidthDp = dashboardCardWidthDp,
            dragState = libraryDragState,
            onTapItem = ::restoreLibraryItemByTap,
            onPeekHeightPxChange = { libraryPeekHeightPx = it },
            renderItem = renderLibraryItem
        )

        // 组件库长按一镜到底悬浮层
        DashboardLibraryDragOverlay(
            dragState = libraryDragState,
            rootOriginInRoot = controls.root,
            renderItem = renderLibraryItem
        )

        DashboardCoverActions(
            controls = controls,
            backdrop = backdrop,
            store = store,
            editor = editor,
            prefs = prefs,
            manager = prefsManager,
            selected = isSelected,
            syncing = isSyncing,
            onSync = { refreshAll(fromPullDown = false) },
            customizing = isCustomizing,
            isTablet = isTabletLayout,
            showThemes = showThemes,
            onShowThemesChange = { showThemes = it },
            onEnterCustomize = enterCustomizeMode,
            onResetCustomize = ::resetCustomizeToDefaults,
            onCancelCustomize = ::cancelCustomizeMode,
            onConfirmCustomize = ::confirmCustomizeMode,
            previewExtraHeightDp = coverPreviewExtraDp,
            effectiveExtraHeightDp = effectiveExtraHeightDp,
            minExtraHeightDp = minHeaderExtraDp,
            maxExtraHeightDp = maxHeaderExtraDp,
            onCoverResizeStart = {
                isCoverResizing = true
            },
            onCoverResizeDeltaPx = { deltaPx ->
                val deltaDp = with(density) { deltaPx.toDp().value }
                val effectiveUpper = maxOf(coverMaxExtraDp, coverPreviewExtraDp).coerceAtMost(maxHeaderExtraDp)
                coverPreviewExtraDp = DashboardHeaderHeightDefaults.clamp(
                    coverPreviewExtraDp + deltaDp, minHeaderExtraDp, effectiveUpper
                )
            },
            onCoverResizeEnd = {
                isCoverResizing = false
            },
            onMaxPreviewExtraDpChange = { safeMax ->
                coverMaxExtraDp = safeMax
            },
            onCoverCancel = {
                isCoverResizing = false
                coverPreviewExtraDp = savedHeaderExtraDp
                controls.draftGeneration++
                store.discardPending(controls.pending)
                controls.pending = null
            },
            onCoverSavedExtraHeight = {
                val finalExtra = DashboardHeaderHeightDefaults.clamp(
                    coverPreviewExtraDp,
                    latestMinHeaderExtraDp,
                    latestMaxHeaderExtraDp
                )
                committedHeaderExtraDp = finalExtra
                prefsManager.setDashboardHeaderExtraHeightDp(finalExtra)
            }
        )

        // 自定义主页系统返回键确认弹窗
        if (showExitCustomizeDialog && isCustomizing && editor == null) {
            val hasChanges = draftCardOrder != savedCardOrder ||
                draftHiddenItems != savedHiddenItems ||
                !DashboardHeaderHeightDefaults.roughlyEqual(draftHeaderExtraDp, savedHeaderExtraDp)
            LiquidGlassAlertDialog(
                onDismissRequest = { showExitCustomizeDialog = false },
                title = { Text(L("退出自定义主页？", "Exit Customization?")) },
                text = {
                    Text(
                        if (hasChanges) L("当前布局调整尚未保存，是否保存后再退出？", "You have unsaved layout changes. Save before exiting?")
                        else L("确定退出自定义主页模式吗？", "Exit home layout customization?")
                    )
                },
                dismissButton = {
                    val dialogDismiss = LocalLiquidGlassDialogDismiss.current
                    TextButton(
                        onClick = {
                            if (hasChanges) cancelCustomizeMode()
                            else dialogDismiss()
                        }
                    ) {
                        Text(if (hasChanges) L("不保存退出", "Discard") else L("继续编辑", "Keep Editing"))
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (hasChanges) confirmCustomizeMode()
                            else cancelCustomizeMode()
                        }
                    ) {
                        Text(if (hasChanges) L("保存并退出", "Save & Exit") else L("退出", "Exit"))
                    }
                }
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
                        text = selectedNotice.date.ifBlank { L("教务公告", "Notice") },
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
                        text = selectedNotice.content.ifBlank { L("暂无正文内容", "No body text") },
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
private fun GpaBentoCard(
    stats: ScoreStats?,
    onClick: () -> Unit
) {
    val gpa = stats?.takeIf { it.gpaAvailable }?.gpa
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
                    text = L("必修 GPA", "Required GPA"),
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
                    text = gpa?.let { String.format("%.2f", it) } ?: "—",
                    style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-1.2).sp),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "/ 5.0",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (gpa != null) {
                LinearWavyProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                )
            } else {
                Text(L("暂无已出分必修成绩", "No graded required courses"), style = MaterialTheme.typography.bodySmall)
            }

            Spacer(modifier = Modifier.height(14.dp))

            MetricPill(
                text = if (gpa != null && stats != null) L("均分 ${String.format("%.1f", stats.weightedAvg)} · ${stats.gradedCourseCount} 门", "Avg ${String.format("%.1f", stats.weightedAvg)} · ${stats.gradedCourseCount} courses") else L("均分 —", "Avg —"),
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
                    text = L("学期进度", "Term Progress"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = if (activeWeek != null) AppLocale.weekLabel(activeWeek, isEnglish()) else L("假期中", "Break"),
                style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = (-0.6).sp),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = if (activeWeek != null) {
                    L("共 $totalWeeks 教学周 · ${(progress * 100).toInt()}%", "$totalWeeks wks · ${(progress * 100).toInt()}%")
                } else {
                    L("本学期共 $totalWeeks 教学周", "$totalWeeks teaching weeks")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.9f),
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
internal fun ExamCountdownBentoCard(
    upcomingExam: ExamAgendaItem?,
    emptyLabel: String,
    cachedWarning: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    if (upcomingExam == null) {
        TonalSurfaceCard(onClick = onClick) {
            OrganicIconBadge(
                icon = Icons.Outlined.EventAvailable,
                containerColor = colors.tertiaryContainer,
                contentColor = colors.onTertiaryContainer,
                shape = AppShapes.Clover, size = 38.dp, iconSize = 18.dp
            )
            Spacer(Modifier.height(12.dp))
            Text(L("考试日程", "Exams"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))
            Text(emptyLabel, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        return
    }

    val urgent = upcomingExam.urgent
    val container = if (urgent) colors.errorContainer else colors.tertiaryContainer
    val content = if (urgent) colors.onErrorContainer else colors.onTertiaryContainer
    BentoAccentCard(
        containerColor = container,
        contentColor = content,
        decorShape = AppShapes.Clover,
        decorColor = content.copy(alpha = .09f),
        decorSize = 84.dp,
        decorAlignment = Alignment.BottomEnd,
        decorOffsetX = 20.dp,
        decorOffsetY = 20.dp,
        onClick = onClick
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(L("近期考试", "Upcoming Exams"), style = MaterialTheme.typography.labelLarge,
                color = content.copy(alpha = .85f))
            val status = upcomingExam.localizedStatusLabel()
            if (upcomingExam.phase == ExamPhase.UPCOMING) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(upcomingExam.countdownDays.toString(),
                        style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                    Text(L("天后", "days"), style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(bottom = 6.dp))
                }
            } else {
                Text(status, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            Text(upcomingExam.exam.courseName.ifBlank { L("未命名考试", "Untitled Exam") },
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            upcomingExam.timeLabel?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(upcomingExam.locationLabel, style = MaterialTheme.typography.bodySmall)
            if (cachedWarning) {
                Text(L("本机记录", "Offline cache"), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun CreditsProgressBentoCard(
    creditsProgress: CurriculumCreditSummary,
    sharedOrigin: SecondarySharedOrigin? = null,
    onClick: () -> Unit
) {
    val earned = creditsProgress.earnedCredits
    val required = creditsProgress.requiredCredits
    val percent = creditsProgress.completionPercent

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
                text = L("培养方案学分", "Plan Credits"),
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
                    text = L("学分比例 $percent%", "Completion $percent%"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (earned == null) L("成绩待同步", "Grades pending sync") else L("方案要求待同步", "Plan pending sync"),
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
                text = L("教务通知", "Notices"),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                leadingIcon = Icons.Outlined.Campaign
            )
            if (totalCount > 1) {
                Text(
                    text = L("$totalCount 条", "$totalCount"),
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
