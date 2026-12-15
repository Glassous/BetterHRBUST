package com.glassous.betterhrbust.core.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingBottomSheetSettleTest {
    private val expandSpanPx = 400f
    private val dismissFlingThreshold = 1500f
    private val expandFlingThreshold = -1320f
    private val dismissDistanceThreshold = 300f
    private val dismissVelocityMinOffsetPx = 60f

    @Test
    fun `upward pull at max height without partial detent does not settle or animate dismiss offset`() {
        assertFalse(
            shouldSettleFloatingSheetDrag(
                curDismissOffset = 0f,
                curExpand = 1f,
                velocityY = -2400f,
                hasPartialDetent = false,
                expandFlingThreshold = expandFlingThreshold
            )
        )
        assertFalse(
            shouldSettleFloatingSheetDrag(
                curDismissOffset = 0f,
                curExpand = 1f,
                velocityY = -300f,
                hasPartialDetent = false,
                expandFlingThreshold = expandFlingThreshold
            )
        )

        val fastDecision = resolveFloatingSheetSettleDecision(
            curDismissOffset = 0f,
            curExpand = 1f,
            velocityY = -2400f,
            hasPartialDetent = false,
            expandSpanPx = expandSpanPx,
            dismissFlingThreshold = dismissFlingThreshold,
            expandFlingThreshold = expandFlingThreshold,
            dismissDistanceThreshold = dismissDistanceThreshold,
            dismissVelocityMinOffsetPx = dismissVelocityMinOffsetPx
        ) as FloatingSheetSettleDecision.SnapTo
        assertEquals(FloatingSheetValue.Expanded, fastDecision.targetValue)
        assertFalse(fastDecision.animateDismissOffset)
        assertEquals(0f, fastDecision.dismissVelocity, 0.001f)
        assertNull(fastDecision.targetExpand)

        val slowDecision = resolveFloatingSheetSettleDecision(
            curDismissOffset = 0f,
            curExpand = 1f,
            velocityY = -300f,
            hasPartialDetent = false,
            expandSpanPx = expandSpanPx,
            dismissFlingThreshold = dismissFlingThreshold,
            expandFlingThreshold = expandFlingThreshold,
            dismissDistanceThreshold = dismissDistanceThreshold,
            dismissVelocityMinOffsetPx = dismissVelocityMinOffsetPx
        ) as FloatingSheetSettleDecision.SnapTo
        assertEquals(FloatingSheetValue.Expanded, slowDecision.targetValue)
        assertFalse(slowDecision.animateDismissOffset)
        assertEquals(0f, slowDecision.dismissVelocity, 0.001f)
        assertNull(slowDecision.targetExpand)
    }

    @Test
    fun `upward pull at max height with partial detent enabled does not settle or animate dismiss offset`() {
        assertFalse(
            shouldSettleFloatingSheetDrag(
                curDismissOffset = 0f,
                curExpand = 1f,
                velocityY = -2400f,
                hasPartialDetent = true,
                expandFlingThreshold = expandFlingThreshold
            )
        )

        val decision = resolveFloatingSheetSettleDecision(
            curDismissOffset = 0f,
            curExpand = 1f,
            velocityY = -2400f,
            hasPartialDetent = true,
            expandSpanPx = expandSpanPx,
            dismissFlingThreshold = dismissFlingThreshold,
            expandFlingThreshold = expandFlingThreshold,
            dismissDistanceThreshold = dismissDistanceThreshold,
            dismissVelocityMinOffsetPx = dismissVelocityMinOffsetPx
        ) as FloatingSheetSettleDecision.SnapTo
        assertEquals(FloatingSheetValue.Expanded, decision.targetValue)
        assertFalse(decision.animateDismissOffset)
        assertEquals(0f, decision.dismissVelocity, 0.001f)
        assertNull(decision.targetExpand)
    }

    @Test
    fun `upward fling from partial expand expands sheet without lifting dismiss offset`() {
        assertTrue(
            shouldSettleFloatingSheetDrag(
                curDismissOffset = 0f,
                curExpand = 0f,
                velocityY = -2000f,
                hasPartialDetent = true,
                expandFlingThreshold = expandFlingThreshold
            )
        )

        val decision = resolveFloatingSheetSettleDecision(
            curDismissOffset = 0f,
            curExpand = 0.25f,
            velocityY = -2000f,
            hasPartialDetent = true,
            expandSpanPx = expandSpanPx,
            dismissFlingThreshold = dismissFlingThreshold,
            expandFlingThreshold = expandFlingThreshold,
            dismissDistanceThreshold = dismissDistanceThreshold,
            dismissVelocityMinOffsetPx = dismissVelocityMinOffsetPx
        ) as FloatingSheetSettleDecision.SnapTo
        assertEquals(FloatingSheetValue.Expanded, decision.targetValue)
        assertFalse(decision.animateDismissOffset)
        assertEquals(0f, decision.dismissVelocity, 0.001f)
        assertEquals(1f, decision.targetExpand ?: -1f, 0.001f)
        assertEquals(5f, decision.expandVelocity, 0.001f)
    }

    @Test
    fun `small downward offset flicked upward clamps return velocity and recovers cleanly`() {
        val decision = resolveFloatingSheetSettleDecision(
            curDismissOffset = 20f,
            curExpand = 1f,
            velocityY = -2500f,
            hasPartialDetent = false,
            expandSpanPx = expandSpanPx,
            dismissFlingThreshold = dismissFlingThreshold,
            expandFlingThreshold = expandFlingThreshold,
            dismissDistanceThreshold = dismissDistanceThreshold,
            dismissVelocityMinOffsetPx = dismissVelocityMinOffsetPx
        ) as FloatingSheetSettleDecision.SnapTo
        assertTrue(decision.animateDismissOffset)
        assertEquals(-240f, decision.dismissVelocity, 0.001f)
    }

    @Test
    fun `downward drag beyond threshold dismisses sheet`() {
        val distanceDecision = resolveFloatingSheetSettleDecision(
            curDismissOffset = 320f,
            curExpand = 0f,
            velocityY = 100f,
            hasPartialDetent = true,
            expandSpanPx = expandSpanPx,
            dismissFlingThreshold = dismissFlingThreshold,
            expandFlingThreshold = expandFlingThreshold,
            dismissDistanceThreshold = dismissDistanceThreshold,
            dismissVelocityMinOffsetPx = dismissVelocityMinOffsetPx
        )
        assertEquals(FloatingSheetSettleDecision.Dismiss, distanceDecision)

        val flingDecision = resolveFloatingSheetSettleDecision(
            curDismissOffset = 80f,
            curExpand = 0f,
            velocityY = 1800f,
            hasPartialDetent = true,
            expandSpanPx = expandSpanPx,
            dismissFlingThreshold = dismissFlingThreshold,
            expandFlingThreshold = expandFlingThreshold,
            dismissDistanceThreshold = dismissDistanceThreshold,
            dismissVelocityMinOffsetPx = dismissVelocityMinOffsetPx
        )
        assertEquals(FloatingSheetSettleDecision.Dismiss, flingDecision)
    }
}
