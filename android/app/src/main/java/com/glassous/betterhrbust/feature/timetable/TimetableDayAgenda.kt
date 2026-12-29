package com.glassous.betterhrbust.feature.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.util.TimetableOverrides
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.OrganicIconBadge
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.CourseColorPalette
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val AgendaMonthDayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日")
private val AgendaTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val AgendaCardShape = RoundedCornerShape(20.dp)
private val AgendaMovedOutDashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)

/**
 * 日视图时间轴日程页：
 * 以时间线 + M3E 质感日程卡展示当日排课与实时上课进度，
 * 点击课程呼出底部详情面板。
 */
@Composable
internal fun TimetableDayAgenda(
    day: Int,
    date: LocalDate?,
    cells: List<TimetableCell>,
    selectedWeek: Int,
    isToday: Boolean,
    nowMinutes: Int,
    isDark: Boolean,
    rescheduleMode: Boolean,
    rescheduleSource: TimetableCell?,
    onCourseClick: (TimetableCell) -> Unit,
    onCourseLongPress: (TimetableCell) -> Unit = {},
    onQuickAdd: (day: Int, period: Int) -> Unit,
    onMovedOutClick: (TimetableCell) -> Unit,
    footerContent: @Composable () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val dayCells = remember(cells, day, selectedWeek) {
        cells.filter { it.day == day }
            .sortedWith(
                compareBy<TimetableCell> { agendaStartMinutes(it) ?: Int.MAX_VALUE }
                    .thenBy { it.sectionIndex }
                    .thenByDescending { AcademicParsers.isCourseActiveInWeek(it.weeks, selectedWeek) }
                    .thenBy { it.isMovedOut }
            )
    }

    val activeCells = remember(dayCells, selectedWeek) {
        dayCells.filter { !it.isMovedOut && !it.isCancelled && AcademicParsers.isCourseActiveInWeek(it.weeks, selectedWeek) }
    }
    val inactiveCount = remember(dayCells, activeCells) {
        dayCells.count { !it.isMovedOut } - activeCells.size
    }

    val nextUpcomingStart = remember(activeCells, isToday, nowMinutes) {
        if (!isToday) return@remember null
        activeCells.mapNotNull(::agendaStartMinutes).filter { it > nowMinutes }.minOrNull()
    }

    val dateLabel = remember(date, day) {
        val dayText = DayNames.getOrNull(day - 1).orEmpty()
        if (date != null) {
            "${date.format(AgendaMonthDayFormatter)} · $dayText"
        } else {
            dayText
        }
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp)
                .padding(top = 12.dp, bottom = LocalBottomContentInset.current + 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        // 当日摘要条
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (isToday) {
                        Surface(
                            shape = AppShapes.Pill,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "今天",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                val summaryText = when {
                    activeCells.isEmpty() && inactiveCount == 0 -> "全天空闲，适合自习或休息"
                    activeCells.isEmpty() -> "本周无课（含 $inactiveCount 节非本周课程）"
                    inactiveCount > 0 -> "共 ${activeCells.size} 节本周课程 · 另有 $inactiveCount 节非本周"
                    activeCells.any { it.isExam && TimetableOverrides.effectiveTimeRangeOf(it) == null } ->
                        "共 ${activeCells.size} 项安排 · 含时间待定考试"
                    else -> "共 ${activeCells.size} 节课程 · 约 ${activeCells.size * 2} 学时"
                }
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                shape = AppShapes.Pill,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .clip(AppShapes.Pill)
                    .clickable {
                        val nextEmpty = (1..CombineSlots.size).firstOrNull { sec ->
                            activeCells.none { it.sectionIndex == sec && TimetableOverrides.effectiveTimeRangeOf(it) != null }
                        } ?: 1
                        onQuickAdd(day, nextEmpty)
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "添加",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        if (dayCells.isEmpty()) {
            // 空日程卡片
            TonalSurfaceCard(
                shape = AppShapes.BentoCard,
                containerColor = defaultTonalCardColor(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OrganicIconBadge(
                        icon = Icons.Default.EventAvailable,
                        shape = AppShapes.SoftBurst,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        size = 64.dp,
                        iconSize = 30.dp
                    )
                    Text(
                        text = if (isToday) "今天没有安排课程" else "这一天没有安排课程",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "好好休息、去自习，或手动补充实验课与个人日程",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = AppShapes.Pill,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(AppShapes.Pill)
                            .clickable { onQuickAdd(day, 1) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "添加实验 / 个人日程",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
            }
        } else {
        val haptic = LocalHapticFeedback.current
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                dayCells.forEachIndexed { index, cell ->
                    val active = !cell.isCancelled && AcademicParsers.isCourseActiveInWeek(cell.weeks, selectedWeek)
                    val timeStatus = if (isToday && active && !cell.isMovedOut) {
                        resolveAgendaCourseTimeStatus(
                            cell = cell,
                            nowMinutes = nowMinutes,
                            nextUpcomingStart = nextUpcomingStart
                        )
                    } else {
                        CourseTimeStatus.NONE
                    }
                    val isLast = index == dayCells.lastIndex

                    DayAgendaTimelineRow(
                        cell = cell,
                        active = active,
                        timeStatus = timeStatus,
                        isDark = isDark,
                        isLast = isLast,
                        rescheduleMode = rescheduleMode,
                        selectedForReschedule = rescheduleMode && rescheduleSource?.id == cell.id && rescheduleSource.courseName == cell.courseName,
                        onClick = {
                            if (cell.isMovedOut) onMovedOutClick(cell)
                            else onCourseClick(cell)
                        },
                        onLongClick = if (!rescheduleMode && !cell.isMovedOut) {
                            {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onCourseLongPress(cell)
                            }
                        } else null
                    )
                }
            }
        }

        footerContent()
        }

        // 顶部 12.dp 羽化过渡带，与周视图吸顶星期栏对齐
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .align(Alignment.TopCenter)
                .background(headerFeatherBrush)
        )
    }
}

@Composable
private fun DayAgendaTimelineRow(
    cell: TimetableCell,
    active: Boolean,
    timeStatus: CourseTimeStatus,
    isDark: Boolean,
    isLast: Boolean,
    rescheduleMode: Boolean,
    selectedForReschedule: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val range = TimetableOverrides.effectiveTimeRangeOf(cell)
    val pendingExam = cell.isExam && range == null
    val startText = range?.first?.format(AgendaTimeFormatter) ?: if (pendingExam) "待定" else "—"
    val endText = range?.second?.format(AgendaTimeFormatter).orEmpty()

    val dotColor = when (timeStatus) {
        CourseTimeStatus.ONGOING -> MaterialTheme.colorScheme.primary
        CourseTimeStatus.UPCOMING -> MaterialTheme.colorScheme.tertiary
        CourseTimeStatus.FINISHED -> MaterialTheme.colorScheme.outlineVariant
        CourseTimeStatus.NONE -> if (active && !cell.isMovedOut) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        }
    }
    val lineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 左侧时间文字
        Column(
            modifier = Modifier
                .width(46.dp)
                .padding(top = 6.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = startText,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (timeStatus == CourseTimeStatus.ONGOING) FontWeight.ExtraBold else FontWeight.Bold,
                color = when (timeStatus) {
                    CourseTimeStatus.ONGOING -> MaterialTheme.colorScheme.primary
                    CourseTimeStatus.FINISHED -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    else -> MaterialTheme.colorScheme.onSurface
                }
            )
            if (endText.isNotEmpty()) {
                Text(
                    text = endText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (cell.isExam) "考试" else "第${cell.sectionIndex}大节",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        }

        // 中间时间线轨道
        Column(
            modifier = Modifier.fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .size(if (timeStatus == CourseTimeStatus.ONGOING) 12.dp else 10.dp)
                    .clip(CircleShape)
                    .background(
                        if (timeStatus == CourseTimeStatus.UPCOMING) Color.Transparent else dotColor
                    )
                    .then(
                        if (timeStatus == CourseTimeStatus.UPCOMING) {
                            Modifier.border(2.5.dp, dotColor, CircleShape)
                        } else if (timeStatus == CourseTimeStatus.ONGOING) {
                            Modifier.border(2.dp, MaterialTheme.colorScheme.primaryContainer, CircleShape)
                        } else Modifier
                    )
            )
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .width(2.dp)
                        .weight(1f)
                        .background(lineColor)
                )
            }
        }

        // 右侧课程卡片
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = 2.dp)
        ) {
            if (cell.isMovedOut) {
                MovedOutAgendaCard(cell = cell, onClick = onClick)
            } else {
                ActiveAgendaCard(
                    cell = cell,
                    active = active,
                    timeStatus = timeStatus,
                    isDark = isDark,
                    rescheduleMode = rescheduleMode,
                    selectedForReschedule = selectedForReschedule,
                    onClick = onClick,
                    onLongClick = onLongClick
                )
            }
        }
    }
}

@Composable
private fun MovedOutAgendaCard(
    cell: TimetableCell,
    onClick: () -> Unit
) {
    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val shape = AppShapes.BentoCard
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f))
            .drawBehind {
                drawRoundRect(
                    color = outlineColor,
                    cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx()),
                    style = Stroke(
                        width = 1.2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                    )
                )
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SwapHoriz,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "已调出至 ${cell.movedToLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = cell.courseName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textDecoration = TextDecoration.LineThrough,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = "管理",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun ActiveAgendaCard(
    cell: TimetableCell,
    active: Boolean,
    timeStatus: CourseTimeStatus,
    isDark: Boolean,
    rescheduleMode: Boolean,
    selectedForReschedule: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val key = remember(cell) {
        CourseColorPalette.keyOf(cell.courseName, cell.courseSeq, cell.courseId, cell.id)
    }
    val colors = remember(key, isDark, active) {
        CourseColorPalette.cardColors(key = key, dark = isDark, muted = !active)
    }
    val cardAlpha = when {
        rescheduleMode && !active -> 0.45f
        timeStatus == CourseTimeStatus.FINISHED -> 0.72f
        !active -> 0.72f
        else -> 1f
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (cardAlpha < 1f) Modifier.graphicsLayer { alpha = cardAlpha } else Modifier
            )
            .clip(AgendaCardShape)
            .background(colors.container)
            .then(
                when {
                    selectedForReschedule -> Modifier.border(2.dp, MaterialTheme.colorScheme.primary, AgendaCardShape)
                    timeStatus == CourseTimeStatus.ONGOING -> Modifier.border(1.5.dp, colors.accent, AgendaCardShape)
                    else -> Modifier
                }
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 标题 + 状态标签
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Text(
                text = cell.courseName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.content,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            val badgeText = when {
                timeStatus == CourseTimeStatus.ONGOING -> if (cell.isExam) "考试中" else "上课中"
                timeStatus == CourseTimeStatus.UPCOMING -> if (cell.isExam) "即将开考" else "即将开始"
                cell.isExam -> "考试"
                cell.customCategory == "lab" -> "实验"
                cell.isCustomCourse -> "自定"
                cell.isRescheduled -> "调课"
                !active -> "非本周"
                else -> ""
            }
            if (badgeText.isNotEmpty()) {
                Spacer(modifier = Modifier.width(8.dp))
                val badgeBg = when (timeStatus) {
                    CourseTimeStatus.ONGOING -> MaterialTheme.colorScheme.primary
                    CourseTimeStatus.UPCOMING -> colors.accent.copy(alpha = 0.22f)
                    else -> colors.content.copy(alpha = 0.12f)
                }
                val badgeFg = when (timeStatus) {
                    CourseTimeStatus.ONGOING -> MaterialTheme.colorScheme.onPrimary
                    else -> colors.content
                }
                Surface(
                    shape = AppShapes.Pill,
                    color = badgeBg
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }

        // 地点 & 教师信息行
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f, fill = false)
            ) {
                Icon(
                    imageVector = Icons.Default.LocationOn,
                    contentDescription = null,
                    tint = colors.content.copy(alpha = 0.72f),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = cell.location.ifEmpty { "地点待定" },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = colors.content.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (cell.teacher.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = colors.content.copy(alpha = 0.72f),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = cell.teacher,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.content.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 周次 / 备注副信息
        val meta = listOfNotNull(
            cell.weeks.takeIf { it.isNotEmpty() },
            cell.note.takeIf { it.isNotEmpty() }
        ).joinToString(" · ")
        if (meta.isNotEmpty()) {
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = colors.content.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
