package com.glassous.betterhrbust.core.util

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.feature.timetable.SectionMode
import java.time.LocalDate
import java.time.LocalTime

enum class DebugScheduleMode(val label: String, val description: String) {
    NONE("关闭模拟（真实数据）", "使用教务同步的真实课表与校历时间"),
    TODAY_FINISHED("模拟今日已结束（明天+后天）", "概览/日视图切至明日，双日小部件显示明天与后天"),
    WEEK_FINISHED("模拟本周已结束（切至下周）", "课表与周小部件自动切换至下周并带标识"),
    WINTER_HOLIDAY("模拟寒假彩蛋", "没课且无考试，展示冬日滑雪插画与寒假祝福"),
    SUMMER_HOLIDAY("模拟暑假彩蛋", "没课且无考试，展示夏日旅行插画与暑假祝福")
}

object DebugScheduleMock {
    private const val PREFS_NAME = "debug_mock_prefs"
    private const val KEY_SCHEDULE_MODE = "schedule_mode"
    private var appContext: Context? = null
    private var modeState by mutableStateOf(DebugScheduleMode.NONE)

    var mode: DebugScheduleMode
        get() = modeState
        set(value) {
            modeState = value
            appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                ?.edit()
                ?.putString(KEY_SCHEDULE_MODE, value.name)
                ?.apply()
        }

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val isDebuggable = (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!isDebuggable) {
            modeState = DebugScheduleMode.NONE
            prefs.edit().remove(KEY_SCHEDULE_MODE).apply()
            return
        }
        val raw = prefs.getString(KEY_SCHEDULE_MODE, null)
        modeState = if (raw.isNullOrBlank()) {
            DebugScheduleMode.NONE
        } else {
            runCatching { DebugScheduleMode.valueOf(raw) }.getOrDefault(DebugScheduleMode.NONE)
        }
    }

    fun sampleTomorrowCells(day: Int): List<TimetableCell> = listOf(
        TimetableCell(
            id = "mock-tmr-1",
            courseId = "MOCK101",
            day = day,
            sectionIndex = 1,
            sectionLabel = "第1,2节",
            courseName = "高等数学（模拟）",
            courseSeq = "01",
            location = "东1-201",
            teacher = "王老师",
            weeks = "1-19周",
            hoursType = "理论"
        ),
        TimetableCell(
            id = "mock-tmr-2",
            courseId = "MOCK102",
            day = day,
            sectionIndex = 3,
            sectionLabel = "第5,6节",
            courseName = "数据结构与算法（模拟）",
            courseSeq = "01",
            location = "实验楼305",
            teacher = "李老师",
            weeks = "1-19周",
            hoursType = "理论"
        )
    )
}

data class ScheduleAdvanceStatus(
    val todayFinished: Boolean,
    val weekFinished: Boolean,
    val semesterCoursesFinished: Boolean,
    val hasUpcomingExams: Boolean,
    val isWinterHoliday: Boolean,
    val activeFestival: FestivalTheme? = null,
    val tomorrow: LocalDate,
    val tomorrowDay: Int,
    val tomorrowWeek: Int?,
    val nextWeek: Int,
    val hasNextWeek: Boolean
)

object ScheduleAdvance {
    fun isWinterOn(today: LocalDate): Boolean {
        val label = SchoolCalendar.semesterOn(today)?.label.orEmpty()
        if (label.contains("秋")) return true
        if (label.contains("春")) return false
        return today.monthValue >= 11 || today.monthValue <= 3
    }

    fun hasUpcomingExams(exams: List<ExamItem>): Boolean =
        exams.any { it.isUpcoming && (it.countdownDays ?: 0) >= 0 }

    fun resolve(
        rawCells: List<TimetableCell>,
        overrides: TimetableOverridesPayload,
        exams: List<ExamItem>,
        currentWeek: Int?,
        semesterTeachingWeeks: Int,
        today: LocalDate,
        now: LocalTime,
        weekForDate: (LocalDate) -> Int?
    ): ScheduleAdvanceStatus {
        val tomorrow = today.plusDays(1)
        val tomorrowDay = tomorrow.dayOfWeek.value
        val maxWeeks = semesterTeachingWeeks.coerceAtLeast(1)
        val festival = FestivalThemes.resolve(today)
        when (DebugScheduleMock.mode) {
            DebugScheduleMode.WINTER_HOLIDAY, DebugScheduleMode.SUMMER_HOLIDAY -> {
                return ScheduleAdvanceStatus(
                    todayFinished = true,
                    weekFinished = true,
                    semesterCoursesFinished = true,
                    hasUpcomingExams = false,
                    isWinterHoliday = DebugScheduleMock.mode == DebugScheduleMode.WINTER_HOLIDAY,
                    activeFestival = festival,
                    tomorrow = tomorrow,
                    tomorrowDay = tomorrowDay,
                    tomorrowWeek = null,
                    nextWeek = currentWeek ?: 1,
                    hasNextWeek = false
                )
            }
            DebugScheduleMode.TODAY_FINISHED -> {
                val cw = (currentWeek ?: 1).coerceIn(1, maxWeeks)
                val tw = if (tomorrowDay == 1 && cw < maxWeeks) cw + 1 else cw
                return ScheduleAdvanceStatus(
                    todayFinished = true,
                    weekFinished = false,
                    semesterCoursesFinished = false,
                    hasUpcomingExams = false,
                    isWinterHoliday = isWinterOn(today),
                    activeFestival = festival,
                    tomorrow = tomorrow,
                    tomorrowDay = tomorrowDay,
                    tomorrowWeek = tw,
                    nextWeek = cw,
                    hasNextWeek = false
                )
            }
            DebugScheduleMode.WEEK_FINISHED -> {
                val cw = (currentWeek ?: 1).coerceIn(1, maxWeeks)
                val nw = (cw + 1).coerceAtMost(maxWeeks)
                return ScheduleAdvanceStatus(
                    todayFinished = true,
                    weekFinished = true,
                    semesterCoursesFinished = false,
                    hasUpcomingExams = false,
                    isWinterHoliday = isWinterOn(today),
                    activeFestival = festival,
                    tomorrow = tomorrow,
                    tomorrowDay = tomorrowDay,
                    tomorrowWeek = if (tomorrowDay == 1) nw else cw,
                    nextWeek = nw,
                    hasNextWeek = nw > cw || cw == maxWeeks
                )
            }
            DebugScheduleMode.NONE -> Unit
        }
        val winter = isWinterOn(today)
        val hasExams = hasUpcomingExams(exams)
        if (currentWeek == null) {
            return ScheduleAdvanceStatus(
                todayFinished = true,
                weekFinished = true,
                semesterCoursesFinished = true,
                hasUpcomingExams = hasExams,
                isWinterHoliday = winter,
                activeFestival = festival,
                tomorrow = tomorrow,
                tomorrowDay = tomorrowDay,
                tomorrowWeek = null,
                nextWeek = 1,
                hasNextWeek = false
            )
        }

        val todayDay = today.dayOfWeek.value
        val currentCells = TimetableOverrides.buildEffectiveTimetableCells(
            rawCells = rawCells,
            week = currentWeek,
            sectionMode = SectionMode.COMBINE,
            overrides = overrides,
            exams = exams,
            weekForDate = weekForDate
        ).filter { !it.isMovedOut && !it.isCancelled && AcademicParsers.isCourseActiveInWeek(it.weeks, currentWeek) }

        val todayRemaining = currentCells.count { it.day == todayDay && !CourseSchedule.hasEnded(it, now) }
        val todayFinished = todayRemaining == 0
        val weekFinished = todayFinished && currentCells.none { it.day > todayDay }

        var hasFutureWeekCourses = !weekFinished
        if (weekFinished && currentWeek < maxWeeks) {
            for (w in (currentWeek + 1)..maxWeeks) {
                val cells = TimetableOverrides.buildEffectiveTimetableCells(
                    rawCells = rawCells,
                    week = w,
                    sectionMode = SectionMode.COMBINE,
                    overrides = overrides,
                    exams = exams,
                    weekForDate = weekForDate
                )
                if (cells.any { !it.isMovedOut && !it.isCancelled && AcademicParsers.isCourseActiveInWeek(it.weeks, w) }) {
                    hasFutureWeekCourses = true
                    break
                }
            }
        }

        val semesterFinished = weekFinished && !hasFutureWeekCourses
        val tomorrowWeek = weekForDate(tomorrow)?.takeIf { it in 1..maxWeeks }
        val hasNextWeek = weekFinished && !semesterFinished && currentWeek < maxWeeks

        return ScheduleAdvanceStatus(
            todayFinished = todayFinished,
            weekFinished = weekFinished,
            semesterCoursesFinished = semesterFinished,
            hasUpcomingExams = hasExams,
            isWinterHoliday = winter,
            activeFestival = festival,
            tomorrow = tomorrow,
            tomorrowDay = tomorrowDay,
            tomorrowWeek = tomorrowWeek,
            nextWeek = if (hasNextWeek) currentWeek + 1 else currentWeek,
            hasNextWeek = hasNextWeek
        )
    }
}
