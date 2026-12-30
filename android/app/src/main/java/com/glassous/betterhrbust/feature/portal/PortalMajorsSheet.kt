package com.glassous.betterhrbust.feature.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.FloatingSheetSectionPosition
import com.glassous.betterhrbust.core.ui.components.MetricPill
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.theme.AppShapes

/**
 * 专业设置（2025）浮层。
 *
 * 门户原栏目只有一张整表截图，没有结构化数据；这里用随包内置的转录数据渲染真表格，
 * 避免依赖图片代理，也让「专业代码 / 类别 / 建设成果」可被检索与横向比对。
 */
@Composable
internal fun PortalMajorsSheet(onDismiss: () -> Unit) {
    FloatingBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = defaultTonalCardColor()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = handleTopInset, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricPill(
                text = Majors2025.UPDATED_TAG,
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Text(
                text = Majors2025.TITLE,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricPill(
                    text = L("${Majors2025.TOTAL} 个专业", "${Majors2025.TOTAL} majors"),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                MetricPill(
                    text = L("${Majors2025.HONORED} 项建设成果", "${Majors2025.HONORED} honors"),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
                MetricPill(
                    text = L("${Majors2025.DISCIPLINES} 个学科门类", "${Majors2025.DISCIPLINES} disciplines"),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            MajorsTable()

            Text(
                text = L("建设成果符号含义", "Honor Symbols"),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // 每行 2 条图例，避免长文案把横向空间挤满
                Majors2025.honorLegend.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { (symbol, label) ->
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                            ) {
                                Text(
                                    text = symbol,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .width(18.dp)
                                        .clip(AppShapes.BentoTag)
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            Text(
                text = L("数据转录自教务处门户「专业设置」栏目 2025 年发布的整表图片，以官网为准。", "Transcribed from the 2025 official major directory image. Refer to the university website."),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MajorsTable() {
    val border = MaterialTheme.colorScheme.outlineVariant
    val english = isEnglish()
    val columns = if (english) listOf<Pair<String, Dp>>(
        "#" to 44.dp,
        "College" to 168.dp,
        "Code" to 96.dp,
        "Major" to 216.dp,
        "Category" to 132.dp,
        "Field" to 64.dp,
        "Year" to 56.dp,
        "Honors" to 132.dp
    ) else listOf<Pair<String, Dp>>(
        "序号" to 44.dp,
        "学院" to 168.dp,
        "专业代码" to 96.dp,
        "专业名称" to 216.dp,
        "类别" to 132.dp,
        "门类" to 64.dp,
        "设立" to 56.dp,
        "建设成果" to 132.dp
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .clip(AppShapes.InnerCard)
            .border(1.dp, border, AppShapes.InnerCard)
    ) {
        Row(modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            columns.forEach { (label, width) ->
                MajorsCell(text = label, width = width, border = border, header = true)
            }
        }
        for ((index, row) in Majors2025.rows.withIndex()) {
            HorizontalDivider(color = border, thickness = 0.5.dp)
            Row(
                modifier = Modifier.background(
                    if (index % 2 == 1) {
                        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.4f)
                    } else {
                        Color.Transparent
                    }
                )
            ) {
                MajorsCell(row.no.toString(), columns[0].second, border)
                MajorsCell(row.college, columns[1].second, border)
                MajorsCell(row.code, columns[2].second, border, mono = true)
                MajorsCell(row.name, columns[3].second, border)
                MajorsCell(row.category, columns[4].second, border)
                MajorsCell(row.discipline, columns[5].second, border)
                MajorsCell(row.year, columns[6].second, border, mono = true)
                MajorsCell(row.honors.ifBlank { "—" }, columns[7].second, border, accent = row.honors.isNotBlank())
            }
        }
    }
}

@Composable
private fun MajorsCell(
    text: String,
    width: Dp,
    border: Color,
    header: Boolean = false,
    mono: Boolean = false,
    accent: Boolean = false
) {
    Box(
        modifier = Modifier
            .width(width)
            .border(0.5.dp, border)
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        Text(
            text = text,
            style = if (header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
            fontFamily = if (mono) FontFamily.Monospace else null,
            fontWeight = if (header) FontWeight.Medium else FontWeight.Normal,
            color = when {
                header -> MaterialTheme.colorScheme.onSurfaceVariant
                accent -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurface
            }
        )
    }
}
