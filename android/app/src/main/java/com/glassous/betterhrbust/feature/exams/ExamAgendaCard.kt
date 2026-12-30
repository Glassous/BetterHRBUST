package com.glassous.betterhrbust.feature.exams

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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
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
internal fun ExamAgendaCard(
    item: ExamAgendaItem,
    showHistoryDetails: Boolean,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val content = if (item.finished) cs.onSurfaceVariant else cs.onSurface
    val container = if (item.finished) cs.surfaceContainerLow else defaultTonalCardColor()
    SheetGlassSurface(
        shape = AppShapes.BentoCard,
        color = container,
        contentColor = content,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stacked = ExamAgendaPolicy.stackHeader(maxWidth.value, LocalDensity.current.fontScale)
                if (stacked) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExamTitle(item, content, Modifier.fillMaxWidth())
                        ExamStatusLabel(item)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        ExamTitle(item, content, Modifier.weight(1f))
                        ExamStatusLabel(item)
                    }
                }
            }
            item.timeLabel?.let {
                ExamSupportingLine(Icons.Default.CalendarMonth, it)
            }
            ExamSupportingLine(Icons.Default.Place, item.locationLabel)
            val details = if (showHistoryDetails) item.historicalDetail else item.primaryDetail
            details?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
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
            item.statusLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun ExamSupportingLine(icon: ImageVector, label: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            icon, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp).size(16.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}
