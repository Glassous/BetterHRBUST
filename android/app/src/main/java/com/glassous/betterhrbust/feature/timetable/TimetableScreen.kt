package com.glassous.betterhrbust.feature.timetable

import androidx.compose.runtime.saveable.rememberSaveable
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.core.ui.components.AdaptiveDetailLayout
import com.glassous.betterhrbust.core.ui.components.DetailSurface
import com.glassous.betterhrbust.core.ui.components.rememberDetailSelection
import com.glassous.betterhrbust.core.ui.components.LocalDetailOwner
import com.glassous.betterhrbust.feature.onboarding.GuideHint
import com.glassous.betterhrbust.feature.onboarding.GuidePage
import com.glassous.betterhrbust.feature.onboarding.guideHighlight
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.model.CurrentCourseItem
import com.glassous.betterhrbust.core.model.CustomCourseEntry
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.RescheduleSourceMatch
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.model.TimetableResult
import com.glassous.betterhrbust.core.model.UnarrangedCourse
import com.glassous.betterhrbust.core.notify.ClassReminderTicker
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.betterhrbust.core.ui.components.EmptyView
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.FloatingSheetSectionPosition
import com.glassous.glescompose.glass.LiquidGlassSwitch
import com.glassous.betterhrbust.core.ui.components.LoadingView
import com.glassous.glescompose.glass.SheetGlassSurface
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.components.dockGlass
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import com.glassous.glescompose.glass.sheetInnerGlass
import com.glassous.glescompose.motion.GlesMotion
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.CourseCardColors
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.ui.theme.CourseColorPalette
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.glassous.betterhrbust.core.util.LessonTemporalState
import com.glassous.betterhrbust.core.util.LessonTimelineBuilder
import com.glassous.betterhrbust.core.util.LessonTimelineEntry
import com.glassous.betterhrbust.core.util.SchoolCalendar
import com.glassous.betterhrbust.core.util.TimetableOverrides
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.widget.TimetableWidgetUpdater
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.firstOrNull
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val ViewModeOptions: List<Pair<TimetableViewMode, String>> =
    TimetableViewMode.entries.map { it to it.label }
private val SectionModeOptions: List<Pair<SectionMode, String>> =
    SectionMode.entries.map { it to it.label }
private val ControlBarMonthDayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日")
private const val SharedKeyTopViewModeToggle = "timetable_top_view_mode_toggle"
private const val SharedKeyTopQuickAdd = "timetable_top_quick_add"
private const val SharedKeyTopBackToNow = "timetable_top_back_to_now"

/**
 * 稳定的课表交互动作桥接对象：
 * 滑动切周导致 [TimetableScreen] 顶部栏重组时，[TimetableContent] 的动作对象引用保持不变，
 * 避免中途中触发全部 Pager 页面联动重组。
 */
@Stable
private class TimetableContentActions {
    var onCourseClick: (TimetableCell) -> Unit = {}
    var onCourseLongPress: (TimetableCell) -> Unit = {}
    var onEnterRescheduleFromDrag: (TimetableCell) -> Unit = {}
    var onDragEdgeWeekStep: (Int) -> Unit = {}
    var onDragCancelClear: () -> Unit = {}
    var onQuickAdd: (day: Int, period: Int) -> Unit = { _, _ -> }
    var onRescheduleCellTap: (day: Int, period: Int) -> Unit = { _, _ -> }
    var onRescheduleDragDrop: (source: TimetableCell, targetDay: Int, targetPeriod: Int) -> Unit = { _, _, _ -> }
    var onMovedOutClick: (TimetableCell) -> Unit = {}
    var onUnarrangedClick: (UnarrangedCourse) -> Unit = {}
    var onScheduleUnarranged: (UnarrangedCourse) -> Unit = {}
}

/** 调课弹窗状态。 */
@kotlinx.serialization.Serializable
private data class RescheduleDialogState(
    val sourceWeek: Int,
    val targetWeek: Int,
    val sourceMatch: RescheduleSourceMatch,
    val existingId: String = "",
    val targetDay: Int = 1,
    val targetPeriod: Int = 1,
    val location: String = "",
    val teacher: String = "",
    val note: String = "",
    val customEntry: CustomCourseEntry? = null,
    // Old saved state without an owner is safely dismissed rather than rebound to a new account.
    val editScope: ManualTimetableEditScope? = null,
    val draftId: String = ""
)

private fun AppPreferences?.manualEditScope(): ManualTimetableEditScope? =
    this?.let { ManualTimetableEditScope.capture(it.username, it.studentId, it.lastLoginAt, it.currentSemesterId) }

/** 课表展示形态。 */
private enum class TimetableViewMode(val label: String) {
    WEEK("周"),
    DAY("日"),
    LESSON("课")
}

/**
 * 解析持久化的视图形态（[TimetableViewMode.name]，如 `WEEK` / `DAY`）。
 *
 * 大小写不敏感；缺失或未知值回落为周视图，保证旧数据 / 手工写入的异常值能够优雅降级。
 */
private fun viewModeOfStored(value: String?): TimetableViewMode =
    TimetableViewMode.entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
        ?: TimetableViewMode.WEEK

/** 周视图列顺序（稳定实例，避免每次重组都新建列表）。 */
private val WeekDays = (1..7).toList()

enum class TimetableJumpSource {
    NOTICE_IMPORT,
    DASHBOARD_PREVIEW
}

/** 一次性课表定位请求（例如 AI 通知保存成功后或概览课程预告跳转到目标周次与星期）。 */
data class TimetableJumpRequest(
    val week: Int,
    val day: Int,
    val message: String = "",
    val animateTabSwitch: Boolean = false,
    val source: TimetableJumpSource = TimetableJumpSource.NOTICE_IMPORT,
    val token: Long = System.nanoTime()
)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun TimetableScreen(
    openRequest: Int = 0,
    onOpenNoticeImport: () -> Unit = {},
    pendingJump: TimetableJumpRequest? = null,
    onPendingJumpHandled: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val app = remember { BetterHrbustApp.instance }
    val academicRepo = remember { app.academicRepository }
    val authRepo = remember { app.authRepository }
    val prefsManager = remember { app.preferencesManager }
    val syncManager = remember { app.syncManager }
    val coroutineScope = rememberCoroutineScope()
    // 使用应用内主题的明暗状态（而非系统主题），保证手动切换主题时课程配色同步
    val isDark = LocalDarkTheme.current

    val prefs by prefsManager.preferencesFlow.collectAsState(initial = null)
    val activeManualScope = prefs.manualEditScope()
    val cacheOwnerKey = listOf(prefs?.username, prefs?.studentId, prefs?.lastLoginAt, prefs?.year, prefs?.term)
    val isSyncing by syncManager.isSyncing.collectAsState()
    var isRefreshing by remember { mutableStateOf(false) }
    var timetableResult by remember(cacheOwnerKey) { mutableStateOf<TimetableResult?>(null) }
    var currentCourses by remember(cacheOwnerKey) { mutableStateOf<List<CurrentCourseItem>>(emptyList()) }
    var exams by remember(cacheOwnerKey) { mutableStateOf<List<ExamItem>>(emptyList()) }
    var cacheError by remember(cacheOwnerKey) { mutableStateOf("") }
    val syncReport by syncManager.report.collectAsState()
    val syncFailure = syncReport?.takeIf { it.loginAt == prefs?.lastLoginAt }
        ?.failures?.get(com.glassous.betterhrbust.data.sync.AcademicSyncManager.Item.TIMETABLE)
    val emptyReason = syncFailure?.reason ?: cacheError
    GuideHint(GuidePage.TIMETABLE, when {
        isRefreshing || isSyncing -> "正在同步教务数据…"
        emptyReason.isNotBlank() -> "课表读取失败，可下拉重试。"
        else -> null
    })

    val studentId = prefs?.studentId.orEmpty()
    val timetableOverrides by key(cacheOwnerKey) {
        remember(studentId) { academicRepo.observeTimetableOverrides(studentId) }
            .collectAsState(initial = TimetableOverridesPayload())
    }

    var today by remember { mutableStateOf(LocalDate.now()) }
    val todayDay = remember(today) { today.dayOfWeek.value } // 1..7
    val semesterScope = prefs?.currentSemesterScope()
    val activeTeachingWeek = prefs?.teachingWeekOn(today)
    val maxTeachingWeek = prefs?.semesterTeachingWeeks ?: 20
    val currentWeek = (activeTeachingWeek ?: prefs?.currentTeachingWeek ?: 1).coerceIn(1, maxTeachingWeek)
    var selectedWeek by rememberSaveable { mutableStateOf(pendingJump?.week?.coerceIn(1, maxTeachingWeek) ?: currentWeek) }
    var viewMode by rememberSaveable { mutableStateOf(TimetableViewMode.WEEK) }
    var sectionMode by rememberSaveable { mutableStateOf(SectionMode.COMBINE) }
    // 仅显示所选周次实际开设的课程（隐藏「非本周」课程）
    var onlyCurrentWeek by rememberSaveable { mutableStateOf(false) }
    // 周末无课时智能隐藏周六周日（仅展示周一至周五以加宽课程块）
    var hideEmptyWeekend by rememberSaveable { mutableStateOf(true) }
    // 用户是否已在本页调整过「周 / 日」「大节 / 小节」：调整过之后，迟到的偏好值不再回写覆盖
    var displayModeTouched by rememberSaveable { mutableStateOf(false) }
    var showWeekPicker by remember { mutableStateOf(false) }

    // 实时时间（每 30 秒更新一次，驱动周视图实时时间线与日视图「上课中 / 即将开始」状态）
    var nowMinutes by remember {
        val now = LocalTime.now()
        mutableIntStateOf(now.hour * 60 + now.minute)
    }
    LaunchedEffect(Unit) {
        while (true) {
            val currentDate = LocalDate.now()
            if (currentDate != today) {
                today = currentDate
            }
            val now = LocalTime.now()
            nowMinutes = now.hour * 60 + now.minute
            kotlinx.coroutines.delay(30_000L)
        }
    }

    var rescheduleMode by remember(activeManualScope) { mutableStateOf(false) }
    var rescheduleSource by remember(activeManualScope) { mutableStateOf<TimetableCell?>(null) }
    var rescheduleSourceWeek by remember(activeManualScope) { mutableIntStateOf(currentWeek) }
    var dragTargetWeek by remember(activeManualScope) { mutableStateOf<Int?>(null) }
    var editorDraft by rememberDetailSelection<CustomCourseEntry>()
    var editorScope by rememberDetailSelection<ManualTimetableEditScope>()
    var isEditingCustom by rememberSaveable { mutableStateOf(false) }
    var rescheduleDialogState by rememberDetailSelection<RescheduleDialogState>()
    val snackbarHostState = remember { SnackbarHostState() }
    var manualCommitInFlight by remember { mutableStateOf(false) }

    fun notifyMessage(msg: String) {
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    fun requireManualScope(expected: ManualTimetableEditScope? = activeManualScope): ManualTimetableEditScope? {
        if (!expected.matches(activeManualScope)) {
            notifyMessage(AppLocale.tr(app, "账号或学期已变化，请同步后重新打开课表编辑", "Account or term changed. Reopen timetable to edit."))
            return null
        }
        return expected
    }

    suspend fun commitManualEdit(expected: ManualTimetableEditScope?, persist: suspend (ManualTimetableEditScope) -> Boolean): Boolean {
        if (manualCommitInFlight) return false
        manualCommitInFlight = true
        try {
            val result = runScopedManualTimetableEdit(
                expected = expected,
                readCurrent = { prefsManager.preferencesFlow.firstOrNull().manualEditScope() },
                persist = persist
            )
            when (result) {
                ManualEditResult.STALE -> notifyMessage(AppLocale.tr(app, "账号或学期已变化，本次修改未保存", "Account or term changed. Changes not saved."))
                ManualEditResult.REJECTED -> notifyMessage(AppLocale.tr(app, "课程记录已变化，请重新打开后操作", "Course record changed. Please reopen."))
                ManualEditResult.SAVED_PREVIOUS_SCOPE -> notifyMessage(AppLocale.tr(app, "原课表已保存，当前账号或学期已变化", "Saved to previous timetable scope."))
                ManualEditResult.SAVED -> return true
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: AccountSwitchedException) {
            notifyMessage(AppLocale.tr(app, "账号或学期已变化，请重新打开课表", "Account or term changed. Please reopen."))
        } catch (_: Exception) {
            notifyMessage(AppLocale.tr(app, "课表修改失败，请重试", "Failed to save changes. Please retry."))
        } finally {
            manualCommitInFlight = false
        }
        return false
    }

    suspend fun commitManualRemoval(expected: ManualTimetableEditScope?, kind: ManualOverrideKind, id: String): Boolean =
        commitManualEdit(expected) { scope ->
            val snapshot = academicRepo.getTimetableOverridesSnapshot(scope.studentId)
            if (!snapshot.canRemoveInScope(kind, id, scope) ||
                !scope.matches(prefsManager.preferencesFlow.firstOrNull().manualEditScope())) {
                return@commitManualEdit false
            }
            when (kind) {
                ManualOverrideKind.CUSTOM -> academicRepo.removeCustomCourse(scope.studentId, id)
                ManualOverrideKind.RESCHEDULE -> academicRepo.removeTimetableReschedule(scope.studentId, id)
                ManualOverrideKind.CANCELLED -> academicRepo.removeCancelledCourse(scope.studentId, id)
            }
            true
        }

    suspend fun commitManualWrite(expected: ManualTimetableEditScope?, kind: ManualOverrideKind, id: String, persist: suspend (ManualTimetableEditScope) -> Unit): Boolean =
        commitManualEdit(expected) { scope ->
            if (id.isNotBlank()) {
                val snapshot = academicRepo.getTimetableOverridesSnapshot(scope.studentId)
                if (!snapshot.canUpsertInScope(kind, id, scope) ||
                    !scope.matches(prefsManager.preferencesFlow.firstOrNull().manualEditScope())) {
                    return@commitManualEdit false
                }
            }
            persist(scope)
            true
        }

    /** 课表已持久化后，刷新失败不能让用户误以为未保存，也不能跳转到新账号的页面。 */
    suspend fun finishManualEdit(expected: ManualTimetableEditScope?, message: String, navigate: () -> Unit = {}) {
        val widgetsOk = try {
            TimetableWidgetUpdater.refreshAllWidgets(app)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        val reminderOk = try {
            ClassReminderTicker.refreshAsync(app, forceReschedule = true)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        if (!expected.matches(prefsManager.preferencesFlow.firstOrNull().manualEditScope())) {
            notifyMessage(AppLocale.tr(app, "原课表已保存，当前账号或学期已变化", "Saved to previous timetable scope."))
            return
        }
        navigate()
        val refreshFailures = listOfNotNull(
            AppLocale.tr(app, "桌面小部件", "widgets").takeUnless { widgetsOk },
            AppLocale.tr(app, "上课提醒", "reminders").takeUnless { reminderOk }
        )
        notifyMessage(if (refreshFailures.isEmpty()) message else if (AppLocale.isEnglish(app)) "$message; failed to refresh ${refreshFailures.joinToString(", ")}" else "$message；${refreshFailures.joinToString("、")}刷新失败")
    }

    // 恢复上次的「周 / 日」与「大节 / 小节」：偏好异步读到后套用一次（冷启动、旋转重建均生效），
    // 此后一律由本页切换结果写回，避免偏好流后续发射覆盖用户当前选择
    LaunchedEffect(prefs != null) {
        val loaded = prefs ?: return@LaunchedEffect
        if (displayModeTouched) return@LaunchedEffect
        displayModeTouched = true
        viewMode = viewModeOfStored(loaded.timetableViewMode)
        sectionMode = sectionModeOfStored(loaded.timetableSectionMode)
        onlyCurrentWeek = loaded.timetableOnlyCurrentWeek
        hideEmptyWeekend = loaded.timetableHideEmptyWeekend
    }

    var selectedDay by rememberSaveable { mutableStateOf(pendingJump?.day?.coerceIn(1, 7) ?: todayDay) }
    val debugMockMode = com.glassous.betterhrbust.core.util.DebugScheduleMock.mode
    var autoAdvanceApplied by rememberSaveable(debugMockMode) { mutableStateOf(false) }
    var showSemesterTimetable by rememberSaveable(debugMockMode) { mutableStateOf(false) }

    val scheduleAdvance = remember(timetableResult, timetableOverrides, exams, activeTeachingWeek, maxTeachingWeek, today, nowMinutes, debugMockMode, semesterScope) {
        com.glassous.betterhrbust.core.util.ScheduleAdvance.resolve(
            rawCells = timetableResult?.cells.orEmpty(),
            overrides = timetableOverrides,
            exams = exams,
            currentWeek = activeTeachingWeek,
            semesterTeachingWeeks = maxTeachingWeek,
            today = today,
            now = LocalTime.of(nowMinutes / 60, nowMinutes % 60),
            weekForDate = { d -> prefs?.teachingWeekOn(d) },
            semesterScope = semesterScope
        )
    }

    // 详情底部面板：分别承载已排课程与未排课课程
    var selectedCourseDetail by rememberDetailSelection<TimetableCell>()
    var selectedUnarrangedDetail by rememberDetailSelection<UnarrangedCourse>()
    var detailScope by rememberDetailSelection<ManualTimetableEditScope>()

    // Wait for preferences to load before discarding valid restored state. Old-state prompts never render under another owner.
    LaunchedEffect(prefs != null, activeManualScope) {
        if (prefs == null) return@LaunchedEffect
        if (editorDraft != null && !editorScope.matches(activeManualScope)) {
            editorDraft = null
            editorScope = null
        }
        if (rescheduleDialogState != null && !rescheduleDialogState?.editScope.matches(activeManualScope)) {
            rescheduleDialogState = null
        }
        if ((selectedCourseDetail != null || selectedUnarrangedDetail != null) && !detailScope.matches(activeManualScope)) {
            selectedCourseDetail = null
            selectedUnarrangedDetail = null
            detailScope = null
        }
    }

    val isDayView = viewMode == TimetableViewMode.DAY
    val isLessonView = viewMode == TimetableViewMode.LESSON

    val lessonFirstWeekMonday = remember(prefs?.currentWeek, prefs?.currentWeekReferenceDate, maxTeachingWeek, today, semesterScope) {
        semesterScope?.startDate
            ?: SchoolCalendar.semesterOn(today)?.start
            ?: com.glassous.betterhrbust.core.util.TeachingWeek.mondayForWeek(
                prefs?.currentWeek ?: 1,
                prefs?.currentWeekReferenceDate.orEmpty(),
                1,
                maxWeeks = maxTeachingWeek
            )
    }
    val lessonEntries = remember(
        timetableResult,
        timetableOverrides,
        exams,
        currentCourses,
        maxTeachingWeek,
        lessonFirstWeekMonday,
        prefs,
        today,
        debugMockMode,
        semesterScope
    ) {
        val raw = timetableResult?.cells.orEmpty()
        if (timetableResult == null &&
            debugMockMode != com.glassous.betterhrbust.core.util.DebugScheduleMode.WINTER_HOLIDAY &&
            debugMockMode != com.glassous.betterhrbust.core.util.DebugScheduleMode.SUMMER_HOLIDAY
        ) {
            emptyList()
        } else {
            LessonTimelineBuilder.build(
                rawCells = raw,
                overrides = timetableOverrides,
                exams = exams,
                currentCourses = currentCourses,
                semesterTeachingWeeks = maxTeachingWeek,
                firstWeekMonday = lessonFirstWeekMonday,
                weekForDate = prefs?.let { p -> p::teachingWeekOn },
                today = today,
                isWinterHolidayOverride = scheduleAdvance.isWinterHoliday,
                semesterScope = semesterScope
            )
        }
    }
    val lessonInitialIndex = remember(lessonEntries, today, nowMinutes, currentWeek, debugMockMode, activeTeachingWeek, scheduleAdvance) {
        val forceHoliday = (debugMockMode == com.glassous.betterhrbust.core.util.DebugScheduleMode.WINTER_HOLIDAY ||
            debugMockMode == com.glassous.betterhrbust.core.util.DebugScheduleMode.SUMMER_HOLIDAY) ||
            ((activeTeachingWeek == null || scheduleAdvance.semesterCoursesFinished) && !scheduleAdvance.hasUpcomingExams)
        LessonTimelineBuilder.resolveInitialIndex(
            entries = lessonEntries,
            today = today,
            now = LocalTime.of((nowMinutes / 60).coerceIn(0, 23), (nowMinutes % 60).coerceIn(0, 59)),
            currentWeekFallback = currentWeek,
            forceHoliday = forceHoliday
        )
    }
    val safeLessonInitialIndex = if (lessonEntries.isEmpty()) {
        0
    } else {
        lessonInitialIndex.coerceIn(0, lessonEntries.lastIndex)
    }
    var lessonIndex by remember { mutableIntStateOf(0) }
    var lessonUserBrowsed by remember { mutableStateOf(false) }
    val effectiveLessonIndex = if (lessonEntries.isEmpty()) {
        0
    } else if (!lessonUserBrowsed) {
        safeLessonInitialIndex
    } else {
        lessonIndex.coerceIn(0, lessonEntries.lastIndex)
    }
    val lessonDeckController = rememberLessonDeckController()

    LaunchedEffect(lessonEntries.size, safeLessonInitialIndex, isLessonView, lessonUserBrowsed) {
        if (lessonEntries.isEmpty()) {
            lessonIndex = 0
            lessonUserBrowsed = false
        } else if (!lessonUserBrowsed) {
            lessonIndex = safeLessonInitialIndex
        } else if (lessonIndex > lessonEntries.lastIndex) {
            lessonIndex = lessonEntries.lastIndex
        }
    }
    LaunchedEffect(isLessonView) {
        if (isLessonView) {
            rescheduleMode = false
            rescheduleSource = null
            lessonUserBrowsed = false
            if (lessonEntries.isNotEmpty()) {
                lessonIndex = safeLessonInitialIndex
            }
        }
    }

    // 分页器：横向翻页的唯一手势载体。视图切换时按当前选中项重建，两种页码映射互不干扰。
    val pagerState = key(viewMode) {
        rememberPagerState(
            initialPage = pageOf(viewMode, selectedWeek, selectedDay, maxTeachingWeek),
            pageCount = { pageCountOf(viewMode, maxTeachingWeek) }
        )
    }

    /**
     * 显式导航：先更新选中状态，再驱动分页器滚动。
     *
     * 由点击直接发起（上一周 / 下一周 / 周选择 / 星期选择 / 回到今天），**不经过任何观察状态的
     * effect** —— 观察式写法会在翻页过程中被状态回写重启，从而取消进行中的动画（卡在半格）
     * 或在手势进行中抢断（滑动受阻）。
     */
    fun navigateTo(week: Int, day: Int, animate: Boolean = true) {
        if (selectedWeek != week || selectedDay != day) selectedCourseDetail = null
        selectedWeek = week
        selectedDay = day
        val target = pageOf(viewMode, week.coerceIn(1, maxTeachingWeek), day, maxTeachingWeek)
        coroutineScope.launch {
            // 远距离直接跳转避免长距离翻页闪烁，近邻页平滑滚动
            if (!animate || abs(target - pagerState.currentPage) > 4) {
                pagerState.scrollToPage(target)
            } else {
                pagerState.animateScrollToPage(target)
            }
        }
    }

    // 手势翻页 → 回写选中周次与星期（单向：只写状态，绝不反向驱动分页器，故不会干扰手势）
    LaunchedEffect(viewMode, pagerState) {
        if (isLessonView) return@LaunchedEffect
        snapshotFlow { pagerState.currentPage }.collect { page ->
            val week = weekOfPage(viewMode, page)
            if (week != selectedWeek || (isDayView && dayOfPage(page) != selectedDay)) selectedCourseDetail = null
            if (week != selectedWeek) selectedWeek = week
            if (isDayView) {
                val day = dayOfPage(page)
                if (day != selectedDay) selectedDay = day
            }
        }
    }

    LaunchedEffect(timetableResult != null, displayModeTouched, viewMode) {
        if (autoAdvanceApplied || timetableResult == null || !displayModeTouched || isLessonView) return@LaunchedEffect
        autoAdvanceApplied = true
        if (isDayView && scheduleAdvance.todayFinished && scheduleAdvance.tomorrowWeek != null) {
            val targetWeek = scheduleAdvance.tomorrowWeek!!
            val targetDay = scheduleAdvance.tomorrowDay
            selectedWeek = targetWeek
            selectedDay = targetDay
            pagerState.scrollToPage(pageOf(viewMode, targetWeek, targetDay, maxTeachingWeek))
        } else if (!isDayView && scheduleAdvance.weekFinished && scheduleAdvance.hasNextWeek) {
            val targetWeek = scheduleAdvance.nextWeek
            selectedWeek = targetWeek
            pagerState.scrollToPage(pageOf(viewMode, targetWeek, selectedDay, maxTeachingWeek))
        }
    }

    // 课程配色注册：必须早于首帧取色完成，避免颜色按遭遇顺序分配导致跳动，故用 remember 而非 LaunchedEffect；
    // register 的返回值（已注册主键）在此无需使用，仅用于承载 remember 的产出（lambda 不得返回 Unit）
    remember(timetableResult, timetableOverrides, exams) {
        val allCells = timetableResult?.cells.orEmpty() +
            timetableOverrides.customCourses.map { TimetableOverrides.customCourseToCell(it, SectionMode.COMBINE) }
        val cellKeys = allCells.map {
            CourseColorPalette.keyOf(it.courseName, it.courseSeq, it.courseId, it.id)
        }
        val examKeys = exams.map {
            CourseColorPalette.keyOf(it.courseName, "", it.courseId, null)
        }
        val unarrangedKeys = timetableResult?.unarranged.orEmpty().map {
            CourseColorPalette.keyOf(it.courseName, it.courseSeq, it.courseId, null)
        }
        CourseColorPalette.register(cellKeys + examKeys + unarrangedKeys)
    }

    LaunchedEffect(sectionMode) {
        rescheduleSource = null
        dragTargetWeek = null
    }

    fun openCourse(cell: TimetableCell) {
        detailScope = activeManualScope
        selectedUnarrangedDetail = null
        selectedCourseDetail = cell
    }

    fun closeCourse() {
        selectedCourseDetail = null
    }

    BackHandler(enabled = LocalDetailOwner.current && rescheduleMode && selectedCourseDetail == null && selectedUnarrangedDetail == null) {
        rescheduleMode = false
        rescheduleSource = null
    }

    val quickCourseSuggestions = remember(timetableResult, currentCourses) {
        val seen = LinkedHashSet<String>()
        val list = mutableListOf<Pair<String, String>>()
        timetableResult?.unarranged.orEmpty().forEach {
            val name = it.courseName.trim()
            if (name.isNotEmpty() && seen.add(name)) list.add(name to it.teacher.trim())
        }
        currentCourses.forEach {
            val name = it.courseName.trim()
            if (name.isNotEmpty() && seen.add(name)) list.add(name to it.teacher.trim())
        }
        list
    }

    fun openQuickAdd(day: Int = selectedDay, period: Int = 1) {
        val scope = requireManualScope() ?: return
        editorScope = scope
        isEditingCustom = false
        editorDraft = CustomCourseEntry(
            id = TimetableOverrides.newId("custom"),
            category = "lab",
            courseName = "",
            week = selectedWeek,
            day = day,
            timeMode = "slot",
            slotType = if (sectionMode == SectionMode.BASE) "base" else "combine",
            slotPeriod = period,
            slotSpan = 1,
            semesterId = scope.semesterId
        )
    }

    fun openQuickAddFromUnarranged(item: UnarrangedCourse, expected: ManualTimetableEditScope? = activeManualScope) {
        val scope = requireManualScope(expected) ?: return
        editorScope = scope
        isEditingCustom = false
        editorDraft = CustomCourseEntry(
            id = TimetableOverrides.newId("custom"),
            category = "lab",
            courseName = item.courseName,
            location = item.location,
            teacher = item.teacher,
            week = selectedWeek,
            day = selectedDay,
            timeMode = "slot",
            slotType = if (sectionMode == SectionMode.BASE) "base" else "combine",
            slotPeriod = 1,
            slotSpan = 1,
            semesterId = scope.semesterId
        )
    }

    fun openEditCustom(cell: TimetableCell, expected: ManualTimetableEditScope? = activeManualScope) {
        val scope = requireManualScope(expected) ?: return
        val existing = timetableOverrides.customCourses.firstOrNull { it.id == cell.id && it.semesterId == scope.semesterId } ?: return
        editorScope = scope
        isEditingCustom = true
        editorDraft = existing
    }

    fun openRescheduleDialog(
        source: TimetableCell,
        targetDay: Int,
        targetPeriod: Int,
        sourceWeek: Int = rescheduleSourceWeek,
        targetWeek: Int = selectedWeek
    ) {
        val scope = requireManualScope() ?: return
        if (source.isMovedOut) return
        val existingResched = timetableOverrides.reschedules.firstOrNull { it.id == source.rescheduleId && it.semesterId == scope.semesterId }
        val customEntry = if (source.isCustomCourse) {
            timetableOverrides.customCourses.firstOrNull { it.id == source.id && it.semesterId == scope.semesterId }
        } else null
        val match = TimetableOverrides.buildRescheduleSourceMatch(source, existingResched)
        val effectiveSourceWeek = existingResched?.week ?: sourceWeek
        if (!TimetableOverrides.isDifferentRescheduleTarget(
                sourceMatch = match,
                targetDay = targetDay,
                targetPeriod = targetPeriod,
                sectionMode = sectionMode,
                sourceWeek = effectiveSourceWeek,
                targetWeek = targetWeek
            )
        ) {
            notifyMessage("调整后的位置必须与原有位置不同")
            return
        }
        rescheduleDialogState = RescheduleDialogState(
            sourceWeek = effectiveSourceWeek,
            targetWeek = targetWeek,
            sourceMatch = match,
            existingId = existingResched?.id.orEmpty(),
            targetDay = targetDay,
            targetPeriod = targetPeriod,
            location = source.location.ifBlank { match.originLocation },
            teacher = source.teacher.ifBlank { match.originTeacher },
            note = source.note,
            customEntry = customEntry,
            editScope = scope,
            draftId = existingResched?.id ?: TimetableOverrides.newId("resched")
        )
    }

    fun openRescheduleFromDetail(source: TimetableCell, expected: ManualTimetableEditScope? = activeManualScope) {
        val scope = requireManualScope(expected) ?: return
        val defaultPeriod = if (sectionMode == SectionMode.BASE) {
            if (source.sectionIndex == 1) 3 else 1
        } else {
            if (source.sectionIndex == 1) 2 else 1
        }
        val existingResched = timetableOverrides.reschedules.firstOrNull { it.id == source.rescheduleId && it.semesterId == scope.semesterId }
        val customEntry = if (source.isCustomCourse) {
            timetableOverrides.customCourses.firstOrNull { it.id == source.id && it.semesterId == scope.semesterId }
        } else null
        val match = TimetableOverrides.buildRescheduleSourceMatch(source, existingResched)
        val effectiveSourceWeek = existingResched?.week ?: selectedWeek
        val effectiveTargetWeek = existingResched?.let { TimetableOverrides.effectiveTargetWeek(it) } ?: selectedWeek
        rescheduleDialogState = RescheduleDialogState(
            sourceWeek = effectiveSourceWeek,
            targetWeek = effectiveTargetWeek,
            sourceMatch = match,
            existingId = existingResched?.id.orEmpty(),
            targetDay = source.day,
            targetPeriod = defaultPeriod,
            location = source.location.ifBlank { match.originLocation },
            teacher = source.teacher.ifBlank { match.originTeacher },
            note = source.note,
            customEntry = customEntry,
            editScope = scope,
            draftId = existingResched?.id ?: TimetableOverrides.newId("resched")
        )
    }

    fun openMovedOutReschedule(cell: TimetableCell) {
        val scope = requireManualScope() ?: return
        val existing = timetableOverrides.reschedules.firstOrNull { it.id == cell.rescheduleId && it.semesterId == scope.semesterId } ?: return
        rescheduleDialogState = RescheduleDialogState(
            sourceWeek = existing.week,
            targetWeek = TimetableOverrides.effectiveTargetWeek(existing),
            sourceMatch = existing.sourceMatch,
            existingId = existing.id,
            targetDay = existing.targetDay,
            targetPeriod = if (sectionMode == SectionMode.BASE) existing.targetBaseSection else existing.targetCombineSection,
            location = existing.location,
            teacher = existing.teacher,
            note = existing.note,
            editScope = scope,
            draftId = existing.id
        )
    }

    fun handleRescheduleCourseTap(cell: TimetableCell) {
        val currentSrc = rescheduleSource
        if (currentSrc == null) {
            if (!AcademicParsers.isCourseActiveInWeek(cell.weeks, selectedWeek)) {
                notifyMessage("非本周课程不可参与临时调课")
                return
            }
            rescheduleSource = cell
            rescheduleSourceWeek = selectedWeek
        } else if (currentSrc.id == cell.id && currentSrc.courseName == cell.courseName && rescheduleSourceWeek == selectedWeek) {
            rescheduleSource = null
        } else {
            val targetPeriod = if (sectionMode == SectionMode.BASE) {
                baseRowRangeOf(cell.sectionIndex).first
            } else cell.sectionIndex
            openRescheduleDialog(currentSrc, cell.day, targetPeriod, sourceWeek = rescheduleSourceWeek, targetWeek = selectedWeek)
        }
    }

    fun enterRescheduleWithCourse(cell: TimetableCell) {
        closeCourse()
        selectedUnarrangedDetail = null
        if (cell.isMovedOut || cell.isCancelled) return
        closeCourse()
        rescheduleMode = true
        if (AcademicParsers.isCourseActiveInWeek(cell.weeks, selectedWeek)) {
            rescheduleSource = cell
            rescheduleSourceWeek = selectedWeek
        } else {
            rescheduleSource = null
            notifyMessage("已进入调课模式，请选择本周开设的课程")
        }
    }

    // 一次性定位请求（AI 通知导入或概览课程预告跳转到目标周次与星期，消费一次，避免配置变更重复触发）
    LaunchedEffect(pendingJump?.token) {
        val jump = pendingJump ?: return@LaunchedEffect
        val targetWeek = jump.week.coerceIn(1, maxTeachingWeek)
        val targetDay = jump.day.coerceIn(1, 7)
        autoAdvanceApplied = true
        navigateTo(targetWeek, targetDay, animate = !jump.animateTabSwitch)
        if (jump.message.isNotBlank()) {
            notifyMessage(jump.message)
        }
        onPendingJumpHandled()
    }

    // 教务当前周变化（同步完成后）跟随到新的当前周
    var lastSyncedWeek by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(prefs?.currentTeachingWeek) {
        val week = prefs?.currentTeachingWeek ?: return@LaunchedEffect
        if (week == lastSyncedWeek) return@LaunchedEffect
        lastSyncedWeek = week
        if (pendingJump == null && week != selectedWeek) navigateTo(week, selectedDay)
    }

    LaunchedEffect(openRequest, prefs?.username) {
        if (openRequest == 0 || prefs == null) return@LaunchedEffect
        closeCourse()
        selectedUnarrangedDetail = null
        // 点击组件只定位到今天；绝不沿用上一次浏览留下的分页位置。
        selectedWeek = currentWeek
        selectedDay = todayDay
        if (isLessonView) {
            lessonUserBrowsed = false
            if (lessonEntries.isNotEmpty()) {
                lessonIndex = safeLessonInitialIndex
            }
        } else {
            pagerState.scrollToPage(pageOf(viewMode, currentWeek, todayDay, maxTeachingWeek))
        }
        // 只有校历完全无法确定当前学期时才联网同步周次；
        // 已知学期的寒暑假（weekOn 返回 null 但 semesterOn 命中）保留初始定位，
        // 绝不用网络兜底把视图从假期末周拉回第 1 周。
        // getTeachingWeek 返回 Resource<Int>（L-12）：仅成功时定位，失败保持原位
        if (prefs?.teachingWeekOn(today) == null && SchoolCalendar.semesterOn(today) == null) {
            try {
                academicRepo.getTeachingWeek().collect { res ->
                    val week = (res as? Resource.Success)?.data ?: return@collect
                    if (week in 1..maxTeachingWeek) {
                        selectedWeek = week
                        pagerState.scrollToPage(pageOf(viewMode, week, todayDay, maxTeachingWeek))
                    }
                }
            } catch (switched: AccountSwitchedException) {
                // 账号已切换：本次周次定位作废，新账号的课表页会自行加载。
                // 业务信号必须在此消化——穿透 LaunchedEffect 会直接崩溃整个应用
            }
        }
    }

    /** 读取本地缓存（离线只读，不联网） */
    fun loadCache() {
        val currentPrefs = prefs ?: return
        coroutineScope.launch {
            try {
                academicRepo.getTimetable(
                    currentPrefs.studentId,
                    currentPrefs.year,
                    currentPrefs.term,
                    cacheOnly = true
                ).collect { res ->
                    when (res) {
                        is Resource.Success -> {
                            timetableResult = res.data
                            cacheError = ""
                        }
                        is Resource.Error -> {
                            timetableResult = null
                            cacheError = res.message
                        }
                        else -> Unit
                    }
                }
                academicRepo.getCurrentCourses(currentPrefs.studentId, cacheOnly = true).collect { res ->
                    when (res) {
                        is Resource.Success -> currentCourses = res.data
                        is Resource.Error -> currentCourses = emptyList()
                        else -> Unit
                    }
                }
                academicRepo.getExams(currentPrefs.studentId, cacheOnly = true).collect { res ->
                    if (res is Resource.Success) exams = res.data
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
            syncManager.startAfterLogin(snapshot, setOf(com.glassous.betterhrbust.data.sync.AcademicSyncManager.Item.TIMETABLE))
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

    LaunchedEffect(cacheOwnerKey, prefs?.lastFullSyncDate) {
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

    val selectedWeekStart = remember(selectedWeek, prefs?.currentWeek, prefs?.currentWeekReferenceDate, maxTeachingWeek, today) {
        SchoolCalendar.semesterOn(today)?.start?.plusWeeks((selectedWeek - 1).toLong())
            ?: com.glassous.betterhrbust.core.util.TeachingWeek.mondayForWeek(
                prefs?.currentWeek ?: 1,
                prefs?.currentWeekReferenceDate.orEmpty(),
                selectedWeek,
                maxWeeks = maxTeachingWeek
            )
    }
    val selectedWeekActiveCells = remember(timetableResult, timetableOverrides, exams, selectedWeek, sectionMode, prefs, semesterScope) {
        val raw = timetableResult?.cells.orEmpty()
        TimetableOverrides.buildEffectiveTimetableCells(
            rawCells = raw,
            week = selectedWeek,
            sectionMode = sectionMode,
            overrides = timetableOverrides,
            exams = exams,
            weekForDate = prefs?.let { p -> p::teachingWeekOn },
            semesterScope = semesterScope
        ).filter { !it.isMovedOut && !it.isCancelled && AcademicParsers.isCourseActiveInWeek(it.weeks, selectedWeek) }
    }
    val daysWithCoursesInSelectedWeek = remember(selectedWeekActiveCells) {
        selectedWeekActiveCells.mapTo(HashSet()) { it.day }
    }
    val selectedWeekCourseCount = selectedWeekActiveCells.size
    val selectedDayCourseCount = remember(selectedWeekActiveCells, selectedDay) {
        selectedWeekActiveCells.count { it.day == selectedDay }
    }

    val contentActions = remember { TimetableContentActions() }
    contentActions.onCourseClick = { cell ->
        if (rescheduleMode) handleRescheduleCourseTap(cell)
        else openCourse(cell)
    }
    contentActions.onCourseLongPress = { cell ->
        if (!rescheduleMode) enterRescheduleWithCourse(cell)
    }
    contentActions.onEnterRescheduleFromDrag = { cell ->
        if (!rescheduleMode || rescheduleSource == null) {
            enterRescheduleWithCourse(cell)
        } else {
            rescheduleSource = cell
            rescheduleSourceWeek = dragTargetWeek ?: selectedWeek
        }
    }
    contentActions.onDragEdgeWeekStep = { step ->
        val base = dragTargetWeek ?: selectedWeek
        dragTargetWeek = (base + step).coerceIn(1, maxTeachingWeek)
    }
    contentActions.onDragCancelClear = { dragTargetWeek = null }
    contentActions.onQuickAdd = { day, period -> openQuickAdd(day, period) }
    contentActions.onRescheduleCellTap = { targetDay, targetPeriod ->
        val src = rescheduleSource
        if (src != null) {
            openRescheduleDialog(
                source = src,
                targetDay = targetDay,
                targetPeriod = targetPeriod,
                sourceWeek = rescheduleSourceWeek,
                targetWeek = selectedWeek
            )
        }
    }
    contentActions.onRescheduleDragDrop = { src, targetDay, targetPeriod ->
        val finalTargetWeek = dragTargetWeek ?: selectedWeek
        dragTargetWeek = null
        openRescheduleDialog(
            source = src,
            targetDay = targetDay,
            targetPeriod = targetPeriod,
            sourceWeek = rescheduleSourceWeek,
            targetWeek = finalTargetWeek
        )
        if (finalTargetWeek != selectedWeek) {
            navigateTo(finalTargetWeek, selectedDay)
        }
    }
    contentActions.onMovedOutClick = { cell -> openMovedOutReschedule(cell) }
    contentActions.onUnarrangedClick = { item ->
        closeCourse()
        detailScope = activeManualScope
        selectedUnarrangedDetail = item
    }
    contentActions.onScheduleUnarranged = { item -> openQuickAddFromUnarranged(item) }

    val lessonBackdrop = rememberLayerBackdrop()

    AdaptiveDetailLayout(
        selection = if (detailScope.matches(activeManualScope)) selectedCourseDetail ?: selectedUnarrangedDetail else null,
        modifier = modifier,
        minMain = if (isDayView || isLessonView) 420.dp else 620.dp,
        detail = { selection, inPane ->
            if (selection is TimetableCell) {
                val currentDetail = selection
                val expected = detailScope
                CourseDetailContent(
                    inPane = inPane,
                    cell = currentDetail,
                    selectedWeek = selectedWeek,
                    isDark = isDark,
                    onEditCustom = {
                        closeCourse()
                        openEditCustom(currentDetail, expected)
                    },
                    onDeleteCustom = {
                        closeCourse()
                        coroutineScope.launch {
                            if (!commitManualRemoval(expected, ManualOverrideKind.CUSTOM, currentDetail.id)) return@launch
                            finishManualEdit(expected, "已从课表移除")
                        }
                    },
                    onReschedule = {
                        closeCourse()
                        openRescheduleFromDetail(currentDetail, expected)
                    },
                    onRestoreReschedule = {
                        closeCourse()
                        coroutineScope.launch {
                            if (!commitManualRemoval(expected, ManualOverrideKind.RESCHEDULE, currentDetail.rescheduleId)) return@launch
                            finishManualEdit(expected, "已还原原排课")
                        }
                    },
                    onHideThisWeek = {
                        val weekToCancel = selectedWeek
                        closeCourse()
                        coroutineScope.launch {
                            if (!commitManualWrite(expected, ManualOverrideKind.CANCELLED, "") { scope ->
                                val match = TimetableOverrides.buildRescheduleSourceMatch(currentDetail)
                                academicRepo.upsertCancelledCourse(
                                    scope.studentId,
                                    com.glassous.betterhrbust.core.model.CancelledCourseEntry(
                                        id = "",
                                        week = weekToCancel,
                                        sourceMatch = match,
                                        reason = "本周停课",
                                        semesterId = scope.semesterId
                                    )
                                )
                            }) return@launch
                            finishManualEdit(expected, "已停课第 $weekToCancel 周该节课程")
                        }
                    },
                    onRestoreCancelled = {
                        val cancelId = currentDetail.cancelledId
                        closeCourse()
                        if (cancelId.isNotEmpty()) {
                            coroutineScope.launch {
                                if (!commitManualRemoval(expected, ManualOverrideKind.CANCELLED, cancelId)) return@launch
                                finishManualEdit(expected, "已恢复课程")
                            }
                        }
                    },
                    onDismiss = { closeCourse() }
                )
            } else if (selection is UnarrangedCourse) {
                val currentUnarrangedDetail = selection
                val expected = detailScope
                UnarrangedDetailContent(
                    inPane = inPane,
                    course = currentUnarrangedDetail,
                    examWay = remember(currentUnarrangedDetail, currentCourses) {
                        AcademicParsers.resolveExamWay(
                            courseName = currentUnarrangedDetail.courseName,
                            courseSeq = currentUnarrangedDetail.courseSeq,
                            courseId = currentUnarrangedDetail.courseId,
                            courses = currentCourses
                        )
                    },
                    isDark = isDark,
                    onSchedule = {
                        selectedUnarrangedDetail = null
                        openQuickAddFromUnarranged(currentUnarrangedDetail, expected)
                    },
                    onDismiss = { selectedUnarrangedDetail = null }
                )
            }
        }
    ) {
        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            val sharedScope = this
            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(lessonBackdrop)
                ) {
                    AnimatedVisibility(
                        visible = !isLessonView,
                        enter = expandVertically(
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f)
                        ) + fadeIn(animationSpec = GlesMotion.sharedFadeInSpec),
                        exit = shrinkVertically(
                            animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f)
                        ) + fadeOut(animationSpec = GlesMotion.sharedFadeOutSpec)
                    ) {
                        TimetableControlBar(
                            viewMode = viewMode,
                            onViewModeChange = { mode ->
                                displayModeTouched = true
                                if (mode == TimetableViewMode.LESSON) {
                                    lessonUserBrowsed = false
                                }
                                viewMode = mode
                                coroutineScope.launch { prefsManager.setTimetableViewMode(mode.name) }
                            },
                            sectionMode = sectionMode,
                            onSectionModeChange = { mode ->
                                displayModeTouched = true
                                sectionMode = mode
                                coroutineScope.launch { prefsManager.setTimetableSectionMode(mode.name) }
                            },
                            onlyCurrentWeek = onlyCurrentWeek,
                            onToggleOnlyCurrentWeek = {
                                val next = !onlyCurrentWeek
                                onlyCurrentWeek = next
                                coroutineScope.launch { prefsManager.setTimetableOnlyCurrentWeek(next) }
                            },
                            hideEmptyWeekend = hideEmptyWeekend,
                            onToggleHideEmptyWeekend = {
                                val next = !hideEmptyWeekend
                                hideEmptyWeekend = next
                                coroutineScope.launch { prefsManager.setTimetableHideEmptyWeekend(next) }
                            },
                            rescheduleMode = rescheduleMode,
                            rescheduleSource = rescheduleSource,
                            onToggleRescheduleMode = {
                                if (rescheduleMode) {
                                    rescheduleMode = false
                                    rescheduleSource = null
                                } else {
                                    closeCourse()
                                    rescheduleSource = null
                                    rescheduleMode = true
                                }
                            },
                            onClearRescheduleSource = { rescheduleSource = null },
                            onPickTargetFromBanner = {
                                rescheduleSource?.let { openRescheduleFromDetail(it) }
                            },
                            onQuickAdd = { openQuickAdd() },
                            onImportNotice = onOpenNoticeImport,
                            cancelledCourses = TimetableOverrides.scopeToSemester(timetableOverrides, activeManualScope?.semesterId).cancelledCourses,
                            onRestoreCancelled = { cancelledId ->
                                val expected = activeManualScope
                                coroutineScope.launch {
                                    if (!commitManualRemoval(expected, ManualOverrideKind.CANCELLED, cancelledId)) return@launch
                                    finishManualEdit(expected, "已恢复课程显示")
                                }
                            },
                            selectedWeek = dragTargetWeek ?: selectedWeek,
                            currentWeek = currentWeek,
                            selectedWeekStart = selectedWeekStart,
                            selectedWeekCourseCount = selectedWeekCourseCount,
                            selectedDayCourseCount = selectedDayCourseCount,
                            daysWithCourses = daysWithCoursesInSelectedWeek,
                            onPickWeek = { showWeekPicker = true },
                            onBackToNow = {
                                // 周视图与日视图共用同一回归动作：选中周与选中日一并回到当下
                                navigateTo(currentWeek, todayDay)
                            },
                            selectedDay = selectedDay,
                            todayDay = todayDay,
                            today = today,
                            onSelectDay = { day -> navigateTo(selectedWeek, day) },
                            advanceTag = when {
                                scheduleAdvance.semesterCoursesFinished && activeTeachingWeek != null -> L("本学期已结课 · 假期快乐", "Term ended · Enjoy the break")
                                !isDayView && scheduleAdvance.weekFinished && scheduleAdvance.hasNextWeek && selectedWeek == scheduleAdvance.nextWeek -> L("本周已结束 · 下周", "Week ended · Next week")
                                isDayView && scheduleAdvance.todayFinished && scheduleAdvance.tomorrowWeek == selectedWeek && selectedDay == scheduleAdvance.tomorrowDay -> L("今日已结束 · 明日", "Today ended · Tomorrow")
                                else -> null
                            },
                            sharedTransitionScope = sharedScope,
                            animatedVisibilityScope = this@AnimatedVisibility
                        )
                    }

                if (isLessonView) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        val result = timetableResult
                        val isHolidayMock = debugMockMode == com.glassous.betterhrbust.core.util.DebugScheduleMode.WINTER_HOLIDAY ||
                            debugMockMode == com.glassous.betterhrbust.core.util.DebugScheduleMode.SUMMER_HOLIDAY
                        when {
                            result == null && !isHolidayMock && (isRefreshing || isSyncing || prefs == null) ->
                                LoadingView(message = L("正在加载课表...", "Loading timetable..."))
                            result == null && !isHolidayMock -> EmptyView(
                                title = L("暂无课表数据", "No timetable data"),
                                description = emptyReason.ifEmpty { L("请切回周/日视图下拉刷新课表", "Switch to Week/Day view and pull to refresh") }
                            )
                            lessonEntries.isEmpty() -> EmptyView(
                                title = L("本学期暂无排课", "No classes this term"),
                                description = L("可点击右上角「+」手动添加实验或自定义课程", "Tap + to add a lab or custom class")
                            )
                            else -> TimetableLessonDeck(
                                entries = lessonEntries,
                                currentIndex = effectiveLessonIndex,
                                onIndexChange = { newIndex ->
                                    lessonUserBrowsed = newIndex != safeLessonInitialIndex
                                    lessonIndex = newIndex
                                },
                                today = today,
                                nowMinutes = nowMinutes,
                                currentWeek = currentWeek,
                                isDark = isDark,
                                topSafeInset = LocalTopContentInset.current + 20.dp,
                                bottomSafeInset = LocalBottomContentInset.current + 6.dp,
                                controller = lessonDeckController,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                } else {
                    AppPullToRefreshBox(
                        isRefreshing = isRefreshing || isSyncing,
                        onRefresh = { refreshAll() },
                        modifier = Modifier.weight(1f)
                    ) {
                        val result = timetableResult
                        val hasAnyData = result != null && (
                            result.cells.isNotEmpty() ||
                                result.unarranged.isNotEmpty() ||
                                TimetableOverrides.scopeToSemester(timetableOverrides, semesterScope?.semesterId).customCourses.isNotEmpty()
                            )
                        val isHolidayEgg = (prefs != null && result != null ||
                            debugMockMode == com.glassous.betterhrbust.core.util.DebugScheduleMode.WINTER_HOLIDAY ||
                            debugMockMode == com.glassous.betterhrbust.core.util.DebugScheduleMode.SUMMER_HOLIDAY) &&
                            (activeTeachingWeek == null || scheduleAdvance.semesterCoursesFinished) &&
                            !scheduleAdvance.hasUpcomingExams
                        when {
                            result == null && (isRefreshing || isSyncing || prefs == null) -> LoadingView(message = L("正在加载课表...", "Loading timetable..."))
                            result == null -> EmptyView(
                                title = L("暂无课表数据", "No timetable data"),
                                description = emptyReason.ifEmpty { L("请下拉刷新课表", "Pull down to refresh timetable") }
                            )
                            isHolidayEgg && !showSemesterTimetable -> Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 24.dp, vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Image(
                                        painter = androidx.compose.ui.res.painterResource(
                                            id = if (scheduleAdvance.isWinterHoliday) com.glassous.betterhrbust.R.drawable.holiday_winter
                                            else com.glassous.betterhrbust.R.drawable.holiday_summer
                                        ),
                                        contentDescription = if (scheduleAdvance.isWinterHoliday) L("寒假快乐", "Happy Winter Break") else L("暑假快乐", "Happy Summer Break"),
                                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                        modifier = Modifier
                                            .width(240.dp)
                                            .height(192.dp)
                                            .clip(RoundedCornerShape(24.dp))
                                    )
                                    Text(
                                        text = L("假期快乐", "Happy Break"),
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (scheduleAdvance.isWinterHoliday) L("去享受寒假吧", "Enjoy your winter break") else L("去享受暑假吧", "Enjoy your summer break"),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    FilledTonalButton(onClick = { showSemesterTimetable = true }) {
                                        Text(L("查看本学期课程表", "View Term Timetable"))
                                    }
                                }
                            }
                            !hasAnyData -> EmptyView(
                                title = L("本学期暂无排课", "No classes this term"),
                                description = L("教务系统尚未返回课程安排，可点击右上角添加实验或下拉重试", "No classes returned yet. Tap + to add one or pull to retry.")
                            )
                            else -> TimetableContent(
                                result = result,
                                overrides = timetableOverrides,
                                exams = exams,
                                currentCourses = currentCourses,
                                weekForDate = prefs?.let { p -> p::teachingWeekOn },
                                semesterScope = semesterScope,
                                semesterWeeks = maxTeachingWeek,
                                referenceWeek = prefs?.currentWeek ?: 1,
                                referenceDate = prefs?.currentWeekReferenceDate.orEmpty(),
                                viewMode = viewMode,
                                pagerState = pagerState,
                                sectionMode = sectionMode,
                                onlyCurrentWeek = onlyCurrentWeek,
                                hideEmptyWeekend = hideEmptyWeekend,
                                currentWeek = currentWeek,
                                today = today,
                                todayDay = todayDay,
                                autoShiftedNextWeek = if (!isDayView && scheduleAdvance.weekFinished && scheduleAdvance.hasNextWeek) {
                                    scheduleAdvance.nextWeek
                                } else {
                                    null
                                },
                                nowMinutes = nowMinutes,
                                isDark = isDark,
                                rescheduleMode = rescheduleMode,
                                rescheduleSource = rescheduleSource,
                                rescheduleSourceWeek = rescheduleSourceWeek,
                                dragTargetWeek = dragTargetWeek,
                                selectedCourse = selectedCourseDetail,
                                actions = contentActions
                            )
                        }
                    }
                }
            }

            val backToTargetLabel = remember(lessonEntries, lessonInitialIndex, today, nowMinutes, currentWeek) {
                val target = lessonEntries.getOrNull(lessonInitialIndex)
                when (target) {
                    is LessonTimelineEntry.Lesson -> {
                        val state = LessonTimelineBuilder.temporalStateOf(
                            lesson = target,
                            today = today,
                            now = LocalTime.of((nowMinutes / 60).coerceIn(0, 23), (nowMinutes % 60).coerceIn(0, 59)),
                            currentWeekFallback = currentWeek
                        )
                        if (state == LessonTemporalState.ONGOING) "当前" else "下节课"
                    }
                    else -> "当前"
                }
            }

            // 课视图右上角两行悬浮液态玻璃控制栏：
            // 第一行：动态「当前 / 下节课」胶囊 + 圆形「+」按钮；
            // 第二行：「周 / 日 / 课」三按钮切换；
            // 与周/日视图顶栏对应控件采用同组件共享元素过渡。
            AnimatedVisibility(
                visible = isLessonView,
                enter = fadeIn(animationSpec = GlesMotion.sharedFadeInSpec),
                exit = fadeOut(animationSpec = GlesMotion.sharedFadeOutSpec),
                modifier = Modifier
                    .align(Alignment.TopEnd)
            ) {
                LessonFloatingGlassTopBar(
                    backdrop = lessonBackdrop,
                    viewMode = viewMode,
                    onViewModeChange = { mode ->
                        displayModeTouched = true
                        viewMode = mode
                        coroutineScope.launch { prefsManager.setTimetableViewMode(mode.name) }
                    },
                    onQuickAdd = { openQuickAdd() },
                    showBackToCurrent = lessonEntries.isNotEmpty() && effectiveLessonIndex != safeLessonInitialIndex,
                    backToCurrentLabel = backToTargetLabel,
                    onBackToCurrent = { lessonDeckController.animateToIndex(safeLessonInitialIndex) },
                    sharedTransitionScope = sharedScope,
                    animatedVisibilityScope = this@AnimatedVisibility
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = LocalBottomContentInset.current + 12.dp)
            )
            }
        }
    }

    if (showWeekPicker) {
        WeekPickerSheet(
            selectedWeek = selectedWeek,
            currentWeek = currentWeek,
            maxTeachingWeek = maxTeachingWeek,
            calendarKnown = prefs?.calendarWeekCountKnown == true,
            semesterLabel = SchoolCalendar.semesterOn(today)?.label,
            onSelect = { week ->
                showWeekPicker = false
                navigateTo(week, selectedDay)
            },
            onDismiss = { showWeekPicker = false }
        )
    }

    val currentEditor = editorDraft.takeIf { editorScope.matches(activeManualScope) }
    if (currentEditor != null) {
        val expected = editorScope
        val wasEditing = isEditingCustom
        CustomCourseEditorSheet(
            initialEntry = currentEditor,
            isEditing = isEditingCustom,
            maxTeachingWeek = maxTeachingWeek,
            quickSuggestions = quickCourseSuggestions,
            saving = manualCommitInFlight,
            onSave = { saved ->
                coroutineScope.launch {
                    if (!commitManualWrite(expected, ManualOverrideKind.CUSTOM, saved.id) { scope ->
                        academicRepo.upsertCustomCourse(scope.studentId, saved.copy(semesterId = scope.semesterId))
                    }) return@launch
                    if (editorDraft == currentEditor && editorScope == expected) {
                        editorDraft = null
                        editorScope = null
                    }
                    finishManualEdit(expected, if (wasEditing) "已更新课程信息" else "已添加到第 ${saved.week} 周课表") {
                        if (saved.week != selectedWeek) navigateTo(saved.week, saved.day)
                    }
                }
            },
            onDelete = { id ->
                coroutineScope.launch {
                    if (!commitManualRemoval(expected, ManualOverrideKind.CUSTOM, id)) return@launch
                    if (editorDraft == currentEditor && editorScope == expected) {
                        editorDraft = null
                        editorScope = null
                    }
                    finishManualEdit(expected, "已从课表移除")
                }
            },
            onDismiss = { editorDraft = null; editorScope = null }
        )
    }

    val currentReschedDialog = rescheduleDialogState.takeIf { it?.editScope.matches(activeManualScope) }
    if (currentReschedDialog != null) {
        val expected = currentReschedDialog.editScope
        RescheduleCourseSheet(
            sourceWeek = currentReschedDialog.sourceWeek,
            initialTargetWeek = currentReschedDialog.targetWeek,
            maxTeachingWeek = maxTeachingWeek,
            sectionMode = sectionMode,
            sourceMatch = currentReschedDialog.sourceMatch,
            existingId = currentReschedDialog.existingId,
            initialTargetDay = currentReschedDialog.targetDay,
            initialTargetPeriod = currentReschedDialog.targetPeriod,
            initialLocation = currentReschedDialog.location,
            initialTeacher = currentReschedDialog.teacher,
            initialNote = currentReschedDialog.note,
            saving = manualCommitInFlight,
            onSave = { entry ->
                val customBase = currentReschedDialog.customEntry
                val modeAtSave = sectionMode
                coroutineScope.launch {
                    if (customBase != null) {
                        val targetW = TimetableOverrides.effectiveTargetWeek(entry)
                        val updatedCustom = customBase.copy(
                            week = targetW,
                            day = entry.targetDay,
                            timeMode = "slot",
                            slotType = entry.targetSectionMode,
                            slotPeriod = if (entry.targetSectionMode == "base") entry.targetBaseSection else entry.targetCombineSection,
                            location = entry.location,
                            teacher = entry.teacher,
                            note = entry.note
                        )
                        if (!commitManualWrite(expected, ManualOverrideKind.CUSTOM, updatedCustom.id) { scope ->
                            academicRepo.upsertCustomCourse(scope.studentId, updatedCustom.copy(semesterId = scope.semesterId))
                        }) return@launch
                        if (rescheduleDialogState == currentReschedDialog) {
                            rescheduleDialogState = null
                            rescheduleSource = null
                        }
                        finishManualEdit(expected, "已调整实验/课程位置") {
                            if (targetW != selectedWeek) navigateTo(targetW, entry.targetDay)
                        }
                    } else {
                        val stableId = currentReschedDialog.draftId.ifBlank { entry.id }
                        if (!commitManualWrite(expected, ManualOverrideKind.RESCHEDULE, stableId) { scope ->
                            academicRepo.upsertTimetableReschedule(scope.studentId, entry.copy(id = stableId, semesterId = scope.semesterId))
                        }) return@launch
                        if (rescheduleDialogState == currentReschedDialog) {
                            rescheduleDialogState = null
                            rescheduleSource = null
                        }
                        val targetW = TimetableOverrides.effectiveTargetWeek(entry)
                        val targetPeriod = if (modeAtSave == SectionMode.BASE) entry.targetBaseSection else entry.targetCombineSection
                        val daySec = TimetableOverrides.formatDaySectionLabel(entry.targetDay, targetPeriod, modeAtSave)
                        val message = if (targetW != entry.week) "已将第 ${entry.week} 周课程调至第 ${targetW} 周 $daySec"
                            else "第 ${entry.week} 周已调至 $daySec"
                        finishManualEdit(expected, message) {
                            if (targetW != entry.week && targetW != selectedWeek) navigateTo(targetW, entry.targetDay)
                        }
                    }
                }
            },
            onRestore = { id ->
                coroutineScope.launch {
                    if (!commitManualRemoval(expected, ManualOverrideKind.RESCHEDULE, id)) return@launch
                    if (rescheduleDialogState == currentReschedDialog) {
                        rescheduleDialogState = null
                        rescheduleSource = null
                    }
                    finishManualEdit(expected, "已还原原排课")
                }
            },
            onDismiss = { rescheduleDialogState = null }
        )
    }
}

/**
 * 顶部控制栏：
 * - 左侧大字号「第 X 周 ▾」标题 + 月份/本周/课数副标题，点击打开周次选择器；
 * - 右侧平滑出现的「回本周/回今天」胶囊 + 周/日分段切换 + 圆形色调「+」「设置」按钮；
 * - 按需展开的调课引导条；日视图下附加含日期与有课圆点标记的 7 日快捷条。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
private fun TimetableControlBar(
    viewMode: TimetableViewMode,
    onViewModeChange: (TimetableViewMode) -> Unit,
    sectionMode: SectionMode,
    onSectionModeChange: (SectionMode) -> Unit,
    onlyCurrentWeek: Boolean,
    onToggleOnlyCurrentWeek: () -> Unit,
    hideEmptyWeekend: Boolean,
    onToggleHideEmptyWeekend: () -> Unit,
    rescheduleMode: Boolean,
    rescheduleSource: TimetableCell?,
    onToggleRescheduleMode: () -> Unit,
    onClearRescheduleSource: () -> Unit,
    onPickTargetFromBanner: () -> Unit,
    onQuickAdd: () -> Unit,
    onImportNotice: () -> Unit,
    cancelledCourses: List<com.glassous.betterhrbust.core.model.CancelledCourseEntry>,
    onRestoreCancelled: (String) -> Unit,
    selectedWeek: Int,
    currentWeek: Int,
    selectedWeekStart: LocalDate?,
    selectedWeekCourseCount: Int,
    selectedDayCourseCount: Int,
    daysWithCourses: Set<Int>,
    onPickWeek: () -> Unit,
    onBackToNow: () -> Unit,
    selectedDay: Int,
    todayDay: Int,
    today: LocalDate = LocalDate.now(),
    onSelectDay: (Int) -> Unit,
    advanceTag: String? = null,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier
) {
    var showOptionsSheet by remember { mutableStateOf(false) }
    val isDayView = viewMode == TimetableViewMode.DAY
    val atNow = selectedWeek == currentWeek && (!isDayView || selectedDay == todayDay)
    val pillOverlayClip = remember(sharedTransitionScope) { sharedTransitionScope.OverlayClip(AppShapes.Pill) }
    val circleOverlayClip = remember(sharedTransitionScope) { sharedTransitionScope.OverlayClip(CircleShape) }
    val sharedToggleModifier = with(sharedTransitionScope) {
        Modifier.sharedBounds(
            sharedContentState = rememberSharedContentState(key = SharedKeyTopViewModeToggle),
            animatedVisibilityScope = animatedVisibilityScope,
            enter = fadeIn(animationSpec = GlesMotion.sharedFadeInSpec),
            exit = fadeOut(animationSpec = GlesMotion.sharedFadeOutSpec),
            boundsTransform = GlesMotion.sharedBoundsTransform,
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                contentScale = ContentScale.FillBounds,
                alignment = Alignment.Center
            ),
            clipInOverlayDuringTransition = pillOverlayClip,
            zIndexInOverlay = 2f
        )
    }
    val sharedQuickAddModifier = with(sharedTransitionScope) {
        Modifier.sharedBounds(
            sharedContentState = rememberSharedContentState(key = SharedKeyTopQuickAdd),
            animatedVisibilityScope = animatedVisibilityScope,
            enter = fadeIn(animationSpec = GlesMotion.sharedFadeInSpec),
            exit = fadeOut(animationSpec = GlesMotion.sharedFadeOutSpec),
            boundsTransform = GlesMotion.sharedBoundsTransform,
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                contentScale = ContentScale.Fit,
                alignment = Alignment.Center
            ),
            clipInOverlayDuringTransition = circleOverlayClip,
            zIndexInOverlay = 2f
        )
    }
    val sharedBackToNowModifier = with(sharedTransitionScope) {
        Modifier.sharedBounds(
            sharedContentState = rememberSharedContentState(key = SharedKeyTopBackToNow),
            animatedVisibilityScope = animatedVisibilityScope,
            enter = fadeIn(animationSpec = GlesMotion.sharedFadeInSpec),
            exit = fadeOut(animationSpec = GlesMotion.sharedFadeOutSpec),
            boundsTransform = GlesMotion.sharedBoundsTransform,
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                contentScale = ContentScale.FillBounds,
                alignment = Alignment.Center
            ),
            clipInOverlayDuringTransition = pillOverlayClip,
            zIndexInOverlay = 1f
        )
    }

    val subtitleEnglish = isEnglish()
    val subtitleText = remember(
        viewMode,
        selectedWeek,
        currentWeek,
        selectedDay,
        todayDay,
        selectedWeekStart,
        selectedWeekCourseCount,
        selectedDayCourseCount,
        advanceTag,
        subtitleEnglish
    ) {
        if (isDayView) {
            val date = selectedWeekStart?.plusDays((selectedDay - 1).toLong())
            val datePrefix = if (subtitleEnglish) {
                date?.format(DateTimeFormatter.ISO_LOCAL_DATE) ?: AppLocale.weekdayShort(selectedDay, true)
            } else {
                date?.format(ControlBarMonthDayFormatter) ?: DayNames[selectedDay - 1]
            }
            val dayStatus = if (selectedWeek == currentWeek && selectedDay == todayDay) {
                if (subtitleEnglish) "Today" else "今天"
            } else {
                AppLocale.weekdayShort(selectedDay, subtitleEnglish)
            }
            val parts = listOfNotNull(
                datePrefix,
                dayStatus.takeIf { it != datePrefix },
                advanceTag,
                if (selectedDayCourseCount > 0) {
                    if (subtitleEnglish) "$selectedDayCourseCount classes" else "${selectedDayCourseCount} 节课"
                } else {
                    if (subtitleEnglish) "Free" else "无课"
                }
            )
            parts.joinToString(" · ")
        } else {
            val monthPrefix = selectedWeekStart?.let {
                if (subtitleEnglish) it.format(DateTimeFormatter.ofPattern("MMM", java.util.Locale.ENGLISH))
                else "${it.monthValue}月"
            }
            val weekTag = if (selectedWeek == currentWeek) {
                if (subtitleEnglish) "Current" else "本周"
            } else {
                if (subtitleEnglish) "Other wk" else "非本周"
            }
            val countTag = if (selectedWeekCourseCount > 0) {
                if (subtitleEnglish) "$selectedWeekCourseCount classes" else "${selectedWeekCourseCount} 节课"
            } else {
                if (subtitleEnglish) "No classes" else "本周无课"
            }
            listOfNotNull(monthPrefix, weekTag, advanceTag, countTag).joinToString(" · ")
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = LocalTopContentInset.current)
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Spacer(modifier = Modifier.height(8.dp))

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                val singleRowMinWidth = 98.dp + 304.dp * fontScale
                val useTwoRow = maxWidth < singleRowMinWidth

                if (useTwoRow) {
                    // 窄屏 / 大字体双行稳定布局：首行周次 + 圆形工具，次行副标题 + 回本周 + 周/日切换；
                    // 回本周按钮出现/消失绝不挤压任何文字，也不改变控制栏总高度。
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 38.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ControlBarWeekTitleTrigger(
                                selectedWeek = selectedWeek,
                                onPickWeek = onPickWeek,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            ControlBarQuickIconButtons(
                                rescheduleMode = rescheduleMode,
                                onQuickAdd = onQuickAdd,
                                onOpenOptions = { showOptionsSheet = true },
                                quickAddModifier = sharedQuickAddModifier
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 36.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ControlBarSubtitleLine(
                                subtitleText = subtitleText,
                                isCurrentWeek = selectedWeek == currentWeek,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ControlBarBackToNowPill(
                                    visible = !atNow,
                                    isDayView = isDayView,
                                    onBackToNow = onBackToNow,
                                    pillModifier = sharedBackToNowModifier
                                )
                                SegmentedToggle(
                                    options = ViewModeOptions,
                                    selected = viewMode,
                                    onSelect = onViewModeChange,
                                    modifier = sharedToggleModifier.guideHighlight(GuidePage.TIMETABLE)
                                )
                            }
                        }
                    }
                } else {
                    // 标准手机（正常字号）与平板：单行整齐排列，右侧工具簇保持固有宽度不被挤压
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .guideHighlight(GuidePage.TIMETABLE)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onPickWeek)
                                .padding(vertical = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = AppLocale.weekLabel(selectedWeek, isEnglish()),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Default.ExpandMore,
                                    contentDescription = L("选择教学周", "Select week"),
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            ControlBarSubtitleLine(
                                subtitleText = subtitleText,
                                isCurrentWeek = selectedWeek == currentWeek
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ControlBarBackToNowPill(
                                visible = !atNow,
                                isDayView = isDayView,
                                onBackToNow = onBackToNow,
                                pillModifier = sharedBackToNowModifier
                            )
                            SegmentedToggle(
                                options = ViewModeOptions,
                                selected = viewMode,
                                onSelect = onViewModeChange,
                                modifier = sharedToggleModifier.guideHighlight(GuidePage.TIMETABLE)
                            )
                            ControlBarQuickIconButtons(
                                rescheduleMode = rescheduleMode,
                                onQuickAdd = onQuickAdd,
                                onOpenOptions = { showOptionsSheet = true },
                                quickAddModifier = sharedQuickAddModifier
                            )
                        }
                    }
                }
            }

            // 调课模式引导条（支持点击选位、长按拖拽与一键退出）
            AnimatedVisibility(
                visible = rescheduleMode,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    shape = AppShapes.InnerCard,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 2.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SwapHoriz,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (rescheduleSource == null) {
                                    L("第 $selectedWeek 周调课：轻点选课或长按拖拽", "Week $selectedWeek: tap a class or drag to move")
                                } else {
                                    L("已选「${rescheduleSource.courseName}」，轻点目标格", "Selected \"${rescheduleSource.courseName}\" — tap destination")
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (rescheduleSource != null) {
                                Text(
                                    text = L("选位置", "Pick slot"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(AppShapes.Pill)
                                        .clickable(onClick = onPickTargetFromBanner)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                                Text(
                                    text = L("重选", "Reset"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier
                                        .clip(AppShapes.Pill)
                                        .clickable(onClick = onClearRescheduleSource)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = L("退出", "Done"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .clip(AppShapes.Pill)
                                    .clickable(onClick = onToggleRescheduleMode)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // 日视图专属 7 日选择条：展示星期 + 日期号 + 有课微圆点
            AnimatedVisibility(
                visible = isDayView,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (day in 1..7) {
                        val isSelected = day == selectedDay
                        val dayDate = selectedWeekStart?.plusDays((day - 1).toLong())
                        val isToday = selectedWeek == currentWeek && day == todayDay && (dayDate == null || dayDate == today)
                        val hasCourse = day in daysWithCourses
                        val dateNum = dayDate?.dayOfMonth

                        val bgColor by animateColorAsState(
                            targetValue = when {
                                isSelected -> MaterialTheme.colorScheme.primary
                                isToday -> MaterialTheme.colorScheme.primaryContainer
                                else -> Color.Transparent
                            },
                            label = "dayStripBg"
                        )
                        val fgColor = when {
                            isSelected -> MaterialTheme.colorScheme.onPrimary
                            isToday -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSurface
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(bgColor)
                                .clickable { onSelectDay(day) }
                                .padding(vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = DayShortNames[day - 1],
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected || isToday) fgColor.copy(alpha = 0.85f)
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = dateNum?.toString() ?: "—",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                                color = fgColor
                            )
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            !hasCourse -> Color.Transparent
                                            isSelected -> MaterialTheme.colorScheme.onPrimary
                                            else -> MaterialTheme.colorScheme.primary
                                        }
                                    )
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }

    if (showOptionsSheet) {
        FloatingBottomSheet(
            onDismissRequest = { showOptionsSheet = false },
            sheetState = rememberFloatingBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            val topOptionShape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Top, insetPadding = 20.dp)
            val middleOptionShape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Middle, insetPadding = 20.dp)
            val bottomOptionShape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Bottom, insetPadding = 20.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = handleTopInset, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = L("课表显示与工具", "Display & Tools"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                // 显示偏好分组卡片
                SheetGlassSurface(
                    shape = topOptionShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // 节次显示模式
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = L("节次粒度", "Grid Granularity"),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = L("切换大节（两节合并）或小节显示", "Switch between 2-period blocks and single periods"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            SegmentedToggle(
                                options = SectionModeOptions,
                                selected = sectionMode,
                                onSelect = onSectionModeChange
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                        // 智能隐藏无课周末
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(AppShapes.InnerCard)
                                .clickable { onToggleHideEmptyWeekend() }
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = L("智能隐藏无课周末", "Hide Empty Weekends"),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = L("周六日无课时仅展示周一至周五，课程块更宽敞", "Show Mon–Fri only when weekends are free"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            LiquidGlassSwitch(
                                checked = hideEmptyWeekend,
                                onCheckedChange = { onToggleHideEmptyWeekend() }
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                        // 仅看本周课程
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(AppShapes.InnerCard)
                                .clickable { onToggleOnlyCurrentWeek() }
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = L("仅看本周课程", "Current Week Only"),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = L("隐藏非当前所选教学周的灰色课程块", "Hide dimmed courses not active this week"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            LiquidGlassSwitch(
                                checked = onlyCurrentWeek,
                                onCheckedChange = { onToggleOnlyCurrentWeek() }
                            )
                        }
                    }
                }

                // AI 通知调课 / 补课导入
                SheetGlassSurface(
                    shape = middleOptionShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(middleOptionShape)
                        .clickable {
                            showOptionsSheet = false
                            onImportNotice()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = L("打开 AI 教务助手", "Open AI Assistant"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = L("自然语言或通知截图查询课表/GPA、加课、调课与停课", "Ask in plain language or import schedule notices"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 调课模式
                SheetGlassSurface(
                    shape = middleOptionShape,
                    color = if (rescheduleMode) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLowest
                    },
                    glassAlpha = if (rescheduleMode) 0.60f else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(middleOptionShape)
                        .clickable {
                            showOptionsSheet = false
                            onToggleRescheduleMode()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (rescheduleMode) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    else MaterialTheme.colorScheme.primaryContainer
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.SwapHoriz,
                                contentDescription = null,
                                tint = if (rescheduleMode) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (rescheduleMode) L("退出调课模式", "Exit Move Mode") else L("进入调课模式", "Move Classes"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (rescheduleMode) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                            Text(
                                text = L("轻点课程或长按拖拽，临时调整第 $selectedWeek 周排课", "Tap or drag to reschedule classes for Week $selectedWeek"),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (rescheduleMode) {
                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }

                // 添加实验 / 自定义课程
                SheetGlassSurface(
                    shape = if (cancelledCourses.isEmpty()) bottomOptionShape else middleOptionShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(if (cancelledCourses.isEmpty()) bottomOptionShape else middleOptionShape)
                        .clickable {
                            showOptionsSheet = false
                            onQuickAdd()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = L("添加实验 / 自定义课程", "Add Lab / Custom Class"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = L("手动补充实验课、补课或个人日程", "Add labs, makeup classes, or personal events"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 已屏蔽课程（减课管理）
                if (cancelledCourses.isNotEmpty()) {
                    SheetGlassSurface(
                        shape = bottomOptionShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VisibilityOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = L("已停课课程 (${cancelledCourses.size} 项)", "Cancelled Classes (${cancelledCourses.size})"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            cancelledCourses.forEach { entry ->
                                val scopeText = L("第 ${entry.week} 周 · 周${entry.sourceMatch.originDay}第${entry.sourceMatch.originCombineSection}大节", "Week ${entry.week} · ${AppLocale.weekdayShort(entry.sourceMatch.originDay, true)} B${entry.sourceMatch.originCombineSection}")
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.sourceMatch.courseName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = scopeText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(onClick = { onRestoreCancelled(entry.id) }) {
                                        Text(L("恢复", "Restore"))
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

@Composable
private fun RowScope.ControlBarBackToNowPill(
    visible: Boolean,
    isDayView: Boolean,
    onBackToNow: () -> Unit,
    pillModifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandHorizontally(),
        exit = fadeOut() + shrinkHorizontally()
    ) {
        Surface(
            shape = AppShapes.Pill,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = pillModifier
                .heightIn(min = 34.dp)
                .clip(AppShapes.Pill)
                .clickable(onClick = onBackToNow)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (isDayView) L("今天", "Today") else L("本周", "Now"),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
private fun ControlBarQuickIconButtons(
    rescheduleMode: Boolean,
    onQuickAdd: () -> Unit,
    onOpenOptions: () -> Unit,
    quickAddModifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = quickAddModifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onQuickAdd)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = L("添加实验或课程", "Add lab or class"),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        Surface(
            shape = CircleShape,
            color = if (rescheduleMode) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onOpenOptions)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = L("课表显示与调课选项", "Display & tools"),
                    tint = if (rescheduleMode) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ControlBarWeekTitleTrigger(
    selectedWeek: Int,
    onPickWeek: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .guideHighlight(GuidePage.TIMETABLE)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onPickWeek)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = AppLocale.weekLabel(selectedWeek, isEnglish()),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.width(2.dp))
        Icon(
            imageVector = Icons.Default.ExpandMore,
            contentDescription = L("选择教学周", "Select week"),
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ControlBarSubtitleLine(
    subtitleText: String,
    isCurrentWeek: Boolean,
    modifier: Modifier = Modifier
) {
    Text(
        text = subtitleText,
        style = MaterialTheme.typography.labelMedium,
        color = if (isCurrentWeek) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/**
 * 课视图右上角两行悬浮液态玻璃控制栏：
 * - 第一行：滑离当前/下节课时在左侧平滑展开的动态「当前 / 下节课」胶囊 + 右侧圆形「+」新增按钮；
 * - 第二行：略微加大的「周 / 日 / 课」三按钮切换胶囊。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun LessonFloatingGlassTopBar(
    backdrop: Backdrop,
    viewMode: TimetableViewMode,
    onViewModeChange: (TimetableViewMode) -> Unit,
    onQuickAdd: () -> Unit,
    showBackToCurrent: Boolean,
    backToCurrentLabel: String,
    onBackToCurrent: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier
) {
    val pillOverlayClip = remember(sharedTransitionScope) { sharedTransitionScope.OverlayClip(AppShapes.Pill) }
    val circleOverlayClip = remember(sharedTransitionScope) { sharedTransitionScope.OverlayClip(CircleShape) }
    val sharedToggleModifier = with(sharedTransitionScope) {
        Modifier.sharedBounds(
            sharedContentState = rememberSharedContentState(key = SharedKeyTopViewModeToggle),
            animatedVisibilityScope = animatedVisibilityScope,
            enter = fadeIn(animationSpec = GlesMotion.sharedFadeInSpec),
            exit = fadeOut(animationSpec = GlesMotion.sharedFadeOutSpec),
            boundsTransform = GlesMotion.sharedBoundsTransform,
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                contentScale = ContentScale.FillBounds,
                alignment = Alignment.Center
            ),
            clipInOverlayDuringTransition = pillOverlayClip,
            zIndexInOverlay = 2f
        )
    }
    val sharedQuickAddModifier = with(sharedTransitionScope) {
        Modifier.sharedBounds(
            sharedContentState = rememberSharedContentState(key = SharedKeyTopQuickAdd),
            animatedVisibilityScope = animatedVisibilityScope,
            enter = fadeIn(animationSpec = GlesMotion.sharedFadeInSpec),
            exit = fadeOut(animationSpec = GlesMotion.sharedFadeOutSpec),
            boundsTransform = GlesMotion.sharedBoundsTransform,
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                contentScale = ContentScale.Fit,
                alignment = Alignment.Center
            ),
            clipInOverlayDuringTransition = circleOverlayClip,
            zIndexInOverlay = 2f
        )
    }
    val sharedBackToNowModifier = with(sharedTransitionScope) {
        Modifier.sharedBounds(
            sharedContentState = rememberSharedContentState(key = SharedKeyTopBackToNow),
            animatedVisibilityScope = animatedVisibilityScope,
            enter = fadeIn(animationSpec = GlesMotion.sharedFadeInSpec),
            exit = fadeOut(animationSpec = GlesMotion.sharedFadeOutSpec),
            boundsTransform = GlesMotion.sharedBoundsTransform,
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                contentScale = ContentScale.FillBounds,
                alignment = Alignment.Center
            ),
            clipInOverlayDuringTransition = pillOverlayClip,
            zIndexInOverlay = 1f
        )
    }

    Column(
        modifier = modifier
            .padding(top = LocalTopContentInset.current + 10.dp, end = 16.dp),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 第一行：左侧动态「当前 / 下节课」胶囊 + 右侧圆形「+」按钮
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(
                visible = showBackToCurrent,
                enter = fadeIn(animationSpec = spring(stiffness = 420f)) +
                    scaleIn(
                        initialScale = 0.84f,
                        transformOrigin = TransformOrigin(1f, 0.5f),
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 400f)
                    ) +
                    expandHorizontally(
                        expandFrom = Alignment.End,
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = 400f)
                    ),
                exit = fadeOut(animationSpec = spring(stiffness = 480f)) +
                    scaleOut(
                        targetScale = 0.84f,
                        transformOrigin = TransformOrigin(1f, 0.5f),
                        animationSpec = spring(stiffness = 460f)
                    ) +
                    shrinkHorizontally(
                        shrinkTowards = Alignment.End,
                        animationSpec = spring(stiffness = 460f)
                    )
            ) {
                Box(
                    modifier = sharedBackToNowModifier
                        .height(44.dp)
                        .dockGlass(backdrop = backdrop, shape = { AppShapes.Pill })
                        .clip(AppShapes.Pill)
                        .clickable(onClick = onBackToCurrent)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = backToCurrentLabel,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                }
            }

            Box(
                modifier = sharedQuickAddModifier
                    .size(44.dp)
                    .dockGlass(backdrop = backdrop, shape = { CircleShape })
                    .clip(CircleShape)
                    .clickable(onClick = onQuickAdd),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = L("添加实验或课程", "Add lab or class"),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // 第二行：略微加大的液态玻璃「周 / 日 / 课」三按钮切换
        Row(
            modifier = sharedToggleModifier
                .dockGlass(backdrop = backdrop, shape = { AppShapes.Pill })
                .clip(AppShapes.Pill)
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            ViewModeOptions.forEach { (value, label) ->
                val isSelected = value == viewMode
                val bg by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    label = "lessonGlassToggleBg"
                )
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(AppShapes.Pill)
                        .background(bg)
                        .clickable { onViewModeChange(value) }
                        .padding(horizontal = 15.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 14.5.sp,
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** 轻量分段切换：MD3E 胶囊轨道 + 动画主色滑块。 */
@Composable
private fun <T> SegmentedToggle(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(AppShapes.Pill)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(3.dp)
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            val bg by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                label = "segToggleBg"
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .clip(AppShapes.Pill)
                    .clickable { onSelect(value) }
                    .background(bg)
                    .padding(horizontal = 11.dp, vertical = 6.dp)
            )
        }
    }
}

/**
 * 课表内容区：周视图使用吸顶表头网格，日视图使用时间轴日程视图，横向翻页统一交给 [HorizontalPager]。
 */
@Composable
private fun TimetableContent(
    result: TimetableResult,
    overrides: TimetableOverridesPayload,
    exams: List<ExamItem>,
    currentCourses: List<CurrentCourseItem>,
    weekForDate: ((LocalDate) -> Int?)?,
    semesterScope: com.glassous.betterhrbust.core.util.SemesterScope?,
    semesterWeeks: Int,
    referenceWeek: Int,
    referenceDate: String,
    viewMode: TimetableViewMode,
    pagerState: PagerState,
    sectionMode: SectionMode,
    onlyCurrentWeek: Boolean,
    hideEmptyWeekend: Boolean,
    currentWeek: Int,
    today: LocalDate,
    todayDay: Int,
    autoShiftedNextWeek: Int?,
    nowMinutes: Int,
    isDark: Boolean,
    rescheduleMode: Boolean,
    rescheduleSource: TimetableCell?,
    rescheduleSourceWeek: Int,
    dragTargetWeek: Int?,
    selectedCourse: TimetableCell?,
    actions: TimetableContentActions
) {
    val isDayView = viewMode == TimetableViewMode.DAY
    var isGridDragging by remember { mutableStateOf(false) }

    // 整学期第 1 周周一仅计算一次，翻页时每页仅做 O(1) 的 plusWeeks
    val firstWeekMonday = remember(referenceWeek, referenceDate, semesterWeeks, today) {
        SchoolCalendar.semesterOn(today)?.start
            ?: com.glassous.betterhrbust.core.util.TeachingWeek.mondayForWeek(
                referenceWeek,
                referenceDate,
                1,
                maxWeeks = semesterWeeks
            )
    }

    val onCourseClick = remember(actions) { { cell: TimetableCell -> actions.onCourseClick(cell) } }
    val onCourseLongPress = remember(actions) { { cell: TimetableCell -> actions.onCourseLongPress(cell) } }
    val onEnterRescheduleFromDrag = remember(actions) { { cell: TimetableCell -> actions.onEnterRescheduleFromDrag(cell) } }
    val onDragStateChange = remember { { dragging: Boolean -> isGridDragging = dragging } }
    val onDragEdgeWeekStep = remember(actions) { { step: Int -> actions.onDragEdgeWeekStep(step) } }
    val onDragCancelClear = remember(actions) { { actions.onDragCancelClear() } }
    val onQuickAdd = remember(actions) { { day: Int, period: Int -> actions.onQuickAdd(day, period) } }
    val onRescheduleCellTap = remember(actions) { { day: Int, period: Int -> actions.onRescheduleCellTap(day, period) } }
    val onRescheduleDragDrop = remember(actions) {
        { src: TimetableCell, targetDay: Int, targetPeriod: Int ->
            actions.onRescheduleDragDrop(src, targetDay, targetPeriod)
        }
    }
    val onMovedOutClick = remember(actions) { { cell: TimetableCell -> actions.onMovedOutClick(cell) } }
    val onUnarrangedClick = remember(actions) { { item: UnarrangedCourse -> actions.onUnarrangedClick(item) } }
    val onScheduleUnarranged = remember(actions) { { item: UnarrangedCourse -> actions.onScheduleUnarranged(item) } }

    // 课表列表内部横向滑动始终只用于切周 / 切日，消费末端剩余的水平位移与速度，
    // 防止滑到第 1 周或最后一周时将外层主页面 HorizontalPager 误拖走。
    val isolateHorizontalSwipe = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset = Offset(x = available.x, y = 0f)

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                Velocity(x = available.x, y = 0f)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().nestedScroll(isolateHorizontalSwipe)) {
        val pagerWidth = maxWidth
        HorizontalPager(
            state = pagerState,
            key = { page -> page },
            verticalAlignment = Alignment.Top,
            beyondViewportPageCount = 1,
            userScrollEnabled = !isGridDragging,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val pageWeek = weekOfPage(viewMode, page)
            val displayWeek = if (!isDayView && dragTargetWeek != null) dragTargetWeek else pageWeek
            val mergedCells = remember(result.cells, overrides, exams, currentCourses, weekForDate, semesterScope, displayWeek, sectionMode) {
                AcademicParsers.enrichTimetableCredits(
                    cells = TimetableOverrides.buildEffectiveTimetableCells(
                        rawCells = result.cells,
                        week = displayWeek,
                        sectionMode = sectionMode,
                        overrides = overrides,
                        exams = exams,
                        weekForDate = weekForDate,
                        semesterScope = semesterScope
                    ),
                    courses = currentCourses
                )
            }
            val pageCells = remember(mergedCells, displayWeek, onlyCurrentWeek) {
                if (onlyCurrentWeek) {
                    mergedCells.filter { AcademicParsers.isCourseActiveInWeek(it.weeks, displayWeek) }
                } else {
                    mergedCells
                }
            }
            val weekStart = remember(firstWeekMonday, displayWeek) {
                firstWeekMonday?.plusWeeks((displayWeek - 1).toLong())
            }
            val isShiftedToNextWeek = autoShiftedNextWeek != null && displayWeek == autoShiftedNextWeek

            if (isDayView) {
                val day = dayOfPage(page)
                val dayDate = weekStart?.plusDays((day - 1).toLong())
                TimetableDayAgenda(
                    day = day,
                    date = dayDate,
                    cells = pageCells,
                    selectedWeek = displayWeek,
                    isToday = !isShiftedToNextWeek &&
                        displayWeek == currentWeek &&
                        day == todayDay &&
                        (dayDate == null || dayDate == today),
                    nowMinutes = nowMinutes,
                    isDark = isDark,
                    rescheduleMode = rescheduleMode,
                    rescheduleSource = rescheduleSource,
                    onCourseClick = onCourseClick,
                    onCourseLongPress = onCourseLongPress,
                    onQuickAdd = onQuickAdd,
                    onMovedOutClick = onMovedOutClick,
                    footerContent = {
                        if (result.unarranged.isNotEmpty()) {
                            UnarrangedList(
                                courses = result.unarranged,
                                onCourseClick = onUnarrangedClick,
                                onSchedule = onScheduleUnarranged,
                                horizontalPadding = 0.dp
                            )
                        }
                    }
                )
            } else {
                val visibleDays = remember(pageCells, hideEmptyWeekend, todayDay, displayWeek, currentWeek, rescheduleMode) {
                    resolveVisibleWeekDays(
                        cells = pageCells,
                        hideEmptyWeekend = hideEmptyWeekend,
                        todayDay = todayDay,
                        isCurrentWeek = displayWeek == currentWeek,
                        rescheduleMode = rescheduleMode
                    )
                }
                val isValidRescheduleTarget = remember(rescheduleSource, overrides, sectionMode, rescheduleSourceWeek, displayWeek) {
                    { targetDay: Int, targetPeriod: Int ->
                        val src = rescheduleSource
                        if (src == null) false
                        else {
                            val existing = overrides.reschedules.firstOrNull { it.id == src.rescheduleId }
                            val match = TimetableOverrides.buildRescheduleSourceMatch(src, existing)
                            TimetableOverrides.isDifferentRescheduleTarget(
                                match,
                                targetDay,
                                targetPeriod,
                                sectionMode,
                                sourceWeek = existing?.week ?: rescheduleSourceWeek,
                                targetWeek = displayWeek
                            )
                        }
                    }
                }
                val isValidDragTarget = remember(overrides, sectionMode, rescheduleSourceWeek, displayWeek) {
                    { src: TimetableCell, targetDay: Int, targetPeriod: Int ->
                        val existing = overrides.reschedules.firstOrNull { it.id == src.rescheduleId }
                        val match = TimetableOverrides.buildRescheduleSourceMatch(src, existing)
                        TimetableOverrides.isDifferentRescheduleTarget(
                            match,
                            targetDay,
                            targetPeriod,
                            sectionMode,
                            sourceWeek = existing?.week ?: rescheduleSourceWeek,
                            targetWeek = displayWeek
                        )
                    }
                }
                TimetableGrid(
                    availableWidth = pagerWidth,
                    cells = pageCells,
                    days = visibleDays,
                    selectedWeek = displayWeek,
                    sourceWeekForDrag = rescheduleSourceWeek,
                    maxTeachingWeek = semesterWeeks,
                    weekStart = weekStart,
                    today = today,
                    highlightToday = !isShiftedToNextWeek && displayWeek == currentWeek,
                    nowMinutes = nowMinutes,
                    sectionMode = sectionMode,
                    isDark = isDark,
                    dense = (pagerWidth - 72.dp) / visibleDays.size.coerceAtLeast(1) < 88.dp,
                    selectedCourse = selectedCourse,
                    onCourseClick = onCourseClick,
                    onCourseLongPress = onCourseLongPress,
                    onEnterRescheduleFromDrag = { cell, _ -> onEnterRescheduleFromDrag(cell) },
                    onDragStateChange = onDragStateChange,
                    onDragEdgeWeekStep = onDragEdgeWeekStep,
                    onDragCancelClear = onDragCancelClear,
                    rescheduleMode = rescheduleMode,
                    rescheduleSource = rescheduleSource,
                    isValidRescheduleTarget = isValidRescheduleTarget,
                    isValidDragTarget = isValidDragTarget,
                    onQuickAdd = onQuickAdd,
                    onRescheduleCellTap = onRescheduleCellTap,
                    onRescheduleDragDrop = { cell, _, day, period -> onRescheduleDragDrop(cell, day, period) },
                    onMovedOutClick = onMovedOutClick,
                    footerContent = {
                        if (result.unarranged.isNotEmpty()) {
                            UnarrangedList(
                                courses = result.unarranged,
                                onCourseClick = onUnarrangedClick,
                                onSchedule = onScheduleUnarranged,
                                horizontalPadding = 8.dp
                            )
                        }
                    }
                )
            }
        }
    }
}

/** 周视图页数 = 教学周数；日视图一页一天，跨周连续。 */
private fun pageCountOf(mode: TimetableViewMode, maxWeeks: Int): Int =
    if (mode == TimetableViewMode.DAY) maxWeeks * 7 else maxWeeks

/** 周次 + 星期 → 页码（0-based）。周视图按周分页，日视图按天连续分页。 */
private fun pageOf(mode: TimetableViewMode, week: Int, day: Int, maxWeeks: Int): Int {
    val weekIndex = (week - 1).coerceIn(0, maxWeeks - 1)
    return if (mode == TimetableViewMode.DAY) weekIndex * 7 + (day - 1).coerceIn(0, 6) else weekIndex
}

/** 页码 → 周次。 */
private fun weekOfPage(mode: TimetableViewMode, page: Int): Int =
    if (mode == TimetableViewMode.DAY) page / 7 + 1 else page + 1

/** 页码 → 星期（1..7，仅日视图有意义）。 */
private fun dayOfPage(page: Int): Int = page % 7 + 1

/** 未排课列表：紧凑无折叠 M3E 色调卡片，点击行可查看详情，右侧支持一键排入课表。 */
@Composable
private fun UnarrangedList(
    courses: List<UnarrangedCourse>,
    onCourseClick: (UnarrangedCourse) -> Unit,
    onSchedule: (UnarrangedCourse) -> Unit,
    horizontalPadding: androidx.compose.ui.unit.Dp = 8.dp
) {
    TonalSurfaceCard(
        shape = AppShapes.BentoCard,
        containerColor = defaultTonalCardColor(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .padding(top = 12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = L("未排课课程", "Unscheduled Courses"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = AppShapes.Pill,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = "${courses.size}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                    )
                }
            }

            courses.forEachIndexed { idx, course ->
                if (idx > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                        thickness = 0.5.dp
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onCourseClick(course) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = course.courseName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val meta = listOf(course.teacher, course.mergeClass, course.weeks)
                            .filter { it.isNotEmpty() }
                            .joinToString(" · ")
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Surface(
                        shape = AppShapes.Pill,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .clip(AppShapes.Pill)
                            .clickable { onSchedule(course) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = L("排入课表", "Schedule"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 已排课程详情 BottomSheet：采用课程动态语义色头卡 + 结构化信息面板 + 底部操作胶囊。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CourseDetailContent(
    inPane: Boolean,
    cell: TimetableCell,
    selectedWeek: Int,
    isDark: Boolean,
    onEditCustom: () -> Unit,
    onDeleteCustom: () -> Unit,
    onReschedule: () -> Unit,
    onRestoreReschedule: () -> Unit,
    onHideThisWeek: () -> Unit,
    onRestoreCancelled: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorKey = remember(cell) {
        CourseColorPalette.keyOf(
            courseName = cell.courseName,
            courseSeq = cell.courseSeq,
            courseId = cell.courseId,
            id = cell.id
        )
    }
    val active = remember(cell, selectedWeek) {
        !cell.isCancelled && AcademicParsers.isCourseActiveInWeek(cell.weeks, selectedWeek)
    }
    val colors: CourseCardColors = remember(colorKey, isDark, active) {
        CourseColorPalette.cardColors(key = colorKey, dark = isDark, muted = !active)
    }

    DetailSurface(inPane, L("课程详情", "Course Details"), onDismiss) { sheetMetrics, handleTopInset ->
        val hasBottomActions = !cell.isExam && (cell.isCustomCourse || cell.isRescheduled || cell.isCancelled || active)
        val heroShape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Top, insetPadding = 20.dp)
        val infoShape = sheetMetrics.concentricCardShape(
            if (hasBottomActions) FloatingSheetSectionPosition.Middle else FloatingSheetSectionPosition.Bottom,
            insetPadding = 20.dp
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = handleTopInset, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 顶部课程语义色焦点卡
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .sheetInnerGlass(
                        shape = heroShape,
                        tintColor = colors.container,
                        alpha = if (isDark) 0.62f else 0.68f
                    )
                    .clip(heroShape)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 28.dp, y = (-24).dp)
                        .size(116.dp)
                        .clip(AppShapes.SoftBurst)
                        .background(colors.accent.copy(alpha = if (isDark) 0.16f else 0.14f))
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DetailStatusBadge(
                            text = when {
                                cell.isExam -> L("第 $selectedWeek 周考试", "Week $selectedWeek Exam")
                                active -> L("第 $selectedWeek 周开设", "Active Week $selectedWeek")
                                else -> L("非本周课程", "Not This Week")
                            },
                            containerColor = if (active) colors.accent.copy(alpha = 0.22f) else colors.content.copy(alpha = 0.10f),
                            contentColor = colors.content
                        )
                        val extraBadge = when {
                            cell.isExam -> cell.examProperty.ifBlank { L("考试", "Exam") }
                            cell.customCategory == "lab" -> L("实验课", "Lab")
                            cell.isCustomCourse -> L("自定义", "Custom")
                            cell.isRescheduled -> L("已调课", "Moved")
                            else -> ""
                        }
                        if (extraBadge.isNotEmpty()) {
                            DetailStatusBadge(
                                text = extraBadge,
                                containerColor = colors.content.copy(alpha = 0.12f),
                                contentColor = colors.content
                            )
                        }
                    }

                    Text(
                        text = cell.courseName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.content
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocationOn,
                                contentDescription = null,
                                tint = colors.content.copy(alpha = 0.78f),
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = cell.location.ifEmpty { L("地点待定", "Room TBA") },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.content.copy(alpha = 0.9f)
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = colors.content.copy(alpha = 0.78f),
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = cell.teacher.ifEmpty { "—" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = colors.content.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }

            // 结构化信息面板
            SheetGlassSurface(
                shape = infoShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    CardDetailRow(
                        icon = Icons.Default.DateRange,
                        label = L("上课周次", "Weeks"),
                        value = cell.weeks
                    )
                    CardDetailRow(
                        icon = Icons.Default.Schedule,
                        label = if (cell.customTimeText.isNotEmpty()) L("时间安排", "Time") else L("节次安排", "Periods"),
                        value = if (cell.customTimeText.isNotEmpty()) {
                            "${cell.customTimeText}${if (cell.sectionLabel.isNotEmpty() && !cell.sectionLabel.startsWith("自定义")) " · ${cell.sectionLabel}" else ""}"
                        } else {
                            val englishSlot = isEnglish()
                            buildString {
                                if (cell.sectionLabel.isNotEmpty()) append(cell.sectionLabel)
                                CombineSlots.getOrNull(cell.sectionIndex - 1)?.let { slot ->
                                    if (isNotEmpty()) append(" · ")
                                    append(if (englishSlot) "Block ${slot.period} " else "第 ${slot.period} 大节 ").append(slotRangeText(slot))
                                }
                            }
                        }
                    )
                    if (!cell.isCustomCourse) {
                        CardDetailRow(
                            icon = Icons.Default.School,
                            label = L("学分", "Credits"),
                            value = formatCredit(cell.credit)
                        )
                        if (cell.examWay.isNotBlank()) {
                            CardDetailRow(
                                icon = Icons.AutoMirrored.Filled.FactCheck,
                                label = L("考核方式", "Assessment"),
                                value = cell.examWay
                            )
                        }
                    }
                    if (cell.isRescheduled && cell.originSummary.isNotEmpty()) {
                        CardDetailRow(
                            icon = Icons.Default.SwapHoriz,
                            label = L("原排课", "Original"),
                            value = cell.originSummary
                        )
                    }
                    if (cell.hoursType.isNotEmpty()) {
                        CardDetailRow(
                            icon = Icons.Default.Category,
                            label = L("课程类型", "Type"),
                            value = cell.hoursType
                        )
                    }
                    if (cell.note.isNotEmpty()) {
                        CardDetailRow(
                            icon = Icons.AutoMirrored.Filled.Notes,
                            label = L("备注", "Note"),
                            value = cell.note
                        )
                    }
                }
            }

            // 底部操作入口
            if (hasBottomActions) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when {
                            cell.isCustomCourse -> {
                                DetailActionChip(
                                    label = L("编辑课程", "Edit"),
                                    icon = Icons.Default.Edit,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    onClick = onEditCustom,
                                    modifier = Modifier.weight(1f)
                                )
                                DetailActionChip(
                                    label = L("删除", "Delete"),
                                    icon = Icons.Default.DeleteOutline,
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    onClick = onDeleteCustom,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            cell.isRescheduled -> {
                                DetailActionChip(
                                    label = L("修改调课", "Edit Move"),
                                    icon = Icons.Default.SwapHoriz,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    onClick = onReschedule,
                                    modifier = Modifier.weight(1f)
                                )
                                DetailActionChip(
                                    label = L("还原原排课", "Restore"),
                                    icon = Icons.Default.Refresh,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    onClick = onRestoreReschedule,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            cell.isCancelled -> {
                                DetailActionChip(
                                    label = L("恢复", "Restore"),
                                    icon = Icons.Default.Refresh,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    onClick = onRestoreCancelled,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            active -> {
                                DetailActionChip(
                                    label = L("本周调课", "Move"),
                                    icon = Icons.Default.SwapHoriz,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    onClick = onReschedule,
                                    modifier = Modifier.weight(1f)
                                )
                                DetailActionChip(
                                    label = L("本周停课", "Cancel"),
                                    icon = Icons.Default.VisibilityOff,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    onClick = onHideThisWeek,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 未排课课程详情 BottomSheet：展示课程周次、教师、合班、地点等信息，并支持一键排入课表。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnarrangedDetailContent(
    inPane: Boolean,
    course: UnarrangedCourse,
    examWay: String = "",
    isDark: Boolean,
    onSchedule: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorKey = remember(course) {
        CourseColorPalette.keyOf(
            courseName = course.courseName,
            courseSeq = course.courseSeq,
            courseId = course.courseId,
            id = null
        )
    }
    val colors: CourseCardColors = remember(colorKey, isDark) {
        CourseColorPalette.cardColors(key = colorKey, dark = isDark, muted = false)
    }

    DetailSurface(inPane, L("课程详情", "Course Details"), onDismiss) { sheetMetrics, handleTopInset ->
        val heroShape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Top, insetPadding = 20.dp)
        val infoShape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Middle, insetPadding = 20.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = handleTopInset, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .sheetInnerGlass(
                        shape = heroShape,
                        tintColor = colors.container,
                        alpha = if (isDark) 0.62f else 0.68f
                    )
                    .clip(heroShape)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 28.dp, y = (-24).dp)
                        .size(116.dp)
                        .clip(AppShapes.SoftBurst)
                        .background(colors.accent.copy(alpha = if (isDark) 0.16f else 0.14f))
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DetailStatusBadge(
                        text = L("未排课课程", "Unscheduled Courses"),
                        containerColor = colors.accent.copy(alpha = 0.22f),
                        contentColor = colors.content
                    )

                    Text(
                        text = course.courseName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.content
                    )

                    if (course.teacher.isNotEmpty() || course.location.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (course.location.isNotEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.weight(1f, fill = false)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.LocationOn,
                                        contentDescription = null,
                                        tint = colors.content.copy(alpha = 0.78f),
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = course.location,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.content.copy(alpha = 0.9f)
                                    )
                                }
                            }
                            if (course.teacher.isNotEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Person,
                                        contentDescription = null,
                                        tint = colors.content.copy(alpha = 0.78f),
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = course.teacher,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.content.copy(alpha = 0.85f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            SheetGlassSurface(
                shape = infoShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    CardDetailRow(
                        icon = Icons.Default.DateRange,
                        label = L("教学周次", "Weeks"),
                        value = course.weeks
                    )
                    if (examWay.isNotBlank()) {
                        CardDetailRow(
                            icon = Icons.AutoMirrored.Filled.FactCheck,
                            label = L("考核方式", "Assessment"),
                            value = examWay
                        )
                    }
                    if (course.mergeClass.isNotEmpty()) {
                        CardDetailRow(
                            icon = Icons.Default.Group,
                            label = L("教学班级", "Class"),
                            value = course.mergeClass
                        )
                    }
                    if (course.day.isNotEmpty()) {
                        CardDetailRow(
                            icon = Icons.Default.Schedule,
                            label = L("排课提示", "Schedule Hint"),
                            value = course.day
                        )
                    }
                    val codeSummary = listOf(course.courseId, course.courseSeq)
                        .filter { it.isNotEmpty() }
                        .joinToString(" · ")
                    if (codeSummary.isNotEmpty()) {
                        CardDetailRow(
                            icon = Icons.Default.Category,
                            label = L("课程编号", "Course Code"),
                            value = codeSummary
                        )
                    }
                }
            }

            DetailActionChip(
                label = L("排入课表", "Add to Timetable"),
                icon = Icons.Default.Add,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                onClick = onSchedule,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun DetailStatusBadge(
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
            fontWeight = FontWeight.Bold,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun DetailActionChip(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(AppShapes.Pill)
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = contentColor)
    }
}

/** 学分展示：整数不带小数尾巴；尚未同步到学分时显示破折号。 */
private fun formatCredit(credit: Double?): String {
    if (credit == null) return "—"
    val text = credit.toString()
    return if (text.endsWith(".0")) text.dropLast(2) else text
}

/** 详情面板内的信息行：图标 + 标签 + 值。 */
@Composable
private fun CardDetailRow(
    icon: ImageVector,
    label: String,
    value: String
) {
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val valueColor = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = labelColor,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            fontSize = 13.sp,
            color = labelColor,
            modifier = Modifier.width(70.dp)
        )
        Text(
            text = value.ifEmpty { "—" },
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = valueColor,
            modifier = Modifier.weight(1f)
        )
    }
}
