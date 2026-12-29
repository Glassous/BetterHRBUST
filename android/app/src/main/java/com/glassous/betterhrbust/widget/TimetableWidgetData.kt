package com.glassous.betterhrbust.widget

import androidx.compose.ui.graphics.Color
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.model.TimetableResult
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.ui.theme.CourseColorPalette
import com.glassous.betterhrbust.core.util.LessonTimelineBuilder
import com.glassous.betterhrbust.core.util.LessonTimelineEntry
import com.glassous.betterhrbust.core.util.SchoolCalendar
import com.glassous.betterhrbust.core.util.TeachingWeek
import com.glassous.betterhrbust.core.util.TimetableOverrides
import com.glassous.betterhrbust.core.util.CourseSchedule
import com.glassous.betterhrbust.feature.timetable.CombineSlots
import com.glassous.betterhrbust.feature.timetable.MaxTeachingWeek
import com.glassous.betterhrbust.feature.timetable.SectionMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalTime

/**
 * 课程块配色（明 / 暗两套）。
 *
 * 小部件需跟随系统深浅色：Glance 的明暗色值由桌面端在渲染时择一
 * （API 31+ 走 RemoteViews 的 night / notNight 色），
 * 因此这里一次产出两套色值，系统切换深色模式时无需重新组合小部件。
 */
internal data class WidgetCardColors(
    val containerDay: Color,
    val containerNight: Color,
    val contentDay: Color,
    val contentNight: Color,
    val accentDay: Color,
    val accentNight: Color,
    val subContentDay: Color,
    val subContentNight: Color
)

/** 单个课程格的渲染素材：课程本体 + 已按当前教学周判定的「本周是否有效」与配色。 */
internal data class WidgetCell(
    val course: TimetableCell,
    /** 该课程在当前教学周是否开课（false 时以中性灰弱化并标注「非本周」；本周已停课同样为 false，标注「停课」） */
    val activeInWeek: Boolean,
    val colors: WidgetCardColors,
    /** 今天正在上课（渲染时加强调色描边与主色实时圆点，与课表页一致） */
    val isOngoing: Boolean = false
)

/**
 * 周视图的一行（一个大节）。
 *
 * 与 App 内一致：6 个大节全部保行，[occupied] 为 false 的行（本周该大节无课）
 * 在渲染时按「无课行」收窄。
 */
internal data class WidgetWeekRow(
    val section: Int,
    val cellsByDay: Map<Int, List<WidgetCell>>
) {
    /** 本周该大节是否排有课程 */
    val occupied: Boolean get() = cellsByDay.values.any { it.isNotEmpty() }
}

/**
 * 日视图的一行（一个大节）。
 *
 * 与周视图一致：6 个大节全部保行，[occupied] 为 false 的行（今天该大节无课）收窄显示。
 */
internal data class WidgetDaySlot(
    val section: Int,
    val cells: List<WidgetCell>
) {
    /** 今天该大节是否排有课程 */
    val occupied: Boolean get() = cells.isNotEmpty()
}

/**
 * 三个小部件共享的一次刷新快照。
 *
 * 数据只来自 App 已持久化的本地缓存（Room 课表 + DataStore 当前周），
 * 不联网、不写入，保证与 App 内课表完全一致且离线可用。
 */
internal data class TimetableWidgetData(
    /** 是否已登录（存在学号）。未登录时只展示占位提示 */
    val hasSession: Boolean,
    /** 本地是否已有课表数据（无数据时提示用户打开应用同步，而非「本周无课」） */
    val hasTimetable: Boolean,
    /** 当前教学周 */
    val currentWeek: Int,
    /** 今天星期序号（1..7） */
    val todayDay: Int,
    /** 周视图行（按大节升序，6 个大节全部保行，无课行由渲染层收窄） */
    val weekRows: List<WidgetWeekRow>,
    /** 日视图行（按大节升序，6 个大节全部保行，无课行由渲染层收窄） */
    val todayRows: List<WidgetDaySlot>,
    val todayDate: LocalDate = LocalDate.now(),
    val calendarMessage: String = "",
    /** 本次组合时刻（页脚展示「更新时刻」，与「双日课表」页脚一致） */
    val updatedAt: LocalTime = LocalTime.now(),
    /** 今天已上完的大节数 / 今天（本周有效）的课程数 */
    val todayDone: Int = 0,
    val todayTotal: Int = 0,
    /** 日视图自动切换至明日（今日课程全部结束且明日在教学周内） */
    val isDayShiftedToTomorrow: Boolean = false,
    val dayDisplayDate: LocalDate = todayDate,
    val dayDisplayDay: Int = todayDay,
    val dayDisplayWeek: Int = currentWeek,
    /** 周视图自动切换至下周（本周课程全部结束且下周在教学周内） */
    val isWeekShiftedToNext: Boolean = false,
    val weekDisplayWeek: Int = currentWeek,
    val weekDisplayAnchorDate: LocalDate = todayDate,
    /** 本学期后续已无任何课程（含假期或结课） */
    val isSemesterFinished: Boolean = false,
    /** 是否满足假期彩蛋条件（没课且没考试） */
    val isHolidayEgg: Boolean = false,
    val isWinterHoliday: Boolean = false,
    /** 小部件样式相关的持久化偏好快照（全局模式、封面 / 莫奈种子） */
    val styleContext: WidgetStyleContext = WidgetStyleContext(),
    /** 课视图全学期时间线（含考试与末卡期末快乐课） */
    val lessonTimeline: List<LessonTimelineEntry> = emptyList(),
    /** 课视图初始定位索引（正在上 / 下一节 / 末卡期末快乐课） */
    val lessonInitialIndex: Int = 0,
    /** 课视图条目对应的明暗双套课程色 */
    val lessonColors: Map<String, WidgetCardColors> = emptyMap()
) {
    /** 本周是否有任何课程 */
    val hasWeekCourses: Boolean get() = weekRows.any { it.occupied }

    /**
     * 周视图要渲染的大节行：整行为空（本周该节次没有课）的行直接隐藏。
     *
     * 与 App 内课表一致地保留节次位置信息（序号贴在行首），只是不再为空格子占白。
     */
    val visibleWeekRows: List<WidgetWeekRow> get() = weekRows.filter { it.occupied }

    /**
     * 周视图要渲染的星期列（1=周一 … 7=周日，升序）：整列为空（本周该星期没有课）的列直接隐藏。
     *
     * 列被隐藏后剩余列按权重均分宽度，因此课程块的宽度会自动变大，可读性更好。
     */
    val visibleWeekDays: List<Int>
        get() = (1..7).filter { day -> weekRows.any { it.cellsByDay[day].orEmpty().isNotEmpty() } }

    /** 今天是否有课程 */
    val hasTodayCourses: Boolean get() = todayRows.any { it.occupied }

    companion object {
        fun empty(todayDay: Int) = TimetableWidgetData(
            hasSession = false,
            hasTimetable = false,
            currentWeek = 1,
            todayDay = todayDay,
            weekRows = emptyList(),
            todayRows = emptyList()
        )
    }
}

/**
 * 小部件数据加载器：读取本地缓存 → 解码课表 → 计算派生态与配色。
 *
 * 任何一步失败（未登录 / 无缓存 / JSON 解析异常）都回退为空数据，避免小部件崩溃。
 */
internal object TimetableWidgetLoader {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun load(): TimetableWidgetData {
        val app = BetterHrbustApp.instance
        val todayDay = LocalDate.now().dayOfWeek.value

        // 与双日组件共享已核验的账号快照；错误身份缓存不进入原有组件。
        val snapshot = WidgetDataSource.load(app) ?: return TimetableWidgetData.empty(todayDay)
        if (snapshot.isHolidayEgg) {
            val holidayEntry = LessonTimelineEntry.Holiday(
                isWinterHoliday = snapshot.isWinterHoliday,
                totalLessons = 0,
                totalExams = 0
            )
            return TimetableWidgetData.empty(todayDay).copy(
                hasSession = true,
                hasTimetable = true,
                todayDate = snapshot.date,
                currentWeek = snapshot.prefs.semesterTeachingWeeks,
                calendarMessage = "假期快乐",
                isSemesterFinished = true,
                isHolidayEgg = true,
                isWinterHoliday = snapshot.isWinterHoliday,
                styleContext = snapshot.prefs.toWidgetStyleContext(),
                lessonTimeline = listOf(holidayEntry),
                lessonInitialIndex = 0
            )
        }
        if (snapshot.message == "假期快乐" || snapshot.message == "当前处于假期") {
            val holidayEntry = LessonTimelineEntry.Holiday(
                isWinterHoliday = snapshot.isWinterHoliday,
                totalLessons = 0,
                totalExams = 0
            )
            return TimetableWidgetData.empty(todayDay).copy(
                hasSession = true,
                hasTimetable = true,
                todayDate = snapshot.date,
                currentWeek = snapshot.prefs.semesterTeachingWeeks,
                calendarMessage = "假期快乐",
                isSemesterFinished = true,
                isHolidayEgg = !snapshot.hasUpcomingExams,
                isWinterHoliday = snapshot.isWinterHoliday,
                styleContext = snapshot.prefs.toWidgetStyleContext(),
                lessonTimeline = listOf(holidayEntry),
                lessonInitialIndex = 0
            )
        }
        if (snapshot.message.isNotEmpty()) return TimetableWidgetData.empty(todayDay)
            .copy(styleContext = snapshot.prefs.toWidgetStyleContext())
        val prefs = snapshot.prefs

        val expectedSemesterId = prefs.currentSemesterId
        val semesterScope = prefs.currentSemesterScope()
        val timetable = runCatching {
            val entity = app.database.timetableDao().getTimetable(prefs.studentId).firstOrNull()
            if (entity != null && expectedSemesterId != null && entity.semesterId == expectedSemesterId) {
                AcademicParsers.normalizeTimetableCells(json.decodeFromString<TimetableResult>(entity.json))
            } else {
                null
            }
        }.getOrNull() ?: TimetableResult()
        val overrides = runCatching {
            app.database.timetableOverrideDao().getOverrides(prefs.studentId).firstOrNull()?.json
                ?.let { json.decodeFromString<TimetableOverridesPayload>(it) }
        }.getOrNull() ?: TimetableOverridesPayload()
        val scopedOverrides = TimetableOverrides.scopeToSemester(overrides, semesterScope?.semesterId)
        val exams = runCatching {
            app.database.examDao().getExams(prefs.studentId).firstOrNull()?.json
                ?.let { AcademicParsers.refreshExamCountdown(json.decodeFromString<List<com.glassous.betterhrbust.core.model.ExamItem>>(it)) }
        }.getOrNull().orEmpty()

        val week = (snapshot.week ?: return TimetableWidgetData.empty(todayDay)).coerceIn(1, prefs.semesterTeachingWeeks)
        fun cellsFor(target: Int) = TimetableOverrides.buildEffectiveTimetableCells(
            timetable.cells, target, SectionMode.COMBINE, scopedOverrides, exams, prefs::teachingWeekOn, semesterScope
        ).filterNot { it.isMovedOut }
        val mergedCells = cellsFor(week)

        // CourseColorPalette 约定仅主线程访问（与 App 内取色共用同一张槽位表），故在 Main 上取色
        val now = snapshot.time
        val advance = com.glassous.betterhrbust.core.util.ScheduleAdvance.resolve(
            rawCells = timetable.cells,
            overrides = scopedOverrides,
            exams = exams,
            currentWeek = week,
            semesterTeachingWeeks = prefs.semesterTeachingWeeks,
            today = snapshot.date,
            now = now,
            weekForDate = prefs::teachingWeekOn,
            currentWeekCells = mergedCells,
            semesterScope = semesterScope
        )
        val shiftDay = advance.todayFinished && !advance.semesterCoursesFinished && advance.tomorrowWeek != null
        val dayTargetDate = if (shiftDay) advance.tomorrow else snapshot.date
        val dayTargetWeek = if (shiftDay) (advance.tomorrowWeek ?: week) else week
        val dayTargetDay = dayTargetDate.dayOfWeek.value
        val daySourceCells = if (dayTargetWeek == week) mergedCells else cellsFor(dayTargetWeek)

        val shiftWeek = advance.weekFinished && advance.hasNextWeek
        val weekTargetWeek = if (shiftWeek) advance.nextWeek else week
        val weekSourceCells = when (weekTargetWeek) {
            week -> mergedCells
            dayTargetWeek -> daySourceCells
            else -> cellsFor(weekTargetWeek)
        }
        val weekAnchorDate = if (shiftWeek) snapshot.date.plusWeeks(1) else snapshot.date

        val effectiveTodayDay = snapshot.date.dayOfWeek.value
        val todayStyles = withContext(Dispatchers.Main) { resolveStyles(mergedCells, week, effectiveTodayDay, now) }
        val dayStyles = if (!shiftDay && dayTargetWeek == week) {
            todayStyles
        } else {
            withContext(Dispatchers.Main) { resolveStyles(daySourceCells, dayTargetWeek, -1, now) }
        }
        val weekStyles = when {
            !shiftWeek && weekTargetWeek == week -> todayStyles
            !shiftWeek && weekTargetWeek == dayTargetWeek -> dayStyles
            else -> withContext(Dispatchers.Main) { resolveStyles(weekSourceCells, weekTargetWeek, -1, now) }
        }

        val current = app.preferencesManager.preferencesFlow.firstOrNull()
        if (current?.username != prefs.username || current.studentId != prefs.studentId || current.lastLoginAt != prefs.lastLoginAt)
            return TimetableWidgetData.empty(effectiveTodayDay)
        val actualTodayRows = buildTodayRows(mergedCells, todayStyles, effectiveTodayDay)
        val todayCells = actualTodayRows.flatMap { it.cells }.filter { it.activeInWeek }
        val displayDayRows = if (shiftDay) buildTodayRows(daySourceCells, dayStyles, dayTargetDay) else actualTodayRows

        val firstWeekMonday = semesterScope?.startDate
            ?: SchoolCalendar.semesterOn(snapshot.date)?.start
            ?: TeachingWeek.mondayForWeek(
                prefs.currentWeek,
                prefs.currentWeekReferenceDate,
                1,
                maxWeeks = prefs.semesterTeachingWeeks
            )
        val lessonTimeline = LessonTimelineBuilder.build(
            rawCells = timetable.cells,
            overrides = scopedOverrides,
            exams = exams,
            semesterTeachingWeeks = prefs.semesterTeachingWeeks,
            firstWeekMonday = firstWeekMonday,
            weekForDate = prefs::teachingWeekOn,
            today = snapshot.date,
            isWinterHolidayOverride = advance.isWinterHoliday,
            semesterScope = semesterScope
        )
        val lessonInitialIndex = LessonTimelineBuilder.resolveInitialIndex(
            entries = lessonTimeline,
            today = snapshot.date,
            now = now,
            currentWeekFallback = week,
            forceHoliday = advance.semesterCoursesFinished && !advance.hasUpcomingExams
        )
        val lessonColors = withContext(Dispatchers.Main) {
            resolveLessonColors(lessonTimeline)
        }

        return TimetableWidgetData(
            hasSession = true,
            hasTimetable = timetable.cells.isNotEmpty() || timetable.unarranged.isNotEmpty() || scopedOverrides.customCourses.isNotEmpty(),
            currentWeek = week,
            todayDay = effectiveTodayDay,
            weekRows = buildWeekRows(weekSourceCells, weekStyles),
            todayDate = snapshot.date,
            todayRows = displayDayRows,
            updatedAt = now,
            todayDone = todayCells.count { cell -> finishedBy(cell.course, now) },
            todayTotal = todayCells.size,
            isDayShiftedToTomorrow = shiftDay,
            dayDisplayDate = dayTargetDate,
            dayDisplayDay = dayTargetDay,
            dayDisplayWeek = dayTargetWeek,
            isWeekShiftedToNext = shiftWeek,
            weekDisplayWeek = weekTargetWeek,
            weekDisplayAnchorDate = weekAnchorDate,
            isSemesterFinished = advance.semesterCoursesFinished,
            isHolidayEgg = advance.semesterCoursesFinished && !advance.hasUpcomingExams,
            isWinterHoliday = advance.isWinterHoliday,
            styleContext = prefs.toWidgetStyleContext(),
            lessonTimeline = lessonTimeline,
            lessonInitialIndex = lessonInitialIndex,
            lessonColors = lessonColors
        )
    }

    /**
     * 周视图行：6 个大节全部保行（与 App 内网格一致，便于对齐节次位置），
     * 同一大节内按星期归组，同一格可能有多门课（周次不同的课程）。
     */
    private fun buildWeekRows(
        cells: List<TimetableCell>,
        styles: Map<String, WidgetCell>
    ): List<WidgetWeekRow> {
        val bySection = cells.asSequence()
            .mapNotNull { cell -> styles[cell.id] }
            .groupBy { it.course.sectionIndex }
        return CombineSlots.map { slot ->
            WidgetWeekRow(
                section = slot.period,
                cellsByDay = bySection[slot.period].orEmpty().groupBy { it.course.day }
            )
        }
    }

    /**
     * 日视图行：6 个大节全部保行，仅保留今天（[todayDay]）的课程，
     * 同一大节内按节次顺序排列（同一格可能有多门课，如周次不同的课程）。
     */
    private fun buildTodayRows(
        cells: List<TimetableCell>,
        styles: Map<String, WidgetCell>,
        todayDay: Int
    ): List<WidgetDaySlot> {
        val bySection = cells.asSequence()
            .filter { it.day == todayDay }
            .mapNotNull { cell -> styles[cell.id] }
            .groupBy { it.course.sectionIndex }
        return CombineSlots.map { slot ->
            WidgetDaySlot(section = slot.period, cells = bySection[slot.period].orEmpty())
        }
    }

    /** 逐个课程格解析配色；非本周有效或本周已停课的课程走中性灰（与 App 内一致）。 */
    private fun resolveStyles(
        cells: List<TimetableCell>,
        currentWeek: Int,
        todayDay: Int,
        now: LocalTime
    ): Map<String, WidgetCell> {
        if (cells.isEmpty()) return emptyMap()
        CourseColorPalette.register(cells.map(::colorKeyOf))
        return cells.associate { cell ->
            val key = colorKeyOf(cell)
            val active = !cell.isCancelled && AcademicParsers.isCourseActiveInWeek(cell.weeks, currentWeek)
            val light = CourseColorPalette.cardColors(key = key, dark = false, muted = !active)
            val dark = CourseColorPalette.cardColors(key = key, dark = true, muted = !active)
            val range = TimetableOverrides.effectiveTimeRangeOf(cell)
            val ongoing = active &&
                cell.day == todayDay &&
                range != null &&
                !now.isBefore(range.first) &&
                now.isBefore(range.second)
            cell.id to WidgetCell(
                course = cell,
                activeInWeek = active,
                colors = WidgetCardColors(
                    containerDay = light.container,
                    containerNight = dark.container,
                    contentDay = light.content,
                    contentNight = dark.content,
                    accentDay = light.accent,
                    accentNight = dark.accent,
                    // 与 App 内课程卡片一致：地点 / 教师用 0.85 透明度的同色系文字
                    subContentDay = light.content.copy(alpha = 0.85f),
                    subContentNight = dark.content.copy(alpha = 0.85f)
                ),
                isOngoing = ongoing
            )
        }
    }

    /** 为课视图时间线中的每节课程生成明暗双套配色。 */
    private fun resolveLessonColors(
        entries: List<LessonTimelineEntry>
    ): Map<String, WidgetCardColors> {
        val lessons = entries.filterIsInstance<LessonTimelineEntry.Lesson>()
        if (lessons.isEmpty()) return emptyMap()
        CourseColorPalette.register(lessons.map { colorKeyOf(it.cell) })
        return lessons.associate { entry ->
            val key = colorKeyOf(entry.cell)
            val light = CourseColorPalette.cardColors(key = key, dark = false, muted = false)
            val dark = CourseColorPalette.cardColors(key = key, dark = true, muted = false)
            entry.stableKey to WidgetCardColors(
                containerDay = light.container,
                containerNight = dark.container,
                contentDay = light.content,
                contentNight = dark.content,
                accentDay = light.accent,
                accentNight = dark.accent,
                subContentDay = light.content.copy(alpha = 0.85f),
                subContentNight = dark.content.copy(alpha = 0.85f)
            )
        }
    }
}

/** 窄版按真实安排而非节次行选择课程，待定考试可与同一占位行的实际课程共存。 */
internal fun TimetableWidgetData.remainingNarrowCells(): List<Pair<Int, WidgetCell>> =
    todayRows.flatMap { slot -> slot.cells.map { slot.section to it } }
        .filter { (_, cell) ->
            cell.activeInWeek && (isDayShiftedToTomorrow || !CourseSchedule.hasEnded(cell.course, updatedAt))
        }
        .sortedBy { (_, cell) -> TimetableOverrides.effectiveTimeRangeOf(cell.course)?.first ?: LocalTime.MAX }

/** 该课次是否已经下课（优先采用自定义时间，供页脚「今天已上 x/y 节」使用）。 */
private fun finishedBy(cell: TimetableCell, now: LocalTime): Boolean =
    CourseSchedule.hasEnded(cell, now)

/** 课程配色主键（与 App 内课表色块 / 详情卡片同一口径）。 */
internal fun colorKeyOf(cell: TimetableCell): String = CourseColorPalette.keyOf(
    courseName = cell.courseName,
    courseSeq = cell.courseSeq,
    courseId = cell.courseId,
    id = cell.id
)
