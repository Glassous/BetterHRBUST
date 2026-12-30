package com.glassous.betterhrbust.feature.scores

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.model.ScoreStats
import com.glassous.betterhrbust.core.ui.components.MetricPill
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.StatEntry
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.util.GpaCalculator
import com.glassous.glescompose.motion.pressClickable
import java.util.Locale

@Composable
internal fun ScoreStateCard(
    title: String,
    detail: String?,
    busy: Boolean,
    action: String?,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    TonalSurfaceCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            if (!detail.isNullOrBlank() && !busy) Text(detail, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (action != null && !busy) TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScoreOverviewCard(
    overview: ScoreOverviewValues,
    stats: ScoreStats?,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    TonalSurfaceCard(
        modifier = modifier, shape = AppShapes.Hero,
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("学业概览", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.CenterVertically))
                TextButton(onClick = onToggle, modifier = Modifier.align(Alignment.CenterVertically),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                    Text(if (expanded) "收起统计说明" else "统计与自检")
                    Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        null, modifier = Modifier.size(16.dp))
                }
            }
            ScoreStatGrid(listOf(
                StatEntry("GPA", overview.gpa, if (overview.gpa == "—") colors.onSurfaceVariant else colors.primary),
                StatEntry("均分", overview.average),
                StatEntry("已获/统计学分", overview.credits),
                StatEntry("未通过", overview.failed,
                    if (overview.failed != "—" && (stats?.failedCount ?: 0) > 0) colors.error else colors.onSurface)
            ))
            // The actual calculator uses requiredCourses for these four values.
            // Other course scopes belong to the expanded degree section.
            Text("必修课统计 · 补考/重修合并",
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            if (overview.pendingCount > 0) Text("${overview.pendingCount} 门待确定，结果可能变化",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HorizontalDivider(color = colors.outlineVariant)
                    Text(GpaCalculator.STATS_SCOPE_NOTE, style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant)
                    FeatureAlgorithmRow(
                        title = "学位绩点自检",
                        value = stats?.degree?.takeIf { overview.degreeQualified != null }
                            ?.let { String.format(Locale.ROOT, "%.2f", it.gpa) } ?: "—",
                        qualified = overview.degreeQualified,
                        detail = stats?.degree?.let { "门槛 ${it.threshold} · E 类最高 1 门 + 剩余 A–E 类最高 1 门" }
                            ?: "暂无可计算成绩"
                    )
                    FeatureAlgorithmRow(
                        title = "推免条件自检",
                        value = stats?.recommend?.takeIf { it.courseCount > 0 }
                            ?.let { "${it.retakeCount}/${it.retakeLimit}" } ?: "—",
                        qualified = overview.recommendQualified,
                        detail = stats?.recommend?.let {
                            val result = when {
                                it.courseCount == 0 -> "暂无必修成绩记录"
                                it.allPassed == false -> "存在未通过的必修成绩"
                                overview.recommendQualified == null -> "仍有必修成绩待确定"
                                else -> "现有必修成绩均通过"
                            }
                            "补考 + 重修累计上限 ${it.retakeLimit} 门 · $result"
                        } ?: "暂无必修成绩记录"
                    )
                    FeatureAlgorithmRow(
                        title = "学业风险预警",
                        value = stats?.risk?.takeIf { overview.riskClear != null }?.label ?: "—",
                        qualified = overview.riskClear,
                        detail = stats?.risk?.takeIf { overview.riskClear != null }?.description
                            ?: "暂无明确的必修成绩"
                    )
                }
            }
        }
    }
}

@Composable
private fun ScoreStatGrid(entries: List<StatEntry>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = ScorePresentation.statColumns(maxWidth.value, LocalDensity.current.fontScale)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            entries.chunked(columns).forEach { cells ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    cells.forEach { entry ->
                        Column(Modifier.weight(1f)) {
                            Text(entry.value, style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold, color = if (entry.valueColor == Color.Unspecified)
                                    MaterialTheme.colorScheme.onSurface else entry.valueColor)
                            Text(entry.label, style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    repeat(columns - cells.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeatureAlgorithmRow(title: String, value: String, qualified: Boolean?, detail: String) {
    val colors = MaterialTheme.colorScheme
    val status = when (qualified) {
        true -> "当前条件符合"
        false -> "需关注"
        null -> "待确定"
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.CenterVertically))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                color = when (qualified) {
                    true -> colors.primary
                    false -> colors.error
                    null -> colors.onSurfaceVariant
                }, modifier = Modifier.align(Alignment.CenterVertically))
            MetricPill(status,
                if (qualified == false) colors.errorContainer else colors.secondaryContainer,
                if (qualified == false) colors.onErrorContainer else colors.onSecondaryContainer,
                modifier = Modifier.align(Alignment.CenterVertically))
        }
        Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScoreCourseCard(
    item: ScoreItem,
    recordCount: Int,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val status = ScorePresentation.phase(item)
    val container by animateColorAsState(
        if (selected) colors.primaryContainer else defaultTonalCardColor(),
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(), label = "scoreSelection"
    )
    Card(
        modifier = modifier.fillMaxWidth().pressClickable(pressedScale = 0.985f, onClick = onClick),
        shape = AppShapes.BentoCard,
        colors = CardDefaults.cardColors(containerColor = container,
            contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
            val stack = ScorePresentation.stackCard(maxWidth.value, LocalDensity.current.fontScale)
            val grade: @Composable () -> Unit = {
                Text(
                    ScorePresentation.displayScore(item), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = when (status) {
                        ScorePhase.FAILED -> colors.error
                        ScorePhase.PENDING -> colors.onSurfaceVariant
                        ScorePhase.PASSED -> if (selected) colors.onPrimaryContainer else colors.primary
                    }
                )
            }
            val title: @Composable (Modifier) -> Unit = { m ->
                Text(item.courseName.ifBlank { "未命名课程" }, modifier = m,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            val badges: @Composable () -> Unit = {
                if (status != ScorePhase.PASSED) MetricPill(status.label,
                    if (status == ScorePhase.FAILED) colors.errorContainer else colors.surfaceContainerHigh,
                    if (status == ScorePhase.FAILED) colors.onErrorContainer else colors.onSurfaceVariant)
                if (recordCount > 1) MetricPill("$recordCount 条记录合并", colors.secondaryContainer, colors.onSecondaryContainer)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (stack) {
                    title(Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.align(Alignment.CenterVertically)) { grade() }
                        badges()
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
                        title(Modifier.weight(1f))
                        Box(Modifier.widthIn(max = 112.dp)) { grade() }
                    }
                    if (status != ScorePhase.PASSED || recordCount > 1) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)) { badges() }
                    }
                }
                Text(
                    listOf(GpaCalculator.semesterLabel(item.year,item.term),item.property.trim(),
                        "${ScorePresentation.credit(item.credit)} 学分")
                        .filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
                )
            }
        }
    }
}
