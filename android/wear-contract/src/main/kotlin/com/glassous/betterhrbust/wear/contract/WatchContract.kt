package com.glassous.betterhrbust.wear.contract

import kotlinx.serialization.Serializable

/**
 * 手机端与 Wear OS 手表端共用的 Wearable Data Layer 路径与键常量。
 */
object WatchDataPaths {
    const val SNAPSHOT_PATH = "/betterhrbust/watch_snapshot"
    const val SNAPSHOT_PAYLOAD_KEY = "payload_json"
    const val SNAPSHOT_UPDATED_AT_KEY = "updated_at"
    const val REQUEST_SYNC_PATH = "/betterhrbust/request_sync"
}

/**
 * 由手机端推送至手表端的轻量化离线快照（仅含脱敏后的课程与考试摘要）。
 */
@Serializable
data class WatchSnapshot(
    val schemaVersion: Int = 1,
    val updatedAtEpochMs: Long = 0L,
    val dateIso: String = "",
    val teachingWeek: Int? = null,
    val today: List<WatchCourse> = emptyList(),
    val tomorrow: List<WatchCourse> = emptyList(),
    val tomorrowUnknown: Boolean = false,
    val upcomingExams: List<WatchExam> = emptyList(),
    /** none | finished | winter | summer */
    val holidayState: String = HOLIDAY_NONE,
    val message: String = "",
    val summary: WatchSummary? = null,
    val examOverlap: WatchExamOverlap? = null,
    /** Phone app resolved locale: "zh-CN" | "en" (empty on legacy snapshots -> watch falls back to device locale). */
    val locale: String = "",
    val examHistoryComplete: Boolean = false
) {
    companion object {
        const val HOLIDAY_NONE = "none"
        const val HOLIDAY_FINISHED = "finished"
        const val HOLIDAY_WINTER = "winter"
        const val HOLIDAY_SUMMER = "summer"
    }
}

@Serializable
data class WatchCourse(
    val name: String,
    val location: String,
    /** 形如 HH:mm–HH:mm */
    val timeRange: String,
    val startEpochMs: Long? = null,
    val endEpochMs: Long? = null,
    val tag: String = "",
    val cancelled: Boolean = false,
    val colorKey: String = name
)

@Serializable
data class WatchExam(
    val courseName: String,
    val timeText: String,
    val location: String,
    val property: String = "",
    val countdownDays: Int? = null
)

@Serializable
data class WatchSummary(
    val gpa: Double? = null,
    val earnedCredits: Double? = null
)

/** A small, already matched pair. The watch must not re-date or extend its freshness. */
@Serializable
data class WatchExamOverlap(val label:String, val checkedAtEpochMs:Long, val startsAtEpochMs:Long) {
    fun visibleAt(now:Long):Boolean = label.isNotBlank() && checkedAtEpochMs > 0L &&
        now >= checkedAtEpochMs && now-checkedAtEpochMs <= 72L*3_600_000 && now < startsAtEpochMs
}
