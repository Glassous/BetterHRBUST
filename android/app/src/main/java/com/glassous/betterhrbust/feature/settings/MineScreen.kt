package com.glassous.betterhrbust.feature.settings

import com.glassous.betterhrbust.core.ui.components.tabletEntrance
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.first
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import com.glassous.betterhrbust.feature.onboarding.GuideHint
import com.glassous.betterhrbust.feature.onboarding.GuideProgress
import com.glassous.betterhrbust.feature.onboarding.LocalSpotlight
import com.glassous.betterhrbust.feature.onboarding.GuidePage
import com.glassous.betterhrbust.feature.onboarding.guideHighlight
import androidx.compose.ui.MotionDurationScale
import kotlin.coroutines.coroutineContext
import com.glassous.betterhrbust.widget.TimetableWidgetProvider
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.feature.profile.rememberStudentProfileUi
import com.glassous.betterhrbust.feature.profile.studentProfileIdentity
import com.glassous.betterhrbust.core.model.PortalListItem
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.LocalAppLanguage
import com.glassous.betterhrbust.core.i18n.languageDisplayLabel
import com.glassous.betterhrbust.core.model.UpdateState
import com.glassous.betterhrbust.core.notify.ClassReminderTicker
import com.glassous.betterhrbust.core.notify.HyperIslandSupport
import com.glassous.betterhrbust.core.notify.isDebuggable
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.betterhrbust.core.ui.components.BentoAccentCard
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.dialog.LocalLiquidGlassDialogDismiss
import com.glassous.glescompose.glass.LiquidGlassSwitch
import com.glassous.glescompose.glass.LocalLiquidGlassEnabled
import com.glassous.glescompose.glass.LocalPageContentBackdrop
import com.glassous.betterhrbust.core.ui.components.MetricPill
import com.glassous.betterhrbust.core.ui.components.PageHeaderTitle
import com.glassous.betterhrbust.core.ui.components.AppSharedOrigin
import com.glassous.glescompose.navigation.SecondarySharedOrigin
import com.glassous.glescompose.glass.LiquidGlassSegmentedControl
import com.glassous.glescompose.navigation.SharedCardOriginContainer
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.glescompose.glass.glassSurface
import com.glassous.glescompose.glass.rememberSolidColorBackdrop
import com.glassous.glescompose.motion.GlesMotion
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.glassous.glescompose.motion.pressClickable
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.data.repository.PortalCatalog
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.feature.ai.AiAssistantConfigStore
import com.glassous.betterhrbust.feature.ai.AiAssistantSettings
import com.glassous.betterhrbust.feature.ai.AiSettingsBottomSheet
import com.glassous.betterhrbust.feature.portal.PortalReaderLayout
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MineScreen(
    closeSettingsPane: (() -> Unit)? = null,
    guidePage: com.glassous.betterhrbust.feature.onboarding.GuidePage? = null,
    onProfile: () -> Unit = {},
    onEvaluation: () -> Unit = {},
    onElective: () -> Unit = {},
    onResources: () -> Unit = {},
    onPortalFiles: () -> Unit = {},
    onPortalNotices: () -> Unit = {},
    onSourceSite: () -> Unit = {},
    onNativeEntries: () -> Unit = {},
    onFeedback: () -> Unit = {},
    onOpenSource: () -> Unit = {},
    onAppearance: () -> Unit = {},
    onLanguage: () -> Unit = {},
    onWidgetStyle: () -> Unit = {},
    onLogout: () -> Unit,
    onReLogin: () -> Unit,
    onOpenFirstRunGuide: () -> Unit = {},
    onAiSettingsOpened: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val app = remember { BetterHrbustApp.instance }
    val portalRepo = remember { app.portalRepository }
    val authRepo = remember { app.authRepository }
    val prefsManager = remember { app.preferencesManager }
    val database = remember { app.database }
    val syncManager = remember { app.syncManager }
    val updateRepo = remember { app.updateRepository }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    val updateState by updateRepo.state.collectAsState()
    val isCheckingUpdate = updateState is UpdateState.Checking

    val prefs by prefsManager.preferencesFlow.collectAsState(initial = prefsManager.latest)
    val islandReminderEnabled = prefs?.classIslandReminder ?: true
    val debugBuild = remember { isDebuggable(context) }
    var mockReminderEnabled by remember { mutableStateOf(ClassReminderTicker.isMockEnabled()) }
    var pendingNotificationAction by remember { mutableStateOf<MineNotificationAction?>(null) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingNotificationAction
        pendingNotificationAction = null
        coroutineScope.launch {
            if (!granted) {
                if (action == MineNotificationAction.EnableReminder) {
                    prefsManager.setClassIslandReminder(false)
                }
                Toast.makeText(context, "未授予通知权限，上课提醒未开启", Toast.LENGTH_SHORT).show()
                return@launch
            }
            when (action) {
                MineNotificationAction.EnableReminder -> {
                    prefsManager.setClassIslandReminder(true)
                    HyperIslandSupport.invalidate()
                }

                MineNotificationAction.MockReminder -> {
                    mockReminderEnabled = ClassReminderTicker.toggleMock(context)
                }

                null -> Unit
            }
        }
    }

    val isSyncing by syncManager.isSyncing.collectAsState()
    val profileOwner = prefs.studentProfileIdentity()
    var isRefreshing by remember(profileOwner) { mutableStateOf(false) }
    val studentProfile = rememberStudentProfileUi(prefs)
    val profile = studentProfile.profile
    val avatar = studentProfile.avatar
    // 公告取自教务处门户（columnId=354）；academic 的「教学运行公告」源站内容恒为空
    var notices by remember { mutableStateOf<List<PortalListItem>>(emptyList()) }
    var noticeTotal by remember { mutableStateOf(0) }
    var noticeLoading by remember { mutableStateOf(true) }
    var noticeError by remember { mutableStateOf("") }
    var selectedArticle by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(closeSettingsPane != null) {
        if (closeSettingsPane != null) selectedArticle = null
    }
    var showAppIconDialog by remember { mutableStateOf(false) }
    var showFestivalMockDialog by remember { mutableStateOf(false) }
    var appIconMode by remember { mutableStateOf(com.glassous.betterhrbust.core.util.AppIconManager.getMode(context)) }
    var syncBannerMessage by remember(profileOwner) { mutableStateOf("") }
    var syncBannerIsError by remember(profileOwner) { mutableStateOf(false) }
    var syncBannerVisible by remember(profileOwner) { mutableStateOf(false) }
    var syncBannerTriggerId by remember(profileOwner) { mutableIntStateOf(0) }

    LaunchedEffect(syncBannerTriggerId) {
        if (syncBannerTriggerId > 0 && syncBannerVisible) {
            kotlinx.coroutines.delay(3000L)
            syncBannerVisible = false
        }
    }

    var showClearCacheDialog by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    // AI 模型设置：与 AI 助手页顶栏设置复用同一套底部面板（同一份加密密钥存储）
    val aiConfigStore = remember { AiAssistantConfigStore(context) }
    var showAiSettingsSheet by rememberSaveable { mutableStateOf(false) }
    val atrustStatus by app.atrustClient.statusFlow.collectAsState()
    var showATrustSheet by rememberSaveable { mutableStateOf(false) }
    val settingsList = rememberLazyStaggeredGridState()
    val evaluationRow = remember { BringIntoViewRequester() }
    val aiSettingsRow = remember { BringIntoViewRequester() }
    val widgetRow = remember { BringIntoViewRequester() }
    val exactAlarmRow = remember { BringIntoViewRequester() }
    val privacyNoteRow = remember { BringIntoViewRequester() }
    val widgetManager = remember(context) { AppWidgetManager.getInstance(context) }
    val widgetProvider = remember(context) { ComponentName(context, TimetableWidgetProvider::class.java) }
    val alarmManager = remember(context) { context.getSystemService(AlarmManager::class.java) }
    fun exactAllowed() = Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()
    var exactAlarmAllowed by remember(context) { mutableStateOf(exactAllowed()) }
    var pinnedCount by remember(context) { mutableStateOf(widgetManager.getAppWidgetIds(widgetProvider).size) }
    val reportedWidgetCount by TimetableWidgetProvider.widgetCount.collectAsState()
    LaunchedEffect(reportedWidgetCount) {
        pinnedCount = widgetManager.getAppWidgetIds(widgetProvider).size
    }
    var pinRequested by rememberSaveable { mutableStateOf(false) }
    var showPinHelp by rememberSaveable { mutableStateOf(false) }
    val miui = Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)
    val pinHelp = "长按桌面空白处 → 添加小组件 → BetterHRBUST → 双日课表"
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(pinRequested, pinnedCount, guidePage) {
        if (!pinRequested) return@LaunchedEffect
        // The launcher accepting the request does not mean the widget was placed.
        if (pinnedCount == 0) {
            kotlinx.coroutines.delay(1800)
            lifecycleOwner.lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
            kotlinx.coroutines.delay(250)
            pinnedCount = widgetManager.getAppWidgetIds(widgetProvider).size
            showPinHelp = pinnedCount == 0 && guidePage == GuidePage.WIDGET
        }
        pinRequested = false
    }
    if (showPinHelp && pinnedCount == 0 && guidePage == GuidePage.WIDGET) {
        LiquidGlassAlertDialog(
            onDismissRequest = { showPinHelp = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text("桌面还没有双日课表") },
            text = {
                Text(if (miui) {
                    "如果没有弹出确认框，请在「其他权限」中允许「桌面快捷方式」，返回后再点「添加到桌面」。也可以手动添加：\n\n$pinHelp"
                } else {
                    "桌面尚未确认添加，你可以重试或手动添加：\n\n$pinHelp"
                })
            },
            confirmButton = {
                TextButton(onClick = {
                    showPinHelp = false
                    if (miui) {
                        val permissions = Intent("miui.intent.action.APP_PERM_EDITOR")
                            .setPackage("com.miui.securitycenter")
                            .putExtra("extra_pkgname", context.packageName)
                        if (runCatching { context.startActivity(permissions) }.isFailure) {
                            val details = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}"))
                            if (runCatching { context.startActivity(details) }.isFailure) {
                                Toast.makeText(context, pinHelp, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }) { Text(if (miui) "查看权限" else "知道了") }
            },
            dismissButton = {
                if (miui) TextButton(onClick = LocalLiquidGlassDialogDismiss.current) { Text("暂不设置") }
            }
        )
    }
    var appliedGuideTarget by rememberSaveable { mutableStateOf("") }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        exactAlarmAllowed = exactAllowed()
        pinnedCount = widgetManager.getAppWidgetIds(widgetProvider).size
    }

    LaunchedEffect(guidePage) {
        if (guidePage != GuidePage.WIDGET) {
            pinRequested = false
            showPinHelp = false
        }
        val target = guidePage?.name.orEmpty()
        val previousTarget = appliedGuideTarget
        if (previousTarget == target) return@LaunchedEffect
        if (guidePage == null && previousTarget == GuidePage.PRIVACY.name) {
            settingsList.scrollToItem(0)
        }
        MineSection.forGuide(guidePage)?.let { section ->
            if (settingsList.firstVisibleItemIndex != section.ordinal) {
                if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
                    settingsList.scrollToItem(section.ordinal)
                } else {
                    settingsList.animateScrollToItem(section.ordinal)
                }
            }
        }
        val targetRow = when (guidePage) {
            GuidePage.WIDGET -> widgetRow
            GuidePage.WIDGET_UPDATE -> exactAlarmRow
            GuidePage.PRIVACY -> privacyNoteRow
            GuidePage.EVALUATION -> evaluationRow
            GuidePage.AI -> aiSettingsRow
            else -> null
        }
        if (targetRow != null) {
            androidx.compose.runtime.withFrameNanos { }
            targetRow.bringIntoView()
        }
        appliedGuideTarget = target
    }
    var aiSettings by remember {
        mutableStateOf(
            runCatching { aiConfigStore.loadSettings() }
                .getOrDefault(AiAssistantSettings())
        )
    }

    GuideHint(GuidePage.WIDGET, when {
        pinnedCount > 0 -> "桌面已有课表组件，可以直接继续。"
        !widgetManager.isRequestPinAppWidgetSupported -> pinHelp
        pinRequested -> "请在桌面确认添加。若未出现提示，可长按桌面手动添加。"
        else -> null
    })
    GuideHint(GuidePage.WIDGET_UPDATE, GuideProgress.widgetUpdateHint(
        hasWidget = pinnedCount > 0,
        needsPermission = Build.VERSION.SDK_INT >= 31,
        allowed = exactAlarmAllowed
    ))
    GuideHint(GuidePage.AI, if (aiSettings.apiKeyConfigured && LocalSpotlight.current?.blocking == true) {
        "已保存 API Key。可点击「AI 模型设置」测试连接，或直接跳过。"
    } else null)

    if (showAiSettingsSheet) {
        AiSettingsBottomSheet(
            settings = aiSettings,
            showLoginAssist = true,
            highlightApiKey = guidePage == GuidePage.AI && !aiSettings.apiKeyConfigured,
            readApiKey = aiConfigStore::readApiKey,
            hasApiKey = aiConfigStore::hasApiKey,
            onDismiss = { showAiSettingsSheet = false },
            onSave = { apiKey, clearKey, baseUrl, model, sendProfile, autoFillCaptcha, silentLogin ->
                if (clearKey) {
                    aiConfigStore.clearApiKey(baseUrl)
                } else if (apiKey.isNotBlank()) {
                    aiConfigStore.saveApiKey(apiKey.trim(), baseUrl)
                }
                aiSettings = aiConfigStore.savePreferences(
                    baseUrl = baseUrl,
                    model = model,
                    sendMaskedProfile = sendProfile,
                    autoFillCaptcha = autoFillCaptcha,
                    silentLogin = silentLogin
                )
            }
        )
    }

    /** 教务公告来自门户 columnId=354（公开站，免登录）；手动刷新时绕过内存缓存 */
    fun loadNotices(force: Boolean = false) {
        coroutineScope.launch {
            portalRepo.column(
                columnId = PortalCatalog.NOTICES.id,
                per = PortalCatalog.NOTICES.per,
                force = force
            ).collect { res ->
                when (res) {
                    Resource.Loading -> noticeLoading = true
                    is Resource.Success -> {
                        notices = res.data.items
                        noticeTotal = res.data.pager?.total ?: res.data.items.size
                        noticeError = ""
                        noticeLoading = false
                    }

                    is Resource.Error -> {
                        noticeError = res.message
                        noticeLoading = false
                    }
                }
            }
        }
    }

    if (showATrustSheet) {
        com.glassous.betterhrbust.feature.auth.ATrustSettingsBottomSheet(
            defaultUsername = prefs?.username.orEmpty(),
            onDismiss = { showATrustSheet = false },
            onConnectedOrChanged = { loadNotices(force = true) }
        )
    }

    /** 与门户页一致：外链走浏览器，站内文章打开详情浮层 */
    fun openPortalItem(item: PortalListItem) {
        if (item.external || item.articleId.isBlank()) {
            ExternalLinks.open(context, item.href)
            return
        }
        closeSettingsPane?.invoke()
        selectedArticle = item.articleId
    }

    fun refreshAll(fromPullDown: Boolean = false) {
        val snapshot = prefs
        val expectedOwner = snapshot.studentProfileIdentity()
        coroutineScope.launch {
            if (fromPullDown) isRefreshing = true
            // Portal data is public and independent of the account's profile/photo.
            loadNotices(force = fromPullDown)
            try {
                if (snapshot == null || expectedOwner == null) return@launch
                val outcome = syncManager.syncAllForLogin(snapshot)
                if (prefsManager.latest.studentProfileIdentity() != expectedOwner) return@launch
                if (fromPullDown && !outcome.expired && avatar == null) studentProfile.retryPhoto()
                if (outcome.expired) {
                    syncBannerVisible = false
                } else if (!outcome.skipped && outcome.message.isNotBlank()) {
                    syncBannerMessage = outcome.message
                    syncBannerIsError = !outcome.success
                    syncBannerVisible = true
                    syncBannerTriggerId++
                }
            } finally {
                isRefreshing = false
            }
        }
    }

    LaunchedEffect(Unit) {
        loadNotices()
    }

    val surfaceCardColor = defaultTonalCardColor()
    val mineBackdrop = rememberLayerBackdrop()

    PortalReaderLayout(modifier, selectedArticle, onDismiss = { selectedArticle = null }) {
        AppPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { refreshAll(fromPullDown = true) },
            clipIndicatorAtTopPadding = false,
            modifier = Modifier.fillMaxSize().layerBackdrop(mineBackdrop)
        ) {
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Adaptive(400.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                state = settingsList,
                modifier = Modifier.tabletEntrance()
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalItemSpacing = 14.dp,
                contentPadding = PaddingValues(
                    top = LocalTopContentInset.current + 20.dp,
                    bottom = LocalBottomContentInset.current + 28.dp
                )
            ) {
                // 标题行
                item(key = MineSection.TITLE.key, span = StaggeredGridItemSpan.FullLine) {
                    Row(
                        modifier = Modifier.animateItem().fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        PageHeaderTitle("我的", modifier = Modifier.weight(1f), emphasized = true)
                        FilledTonalIconButton(
                            onClick = { refreshAll(fromPullDown = false) },
                            enabled = !isSyncing,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = surfaceCardColor
                            )
                        ) {
                            if (isSyncing) {
                                LoadingIndicator(modifier = Modifier.size(22.dp))
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "手动刷新教务数据"
                                )
                            }
                        }
                    }
                }

                // 1. 个人学籍头卡（M3E 有机形状头像 + 柔和星芒底纹）
                item(key = MineSection.PROFILE.key) {
                    SharedCardOriginContainer(
                        modifier = Modifier.animateItem(),
                        origin = AppSharedOrigin.MINE_PROFILE,
                        shape = AppShapes.Hero
                    ) { _ ->
                        BentoAccentCard(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            shape = AppShapes.Hero,
                            decorShape = AppShapes.SoftBurst,
                            decorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            decorSize = 112.dp,
                            decorOffsetX = 28.dp,
                            decorOffsetY = (-24).dp,
                            contentPadding = PaddingValues(16.dp),
                            onClick = onProfile,
                            pressedScale = 0.985f
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = AppShapes.CookieBadge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(56.dp)
                                ) {
                                    val photo = avatar
                                    if (photo != null) {
                                        Image(
                                            bitmap = photo,
                                            contentDescription = profile?.realName
                                                ?.takeIf { it.isNotBlank() }
                                                ?.let { "$it 证件照" } ?: "证件照",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = profile?.realName?.firstOrNull()?.toString() ?: "学",
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = profile?.realName?.ifBlank { "查看学籍档案" } ?: "查看学籍档案",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val gradeLabel = profile?.grade.orEmpty()
                                        if (gradeLabel.isNotBlank()) {
                                            MetricPill(
                                                text = gradeLabel,
                                                containerColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f),
                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = buildString {
                                            val sid = profile?.studentNumber?.ifBlank { prefs?.username.orEmpty() }
                                                ?: prefs?.username.orEmpty()
                                            if (sid.isNotBlank()) append(sid)
                                            val major = profile?.major.orEmpty().ifBlank { profile?.college.orEmpty() }
                                            if (major.isNotBlank()) {
                                                if (isNotEmpty()) append(" · ")
                                                append(major)
                                            }
                                        }.ifBlank { "点击查看详细学籍信息" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = "学籍档案",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }

                // 帮助与配置入口靠前，方便首次使用后的再次发现。
                item(key = MineSection.HELP.key) {
                    Column(Modifier.animateItem(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        MineSectionLabel(L("帮助与导览", "Help & Guide"))
                        TonalSurfaceCard(
                            shape = AppShapes.Card,
                            containerColor = surfaceCardColor,
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            MineActionRow(
                                icon = Icons.Outlined.LibraryBooks,
                                title = L("功能导览", "Feature Guide"),
                                subtitle = L("快速了解应用主要功能", "Quick tour of key features"),
                                iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                onClick = onOpenFirstRunGuide
                            )
                            MineActionRow(
                                icon = Icons.Outlined.Feedback,
                                title = L("意见反馈", "Feedback"),
                                subtitle = L("提交使用中遇到的问题、建议或数据偏差", "Report bugs, ideas, or data mismatches"),
                                iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                sharedOrigin = AppSharedOrigin.MINE_FEEDBACK,
                                onClick = onFeedback
                            )
                        }
                    }
                }

                item(key = MineSection.AI.key) {
                    Column(Modifier.animateItem(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        MineSectionLabel(L("AI 学业助手", "AI Assistant"))
                        TonalSurfaceCard(
                            shape = AppShapes.Card,
                            containerColor = surfaceCardColor,
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            MineActionRow(
                                icon = Icons.Default.AutoAwesome,
                                title = L("AI 模型设置", "AI Model Settings"),
                                subtitle = if (aiSettings.apiKeyConfigured) {
                                    L(
                                        "已配置 ${aiSettings.model} · 接口、密钥、连接测试",
                                        "Configured ${aiSettings.model} · Endpoint, key & test"
                                    )
                                } else {
                                    L(
                                        "未配置 · DeepSeek 或兼容接口、密钥与连接测试",
                                        "Not configured · DeepSeek or compatible API"
                                    )
                                },
                                iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.bringIntoViewRequester(aiSettingsRow)
                                    .guideHighlight(GuidePage.AI),
                                onClick = {
                                    showAiSettingsSheet = true
                                    onAiSettingsOpened()
                                }
                            )
                            Text(
                                text = "密钥保存在本机；使用 AI 时，相关输入会发送到所选服务。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                // 2. 教务公告卡片（门户 columnId=354）：展示最新 2 条，点击进详情，全部进门户公告列表
                item(key = MineSection.NOTICES.key) {
                    SharedCardOriginContainer(
                        modifier = Modifier.animateItem(),
                        origin = AppSharedOrigin.MINE_NOTICES,
                        shape = AppShapes.Card
                    ) { noticeTitleModifier ->
                        TonalSurfaceCard(
                            shape = AppShapes.Card,
                            containerColor = surfaceCardColor,
                            contentPadding = PaddingValues(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Campaign,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "教务通知",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = noticeTitleModifier
                                    )
                                }
                                if (notices.isNotEmpty()) {
                                    TextButton(
                                        onClick = onPortalNotices,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = if (noticeTotal > 0) "全部 ($noticeTotal)" else "全部",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                        Icon(
                                            imageVector = Icons.Default.ChevronRight,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            if (notices.isEmpty()) {
                                Text(
                                    text = when {
                                        noticeLoading -> "正在加载教务公告…"
                                        else -> noticeError.ifEmpty { "暂无新的教务公告" }
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                            } else {
                                notices.take(2).forEachIndexed { idx, notice ->
                                    if (idx > 0) {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                            modifier = Modifier.padding(vertical = 4.dp)
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(AppShapes.InnerCard)
                                            .clickable { openPortalItem(notice) }
                                            .padding(vertical = 8.dp, horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = notice.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (notice.date.isNotBlank()) {
                                                Text(
                                                    text = notice.date,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Icon(
                                            imageVector = Icons.Default.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. 教务与学习工具
                item(key = MineSection.TOOLS.key) {
                    Column(Modifier.animateItem(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        MineSectionLabel(L("教务工具", "Academic Tools"))
                        TonalSurfaceCard(
                            shape = AppShapes.Card,
                            containerColor = surfaceCardColor,
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            MineActionRow(
                                icon = Icons.Outlined.RateReview,
                                title = L("教学评价助手", "Course Evaluation"),
                                subtitle = L("一键完成期末教学质量评价", "Complete end-of-term evaluations"),
                                iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                sharedOrigin = AppSharedOrigin.MINE_EVALUATION,
                                modifier = Modifier.bringIntoViewRequester(evaluationRow)
                                    .guideHighlight(GuidePage.EVALUATION),
                                onClick = onEvaluation
                            )
                            MineActionRow(
                                icon = Icons.Outlined.LibraryAddCheck,
                                title = L("选课中心", "Course Enrollment"),
                                subtitle = L("选课查询、余量刷新与状态提醒", "Enrollment lookup, seats & alerts"),
                                iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                sharedOrigin = AppSharedOrigin.MINE_ELECTIVE,
                                onClick = onElective
                            )
                            MineActionRow(
                                icon = Icons.Outlined.FolderOpen,
                                title = L("资料查找", "Study Resources"),
                                subtitle = L("检索历年试卷与课程学习资料", "Search past papers & course materials"),
                                iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                sharedOrigin = AppSharedOrigin.MINE_RESOURCES,
                                onClick = onResources
                            )
                            MineActionRow(
                                icon = Icons.Outlined.LibraryBooks,
                                title = L("教务资料", "Portal Files"),
                                subtitle = L("资料下载、常用资料与机构制度", "Downloads, forms & policies"),
                                iconContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                iconTint = MaterialTheme.colorScheme.primary,
                                sharedOrigin = AppSharedOrigin.MINE_PORTAL_FILES,
                                onClick = onPortalFiles
                            )
                            MineActionRow(
                                icon = Icons.Outlined.Public,
                                title = L("教务源站", "Academic Portal Web"),
                                subtitle = L("完整进入教务在线原站，已登录时自动同步登录态", "Open the official Academic Portal with synced session"),
                                iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                sharedOrigin = AppSharedOrigin.MINE_SOURCE_SITE,
                                onClick = onSourceSite
                            )
                            MineActionRow(
                                icon = Icons.Outlined.OpenInNew,
                                title = "教务原生功能",
                                subtitle = "选课、等级考试报名、重修报名与修改密码",
                                iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                sharedOrigin = AppSharedOrigin.MINE_NATIVE_ENTRIES,
                                onClick = onNativeEntries
                            )
                        }
                    }
                }

                // 4. 外观与提醒
                item(key = MineSection.APPEARANCE.key) {
                    Column(Modifier.animateItem(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        MineSectionLabel(L("外观与提醒", "Appearance & Alerts"))
                        TonalSurfaceCard(
                            shape = AppShapes.Card,
                            containerColor = surfaceCardColor,
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = L("深浅色主题", "Theme"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                val currentMode = when (prefs?.darkTheme) {
                                    true -> "深色"
                                    false -> "浅色"
                                    null -> "系统"
                                }
                                ThemeModeGlassSwitch(
                                    selected = currentMode,
                                    onSelect = { mode ->
                                        coroutineScope.launch {
                                            val saveVal = when (mode) {
                                                "深色" -> "dark"
                                                "浅色" -> "light"
                                                else -> "system"
                                            }
                                            prefsManager.setDarkTheme(saveVal)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            MineActionRow(
                                icon = Icons.Outlined.Palette,
                                title = L("界面设置", "Interface Settings"),
                                subtitle = L("字号、圆角与节能模式", "Font scale, corners & power saving"),
                                iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                sharedOrigin = AppSharedOrigin.MINE_APPEARANCE,
                                onClick = onAppearance
                            )

                            MineActionRow(
                                icon = Icons.Outlined.Language,
                                title = L("语言", "Language"),
                                subtitle = languageDisplayLabel(LocalAppLanguage.current),
                                iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                sharedOrigin = AppSharedOrigin.MINE_LANGUAGE,
                                onClick = onLanguage
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = L("上课提示", "Class Alert"),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = L(
                                            "课前 20 分钟提醒课程与教室，上课后自动收起",
                                            "Remind 20 min before class and dismiss at start"
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                LiquidGlassSwitch(
                                    checked = islandReminderEnabled,
                                    onCheckedChange = { checked ->
                                        if (checked) {
                                            val needPermission =
                                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                                    ContextCompat.checkSelfPermission(
                                                        context,
                                                        Manifest.permission.POST_NOTIFICATIONS
                                                    ) != PackageManager.PERMISSION_GRANTED
                                            if (needPermission) {
                                                pendingNotificationAction = MineNotificationAction.EnableReminder
                                                notificationPermissionLauncher.launch(
                                                    Manifest.permission.POST_NOTIFICATIONS
                                                )
                                            } else {
                                                coroutineScope.launch {
                                                    prefsManager.setClassIslandReminder(true)
                                                    HyperIslandSupport.invalidate()
                                                }
                                            }
                                        } else {
                                            coroutineScope.launch {
                                                prefsManager.setClassIslandReminder(false)
                                            }
                                        }
                                    }
                                )
                            }

                            if (debugBuild) {
                                MineActionRow(
                                    icon = Icons.Default.BugReport,
                                    title = if (mockReminderEnabled) "关闭模拟上课提示" else "模拟上课提示（调试）",
                                    subtitle = if (mockReminderEnabled) {
                                        "已开启：按「15 分钟后上课」生成模拟通知，点击关闭"
                                    } else {
                                        "生成一条「15 分钟后上课」的模拟通知（仅调试包）"
                                    },
                                    onClick = {
                                        if (mockReminderEnabled) {
                                            mockReminderEnabled = ClassReminderTicker.toggleMock(context)
                                        } else {
                                            val needPermission =
                                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                                    ContextCompat.checkSelfPermission(
                                                        context,
                                                        Manifest.permission.POST_NOTIFICATIONS
                                                    ) != PackageManager.PERMISSION_GRANTED
                                            if (needPermission) {
                                                pendingNotificationAction = MineNotificationAction.MockReminder
                                                notificationPermissionLauncher.launch(
                                                    Manifest.permission.POST_NOTIFICATIONS
                                                )
                                            } else {
                                                mockReminderEnabled = ClassReminderTicker.toggleMock(context)
                                            }
                                        }
                                    }
                                )
                                val debugScheduleMode = com.glassous.betterhrbust.core.util.DebugScheduleMock.mode
                                MineActionRow(
                                    icon = Icons.Default.BugReport,
                                    title = "课表与假期彩蛋模拟：${debugScheduleMode.label}",
                                    subtitle = debugScheduleMode.description + "（点击切换并刷新桌面小部件）",
                                    onClick = {
                                        val all = com.glassous.betterhrbust.core.util.DebugScheduleMode.entries
                                        val next = all[(all.indexOf(debugScheduleMode) + 1) % all.size]
                                        com.glassous.betterhrbust.core.util.DebugScheduleMock.mode = next
                                        coroutineScope.launch {
                                            com.glassous.betterhrbust.widget.TimetableWidgetUpdater.refreshAllWidgets(context)
                                            com.glassous.betterhrbust.core.util.AppIconManager.sync(context)
                                        }
                                    }
                                )
                                val mockedFestival = com.glassous.betterhrbust.core.util.DebugFestivalMock.selectedFestival
                                MineActionRow(
                                    icon = Icons.Default.BugReport,
                                    title = "节日彩蛋模拟：${mockedFestival?.label ?: "关闭（真实日期）"}",
                                    subtitle = mockedFestival?.description ?: "按真实日期自动判断节日彩蛋（点击选择模拟节日）",
                                    onClick = { showFestivalMockDialog = true }
                                )
                                val skyTime = com.glassous.betterhrbust.feature.dashboard.DebugSkyTime
                                MineActionRow(
                                    icon = Icons.Default.BugReport,
                                    title = "应用天文时间 · " + (skyTime.preview?.toString()?.replace('T', ' ') ?: "实时"),
                                    subtitle = "按哈尔滨时间预览日月、季节与配色",
                                    onClick = { skyTime.choose(context) }
                                )
                                val winterSnowMode = com.glassous.betterhrbust.core.util.DebugWinterSnowMock.mode
                                MineActionRow(
                                    icon = Icons.Default.BugReport,
                                    title = "冬日下雪模拟：${winterSnowMode.label}",
                                    subtitle = winterSnowMode.description + "（点击切换）",
                                    onClick = {
                                        val all = com.glassous.betterhrbust.core.util.DebugWinterSnowMode.entries
                                        val next = all[(all.indexOf(winterSnowMode) + 1) % all.size]
                                        com.glassous.betterhrbust.core.util.DebugWinterSnowMock.mode = next
                                    }
                                )
                                MineActionRow(
                                    icon = Icons.Default.BugReport,
                                    title = "彩蛋应用图标：${appIconMode.label}",
                                    subtitle = appIconMode.description + "（切换后将在返回桌面时生效）",
                                    onClick = { showAppIconDialog = true }
                                )
                            }
                        }
                    }
                }

                // 桌面组件与系统权限独立于账号、缓存。
                item(key = MineSection.WIDGETS.key) {
                    Column(Modifier.animateItem(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        MineSectionLabel(L("桌面小组件", "Home Screen Widgets"))
                        TonalSurfaceCard(
                            shape = AppShapes.Card,
                            containerColor = surfaceCardColor,
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                val pinSupported = widgetManager.isRequestPinAppWidgetSupported
                                val manualPinInstructions = pinHelp
                                MineActionRow(
                                    icon = Icons.Default.CalendarMonth,
                                    title = if (guidePage == GuidePage.WIDGET && pinnedCount > 0) "已添加到桌面" else "添加到桌面",
                                    enabled = GuideProgress.canAddWidget(guidePage, pinnedCount, pinRequested),
                                    modifier = Modifier.bringIntoViewRequester(widgetRow).guideHighlight(GuidePage.WIDGET),
                                    subtitle = when {
                                        pinnedCount > 0 -> "桌面已有 ${pinnedCount} 个课表组件"
                                        !pinSupported -> manualPinInstructions
                                        pinRequested -> "请在桌面确认。未添加时可再试，或手动添加。"
                                        else -> "通过桌面启动器添加课表组件"
                                    },
                                    onClick = {
                                        pinRequested = pinSupported && runCatching {
                                            widgetManager.requestPinAppWidget(widgetProvider, null, null)
                                        }.getOrDefault(false)
                                        if (!pinRequested && guidePage == GuidePage.WIDGET) {
                                            showPinHelp = true
                                        } else if (!pinRequested) {
                                            Toast.makeText(context, manualPinInstructions, Toast.LENGTH_LONG).show()
                                        }
                                    }
                                )
                                // Default previews and per-widget settings do not require a cover.
                                // The destination explains prerequisites for cover-dependent options.
                                MineActionRow(
                                    icon = Icons.Outlined.Palette,
                                    title = "桌面小部件样式",
                                    subtitle = "预览并调整课表小部件样式",
                                    iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    sharedOrigin = AppSharedOrigin.MINE_WIDGET_STYLE,
                                    onClick = onWidgetStyle
                                )
                                MineActionRow(
                                    icon = Icons.Default.Alarm,
                                    title = "课表组件准点更新",
                                    enabled = !exactAlarmAllowed,
                                    subtitle = when {
                                        Build.VERSION.SDK_INT < 31 -> "当前 Android 版本可直接安排准点更新"
                                        exactAlarmAllowed -> "已允许闹钟和提醒，已添加的组件可安排准点刷新"
                                        else -> "尚未允许闹钟和提醒。授权后可在课程结束和午夜准点刷新"
                                    },
                                    modifier = Modifier.bringIntoViewRequester(exactAlarmRow)
                                        .guideHighlight(GuidePage.WIDGET_UPDATE),
                                    onClick = {
                                        if (Build.VERSION.SDK_INT >= 31 && !exactAllowed()) {
                                            val opened = runCatching {
                                                context.startActivity(
                                                    Intent(
                                                        android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                                        Uri.parse("package:${context.packageName}")
                                                    )
                                                )
                                            }.isSuccess
                                            if (!opened) Toast.makeText(
                                                context, "此设备无法打开「闹钟和提醒」设置", Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                // 5. 账号与数据
                item(key = MineSection.ACCOUNT.key) {
                    Column(Modifier.animateItem(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        MineSectionLabel(L("账号与数据", "Account & Data"))
                        // The privacy step is informational. Keep the spotlight on an
                        // always available read-only card, rather than a destructive action.
                        TonalSurfaceCard(
                            modifier = Modifier.bringIntoViewRequester(privacyNoteRow)
                                .guideHighlight(GuidePage.PRIVACY, pointer = false),
                            shape = AppShapes.Card,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Text(
                                text = "本机数据与隐私",
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "课表、成绩、考试等缓存保存在本机。",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "使用 AI 时，相关输入会发送到所选服务；主动向 NekoHub 上传会发送你选择的资料。",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        TonalSurfaceCard(
                            shape = AppShapes.Card,
                            containerColor = surfaceCardColor,
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                MineActionRow(
                                    icon = Icons.Default.DeleteOutline,
                                    title = L("清理离线缓存", "Clear Offline Cache"),
                                    subtitle = L("删除本机教务缓存；清理后需联网重新同步", "Remove local academic cache; re-sync online after clearing"),
                                    onClick = { showClearCacheDialog = true }
                                )
                                MineActionRow(
                                    icon = Icons.Default.VpnLock,
                                    title = L("校外访问（aTrust）", "Off-Campus aTrust VPN"),
                                    subtitle = when (prefs?.connectionMode) {
                                        "atrust" -> if (atrustStatus.connected) {
                                            L(
                                                "校外 aTrust · 已连接${atrustStatus.username.takeIf { it.isNotBlank() }?.let { "（$it）" }.orEmpty()}",
                                                "aTrust · Connected${atrustStatus.username.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()}"
                                            )
                                        } else {
                                            L("校外 aTrust · 未连接，点击建立网关通道", "aTrust · Disconnected, tap to connect")
                                        }
                                        "custom" -> L("自定义教务地址 · ${prefs?.academicBaseUrl.orEmpty()}", "Custom URL · ${prefs?.academicBaseUrl.orEmpty()}")
                                        else -> L("校园网直连 · 校外可切换免客户端 aTrust", "Campus Direct · Switch to aTrust off-campus")
                                    },
                                    iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    onClick = { showATrustSheet = true }
                                )
                                MineActionRow(
                                    icon = Icons.Default.Refresh,
                                    title = L("重新登录", "Sign In Again"),
                                    subtitle = L("重新认证教务会话", "Re-authenticate Academic Portal session"),
                                    onClick = onReLogin
                                )
                                MineActionRow(
                                    icon = Icons.AutoMirrored.Filled.Logout,
                                    title = L("退出登录", "Sign Out"),
                                    subtitle = L("清除会话并返回登录页", "Clear session and return to sign-in"),
                                    tint = MaterialTheme.colorScheme.error,
                                    onClick = { showLogoutDialog = true }
                                )
                            }
                        }
                    }
                }

                // 6. 关于与更新
                item(key = MineSection.ABOUT.key) {
                    Column(Modifier.animateItem(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        MineSectionLabel(L("关于与更新", "About & Updates"))
                        val available = updateState as? UpdateState.Available
                        val errorState = updateState as? UpdateState.Error

                        TonalSurfaceCard(
                            shape = AppShapes.Card,
                            containerColor = surfaceCardColor,
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "版本更新",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "当前版本 v${updateRepo.currentVersion}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            coroutineScope.launch {
                                                updateRepo.check()
                                            }
                                        },
                                        enabled = !isCheckingUpdate
                                    ) {
                                        when {
                                            isCheckingUpdate -> CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )

                                            updateState is UpdateState.UpToDate -> {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("已是最新")
                                            }

                                            else -> Text("检查更新")
                                        }
                                    }
                                }

                                if (errorState != null && !isCheckingUpdate) {
                                    Text(
                                        text = errorState.message,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }

                                if (available != null) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = AppShapes.InnerCard,
                                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "发现新版本 v${available.latestVersion}",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = "查看 Markdown 更新说明",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Button(
                                                onClick = { showUpdateDialog = true },
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text("查看更新", fontSize = 13.sp)
                                            }
                                        }
                                    }

                                    if (showUpdateDialog) {
                                        UpdateDialog(
                                            currentVersion = available.currentVersion,
                                            latestVersion = available.latestVersion,
                                            publishedDate = available.publishedDate,
                                            notes = available.notes,
                                            onDownload = { openReleasePageSafe(context, available.releaseUrl) },
                                            onIgnore = {
                                                coroutineScope.launch {
                                                    updateRepo.ignoreVersion(available.latestVersion)
                                                    showUpdateDialog = false
                                                }
                                            },
                                            onDismiss = { showUpdateDialog = false }
                                        )
                                    }
                                }
                            }

                            if (debugBuild) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            coroutineScope.launch {
                                                updateRepo.triggerMockUpdate(silent = false)
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text("模拟新版本（调试）", fontSize = 12.sp)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            coroutineScope.launch {
                                                updateRepo.triggerMockUpdate(silent = true)
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text("模拟启动检测", fontSize = 12.sp)
                                    }
                                }
                            }

                            MineActionRow(
                                icon = Icons.Outlined.VerifiedUser,
                                title = "开源清单与许可声明",
                                subtitle = "MIT License · 查看第三方开源组件与协议",
                                sharedOrigin = AppSharedOrigin.MINE_OPEN_SOURCE,
                                onClick = onOpenSource
                            )
                        }
                    }
                }
            }
        }


        if (showFestivalMockDialog) {
            val currentMock = com.glassous.betterhrbust.core.util.DebugFestivalMock.selectedFestival
            LiquidGlassAlertDialog(
                onDismissRequest = { showFestivalMockDialog = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                title = { Text("选择模拟节日") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val options: List<com.glassous.betterhrbust.core.util.FestivalId?> =
                            listOf(null) + com.glassous.betterhrbust.core.util.FestivalId.entries
                        options.forEach { item ->
                            val selected = currentMock == item
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        com.glassous.betterhrbust.core.util.DebugFestivalMock.selectedFestival = item
                                        showFestivalMockDialog = false
                                        coroutineScope.launch {
                                            com.glassous.betterhrbust.widget.TimetableWidgetUpdater.refreshAllWidgets(context)
                                            com.glassous.betterhrbust.core.util.AppIconManager.sync(context)
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = selected, onClick = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = item?.label ?: "关闭（真实日期）",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                    Text(
                                        text = item?.description ?: "按系统当前日期判断是否命中节日彩蛋",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = LocalLiquidGlassDialogDismiss.current) {
                        Text("关闭")
                    }
                }
            )
        }

        if (debugBuild && showAppIconDialog) {
            LiquidGlassAlertDialog(
                onDismissRequest = { showAppIconDialog = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                title = { Text("彩蛋应用图标") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        com.glassous.betterhrbust.core.util.AppIconMode.entries.forEach { mode ->
                            val selected = appIconMode == mode
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        appIconMode = mode
                                        com.glassous.betterhrbust.core.util.AppIconManager.setModeAndApply(context, mode)
                                        showAppIconDialog = false
                                        Toast.makeText(
                                            context,
                                            "已设为：${mode.label}（返回桌面后生效）",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = selected, onClick = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                    Text(
                                        text = mode.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = LocalLiquidGlassDialogDismiss.current) {
                        Text("关闭")
                    }
                }
            )
        }

        if (showClearCacheDialog) {
            LiquidGlassAlertDialog(
                onDismissRequest = { showClearCacheDialog = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                title = { Text("确认清理缓存？") },
                text = { Text("清理后需联网重新获取数据。") },
                confirmButton = {
                    TextButton(onClick = {
                        coroutineScope.launch {
                            val snapshot = prefs
                            if (snapshot != null && snapshot.studentId.isNotEmpty()) {
                                database.timetableDao().clear(snapshot.studentId)
                                database.scoreDao().clear(snapshot.studentId)
                                database.examDao().clear(snapshot.studentId)
                                database.curriculumDao().clear(snapshot.studentId)
                                database.currentCoursesDao().clear(snapshot.studentId)
                            }
                            if (snapshot != null && snapshot.username.isNotEmpty()) {
                                database.profileDao().clear(snapshot.username)
                            }
                            database.noticeDao().clearAll()
                            showClearCacheDialog = false
                        }
                    }) {
                        Text("确认清理", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = LocalLiquidGlassDialogDismiss.current) {
                        Text("取消")
                    }
                }
            )
        }

        if (showLogoutDialog) {
            LiquidGlassAlertDialog(
                onDismissRequest = { showLogoutDialog = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                title = { Text("退出登录") },
                text = { Text("将清除会话并返回登录页。") },
                confirmButton = {
                    TextButton(onClick = {
                        showLogoutDialog = false
                        coroutineScope.launch {
                            authRepo.logout().collect { result ->
                                when (result) {
                                    Resource.Loading -> Toast.makeText(context, "正在退出登录…", Toast.LENGTH_SHORT).show()
                                    is Resource.Success -> onLogout()
                                    is Resource.Error -> Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }) {
                        Text("确定退出", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = LocalLiquidGlassDialogDismiss.current) {
                        Text("取消")
                    }
                }
            )
        }

        // 顶部刷新结果悬浮胶囊提示（与登录过期横幅一致的液态玻璃材质，无内置按钮，几秒后自动关闭）
        AnimatedVisibility(
            visible = syncBannerVisible && syncBannerMessage.isNotBlank(),
            enter = slideInVertically(animationSpec = tween(GlesMotion.SmoothMillis)) { -it } +
                fadeIn(animationSpec = tween(GlesMotion.SmoothMillis)),
            exit = slideOutVertically(animationSpec = tween(GlesMotion.SmoothMillis)) { -it } +
                fadeOut(animationSpec = tween(GlesMotion.SmoothMillis)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
        ) {
            MineSyncTopBanner(
                message = syncBannerMessage,
                isError = syncBannerIsError,
                backdrop = mineBackdrop
            )
        }
    }
}

@Composable
private fun MineSyncTopBanner(
    message: String,
    isError: Boolean,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier
) {
    val isDark = LocalDarkTheme.current
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    val interactionSource = remember { MutableInteractionSource() }

    val glassTint = MaterialTheme.colorScheme.surfaceContainerHigh.copy(
        alpha = if (isDark) 0.58f else 0.72f
    )
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(
        alpha = if (isDark) 0.45f else 0.55f
    )
    val bannerShape = AppShapes.Pill

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .glassSurface(
                    backdrop = backdrop,
                    shape = { bannerShape },
                    tintColor = glassTint,
                    blurRadius = 10.dp,
                    refractionHeight = 12.dp,
                    refractionAmount = 24.dp,
                    liquidGlassEnabled = liquidGlassEnabled,
                    depthEffect = true,
                    chromaticAberration = true
                )
                .border(1.dp, borderColor, bannerShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {}
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(AppShapes.CookieBadge)
                        .background(
                            if (isError) MaterialTheme.colorScheme.errorContainer
                            else MaterialTheme.colorScheme.primaryContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isError) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = if (isError) MaterialTheme.colorScheme.onErrorContainer
                        else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = if (isError) "同步失败" else "同步完成",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun MineActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    iconContainerColor: Color? = null,
    iconTint: Color? = null,
    sharedOrigin: SecondarySharedOrigin? = null,
    enabled: Boolean = true
) {
    val isError = tint == MaterialTheme.colorScheme.error
    val resolvedContainer = iconContainerColor ?: if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val resolvedIconTint = iconTint ?: if (isError) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }

    val rowContent: @Composable (Modifier) -> Unit = { titleModifier ->
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp)
                .clip(AppShapes.InnerCard)
                .pressClickable(pressedScale = 0.985f, enabled = enabled, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = AppShapes.IconTile,
                color = resolvedContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = resolvedIconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (tint == MaterialTheme.colorScheme.error) tint else MaterialTheme.colorScheme.onSurface,
                    modifier = titleModifier
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (enabled) {
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }

    if (sharedOrigin != null) {
        SharedCardOriginContainer(origin = sharedOrigin, shape = AppShapes.InnerCard) { titleModifier ->
            rowContent(titleModifier)
        }
    } else {
        rowContent(Modifier)
    }
}

/**
 * 深浅色主题三按钮：沿用「学业」页顶部切换器的液态玻璃轨道与透镜（含拖动/回弹手感）。
 *
 * 主题卡是不透明卡片且随列表一起滚动，直接采样自身所在的层级会形成循环采样；
 * 这里改为用整块页面底色铺满采样画布（颜色在绘制阶段读取，深浅色切换会立即重新采样），
 * 玻璃的模糊与折射不再采到透明像素，因此边缘（尤其底部）不会发黑，
 * 轨道与透镜的底色也和学业页顶部切换器一致。
 * 关闭液态玻璃（节能模式）或系统不支持时，[SegmentedControl] 自动回退为实心样式。
 */
@Composable
private fun ThemeModeGlassSwitch(
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val backdrop = rememberSolidColorBackdrop(MaterialTheme.colorScheme.background)
    CompositionLocalProvider(LocalPageContentBackdrop provides backdrop) {
        LiquidGlassSegmentedControl(
            options = listOf("系统", "浅色", "深色").map { it to it },
            selected = selected,
            onSelect = onSelect,
            modifier = modifier.fillMaxWidth(),
            liquidGlass = true
        )
    }
}

@Composable
private fun MineSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp, top = 4.dp)
    )
}

private enum class MineNotificationAction { EnableReminder, MockReminder }

private fun openReleasePageSafe(context: Context, url: String) {
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "未找到可打开该链接的应用", Toast.LENGTH_SHORT).show()
    }
}
