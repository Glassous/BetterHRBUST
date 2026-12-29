package com.glassous.betterhrbust.core.notify

/** Only the preferences that can change a reminder's owner or timetable selection. */
internal data class ClassReminderSourceKey(
    val username: String,
    val studentId: String,
    val lastLoginAt: Long,
    val year: String,
    val term: String,
    val enabled: Boolean,
    val currentWeek: Int,
    val currentWeekReferenceDate: String,
    val semesterTeachingWeeks: Int
)

/**
 * A Room observer is eventually consistent with a just-committed preference or
 * timetable update. A forced refresh must read the current data; a read that
 * finishes after the account or reminder preferences changed must be discarded.
 */
internal suspend fun <P, S> verifiedReminderSnapshot(
    expectedPrefs: P,
    cached: S?,
    forceRefresh: Boolean,
    prefsKey: (P) -> ClassReminderSourceKey,
    snapshotKey: (S) -> ClassReminderSourceKey,
    readCurrentPrefs: suspend () -> P,
    load: suspend (P) -> S
): S? {
    val expected = prefsKey(expectedPrefs)
    val result = if (!forceRefresh && cached != null && snapshotKey(cached) == expected) {
        cached
    } else {
        load(expectedPrefs)
    }
    return result.takeIf {
        snapshotKey(it) == expected && prefsKey(readCurrentPrefs()) == expected
    }
}
