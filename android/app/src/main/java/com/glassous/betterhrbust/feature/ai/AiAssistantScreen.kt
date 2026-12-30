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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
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
import androidx.compose.ui.layout.onSizeChanged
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
import com.glassous.glescompose.layout.isTabletDevice
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.FloatingSheetSectionPosition
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.dialog.LocalLiquidGlassDialogDismiss
import com.glassous.glescompose.glass.LiquidGlassSwitch
import com.glassous.glescompose.glass.LocalLiquidGlassEnabled
import com.glassous.glescompose.glass.LocalPageContentBackdrop
import com.glassous.betterhrbust.core.ui.components.MarkdownText
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.glescompose.glass.glassSurface
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.glassous.glescompose.motion.GlesMotion
import com.glassous.glescompose.motion.pressClickable
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import java.text.SimpleDateFormat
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

    // Keep the glass dock floating over scrolling content. Only the scrollable tail
    // reserves its actual occupied space, including attachments, multiline input and IME.
    val chatDensity = LocalDensity.current
    val systemBottom = WindowInsets.ime.union(WindowInsets.navigationBars).asPaddingValues().calculateBottomPadding()
    var measuredDockHeight by remember(chatDensity) { mutableStateOf(0.dp) }
    val contentBottomInset = aiChatBottomPaddingDp(systemBottom.value, measuredDockHeight.value).dp
    val snackbarBottomInset = aiSnackbarAboveDockDp(systemBottom.value, measuredDockHeight.value).dp

    val aiContentBackdrop = rememberLayerBackdrop()

    // 页面底色与内容一同录入 aiContentBackdrop，确保液态玻璃（顶部按钮与底部输入栏）
    // 能正确采集到底部背景与发送/回复文字，避免透明底导致离屏层采样发黑或丢失内容。
    fun stopVoiceInput() {
        if (voiceController.isListening || voiceController.isTranscribing) {
            voiceController.stopListening()
        }
    }

    AiChatPanelLayout(
        modifier = modifier,
        vm = vm,
        backdrop = aiContentBackdrop,
        onBack = {
            stopVoiceInput()
            onBack()
        },
        onNewChat = {
            voiceNoticeTip = ""
            stopVoiceInput()
            vm.startNewChat()
        },
        onSelectSession = { sessionId ->
            voiceNoticeTip = ""
            stopVoiceInput()
            vm.loadHistorySession(sessionId)
        }
    ) { topPadding, openSettings, panelActive ->
        val launchAiEntry: (AiEntry) -> Unit = { entry ->
            if (entry == AiEntry.Voice && voiceController.isListening) {
                triggerVoiceInput()
            } else {
                val plan = planAiEntry(
                    entry = entry,
                    configured = vm.settings.apiKeyConfigured,
                    supportsVision = vm.settings.supportsVision,
                    draft = vm.inputText,
                    hasImage = vm.pendingBitmap != null,
                    busy = vm.isResponding || vm.isDecodingImage ||
                        voiceController.isListening || voiceController.isTranscribing
                )
                plan.note?.let { vm.transientToast = it }
                when (plan.route) {
                    AiEntryRoute.SendQuery -> plan.textToInsert?.let(vm::sendQuickPrompt)
                    AiEntryRoute.Compose -> {
                        plan.textToInsert?.let { vm.inputText = it }
                        runCatching { inputFocusRequester.requestFocus() }
                        keyboardController?.show()
                    }
                    AiEntryRoute.Configure -> {
                        plan.textToInsert?.let { vm.inputText = it }
                        openSettings()
                    }
                    AiEntryRoute.PickImage -> imagePicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                    AiEntryRoute.StartVoice -> triggerVoiceInput()
                    AiEntryRoute.Busy -> Unit
                }
            }
        }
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
                AiSuggestions(
                    settings = vm.settings,
                    onOpenSettings = openSettings,
                    onEntry = launchAiEntry,
                    topContentPadding = topPadding,
                    bottomContentPadding = contentBottomInset,
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = topPadding + 8.dp,
                        bottom = contentBottomInset
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(vm.messages, key = { it.id }) { msg ->
                        when (msg) {
                            is AiChatMessage.User -> UserMessageBubble(msg)
                            is AiChatMessage.Assistant -> AssistantMessageBubble(
                                message = msg,
                                activeSemesterId = vm.activeSemesterId,
                                onConfirmProposal = { propId -> vm.confirmProposal(msg.id, propId) },
                                onDismissProposal = { propId -> vm.dismissProposal(msg.id, propId) },
                                onSelectMoveCandidate = { propId, cell -> vm.selectMoveCandidate(msg.id, propId, cell) },
                                onOpenTimetable = { week, day, feedback ->
                                    onJumpToTimetable(week, day, feedback)
                                }
                            )
                            is AiChatMessage.Error -> ErrorMessageBubble(
                                message = msg,
                                onOpenSettings = openSettings
                            )
                        }
                    }
                }
            }
        }

        CompositionLocalProvider(LocalPageContentBackdrop provides aiContentBackdrop) {
            // 悬浮多模态输入区（参考 Whitz 双形态设计，严格对齐 ime ∪ navigationBars）
            AiComposerDock(
                modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { size ->
                    val height = with(chatDensity) { size.height.toDp() }
                    if (height != measuredDockHeight) measuredDockHeight = height
                },
                panelActive = panelActive,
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
                onTriggerVoice = { launchAiEntry(AiEntry.Voice) },
                onCancelVoice = {
                    voiceNoticeTip = ""
                    voiceController.cancelListening()
                },
                onPickImage = { launchAiEntry(AiEntry.Image) },
                onOpenCrop = { showCropSheet = true },
                onClearImage = { vm.clearPendingImage() },
                onSend = {
                    voiceNoticeTip = ""
                    stopVoiceInput()
                    if (!vm.settings.apiKeyConfigured) openSettings() else vm.sendMessage()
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
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(bottom = snackbarBottomInset, start = 16.dp, end = 16.dp)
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
private fun AiSuggestions(
    settings: AiAssistantSettings,
    onOpenSettings: () -> Unit,
    onEntry: (AiEntry) -> Unit,
    topContentPadding: Dp,
    modifier: Modifier = Modifier,
    bottomContentPadding: Dp = 0.dp
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier) {
        val columns = aiWelcomeColumns(maxWidth.value, LocalDensity.current.fontScale)
        val gap = AI_WELCOME_GAP_DP.dp
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = AI_WELCOME_SIDE_PADDING_DP.dp, end = AI_WELCOME_SIDE_PADDING_DP.dp,
                top = topContentPadding + gap, bottom = bottomContentPadding + gap
            ),
            verticalArrangement = Arrangement.spacedBy(gap),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            if (!settings.apiKeyConfigured) {
                item(key = "settings", span = { GridItemSpan(maxLineSpan) }) {
                    TonalSurfaceCard(
                        containerColor = colors.secondaryContainer,
                        contentColor = colors.onSecondaryContainer,
                        contentPadding = PaddingValues(16.dp),
                        onClick = onOpenSettings
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (isOfficialAiEndpoint(settings.baseUrl)) {
                                Image(
                                    painter = painterResource(R.drawable.deepseek),
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp)
                                )
                            } else {
                                Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(28.dp))
                            }
                            Text(
                                text = if (isOfficialAiEndpoint(settings.baseUrl)) "配置 DeepSeek API Key" else "配置 AI API Key",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                        }
                    }
                }
            }
            item(key = "grades") {
                SuggestionCard(
                    icon = Icons.Default.School,
                    title = "学业进度",
                    subtitle = "绩点与已修学分",
                    tint = colors.primary,
                    highlighted = true,
                    onClick = { onEntry(AiEntry.Progress) }
                )
            }
            item(key = "timetable") {
                SuggestionCard(
                    icon = Icons.Default.CalendarMonth,
                    title = "今明课表",
                    subtitle = "上课时间和教室",
                    tint = colors.tertiary,
                    onClick = { onEntry(AiEntry.Timetable) }
                )
            }
            item(key = "exams") {
                SuggestionCard(
                    icon = Icons.AutoMirrored.Filled.EventNote,
                    title = "近期考试",
                    subtitle = "考试时间和考场",
                    tint = colors.secondary,
                    onClick = { onEntry(AiEntry.Exams) }
                )
            }
            item(key = "addCourse") {
                SuggestionCard(
                    icon = Icons.Default.EditCalendar,
                    title = "一句话加课",
                    subtitle = "先填写课程与时间",
                    tint = colors.tertiary,
                    highlighted = true,
                    onClick = { onEntry(AiEntry.AddCourse) }
                )
            }
            item(key = "image") {
                SuggestionCard(
                    icon = Icons.Outlined.Image,
                    title = "识别截图",
                    subtitle = "从通知提取调补课",
                    tint = colors.primary,
                    onClick = { onEntry(AiEntry.Image) }
                )
            }
            item(key = "voice") {
                SuggestionCard(
                    icon = Icons.Default.Mic,
                    title = "语音提问",
                    subtitle = "说出想查的课",
                    tint = colors.secondary,
                    onClick = { onEntry(AiEntry.Voice) }
                )
            }
        }
    }
}

@Composable
private fun SuggestionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val background = defaultTonalCardColor()
    TonalSurfaceCard(
        containerColor = if (highlighted) androidx.compose.ui.graphics.lerp(background, tint, 0.11f) else background,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        onClick = onClick
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = if (highlighted) AppShapes.CookieBadge else AppShapes.IconTile,
                color = if (highlighted) tint else tint.copy(alpha = 0.12f),
                modifier = Modifier.size(26.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (highlighted) androidx.compose.material3.contentColorFor(tint) else tint,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )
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
    activeSemesterId: String,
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
            val sameSemester = aiProposalSemesterMatches(proposal.semesterId, activeSemesterId)
            val displayProposal = if (!sameSemester && proposal.status in setOf(ProposalStatus.PENDING, ProposalStatus.FAILED))
                proposal.withStatus(ProposalStatus.DISMISSED, "该方案所属学期已变更或未确认，请重新生成")
            else proposal
            TimetableProposalCard(
                proposal = displayProposal,
                messageLoading = message.isLoading,
                canOpenTimetable = sameSemester,
                onConfirm = { onConfirmProposal(proposal.id) },
                onDismiss = { onDismissProposal(proposal.id) },
                onSelectCandidate = { cell -> onSelectMoveCandidate(proposal.id, cell) },
                onOpenTimetable = {
                    if (sameSemester) onOpenTimetable(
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
    messageLoading: Boolean = false,
    canOpenTimetable: Boolean = true,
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
            confirmLabel = when (proposal.kind) {
                DeleteRestoreKind.DELETE_CUSTOM -> "确认删除"
                DeleteRestoreKind.CANCEL_SCHEDULED -> "确认停课"
                DeleteRestoreKind.RESTORE_RESCHEDULE -> "恢复原排课"
                DeleteRestoreKind.RESTORE_CANCELLED -> "恢复课程"
            }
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
                    if (!messageLoading && proposal.candidates.size > 1 && (proposal.status == ProposalStatus.PENDING || proposal.status == ProposalStatus.FAILED)) {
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
                                        .heightIn(min = 48.dp)
                                        .selectable(
                                            selected = selected,
                                            role = Role.RadioButton,
                                            onClick = { onSelectCandidate(cell) }
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(selected = selected, onClick = null)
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
                    val teacher = resolveMoveField(proposal.teacher, proposal.sourceCell?.teacher.orEmpty())
                    if (teacher.isNotBlank()) ProposalDetailLine("教师", teacher)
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
                    val canConfirm = proposalCanConfirm(
                        messageLoading = messageLoading,
                        pendingOrFailed = true,
                        hasSource = proposal !is TimetableActionProposal.MoveCourse || proposal.sourceCell != null
                    )
                    if (messageLoading) {
                        Text("正在核对方案…", style = MaterialTheme.typography.bodySmall)
                    } else {
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val stack = stackProposalActions(maxWidth.value, LocalDensity.current.fontScale)
                            val destructive = proposal is TimetableActionProposal.DeleteOrRestore &&
                                (proposal.kind == DeleteRestoreKind.DELETE_CUSTOM || proposal.kind == DeleteRestoreKind.CANCEL_SCHEDULED)
                            val confirmAction: @Composable (Modifier) -> Unit = { buttonModifier ->
                                Button(
                                    enabled = canConfirm,
                                    onClick = onConfirm,
                                    modifier = buttonModifier.heightIn(min = 48.dp),
                                    colors = if (destructive) ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ) else ButtonDefaults.buttonColors()
                                ) {
                                    Text(confirmLabel)
                                }
                            }
                            val cancelAction: @Composable (Modifier) -> Unit = { buttonModifier ->
                                OutlinedButton(
                                    onClick = onDismiss,
                                    modifier = buttonModifier.heightIn(min = 48.dp)
                                ) { Text("取消") }
                            }
                            if (stack) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    confirmAction(Modifier.fillMaxWidth())
                                    cancelAction(Modifier.fillMaxWidth())
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    cancelAction(Modifier.weight(1f))
                                    confirmAction(Modifier.weight(1.5f))
                                }
                            }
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
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val stack = stackProposalActions(maxWidth.value, LocalDensity.current.fontScale)
                        val result: @Composable (Modifier) -> Unit = { resultModifier ->
                            Row(
                                modifier = resultModifier,
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        if (stack) {
                            Column {
                                result(Modifier.fillMaxWidth())
                                if (canOpenTimetable) {
                                    TextButton(onClick = onOpenTimetable, modifier = Modifier.align(Alignment.End)) {
                                        Text("去课表查看", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                result(Modifier.weight(1f))
                                if (canOpenTimetable) {
                                    TextButton(onClick = onOpenTimetable) { Text("去课表查看", maxLines = 1, softWrap = false) }
                                }
                            }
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
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 220.dp || LocalDensity.current.fontScale >= 1.5f) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(54.dp)
                )
                Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            }
        }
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
        BoxWithConstraints(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
            val stack = message.showSettingsAction && stackProposalActions(maxWidth.value, LocalDensity.current.fontScale)
            val errorText: @Composable (Modifier) -> Unit = { rowModifier ->
                Row(rowModifier, verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.ErrorOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(message.message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                }
            }
            val settingsAction: @Composable () -> Unit = {
                TextButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer)
                ) { Text("去设置") }
            }
            if (stack) {
                Column {
                    errorText(Modifier.fillMaxWidth())
                    Box(Modifier.align(Alignment.End)) { settingsAction() }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    errorText(Modifier.weight(1f))
                    if (message.showSettingsAction) settingsAction()
                }
            }
        }
    }
}

@Composable
private fun AiComposerDock(
    panelActive: Boolean,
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
                .widthIn(max = 760.dp)
                .fillMaxWidth(),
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
            var textWantsMultiline by remember { mutableStateOf(false) }
            val isMultilineLayout = textWantsMultiline || forceAiComposerMultiline(screenWidthDp.toFloat(), density.fontScale)
            var singleLineAvailableWidthPx by remember(screenWidthDp) { mutableFloatStateOf(0f) }
            BackHandler(enabled = composerExpanded && !panelActive) { composerExpanded = false }

            LaunchedEffect(inputText, composerExpanded) {
                when {
                    composerExpanded || inputText.contains('\n') -> textWantsMultiline = true
                    inputText.isEmpty() -> textWantsMultiline = false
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

            val composerHorizontalInset by animateDpAsState(
                targetValue = if (isComposerActive || screenWidthDp < 360 || density.fontScale >= 1.3f) 0.dp else if (isTablet) 64.dp else 18.dp,
                animationSpec = tween(220, easing = GlesMotion.StandardEasing),
                label = "aiComposerHorizontalInset"
            )
            val composerCapsuleMinHeight = if (isComposerActive) 48.dp else if (isTablet) 104.dp else 62.dp
            val composerCapsuleCorner by animateDpAsState(
                targetValue = when {
                    isMultilineLayout -> 24.dp
                    isComposerActive -> 26.dp
                    else -> 30.dp
                },
                animationSpec = tween(220, easing = GlesMotion.StandardEasing),
                label = "aiComposerCapsuleCorner"
            )
            val imageButtonSize by animateDpAsState(
                targetValue = if (isComposerActive || screenWidthDp < 360 || density.fontScale >= 1.3f) 48.dp else 60.dp,
                animationSpec = tween(220, easing = GlesMotion.StandardEasing),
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
                    modifier = Modifier.size(48.dp)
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
                    modifier = Modifier.size(48.dp)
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
                        bottom = 4.dp
                    ),
                verticalAlignment = Alignment.Bottom
            ) {
                // 单行态：左侧独立圆形图片上传按钮；多行态自动收起并移入输入框第二行
                AnimatedVisibility(
                    visible = !isMultilineLayout,
                    enter = fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()) +
                        expandHorizontally(
                            expandFrom = Alignment.Start,
                            animationSpec = tween(220, easing = GlesMotion.StandardEasing)
                        ),
                    exit = fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()) +
                        shrinkHorizontally(
                            shrinkTowards = Alignment.Start,
                            animationSpec = tween(220, easing = GlesMotion.StandardEasing)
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

                    // 只对内容的最终尺寸做一次无过冲动画。底部工具行始终贴住下沿，新增行向上展开。
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(
                                animationSpec = tween(220, easing = GlesMotion.StandardEasing),
                                alignment = Alignment.BottomStart
                            )
                            .heightIn(min = composerCapsuleMinHeight)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        // 第一行：输入区（保持 BasicTextField 组合树位置不变，切换单/多行不丢焦点）
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = if (isMultilineLayout) 0.dp else 48.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(if (isMultilineLayout) Alignment.TopStart else Alignment.CenterStart)
                                    .padding(
                                        start = 4.dp,
                                        end = if (isMultilineLayout) 4.dp else 104.dp,
                                        top = 6.dp,
                                        bottom = if (isMultilineLayout) 4.dp else 6.dp
                                    )
                            ) {
                                if (inputText.isEmpty()) {
                                    Text(
                                        text = "问理工娘…",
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
                                            textWantsMultiline = false
                                        } else if (composerExpanded || inputText.contains('\n')) {
                                            textWantsMultiline = true
                                        } else if (!isMultilineLayout) {
                                            if (layoutResult.size.width > 0) {
                                                singleLineAvailableWidthPx = layoutResult.size.width.toFloat()
                                            }
                                            if (layoutResult.lineCount > 1) {
                                                textWantsMultiline = true
                                            }
                                        } else {
                                            val firstLineWidth = if (layoutResult.lineCount > 0) {
                                                layoutResult.getLineRight(0)
                                            } else 0f
                                            val canCollapse = layoutResult.lineCount <= 1 &&
                                                singleLineAvailableWidthPx > 0f &&
                                                firstLineWidth <= (singleLineAvailableWidthPx - multilineCollapseHysteresisPx)
                                            if (canCollapse) {
                                                textWantsMultiline = false
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(
                                            min = if (composerExpanded) 200.dp else 24.dp,
                                            max = if (composerExpanded) 240.dp else 110.dp
                                        )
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

internal typealias SaveAiSettings = (
    apiKey: String,
    clearKey: Boolean,
    baseUrl: String,
    model: String,
    sendProfile: Boolean,
    autoFillCaptcha: Boolean,
    silentLogin: Boolean
) -> Unit

/** “我的”与新手引导保留底部弹窗，表单与聊天面板共用。 */
@Composable
fun AiSettingsBottomSheet(
    settings: AiAssistantSettings,
    showLoginAssist: Boolean = false,
    highlightApiKey: Boolean = false,
    readApiKey: () -> String = { "" },
    onDismiss: () -> Unit,
    onSave: SaveAiSettings
) {
    FloatingBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberFloatingBottomSheetState(skipPartiallyExpanded = true)
    ) {
        AiSettingsForm(
            settings = settings,
            showLoginAssist = showLoginAssist,
            highlightApiKey = highlightApiKey,
            readApiKey = readApiKey,
            dismiss = { dismiss() },
            onSave = onSave,
            topInset = handleTopInset + 4.dp,
            topShape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Top),
            bottomShape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Bottom)
        )
    }
}

@Composable
internal fun AiSettingsForm(
    settings: AiAssistantSettings,
    readApiKey: () -> String,
    dismiss: () -> Unit,
    onSave: SaveAiSettings,
    showLoginAssist: Boolean = false,
    highlightApiKey: Boolean = false,
    topInset: Dp = 12.dp,
    bottomInset: Dp = 6.dp,
    topShape: RoundedCornerShape = AppShapes.BentoCard,
    bottomShape: RoundedCornerShape = AppShapes.BentoCard
) {
    var keyInput by remember { mutableStateOf("") }
    var baseUrlInput by remember { mutableStateOf(settings.baseUrl) }
    var modelInput by remember { mutableStateOf(settings.model) }
    var sendProfile by remember { mutableStateOf(settings.sendMaskedProfile) }
    var autoFillCaptcha by remember { mutableStateOf(settings.autoFillCaptcha) }
    var silentLogin by remember { mutableStateOf(settings.silentLogin) }
    var showSilentLoginConfirm by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(!settings.isDeepSeekOfficial) }
    val endpointPlan = aiEndpointPlan(settings.baseUrl, baseUrlInput, settings.apiKeyConfigured, keyInput)
    val officialEndpoint = endpointPlan.endpoint?.let(::isOfficialAiEndpoint) == true
    val sameStoredKey = settings.apiKeyConfigured && !endpointPlan.requiresNewKey &&
        canonicalAiEndpoint(settings.baseUrl) == endpointPlan.endpoint
    val aiEnabled = endpointPlan.canTest
    val model = modelInput.trim().ifBlank { AiAssistantSettings.DEFAULT_MODEL }
    val testScope = androidx.compose.runtime.rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    val visionSupported = remember(endpointPlan.endpoint, model) {
        settings.copy(baseUrl = endpointPlan.endpoint ?: baseUrlInput, model = model).supportsVision
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = topInset, bottom = bottomInset),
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
                // Only the official endpoint uses the bundled official logo.
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center
                ) {
                    if (officialEndpoint) {
                        Image(
                            painter = painterResource(R.drawable.deepseek),
                            contentDescription = "DeepSeek",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(26.dp)
                        )
                    } else {
                        Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(26.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("AI 模型设置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (sameStoredKey) {
                            "密钥已加密保存在本机，不参与云备份"
                        } else {
                            "填写当前接口对应的 API Key"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        OutlinedTextField(
            value = keyInput,
            onValueChange = { keyInput = it.take(256); testResult = null },
            enabled = !testing,
            singleLine = true,
            label = {
                Text(if (sameStoredKey) "API Key（留空保持不变）" else "API Key")
            },
            placeholder = { if (officialEndpoint) Text("sk-...") },
            isError = endpointPlan.endpoint != null && endpointPlan.error != null,
            supportingText = if (endpointPlan.endpoint != null && endpointPlan.error != null) {
                { Text(endpointPlan.error.orEmpty()) }
            } else null,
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
                                "当前模型（${model}）可能不支持图片上传，请使用支持视觉识别的模型或接口。",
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
            enabled = !testing,
            contentPadding = PaddingValues(horizontal = 4.dp)
        ) {
            Text(if (showAdvanced) "收起高级接口配置" else "自定义兼容接口地址")
        }

        if (showAdvanced) {
            OutlinedTextField(
                value = baseUrlInput,
                onValueChange = { baseUrlInput = it.take(300); testResult = null },
                enabled = !testing,
                singleLine = true,
                label = { Text("接口地址（OpenAI 兼容）") },
                isError = endpointPlan.endpoint == null,
                supportingText = {
                    Text(if (endpointPlan.endpoint == null) "请输入有效的 HTTP 或 HTTPS 地址"
                        else if (endpointPlan.endpoint.startsWith("http://")) "HTTP 未加密，请仅用于可信本地服务"
                        else "默认 ${AiAssistantSettings.DEFAULT_BASE_URL}")
                },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = modelInput,
                onValueChange = { modelInput = it.take(120); testResult = null },
                enabled = !testing,
                singleLine = true,
                label = { Text("模型名称") },
                placeholder = { Text(AiAssistantSettings.DEFAULT_MODEL) },
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (!showAdvanced && endpointPlan.endpoint == null) {
            Text("接口地址无效，请展开接口配置修正", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Text(
            "测试会发送密钥与一条测试消息。聊天、截图识别及启用后的验证码识别会向所选接口提供相应输入。",
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedButton(
            enabled = endpointPlan.canTest && !testing,
            onClick = {
                val endpoint = endpointPlan.endpoint ?: return@OutlinedButton
                // Freeze the destination, model and explicitly selected key at the test click.
                val testConfig = settings.copy(baseUrl = endpoint, model = model)
                val testKey = keyInput.trim().ifBlank {
                    if (sameStoredKey) runCatching(readApiKey).getOrDefault("") else ""
                }
                if (testKey.isBlank()) {
                    testResult = "未读取到密钥，请重新填写"
                    return@OutlinedButton
                }
                testing = true
                testResult = null
                testScope.launch {
                    try {
                        val result = DeepSeekAssistantClient().complete(
                            testConfig,
                            testKey,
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

        val clearSavedKey: () -> Unit = {
            // Clearing the committed key must not commit edits in the current form.
            runCatching {
                onSave("", true, settings.baseUrl, settings.model, settings.sendMaskedProfile,
                    settings.autoFillCaptcha, settings.silentLogin)
            }.onSuccess { dismiss() }.onFailure { testResult = "清除失败，请重试" }
        }
        val saveDraft: () -> Unit = saveDraft@{
            val endpoint = endpointPlan.endpoint ?: return@saveDraft
            runCatching {
                onSave(keyInput.trim(), false, endpoint, model, sendProfile, autoFillCaptcha, silentLogin)
            }.onSuccess { dismiss() }.onFailure { testResult = "保存失败，请检查密钥格式后重试" }
        }

        Surface(shape = bottomShape, color = Color.Transparent) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp)) {
                if (stackAiSettingsActions(maxWidth.value, LocalDensity.current.fontScale, settings.apiKeyConfigured)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = saveDraft, enabled = endpointPlan.canSave && !testing,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("保存设置") }
                        TextButton(onClick = dismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("取消") }
                        if (settings.apiKeyConfigured) {
                            OutlinedButton(onClick = clearSavedKey, enabled = !testing,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("清除密钥") }
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (settings.apiKeyConfigured) {
                            OutlinedButton(onClick = clearSavedKey, enabled = !testing,
                                modifier = Modifier.heightIn(min = 48.dp)) { Text("清除密钥") }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = dismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("取消") }
                        Button(onClick = saveDraft, enabled = endpointPlan.canSave && !testing,
                            modifier = Modifier.heightIn(min = 48.dp)) { Text("保存设置") }
                    }
                }
            }
        }
    }

    if (showSilentLoginConfirm) {
        LiquidGlassAlertDialog(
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
                TextButton(onClick = LocalLiquidGlassDialogDismiss.current) {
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
internal fun AiHistoryContent(
    sessions: List<AiChatSessionSummary>,
    activeSessionId: String?,
    bottomInset: Dp = 0.dp,
    onSelectSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onNewChat: () -> Unit
) {
    val timeFormatter = remember { SimpleDateFormat("M/d HH:mm", Locale.getDefault()) }
    // 删除会话不可恢复，先弹二次确认，避免误触丢历史
    var pendingDelete by remember { mutableStateOf<AiChatSessionSummary?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 12.dp + bottomInset),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onNewChat, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("新建对话")
                }
                Text("已完成的对话保存在本机", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (sessions.isEmpty()) {
            item {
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
            }
        }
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
                onClick = { onSelectSession(session.id) }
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
                        modifier = Modifier.size(48.dp)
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

    val deleting = pendingDelete
    if (deleting != null) {
        LiquidGlassAlertDialog(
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
                TextButton(onClick = LocalLiquidGlassDialogDismiss.current) {
                    Text("取消")
                }
            }
        )
    }
}
