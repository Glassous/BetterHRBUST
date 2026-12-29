package com.glassous.betterhrbust.feature.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class AiWelcomeLayoutTest {
    @Test fun regularPhoneDisplaysSixActionsInThreeRows() {
        for (width in listOf(336f, 360f, 393f, 412f)) {
            assertEquals(2, aiWelcomeColumns(width, 1f))
        }
    }

    @Test fun widePanelGetsTwoRowsWithoutPackingFourIntoOneRow() {
        for (width in listOf(600f, 760f, 1024f)) {
            assertEquals(3, aiWelcomeColumns(width, 1f))
        }
    }

    @Test fun splitScreenUsesPanelWidthRatherThanDeviceWidth() {
        assertEquals(1, aiWelcomeColumns(280f, 1f))
        assertEquals(1, aiWelcomeColumns(320f, 1f))
        assertEquals(2, aiWelcomeColumns(420f, 1f))
    }

    @Test fun largerTextNeedsMoreRoomAndReflows() {
        assertEquals(1, aiWelcomeColumns(360f, 1.3f))
        assertEquals(2, aiWelcomeColumns(600f, 1.3f))
        assertEquals(1, aiWelcomeColumns(760f, 2f))
    }

    @Test fun exactlyEnoughWidthForTwoIncludesOuterPaddingAndGutter() {
        assertEquals(1, aiWelcomeColumns(335f, 1f))
        assertEquals(2, aiWelcomeColumns(336f, 1f))
    }
}
