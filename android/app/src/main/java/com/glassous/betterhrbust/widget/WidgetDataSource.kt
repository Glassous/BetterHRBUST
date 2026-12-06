package com.glassous.betterhrbust.widget

import android.content.Context
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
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
    val message: String
)

/** Provider 与旧版 Android 列表服务读取同一份已核验的离线缓存。 */
object WidgetDataSource {
    private val json=Json { ignoreUnknownKeys=true }
    suspend fun load(context: Context): WidgetSnapshot? {
        val app=context.applicationContext as BetterHrbustApp
        val prefs=app.preferencesManager.preferencesFlow.first()
        val date=LocalDate.now();val time=LocalTime.now()
        val week=prefs.teachingWeekOn(date)
        val profile=if(prefs.studentId.isBlank())null else app.database.profileDao().getProfile(prefs.username).first()
        val verified=profile?.let { runCatching { json.decodeFromString<PersonalInfo>(it.json).studentNumber==prefs.username }.getOrDefault(false) }==true
        val entity=if(verified)app.database.timetableDao().getTimetable(prefs.studentId).first() else null
        val table=entity?.let { runCatching { AcademicParsers.normalizeTimetableCells(json.decodeFromString<TimetableResult>(it.json)) }.getOrNull() }
        val overrideEntity=if(verified)app.database.timetableOverrideDao().getOverrides(prefs.studentId).first() else null
        val overrides=overrideEntity?.let { runCatching { json.decodeFromString<TimetableOverridesPayload>(it.json) }.getOrNull() } ?: TimetableOverridesPayload()
        val examEntity=if(verified)app.database.examDao().getExams(prefs.studentId).first() else null
        val exams=examEntity?.let { runCatching { AcademicParsers.refreshExamCountdown(json.decodeFromString<List<com.glassous.betterhrbust.core.model.ExamItem>>(it.json)) }.getOrNull() }.orEmpty()
        val nextWeek=prefs.teachingWeekOn(date.plusDays(1))
        val afterTomorrowDate=date.plusDays(2)
        val afterTomorrowWeek=prefs.teachingWeekOn(afterTomorrowDate)
        val todayCells=if(week!=null && table!=null) TimetableOverrides.buildEffectiveTimetableCells(table.cells, week, SectionMode.COMBINE, overrides, exams, prefs::teachingWeekOn) else emptyList()
        val tomorrowCells=if(nextWeek!=null && table!=null) TimetableOverrides.buildEffectiveTimetableCells(table.cells, nextWeek, SectionMode.COMBINE, overrides, exams, prefs::teachingWeekOn) else emptyList()
        val afterTomorrowCells=if(afterTomorrowWeek!=null && table!=null) TimetableOverrides.buildEffectiveTimetableCells(table.cells, afterTomorrowWeek, SectionMode.COMBINE, overrides, exams, prefs::teachingWeekOn) else emptyList()
        CourseColorPalette.register((table?.cells.orEmpty() + todayCells + tomorrowCells + afterTomorrowCells).map { cell->CourseColorPalette.keyOf(cell.courseName,cell.courseSeq,cell.courseId,cell.id) })
        val today=if(week!=null && table!=null)TimetableWidgetModel.dayCourses(todayCells,week,date,time) else emptyList()
        val tomorrow=if(nextWeek!=null && table!=null)TimetableWidgetModel.dayCourses(tomorrowCells,nextWeek,date.plusDays(1)) else emptyList()
        val dayAfterTomorrow=if(afterTomorrowWeek!=null && table!=null)TimetableWidgetModel.dayCourses(afterTomorrowCells,afterTomorrowWeek,afterTomorrowDate) else emptyList()
        val advance=if(table!=null) com.glassous.betterhrbust.core.util.ScheduleAdvance.resolve(
            rawCells=table.cells,
            overrides=overrides,
            exams=exams,
            currentWeek=week,
            semesterTeachingWeeks=prefs.semesterTeachingWeeks,
            today=date,
            now=time,
            weekForDate=prefs::teachingWeekOn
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
            message = message
        )
    }
}
