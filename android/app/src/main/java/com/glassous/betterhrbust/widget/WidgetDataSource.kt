package com.glassous.betterhrbust.widget

import android.content.Context
import com.glassous.betterhrbust.core.util.ExamRoomReminder
import com.glassous.betterhrbust.data.sync.AcademicSyncManager
import com.glassous.betterhrbust.wear.contract.WatchExamOverlap
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableResult
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.ui.theme.CourseColorPalette
import com.glassous.betterhrbust.core.util.TimetableOverrides
import com.glassous.betterhrbust.feature.timetable.SectionMode
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalTime

data class WidgetSnapshot(
    val prefs: AppPreferences,
    val date: LocalDate,
    val time: LocalTime,
    val week: Int?,
    val today: List<WidgetCourse>,
    val tomorrow: List<WidgetCourse>,
    val tomorrowUnknown: Boolean,
    val dayAfterTomorrow: List<WidgetCourse>,
    val dayAfterTomorrowUnknown: Boolean,
    val semesterCoursesFinished: Boolean,
    val hasUpcomingExams: Boolean,
    val isWinterHoliday: Boolean,
    val message: String,
    val upcomingExams: List<com.glassous.betterhrbust.core.model.ExamItem> = emptyList(),
    val examOverlap:WatchExamOverlap? = null
) {
    val isHolidayEgg: Boolean get() = semesterCoursesFinished && !hasUpcomingExams
}

/** Provider 与旧版 Android 列表服务读取同一份已核验的离线缓存。 */
object WidgetDataSource {
    private val json=Json { ignoreUnknownKeys=true }
    suspend fun load(context: Context): WidgetSnapshot? {
        val app=context.applicationContext as BetterHrbustApp
        val prefs=app.preferencesManager.preferencesFlow.first()
        val date=LocalDate.now();val time=LocalTime.now()
        val debugMode=com.glassous.betterhrbust.core.util.DebugScheduleMock.mode
        if (debugMode == com.glassous.betterhrbust.core.util.DebugScheduleMode.WINTER_HOLIDAY ||
            debugMode == com.glassous.betterhrbust.core.util.DebugScheduleMode.SUMMER_HOLIDAY) {
            return WidgetSnapshot(
                prefs = prefs,
                date = date,
                time = time,
                week = null,
                today = emptyList(),
                tomorrow = emptyList(),
                tomorrowUnknown = false,
                dayAfterTomorrow = emptyList(),
                dayAfterTomorrowUnknown = false,
                semesterCoursesFinished = true,
                hasUpcomingExams = false,
                isWinterHoliday = debugMode == com.glassous.betterhrbust.core.util.DebugScheduleMode.WINTER_HOLIDAY,
                message = ""
            )
        }
        val week=prefs.teachingWeekOn(date)
        val profile=if(prefs.studentId.isBlank())null else app.database.profileDao().getProfile(prefs.username).first()
        val verified=profile?.let { runCatching { json.decodeFromString<PersonalInfo>(it.json).studentNumber==prefs.username }.getOrDefault(false) }==true
        val expectedSemesterId = prefs.currentSemesterId
        val semesterScope = prefs.currentSemesterScope()
        val entity = if (verified) {
            app.database.timetableDao().getTimetable(prefs.studentId).first()
                ?.takeIf { expectedSemesterId != null && it.semesterId == expectedSemesterId }
        } else null
        val table=entity?.let { runCatching { AcademicParsers.normalizeTimetableCells(json.decodeFromString<TimetableResult>(it.json)) }.getOrNull() }
        val overrideEntity=if(verified)app.database.timetableOverrideDao().getOverrides(prefs.studentId).first() else null
        val overrides=overrideEntity?.let { runCatching { json.decodeFromString<TimetableOverridesPayload>(it.json) }.getOrNull() } ?: TimetableOverridesPayload()
        val scopedOverrides = TimetableOverrides.scopeToSemester(overrides, semesterScope?.semesterId)
        val examEntity=if(verified)app.database.examDao().getExams(prefs.studentId).first() else null
        val exams=examEntity?.let { runCatching { AcademicParsers.refreshExamCountdown(json.decodeFromString<List<com.glassous.betterhrbust.core.model.ExamItem>>(it.json)) }.getOrNull() }.orEmpty()
        val nextWeek=prefs.teachingWeekOn(date.plusDays(1))
        val afterTomorrowDate=date.plusDays(2)
        val afterTomorrowWeek=prefs.teachingWeekOn(afterTomorrowDate)
        val weeks = mutableMapOf<Int, List<TimetableCell>>()
        fun cellsFor(target: Int?): List<TimetableCell> {
            if (target == null || table == null) return emptyList()
            return weeks.getOrPut(target) {
                TimetableOverrides.buildEffectiveTimetableCells(
                    table.cells, target, SectionMode.COMBINE, scopedOverrides, exams, prefs::teachingWeekOn, semesterScope
                )
            }
        }
        val todayCells = cellsFor(week)
        val tomorrowCells = cellsFor(nextWeek)
        val afterTomorrowCells = cellsFor(afterTomorrowWeek)
        CourseColorPalette.register(buildList {
            for (cell in table?.cells.orEmpty()) add(colorKeyOf(cell))
            for (cells in weeks.values) for (cell in cells) add(colorKeyOf(cell))
        })
        val today=if(week!=null && table!=null && debugMode == com.glassous.betterhrbust.core.util.DebugScheduleMode.NONE)TimetableWidgetModel.dayCourses(todayCells,week,date,time) else emptyList()
        var tomorrow=if(nextWeek!=null && table!=null)TimetableWidgetModel.dayCourses(tomorrowCells,nextWeek,date.plusDays(1)) else emptyList()
        var dayAfterTomorrow=if(afterTomorrowWeek!=null && table!=null)TimetableWidgetModel.dayCourses(afterTomorrowCells,afterTomorrowWeek,afterTomorrowDate) else emptyList()
        if (debugMode == com.glassous.betterhrbust.core.util.DebugScheduleMode.TODAY_FINISHED) {
            if (tomorrow.isEmpty()) {
                tomorrow = listOf(
                    WidgetCourse("高等数学（模拟）", "东1-201", "08:10–09:50", false),
                    WidgetCourse("数据结构（模拟）", "实验楼305", "13:30–15:10", false)
                )
            }
            if (dayAfterTomorrow.isEmpty()) {
                dayAfterTomorrow = listOf(
                    WidgetCourse("大学英语（模拟）", "东2-104", "10:10–11:50", false),
                    WidgetCourse("操作系统（模拟）", "主楼402", "15:30–17:10", false)
                )
            }
        }
        val advance=if(table!=null) com.glassous.betterhrbust.core.util.ScheduleAdvance.resolve(
            rawCells=table.cells,
            overrides=scopedOverrides,
            exams=exams,
            currentWeek=week,
            semesterTeachingWeeks=prefs.semesterTeachingWeeks,
            today=date,
            now=time,
            weekForDate = prefs::teachingWeekOn,
            currentWeekCells = todayCells,
            semesterScope = semesterScope
        ) else null
        val current=app.preferencesManager.preferencesFlow.first()
        if(current.username!=prefs.username || current.studentId!=prefs.studentId || current.lastLoginAt!=prefs.lastLoginAt)return null
        val message=when {
            prefs.studentId.isBlank()->"打开应用登录"
            !verified->"打开应用核验账号"
            table==null->"打开课表同步数据"
            week==null && com.glassous.betterhrbust.core.util.SchoolCalendar.semesterOn(date)!=null->"假期快乐"
            week==null->"打开应用同步教学周"
            else->""
        }
        val hasExams=com.glassous.betterhrbust.core.util.ScheduleAdvance.hasUpcomingExams(exams, semesterScope)
        val winter=com.glassous.betterhrbust.core.util.ScheduleAdvance.isWinterOn(date)
        return WidgetSnapshot(
            prefs = prefs,
            date = date,
            time = time,
            week = week,
            today = today,
            tomorrow = tomorrow,
            tomorrowUnknown = nextWeek==null,
            dayAfterTomorrow = dayAfterTomorrow,
            dayAfterTomorrowUnknown = afterTomorrowWeek==null,
            semesterCoursesFinished = advance?.semesterCoursesFinished == true,
            hasUpcomingExams = hasExams,
            isWinterHoliday = winter,
            message = message,
            upcomingExams = exams.filter { it.isUpcoming },
            examOverlap = if (examEntity != null && !prefs.sessionExpired && !app.syncManager.isSyncing.value) {
                val failed = app.syncManager.report.value?.failures?.containsKey(AcademicSyncManager.Item.EXAMS) == true
                ExamRoomReminder.overlap(exams, examEntity.updatedAt, failed, System.currentTimeMillis())?.let {
                    WatchExamOverlap(it.label, examEntity.updatedAt, it.until)
                }
            } else null
        )
    }
}
