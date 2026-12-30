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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.OrganicIconBadge
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.CourseColorPalette
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val AgendaMonthDayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日")
private val AgendaCardShape = RoundedCornerShape(20.dp)
private val AgendaMovedOutDashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)

private fun agendaTimeRange(cell: TimetableCell, date: LocalDate?): DayAgendaPolicy.Range? {
    val exam = if (cell.isExam) AcademicParsers.parseExamDateTime(cell.examTimeText)
        ?.takeIf { date == null || it.date == date } else null
    val slot = CombineSlots.getOrNull(cell.sectionIndex - 1)
    return DayAgendaPolicy.resolve(
        isExam = cell.isExam,
        realExamStart = exam?.start?.toLocalTime()?.toString(),
        realExamEnd = exam?.end?.toLocalTime()?.toString(),
        customStart = cell.customStartTime,
        customEnd = cell.customEndTime,
        customText = cell.customTimeText,
        slotStart = slot?.start,
        slotEnd = slot?.end
    )
}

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
    val matchingCells = remember(cells, day) { cells.filter { it.day == day } }
    val ranges = remember(matchingCells, date) { matchingCells.associateWith { agendaTimeRange(it, date) } }
    val dayCells = remember(matchingCells, ranges, selectedWeek) {
        matchingCells.sortedWith(compareBy<TimetableCell> { ranges[it]?.start ?: Int.MAX_VALUE }
            .thenByDescending { AcademicParsers.isCourseActiveInWeek(it.weeks, selectedWeek) }
            .thenBy { it.isMovedOut }.thenBy { it.sectionIndex })
    }
    val activeCells = remember(dayCells, selectedWeek) {
        dayCells.filter { !it.isMovedOut && !it.isCancelled && AcademicParsers.isCourseActiveInWeek(it.weeks, selectedWeek) }
    }
    val inactiveCount = dayCells.count { !it.isMovedOut && !it.isCancelled && it !in activeCells }
    val cancelledCount = dayCells.count { it.isCancelled && !it.isMovedOut }
    val nextUpcomingStart = remember(activeCells, ranges, isToday, nowMinutes, date) {
        if (isToday) DayAgendaPolicy.nextStart(nowMinutes, activeCells.filter { !it.isExam || date != null }.map { ranges[it] }) else null
    }
    val summaryText = DayAgendaPolicy.summary(
        courses = activeCells.count { !it.isExam && (!it.isCustomCourse || it.customCategory == "lab") },
        exams = activeCells.count { it.isExam },
        personal = activeCells.count { !it.isExam && it.isCustomCourse && it.customCategory != "lab" },
        inactive = inactiveCount, cancelled = cancelledCount
    )
    val addPeriod = remember(activeCells, ranges) {
        DayAgendaPolicy.firstFreeSlot(
            CombineSlots.map { DayAgendaPolicy.range(it.start, it.end) },
            activeCells.map { ranges[it] },
            activeCells.filter { ranges[it] == null }.mapTo(mutableSetOf()) { it.sectionIndex }
        ) ?: 1
    }

    val english = isEnglish()
    val dateLabel = remember(date, day, english) {
        val dayText = AppLocale.weekdayShort(day, english)
        if (date != null) {
            if (english) "${date.format(DateTimeFormatter.ISO_LOCAL_DATE)} · $dayText"
            else "${date.format(AgendaMonthDayFormatter)} · $dayText"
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

    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val layout = DayAgendaPolicy.layout((maxWidth.value - 28f).coerceAtLeast(0f), fontScale)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp)
                .padding(top = 12.dp, bottom = LocalBottomContentInset.current + 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        // A single context header. Empty agenda already has an add action below.
        AgendaHeader(dateLabel, isToday, summaryText, showAdd = dayCells.isNotEmpty(), compact = layout.inlineTime) {
            onQuickAdd(day, addPeriod)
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
                        text = if (isToday) L("今天没有安排课程", "No classes today") else L("这一天没有安排课程", "No classes on this day"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = L("可以添加实验课或个人日程。", "You can add a lab or personal event."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = AppShapes.Pill,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(AppShapes.Pill)
                            .heightIn(min = 48.dp)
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
                                text = L("添加实验 / 个人日程", "Add Lab / Event"),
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
                    val timeStatus = DayAgendaPolicy.phase(ranges[cell], nowMinutes,
                        nextUpcomingStart, isToday && (!cell.isExam || date != null), active && !cell.isMovedOut)
                    val isLast = index == dayCells.lastIndex

                    DayAgendaTimelineRow(
                        cell = cell,
                        range = ranges[cell],
                        layout = layout,
                        active = active,
                        timeStatus = timeStatus,
                        isDark = isDark,
                        isLast = isLast,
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
private fun AgendaHeader(dateLabel: String, today: Boolean, summary: String, showAdd: Boolean,
                         compact: Boolean, onAdd: () -> Unit) {
    @Composable fun Title(modifier: Modifier = Modifier) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(dateLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (today) {
                    Surface(shape = AppShapes.Pill, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(L("今天", "Today"), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                }
            }
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    @Composable fun Add(modifier: Modifier = Modifier) {
        Surface(shape = AppShapes.Pill, color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = modifier.clip(AppShapes.Pill).heightIn(min = 48.dp).clickable(onClick = onAdd)) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Default.Add, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(15.dp))
                Text(L("添加", "Add"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
    }
    if (compact) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Title()
            if (showAdd) Add(Modifier.align(Alignment.End))
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Title(Modifier.weight(1f))
            if (showAdd) Add()
        }
    }
}

@Composable
private fun DayAgendaTimelineRow(
    cell: TimetableCell,
    range: DayAgendaPolicy.Range?,
    layout: DayAgendaPolicy.Layout,
    active: Boolean,
    timeStatus: DayAgendaPolicy.Phase,
    isDark: Boolean,
    isLast: Boolean,
    selectedForReschedule: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val contextLabel = when {
        cell.isExam -> L("考试", "Exam")
        cell.customStartTime.isNotBlank() || cell.customTimeText.isNotBlank() -> L("实际时段", "Custom")
        else -> L("第${cell.sectionIndex}大节", "Block ${cell.sectionIndex}")
    }
    val timeColor = when (timeStatus) {
        DayAgendaPolicy.Phase.ONGOING -> MaterialTheme.colorScheme.primary
        DayAgendaPolicy.Phase.FINISHED -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    val dotColor = when (timeStatus) {
        DayAgendaPolicy.Phase.ONGOING -> MaterialTheme.colorScheme.primary
        DayAgendaPolicy.Phase.UPCOMING -> MaterialTheme.colorScheme.tertiary
        DayAgendaPolicy.Phase.FINISHED -> MaterialTheme.colorScheme.outlineVariant
        DayAgendaPolicy.Phase.NONE -> if (active && !cell.isMovedOut) MaterialTheme.colorScheme.primary.copy(alpha = .55f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)
    }
    val lineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .4f)
    @Composable fun TimeLabel(modifier: Modifier = Modifier, inline: Boolean) {
        Column(modifier.padding(top = if (inline) 0.dp else 6.dp),
            horizontalAlignment = if (inline) Alignment.Start else Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val timeLabel = when {
                range == null && inline -> L("时间待定", "TBA")
                range == null -> L("时间\n待定", "TBA")
                inline -> "${range.startLabel}–${range.endLabel}"
                else -> range.startLabel
            }
            Text(timeLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                color = timeColor, textAlign = if (inline) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.End)
            if (!inline && range != null) Text(range.endLabel, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(contextLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    @Composable fun Card() {
        if (cell.isMovedOut) MovedOutAgendaCard(cell = cell, onClick = onClick)
        else ActiveAgendaCard(cell = cell, active = active, timeStatus = timeStatus, isDark = isDark,
            selectedForReschedule = selectedForReschedule,
            layout = layout, onClick = onClick, onLongClick = onLongClick)
    }

    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!layout.inlineTime) TimeLabel(Modifier.width(layout.timeColumnWidth.dp), inline = false)
        Column(Modifier.width(12.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(10.dp))
            Box(Modifier.size(if (timeStatus == DayAgendaPolicy.Phase.ONGOING) 12.dp else 10.dp)
                .clip(CircleShape)
                .background(if (timeStatus == DayAgendaPolicy.Phase.UPCOMING) Color.Transparent else dotColor)
                .then(if (timeStatus == DayAgendaPolicy.Phase.UPCOMING) Modifier.border(2.5.dp, dotColor, CircleShape)
                    else if (timeStatus == DayAgendaPolicy.Phase.ONGOING)
                        Modifier.border(2.dp, MaterialTheme.colorScheme.primaryContainer, CircleShape)
                    else Modifier))
            if (!isLast) Box(Modifier.padding(top = 4.dp).width(2.dp).weight(1f).background(lineColor))
        }
        Column(Modifier.weight(1f).padding(bottom = 2.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (layout.inlineTime) TimeLabel(inline = true)
            Card()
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
                    text = L("已调出至 ${cell.movedToLabel}", "Moved to ${cell.movedToLabel}"),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = cell.courseName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textDecoration = TextDecoration.LineThrough
            )
        }
        Text(
            text = L("管理", "Manage"),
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
    timeStatus: DayAgendaPolicy.Phase,
    isDark: Boolean,
    selectedForReschedule: Boolean,
    layout: DayAgendaPolicy.Layout,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val key = remember(cell) {
        CourseColorPalette.keyOf(cell.courseName, cell.courseSeq, cell.courseId, cell.id)
    }
    val colors = remember(key, isDark, active) {
        CourseColorPalette.cardColors(key = key, dark = isDark, muted = !active)
    }
    // Finished and inactive entries are identified by their label, not faint text.
    // The neutral muted card already communicates non-current courses.
    val textColor = if (active) colors.content else MaterialTheme.colorScheme.onSurface

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AgendaCardShape)
            .background(colors.container)
            .then(
                when {
                    selectedForReschedule -> Modifier.border(2.dp, MaterialTheme.colorScheme.primary, AgendaCardShape)
                    timeStatus == DayAgendaPolicy.Phase.ONGOING -> Modifier.border(1.5.dp, colors.accent, AgendaCardShape)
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
        val badgeText = when {
            cell.isCancelled -> L("已取消", "Cancelled")
            timeStatus == DayAgendaPolicy.Phase.ONGOING -> if (cell.isExam) L("考试中", "In Exam") else L("上课中", "Now")
            timeStatus == DayAgendaPolicy.Phase.UPCOMING -> if (cell.isExam) L("即将开考", "Next") else L("即将开始", "Next")
            timeStatus == DayAgendaPolicy.Phase.FINISHED -> L("已结束", "Ended")
            cell.customCategory == "lab" -> L("实验", "Lab")
            cell.isCustomCourse -> L("自定", "Custom")
            cell.isRescheduled -> L("调课", "Moved")
            !active -> L("非本周", "Other wk")
            else -> ""
        }
        @Composable fun Title(modifier: Modifier = Modifier) {
            Text(cell.courseName, modifier = modifier, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, color = textColor)
        }
        @Composable fun Badge() {
            if (badgeText.isEmpty()) return
            val badgeBg = when (timeStatus) {
                DayAgendaPolicy.Phase.ONGOING -> MaterialTheme.colorScheme.primary
                DayAgendaPolicy.Phase.UPCOMING -> colors.accent.copy(alpha = .22f)
                else -> textColor.copy(alpha = .12f)
            }
            val badgeFg = if (timeStatus == DayAgendaPolicy.Phase.ONGOING) MaterialTheme.colorScheme.onPrimary else textColor
            Surface(shape = AppShapes.Pill, color = badgeBg) {
                Text(badgeText, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                    color = badgeFg, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
            }
        }
        if (layout.stackTitle) {
            Title()
            Badge()
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                Title(Modifier.weight(1f))
                Badge()
            }
        }

        // Exams have an exam property, not a teacher. Location is the most useful field.
        val place = cell.location.ifBlank { if (cell.isExam) L("考场待定", "Room TBA") else L("地点待定", "Room TBA") }
        val teacher = cell.teacher.takeIf { !cell.isExam && it.isNotBlank() }
        val stackInfo = layout.stackInfo || place.length > 14 || (teacher?.length ?: 0) > 8
        @Composable fun Info(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
            Row(modifier, verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(icon, contentDescription = null, tint = textColor,
                    modifier = Modifier.padding(top = 2.dp).size(14.dp))
                Text(text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium,
                    color = textColor.copy(alpha = .94f), modifier = Modifier.weight(1f))
            }
        }
        if (teacher == null || stackInfo) {
            Info(Icons.Default.LocationOn, place, Modifier.fillMaxWidth())
            if (teacher != null) Info(Icons.Default.Person, teacher, Modifier.fillMaxWidth())
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Info(Icons.Default.LocationOn, place, Modifier.weight(1.5f))
                Info(Icons.Default.Person, teacher, Modifier.weight(1f))
            }
        }

        val meta = if (cell.isExam) cell.examProperty.trim().takeIf { it.isNotBlank() && it != "正常考试" }.orEmpty()
        else listOf(cell.weeks, cell.note).filter { it.isNotBlank() }.distinct().joinToString(" · ")
        if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.labelSmall,
            color = textColor.copy(alpha = .94f))
    }
}
