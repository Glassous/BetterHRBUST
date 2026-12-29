package com.glassous.betterhrbust.feature.classrooms

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class ClassroomQueryGateTest {
    private val a = ClassroomQueryOwner("A", "101", 10L)
    private val b = ClassroomQueryOwner("B", "202", 20L)
    private val monday = ClassroomDayQuery(ClassroomQueryScope("X", "RoomA", 6), 1)
    private val tuesday = monday.copy(day = 2)

    @Test fun latestDayWinsWhenPriorDayArrivesLate() = runBlocking {
        val gate = ClassroomQueryGate()
        val firstReply = CompletableDeferred<String>()
        val cache = mutableMapOf<Int, String>()
        var shown = ""
        val prior = gate.begin(ClassroomQueryLane.DAY, a)
        val task = async {
            val value = firstReply.await()
            if (gate.isCurrent(prior, a)) {
                cache[monday.day] = value
                shown = value
            }
        }
        yield()
        val current = gate.begin(ClassroomQueryLane.DAY, a)
        assertTrue(gate.isCurrent(current, a))
        cache[tuesday.day] = "Tuesday"
        shown = "Tuesday"
        firstReply.complete("Monday")
        task.await()
        assertEquals("Tuesday", shown)
        assertEquals(mapOf(2 to "Tuesday"), cache)
    }

    @Test fun buildingAndWeekChangeRetireBothDayAndWholeWeekRequests() {
        val gate = ClassroomQueryGate()
        val day = gate.begin(ClassroomQueryLane.DAY, a)
        val week = gate.begin(ClassroomQueryLane.WEEK, a)
        gate.invalidate(ClassroomQueryLane.DAY, ClassroomQueryLane.WEEK)
        assertFalse(gate.isCurrent(day, a))
        assertFalse(gate.isCurrent(week, a))
        val after = gate.begin(ClassroomQueryLane.WEEK, a)
        assertTrue(gate.isCurrent(after, a))
    }

    @Test fun areaResultFromOlderChoiceCannotSelectWrongBuilding() = runBlocking {
        val gate = ClassroomQueryGate()
        val late = CompletableDeferred<List<String>>()
        var building = ""
        val old = gate.begin(ClassroomQueryLane.OPTIONS, a)
        val child = async {
            val result = late.await()
            if (gate.isCurrent(old, a)) building = result.first()
        }
        yield()
        val recent = gate.begin(ClassroomQueryLane.OPTIONS, a)
        assertTrue(gate.isCurrent(recent, a))
        building = "NewArea"
        late.complete(listOf("OldArea"))
        child.await()
        assertEquals("NewArea", building)
    }

    @Test fun daySelectionDoesNotCancelWholeWeekInSameScope() {
        val gate = ClassroomQueryGate()
        val weekly = gate.begin(ClassroomQueryLane.WEEK, a)
        val oldDay = gate.begin(ClassroomQueryLane.DAY, a)
        gate.invalidate(ClassroomQueryLane.DAY)
        val day = gate.begin(ClassroomQueryLane.DAY, a)
        assertFalse(gate.isCurrent(oldDay, a))
        assertTrue(gate.isCurrent(weekly, a))
        assertTrue(gate.isCurrent(day, a))
    }

    @Test fun oldAccountAndSameAccountReloginCannotPublish() {
        val gate = ClassroomQueryGate()
        val t = gate.begin(ClassroomQueryLane.DAY, a)
        assertFalse(gate.isCurrent(t, b))
        assertFalse(gate.isCurrent(t, a.copy(loginAt = 30L)))
        assertFalse(gate.isCurrent(t, null))
        assertFalse(gate.isCurrent(gate.begin(ClassroomQueryLane.OPTIONS, null), null))
    }

    @Test fun changeBackToSameSelectionStillRetiresOriginalRequest() {
        val gate = ClassroomQueryGate()
        val before = gate.begin(ClassroomQueryLane.WEEK, a)
        gate.invalidate(ClassroomQueryLane.WEEK)
        gate.invalidate(ClassroomQueryLane.WEEK)
        val after = gate.begin(ClassroomQueryLane.WEEK, a)
        assertFalse(gate.isCurrent(before, a))
        assertTrue(gate.isCurrent(after, a))
    }

    @Test fun lateWeekStopsBeforeAnotherEndpointInNewBuilding() = runBlocking {
        val gate = ClassroomQueryGate()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val calls = mutableListOf<ClassroomDayQuery>()
        val cache = mutableMapOf<Int, String>()
        val scope = monday.scope
        val week = gate.begin(ClassroomQueryLane.WEEK, a)
        val old = async {
            for (day in 1..7) {
                if (!gate.isCurrent(week, a)) return@async
                calls += ClassroomDayQuery(scope, day)
                entered.complete(Unit)
                release.await()
                if (!gate.isCurrent(week, a)) return@async
                cache[day] = "old"
            }
        }
        entered.await()
        gate.invalidate(ClassroomQueryLane.DAY, ClassroomQueryLane.WEEK)
        release.complete(Unit)
        old.await()
        assertEquals(listOf(ClassroomDayQuery(scope, 1)), calls)
        assertTrue(cache.isEmpty())
    }

    @Test fun committedOwnerWinsOverDelayedComposableSnapshot() {
        val gate = ClassroomQueryGate()
        val old = gate.begin(ClassroomQueryLane.DAY, a)
        assertTrue(gate.isCurrentFor(old, a, a))
        assertFalse(gate.isCurrentFor(old, a, b))
        assertFalse(gate.isCurrentFor(old, a, a.copy(loginAt = 11L)))
    }

    @Test fun cacheHitInvalidationPreventsOldProgressFromClearingNewState() {
        val gate = ClassroomQueryGate()
        val prior = gate.begin(ClassroomQueryLane.DAY, a)
        val cacheHit = gate.begin(ClassroomQueryLane.DAY, a)
        assertTrue(gate.isCurrent(cacheHit, a))
        assertFalse(gate.isCurrent(prior, a))
    }
}
