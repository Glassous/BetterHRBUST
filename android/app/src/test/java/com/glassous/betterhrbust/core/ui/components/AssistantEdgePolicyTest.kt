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
        pageBottom: Float = 84f,
        defaultMascot: Boolean = true
    ) = AssistantEdgePolicy.place(collapsed, blocked, tablet, width, height, safeStart, safeBottom,
        dockBottom, pageBottom, railStart = 21f, dockEdgeMargin = 21f, dockInnerPadding = 3f, railWidth = 60f,
        railHeight = 214f, shadowRoom = 8f, itemCount = 4, defaultMascot = defaultMascot)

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

    @Test fun restingPoseActuallyTucksAtPhysicalEdgeWhileTouchAreaRemainsVisible() {
        val pose = AssistantEdgePolicy.Pose.IDLE
        for (start in listOf(14f,18f,24f,28f,30f)) {
            assertTrue(AssistantEdgePolicy.canShowNativePose(start))
            val art = AssistantEdgePolicy.artwork(start,30f)
            val idle = AssistantEdgePolicy.poseTransform(pose,start,0f,artworkHeight=art.height)
            val revealed = AssistantEdgePolicy.poseTransform(pose,start,1f,artworkHeight=art.height)
            assertTrue("idle should actually retreat at start=$start", idle.left < revealed.left)
            assertTrue(idle.left <= 0f)
            assertTrue(idle.right >= start + AssistantEdgePolicy.MinVisibleNativeArtwork - .001f)
            assertTrue(idle.rotation < 0f)
            assertEquals(0f,revealed.rotation,.001f)
        }
        val normal=AssistantEdgePolicy.artwork(24f,30f)
        val notch=AssistantEdgePolicy.poseTransform(pose,24f,0f,artworkHeight=normal.height)
        assertTrue("resting pose should really tuck several dp, not show the whole face", notch.left <= -5f)
        assertNull(place(safeStart=34f))
        assertNotNull(place(safeStart=34f, defaultMascot=false))
    }

    @Test fun poseHandoffHasAtMostTwoFacesAndDirectSpeechDoesNotWave() {
        val poses = AssistantEdgePolicy.Pose.entries
        for (from in poses) for (to in poses) for (i in -5..105) {
            val layers=AssistantEdgePolicy.poseWeights(from,to,i/100f,.8f)
            assertTrue(layers.size <= 2)
            assertTrue(layers.all { it.pose == from || it.pose == to })
            assertEquals(.8f,layers.sumOf { it.alpha.toDouble() }.toFloat(),.001f)
            assertTrue(layers.all { it.alpha in 0f..1f })
            if (i<=30 || i>=70) assertEquals(1,layers.size)
        }
        val direct=AssistantEdgePolicy.poseWeights(AssistantEdgePolicy.Pose.IDLE,AssistantEdgePolicy.Pose.SPEAK,.5f)
        assertEquals(setOf(AssistantEdgePolicy.Pose.IDLE,AssistantEdgePolicy.Pose.SPEAK),direct.map { it.pose }.toSet())
        assertEquals(0f,AssistantEdgePolicy.poseWeights(AssistantEdgePolicy.Pose.IDLE,
            AssistantEdgePolicy.Pose.SPEAK,.5f,0f).sumOf { it.alpha.toDouble() }.toFloat(),.001f)
    }

    @Test fun everyTransformedSilhouetteKeepsWholeBottomAndDoesNotInvadeDock() {
        for (bottom in listOf(6f,10f,24f,30f,42f)) for (start in listOf(14f,18f,24f,28f,30f)) {
            val art = AssistantEdgePolicy.artwork(start,bottom)
            assertTrue(art.height in 54f..68f)
            assertTrue(art.extraBottom in 0f..bottom)
            assertEquals(844f-bottom-54f,844f-(bottom-art.extraBottom)-art.height,.001f)
            for (pose in AssistantEdgePolicy.Pose.entries) for (t in -5..105) for (entrance in listOf(0f,.6f,1f)) {
                val f = AssistantEdgePolicy.poseTransform(pose,start,t/100f,entrance,art.height)
                assertTrue(f.top >= -.002f)
                assertEquals(art.height,f.bottom,.002f)
                assertTrue(f.right <= start+54f+.002f)
                assertTrue(f.right >= start+12f-.002f)
                assertTrue(f.rotation in -2.001f..3.401f)
                // Preserve the source proportions rather than distort face or clothing.
                assertEquals(pose.pixelWidth/256f,f.width/f.height,.002f)
            }
        }
        val normal=AssistantEdgePolicy.artwork(24f,30f)
        assertEquals(66f,normal.height,.01f)
        assertEquals(12f,normal.extraBottom,.01f)
    }

    @Test fun speechMouthAnchorUsesRealDrawingNotInvisibleButtonCenter() {
        val art = AssistantEdgePolicy.artwork(24f,30f)
        val anchor = AssistantEdgePolicy.speechAnchor(24f,art.height)
        assertEquals(AssistantEdgePolicy.Pose.SPEAK.widthAt(art.height)*.47f,anchor,.01f)
        assertTrue(anchor < 24f+AssistantEdgePolicy.Width/2)
        assertTrue(anchor > 12f)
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
