package com.glassous.betterhrbust.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import com.glassous.betterhrbust.R
import com.glassous.betterhrbust.core.util.LessonTemporalState
import com.glassous.betterhrbust.core.util.LessonTimelineBuilder
import com.glassous.betterhrbust.core.util.LessonTimelineEntry
import com.glassous.betterhrbust.feature.timetable.DayNames
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val LessonOffsetKey = intPreferencesKey("lesson_offset")
private val LessonAnchorDateKey = stringPreferencesKey("lesson_anchor_date")
private val ParamStepDelta = ActionParameters.Key<Int>("lesson_step_delta")
private val LessonWidgetDateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d")
private val LessonWidgetTimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/**
 * 课视图桌面小部件（单一组件自适应 2×2 与 4×2 两种尺寸）：
 * - 默认展示正在上的课或下一节课（含考试），结课/假期展示寒暑假专属吉祥物「期末快乐课」；
 * - 支持在桌面直接点击翻看上一节 / 下一节，偏移非 0 时提供一键回到当前课；
 * - 完整接入莫奈配色、封面图背景与单组件样式覆盖。
 */
class TimetableLessonWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initialData = TimetableWidgetLoader.load()
        val strings = WidgetStrings(context)
        val openAction = openTimetableAction(context)
        val appWidgetId = runCatching {
            GlanceAppWidgetManager(context).getAppWidgetId(id)
        }.getOrDefault(-1)
        val initialStyle = WidgetStyleRuntime.resolve(
            context = context,
            widgetId = appWidgetId,
            styleContext = initialData.styleContext,
            widgetKind = WidgetKind.LESSON,
            supportsCover = true
        )
        provideContent {
            val tick by TimetableWidgetUpdater.refreshTick.collectAsState()
            var data by remember { mutableStateOf(initialData) }
            var style by remember { mutableStateOf(initialStyle) }
            LaunchedEffect(tick) {
                if (tick > 0L) {
                    val nextData = TimetableWidgetLoader.load()
                    data = nextData
                    style = WidgetStyleRuntime.resolve(
                        context = context,
                        widgetId = appWidgetId,
                        styleContext = nextData.styleContext,
                        widgetKind = WidgetKind.LESSON,
                        supportsCover = true
                    )
                }
            }

            val prefs = currentState<Preferences>()
            val todayIso = data.todayDate.toString()
            val storedAnchor = prefs[LessonAnchorDateKey]
            val offset = if (storedAnchor == todayIso) (prefs[LessonOffsetKey] ?: 0) else 0

            LessonWidgetContent(
                data = data,
                offset = offset,
                strings = strings,
                openAction = openAction,
                palette = style.palette,
                cover = style.cover
            )
        }
    }
}

/** 课视图小部件的系统入口（Manifest 中声明）。 */
class TimetableLessonWidgetReceiver : TimetableGlanceReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TimetableLessonWidget()
}

/**
 * 桌面课视图翻页动作：
 * - `delta == -1`：翻至上一节课；
 * - `delta == +1`：翻至下一节课；
 * - `delta == 0`：一键回到当前/下一节课。
 */
class LessonWidgetStepAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val delta = parameters[ParamStepDelta] ?: 0
        val todayIso = LocalDate.now().toString()
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
            prefs.toMutablePreferences().apply {
                val prevAnchor = this[LessonAnchorDateKey]
                val current = if (prevAnchor == todayIso) (this[LessonOffsetKey] ?: 0) else 0
                val next = if (delta == 0) 0 else (current + delta).coerceIn(-200, 200)
                this[LessonOffsetKey] = next
                this[LessonAnchorDateKey] = todayIso
            }
        }
        TimetableLessonWidget().update(context, glanceId)
    }
}

@Composable
private fun LessonWidgetContent(
    data: TimetableWidgetData,
    offset: Int,
    strings: WidgetStrings,
    openAction: Action,
    palette: WidgetPalette,
    cover: Bitmap?
) {
    val size = LocalSize.current
    val isWide = size.width >= 210.dp

    WidgetRoot(
        action = openAction,
        padding = if (isWide) 12.dp else 10.dp,
        palette = palette,
        cover = cover
    ) {
        when {
            !data.hasSession || !data.hasTimetable ->
                WidgetEmptyState(strings.noSessionTitle, strings.noSessionHint, palette = palette)
            data.lessonTimeline.isEmpty() ->
                WidgetEmptyState(strings.dayEmpty, palette = palette)
            else -> {
                val maxIndex = data.lessonTimeline.lastIndex
                val targetIndex = (data.lessonInitialIndex + offset).coerceIn(0, maxIndex)
                val entry = data.lessonTimeline[targetIndex]
                val canPrev = targetIndex > 0
                val canNext = targetIndex < maxIndex
                val isAtInitial = targetIndex == data.lessonInitialIndex

                if (isWide) {
                    LessonWideBody(
                        entry = entry,
                        data = data,
                        canPrev = canPrev,
                        canNext = canNext,
                        isAtInitial = isAtInitial,
                        palette = palette,
                        size = size
                    )
                } else {
                    LessonCompactBody(
                        entry = entry,
                        data = data,
                        canPrev = canPrev,
                        canNext = canNext,
                        isAtInitial = isAtInitial,
                        palette = palette,
                        size = size
                    )
                }
            }
        }
    }
}

/** 4×2 宽版课视图布局：左侧大字号课程信息卡 + 右侧轻量上一节/下一节控制列。 */
@Composable
private fun LessonWideBody(
    entry: LessonTimelineEntry,
    data: TimetableWidgetData,
    canPrev: Boolean,
    canNext: Boolean,
    isAtInitial: Boolean,
    palette: WidgetPalette,
    size: DpSize
) {
    val innerHeight = (size.height - 24.dp).coerceAtLeast(88.dp)
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(innerHeight),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = GlanceModifier
                .defaultWeight()
                .height(innerHeight)
        ) {
            when (entry) {
                is LessonTimelineEntry.Lesson -> LessonWideCourseCard(
                    lesson = entry,
                    data = data,
                    palette = palette,
                    cardHeight = innerHeight
                )
                is LessonTimelineEntry.Holiday -> LessonWideHolidayCard(
                    holiday = entry,
                    palette = palette,
                    cardHeight = innerHeight
                )
            }
        }

        Spacer(modifier = GlanceModifier.width(8.dp))

        // 右侧垂直翻页控制列
        Column(
            modifier = GlanceModifier.width(34.dp).height(innerHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LessonStepButton(
                symbol = "▲",
                enabled = canPrev,
                delta = -1,
                palette = palette,
                buttonWidth = 34.dp,
                buttonHeight = if (isAtInitial) 34.dp else 28.dp
            )
            if (!isAtInitial) {
                Spacer(modifier = GlanceModifier.height(4.dp))
                Box(
                    modifier = GlanceModifier
                        .width(34.dp)
                        .height(24.dp)
                        .cornerRadius(WidgetChipCorner)
                        .background(palette.PrimaryContainer)
                        .clickable(actionRunCallback<LessonWidgetStepAction>(actionParametersOf(ParamStepDelta to 0))),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_reset),
                        contentDescription = "回到当前课程",
                        colorFilter = ColorFilter.tint(palette.OnPrimaryContainer),
                        modifier = GlanceModifier.size(14.dp)
                    )
                }
                Spacer(modifier = GlanceModifier.height(4.dp))
            } else {
                Spacer(modifier = GlanceModifier.height(8.dp))
            }
            LessonStepButton(
                symbol = "▼",
                enabled = canNext,
                delta = +1,
                palette = palette,
                buttonWidth = 34.dp,
                buttonHeight = if (isAtInitial) 34.dp else 28.dp
            )
        }
    }
}

@Composable
private fun LessonWideCourseCard(
    lesson: LessonTimelineEntry.Lesson,
    data: TimetableWidgetData,
    palette: WidgetPalette,
    cardHeight: androidx.compose.ui.unit.Dp
) {
    val cell = lesson.cell
    val colors = data.lessonColors[lesson.stableKey]
    val containerBg = colors?.containerColor(translucent = palette.isCoverActive) ?: palette.Panel
    val primaryText = colors?.contentColor() ?: palette.OnSurface
    val subText = colors?.subContentColor() ?: palette.OnSurfaceVariant
    val badgeBg = colors?.badgeColor() ?: palette.PrimaryContainer

    val state = LessonTimelineBuilder.temporalStateOf(
        lesson = lesson,
        today = data.todayDate,
        now = data.updatedAt,
        currentWeekFallback = data.currentWeek,
        todayDayFallback = data.todayDay
    )
    val stateLabel = when {
        state == LessonTemporalState.ONGOING -> if (cell.isExam) "考试中" else "正在上课"
        state == LessonTemporalState.UPCOMING && lesson.date == data.todayDate -> if (cell.isExam) "今日考试" else "即将开始"
        state == LessonTemporalState.UPCOMING -> if (cell.isExam) "后续考试" else "下节课"
        else -> if (cell.isExam) "已考完" else "已结束"
    }
    val dayStr = DayNames.getOrElse((cell.day - 1).coerceIn(0, DayNames.lastIndex)) { "周一" }
    val dateStr = lesson.date?.format(LessonWidgetDateFormat)
    val metaDate = listOfNotNull("第${lesson.week}周", dayStr, dateStr).joinToString(" · ")
    val timeStr = "${lesson.startTime.format(LessonWidgetTimeFormat)}-${lesson.endTime.format(LessonWidgetTimeFormat)}"
    val locationTeacher = listOf(
        cell.location.ifBlank { if (cell.isExam) "考场待定" else "" },
        cell.teacher
    ).filter { it.isNotBlank() }.joinToString(" · ")

    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(cardHeight)
            .cornerRadius(WidgetPanelCorner)
            .background(containerBg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WidgetChip(
                text = stateLabel,
                container = if (state == LessonTemporalState.ONGOING) palette.PrimaryContainer else badgeBg,
                content = if (state == LessonTemporalState.ONGOING) palette.OnPrimaryContainer else primaryText,
                sizeSp = 10
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            Text(
                text = metaDate,
                style = widgetText(subText, 10, FontWeight.Medium),
                maxLines = 1
            )
        }
        Spacer(modifier = GlanceModifier.height(5.dp))
        Text(
            text = cell.courseName,
            style = widgetText(primaryText, 17, FontWeight.Bold),
            maxLines = 2
        )
        Spacer(modifier = GlanceModifier.height(4.dp))
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = timeStr,
                style = widgetText(primaryText, 13, FontWeight.Bold),
                maxLines = 1
            )
            if (locationTeacher.isNotBlank()) {
                Spacer(modifier = GlanceModifier.width(8.dp))
                Text(
                    text = locationTeacher,
                    style = widgetText(subText, 11, FontWeight.Medium),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun LessonWideHolidayCard(
    holiday: LessonTimelineEntry.Holiday,
    palette: WidgetPalette,
    cardHeight: androidx.compose.ui.unit.Dp
) {
    val mascotRes = if (holiday.isWinterHoliday) R.drawable.holiday_winter else R.drawable.holiday_summer
    val title = if (holiday.isWinterHoliday) "寒假快乐" else "暑假快乐"
    val subtitle = if (holiday.isWinterHoliday) "期末快乐课 · 享受寒假" else "期末快乐课 · 享受暑假"
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(cardHeight)
            .cornerRadius(WidgetPanelCorner)
            .background(palette.Panel)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            provider = ImageProvider(mascotRes),
            contentDescription = title,
            contentScale = ContentScale.Fit,
            modifier = GlanceModifier.size(72.dp).cornerRadius(14.dp)
        )
        Spacer(modifier = GlanceModifier.width(10.dp))
        Column(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = widgetText(palette.OnSurface, 18, FontWeight.Bold),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.height(3.dp))
            Text(
                text = subtitle,
                style = widgetText(palette.OnSurfaceVariant, 11, FontWeight.Medium),
                maxLines = 2
            )
        }
    }
}

/** 2×2 紧凑版课视图布局：顶部状态与翻页按钮 + 中部大字号课程核心信息。 */
@Composable
private fun LessonCompactBody(
    entry: LessonTimelineEntry,
    data: TimetableWidgetData,
    canPrev: Boolean,
    canNext: Boolean,
    isAtInitial: Boolean,
    palette: WidgetPalette,
    size: DpSize
) {
    val innerHeight = (size.height - 20.dp).coerceAtLeast(84.dp)
    val headerHeight = 24.dp
    val cardHeight = (innerHeight - headerHeight - 6.dp).coerceAtLeast(52.dp)

    // 顶部控制条：状态/回当下 + 上/下翻页小按钮
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(headerHeight),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = GlanceModifier.defaultWeight()) {
            if (!isAtInitial) {
                Box(
                    modifier = GlanceModifier
                        .size(22.dp)
                        .cornerRadius(WidgetChipCorner)
                        .background(palette.PrimaryContainer)
                        .clickable(actionRunCallback<LessonWidgetStepAction>(actionParametersOf(ParamStepDelta to 0))),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_reset),
                        contentDescription = "回到当前课程",
                        colorFilter = ColorFilter.tint(palette.OnPrimaryContainer),
                        modifier = GlanceModifier.size(13.dp)
                    )
                }
            } else {
                val badge = when (entry) {
                    is LessonTimelineEntry.Holiday -> "期末快乐"
                    is LessonTimelineEntry.Lesson -> {
                        val st = LessonTimelineBuilder.temporalStateOf(
                            entry, data.todayDate, data.updatedAt, data.currentWeek, data.todayDay
                        )
                        when {
                            st == LessonTemporalState.ONGOING -> if (entry.cell.isExam) "考试中" else "上课中"
                            entry.cell.isExam -> "考试"
                            else -> "下节课"
                        }
                    }
                }
                WidgetChip(
                    text = badge,
                    container = palette.PrimaryContainer,
                    content = palette.OnPrimaryContainer,
                    sizeSp = 9
                )
            }
        }
        LessonStepButton(
            symbol = "‹",
            enabled = canPrev,
            delta = -1,
            palette = palette,
            buttonWidth = 22.dp,
            buttonHeight = 22.dp
        )
        Spacer(modifier = GlanceModifier.width(4.dp))
        LessonStepButton(
            symbol = "›",
            enabled = canNext,
            delta = +1,
            palette = palette,
            buttonWidth = 22.dp,
            buttonHeight = 22.dp
        )
    }

    Spacer(modifier = GlanceModifier.height(6.dp))

    when (entry) {
        is LessonTimelineEntry.Lesson -> {
            val cell = entry.cell
            val colors = data.lessonColors[entry.stableKey]
            val containerBg = colors?.containerColor(translucent = palette.isCoverActive) ?: palette.Panel
            val primaryText = colors?.contentColor() ?: palette.OnSurface
            val subText = colors?.subContentColor() ?: palette.OnSurfaceVariant
            val timeStr = "${entry.startTime.format(LessonWidgetTimeFormat)}-${entry.endTime.format(LessonWidgetTimeFormat)}"
            val dayStr = DayNames.getOrElse((cell.day - 1).coerceIn(0, DayNames.lastIndex)) { "周一" }

            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(cardHeight)
                    .cornerRadius(WidgetPanelCorner)
                    .background(containerBg)
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = cell.courseName,
                    style = widgetText(primaryText, 14, FontWeight.Bold),
                    maxLines = 2
                )
                Spacer(modifier = GlanceModifier.height(3.dp))
                Text(
                    text = timeStr,
                    style = widgetText(primaryText, 11, FontWeight.Bold),
                    maxLines = 1
                )
                val subLine = cell.location.ifBlank { "第${entry.week}周 $dayStr" }
                Text(
                    text = subLine,
                    style = widgetText(subText, 10, FontWeight.Medium),
                    maxLines = 1
                )
            }
        }
        is LessonTimelineEntry.Holiday -> {
            val mascotRes = if (entry.isWinterHoliday) R.drawable.holiday_winter else R.drawable.holiday_summer
            val title = if (entry.isWinterHoliday) "寒假快乐" else "暑假快乐"
            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(cardHeight)
                    .cornerRadius(WidgetPanelCorner)
                    .background(palette.Panel)
                    .padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(mascotRes),
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = GlanceModifier.size(44.dp).cornerRadius(10.dp)
                )
                Spacer(modifier = GlanceModifier.height(2.dp))
                Text(
                    text = title,
                    style = widgetText(palette.OnSurface, 12, FontWeight.Bold, TextAlign.Center),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun LessonStepButton(
    symbol: String,
    enabled: Boolean,
    delta: Int,
    palette: WidgetPalette,
    buttonWidth: androidx.compose.ui.unit.Dp,
    buttonHeight: androidx.compose.ui.unit.Dp
) {
    val baseModifier = GlanceModifier
        .width(buttonWidth)
        .height(buttonHeight)
        .cornerRadius(WidgetChipCorner)
        .background(if (enabled) palette.SecondaryContainer else palette.Panel)
    val finalModifier = if (enabled) {
        baseModifier.clickable(
            actionRunCallback<LessonWidgetStepAction>(actionParametersOf(ParamStepDelta to delta))
        )
    } else {
        baseModifier
    }
    Box(modifier = finalModifier, contentAlignment = Alignment.Center) {
        Text(
            text = symbol,
            style = widgetText(
                color = if (enabled) palette.OnSecondaryContainer else palette.OnSurfaceVariant,
                sizeSp = 12,
                weight = FontWeight.Bold,
                align = TextAlign.Center
            ),
            maxLines = 1
        )
    }
}
