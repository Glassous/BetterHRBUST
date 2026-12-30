package com.glassous.betterhrbust.core.notify

import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.util.TimetableOverrides
import com.glassous.betterhrbust.feature.timetable.SectionMode
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** 待提醒的下一节课（时间已解析，供 ticker 与 notifier 共用）。 */
data class UpcomingClass(
    val courseName: String,
    val location: String,
    val teacher: String,
    val sectionLabel: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val isExam: Boolean = false,
    val examProperty: String = "",
    /** 课程性质标签：实验 / 自定 / 调课（与课表与小部件同一口径），普通课程为空 */
    val tag: String = ""
) {
    /**
     * 距上课的分钟数，向上取整：11 分 01 秒 → 12。
     * 向上取整可避免最后一分钟内显示「0 分钟后上课」。
     */
    fun minutesUntil(now: LocalDateTime): Long =
        ((Duration.between(now, start).seconds + 59) / 60).coerceAtLeast(0)
}

/**
 * 从离线课表里挑选实际日期、教学周内最近一节尚未开始的课或考试。
 *
 * 纯函数：不读磁盘、不碰系统时间，便于单元测试；时间源由调用方注入。
 */
object UpcomingClassResolver {
    /** 课程提醒窗口：上课前 20 分钟内 */
    const val WINDOW_MINUTES = 20L

    /** 考试提醒窗口：开考前 30 分钟内 */
    const val EXAM_WINDOW_MINUTES = 30L

    /** 窗口外跨天查找下一节课/考试的最大前瞻天数 */
    private const val LOOKAHEAD_DAYS = 7L

    /** 课程性质标签：与课表页 / 小部件同一口径（停课课程已被过滤，不会走到这里）。 */
    private fun tagOf(cell: TimetableCell): String = when {
        cell.customCategory == "lab" -> "实验"
        cell.isCustomCourse -> "自定"
        cell.isRescheduled -> "调课"
        else -> ""
    }

    /**
     * 本教学周真正要上的课：排除已调出与已停课，且周次命中。
     *
     * 停课（`isCancelled`）与调出（`isMovedOut`）都必须跳过，否则会给本周不上课的时段发提醒。
     */
    private fun List<TimetableCell>.attendable(dayOfWeek: Int, week: Int): List<TimetableCell> =
        filter {
            !it.isMovedOut &&
                !it.isCancelled &&
                it.day == dayOfWeek &&
                AcademicParsers.isCourseActiveInWeek(it.weeks, week)
        }

    private fun examsOnDate(exams: List<ExamItem>, date: LocalDate): List<UpcomingClass> {
        if (exams.isEmpty()) return emptyList()
        return exams.mapNotNull { exam ->
            val parsed = AcademicParsers.parseExamDateTime(exam.time) ?: return@mapNotNull null
            if (parsed.date != date) return@mapNotNull null
            // 与课表一致：只有完整且有效的考试时段才能产生具体开考提醒。
            val (startTime, endTime) = TimetableOverrides.knownExamTimeRange(parsed) ?: return@mapNotNull null
            val start = date.atTime(startTime)
            val end = date.atTime(endTime)
            UpcomingClass(
                courseName = exam.courseName,
                location = exam.location.ifBlank { "考场待定" },
                teacher = exam.property.ifBlank { "考试" },
                sectionLabel = "考试",
                start = start,
                end = end,
                isExam = true,
                examProperty = exam.property
            )
        }.sortedBy { it.start }
    }

    /**
     * 同日查询保留原接口供课表和调课调用方使用。
     * 系统提醒使用 [resolveCurrentWindow]，它能够跨午夜取得目标日期的教学周。
     */
    fun resolve(
        cells: List<TimetableCell>,
        date: LocalDate,
        week: Int?,
        now: LocalTime,
        windowMinutes: Long = WINDOW_MINUTES,
        overrides: TimetableOverridesPayload = TimetableOverridesPayload(),
        exams: List<ExamItem> = emptyList(),
        examWindowMinutes: Long = EXAM_WINDOW_MINUTES,
        semesterScope: com.glassous.betterhrbust.core.util.SemesterScope? = null
    ): UpcomingClass? {
        val nowDateTime = date.atTime(now)
        return activeCandidate(
            candidatesOn(
                cells, date, week, nowDateTime,
                TimetableOverrides.scopeToSemester(overrides, semesterScope?.semesterId),
                TimetableOverrides.filterExamsForSemester(exams, semesterScope),
                semesterScope
            ),
            nowDateTime, windowMinutes, examWindowMinutes
        )
    }

    /**
     * 提醒窗口可能始于前一天（如次日 00:05 的自定义课程）。
     * 对窗口实际覆盖的日期分别查询教学周，不能拿今天的周次套用明天的课。
     */
    fun resolveCurrentWindow(
        cells: List<TimetableCell>,
        now: LocalDateTime,
        weekForDate: (LocalDate) -> Int?,
        windowMinutes: Long = WINDOW_MINUTES,
        overrides: TimetableOverridesPayload = TimetableOverridesPayload(),
        exams: List<ExamItem> = emptyList(),
        examWindowMinutes: Long = EXAM_WINDOW_MINUTES,
        semesterScope: com.glassous.betterhrbust.core.util.SemesterScope? = null
    ): UpcomingClass? = activeInWindow(
        cells, now, weekForDate, windowMinutes,
        TimetableOverrides.scopeToSemester(overrides, semesterScope?.semesterId),
        TimetableOverrides.filterExamsForSemester(exams, semesterScope),
        examWindowMinutes, semesterScope
    )

    private val startOrder = compareBy<UpcomingClass> { it.start }.thenBy { if (it.isExam) 0 else 1 }

    private fun windowOpening(
        item: UpcomingClass, windowMinutes: Long, examWindowMinutes: Long
    ): LocalDateTime = item.start.minusMinutes(if (item.isExam) examWindowMinutes else windowMinutes)

    private fun activeCandidate(
        candidates: List<UpcomingClass>,
        now: LocalDateTime,
        windowMinutes: Long,
        examWindowMinutes: Long
    ): UpcomingClass? = candidates
        .filter { !windowOpening(it, windowMinutes, examWindowMinutes).isAfter(now) }
        .minWithOrNull(startOrder)

    private fun activeInWindow(
        cells: List<TimetableCell>,
        now: LocalDateTime,
        weekForDate: (LocalDate) -> Int?,
        windowMinutes: Long,
        overrides: TimetableOverridesPayload,
        exams: List<ExamItem>,
        examWindowMinutes: Long,
        semesterScope: com.glassous.betterhrbust.core.util.SemesterScope?
    ): UpcomingClass? {
        val lastDate = now.plusMinutes(maxOf(0L, windowMinutes, examWindowMinutes)).toLocalDate()
        var date = now.toLocalDate()
        while (!date.isAfter(lastDate)) {
            val candidate = activeCandidate(
                candidatesOn(cells, date, weekForDate(date), now, overrides, exams, semesterScope),
                now, windowMinutes, examWindowMinutes
            )
            // Starts on an earlier calendar date always precede later dates.
            if (candidate != null) return candidate
            date = date.plusDays(1)
        }
        return null
    }

    /** Each date needs only its earliest future course and earliest future exam. */
    private fun candidatesOn(
        cells: List<TimetableCell>,
        date: LocalDate,
        week: Int?,
        now: LocalDateTime,
        overrides: TimetableOverridesPayload,
        exams: List<ExamItem>,
        semesterScope: com.glassous.betterhrbust.core.util.SemesterScope?
    ): List<UpcomingClass> {
        val exam = examsOnDate(exams, date).firstOrNull { it.start.isAfter(now) }
        // 教学周未知时不猜测课程，但仍保留已确认学期的考试。
        val course = if (week != null && (cells.isNotEmpty() || overrides.customCourses.isNotEmpty())) {
            TimetableOverrides.buildEffectiveTimetableCells(
                rawCells = cells,
                week = week,
                sectionMode = SectionMode.COMBINE,
                overrides = overrides,
                semesterScope = semesterScope
            )
                .attendable(date.dayOfWeek.value, week)
                .mapNotNull { it.toSchedule() }
                .sortedBy { it.first }
                .map { (start, end, cell) ->
                    UpcomingClass(
                        courseName = cell.courseName,
                        location = cell.location.ifBlank { "地点待公布" },
                        teacher = cell.teacher,
                        sectionLabel = cell.sectionLabel,
                        start = date.atTime(start),
                        end = date.atTime(end),
                        tag = tagOf(cell)
                    )
                }
                .firstOrNull { it.start.isAfter(now) }
        } else null
        return listOfNotNull(exam, course)
    }

    /**
     * 当前已处于提醒窗口内时，计算下一次需要刷新或收起通知的精确时刻：
     * - 剩余显示分钟数 >= 2（如 15分）：返回分钟数跳变为 14分 的精确整分边界 `start - 14min`；
     * - 最后 1 分钟内（显示 1分）：返回课程开始时刻 `start`，到点立即收起通知。
     */
    fun nextActiveBoundary(upcoming: UpcomingClass, now: LocalDateTime): LocalDateTime {
        if (!upcoming.start.isAfter(now)) return upcoming.start
        val seconds = Duration.between(now, upcoming.start).seconds
        if (seconds <= 0L) return upcoming.start
        val displayMinutes = (seconds + 59) / 60
        return if (displayMinutes <= 1L) {
            upcoming.start
        } else {
            upcoming.start.minusMinutes(displayMinutes - 1)
        }
    }

    /**
     * 计算下一次系统闹钟应唤醒重算的时刻：
     * 1. 若此刻正处于某节课的课前提醒窗口内，返回 [nextActiveBoundary]（下一整分跳变点或上课到点时刻）；
     * 2. 否则向后扫描今天及未来 [LOOKAHEAD_DAYS] 天内尚未开始的课/考试，返回最早窗口开启时刻（课前 20 分钟、考前 30 分钟）；
     * 3. 若扫描范围内无课但本地课表非空（如假期或整周无课），返回次日 00:05 低频推进检查；
     * 4. 若本地课表为空，返回 null（不注册任何闹钟）。
     */
    fun nextReminderWakeup(
        cells: List<TimetableCell>,
        now: LocalDateTime,
        weekForDate: (LocalDate) -> Int?,
        windowMinutes: Long = WINDOW_MINUTES,
        overrides: TimetableOverridesPayload = TimetableOverridesPayload(),
        exams: List<ExamItem> = emptyList(),
        examWindowMinutes: Long = EXAM_WINDOW_MINUTES,
        semesterScope: com.glassous.betterhrbust.core.util.SemesterScope? = null
    ): LocalDateTime? {
        val scopedExams = TimetableOverrides.filterExamsForSemester(exams, semesterScope)
        val scopedOverrides = TimetableOverrides.scopeToSemester(overrides, semesterScope?.semesterId)
        if (cells.isEmpty() && scopedOverrides.customCourses.isEmpty() && scopedExams.isEmpty()) return null
        val today = now.toLocalDate()
        val activeNow = activeInWindow(
            cells, now, weekForDate, windowMinutes, scopedOverrides, scopedExams,
            examWindowMinutes, semesterScope
        )
        var nextWakeup = activeNow?.let { nextActiveBoundary(it, now) }
        val longestWindow = maxOf(0L, windowMinutes, examWindowMinutes)
        for (offset in 0L..LOOKAHEAD_DAYS) {
            val candidateDate = today.plusDays(offset)
            // A later date's exam can enter its longer reminder window before a
            // late-night course on the earlier date. Stop scanning only when
            // this date cannot possibly open a window before the best wakeup.
            val earliestPossible = candidateDate.atStartOfDay().minusMinutes(longestWindow)
            if (nextWakeup != null && !earliestPossible.isBefore(nextWakeup)) break
            for (candidate in candidatesOn(
                cells, candidateDate, weekForDate(candidateDate), now,
                scopedOverrides, scopedExams, semesterScope
            )) {
                val opening = windowOpening(candidate, windowMinutes, examWindowMinutes)
                if (!opening.isAfter(now)) continue
                // When already displaying a course, only an earlier-starting
                // candidate (or a tied exam) could replace it at its own window.
                if (activeNow != null && startOrder.compare(candidate, activeNow) >= 0) continue
                if (nextWakeup == null || opening.isBefore(nextWakeup)) nextWakeup = opening
            }
        }
        return nextWakeup ?: today.plusDays(1).atTime(0, 5)
    }

    /** 节次或自定义时段 → 起止时间；越界或格式非法返回 null，绝不抛异常。 */
    private fun TimetableCell.toSchedule(): Triple<LocalTime, LocalTime, TimetableCell>? {
        val range = TimetableOverrides.effectiveTimeRangeOf(this) ?: return null
        return Triple(range.first, range.second, this)
    }
}
