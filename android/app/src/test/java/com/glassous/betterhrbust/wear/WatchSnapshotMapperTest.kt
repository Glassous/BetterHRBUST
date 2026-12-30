package com.glassous.betterhrbust.wear

import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.wear.contract.WatchSnapshot
import com.glassous.betterhrbust.widget.WidgetCourse
import com.glassous.betterhrbust.widget.WidgetSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class WatchSnapshotMapperTest {
    @Test
    fun `maps courses timestamps and sorted exams`() {
        val date = LocalDate.of(2026, 12, 29)
        val zone = ZoneId.of("Asia/Shanghai")
        val snapshot = WidgetSnapshot(
            prefs = AppPreferences(),
            date = date,
            time = LocalTime.of(8, 0),
            week = 16,
            today = listOf(
                WidgetCourse("高等数学", "东1-201", "08:10–09:50", ongoing = false, tag = "调课")
            ),
            tomorrow = listOf(
                WidgetCourse("数据结构", "主楼305", "10:10–11:50", ongoing = false)
            ),
            tomorrowUnknown = false,
            dayAfterTomorrow = emptyList(),
            dayAfterTomorrowUnknown = false,
            semesterCoursesFinished = false,
            hasUpcomingExams = true,
            isWinterHoliday = false,
            message = "",
            upcomingExams = listOf(
                ExamItem("c2", "编译原理", "2027-01-10 09:00", "东2-301", "必修", countdownDays = 12, isUpcoming = true),
                ExamItem("c1", "操作系统", "2027-01-03 14:00", "主楼201", "必修", countdownDays = 5, isUpcoming = true),
                ExamItem("c0", "已考科目", "2026-12-20 09:00", "主楼101", "必修", countdownDays = -9, isUpcoming = false)
            )
        )

        val mapped = WatchSnapshotMapper.fromWidgetSnapshot(snapshot, nowEpochMs = 12345L, zoneId = zone)
        assertEquals(16, mapped.teachingWeek)
        assertEquals("2026-12-29", mapped.dateIso)
        assertEquals(WatchSnapshot.HOLIDAY_NONE, mapped.holidayState)
        assertEquals(1, mapped.today.size)
        assertNotNull(mapped.today.first().startEpochMs)
        assertNotNull(mapped.today.first().endEpochMs)
        assertEquals(2, mapped.upcomingExams.size)
        assertEquals("操作系统", mapped.upcomingExams.first().courseName)
    }

    @Test
    fun `maps winter holiday state`() {
        val snapshot = WidgetSnapshot(
            prefs = AppPreferences(),
            date = LocalDate.of(2027, 1, 20),
            time = LocalTime.of(10, 0),
            week = null,
            today = emptyList(),
            tomorrow = emptyList(),
            tomorrowUnknown = false,
            dayAfterTomorrow = emptyList(),
            dayAfterTomorrowUnknown = false,
            semesterCoursesFinished = true,
            hasUpcomingExams = false,
            isWinterHoliday = true,
            message = "",
            examHistoryComplete = true
        )
        val mapped = WatchSnapshotMapper.fromWidgetSnapshot(snapshot)
        assertEquals(WatchSnapshot.HOLIDAY_WINTER, mapped.holidayState)
        assertEquals(true, mapped.examHistoryComplete)
        val unverified = WatchSnapshotMapper.fromWidgetSnapshot(snapshot.copy(examHistoryComplete = false))
        assertEquals(WatchSnapshot.HOLIDAY_FINISHED, unverified.holidayState)
        assertEquals(false, unverified.examHistoryComplete)
    }

    @Test
    fun `shared campus snapshot never converts a pending exam to a fake epoch`() {
        val date=LocalDate.of(2026,12,29)
        val original=WidgetCourse("旧占位考试","D301","08:00–10:00",false,tag="考试")
        val exact=WidgetCourse("准确课程","D301","10:10–11:50",false)
        val unknown=WidgetCourse("待定考试","考场待定","时间待定",false,tag="考试")
        val snapshot=WidgetSnapshot(
            prefs=AppPreferences(),date=date,time=LocalTime.of(8,0),week=16,
            today=listOf(original),tomorrow=emptyList(),tomorrowUnknown=false,
            dayAfterTomorrow=emptyList(),dayAfterTomorrowUnknown=false,
            semesterCoursesFinished=false,hasUpcomingExams=true,isWinterHoliday=false,message="",
            dualToday=listOf(exact,unknown),dualTomorrowUnknown=true
        )
        val mapped=WatchSnapshotMapper.fromWidgetSnapshot(snapshot)
        assertEquals(listOf("准确课程","待定考试"),mapped.today.map{it.name})
        assertEquals(date.atTime(10,10).atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli(),
            mapped.today.first().startEpochMs)
        assertEquals(null,mapped.today.last().startEpochMs)
        assertEquals(null,mapped.today.last().endEpochMs)
        assertEquals(true,mapped.tomorrowUnknown)
    }

    @Test
    fun `semester finished with missing exam cache is not declared winter holiday`() {
        val snapshot=WidgetSnapshot(
            prefs=AppPreferences(),date=LocalDate.of(2027,1,20),time=LocalTime.of(10,0),
            week=null,today=emptyList(),tomorrow=emptyList(),tomorrowUnknown=false,
            dayAfterTomorrow=emptyList(),dayAfterTomorrowUnknown=false,semesterCoursesFinished=true,
            hasUpcomingExams=false,isWinterHoliday=true,message="",dualExamsLoaded=false
        )
        assertEquals(WatchSnapshot.HOLIDAY_FINISHED,WatchSnapshotMapper.fromWidgetSnapshot(snapshot).holidayState)
    }
}
