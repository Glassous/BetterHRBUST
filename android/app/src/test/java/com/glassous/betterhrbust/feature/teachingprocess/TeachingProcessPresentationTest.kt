package com.glassous.betterhrbust.feature.teachingprocess

import com.glassous.betterhrbust.core.model.*
import com.glassous.betterhrbust.core.util.*
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

/** The fixture uses the actual bundled public teaching-process snapshot. */
class TeachingProcessPresentationTest {
    private val source by lazy {
        val supplied = System.getProperty("bth.teachingProcess.fixture")
        val paths = listOfNotNull(supplied, "src/main/assets/teaching-process.json",
            "android/app/src/main/assets/teaching-process.json")
        val file = paths.map(::File).firstOrNull { it.isFile } ?: error("bundled teaching-process.json not found")
        Json.parseToJsonElement(file.readText()).jsonObject
    }
    private val patterns by lazy { source.getValue("patterns").jsonArray.map { it.jsonPrimitive.content } }
    private val semesters by lazy {
        source.getValue("semesters").jsonArray.map { elem ->
            val row=elem.jsonObject
            fun str(key:String)=row.getValue(key).jsonPrimitive.content
            ProcessSemester(str("id"),str("label"),str("academicYear"),row.getValue("term").jsonPrimitive.int,
                row.getValue("weeks").jsonArray.map {
                    val w=it.jsonObject
                    ProcessWeek(w.getValue("w").jsonPrimitive.int,w.getValue("mon").jsonPrimitive.content,w.getValue("sun").jsonPrimitive.content)
                }, emptyList(),
                row.getValue("campuses").jsonArray.map {
                    val c=it.jsonObject
                    ProcessCampus(c.getValue("name").jsonPrimitive.content,c.getValue("classes").jsonArray.map {
                        val v=it.jsonArray
                        ProcessClass(v[0].jsonPrimitive.content,v[1].jsonPrimitive.int,v[2].jsonPrimitive.int)
                    })
                })
        }
    }
    private fun semester(id:String)=semesters.single { it.id==id }
    private val date=LocalDate.parse("2026-12-30")

    @Test fun currentBundledWestCampusExposesAll109RowsAndTheRealLastRow() {
        val current=semester("2026-2027-1")
        val west=current.campuses.single { it.name=="西区" }
        val result=processClassCandidates(current.campuses,"西区","")
        assertEquals(109,west.classes.size)
        assertEquals(west.classes,result.map { it.item })
        assertEquals(west.classes.last(),result.last().item)
        assertTrue(result.last().item.name.contains("电信26"))
        assertEquals(193,processClassCandidates(current.campuses,"","").size)
    }

    @Test fun former123RowCampusAndSoftwareClassAfterTheOldCutoffRemainReachable() {
        val prior=semester("2025-2026-2")
        val west=prior.campuses.single { it.name=="西区" }
        assertEquals(123,processClassCandidates(prior.campuses,"西区","").size)
        val actual=west.classes.single { it.name.startsWith("软件25") }
        assertTrue(west.classes.indexOf(actual)>=80)
        val matches=processClassCandidates(prior.campuses,"","软件2025-4班")
        assertEquals(listOf(CampusProcessClass("西区",actual)),matches)
    }

    @Test fun exactClassNumberMatchesPublishedGroupedRangeAndAllCampusSearch() {
        val current=semester("2026-2027-1")
        val result=processClassCandidates(current.campuses,"","软件24-4")
        assertEquals(1,result.size)
        assertEquals("西区",result.single().campus)
        assertTrue(result.single().item.name.startsWith("软件24"))
        assertTrue(processClassCandidates(current.campuses,"南区","软件24-4").isEmpty())
        assertTrue(processClassCandidates(current.campuses,"","软件24-9").isEmpty())
        assertEquals(1,processClassCandidates(current.campuses,"","软件工程2024-4班").size)
    }

    @Test fun exactNumberOneDoesNotMatchTenOrElevenThroughSubstring() {
        val campus=listOf(ProcessCampus("西区", listOf(ProcessClass("软件24-1",10,1),
            ProcessClass("软件24-10",10,2),ProcessClass("软件24-11",10,3))))
        assertEquals(listOf("软件24-1"),processClassCandidates(campus,"","软件24-1").map{it.item.name})
        assertTrue(matchesProcessClassQuery("软件24（1-8）","软件24-1"))
        assertFalse(matchesProcessClassQuery("软件24（10-12）","软件24-1"))
        assertEquals(3,processClassCandidates(campus,"","软件24").size)
    }

    @Test fun exactCampusWinsAndUnscopedDuplicateNameIsNeverArbitrarilyChosen() {
        val a=ProcessClass("软件24",12,1)
        val b=ProcessClass("软件24",16,2)
        val campuses=listOf(ProcessCampus("南区",listOf(a)),ProcessCampus("西区",listOf(b)))
        assertEquals(CampusProcessClass("西区",b),resolveProcessClass(campuses,"软件24","西区"))
        assertNull(resolveProcessClass(campuses,"软件24",""))
        assertNull(resolveProcessClass(campuses,"软件24","东区",allowRelocation=true))
        assertEquals(2,processClassCandidates(campuses,"","软件24").size)
    }

    @Test fun actualHistoricalCampusRelocationUsesUniqueSourceWithoutChangingSavedCampus() {
        val newer=semester("2026-2027-1")
        val older=semester("2023-2024-1")
        val name="机械23(1-9)"
        assertEquals("西区",resolveProcessClass(newer.campuses,name,"西区")!!.campus)
        assertNull(resolveProcessClass(older.campuses,name,"西区"))
        assertEquals("南区",resolveProcessClass(older.campuses,name,"西区",allowRelocation=true)!!.campus)
    }

    @Test fun actualPastCurrentAndFutureSemesterStatesAreNotTheSameMissingWeek() {
        val current=semester("2026-2027-1")
        val prior=semester("2025-2026-2")
        assertEquals(ProcessSemesterPhase.ACTIVE,processSemesterState(current,date).phase)
        assertEquals(18,processSemesterState(current,date).week)
        assertEquals(ProcessSemesterPhase.FINISHED,processSemesterState(prior,date).phase)
        assertNull(processSemesterState(prior,date).week)
        assertEquals(ProcessSemesterPhase.UPCOMING,processSemesterState(current,LocalDate.parse("2026-08-24")).phase)
        assertEquals(ProcessSemesterPhase.FINISHED,processSemesterState(current,LocalDate.parse("2027-03-01")).phase)
    }

    @Test fun actualGapSelectsUpcomingButDoesNotClaimItsCurrentWeek() {
        val gap=LocalDate.parse("2026-08-24")
        assertEquals("2026-2027-1",defaultProcessSemester(semesters,gap)?.id)
        assertEquals(ProcessSemesterPhase.UPCOMING,processSemesterState(defaultProcessSemester(semesters,gap),gap).phase)
        assertNull(processSemesterState(defaultProcessSemester(semesters,gap),gap).week)
        val after=LocalDate.parse("2027-03-01")
        assertEquals("2026-2027-1",defaultProcessSemester(semesters,after)?.id)
        assertEquals(ProcessSemesterPhase.FINISHED,processSemesterState(defaultProcessSemester(semesters,after),after).phase)
    }

    @Test fun schoolMidnightTransitionsFromUpcomingToWeekOne() {
        val current=semester("2026-2027-1")
        val school=ZoneId.of("Asia/Shanghai")
        val before=Instant.parse("2026-08-30T15:59:59Z").atZone(school).toLocalDate()
        val after=Instant.parse("2026-08-30T16:00:00Z").atZone(school).toLocalDate()
        assertEquals(ProcessSemesterPhase.UPCOMING,processSemesterState(current,before).phase)
        assertEquals(1,processSemesterState(current,after).week)
    }

    @Test fun malformedOrMissingWeekDatesDoNotFabricateCurrentWeek() {
        val current=semester("2026-2027-1")
        val gap=current.copy(weeks=listOf(current.weeks.first(),current.weeks[2]))
        val mid=LocalDate.parse("2026-09-08")
        assertEquals(ProcessSemesterPhase.GAP,processSemesterState(gap,mid).phase)
        assertEquals(ProcessSemesterPhase.UNKNOWN,processSemesterState(current.copy(weeks=listOf(ProcessWeek(1,"bad","bad"))),date).phase)
        assertEquals(ProcessSemesterPhase.UNKNOWN,processSemesterState(null,date).phase)
    }

    @Test fun stageStatusesAndRemainingAreTruthfulOutsideTheSemester() {
        val segment=TeachingProcessCalculator.buildSegments(listOf("□")).single()
        val current=semester("2026-2027-1")
        assertEquals(StageStatus.UPCOMING,processSemesterState(current,LocalDate.parse("2026-08-24")).stageStatus(segment))
        assertEquals(StageStatus.PAST,processSemesterState(current,LocalDate.parse("2027-03-01")).stageStatus(segment))
        assertEquals(StageStatus.CURRENT,processSemesterState(current,LocalDate.parse("2026-08-31")).stageStatus(segment))
        val absent=TeachingProcessCalculator.stageInsights(listOf(segment),0,26)
        assertEquals(0,absent.remaining)
        assertNull(absent.current)
        assertNull(absent.vacation)
    }

    @Test fun missingPatternIsNotCountedAsOrdinaryTeachingButActualBlankCellIs() {
        val classes=listOf(ProcessClass("缺记录",0,99),ProcessClass("空安排",0,0))
        val counts=TeachingProcessCalculator.snapshotAt(classes,listOf("|"),1)
        assertEquals(1,counts.single().count)
        assertEquals(TeachingProcessSymbols.IDLE_KEY,counts.single().key)
        assertTrue(TeachingProcessCalculator.snapshotAt(classes,listOf("|"),2).isEmpty())
    }

    @Test fun actualThreePartWeekDoesNotMislabelEveryPartAsHalfAWeek() {
        val raw=patterns.flatMap(TeachingProcessCalculator::decodePattern).single { it=="/◎/：" }
        val segments=TeachingProcessCalculator.buildSegments(listOf(raw))
        assertEquals(3,segments.size)
        assertEquals(1f,segments.sumOf { it.weekCount.toDouble() }.toFloat(),0.02f)
        assertTrue(segments.all { TeachingProcessCalculator.weekText(it).contains("0.33") })
        assertTrue(TeachingProcessCalculator.formatWeekRange(segments.first()).contains("1/3"))
        assertTrue(TeachingProcessCalculator.formatWeekRange(segments.last()).contains("3/3"))
        val halves=TeachingProcessCalculator.buildSegments(listOf("◎/："))
        assertTrue(halves.all { TeachingProcessCalculator.weekText(it)=="半周" })
    }
}
