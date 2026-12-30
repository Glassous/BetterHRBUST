package com.glassous.betterhrbust.feature.classrooms

import com.glassous.betterhrbust.core.model.ClassroomDaySchedule
import com.glassous.betterhrbust.core.model.ClassroomOccupancy
import com.glassous.betterhrbust.core.model.ClassroomRoom
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class ClassroomAvailabilityTest {
    private fun schedule(day: Int, vararg rooms: ClassroomRoom,week: Int=8) =
        ClassroomDaySchedule(week=week,day=day,rooms=rooms.toList())
    private fun room(id: String,vararg occupied: ClassroomOccupancy,name:String=id) =
        ClassroomRoom(id=id,name=name,seats=80,roomType="普通教室",occupancy=occupied.toList())
    private fun occupancy(day: Int,start: Int,span:Int=1)=ClassroomOccupancy(day,start,span)

    @Test fun entireWeekDoesNotInventFreeSlotsForMissingRoomRows() {
        val roomA=room("A",occupancy(1,2,10))
        val schedules=(1..7).associateWith { day ->
            if(day==1)schedule(day,roomA) else schedule(day,room("B"))
        }
        val result=ClassroomAvailability.summarize(schedules,ClassroomAvailability.WeekDays,2)
        val a=result.first{it.room.id=="A"}
        val b=result.first{it.room.id=="B"}
        assertEquals(setOf(1),a.knownDays)
        assertEquals(listOf(1,1),a.allRanges.map { it.span })
        assertTrue(a.allRanges.all{it.day==1})
        assertFalse(a.complete)
        assertEquals((2..7).toSet(),b.knownDays)
        assertFalse(b.allRanges.any{it.day==1})
        val day=ClassroomAvailability.summarize(schedules,setOf(2),2)
        assertEquals(listOf("B"),day.map{it.room.id})
    }

    @Test fun minimumOnePeriodCanBeRevealedAfterLoadingWholeWeek() {
        val schedules=(1..7).associateWith{day->schedule(day,room("A",occupancy(day,2,11)))}
        val weekly=ClassroomAvailability.summarize(schedules,ClassroomAvailability.WeekDays,1)
        assertEquals(7,weekly.single().allRanges.size)
        assertEquals(7,ClassroomAvailability.filter(weekly,"",1,true).single().ranges.size)
        assertTrue(ClassroomAvailability.filter(weekly,"",2,true).isEmpty())
        val tooShort=ClassroomAvailability.filter(weekly,"",2,false).single()
        assertEquals(RoomAvailabilityStatus.SHORT_ONLY,tooShort.status)
        assertEquals("空档不足连续 2 节",ClassroomAvailability.statusLabel(tooShort.status,2))
    }

    @Test fun onlyACompleteFullyOccupiedRangeIsLabelledFull() {
        val complete=ClassroomAvailability.summarize(mapOf(1 to schedule(1,room("A",occupancy(1,1,12)))),
            setOf(1),1).single()
        assertEquals(RoomAvailabilityStatus.FULL,complete.status)
        val partial=ClassroomAvailability.summarize(mapOf(1 to schedule(1,room("A",occupancy(1,1,12)))),
            ClassroomAvailability.WeekDays,1).single()
        assertEquals(RoomAvailabilityStatus.UNKNOWN,partial.status)
        val free=ClassroomAvailability.summarize(mapOf(1 to schedule(1,room("A"))),setOf(1),1).single()
        assertEquals(RoomAvailabilityStatus.MATCHING,free.status)
        assertEquals(12,free.freeSpan)
    }

    @Test fun malformedOccupancyNeverProducesFalseFree() {
        val bad=ClassroomAvailability.summarize(mapOf(1 to schedule(1,room("A",occupancy(2,1,3)))),
            setOf(1),1).single()
        assertTrue(bad.allRanges.isEmpty())
        assertTrue(bad.knownDays.isEmpty())
        assertEquals(RoomAvailabilityStatus.UNKNOWN,bad.status)
        val overflow=ClassroomAvailability.summarize(mapOf(1 to schedule(1,room("A",occupancy(1,1,Int.MAX_VALUE)))),
            setOf(1),1).single()
        assertEquals(RoomAvailabilityStatus.UNKNOWN,overflow.status)
    }

    @Test fun duplicateRowsMergeAndPreferCurrentDayMetadataWithoutMergingSimilarNames() {
        val schedules=mapOf(
            1 to schedule(1,room("A",occupancy(1,1,3),name="一号"),room("A",occupancy(1,3,2),name="一号"),room("B",name="一号")),
            2 to schedule(2,room("A",occupancy(2,1,12),name="A教室"))
        )
        val result=ClassroomAvailability.summarize(schedules,setOf(1,2),2)
        assertEquals(2,result.size)
        val a=result.first{it.room.id=="A"}
        assertEquals("A教室",a.room.name)
        assertEquals(16,a.occupiedCount)
        assertEquals(8,a.freeSpan)
        assertEquals(1,a.allRanges.single().day)
        assertEquals(5,a.allRanges.single().start)
    }

    @Test fun searchAndThresholdOnlyHideMatchingDisplayNotActualUnderlyingRanges() {
        val result=ClassroomAvailability.summarize(mapOf(1 to schedule(1,
            room("A",occupancy(1,2,11),name="教室0303"),room("B",name="教室0304"))),setOf(1),1)
        val a=ClassroomAvailability.filter(result,"0303",2,false).single()
        assertEquals(RoomAvailabilityStatus.SHORT_ONLY,a.status)
        assertEquals(1,a.allRanges.size)
        assertTrue(ClassroomAvailability.filter(result,"0303",2,true).isEmpty())
        assertEquals("B",ClassroomAvailability.filter(result,"普通教室",2,true).single().room.id)
    }

    @Test fun expandableListDoesNotTrapResultsAfterThirtyAndCapsSafely() {
        assertEquals(60,ClassroomAvailability.nextLimit(30,95))
        assertEquals(90,ClassroomAvailability.nextLimit(60,95))
        assertEquals(95,ClassroomAvailability.nextLimit(90,95))
        assertEquals(95,ClassroomAvailability.nextLimit(95,95))
        assertEquals(Int.MAX_VALUE,ClassroomAvailability.nextLimit(Int.MAX_VALUE-1,Int.MAX_VALUE))
        assertEquals(0,ClassroomAvailability.nextLimit(0,0))
    }

    @Test fun randomWeekAvailabilityEqualsIndependentPerDayBitmask() {
        val rng=Random(719)
        repeat(600) {
            val returned=(1..7).filter{rng.nextBoolean()}.toSet().ifEmpty{setOf(1)}
            val masks=returned.associateWith{rng.nextInt(1 shl 12)}
            val schedules=returned.associateWith{day->
                schedule(day,room("A",*(1..12).filter{section->masks.getValue(day) and (1 shl (section-1)) !=0}
                    .map{occupancy(day,it)}.toTypedArray()))
            }
            val summary=ClassroomAvailability.summarize(schedules,ClassroomAvailability.WeekDays,1).single()
            val expectedFree=returned.flatMap{day->(1..12).filter{
                masks.getValue(day) and (1 shl (it-1))==0
            }.map{day to it}}.toSet()
            val actualFree=summary.allRanges.flatMap{r->(r.start..r.end).map{r.day to it}}.toSet()
            assertEquals(expectedFree,actualFree)
            assertEquals(returned,summary.knownDays)
            assertEquals(returned.size*12-expectedFree.size,summary.occupiedCount)
        }
    }
}
