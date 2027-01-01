package com.glassous.betterhrbust.feature.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.i18n.AppLanguagePickerChip
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.glescompose.motion.GlesMotion
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.data.sync.AcademicSyncManager
import com.glassous.betterhrbust.feature.auth.LoginSyncProgress
import com.glassous.betterhrbust.data.sync.AcademicSyncManager.Item
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val GuidePage.hint: String get() = when (this) {
    GuidePage.TIMETABLE -> "点周次查看当前学期，右侧切换周／日视图，下拉可同步。"
    GuidePage.WIDGET -> "长按桌面空白处，添加 BetterHRBUST 课表小组件。"
    GuidePage.WIDGET_UPDATE -> "允许「闹钟和提醒」，桌面课表可在下课和午夜准点刷新。"
    GuidePage.SCORES -> "下方可按学期筛选成绩，点课程看详情。"
    GuidePage.EXAMS -> "查看待考安排，卡片上有考试时间、地点和倒计时。"
    GuidePage.EVALUATION -> "以后从「我的 → 教务工具」进入教学评价助手。"
    GuidePage.NEKOHUB -> "「概览」可重进社区。「我的 → 教务工具 → 资料查找」还能搜历年试卷。"
    GuidePage.AI -> "从导航栏的 AI 按钮打开教务助手，可对话或识别调课通知。"
    GuidePage.PRIVACY -> "课表、成绩等教务缓存保存在本机。AI 输入发往所选服务。可在「我的 → 关于与更新」重看导览。"
}

private val GuidePage.title: String get() = when (this) {
    GuidePage.TIMETABLE -> "查看你的课表"
    GuidePage.WIDGET -> "把课表放到桌面"
    GuidePage.WIDGET_UPDATE -> "让课表准点更新"
    GuidePage.SCORES -> "查询学期成绩"
    GuidePage.EXAMS -> "查看考试安排"
    GuidePage.EVALUATION -> "教学评价"
    GuidePage.NEKOHUB -> "探索 NekoHub"
    GuidePage.AI -> "配置 AI 助手"
    GuidePage.PRIVACY -> "数据与隐私"
}

private fun GuidePage.localizedHint(english: Boolean): String = if (english) when (this) {
    GuidePage.TIMETABLE -> "Tap the week label to browse the semester, toggle Week/Day view on the right, or pull to refresh."
    GuidePage.WIDGET -> "Long-press your home screen to add the BetterHRBUST schedule widget."
    GuidePage.WIDGET_UPDATE -> "Allow \"Alarms & reminders\" so desktop widgets refresh right after class and at midnight."
    GuidePage.SCORES -> "Filter grades by semester below and tap any course for details."
    GuidePage.EXAMS -> "Check upcoming exams with date, location, and countdown."
    GuidePage.EVALUATION -> "Find Course Evaluation later under Mine → Academic Tools."
    GuidePage.NEKOHUB -> "Re-enter NekoHub from Home, or find past papers under Mine → Academic Tools → Resources."
    GuidePage.AI -> "Open the AI Assistant from the dock to chat or extract schedule changes from notices."
    GuidePage.PRIVACY -> "Academic cache stays on your device. AI prompts go to your chosen provider. Replay this guide in Mine → Help & Guide."
} else hint

private fun GuidePage.localizedTitle(english: Boolean): String = if (english) when (this) {
    GuidePage.TIMETABLE -> "View Your Schedule"
    GuidePage.WIDGET -> "Add a Home Widget"
    GuidePage.WIDGET_UPDATE -> "Keep Widgets on Time"
    GuidePage.SCORES -> "Check Your Grades"
    GuidePage.EXAMS -> "Track Your Exams"
    GuidePage.EVALUATION -> "Course Evaluation"
    GuidePage.NEKOHUB -> "Explore NekoHub"
    GuidePage.AI -> "Configure AI Assistant"
    GuidePage.PRIVACY -> "Data & Privacy"
} else title

private fun GuidePage.localizedEntryPrompt(visibleTab: Int, entered: Boolean, english: Boolean): String {
    if (!english) return entryPrompt(visibleTab, entered)
    val destination = manualEntryTab ?: return localizedHint(true)
    if (entered) return localizedHint(true)
    if (destination.ordinal != visibleTab) return "Tap \"${destination.labelEn}\" in the navigation bar"
    return when (this) {
        GuidePage.EVALUATION -> "Tap \"Course Evaluation\" to view pending evaluations."
        GuidePage.NEKOHUB -> "Tap the NekoHub card to open the campus community."
        GuidePage.AI -> "Tap \"AI Model Settings\" under AI Assistant to configure DeepSeek or a compatible API."
        else -> localizedHint(true)
    }
}

private fun GuidePage.entryPrompt(visibleTab: Int, entered: Boolean): String {
    val destination = manualEntryTab ?: return hint
    if (entered) return hint
    if (destination.ordinal != visibleTab) return "点击底栏的「${destination.label}」"
    return when (this) {
        GuidePage.EVALUATION -> "点击「教学评价助手」，查看待评课程。"
        GuidePage.NEKOHUB -> "点击 NekoHub 卡片，进入校园社区。"
        GuidePage.AI -> "点击「教务工具」里的「AI 模型设置」，可配置 DeepSeek 或兼容接口。"
        else -> hint
    }
}

@Composable
internal fun LiveGuideControls(
    page: GuidePage,
    visibleTab: Int,
    entryOpened: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    val waiting = page.manualEntryTab != null && !entryOpened
    val english = isEnglish()
    val colors = MaterialTheme.colorScheme
    val ringScale = remember { Animatable(1f) }
    LaunchedEffect(page) {
        ringScale.animateTo(1.09f, tween(150))
        ringScale.animateTo(1f, GlesMotion.springGentle)
    }
    val actionColor by animateColorAsState(
        if (waiting) colors.primaryContainer else colors.primary,
        tween(GlesMotion.SmoothMillis), label = "guideAction"
    )
    val actionInk by animateColorAsState(
        if (waiting) colors.onPrimaryContainer else colors.onPrimary,
        tween(GlesMotion.SmoothMillis), label = "guideActionInk"
    )
    val surround by animateColorAsState(
        colors.scrim.copy(alpha = if (waiting) 0.68f else 0.55f),
        tween(GlesMotion.SmoothMillis), label = "guideSurround"
    )
    val progress by animateFloatAsState(
        (page.ordinal + 1f) / GuidePage.entries.size,
        tween(GlesMotion.ScreenMillis, easing = GlesMotion.StandardEasing),
        label = "guideProgress"
    )
    Box(Modifier.fillMaxWidth().background(surround)) {
        Surface(
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            color = colors.surfaceContainerLowest,
            contentColor = colors.onSurface,
            shadowElevation = 5.dp
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(22.dp, 20.dp, 22.dp, 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedContent(
                        targetState = page,
                        modifier = Modifier.weight(1f),
                        transitionSpec = {
                            (fadeIn(tween(230)) + scaleIn(initialScale = 0.94f))
                                .togetherWith(fadeOut(tween(110)) + scaleOut(targetScale = 0.96f))
                        },
                        label = "guideHeading"
                    ) { step ->
                        Text(step.localizedTitle(english), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(8.dp))
                    AppLanguagePickerChip()
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier.graphicsLayer {
                            scaleX = ringScale.value
                            scaleY = ringScale.value
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.matchParentSize(),
                            strokeWidth = 3.dp,
                            trackColor = colors.surfaceContainerHighest
                        )
                        Box(
                            Modifier.defaultMinSize(44.dp, 44.dp).padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "${page.ordinal + 1}/${GuidePage.entries.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primary
                            )
                        }
                    }
                }
                AnimatedContent(
                    targetState = page to (LocalSpotlight.current?.hint ?: page.localizedEntryPrompt(visibleTab, entryOpened, english)),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    transitionSpec = {
                        val direction = targetState.first.ordinal.compareTo(initialState.first.ordinal)
                        (slideInHorizontally(tween(GlesMotion.SmoothMillis)) { it / 8 * direction } + fadeIn())
                            .togetherWith(slideOutHorizontally(tween(150)) { -it / 8 * direction } + fadeOut(tween(130)))
                    },
                    label = "guideHint"
                ) { (_, prompt) ->
                    Text(
                        prompt,
                        minLines = 2,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (page.ordinal > 0) {
                        TextButton(
                            onClick = onPrevious,
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(L("上一步", "Back"))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    val actionInteractionSource = remember { MutableInteractionSource() }
                    val actionPressed by actionInteractionSource.collectIsPressedAsState()
                    val actionPressScale by animateFloatAsState(
                        targetValue = if (actionPressed) 0.96f else 1f,
                        animationSpec = GlesMotion.springSnappy,
                        label = "guideActionPressScale"
                    )
                    Button(
                        onClick = onNext,
                        interactionSource = actionInteractionSource,
                        modifier = Modifier
                            .widthIn(min = 120.dp)
                            .heightIn(min = 48.dp)
                            .graphicsLayer {
                                scaleX = actionPressScale
                                scaleY = actionPressScale
                            },
                        shape = AppShapes.Pill,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = actionColor, contentColor = actionInk)
                    ) {
                        val action = when {
                            waiting -> L("稍后设置", "Set up later")
                            page == GuidePage.PRIVACY -> L("结束导览", "Finish")
                            else -> L("下一步", "Next")
                        }
                        Crossfade(action, animationSpec = tween(180), label = "guideActionLabel") { Text(it) }
                        if (page != GuidePage.PRIVACY) {
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InitialAcademicSyncScreen(
    report: AcademicSyncManager.Report?,
    running: Boolean,
    cacheUpdatedAt: Long?,
    sessionExpired: Boolean,
    onRetry: (Set<Item>) -> Unit,
    onRetryAll: () -> Unit,
    onLogin: () -> Unit,
    onContinue: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showDetails by remember(report?.loginAt) { mutableStateOf(false) }
    Box(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        TonalSurfaceCard(shape = AppShapes.Card) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val expired = report?.expired == true || sessionExpired
                Text(
                    when {
                        running -> "正在同步教务数据"
                        expired -> "教务会话已过期"
                        report?.stopped == true -> "同步已取消"
                        report == null -> "教务数据尚未同步"
                        report.successes.isEmpty() -> "本轮同步全部失败"
                        report.failures.isEmpty() && report.successes.containsAll(Item.entries) -> "教务数据已同步"
                        report.failures.isEmpty() -> "部分教务数据尚未同步"
                        else -> "部分教务数据同步失败"
                    },
                    style = MaterialTheme.typography.headlineSmall
                )
                if (running) {
                    val progress = report?.let { LoginSyncProgress.from(it.successes, it.failures.keys, it.pending) }
                    if (progress == null || report?.pending.isNullOrEmpty()) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
                        Text("已处理 ${progress.handled}/${progress.total} 项")
                    }
                    val pending = report?.pending.orEmpty()
                    Text(if (pending.isEmpty()) "正在开始同步或保存结果…" else "待完成：${pending.joinToString("、") { it.label }}")
                    TextButton(onClick = onCancel) { Text("取消同步") }
                } else {
                    report?.failures.orEmpty().forEach { (item, failure) ->
                        Text("${item.label}：${failure.reason}")
                        if (showDetails) failure.endpoint?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        if (!expired) TextButton(onClick = { onRetry(setOf(item)) }) { Text("重试${item.label}") }
                    }
                    if (report?.failures?.values?.any { it.endpoint != null } == true) {
                        TextButton(onClick = { showDetails = !showDetails }) {
                            Text(if (showDetails) "收起技术详情" else "查看技术详情")
                        }
                    }
                    if (cacheUpdatedAt != null) {
                        val updated = Instant.ofEpochMilli(cacheUpdatedAt).atZone(ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                        Text("现有教务缓存最近更新于 ${updated}。")
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!expired) TextButton(onClick = onRetryAll) { Text("重试同步") }
                        TextButton(onClick = onLogin) { Text("重新登录") }
                        if (cacheUpdatedAt != null) Button(onClick = onContinue) { Text("用已有数据继续") }
                    }
                }
            }
        }
    }
}
