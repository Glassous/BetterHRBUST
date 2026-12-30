package com.glassous.betterhrbust.core.notify

import org.junit.Assert.*
import org.junit.Test

class ClassReminderDesiredStateTest {
    private data class Payload(val course: String, val notification: String)
    private val old = Payload("A课", "A通知")
    private val fresh = Payload("B课", "B通知")

    @Test
    fun delayedCallbacksAfterUpdateStopUpdateOnlySeeLatestPayload() {
        val desired = ClassReminderDesiredState<Payload>()
        val queue = mutableListOf<() -> ClassReminderDesiredState.Action<Payload>>()
        desired.update(old)
        queue += { desired.action(enteredForeground = true, startPending = false) }
        desired.clear()
        queue += { desired.action(enteredForeground = true, startPending = false) }
        desired.update(fresh)
        queue += { desired.action(enteredForeground = true, startPending = false) }
        assertEquals(List(3) { ClassReminderDesiredState.Action.Update(fresh) }, queue.map { it() })
    }

    @Test
    fun cancellationBeforeStartCommandClearsCourseAndNotificationTogether() {
        val desired = ClassReminderDesiredState<Payload>()
        desired.update(old)
        assertEquals(ClassReminderDesiredState.Action.Start, desired.action(false, false))
        desired.clear()
        assertNull(desired.current())
        // Allow pending onStartCommand to satisfy the foreground deadline using
        // the generic notification, then stop. Never start a duplicate service.
        assertEquals(ClassReminderDesiredState.Action.Wait, desired.action(false, true))
    }

    @Test
    fun replacementWhileStartPendingWaitsAndStartCommandUsesReplacement() {
        val desired = ClassReminderDesiredState<Payload>()
        desired.update(old)
        desired.update(fresh)
        assertEquals(ClassReminderDesiredState.Action.Wait, desired.action(false, true))
        assertSame(fresh, desired.current())
    }

    @Test
    fun normalLifecycleStillStartsUpdatesAndStops() {
        val desired = ClassReminderDesiredState<Payload>()
        assertEquals(ClassReminderDesiredState.Action.Wait, desired.action(false, false))
        desired.update(old)
        assertEquals(ClassReminderDesiredState.Action.Start, desired.action(false, false))
        assertEquals(ClassReminderDesiredState.Action.Wait, desired.action(false, true))
        assertEquals(ClassReminderDesiredState.Action.Update(old), desired.action(true, false))
        desired.clear()
        assertEquals(ClassReminderDesiredState.Action.Stop, desired.action(true, false))
        assertNull(desired.current())
    }
}
