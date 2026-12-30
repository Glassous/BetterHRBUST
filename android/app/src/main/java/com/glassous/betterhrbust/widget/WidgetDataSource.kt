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
import java.time.LocalDateTime
import java.time.LocalTime

internal fun AppPreferences.widgetOwnerIdentity()=WidgetOwnerIdentity(studentId,username,lastLoginAt)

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
    val examOverlap:WatchExamOverlap? = null,
    // Dual-day agenda uses actual exam times rather than the timetable's visual
    // placeholder anchors for unscheduled exam times.
    val dualToday: List<WidgetCourse> = today,
    val dualTomorrow: List<WidgetCourse> = tomorrow,
    val dualAfterTomorrow: List<WidgetCourse> = dayAfterTomorrow,
    val dualTodayUnknown: Boolean = message.isNotBlank() && message != "假期快乐",
    val dualTomorrowUnknown: Boolean = tomorrowUnknown,
    val dualAfterTomorrowUnknown: Boolean = dayAfterTomorrowUnknown,
    val dualExamsLoaded: Boolean = true,
    val dualUndatedExams: Int = 0,
    val examHistoryComplete: Boolean = false
) {
    val isHolidayEgg: Boolean get() = semesterCoursesFinished && !hasUpcomingExams && dualExamsLoaded && !dualTodayUnknown
    internal fun dualPlan(width: Int,height: Int,fontScale: Float,allowShift: Boolean,clock:LocalTime=time): DualDayAgenda =
        DualDayAgendaPolicy.build(date,clock,week,dualToday,dualTomorrow,dualAfterTomorrow,
            dualTodayUnknown,dualTomorrowUnknown,dualAfterTomorrowUnknown,message,
            semesterCoursesFinished,hasUpcomingExams,dualExamsLoaded,dualUndatedExams,allowShift,width,height,fontScale)
}

/** Provider 与旧版 Android 列表服务读取同一份已核验的离线缓存。 */
object WidgetDataSource {
    private val json=Json { ignoreUnknownKeys=true }
    suspend fun load(context: Context): WidgetSnapshot? {
        val app=context.applicationContext as BetterHrbustApp
        val prefs=app.preferencesManager.preferencesFlow.first()
        val now = LocalDateTime.now(DualDayAgendaPolicy.academicZone)
        val date = now.toLocalDate()
        val time = now.toLocalTime()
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
                message = "",
                examHistoryComplete = true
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
        val examCache = examEntity?.let {
            runCatching { json.decodeFromString<List<com.glassous.betterhrbust.core.model.ExamItem>>(it.json) }.getOrNull()
        }
        val examProjection = DualDayAgendaPolicy.projectExams(examCache.orEmpty(),now) { raw ->
            AcademicParsers.parseExamDateTime(raw)?.let { WidgetExamTiming(it.date,it.start,it.end) }
        }
        val exams = AcademicParsers.refreshExamCountdown(examCache.orEmpty())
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
            for (rows in examProjection.byDate.values) for (exam in rows) add(exam.colorKey)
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
        if(!prefs.widgetOwnerIdentity().matches(current.widgetOwnerIdentity()))return null
        fun knownNoTeaching(day: LocalDate): Boolean =
            semesterScope?.let { it.containsDate(day) && day.isAfter(it.teachingEndDate) } == true
        fun unknown(day:LocalDate, teachingWeek:Int?):Boolean =
            !verified || table==null || (teachingWeek==null && !knownNoTeaching(day))
        val hasExams = examProjection.activeExams.isNotEmpty()
        val message=when {
            prefs.studentId.isBlank()->"打开应用登录"
            !verified->"打开应用核验账号"
            table==null->"打开课表同步数据"
            week==null && knownNoTeaching(date) && !hasExams && examCache!=null->"假期快乐"
            week==null && !knownNoTeaching(date)->"打开应用同步教学周"
            else->""
        }
        fun dualRows(day:LocalDate, teachingWeek:Int?, cells:List<TimetableCell>, original:List<WidgetCourse>):List<WidgetCourse> {
            val projected = if (debugMode != com.glassous.betterhrbust.core.util.DebugScheduleMode.NONE) original
                else if (teachingWeek!=null && table!=null) TimetableWidgetModel.dayCourses(
                    cells.filterNot { it.isExam }, teachingWeek, day, if(day==date) time else null
                ) else emptyList()
            return DualDayAgendaPolicy.sorted(projected+examProjection.byDate[day].orEmpty())
        }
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
            semesterCoursesFinished = advance?.semesterCoursesFinished == true || knownNoTeaching(date),
            hasUpcomingExams = hasExams,
            isWinterHoliday = winter,
            message = message,
            upcomingExams = examProjection.activeExams,
            examOverlap = if (examEntity != null && !prefs.sessionExpired && !app.syncManager.isSyncing.value) {
                val failed = app.syncManager.report.value?.failures?.containsKey(AcademicSyncManager.Item.EXAMS) == true
                ExamRoomReminder.overlap(exams, examEntity.updatedAt, failed, System.currentTimeMillis())?.let {
                    WatchExamOverlap(it.label, examEntity.updatedAt, it.until)
                }
            } else null,
            dualToday = dualRows(date,week,todayCells,today),
            dualTomorrow = dualRows(date.plusDays(1),nextWeek,tomorrowCells,tomorrow),
            dualAfterTomorrow = dualRows(afterTomorrowDate,afterTomorrowWeek,afterTomorrowCells,dayAfterTomorrow),
            dualTodayUnknown = unknown(date,week),
            dualTomorrowUnknown = unknown(date.plusDays(1),nextWeek),
            dualAfterTomorrowUnknown = unknown(afterTomorrowDate,afterTomorrowWeek),
            dualExamsLoaded = examCache != null,
            dualUndatedExams = examProjection.undatedCount,
            examHistoryComplete = examCache != null && examEntity?.historyComplete == true
        )
    }
}
