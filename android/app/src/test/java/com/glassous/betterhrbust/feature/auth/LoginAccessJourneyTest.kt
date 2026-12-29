package com.glassous.betterhrbust.feature.auth

import org.junit.Assert.*
import org.junit.Test

class LoginAccessJourneyTest {
    private companion object {
        const val Campus = "https://campus.example.invalid/academic/"
        const val Gateway = "https://gateway.example.invalid/academic/"
        const val Custom = "https://custom.example.invalid/academic/"
    }

    /** In-process stand-in for the academic service with separately delayed CAPTCHA replies. */
    private class FakeAcademic {
        data class Request(val ticket: LoginAccessJourney.Ticket, val result: String)
        var captchaRequests = 0
        var logins = 0
        fun captcha(ticket: LoginAccessJourney.Ticket?): Request? {
            if (ticket == null) return null
            return Request(ticket, "mock-image-${++captchaRequests}")
        }
        fun submit(ticket: LoginAccessJourney.Ticket?, reply: Request?, busy: Boolean = false): Boolean {
            if (!LoginAccessJourney.canSubmit(ticket, reply?.ticket, busy, false)) return false
            logins++
            return true
        }
    }

    @Test fun syncProgressCountsActualHandledItemsAndUnknownStartsIndeterminate() {
        assertNull(LoginSyncProgress.from(emptySet<String>(), emptySet(), emptySet()))
        val progress = LoginSyncProgress.from(setOf("courses"), setOf("exams"), setOf("timetable","exams"))!!
        assertEquals(1,progress.handled) // an item being retried is still pending
        assertEquals(3,progress.total)
        assertEquals(1f/3,progress.fraction,.001f)
        assertEquals(1f,LoginSyncProgress.from(setOf("a"),setOf("b"),emptySet())!!.fraction,.001f)
    }

    @Test fun campusLoginRequestsOneChallengeAfterRouteApplied() {
        val fake = FakeAcademic()
        val empty = LoginAccessJourney()
        assertNull(fake.captcha(empty.ticket(Campus, false, 0)))
        val direct = empty.applied("direct", Campus)
        val ticket = direct.ticket(Campus, false, 0)
        assertEquals(LoginAccessJourney.Stage.ACADEMIC, direct.stage(ticket, false))
        val reply = fake.captcha(ticket)
        assertTrue(fake.submit(ticket, reply))
        assertEquals(1, fake.captchaRequests)
        assertEquals(1, fake.logins)
    }

    @Test fun remoteFirstWaitsForCasMfaAndProxyThenContinuesWithoutSecondRouteSelection() {
        val fake = FakeAcademic()
        val journey = LoginAccessJourney().applied("atrust", Gateway)
        // Awaiting CAS, then MFA, then final proxy ticket. These are all disconnected until Done.
        repeat(3) {
            val blocked = journey.ticket(Gateway, false, 0)
            assertEquals(LoginAccessJourney.Stage.GATEWAY, journey.stage(blocked, false))
            assertNull(fake.captcha(blocked))
            assertFalse(fake.submit(blocked, null))
        }
        assertEquals(0, fake.captchaRequests)
        val connected = journey.ticket(Gateway, true, 0)
        assertNotNull(connected)
        val reply = fake.captcha(connected)
        assertEquals(1, fake.captchaRequests)
        assertTrue(fake.submit(connected, reply))
        assertEquals(LoginAccessJourney.Stage.AUTHENTICATING, journey.stage(connected, true))
        assertEquals(1, fake.logins)
    }

    @Test fun sameRouteReconnectRejectsOldChallengeEvenIfConnectionRecoversImmediately() {
        val fake = FakeAcademic()
        val journey = LoginAccessJourney().applied("atrust", Gateway)
        val old = fake.captcha(journey.ticket(Gateway, true, 3))
        assertNull(journey.ticket(Gateway, false, 4))
        val reconnected = journey.ticket(Gateway, true, 4)
        assertFalse(fake.submit(reconnected, old))
        assertTrue(fake.submit(reconnected, fake.captcha(reconnected)))
        assertEquals(1, fake.logins)
    }

    @Test fun customDraftCannotSubmitOldCampusCaptchaOrRequestUntilCommitted() {
        val fake = FakeAcademic()
        val direct = LoginAccessJourney().applied("direct", Campus)
        val previous = fake.captcha(direct.ticket(Campus, false, 0))
        val draft = direct.selecting("custom")
        val pending = draft.ticket(Campus, false, 0)
        assertEquals(LoginAccessJourney.Stage.CUSTOM_ADDRESS, draft.stage(pending, false))
        assertNull(fake.captcha(pending))
        assertFalse(fake.submit(pending, previous))
        val applied = draft.applied("custom", Custom)
        assertNull(applied.ticket(Campus, false, 0)) // actual and selected route must agree
        val ticket = applied.ticket(Custom, false, 0)
        assertFalse(fake.submit(ticket, previous))
        assertTrue(fake.submit(ticket, fake.captcha(ticket)))
        assertEquals(2, fake.captchaRequests)
        assertEquals(1, fake.logins)
    }

    @Test fun slowOldRouteResponseIsRejectedAfterSwitchAndSwitchBack() {
        val fake = FakeAcademic()
        val direct = LoginAccessJourney().applied("direct", Campus)
        val delayed = fake.captcha(direct.ticket(Campus, false, 0))
        val switched = direct.selecting("atrust").applied("atrust", Gateway)
        val switchedBack = switched.selecting("direct").applied("direct", Campus)
        val current = switchedBack.ticket(Campus, false, 0)
        assertFalse(fake.submit(current, delayed))
        assertTrue(fake.submit(current, fake.captcha(current)))
        assertEquals(1, fake.logins)
    }

    @Test fun readyChallengeStillCannotSubmitWhileRefreshingOrSubmitting() {
        val direct = LoginAccessJourney().applied("direct", Campus)
        val ticket = direct.ticket(Campus, false, 0)
        assertFalse(LoginAccessJourney.canSubmit(ticket, ticket, true, false))
        assertFalse(LoginAccessJourney.canSubmit(ticket, ticket, false, true))
        assertFalse(LoginAccessJourney.canSubmit(ticket, null, false, false))
        assertTrue(LoginAccessJourney.canSubmit(ticket, ticket, false, false))
    }

    @Test fun preferencesOrNetworkMismatchDoNotEnableLogin() {
        val fake = FakeAcademic()
        assertNull(fake.captcha(LoginAccessJourney().ticket(Campus, false, 0)))
        val chosen = LoginAccessJourney().selecting("atrust")
        assertNull(fake.captcha(chosen.ticket(Gateway, true, 0)))
        val applied = chosen.applied("atrust", Gateway)
        assertNull(fake.captcha(applied.ticket(Campus, true, 0)))
        assertNull(fake.captcha(LoginAccessJourney().applied("unknown", Campus).ticket(Campus, true, 0)))
        assertEquals(0, fake.captchaRequests)
    }
}
