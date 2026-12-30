package com.glassous.betterhrbust.feature.timetable

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.CourseCardColors
import com.glassous.betterhrbust.core.ui.theme.CourseColorPalette
import com.glassous.betterhrbust.core.util.LessonTemporalState
import com.glassous.betterhrbust.core.util.LessonTimelineBuilder
import com.glassous.betterhrbust.core.util.LessonTimelineEntry
import com.glassous.betterhrbust.feature.dashboard.HolidayScenicBackdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sign
import kotlin.math.sin

private val LessonDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日")
private val LessonTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val DeckCardShape = RoundedCornerShape(34.dp)

internal fun lessonHasKnownExamTime(lesson: LessonTimelineEntry.Lesson): Boolean {
    if (!lesson.cell.isExam) return true
    val parsed = AcademicParsers.parseExamDateTime(lesson.cell.examTimeText) ?: return false
    return TimetableInteractionPolicy.exactExamTime(lesson.date, parsed.date, parsed.start, parsed.end)
}

@Immutable
private data class CardSlotPose(
    val translationX: Float,
    val translationY: Float,
    val scale: Float,
    val rotationZ: Float,
    val alpha: Float
)

/**
 * 课视图翻卡控制器：支持逐张连续翻卡回到目标课，且随时可被手势/点击打断并原地停下。
 */
@Stable
class LessonDeckController {
    internal var onAnimateToIndex: ((Int) -> Unit)? = null

    fun animateToIndex(targetIndex: Int) {
        onAnimateToIndex?.invoke(targetIndex)
    }
}

@Composable
fun rememberLessonDeckController(): LessonDeckController = remember { LessonDeckController() }

/**
 * 课视图卡牌堆叠主容器：
 * - 正中展示超大字号全信息课程卡（无分割线、不再弹出详情弹窗）；
 * - 上方居左堆叠之前的课程卡（开学首节课无上方堆叠）；
 * - 下方居右堆叠之后的课程卡（末卡寒暑假风景卡无下方堆叠）；
 * - 重构连续快速滑动与点击翻卡状态机，离场卡采用弧线抬升避让避免穿模；
 * - 回到当前/下节课时真实逐张翻 N 次，手势触摸或点击立即打断并原地停下。
 */
@Composable
fun TimetableLessonDeck(
    entries: List<LessonTimelineEntry>,
    currentIndex: Int,
    onIndexChange: (Int) -> Unit,
    today: LocalDate,
    nowMinutes: Int,
    currentWeek: Int,
    isDark: Boolean,
    topSafeInset: Dp,
    bottomSafeInset: Dp,
    controller: LessonDeckController = rememberLessonDeckController(),
    modifier: Modifier = Modifier
) {
    if (entries.isEmpty()) return

    // 内部维护同步可读的本地索引，确保连续快速滑动与多步回跳时无需等待重组即可立即可靠累加
    var localIndex by remember { mutableIntStateOf(currentIndex.coerceIn(0, entries.lastIndex)) }
    val safeIndex = localIndex.coerceIn(0, entries.lastIndex)
    val latestLastIndex by rememberUpdatedState(entries.lastIndex)
    val latestOnIndexChange by rememberUpdatedState(onIndexChange)

    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val nowTime = remember(nowMinutes) {
        LocalTime.of((nowMinutes / 60).coerceIn(0, 23), (nowMinutes % 60).coerceIn(0, 59))
    }
    val nextLessonIndex = remember(entries, today, nowTime, currentWeek) {
        entries.indexOfFirst { entry ->
            entry is LessonTimelineEntry.Lesson && lessonHasKnownExamTime(entry) &&
                LessonTimelineBuilder.temporalStateOf(entry, today, nowTime, currentWeek) == LessonTemporalState.UPCOMING
        }
    }

    // 连续翻卡进度：0 = 静止，0 -> -1 = 上滑翻到下一张，0 -> +1 = 下滑翻到上一张
    val flipProgress = remember { Animatable(0f) }
    var activeAnimJob by remember { mutableStateOf<Job?>(null) }
    // 记录正在进行的单步提交方向（-1 表示正在切到上一张，+1 表示正在切到下一张，0 表示回弹或静止）
    var pendingCommitDelta by remember { mutableIntStateOf(0) }
    var compactPresentation by remember { mutableStateOf(false) }
    var animationEpoch by remember { mutableIntStateOf(0) }

    LaunchedEffect(currentIndex, entries.size) {
        val clamped = currentIndex.coerceIn(0, entries.lastIndex)
        if (clamped != localIndex) {
            animationEpoch++
            activeAnimJob?.cancel()
            activeAnimJob = null
            pendingCommitDelta = 0
            flipProgress.snapTo(0f)
            localIndex = clamped
        }
    }

    fun commitIndex(newIndex: Int) {
        val clamped = newIndex.coerceIn(0, latestLastIndex)
        localIndex = clamped
        latestOnIndexChange(clamped)
    }

    /**
     * 立即中断当前所有自动/惯性动画：
     * - 若正在结算一张已决定切换的卡（pendingCommitDelta != 0），立即原子提交该卡并归零进度，
     *   使连续快速滑动/点击可以无缝衔接下一张；
     * - 若处于多步回到当前课途中被用户触碰打断，则按当前进度原地停下不再继续回跳。
     */
    suspend fun interruptActiveAnimation(finalizePendingStep: Boolean) {
        animationEpoch++
        activeAnimJob?.cancel()
        activeAnimJob = null
        val pending = pendingCommitDelta
        pendingCommitDelta = 0
        if (finalizePendingStep && pending != 0) {
            commitIndex(localIndex + pending)
            flipProgress.snapTo(0f)
        } else if (abs(flipProgress.value) >= 0.5f) {
            val step = if (flipProgress.value < 0f) 1 else -1
            commitIndex(localIndex + step)
            flipProgress.snapTo(0f)
        }
    }

    /** 点击堆叠区触发单步翻卡（支持连续快速点击）。 */
    fun launchSingleStep(delta: Int) {
        if (delta == 0) return
        animationEpoch++
        val prevJob = activeAnimJob
        val prevPending = pendingCommitDelta
        prevJob?.cancel()
        activeAnimJob = null
        pendingCommitDelta = 0

        if (prevPending != 0) {
            commitIndex(localIndex + prevPending)
        }
        val targetIdx = (localIndex + delta).coerceIn(0, latestLastIndex)
        if (targetIdx == localIndex) {
            activeAnimJob = scope.launch { flipProgress.snapTo(0f) }
            return
        }

        val targetProgress = if (delta > 0) -1f else 1f
        pendingCommitDelta = delta
        activeAnimJob = scope.launch {
            try {
                flipProgress.snapTo(0f)
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                flipProgress.animateTo(
                    targetValue = targetProgress,
                    animationSpec = spring(
                        dampingRatio = 0.86f,
                        stiffness = 460f
                    )
                )
                pendingCommitDelta = 0
                commitIndex(targetIdx)
                flipProgress.snapTo(0f)
            } catch (_: CancellationException) {
                // 被新滑动/点击打断，交由接管方处理
            }
        }
    }

    /** 逐张连续翻 N 次回到目标课（可随时被手势或点击打断并原地停下）。 */
    fun launchSequentialReturn(targetIndex: Int) {
        val epoch = ++animationEpoch
        val clampedTarget = targetIndex.coerceIn(0, latestLastIndex)
        val prevJob = activeAnimJob
        val prevPending = pendingCommitDelta
        prevJob?.cancel()
        activeAnimJob = null
        pendingCommitDelta = 0
        if (prevPending != 0) {
            commitIndex(localIndex + prevPending)
        }
        if (clampedTarget == localIndex || TimetableInteractionPolicy.directLessonReturn(localIndex,clampedTarget,compactPresentation)) {
            // A direct jump across many cards is quicker and avoids a long chain of haptics.
            if (clampedTarget != localIndex) commitIndex(clampedTarget)
            activeAnimJob = scope.launch { flipProgress.snapTo(0f) }
            return
        }

        activeAnimJob = scope.launch {
            try {
                flipProgress.snapTo(0f)
                val totalSteps = abs(clampedTarget - localIndex)
                val stepDurationMs = when {
                    totalSteps <= 2 -> 240
                    totalSteps <= 5 -> 165
                    totalSteps <= 12 -> 115
                    else -> 80
                }
                while (localIndex != clampedTarget) {
                    val delta = if (clampedTarget > localIndex) 1 else -1
                    val targetProgress = if (delta > 0) -1f else 1f
                    pendingCommitDelta = delta
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    flipProgress.animateTo(
                        targetValue = targetProgress,
                        animationSpec = tween(
                            durationMillis = stepDurationMs,
                            easing = FastOutSlowInEasing
                        )
                    )
                    pendingCommitDelta = 0
                    commitIndex(localIndex + delta)
                    flipProgress.snapTo(0f)
                }
            } catch (_: CancellationException) {
                // An older cancelled animation cannot clear a new gesture's pending step.
                if (animationEpoch == epoch) pendingCommitDelta = 0
            }
        }
    }

    DisposableEffect(controller) {
        controller.onAnimateToIndex = { target -> launchSequentialReturn(target) }
        onDispose { controller.onAnimateToIndex = null; activeAnimJob?.cancel() }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            // 安全边距只约束主卡布局，前后卡片可延伸到边距内。
            .clipToBounds()
            .padding(top = topSafeInset, bottom = bottomSafeInset)
    ) {
        val containerHeight = maxHeight
        val containerWidth = maxWidth
        // Preserve the familiar deck on phones with enough room. In short/large-type windows,
        // a scrollable full card and real navigation buttons do not hide detail behind a stack.
        val compactLayout = TimetableInteractionPolicy.compactDeck(containerWidth.value, containerHeight.value, density.fontScale)
        SideEffect { compactPresentation = compactLayout }
        if (compactLayout) {
            Column(Modifier.fillMaxSize().padding(horizontal = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    key(entries[safeIndex].stableKey) {
                        LessonDeckCard(entries[safeIndex], today, nowTime, currentWeek,
                            isNextLesson = safeIndex == nextLessonIndex, isDark = isDark,
                            modifier = Modifier.fillMaxSize(), compact = true)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(onClick = { launchSequentialReturn(safeIndex - 1) },
                        enabled = safeIndex > 0, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text("上一课")
                    }
                    Text("${safeIndex + 1} / ${entries.size}", style = MaterialTheme.typography.labelMedium)
                    FilledTonalButton(onClick = { launchSequentialReturn(safeIndex + 1) },
                        enabled = safeIndex < entries.lastIndex, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text("下一课")
                    }
                }
            }
            return@BoxWithConstraints
        }
        // 卡片进一步加大，铺满视觉焦点
        val cardWidth = (containerWidth - 20.dp).coerceAtMost(500.dp)
        val stackReserve = ((containerHeight - TimetableInteractionPolicy.deckCardHeight(containerHeight.value).dp) / 2).coerceAtMost(86.dp)
        val cardHeight = TimetableInteractionPolicy.deckCardHeight(containerHeight.value).dp

        val cardHeightPx = with(density) { cardHeight.toPx() }
        val dragUnitPx = (cardHeightPx * 0.56f).coerceAtLeast(165f)

        val stepOffsetY = with(density) { (cardHeight * 0.52f + 16.dp).toPx() }
        val stackLayerGapY = with(density) { 14.dp.toPx() }
        val shiftX1 = with(density) { 22.dp.toPx() }
        val shiftX2 = with(density) { 36.dp.toPx() }
        val shiftX3 = with(density) { 48.dp.toPx() }
        val shiftX4 = with(density) { 60.dp.toPx() }
        // 离场卡片弧线抬升量：让正在翻走的卡片在 zIndex 切换点附近绕开新卡边缘，彻底消除穿模感
        val departLiftPx = cardHeightPx * 0.34f

        fun basePoseForSlot(slot: Float): CardSlotPose {
            fun discretePose(s: Int): CardSlotPose = when {
                s <= -4 -> CardSlotPose(-shiftX4, -stepOffsetY - stackLayerGapY * 3f, 0.72f, -7.2f, 0f)
                s == -3 -> CardSlotPose(-shiftX3, -stepOffsetY - stackLayerGapY * 2f, 0.78f, -5.6f, 0.56f)
                s == -2 -> CardSlotPose(-shiftX2, -stepOffsetY - stackLayerGapY, 0.84f, -4.0f, 0.78f)
                s == -1 -> CardSlotPose(-shiftX1, -stepOffsetY, 0.90f, -2.4f, 0.95f)
                s == 0 -> CardSlotPose(0f, 0f, 1.0f, 0f, 1.0f)
                s == 1 -> CardSlotPose(shiftX1, stepOffsetY, 0.90f, 2.4f, 0.95f)
                s == 2 -> CardSlotPose(shiftX2, stepOffsetY + stackLayerGapY, 0.84f, 4.0f, 0.78f)
                s == 3 -> CardSlotPose(shiftX3, stepOffsetY + stackLayerGapY * 2f, 0.78f, 5.6f, 0.56f)
                else -> CardSlotPose(shiftX4, stepOffsetY + stackLayerGapY * 3f, 0.72f, 7.2f, 0f)
            }

            val clamped = slot.coerceIn(-4f, 4f)
            val low = floor(clamped).toInt()
            val high = (low + 1).coerceAtMost(4)
            val t = clamped - low
            val a = discretePose(low)
            val b = discretePose(high)
            return CardSlotPose(
                translationX = lerpFloat(a.translationX, b.translationX, t),
                translationY = lerpFloat(a.translationY, b.translationY, t),
                scale = lerpFloat(a.scale, b.scale, t),
                rotationZ = lerpFloat(a.rotationZ, b.rotationZ, t),
                alpha = lerpFloat(a.alpha, b.alpha, t)
            )
        }

        // 手势容器：重构连续快速跟手拖拽与即时打断机制
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(dragUnitPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val hadRunningAutoJob = activeAnimJob?.isActive == true
                        // 按下瞬间立即取消自动回跳或上次结算动画；若是单步惯性结算则原子提交，支持连续快滑
                        val wasPendingStep = pendingCommitDelta
                        if (hadRunningAutoJob) {
                            scope.launch {
                                interruptActiveAnimation(finalizePendingStep = wasPendingStep != 0)
                            }
                        }

                        val velocityTracker = VelocityTracker()
                        var startProgress = if (wasPendingStep != 0) 0f else flipProgress.value
                        var totalDy = 0f
                        var dragging = false
                        val touchSlop = viewConfig.touchSlop

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break

                            if (!change.pressed) {
                                if (dragging) {
                                    change.consume()
                                    val velocityY = velocityTracker.calculateVelocity().y
                                    val progress = flipProgress.value
                                    val canGoNext = localIndex < latestLastIndex
                                    val canGoPrev = localIndex > 0

                                    val commitNext = canGoNext && (progress <= -0.20f || (velocityY < -620f && progress < -0.03f))
                                    val commitPrev = canGoPrev && (progress >= 0.20f || (velocityY > 620f && progress > 0.03f))

                                    activeAnimJob?.cancel()
                                    activeAnimJob = scope.launch {
                                        try {
                                            when {
                                                commitNext -> {
                                                    pendingCommitDelta = 1
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    flipProgress.animateTo(
                                                        targetValue = -1f,
                                                        animationSpec = tween(
                                                            durationMillis = 190,
                                                            easing = LinearOutSlowInEasing
                                                        )
                                                    )
                                                    pendingCommitDelta = 0
                                                    commitIndex(localIndex + 1)
                                                    flipProgress.snapTo(0f)
                                                }
                                                commitPrev -> {
                                                    pendingCommitDelta = -1
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    flipProgress.animateTo(
                                                        targetValue = 1f,
                                                        animationSpec = tween(
                                                            durationMillis = 190,
                                                            easing = LinearOutSlowInEasing
                                                        )
                                                    )
                                                    pendingCommitDelta = 0
                                                    commitIndex(localIndex - 1)
                                                    flipProgress.snapTo(0f)
                                                }
                                                else -> {
                                                    pendingCommitDelta = 0
                                                    flipProgress.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = spring(
                                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                                            stiffness = 480f
                                                        )
                                                    )
                                                }
                                            }
                                        } catch (_: CancellationException) {
                                            // 被下一次连续滑动接管
                                        }
                                    }
                                } else if (hadRunningAutoJob && abs(flipProgress.value) > 0.001f && abs(flipProgress.value) < 0.5f) {
                                    // 点触打断多步回跳时，平滑回正当前停下的这张卡
                                    activeAnimJob = scope.launch {
                                        flipProgress.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f)
                                        )
                                    }
                                }
                                break
                            }

                            val delta = change.positionChange()
                            totalDy += delta.y
                            if (!dragging && abs(totalDy) > touchSlop) {
                                dragging = true
                                startProgress = if (wasPendingStep != 0) 0f else flipProgress.value
                            }
                            if (dragging) {
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val rawProgress = startProgress + totalDy / dragUnitPx
                                val canGoNext = localIndex < latestLastIndex
                                val canGoPrev = localIndex > 0
                                val dampedProgress = when {
                                    rawProgress < 0f && !canGoNext -> rawProgress * 0.16f
                                    rawProgress > 0f && !canGoPrev -> rawProgress * 0.16f
                                    else -> rawProgress
                                }.coerceIn(-1.08f, 1.08f)
                                scope.launch { flipProgress.snapTo(dampedProgress) }
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val progress = flipProgress.value
            val absProgress = abs(progress).coerceIn(0f, 1f)
            val minVisible = (safeIndex - 4).coerceAtLeast(0)
            val maxVisible = (safeIndex + 4).coerceAtMost(entries.lastIndex)

            for (index in minVisible..maxVisible) {
                val entry = entries[index]
                val relativeSlot = index - safeIndex
                val effectiveSlot = relativeSlot + progress
                val basePose = basePoseForSlot(effectiveSlot)
                if (basePose.alpha <= 0.01f) continue

                // 离场主卡（relativeSlot == 0）在翻动中途施加弧线抬升避让，绕开即将居中的新卡边缘，消除穿模
                val departArc = if (relativeSlot == 0 && absProgress > 0.001f) {
                    val arcFactor = sin(absProgress * PI.toFloat())
                    val direction = if (progress < 0f) -1f else 1f
                    direction * departLiftPx * arcFactor
                } else {
                    0f
                }

                // 严格分层 zIndex：
                // - 静止时主卡在最前(20)，相邻堆叠次之(8)，更深堆叠依次递减；
                // - 翻动过 0.55f（此时离场卡已弧线抬升避开新卡）后再平稳交接前台层级，避免重叠区穿模
                val cardZIndex = when {
                    relativeSlot == 0 -> if (absProgress < 0.55f) 20f else 12f
                    (progress < 0f && relativeSlot == 1) || (progress > 0f && relativeSlot == -1) ->
                        if (absProgress < 0.55f) 14f else 20f
                    else -> 8f - abs(effectiveSlot).coerceAtMost(4f) * 1.5f
                }

                key(entry.stableKey) {
                    val isStackCard = relativeSlot != 0
                    val stackClickModifier = if (isStackCard) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            launchSingleStep(relativeSlot.sign)
                        }
                    } else {
                        Modifier
                    }

                    Box(
                        modifier = Modifier
                            .zIndex(cardZIndex)
                            .size(width = cardWidth, height = cardHeight)
                            .graphicsLayer {
                                translationX = basePose.translationX
                                translationY = basePose.translationY + departArc
                                scaleX = basePose.scale
                                scaleY = basePose.scale
                                rotationZ = basePose.rotationZ
                                alpha = basePose.alpha
                                shadowElevation = if (cardZIndex >= 18f) {
                                    with(density) { 18.dp.toPx() }
                                } else {
                                    with(density) { 8.dp.toPx() }
                                }
                                shape = DeckCardShape
                                clip = true
                            }
                            .then(stackClickModifier)
                    ) {
                        LessonDeckCard(
                            entry = entry,
                            today = today,
                            now = nowTime,
                            currentWeek = currentWeek,
                            isNextLesson = index == nextLessonIndex,
                            isDark = isDark,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            // 顶部居左 / 底部居右堆叠区点击热区（点击直接触发同款翻卡，同时可打断自动回跳）
            if (safeIndex > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .zIndex(30f)
                        .fillMaxWidth(0.72f)
                        .height(stackReserve)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            launchSingleStep(-1)
                        }
                )
            }
            if (safeIndex < entries.lastIndex) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .zIndex(30f)
                        .fillMaxWidth(0.86f)
                        .height(stackReserve)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            launchSingleStep(+1)
                        }
                )
            }
        }
    }
}

@Composable
private fun LessonDeckCard(
    entry: LessonTimelineEntry,
    today: LocalDate,
    now: LocalTime,
    currentWeek: Int,
    isNextLesson: Boolean,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    when (entry) {
        is LessonTimelineEntry.Lesson -> LessonCourseCard(
            lesson = entry,
            today = today,
            now = now,
            currentWeek = currentWeek,
            isNextLesson = isNextLesson,
            isDark = isDark,
            modifier = modifier,
            compact = compact
        )
        is LessonTimelineEntry.Holiday -> LessonHolidayCard(
            holiday = entry,
            isDark = isDark,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LessonCourseCard(
    lesson: LessonTimelineEntry.Lesson,
    today: LocalDate,
    now: LocalTime,
    currentWeek: Int,
    isNextLesson: Boolean,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val cell = lesson.cell
    val colorKey = remember(cell) {
        CourseColorPalette.keyOf(
            courseName = cell.courseName,
            courseSeq = cell.courseSeq,
            courseId = cell.courseId,
            id = cell.id
        )
    }
    val colors: CourseCardColors = remember(colorKey, isDark) {
        CourseColorPalette.cardColors(key = colorKey, dark = isDark, muted = false)
    }
    val unknownExamTime = cell.isExam && !lessonHasKnownExamTime(lesson)
    val temporalState = remember(lesson, today, now, currentWeek) {
        if (unknownExamTime) null else LessonTimelineBuilder.temporalStateOf(lesson, today, now, currentWeek)
    }

    val statusLabel = when {
        unknownExamTime -> "时间待定"
        temporalState == LessonTemporalState.ONGOING -> if (cell.isExam) "考试进行中" else "正在上课"
        temporalState == LessonTemporalState.UPCOMING && isNextLesson -> if (cell.isExam) "下场考试" else "下节课"
        temporalState == LessonTemporalState.UPCOMING && lesson.date == today -> if (cell.isExam) "今日考试" else "后续课程"
        temporalState == LessonTemporalState.UPCOMING -> if (cell.isExam) "后续考试" else "后续课程"
        else -> if (cell.isExam) "考试已结束" else "已结束"
    }
    val dayLabel = DayNames.getOrElse((cell.day - 1).coerceIn(0, DayNames.lastIndex)) { "周一" }
    val dateText = lesson.date?.format(LessonDateFormatter)
    val scheduleHeader = listOfNotNull(
        "第 ${lesson.week} 周",
        dayLabel,
        dateText
    ).joinToString(" · ")

    val timeRangeText = remember(lesson.startTime, lesson.endTime, unknownExamTime) {
        if (unknownExamTime || lesson.startTime == null || lesson.endTime == null) "时间待定"
        else "${lesson.startTime.format(LessonTimeFormatter)} - ${lesson.endTime.format(LessonTimeFormatter)}"
    }
    val sectionDesc = remember(cell) {
        when {
            cell.isExam -> cell.examProperty.ifBlank { "考试安排" }
            cell.customTimeText.isNotEmpty() -> cell.sectionLabel.ifBlank { "自定义时段" }
            else -> buildString {
                append("第 ${cell.sectionIndex} 大节")
                if (cell.sectionLabel.isNotBlank() && !cell.sectionLabel.contains("大节")) {
                    append(" · ").append(cell.sectionLabel)
                }
            }
        }
    }

    // 超大课程标题字号，按长度自适应
    val courseTitleSize = when {
        cell.courseName.length <= 6 -> 42.sp
        cell.courseName.length <= 10 -> 38.sp
        cell.courseName.length <= 15 -> 34.sp
        cell.courseName.length <= 22 -> 30.sp
        else -> 26.sp
    }

    val cardBorder = BorderStroke(
        width = if (temporalState == LessonTemporalState.ONGOING || cell.isExam) 2.dp else 1.dp,
        color = when {
            temporalState == LessonTemporalState.ONGOING -> colors.accent
            cell.isExam -> colors.accent.copy(alpha = 0.72f)
            else -> colors.content.copy(alpha = if (isDark) 0.14f else 0.10f)
        }
    )

    Surface(
        modifier = modifier,
        shape = DeckCardShape,
        color = colors.container,
        border = cardBorder
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 柔和背景装饰光斑
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 46.dp, y = (-38).dp)
                    .size(190.dp)
                    .clip(AppShapes.SoftBurst)
                    .background(colors.accent.copy(alpha = if (isDark) 0.18f else 0.16f))
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = (-42).dp, y = 42.dp)
                    .size(150.dp)
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = if (isDark) 0.10f else 0.08f))
            )

            Column(
                modifier = Modifier.fillMaxSize()
                    .then(if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(horizontal = if (compact) 18.dp else 24.dp, vertical = if (compact) 18.dp else 24.dp),
                verticalArrangement = if (compact) Arrangement.spacedBy(16.dp) else Arrangement.SpaceBetween
            ) {
                // 顶部：支持自动换行（考试双标签较宽时，周次日期整段换到下一行，标签独占一行）
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LessonCardBadge(
                                text = statusLabel,
                                containerColor = if (temporalState == LessonTemporalState.ONGOING) {
                                    colors.accent
                                } else {
                                    colors.content.copy(alpha = 0.12f)
                                },
                                contentColor = if (temporalState == LessonTemporalState.ONGOING) {
                                    if (isDark) Color(0xFF0E1117) else Color.White
                                } else {
                                    colors.content
                                },
                                leadingDot = temporalState == LessonTemporalState.ONGOING
                            )
                            val kindTag = when {
                                cell.isExam -> "考试"
                                cell.customCategory == "lab" -> "实验"
                                cell.isCustomCourse -> "自定义"
                                cell.isRescheduled -> "已调课"
                                else -> null
                            }
                            if (kindTag != null) {
                                LessonCardBadge(
                                    text = kindTag,
                                    containerColor = colors.accent.copy(alpha = 0.22f),
                                    contentColor = colors.content
                                )
                            }
                        }

                        Text(
                            text = scheduleHeader,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.content.copy(alpha = 0.78f),
                            maxLines = if (compact) Int.MAX_VALUE else 1,
                            softWrap = compact
                        )
                    }

                    // 超大字号课程名称
                    Text(
                        text = cell.courseName,
                        fontSize = if (compact) 28.sp else courseTitleSize,
                        lineHeight = (if (compact) 28.sp else courseTitleSize) * 1.16f,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.content,
                        maxLines = if (compact) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // 中部：超大时间块 + 大字号地点与教师
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = timeRangeText,
                            fontSize = if (compact) 25.sp else 32.sp,
                            lineHeight = if (compact) 30.sp else 36.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.5).sp,
                            color = colors.content
                        )
                        Text(
                            text = sectionDesc,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.content.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocationOn,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(23.dp)
                            )
                            Text(
                                text = cell.location.ifBlank { if (cell.isExam) "考场待定" else "地点待定" },
                                fontSize = 22.sp,
                                lineHeight = 27.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.content,
                                maxLines = if (compact) Int.MAX_VALUE else 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!cell.isExam) Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = colors.content.copy(alpha = 0.76f),
                                modifier = Modifier.size(21.dp)
                            )
                            Text(
                                text = cell.teacher.ifBlank { "—" },
                                fontSize = 19.sp,
                                lineHeight = 24.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.content.copy(alpha = 0.88f),
                                maxLines = if (compact) Int.MAX_VALUE else 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // 底部：全部课程详情信息直接内嵌展示（无分割线）
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (cell.weeks.isNotBlank()) {
                            LessonMetaChip(
                                icon = Icons.Default.DateRange,
                                text = cell.weeks,
                                contentColor = colors.content
                            )
                        }
                        if (!cell.isCustomCourse && cell.credit != null) {
                            val creditStr = cell.credit.toString().let { if (it.endsWith(".0")) it.dropLast(2) else it }
                            LessonMetaChip(
                                icon = Icons.Default.School,
                                text = "$creditStr 学分",
                                contentColor = colors.content
                            )
                        }
                        if (cell.hoursType.isNotBlank()) {
                            LessonMetaChip(
                                icon = Icons.Default.Category,
                                text = cell.hoursType,
                                contentColor = colors.content
                            )
                        }
                        if (cell.isExam && cell.examTimeText.isNotBlank()) {
                            LessonMetaChip(
                                icon = Icons.Default.Schedule,
                                text = cell.examTimeText,
                                contentColor = colors.content
                            )
                        }
                    }

                    if (cell.isRescheduled && cell.originSummary.isNotBlank()) {
                        LessonExtraLine(
                            icon = Icons.Default.SwapHoriz,
                            label = "原排课",
                            value = cell.originSummary,
                            contentColor = colors.content
                        )
                    }
                    if (cell.note.isNotBlank()) {
                        LessonExtraLine(
                            icon = Icons.AutoMirrored.Filled.Notes,
                            label = "备注",
                            value = cell.note,
                            contentColor = colors.content
                        )
                    }
                }
            }
        }
    }
}

/**
 * 末卡寒暑假风景卡：
 * - 移除「期末快乐课」与「本学期……节课 · n场考试」标签；
 * - 完整融入概览页寒假/暑假专属动态风景图（天空、雪坡/海浪与专属吉祥物），下方无堆叠卡。
 */
@Composable
private fun LessonHolidayCard(
    holiday: LessonTimelineEntry.Holiday,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val seasonTitle = if (holiday.isWinterHoliday) "寒假快乐" else "暑假快乐"
    val seasonSubtitle = if (holiday.isWinterHoliday) "去享受寒假吧" else "去享受暑假吧"

    Surface(
        modifier = modifier,
        shape = DeckCardShape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.18f else 0.28f))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 复用概览页寒假/暑假专属风景图（含动态雪坡/海浪与吉祥物）
            HolidayScenicBackdrop(
                isWinterHoliday = holiday.isWinterHoliday,
                isDark = isDark,
                modifier = Modifier.fillMaxSize()
            )

            // 顶部轻微暗角渐变，保证白色大字在浅色晴空下也清晰锐利
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.28f),
                                Color.Transparent
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(horizontal = 28.dp, vertical = 32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = seasonTitle,
                    style = TextStyle(
                        fontSize = 42.sp,
                        lineHeight = 48.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.32f),
                            offset = Offset(0f, 3f),
                            blurRadius = 12f
                        )
                    )
                )
                Text(
                    text = seasonSubtitle,
                    style = TextStyle(
                        fontSize = 19.sp,
                        lineHeight = 25.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.92f),
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.28f),
                            offset = Offset(0f, 2f),
                            blurRadius = 8f
                        )
                    )
                )
            }
        }
    }
}

@Composable
private fun LessonCardBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    leadingDot: Boolean = false
) {
    Surface(
        shape = AppShapes.Pill,
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (leadingDot) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(contentColor)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LessonMetaChip(
    icon: ImageVector,
    text: String,
    contentColor: Color
) {
    Surface(
        shape = AppShapes.Pill,
        color = contentColor.copy(alpha = 0.09f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor.copy(alpha = 0.78f),
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = contentColor.copy(alpha = 0.90f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LessonExtraLine(
    icon: ImageVector,
    label: String,
    value: String,
    contentColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor.copy(alpha = 0.72f),
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = "$label：$value",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = contentColor.copy(alpha = 0.85f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun lerpFloat(start: Float, end: Float, fraction: Float): Float =
    start + (end - start) * fraction
