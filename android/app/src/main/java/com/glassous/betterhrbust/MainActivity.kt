package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.ui.components.paneOffset
import com.glassous.betterhrbust.core.ui.components.paneProgress
import com.glassous.betterhrbust.core.ui.components.paneTransform
import com.glassous.betterhrbust.core.ui.components.revealPane
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.glassous.betterhrbust.core.ui.components.LocalDetailOwner
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.draw.clip
import androidx.lifecycle.lifecycleScope
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOut
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.glassous.betterhrbust.core.model.AuthState
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.betterhrbust.core.ui.clearFocusOnTapOutside
import com.glassous.glescompose.sheet.FloatingBottomSheetHost
import com.glassous.glescompose.sheet.LocalFloatingBottomSheetHost
import com.glassous.glescompose.glass.LocalLiquidGlassEnabled
import com.glassous.glescompose.glass.LocalRootBackdrop
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetHostState
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.glassous.glescompose.navigation.LocalSecondaryActiveOriginsState
import com.glassous.glescompose.navigation.LocalSecondaryHostDepth
import com.glassous.glescompose.navigation.LocalSecondaryPageNavigator
import com.glassous.glescompose.navigation.SecondaryPageNavigator
import com.glassous.glescompose.navigation.SecondarySharedOrigin
import com.glassous.glescompose.navigation.LocalSharedTransitionScope
import com.glassous.glescompose.navigation.LocalSuppressedReturnOriginState
import com.glassous.glescompose.dialog.LiquidGlassDialogHost
import com.glassous.glescompose.dialog.LocalLiquidGlassDialogHost
import com.glassous.glescompose.dialog.rememberLiquidGlassDialogHostState
import com.glassous.glescompose.dock.NavigationDock
import com.glassous.glescompose.dock.NavigationDockDestination
import com.glassous.glescompose.dock.NavigationDockLeadingAction
import com.glassous.glescompose.navigation.SecondaryPageSurface
import com.glassous.betterhrbust.core.ui.components.AppSharedOrigin
import com.glassous.betterhrbust.core.ui.components.AssistantEdgePolicy
import com.glassous.betterhrbust.feature.settings.AssistantEdgePeek
import androidx.compose.ui.platform.LocalLayoutDirection
import com.glassous.glescompose.dock.NavigationDockDefaults
import com.glassous.glescompose.dock.navigationDockBottomMargin
import com.glassous.glescompose.dock.navigationDockInset
import com.glassous.glescompose.dock.navigationDockStartMargin
import com.glassous.glescompose.dock.navigationDockStartPadding
import com.glassous.glescompose.dock.rememberNavigationDockCollapseState
import com.glassous.glescompose.layout.isTabletDevice
import com.glassous.betterhrbust.core.ui.theme.BetterHRBUSTTheme
import com.glassous.glescompose.motion.GlesMotion
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.data.sync.AcademicSyncManager
import com.glassous.betterhrbust.feature.academic.AcademicHubScreen
import com.glassous.betterhrbust.feature.campusservices.CampusServicesScreen
import com.glassous.betterhrbust.feature.ai.AiAssistantScreen
import com.glassous.betterhrbust.feature.auth.AuthScreen
import com.glassous.betterhrbust.feature.auth.ReLoginOverlay
import com.glassous.betterhrbust.feature.auth.SessionExpiredBanner
import com.glassous.betterhrbust.feature.classrooms.ClassroomsScreen
import com.glassous.betterhrbust.feature.courselibrary.CourseLibraryScreen
import com.glassous.betterhrbust.feature.courses.CoursesScreen
import com.glassous.betterhrbust.feature.dashboard.DashboardScreen
import com.glassous.betterhrbust.feature.dashboard.LocalScenicStatusBar
import com.glassous.betterhrbust.feature.evaluation.EvaluationScreen
import com.glassous.betterhrbust.feature.elective.ElectiveScreen
import com.glassous.betterhrbust.feature.feedback.FeedbackScreen
import com.glassous.betterhrbust.feature.nativeentry.NativeEntriesScreen
import com.glassous.betterhrbust.feature.nekohub.NekoHubScreen
import com.glassous.betterhrbust.feature.onboarding.InitialAcademicSyncScreen
import com.glassous.betterhrbust.feature.onboarding.SpotlightShield
import com.glassous.betterhrbust.feature.onboarding.GuideSpotlight
import com.glassous.betterhrbust.feature.onboarding.GuideCelebration
import com.glassous.betterhrbust.feature.onboarding.GuideCelebrationTimeline
import com.glassous.betterhrbust.feature.onboarding.LocalGuideReplay
import com.glassous.betterhrbust.feature.onboarding.LocalSpotlight
import com.glassous.betterhrbust.feature.onboarding.spotlight
import com.glassous.betterhrbust.feature.onboarding.LiveGuideControls
import com.glassous.betterhrbust.feature.onboarding.LocalGuidePage
import com.glassous.betterhrbust.feature.onboarding.guideHighlight
import com.glassous.betterhrbust.feature.onboarding.manualEntryTab
import kotlin.coroutines.coroutineContext
import com.glassous.betterhrbust.feature.onboarding.GuidePage
import com.glassous.betterhrbust.feature.onboarding.GuideProgress
import com.glassous.betterhrbust.feature.oauth.ExternalOAuthDialogHost
import com.glassous.betterhrbust.feature.oauth.ExternalOAuthDialogState
import com.glassous.betterhrbust.feature.portal.PortalAllArticlesScreen
import com.glassous.betterhrbust.feature.portal.PortalAllColumn
import com.glassous.betterhrbust.feature.portal.PortalFilesScreen
import com.glassous.betterhrbust.feature.portal.PortalNewsScreen
import com.glassous.betterhrbust.feature.resources.ResourcesScreen
import com.glassous.betterhrbust.feature.profile.ProfileScreen
import com.glassous.betterhrbust.feature.program.ProgramScreen
import com.glassous.betterhrbust.feature.settings.MineScreen
import com.glassous.betterhrbust.feature.settings.AppearanceScreen
import com.glassous.betterhrbust.feature.settings.LanguageScreen
import com.glassous.betterhrbust.feature.settings.LocalAssistantAvatar
import com.glassous.betterhrbust.feature.settings.rememberAssistantAvatar
import com.glassous.betterhrbust.feature.settings.assistantDockImage
import com.glassous.betterhrbust.core.datastore.InterfacePalette
import com.glassous.betterhrbust.core.datastore.Landscape
import com.glassous.betterhrbust.core.i18n.AppLanguage
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.LocalAppLanguage
import com.glassous.betterhrbust.core.i18n.LocalResolvedLocale
import com.glassous.betterhrbust.feature.settings.OpenSourceLicensesScreen
import com.glassous.betterhrbust.feature.settings.WidgetStyleSettingsScreen
import com.glassous.betterhrbust.feature.teachingprocess.TeachingProcessScreen
import com.glassous.betterhrbust.feature.timetable.TimetableJumpRequest
import com.glassous.betterhrbust.feature.timetable.TimetableJumpSource
import com.glassous.betterhrbust.feature.timetable.TimetableScreen
import com.glassous.betterhrbust.feature.webcontainer.WebContainerScreen
import com.glassous.betterhrbust.navigation.*
import com.glassous.betterhrbust.widget.TimetableWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        val pref = AppLocale.getCachedPreference(newBase)
        super.attachBaseContext(AppLocale.wrapContext(newBase, pref))
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.glassous.betterhrbust.widget.TimetableWidgetProvider.refreshAll(this@MainActivity)
            com.glassous.betterhrbust.core.util.AppIconManager.sync(this@MainActivity)
        }
        com.glassous.betterhrbust.core.notify.ClassReminderTicker.refreshAsync(this@MainActivity)
    }

    /** 桌面小部件点击请求打开的一级 Tab 索引（null = 无待处理请求） */
    private val pendingTab = MutableStateFlow<Int?>(null)

    /** 外部浏览器通过 betterhrbust:// 唤起的 OAuth 授权链接（null = 无待处理请求） */
    private val pendingOAuthUrl = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingTab.value = intent?.requestedTab()
        pendingOAuthUrl.value = intent?.requestedOAuthUrl()

        setContent {
            val app = remember { BetterHrbustApp.instance }
            val requestedTab by pendingTab.collectAsState()
            val requestedOAuthUrl by pendingOAuthUrl.collectAsState()
            val prefs by app.preferencesManager.preferencesFlow.collectAsState(initial = null)
            // 会话状态初始为 null（尚未从 DataStore 读出）：
            // 若直接给 Unauthenticated 作为初值，会先渲染登录页再跳到首页，出现"一闪而过的登录页"
            val authState by app.authRepository.authState.collectAsState(initial = null)
            val isSessionExpired by app.authRepository.isSessionExpired.collectAsState()
            val shouldPromptReLogin by app.authRepository.shouldPromptReLogin.collectAsState()
            val sessionPromptDismissed by app.authRepository.sessionPromptDismissed.collectAsState()

            // 上课提示依赖通知权限：只在「已登录 + 开关开启 + 未授权」时申请一次，
            // 全设备通用（小米呈现为超级岛，Android 16 为实况通知，其余为普通通知）。
            val context = LocalContext.current
            var notificationPermissionAsked by remember { mutableStateOf(false) }
            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { }
            LaunchedEffect(prefs?.classIslandReminder, authState) {
                val snapshot = prefs ?: return@LaunchedEffect
                if (notificationPermissionAsked) return@LaunchedEffect
                if (!snapshot.classIslandReminder) return@LaunchedEffect
                if (authState !is AuthState.Authenticated) return@LaunchedEffect
                if (snapshot.firstRunGuideStep != null) {
                    // 首次导览用户在「上课提醒」设置中主动选择通知权限。
                    notificationPermissionAsked = true
                    return@LaunchedEffect
                }
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@LaunchedEffect
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) return@LaunchedEffect
                notificationPermissionAsked = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }

            val isSystemDark = isSystemInDarkTheme()
            val useDarkTheme = prefs?.darkTheme ?: isSystemDark

            // 系统栏图标明暗跟随应用内主题（支持与系统主题不一致的手动切换）
            val window = this@MainActivity.window
            val scenicStatusBar = remember { mutableStateOf(false) }
            val darkStatusIcons = !useDarkTheme && !scenicStatusBar.value
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = darkStatusIcons
                    isAppearanceLightNavigationBars = !useDarkTheme
                }
            }

            val appLanguage = AppLanguage.fromCode(prefs?.appLanguage ?: AppLocale.getCachedPreference(context))
            val resolvedLocale = AppLocale.resolveLocale(appLanguage.code, context)
            val localizedContext = remember(context, resolvedLocale) {
                AppLocale.wrapContextForTag(context, resolvedLocale)
            }

            val liquidGlassEnabled = !(prefs?.powerSavingMode ?: false)
            BetterHRBUSTTheme(
                darkTheme = useDarkTheme,
                interfacePalette = prefs?.interfacePalette ?: InterfacePalette.DEFAULT,
                coverSeed = prefs?.let { settings ->
                    if (settings.landscape == Landscape.CUSTOM) settings.coverSeed.takeIf { settings.monetEnabled }
                    else settings.landscape.seed.takeIf { settings.landscapeMonet }
                },
                fontScale = prefs?.fontScale ?: 1f,
                radiusScale = prefs?.radiusScale ?: 1f
            ) {
                val rootBackdrop = rememberLayerBackdrop()
                val sheetHostState = rememberFloatingBottomSheetHostState()
                val dialogHostState = rememberLiquidGlassDialogHostState()

                CompositionLocalProvider(
                    LocalAppLanguage provides appLanguage,
                    LocalResolvedLocale provides resolvedLocale,
                    LocalContext provides localizedContext,
                    androidx.activity.compose.LocalActivityResultRegistryOwner provides this@MainActivity,
                    androidx.activity.compose.LocalOnBackPressedDispatcherOwner provides this@MainActivity,
                    androidx.activity.compose.LocalActivity provides this@MainActivity,
                    LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                    LocalAssistantAvatar provides rememberAssistantAvatar(prefs),
                    LocalScenicStatusBar provides scenicStatusBar,
                    LocalLiquidGlassEnabled provides liquidGlassEnabled,
                    LocalFloatingBottomSheetHost provides sheetHostState,
                    LocalLiquidGlassDialogHost provides dialogHostState,
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .layerBackdrop(rootBackdrop)
                        ) {
                            val resolvedAuthState = authState
                            if (resolvedAuthState == null || prefs == null) {
                                // 首帧占位：仅渲染与主题一致的底色，等会话状态与偏好就绪后再决定落地页
                                // （偏好需先到位，导航坞才能按持久化的折叠态首帧落位，避免可见的二次跳动）
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(MaterialTheme.colorScheme.background)
                                )
                            } else {
                                // 只在「账号」变化时重建主界面：
                                // 同一账号的重新登录（会话恢复）不重建，否则会把用户从二级页面
                                // （如「更多 → 意见反馈」）踢回概览页，丢失页面状态。
                                // 重新登录后的数据同步由 MainAppScaffold 内的会话恢复逻辑单独负责。
                                key((resolvedAuthState as? AuthState.Authenticated)?.studentId) {
                                    MainAppScaffold(
                                        authState = resolvedAuthState,
                                        isSessionExpired = isSessionExpired,
                                        shouldPromptReLogin = shouldPromptReLogin,
                                        sessionPromptDismissed = sessionPromptDismissed,
                                        dockCollapsed = prefs?.navigationDockCollapsed ?: false,
                                        pendingTab = requestedTab,
                                        onPendingTabHandled = ::consumePendingTab,
                                        pendingOAuthUrl = requestedOAuthUrl,
                                        onPendingOAuthUrlHandled = ::consumePendingOAuthUrl
                                    )
                                }
                            }
                        }

                        CompositionLocalProvider(LocalRootBackdrop provides rootBackdrop) {
                            FloatingBottomSheetHost(hostState = sheetHostState)
                            LiquidGlassDialogHost(hostState = dialogHostState)
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingTab.value = intent.requestedTab()
        intent.requestedOAuthUrl()?.let { pendingOAuthUrl.value = it }
    }

    /** 消费一次性跳转请求：同时移除意图 extra，避免配置变更重建后再次跳转 */
    private fun consumePendingTab() {
        intent?.removeExtra(EXTRA_OPEN_TAB)
        intent?.removeExtra(com.glassous.betterhrbust.widget.TimetableWidgetProvider.OPEN_TIMETABLE)
        pendingTab.value = null
    }

    private fun consumePendingOAuthUrl() {
        if (intent?.data?.scheme.equals(com.glassous.betterhrbust.core.oauth.OAuthProtocol.SCHEME, ignoreCase = true)) {
            intent?.data = null
        }
        pendingOAuthUrl.value = null
    }

    private fun Intent.requestedOAuthUrl(): String? {
        val dataUri = data ?: return null
        return dataUri.toString().takeIf {
            dataUri.scheme.equals(com.glassous.betterhrbust.core.oauth.OAuthProtocol.SCHEME, ignoreCase = true)
        }
    }

    /** 解析小部件携带的目标 Tab；extra 缺失或越界一律忽略 */
    private fun Intent.requestedTab(): Int? = getIntExtra(EXTRA_OPEN_TAB, -1)
        .takeIf { hasExtra(EXTRA_OPEN_TAB) && it in TopLevelDestination.entries.indices }
        ?: if (getBooleanExtra(com.glassous.betterhrbust.widget.TimetableWidgetProvider.OPEN_TIMETABLE, false)) TAB_TIMETABLE else null

    companion object {
        /** 小部件点击时携带的一级 Tab 索引（见 [pendingTab]） */
        const val EXTRA_OPEN_TAB = "com.glassous.betterhrbust.extra.OPEN_TAB"

        /** 一级 Tab：课表（与 [TopLevelDestination] 顺序保持一致） */
        val TAB_TIMETABLE: Int = TopLevelDestination.TIMETABLE.ordinal
    }
}

@Composable
fun MainAppScaffold(
    authState: AuthState,
    isSessionExpired: Boolean,
    shouldPromptReLogin: Boolean = isSessionExpired,
    sessionPromptDismissed: Boolean = false,
    /** 持久化的导航坞折叠态（用户上次手动展开 / 折叠的结果） */
    dockCollapsed: Boolean = false,
    /** 桌面小部件点击请求打开的一级 Tab（null = 无请求） */
    pendingTab: Int? = null,
    /** 消费小部件跳转请求（跳转后调用，避免重复触发） */
    onPendingTabHandled: () -> Unit = {},
    /** 外部浏览器唤起的 betterhrbust:// 授权请求 */
    pendingOAuthUrl: String? = null,
    onPendingOAuthUrlHandled: () -> Unit = {}
) {
    // NavHost 会保留路由内容；用 State 转发新意图，避免闭包只保留第一次的跳转值。
    val latestRequestedTab by rememberUpdatedState(pendingTab)
    val authRepo = remember { BetterHrbustApp.instance.authRepository }
    val syncManager = remember { BetterHrbustApp.instance.syncManager }
    val updateRepo = remember { BetterHrbustApp.instance.updateRepository }
    val prefsManager = remember { BetterHrbustApp.instance.preferencesManager }
    val oauthManager = remember { BetterHrbustApp.instance.oauthManager }
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    var showReLogin by remember { mutableStateOf(false) }
    var pendingTimetableJump by remember { mutableStateOf<TimetableJumpRequest?>(null) }
    var externalOAuthState by remember { mutableStateOf<ExternalOAuthDialogState>(ExternalOAuthDialogState.Hidden) }
    var pendingOAuthForLogin by remember { mutableStateOf<com.glassous.betterhrbust.core.oauth.OAuthProtocol.AuthRequest?>(null) }
    val bannerBackdrop = rememberLayerBackdrop()
    val syncScope = rememberCoroutineScope()
    // 重新登录覆盖层：打开滑入、关闭滑出；返回交给系统默认处理
    var reLoginRendered by remember { mutableStateOf(false) }
    val reLoginSlide = remember { Animatable(1f) }

    val isAuthScreen = currentDestination?.hasRoute(AuthRoute::class) == true
    val isMainScreen = currentDestination?.hasRoute(MainRoute::class) == true ||
        currentDestination?.hasRoute(DashboardRoute::class) == true

    val startDestination: Any = if (authState is AuthState.Authenticated) {
        MainRoute
    } else {
        AuthRoute
    }

    // 版本更新检测：启动静默检查一次（按天节流，失败静默，不阻塞主流程）
    // 同时在开启「静默登录」时，后台检测会话是否过期并在必要时静默自动登录（不弹窗、最多 3 次）
    val appContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(updateRepo) {
        updateRepo.checkIfNeeded()
    }
    LaunchedEffect(authRepo) {
        authRepo.trySilentLogin(appContext)
    }

    val isSyncing by syncManager.isSyncing.collectAsState()
    val scaffoldPrefs by prefsManager.preferencesFlow.collectAsState(initial = null)
    val studentId = scaffoldPrefs?.studentId.orEmpty()
    val guideStep = scaffoldPrefs?.firstRunGuideStep
    val loginAt = scaffoldPrefs?.lastLoginAt
    val syncReport by syncManager.report.collectAsState()
    val initialReport = syncReport?.takeIf { it.loginAt == loginAt }
    val firstSyncRequired = authState is AuthState.Authenticated && GuideProgress.needsInitialSync(
        guideStep, scaffoldPrefs?.lastFullSyncDate.orEmpty(), scaffoldPrefs?.firstRunSyncAccepted == true,
        initialReport?.running == true || isSyncing
    )
    val currentFirstSyncRequired by rememberUpdatedState(firstSyncRequired)
    val currentInitialReport by rememberUpdatedState(initialReport)
    val currentSessionExpired by rememberUpdatedState(isSessionExpired)
    var cachedAt by remember(studentId, loginAt) { mutableStateOf<Long?>(null) }
    var replayStep by rememberSaveable { mutableIntStateOf(GuideProgress.COMPLETE) }
    val guidePage = if (isMainScreen && !firstSyncRequired) {
        GuidePage.entries.getOrNull(if (replayStep >= 0) replayStep else guideStep ?: -1)
    } else null
    val latestGuidePage by rememberUpdatedState(guidePage)
    var visibleGuideTab by rememberSaveable { mutableIntStateOf(-1) }
    var openedGuideEntry by rememberSaveable { mutableIntStateOf(-1) }

    fun markGuideEntryOpened(page: GuidePage) {
        if (latestGuidePage == page) openedGuideEntry = page.ordinal
    }

    LaunchedEffect(authState) {
        if (authState is AuthState.Authenticated) authRepo.checkWeeklyReLoginPrompt()
    }

    LaunchedEffect(loginAt, firstSyncRequired, isSessionExpired) {
        val snapshot = scaffoldPrefs ?: return@LaunchedEffect
        if (snapshot.studentId.isBlank()) return@LaunchedEffect
        syncManager.restoreReport(snapshot)
        if (firstSyncRequired && !isSessionExpired) syncManager.startAfterLogin(snapshot)
    }

    LaunchedEffect(loginAt, firstSyncRequired, isSyncing, initialReport) {
        val snapshot = scaffoldPrefs ?: return@LaunchedEffect
        if (isSyncing || !firstSyncRequired) return@LaunchedEffect
        cachedAt = BetterHrbustApp.instance.academicRepository.latestUsableCacheUpdate(
            snapshot.studentId, snapshot.username
        )
    }

    fun moveGuide(page: GuidePage, target: Int) {
        if (page != latestGuidePage) return
        openedGuideEntry = -1
        if (replayStep >= 0) {
            replayStep = target
        } else {
            syncScope.launch { prefsManager.updateFirstRunGuideStep(studentId, page.ordinal, target) }
        }
    }

    val latestGuideStep by rememberUpdatedState(guideStep)
    fun openGuide() {
        if (!GuideProgress.isPending(latestGuideStep)) {
            openedGuideEntry = -1
            replayStep = 0
        }
    }

    var previousSyncing by remember { mutableStateOf<Boolean?>(null) }
    var previousStudentId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(isSyncing, studentId) {
        val syncFinished = previousSyncing == true && !isSyncing
        val sessionCleared = !previousStudentId.isNullOrEmpty() && studentId.isEmpty()
        if (syncFinished || sessionCleared) TimetableWidgetUpdater.refreshAsync()
        previousSyncing = isSyncing
        previousStudentId = studentId
    }

    // 小部件跳转请求：仅在已登录时生效，未登录时丢弃（避免登录后突然跳到课表页）
    LaunchedEffect(authState, pendingTab) {
        if (pendingTab != null && authState !is AuthState.Authenticated) onPendingTabHandled()
    }

    // 会话失效提示按一周节流；仅在应提示且用户未忽略时展示顶部横幅
    val isGuideScreen = firstSyncRequired || guidePage != null
    val showSessionBanner = !isAuthScreen && !isGuideScreen && shouldPromptReLogin && !sessionPromptDismissed

    // 系统栏安全间距（dp）
    val statusBarInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // 顶部让位：会话过期横幅为悬浮提示，不影响内容布局，内容始终按状态栏让位
    val topContentInset = statusBarInset
    // 平板端导航坞竖排在左侧（见 [MainPagerScreen]），底部无需再为导航坞让位
    val isTablet = useVerticalDock()
    // 底部让位：主界面为底部导航坞让位，其它二级页面、平板端直接让位给系统导航条
    val bottomContentInset = if (isMainScreen && !isTablet) {
        navigationDockInset()
    } else {
        navigationBarInset
    }

    val spotlight = remember(guidePage, openedGuideEntry) {
        guidePage?.let { GuideSpotlight(it.manualEntryTab != null && openedGuideEntry != it.ordinal) }
    }
    CompositionLocalProvider(
        LocalGuideReplay provides (replayStep >= 0),
        LocalSpotlight provides spotlight,
        LocalTopContentInset provides topContentInset,
        LocalBottomContentInset provides bottomContentInset,
        LocalContentColor provides MaterialTheme.colorScheme.onBackground
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                // 全应用统一：点击任意非输入框区域（空白 / 按钮 / 顶部标题等）清除输入焦点、收起键盘
                .clearFocusOnTapOutside()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(bannerBackdrop)
                    // 重新登录覆盖层渲染 / 滑出期间冻结下层输入，避免触摸穿透
                    .then(if (reLoginRendered) Modifier.blockPointerInput() else Modifier)
            ) {
                NavHost(
                    navController = navController,
                    startDestination = startDestination,
                    enterTransition = {
                        fadeIn(animationSpec = tween(GlesMotion.SmoothMillis, easing = LinearEasing))
                    },
                    exitTransition = {
                        fadeOut(animationSpec = tween(GlesMotion.SmoothMillis, easing = LinearEasing))
                    },
                    popEnterTransition = {
                        fadeIn(animationSpec = tween(GlesMotion.SmoothMillis, easing = LinearEasing))
                    },
                    popExitTransition = {
                        fadeOut(animationSpec = tween(GlesMotion.SmoothMillis, easing = LinearEasing))
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f)
                        .spotlight(spotlight)
                ) {
                    composable<AuthRoute> {
                        AuthScreen(
                            onLoginSuccess = {
                                navController.navigate(MainRoute) {
                                    popUpTo(AuthRoute) { inclusive = true }
                                }
                            }
                        )
                    }

                    composable<MainRoute> {
                        val snapshot = scaffoldPrefs
                        if (snapshot != null && currentFirstSyncRequired) {
                            InitialAcademicSyncScreen(
                                report = currentInitialReport,
                                running = isSyncing || (currentInitialReport == null && !currentSessionExpired),
                                cacheUpdatedAt = cachedAt,
                                sessionExpired = currentSessionExpired,
                                onRetry = { items -> syncManager.startAfterLogin(snapshot, retry = items) },
                                onRetryAll = {
                                    syncManager.startAfterLogin(snapshot, retry = currentInitialReport?.failures?.keys
                                        ?.takeIf { it.isNotEmpty() } ?: AcademicSyncManager.Item.entries.toSet())
                                },
                                onLogin = { showReLogin = true },
                                onContinue = {
                                    syncScope.launch { prefsManager.acceptFirstRunSync(snapshot.studentId, snapshot.lastLoginAt) }
                                },
                                onCancel = syncManager::cancelLoginSync,
                                modifier = Modifier.padding(top = topContentInset, bottom = navigationBarInset)
                            )
                        } else if (snapshot != null) {
                        MainPagerWithSecondaryHost(
                            guidePage = latestGuidePage,
                            onGuideTabChanged = { visibleGuideTab = it },
                            onGuideEntryOpened = ::markGuideEntryOpened,
                            dockCollapsed = dockCollapsed,
                            navigationBarInset = navigationBarInset,
                            pendingTab = latestRequestedTab,
                            onPendingTabHandled = onPendingTabHandled,
                            pendingTimetableJump = pendingTimetableJump,
                            onTimetableJumpHandled = { pendingTimetableJump = null },
                            onNoticeImportSaved = { targetWeek, targetDay, feedback ->
                                pendingTimetableJump = TimetableJumpRequest(
                                    week = targetWeek,
                                    day = targetDay,
                                    message = feedback,
                                    animateTabSwitch = false,
                                    source = TimetableJumpSource.NOTICE_IMPORT
                                )
                            },
                            onOpenTimetableWeek = { targetWeek, targetDay ->
                                pendingTimetableJump = TimetableJumpRequest(
                                    week = targetWeek,
                                    day = targetDay,
                                    animateTabSwitch = true,
                                    source = TimetableJumpSource.DASHBOARD_PREVIEW
                                )
                            },
                            onGoLogin = { showReLogin = true },
                            onOpenFirstRunGuide = ::openGuide,
                            onLogout = {
                                navController.navigate(AuthRoute) {
                                    popUpTo(MainRoute) { inclusive = true }
                                }
                            },
                            onReLogin = {
                                navController.navigate(AuthRoute) {
                                    launchSingleTop = true
                                }
                            }
                        )
                        }
                    }

                    // 兼容旧的 DashboardRoute 目标
                    composable<DashboardRoute> {
                        MainPagerWithSecondaryHost(
                            guidePage = latestGuidePage,
                            onGuideTabChanged = { visibleGuideTab = it },
                            onGuideEntryOpened = ::markGuideEntryOpened,
                            dockCollapsed = dockCollapsed,
                            navigationBarInset = navigationBarInset,
                            pendingTab = latestRequestedTab,
                            onPendingTabHandled = onPendingTabHandled,
                            pendingTimetableJump = pendingTimetableJump,
                            onTimetableJumpHandled = { pendingTimetableJump = null },
                            onNoticeImportSaved = { targetWeek, targetDay, feedback ->
                                pendingTimetableJump = TimetableJumpRequest(
                                    week = targetWeek,
                                    day = targetDay,
                                    message = feedback,
                                    animateTabSwitch = false,
                                    source = TimetableJumpSource.NOTICE_IMPORT
                                )
                            },
                            onOpenTimetableWeek = { targetWeek, targetDay ->
                                pendingTimetableJump = TimetableJumpRequest(
                                    week = targetWeek,
                                    day = targetDay,
                                    animateTabSwitch = true,
                                    source = TimetableJumpSource.DASHBOARD_PREVIEW
                                )
                            },
                            onGoLogin = { showReLogin = true },
                            onOpenFirstRunGuide = ::openGuide,
                            onLogout = {
                                navController.navigate(AuthRoute) {
                                    popUpTo(DashboardRoute) { inclusive = true }
                                }
                            },
                            onReLogin = {
                                navController.navigate(AuthRoute) {
                                    launchSingleTop = true
                                }
                            }
                        )
                    }
                }
                var lastPage by remember { mutableStateOf(GuidePage.TIMETABLE) }
                SideEffect { if (guidePage != null) lastPage = guidePage }
                AnimatedVisibility(
                    visible = guidePage != null,
                    enter = androidx.compose.animation.expandVertically(tween(GlesMotion.ScreenMillis, easing = GlesMotion.EmphasizedDecelerate)) + fadeIn(),
                    exit = androidx.compose.animation.shrinkVertically(tween(GlesMotion.SmoothMillis, easing = GlesMotion.EmphasizedAccelerate)) + fadeOut()
                ) {
                    val page = guidePage ?: lastPage
                    val next = { moveGuide(page, GuideProgress.afterNext(page.ordinal, GuidePage.entries.size)) }
                    LiveGuideControls(
                        page = page,
                        visibleTab = visibleGuideTab,
                        entryOpened = openedGuideEntry == page.ordinal,
                        onPrevious = { moveGuide(page, page.ordinal - 1) },
                        onNext = next
                    )
                }
            }

            if (spotlight != null && GuideProgress.shouldBlockSpotlight(spotlight.blocking, spotlight.targets.isNotEmpty())) {
                SpotlightShield(spotlight, Modifier.matchParentSize())
            }

            // 会话已过期提示：悬浮在内容之上（不参与布局测量），出现 / 收起时其它区域不位移；
            // 按声明顺序位于内容之上、重新登录覆盖层之下；注入 bannerBackdrop 以支持液态玻璃采样
            CompositionLocalProvider(LocalRootBackdrop provides bannerBackdrop) {
                AnimatedVisibility(
                    visible = showSessionBanner,
                    enter = slideInVertically(animationSpec = tween(GlesMotion.SmoothMillis)) { -it } +
                        fadeIn(animationSpec = tween(GlesMotion.SmoothMillis)),
                    exit = slideOutVertically(animationSpec = tween(GlesMotion.SmoothMillis)) { -it } +
                        fadeOut(animationSpec = tween(GlesMotion.SmoothMillis)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                ) {
                    SessionExpiredBanner(
                        onReLoginClick = { showReLogin = true },
                        onDismiss = { authRepo.dismissSessionPrompt() }
                    )
                }
            }

            // 重新登录覆盖层：打开滑入、关闭滑出
            if (reLoginRendered) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { translationX = reLoginSlide.value * size.width }
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    CompositionLocalProvider(
                        // 覆盖层上方无横幅，顶部让位固定为状态栏；底部让位固定为系统导航条
                        LocalTopContentInset provides statusBarInset,
                        LocalBottomContentInset provides navigationBarInset
                    ) {
                        ReLoginOverlay(
                            onDismiss = { showReLogin = false },
                            onLoginSuccess = {
                                showReLogin = false
                            }
                        )
                    }
                }
            }
        }
    }

    // 覆盖层开合动画：打开时滑入，关闭时滑出后再卸载内容
    LaunchedEffect(showReLogin) {
        if (showReLogin) {
            reLoginRendered = true
            reLoginSlide.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 400f))
        } else if (reLoginRendered) {
            reLoginSlide.animateTo(1f, tween(ReLoginTransitionMillis))
            reLoginRendered = false
        }
    }

    // 返回键 / 手势返回：交给系统默认返回处理，覆盖层只负责滑出动画
    BackHandler(enabled = showReLogin) {
        showReLogin = false
    }

    val globalUpdateState by updateRepo.state.collectAsState()
    val showGlobalUpdateDialog by updateRepo.showGlobalPrompt.collectAsState()
    val availableUpdate = globalUpdateState as? com.glassous.betterhrbust.core.model.UpdateState.Available
    if (!isAuthScreen && !isGuideScreen && showGlobalUpdateDialog && availableUpdate != null) {
        com.glassous.betterhrbust.feature.settings.UpdateDialog(
            currentVersion = availableUpdate.currentVersion,
            latestVersion = availableUpdate.latestVersion,
            publishedDate = availableUpdate.publishedDate,
            notes = availableUpdate.notes,
            onDownload = {
                val url = availableUpdate.releaseUrl.ifBlank {
                    com.glassous.betterhrbust.data.repository.UpdateRepository.RELEASES_PAGE
                }
                runCatching {
                    appContext.startActivity(
                        android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                    )
                }
                updateRepo.dismissPrompt()
            },
            onIgnore = {
                syncScope.launch {
                    updateRepo.ignoreVersion(availableUpdate.latestVersion)
                }
            },
            onDismiss = { updateRepo.dismissPrompt() }
        )
    }

    fun startExternalOAuthVerification(req: com.glassous.betterhrbust.core.oauth.OAuthProtocol.AuthRequest) {
        pendingOAuthForLogin = null
        externalOAuthState = ExternalOAuthDialogState.Verifying(req)
        syncScope.launch {
            externalOAuthState = when (val outcome = oauthManager.verifyRequestLive(req)) {
                is com.glassous.betterhrbust.core.oauth.OAuthManager.CheckOutcome.Ready ->
                    ExternalOAuthDialogState.Consent(outcome.request, outcome.identity)
                is com.glassous.betterhrbust.core.oauth.OAuthManager.CheckOutcome.Unauthenticated ->
                    ExternalOAuthDialogState.Unauthenticated(outcome.request, outcome.detail)
                is com.glassous.betterhrbust.core.oauth.OAuthManager.CheckOutcome.UntrustedOrigin ->
                    ExternalOAuthDialogState.Error("已拦截不受信任的回调来源：${outcome.host}")
            }
        }
    }

    LaunchedEffect(pendingOAuthUrl) {
        val raw = pendingOAuthUrl ?: return@LaunchedEffect
        onPendingOAuthUrlHandled()
        com.glassous.betterhrbust.core.oauth.OAuthProtocol.parseAuthUrl(raw)
            .onSuccess { req -> startExternalOAuthVerification(req) }
            .onFailure { err ->
                externalOAuthState = ExternalOAuthDialogState.Error(
                    "无法处理外部身份认证请求：${err.message ?: "参数无效"}"
                )
            }
    }

    LaunchedEffect(authState, isSessionExpired) {
        val pending = pendingOAuthForLogin
        if (pending != null && authState is AuthState.Authenticated && !isSessionExpired) {
            startExternalOAuthVerification(pending)
        }
    }

    ExternalOAuthDialogHost(
        state = externalOAuthState,
        oauthManager = oauthManager,
        onDismiss = {
            pendingOAuthForLogin = null
            externalOAuthState = ExternalOAuthDialogState.Hidden
        },
        onGoLogin = { req ->
            pendingOAuthForLogin = req
            externalOAuthState = ExternalOAuthDialogState.Hidden
            if (authState is AuthState.Authenticated) {
                showReLogin = true
            } else {
                navController.navigate(AuthRoute) {
                    launchSingleTop = true
                }
            }
        },
        onUpdateError = { req, identity, msg ->
            externalOAuthState = ExternalOAuthDialogState.Consent(req, identity, msg)
        }
    )
}

/** 重新登录覆盖层的滑入 / 滑出时长（毫秒）。 */
private const val ReLoginTransitionMillis = 320

/** 次级页面宿主同时承载的最大层级（1 = 二级页面，2 = 二级 + 三级）。 */
private const val SecondaryHostMaxDepth = 2

// GLES computes its own start inset for tablet devices. Keep dock placement and insets in sync
// when a tablet window is resized, particularly in short freeform windows.
@Composable
private fun useVerticalDock(): Boolean {
    val window = LocalConfiguration.current
    return isTabletDevice() && window.screenWidthDp >= 600 && window.screenHeightDp >= 480
}

/** 二级页面枚举标识（支持配置变更持久化）。 */
private enum class SecondaryPageId {
    NOTICE_IMPORT,
    TEACHING_PROCESS,
    EXAM_HISTORY,
    PROGRAM,
    CLASSROOMS,
    COURSES,
    PROFILE,
    EVALUATION,
    ELECTIVE,
    RESOURCES,
    PORTAL_NEWS,
    PORTAL_FILES,
    PORTAL_ALL_NOTICES,
    PORTAL_ALL_NEWS,
    COURSE_LIBRARY,
    NATIVE_ENTRIES,
    NEKOHUB,
    FEEDBACK,
    OPEN_SOURCE_LICENSES,
    APPEARANCE,
    LANGUAGE,
    WIDGET_STYLE,
    CAMPUS_SERVICES,
    WEB_CONTAINER
}

/** 当前打开的次级页面实例（携带共享元素来源与独立会话 ID，用于 ViewModelStore 生命周期隔离）。 */
private data class SecondaryDestination(
    val id: SecondaryPageId,
    val origin: SecondarySharedOrigin?,
    val sessionKey: Long,
    val webUrl: String = "",
    val webTitle: String = ""
)

/**
 * 二级 / 三级页面栈的持久化。
 */
private val SecondaryStackSaver = listSaver<MutableList<SecondaryDestination>, Any>(
    save = { stack ->
        stack.flatMap { listOf(it.id.name, it.origin?.id ?: "", it.sessionKey, it.webUrl, it.webTitle) }
    },
    restore = { flat ->
        mutableStateListOf<SecondaryDestination>().apply {
            flat.chunked(5).forEach { chunk ->
                if (chunk.size < 3) return@forEach
                runCatching {
                    SecondaryDestination(
                        id = SecondaryPageId.valueOf(chunk[0] as String),
                        origin = (chunk[1] as String).takeIf { it.isNotEmpty() }
                            ?.let { AppSharedOrigin.valueOf(it) },
                        sessionKey = (chunk[2] as Number).toLong(),
                        webUrl = chunk.getOrNull(3) as? String ?: "",
                        webTitle = chunk.getOrNull(4) as? String ?: ""
                    )
                }.getOrNull()?.let { add(it) }
            }
        }
    }
)

/**
 * 为常驻主页上方的每个次级页面会话提供独立的 [ViewModelStore]：
 * - 跨旋转、深浅色切换、系统选图返回保留草稿（如 [NoticeImportViewModel]）；
 * - 页面关闭退场完毕后自动 [clear]，释放状态，与原 NavBackStackEntry 语义一致。
 */
internal class SecondarySessionViewModelHost : ViewModel() {
    private val stores = mutableMapOf<Long, ViewModelStore>()

    fun ownerFor(sessionKey: Long): ViewModelStoreOwner {
        val store = stores.getOrPut(sessionKey) { ViewModelStore() }
        return object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = store
        }
    }

    fun clear(sessionKey: Long) {
        stores.remove(sessionKey)?.clear()
    }

    override fun onCleared() {
        stores.values.forEach { it.clear() }
        stores.clear()
    }
}

private fun routeToSecondaryPageId(route: Any): SecondaryPageId? = when (route) {
    is NoticeImportRoute, NoticeImportRoute -> SecondaryPageId.NOTICE_IMPORT
    is TeachingProcessRoute, TeachingProcessRoute -> SecondaryPageId.TEACHING_PROCESS
    is ExamHistoryRoute, ExamHistoryRoute -> SecondaryPageId.EXAM_HISTORY
    is ProgramRoute, ProgramRoute -> SecondaryPageId.PROGRAM
    is ClassroomsRoute, ClassroomsRoute -> SecondaryPageId.CLASSROOMS
    is CoursesRoute, CoursesRoute -> SecondaryPageId.COURSES
    is ProfileRoute, ProfileRoute -> SecondaryPageId.PROFILE
    is EvaluationRoute, EvaluationRoute -> SecondaryPageId.EVALUATION
    is ElectiveRoute, ElectiveRoute -> SecondaryPageId.ELECTIVE
    is ResourcesRoute, ResourcesRoute -> SecondaryPageId.RESOURCES
    is PortalNewsRoute, PortalNewsRoute -> SecondaryPageId.PORTAL_NEWS
    is PortalFilesRoute, PortalFilesRoute -> SecondaryPageId.PORTAL_FILES
    is PortalAllNoticesRoute, PortalAllNoticesRoute -> SecondaryPageId.PORTAL_ALL_NOTICES
    is PortalAllNewsRoute, PortalAllNewsRoute -> SecondaryPageId.PORTAL_ALL_NEWS
    is CourseLibraryRoute, CourseLibraryRoute -> SecondaryPageId.COURSE_LIBRARY
    is NativeEntriesRoute, NativeEntriesRoute -> SecondaryPageId.NATIVE_ENTRIES
    is NekoHubRoute, NekoHubRoute -> SecondaryPageId.NEKOHUB
    is FeedbackRoute, FeedbackRoute -> SecondaryPageId.FEEDBACK
    is OpenSourceLicensesRoute, OpenSourceLicensesRoute -> SecondaryPageId.OPEN_SOURCE_LICENSES
    is AppearanceRoute, AppearanceRoute -> SecondaryPageId.APPEARANCE
    is LanguageSettingsRoute, LanguageSettingsRoute -> SecondaryPageId.LANGUAGE
    is WidgetStyleRoute, WidgetStyleRoute -> SecondaryPageId.WIDGET_STYLE
    is CampusServicesRoute, CampusServicesRoute -> SecondaryPageId.CAMPUS_SERVICES
    is WebContainerRoute -> SecondaryPageId.WEB_CONTAINER
    else -> null
}

/**
 * 主界面 + 次级页面共享元素承载宿主：
 * - 下层 [MainPagerScreen] 常驻组合树中，既保证预测性返回未松手拖拽时背后实时可见下层主页，
 *   又让 [SharedTransitionLayout] 在打开与松手关闭时精准匹配源卡片与标题坐标；
 * - 预测性返回分为两阶段：
 *   1. 未松手拖拽中：[PredictiveBackHandler] 仅驱动窗口左右推 + 缩小 + 圆角投影，不提前触发共享形变；
 *   2. 松手确认后：清空 [activeSecondary] 触发共享元素反向飞回原卡片与标题，同时将拖拽偏移与缩放平滑衰减至 0，
 *      实现零跳变衔接。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun MainPagerWithSecondaryHost(
    guidePage: GuidePage? = null,
    onGuideTabChanged: (Int) -> Unit,
    onGuideEntryOpened: (GuidePage) -> Unit,
    dockCollapsed: Boolean,
    navigationBarInset: Dp,
    pendingTab: Int?,
    onPendingTabHandled: () -> Unit,
    pendingTimetableJump: TimetableJumpRequest?,
    onTimetableJumpHandled: () -> Unit,
    onNoticeImportSaved: (week: Int, day: Int, feedback: String) -> Unit,
    /** 概览页本周结课后直接定位到指定教学周的课表 */
    onOpenTimetableWeek: (week: Int, day: Int) -> Unit,
    onGoLogin: () -> Unit,
    onOpenFirstRunGuide: () -> Unit,
    onLogout: () -> Unit,
    onReLogin: () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val sessionVmHost: SecondarySessionViewModelHost = viewModel()

    // 页面栈：栈底是最初打开的二级页，栈顶是当前可见页面（支持二级 → 三级）
    val secondaryStack = rememberSaveable<MutableList<SecondaryDestination>>(
        saver = SecondaryStackSaver
    ) {
        mutableStateListOf<SecondaryDestination>()
    }
    val activeSecondary = secondaryStack.lastOrNull()
    var nextSessionKey by rememberSaveable { mutableLongStateOf(1L) }
    val levelTransitionRunning = remember {
        mutableStateListOf<Boolean>().apply {
            repeat(SecondaryHostMaxDepth) { add(false) }
        }
    }
    var returningOrigin by remember { mutableStateOf<SecondarySharedOrigin?>(null) }
    val suppressedReturnOriginState = remember { mutableStateOf<SecondarySharedOrigin?>(null) }

    // 预测性返回两阶段状态：未松手时实时跟手（0f..1f），松手后与共享元素退场同步衰减至 0f
    val predictiveProgress = remember { Animatable(0f) }
    var predictiveSwipeEdge by remember { mutableIntStateOf(0) }
    val predictiveTouchY = remember { Animatable(0f) }

    /**
     * 本次预测性返回手势归属的页面会话。
     *
     * 只有它接收跟手位移与缩放：松手后栈已弹出，若把衰减中的进度也传给新栈顶（上一级），
     * 上一级会跟着缩小偏移，从而把下层主页露出来。
     */
    var predictiveOwner by remember { mutableStateOf<Long?>(null) }
    val maxVerticalFollowPx = with(density) { 20.dp.toPx() }

    fun resetPredictive() {
        predictiveOwner = null
        coroutineScope.launch {
            predictiveProgress.snapTo(0f)
            predictiveTouchY.snapTo(0f)
        }
    }

    /** 从主页打开二级页面：重置栈，避免上一次未关闭的层级残留；忽略同页面重复双击。 */
    fun openSecondary(
        id: SecondaryPageId,
        origin: SecondarySharedOrigin?,
        webUrl: String = "",
        webTitle: String = ""
    ) {
        val current = secondaryStack.singleOrNull()
        if (current != null &&
            current.id == id &&
            current.origin == origin &&
            current.webUrl == webUrl &&
            current.webTitle == webTitle
        ) {
            return
        }
        resetPredictive()
        // 若上一页面的返回弹簧仍在收尾且本次打开的是不同来源，立刻将旧返回来源脱离叠加层，
        // 避免旧卡片标题（zIndex = 1f）在新页面不透明表面（zIndex = 0.5f）上方短暂残留。
        val previousReturning = returningOrigin
        returningOrigin = null
        suppressedReturnOriginState.value = previousReturning?.takeIf { it != origin }
        secondaryStack.clear()
        secondaryStack.add(
            SecondaryDestination(
                id = id,
                origin = origin,
                sessionKey = nextSessionKey++,
                webUrl = webUrl,
                webTitle = webTitle
            )
        )
    }

    var appliedGuideStep by rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(guidePage) {
        val step = guidePage?.ordinal ?: -1
        if (appliedGuideStep == step) return@LaunchedEffect
        val previousStep = appliedGuideStep
        appliedGuideStep = step
        if (step >= 0 || previousStep >= 0) {
            resetPredictive()
            secondaryStack.clear()
        }
    }

    /** 从二级页面打开三级页面：压栈，返回时回到上一级；受最大栈深与防重入保护。 */
    fun pushSecondary(
        id: SecondaryPageId,
        origin: SecondarySharedOrigin?,
        webUrl: String = "",
        webTitle: String = ""
    ) {
        if (secondaryStack.size >= SecondaryHostMaxDepth) return
        val top = secondaryStack.lastOrNull()
        if (top != null &&
            top.id == id &&
            top.origin == origin &&
            top.webUrl == webUrl &&
            top.webTitle == webTitle
        ) {
            return
        }
        resetPredictive()
        val previousReturning = returningOrigin
        returningOrigin = null
        suppressedReturnOriginState.value = previousReturning?.takeIf { it != origin }
        secondaryStack.add(
            SecondaryDestination(
                id = id,
                origin = origin,
                sessionKey = nextSessionKey++,
                webUrl = webUrl,
                webTitle = webTitle
            )
        )
    }

    /** 仅替换栈顶页面（保留下层父页面，如三级 Web 容器内硬切预设路由时仍保留二级校园服务页）。 */
    fun replaceTopSecondary(
        id: SecondaryPageId,
        origin: SecondarySharedOrigin?,
        webUrl: String = "",
        webTitle: String = ""
    ) {
        if (secondaryStack.isEmpty()) {
            openSecondary(id = id, origin = origin, webUrl = webUrl, webTitle = webTitle)
            return
        }
        val top = secondaryStack.last()
        if (top.id == id &&
            top.origin == origin &&
            top.webUrl == webUrl &&
            top.webTitle == webTitle
        ) {
            return
        }
        resetPredictive()
        val previousReturning = returningOrigin
        returningOrigin = null
        suppressedReturnOriginState.value = previousReturning?.takeIf { it != origin }
        secondaryStack[secondaryStack.lastIndex] = SecondaryDestination(
            id = id,
            origin = origin,
            sessionKey = nextSessionKey++,
            webUrl = webUrl,
            webTitle = webTitle
        )
    }

    /** 关闭栈顶页面：多级时回到上一级，只有一层时回到主页。 */
    fun closeSecondary(fromPredictive: Boolean = false) {
        if (secondaryStack.isEmpty()) return
        val popped = secondaryStack.removeAt(secondaryStack.lastIndex)
        returningOrigin = popped.origin
        suppressedReturnOriginState.value = null
        if (fromPredictive) {
            coroutineScope.launch {
                val fadeProgress = launch {
                    predictiveProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(
                            durationMillis = GlesMotion.SecondaryExitMillis,
                            easing = GlesMotion.StandardEasing
                        )
                    )
                }
                val fadeTouch = launch {
                    predictiveTouchY.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(
                            durationMillis = GlesMotion.SecondaryExitMillis,
                            easing = GlesMotion.StandardEasing
                        )
                    )
                }
                fadeProgress.join()
                fadeTouch.join()
                predictiveOwner = null
            }
        } else {
            predictiveOwner = null
            coroutineScope.launch {
                predictiveProgress.snapTo(0f)
                predictiveTouchY.snapTo(0f)
            }
        }
    }

    /** 一次性关闭全部次级页面（用于小部件直接跳回一级 Tab）。 */
    fun closeAllSecondary() {
        if (secondaryStack.isEmpty()) return
        resetPredictive()
        returningOrigin = null
        suppressedReturnOriginState.value = null
        secondaryStack.clear()
    }

    // 供二级页面内部打开三级页面 / 同层替换使用
    val secondaryNavigator = remember {
        SecondaryPageNavigator(
            push = { route, origin ->
                val webRoute = route as? WebContainerRoute
                routeToSecondaryPageId(route)?.let {
                    pushSecondary(
                        id = it,
                        origin = origin,
                        webUrl = webRoute?.url.orEmpty(),
                        webTitle = webRoute?.title.orEmpty()
                    )
                }
            },
            replace = { route, origin ->
                val webRoute = route as? WebContainerRoute
                routeToSecondaryPageId(route)?.let {
                    openSecondary(
                        id = it,
                        origin = origin,
                        webUrl = webRoute?.url.orEmpty(),
                        webTitle = webRoute?.title.orEmpty()
                    )
                }
            },
            replaceTop = { route, origin ->
                val webRoute = route as? WebContainerRoute
                routeToSecondaryPageId(route)?.let {
                    replaceTopSecondary(
                        id = it,
                        origin = origin,
                        webUrl = webRoute?.url.orEmpty(),
                        webTitle = webRoute?.title.orEmpty()
                    )
                }
            },
            pop = { closeSecondary() }
        )
    }

    // 桌面小部件点击跳转一级 Tab 时，自动收起全部次级页面（包含三级页）
    LaunchedEffect(pendingTab) {
        if (pendingTab != null && activeSecondary != null) {
            closeAllSecondary()
        }
    }

    // 下层主页景深缩放与遮罩：动画 State 与预测性返回进度仅在 graphicsLayer / drawWithContent 中读取，
    // 避免二级页进出与拖拽期间每帧触发 MainPagerWithSecondaryHost 与 MainPagerScreen 全量重组。
    val windowWidth = LocalConfiguration.current.screenWidthDp.dp
    val canSplit = guidePage == null && useVerticalDock() && windowWidth >= 1000.dp
    fun isPane(page: SecondaryDestination?): Boolean = canSplit && when (page?.id) {
        SecondaryPageId.PROFILE, SecondaryPageId.APPEARANCE,
        SecondaryPageId.LANGUAGE,
        SecondaryPageId.WIDGET_STYLE, SecondaryPageId.OPEN_SOURCE_LICENSES -> true
        else -> false
    }
    val firstPage = secondaryStack.firstOrNull()
    val split = isPane(firstPage)
    // 退场时栈顶已弹出，仍以原宽度绘制离场页面，直到同一转场释放它的会话。
    val firstLevel = updateTransition(firstPage, label = "secondaryPageHost0")
    val paneProgress = firstLevel.paneProgress(::isPane)
    val paneWidth = if (canSplit) (windowWidth * 0.53f).coerceAtMost(760.dp) else 0.dp
    val hasActiveSecondary = activeSecondary != null && (!split || secondaryStack.size > 1)
    val baseBackdropDepthState = animateFloatAsState(
        targetValue = if (hasActiveSecondary) 1f else 0f,
        animationSpec = tween(
            durationMillis = GlesMotion.SecondaryExitMillis,
            easing = GlesMotion.StandardEasing
        ),
        label = "mainBackdropDepth"
    )
    val latestOnGuideEntryOpened by rememberUpdatedState(onGuideEntryOpened)
    val currentGuidePage by rememberUpdatedState(guidePage)
    val onOpenSecondaryFromMain = remember {
        { route: Any, origin: SecondarySharedOrigin? ->
            val webRoute = route as? WebContainerRoute
            routeToSecondaryPageId(route)?.let { id ->
                val entry = when (id) {
                    SecondaryPageId.EVALUATION -> GuidePage.EVALUATION
                    SecondaryPageId.NEKOHUB -> GuidePage.NEKOHUB
                    else -> null
                }
                val guidedEntry = entry?.takeIf { it == currentGuidePage }
                // The guide may change the source scroll position while a page is leaving.
                // Use the existing standalone transition for these guided opens.
                openSecondary(
                    id = id,
                    origin = if (guidedEntry != null) null else origin,
                    webUrl = webRoute?.url.orEmpty(),
                    webTitle = webRoute?.title.orEmpty()
                )
                guidedEntry?.let(latestOnGuideEntryOpened)
            }
            Unit
        }
    }
    val onOpenNoticeImportFromMain = remember {
        { origin: SecondarySharedOrigin? ->
            openSecondary(SecondaryPageId.NOTICE_IMPORT, origin)
        }
    }

    val activeOriginsState = remember(split) {
        derivedStateOf {
            secondaryStack.drop(if (split) 1 else 0).mapNotNull { it.origin }.toSet()
        }
    }

    SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
        val sharedTransitionActive by remember {
            derivedStateOf { this@SharedTransitionLayout.isTransitionActive }
        }
        val anyLevelRunning by remember {
            derivedStateOf { levelTransitionRunning.any { it } }
        }
        LaunchedEffect(sharedTransitionActive, anyLevelRunning) {
            if (!sharedTransitionActive && !anyLevelRunning) {
                returningOrigin = null
                suppressedReturnOriginState.value = null
            }
        }
        // 仅在返回收尾动画进行中且尚未抑制时，监听真正超过 touchSlop 的滑动意图：
        // - 普通点击（ACTION_DOWN → ACTION_UP，未拖动）绝不触发抑制，保证连续快速点击卡片开启动画 100% 生效；
        // - 一旦开始滑动列表，仅将正在返回的那 1 个 origin 脱离 sharedBounds，1 帧内结束退场并立刻自动复位。
        val activeReturningOrigin by rememberUpdatedState(
            returningOrigin.takeIf {
                it != null && suppressedReturnOriginState.value == null && (sharedTransitionActive || anyLevelRunning)
            }
        )

        CompositionLocalProvider(
            LocalSharedTransitionScope provides this,
            LocalSecondaryActiveOriginsState provides activeOriginsState,
            LocalSecondaryPageNavigator provides secondaryNavigator,
            LocalSuppressedReturnOriginState provides suppressedReturnOriginState,
            LocalSecondaryHostDepth provides 0
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .detectDragWithoutConsuming {
                        activeReturningOrigin?.let { targetOrigin ->
                            suppressedReturnOriginState.value = targetOrigin
                        }
                    }
            ) {
                // 下层常驻主页
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val depth = (baseBackdropDepthState.value * (1f - predictiveProgress.value * 0.72f))
                                .coerceIn(0f, 1f)
                            val scale = 1f - 0.04f * depth
                            scaleX = scale
                            scaleY = scale
                        }
                        .drawWithContent {
                            drawContent()
                            val depth = (baseBackdropDepthState.value * (1f - predictiveProgress.value * 0.72f))
                                .coerceIn(0f, 1f)
                            if (depth > 0.005f) {
                                drawRect(Color.Black.copy(alpha = 0.18f * depth))
                            }
                        }
                        .then(
                            if (hasActiveSecondary || guidePage != null && levelTransitionRunning.any { it })
                                Modifier.blockPointerInput()
                            else Modifier
                        )
                ) {
                    CompositionLocalProvider(
                        LocalSpotlight provides LocalSpotlight.current.takeUnless { hasActiveSecondary }
                    ) {
                        MainPagerScreen(
                            activePageModifier = Modifier.revealPane(paneWidth, paneProgress),
                            onChangePaneTab = if (split) ({ closeSecondary() }) else null,
                            guidePage = guidePage,
                            suppressEdgeAssistant = activeSecondary != null || levelTransitionRunning.any { it },
                            onGuideTabChanged = onGuideTabChanged,
                            onGuideEntryOpened = onGuideEntryOpened,
                            onOpenFirstRunGuide = onOpenFirstRunGuide,
                            onOpenSecondary = onOpenSecondaryFromMain,
                            dockCollapsed = dockCollapsed,
                            pendingTab = pendingTab,
                            onPendingTabHandled = onPendingTabHandled,
                            pendingTimetableJump = pendingTimetableJump,
                            onTimetableJumpHandled = onTimetableJumpHandled,
                            onOpenNoticeImport = onOpenNoticeImportFromMain,
                            onOpenTimetableWeek = onOpenTimetableWeek,
                            onLogout = onLogout,
                            onReLogin = onReLogin
                        )
                    }
                }

                // 两阶段预测性返回手势监听：位于次级页面内容之前，确保页面内部 BackHandler（如评教中/保存中）优先
                PredictiveBackHandler(enabled = activeSecondary != null) { progressFlow ->
                    var initialTouchY: Float? = null
                    try {
                        progressFlow.collect { backEvent ->
                            val startY = initialTouchY ?: backEvent.touchY.also { initialTouchY = it }
                            if (predictiveOwner == null) {
                                predictiveOwner = activeSecondary?.sessionKey
                            }
                            predictiveSwipeEdge = backEvent.swipeEdge
                            val eased = GlesMotion.predictiveBackDecelerate(backEvent.progress)
                            predictiveProgress.snapTo(eased)
                            val deltaY = ((backEvent.touchY - startY) * 0.08f)
                                .coerceIn(-maxVerticalFollowPx, maxVerticalFollowPx)
                            predictiveTouchY.snapTo(deltaY)
                        }
                        // 松手确认：触发共享元素反向收折并平滑衰减拖拽变换
                        closeSecondary(fromPredictive = true)
                    } catch (_: CancellationException) {
                        // 划回取消：弹性恢复全屏，并在回弹结束后释放手势归属
                        val cancelledOwner = predictiveOwner
                        coroutineScope.launch {
                            val resetProgress = launch { predictiveProgress.animateTo(0f, GlesMotion.springGentle) }
                            val resetTouch = launch { predictiveTouchY.animateTo(0f, GlesMotion.springGentle) }
                            resetProgress.join()
                            resetTouch.join()
                            if (predictiveOwner == cancelledOwner) {
                                predictiveOwner = null
                            }
                        }
                    }
                }

                // 各层级页面内容：二级与三级共用同一张分发表
                val renderPage: @Composable (SecondaryDestination) -> Unit = { page ->
                    when (page.id) {
                        SecondaryPageId.NOTICE_IMPORT -> AiAssistantScreen(
                            onBack = { closeSecondary() },
                            onJumpToTimetable = { targetWeek, targetDay, feedback ->
                                onNoticeImportSaved(targetWeek, targetDay, feedback)
                                closeSecondary()
                            }
                        )
                        SecondaryPageId.TEACHING_PROCESS -> TeachingProcessScreen(
                            onBack = { closeSecondary() }
                        )
                        SecondaryPageId.EXAM_HISTORY -> com.glassous.betterhrbust.feature.exams.ExamHistoryScreen(
                            onBack = { closeSecondary() }
                        )
                        SecondaryPageId.PROGRAM -> ProgramScreen(
                            onBack = { closeSecondary() }
                        )
                        SecondaryPageId.CLASSROOMS -> ClassroomsScreen(
                            onBack = { closeSecondary() }
                        )
                        SecondaryPageId.COURSES -> CoursesScreen(
                            onBack = { closeSecondary() },
                            onOpenResources = { pushSecondary(SecondaryPageId.RESOURCES, null) }
                        )
                        SecondaryPageId.PROFILE -> ProfileScreen(
                            onBack = { closeSecondary() }
                        )
                        SecondaryPageId.EVALUATION -> CompositionLocalProvider(
                            LocalGuidePage provides guidePage.takeIf { activeSecondary?.sessionKey == page.sessionKey }
                        ) {
                            EvaluationScreen(onBack = { closeSecondary() })
                        }
                        SecondaryPageId.ELECTIVE -> ElectiveScreen(
                            onBack = { closeSecondary() },
                            onOpenWeb = { url, title ->
                                openSecondary(SecondaryPageId.WEB_CONTAINER, null, webUrl = url, webTitle = title)
                            }
                        )
                        SecondaryPageId.RESOURCES -> ResourcesScreen(
                            onBack = { closeSecondary() }
                        )
                        SecondaryPageId.PORTAL_NEWS -> PortalNewsScreen(
                            onBack = { closeSecondary() },
                            onOpenFiles = {
                                openSecondary(SecondaryPageId.PORTAL_FILES, null)
                            }
                        )
                        SecondaryPageId.PORTAL_FILES -> PortalFilesScreen(
                            onBack = { closeSecondary() },
                            onOpenNews = {
                                openSecondary(SecondaryPageId.PORTAL_NEWS, null)
                            }
                        )
                        SecondaryPageId.PORTAL_ALL_NOTICES -> PortalAllArticlesScreen(
                            column = PortalAllColumn.NOTICES,
                            onBack = { closeSecondary() }
                        )
                        SecondaryPageId.PORTAL_ALL_NEWS -> PortalAllArticlesScreen(
                            column = PortalAllColumn.NEWS,
                            onBack = { closeSecondary() }
                        )
                        SecondaryPageId.COURSE_LIBRARY -> CourseLibraryScreen(
                            onBack = { closeSecondary() }
                        )
                        SecondaryPageId.NATIVE_ENTRIES -> NativeEntriesScreen(
                            onBack = { closeSecondary() }
                        )
                        SecondaryPageId.NEKOHUB -> CompositionLocalProvider(
                            LocalGuidePage provides guidePage.takeIf { activeSecondary?.sessionKey == page.sessionKey }
                        ) {
                            NekoHubScreen(
                                onBack = { closeSecondary() },
                                onGoLogin = onGoLogin,
                                onReLogin = onReLogin
                            )
                        }
                        SecondaryPageId.FEEDBACK -> FeedbackScreen(
                            onBack = { closeSecondary() },
                            onGoLogin = onGoLogin
                        )
                        SecondaryPageId.OPEN_SOURCE_LICENSES -> OpenSourceLicensesScreen(
                            onBack = { closeSecondary() }
                        )
                        SecondaryPageId.APPEARANCE -> AppearanceScreen(onBack = { closeSecondary() })
                        SecondaryPageId.LANGUAGE -> LanguageScreen(onBack = { closeSecondary() })
                        SecondaryPageId.WIDGET_STYLE -> WidgetStyleSettingsScreen(
                            onBack = { closeSecondary() }
                        )
                        SecondaryPageId.CAMPUS_SERVICES -> CampusServicesScreen(
                            onBack = { closeSecondary() }
                        )
                        SecondaryPageId.WEB_CONTAINER -> WebContainerScreen(
                            url = page.webUrl,
                            title = page.webTitle,
                            onBack = { closeSecondary() }
                        )
                    }
                }

                // 次级页面承载层：每个栈位一个独立的 AnimatedContent。
                //
                // 不能用单个 AnimatedContent 以「栈顶」为 target：压栈时父页面会被移出组合，
                // 返回时重新组合（滚动位置丢失、数据重新加载），退场期间叠层半透明还会透出主页。
                // 按栈位分层后，父页面常驻在下方且 target 不变，只有新栈位播放进入 / 退出动画。
                repeat(SecondaryHostMaxDepth) { level ->
                    val levelTransition = if (level == 0) firstLevel else updateTransition(
                        targetState = secondaryStack.getOrNull(level),
                        label = "secondaryPageHost$level"
                    )
                    LaunchedEffect(levelTransition.isRunning) {
                        levelTransitionRunning[level] = levelTransition.isRunning
                    }

                    levelTransition.AnimatedContent(
                        transitionSpec = {
                            // 每层独立转场：null → page 进入，page → null 退出。
                            // 绑定共享来源时，外层不再叠额外的 fadeIn/fadeOut，交叉淡入淡出与形变完全由 sharedBounds 统一驱动；
                            // 这样既避免双重 Alpha 叠加，也确保在滑动抑制移除 sharedBounds 时能在 1 帧内立即结束退场。
                            val entering = targetState
                            val exiting = initialState
                            if (level == 0 && (isPane(entering) || isPane(exiting))) {
                                return@AnimatedContent paneTransform(isPane(entering) && isPane(exiting)).using(null)
                            }

                            val enterAnim = when {
                                entering == null || entering.origin != null -> EnterTransition.None
                                else -> scaleIn(
                                    initialScale = 0.92f,
                                    transformOrigin = TransformOrigin(0.5f, 0.45f),
                                    animationSpec = tween(
                                        durationMillis = GlesMotion.SecondaryEnterMillis,
                                        easing = GlesMotion.EmphasizedDecelerate
                                    )
                                ) + slideIn(
                                    animationSpec = tween(
                                        durationMillis = GlesMotion.SecondaryEnterMillis,
                                        easing = GlesMotion.EmphasizedDecelerate
                                    )
                                ) { fullSize -> IntOffset(x = 0, y = fullSize.height / 14) } + fadeIn(
                                    animationSpec = tween(220, easing = LinearEasing)
                                )
                            }

                            val exitAnim = when {
                                exiting == null || exiting.origin != null -> ExitTransition.None
                                else -> scaleOut(
                                    targetScale = 0.90f,
                                    transformOrigin = TransformOrigin(0.5f, 0.5f),
                                    animationSpec = tween(
                                        durationMillis = GlesMotion.SecondaryExitMillis,
                                        easing = GlesMotion.StandardEasing
                                    )
                                ) + fadeOut(
                                    animationSpec = tween(
                                        durationMillis = GlesMotion.SecondaryExitMillis,
                                        easing = GlesMotion.StandardEasing
                                    )
                                )
                            }

                            enterAnim togetherWith exitAnim
                        },
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        if (page != null) {
                            val inPane = level == 0 && isPane(page)
                            val pageModifier = if (inPane) {
                                Modifier.fillMaxSize().wrapContentSize(Alignment.CenterEnd)
                                    .width(paneWidth).fillMaxHeight()
                                    .paneOffset(paneWidth, paneProgress)
                                    .padding(8.dp).clip(MaterialTheme.shapes.extraLarge)
                            } else Modifier
                            val owner = remember(page.sessionKey) {
                                sessionVmHost.ownerFor(page.sessionKey)
                            }
                            DisposableEffect(page.sessionKey) {
                                onDispose {
                                    // 页面彻底离开栈（退场动画结束）后才释放其 ViewModelStore；
                                    // 被上层覆盖的父页面常驻不销毁，草稿与滚动位置得以保留
                                    if (secondaryStack.none { it.sessionKey == page.sessionKey }) {
                                        sessionVmHost.clear(page.sessionKey)
                                    }
                                }
                            }

                            val isCoveredByUpperLevel = level < secondaryStack.lastIndex || page != levelTransition.targetState
                            CompositionLocalProvider(
                                LocalBottomContentInset provides navigationBarInset,
                                LocalDetailOwner provides !isCoveredByUpperLevel,
                                LocalViewModelStoreOwner provides owner
                            ) {
                                SecondaryPageSurface(
                                    // 双栏仍可操作左列，只有独立页面使用来源卡片的共享转场。
                                    origin = page.origin.takeUnless { inPane },
                                    hostLevel = level,
                                    // 只有本次手势归属的页面跟随位移与缩放，通过 lambda 延迟到绘制阶段读取
                                    predictiveProgress = {
                                        if (predictiveOwner == page.sessionKey) predictiveProgress.value else 0f
                                    },
                                    predictiveSwipeEdge = predictiveSwipeEdge,
                                    predictiveTouchYOffsetPx = {
                                        if (predictiveOwner == page.sessionKey) predictiveTouchY.value else 0f
                                    },
                                    modifier = if (isCoveredByUpperLevel) {
                                        pageModifier.blockPointerInput().clearAndSetSemantics { }
                                    } else pageModifier
                                ) {
                                    // Keep reading and form pages comfortable on a wide window.
                                    // Browser, chat and portal pages manage their own viewport.
                                    val maxWidth = when (page.id) {
                                        SecondaryPageId.WEB_CONTAINER, SecondaryPageId.NOTICE_IMPORT,
                                        SecondaryPageId.PORTAL_NEWS, SecondaryPageId.PORTAL_FILES,
                                        SecondaryPageId.PORTAL_ALL_NOTICES, SecondaryPageId.PORTAL_ALL_NEWS,
                                        SecondaryPageId.NEKOHUB -> Dp.Infinity
                                        SecondaryPageId.COURSES, SecondaryPageId.CLASSROOMS,
                                        SecondaryPageId.PROGRAM, SecondaryPageId.TEACHING_PROCESS,
                                        SecondaryPageId.COURSE_LIBRARY -> 1080.dp
                                        else -> 800.dp
                                    }
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                        Box(Modifier.widthIn(max = maxWidth).fillMaxSize()) {
                                            renderPage(page)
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
}

/**
 * 承载一级导航 Tab 的主页面容器：
 * - 使用 [HorizontalPager] 承载，提供平滑左右滑动切换动画，[beyondViewportPageCount] 保活所有页面状态；
 * - [userScrollEnabled] 设为 false，禁止手势直接翻页，仅由导航坞驱动；
 * - 手机端：底部悬浮 [NavigationDock]；
 * - 平板端：导航坞竖排悬浮在左侧，页面内容整体左让位（让位宽度随折叠动画收缩）；
 *   坞内水平滑动可手动展开 / 折叠，主区域的上下滚动不影响它；
 * - 折叠态由 [dockCollapsed] 持久化：用户手动展开 / 折叠后保存，冷启动沿用；
 * - 二级页面由外层 [MainPagerWithSecondaryHost] 承载，统一支持共享元素过渡与两阶段预测性返回。
 */
@Composable
internal fun MainPagerScreen(
    guidePage: GuidePage? = null,
    suppressEdgeAssistant: Boolean = false,
    onGuideTabChanged: (Int) -> Unit,
    onGuideEntryOpened: (GuidePage) -> Unit,
    onOpenSecondary: (route: Any, origin: SecondarySharedOrigin?) -> Unit,
    onLogout: () -> Unit,
    onReLogin: () -> Unit,
    /** 持久化的导航坞折叠态，作为首帧状态（不播放动画） */
    dockCollapsed: Boolean = false,
    /** 桌面小部件请求打开的一级 Tab（null = 无请求）；冷启动时直接作为首帧页，避免先闪一下概览页 */
    pendingTab: Int? = null,
    /** 消费小部件跳转请求（切页后调用） */
    onPendingTabHandled: () -> Unit = {},
    /** AI 通知导入保存后的一次性课表周次跳转请求 */
    pendingTimetableJump: TimetableJumpRequest? = null,
    onTimetableJumpHandled: () -> Unit = {},
    /** 打开独立 AI 通知导入页面（可携带共享来源） */
    onOpenNoticeImport: (origin: SecondarySharedOrigin?) -> Unit = {},
    /** 概览页本周结课后直接定位到指定教学周的课表（week, day） */
    onOpenTimetableWeek: (week: Int, day: Int) -> Unit = { _, _ -> },
    onOpenFirstRunGuide: () -> Unit = {},
    onChangePaneTab: (() -> Unit)? = null,
    activePageModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
) {
    val coroutineScope = rememberCoroutineScope()
    val preferencesManager = remember { BetterHrbustApp.instance.preferencesManager }
    val academicRepo = remember { BetterHrbustApp.instance.academicRepository }
    val prefs by preferencesManager.preferencesFlow.collectAsState(initial = null)
    val tourTab = when (guidePage) {
        GuidePage.TIMETABLE -> 1
        GuidePage.SCORES, GuidePage.EXAMS -> 2
        GuidePage.WIDGET, GuidePage.WIDGET_UPDATE, GuidePage.PRIVACY -> 3
        GuidePage.EVALUATION, GuidePage.NEKOHUB, GuidePage.AI, null -> null
    }
    val entryTab = guidePage?.manualEntryTab?.ordinal
    val initialPage = (tourTab ?: pendingTab ?: 0).coerceIn(0, TopLevelDestination.entries.lastIndex)
    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { TopLevelDestination.entries.size }
    )
    var tabIndex by rememberSaveable { mutableStateOf(initialPage) }
    var academicSubTab by rememberSaveable { mutableStateOf(0) }
    var academicSubTabUserSelected by rememberSaveable { mutableStateOf(false) }
    var timetableOpenRequest by remember { mutableStateOf(0) }
    val currentTab = tabIndex
    val settledTab = pagerState.settledPage
    val latestOnGuideTabChanged by rememberUpdatedState(onGuideTabChanged)
    LaunchedEffect(settledTab) { latestOnGuideTabChanged(settledTab) }
    val highlightTab = entryTab?.takeIf { it != settledTab }

    var appliedGuideStep by rememberSaveable { mutableIntStateOf(-1) }
    val replaying = LocalGuideReplay.current
    val animationsEnabled = LocalLiquidGlassEnabled.current
    val powerManager = LocalContext.current.getSystemService(android.os.PowerManager::class.java)
    var lastGuidePage by remember { mutableStateOf<GuidePage?>(null) }
    var wasReplay by remember { mutableStateOf(false) }
    var resetDashboard by remember { mutableIntStateOf(0) }
    var celebrating by remember { mutableStateOf(false) }
    var aiEntryCenterInRoot by remember { mutableStateOf<Offset?>(null) }
    var aiEntryPulseToken by remember { mutableIntStateOf(0) }
    var guidePageOpacity by remember { mutableFloatStateOf(1f) }
    var guidePageSlide by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, celebrating) {
        if (!celebrating) return@DisposableEffect onDispose { }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                celebrating = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    suspend fun moveToGuideTab(destination: Int) {
        val distance = destination - pagerState.currentPage
        if (!animationsEnabled || powerManager?.isPowerSaveMode == true || coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
            pagerState.scrollToPage(destination)
        } else if (distance in -1..1) {
            pagerState.animateScrollToPage(destination, animationSpec = tween(GlesMotion.ScreenMillis, easing = GlesMotion.StandardEasing))
        } else {
            // Avoid sweeping through unrelated tabs or fading the entire pager to blank.
            val direction = if (distance > 0) 1 else -1
            try {
                guidePageSlide = -direction
                androidx.compose.animation.core.animate(1f, 0.45f, animationSpec = tween(110, easing = GlesMotion.EmphasizedAccelerate)) { value, _ ->
                    guidePageOpacity = value
                }
                pagerState.scrollToPage(destination)
                guidePageSlide = direction
                androidx.compose.animation.core.animate(0.45f, 1f, animationSpec = tween(GlesMotion.SmoothMillis, easing = GlesMotion.EmphasizedDecelerate)) { value, _ ->
                    guidePageOpacity = value
                }
            } finally {
                guidePageOpacity = 1f
            }
        }
    }
    LaunchedEffect(guidePage) {
        val finished = guidePage == null && lastGuidePage == GuidePage.PRIVACY
        lastGuidePage = guidePage
        if (finished) {
            tabIndex = if (wasReplay) TopLevelDestination.MINE.ordinal else TopLevelDestination.DASHBOARD.ordinal
            if (!wasReplay) resetDashboard++
            moveToGuideTab(tabIndex)
            celebrating = GuideCelebrationTimeline.shouldPlayCelebration(
                powerSavingMode = !animationsEnabled,
                systemPowerSave = powerManager?.isPowerSaveMode == true,
                motionScale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f,
            )
        }
        if (guidePage != null) {
            wasReplay = replaying
            celebrating = false
        }
        val step = guidePage?.ordinal ?: -1
        if (appliedGuideStep == step) return@LaunchedEffect
        if (guidePage == GuidePage.SCORES || guidePage == GuidePage.EXAMS) {
            academicSubTabUserSelected = true
            academicSubTab = if (guidePage == GuidePage.SCORES) 0 else 1
        }
        if (tourTab != null) tabIndex = tourTab
        if (tourTab != null &&
            (pagerState.currentPage != tourTab || pagerState.currentPageOffsetFraction != 0f)
        ) {
            moveToGuideTab(tourTab)
        }
        // Activity recreation can interrupt the animation before the requested page is reached.
        appliedGuideStep = step
    }

    // 初始进入「学业」页时：若当前有待考日程则默认进入「考试日程」，否则显示「成绩单」
    LaunchedEffect(prefs?.studentId) {
        val studentId = prefs?.studentId ?: return@LaunchedEffect
        try {
            academicRepo.getExams(studentId, cacheOnly = true).collect { res ->
                if (!academicSubTabUserSelected && res is Resource.Success) {
                    academicSubTab = if (res.data.any { it.isUpcoming }) 1 else 0
                }
            }
        } catch (_: AccountSwitchedException) {
        }
    }

    // 平板端：导航坞竖排在左侧，页面内容让位其宽度 + 左侧安全距离（见 pagerModifier）
    val isTablet = useVerticalDock()

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage to pagerState.isScrollInProgress }
            .collect { (page, scrolling) ->
                if (!scrolling && page != tabIndex) tabIndex = page
            }
    }

    // 小部件跳转请求（应用已在运行时经 onNewIntent 送达）：直接切到目标一级 Tab
    LaunchedEffect(pendingTab) {
        val target = pendingTab ?: return@LaunchedEffect
        val index = target.coerceIn(0, TopLevelDestination.entries.lastIndex)
        if (index == MainActivity.TAB_TIMETABLE) timetableOpenRequest++
        tabIndex = index
        pagerState.scrollToPage(index)
        onPendingTabHandled()
    }

    // 课表定位请求（AI 通知导入或概览课程预告）：切换到「课表」Tab，由 TimetableScreen 消费一次性定位请求；
    // 通过 coroutineScope.launch 驱动翻页，避免 onTimetableJumpHandled() 清空 pendingTimetableJump 时取消切页动画。
    var lastHandledJumpToken by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(pendingTimetableJump?.token) {
        val jump = pendingTimetableJump ?: return@LaunchedEffect
        if (lastHandledJumpToken == jump.token) return@LaunchedEffect
        lastHandledJumpToken = jump.token
        tabIndex = MainActivity.TAB_TIMETABLE
        coroutineScope.launch {
            if (jump.animateTabSwitch) {
                pagerState.animateScrollToPage(MainActivity.TAB_TIMETABLE)
            } else {
                pagerState.scrollToPage(MainActivity.TAB_TIMETABLE)
            }
        }
    }

    // 首帧落位到持久化的折叠态：用户手动展开 / 折叠后写回偏好，冷启动沿用
    val tabletDockState = rememberNavigationDockCollapseState(initiallyCollapsed = dockCollapsed)
    val phoneDockState = rememberNavigationDockCollapseState()
    val dockCollapseState = if (isTablet) tabletDockState else phoneDockState
    // Gles updates the spring target during a drag. Defer presentation changes until all
    // fingers leave; the public target also covers cancellation and programmatic collapse.
    var dockTouchInProgress by remember(dockCollapseState) { mutableStateOf(false) }
    var collapsedForAssistant by remember(dockCollapseState) { mutableStateOf(dockCollapseState.isCollapsed) }
    LaunchedEffect(dockCollapseState) {
        snapshotFlow { dockCollapseState.isCollapsed to dockTouchInProgress }.collect { (target, touching) ->
            collapsedForAssistant = AssistantEdgePolicy.settledCollapse(collapsedForAssistant, target, touching)
        }
    }
    val observeDockTouch = Modifier.pointerInput(dockCollapseState) {
        try {
            awaitPointerEventScope {
                while (true) {
                    val initial = awaitPointerEvent(PointerEventPass.Initial)
                    if (initial.changes.any { it.pressed }) dockTouchInProgress = true
                    // The dock's target is committed at Main; do not read release before that.
                    val settledEvent = awaitPointerEvent(PointerEventPass.Final)
                    if (settledEvent.changes.none { it.pressed }) dockTouchInProgress = false
                }
            }
        } finally {
            dockTouchInProgress = false
        }
    }

    val english = com.glassous.betterhrbust.core.i18n.isEnglish()
    val dockDestinations = remember(english) {
        TopLevelDestination.entries.map {
            NavigationDockDestination(
                glyph = it.selectedIcon,
                label = if (english) it.labelEn else it.label
            )
        }
    }

    // 非「概览」标签时，系统返回键平滑回到「概览」
    BackHandler(enabled = currentTab != 0) {
        tabIndex = 0
        coroutineScope.launch { pagerState.animateScrollToPage(0) }
    }

    val latestOnOpenSecondary by rememberUpdatedState(onOpenSecondary)
    val latestOnOpenNoticeImport by rememberUpdatedState(onOpenNoticeImport)
    val onDashboardNavigate: (Any, SecondarySharedOrigin?) -> Unit = remember(pagerState, coroutineScope) {
        { route, origin ->
            val targetTab = when (route) {
                is DashboardRoute, DashboardRoute -> 0
                is TimetableRoute, TimetableRoute -> 1
                is AcademicHubRoute, AcademicHubRoute -> 2
                is ScoresRoute, ScoresRoute -> {
                    academicSubTabUserSelected = true
                    academicSubTab = 0
                    2
                }
                is ExamsRoute, ExamsRoute -> {
                    academicSubTabUserSelected = true
                    academicSubTab = 1
                    2
                }
                is MineRoute, MineRoute, is SettingsRoute, SettingsRoute -> 3
                else -> -1
            }
            if (targetTab != -1) {
                tabIndex = targetTab
                coroutineScope.launch { pagerState.animateScrollToPage(targetTab) }
            } else {
                latestOnOpenSecondary(route, origin)
            }
        }
    }

    val previewContext = androidx.compose.ui.platform.LocalContext.current
    if (BuildConfig.IS_WIDGET_PREVIEW && previewContext.packageName.endsWith(".widgetpreview")) {
        LaunchedEffect(pendingTab) {
            val activity = previewContext as? android.app.Activity ?: return@LaunchedEffect
            val sub = activity.intent?.getIntExtra("com.glassous.betterhrbust.extra.PREVIEW_SUB_TAB", -1) ?: -1
            if (sub >= 0) {
                academicSubTabUserSelected = true
                academicSubTab = sub
            }
            if (activity.intent?.getBooleanExtra("com.glassous.betterhrbust.extra.PREVIEW_OPEN_AI", false) == true) {
                activity.intent?.removeExtra("com.glassous.betterhrbust.extra.PREVIEW_OPEN_AI")
                latestOnOpenNoticeImport(AppSharedOrigin.DOCK_NOTICE_IMPORT)
            }
            if (activity.intent?.getBooleanExtra("com.glassous.betterhrbust.extra.PREVIEW_OPEN_NOTICES", false) == true) {
                activity.intent?.removeExtra("com.glassous.betterhrbust.extra.PREVIEW_OPEN_NOTICES")
                onDashboardNavigate(PortalAllNoticesRoute, null)
            }
            if (activity.intent?.getBooleanExtra("com.glassous.betterhrbust.extra.PREVIEW_DEMO_DECK", false) == true) {
                activity.intent?.removeExtra("com.glassous.betterhrbust.extra.PREVIEW_DEMO_DECK")
                coroutineScope.launch {
                    kotlinx.coroutines.delay(2200)
                    val decor = activity.window.decorView
                    val cx = decor.width * 0.50f
                    val yLow = decor.height * 0.74f
                    val yHigh = decor.height * 0.24f
                    suspend fun swipeInApp(yStart: Float, yEnd: Float) {
                        val downTime = android.os.SystemClock.uptimeMillis()
                        val down = android.view.MotionEvent.obtain(downTime, downTime, android.view.MotionEvent.ACTION_DOWN, cx, yStart, 0)
                        down.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                        decor.dispatchTouchEvent(down)
                        down.recycle()
                        val steps = 26
                        for (i in 1..steps) {
                            val u = i.toFloat() / steps.toFloat()
                            val eased = if (u < 0.5f) 4f * u * u * u else 1f - ((-2f * u + 2f) * (-2f * u + 2f) * (-2f * u + 2f)) / 2f
                            val y = yStart + (yEnd - yStart) * eased
                            kotlinx.coroutines.delay(14)
                            val move = android.view.MotionEvent.obtain(downTime, android.os.SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_MOVE, cx, y, 0)
                            move.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                            decor.dispatchTouchEvent(move)
                            move.recycle()
                        }
                        kotlinx.coroutines.delay(16)
                        val up = android.view.MotionEvent.obtain(downTime, android.os.SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_UP, cx, yEnd, 0)
                        up.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                        decor.dispatchTouchEvent(up)
                        up.recycle()
                    }
                    swipeInApp(yLow, yHigh)
                    kotlinx.coroutines.delay(1150)
                    swipeInApp(yLow, yHigh)
                    kotlinx.coroutines.delay(1150)
                    swipeInApp(yLow, yHigh)
                    kotlinx.coroutines.delay(1150)
                    swipeInApp(yHigh, yLow)
                }
            }
            val previewRoute = activity.intent?.getStringExtra("com.glassous.betterhrbust.extra.PREVIEW_ROUTE")
            if (!previewRoute.isNullOrBlank()) {
                activity.intent?.removeExtra("com.glassous.betterhrbust.extra.PREVIEW_ROUTE")
                val target: Any? = when (previewRoute) {
                    "program" -> ProgramRoute
                    "resources" -> ResourcesRoute
                    "process" -> TeachingProcessRoute
                    "classrooms" -> ClassroomsRoute
                    "profile" -> ProfileRoute
                    "courses" -> CoursesRoute
                    "evaluation" -> EvaluationRoute
                    "portal_news" -> PortalNewsRoute
                    else -> null
                }
                if (target != null) onDashboardNavigate(target, null)
            }
        }
    }
    val onTimetableOpenNotice = remember { { latestOnOpenNoticeImport(null) } }
    val onAcademicSubTabChange = remember {
        { idx: Int ->
            academicSubTabUserSelected = true
            academicSubTab = idx
        }
    }
    val onMineProfile = remember { { latestOnOpenSecondary(ProfileRoute, AppSharedOrigin.MINE_PROFILE) } }
    val onMineEvaluation = remember { { latestOnOpenSecondary(EvaluationRoute, AppSharedOrigin.MINE_EVALUATION) } }
    val onMineElective = remember { { latestOnOpenSecondary(ElectiveRoute, AppSharedOrigin.MINE_ELECTIVE) } }
    val onMineResources = remember { { latestOnOpenSecondary(ResourcesRoute, AppSharedOrigin.MINE_RESOURCES) } }
    val onMinePortalFiles = remember { { latestOnOpenSecondary(PortalFilesRoute, AppSharedOrigin.MINE_PORTAL_FILES) } }
    val onMinePortalNotices = remember { { latestOnOpenSecondary(PortalAllNoticesRoute, AppSharedOrigin.MINE_NOTICES) } }
    val onMineSourceSite = remember {
        {
            latestOnOpenSecondary(
                WebContainerRoute(
                    url = BetterHrbustApp.instance.httpClient.currentIndexUrl(),
                    title = "教务源站"
                ),
                AppSharedOrigin.MINE_SOURCE_SITE
            )
        }
    }
    val onMineNativeEntries = remember { { latestOnOpenSecondary(NativeEntriesRoute, AppSharedOrigin.MINE_NATIVE_ENTRIES) } }
    val onMineFeedback = remember { { latestOnOpenSecondary(FeedbackRoute, AppSharedOrigin.MINE_FEEDBACK) } }
    val onMineOpenSource = remember { { latestOnOpenSecondary(OpenSourceLicensesRoute, AppSharedOrigin.MINE_OPEN_SOURCE) } }
    val onMineAppearance = remember { { latestOnOpenSecondary(AppearanceRoute, AppSharedOrigin.MINE_APPEARANCE) } }
    val onMineLanguage = remember { { latestOnOpenSecondary(LanguageSettingsRoute, AppSharedOrigin.MINE_LANGUAGE) } }
    val onMineWidgetStyle = remember { { latestOnOpenSecondary(WidgetStyleRoute, AppSharedOrigin.MINE_WIDGET_STYLE) } }
    val closePane by rememberUpdatedState(onChangePaneTab)
    val onDockSelected = remember(pagerState, coroutineScope, entryTab) {
        { index: Int ->
            closePane?.invoke()
            tabIndex = index
            coroutineScope.launch {
                if (index == entryTab) moveToGuideTab(index)
                else pagerState.animateScrollToPage(index)
            }
            Unit
        }
    }
    val onAiEntryPositioned = remember {
        { centerInRoot: Offset ->
            aiEntryCenterInRoot = centerInRoot
        }
    }
    val assistantAvatar = LocalAssistantAvatar.current
    val dockLeadingAction = remember(aiEntryPulseToken, assistantAvatar) {
        NavigationDockLeadingAction(
            imageRes = if (assistantAvatar == null) R.drawable.ic_ai_copilot else R.drawable.ic_empty_assistant,
            contentDescription = "打开 AI 教务助手",
            onClick = { latestOnOpenNoticeImport(AppSharedOrigin.DOCK_NOTICE_IMPORT) },
            sharedOrigin = AppSharedOrigin.DOCK_NOTICE_IMPORT,
            onPositionedInRoot = onAiEntryPositioned,
            celebrationPulseToken = aiEntryPulseToken,
        )
    }

    // 手机端取消滚动自动折叠，保持底部悬浮胶囊稳重不跳动
    val containerModifier = modifier.fillMaxSize()

    val reserveGuideDock = guidePage != null && !isTablet
    val pageBottomInset = if (reserveGuideDock) 0.dp else LocalBottomContentInset.current
    // The guide card below the dock already handles the system navigation inset.
    val dockMargin = if (reserveGuideDock) 8.dp else navigationDockBottomMargin()
    val guideDockClearance = NavigationDockDefaults.BarHeight + dockMargin + 6.dp
    val topInset = LocalTopContentInset.current
    val pagerModifier = Modifier
        .fillMaxSize()
        // 导览缩短了页面，给导航坞单独留空间，避免盖住高亮控件。
        .then(if (reserveGuideDock) Modifier.padding(top = topInset, bottom = guideDockClearance).clipToBounds() else Modifier)
        // 平板端：内容左让位随折叠进度收缩，折叠后页面可用宽度随之增大
        .navigationDockStartPadding(if (isTablet) dockCollapseState else null)

    val dockBackdrop = rememberLayerBackdrop()
    var editingCover by remember { mutableStateOf(false) }
    var customizingDashboard by remember { mutableStateOf(false) }
    val dashboardModalActive = (editingCover || customizingDashboard) && currentTab == 0
    val pagerScrollEnabled = onChangePaneTab == null && guidePage == null && !editingCover && !customizingDashboard

    val direction = LocalLayoutDirection.current
    val density = LocalDensity.current
    val gestureInsets = WindowInsets.systemGestures.asPaddingValues()
    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()
    val safeStart = maxOf(gestureInsets.calculateStartPadding(direction), safeInsets.calculateStartPadding(direction))
    val safeBottom = maxOf(gestureInsets.calculateBottomPadding(), safeInsets.calculateBottomPadding())
    val keyboard = WindowInsets.ime.getBottom(density) > 0
    val railStart = navigationDockStartMargin()
    BoxWithConstraints(modifier = containerModifier) {
        val edge = AssistantEdgePolicy.place(
            collapsed = collapsedForAssistant,
            blocked = suppressEdgeAssistant || guidePage != null || celebrating || dashboardModalActive || keyboard,
            tablet = isTablet,
            width = maxWidth.value,
            height = maxHeight.value,
            safeStart = safeStart.value,
            safeBottom = safeBottom.value,
            dockBottom = dockMargin.value,
            pageBottomInset = pageBottomInset.value,
            railStart = railStart.value,
            dockEdgeMargin = NavigationDockDefaults.EdgeMargin.value,
            dockInnerPadding = NavigationDockDefaults.BarPadding.value,
            railWidth = NavigationDockDefaults.CollapsedVerticalBarWidth.value,
            railHeight = (NavigationDockDefaults.VerticalItemHeight * dockDestinations.size +
                NavigationDockDefaults.BarPadding * 2).value,
            shadowRoom = NavigationDockDefaults.ShadowRoom.value,
            itemCount = dockDestinations.size,
            defaultMascot = assistantAvatar == null,
        )
        LaunchedEffect(edge != null) {
            if (edge != null) aiEntryCenterInRoot = null
        }
        HorizontalPager(
            state = pagerState,
            key = { page -> page },
            modifier = pagerModifier.layerBackdrop(dockBackdrop).graphicsLayer {
                alpha = guidePageOpacity
                translationX = (1f - alpha) * guidePageSlide * 24.dp.toPx()
            },
            beyondViewportPageCount = 3,
            userScrollEnabled = pagerScrollEnabled,
        ) { page ->
            val visibleGuide = guidePage.takeIf {
                page == (entryTab ?: tourTab) && page == settledTab && !pagerState.isScrollInProgress
            }
            // 只让可见页随右栏改变宽度，避免每帧重排导航坞和所有预加载的相邻页。
            val pageModifier = if (page == currentTab) activePageModifier else Modifier
            CompositionLocalProvider(
                LocalDetailOwner provides (page == currentTab && onChangePaneTab == null),
                LocalGuidePage provides visibleGuide,
                LocalTopContentInset provides if (reserveGuideDock) 0.dp else topInset,
                LocalBottomContentInset provides pageBottomInset
            ) {
                when (page) {
                    0 -> DashboardScreen(
                        modifier = pageModifier,
                        isSelected = pagerState.currentPage == 0,
                        onNavigate = onDashboardNavigate,
                        onOpenTimetableWeek = onOpenTimetableWeek,
                        onCoverEditing = { editingCover = it },
                        onCustomizingChange = { customizingDashboard = it },
                        resetRequest = resetDashboard
                    )
                    1 -> TimetableScreen(
                        modifier = pageModifier,
                        openRequest = timetableOpenRequest,
                        onOpenNoticeImport = onTimetableOpenNotice,
                        pendingJump = pendingTimetableJump,
                        onPendingJumpHandled = onTimetableJumpHandled
                    )
                    2 -> AcademicHubScreen(
                        modifier = pageModifier,
                        subTab = academicSubTab,
                        onSubTabChange = onAcademicSubTabChange,
                        onOpenExamHistory = { latestOnOpenSecondary(ExamHistoryRoute, AppSharedOrigin.EXAM_HISTORY) }
                    )
                    3 -> MineScreen(
                        modifier = pageModifier,
                        closeSettingsPane = onChangePaneTab,
                        guidePage = if (entryTab != null) visibleGuide else guidePage,
                        onAiSettingsOpened = { onGuideEntryOpened(GuidePage.AI) },
                        onOpenFirstRunGuide = onOpenFirstRunGuide,
                        onProfile = onMineProfile,
                        onEvaluation = onMineEvaluation,
                        onElective = onMineElective,
                        onResources = onMineResources,
                        onPortalFiles = onMinePortalFiles,
                        onPortalNotices = onMinePortalNotices,
                        onSourceSite = onMineSourceSite,
                        onNativeEntries = onMineNativeEntries,
                        onFeedback = onMineFeedback,
                        onOpenSource = onMineOpenSource,
                        onAppearance = onMineAppearance,
                        onLanguage = onMineLanguage,
                        onWidgetStyle = onMineWidgetStyle,
                        onLogout = onLogout,
                        onReLogin = onReLogin
                    )
                }
            }
        }

        CompositionLocalProvider(LocalRootBackdrop provides dockBackdrop) {
            AnimatedVisibility(
                visible = !dashboardModalActive,
                enter = (if (isTablet) slideInHorizontally(
                    animationSpec = tween(GlesMotion.SmoothMillis, easing = GlesMotion.EmphasizedDecelerate)
                ) { -it } else slideInVertically(
                    animationSpec = tween(GlesMotion.SmoothMillis, easing = GlesMotion.EmphasizedDecelerate)
                ) { it }) + fadeIn(tween(GlesMotion.SmoothMillis)),
                exit = (if (isTablet) slideOutHorizontally(
                    animationSpec = tween(220, easing = GlesMotion.EmphasizedAccelerate)
                ) { -it } else slideOutVertically(
                    animationSpec = tween(220, easing = GlesMotion.EmphasizedAccelerate)
                ) { it }) + fadeOut(tween(180)),
                modifier = Modifier.align(
                    if (isTablet) Alignment.CenterStart else Alignment.BottomCenter
                )
            ) {
                NavigationDock(
                    modifier = observeDockTouch.then(
                        if (edge == null) Modifier.assistantDockImage(assistantAvatar, aiEntryCenterInRoot)
                        else Modifier.padding(start = edge.dockExtraStart.dp)
                    ),
                    destinations = dockDestinations,
                    selectedIndex = currentTab,
                    onSelected = onDockSelected,
                    collapseState = dockCollapseState,
                    vertical = isTablet,
                    leadingAction = dockLeadingAction.takeIf { edge == null },
                    bottomMargin = dockMargin,
                    itemDecoration = highlightTab?.let { tab ->
                        { index ->
                            Modifier.guideHighlight(
                                active = index == tab,
                                pointer = false,
                                shape = AppShapes.Pill,
                                awaitingTap = true
                            )
                        }
                    },
                    // 仅平板：手动展开 / 折叠后持久化，并停止被自动行为改变（直到下次冷启动）；
                    // 手机端手动折叠保持原有"临时"语义，仍可被页面滚动重新展开
                    onManualCollapseChange = { collapsed: Boolean ->
                        if (isTablet) {
                            tabletDockState.markUserControlled()
                            coroutineScope.launch {
                                preferencesManager.setNavigationDockCollapsed(collapsed)
                            }
                        }
                    }
                )
            }
            if (edge != null) {
                val artwork = AssistantEdgePolicy.artwork(edge.start, edge.bottom)
                val decorativeExtra = if (assistantAvatar == null) artwork.extraBottom else 0f
                AssistantEdgePeek(
                    avatar = assistantAvatar,
                    safeStart = edge.start,
                    allowMotion = animationsEnabled,
                    artworkHeight = artwork.height,
                    peekRequested = dockTouchInProgress && !dockCollapseState.isCollapsed,
                    // The normal button keeps its shared element. The independent edge opens the
                    // same page without borrowing a stale origin from a no-longer-visible button.
                    onClick = { latestOnOpenNoticeImport(null) },
                    modifier = Modifier.align(Alignment.BottomStart)
                        .padding(bottom = (edge.bottom - decorativeExtra).dp)
                )
            }
        }
        if (celebrating && animationsEnabled) {
            GuideCelebration(
                aiEntryAnchorInRoot = aiEntryCenterInRoot,
                onAiEntryPulse = { aiEntryPulseToken++ },
                onDismiss = { celebrating = false },
            )
        }
    }
}

/**
 * 屏蔽该节点及其子节点的手势：在 Initial 阶段吞掉所有指针事件。
 *
 * 用于重新登录覆盖层渲染期间冻结下层主页，避免触摸穿透。
 */
internal fun Modifier.blockPointerInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}

/**
 * 在 Initial 阶段非消费地监听手指拖动（位移超过系统 `touchSlop`）：
 * 仅在检测到真实滑动意图时回调 [onDragStart]，普通点击（ACTION_DOWN → ACTION_UP）绝不触发，
 * 同时保证所有指针事件当帧正常向下传递。
 */
private fun Modifier.detectDragWithoutConsuming(
    onDragStart: () -> Unit
): Modifier = pointerInput(Unit) {
    val touchSlop = viewConfiguration.touchSlop
    awaitPointerEventScope {
        while (true) {
            val down = awaitPointerEvent(PointerEventPass.Initial)
            val firstChange = down.changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
            val startPos = firstChange.position
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == firstChange.id }
                    ?: event.changes.firstOrNull()
                    ?: break
                if (!change.pressed) break
                if ((change.position - startPos).getDistance() > touchSlop) {
                    onDragStart()
                    break
                }
            }
        }
    }
}
