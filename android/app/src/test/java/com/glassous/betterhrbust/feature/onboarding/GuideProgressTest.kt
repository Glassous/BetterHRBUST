package com.glassous.betterhrbust.feature.onboarding

import org.junit.Assert.*
import org.junit.Test

class GuideProgressTest {
    @Test fun absentAndCompletedDoNotForceGuide() {
        assertFalse(GuideProgress.isPending(null))
        assertFalse(GuideProgress.isPending(GuideProgress.COMPLETE))
        assertTrue(GuideProgress.isPending(0))
        assertTrue(GuideProgress.isPending(3))
    }

    @Test fun onlyUnstartedGuideWithoutFullSyncAttemptsAutomaticSync() {
        assertTrue(GuideProgress.needsInitialSync(0, "", accepted = false, running = false))
        assertFalse(GuideProgress.needsInitialSync(0, "2026-12-11", accepted = false, running = false))
        assertTrue(GuideProgress.needsInitialSync(0, "2026-12-11", accepted = false, running = true))
        assertFalse(GuideProgress.needsInitialSync(0, "", accepted = true, running = false))
        assertFalse(GuideProgress.needsInitialSync(2, "", accepted = false, running = false))
        assertFalse(GuideProgress.needsInitialSync(null, "", accepted = false, running = false))
    }

    @Test fun nextVisitsEachPageBeforeCompleting() {
        val count = GuidePage.entries.size
        for (page in 0 until count - 1) assertEquals(page + 1, GuideProgress.afterNext(page, count))
        assertEquals(GuideProgress.COMPLETE, GuideProgress.afterNext(count - 1, count))
    }

    @Test fun allFeaturePagesRemainInFirstRunWalkthrough() {
        assertEquals(
            listOf("TIMETABLE", "WIDGET", "WIDGET_UPDATE", "SCORES", "EXAMS", "EVALUATION", "NEKOHUB", "AI", "PRIVACY"),
            GuidePage.entries.map { it.name }
        )
    }
}
