package com.glassous.betterhrbust.feature.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.model.NoticeItem
import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.betterhrbust.core.model.UpdateState
import com.glassous.betterhrbust.core.notify.ClassReminderTicker
import com.glassous.betterhrbust.core.notify.HyperIslandSupport
import com.glassous.betterhrbust.core.notify.isDebuggable
import com.glassous.betterhrbust.core.ui.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.LocalTopContentInset
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.betterhrbust.core.ui.components.BentoAccentCard
import com.glassous.betterhrbust.core.ui.components.GlassAlertDialog
import com.glassous.betterhrbust.core.ui.components.LiquidGlassSwitch
import com.glassous.betterhrbust.core.ui.components.LocalPageContentBackdrop
import com.glassous.betterhrbust.core.ui.components.FloatingBottomSheet
import com.glassous.betterhrbust.core.ui.components.FloatingBottomSheetDefaults
import com.glassous.betterhrbust.core.ui.components.MetricPill
import com.glassous.betterhrbust.core.ui.components.PageHeaderTitle
import com.glassous.betterhrbust.core.ui.components.SecondarySharedOrigin
import com.glassous.betterhrbust.core.ui.components.SegmentedControl
import com.glassous.betterhrbust.core.ui.components.SharedCardOriginContainer
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.components.rememberFloatingBottomSheetState
import com.glassous.betterhrbust.core.ui.components.rememberSolidColorBackdrop
import com.glassous.betterhrbust.core.ui.theme.AppMotion
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.pressClickable
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.feature.ai.AiAssistantConfigStore
import com.glassous.betterhrbust.feature.ai.AiAssistantSettings
import com.glassous.betterhrbust.feature.ai.AiSettingsBottomSheet
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MineScreen(
    onProfile: () -> Unit = {},
    onEvaluation: () -> Unit = {},
    onResources: () -> Unit = {},
    onPortalFiles: () -> Unit = {},
    onNativeEntries: () -> Unit = {},
    onFeedback: () -> Unit = {},
    onOpenSource: () -> Unit = {},
    onLogout: () -> Unit,
    onReLogin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val app = remember { BetterHrbustApp.instance }
    val academicRepo = remember { app.academicRepository }
    val authRepo = remember { app.authRepository }
    val prefsManager = remember { app.preferencesManager }
    val database = remember { app.database }
    val syncManager = remember { app.syncManager }
    val updateRepo = remember { app.updateRepository }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    val updateState by updateRepo.state.collectAsState()
    val isCheckingUpdate = updateState is UpdateState.Checking

    val prefs by prefsManager.preferencesFlow.collectAsState(initial = null)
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
    var isRefreshing by remember { mutableStateOf(false) }
    var profile by remember { mutableStateOf<PersonalInfo?>(null) }
    var notices by remember { mutableStateOf<List<NoticeItem>>(emptyList()) }
    var selectedNotice by remember { mutableStateOf<NoticeItem?>(null) }
    var showAllNoticesSheet by remember { mutableStateOf(false) }
    var showAppIconDialog by remember { mutableStateOf(false) }
    var showFestivalMockDialog by remember { mutableStateOf(false) }
    var appIconMode by remember { mutableStateOf(com.glassous.betterhrbust.core.util.AppIconManager.getMode(context)) }
    var syncMessage by remember { mutableStateOf("") }
    var cacheError by remember { mutableStateOf("") }
    val sheetState = rememberFloatingBottomSheetState()

    var showClearCacheDialog by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    // AI 模型设置：与 AI 助手页顶栏设置复用同一套底部面板（同一份加密密钥存储）
    val aiConfigStore = remember { AiAssistantConfigStore(context) }
    var showAiSettingsSheet by remember { mutableStateOf(false) }
    var aiSettings by remember {
        mutableStateOf(
            runCatching { aiConfigStore.loadSettings() }
                .getOrDefault(AiAssistantSettings())
        )
    }

    if (showAiSettingsSheet) {
        AiSettingsBottomSheet(
            settings = aiSettings,
            showLoginAssist = true,
            onDismiss = { showAiSettingsSheet = false },
            onSave = { apiKey, clearKey, baseUrl, model, sendProfile, autoFillCaptcha, silentLogin ->
                if (clearKey) {
                    aiConfigStore.clearApiKey()
                } else if (apiKey.isNotBlank()) {
                    aiConfigStore.saveApiKey(apiKey.trim())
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

    fun loadCache() {
        val currentPrefs = prefs
        coroutineScope.launch {
            try {
                if (currentPrefs != null && currentPrefs.username.isNotEmpty()) {
                    academicRepo.getPersonalInfo(currentPrefs.username, cacheOnly = true).collect { res ->
                        if (res is Resource.Success) profile = res.data
                    }
                }
                academicRepo.getNotices(forceRefresh = false, cacheOnly = true).collect { res ->
                    when (res) {
                        is Resource.Success -> {
                            notices = res.data
                            cacheError = ""
                        }
                        is Resource.Error -> cacheError = res.message
                        else -> Unit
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
                syncMessage = outcome.message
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

    LaunchedEffect(prefs?.username, prefs?.lastFullSyncDate) {
        loadCache()
    }

    var wasSyncing by remember { mutableStateOf(false) }
    LaunchedEffect(isSyncing) {
        if (wasSyncing && !isSyncing) {
            loadCache()
        }
        wasSyncing = isSyncing
    }

    val surfaceCardColor = defaultTonalCardColor()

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
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(
                    top = LocalTopContentInset.current + 20.dp,
                    bottom = LocalBottomContentInset.current + 28.dp
                )
            ) {
                // 标题行
                item {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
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
                        if (syncMessage.isNotEmpty()) {
                            Text(
                                text = syncMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }

                // 1. 个人学籍头卡（M3E 有机形状头像 + 柔和星芒底纹）
                item {
                    SharedCardOriginContainer(
                        origin = SecondarySharedOrigin.MINE_PROFILE,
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
                            contentPadding = PaddingValues(20.dp),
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
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = profile?.realName?.firstOrNull()?.toString() ?: "学",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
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

                // 2. 教务通知聚合卡片（只展示最新 2 条 + 查看全部弹窗）
                item {
                    TonalSurfaceCard(
                        shape = AppShapes.Card,
                        containerColor = surfaceCardColor,
                        contentPadding = PaddingValues(18.dp)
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
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                if (notices.isNotEmpty()) {
                                    TextButton(
                                        onClick = { showAllNoticesSheet = true },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "全部 (${notices.size})",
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
                                    text = cacheError.ifEmpty { "暂无新的教务公告" },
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
                                            .clickable { selectedNotice = notice }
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

                // 3. 教务与学习工具
                item { MineSectionLabel("教务工具") }
                item {
                    TonalSurfaceCard(
                        shape = AppShapes.Card,
                        containerColor = surfaceCardColor,
                        contentPadding = PaddingValues(vertical = 6.dp)
                    ) {
                        MineActionRow(
                            icon = Icons.Outlined.RateReview,
                            title = "教学评价助手",
                            subtitle = "一键完成期末教学质量评价",
                            iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                            sharedOrigin = SecondarySharedOrigin.MINE_EVALUATION,
                            onClick = onEvaluation
                        )
                        MineActionRow(
                            icon = Icons.Outlined.FolderOpen,
                            title = "资料查找",
                            subtitle = "检索历年试卷与课程学习资料",
                            iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                            sharedOrigin = SecondarySharedOrigin.MINE_RESOURCES,
                            onClick = onResources
                        )
                        MineActionRow(
                            icon = Icons.Outlined.LibraryBooks,
                            title = "教务资料",
                            subtitle = "资料下载、常用资料与机构制度",
                            iconContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            iconTint = MaterialTheme.colorScheme.primary,
                            sharedOrigin = SecondarySharedOrigin.MINE_PORTAL_FILES,
                            onClick = onPortalFiles
                        )
                        MineActionRow(
                            icon = Icons.Outlined.OpenInNew,
                            title = "教务原生功能",
                            subtitle = "选课、等级考试报名、重修报名与修改密码",
                            iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                            sharedOrigin = SecondarySharedOrigin.MINE_NATIVE_ENTRIES,
                            onClick = onNativeEntries
                        )
                        MineActionRow(
                            icon = Icons.Default.AutoAwesome,
                            title = "AI 模型设置",
                            subtitle = if (aiSettings.apiKeyConfigured) {
                                "已配置 ${aiSettings.model} · 用于 AI 助手对话与通知调课识别"
                            } else {
                                "未配置 · 填入 DeepSeek API Key 后即可使用 AI 助手"
                            },
                            iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                            onClick = { showAiSettingsSheet = true }
                        )
                    }
                }

                // 4. 外观与提醒
                item { MineSectionLabel("外观与提醒") }
                item {
                    TonalSurfaceCard(
                        shape = AppShapes.Card,
                        containerColor = surfaceCardColor,
                        contentPadding = PaddingValues(18.dp)
                    ) {
                            Text(
                                text = "深浅色主题",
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

                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            Spacer(modifier = Modifier.height(10.dp))

                            val powerSavingMode = prefs?.powerSavingMode ?: false
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "节能模式",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "关闭高级材质",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                LiquidGlassSwitch(
                                    checked = powerSavingMode,
                                    onCheckedChange = { checked ->
                                        coroutineScope.launch {
                                            prefsManager.setPowerSavingMode(checked)
                                        }
                                    }
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "上课提示",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "课前 20 分钟提醒课程与教室，上课后自动收起",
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
                                Spacer(modifier = Modifier.height(6.dp))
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
                                Spacer(modifier = Modifier.height(6.dp))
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
                                Spacer(modifier = Modifier.height(6.dp))
                                val mockedFestival = com.glassous.betterhrbust.core.util.DebugFestivalMock.selectedFestival
                                MineActionRow(
                                    icon = Icons.Default.BugReport,
                                    title = "节日彩蛋模拟：${mockedFestival?.label ?: "关闭（真实日期）"}",
                                    subtitle = mockedFestival?.description ?: "按真实日期自动判断节日彩蛋（点击选择模拟节日）",
                                    onClick = { showFestivalMockDialog = true }
                                )
                                Spacer(modifier = Modifier.height(6.dp))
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
                                Spacer(modifier = Modifier.height(6.dp))
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                Spacer(modifier = Modifier.height(6.dp))
                                MineActionRow(
                                    icon = Icons.Default.BugReport,
                                    title = "彩蛋应用图标：${appIconMode.label}",
                                    subtitle = appIconMode.description + "（切换后将在返回桌面时生效）",
                                    onClick = { showAppIconDialog = true }
                                )
                            }
                    }
                }

                // 5. 账号与数据
                item { MineSectionLabel("账号与数据") }
                item {
                    TonalSurfaceCard(
                        shape = AppShapes.Card,
                        containerColor = surfaceCardColor,
                        contentPadding = PaddingValues(vertical = 6.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            MineActionRow(
                                icon = Icons.Default.DeleteOutline,
                                title = "清理离线缓存",
                                subtitle = "清除本地缓存的教务数据",
                                onClick = { showClearCacheDialog = true }
                            )
                            MineActionRow(
                                icon = Icons.Default.Alarm,
                                title = "课表组件准点更新",
                                subtitle = "允许系统闹钟后，在课程结束和午夜准点刷新",
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= 31) {
                                        context.startActivity(
                                            Intent(
                                                android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                                Uri.parse("package:${context.packageName}")
                                            )
                                        )
                                    }
                                }
                            )
                            MineActionRow(
                                icon = Icons.Outlined.Feedback,
                                title = "意见反馈",
                                subtitle = "提交使用中遇到的问题、建议或数据偏差",
                                iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                sharedOrigin = SecondarySharedOrigin.MINE_FEEDBACK,
                                onClick = onFeedback
                            )
                            MineActionRow(
                                icon = Icons.Default.Refresh,
                                title = "重新登录",
                                subtitle = "重新认证教务会话",
                                onClick = onReLogin
                            )
                            MineActionRow(
                                icon = Icons.AutoMirrored.Filled.Logout,
                                title = "退出登录",
                                subtitle = "清除会话并返回登录页",
                                tint = MaterialTheme.colorScheme.error,
                                onClick = { showLogoutDialog = true }
                            )
                        }
                    }
                }

                // 6. 关于与更新
                item { MineSectionLabel("关于与更新") }
                item {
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
                                .padding(horizontal = 18.dp, vertical = 12.dp)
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

                            if (debugBuild) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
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
                        }

                            MineActionRow(
                                icon = Icons.Outlined.VerifiedUser,
                                title = "开源清单与许可声明",
                                subtitle = "MIT License · 查看第三方开源组件与协议",
                                sharedOrigin = SecondarySharedOrigin.MINE_OPEN_SOURCE,
                                onClick = onOpenSource
                            )
                    }
                }
            }
        }

        // 全部教务通知列表 Sheet
        if (showAllNoticesSheet) {
            FloatingBottomSheet(
                onDismissRequest = { showAllNoticesSheet = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = handleTopInset, bottom = 18.dp)
                ) {
                    Text(
                        text = "全部教务通知 (${notices.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 560.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(notices) { notice ->
                            Surface(
                                shape = AppShapes.InnerCard,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(AppShapes.InnerCard)
                                    .clickable {
                                        showAllNoticesSheet = false
                                        selectedNotice = notice
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = notice.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (notice.date.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(3.dp))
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
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 通知详情 Sheet
        if (selectedNotice != null) {
            val n = selectedNotice!!
            var contentVisible by remember(n) { mutableStateOf(false) }
            LaunchedEffect(n) { contentVisible = true }
            FloatingBottomSheet(
                onDismissRequest = { selectedNotice = null },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                dragHandle = { FloatingBottomSheetDefaults.DragHandle() }
            ) {
                AnimatedVisibility(
                    visible = contentVisible,
                    enter = fadeIn(tween(AppMotion.SmoothMillis, delayMillis = 40)) +
                        slideInVertically(tween(AppMotion.ScreenMillis)) { it / 10 }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp)
                            .padding(top = handleTopInset + 4.dp, bottom = 18.dp)
                    ) {
                        Text(text = n.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (n.date.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Text(
                                    text = "发布 ${n.date}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = n.content,
                            style = MaterialTheme.typography.bodyMedium,
                            lineHeight = MaterialTheme.typography.bodyLarge.lineHeight
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Button(
                            onClick = { dismiss() },
                            modifier = Modifier.fillMaxWidth(),
                            shape = AppShapes.Pill
                        ) {
                            Text("关闭")
                        }
                    }
                }
            }
        }

        if (showFestivalMockDialog) {
            val currentMock = com.glassous.betterhrbust.core.util.DebugFestivalMock.selectedFestival
            GlassAlertDialog(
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
                    TextButton(onClick = { showFestivalMockDialog = false }) {
                        Text("关闭")
                    }
                }
            )
        }

        if (debugBuild && showAppIconDialog) {
            GlassAlertDialog(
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
                    TextButton(onClick = { showAppIconDialog = false }) {
                        Text("关闭")
                    }
                }
            )
        }

        if (showClearCacheDialog) {
            GlassAlertDialog(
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
                    TextButton(onClick = { showClearCacheDialog = false }) {
                        Text("取消")
                    }
                }
            )
        }

        if (showLogoutDialog) {
            GlassAlertDialog(
                onDismissRequest = { showLogoutDialog = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                title = { Text("退出登录") },
                text = { Text("将清除会话并返回登录页。") },
                confirmButton = {
                    TextButton(onClick = {
                        showLogoutDialog = false
                        coroutineScope.launch {
                            authRepo.logout().collect {
                                onLogout()
                            }
                        }
                    }) {
                        Text("确定退出", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showLogoutDialog = false }) {
                        Text("取消")
                    }
                }
            )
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
    sharedOrigin: SecondarySharedOrigin? = null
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
                .pressClickable(pressedScale = 0.985f, onClick = onClick)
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
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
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
        SegmentedControl(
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
