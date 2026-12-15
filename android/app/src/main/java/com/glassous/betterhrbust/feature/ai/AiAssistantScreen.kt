package com.glassous.betterhrbust.feature.ai

import com.glassous.betterhrbust.feature.onboarding.guideHighlight
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.glassous.betterhrbust.R
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.ui.LocalTopContentInset
import com.glassous.betterhrbust.core.ui.isTabletDevice
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.betterhrbust.core.ui.components.BentoAccentCard
import com.glassous.betterhrbust.core.ui.components.FloatingBottomSheet
import com.glassous.betterhrbust.core.ui.components.FloatingSheetSectionPosition
import com.glassous.betterhrbust.core.ui.components.GlassAlertDialog
import com.glassous.betterhrbust.core.ui.components.GlassTopBarIconButton
import com.glassous.betterhrbust.core.ui.components.LiquidGlassSwitch
import com.glassous.betterhrbust.core.ui.components.LocalLiquidGlassEnabled
import com.glassous.betterhrbust.core.ui.components.LocalPageContentBackdrop
import com.glassous.betterhrbust.core.ui.components.MarkdownText
import com.glassous.betterhrbust.core.ui.components.PageTopBarHeight
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.components.glassSurface
import com.glassous.betterhrbust.core.ui.components.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.components.rememberFloatingBottomSheetState
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.glassous.betterhrbust.core.ui.theme.pressClickable
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import java.text.SimpleDateFormat
import java.time.LocalTime
import java.util.Date
import java.util.Locale

/**
 * BetterHRBUST 对话式 AI 教务与课表助手页面（MD3E + Today 风格）。
 *
 * - 支持打字输入、系统原生语音输入、通知/课表截图喂图（带可选上下范围裁剪）；
 * - 通过 Function Calling 查询本机缓存的 GPA、成绩单、学分进度、课表、考试、公告与脱敏学籍；
 * - 支持一句话或截图完成新增课程、调课/换教室、取消某次排课、删除自定义课与还原，
 *   并在对话气泡内渲染交互式确认卡片，用户确认后再经 Room 事务保存并同步小组件与上课提醒。
 */
@Composable
fun AiAssistantScreen(
    onBack: () -> Unit,
    onJumpToTimetable: (targetWeek: Int, targetDay: Int, feedbackMessage: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val inputFocusRequester = remember { FocusRequester() }
    val vm: AiAssistantViewModel = viewModel()
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showCropSheet by remember { mutableStateOf(false) }
    var voiceNoticeTip by remember { mutableStateOf("") }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            vm.pickImage(context, uri)
        }
    }

    val voiceController = rememberVoiceInputController(
        useDeepSeekAsr = vm.settings.isDeepSeekOfficial && vm.settings.apiKeyConfigured,
        readApiKey = { vm.readApiKey() },
        onFinalText = { spoken, action ->
            voiceNoticeTip = ""
            val current = vm.inputText.trim()
            vm.inputText = if (current.isEmpty()) spoken else "$current $spoken"
            if (action == VoiceFinishAction.SEND) {
                vm.sendMessage()
            }
        },
        onError = { err ->
            voiceNoticeTip = err
        },
        onUnavailableFallback = { tip ->
            voiceNoticeTip = tip
            // 国产 ROM 未安装系统语音引擎时，立刻聚焦输入框并拉起输入法键盘（方便直点输入法语音键）
            runCatching { inputFocusRequester.requestFocus() }
            keyboardController?.show()
        }
    )

    val triggerVoiceInput: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        voiceNoticeTip = ""
        voiceController.toggleListening()
    }

    LaunchedEffect(vm.transientToast) {
        if (vm.transientToast.isNotBlank()) {
            val text = vm.transientToast
            vm.transientToast = ""
            snackbarHostState.showSnackbar(text)
        }
    }

    // 固定底部内容留白（仅依赖导航栏高度，不随软键盘 ime 与输入栏形态变化而变动），
    // 确保进入/退出输入与流式输出期间欢迎页和对话列表位置固定、不弹跳、不自动跟随。
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val contentBottomInset = navBottom + 104.dp

    val aiContentBackdrop = rememberLayerBackdrop()

    // 页面底色与内容一同录入 aiContentBackdrop，确保液态玻璃（顶部按钮与底部输入栏）
    // 能正确采集到底部背景与发送/回复文字，避免透明底导致离屏层采样发黑或丢失内容。
    Box(
        modifier = modifier.fillMaxSize()
    ) {
        // 内容层铺满整屏，不再为输入区预留布局高度：输入区以悬浮方式叠加在其之上，
        // 滚动时内容可真正从输入区与顶栏按钮背后穿过并参与高斯模糊/液态玻璃采样。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(aiContentBackdrop)
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter
        ) {
            if (vm.messages.isEmpty()) {
                AiWelcomeContent(
                    settings = vm.settings,
                    onOpenSettings = { showSettingsSheet = true },
                    onQuickPrompt = { prompt ->
                        if (!vm.settings.apiKeyConfigured) {
                            showSettingsSheet = true
                        } else {
                            vm.sendQuickPrompt(prompt)
                        }
                    },
                    onPickImage = {
                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onStartVoice = triggerVoiceInput,
                    bottomContentPadding = contentBottomInset,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp)
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = pageTopBarTopPadding(extra = 8.dp),
                        bottom = contentBottomInset
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(vm.messages, key = { it.id }) { msg ->
                        when (msg) {
                            is AiChatMessage.User -> UserMessageBubble(msg)
                            is AiChatMessage.Assistant -> AssistantMessageBubble(
                                message = msg,
                                onConfirmProposal = { propId -> vm.confirmProposal(msg.id, propId) },
                                onDismissProposal = { propId -> vm.dismissProposal(msg.id, propId) },
                                onSelectMoveCandidate = { propId, cell -> vm.selectMoveCandidate(msg.id, propId, cell) },
                                onOpenTimetable = { week, day, feedback ->
                                    onJumpToTimetable(week, day, feedback)
                                }
                            )
                            is AiChatMessage.Error -> ErrorMessageBubble(
                                message = msg,
                                onOpenSettings = { showSettingsSheet = true }
                            )
                        }
                    }
                }
            }
        }

        CompositionLocalProvider(LocalPageContentBackdrop provides aiContentBackdrop) {
            // 悬浮多模态输入区（参考 Whitz 双形态设计，严格对齐 ime ∪ navigationBars）
            AiComposerDock(
                modifier = Modifier.align(Alignment.BottomCenter),
                inputText = vm.inputText,
                onInputChange = {
                    vm.inputText = it
                    if (voiceNoticeTip.isNotBlank() && it.isNotEmpty()) voiceNoticeTip = ""
                },
                inputFocusRequester = inputFocusRequester,
                isResponding = vm.isResponding,
                isDecodingImage = vm.isDecodingImage,
                pendingBitmap = vm.pendingBitmap,
                hasCrop = vm.pendingCropRange.start > 0.01f || vm.pendingCropRange.endInclusive < 0.99f,
                voiceController = voiceController,
                voiceNoticeTip = voiceNoticeTip,
                onDismissVoiceTip = { voiceNoticeTip = "" },
                onTriggerVoice = triggerVoiceInput,
                onCancelVoice = {
                    voiceNoticeTip = ""
                    voiceController.cancelListening()
                },
                onPickImage = {
                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onOpenCrop = { showCropSheet = true },
                onClearImage = { vm.clearPendingImage() },
                onSend = {
                    voiceNoticeTip = ""
                    if (voiceController.isListening || voiceController.isTranscribing) {
                        voiceController.stopListening()
                    }
                    vm.sendMessage()
                },
                onStop = { vm.stopGeneration() }
            )

            if (context.packageName.endsWith(".widgetpreview")) {
                LaunchedEffect(vm.historySessions.size) {
                    if (vm.messages.isEmpty() && vm.historySessions.isNotEmpty()) {
                        vm.loadHistorySession(vm.historySessions.first().id)
                    }
                }
            }

            // 顶部渐隐固定顶栏（固定贴齐状态栏下方，键盘弹出时绝不被顶出屏幕）
            AiAssistantTopBar(
                hasConversation = vm.messages.isNotEmpty(),
                historyCount = vm.historySessions.size,
                onBack = {
                    if (voiceController.isListening || voiceController.isTranscribing) {
                        voiceController.stopListening()
                    }
                    onBack()
                },
                onOpenHistory = { showHistorySheet = true },
                onNewChat = {
                    voiceNoticeTip = ""
                    if (voiceController.isListening || voiceController.isTranscribing) {
                        voiceController.stopListening()
                    }
                    vm.startNewChat()
                },
                onOpenSettings = { showSettingsSheet = true }
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(bottom = 92.dp, start = 16.dp, end = 16.dp)
        )
    }

    if (showHistorySheet) {
        AiHistoryBottomSheet(
            sessions = vm.historySessions,
            activeSessionId = vm.currentSessionId,
            onDismiss = { showHistorySheet = false },
            onSelectSession = { sessionId ->
                voiceNoticeTip = ""
                if (voiceController.isListening || voiceController.isTranscribing) {
                    voiceController.stopListening()
                }
                vm.loadHistorySession(sessionId)
                showHistorySheet = false
            },
            onDeleteSession = { sessionId ->
                vm.deleteHistorySession(sessionId)
            }
        )
    }

    if (showSettingsSheet) {
        AiSettingsBottomSheet(
            settings = vm.settings,
            readApiKey = vm::readApiKey,
            onDismiss = { showSettingsSheet = false },
            onSave = { key, clearKey, baseUrl, model, sendProfile, autoFillCaptcha, silentLogin ->
                vm.saveSettings(
                    apiKeyInput = key,
                    clearKey = clearKey,
                    baseUrl = baseUrl,
                    model = model,
                    sendMaskedProfile = sendProfile,
                    autoFillCaptcha = autoFillCaptcha,
                    silentLogin = silentLogin
                )
                showSettingsSheet = false
            }
        )
    }

    val cropBmp = vm.pendingBitmap
    if (showCropSheet && cropBmp != null && !cropBmp.isRecycled) {
        ImageCropBottomSheet(
            bitmap = cropBmp,
            cropRange = vm.pendingCropRange,
            onCropChange = { vm.pendingCropRange = it },
            onReset = { vm.resetCropRange() },
            onDismiss = { showCropSheet = false }
        )
    }
}

@Composable
private fun AiAssistantTopBar(
    hasConversation: Boolean,
    historyCount: Int,
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
    onNewChat: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val backgroundColor = MaterialTheme.colorScheme.background
    val barFadeBrush = remember(backgroundColor) {
        Brush.verticalGradient(
            0.00f to backgroundColor.copy(alpha = 0.88f),
            0.55f to backgroundColor.copy(alpha = 0.72f),
            0.84f to backgroundColor.copy(alpha = 0.36f),
            1.00f to backgroundColor.copy(alpha = 0f)
        )
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(LocalTopContentInset.current)
                .background(backgroundColor.copy(alpha = 0.88f))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(PageTopBarHeight)
                .background(barFadeBrush)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassTopBarIconButton(
                    onClick = onBack,
                    size = 42.dp
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AI 助手",
                        style = MaterialTheme.typography.titleLarge.copy(letterSpacing = (-0.2).sp),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                GlassTopBarIconButton(
                    onClick = onOpenHistory,
                    size = 40.dp
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = if (historyCount > 0) "对话历史（$historyCount）" else "对话历史",
                        modifier = Modifier.size(20.dp)
                    )
                }

                if (hasConversation) {
                    GlassTopBarIconButton(
                        onClick = onNewChat,
                        size = 40.dp
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "新建对话",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                GlassTopBarIconButton(
                    onClick = onOpenSettings,
                    size = 40.dp
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "AI 设置",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AiWelcomeContent(
    settings: AiAssistantSettings,
    onOpenSettings: () -> Unit,
    onQuickPrompt: (String) -> Unit,
    onPickImage: () -> Unit,
    onStartVoice: () -> Unit,
    modifier: Modifier = Modifier,
    bottomContentPadding: Dp = 0.dp
) {
    val greeting = remember {
        when (LocalTime.now().hour) {
            in 5..10 -> "早上好"
            in 11..13 -> "中午好"
            in 14..17 -> "下午好"
            else -> "晚上好"
        }
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = pageTopBarTopPadding(extra = 10.dp),
                bottom = 20.dp + bottomContentPadding
            ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 顶部 Bento Hero 欢迎卡片（延续概览页 MD3E 有机底纹风格）
        BentoAccentCard(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.62f),
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            decorShape = AppShapes.CookieBadge,
            decorSize = 112.dp,
            decorOffsetX = 24.dp,
            decorOffsetY = (-24).dp,
            contentPadding = PaddingValues(18.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_ai_copilot),
                    contentDescription = "AI 助手",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$greeting，随时问我",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "查课表、GPA、考试，或直接一句话加课、调课、删课与识别截图",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                    )
                }
            }
        }

        if (!settings.apiKeyConfigured) {
            TonalSurfaceCard(
                shape = AppShapes.BentoCard,
                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f),
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                contentPadding = PaddingValues(16.dp),
                onClick = onOpenSettings
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.deepseek),
                        contentDescription = "DeepSeek",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "先配置 DeepSeek API Key",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "密钥由 Android Keystore 加密存于本机，点此立即设置",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Text(
            text = "试试这样问我",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        // 2×2 Bento 快捷提问卡片（固定双行副标题等高对称，消除 IntrinsicSize.Max 二次测量）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            QuickPromptBentoCard(
                icon = Icons.Default.School,
                title = "学业与绩点",
                subtitle = "查 GPA、学位绩点与学分进度",
                tint = MaterialTheme.colorScheme.primary,
                onClick = { onQuickPrompt("帮我查一下现在的必修课 GPA、学位绩点和学分完成进度") },
                modifier = Modifier.weight(1f)
            )
            QuickPromptBentoCard(
                icon = Icons.Default.CalendarMonth,
                title = "今天与明天课表",
                subtitle = "时间、教室与任课老师",
                tint = MaterialTheme.colorScheme.tertiary,
                onClick = { onQuickPrompt("今天和明天都有什么课？几点在哪个教室？") },
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            QuickPromptBentoCard(
                icon = Icons.AutoMirrored.Filled.EventNote,
                title = "近期考试安排",
                subtitle = "考场、时间与倒计时",
                tint = MaterialTheme.colorScheme.secondary,
                onClick = { onQuickPrompt("帮我查一下最近有哪些考试安排、时间和考场") },
                modifier = Modifier.weight(1f)
            )
            QuickPromptBentoCard(
                icon = Icons.Default.EditCalendar,
                title = "一句话加课",
                subtitle = "本周周四下午1点半加算法课",
                tint = MaterialTheme.colorScheme.primary,
                onClick = { onQuickPrompt("帮我在本周周四下午1点半的时候加一节算法课") },
                modifier = Modifier.weight(1f)
            )
        }

        // 多模态快捷入口（发截图 / 语音说）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TonalSurfaceCard(
                shape = AppShapes.Card,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                onClick = onPickImage,
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Image,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "发通知截图",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Text(
                            text = "调课/补课自动识图",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            TonalSurfaceCard(
                shape = AppShapes.Card,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                onClick = onStartVoice,
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "语音提问",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Text(
                            text = "动嘴查课或调课",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickPromptBentoCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    TonalSurfaceCard(
        shape = AppShapes.BentoCard,
        contentPadding = PaddingValues(14.dp),
        onClick = onClick,
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = tint.copy(alpha = 0.14f),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun UserMessageBubble(msg: AiChatMessage.User) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val thumb = msg.thumbnail
                if (thumb != null && !thumb.isRecycled) {
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = "已发送的图片",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                } else if (msg.hadImage) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Image,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Text("已附带一张图片", style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (msg.text.isNotBlank()) {
                    Text(
                        text = msg.text,
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 21.sp
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssistantMessageBubble(
    message: AiChatMessage.Assistant,
    onConfirmProposal: (String) -> Unit,
    onDismissProposal: (String) -> Unit,
    onSelectMoveCandidate: (String, TimetableCell) -> Unit,
    onOpenTimetable: (Int, Int, String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (message.toolTraces.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                message.toolTraces.forEach { trace ->
                    ToolTraceChip(trace)
                }
            }
        }

        if (message.isLoading && message.markdown.isBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp
                )
                Text(
                    text = if (message.toolTraces.any { it.isRunning }) {
                        "正在读取你的本地教务数据…"
                    } else {
                        "正在思考并整理回复…"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (message.markdown.isNotBlank()) {
            MarkdownText(markdown = message.markdown)
        }

        // 对话内联交互式课表变更确认卡片
        message.proposals.forEach { proposal ->
            TimetableProposalCard(
                proposal = proposal,
                onConfirm = { onConfirmProposal(proposal.id) },
                onDismiss = { onDismissProposal(proposal.id) },
                onSelectCandidate = { cell -> onSelectMoveCandidate(proposal.id, cell) },
                onOpenTimetable = {
                    onOpenTimetable(
                        proposal.jumpWeek,
                        proposal.jumpDay,
                        proposal.statusMessage.ifBlank { "已定位到第 ${proposal.jumpWeek} 周课表" }
                    )
                }
            )
        }
    }
}

@Composable
private fun ToolTraceChip(trace: ToolCallTrace) {
    val container = when {
        trace.isError -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
        trace.isRunning -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val content = when {
        trace.isError -> MaterialTheme.colorScheme.onErrorContainer
        trace.isRunning -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = AppShapes.Pill,
        color = container
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (trace.isRunning) {
                CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    strokeWidth = 1.6.dp,
                    color = content
                )
            } else {
                Icon(
                    imageVector = if (trace.isError) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = if (trace.summary.isNotBlank()) "${trace.label} · ${trace.summary}" else trace.label,
                style = MaterialTheme.typography.labelSmall,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TimetableProposalCard(
    proposal: TimetableActionProposal,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onSelectCandidate: (TimetableCell) -> Unit,
    onOpenTimetable: () -> Unit
) {
    val badgeTitle: String
    val badgeIcon: ImageVector
    val badgeBg: Color
    val badgeFg: Color
    val confirmLabel: String

    when (proposal) {
        is TimetableActionProposal.AddCourse -> {
            badgeTitle = if (proposal.category == "lab") "新增实验课" else "新增课程"
            badgeIcon = Icons.Default.EditCalendar
            badgeBg = MaterialTheme.colorScheme.primaryContainer
            badgeFg = MaterialTheme.colorScheme.onPrimaryContainer
            confirmLabel = "确认加入课表"
        }
        is TimetableActionProposal.MoveCourse -> {
            badgeTitle = if (proposal.isRoomOnlyChange) "更换教室" else "临时调课"
            badgeIcon = Icons.Default.SwapHoriz
            badgeBg = MaterialTheme.colorScheme.tertiaryContainer
            badgeFg = MaterialTheme.colorScheme.onTertiaryContainer
            confirmLabel = "确认保存调课"
        }
        is TimetableActionProposal.DeleteOrRestore -> {
            badgeTitle = when (proposal.kind) {
                DeleteRestoreKind.DELETE_CUSTOM -> "删除自定义课"
                DeleteRestoreKind.CANCEL_SCHEDULED -> "取消该次排课"
                DeleteRestoreKind.RESTORE_RESCHEDULE -> "还原原排课"
                DeleteRestoreKind.RESTORE_CANCELLED -> "恢复已取消课"
            }
            badgeIcon = Icons.Default.DeleteOutline
            val destructive = proposal.kind == DeleteRestoreKind.DELETE_CUSTOM ||
                proposal.kind == DeleteRestoreKind.CANCEL_SCHEDULED
            badgeBg = if (destructive) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
            badgeFg = if (destructive) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
            confirmLabel = if (destructive) "确认执行" else "确认恢复"
        }
    }

    TonalSurfaceCard(
        shape = AppShapes.BentoCard,
        contentPadding = PaddingValues(15.dp),
        modifier = Modifier.border(
            width = 1.dp,
            color = badgeBg.copy(alpha = 0.85f),
            shape = AppShapes.BentoCard
        )
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // 卡片头：操作徽章 + 课程名
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(shape = AppShapes.Pill, color = badgeBg) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(badgeIcon, contentDescription = null, tint = badgeFg, modifier = Modifier.size(14.dp))
                        Text(badgeTitle, style = MaterialTheme.typography.labelSmall, color = badgeFg, fontWeight = FontWeight.SemiBold)
                    }
                }
                val title = when (proposal) {
                    is TimetableActionProposal.AddCourse -> proposal.courseName
                    is TimetableActionProposal.MoveCourse -> proposal.courseName
                    is TimetableActionProposal.DeleteOrRestore -> proposal.courseName
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            // 变更详情区
            when (proposal) {
                is TimetableActionProposal.AddCourse -> {
                    ProposalDetailLine("时间", "${proposal.dateSummary} · ${proposal.timeLabel}")
                    if (proposal.location.isNotBlank()) ProposalDetailLine("地点", proposal.location)
                    if (proposal.teacher.isNotBlank()) ProposalDetailLine("教师", proposal.teacher)
                    if (proposal.note.isNotBlank()) ProposalDetailLine("备注", proposal.note)
                    if (proposal.conflictWarning.isNotBlank()) {
                        ProposalWarningBanner(proposal.conflictWarning)
                    }
                    if (proposal.duplicateWarning.isNotBlank()) {
                        ProposalWarningBanner(proposal.duplicateWarning)
                    }
                }

                is TimetableActionProposal.MoveCourse -> {
                    if (proposal.candidates.size > 1 && proposal.status == ProposalStatus.PENDING) {
                        Text(
                            text = "匹配到多门原课程，请点选要调整的那一门：",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            proposal.candidates.forEach { cell ->
                                val selected = proposal.sourceCell?.id == cell.id
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onSelectCandidate(cell) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(selected = selected, onClick = { onSelectCandidate(cell) })
                                        Column {
                                            Text(cell.courseName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "${AiAssistantPrompt.weekdayCn(cell.day)} 第${cell.sectionIndex}大节 · ${cell.location.ifBlank { "待定" }} · ${cell.teacher.ifBlank { "未知教师" }}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    ProposalDetailLine("原排课", proposal.sourceSummary)
                    ProposalDetailLine("调整后", proposal.targetSummary)
                    if (proposal.classNotice.isNotBlank()) {
                        val isWarn = proposal.classNotice.contains("⚠") || proposal.classNotice.contains("自行核对")
                        if (isWarn) ProposalWarningBanner(proposal.classNotice)
                        else ProposalDetailLine("班级", proposal.classNotice)
                    }
                    if (proposal.conflictWarning.isNotBlank()) {
                        ProposalWarningBanner(proposal.conflictWarning)
                    }
                }

                is TimetableActionProposal.DeleteOrRestore -> {
                    ProposalDetailLine("目标", proposal.timeSummary)
                    ProposalDetailLine("说明", proposal.detailSummary)
                    if (proposal.reason.isNotBlank()) ProposalDetailLine("备注", proposal.reason)
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

            // 操作按钮 / 执行结果区
            when (proposal.status) {
                ProposalStatus.PENDING, ProposalStatus.FAILED -> {
                    if (proposal.status == ProposalStatus.FAILED && proposal.statusMessage.isNotBlank()) {
                        Text(
                            text = proposal.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    val canConfirm = proposal !is TimetableActionProposal.MoveCourse || proposal.sourceCell != null
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("取消", maxLines = 1, softWrap = false)
                        }
                        Button(
                            enabled = canConfirm,
                            onClick = onConfirm,
                            modifier = Modifier.weight(1.5f)
                        ) {
                            Text(confirmLabel, maxLines = 1, softWrap = false)
                        }
                    }
                }

                ProposalStatus.EXECUTING -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("正在保存到本地课表并刷新小组件…", style = MaterialTheme.typography.bodySmall)
                    }
                }

                ProposalStatus.APPLIED -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = proposal.statusMessage.ifBlank { "已保存到课表" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        TextButton(onClick = onOpenTimetable) {
                            Text("去课表查看", maxLines = 1, softWrap = false)
                        }
                    }
                }

                ProposalStatus.DISMISSED -> {
                    Text(
                        text = proposal.statusMessage.ifBlank { "已取消，未修改课表" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ProposalDetailLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(44.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ProposalWarningBanner(text: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ErrorMessageBubble(
    message: AiChatMessage.Error,
    onOpenSettings: () -> Unit
) {
    Surface(
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Default.ErrorOutline, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                text = message.message,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            if (message.showSettingsAction) {
                TextButton(
                    onClick = onOpenSettings,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer)
                ) {
                    Text("去设置", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun AiComposerDock(
    modifier: Modifier = Modifier,
    inputText: String,
    onInputChange: (String) -> Unit,
    inputFocusRequester: FocusRequester,
    isResponding: Boolean,
    isDecodingImage: Boolean,
    pendingBitmap: Bitmap?,
    hasCrop: Boolean,
    voiceController: VoiceInputController,
    voiceNoticeTip: String,
    onDismissVoiceTip: () -> Unit,
    onTriggerVoice: () -> Unit,
    onCancelVoice: () -> Unit,
    onPickImage: () -> Unit,
    onOpenCrop: () -> Unit,
    onClearImage: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    val isDark = LocalDarkTheme.current
    val dockSurface = defaultTonalCardColor()
    val borderColor = if (isDark) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    // 底部轻柔过渡遮罩：保持较低不透明度，让底部发送/回复文字在输入栏背后仍清晰可见并参与液态玻璃采样。
    val scrimColor = MaterialTheme.colorScheme.background
    val dockScrimBrush = remember(scrimColor) {
        Brush.verticalGradient(
            0.00f to scrimColor.copy(alpha = 0f),
            0.45f to scrimColor.copy(alpha = 0.22f),
            1.00f to scrimColor.copy(alpha = 0.56f)
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(dockScrimBrush)
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .padding(start = 12.dp, end = 12.dp, top = 22.dp, bottom = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 760.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 自研语音录音/转写 UI 浮卡（支持 DeepSeek ASR 波形与原生语音识别状态）
            AnimatedVisibility(
                visible = voiceController.isListening || voiceController.isTranscribing,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                AiVoiceRecorderCard(
                    voiceController = voiceController,
                    onInsert = { voiceController.insertListening() },
                    onSend = { voiceController.sendListening() },
                    onCancel = onCancelVoice
                )
            }

            // 语音降级/提示条（始终贴齐输入栏上方，绝不被键盘遮挡）
            AnimatedVisibility(
                visible = !voiceController.isListening && voiceNoticeTip.isNotBlank(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = AppShapes.Card,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = voiceNoticeTip,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onDismissVoiceTip,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "关闭提示",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // 已选图片预览与裁剪条
            AnimatedVisibility(
                visible = pendingBitmap != null || isDecodingImage,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = AppShapes.Card,
                    color = dockSurface,
                    modifier = Modifier.border(1.dp, borderColor, AppShapes.Card)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isDecodingImage) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            Text("正在读取图片…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        } else if (pendingBitmap != null && !pendingBitmap.isRecycled) {
                            Image(
                                bitmap = pendingBitmap.asImageBitmap(),
                                contentDescription = "待发送图片预览",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (hasCrop) "已选图片（已裁剪上下范围）" else "已选图片（将随消息发送）",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "可补充说明，或直接点发送识别",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            Surface(
                                shape = AppShapes.Pill,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .clip(AppShapes.Pill)
                                    .pressClickable(onClick = onOpenCrop)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Crop,
                                        contentDescription = "裁剪图片",
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        "裁剪",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            IconButton(
                                onClick = onClearImage,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "移除图片",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            val isTablet = isTabletDevice()
            val screenWidthDp = LocalConfiguration.current.screenWidthDp
            val density = LocalDensity.current
            val multilineCollapseHysteresisPx = remember(density) { with(density) { 12.dp.toPx() } }
            var isInputFocused by remember { mutableStateOf(false) }
            var composerExpanded by remember { mutableStateOf(false) }
            var isMultilineLayout by remember { mutableStateOf(false) }
            var singleLineAvailableWidthPx by remember(screenWidthDp) { mutableFloatStateOf(0f) }
            BackHandler(enabled = composerExpanded) { composerExpanded = false }

            LaunchedEffect(inputText, composerExpanded) {
                when {
                    composerExpanded || inputText.contains('\n') -> isMultilineLayout = true
                    inputText.isEmpty() -> isMultilineLayout = false
                }
            }

            val isComposerActive = isInputFocused ||
                inputText.isNotEmpty() ||
                pendingBitmap != null ||
                isDecodingImage ||
                voiceController.isListening ||
                voiceController.isTranscribing ||
                composerExpanded ||
                isMultilineLayout

            val composerBottomPadding by animateDpAsState(
                targetValue = if (isComposerActive) 4.dp else 14.dp,
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                label = "aiComposerBottomPadding"
            )
            val composerHorizontalInset by animateDpAsState(
                targetValue = if (isComposerActive) 0.dp else if (isTablet) 64.dp else 18.dp,
                animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                label = "aiComposerHorizontalInset"
            )
            val composerCapsuleMinHeight by animateDpAsState(
                targetValue = if (isComposerActive) 48.dp else if (isTablet) 104.dp else 62.dp,
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                label = "aiComposerCapsuleMinHeight"
            )
            val composerCapsuleCorner by animateDpAsState(
                targetValue = when {
                    isMultilineLayout -> 24.dp
                    isComposerActive -> 26.dp
                    else -> 30.dp
                },
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                label = "aiComposerCapsuleCorner"
            )
            val imageButtonSize by animateDpAsState(
                targetValue = if (isComposerActive) 48.dp else 60.dp,
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                label = "aiImageButtonSize"
            )

            // 参考 Whitz 双形态悬浮输入栏，并接入与 FloatingBottomSheet 一致的液态玻璃参数
            val contentBackdrop = LocalPageContentBackdrop.current
            val liquidGlassEnabled = LocalLiquidGlassEnabled.current
            val translucentDockSurface = dockSurface.copy(alpha = if (isDark) 0.70f else 0.74f)
            val canSend = !isDecodingImage && (inputText.isNotBlank() || pendingBitmap != null)
            val canExpandInput = inputText.length > 60 || inputText.contains('\n') || composerExpanded

            val voiceActionButton: @Composable () -> Unit = {
                IconButton(
                    enabled = !isResponding && !voiceController.isTranscribing,
                    onClick = onTriggerVoice,
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = if (voiceController.isListening) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else Color.Transparent,
                        contentColor = if (voiceController.isListening) {
                            MaterialTheme.colorScheme.primary
                        } else MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = if (voiceController.isListening) Icons.Default.GraphicEq else Icons.Default.Mic,
                        contentDescription = if (voiceController.isListening) "停止语音输入" else "语音输入",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            val sendActionButton: @Composable () -> Unit = {
                Surface(
                    onClick = {
                        if (isResponding) {
                            onStop()
                        } else if (canSend) {
                            composerExpanded = false
                            onSend()
                        }
                    },
                    enabled = isResponding || canSend,
                    shape = CircleShape,
                    color = when {
                        isResponding -> MaterialTheme.colorScheme.errorContainer
                        canSend -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    contentColor = when {
                        isResponding -> MaterialTheme.colorScheme.onErrorContainer
                        canSend -> MaterialTheme.colorScheme.onPrimary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    },
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isResponding) Icons.Default.Stop else Icons.AutoMirrored.Filled.Send,
                            contentDescription = if (isResponding) "停止生成" else "发送",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .registerInputField()
                    .padding(
                        start = composerHorizontalInset.coerceAtLeast(0.dp),
                        end = composerHorizontalInset.coerceAtLeast(0.dp),
                        bottom = composerBottomPadding.coerceAtLeast(0.dp)
                    ),
                verticalAlignment = Alignment.Bottom
            ) {
                // 单行态：左侧独立圆形图片上传按钮；多行态自动收起并移入输入框第二行
                AnimatedVisibility(
                    visible = !isMultilineLayout,
                    enter = fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()) +
                        expandHorizontally(
                            expandFrom = Alignment.Start,
                            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
                        ),
                    exit = fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()) +
                        shrinkHorizontally(
                            shrinkTowards = Alignment.Start,
                            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(imageButtonSize.coerceAtLeast(0.dp))
                            .clip(CircleShape)
                            .clickable(enabled = !isResponding && !isDecodingImage, onClick = onPickImage),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .glassSurface(
                                    backdrop = contentBackdrop,
                                    shape = { CircleShape },
                                    tintColor = translucentDockSurface,
                                    blurRadius = 26.dp,
                                    refractionHeight = 18.dp,
                                    refractionAmount = 22.dp,
                                    liquidGlassEnabled = liquidGlassEnabled,
                                    depthEffect = true,
                                )
                        )
                        Icon(
                            imageVector = Icons.Outlined.Image,
                            contentDescription = "选择图片或通知截图",
                            tint = if (!isResponding && !isDecodingImage) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            },
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // 右侧双形态主输入胶囊（多行时自动占满整行宽度）
                val capsuleShape = RoundedCornerShape(composerCapsuleCorner.coerceAtLeast(0.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = composerCapsuleMinHeight.coerceAtLeast(0.dp))
                        .clip(capsuleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { inputFocusRequester.requestFocus() }
                        ),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .glassSurface(
                                backdrop = contentBackdrop,
                                shape = { capsuleShape },
                                tintColor = translucentDockSurface,
                                blurRadius = 26.dp,
                                refractionHeight = 18.dp,
                                refractionAmount = 22.dp,
                                liquidGlassEnabled = liquidGlassEnabled,
                                depthEffect = true,
                            )
                    )

                    val inputMinHeight by animateDpAsState(
                        targetValue = if (composerExpanded) 200.dp else 24.dp,
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                        label = "aiInputMinHeight"
                    )
                    val inputMaxHeight by animateDpAsState(
                        targetValue = if (composerExpanded) 240.dp else 110.dp,
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                        label = "aiInputMaxHeight"
                    )
                    val safeInputMinHeight = inputMinHeight.coerceAtLeast(24.dp)
                    val safeInputMaxHeight = inputMaxHeight.coerceAtLeast(safeInputMinHeight)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec())
                    ) {
                        // 第一行：输入区（保持 BasicTextField 组合树位置不变，切换单/多行不丢焦点）
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = if (isMultilineLayout) 0.dp else 38.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(if (isMultilineLayout) Alignment.TopStart else Alignment.CenterStart)
                                    .padding(
                                        start = 4.dp,
                                        end = if (isMultilineLayout) 4.dp else 84.dp,
                                        top = 6.dp,
                                        bottom = if (isMultilineLayout) 4.dp else 6.dp
                                    )
                            ) {
                                if (inputText.isEmpty()) {
                                    Text(
                                        text = "问 GPA、查课、调课，或发截图…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = inputText,
                                    onValueChange = { onInputChange(it.take(4000)) },
                                    enabled = !isResponding,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        lineHeight = 22.sp
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    maxLines = Int.MAX_VALUE,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                    keyboardActions = KeyboardActions(onSend = {
                                        if (canSend && !isResponding) {
                                            composerExpanded = false
                                            onSend()
                                        }
                                    }),
                                    onTextLayout = { layoutResult ->
                                        if (inputText.isEmpty()) {
                                            isMultilineLayout = false
                                        } else if (composerExpanded || inputText.contains('\n')) {
                                            isMultilineLayout = true
                                        } else if (!isMultilineLayout) {
                                            if (layoutResult.size.width > 0) {
                                                singleLineAvailableWidthPx = layoutResult.size.width.toFloat()
                                            }
                                            if (layoutResult.lineCount > 1) {
                                                isMultilineLayout = true
                                            }
                                        } else {
                                            val firstLineWidth = if (layoutResult.lineCount > 0) {
                                                layoutResult.getLineRight(0)
                                            } else 0f
                                            val canCollapse = layoutResult.lineCount <= 1 &&
                                                singleLineAvailableWidthPx > 0f &&
                                                firstLineWidth <= (singleLineAvailableWidthPx - multilineCollapseHysteresisPx)
                                            if (canCollapse) {
                                                isMultilineLayout = false
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = safeInputMinHeight, max = safeInputMaxHeight)
                                        .focusRequester(inputFocusRequester)
                                        .onFocusChanged { isInputFocused = it.isFocused }
                                )
                            }

                            // 单行态：语音与发送按钮贴右居中
                            if (!isMultilineLayout) {
                                Row(
                                    modifier = Modifier.align(Alignment.CenterEnd),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    voiceActionButton()
                                    sendActionButton()
                                }
                            }
                        }

                        // 多行态第二行：图片、展开/收起按钮靠左，语音、发送按钮靠右
                        if (isMultilineLayout) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                IconButton(
                                    enabled = !isResponding && !isDecodingImage,
                                    onClick = onPickImage,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Image,
                                        contentDescription = "选择图片或通知截图",
                                        tint = if (!isResponding && !isDecodingImage) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                AnimatedVisibility(
                                    visible = canExpandInput,
                                    enter = fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()) +
                                        scaleIn(initialScale = 0.8f, animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()),
                                    exit = fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()) +
                                        scaleOut(targetScale = 0.8f, animationSpec = MaterialTheme.motionScheme.fastSpatialSpec())
                                ) {
                                    IconButton(
                                        onClick = { composerExpanded = !composerExpanded },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (composerExpanded) Icons.Default.CloseFullscreen else Icons.Default.OpenInFull,
                                            contentDescription = if (composerExpanded) "收起输入框" else "展开输入框",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.weight(1f))

                                voiceActionButton()
                                sendActionButton()
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * AI 模型设置面板：AI 助手页顶栏「设置」与「我的 → AI 模型设置」共用同一套面板。
 *
 * 模型固定为 [AiAssistantSettings.DEFAULT_MODEL]（deepseek-flash），不再暴露模型选择；
 * 仅保留 API Key、脱敏学籍开关与自定义兼容接口地址。
 */
@Composable
fun AiSettingsBottomSheet(
    settings: AiAssistantSettings,
    showLoginAssist: Boolean = false,
    highlightApiKey: Boolean = false,
    readApiKey: () -> String = { "" },
    onDismiss: () -> Unit,
    onSave: (
        apiKey: String,
        clearKey: Boolean,
        baseUrl: String,
        model: String,
        sendProfile: Boolean,
        autoFillCaptcha: Boolean,
        silentLogin: Boolean
    ) -> Unit
) {
    val sheetState = rememberFloatingBottomSheetState(skipPartiallyExpanded = true)
    var keyInput by remember { mutableStateOf("") }
    var baseUrlInput by remember { mutableStateOf(settings.baseUrl) }
    var sendProfile by remember { mutableStateOf(settings.sendMaskedProfile) }
    var autoFillCaptcha by remember { mutableStateOf(settings.autoFillCaptcha) }
    var silentLogin by remember { mutableStateOf(settings.silentLogin) }
    var showSilentLoginConfirm by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(!settings.isDeepSeekOfficial) }
    val aiEnabled = settings.apiKeyConfigured || keyInput.isNotBlank()
    val testScope = androidx.compose.runtime.rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    val visionSupported = remember(baseUrlInput, settings.model) {
        settings.copy(baseUrl = baseUrlInput).supportsVision
    }

    FloatingBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        val topShape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Top)
        val bottomShape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Bottom)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(top = handleTopInset + 4.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 顶部语义头卡
            Surface(
                shape = topShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // DeepSeek 品牌标识（官方 Logo），替代通用钥匙图标
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.deepseek),
                            contentDescription = "DeepSeek",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AI 模型设置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (settings.apiKeyConfigured) {
                                "API Key 已加密存于本机 Keystore（不参与云备份）"
                            } else {
                                "填入你的 DeepSeek API Key 即可开始使用"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it.take(256) },
                singleLine = true,
                label = {
                    Text(if (settings.apiKeyConfigured) "更换 DeepSeek API Key（留空保持不变）" else "DeepSeek API Key")
                },
                placeholder = { Text("sk-...") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier
                    .fillMaxWidth()
                    .guideHighlight(highlightApiKey, registerTarget = false)
                    .registerInputField()
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("允许查询脱敏学籍", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            "仅开放学院、专业与班级（用于核对调课通知班级），证件号/手机号/邮箱始终打码",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LiquidGlassSwitch(checked = sendProfile, onCheckedChange = { sendProfile = it })
                }
            }

            if (showLoginAssist && aiEnabled) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("登录辅助", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "两项开关相互独立；仅支持图片上传（视觉识别）的 API 可用，DeepSeek 官方支持。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!visionSupported) {
                                Text(
                                    "当前模型（${settings.model}）可能不支持图片上传，请使用支持视觉识别的模型或接口。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("自动填充验证码", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "仅在手动进入登录或重新登录时自动识别并填入（最多 5 次）",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            LiquidGlassSwitch(checked = autoFillCaptcha, onCheckedChange = { autoFillCaptcha = it })
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("静默登录", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "每次进入 App 若登录已过期（需已记住密码），自动在后台完成登录且不提示",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            LiquidGlassSwitch(
                                checked = silentLogin,
                                onCheckedChange = { next ->
                                    if (next) {
                                        showSilentLoginConfirm = true
                                    } else {
                                        silentLogin = false
                                    }
                                }
                            )
                        }
                    }
                }
            }

            TextButton(
                onClick = { showAdvanced = !showAdvanced },
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) {
                Text(if (showAdvanced) "收起高级接口配置" else "自定义兼容接口地址")
            }

            if (showAdvanced) {
                OutlinedTextField(
                    value = baseUrlInput,
                    onValueChange = { baseUrlInput = it.take(300) },
                    singleLine = true,
                    label = { Text("接口地址（OpenAI 兼容）") },
                    supportingText = { Text("默认 ${AiAssistantSettings.DEFAULT_BASE_URL}") },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text(
                "测试连接会向当前接口发送 API Key 和一条测试消息。聊天、调课通知识别及开启后的验证码识别会发送对应输入。",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(
                enabled = aiEnabled && !testing,
                onClick = {
                    testing = true
                    testResult = null
                    testScope.launch {
                        try {
                            val key = keyInput.trim().ifBlank(readApiKey)
                            val result = DeepSeekAssistantClient().complete(
                                settings.copy(baseUrl = baseUrlInput.trim().ifBlank { AiAssistantSettings.DEFAULT_BASE_URL }),
                                key,
                                listOf(WireMessage(role = "user", text = "Reply OK.")),
                                kotlinx.serialization.json.JsonArray(emptyList())
                            )
                            testResult = if (result.content.isNotBlank()) "连接成功" else "接口未返回有效回复"
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            testResult = "连接失败，请检查接口地址、密钥和网络"
                        } finally {
                            testing = false
                        }
                    }
                }
            ) { Text(if (testing) "正在测试…" else "测试连接") }
            testResult?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

            // 底部同心操作区
            Surface(
                shape = bottomShape,
                color = Color.Transparent
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (settings.apiKeyConfigured) {
                        OutlinedButton(
                            onClick = {
                                onSave(
                                    "",
                                    true,
                                    baseUrlInput,
                                    AiAssistantSettings.DEFAULT_MODEL,
                                    sendProfile,
                                    autoFillCaptcha,
                                    silentLogin
                                )
                                dismiss()
                            }
                        ) {
                            Text("清除密钥", maxLines = 1, softWrap = false)
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = { dismiss() }) {
                        Text("取消", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = {
                            onSave(
                                keyInput,
                                false,
                                baseUrlInput,
                                AiAssistantSettings.DEFAULT_MODEL,
                                sendProfile,
                                autoFillCaptcha,
                                silentLogin
                            )
                            dismiss()
                        }
                    ) {
                        Text("保存设置", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }

    if (showSilentLoginConfirm) {
        GlassAlertDialog(
            onDismissRequest = { showSilentLoginConfirm = false },
            title = { Text("确认开启静默登录？") },
            text = {
                Text(
                    "开启静默登录后，每次进入 App 若检测到上次登录已过期（且本机已记住学号和密码），将自动在后台拉取验证码并调用 AI 识别完成登录，全程无需弹窗或手动操作；若连续失败 5 次将自动放弃。"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        silentLogin = true
                        showSilentLoginConfirm = false
                    }
                ) {
                    Text("确认开启")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSilentLoginConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun ImageCropBottomSheet(
    bitmap: Bitmap,
    cropRange: ClosedFloatingPointRange<Float>,
    onCropChange: (ClosedFloatingPointRange<Float>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberFloatingBottomSheetState(skipPartiallyExpanded = true)
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val aspect = (bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()).coerceIn(0.45f, 2.2f)
    val frameColor = MaterialTheme.colorScheme.primary

    FloatingBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(top = handleTopInset + 4.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("框选要发送的图片区域", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "仅发送亮框内内容，遮罩外不会上传给 AI",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onReset) {
                    Text("全图", maxLines = 1, softWrap = false)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .aspectRatio(aspect, matchHeightConstraintsFirst = true)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.08f))
            ) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = "截图裁剪预览",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val topPx = cropRange.start * size.height
                    val bottomPx = cropRange.endInclusive * size.height
                    val scrim = Color.Black.copy(alpha = 0.54f)
                    if (topPx > 0f) drawRect(scrim, Offset.Zero, Size(size.width, topPx))
                    if (bottomPx < size.height) {
                        drawRect(scrim, Offset(0f, bottomPx), Size(size.width, size.height - bottomPx))
                    }
                    val stroke = 3.dp.toPx()
                    drawRect(
                        color = frameColor,
                        topLeft = Offset(stroke / 2f, topPx),
                        size = Size(size.width - stroke, (bottomPx - topPx).coerceAtLeast(stroke)),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke)
                    )
                }
            }

            @Suppress("DEPRECATION")
            RangeSlider(
                value = cropRange,
                onValueChange = { raw ->
                    val start = raw.start.coerceIn(0f, 0.90f)
                    val end = raw.endInclusive.coerceIn(start + 0.10f, 1f)
                    onCropChange(start..end)
                },
                valueRange = 0f..1f
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.End
            ) {
                Button(onClick = { dismiss() }) {
                    Text("完成裁剪", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun AiVoiceRecorderCard(
    voiceController: VoiceInputController,
    onInsert: () -> Unit,
    onSend: () -> Unit,
    onCancel: () -> Unit
) {
    val engineLabel = if (voiceController.activeEngine == VoiceEngine.DEEPSEEK_ASR) {
        "DeepSeek 语音识别"
    } else {
        "系统语音识别"
    }
    val smoothAmp by animateFloatAsState(
        targetValue = voiceController.amplitude.coerceIn(0.06f, 1f),
        animationSpec = tween(durationMillis = 90),
        label = "voiceAmp"
    )
    val pulse by rememberInfiniteTransition(label = "voicePulse").animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "pulseAlpha"
    )

    Surface(
        shape = AppShapes.BentoCard,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (voiceController.isTranscribing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = pulse))
                        )
                    }
                    Text(
                        text = if (voiceController.isTranscribing) {
                            if (voiceController.pendingAction == VoiceFinishAction.SEND) {
                                "正在转写并发送…"
                            } else {
                                "正在转写语音…"
                            }
                        } else {
                            engineLabel
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (!voiceController.isTranscribing && voiceController.activeEngine == VoiceEngine.DEEPSEEK_ASR) {
                    val mins = voiceController.elapsedSeconds / 60
                    val secs = voiceController.elapsedSeconds % 60
                    Text(
                        text = String.format(Locale.US, "%02d:%02d / 02:00", mins, secs),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                    )
                }
            }

            if (!voiceController.isTranscribing) {
                val barMultipliers = remember {
                    listOf(0.45f, 0.72f, 0.95f, 0.62f, 1.0f, 0.80f, 0.55f, 0.88f, 0.68f, 0.92f, 0.58f, 0.42f)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                ) {
                    barMultipliers.forEach { factor ->
                        val heightFraction = (0.18f + smoothAmp * factor * 0.82f).coerceIn(0.18f, 1f)
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .fillMaxHeight(heightFraction)
                                .clip(AppShapes.Pill)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }

                if (voiceController.partialText.isNotBlank()) {
                    Text(
                        text = voiceController.partialText,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text("取消", maxLines = 1, softWrap = false)
                }
                if (!voiceController.isTranscribing) {
                    FilledTonalButton(
                        onClick = onInsert,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text("插入", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = onSend,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text("发送", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun AiHistoryBottomSheet(
    sessions: List<AiChatSessionSummary>,
    activeSessionId: String?,
    onDismiss: () -> Unit,
    onSelectSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit
) {
    val sheetState = rememberFloatingBottomSheetState(skipPartiallyExpanded = true)
    val timeFormatter = remember { SimpleDateFormat("M/d HH:mm", Locale.getDefault()) }
    // 删除会话不可恢复，先弹二次确认，避免误触丢历史
    var pendingDelete by remember { mutableStateOf<AiChatSessionSummary?>(null) }

    FloatingBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(top = handleTopInset + 4.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("对话历史", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = "仅保存已成功回复的对话，进入 AI 助手默认开启新对话",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (sessions.isEmpty()) {
                TonalSurfaceCard(
                    shape = AppShapes.BentoCard,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Text(
                        text = "暂无历史对话记录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(sessions, key = { it.id }) { session ->
                        val isActive = session.id == activeSessionId
                        TonalSurfaceCard(
                            shape = AppShapes.Card,
                            containerColor = if (isActive) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            } else {
                                defaultTonalCardColor()
                            },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            onClick = {
                                onSelectSession(session.id)
                                dismiss()
                            }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = session.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (session.preview.isNotBlank()) {
                                        Text(
                                            text = session.preview,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "${session.turnCount} 轮对话 · ${timeFormatter.format(Date(session.updatedAt))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                                    )
                                }
                                IconButton(
                                    onClick = { pendingDelete = session },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "删除历史对话",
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

    val deleting = pendingDelete
    if (deleting != null) {
        GlassAlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text("删除这条对话？") },
            text = {
                Text("「${deleting.title}」的记录将从本机永久删除，且无法恢复。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        onDeleteSession(deleting.id)
                    }
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("取消")
                }
            }
        )
    }
}
