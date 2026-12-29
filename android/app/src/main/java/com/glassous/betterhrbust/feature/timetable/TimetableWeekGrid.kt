package com.glassous.betterhrbust.feature.timetable

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import com.glassous.betterhrbust.core.ui.theme.LocalRadiusScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.CourseColorPalette
import com.glassous.betterhrbust.core.util.TimetableOverrides
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** 时间列宽度：仅展示节次序号与起止时间，保持窄而清爽，把宽度让给课程块。 */
private val BaseTimeColumnWidth = 38.dp

/** 网格水平外边距（吸顶表头与下方网格容器共用，保证列线 1:1 严格对齐）。 */
private val GridHorizontalPadding = 8.dp

/** 课程块四周最小留白（对称每边 0.5dp），让课程卡片尽可能占满格子又不粘连。 */
private val BlockGap = 1.dp

/** 同一格重叠课程纵向堆叠间距。 */
private val StackedBlockGap = 2.dp

/** 课程块圆角半径（与紧凑间距匹配，避免角落大片留白）。 */
private val BlockCornerRadius = 10.dp

private val DateDayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d")
private val DateMonthDayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d")
private val MovedOutDashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)

/** 课程块内左右边距。 */
private val BlockHorizontalPadding = 4.dp

private val BaseHeaderHeight = 50.dp

/** 大节模式：有课行 / 空行高度（空行适度加高以方便双击快捷加课）。 */
private val CombineRowHeight = 98.dp
private val CombineEmptyRowHeight = 36.dp

/** 小节模式：行高为大节的一半，空行同样适度留出触控余量。 */
private val BaseRowHeight = 49.dp
private val BaseEmptyRowHeight = 18.dp

/**
 * 计算单门课程在当前节次模式下实际覆盖的行区间（1-based 闭区间）。
 * - 大节模式：常规课覆盖 `sectionIndex..sectionIndex`；自定义时间跨越多大节时按实际时间覆盖。
 * - 小节模式：单小节/多小节自定义课或小节调课按精确起止时间覆盖实际小节（如第 10 节仅占第 10 行）；
 *   常规大节课程覆盖 `baseRowRangeOf(sectionIndex)`（跨两行）。
 */
internal fun cellRowRange(cell: TimetableCell, mode: SectionMode): IntRange {
    val slots = slotsOf(mode)
    if (cell.customStartTime.isNotBlank() && cell.customEndTime.isNotBlank()) {
        val startMin = TimetableOverrides.parseTimeToMinutes(cell.customStartTime)
        val endMin = TimetableOverrides.parseTimeToMinutes(cell.customEndTime)
        if (startMin != null && endMin != null && endMin > startMin) {
            val overlapped = slots.filter { slot ->
                val s = TimetableOverrides.parseTimeToMinutes(slot.start) ?: return@filter false
                val e = TimetableOverrides.parseTimeToMinutes(slot.end) ?: return@filter false
                minOf(endMin, e) > maxOf(startMin, s)
            }
            if (overlapped.isNotEmpty()) {
                return overlapped.first().period..overlapped.last().period
            }
        }
    }
    return if (mode == SectionMode.COMBINE) {
        val period = cell.sectionIndex.coerceIn(1, CombineSlots.size)
        period..period
    } else {
        baseRowRangeOf(cell.sectionIndex)
    }
}

/**
 * 网格行布局：行高与累计顶部偏移（空行压缩），时间列与课程块共用同一套几何信息。
 */
@Immutable
internal class GridRows(
    val slots: List<TimeSlot>,
    val heights: List<Dp>,
    val tops: List<Dp>,
    val occupied: List<Boolean>,
    val totalHeight: Dp
)

/** 单个课程块在日列中的最终几何位置：渲染、点击区、长按命中与拖拽预览共用同一份坐标。 */
@Immutable
internal data class PlacedCourseBlock(
    val cell: TimetableCell,
    val rowRange: IntRange,
    val top: Dp,
    val height: Dp,
    val leftFraction: Float,
    val widthFraction: Float,
    val stacked: Boolean
)

internal fun computeGridRows(mode: SectionMode, occupiedPeriods: Set<Int>, scale: Float = 1f): GridRows {
    val slots = slotsOf(mode)
    val occupiedRows = slots.map { slot -> slot.period in occupiedPeriods }
    val heights = occupiedRows.map { occupied ->
        when {
            mode == SectionMode.COMBINE -> if (occupied) CombineRowHeight else CombineEmptyRowHeight
            occupied -> BaseRowHeight
            else -> BaseEmptyRowHeight
        } * scale
    }
    val tops = ArrayList<Dp>(heights.size)
    var cursor = 0.dp
    heights.forEach { height ->
        tops += cursor
        cursor += height
    }
    return GridRows(
        slots = slots,
        heights = heights,
        tops = tops,
        occupied = occupiedRows,
        totalHeight = cursor
    )
}

@Composable
private fun rememberGridRows(mode: SectionMode, cells: List<TimetableCell>): GridRows {
    val occupiedPeriods = remember(mode, cells) {
        HashSet<Int>().apply {
            cells.forEach { cell ->
                val range = cellRowRange(cell, mode)
                for (p in range) add(p)
            }
        }
    }
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    return remember(mode, occupiedPeriods, scale) { computeGridRows(mode, occupiedPeriods, scale) }
}

/** 课程块在日列中的纵向位置与高度（对称留白，尽可能占满对应行区间）。 */
internal fun blockBoundsForRange(range: IntRange, rows: GridRows): Pair<Dp, Dp> {
    val startIndex = (range.first - 1).coerceIn(0, rows.slots.lastIndex)
    val endIndex = (range.last - 1).coerceIn(startIndex, rows.slots.lastIndex)
    val rawTop = rows.tops[startIndex]
    val rawBottom = rows.tops[endIndex] + rows.heights[endIndex]
    val halfGap = BlockGap / 2
    val height = (rawBottom - rawTop - BlockGap).coerceAtLeast(1.dp)
    return (rawTop + halfGap) to height
}

/**
 * 计算单日内所有课程块的统一几何排布：
 * - 行区间完全相同的多门课（如单双周重叠）：保持整列宽并纵向等分堆叠，可读且均可独立点击/拖拽；
 * - 行区间部分交叠的课程（如小节模式下两节大课与单小节补课重叠）：横向并列分配车道，互不遮挡。
 */
internal fun layoutDayCourseBlocks(
    dayCells: List<TimetableCell>,
    rows: GridRows,
    mode: SectionMode
): List<PlacedCourseBlock> {
    if (dayCells.isEmpty()) return emptyList()
    data class RangeGroup(val range: IntRange, val cells: List<TimetableCell>)

    val groups = dayCells
        .groupBy { cellRowRange(it, mode) }
        .entries
        .sortedWith(compareBy<Map.Entry<IntRange, List<TimetableCell>>> { it.key.first }.thenBy { it.key.last })
        .map { RangeGroup(it.key, it.value) }

    // 对彼此存在部分时间交叠的区间分组分配横向车道
    val clusters = mutableListOf<MutableList<RangeGroup>>()
    var currentCluster: MutableList<RangeGroup>? = null
    var clusterEnd = -1
    for (group in groups) {
        if (currentCluster == null || group.range.first > clusterEnd) {
            currentCluster = mutableListOf(group)
            clusters.add(currentCluster)
            clusterEnd = group.range.last
        } else {
            currentCluster.add(group)
            if (group.range.last > clusterEnd) clusterEnd = group.range.last
        }
    }

    val placed = ArrayList<PlacedCourseBlock>(dayCells.size)
    for (cluster in clusters) {
        val laneEnds = mutableListOf<Int>()
        val groupLanes = ArrayList<Int>(cluster.size)
        for (group in cluster) {
            val laneIdx = laneEnds.indexOfFirst { it < group.range.first }
            if (laneIdx >= 0) {
                laneEnds[laneIdx] = group.range.last
                groupLanes.add(laneIdx)
            } else {
                laneEnds.add(group.range.last)
                groupLanes.add(laneEnds.lastIndex)
            }
        }
        val laneCount = laneEnds.size.coerceAtLeast(1)
        val laneWidth = 1f / laneCount

        cluster.forEachIndexed { idx, group ->
            val lane = groupLanes[idx]
            val (groupTop, groupHeight) = blockBoundsForRange(group.range, rows)
            val count = group.cells.size.coerceAtLeast(1)
            val stacked = count > 1
            val totalSpacing = if (stacked) StackedBlockGap * (count - 1) else 0.dp
            val itemHeight = ((groupHeight - totalSpacing) / count).coerceAtLeast(12.dp)
            group.cells.forEachIndexed { itemIdx, cell ->
                val itemTop = groupTop + (itemHeight + if (stacked) StackedBlockGap else 0.dp) * itemIdx
                placed.add(
                    PlacedCourseBlock(
                        cell = cell,
                        rowRange = group.range,
                        top = itemTop,
                        height = itemHeight,
                        leftFraction = lane * laneWidth,
                        widthFraction = laneWidth,
                        stacked = stacked || laneCount > 1
                    )
                )
            }
        }
    }
    return placed
}

/**
 * 判断当前渲染的周视图是否应该高亮「今天」。
 *
 * 除调用方传入的 [highlightToday]（非自动顺延下周且处于当前教学周）外，
 * 当周起始日 [weekStart] 已知时还会核对对应星期格的真实日期是否确实等于 [today]，
 * 防止跨零点或周次缓存偏差导致下周对应的星期 n 误高亮。
 */
internal fun shouldHighlightTodayInWeek(
    highlightToday: Boolean,
    weekStart: LocalDate?,
    today: LocalDate
): Boolean {
    if (!highlightToday) return false
    if (weekStart == null) return true
    return weekStart.plusDays((today.dayOfWeek.value - 1).toLong()) == today
}

/**
 * 课表周视图网格：吸顶星期表头 + 可纵向滚动的无边框 M3E 色调课表容器 + 底部扩展区（未排课列表）。
 *
 * - 支持智能隐藏无课周末（5 列或 7 列自适应铺满屏宽）；
 * - 支持当前时间轴节次高亮与「今天」列实时时间进度线；
 * - 完整保留双击空白格快捷加课、调课点击/长按拖拽、共享元素详情展开与已调出虚线块。
 */
@Composable
internal fun TimetableGrid(
    availableWidth: Dp,
    days: List<Int>,
    cells: List<TimetableCell>,
    selectedWeek: Int,
    sourceWeekForDrag: Int = selectedWeek,
    maxTeachingWeek: Int = MaxTeachingWeek,
    weekStart: LocalDate?,
    today: LocalDate = LocalDate.now(),
    highlightToday: Boolean,
    nowMinutes: Int,
    sectionMode: SectionMode,
    isDark: Boolean,
    dense: Boolean,
    onCourseClick: (TimetableCell) -> Unit,
    selectedCourse: TimetableCell? = null,
    onCourseLongPress: (TimetableCell) -> Unit = {},
    onEnterRescheduleFromDrag: (TimetableCell) -> Unit = {},
    onDragStateChange: (Boolean) -> Unit = {},
    onDragEdgeWeekStep: (Int) -> Unit = {},
    onDragCancelClear: () -> Unit = {},
    rescheduleMode: Boolean = false,
    rescheduleSource: TimetableCell? = null,
    isValidRescheduleTarget: (Int, Int) -> Boolean = { _, _ -> false },
    isValidDragTarget: ((TimetableCell, Int, Int) -> Boolean)? = null,
    onQuickAdd: (day: Int, period: Int) -> Unit = { _, _ -> },
    onRescheduleCellTap: (day: Int, period: Int) -> Unit = { _, _ -> },
    onRescheduleDragDrop: (source: TimetableCell, targetDay: Int, targetPeriod: Int) -> Unit = { _, _, _ -> },
    onMovedOutClick: (TimetableCell) -> Unit = {},
    footerContent: @Composable () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val rows = rememberGridRows(mode = sectionMode, cells = cells)
    // 星期 → 该日全部已排布课程块（渲染、点击区、拖拽命中与预览完全复用同一份几何）
    val placedBlocksByDay = remember(cells, rows, sectionMode) {
        cells.groupBy { it.day }.mapValues { (_, dayCells) ->
            layoutDayCourseBlocks(dayCells, rows, sectionMode)
        }
    }
    val occupiedPeriodsByDay = remember(placedBlocksByDay) {
        placedBlocksByDay.mapValues { (_, blocks) ->
            HashSet<Int>().apply { blocks.forEach { b -> for (p in b.rowRange) add(p) } }
        }
    }
    val todayDay = remember(today) { today.dayOfWeek.value }
    val effectiveHighlightToday = remember(highlightToday, weekStart, today) {
        shouldHighlightTodayInWeek(highlightToday, weekStart, today)
    }
    val density = LocalDensity.current
    val corner = BlockCornerRadius * LocalRadiusScale.current
    val textScale = density.fontScale.coerceAtLeast(1f)
    val timeColumnWidth = BaseTimeColumnWidth * textScale
    val headerHeight = BaseHeaderHeight * textScale
    val haptic = LocalHapticFeedback.current

    val currentSlotHighlight = remember(effectiveHighlightToday, nowMinutes, sectionMode) {
        if (effectiveHighlightToday) resolveCurrentSlotHighlight(nowMinutes, sectionMode) else null
    }
    val currentOngoingCombineSection = remember(effectiveHighlightToday, nowMinutes) {
        if (!effectiveHighlightToday) null
        else resolveCurrentSlotHighlight(nowMinutes, SectionMode.COMBINE)
            ?.takeIf { it.status == CourseTimeStatus.ONGOING }
            ?.period
    }

    var draggedCell by remember { mutableStateOf<TimetableCell?>(null) }
    var dragFingerInGrid by remember { mutableStateOf<Offset?>(null) }
    var dragGrabOffset by remember { mutableStateOf(Offset.Zero) }
    var dragBlockWidth by remember { mutableStateOf(60.dp) }
    var dragBlockHeight by remember { mutableStateOf(80.dp) }
    var dragHoverTarget by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var armedQuickAddCell by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    val isDragging = draggedCell != null
    LaunchedEffect(isDragging) {
        onDragStateChange(isDragging)
    }

    LaunchedEffect(armedQuickAddCell, rescheduleMode) {
        if (rescheduleMode) {
            armedQuickAddCell = null
        } else if (armedQuickAddCell != null) {
            kotlinx.coroutines.delay(3000L)
            armedQuickAddCell = null
        }
    }

    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
    val todayAccent = MaterialTheme.colorScheme.primary
    val todayTint = todayAccent.copy(alpha = if (isDark) 0.08f else 0.045f)
    val primaryContainerColor = MaterialTheme.colorScheme.primaryContainer
    val errorContainerColor = MaterialTheme.colorScheme.errorContainer
    val primaryColor = MaterialTheme.colorScheme.primary
    val errorColor = MaterialTheme.colorScheme.error

    val innerWidth = (availableWidth - GridHorizontalPadding * 2).coerceAtLeast(120.dp)
    val dayColumnWidth = (innerWidth - timeColumnWidth) / days.size.coerceAtLeast(1)
    val dayWidthPx = with(density) { dayColumnWidth.toPx() }
    val rowBoundsPx = remember(rows, density) {
        with(density) {
            rows.slots.indices.map { i ->
                val top = rows.tops[i].toPx()
                top to (top + rows.heights[i].toPx())
            }
        }
    }

    val latestDays by rememberUpdatedState(days)
    val latestPlacedByDay by rememberUpdatedState(placedBlocksByDay)
    val latestOccupiedByDay by rememberUpdatedState(occupiedPeriodsByDay)
    val latestRows by rememberUpdatedState(rows)
    val latestRowBoundsPx by rememberUpdatedState(rowBoundsPx)
    val latestSectionMode by rememberUpdatedState(sectionMode)
    val latestSelectedWeek by rememberUpdatedState(selectedWeek)
    val latestSourceWeekForDrag by rememberUpdatedState(sourceWeekForDrag)
    val latestRescheduleMode by rememberUpdatedState(rescheduleMode)
    val latestRescheduleSource by rememberUpdatedState(rescheduleSource)
    val latestDayWidthPx by rememberUpdatedState(dayWidthPx)
    val latestDayColumnWidth by rememberUpdatedState(dayColumnWidth)
    val latestIsValidDragTarget by rememberUpdatedState(isValidDragTarget)
    val latestOnCourseLongPress by rememberUpdatedState(onCourseLongPress)
    val latestOnEnterRescheduleFromDrag by rememberUpdatedState(onEnterRescheduleFromDrag)
    val latestOnRescheduleDragDrop by rememberUpdatedState(onRescheduleDragDrop)
    val latestOnDragCancelClear by rememberUpdatedState(onDragCancelClear)
    val latestOnRescheduleCellTap by rememberUpdatedState(onRescheduleCellTap)
    val latestOnQuickAdd by rememberUpdatedState(onQuickAdd)

    fun checkDragValid(src: TimetableCell, targetDay: Int, targetPeriod: Int): Boolean {
        val customCheck = latestIsValidDragTarget
        if (customCheck != null) return customCheck(src, targetDay, targetPeriod)
        val match = TimetableOverrides.buildRescheduleSourceMatch(src)
        return TimetableOverrides.isDifferentRescheduleTarget(
            match,
            targetDay,
            targetPeriod,
            latestSectionMode,
            sourceWeek = latestSourceWeekForDrag,
            targetWeek = latestSelectedWeek
        )
    }

    fun hitTestTarget(posInGrid: Offset): Pair<Int, Int>? {
        val wPx = latestDayWidthPx
        val curDays = latestDays
        val bounds = latestRowBoundsPx
        val curRows = latestRows
        if (posInGrid.x < 0f || posInGrid.y < 0f || wPx <= 0f || curDays.isEmpty() || bounds.isEmpty()) return null
        val colIdx = (posInGrid.x / wPx).toInt().coerceIn(0, curDays.lastIndex)
        val totalH = bounds.last().second
        if (posInGrid.y > totalH) return null
        val rowIdx = bounds.indexOfFirst { (top, bottom) -> posInGrid.y >= top && posInGrid.y < bottom }
            .takeIf { it >= 0 }
            ?: if (posInGrid.y <= totalH) bounds.lastIndex else -1
        if (rowIdx < 0) return null
        return curDays[colIdx] to curRows.slots[rowIdx].period
    }

    val edgeZonePx = with(density) { 28.dp.toPx() }
    val totalGridWidthPx = dayWidthPx * days.size
    val dragEdgeDir = if (draggedCell != null && dragFingerInGrid != null && totalGridWidthPx > 0f) {
        val fx = dragFingerInGrid!!.x
        when {
            fx <= edgeZonePx && selectedWeek > 1 -> -1
            fx >= totalGridWidthPx - edgeZonePx && selectedWeek < maxTeachingWeek -> 1
            else -> 0
        }
    } else 0

    LaunchedEffect(dragEdgeDir, draggedCell) {
        if (dragEdgeDir != 0 && draggedCell != null) {
            kotlinx.coroutines.delay(520L)
            while (true) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onDragEdgeWeekStep(dragEdgeDir)
                kotlinx.coroutines.delay(650L)
            }
        }
    }

    data class HitCourseBlock(
        val cell: TimetableCell,
        val topLeft: Offset,
        val width: Dp,
        val height: Dp
    )

    fun hitTestCourseBlock(posInGrid: Offset): HitCourseBlock? {
        val wPx = latestDayWidthPx
        if (posInGrid.x < 0f || posInGrid.y < 0f || wPx <= 0f) return null
        val colIdx = (posInGrid.x / wPx).toInt()
        val day = latestDays.getOrNull(colIdx) ?: return null
        val blocks = latestPlacedByDay[day].orEmpty()
        val gapPx = with(density) { BlockGap.toPx() }
        val halfGapPx = gapPx / 2f
        val colLeftPx = colIdx * wPx

        // 逆序命中与绘制层级一致（后绘制的在上层）
        for (block in blocks.asReversed()) {
            val leftPx = colLeftPx + block.leftFraction * wPx + halfGapPx
            val widthPx = (block.widthFraction * wPx - gapPx).coerceAtLeast(1f)
            val topPx = with(density) { block.top.toPx() }
            val heightPx = with(density) { block.height.toPx() }
            if (posInGrid.x in leftPx..(leftPx + widthPx) && posInGrid.y in topPx..(topPx + heightPx)) {
                val widthDp = (latestDayColumnWidth * block.widthFraction - BlockGap).coerceAtLeast(1.dp)
                return HitCourseBlock(
                    cell = block.cell,
                    topLeft = Offset(leftPx, topPx),
                    width = widthDp,
                    height = block.height
                )
            }
        }
        return null
    }

    val pageBackground = MaterialTheme.colorScheme.background
    val headerFeatherBrush = remember(pageBackground) {
        Brush.verticalGradient(
            0.00f to pageBackground,
            0.45f to pageBackground.copy(alpha = 0.72f),
            1.00f to pageBackground.copy(alpha = 0f)
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
            // 可纵向滚动的课表网格体 + 底部未排课区（从吸顶日期区下方穿过并羽化衔接）
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = headerHeight + 10.dp, bottom = LocalBottomContentInset.current + 18.dp)
            ) {
                // 无边框 M3E 色调容器
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = GridHorizontalPadding)
                        .clip(AppShapes.BentoCard)
                        .background(defaultTonalCardColor())
                        .padding(vertical = 4.dp)
                ) {
                    Row {
                        // 时间列：节次序号 + 起止时间，高亮当前/下一节次
                        Column(
                            modifier = Modifier
                                .width(timeColumnWidth)
                                .drawBehind {
                                    drawLine(
                                        color = dividerColor,
                                        start = Offset(size.width, 0f),
                                        end = Offset(size.width, size.height),
                                        strokeWidth = 0.75.dp.toPx()
                                    )
                                }
                        ) {
                            rows.slots.forEachIndexed { index, slot ->
                                val occupied = rows.occupied[index]
                                val isHighlightedSlot = currentSlotHighlight?.period == slot.period
                                val isOngoingSlot = isHighlightedSlot && currentSlotHighlight.status == CourseTimeStatus.ONGOING
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(rows.heights[index]),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(1.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .then(
                                                    if (isHighlightedSlot) {
                                                        Modifier
                                                            .clip(AppShapes.Pill)
                                                            .background(
                                                                if (isOngoingSlot) MaterialTheme.colorScheme.primary
                                                                else MaterialTheme.colorScheme.primaryContainer
                                                            )
                                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                                    } else Modifier
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "${slot.period}",
                                                style = if (occupied) {
                                                    MaterialTheme.typography.titleSmall
                                                } else {
                                                    MaterialTheme.typography.labelSmall
                                                },
                                                fontWeight = FontWeight.Bold,
                                                color = when {
                                                    isOngoingSlot -> MaterialTheme.colorScheme.onPrimary
                                                    isHighlightedSlot -> MaterialTheme.colorScheme.onPrimaryContainer
                                                    occupied -> MaterialTheme.colorScheme.onSurface
                                                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                                },
                                                lineHeight = if (occupied) 16.sp else 12.sp
                                            )
                                        }
                                        if (occupied) {
                                            Text(
                                                text = slot.start,
                                                fontSize = 9.sp,
                                                lineHeight = 11.sp,
                                                color = if (isHighlightedSlot) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                                                }
                                            )
                                            Text(
                                                text = slot.end,
                                                fontSize = 9.sp,
                                                lineHeight = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 日列区：细网格线 + 今天列淡色底 + 实时时间进度线 + 统一空白格点击 + 长按直接跟手拖拽
                        Box(
                            modifier = Modifier
                                .pointerInput(Unit) {
                                    detectTapGestures { tapOffset ->
                                        // 课程块自身已处理点击；这里仅响应空白格点击（零子组件开销）
                                        if (hitTestCourseBlock(tapOffset) != null) return@detectTapGestures
                                        val target = hitTestTarget(tapOffset) ?: return@detectTapGestures
                                        val (day, period) = target
                                        val isTapTargetActive = latestRescheduleMode && latestRescheduleSource != null
                                        if (isTapTargetActive) {
                                            latestOnRescheduleCellTap(day, period)
                                        } else if (!latestRescheduleMode) {
                                            val slotHasCourses = period in latestOccupiedByDay[day].orEmpty()
                                            if (slotHasCourses) return@detectTapGestures
                                            if (armedQuickAddCell == target) {
                                                armedQuickAddCell = null
                                                latestOnQuickAdd(day, period)
                                            } else {
                                                armedQuickAddCell = target
                                            }
                                        }
                                    }
                                }
                                .pointerInput(Unit) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { startOffset ->
                                            val hit = hitTestCourseBlock(startOffset) ?: return@detectDragGesturesAfterLongPress
                                            val cell = hit.cell
                                            if (cell.isMovedOut) return@detectDragGesturesAfterLongPress
                                            val activeThisWeek = AcademicParsers.isCourseActiveInWeek(cell.weeks, latestSelectedWeek)
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (!activeThisWeek) {
                                                if (!latestRescheduleMode) {
                                                    latestOnCourseLongPress(cell)
                                                }
                                                return@detectDragGesturesAfterLongPress
                                            }
                                            latestOnEnterRescheduleFromDrag(cell)
                                            draggedCell = cell
                                            dragGrabOffset = startOffset - hit.topLeft
                                            dragBlockWidth = hit.width
                                            dragBlockHeight = hit.height
                                            dragFingerInGrid = startOffset
                                            dragHoverTarget = hitTestTarget(startOffset)
                                        },
                                        onDrag = { change, dragAmount ->
                                            if (draggedCell == null) return@detectDragGesturesAfterLongPress
                                            change.consume()
                                            val nextFinger = (dragFingerInGrid ?: return@detectDragGesturesAfterLongPress) + dragAmount
                                            dragFingerInGrid = nextFinger
                                            dragHoverTarget = hitTestTarget(nextFinger)
                                        },
                                        onDragEnd = {
                                            val src = draggedCell ?: return@detectDragGesturesAfterLongPress
                                            val target = dragHoverTarget
                                            draggedCell = null
                                            dragFingerInGrid = null
                                            dragHoverTarget = null
                                            if (target != null) {
                                                val valid = checkDragValid(src, target.first, target.second)
                                                if (valid) {
                                                    latestOnRescheduleDragDrop(src, target.first, target.second)
                                                } else {
                                                    latestOnDragCancelClear()
                                                }
                                            } else {
                                                latestOnDragCancelClear()
                                            }
                                        },
                                        onDragCancel = {
                                            draggedCell = null
                                            dragFingerInGrid = null
                                            dragHoverTarget = null
                                            latestOnDragCancelClear()
                                        }
                                    )
                                }
                                .drawBehind {
                                    val dayWidth = dayColumnWidth.toPx()
                                    val todayIndex = days.indexOf(todayDay)
                                    if (effectiveHighlightToday && todayIndex >= 0) {
                                        drawRect(
                                            color = todayTint,
                                            topLeft = Offset(dayWidth * todayIndex, 0f),
                                            size = Size(dayWidth, size.height)
                                        )
                                    }
                                    val stroke = 0.75.dp.toPx()
                                    rows.tops.drop(1).forEach { top ->
                                        val y = top.toPx()
                                        drawLine(
                                            color = dividerColor,
                                            start = Offset(0f, y),
                                            end = Offset(size.width, y),
                                            strokeWidth = stroke
                                        )
                                    }
                                    for (column in 1 until days.size) {
                                        val x = dayWidth * column
                                        drawLine(
                                            color = dividerColor,
                                            start = Offset(x, 0f),
                                            end = Offset(x, size.height),
                                            strokeWidth = stroke
                                        )
                                    }
                                    // 实时时间线（仅在当前周且今天可见且处于上课时段时绘制）
                                    if (effectiveHighlightToday && todayIndex >= 0 && currentSlotHighlight != null) {
                                        val rowIdx = rows.slots.indexOfFirst { it.period == currentSlotHighlight.period }
                                        if (rowIdx >= 0) {
                                            val frac = currentSlotHighlight.progressInSlot ?: 0f
                                            val lineY = rows.tops[rowIdx].toPx() + rows.heights[rowIdx].toPx() * frac
                                            val startX = dayWidth * todayIndex
                                            drawLine(
                                                color = todayAccent.copy(alpha = 0.85f),
                                                start = Offset(startX + 4.dp.toPx(), lineY),
                                                end = Offset(startX + dayWidth - 2.dp.toPx(), lineY),
                                                strokeWidth = 2.dp.toPx()
                                            )
                                            drawCircle(
                                                color = todayAccent,
                                                radius = 3.5.dp.toPx(),
                                                center = Offset(startX + 4.dp.toPx(), lineY)
                                            )
                                        }
                                    }
                                    // 空白槽位高亮：仅在调课/拖拽/双击加课激活时直接 Canvas 绘制，常规滑动零节点开销
                                    val halfGapPx = (BlockGap / 2).toPx()
                                    val cornerPx = corner.toPx()
                                    val cornerRadius = CornerRadius(cornerPx, cornerPx)
                                    val isTapTargetActive = rescheduleMode && rescheduleSource != null
                                    if (isTapTargetActive) {
                                        val fillColor = primaryContainerColor.copy(alpha = 0.22f)
                                        val borderColor = primaryColor.copy(alpha = 0.4f)
                                        val borderStroke = Stroke(width = 1.dp.toPx())
                                        days.forEachIndexed { colIdx, day ->
                                            val dayOccupied = occupiedPeriodsByDay[day].orEmpty()
                                            val colLeft = dayWidth * colIdx
                                            rows.slots.forEachIndexed { rowIdx, slot ->
                                                if (slot.period !in dayOccupied && isValidRescheduleTarget(day, slot.period)) {
                                                    val topPx = rows.tops[rowIdx].toPx() + halfGapPx
                                                    val heightPx = (rows.heights[rowIdx].toPx() - halfGapPx * 2).coerceAtLeast(1f)
                                                    val rectTopLeft = Offset(colLeft + halfGapPx, topPx)
                                                    val rectSize = Size((dayWidth - halfGapPx * 2).coerceAtLeast(1f), heightPx)
                                                    drawRoundRect(
                                                        color = fillColor,
                                                        topLeft = rectTopLeft,
                                                        size = rectSize,
                                                        cornerRadius = cornerRadius
                                                    )
                                                    drawRoundRect(
                                                        color = borderColor,
                                                        topLeft = rectTopLeft,
                                                        size = rectSize,
                                                        cornerRadius = cornerRadius,
                                                        style = borderStroke
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    val hover = dragHoverTarget
                                    if (hover != null && draggedCell != null) {
                                        val colIdx = days.indexOf(hover.first)
                                        val rowIdx = rows.slots.indexOfFirst { it.period == hover.second }
                                        if (colIdx >= 0 && rowIdx >= 0) {
                                            val valid = checkDragValid(draggedCell!!, hover.first, hover.second)
                                            val rectTopLeft = Offset(
                                                dayWidth * colIdx + halfGapPx,
                                                rows.tops[rowIdx].toPx() + halfGapPx
                                            )
                                            val rectSize = Size(
                                                (dayWidth - halfGapPx * 2).coerceAtLeast(1f),
                                                (rows.heights[rowIdx].toPx() - halfGapPx * 2).coerceAtLeast(1f)
                                            )
                                            drawRoundRect(
                                                color = if (valid) primaryContainerColor.copy(alpha = 0.65f)
                                                else errorContainerColor.copy(alpha = 0.55f),
                                                topLeft = rectTopLeft,
                                                size = rectSize,
                                                cornerRadius = cornerRadius
                                            )
                                            drawRoundRect(
                                                color = if (valid) primaryColor else errorColor,
                                                topLeft = rectTopLeft,
                                                size = rectSize,
                                                cornerRadius = cornerRadius,
                                                style = Stroke(width = 1.5.dp.toPx())
                                            )
                                        }
                                    } else if (!rescheduleMode && armedQuickAddCell != null) {
                                        val armed = armedQuickAddCell!!
                                        val colIdx = days.indexOf(armed.first)
                                        val rowIdx = rows.slots.indexOfFirst { it.period == armed.second }
                                        if (colIdx >= 0 && rowIdx >= 0 && armed.second !in occupiedPeriodsByDay[armed.first].orEmpty()) {
                                            val rectTopLeft = Offset(
                                                dayWidth * colIdx + halfGapPx,
                                                rows.tops[rowIdx].toPx() + halfGapPx
                                            )
                                            val rectSize = Size(
                                                (dayWidth - halfGapPx * 2).coerceAtLeast(1f),
                                                (rows.heights[rowIdx].toPx() - halfGapPx * 2).coerceAtLeast(1f)
                                            )
                                            drawRoundRect(
                                                color = primaryContainerColor.copy(alpha = 0.32f),
                                                topLeft = rectTopLeft,
                                                size = rectSize,
                                                cornerRadius = cornerRadius
                                            )
                                            drawRoundRect(
                                                color = primaryColor.copy(alpha = 0.55f),
                                                topLeft = rectTopLeft,
                                                size = rectSize,
                                                cornerRadius = cornerRadius,
                                                style = Stroke(width = 1.dp.toPx())
                                            )
                                        }
                                    }
                                }
                        ) {
                            Row {
                                days.forEach { day ->
                                    Box(
                                        modifier = Modifier
                                            .width(dayColumnWidth)
                                            .height(rows.totalHeight)
                                    ) {
                                        // 统一几何排布的课程卡片：与点击区、长按命中和拖拽预览严格 1:1 一致
                                        placedBlocksByDay[day].orEmpty().forEach { block ->
                                            val cell = block.cell
                                            val isSourceSelected = rescheduleMode && rescheduleSource?.id == cell.id && rescheduleSource.courseName == cell.courseName
                                            val isBeingDragged = draggedCell?.id == cell.id && draggedCell?.courseName == cell.courseName
                                            val activeThisWeek = !cell.isCancelled && AcademicParsers.isCourseActiveInWeek(cell.weeks, selectedWeek)
                                            val isOngoing = effectiveHighlightToday &&
                                                day == todayDay &&
                                                activeThisWeek &&
                                                !cell.isMovedOut &&
                                                currentOngoingCombineSection == cell.sectionIndex
                                            val blockLeft = dayColumnWidth * block.leftFraction + BlockGap / 2
                                            val blockWidth = (dayColumnWidth * block.widthFraction - BlockGap).coerceAtLeast(1.dp)

                                            val compactHeight = block.height / textScale
                                            CourseBlock(
                                                cell = cell,
                                                active = activeThisWeek,
                                                isDark = isDark,
                                                dense = dense || blockWidth < 80.dp,
                                                isOngoing = isOngoing,
                                                nameMaxLines = when {
                                                    compactHeight < 60.dp -> 1
                                                    block.stacked -> 2
                                                    dense -> 3
                                                    else -> 2
                                                },
                                                showTeacher = !block.stacked && compactHeight >= 82.dp,
                                                short = compactHeight < 68.dp,
                                                rescheduleMode = rescheduleMode,
                                                selected = isSourceSelected || (availableWidth >= 620.dp && selectedCourse == cell),
                                                isBeingDragged = isBeingDragged,
                                                onClick = {
                                                    if (cell.isMovedOut) {
                                                        if (rescheduleMode && rescheduleSource != null) {
                                                            onRescheduleCellTap(day, block.rowRange.first)
                                                        } else {
                                                            onMovedOutClick(cell)
                                                        }
                                                    } else {
                                                        onCourseClick(cell)
                                                    }
                                                },
                                                modifier = Modifier
                                                    .offset(x = blockLeft, y = block.top)
                                                    .width(blockWidth)
                                                    .height(block.height)
                                            )
                                        }
                                    }
                                }
                            }

                            // 仅在拖拽悬停或空白格加课武装时渲染单个轻量前景提示（避免每页常驻 35-84 个空槽节点）
                            val activeHover = dragHoverTarget
                            val activeDragged = draggedCell
                            if (activeHover != null && activeDragged != null) {
                                val colIdx = days.indexOf(activeHover.first)
                                val rowIdx = rows.slots.indexOfFirst { it.period == activeHover.second }
                                if (colIdx >= 0 && rowIdx >= 0) {
                                    val valid = checkDragValid(activeDragged, activeHover.first, activeHover.second)
                                    Box(
                                        modifier = Modifier
                                            .offset(x = dayColumnWidth * colIdx, y = rows.tops[rowIdx])
                                            .width(dayColumnWidth)
                                            .height(rows.heights[rowIdx]),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (valid) "调至此处" else "原位置",
                                            fontSize = if (dense) 9.sp else 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            color = if (valid) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                            } else if (!rescheduleMode && armedQuickAddCell != null) {
                                val armed = armedQuickAddCell!!
                                val colIdx = days.indexOf(armed.first)
                                val rowIdx = rows.slots.indexOfFirst { it.period == armed.second }
                                if (colIdx >= 0 && rowIdx >= 0 && armed.second !in occupiedPeriodsByDay[armed.first].orEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .offset(x = dayColumnWidth * colIdx, y = rows.tops[rowIdx])
                                            .width(dayColumnWidth)
                                            .height(rows.heights[rowIdx]),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = "点击添加实验或课程",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            // 拖拽到左右边缘时的跨周翻页提示条
                            if (dragEdgeDir != 0) {
                                val targetWeekHint = (selectedWeek + dragEdgeDir).coerceIn(1, maxTeachingWeek)
                                Box(
                                    modifier = Modifier
                                        .zIndex(15f)
                                        .align(if (dragEdgeDir < 0) Alignment.CenterStart else Alignment.CenterEnd)
                                        .fillMaxHeight()
                                        .width(28.dp)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (dragEdgeDir < 0) "‹\n第\n$targetWeekHint\n周" else "›\n第\n$targetWeekHint\n周",
                                        fontSize = 10.sp,
                                        lineHeight = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            // 拖拽调课时的随指悬浮预览卡
                            val floatingCell = draggedCell
                            val finger = dragFingerInGrid
                            if (floatingCell != null && finger != null) {
                                val previewPos = finger - dragGrabOffset
                                val key = CourseColorPalette.keyOf(
                                    floatingCell.courseName,
                                    floatingCell.courseSeq,
                                    floatingCell.courseId,
                                    floatingCell.id
                                )
                                val colors = CourseColorPalette.cardColors(key = key, dark = isDark, muted = false)
                                val shape = RoundedCornerShape(corner)
                                Column(
                                    modifier = Modifier
                                        .zIndex(20f)
                                        .offset { IntOffset(previewPos.x.roundToInt(), previewPos.y.roundToInt()) }
                                        .width(dragBlockWidth)
                                        .height(dragBlockHeight)
                                        .graphicsLayer {
                                            scaleX = 1.05f
                                            scaleY = 1.05f
                                            alpha = 0.94f
                                        }
                                        .shadow(14.dp, shape)
                                        .clip(shape)
                                        .background(colors.container)
                                        .border(2.dp, MaterialTheme.colorScheme.primary, shape)
                                        .padding(horizontal = if (dense) BlockHorizontalPadding else 10.dp, vertical = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = floatingCell.courseName,
                                        fontSize = if (dense) 10.sp else 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.content,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = floatingCell.location.ifEmpty { "待定" },
                                        fontSize = if (dense) 9.sp else 11.sp,
                                        color = colors.content.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                footerContent()
            }

            // 吸顶星期表头 + 底部羽化过渡带：向下滚动时表格从日期区下方平滑渐隐融入
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(pageBackground)
                        .padding(horizontal = GridHorizontalPadding)
                        .heightIn(min = headerHeight),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(timeColumnWidth)
                            .heightIn(min = headerHeight),
                        contentAlignment = Alignment.Center
                    ) {
                        if (weekStart != null) {
                            Text(
                                text = "${weekStart.monthValue}月",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    days.forEach { day ->
                        val isToday = effectiveHighlightToday && day == todayDay
                        val cellDate = weekStart?.plusDays((day - 1).toLong())
                        val dateText = when {
                            cellDate == null -> "—"
                            cellDate.dayOfMonth == 1 && dayColumnWidth >= 34.dp * textScale -> cellDate.format(DateMonthDayFormatter)
                            else -> cellDate.format(DateDayFormatter)
                        }
                        Box(
                            modifier = Modifier
                                .width(dayColumnWidth)
                                .heightIn(min = headerHeight)
                                .padding(horizontal = 2.dp, vertical = 4.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(
                                    if (isToday) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = if (dayColumnWidth < 30.dp * textScale) DayNames[day - 1].takeLast(1) else DayNames[day - 1],
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isToday) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = dateText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isToday) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .background(headerFeatherBrush)
                )
            }
        }
}

/**
 * 课程块：无硬边框 M3E 色调卡片 + 课程名 / 地点 / 教师。
 * 正在进行的课程右上角显示主色实时圆点；非当前教学周课程柔和弱化。
 */
@Composable
private fun CourseBlock(
    cell: TimetableCell,
    active: Boolean,
    isDark: Boolean,
    dense: Boolean,
    isOngoing: Boolean,
    nameMaxLines: Int,
    showTeacher: Boolean,
    short: Boolean,
    rescheduleMode: Boolean,
    selected: Boolean,
    isBeingDragged: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val corner = BlockCornerRadius * LocalRadiusScale.current
    val blockShape = RoundedCornerShape(corner)
    if (cell.isMovedOut) {
        val outlineColor = MaterialTheme.colorScheme.outlineVariant
        Column(
            modifier = modifier
                .clip(blockShape)
                .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.45f))
                .drawBehind {
                    drawRoundRect(
                        color = outlineColor,
                        cornerRadius = CornerRadius(corner.toPx(), corner.toPx()),
                        style = Stroke(
                            width = 1.dp.toPx(),
                            pathEffect = MovedOutDashEffect
                        )
                    )
                }
                .clickable(onClick = onClick)
                .padding(horizontal = if (dense) BlockHorizontalPadding else 10.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "已调出",
                fontSize = if (dense) 8.sp else 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = cell.courseName,
                fontSize = if (dense) 9.sp else 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textDecoration = TextDecoration.LineThrough,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "→ ${cell.movedToLabel}",
                fontSize = if (dense) 8.sp else 10.sp,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }

    val key = remember(cell) {
        CourseColorPalette.keyOf(
            courseName = cell.courseName,
            courseSeq = cell.courseSeq,
            courseId = cell.courseId,
            id = cell.id
        )
    }
    val colors = remember(key, isDark, active) {
        CourseColorPalette.cardColors(key = key, dark = isDark, muted = !active)
    }

    val hasBadge = cell.isCustomCourse || cell.isRescheduled || cell.isExam
    val nameLines = when {
        !active -> (nameMaxLines - 1).coerceAtLeast(1)
        hasBadge && dense -> (nameMaxLines - 1).coerceAtLeast(1)
        else -> nameMaxLines
    }

    val selectionAlpha by animateFloatAsState(
        if (selected) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "courseSelection"
    )
    val blockAlpha = when {
        isBeingDragged -> 0.32f
        rescheduleMode && !active -> 0.42f
        !active -> 0.68f
        else -> 1f
    }

    Box(
        modifier = modifier
            .then(if (blockAlpha < 1f) Modifier.graphicsLayer { alpha = blockAlpha } else Modifier)
            .clip(blockShape)
            .background(colors.container)
            .then(
                when {
                    selectionAlpha > 0f -> Modifier.border(
                        2.dp, MaterialTheme.colorScheme.primary.copy(alpha = selectionAlpha), blockShape
                    )
                    isOngoing -> Modifier.border(1.5.dp, colors.accent, blockShape)
                    else -> Modifier
                }
            )
            .clickable(onClick = onClick)
    ) {
        // 正在上课的微圆点指示
        if (isOngoing) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 5.dp, end = 5.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    horizontal = if (dense) BlockHorizontalPadding else 10.dp,
                    vertical = if (dense) 4.dp else 6.dp
                ),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            if (hasBadge && !short) {
                val badgeLabel = when {
                    cell.isExam -> "考试"
                    cell.customCategory == "lab" -> "实验"
                    cell.isCustomCourse -> "自定"
                    cell.isRescheduled -> "调课"
                    else -> ""
                }
                if (badgeLabel.isNotEmpty()) {
                    Surface(
                        shape = AppShapes.Pill,
                        color = colors.content.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = badgeLabel,
                            maxLines = 1,
                            fontSize = if (dense) 8.sp else 10.sp,
                            lineHeight = if (dense) 10.sp else 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.content,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Text(
                text = cell.courseName,
                fontSize = if (dense) 10.5.sp else 13.sp,
                lineHeight = if (dense) 13.sp else 17.sp,
                fontWeight = FontWeight.Bold,
                color = colors.content,
                maxLines = nameLines,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if ((dense || (cell.isExam && TimetableOverrides.effectiveTimeRangeOf(cell) == null)) && cell.customTimeText.isNotEmpty()) {
                    "${cell.customTimeText} · ${cell.location.ifEmpty { "待定" }}"
                } else {
                    cell.location.ifEmpty { "待定" }
                },
                fontSize = if (dense) 9.sp else 11.sp,
                lineHeight = if (dense) 11.sp else 14.sp,
                color = colors.content.copy(alpha = 0.82f),
                maxLines = if (dense && !short) 2 else 1,
                overflow = TextOverflow.Ellipsis
            )
            if (showTeacher && cell.teacher.isNotEmpty()) {
                Text(
                    text = cell.teacher,
                    fontSize = if (dense) 8.5.sp else 11.sp,
                    lineHeight = if (dense) 11.sp else 14.sp,
                    color = colors.content.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!active && !short) {
                Text(
                    text = "非本周",
                    fontSize = 8.5.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.accent
                )
            }
        }
    }
}
