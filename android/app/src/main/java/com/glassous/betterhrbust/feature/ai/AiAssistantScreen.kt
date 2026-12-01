package com.glassous.betterhrbust.feature.ai

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.ui.LocalTopContentInset
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.betterhrbust.core.ui.components.BentoAccentCard
import com.glassous.betterhrbust.core.ui.components.FloatingBottomSheet
import com.glassous.betterhrbust.core.ui.components.FloatingSheetSectionPosition
import com.glassous.betterhrbust.core.ui.components.MarkdownText
import com.glassous.betterhrbust.core.ui.components.OrganicIconBadge
import com.glassous.betterhrbust.core.ui.components.PageTopBarHeight
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.components.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.components.rememberFloatingBottomSheetState
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.glassous.betterhrbust.core.ui.theme.pressClickable
import java.time.LocalTime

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
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val inputFocusRequester = remember { FocusRequester() }
    val vm: AiAssistantViewModel = viewModel()
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }

    var showSettingsSheet by remember { mutableStateOf(false) }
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
        onFinalText = { spoken ->
            voiceNoticeTip = ""
            val current = vm.inputText.trim()
            vm.inputText = if (current.isEmpty()) spoken else "$current $spoken"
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

    // 键盘弹出或有新消息/卡片更新时自动滚至最新一条，避免最新回复被键盘遮挡；
    // 用 derivedStateOf 折叠为布尔开关，避免软键盘动画期间每帧重组整个 AiAssistantScreen。
    val imeInsets = WindowInsets.ime
    val isImeVisible by remember(imeInsets, density) {
        derivedStateOf { imeInsets.getBottom(density) > 0 }
    }
    val lastMsg = vm.messages.lastOrNull()
    val scrollKey = Triple(
        vm.messages.size,
        (lastMsg as? AiChatMessage.Assistant)?.let {
            it.markdown.length + it.toolTraces.size * 100 + it.proposals.size * 1000
        } ?: 0,
        isImeVisible
    )
    LaunchedEffect(scrollKey) {
        if (vm.messages.isNotEmpty()) {
            listState.animateScrollToItem(vm.messages.lastIndex)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
                if (vm.messages.isEmpty()) {
                    AiWelcomeContent(
                        summary = vm.welcomeSummary,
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
                            bottom = 16.dp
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

            // 底部多模态输入区（严格对齐 ime ∪ navigationBars，消除双倍键盘留白与顶栏偏移）
            AiComposerDock(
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
                onPickImage = {
                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onOpenCrop = { showCropSheet = true },
                onClearImage = { vm.clearPendingImage() },
                onSend = {
                    voiceNoticeTip = ""
                    if (voiceController.isListening) voiceController.stopListening()
                    vm.sendMessage()
                },
                onStop = { vm.stopGeneration() }
            )
        }

        // 顶部渐隐固定顶栏（固定贴齐状态栏下方，键盘弹出时绝不被顶出屏幕）
        AiAssistantTopBar(
            settings = vm.settings,
            hasConversation = vm.messages.isNotEmpty(),
            onBack = {
                if (voiceController.isListening) voiceController.stopListening()
                onBack()
            },
            onNewChat = {
                voiceNoticeTip = ""
                if (voiceController.isListening) voiceController.stopListening()
                vm.startNewChat()
            },
            onOpenSettings = { showSettingsSheet = true }
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(bottom = 80.dp, start = 16.dp, end = 16.dp)
        )
    }

    if (showSettingsSheet) {
        AiSettingsBottomSheet(
            settings = vm.settings,
            onDismiss = { showSettingsSheet = false },
            onSave = { key, clearKey, baseUrl, model, sendProfile ->
                vm.saveSettings(
                    apiKeyInput = key,
                    clearKey = clearKey,
                    baseUrl = baseUrl,
                    model = model,
                    sendMaskedProfile = sendProfile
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
    settings: AiAssistantSettings,
    hasConversation: Boolean,
    onBack: () -> Unit,
    onNewChat: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val backgroundColor = MaterialTheme.colorScheme.background
    val barFadeBrush = remember(backgroundColor) {
        Brush.verticalGradient(
            0.00f to backgroundColor,
            0.70f to backgroundColor,
            0.86f to backgroundColor.copy(alpha = 0.72f),
            1.00f to backgroundColor.copy(alpha = 0f)
        )
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(LocalTopContentInset.current)
                .background(backgroundColor)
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
                FilledTonalIconButton(
                    onClick = onBack,
                    modifier = Modifier.size(42.dp),
                    shape = AppShapes.Pill
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "AI 助手",
                            style = MaterialTheme.typography.titleLarge.copy(letterSpacing = (-0.2).sp),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            onClick = onOpenSettings,
                            shape = AppShapes.Pill,
                            color = if (settings.apiKeyConfigured) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            }
                        ) {
                            Text(
                                text = if (settings.apiKeyConfigured) settings.model else "未设密钥",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = if (settings.apiKeyConfigured) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                if (hasConversation) {
                    FilledTonalIconButton(
                        onClick = onNewChat,
                        modifier = Modifier.size(40.dp),
                        shape = AppShapes.Pill
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "新建对话",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                FilledTonalIconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.size(40.dp),
                    shape = AppShapes.Pill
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiWelcomeContent(
    summary: WelcomeContextSummary,
    settings: AiAssistantSettings,
    onOpenSettings: () -> Unit,
    onQuickPrompt: (String) -> Unit,
    onPickImage: () -> Unit,
    onStartVoice: () -> Unit,
    modifier: Modifier = Modifier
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
                bottom = 20.dp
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
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OrganicIconBadge(
                        icon = Icons.Default.AutoAwesome,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        size = 44.dp,
                        iconSize = 22.dp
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

                // 实时上下文状态标签条
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (summary.dateLabel.isNotBlank()) {
                        ContextPill(text = "${summary.dateLabel} · ${summary.weekLabel}")
                    }
                    summary.todayCourseCount?.let { count ->
                        ContextPill(text = if (count > 0) "今日 $count 节课" else "今日无课")
                    }
                    summary.gpaLabel?.let { gpa ->
                        ContextPill(text = gpa)
                    }
                    if (summary.studentClass.isNotBlank()) {
                        ContextPill(text = summary.studentClass)
                    }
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
                    Icon(
                        imageVector = Icons.Default.Key,
                        contentDescription = null,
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
private fun ContextPill(text: String) {
    Surface(
        shape = AppShapes.Pill,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            modifier = Modifier
                .padding(top = 2.dp)
                .size(30.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TonalSurfaceCard(
                shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
                contentPadding = PaddingValues(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                }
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
    onPickImage: () -> Unit,
    onOpenCrop: () -> Unit,
    onClearImage: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    val isDark = LocalDarkTheme.current
    val dockSurface = defaultTonalCardColor()
    val borderColor = if (isDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 760.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 实时语音聆听状态浮条
            AnimatedVisibility(
                visible = voiceController.isListening,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                val pulse by rememberInfiniteTransition(label = "voicePulse").animateFloat(
                    initialValue = 0.35f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
                    label = "alpha"
                )
                Surface(
                    shape = AppShapes.Card,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = pulse))
                        )
                        Text(
                            text = voiceController.partialText.ifBlank { "正在聆听，请直接说出你的问题或调课需求…" },
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onTriggerVoice) {
                            Text("完成", maxLines = 1, softWrap = false)
                        }
                    }
                }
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

            // 主输入胶囊（图 + 文 + 语音 + 发送/停止）
            // 整条胶囊登记为 registerInputField()：点击输入框、麦克风、选图或发送按钮时，
            // 全局 clearFocusOnTapOutside 不会在按下瞬间收起键盘导致按钮下移失灵。
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = dockSurface,
                tonalElevation = 2.dp,
                shadowElevation = if (isDark) 4.dp else 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .registerInputField()
                    .border(1.dp, borderColor, RoundedCornerShape(26.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        enabled = !isResponding && !isDecodingImage,
                        onClick = onPickImage,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Image,
                            contentDescription = "选择图片或通知截图",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp, max = 120.dp)
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = "问 GPA、查课、加课、调课，或发截图…",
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
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { onSend() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(inputFocusRequester)
                        )
                    }

                    IconButton(
                        enabled = !isResponding,
                        onClick = onTriggerVoice,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (voiceController.isListening) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else Color.Transparent,
                            contentColor = if (voiceController.isListening) {
                                MaterialTheme.colorScheme.primary
                            } else MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = if (voiceController.isListening) Icons.Default.GraphicEq else Icons.Default.Mic,
                            contentDescription = if (voiceController.isListening) "停止语音输入" else "语音输入",
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    val canSend = !isDecodingImage && (inputText.isNotBlank() || pendingBitmap != null)
                    Surface(
                        onClick = { if (isResponding) onStop() else if (canSend) onSend() },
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
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isResponding) Icons.Default.Stop else Icons.AutoMirrored.Filled.Send,
                                contentDescription = if (isResponding) "停止生成" else "发送",
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiSettingsBottomSheet(
    settings: AiAssistantSettings,
    onDismiss: () -> Unit,
    onSave: (apiKey: String, clearKey: Boolean, baseUrl: String, model: String, sendProfile: Boolean) -> Unit
) {
    val sheetState = rememberFloatingBottomSheetState(skipPartiallyExpanded = true)
    var keyInput by remember { mutableStateOf("") }
    var modelInput by remember { mutableStateOf(settings.model) }
    var baseUrlInput by remember { mutableStateOf(settings.baseUrl) }
    var sendProfile by remember { mutableStateOf(settings.sendMaskedProfile) }
    var showAdvanced by remember { mutableStateOf(!settings.isDeepSeekOfficial) }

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
                .padding(horizontal = 18.dp, vertical = 6.dp),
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
                    OrganicIconBadge(
                        icon = Icons.Default.Key,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        size = 40.dp,
                        iconSize = 19.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AI 助手设置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
                    .registerInputField()
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("选择模型", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = modelInput.trim() == AiAssistantSettings.DEFAULT_MODEL,
                        onClick = { modelInput = AiAssistantSettings.DEFAULT_MODEL },
                        label = { Text("deepseek-flash（图文+工具推荐）") }
                    )
                    FilterChip(
                        selected = modelInput.trim() == AiAssistantSettings.CHAT_MODEL,
                        onClick = { modelInput = AiAssistantSettings.CHAT_MODEL },
                        label = { Text("deepseek-chat（纯文本）") }
                    )
                }
            }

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
                    Switch(checked = sendProfile, onCheckedChange = { sendProfile = it })
                }
            }

            TextButton(
                onClick = { showAdvanced = !showAdvanced },
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) {
                Text(if (showAdvanced) "收起高级接口配置" else "自定义兼容接口地址 / 模型名")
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
                OutlinedTextField(
                    value = modelInput,
                    onValueChange = { modelInput = it.take(120) },
                    singleLine = true,
                    label = { Text("模型名称") },
                    modifier = Modifier.fillMaxWidth()
                )
            }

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
                                onSave("", true, baseUrlInput, modelInput, sendProfile)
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
                            onSave(keyInput, false, baseUrlInput, modelInput, sendProfile)
                            dismiss()
                        }
                    ) {
                        Text("保存设置", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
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
                .padding(horizontal = 18.dp, vertical = 6.dp),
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
