package com.glassous.betterhrbust.feature.exams

import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.parser.AcademicParsers
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.Instant
import java.time.ZoneId

class ExamAgendaPolicyTest {
    private fun exam(id: String, time: String, location: String = "示例楼 A210", property: String = "正常考试",
        stale: Int? = -99, oldUpcoming: Boolean = false) =
        ExamItem(id, "测试课程 $id", time, location, property, stale, oldUpcoming)

    private fun present(now: String, vararg exams: ExamItem) = ExamAgendaPolicy.present(
        exams.toList(), LocalDateTime.parse(now)
    ) { raw -> AcademicParsers.parseExamDateTime(raw)?.let { ExamTiming(it.date, it.start, it.end) } }

    @Test fun staleCachedCountdownCannotOverrideActualSchedule() {
        val item = present("2026-12-17T08:00:00", exam("X", "2026-12-24 08:10--09:50")).single()
        assertEquals(7, item.countdownDays)
        assertEquals(ExamPhase.UPCOMING, item.phase)
        assertEquals("7 天后", item.statusLabel)
        assertFalse(item.urgent)
    }

    @Test fun sameDayBeforeDuringAndAtEndAreDistinct() {
        val e = exam("X", "2026-12-24 08:10--09:50")
        val cases = listOf(
            "2026-12-24T08:09:59" to ExamPhase.TODAY,
            "2026-12-24T08:10:00" to ExamPhase.RUNNING,
            "2026-12-24T09:49:59" to ExamPhase.RUNNING,
            "2026-12-24T09:50:00" to ExamPhase.FINISHED
        )
        cases.forEach { (now, phase) ->
            val got = present(now,e).single()
            assertEquals(phase, got.phase)
            assertEquals(phase != ExamPhase.FINISHED, got.urgent)
        }
    }

    @Test fun unknownDateDoesNotBecomeTodayOrHistorical() {
        listOf("", "待定", "时间待定", "2026-02-31 09:00-10:00").forEach { raw ->
            val item = present("2026-12-17T08:00:00", exam("U", raw, "", oldUpcoming = false, stale = 0)).single()
            assertEquals(ExamPhase.UNSCHEDULED, item.phase)
            assertNull(item.countdownDays)
            assertFalse(item.urgent)
            assertFalse(item.finished)
            assertEquals("时间待定", item.statusLabel)
            assertEquals("考场待定", item.locationLabel)
        }
    }

    @Test fun dateOnlyAndInvalidTimeDoNotPretendToBeRunning() {
        listOf("2026-12-24", "2026-12-24 25:00-26:00", "2026-12-24 10:00-09:00").forEach {
            val item = present("2026-12-24T13:00:00", exam("D",it)).single()
            assertEquals(ExamPhase.TODAY,item.phase)
            assertTrue(item.timeLabel!!.contains("时段待核对"))
            assertFalse(item.finished)
        }
        assertEquals(ExamPhase.FINISHED, present("2026-12-25T00:00:00", exam("D","2026-12-24")).single().phase)
    }

    @Test fun sortUpcomingPendingAndHistoryConsistently() {
        val sorted = present("2026-12-24T08:00:00",
            exam("pending","待定"),exam("old","2026-12-20 09:00-10:00"),
            exam("later","2026-12-28 09:00-10:00"),exam("today","2026-12-24 09:00-10:00"),
            exam("recent","2026-12-23 14:00-15:00"))
        assertEquals(listOf("today","later","pending","recent","old"), sorted.map { it.exam.courseId })
    }

    @Test fun sameDayMultipleExamStartsAndKnownFutureDate() {
        val sorted = present("2026-12-24T08:00:00",
            exam("late","2026-12-24 18:00-19:00"),exam("early","2026年12月24日 08:10～09:50"),
            exam("date","2026/12/24"))
        assertEquals(listOf("early","late","date"), sorted.map { it.exam.courseId })
    }

    @Test fun essentialInformationAndFullHistoryMetadataArePreserved() {
        val normal = present("2026-12-17T08:00:00",exam("U040323ZN04W5","2027-01-05 10:10--11:50",
            "西区 新教学楼 西-新G407")).single()
        assertEquals("西区 新教学楼 西-新G407",normal.locationLabel)
        assertEquals("2027-01-05 10:10–11:50",normal.timeLabel)
        assertNull(normal.primaryDetail)
        assertEquals("正常考试 · U040323ZN04W5",normal.historicalDetail)
        val makeup = present("2026-12-17T08:00:00",exam("M","2027-01-05 10:10--11:50", property = "补考")).single()
        assertEquals("补考",makeup.primaryDetail)
        assertTrue(makeup.historicalDetail!!.contains("M"))
    }

    @Test fun repeatedRowsHaveUniqueStableKeysAcrossMidnightAndReordering() {
        val duplicate = exam("D","2026-12-24 08:10-09:50")
        val another = exam("A","2026-12-25 08:10-09:50")
        val old = present("2026-12-24T08:00:00",duplicate,duplicate,another)
        val next = present("2026-12-25T08:00:00",duplicate,duplicate,another)
        assertEquals(3,old.map { it.stableKey }.toSet().size)
        assertEquals(old.map { it.stableKey }.toSet(),next.map { it.stableKey }.toSet())
        assertEquals("A",next.first().exam.courseId)
    }

    @Test fun midnightUsesHarbinDateEvenWhenHostTimezoneDiffers() {
        val before = Instant.parse("2026-12-23T15:59:59Z")
        val after = before.plusSeconds(2)
        val e = exam("M","2026-12-24 08:10-09:50")
        fun show(instant: Instant) = present(LocalDateTime.ofInstant(instant,ZoneId.of("Asia/Shanghai")).toString(),e).single()
        assertEquals("1 天后",show(before).statusLabel)
        assertEquals("今天",show(after).statusLabel)
    }

    @Test fun summaryDistinguishesUnschedFutureAndCachedHistory() {
        val list = present("2026-12-24T08:00:00", exam("U","待定"),exam("F","2026-12-25"),exam("H","2026-12-20"))
        assertEquals("未结束 2 门",ExamAgendaPolicy.overviewHeading(list,false))
        assertEquals("本机未结束 2 门",ExamAgendaPolicy.overviewHeading(list,true))
        val history = list.filter { it.finished }
        assertEquals("已结束 1 门",ExamAgendaPolicy.overviewHeading(history,false))
        assertEquals("本机已结束 1 门",ExamAgendaPolicy.overviewHeading(history,true))
    }

    @Test fun responsiveHeaderNeverForcesNarrowTitleAtLargeFontScale() {
        assertTrue(ExamAgendaPolicy.stackHeader(279f,1f))
        assertFalse(ExamAgendaPolicy.stackHeader(280f,1f))
        assertTrue(ExamAgendaPolicy.stackHeader(400f,1.35f))
        assertTrue(ExamAgendaPolicy.stackHeader(260f,1.6f))
        assertFalse(ExamAgendaPolicy.stackHeader(400f,1.0f))
    }

    @Test fun dashboardUsesActualFutureDateEvenWhenCacheHasNoCountdown() {
        val e = exam("X", "2026-12-24 08:10--09:50", stale = null, oldUpcoming = true)
        // Former dashboard fallback converted this null to 0 ("今天").
        assertEquals(0, e.countdownDays ?: 0)
        val agenda = present("2026-12-17T08:00:00", e)
        val focus = ExamAgendaPolicy.dashboardFocus(agenda) { true }
        assertEquals("7 天后", focus?.statusLabel)
        assertEquals("2026-12-24 08:10–09:50", focus?.timeLabel)
        assertEquals("示例楼 A210", focus?.locationLabel)
    }

    @Test fun dashboardPrefersScheduledWorkButDoesNotHideUnknownOrOtherScope() {
        val now = "2026-12-17T08:00:00"
        val agenda = present(now,
            exam("pending", "待定", stale = null, oldUpcoming = true),
            exam("later", "2027-01-05 10:10--11:50"),
            exam("soon", "2026-12-24 08:10--09:50"),
            exam("history", "2026-12-01 08:10--09:50"))
        assertEquals("soon", ExamAgendaPolicy.dashboardFocus(agenda) { true }?.exam?.courseId)
        assertEquals("later", ExamAgendaPolicy.dashboardFocus(agenda) { it.year == 2027 }?.exam?.courseId)
        assertEquals("soon", ExamAgendaPolicy.dashboardFocus(agenda) { false }?.exam?.courseId)
        val unknownOnly = agenda.filter { it.exam.courseId in setOf("history", "pending") }
        assertEquals("时间待定", ExamAgendaPolicy.dashboardFocus(unknownOnly) { true }?.statusLabel)
        assertNull(ExamAgendaPolicy.dashboardFocus(agenda.filter { it.finished }) { true })
    }

    @Test fun mascotRequiresKnownFutureStartWithinThreeDays() {
        val now = LocalDateTime.parse("2026-12-17T08:00:00")
        fun eligible(time: String): Boolean = ExamAgendaPolicy.confirmedSoon(
            present(now.toString(), exam("X", time)).single(), now)
        assertTrue(eligible("2026-12-20 08:00--09:50"))
        assertFalse(eligible("2026-12-20 08:01--09:50"))
        assertTrue(eligible("2026-12-17 08:01--09:50"))
        assertFalse(eligible("2026-12-17 08:00--09:50"))
        assertFalse(eligible("2026-12-17 07:30--09:50"))
        assertFalse(eligible("2026-12-16 08:00--09:50"))
        assertFalse(eligible("2026-12-18"))
        assertFalse(eligible("待定"))
        assertFalse(eligible("2026-12-18 10:00--09:00"))
        assertFalse(ExamAgendaPolicy.confirmedSoon(null, now))
    }

    @Test fun dashboardDistinguishesUnavailableReadingEmptyAndStaleCache() {
        assertEquals("登录后同步", ExamAgendaPolicy.dashboardEmptyLabel(false, false, false))
        assertEquals("正在读取", ExamAgendaPolicy.dashboardEmptyLabel(true, false, false))
        assertEquals("尚未同步", ExamAgendaPolicy.dashboardEmptyLabel(true, false, true))
        assertEquals("正在同步", ExamAgendaPolicy.dashboardEmptyLabel(true, false, true, syncPending = true))
        assertEquals("登录后同步", ExamAgendaPolicy.dashboardEmptyLabel(false, false, true, syncPending = true))
        assertEquals("暂无待考安排", ExamAgendaPolicy.dashboardEmptyLabel(true, true, false))
        assertEquals("本机暂无待考", ExamAgendaPolicy.dashboardEmptyLabel(true, true, true))
    }
}
