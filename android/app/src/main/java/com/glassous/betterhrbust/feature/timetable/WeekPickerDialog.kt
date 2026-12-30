package com.glassous.betterhrbust.feature.timetable

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.glass.SheetGlassSurface
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import com.glassous.glescompose.glass.sheetInnerGlass
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.ui.theme.AppShapes

/** 每行展示的周次数量（5 列，增大单手点击热区）。 */
private const val WeeksPerRow = 5

/**
 * 教学周选择底部面板：
 * 5 列 M3E 质感网格排列，提供一键「回到本周」快捷按钮与清晰选中态。
 */
@Composable
internal fun WeekPickerSheet(
    selectedWeek: Int,
    currentWeek: Int,
    maxTeachingWeek: Int,
    calendarKnown: Boolean,
    semesterLabel: String? = null,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    FloatingBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberFloatingBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = handleTopInset, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = L("选择教学周", "Select Week"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (calendarKnown) {
                            listOfNotNull(semesterLabel, L("共 $maxTeachingWeek 周", "$maxTeachingWeek wks"), L("当前第 $currentWeek 周", "Now Week $currentWeek"))
                                .joinToString(" · ")
                        } else {
                            listOfNotNull(semesterLabel, L("校历待确认", "Calendar TBD"), L("暂列 $maxTeachingWeek 周", "$maxTeachingWeek wks shown"))
                                .joinToString(" · ")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (showReturnToCurrentWeek(selectedWeek, currentWeek, maxTeachingWeek)) {
                    SheetGlassSurface(
                        shape = AppShapes.Pill,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        glassAlpha = 0.60f,
                        modifier = Modifier
                            .clip(AppShapes.Pill)
                            .clickable { onSelect(currentWeek) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Today,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = L("回到本周", "This Week"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                (1..maxTeachingWeek).chunked(WeeksPerRow).forEach { rowWeeks ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowWeeks.forEach { week ->
                            WeekChip(
                                week = week,
                                isSelected = week == selectedWeek,
                                isCurrent = week == currentWeek,
                                onClick = { onSelect(week) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(WeeksPerRow - rowWeeks.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekChip(
    week: Int,
    isSelected: Boolean,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val container by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.primary
            isCurrent -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        label = "weekChipContainer"
    )
    val content = when {
        isSelected -> MaterialTheme.colorScheme.onPrimary
        isCurrent -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val chipShape = RoundedCornerShape(16.dp)

    Column(
        modifier = modifier
            .sheetInnerGlass(
                shape = chipShape,
                tintColor = container,
                alpha = if (isSelected) 0.72f else if (isCurrent) 0.60f else null
            )
            .clip(chipShape)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = "$week",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (isSelected || isCurrent) FontWeight.Bold else FontWeight.Medium,
            color = content
        )
        Text(
            text = if (isCurrent) L("本周", "Now") else L("周", "Week"),
            style = MaterialTheme.typography.labelSmall,
            color = when {
                isCurrent -> content.copy(alpha = 0.9f)
                isSelected -> content.copy(alpha = 0.75f)
                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
            }
        )
    }
}
