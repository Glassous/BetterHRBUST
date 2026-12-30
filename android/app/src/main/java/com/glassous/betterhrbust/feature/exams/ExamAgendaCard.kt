package com.glassous.betterhrbust.feature.exams

import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.glescompose.glass.SheetGlassSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.time.LocalDateTime
import java.time.ZoneId

private val ExamCampusZone = ZoneId.of("Asia/Shanghai")

/** Both exam screens update visible countdowns as time passes without re-fetching data. */
@Composable
internal fun rememberExamAgenda(exams: List<ExamItem>): List<ExamAgendaItem> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(
        initialValue = LocalDateTime.now(ExamCampusZone),
        key1 = lifecycle
    ) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                value = LocalDateTime.now(ExamCampusZone)
                delay(60_000L - (System.currentTimeMillis() % 60_000L))
            }
        }
    }
    return remember(exams, now) {
        ExamAgendaPolicy.present(exams, now) { raw ->
            AcademicParsers.parseExamDateTime(raw)?.let { ExamTiming(it.date, it.start, it.end) }
        }
    }
}

@Composable
internal fun ExamAgendaItem.localizedStatusLabel(): String = when (phase) {
    ExamPhase.UNSCHEDULED -> L("时间待定", "Time TBA")
    ExamPhase.RUNNING -> L("考试中", "In Progress")
    ExamPhase.TODAY -> L("今天", "Today")
    ExamPhase.UPCOMING -> L("$countdownDays 天后", "In $countdownDays days")
    ExamPhase.FINISHED -> L("已结束", "Finished")
}

@Composable
internal fun ExamAgendaCard(
    item: ExamAgendaItem,
    showHistoryDetails: Boolean,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val urgent = item.urgent && !showHistoryDetails
    val content = when {
        urgent -> cs.onErrorContainer
        item.finished -> cs.onSurfaceVariant
        else -> cs.onSurface
    }
    val container = when {
        urgent -> cs.errorContainer
        item.finished -> cs.surfaceContainerLow
        else -> defaultTonalCardColor()
    }
    SheetGlassSurface(
        shape = AppShapes.BentoCard,
        color = container,
        contentColor = content,
        modifier = modifier.fillMaxWidth()
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().clip(AppShapes.BentoCard)) {
            val exam = item.exam
            val corner = remember(exam.courseId, exam.courseName, exam.time) {
                ("${exam.courseId}_${exam.courseName}_${exam.time}".hashCode() and Int.MAX_VALUE) % 4
            }
            val onStart = corner == 0 || corner == 2
            val onTop = corner < 2
            val countdown = !showHistoryDetails && maxWidth >= 250.dp
            if (countdown) {
                val bleedX = 44.dp
                val bleedY = 30.dp
                val alignment = when (corner) {
                    0 -> Alignment.TopStart
                    1 -> Alignment.TopEnd
                    2 -> Alignment.BottomStart
                    else -> Alignment.BottomEnd
                }
                val badgeColor = if (urgent) cs.error.copy(alpha = .18f) else cs.primaryContainer.copy(alpha = .78f)
                val badgeText = if (urgent) cs.error else cs.onPrimaryContainer
                Box(
                    modifier = Modifier
                        .align(alignment)
                        .offset(x = if (onStart) -bleedX else bleedX, y = if (onTop) -bleedY else bleedY)
                        .size(156.dp)
                        .clip(AppShapes.CookieBadge)
                        .background(badgeColor)
                        .padding(
                            start = if (onStart) bleedX else 0.dp,
                            end = if (onStart) 0.dp else bleedX,
                            top = if (onTop) bleedY else 0.dp,
                            bottom = if (onTop) 0.dp else bleedY
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.phase == ExamPhase.UPCOMING) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(item.countdownDays.toString(), fontSize = 38.sp, lineHeight = 40.sp,
                                fontWeight = FontWeight.ExtraBold, color = badgeText)
                            Text(L("天后", "days"), color = badgeText.copy(alpha = .85f),
                                fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Text(
                            item.localizedStatusLabel(),
                            color = badgeText,
                            fontSize = if (item.phase == ExamPhase.TODAY) 28.sp else 14.sp,
                            fontWeight = if (item.phase == ExamPhase.TODAY) FontWeight.ExtraBold else FontWeight.Bold
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(
                    start = if (countdown && onStart) 118.dp else 18.dp,
                    end = if (countdown && !onStart) 118.dp else 18.dp,
                    top = 18.dp,
                    bottom = 18.dp
                ),
                verticalArrangement = Arrangement.spacedBy(if (showHistoryDetails) 6.dp else 0.dp)
            ) {
                if (showHistoryDetails) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ExamTitle(item, content, Modifier.weight(1f))
                        ExamStatusLabel(item)
                    }
                } else {
                    Text(
                        text = item.exam.courseName.ifBlank { L("未命名考试", "Untitled Exam") },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = content,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!countdown) {
                        Spacer(Modifier.height(6.dp))
                        ExamStatusLabel(item)
                    }
                    Spacer(Modifier.height(12.dp))
                }
                val iconColor = if (showHistoryDetails) content.copy(alpha = .8f)
                    else if (urgent) content else cs.primary
                val labelColor = if (showHistoryDetails) content else content.copy(alpha = .9f)
                val time = item.timeLabel ?: if (showHistoryDetails) null else L("时间待定", "Time TBA")
                time?.let { ExamSupportingLine(Icons.Default.CalendarMonth, it, labelColor, iconColor) }
                if (!showHistoryDetails) Spacer(Modifier.height(6.dp))
                ExamSupportingLine(Icons.Default.Place, item.locationLabel, labelColor, iconColor,
                    if (showHistoryDetails) FontWeight.Normal else FontWeight.Medium)
                item.historicalDetail?.let {
                    if (!showHistoryDetails) Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.labelMedium,
                        color = content.copy(alpha = if (showHistoryDetails) .8f else .72f))
                }
            }
        }
    }
}

@Composable
private fun ExamTitle(item: ExamAgendaItem, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Text(
        text = item.exam.courseName.ifBlank { L("未命名考试", "Untitled Exam") },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = color,
        modifier = modifier
    )
}

@Composable
private fun ExamStatusLabel(item: ExamAgendaItem) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when {
        item.finished || item.phase == ExamPhase.UNSCHEDULED -> cs.surfaceContainerHigh to cs.onSurfaceVariant
        item.urgent -> cs.errorContainer to cs.onErrorContainer
        else -> cs.secondaryContainer to cs.onSecondaryContainer
    }
    Surface(shape = AppShapes.Pill, color = bg, contentColor = fg) {
        Text(
            item.localizedStatusLabel(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun ExamSupportingLine(
    icon: ImageVector,
    label: String,
    color: androidx.compose.ui.graphics.Color,
    iconColor: androidx.compose.ui.graphics.Color,
    fontWeight: FontWeight = FontWeight.Normal
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            icon, contentDescription = null,
            tint = iconColor,
            modifier = Modifier.padding(top = 2.dp).size(16.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = fontWeight,
            color = color,
            modifier = Modifier.weight(1f)
        )
    }
}
