package com.glassous.betterhrbust.wear.contract

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class WatchExamOverlapTest {
    @Test fun offlineNoticeExpiresAndOldSnapshotsStillDecode() {
        val now=1_800_000_000_000L
        assertNull(Json.decodeFromString<WatchSnapshot>("{}").examOverlap)
        val overlap=WatchExamOverlap("课程甲、课程乙：12月30日 09:30–10:00 重叠",now,now+3600_000L)
        val read=Json.decodeFromString<WatchSnapshot>(Json.encodeToString(WatchSnapshot(examOverlap=overlap))).examOverlap!!
        assertTrue(read.visibleAt(now))
        assertFalse(read.visibleAt(now-1))
        assertFalse(read.visibleAt(now+3600_000L))
        assertFalse(read.copy(startsAtEpochMs=now+96L*3600_000L).visibleAt(now+73L*3600_000))
    }
}
