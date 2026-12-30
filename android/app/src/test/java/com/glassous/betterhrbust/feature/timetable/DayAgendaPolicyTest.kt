package com.glassous.betterhrbust.feature.timetable

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class DayAgendaPolicyTest {
    private fun resolve(exam:Boolean=false, examStart:String?=null, examEnd:String?=null,
                        start:String="", end:String="", text:String="") =
        DayAgendaPolicy.resolve(exam,examStart,examEnd,start,end,text,"08:10","09:50")

    @Test fun normalCourseUsesSchoolSlotButUnknownExamDoesNot() {
        val normal=resolve()!!
        assertEquals("08:10",normal.startLabel)
        assertEquals("09:50",normal.endLabel)
        assertNull(resolve(exam=true,start="08:00",end="10:00",text="时间待定"))
        assertNull(resolve(exam=true,examStart="08:00",examEnd=null,start="08:00",end="10:00"))
        assertNull(resolve(exam=true,examStart="10:00",examEnd="09:00"))
    }

    @Test fun verifiedRealExamTimeOverridesProjectionAnchor() {
        val exam=resolve(exam=true,examStart="18:00",examEnd="19:40",start="08:00",end="10:00")!!
        assertEquals("18:00",exam.startLabel)
        assertEquals("19:40",exam.endLabel)
    }

    @Test fun customPreciseAndTextRangesUseRealTimes() {
        val slot=resolve(start="14:25",end="15:10")!!
        assertEquals("14:25",slot.startLabel)
        assertEquals("15:10",slot.endLabel)
        assertEquals(slot,resolve(text="14:25–15:10"))
        assertEquals(slot,resolve(text="14：25 至 15：10"))
        assertEquals("08:10",resolve(text="8:10 - 9:50")!!.startLabel)
        assertNull(resolve(start="13:88",end="14:10"))
        assertNull(resolve(start="14:10",end=""))
        assertNull(resolve(text="时间待定"))
    }

    @Test fun statusFollowsActualTimeNotLargeSlotAndEndIsExclusive() {
        val range=resolve(start="14:25",end="15:10")!!
        val next=DayAgendaPolicy.nextStart(14*60,listOf(null,range,resolve(start="18:00",end="19:40")))
        assertEquals(14*60+25,next)
        assertEquals(DayAgendaPolicy.Phase.UPCOMING,DayAgendaPolicy.phase(range,14*60,next,true,true))
        assertEquals(DayAgendaPolicy.Phase.ONGOING,DayAgendaPolicy.phase(range,14*60+25,null,true,true))
        assertEquals(DayAgendaPolicy.Phase.FINISHED,DayAgendaPolicy.phase(range,15*60+10,null,true,true))
    }

    @Test fun missingTimeAndInactiveOrOtherDayNeverGainFalseStatus() {
        val r=resolve()!!
        assertEquals(DayAgendaPolicy.Phase.NONE,DayAgendaPolicy.phase(null,500,490,true,true))
        assertEquals(DayAgendaPolicy.Phase.NONE,DayAgendaPolicy.phase(r,500,490,false,true))
        assertEquals(DayAgendaPolicy.Phase.NONE,DayAgendaPolicy.phase(r,500,490,true,false))
        assertEquals(DayAgendaPolicy.Phase.NONE,DayAgendaPolicy.phase(r,-1,490,true,true))
    }

    @Test fun freeSlotSkipsExactOverlapIncludingMultiSlotAndUnknownAnchor() {
        val slots=listOf("08:10" to "09:50","10:10" to "11:50","13:30" to "15:10","15:30" to "17:10")
            .map { DayAgendaPolicy.range(it.first,it.second) }
        val occupied=listOf(DayAgendaPolicy.range("08:20","11:15"),null)
        assertEquals(4,DayAgendaPolicy.firstFreeSlot(slots,occupied,setOf(3)))
        assertNull(DayAgendaPolicy.firstFreeSlot(slots,occupied,setOf(3,4)))
        assertFalse(DayAgendaPolicy.overlap(DayAgendaPolicy.range("08:10","09:50")!!,DayAgendaPolicy.range("09:50","10:10")!!))
    }

    @Test fun courseExamPersonalAndInactiveCountsAreNotGuessedStudyHours() {
        assertEquals("2 节课程 · 1 场考试 · 1 项个人安排 · 2 项非本周 · 1 项已取消",DayAgendaPolicy.summary(2,1,1,2,1))
        assertEquals("本日无有效安排",DayAgendaPolicy.summary(0,0,0,0,0))
        assertEquals("本日无有效安排 · 1 项已取消",DayAgendaPolicy.summary(0,0,0,0,1))
    }

    @Test fun narrowAndLargeTextUseFullWidthTimeAndStackedMetadata() {
        val common=DayAgendaPolicy.layout(362f,1f)
        assertFalse(common.inlineTime);assertFalse(common.stackTitle);assertFalse(common.stackInfo)
        val narrow=DayAgendaPolicy.layout(292f,1f)
        assertTrue(narrow.inlineTime && narrow.stackTitle && narrow.stackInfo)
        val large=DayAgendaPolicy.layout(362f,1.6f)
        assertTrue(large.inlineTime && large.stackTitle && large.stackInfo)
        assertTrue(large.cardContentWidth>common.cardContentWidth)
        val wide=DayAgendaPolicy.layout(800f,1f)
        assertFalse(wide.inlineTime || wide.stackInfo)
    }

    @Test fun freeSlotMatchesIndependentOverlapOracleOnRandomIntervals() {
        val random=Random(397)
        val slots=(0..5).map { DayAgendaPolicy.Range(480+it*90,540+it*90) }
        repeat(1000) {
            val occupied=List(random.nextInt(8)) {
                val s=random.nextInt(450,1100);DayAgendaPolicy.Range(s,s+random.nextInt(1,190))
            }
            val unknown=(1..6).filter { random.nextInt(10)==0 }.toSet()
            val oracle=(1..6).firstOrNull { index ->
                index !in unknown && occupied.none { it.start < slots[index-1].end && it.end > slots[index-1].start }
            }
            assertEquals(oracle,DayAgendaPolicy.firstFreeSlot(slots,occupied,unknown))
        }
    }
}
