package com.glassous.betterhrbust.core.ui.components

import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.feature.dashboard.DashboardHeaderHeightDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveDetailLayoutTest {
    @Test fun weekGridNeedsRoomForAllSevenDays() {
        assertEquals(0.dp, detailWidth(979.dp, 620.dp, 1f))
        assertEquals(360.dp, detailWidth(980.dp, 620.dp, 1f))
        assertEquals(520.dp, detailWidth(1600.dp, 620.dp, 1f))
    }

    @Test fun aLargerFontCanMoveTheSameDetailIntoASheet() {
        assertEquals(360.dp, detailWidth(800.dp, 440.dp, 1f))
        assertEquals(0.dp, detailWidth(800.dp, 440.dp, 1.3f))
        assertEquals(0.dp, detailWidth(480.dp, 440.dp, 1f))
    }

    @Test fun detailDoesNotSqueezeMainContentDuringResize() {
        for (width in 320..1600 step 5) {
            for (scale in listOf(0.75f, 1f, 1.2f, 1.5f, 2f)) {
                val pane = detailWidth(width.dp, 500.dp, scale)
                assertTrue(pane == 0.dp || (pane >= 360.dp && width.dp - pane >= 500.dp))
            }
        }
    }

    @Test fun tabletCoverCanNeverBeResizedBelowItsText() {
        for (height in listOf(480, 800, 1280, 1800)) {
            val defaults = DashboardHeaderHeightDefaults
            val base = defaults.baseHeight(height, wide = true)
            val min = defaults.minExtraDpForScreen(height, wide = true)
            assertTrue(base + min >= defaults.MinTargetHeightDp)
            assertTrue(base <= 480f)
        }
    }
}
