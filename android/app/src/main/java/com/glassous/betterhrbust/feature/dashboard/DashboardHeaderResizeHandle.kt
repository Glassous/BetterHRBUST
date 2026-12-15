package com.glassous.betterhrbust.feature.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.ui.components.LocalLiquidGlassEnabled
import com.glassous.betterhrbust.core.ui.theme.AppMotion
import kotlin.math.abs

internal val HeaderResizeHandleHeight = 36.dp
private const val ResizeHandleLongPressMillis = 180L

/**
 * 顶部图片/风景区域下方的高度调节把手。
 *
 * - **未拖动时**：柔和的呼吸律动（中置横条微幅伸缩 + 上下微距箭头轻盈浮动），直观提示可上下拖动；
 * - **拖动中**：弹簧舒展为更宽的胶囊并切换主色高亮，箭头随拖动方向产生灵动拉伸，到达上下限时提供触觉反馈；
 * - **松手后**：以 MD3E 弹簧平滑回落至静息态。
 */
@Composable
internal fun DashboardHeaderResizeHandle(
    atMinBound: Boolean,
    atMaxBound: Boolean,
    enabled: Boolean = true,
    requireLongPress: Boolean = true,
    onDragStart: () -> Unit = {},
    onDragDeltaPx: (Float) -> Unit,
    onDragEnd: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val animationsEnabled = LocalLiquidGlassEnabled.current
    var isDragging by remember { mutableStateOf(false) }
    var dragVelocityHint by remember { mutableFloatStateOf(0f) }
    var lastBoundHit by remember { mutableStateOf<Int?>(null) }

    val latestAtMin by rememberUpdatedState(atMinBound)
    val latestAtMax by rememberUpdatedState(atMaxBound)
    val latestOnStart by rememberUpdatedState(onDragStart)
    val latestOnDelta by rememberUpdatedState(onDragDeltaPx)
    val latestOnEnd by rememberUpdatedState(onDragEnd)
    var handleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    // 未拖动时的轻盈呼吸律动
    val idleBreath = if (animationsEnabled && !isDragging) {
        val infinite = rememberInfiniteTransition(label = "headerHandleIdle")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1700, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "handleBreath"
        ).value
    } else {
        0.5f
    }

    val pillWidth by animateDpAsState(
        targetValue = if (isDragging) 92.dp else (64f + idleBreath * 6f).dp,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 460f),
        label = "handlePillWidth"
    )
    val pillHeight by animateDpAsState(
        targetValue = if (isDragging) 26.dp else 22.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 460f),
        label = "handlePillHeight"
    )
    val pillScale by animateFloatAsState(
        targetValue = when {
            isDragging && (atMinBound || atMaxBound) -> 1.03f
            isDragging -> 1.07f
            else -> 1f
        },
        animationSpec = AppMotion.springSnappy,
        label = "handleScale"
    )
    val directionShift by animateFloatAsState(
        targetValue = if (isDragging) dragVelocityHint.coerceIn(-1f, 1f) else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "handleDirShift"
    )

    val colors = MaterialTheme.colorScheme
    val pillContainer by animateColorAsState(
        targetValue = if (isDragging) {
            colors.primaryContainer.copy(alpha = 0.96f)
        } else {
            colors.surfaceContainerHigh.copy(alpha = 0.86f + idleBreath * 0.10f)
        },
        animationSpec = tween(180),
        label = "handleContainer"
    )
    val pillBorder by animateColorAsState(
        targetValue = if (isDragging) {
            colors.primary.copy(alpha = 0.55f)
        } else {
            colors.outlineVariant.copy(alpha = 0.45f + idleBreath * 0.2f)
        },
        animationSpec = tween(180),
        label = "handleBorder"
    )
    val barColor by animateColorAsState(
        targetValue = if (isDragging) {
            colors.primary
        } else {
            colors.onSurfaceVariant.copy(alpha = 0.62f + idleBreath * 0.24f)
        },
        animationSpec = tween(180),
        label = "handleBarColor"
    )
    val chevronColor by animateColorAsState(
        targetValue = if (isDragging) {
            colors.primary.copy(alpha = 0.85f)
        } else {
            colors.onSurfaceVariant.copy(alpha = 0.42f + idleBreath * 0.32f)
        },
        animationSpec = tween(180),
        label = "handleChevronColor"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(HeaderResizeHandleHeight)
            .semantics { contentDescription = "拖动调整顶部图片高度" },
        contentAlignment = Alignment.Center
    ) {
        // 扩大触控热区，并使用根坐标系计算垂直位移，避免把手随高度同步移动时产生局部坐标反馈抽搐
        Box(
            modifier = Modifier
                .size(width = 148.dp, height = HeaderResizeHandleHeight)
                .onGloballyPositioned { handleCoords = it }
                .pointerInput(enabled, requireLongPress) {
                    if (!enabled) return@pointerInput
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val pointerId = down.id
                        val startPos = down.position
                        val startRootY = handleCoords?.localToRoot(down.position)?.y ?: down.position.y
                        var lastRootY = startRootY
                        var dragStarted = false
                        try {
                            if (requireLongPress) {
                                var released = false
                                var movedBeyondSlop = false
                                withTimeoutOrNull(ResizeHandleLongPressMillis) {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        val change = event.changes.firstOrNull { it.id == pointerId }
                                        if (change == null || !change.pressed) {
                                            released = true
                                            break
                                        }
                                        if ((change.position - startPos).getDistance() > touchSlop) {
                                            movedBeyondSlop = true
                                            break
                                        }
                                    }
                                }
                                if (released || movedBeyondSlop) return@awaitEachGesture
                                dragStarted = true
                                isDragging = true
                                lastBoundHit = null
                                dragVelocityHint = 0f
                                lastRootY = handleCoords?.localToRoot(startPos)?.y ?: startRootY
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestOnStart()
                            }

                            while (true) {
                                val pass = if (requireLongPress) PointerEventPass.Initial else PointerEventPass.Main
                                val event = awaitPointerEvent(pass)
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                if (!change.pressed) {
                                    if (dragStarted) change.consume()
                                    break
                                }
                                val currentRootY = handleCoords?.localToRoot(change.position)?.y ?: change.position.y
                                if (!dragStarted) {
                                    if (abs(currentRootY - startRootY) > touchSlop) {
                                        dragStarted = true
                                        isDragging = true
                                        lastBoundHit = null
                                        dragVelocityHint = 0f
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        latestOnStart()
                                        val firstDelta = currentRootY - lastRootY
                                        lastRootY = currentRootY
                                        change.consume()
                                        if (firstDelta != 0f) {
                                            dragVelocityHint = (firstDelta / 10f).coerceIn(-1f, 1f)
                                            latestOnDelta(firstDelta)
                                        }
                                    }
                                } else {
                                    val rootDeltaY = currentRootY - lastRootY
                                    lastRootY = currentRootY
                                    change.consume()
                                    if (rootDeltaY != 0f) {
                                        dragVelocityHint = (rootDeltaY / 10f).coerceIn(-1f, 1f)
                                        latestOnDelta(rootDeltaY)
                                        val hit = when {
                                            latestAtMin && rootDeltaY < 0f -> -1
                                            latestAtMax && rootDeltaY > 0f -> 1
                                            else -> null
                                        }
                                        if (hit != null && hit != lastBoundHit) {
                                            lastBoundHit = hit
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        } else if (hit == null) {
                                            lastBoundHit = null
                                        }
                                    }
                                }
                            }
                        } finally {
                            if (dragStarted) {
                                isDragging = false
                                dragVelocityHint = 0f
                                lastBoundHit = null
                                latestOnEnd()
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = pillScale
                        scaleY = pillScale
                        translationY = directionShift * 2.5.dp.toPx()
                    }
                    .size(width = pillWidth, height = pillHeight)
                    .clip(CircleShape)
                    .background(pillContainer)
                    .border(1.dp, pillBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f

                    // 中间主横条
                    val barW = if (isDragging) 34.dp.toPx() else (24f + idleBreath * 4f).dp.toPx()
                    val barH = if (isDragging) 4.5.dp.toPx() else 3.8.dp.toPx()
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(cx - barW / 2f, cy - barH / 2f),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barH / 2f, barH / 2f)
                    )

                    // 左侧上箭头（提示可向上收起）与右侧下箭头（提示可向下拉高）
                    val arrowOffsetX = barW / 2f + (if (isDragging) 11.dp.toPx() else (8.5f + idleBreath * 1.5f).dp.toPx())
                    val halfArrowW = 3.2.dp.toPx()
                    val arrowH = 2.6.dp.toPx()
                    val stroke = Stroke(
                        width = (if (isDragging) 1.9.dp else 1.6.dp).toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )

                    val upShiftY = if (isDragging) (directionShift * 1.5.dp.toPx()).coerceAtMost(0f) else -idleBreath * 1.2.dp.toPx()
                    val downShiftY = if (isDragging) (directionShift * 1.5.dp.toPx()).coerceAtLeast(0f) else idleBreath * 1.2.dp.toPx()

                    if (!atMinBound || !isDragging) {
                        val upAlpha = if (atMinBound) 0.3f else 1f
                        val lx = cx - arrowOffsetX
                        val ly = cy + upShiftY
                        val upPath = Path().apply {
                            moveTo(lx - halfArrowW, ly + arrowH * 0.55f)
                            lineTo(lx, ly - arrowH * 0.65f)
                            lineTo(lx + halfArrowW, ly + arrowH * 0.55f)
                        }
                        drawPath(upPath, color = chevronColor.copy(alpha = chevronColor.alpha * upAlpha), style = stroke)
                    }

                    if (!atMaxBound || !isDragging) {
                        val downAlpha = if (atMaxBound) 0.3f else 1f
                        val rx = cx + arrowOffsetX
                        val ry = cy + downShiftY
                        val downPath = Path().apply {
                            moveTo(rx - halfArrowW, ry - arrowH * 0.55f)
                            lineTo(rx, ry + arrowH * 0.65f)
                            lineTo(rx + halfArrowW, ry - arrowH * 0.55f)
                        }
                        drawPath(downPath, color = chevronColor.copy(alpha = chevronColor.alpha * downAlpha), style = stroke)
                    }
                }
            }
        }
    }
}
