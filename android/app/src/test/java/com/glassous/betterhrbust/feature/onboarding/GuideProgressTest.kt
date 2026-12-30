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

    @Test fun widgetGuideAvoidsDuplicateRequestsAndKeepsRegularSettingsAvailable() {
        assertTrue(GuideProgress.canAddWidget(GuidePage.WIDGET, pinnedCount = 0, pending = false))
        assertFalse(GuideProgress.canAddWidget(GuidePage.WIDGET, pinnedCount = 0, pending = true))
        assertFalse(GuideProgress.canAddWidget(GuidePage.WIDGET, pinnedCount = 1, pending = false))
        assertTrue(GuideProgress.canAddWidget(null, pinnedCount = 1, pending = false))
    }

    @Test fun exactAlarmGuidanceDistinguishesSkippedWidgetsAndSystemPermission() {
        assertTrue(GuideProgress.widgetUpdateHint(false, true, false)!!.contains("可跳过"))
        assertNull(GuideProgress.widgetUpdateHint(true, true, false))
        for (hasWidget in listOf(false, true)) {
            assertTrue(GuideProgress.widgetUpdateHint(hasWidget, true, true)!!.contains("已允许"))
            assertTrue(GuideProgress.widgetUpdateHint(hasWidget, false, true)!!.contains("无需额外授权"))
        }
    }

    @Test fun allFeaturePagesRemainInFirstRunWalkthrough() {
        assertEquals(
            listOf("TIMETABLE", "WIDGET", "WIDGET_UPDATE", "SCORES", "EXAMS", "EVALUATION", "NEKOHUB", "AI", "PRIVACY"),
            GuidePage.entries.map { it.name }
        )
    }

    @Test fun unknownPersistedStepCannotPreventManualReplay() {
        assertTrue(GuideProgress.isPending(GuidePage.entries.lastIndex))
        assertFalse(GuideProgress.isPending(GuidePage.entries.size))
        assertFalse(GuideProgress.isPending(Int.MAX_VALUE))
    }

    @Test fun missingOrOffscreenTargetDoesNotTrapTouchNavigation() {
        assertFalse(GuideProgress.shouldBlockSpotlight(blocking = true, hasVisibleTarget = false))
        assertTrue(GuideProgress.shouldBlockSpotlight(blocking = true, hasVisibleTarget = true))
        assertFalse(GuideProgress.shouldBlockSpotlight(blocking = false, hasVisibleTarget = true))
        assertFalse(GuideProgress.shouldBlockSpotlight(blocking = false, hasVisibleTarget = false))
    }
}
