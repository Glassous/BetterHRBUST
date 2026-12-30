package com.glassous.betterhrbust.feature.timetable

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.core.model.CustomCourseEntry
import com.glassous.betterhrbust.core.model.RescheduleSourceMatch
import com.glassous.betterhrbust.core.model.TimetableRescheduleEntry
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.FloatingSheetValue
import com.glassous.glescompose.sheet.FloatingSheetSectionPosition
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.dialog.LocalLiquidGlassDialogDismiss
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.util.TimetableOverrides

/**
 * 添加 / 编辑实验课与自定义课程的底部面板。
 * 支持「选择第几节」与「自定义几点到几点」两种时间方式。
 */
@Composable
internal fun CustomCourseEditorSheet(
    initialEntry: CustomCourseEntry,
    isEditing: Boolean,
    maxTeachingWeek: Int,
    quickSuggestions: List<Pair<String, String>>,
    onSave: (CustomCourseEntry) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
    saving: Boolean = false
) {
    val latestSaving by rememberUpdatedState(saving)
    val sheetState = rememberFloatingBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { value -> value != FloatingSheetValue.Hidden || !latestSaving }
    )

    var category by rememberSaveable(initialEntry) { mutableStateOf(initialEntry.category.ifBlank { "lab" }) }
    var courseName by rememberSaveable(initialEntry) { mutableStateOf(initialEntry.courseName) }
    var location by rememberSaveable(initialEntry) { mutableStateOf(initialEntry.location) }
    var teacher by rememberSaveable(initialEntry) { mutableStateOf(initialEntry.teacher) }
    var note by rememberSaveable(initialEntry) { mutableStateOf(initialEntry.note) }
    var week by rememberSaveable(initialEntry) { mutableIntStateOf(initialEntry.week.coerceIn(1, maxTeachingWeek)) }
    var day by rememberSaveable(initialEntry) { mutableIntStateOf(initialEntry.day.coerceIn(1, 7)) }
    var timeMode by rememberSaveable(initialEntry) { mutableStateOf(initialEntry.timeMode.ifBlank { "slot" }) }
    var slotType by rememberSaveable(initialEntry) { mutableStateOf(initialEntry.slotType.ifBlank { "combine" }) }
    var slotPeriod by rememberSaveable(initialEntry) { mutableIntStateOf(initialEntry.slotPeriod.coerceAtLeast(1)) }
    var slotSpan by rememberSaveable(initialEntry) { mutableIntStateOf(initialEntry.slotSpan.coerceIn(1, 4)) }

    val defaultSlot = remember(initialEntry) {
        val list = if (initialEntry.slotType == "base") BaseSlots else CombineSlots
        list.getOrNull((initialEntry.slotPeriod - 1).coerceIn(0, list.lastIndex)) ?: CombineSlots[0]
    }
    var startTime by rememberSaveable(initialEntry) {
        mutableStateOf(initialEntry.startTime.ifBlank { defaultSlot.start })
    }
    var endTime by rememberSaveable(initialEntry) {
        mutableStateOf(initialEntry.endTime.ifBlank { defaultSlot.end })
    }

    var nameError by remember { mutableStateOf("") }
    var timeError by remember { mutableStateOf("") }
    var showWeekMenu by remember { mutableStateOf(false) }
    var editingTimeTarget by remember { mutableStateOf<String?>(null) } // "start" | "end" | null

    val english = isEnglish()
    val slots = if (slotType == "base") BaseSlots else CombineSlots

    FloatingBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = sheetState,
        sheetMaxWidth = 640.dp,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = handleTopInset, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = if (isEditing) L("编辑实验 / 自定义课程", "Edit Lab / Custom Class") else L("添加实验 / 自定义课程", "Add Lab / Custom Class"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )

            // 类型切换：实验课 / 自定义课程
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("lab" to L("实验课", "Lab"), "custom" to L("自定义课程", "Custom Class")).forEach { (value, label) ->
                    val selected = category == value
                    FilterChip(
                        enabled = !saving,
                        selected = selected,
                        onClick = { category = value },
                        label = { Text(label) },
                        leadingIcon = if (value == "lab") {
                            { Icon(Icons.Default.Science, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 快捷填入本学期课程 / 未排课课程
            if (!isEditing && quickSuggestions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = L("快捷填入本学期课程（可选）", "Quick fill from enrolled courses (optional)"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickSuggestions.forEach { (name, sugTeacher) ->
                            AssistChip(
                                enabled = !saving,
                                onClick = {
                                    courseName = name
                                    nameError = ""
                                    if (teacher.isBlank() && sugTeacher.isNotBlank()) {
                                        teacher = sugTeacher
                                    }
                                },
                                label = { Text(name, maxLines = 1) }
                            )
                        }
                    }
                }
            }

            OutlinedTextField(

                enabled = !saving,
                value = courseName,
                onValueChange = {
                    courseName = it
                    if (nameError.isNotEmpty() && it.isNotBlank()) nameError = ""
                },
                label = { Text(if (category == "lab") L("实验名称 *", "Lab Name *") else L("课程名称 *", "Title *")) },
                placeholder = { Text(if (category == "lab") L("如：大学物理实验（一）", "e.g. Physics Lab I") else L("如：学科竞赛培训", "e.g. Study Group")) },
                singleLine = true,
                isError = nameError.isNotEmpty(),
                supportingText = if (nameError.isNotEmpty()) {
                    { Text(nameError) }
                } else null,
                modifier = Modifier.fillMaxWidth()
            )

            // 周次与星期
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    OutlinedButton(
                        enabled = !saving,
                        onClick = { showWeekMenu = true },
                        shape = AppShapes.InnerCard
                    ) {
                        Text(AppLocale.weekLabel(week, english))
                    }
                    DropdownMenu(
                        expanded = showWeekMenu && !saving,
                        onDismissRequest = { showWeekMenu = false },
                        modifier = Modifier.heightIn(max = 280.dp)
                    ) {
                        (1..maxTeachingWeek).forEach { w ->
                            DropdownMenuItem(
                                text = { Text(AppLocale.weekLabel(w, english)) },
                                onClick = {
                                    week = w
                                    showWeekMenu = false
                                }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    (1..7).forEach { d ->
                        val selected = day == d
                        FilterChip(
                            enabled = !saving,
                            selected = selected,
                            onClick = { day = d },
                            label = { Text(if (english) AppLocale.weekdayShort(d, true) else DayShortNames[d - 1]) }
                        )
                    }
                }
            }

            // 时间安排方式：选择第几节 / 自定义几点到几点
            Surface(
                shape = AppShapes.InnerCard,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = L("时间安排", "Time"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("slot" to L("选择第几节", "By Period"), "custom" to L("自定义时间", "Custom Time")).forEach { (mode, label) ->
                            FilterChip(
                                enabled = !saving,
                                selected = timeMode == mode,
                                onClick = {
                                    timeMode = mode
                                    timeError = ""
                                },
                                label = { Text(label) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (timeMode == "slot") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                enabled = !saving,
                                selected = slotType == "combine",
                                onClick = {
                                    if (slotType != "combine") {
                                        slotType = "combine"
                                        slotPeriod = ((slotPeriod + 1) / 2).coerceIn(1, CombineSlots.size)
                                    }
                                },
                                label = { Text(L("按大节 (1-6)", "Block (1–6)")) }
                            )
                            FilterChip(
                                enabled = !saving,
                                selected = slotType == "base",
                                onClick = {
                                    if (slotType != "base") {
                                        slotType = "base"
                                        slotPeriod = ((slotPeriod - 1) * 2 + 1).coerceIn(1, BaseSlots.size)
                                    }
                                },
                                label = { Text(L("按小节 (1-12)", "Period (1–12)")) }
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            slots.forEach { slot ->
                                FilterChip(
                                    enabled = !saving,
                                    selected = slotPeriod == slot.period,
                                    onClick = { slotPeriod = slot.period },
                                    label = {
                                        Text(
                                            if (slotType == "combine") L("第${slot.period}大节 (${slot.start})", "B${slot.period} (${slot.start})")
                                            else L("第${slot.period}节 (${slot.start})", "P${slot.period} (${slot.start})")
                                        )
                                    }
                                )
                            }
                        }

                        if (slotType == "base") {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = L("连堂：", "Length: "),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                (1..4).forEach { span ->
                                    FilterChip(
                                        enabled = !saving,
                                        selected = slotSpan == span,
                                        onClick = { slotSpan = span },
                                        label = { Text(L("${span}节", "$span p")) }
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TimePickBox(
                                label = L("开始时间", "Start"),
                                timeText = startTime,
                                onClick = { editingTimeTarget = "start" },
                                enabled = !saving,
                                modifier = Modifier.weight(1f)
                            )
                            TimePickBox(
                                label = L("结束时间", "End"),
                                timeText = endTime,
                                onClick = { editingTimeTarget = "end" },
                                enabled = !saving,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (timeError.isNotEmpty()) {
                            Text(
                                text = timeError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        } else {
                            val anchor = TimetableOverrides.resolveCustomTimeAnchor(startTime, endTime)
                            Text(
                                text = L("将停靠在第 ${anchor.combineSection} 大节格，并保留显示 $startTime - $endTime", "Anchored at Block ${anchor.combineSection} · shows $startTime–$endTime"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            OutlinedTextField(

                enabled = !saving,
                value = location,
                onValueChange = { location = it },
                label = { Text(if (category == "lab") L("实验室 / 教室", "Lab / Room") else L("上课地点", "Location")) },
                placeholder = { Text(if (english) "e.g. West Building B304" else "如：西区实验楼 B304") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    enabled = !saving,
                    value = teacher,
                    onValueChange = { teacher = it },
                    label = { Text(L("指导教师", "Instructor")) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    enabled = !saving,
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(L("备注 / 分组", "Note / Group")) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isEditing) {
                    OutlinedButton(
                        enabled = !saving,
                        onClick = { onDelete(initialEntry.id) },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(L("删除", "Delete"))
                    }
                } else {
                    TextButton(enabled = !saving, onClick = { dismiss() }) { Text(L("取消", "Cancel")) }
                }

                Button(
                    enabled = !saving,
                    onClick = {
                        if (courseName.isBlank()) {
                            nameError = if (english) "Please enter a name" else "请填写实验或课程名称"
                            return@Button
                        }
                        if (timeMode == "custom") {
                            val s = TimetableOverrides.parseTimeToMinutes(startTime)
                            val e = TimetableOverrides.parseTimeToMinutes(endTime)
                            if (s == null || e == null || e <= s) {
                                timeError = if (english) "End time must be after start time" else "结束时间必须晚于开始时间"
                                return@Button
                            }
                        }
                        onSave(
                            TimetableOverrides.normalizeCustomCourse(
                                initialEntry.copy(
                                    category = category,
                                    courseName = courseName,
                                    location = location,
                                    teacher = teacher,
                                    week = week,
                                    day = day,
                                    timeMode = timeMode,
                                    slotType = slotType,
                                    slotPeriod = slotPeriod,
                                    slotSpan = slotSpan,
                                    startTime = startTime,
                                    endTime = endTime,
                                    note = note
                                )
                            )
                        )
                    }
                ) {
                    Text(if (saving) L("正在保存…", "Saving…") else if (isEditing) L("保存修改", "Save") else L("添加到课表", "Add to Timetable"))
                }
            }
        }
    }

    val activeTimeTarget = editingTimeTarget
    if (activeTimeTarget != null) {
        val currentText = if (activeTimeTarget == "start") startTime else endTime
        val mins = TimetableOverrides.parseTimeToMinutes(currentText) ?: (14 * 60)
        val pickerState = rememberTimePickerState(
            initialHour = mins / 60,
            initialMinute = mins % 60,
            is24Hour = true
        )
        LiquidGlassAlertDialog(
            onDismissRequest = { editingTimeTarget = null },
            title = { Text(if (activeTimeTarget == "start") L("选择开始时间", "Start Time") else L("选择结束时间", "End Time")) },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val formatted = "%02d:%02d".format(pickerState.hour, pickerState.minute)
                        if (activeTimeTarget == "start") startTime = formatted else endTime = formatted
                        timeError = ""
                        editingTimeTarget = null
                    }
                ) { Text(L("确定", "OK")) }
            },
            dismissButton = {
                TextButton(onClick = LocalLiquidGlassDialogDismiss.current) { Text(L("取消", "Cancel")) }
            }
        )
    }
}

@Composable
private fun TimePickBox(
    label: String,
    timeText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Column(
        modifier = modifier
            .clip(AppShapes.InnerCard)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.AccessTime,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = timeText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/**
 * 临时调课确认 / 编辑底部面板（支持同周及跨周调课）。
 * 强制校验调整后的位置（周次、星期、节次）与原位置不同，支持单独自定义教室、教师与备注。
 */
@Composable
internal fun RescheduleCourseSheet(
    sourceWeek: Int,
    initialTargetWeek: Int,
    maxTeachingWeek: Int,
    sectionMode: SectionMode,
    sourceMatch: RescheduleSourceMatch,
    existingId: String,
    initialTargetDay: Int,
    initialTargetPeriod: Int,
    initialLocation: String,
    initialTeacher: String,
    initialNote: String,
    onSave: (TimetableRescheduleEntry) -> Unit,
    onRestore: (String) -> Unit,
    onDismiss: () -> Unit,
    saving: Boolean = false
) {
    val latestSaving by rememberUpdatedState(saving)
    val sheetState = rememberFloatingBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { value -> value != FloatingSheetValue.Hidden || !latestSaving }
    )
    val english = isEnglish()
    val slots = slotsOf(sectionMode)

    var targetWeek by rememberSaveable(sourceMatch, initialTargetWeek) {
        mutableIntStateOf(initialTargetWeek.coerceIn(1, maxTeachingWeek))
    }
    var targetDay by rememberSaveable(sourceMatch, initialTargetDay) {
        mutableIntStateOf(initialTargetDay.coerceIn(1, 7))
    }
    var targetPeriod by rememberSaveable(sourceMatch, initialTargetPeriod, sectionMode) {
        mutableIntStateOf(initialTargetPeriod.coerceIn(1, slots.size))
    }
    var location by rememberSaveable(sourceMatch, initialLocation) { mutableStateOf(initialLocation) }
    var teacher by rememberSaveable(sourceMatch, initialTeacher) { mutableStateOf(initialTeacher) }
    var note by rememberSaveable(sourceMatch, initialNote) { mutableStateOf(initialNote) }

    val isPositionValid = TimetableOverrides.isDifferentRescheduleTarget(
        sourceMatch = sourceMatch,
        targetDay = targetDay,
        targetPeriod = targetPeriod,
        sectionMode = sectionMode,
        sourceWeek = sourceWeek,
        targetWeek = targetWeek
    )

    val originPeriod = if (sectionMode == SectionMode.BASE) {
        sourceMatch.originBaseSections.firstOrNull() ?: ((sourceMatch.originCombineSection - 1) * 2 + 1)
    } else {
        sourceMatch.originCombineSection
    }

    FloatingBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = sheetState,
        sheetMaxWidth = 640.dp,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = handleTopInset, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SwapHoriz,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = if (existingId.isNotEmpty()) L("修改临时调课", "Edit Reschedule") else L("确认临时调课", "Confirm Reschedule"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // 原排课对照卡
            Surface(
                shape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Top, insetPadding = 20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = sourceMatch.courseName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = AppShapes.Pill,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = if (targetWeek == sourceWeek) AppLocale.weekLabel(sourceWeek, english) else L("第 $sourceWeek → $targetWeek 周", "Week $sourceWeek → $targetWeek"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = L("原安排：第 $sourceWeek 周 ${TimetableOverrides.formatDaySectionLabel(sourceMatch.originDay, originPeriod, sectionMode)} · ${sourceMatch.originLocation.ifBlank { "待定" }}", "Original: Week $sourceWeek ${AppLocale.weekdayShort(sourceMatch.originDay, true)} ${if (sectionMode == SectionMode.BASE) "P" else "B"}$originPeriod · ${sourceMatch.originLocation.ifBlank { "TBA" }}"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 调整到周次（支持跨周）
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = L("调整到教学周", "Target Week"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    (1..maxTeachingWeek).forEach { w ->
                        FilterChip(
                            enabled = !saving,
                            selected = targetWeek == w,
                            onClick = { targetWeek = w },
                            label = {
                                Text(if (w == sourceWeek) L("第${w}周(原)", "W$w (orig)") else L("第${w}周", "W$w"))
                            }
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = L("调整到星期", "Target Day"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    (1..7).forEach { d ->
                        FilterChip(
                            enabled = !saving,
                            selected = targetDay == d,
                            onClick = { targetDay = d },
                            label = { Text(AppLocale.weekdayShort(d, english)) }
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (sectionMode == SectionMode.BASE) L("调整到第几小节", "Target Period") else L("调整到第几大节", "Target Block"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    slots.forEach { slot ->
                        FilterChip(
                            enabled = !saving,
                            selected = targetPeriod == slot.period,
                            onClick = { targetPeriod = slot.period },
                            label = {
                                Text(
                                    if (sectionMode == SectionMode.BASE) L("第${slot.period}节 (${slot.start})", "P${slot.period} (${slot.start})")
                                    else L("第${slot.period}大节 (${slot.start})", "B${slot.period} (${slot.start})")
                                )
                            }
                        )
                    }
                }
            }

            if (!isPositionValid) {
                Surface(
                    shape = AppShapes.InnerCard,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = L("调整后的课所在位置必须与原有位置不同，请选择其它星期或节次", "Choose a different day, period, or week than the original slot"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }

            OutlinedTextField(

                enabled = !saving,
                value = location,
                onValueChange = { location = it },
                label = { Text(L("调整后教室（可单独自定义）", "New Room (optional)")) },
                placeholder = { Text(L("留空则显示“待定”", "Leave blank for TBA")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    enabled = !saving,
                    value = teacher,
                    onValueChange = { teacher = it },
                    label = { Text(L("任课教师", "Instructor")) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    enabled = !saving,
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(L("调课备注", "Note")) },
                    placeholder = { Text(L("选填", "Optional")) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (existingId.isNotEmpty()) {
                    OutlinedButton(enabled = !saving, onClick = { onRestore(existingId) }) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(L("还原原排课", "Restore Original"))
                    }
                } else {
                    TextButton(enabled = !saving, onClick = { dismiss() }) { Text(L("取消", "Cancel")) }
                }

                Button(
                    enabled = isPositionValid && !saving,
                    onClick = {
                        val targetCombine = if (sectionMode == SectionMode.BASE) {
                            (targetPeriod + 1) / 2
                        } else {
                            targetPeriod
                        }
                        val targetBase = if (sectionMode == SectionMode.BASE) {
                            targetPeriod
                        } else {
                            (targetCombine - 1) * 2 + 1
                        }
                        onSave(
                            TimetableOverrides.normalizeReschedule(
                                TimetableRescheduleEntry(
                                    id = existingId,
                                    week = sourceWeek,
                                    targetWeek = targetWeek,
                                    sourceMatch = sourceMatch,
                                    targetDay = targetDay,
                                    targetSectionMode = if (sectionMode == SectionMode.BASE) "base" else "combine",
                                    targetCombineSection = targetCombine,
                                    targetBaseSection = targetBase,
                                    location = location,
                                    teacher = teacher,
                                    note = note
                                )
                            )
                        )
                    }
                ) {
                    Text(if (saving) L("正在保存…", "Saving…") else L("确认调课", "Confirm Move"))
                }
            }
        }
    }
}
