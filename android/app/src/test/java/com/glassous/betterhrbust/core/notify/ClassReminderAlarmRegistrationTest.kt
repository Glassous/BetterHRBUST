package com.glassous.betterhrbust.core.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassReminderAlarmRegistrationTest {
    private val target = 60_000L

    private class FakeSystem {
        val attempts = mutableListOf<Boolean>()
        var rejectExact = false
        var rejectInexact = false
        var failUnexpectedly = false

        fun register(exact: Boolean) {
            attempts += exact
            if (failUnexpectedly) throw IllegalStateException("temporary system failure")
            if (exact && rejectExact || !exact && rejectInexact) {
                throw SecurityException("permission changed")
            }
        }
    }

    @Test
    fun exactPermissionRaceStoresActualInexactFallbackAndRetriesExact() {
        val registration = ClassReminderAlarmRegistration()
        val system = FakeSystem().apply { rejectExact = true }
        assertEquals(
            ClassReminderAlarmRegistration.Result.Registered(false),
            registration.schedule(target, true, false, system::register)
        )
        assertEquals(listOf(true, false), system.attempts)

        system.rejectExact = false
        assertEquals(
            ClassReminderAlarmRegistration.Result.Registered(true),
            registration.schedule(target, true, false, system::register)
        )
        assertEquals(listOf(true, false, true), system.attempts)
        assertEquals(
            ClassReminderAlarmRegistration.Result.Unchanged,
            registration.schedule(target, true, false, system::register)
        )
    }

    @Test
    fun exactAndFallbackFailureNeverSuppressesNextRecalculation() {
        val registration = ClassReminderAlarmRegistration()
        val system = FakeSystem().apply {
            rejectExact = true
            rejectInexact = true
        }
        assertTrue(
            registration.schedule(target, true, false, system::register) is
                ClassReminderAlarmRegistration.Result.Failed
        )
        system.rejectInexact = false
        assertEquals(
            ClassReminderAlarmRegistration.Result.Registered(false),
            registration.schedule(target, false, false, system::register)
        )
        assertEquals(listOf(true, false, false), system.attempts)
    }

    @Test
    fun inexactFailureIsOneAttemptAndCanBeRetriedAtSameDeadline() {
        val registration = ClassReminderAlarmRegistration()
        val system = FakeSystem().apply { rejectInexact = true }
        assertTrue(
            registration.schedule(target, false, false, system::register) is
                ClassReminderAlarmRegistration.Result.Failed
        )
        assertEquals(listOf(false), system.attempts)
        system.rejectInexact = false
        assertEquals(
            ClassReminderAlarmRegistration.Result.Registered(false),
            registration.schedule(target, false, false, system::register)
        )
        assertEquals(listOf(false, false), system.attempts)
    }

    @Test
    fun permissionDowngradeAndGrantReRegisterSameTime() {
        val registration = ClassReminderAlarmRegistration()
        val system = FakeSystem()
        registration.schedule(target, true, false, system::register)
        registration.schedule(target, false, false, system::register)
        registration.schedule(target, true, false, system::register)
        assertEquals(listOf(true, false, true), system.attempts)
    }

    @Test
    fun repeatAfterForceOrCancellationAndChangedDeadline() {
        val registration = ClassReminderAlarmRegistration()
        val system = FakeSystem()
        registration.schedule(target, true, false, system::register)
        registration.schedule(target, true, false, system::register)
        registration.schedule(target, true, true, system::register)
        registration.schedule(target + 1_000, true, false, system::register)
        var cancelled = false
        registration.cancel { cancelled = true }
        registration.schedule(target + 1_000, true, false, system::register)
        assertTrue(cancelled)
        assertEquals(listOf(true, true, true, true), system.attempts)
    }

    @Test
    fun unexpectedFailureDoesNotClaimSuccessEvenAfterPriorAlarm() {
        val registration = ClassReminderAlarmRegistration()
        val system = FakeSystem()
        registration.schedule(target, true, false, system::register)
        system.failUnexpectedly = true
        assertTrue(
            registration.schedule(target, true, true, system::register) is
                ClassReminderAlarmRegistration.Result.Failed
        )
        system.failUnexpectedly = false
        registration.schedule(target, true, false, system::register)
        assertEquals(listOf(true, true, true), system.attempts)
    }
}
