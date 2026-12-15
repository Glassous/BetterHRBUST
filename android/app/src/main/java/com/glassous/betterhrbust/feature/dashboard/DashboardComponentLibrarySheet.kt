package com.glassous.betterhrbust.feature.dashboard

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.glassous.betterhrbust.core.ui.components.FloatingBottomSheetDefaults
import com.glassous.betterhrbust.core.ui.components.PeekableFloatingBottomSheet
import com.glassous.betterhrbust.core.ui.theme.AppMotion
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val LibraryLongPressMillis = 190L
private const val LibrarySwapCooldownMillis = 140L
private const val LibraryHeaderItemKey = "header"
internal val LibrarySheetPeekContentHeight = 68.dp

@Composable
internal fun rememberDashboardLibraryDragState(
    gridState: LazyStaggeredGridState,
    getGridOriginInRoot: () -> Offset,
    getCancelZoneTopYInRoot: () -> Float,
    getSlotPosInRoot: (String) -> Offset?,
    getVisibleCardsWithout: (DashboardCardId) -> List<DashboardCardId>,
    onInsertCardPreview: (cardId: DashboardCardId, targetVisibleIndex: Int) -> Unit,
    onRemoveCardPreview: (cardId: DashboardCardId) -> Unit,
    onMoveCard: (fromKey: String, toKey: String) -> Unit,
    onRestoreHeader: (DashboardHeaderItemId) -> Unit
): DashboardLibraryDragState {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val edgeThresholdPx = with(LocalDensity.current) { 96.dp.toPx() }

    val latestGridOrigin by rememberUpdatedState(getGridOriginInRoot)
    val latestCancelZoneTopY by rememberUpdatedState(getCancelZoneTopYInRoot)
    val latestSlotPos by rememberUpdatedState(getSlotPosInRoot)
    val latestVisibleWithout by rememberUpdatedState(getVisibleCardsWithout)
    val latestInsertPreview by rememberUpdatedState(onInsertCardPreview)
    val latestRemovePreview by rememberUpdatedState(onRemoveCardPreview)
    val latestMoveCard by rememberUpdatedState(onMoveCard)
    val latestRestoreHeader by rememberUpdatedState(onRestoreHeader)

    return remember(gridState, scope, edgeThresholdPx) {
        DashboardLibraryDragState(
            gridState = gridState,
            scope = scope,
            edgeThresholdPx = edgeThresholdPx,
            getGridOriginInRoot = { latestGridOrigin() },
            getCancelZoneTopYInRoot = { latestCancelZoneTopY() },
            getSlotPosInRoot = { latestSlotPos(it) },
            getVisibleCardsWithout = { latestVisibleWithout(it) },
            onInsertCardPreview = { id, idx -> latestInsertPreview(id, idx) },
            onRemoveCardPreview = { id -> latestRemovePreview(id) },
            onMoveCard = { from, to -> latestMoveCard(from, to) },
            onRestoreHeader = { id -> latestRestoreHeader(id) },
            onPickUpHaptic = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
            onSwapHaptic = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        )
    }
}

@Stable
internal class DashboardLibraryDragState(
    private val gridState: LazyStaggeredGridState,
    private val scope: CoroutineScope,
    private val edgeThresholdPx: Float,
    private val getGridOriginInRoot: () -> Offset,
    private val getCancelZoneTopYInRoot: () -> Float,
    private val getSlotPosInRoot: (String) -> Offset?,
    private val getVisibleCardsWithout: (DashboardCardId) -> List<DashboardCardId>,
    private val onInsertCardPreview: (cardId: DashboardCardId, targetVisibleIndex: Int) -> Unit,
    private val onRemoveCardPreview: (cardId: DashboardCardId) -> Unit,
    private val onMoveCard: (fromKey: String, toKey: String) -> Unit,
    private val onRestoreHeader: (DashboardHeaderItemId) -> Unit,
    private val onPickUpHaptic: () -> Unit,
    private val onSwapHaptic: () -> Unit
) {
    var draggingItem by mutableStateOf<DashboardLibraryItem?>(null)
        private set

    var settlingItem by mutableStateOf<DashboardLibraryItem?>(null)
        private set

    var floatingTopLeftInRoot by mutableStateOf(Offset.Zero)
        private set

    var itemSize by mutableStateOf(IntSize.Zero)
        private set

    /** 已在网格中占位预览的卡片 key（网格内该槽位隐藏视觉，由顶层悬浮卡片 1:1 承接） */
    var hiddenGridCardKey by mutableStateOf<String?>(null)
        private set

    var isHoveringDropZone by mutableStateOf(false)
        private set

    val settlementTopLeft = Animatable(Offset.Zero, Offset.VectorConverter)
    val settlementScale = Animatable(1f)
    val settlementAlpha = Animatable(1f)

    val isDragging: Boolean
        get() = draggingItem != null

    val activeVisualItem: DashboardLibraryItem?
        get() = draggingItem ?: settlingItem

    private var originTopLeftInRoot: Offset = Offset.Zero
    private var fingerOffsetInItem: Offset = Offset.Zero
    private var lastSwapTimeMs: Long = 0L
    private var lastSwappedTarget: String? = null
    private var autoScrollJob: Job? = null
    private var autoScrollSpeedPxPerFrame: Float = 0f

    fun startDrag(
        item: DashboardLibraryItem,
        itemTopLeftInRoot: Offset,
        size: IntSize,
        fingerPosInRoot: Offset
    ) {
        if (draggingItem != null) return
        stopAutoScroll()
        settlingItem = null
        hiddenGridCardKey = null
        isHoveringDropZone = false
        originTopLeftInRoot = itemTopLeftInRoot
        fingerOffsetInItem = fingerPosInRoot - itemTopLeftInRoot
        itemSize = size
        floatingTopLeftInRoot = itemTopLeftInRoot
        lastSwapTimeMs = 0L
        lastSwappedTarget = null
        draggingItem = item
        onPickUpHaptic()
    }

    fun onDragToRoot(fingerPosInRoot: Offset) {
        val active = draggingItem ?: return
        floatingTopLeftInRoot = fingerPosInRoot - fingerOffsetInItem
        val cancelTopY = getCancelZoneTopYInRoot()
        val overGrid = fingerPosInRoot.y < cancelTopY
        isHoveringDropZone = overGrid

        when (active) {
            is DashboardLibraryItem.Card -> {
                val cardId = active.cardId
                if (overGrid) {
                    if (hiddenGridCardKey == null) {
                        val targetIdx = resolveInsertionIndex(cardId)
                        hiddenGridCardKey = cardId.key
                        onInsertCardPreview(cardId, targetIdx)
                        onSwapHaptic()
                    } else {
                        checkTargetSwap(cardId.key)
                    }
                    updateEdgeAutoScroll()
                } else if (hiddenGridCardKey == cardId.key && gridState.canScrollForward) {
                    // 已拖入网格且下方仍有可滚动内容时，拖到底部栏位置继续加速向下滚动而非中断
                    isHoveringDropZone = true
                    checkTargetSwap(cardId.key)
                    updateEdgeAutoScroll()
                } else {
                    stopAutoScroll()
                    if (hiddenGridCardKey == cardId.key) {
                        hiddenGridCardKey = null
                        onRemoveCardPreview(cardId)
                        lastSwappedTarget = null
                    }
                }
            }
            is DashboardLibraryItem.Header -> {
                stopAutoScroll()
            }
        }
    }

    fun endDrag() {
        val active = draggingItem ?: return
        stopAutoScroll()
        val releaseTopLeft = floatingTopLeftInRoot
        val dropped = isHoveringDropZone
        val insertedKey = hiddenGridCardKey

        draggingItem = null
        isHoveringDropZone = false
        lastSwappedTarget = null

        when (active) {
            is DashboardLibraryItem.Card -> {
                if (insertedKey == active.cardId.key) {
                    settlingItem = active
                    scope.launch {
                        settlementTopLeft.snapTo(releaseTopLeft)
                        settlementScale.snapTo(1.045f)
                        settlementAlpha.snapTo(1f)
                        // 等待一帧让网格完成最终槽位测量，再精准弹簧落位
                        delay(16L)
                        val targetSlot = getSlotPosInRoot(active.cardId.key) ?: releaseTopLeft
                        val scaleJob = launch {
                            settlementScale.animateTo(
                                targetValue = 1f,
                                animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)
                            )
                        }
                        settlementTopLeft.animateTo(
                            targetValue = targetSlot,
                            animationSpec = spring(
                                dampingRatio = 0.76f,
                                stiffness = 430f,
                                visibilityThreshold = Offset(0.5f, 0.5f)
                            )
                        )
                        scaleJob.join()
                        if (settlingItem?.key == active.key) {
                            settlingItem = null
                            hiddenGridCardKey = null
                        }
                    }
                } else {
                    animateCancelBack(active, releaseTopLeft)
                }
            }
            is DashboardLibraryItem.Header -> {
                if (dropped) {
                    onRestoreHeader(active.headerId)
                    onSwapHaptic()
                    settlingItem = active
                    scope.launch {
                        if (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0) {
                            launch { gridState.animateScrollToItem(0) }
                        }
                        settlementTopLeft.snapTo(releaseTopLeft)
                        settlementScale.snapTo(1.03f)
                        settlementAlpha.snapTo(1f)
                        val scaleJob = launch {
                            settlementScale.animateTo(0.95f, tween(180))
                        }
                        settlementAlpha.animateTo(0f, tween(180))
                        scaleJob.join()
                        if (settlingItem?.key == active.key) {
                            settlingItem = null
                        }
                    }
                } else {
                    animateCancelBack(active, releaseTopLeft)
                }
            }
        }
    }

    fun cancelAll() {
        stopAutoScroll()
        val active = draggingItem
        if (active is DashboardLibraryItem.Card && hiddenGridCardKey == active.cardId.key) {
            onRemoveCardPreview(active.cardId)
        }
        draggingItem = null
        settlingItem = null
        hiddenGridCardKey = null
        isHoveringDropZone = false
        lastSwappedTarget = null
    }

    private fun animateCancelBack(item: DashboardLibraryItem, releaseTopLeft: Offset) {
        settlingItem = item
        scope.launch {
            settlementTopLeft.snapTo(releaseTopLeft)
            settlementScale.snapTo(1.045f)
            settlementAlpha.snapTo(1f)
            val alphaJob = launch { settlementAlpha.animateTo(0f, tween(180)) }
            val scaleJob = launch { settlementScale.animateTo(0.92f, tween(180)) }
            settlementTopLeft.animateTo(
                targetValue = originTopLeftInRoot,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f)
            )
            alphaJob.join()
            scaleJob.join()
            if (settlingItem?.key == item.key) {
                settlingItem = null
            }
        }
    }

    private fun resolveInsertionIndex(cardId: DashboardCardId): Int {
        val visibleWithout = getVisibleCardsWithout(cardId)
        if (visibleWithout.isEmpty()) return 0

        val gridOrigin = getGridOriginInRoot()
        val centerX = floatingTopLeftInRoot.x + itemSize.width / 2f - gridOrigin.x
        val centerY = floatingTopLeftInRoot.y + itemSize.height / 2f - gridOrigin.y

        val visibleCardInfos = gridState.layoutInfo.visibleItemsInfo.filter {
            val key = it.key as? String
            key != null && key != LibraryHeaderItemKey && key != cardId.key
        }
        if (visibleCardInfos.isEmpty()) return 0

        // 优先命中当前手指所在的可见卡片位置
        val directHit = visibleCardInfos.firstOrNull { item ->
            centerX in item.offset.x.toFloat()..(item.offset.x + item.size.width).toFloat() &&
                centerY in item.offset.y.toFloat()..(item.offset.y + item.size.height).toFloat()
        }
        if (directHit != null) {
            val hitKey = directHit.key as? String
            val idx = visibleWithout.indexOfFirst { it.key == hitKey }
            if (idx >= 0) return idx
        }

        // 否则选取距离最近的可见卡片槽位
        val nearest = visibleCardInfos.minByOrNull { item ->
            val cx = item.offset.x + item.size.width / 2f
            val cy = item.offset.y + item.size.height / 2f
            hypot((cx - centerX).toDouble(), (cy - centerY).toDouble())
        } ?: return 0

        val nearestKey = nearest.key as? String
        val nearestIdx = visibleWithout.indexOfFirst { it.key == nearestKey }
        if (nearestIdx < 0) return 0
        // 若明显拖到最后一张可见卡片下方，则放在该卡之后，否则插在该卡位置
        return if (centerY > nearest.offset.y + nearest.size.height && nearestIdx == visibleWithout.lastIndex) {
            visibleWithout.size
        } else {
            nearestIdx
        }
    }

    private fun checkTargetSwap(activeKey: String) {
        val gridOrigin = getGridOriginInRoot()
        val centerX = floatingTopLeftInRoot.x + itemSize.width / 2f - gridOrigin.x
        val centerY = floatingTopLeftInRoot.y + itemSize.height / 2f - gridOrigin.y

        val now = SystemClock.uptimeMillis()
        val otherCards = gridState.layoutInfo.visibleItemsInfo.filter { item ->
            val targetKey = item.key as? String ?: return@filter false
            targetKey != activeKey && targetKey != LibraryHeaderItemKey
        }
        val directCandidate = otherCards.firstOrNull { item ->
            val insetX = item.size.width * 0.12f
            val insetY = item.size.height * 0.12f
            centerX in (item.offset.x + insetX)..(item.offset.x + item.size.width - insetX) &&
                centerY in (item.offset.y + insetY)..(item.offset.y + item.size.height - insetY)
        }
        val candidate = directCandidate ?: otherCards
            .maxByOrNull { it.offset.y + it.size.height }
            ?.takeIf { bottomItem -> centerY > bottomItem.offset.y + bottomItem.size.height * 0.65f }
            ?: return

        val targetKey = candidate.key as? String ?: return
        if (targetKey == lastSwappedTarget && now - lastSwapTimeMs < LibrarySwapCooldownMillis * 2) return
        if (now - lastSwapTimeMs < LibrarySwapCooldownMillis) return

        lastSwapTimeMs = now
        lastSwappedTarget = targetKey
        onMoveCard(activeKey, targetKey)
        onSwapHaptic()
    }

    private fun updateEdgeAutoScroll() {
        val layoutInfo = gridState.layoutInfo
        val gridOrigin = getGridOriginInRoot()
        val visualTop = floatingTopLeftInRoot.y - gridOrigin.y
        val visualBottom = visualTop + itemSize.height
        val viewportStart = layoutInfo.viewportStartOffset.toFloat()
        val viewportEnd = layoutInfo.viewportEndOffset.toFloat()
        val cancelTopInGrid = (getCancelZoneTopYInRoot() - gridOrigin.y).coerceIn(viewportStart, viewportEnd)
        val bottomInsetPx = (viewportEnd - cancelTopInGrid).coerceAtLeast(0f)
        val bottomTriggerY = viewportEnd - bottomInsetPx - edgeThresholdPx
        val topTriggerY = viewportStart + edgeThresholdPx

        val speed = when {
            visualTop < topTriggerY -> {
                val ratio = ((topTriggerY - visualTop) / edgeThresholdPx).coerceIn(0f, 1.5f)
                -(6f + 34f * ratio * ratio)
            }
            visualBottom > bottomTriggerY -> {
                val span = (edgeThresholdPx + bottomInsetPx).coerceAtLeast(edgeThresholdPx)
                val ratio = ((visualBottom - bottomTriggerY) / span).coerceIn(0f, 1.6f)
                6f + 40f * ratio * ratio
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
                while (isActive && draggingItem != null && abs(autoScrollSpeedPxPerFrame) >= 0.5f) {
                    val consumed = gridState.scrollBy(autoScrollSpeedPxPerFrame)
                    if (abs(consumed) > 0.1f) {
                        hiddenGridCardKey?.let { checkTargetSwap(it) }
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
 * 概览页自定义态底部液态玻璃悬浮组件库 BottomSheet：
 * - 基于升级后的 [PeekableFloatingBottomSheet]：折叠时直接缩入底部露出把手与标题栏，拉起时平滑展开为四边悬浮液态玻璃面板；
 * - 无已移除组件时自动隐藏；
 * - 内部以原尺寸展示组件（手机每行 1 个，平板自适应多列）；
 * - 点击组件追加到末尾 / 恢复顶部区；长按组件收起面板并一镜到底拖入目标位置。
 */
@Composable
internal fun DashboardComponentLibrarySheet(
    visible: Boolean,
    backdrop: Backdrop?,
    items: List<DashboardLibraryItem>,
    removedCount: Int,
    isTablet: Boolean,
    dashboardCardWidthDp: Dp,
    dragState: DashboardLibraryDragState,
    onTapItem: (DashboardLibraryItem) -> Unit,
    onPeekHeightPxChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    renderItem: @Composable (DashboardLibraryItem) -> Unit
) {
    val listState = rememberLazyListState()
    val tabletGridState = rememberLazyStaggeredGridState()
    val colors = MaterialTheme.colorScheme

    PeekableFloatingBottomSheet(
        visible = visible,
        peekContentHeight = LibrarySheetPeekContentHeight,
        modifier = modifier.zIndex(20f),
        backdrop = backdrop,
        sheetMaxWidth = if (isTablet) 760.dp else FloatingBottomSheetDefaults.SheetMaxWidth,
        forceCollapsed = dragState.isDragging,
        dragGestureEnabled = !dragState.isDragging,
        isContentAtTop = {
            if (isTablet) {
                tabletGridState.firstVisibleItemIndex == 0 && tabletGridState.firstVisibleItemScrollOffset == 0
            } else {
                listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
            }
        },
        onPeekReservePxChange = onPeekHeightPxChange,
        header = { isExpanded, toggle ->
            val chevronRotation by animateFloatAsState(
                targetValue = if (isExpanded) 180f else 0f,
                animationSpec = AppMotion.springSnappy,
                label = "libraryChevronRot"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = toggle)
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "组件库",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.primaryContainer)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$removedCount",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onPrimaryContainer
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = if (isExpanded) "点击追加 · 长按拖入" else "上拉或点击展开",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = if (isExpanded) "收起组件库" else "展开组件库",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = chevronRotation }
                )
            }
        }
    ) { expandFraction ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val contentHorizontalPadding = 16.dp
            val itemGap = 12.dp
            if (!isTablet) {
                LazyColumn(
                    state = listState,
                    userScrollEnabled = !dragState.isDragging && expandFraction > 0.2f,
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(
                        start = contentHorizontalPadding,
                        end = contentHorizontalPadding,
                        top = 4.dp,
                        bottom = 20.dp
                    )
                ) {
                    items(items = items, key = { it.key }) { item ->
                        val itemWidthModifier = when (item) {
                            is DashboardLibraryItem.Card -> Modifier.width(dashboardCardWidthDp)
                            is DashboardLibraryItem.Header -> Modifier.fillMaxWidth()
                        }
                        LibraryInteractiveItemWrapper(
                            item = item,
                            dragState = dragState,
                            onTap = { onTapItem(item) },
                            modifier = itemWidthModifier.animateItem(
                                placementSpec = spring(dampingRatio = 0.80f, stiffness = 380f)
                            )
                        ) {
                            renderItem(item)
                        }
                    }
                }
            } else {
                val availableGridWidth = (maxWidth - contentHorizontalPadding * 2).coerceAtLeast(dashboardCardWidthDp)
                val sheetColumns = ((availableGridWidth + itemGap) / (dashboardCardWidthDp + itemGap))
                    .toInt()
                    .coerceAtLeast(2)
                LazyVerticalStaggeredGrid(
                    state = tabletGridState,
                    columns = StaggeredGridCells.Fixed(sheetColumns),
                    userScrollEnabled = !dragState.isDragging && expandFraction > 0.2f,
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(itemGap),
                    verticalItemSpacing = 14.dp,
                    contentPadding = PaddingValues(
                        start = contentHorizontalPadding,
                        end = contentHorizontalPadding,
                        top = 4.dp,
                        bottom = 20.dp
                    )
                ) {
                    items(
                        items = items,
                        key = { it.key },
                        span = { item ->
                            when (item) {
                                is DashboardLibraryItem.Header -> StaggeredGridItemSpan.FullLine
                                is DashboardLibraryItem.Card -> StaggeredGridItemSpan.SingleLane
                            }
                        }
                    ) { item ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    placementSpec = spring(dampingRatio = 0.80f, stiffness = 380f)
                                ),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            val itemWidthModifier = when (item) {
                                is DashboardLibraryItem.Card -> Modifier.width(dashboardCardWidthDp)
                                is DashboardLibraryItem.Header -> Modifier.fillMaxWidth()
                            }
                            LibraryInteractiveItemWrapper(
                                item = item,
                                dragState = dragState,
                                onTap = { onTapItem(item) },
                                modifier = itemWidthModifier
                            ) {
                                renderItem(item)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 组件库内单项包装器：
 * - 短按抬起 → 追加到末尾（或恢复顶部区）；
 * - 长按达到阈值 → 直接启动一镜到底拖拽（使用根坐标系，面板收起时手势不断裂、位置不跳变）；
 * - 快速滑动 → 正常交由组件库列表滚动或折叠面板。
 */
@Composable
private fun LibraryInteractiveItemWrapper(
    item: DashboardLibraryItem,
    dragState: DashboardLibraryDragState,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val latestOnTap by rememberUpdatedState(onTap)
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val isBeingDraggedOrSettling = dragState.activeVisualItem?.key == item.key

    Box(
        modifier = modifier
            .onGloballyPositioned { coords = it }
            .graphicsLayer { alpha = if (isBeingDraggedOrSettling) 0f else 1f }
            .pointerInput(item.key, dragState) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pointerId = down.id
                    val startPos = down.position
                    var lastPos = down.position
                    var movedBeyondSlop = false
                    var released = false

                    withTimeoutOrNull(LibraryLongPressMillis) {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == pointerId }
                            if (change == null || !change.pressed) {
                                released = true
                                change?.consume()
                                break
                            }
                            lastPos = change.position
                            if ((change.position - startPos).getDistance() > touchSlop) {
                                movedBeyondSlop = true
                                break
                            }
                        }
                    }

                    if (movedBeyondSlop) return@awaitEachGesture
                    if (released) {
                        latestOnTap()
                        return@awaitEachGesture
                    }

                    val currentCoords = coords ?: return@awaitEachGesture
                    val itemPosInRoot = currentCoords.positionInRoot()
                    val fingerRoot = currentCoords.localToRoot(lastPos)
                    dragState.startDrag(
                        item = item,
                        itemTopLeftInRoot = itemPosInRoot,
                        size = currentCoords.size,
                        fingerPosInRoot = fingerRoot
                    )
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            change.consume()
                            val activeCoords = coords
                            val rootFinger = if (activeCoords != null && activeCoords.isAttached) {
                                activeCoords.localToRoot(change.position)
                            } else {
                                fingerRoot
                            }
                            dragState.onDragToRoot(rootFinger)
                        }
                    } finally {
                        dragState.endDrag()
                    }
                }
            }
    ) {
        content()
    }
}

/**
 * 一镜到底悬浮层：在拖拽与松手弹簧归位期间，将原尺寸组件渲染在最顶层并紧贴手指移动。
 */
@Composable
internal fun DashboardLibraryDragOverlay(
    dragState: DashboardLibraryDragState,
    rootOriginInRoot: Offset,
    renderItem: @Composable (DashboardLibraryItem) -> Unit
) {
    val activeItem = dragState.activeVisualItem ?: return
    val size = dragState.itemSize
    if (size.width <= 0 || size.height <= 0) return

    val density = LocalDensity.current
    val widthDp = with(density) { size.width.toDp() }
    val heightDp = with(density) { size.height.toDp() }

    val topLeftInRoot = if (dragState.isDragging) {
        dragState.floatingTopLeftInRoot
    } else {
        dragState.settlementTopLeft.value
    }
    val localTopLeft = topLeftInRoot - rootOriginInRoot

    val scale = if (dragState.isDragging) 1.045f else dragState.settlementScale.value
    val alpha = if (dragState.isDragging) 0.96f else dragState.settlementAlpha.value
    val shape = when (activeItem) {
        is DashboardLibraryItem.Card -> AppShapes.BentoCard
        is DashboardLibraryItem.Header -> RoundedCornerShape(24.dp)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(30f)
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(localTopLeft.x.roundToInt(), localTopLeft.y.roundToInt()) }
                .size(width = widthDp, height = heightDp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                }
                .shadow(18.dp, shape, clip = false)
                .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.72f), shape)
        ) {
            renderItem(activeItem)
        }
    }
}
