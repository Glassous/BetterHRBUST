package com.glassous.betterhrbust.widget

import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.parser.AcademicParsers
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class DualDayAgendaPolicyTest {
    private val date = LocalDate.parse("2026-12-29")
    private val now = LocalTime.parse("09:05")
    private fun c(name:String,time:String="08:10–09:50",cancelled:Boolean=false,ongoing:Boolean=false,tag:String="") =
        WidgetCourse(name,"示例楼A301",time,ongoing,tag=tag,cancelled=cancelled)
    private fun e(id:String,time:String)=ExamItem(id,"示例考试 $id",time,"","正常考试",null,false)
    private fun project(time:String,vararg exams:ExamItem)=DualDayAgendaPolicy.projectExams(exams.toList(),LocalDateTime.parse(time)) { raw ->
        AcademicParsers.parseExamDateTime(raw)?.let { WidgetExamTiming(it.date,it.start,it.end) }
    }
    private fun plan(width:Int=320,height:Int=220,font:Float=1f,allowShift:Boolean=false,
        left:List<WidgetCourse> = listOf(c("今日一"),c("今日二","10:10–11:50")),
        right:List<WidgetCourse> = listOf(c("明日一")),after:List<WidgetCourse> = listOf(c("后日一")),
        missingToday:Boolean=false,missingTomorrow:Boolean=false,missingAfter:Boolean=false,
        message:String="",finished:Boolean=false,exams:Boolean=false,examCache:Boolean=true,undated:Int=0,
        today:LocalDate=date,clock:LocalTime=now)=DualDayAgendaPolicy.build(today,clock,16,left,right,after,
            missingToday,missingTomorrow,missingAfter,message,finished,exams,examCache,undated,allowShift,width,height,font)

    @Test fun normalFourByTwoAndFourByThreeBothKeepTwoDaysAndRealCounts() {
        for(height in listOf(140,180,240)) {
            val p=plan(height=height)
            assertEquals(DualDayLayout.COLUMNS,p.layout)
            assertEquals("今天 12/29",p.left.title)
            assertEquals("明天 12/30",p.right.title)
            assertEquals(2,p.left.items.size);assertEquals(1,p.right.items.size)
            assertTrue(p.left.subtitle.contains("2/2"))
            assertTrue(p.right.subtitle.contains("1节"))
            assertTrue(p.left.items.first().ongoing)
        }
    }

    @Test fun narrowTallStackPreservesBothListsInsteadOfHidingTomorrow() {
        for ((w,h,f) in listOf(Triple(180,220,1f),Triple(320,240,1.5f),Triple(360,400,2f))) {
            val p=plan(w,h,f)
            assertEquals(DualDayLayout.STACKED,p.layout)
            assertEquals(2,p.left.items.size)
            assertEquals(1,p.right.items.size)
        }
    }

    @Test fun smallestWidgetStillNamesBothDaysAndActualCounts() {
        for ((w,h) in listOf(110 to 50,180 to 100,320 to 90)) {
            val p=plan(w,h)
            assertEquals(DualDayLayout.SUMMARY,p.layout)
            assertEquals("今 2节 · 明 1节",p.summary)
            assertTrue(p.summaryDetail.contains("今天 08:10"))
        }
    }

    @Test fun fixedWidgetNeverShiftsWhenTodayEndsAndAutomaticVariantDoes() {
        val left=listOf(c("结束","08:10–09:50"))
        val right=listOf(c("明日"))
        val fixed=plan(left=left,right=right,clock=LocalTime.NOON)
        assertEquals("今天 12/29",fixed.left.title)
        assertEquals("今日已结束",fixed.left.emptyTitle)
        assertEquals("明天 12/30",fixed.right.title)
        val shifted=plan(left=left,right=right,clock=LocalTime.NOON,allowShift=true)
        assertEquals("明天 12/30",shifted.left.title)
        assertEquals("后天 12/31",shifted.right.title)
        assertEquals("后日一",shifted.right.items.single().name)
        assertEquals("今日已上 1/1",shifted.progressLabel)
    }

    @Test fun shiftingUsesActualDayAfterTomorrowAvailability() {
        val p=plan(left=emptyList(),allowShift=true,after=emptyList(),missingAfter=true)
        assertEquals("后天 12/31",p.right.title)
        assertEquals("课表待同步",p.right.emptyTitle)
        val blocked=plan(left=emptyList(),right=emptyList(),allowShift=true,missingTomorrow=true)
        assertEquals("今天 12/29",blocked.left.title)
        assertTrue(blocked.right.subtitle.contains("待同步"))
    }

    @Test fun examsRemainVisibleAfterSemesterClassesFinish() {
        val p=plan(left=listOf(c("期末考试",tag="考试")),finished=true,exams=true)
        assertFalse(p.holiday)
        assertEquals("期末考试",p.left.items.single().name)
        assertTrue(plan(left=emptyList(),right=emptyList(),finished=true).holiday)
        assertFalse(plan(left=emptyList(),right=emptyList(),finished=true,examCache=false).holiday)
    }

    @Test fun unknownExamTimeNeverBecomesArtificialEightToTenOrCompletes() {
        val result=project("2026-12-29T22:00:00",e("U","2026-12-29"),e("I","2026-12-29 11:30--10:30"))
        val courses=result.byDate[date]!!
        assertEquals(2,courses.size)
        assertTrue(courses.all { it.time=="时间待定" && !it.ongoing })
        val progress=DualDayAgendaPolicy.progress(courses,LocalTime.parse("23:00"))
        assertEquals(0,progress.completed)
        assertEquals(2,progress.remaining.size)
        assertEquals(date.plusDays(1).atStartOfDay(),DualDayAgendaPolicy.boundaries(date,LocalTime.parse("23:00"),courses))
    }

    @Test fun examDateUnknownNeverInventsADayOrHoliday() {
        val result=project("2026-12-29T08:00:00",e("U","待定"),e("F","2026-12-30 08:10--09:50"),
            e("P","2026-12-28 08:10--09:50"))
        assertEquals(1,result.undatedCount)
        assertEquals(2,result.activeExams.size)
        assertNull(result.activeExams.first().countdownDays)
        assertEquals(setOf(date.plusDays(1)),result.byDate.keys)
        val p=plan(left=emptyList(),right=result.byDate[date.plusDays(1)]!!,finished=true,exams=true,undated=1)
        assertFalse(p.holiday)
        assertEquals("1场考试日期待定",p.footer)
        assertTrue(p.showFooter)
    }

    @Test fun actualExamEndRemovesItFromUpcomingButRetainsTodayCompletedCount() {
        val result=project("2026-12-29T09:50:00",e("E","2026-12-29 08:10--09:50"))
        assertTrue(result.activeExams.isEmpty())
        assertEquals("08:10–09:50",result.byDate[date]!!.single().time)
        assertEquals(1,DualDayAgendaPolicy.progress(result.byDate[date]!!,LocalTime.parse("09:50")).completed)
    }

    @Test fun trueBoundariesStartEndAndCampusMidnight() {
        val courses=listOf(c("X"),c("Y","10:10–11:50"),c("停","09:55–10:00",true))
        assertEquals(date.atTime(8,10),DualDayAgendaPolicy.boundaries(date,LocalTime.parse("08:00"),courses))
        assertEquals(date.atTime(9,50),DualDayAgendaPolicy.boundaries(date,LocalTime.parse("08:10"),courses))
        assertEquals(date.atTime(10,10),DualDayAgendaPolicy.boundaries(date,LocalTime.parse("09:50"),courses))
        assertEquals(date.plusDays(1).atStartOfDay(),DualDayAgendaPolicy.boundaries(date,LocalTime.parse("11:50"),courses))
        val instant=Instant.parse("2026-12-29T16:00:00Z")
        val local=instant.atZone(DualDayAgendaPolicy.academicZone).toLocalDateTime()
        assertEquals("2026-12-30T00:00",local.toString())
        assertEquals("今天 12/30",plan(today=local.toLocalDate(),clock=local.toLocalTime()).left.title)
    }

    @Test fun cancelledCoursesAreLabelledButNeverCountedOrScheduled() {
        val p=plan(left=listOf(c("停课","10:10–11:50",true),c("真实课程","13:30–15:10")))
        assertEquals(listOf("停课","真实课程"),p.left.items.map{it.name})
        assertEquals("今 1节 · 明 1节",p.summary)
        assertTrue(p.left.subtitle.contains("剩 1/1"))
        assertEquals(date.atTime(13,30),DualDayAgendaPolicy.boundaries(date,now,p.left.items))
    }

    @Test fun actualClockOverrulesCachedOngoingBoolean() {
        val p=plan(left=listOf(c("正在上课",ongoing=false),c("稍后","10:10–11:50",ongoing=true)))
        assertTrue(p.left.items[0].ongoing)
        assertFalse(p.left.items[1].ongoing)
        assertFalse(plan(right=listOf(c("明天",ongoing=true))).right.items.single().ongoing)
    }

    @Test fun partialCacheRetainsKnownExamAndDoesNotSayZeroClasses() {
        val p=plan(left=listOf(c("真实考试",tag="考试")),right=emptyList(),missingToday=true,missingTomorrow=true,
            message="打开课表同步数据",examCache=false)
        assertEquals("真实考试",p.left.items.single().name)
        assertTrue(p.left.subtitle.contains("课表待同步"))
        assertEquals("打开课表同步数据",p.right.emptyTitle)
        assertEquals("今日待同步",p.progressLabel)
    }

    @Test fun everyItemWithLongTitleAndManyCoursesRemainsInPlan() {
        val data=(1..20).map{c("非常长的课程名称与实验教学项目第${it}组")}
        for(w in listOf(110,180,320,480)) {
            val p=plan(width=w,left=data,right=data)
            assertEquals(20,p.left.items.size)
            assertEquals(20,p.right.items.size)
            assertTrue(p.left.items.any{it.name.endsWith("20组")})
        }
    }

    @Test fun staleOwnerCannotServePrivateRowsAfterAnAccountOrSessionChange() {
        val a=WidgetOwnerIdentity("A","loginA",11)
        assertTrue(a.mayReadRows(a.copy()))
        assertFalse(a.mayReadRows(WidgetOwnerIdentity("B","loginB",12)))
        assertFalse(a.mayReadRows(a.copy(loginAt=12)))
        assertFalse(a.mayReadRows(a.copy(username="other")))
        assertFalse(a.mayReadRows(a.copy(studentId="B")))
        assertFalse(a.mayReadRows(null))
        val loggedOut=WidgetOwnerIdentity("","",0)
        assertTrue(loggedOut.matches(loggedOut.copy()))
        assertFalse(loggedOut.mayReadRows(loggedOut.copy()))
    }

    @Test fun launcherOrientationUsesCoherentActualSizeRatherThanMixedMinima() {
        val sizes=listOf(320 to 220,500 to 140)
        assertEquals(320 to 220,DualDayAgendaPolicy.viewport(sizes,320,140,500,220,false))
        assertEquals(500 to 140,DualDayAgendaPolicy.viewport(sizes,320,140,500,220,true))
        assertEquals(320 to 220,DualDayAgendaPolicy.viewport(emptyList(),320,140,500,220,false))
        assertEquals(500 to 140,DualDayAgendaPolicy.viewport(emptyList(),320,140,500,220,true))
        assertEquals(110 to 50,DualDayAgendaPolicy.viewport(listOf(0 to 0,110 to 50),0,0,0,0,false))
        assertEquals(300 to 180,DualDayAgendaPolicy.viewport(emptyList(),0,0,0,0,false))
    }

    @Test fun delayedApi30FactoryCannotServeNextDaysBeneathOldMidnightHeaders() {
        val before=plan(today=date,clock=LocalTime.parse("23:59:59"))
        val stamp=DualDayAdapterStamp(date,LocalTime.parse("23:59:59"),before.left.date,before.right.date,
            before.left.subtitle,before.right.subtitle,before.progressLabel)
        assertTrue(stamp.matches(date,before))
        val later=plan(today=date.plusDays(1),clock=LocalTime.MIDNIGHT)
        assertFalse(stamp.matches(date.plusDays(1),later))
    }

    @Test fun delayedApi30FactoryPinsLastLessonClockAndRejectsNewCounts() {
        val classroom=listOf(c("末节","08:10–09:50"))
        val before=plan(left=classroom, clock=LocalTime.parse("09:49:59"),allowShift=true)
        val stamp=DualDayAdapterStamp(date,LocalTime.parse("09:49:59"),before.left.date,before.right.date,
            before.left.subtitle,before.right.subtitle,before.progressLabel)
        val regenerated=plan(left=classroom,clock=stamp.snapshotTime,allowShift=true)
        assertTrue(stamp.matches(date,regenerated))
        val shifted=plan(left=classroom,clock=LocalTime.parse("09:50"),allowShift=true)
        assertFalse(stamp.matches(date,shifted))
        val newerData=plan(left=classroom+c("新同步","10:10–11:50"),clock=stamp.snapshotTime,allowShift=true)
        assertFalse(stamp.matches(date,newerData))
    }
}
