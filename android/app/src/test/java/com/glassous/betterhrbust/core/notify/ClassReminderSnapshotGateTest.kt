package com.glassous.betterhrbust.core.notify

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ClassReminderSnapshotGateTest {
    private val a = ClassReminderSourceKey("alice", "id-a", 10, "46", "2", true, 11, "2026-11-09", 19)
    private val b = a.copy(username = "bob", studentId = "id-b", lastLoginAt = 20)
    private data class Snapshot(val key: ClassReminderSourceKey, val course: String)
    private val old = Snapshot(a, "旧课表")

    private suspend fun select(
        expected: ClassReminderSourceKey,
        cached: Snapshot?,
        force: Boolean,
        current: suspend () -> ClassReminderSourceKey,
        loader: suspend (ClassReminderSourceKey) -> Snapshot
    ) = verifiedReminderSnapshot(expected, cached, force, { it }, { it.key }, current, loader)

    @Test
    fun accountSwitchDoesNotReusePreviousOwnerSnapshot() = runBlocking {
        assertEquals(
            Snapshot(b, "B 的课程"),
            select(b, old, false, { b }) { Snapshot(it, "B 的课程") }
        )
    }

    @Test
    fun explicitRefreshReadsNewOverrideEvenIfObserverIsBehind() = runBlocking {
        assertEquals(
            Snapshot(a, "已停课"),
            select(a, old, true, { a }) { Snapshot(it, "已停课") }
        )
    }

    @Test
    fun unchangedSourceCanReuseItsSnapshotWithoutReadingRoom() = runBlocking {
        assertSame(old, select(a, old, false, { a }) { error("unexpected Room read") })
    }

    @Test
    fun logoutDuringDelayedReadRejectsTheOldResult() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val released = CompletableDeferred<Unit>()
        var current = a
        val result = async {
            select(a, null, true, { current }) {
                started.complete(Unit)
                released.await()
                Snapshot(it, "旧账号课程")
            }
        }
        started.await()
        current = a.copy(studentId = "", lastLoginAt = 0)
        released.complete(Unit)
        assertNull(result.await())
    }

    @Test
    fun changeBetweenReadingPrefsAndReusingCacheRejectsTheOldResult() = runBlocking {
        assertNull(select(a, old, false, { b }) { error("unexpected Room read") })
    }

    @Test
    fun sameAccountReloginAndSemesterOrReminderChangeDiscardCachedResult() = runBlocking {
        for (changed in listOf(
            a.copy(lastLoginAt = 11),
            a.copy(term = "1"),
            a.copy(currentWeek = 12),
            a.copy(enabled = false)
        )) {
            assertEquals(Snapshot(changed, "新数据"), select(changed, old, false, { changed }) { Snapshot(it, "新数据") })
            assertNull(select(a, old, false, { changed }) { error("unexpected Room read") })
        }
    }
}
