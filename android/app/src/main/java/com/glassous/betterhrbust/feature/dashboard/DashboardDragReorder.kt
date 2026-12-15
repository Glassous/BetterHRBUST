package com.glassous.betterhrbust.feature.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.glassous.betterhrbust.core.ui.components.LocalLiquidGlassEnabled
import com.glassous.betterhrbust.core.ui.theme.AppMotion
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val HeaderItemKey = "header"
private const val CardLongPressMillis = 175L
private const val CardEnterCustomizeLongPressMillis = 360L
private const val SwapCooldownMillis = 140L

@Composable
internal fun rememberDashboardReorderState(
    gridState: LazyStaggeredGridState,
    onMove: (fromKey: String, toKey: String) -> Unit
): DashboardReorderState {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val edgeThresholdPx = with(LocalDensity.current) { 76.dp.toPx() }
    val latestOnMove by rememberUpdatedState(onMove)
    return remember(gridState, scope, edgeThresholdPx) {
        DashboardReorderState(
            gridState = gridState,
            scope = scope,
            edgeThresholdPx = edgeThresholdPx,
            onMove = { from, to -> latestOnMove(from, to) },
            onPickUpHaptic = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
            onSwapHaptic = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        )
    }
}

@Stable
internal class DashboardReorderState(
    private val gridState: LazyStaggeredGridState,
    private val scope: CoroutineScope,
    private val edgeThresholdPx: Float,
    private val onMove: (fromKey: String, toKey: String) -> Unit,
    private val onPickUpHaptic: () -> Unit,
    private val onSwapHaptic: () -> Unit
) {
    var draggingKey by mutableStateOf<String?>(null)
        private set

    var dragOffset by mutableStateOf(Offset.Zero)
        private set

    var settlingKey by mutableStateOf<String?>(null)
        private set

    val settlementOffset = Animatable(Offset.Zero, Offset.VectorConverter)

    val isDragging: Boolean
        get() = draggingKey != null

    private var lastSlotPosInRoot: Offset? = null
    private var lastSwapTimeMs: Long = 0L
    private var lastSwappedTarget: String? = null
    private var autoScrollJob: Job? = null
    private var autoScrollSpeedPxPerFrame: Float = 0f

    fun startDrag(key: String, initialSlotPosInRoot: Offset? = null) {
        if (draggingKey != null && draggingKey != key) return
        autoScrollJob?.cancel()
        autoScrollJob = null
        autoScrollSpeedPxPerFrame = 0f
        if (settlingKey == key) {
            scope.launch { settlementOffset.stop() }
            settlingKey = null
        }
        draggingKey = key
        dragOffset = Offset.Zero
        lastSlotPosInRoot = initialSlotPosInRoot
        lastSwappedTarget = null
        lastSwapTimeMs = 0L
        onPickUpHaptic()
    }

    /**
     * 在 layout placement 阶段调用：当被拖卡片因为交换槽位或边缘自动滚动而发生底槽坐标变化时，
     * 等量反向补偿 [dragOffset]，保证卡片视觉位置始终 1:1 紧贴手指，无任何跳变。
     */
    fun onCardPlaced(key: String, posInRoot: Offset) {
        if (key != draggingKey) return
        val prev = lastSlotPosInRoot
        lastSlotPosInRoot = posInRoot
        if (prev != null) {
            val slotDelta = posInRoot - prev
            if (slotDelta != Offset.Zero) {
                dragOffset -= slotDelta
            }
        }
    }

    fun onDragBy(delta: Offset) {
        val activeKey = draggingKey ?: return
        dragOffset += delta
        checkTargetSwap(activeKey)
        updateEdgeAutoScroll(activeKey)
    }

    fun endDrag() {
        val activeKey = draggingKey ?: return
        val releaseOffset = dragOffset
        autoScrollJob?.cancel()
        autoScrollJob = null
        autoScrollSpeedPxPerFrame = 0f
        draggingKey = null
        dragOffset = Offset.Zero
        lastSlotPosInRoot = null
        lastSwappedTarget = null

        settlingKey = activeKey
        scope.launch {
            settlementOffset.snapTo(releaseOffset)
            settlementOffset.animateTo(
                targetValue = Offset.Zero,
                animationSpec = spring(
                    dampingRatio = 0.74f,
                    stiffness = 430f,
                    visibilityThreshold = Offset(0.5f, 0.5f)
                )
            )
            if (settlingKey == activeKey) {
                settlingKey = null
            }
        }
    }

    fun cancelAll() {
        autoScrollJob?.cancel()
        autoScrollJob = null
        autoScrollSpeedPxPerFrame = 0f
        draggingKey = null
        dragOffset = Offset.Zero
        lastSlotPosInRoot = null
        lastSwappedTarget = null
        settlingKey = null
        scope.launch { settlementOffset.snapTo(Offset.Zero) }
    }

    private fun checkTargetSwap(activeKey: String) {
        val layoutInfo = gridState.layoutInfo
        val currentItem = layoutInfo.visibleItemsInfo.firstOrNull { it.key == activeKey } ?: return
        val centerX = currentItem.offset.x + dragOffset.x + currentItem.size.width / 2f
        val centerY = currentItem.offset.y + dragOffset.y + currentItem.size.height / 2f

        val now = android.os.SystemClock.uptimeMillis()
        val candidate = layoutInfo.visibleItemsInfo.firstOrNull { item ->
            val targetKey = item.key as? String ?: return@firstOrNull false
            if (targetKey == activeKey || targetKey == HeaderItemKey) return@firstOrNull false
            // 使用适度内缩命中框，避免不等高瀑布流卡片在边界来回抖动
            val insetX = item.size.width * 0.12f
            val insetY = item.size.height * 0.12f
            centerX in (item.offset.x + insetX)..(item.offset.x + item.size.width - insetX) &&
                centerY in (item.offset.y + insetY)..(item.offset.y + item.size.height - insetY)
        } ?: return

        val targetKey = candidate.key as? String ?: return
        if (targetKey == lastSwappedTarget && now - lastSwapTimeMs < SwapCooldownMillis * 2) return
        if (now - lastSwapTimeMs < SwapCooldownMillis) return

        lastSwapTimeMs = now
        lastSwappedTarget = targetKey
        onMove(activeKey, targetKey)
        onSwapHaptic()
    }

    private fun updateEdgeAutoScroll(activeKey: String) {
        val layoutInfo = gridState.layoutInfo
        val currentItem = layoutInfo.visibleItemsInfo.firstOrNull { it.key == activeKey }
        if (currentItem == null) {
            stopAutoScroll()
            return
        }
        val visualTop = currentItem.offset.y + dragOffset.y
        val visualBottom = visualTop + currentItem.size.height
        val viewportStart = layoutInfo.viewportStartOffset.toFloat()
        val viewportEnd = layoutInfo.viewportEndOffset.toFloat()

        val speed = when {
            visualTop < viewportStart + edgeThresholdPx -> {
                val ratio = ((viewportStart + edgeThresholdPx - visualTop) / edgeThresholdPx).coerceIn(0f, 1f)
                -(6f + 16f * ratio)
            }
            visualBottom > viewportEnd - edgeThresholdPx -> {
                val ratio = ((visualBottom - (viewportEnd - edgeThresholdPx)) / edgeThresholdPx).coerceIn(0f, 1f)
                6f + 16f * ratio
            }
            else -> 0f
        }

        autoScrollSpeedPxPerFrame = speed
        if (abs(speed) < 0.5f) {
            stopAutoScroll()
            return
        }
        if (autoScrollJob?.isActive != true) {
            autoScrollJob = scope.launch {
                while (isActive && draggingKey != null && abs(autoScrollSpeedPxPerFrame) >= 0.5f) {
                    val consumed = gridState.scrollBy(autoScrollSpeedPxPerFrame)
                    if (abs(consumed) > 0.1f) {
                        draggingKey?.let { checkTargetSwap(it) }
                    }
                    delay(16L)
                }
            }
        }
    }

    private fun stopAutoScroll() {
        autoScrollJob?.cancel()
        autoScrollJob = null
        autoScrollSpeedPxPerFrame = 0f
    }
}

/**
 * 概览页可拖拽排序卡片包装容器：
 * - 非自定义态：零开销透传，保持原有共享元素与点击交互；
 * - 自定义态：呈现轻盈摆动、柔和编辑描边、顶部即时抓握把手，支持「把手零延迟拖动」与「卡片任意位置短按拖起」，
 *   拖起时弹簧抬升并加阴影与主色高亮，松手后平滑弹簧归位。
 */
@Composable
internal fun DashboardReorderableCard(
    cardKey: String,
    isCustomizing: Boolean,
    dragEnabled: Boolean,
    onEnterCustomize: () -> Unit,
    reorderState: DashboardReorderState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val isDragged = reorderState.draggingKey == cardKey
    val isSettling = reorderState.settlingKey == cardKey
    val animationsEnabled = LocalLiquidGlassEnabled.current
    val latestIsCustomizing by rememberUpdatedState(isCustomizing)
    val latestDragEnabled by rememberUpdatedState(dragEnabled)
    val latestOnEnterCustomize by rememberUpdatedState(onEnterCustomize)
    var currentPosInRoot by remember { mutableStateOf<Offset?>(null) }

    // 每张卡片独立相位的微妙摇摆（仅自定义态静息且开启动效时激活）
    val wobbleAngle = if (isCustomizing && !isDragged && !isSettling && animationsEnabled) {
        val phaseSign = if ((cardKey.hashCode() and 1) == 0) 1f else -1f
        val duration = 300 + (abs(cardKey.hashCode()) % 7) * 18
        val infinite = rememberInfiniteTransition(label = "cardWobble_$cardKey")
        infinite.animateFloat(
            initialValue = -0.45f * phaseSign,
            targetValue = 0.45f * phaseSign,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = duration, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "wobbleDeg_$cardKey"
        ).value
    } else {
        0f
    }

    val scale by animateFloatAsState(
        targetValue = when {
            isDragged -> 1.045f
            isCustomizing -> 0.985f
            else -> 1f
        },
        animationSpec = AppMotion.springSnappy,
        label = "cardScale_$cardKey"
    )

    val elevation by animateDpAsState(
        targetValue = if (isDragged) 18.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "cardElevation_$cardKey"
    )

    val cardAlpha by animateFloatAsState(
        targetValue = when {
            isDragged -> 0.96f
            isCustomizing && reorderState.isDragging -> 0.88f
            else -> 1f
        },
        animationSpec = tween(160),
        label = "cardAlpha_$cardKey"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isDragged -> MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
            isCustomizing -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            else -> Color.Transparent
        },
        animationSpec = tween(200),
        label = "cardBorder_$cardKey"
    )

    val borderWidth by animateDpAsState(
        targetValue = when {
            isDragged -> 2.dp
            isCustomizing -> 1.dp
            else -> 0.dp
        },
        animationSpec = tween(180),
        label = "cardBorderW_$cardKey"
    )

    val translation = when {
        isDragged -> reorderState.dragOffset
        isSettling -> reorderState.settlementOffset.value
        else -> Offset.Zero
    }

    Box(
        modifier = modifier
            .zIndex(if (isDragged) 12f else if (isSettling) 8f else 0f)
            .onPlaced { coords ->
                val pos = coords.positionInRoot()
                currentPosInRoot = pos
                if (isDragged) {
                    reorderState.onCardPlaced(cardKey, pos)
                }
            }
            .graphicsLayer {
                translationX = translation.x
                translationY = translation.y
                scaleX = scale
                scaleY = scale
                rotationZ = wobbleAngle
                alpha = cardAlpha
            }
            .then(
                if (elevation > 0.5.dp) {
                    Modifier.shadow(elevation, AppShapes.BentoCard, clip = false)
                } else Modifier
            )
            .then(
                if (borderWidth > 0.dp) {
                    Modifier.border(borderWidth, borderColor, AppShapes.BentoCard)
                } else Modifier
            )
            // 始终常驻的 pointerInput：避免切换 isCustomizing 时销毁重启手势协程，
            // 支持「未进入自定义态时直接长按卡片 → 无缝进入自定义态并一镜到底继续拖动」。
            .pointerInput(cardKey, reorderState) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!latestDragEnabled) return@awaitEachGesture
                    val pointerId = down.id
                    val startPos = down.position
                    val holdMillis = if (latestIsCustomizing) {
                        CardLongPressMillis
                    } else {
                        CardEnterCustomizeLongPressMillis
                    }
                    var movedBeyondSlop = false
                    var released = false

                    // 等待长按阈值；期间若手指滑动超过 touchSlop 则交由列表滚动或普通点击处理
                    withTimeoutOrNull(holdMillis) {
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

                    if (released || movedBeyondSlop || !latestDragEnabled) return@awaitEachGesture

                    if (!latestIsCustomizing) {
                        latestOnEnterCustomize()
                    }
                    reorderState.startDrag(cardKey, currentPosInRoot)
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change: PointerInputChange? = event.changes.firstOrNull { it.id == pointerId }
                            if (change == null) break
                            if (!change.pressed) {
                                // 消费抬起事件，彻底取消卡片内部 clickable，避免松手误触发页面跳转
                                change.consume()
                                break
                            }
                            val delta = change.positionChange()
                            change.consume()
                            if (delta != Offset.Zero) {
                                reorderState.onDragBy(delta)
                            }
                        }
                    } finally {
                        reorderState.endDrag()
                    }
                }
            }
    ) {
        content()

        // 自定义模式下覆盖透明遮罩以屏蔽卡片内部点击（如 GPA 问号、2x2 工具子项），同时不阻挡纵向滚动与短按拖动
        if (isCustomizing) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(cardKey) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startPos = down.position
                            val slop = viewConfiguration.touchSlop
                            var dragged = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if ((change.position - startPos).getDistance() > slop) {
                                    dragged = true
                                }
                                if (!change.pressed) {
                                    // 仅消费纯点击（未移动），防止触发卡片内部 clickable；滑动交由网格正常滚动
                                    if (!dragged) change.consume()
                                    break
                                }
                            }
                        }
                    }
            )
        }

        // 顶部居中抓握短条：按住可零延迟立即拖动
        AnimatedVisibility(
            visible = isCustomizing,
            enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.7f, animationSpec = AppMotion.springSnappy),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.7f, animationSpec = tween(150)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 5.dp)
        ) {
            val gripColor by animateColorAsState(
                targetValue = if (isDragged) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)
                },
                animationSpec = tween(160),
                label = "cardGripColor_$cardKey"
            )
            Box(
                modifier = Modifier
                    .size(width = 56.dp, height = 20.dp)
                    .pointerInput(cardKey, reorderState) {
                        detectDragGestures(
                            onDragStart = { reorderState.startDrag(cardKey, currentPosInRoot) },
                            onDragEnd = { reorderState.endDrag() },
                            onDragCancel = { reorderState.endDrag() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                reorderState.onDragBy(dragAmount)
                            }
                        )
                    },
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .width(if (isDragged) 34.dp else 26.dp)
                        .height(3.5.dp)
                        .clip(CircleShape)
                        .background(gripColor)
                )
            }
        }
    }
}
