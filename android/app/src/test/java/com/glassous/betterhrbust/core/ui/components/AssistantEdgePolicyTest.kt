package com.glassous.betterhrbust.core.ui.components

import org.junit.Assert.*
import org.junit.Test

class AssistantEdgePolicyTest {
    private fun place(
        collapsed: Boolean = true,
        blocked: Boolean = false,
        tablet: Boolean = false,
        width: Float = 390f,
        height: Float = 844f,
        safeStart: Float = 20f,
        safeBottom: Float = 24f,
        dockBottom: Float = 30f,
        pageBottom: Float = 84f
    ) = AssistantEdgePolicy.place(collapsed, blocked, tablet, width, height, safeStart, safeBottom,
        dockBottom, pageBottom, railStart = 21f, dockEdgeMargin = 21f, dockInnerPadding = 3f, railWidth = 60f,
        railHeight = 214f, shadowRoom = 8f, itemCount = 4)

    @Test fun draggingDoesNotRelayoutAndCancelledOrInterruptedGesturesFollowActualTarget() {
        var state = false
        fun event(target: Boolean, pressed: Boolean) {
            state = AssistantEdgePolicy.settledCollapse(state,target,pressed)
        }
        event(true,true); assertFalse(state) // passing the threshold mid-drag
        event(false,false); assertFalse(state) // cancellation
        event(true,true); assertFalse(state)
        event(true,false); assertTrue(state) // completed collapse
        event(false,true); assertTrue(state)
        event(false,false); assertFalse(state) // interrupted animation or expand release
        event(true,false); assertTrue(state) // programmatic/auto target while not touching
    }

    @Test fun expandedOrModalKeepsTheOriginalDockAction() {
        for (tablet in listOf(false,true)) {
            assertNull(place(collapsed = false, tablet = tablet))
            assertNull(place(blocked = true, tablet = tablet))
        }
    }

    @Test fun phoneUsesReservedBottomSpaceAndKeepsNavigationTouchWidths() {
        for (w in listOf(330f, 360f, 390f, 430f)) {
            val p = place(width = w)!!
            assertTrue(p.start >= 24f)
            assertEquals(84f, p.bottom + AssistantEdgePolicy.Height, .01f)
            assertTrue(p.dockExtraStart >= p.start + AssistantEdgePolicy.Width + 6f)
            assertTrue(w - p.dockExtraStart - 48f >= 4 * 48f)
        }
    }

    @Test fun narrowWindowsAndWideSystemGesturesUseOriginalDockFallback() {
        assertNull(place(width = 280f))
        // A 320dp phone with a 20dp gesture inset leaves only 47dp per item
        // after Gles' 3dp internal capsule padding on both sides.
        assertNull(place(width = 320f, safeStart = 20f))
        assertNotNull(place(width = 320f, safeStart = 14f))
        assertNull(place(width = 320f, safeStart = 32f))
        assertNull(place(safeBottom = 36f))
        assertNull(place(pageBottom = 60f))
        assertNull(place(height = 60f))
    }

    @Test fun tabletsUseExistingSideGutterWithoutObscuringTheRailOrPage() {
        for(h in listOf(480f, 600f, 810f)) {
            val p = place(tablet = true,width=900f,height=h)!!
            assertEquals(0f,p.dockExtraStart, .01f)
            assertTrue(p.start + AssistantEdgePolicy.Width <= 21 + 60)
            val railBottom = 8 + ((h - 8 - 30) + 214) / 2
            assertTrue(h - p.bottom - AssistantEdgePolicy.Height >= railBottom + 6)
        }
        assertNull(place(tablet = true,width=900f,height=300f))
        assertNull(place(tablet = true,width=900f,safeStart=100f))
    }

    @Test fun actualModeChangesHaveOneEntryOrTheOtherNeverAnEmptyLane() {
        val states = listOf(false to false,true to false,true to true,true to false,false to false)
        assertEquals(listOf(false,true,false,true,false),
            states.map { (collapsed,blocked) -> place(collapsed,blocked) != null })
        // Repeated calculations after rotations / insets change always produce a valid result or fallback.
        for (w in 280..440 step 4) for (inset in 0..36 step 4) {
            val placement = place(width=w.toFloat(),safeStart=inset.toFloat()) ?: continue
            assertTrue(placement.start >= inset + 4)
            assertTrue(w - placement.dockExtraStart - 48 >= 192)
        }
    }
}
