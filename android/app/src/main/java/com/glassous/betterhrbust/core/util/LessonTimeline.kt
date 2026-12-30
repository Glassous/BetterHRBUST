package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.CurrentCourseItem
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.feature.timetable.CombineSlots
import com.glassous.betterhrbust.feature.timetable.SectionMode
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val LessonTimeRangeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** 单节课相对于当前时刻的时间状态。 */
enum class LessonTemporalState {
    PAST,
    ONGOING,
    UPCOMING
}

/** 课视图时间线中的单张卡片条目。 */
sealed interface LessonTimelineEntry {
    val stableKey: String

    data class Lesson(
        override val stableKey: String,
        val cell: TimetableCell,
        val week: Int,
        val date: LocalDate?,
        val startTime: LocalTime?,
        val endTime: LocalTime?
    ) : LessonTimelineEntry {
        fun displayTimeRange(separator: String = " - "): String {
            if (startTime == null || endTime == null) return "时间待定"
            return startTime.format(LessonTimeRangeFormatter) + separator + endTime.format(LessonTimeRangeFormatter)
        }
    }

    data class Holiday(
        override val stableKey: String = "semester_holiday_card",
        val isWinterHoliday: Boolean,
        val totalLessons: Int,
        val totalExams: Int
    ) : LessonTimelineEntry
}

/**
 * 全学期单课时间线构建器（App 课视图与桌面课视图小部件共用）：
 * - 按教学周展开全部已排课程、临时调课、手动实验/自定义课程与考试；
 * - 不包含未排课课程，过滤已停课与已调出槽位；
 * - 末卡固定追加「期末快乐课」（寒暑假专属吉祥物卡），开学首节无上方堆叠、期末快乐课无下方堆叠。
 */
object LessonTimelineBuilder {

    fun build(
        rawCells: List<TimetableCell>,
        overrides: TimetableOverridesPayload,
        exams: List<ExamItem>,
        currentCourses: List<CurrentCourseItem> = emptyList(),
        semesterTeachingWeeks: Int,
        firstWeekMonday: LocalDate?,
        weekForDate: ((LocalDate) -> Int?)?,
        today: LocalDate = LocalDate.now(),
        isWinterHolidayOverride: Boolean? = null,
        semesterScope: SemesterScope? = null
    ): List<LessonTimelineEntry> {
        val maxWeeks = semesterTeachingWeeks.coerceAtLeast(1)
        val lessons = ArrayList<LessonTimelineEntry.Lesson>(maxWeeks * 12)
        val includedExamKeys = HashSet<String>()
        val scopedExams = TimetableOverrides.filterExamsForSemester(exams, semesterScope)

        for (week in 1..maxWeeks) {
            val effective = TimetableOverrides.buildEffectiveTimetableCells(
                rawCells = rawCells,
                week = week,
                sectionMode = SectionMode.COMBINE,
                overrides = overrides,
                exams = scopedExams,
                weekForDate = weekForDate,
                semesterScope = semesterScope
            )
            val enriched = if (currentCourses.isNotEmpty()) {
                AcademicParsers.enrichTimetableCredits(effective, currentCourses)
            } else {
                effective
            }
            val weekMonday = firstWeekMonday?.plusWeeks((week - 1).toLong())

            for (cell in enriched) {
                if (cell.isMovedOut || cell.isCancelled) continue
                if (!AcademicParsers.isCourseActiveInWeek(cell.weeks, week)) continue

                val range = resolveTimeRange(cell)
                val date = weekMonday?.plusDays((cell.day.coerceIn(1, 7) - 1).toLong())
                if (cell.isExam) {
                    includedExamKeys.add(examDedupKey(cell.courseId, cell.courseName, cell.examTimeText))
                }
                lessons.add(
                    LessonTimelineEntry.Lesson(
                        stableKey = "w${week}_d${cell.day}_s${cell.sectionIndex}_${cell.id}_${cell.courseName}",
                        cell = cell,
                        week = week,
                        date = date,
                        startTime = range?.first,
                        endTime = range?.second
                    )
                )
            }
        }

        // 兜底纳入超出 1..semesterTeachingWeeks 或未能映射教学周的本学期考试（如考试周考试、本学期内补考/缓考）
        scopedExams.forEachIndexed { index, exam ->
            val dedupKey = examDedupKey(exam.courseId, exam.courseName, exam.time)
            if (dedupKey in includedExamKeys) return@forEachIndexed
            val parsed = AcademicParsers.parseExamDateTime(exam.time) ?: return@forEachIndexed

            val range = TimetableOverrides.knownExamTimeRange(parsed)
            val startLocal = range?.first
            val endLocal = range?.second
            val startStr = startLocal?.let { "%02d:%02d".format(it.hour, it.minute) }.orEmpty()
            val endStr = endLocal?.let { "%02d:%02d".format(it.hour, it.minute) }.orEmpty()
            val anchor = TimetableOverrides.resolveCustomTimeAnchor(startStr, endStr)
            val estimatedWeek = weekForDate?.invoke(parsed.date)
                ?: firstWeekMonday?.let { monday ->
                    val diffDays = ChronoUnit.DAYS.between(monday, parsed.date)
                    if (diffDays >= 0) (diffDays / 7L).toInt() + 1 else maxWeeks + 1
                }
                ?: (maxWeeks + 1)

            val examCell = TimetableCell(
                id = "exam_extra_${exam.courseId.ifBlank { exam.courseName }}_${parsed.date}_$index",
                courseId = exam.courseId,
                day = parsed.date.dayOfWeek.value,
                sectionIndex = anchor.combineSection,
                sectionLabel = if (range != null) "第 ${anchor.combineSection} 大节" else "时间待定",
                courseName = exam.courseName,
                courseSeq = "",
                location = exam.location.ifBlank { "考场待定" },
                teacher = exam.property.ifBlank { "考试" },
                weeks = if (estimatedWeek in 1..maxWeeks) "第${estimatedWeek}周" else "考试周",
                hoursType = "考试",
                customTimeText = if (range != null) "$startStr - $endStr" else "时间待定",
                customStartTime = startStr,
                customEndTime = endStr,
                note = exam.property.ifBlank { "正常考试" },
                isExam = true,
                examProperty = exam.property,
                examTimeText = exam.time
            )
            includedExamKeys.add(dedupKey)
            lessons.add(
                LessonTimelineEntry.Lesson(
                    stableKey = "exam_extra_${parsed.date}_${startStr}_${exam.courseName}_$index",
                    cell = examCell,
                    week = estimatedWeek.coerceAtLeast(1),
                    date = parsed.date,
                    startTime = startLocal,
                    endTime = endLocal
                )
            )
        }

        lessons.sortWith(
            compareBy<LessonTimelineEntry.Lesson>(
                { it.date?.toEpochDay() ?: (it.week.toLong() * 10L + it.cell.day.toLong()) },
                { it.startTime ?: LocalTime.MAX },
                { it.cell.sectionIndex },
                { if (it.cell.isExam) 0 else 1 },
                { it.cell.courseName }
            )
        )

        val isWinter = isWinterHolidayOverride ?: when (DebugScheduleMock.mode) {
            DebugScheduleMode.WINTER_HOLIDAY -> true
            DebugScheduleMode.SUMMER_HOLIDAY -> false
            else -> ScheduleAdvance.isWinterOn(today)
        }
        val examCount = lessons.count { it.cell.isExam }
        val courseCount = lessons.size - examCount

        return lessons + LessonTimelineEntry.Holiday(
            isWinterHoliday = isWinter,
            totalLessons = courseCount,
            totalExams = examCount
        )
    }

    /**
     * 定位初始卡片索引：
     * - 正在上的课优先；
     * - 不在上课时，定位到下一节课（含后续日期与考试）；
     * - 全部结束或处于寒暑假模拟时，定位到末卡「期末快乐课」。
     */
    fun resolveInitialIndex(
        entries: List<LessonTimelineEntry>,
        today: LocalDate = LocalDate.now(),
        now: LocalTime = LocalTime.now(),
        currentWeekFallback: Int = 1,
        forceHoliday: Boolean = false
    ): Int {
        if (entries.isEmpty()) return 0
        if (forceHoliday ||
            DebugScheduleMock.mode == DebugScheduleMode.WINTER_HOLIDAY ||
            DebugScheduleMock.mode == DebugScheduleMode.SUMMER_HOLIDAY
        ) {
            return entries.lastIndex
        }
        val todayDay = today.dayOfWeek.value
        val match = entries.indexOfFirst { entry ->
            when (entry) {
                is LessonTimelineEntry.Holiday -> false
                is LessonTimelineEntry.Lesson -> {
                    val state = temporalStateOf(entry, today, now, currentWeekFallback, todayDay)
                    state == LessonTemporalState.ONGOING || state == LessonTemporalState.UPCOMING
                }
            }
        }
        return if (match >= 0) match else entries.lastIndex
    }

    fun temporalStateOf(
        lesson: LessonTimelineEntry.Lesson,
        today: LocalDate,
        now: LocalTime,
        currentWeekFallback: Int = 1,
        todayDayFallback: Int = today.dayOfWeek.value
    ): LessonTemporalState {
        val date = lesson.date
        if (date != null) {
            return when {
                date.isBefore(today) -> LessonTemporalState.PAST
                date.isAfter(today) -> LessonTemporalState.UPCOMING
                lesson.startTime == null || lesson.endTime == null -> LessonTemporalState.UPCOMING
                !now.isBefore(lesson.endTime) -> LessonTemporalState.PAST
                !now.isBefore(lesson.startTime) -> LessonTemporalState.ONGOING
                else -> LessonTemporalState.UPCOMING
            }
        }
        return when {
            lesson.week < currentWeekFallback -> LessonTemporalState.PAST
            lesson.week > currentWeekFallback -> LessonTemporalState.UPCOMING
            lesson.cell.day < todayDayFallback -> LessonTemporalState.PAST
            lesson.cell.day > todayDayFallback -> LessonTemporalState.UPCOMING
            lesson.startTime == null || lesson.endTime == null -> LessonTemporalState.UPCOMING
            !now.isBefore(lesson.endTime) -> LessonTemporalState.PAST
            !now.isBefore(lesson.startTime) -> LessonTemporalState.ONGOING
            else -> LessonTemporalState.UPCOMING
        }
    }

    private fun resolveTimeRange(cell: TimetableCell): Pair<LocalTime, LocalTime>? {
        TimetableOverrides.effectiveTimeRangeOf(cell)?.let { return it }
        if (cell.isExam) return null
        val fallbackSlot = CombineSlots.getOrNull(cell.sectionIndex - 1) ?: CombineSlots.first()
        return LocalTime.parse(fallbackSlot.start) to LocalTime.parse(fallbackSlot.end)
    }

    private fun examDedupKey(courseId: String, courseName: String, examTime: String): String =
        "${courseId.trim()}|${courseName.trim()}|${examTime.trim()}"
}
