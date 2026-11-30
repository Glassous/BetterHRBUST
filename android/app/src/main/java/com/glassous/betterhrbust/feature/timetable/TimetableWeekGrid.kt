package com.glassous.betterhrbust.feature.timetable

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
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
import com.glassous.betterhrbust.core.ui.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.CourseColorPalette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** 时间列宽度：仅展示节次序号与起止时间，保持窄而清爽，把宽度让给课程块。 */
private val TimeColumnWidth = 38.dp

/** 网格水平外边距（吸顶表头与下方网格容器共用，保证列线 1:1 严格对齐）。 */
private val GridHorizontalPadding = 8.dp

/** 课程块四周留白，避免相邻块粘连成一片。 */
private val BlockGap = 5.dp

/** 课程块内左右边距。 */
private val BlockHorizontalPadding = 5.dp

private val HeaderHeight = 50.dp

/** 大节模式：有课行 / 空行高度（空行适度加高以方便双击快捷加课）。 */
private val CombineRowHeight = 98.dp
private val CombineEmptyRowHeight = 36.dp

/** 小节模式：行高为大节的一半，空行同样适度留出触控余量。 */
private val BaseRowHeight = 49.dp
private val BaseEmptyRowHeight = 18.dp

/**
 * 网格行布局：行高与累计顶部偏移（空行压缩），时间列与课程块共用同一套几何信息。
 */
private class GridRows(
    val slots: List<TimeSlot>,
    val heights: List<Dp>,
    val tops: List<Dp>,
    val occupied: List<Boolean>,
    val totalHeight: Dp
)

@Composable
private fun rememberGridRows(mode: SectionMode, occupiedSections: Set<Int>): GridRows =
    remember(mode, occupiedSections) {
        val slots = slotsOf(mode)
        val occupiedRows = slots.map { slot ->
            if (mode == SectionMode.COMBINE) {
                slot.period in occupiedSections
            } else {
                sectionOfBasePeriod(slot.period) in occupiedSections
            }
        }
        val heights = occupiedRows.map { occupied ->
            when {
                mode == SectionMode.COMBINE -> if (occupied) CombineRowHeight else CombineEmptyRowHeight
                occupied -> BaseRowHeight
                else -> BaseEmptyRowHeight
            }
        }
        val tops = ArrayList<Dp>(heights.size)
        var cursor = 0.dp
        heights.forEach { height ->
            tops += cursor
            cursor += height
        }
        GridRows(
            slots = slots,
            heights = heights,
            tops = tops,
            occupied = occupiedRows,
            totalHeight = cursor
        )
    }

/** 课程块在日列中的纵向位置与高度（大节模式占一行，小节模式跨两行）。 */
private fun blockBounds(sectionIndex: Int, rows: GridRows, mode: SectionMode): Pair<Dp, Dp> {
    if (mode == SectionMode.COMBINE) {
        val index = (sectionIndex - 1).coerceIn(0, rows.slots.lastIndex)
        return rows.tops[index] to (rows.heights[index] - BlockGap)
    }
    val range = baseRowRangeOf(sectionIndex)
    val startIndex = (range.first - 1).coerceIn(0, rows.slots.lastIndex)
    val endIndex = (range.last - 1).coerceIn(0, rows.slots.lastIndex)
    val top = rows.tops[startIndex]
    val bottom = rows.tops[endIndex] + rows.heights[endIndex]
    return top to (bottom - top - BlockGap)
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
    days: List<Int>,
    cells: List<TimetableCell>,
    selectedWeek: Int,
    sourceWeekForDrag: Int = selectedWeek,
    maxTeachingWeek: Int = MaxTeachingWeek,
    weekStart: LocalDate?,
    highlightToday: Boolean,
    nowMinutes: Int,
    sectionMode: SectionMode,
    isDark: Boolean,
    dense: Boolean,
    onCourseClick: (TimetableCell) -> Unit,
    onCourseLongPress: (TimetableCell) -> Unit = {},
    onEnterRescheduleFromDrag: (TimetableCell) -> Unit = {},
    onDragStateChange: (Boolean) -> Unit = {},
    onDragEdgeWeekStep: (Int) -> Unit = {},
    onDragCancelClear: () -> Unit = {},
    rescheduleMode: Boolean = false,
    rescheduleSource: TimetableCell? = null,
    isValidRescheduleTarget: (Int, Int) -> Boolean = { _, _ -> false },
    onQuickAdd: (day: Int, period: Int) -> Unit = { _, _ -> },
    onRescheduleCellTap: (day: Int, period: Int) -> Unit = { _, _ -> },
    onRescheduleDragDrop: (source: TimetableCell, targetDay: Int, targetPeriod: Int) -> Unit = { _, _, _ -> },
    onMovedOutClick: (TimetableCell) -> Unit = {},
    footerContent: @Composable () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val rows = rememberGridRows(
        mode = sectionMode,
        occupiedSections = remember(cells) { cells.mapTo(HashSet()) { it.sectionIndex } }
    )
    // 星期 → 节次 → 该格课程，避免渲染时逐列过滤
    val cellsByDaySection = remember(cells) {
        cells.groupBy { it.day }.mapValues { (_, dayCells) -> dayCells.groupBy { it.sectionIndex } }
    }
    val todayDay = remember { LocalDate.now().dayOfWeek.value }
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val currentSlotHighlight = remember(highlightToday, nowMinutes, sectionMode) {
        if (highlightToday) resolveCurrentSlotHighlight(nowMinutes, sectionMode) else null
    }
    val currentOngoingCombineSection = remember(highlightToday, nowMinutes) {
        if (!highlightToday) null
        else resolveCurrentSlotHighlight(nowMinutes, SectionMode.COMBINE)
            ?.takeIf { it.status == CourseTimeStatus.ONGOING }
            ?.period
    }

    var draggedCell by remember { mutableStateOf<TimetableCell?>(null) }
    var dragFingerInGrid by remember { mutableStateOf<Offset?>(null) }
    var dragGrabOffset by remember { mutableStateOf(Offset.Zero) }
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
    val dateDayFormatter = remember { DateTimeFormatter.ofPattern("d") }
    val dateMonthDayFormatter = remember { DateTimeFormatter.ofPattern("M/d") }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val innerWidth = (maxWidth - GridHorizontalPadding * 2).coerceAtLeast(120.dp)
        val dayColumnWidth = (innerWidth - TimeColumnWidth) / days.size.coerceAtLeast(1)
        val dayWidthPx = with(density) { dayColumnWidth.toPx() }
        val rowBoundsPx = remember(rows, density) {
            with(density) {
                rows.slots.indices.map { i ->
                    val top = rows.tops[i].toPx()
                    top to (top + rows.heights[i].toPx())
                }
            }
        }

        fun hitTestTarget(posInGrid: Offset): Pair<Int, Int>? {
            if (posInGrid.x < 0f || posInGrid.y < 0f || dayWidthPx <= 0f) return null
            val colIdx = (posInGrid.x / dayWidthPx).toInt().coerceIn(0, days.lastIndex.coerceAtLeast(0))
            if (colIdx !in days.indices) return null
            val rowIdx = rowBoundsPx.indexOfFirst { (top, bottom) -> posInGrid.y in top..bottom }
            if (rowIdx < 0) return null
            return days[colIdx] to rows.slots[rowIdx].period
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

        // 用 rememberUpdatedState 供 pointerInput(Unit) 读取最新状态，避免跨周/进调课模式时重启手势流
        val latestDays by rememberUpdatedState(days)
        val latestCellsByDaySection by rememberUpdatedState(cellsByDaySection)
        val latestRows by rememberUpdatedState(rows)
        val latestSectionMode by rememberUpdatedState(sectionMode)
        val latestSelectedWeek by rememberUpdatedState(selectedWeek)
        val latestSourceWeekForDrag by rememberUpdatedState(sourceWeekForDrag)
        val latestRescheduleMode by rememberUpdatedState(rescheduleMode)
        val latestDayWidthPx by rememberUpdatedState(dayWidthPx)

        data class HitCourseBlock(
            val cell: TimetableCell,
            val topLeft: Offset,
            val height: Dp
        )

        fun hitTestCourseBlock(posInGrid: Offset): HitCourseBlock? {
            val wPx = latestDayWidthPx
            if (posInGrid.x < 0f || posInGrid.y < 0f || wPx <= 0f) return null
            val colIdx = (posInGrid.x / wPx).toInt()
            val day = latestDays.getOrNull(colIdx) ?: return null
            val daySections = latestCellsByDaySection[day].orEmpty()
            val curRows = latestRows
            val curMode = latestSectionMode
            val gapPx = with(density) { BlockGap.toPx() }

            for ((section, courseCells) in daySections) {
                val (topDp, blockHeightDp) = blockBounds(section, curRows, curMode)
                if (blockHeightDp <= 0.dp) continue
                val topPx = with(density) { topDp.toPx() }
                val blockHeightPx = with(density) { blockHeightDp.toPx() }
                if (posInGrid.y !in topPx..(topPx + blockHeightPx)) continue

                val count = courseCells.size.coerceAtLeast(1)
                val spacingPx = if (count > 1) with(density) { 3.dp.toPx() } else 0f
                val itemHeightPx = (blockHeightPx - spacingPx * (count - 1)) / count
                val itemIdx = ((posInGrid.y - topPx) / (itemHeightPx + spacingPx))
                    .toInt()
                    .coerceIn(0, count - 1)
                val cellTopPx = topPx + itemIdx * (itemHeightPx + spacingPx)
                val cellHeightDp = with(density) { itemHeightPx.toDp() }.coerceAtLeast(44.dp)
                val colLeftPx = colIdx * wPx + gapPx / 2f
                return HitCourseBlock(
                    cell = courseCells[itemIdx],
                    topLeft = Offset(colLeftPx, cellTopPx),
                    height = cellHeightDp
                )
            }
            return null
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // 吸顶星期表头：向下滚动查看晚课或未排课时始终固定在顶部，并与下方网格 1:1 对齐
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = GridHorizontalPadding)
                    .height(HeaderHeight),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(TimeColumnWidth)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    if (weekStart != null) {
                        Text(
                            text = "${weekStart.monthValue}月",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                days.forEach { day ->
                    val isToday = highlightToday && day == todayDay
                    val cellDate = weekStart?.plusDays((day - 1).toLong())
                    val dateText = when {
                        cellDate == null -> "—"
                        cellDate.dayOfMonth == 1 -> cellDate.format(dateMonthDayFormatter)
                        else -> cellDate.format(dateDayFormatter)
                    }
                    Box(
                        modifier = Modifier
                            .width(dayColumnWidth)
                            .fillMaxHeight()
                            .padding(horizontal = 2.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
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
                                text = DayNames[day - 1],
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                                color = if (isToday) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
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
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                thickness = 0.5.dp
            )

            // 可纵向滚动的课表网格体 + 底部未排课区
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 6.dp, bottom = LocalBottomContentInset.current + 18.dp)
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
                                .width(TimeColumnWidth)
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
                                val isOngoingSlot = isHighlightedSlot && currentSlotHighlight?.status == CourseTimeStatus.ONGOING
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

                        // 日列区：细网格线 + 今天列淡色底 + 实时时间进度线 + 长按直接跟手拖拽
                        Box(
                            modifier = Modifier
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
                                                    onCourseLongPress(cell)
                                                }
                                                return@detectDragGesturesAfterLongPress
                                            }
                                            if (!latestRescheduleMode) {
                                                onEnterRescheduleFromDrag(cell)
                                            } else {
                                                onEnterRescheduleFromDrag(cell)
                                            }
                                            draggedCell = cell
                                            dragGrabOffset = startOffset - hit.topLeft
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
                                                val match = com.glassous.betterhrbust.core.util.TimetableOverrides.buildRescheduleSourceMatch(src)
                                                val valid = com.glassous.betterhrbust.core.util.TimetableOverrides.isDifferentRescheduleTarget(
                                                    match,
                                                    target.first,
                                                    target.second,
                                                    latestSectionMode,
                                                    sourceWeek = latestSourceWeekForDrag,
                                                    targetWeek = latestSelectedWeek
                                                )
                                                if (valid) {
                                                    onRescheduleDragDrop(src, target.first, target.second)
                                                } else {
                                                    onDragCancelClear()
                                                }
                                            } else {
                                                onDragCancelClear()
                                            }
                                        },
                                        onDragCancel = {
                                            draggedCell = null
                                            dragFingerInGrid = null
                                            dragHoverTarget = null
                                            onDragCancelClear()
                                        }
                                    )
                                }
                                .drawBehind {
                                    val dayWidth = dayColumnWidth.toPx()
                                    val todayIndex = days.indexOf(todayDay)
                                    if (highlightToday && todayIndex >= 0) {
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
                                    if (highlightToday && todayIndex >= 0 && currentSlotHighlight != null) {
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
                                }
                        ) {
                            Row {
                                days.forEach { day ->
                                    Box(
                                        modifier = Modifier
                                            .width(dayColumnWidth)
                                            .height(rows.totalHeight)
                                    ) {
                                        // 底层网格槽位：正常模式下空白槽可点击「+」快捷加课；调课模式或拖拽中高亮目标槽
                                        rows.slots.forEachIndexed { rowIdx, slot ->
                                            val rowTop = rows.tops[rowIdx]
                                            val rowHeight = rows.heights[rowIdx]
                                            val slotSection = if (sectionMode == SectionMode.BASE) {
                                                sectionOfBasePeriod(slot.period)
                                            } else {
                                                slot.period
                                            }
                                            val slotHasCourses = cellsByDaySection[day]?.get(slotSection)?.isNotEmpty() == true
                                            val isDragHover = dragHoverTarget?.first == day && dragHoverTarget?.second == slot.period
                                            val isTapTargetActive = rescheduleMode && rescheduleSource != null
                                            val slotValidForDrag = draggedCell?.let { src ->
                                                val match = com.glassous.betterhrbust.core.util.TimetableOverrides.buildRescheduleSourceMatch(src)
                                                com.glassous.betterhrbust.core.util.TimetableOverrides.isDifferentRescheduleTarget(
                                                    match,
                                                    day,
                                                    slot.period,
                                                    sectionMode,
                                                    sourceWeek = sourceWeekForDrag,
                                                    targetWeek = selectedWeek
                                                )
                                            } ?: false
                                            val slotValidForTap = isTapTargetActive && isValidRescheduleTarget(day, slot.period)
                                            val isQuickAddArmed = !rescheduleMode && !slotHasCourses && armedQuickAddCell == (day to slot.period)

                                            val highlightColor = when {
                                                isDragHover && slotValidForDrag -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                                isDragHover && !slotValidForDrag -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                                                isTapTargetActive && slotValidForTap && !slotHasCourses -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
                                                isQuickAddArmed -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
                                                else -> Color.Transparent
                                            }
                                            val borderColor = when {
                                                isDragHover && slotValidForDrag -> MaterialTheme.colorScheme.primary
                                                isDragHover && !slotValidForDrag -> MaterialTheme.colorScheme.error
                                                isTapTargetActive && slotValidForTap && !slotHasCourses -> MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                                isQuickAddArmed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                                else -> Color.Transparent
                                            }

                                            Box(
                                                modifier = Modifier
                                                    .offset(y = rowTop)
                                                    .fillMaxWidth()
                                                    .height(rowHeight)
                                                    .padding(2.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(highlightColor)
                                                    .then(
                                                        if (borderColor != Color.Transparent) {
                                                            Modifier.border(
                                                                width = if (isDragHover) 1.5.dp else 1.dp,
                                                                color = borderColor,
                                                                shape = RoundedCornerShape(12.dp)
                                                            )
                                                        } else Modifier
                                                    )
                                                    .clickable(enabled = !rescheduleMode || isTapTargetActive) {
                                                        if (isTapTargetActive) {
                                                            onRescheduleCellTap(day, slot.period)
                                                        } else if (!rescheduleMode) {
                                                            if (armedQuickAddCell == (day to slot.period)) {
                                                                armedQuickAddCell = null
                                                                onQuickAdd(day, slot.period)
                                                            } else {
                                                                armedQuickAddCell = day to slot.period
                                                            }
                                                        }
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (isDragHover) {
                                                    Text(
                                                        text = if (slotValidForDrag) "松手调至此处" else "原位置",
                                                        fontSize = if (dense) 9.sp else 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (slotValidForDrag) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                                                    )
                                                } else if (isQuickAddArmed) {
                                                    Icon(
                                                        imageVector = Icons.Default.Add,
                                                        contentDescription = "点击添加实验或课程",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }

                                        // 同一格可能排多门课（如不同周次），纵向等分展示
                                        cellsByDaySection[day].orEmpty()
                                            .forEach { (section, courseCells) ->
                                                val (top, blockHeight) = blockBounds(section, rows, sectionMode)
                                                if (blockHeight <= 0.dp) return@forEach
                                                val stacked = courseCells.size > 1
                                                Column(
                                                    modifier = Modifier
                                                        .offset(y = top)
                                                        .padding(horizontal = BlockGap / 2)
                                                        .fillMaxWidth()
                                                        .height(blockHeight),
                                                    verticalArrangement = Arrangement.spacedBy(
                                                        if (stacked) 3.dp else 0.dp
                                                    )
                                                ) {
                                                    courseCells.forEach { cell ->
                                                        val isSourceSelected = rescheduleMode && rescheduleSource?.id == cell.id && rescheduleSource.courseName == cell.courseName
                                                        val isBeingDragged = draggedCell?.id == cell.id && draggedCell?.courseName == cell.courseName
                                                        val activeThisWeek = AcademicParsers.isCourseActiveInWeek(cell.weeks, selectedWeek)
                                                        val isOngoing = highlightToday &&
                                                            day == todayDay &&
                                                            activeThisWeek &&
                                                            !cell.isMovedOut &&
                                                            currentOngoingCombineSection == cell.sectionIndex

                                                        CourseBlock(
                                                            cell = cell,
                                                            selectedWeek = selectedWeek,
                                                            isDark = isDark,
                                                            dense = dense,
                                                            isOngoing = isOngoing,
                                                            nameMaxLines = when {
                                                                stacked -> 2
                                                                dense -> 3
                                                                else -> 2
                                                            },
                                                            showTeacher = !stacked,
                                                            rescheduleMode = rescheduleMode,
                                                            selectedForReschedule = isSourceSelected,
                                                            isBeingDragged = isBeingDragged,
                                                            onClick = {
                                                                if (cell.isMovedOut) {
                                                                    if (rescheduleMode && rescheduleSource != null) {
                                                                        val targetPeriod = if (sectionMode == SectionMode.BASE) {
                                                                            baseRowRangeOf(cell.sectionIndex).first
                                                                        } else cell.sectionIndex
                                                                        onRescheduleCellTap(day, targetPeriod)
                                                                    } else {
                                                                        onMovedOutClick(cell)
                                                                    }
                                                                } else {
                                                                    onCourseClick(cell)
                                                                }
                                                            },
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .weight(1f)
                                                        )
                                                    }
                                                }
                                            }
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
                                val shape = RoundedCornerShape(14.dp)
                                Column(
                                    modifier = Modifier
                                        .zIndex(20f)
                                        .offset { IntOffset(previewPos.x.roundToInt(), previewPos.y.roundToInt()) }
                                        .width(dayColumnWidth - BlockGap)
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
                                        .padding(horizontal = if (dense) BlockHorizontalPadding else 10.dp, vertical = 6.dp),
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
    selectedWeek: Int,
    isDark: Boolean,
    dense: Boolean,
    isOngoing: Boolean,
    nameMaxLines: Int,
    showTeacher: Boolean,
    rescheduleMode: Boolean,
    selectedForReschedule: Boolean,
    isBeingDragged: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (cell.isMovedOut) {
        val outlineColor = MaterialTheme.colorScheme.outlineVariant
        val shape = RoundedCornerShape(14.dp)
        Column(
            modifier = modifier
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.45f))
                .drawBehind {
                    drawRoundRect(
                        color = outlineColor,
                        cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                        style = Stroke(
                            width = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        )
                    )
                }
                .clickable(onClick = onClick)
                .padding(horizontal = if (dense) BlockHorizontalPadding else 10.dp, vertical = 5.dp),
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
    val active = remember(cell, selectedWeek) {
        AcademicParsers.isCourseActiveInWeek(cell.weeks, selectedWeek)
    }
    val colors = remember(key, isDark, active) {
        CourseColorPalette.cardColors(key = key, dark = isDark, muted = !active)
    }
    val shape = RoundedCornerShape(14.dp)

    val hasBadge = cell.isCustomCourse || cell.isRescheduled
    val nameLines = when {
        !active -> (nameMaxLines - 1).coerceAtLeast(1)
        hasBadge && dense -> (nameMaxLines - 1).coerceAtLeast(1)
        else -> nameMaxLines
    }

    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, label = "coursePress")

    val blockAlpha = when {
        isBeingDragged -> 0.32f
        rescheduleMode && !active -> 0.42f
        !active -> 0.68f
        else -> 1f
    }

    Box(
        modifier = modifier
            .alpha(blockAlpha)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(colors.container)
            .then(
                when {
                    selectedForReschedule -> Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                    isOngoing -> Modifier.border(1.5.dp, colors.accent, shape)
                    else -> Modifier
                }
            )
            .clickable(
                interactionSource = interactions,
                indication = null,
                onClick = onClick
            )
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
                    vertical = if (dense) 5.dp else 6.dp
                ),
            verticalArrangement = Arrangement.spacedBy(1.5.dp)
        ) {
            if (hasBadge) {
                val badgeLabel = when {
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
                text = if (dense && cell.customTimeText.isNotEmpty()) {
                    "${cell.customTimeText} · ${cell.location.ifEmpty { "待定" }}"
                } else {
                    cell.location.ifEmpty { "待定" }
                },
                fontSize = if (dense) 9.sp else 11.sp,
                lineHeight = if (dense) 11.sp else 14.sp,
                color = colors.content.copy(alpha = 0.82f),
                maxLines = if (dense) 2 else 1,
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
            if (!active) {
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
