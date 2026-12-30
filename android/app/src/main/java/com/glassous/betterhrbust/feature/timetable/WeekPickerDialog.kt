package com.glassous.betterhrbust.feature.timetable

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.glass.SheetGlassSurface
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import com.glassous.glescompose.glass.sheetInnerGlass
import com.glassous.betterhrbust.core.ui.theme.AppShapes

/** 教学周选择底部面板：按可用宽度与字号调整列数，保留完整周次范围。 */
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
        sheetMaxWidth = 640.dp,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = handleTopInset, bottom = 20.dp)
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val fontScale = LocalDensity.current.fontScale
                val columns = weekPickerColumns(maxWidth.value, fontScale)
                val stackHeader = stackWeekPickerHeader(maxWidth.value, fontScale)
                val showReturn = showReturnToCurrentWeek(selectedWeek, currentWeek, maxTeachingWeek)
                val english = isEnglish()
                val description = if (calendarKnown) {
                    listOfNotNull(semesterLabel, L("共 $maxTeachingWeek 周", "$maxTeachingWeek wks"), L("当前第 $currentWeek 周", "Now Week $currentWeek"))
                } else {
                    listOfNotNull(semesterLabel, L("校历待确认", "Calendar TBD"), L("暂列 $maxTeachingWeek 周", "$maxTeachingWeek wks shown"))
                }.joinToString(" · ")
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (stackHeader) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            WeekPickerHeading(description)
                            if (showReturn) ReturnToCurrentWeek { onSelect(currentWeek) }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WeekPickerHeading(description, Modifier.weight(1f))
                            if (showReturn) ReturnToCurrentWeek { onSelect(currentWeek) }
                        }
                    }

                    Column(
                        modifier = Modifier.selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(WEEK_PICKER_GAP_DP.dp)
                    ) {
                        weekPickerRows(maxTeachingWeek, columns).forEach { rowWeeks ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(WEEK_PICKER_GAP_DP.dp)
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
                                repeat(columns - rowWeeks.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekPickerHeading(description: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = L("选择教学周", "Select Week"),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ReturnToCurrentWeek(onClick: () -> Unit) {
    SheetGlassSurface(
        shape = AppShapes.Pill,
        color = MaterialTheme.colorScheme.primaryContainer,
        glassAlpha = 0.60f,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(AppShapes.Pill)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Today,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = L("回到本周", "This Week"),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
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
    val english = isEnglish()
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
    val titleLineHeight = MaterialTheme.typography.titleMedium.lineHeight
    val labelLineHeight = MaterialTheme.typography.labelSmall.lineHeight
    val minChipHeight = with(LocalDensity.current) {
        maxOf(56.dp, titleLineHeight.toDp() + labelLineHeight.toDp() + 16.dp)
    }

    Column(
        modifier = modifier
            .sheetInnerGlass(
                shape = chipShape,
                tintColor = container,
                alpha = if (isSelected) 0.72f else if (isCurrent) 0.60f else null
            )
            .heightIn(min = minChipHeight)
            .clip(chipShape)
            .then(
                if (isSelected) Modifier.border(2.dp, content.copy(alpha = 0.75f), chipShape)
                else Modifier
            )
            .selectable(selected = isSelected, onClick = onClick, role = Role.RadioButton)
            .semantics {
                contentDescription = AppLocale.weekLabel(week, english) + if (isCurrent) (if (english) ", current week" else "，本周") else ""
            }
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "$week",
            modifier = Modifier.clearAndSetSemantics {},
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (isSelected || isCurrent) FontWeight.Bold else FontWeight.Medium,
            color = content
        )
        if (isCurrent) {
            Text(
                text = L("本周", "Now"),
                modifier = Modifier.clearAndSetSemantics {},
                style = MaterialTheme.typography.labelSmall,
                color = content
            )
        }
    }
}
