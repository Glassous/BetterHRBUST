package com.glassous.betterhrbust.wear

import com.glassous.betterhrbust.wear.contract.WatchSnapshot
import com.glassous.betterhrbust.wear.data.NextClassStatus
import com.glassous.betterhrbust.wear.data.WatchScheduleEvaluator
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class WatchExamHistoryStateTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private fun epoch(raw: String) = LocalDateTime.parse(raw).atZone(zone).toInstant().toEpochMilli()
    @Test fun legacySnapshotCannotConfirmNoExams() {
        val raw = """{"dateIso":"2026-12-29","holidayState":"winter","upcomingExams":[]}"""
        val old = Json { ignoreUnknownKeys=true }.decodeFromString<WatchSnapshot>(raw)
        assertFalse(old.examHistoryComplete)
        assertEquals("考试待同步", WatchScheduleEvaluator.examEmptyLabel(old, nowEpochMs=epoch("2026-12-29T21:00"), zoneId=zone))
        assertEquals(NextClassStatus.Holiday("本学期课程已结束"), WatchScheduleEvaluator.evaluateNextClass(old,epoch("2026-12-29T21:00")))
    }
    @Test fun completeSnapshotCanSayNoExamsOnlyForSameDay() {
        val same=WatchSnapshot(dateIso="2026-12-29",examHistoryComplete=true)
        assertEquals("暂无近期考试", WatchScheduleEvaluator.examEmptyLabel(same, nowEpochMs=epoch("2026-12-29T21:00"), zoneId=zone))
        assertEquals("待同步", WatchScheduleEvaluator.examEmptyLabel(same, compact=true, nowEpochMs=epoch("2026-12-30T00:01"), zoneId=zone))
    }
}
