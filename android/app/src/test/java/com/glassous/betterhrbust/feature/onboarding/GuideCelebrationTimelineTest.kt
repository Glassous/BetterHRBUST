package com.glassous.betterhrbust.feature.onboarding

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideCelebrationTimelineTest {

    @Test
    fun shouldPlayCelebrationRespectsPowerSavingAndMotionScale() {
        assertTrue(
            GuideCelebrationTimeline.shouldPlayCelebration(
                powerSavingMode = false,
                systemPowerSave = false,
                motionScale = 1f,
            )
        )
        assertTrue(
            GuideCelebrationTimeline.shouldPlayCelebration(
                powerSavingMode = false,
                systemPowerSave = false,
                motionScale = 0.5f,
            )
        )
        assertFalse(
            GuideCelebrationTimeline.shouldPlayCelebration(
                powerSavingMode = true,
                systemPowerSave = false,
                motionScale = 1f,
            )
        )
        assertFalse(
            GuideCelebrationTimeline.shouldPlayCelebration(
                powerSavingMode = false,
                systemPowerSave = true,
                motionScale = 1f,
            )
        )
        assertFalse(
            GuideCelebrationTimeline.shouldPlayCelebration(
                powerSavingMode = false,
                systemPowerSave = false,
                motionScale = 0f,
            )
        )
        assertFalse(
            GuideCelebrationTimeline.shouldPlayCelebration(
                powerSavingMode = false,
                systemPowerSave = false,
                motionScale = -1f,
            )
        )
        assertFalse(
            GuideCelebrationTimeline.shouldPlayCelebration(
                powerSavingMode = false,
                systemPowerSave = false,
                motionScale = Float.NaN,
            )
        )
    }

    @Test
    fun phase1BackdropAndAnticipationGlowFollowTimelineBounds() {
        assertEquals(3800, GuideCelebrationTimeline.TOTAL_DURATION_MS)
        assertEquals(0f, GuideCelebrationTimeline.backdropAlpha(0f, isDark = false), 1e-4f)
        assertEquals(0f, GuideCelebrationTimeline.backdropAlpha(0f, isDark = true), 1e-4f)

        val midEnterLight = GuideCelebrationTimeline.backdropAlpha(175f, isDark = false)
        assertTrue("Backdrop should ramp in smoothly", midEnterLight > 0f && midEnterLight < 0.86f)

        assertEquals(0.86f, GuideCelebrationTimeline.backdropAlpha(400f, isDark = false), 1e-4f)
        assertEquals(0.88f, GuideCelebrationTimeline.backdropAlpha(400f, isDark = true), 1e-4f)
        assertEquals(0.86f, GuideCelebrationTimeline.backdropAlpha(3350f, isDark = false), 1e-4f)

        val midExit = GuideCelebrationTimeline.backdropAlpha(3600f, isDark = false)
        assertTrue("Backdrop should dissolve in Phase 7", midExit > 0f && midExit < 0.86f)
        assertEquals(0f, GuideCelebrationTimeline.backdropAlpha(3800f, isDark = false), 1e-4f)

        assertEquals(0f, GuideCelebrationTimeline.anticipationGlowEnvelope(50f), 1e-4f)
        assertEquals(0f, GuideCelebrationTimeline.anticipationGlowRadiusFactor(50f), 1e-4f)
        val glowMid = GuideCelebrationTimeline.anticipationGlowRadiusFactor(250f)
        assertTrue("Anticipation glow should bloom between 50ms and 450ms", glowMid > 0.35f && glowMid < 1f)
        assertEquals(1f, GuideCelebrationTimeline.anticipationGlowRadiusFactor(450f), 1e-4f)
        assertEquals(0f, GuideCelebrationTimeline.anticipationGlowEnvelope(3650f), 1e-4f)
    }

    @Test
    fun mascotStartsAtPhase2AndNeverWarpsDuringPhases2To6() {
        assertFalse(GuideCelebrationTimeline.shouldStartMascot(299f))
        assertTrue(GuideCelebrationTimeline.shouldStartMascot(300f))
        assertEquals(0f, GuideCelebrationTimeline.mascotStageAlpha(250f), 1e-4f)
        assertEquals(1f, GuideCelebrationTimeline.mascotStageAlpha(350f), 1e-4f)

        // Phase 2–6 严格保持 1f，绝不用缩放伪造动画
        for (ms in listOf(300f, 850f, 1600f, 2500f, 3300f)) {
            assertEquals(1f, GuideCelebrationTimeline.mascotStageExitScale(ms), 1e-4f)
        }

        // Phase 7 柔和收拢为星光球
        val exitScaleMid = GuideCelebrationTimeline.mascotStageExitScale(3420f)
        assertTrue("Mascot should gently condense during Phase 7", exitScaleMid in 0.42f..0.99f)
        assertEquals(0f, GuideCelebrationTimeline.mascotStageAlpha(3520f), 1e-4f)
        assertTrue(GuideCelebrationTimeline.mascotOrbMorphAlpha(3400f) > 0.9f)
        assertEquals(0f, GuideCelebrationTimeline.mascotOrbMorphAlpha(3520f), 1e-4f)
    }

    @Test
    fun phase3BurstRipplesAndParticlesAlignWith850MsPeak() {
        assertEquals(0f, GuideCelebrationTimeline.rippleProgress(850f, ringIndex = 0), 1e-4f)
        assertEquals(0f, GuideCelebrationTimeline.rippleProgress(970f, ringIndex = 1), 1e-4f)

        val r0 = GuideCelebrationTimeline.rippleProgress(1050f, ringIndex = 0)
        val r1 = GuideCelebrationTimeline.rippleProgress(1050f, ringIndex = 1)
        assertTrue("Ring 0 should lead Ring 1", r0 > r1 && r1 > 0f)
        assertEquals(1f, GuideCelebrationTimeline.rippleProgress(1550f, ringIndex = 0), 1e-4f)
        assertEquals(1f, GuideCelebrationTimeline.rippleProgress(1600f, ringIndex = 1), 1e-4f)

        assertTrue(GuideCelebrationTimeline.rippleAlpha(0.3f, isDark = false, ringIndex = 0) > 0f)
        assertEquals(0f, GuideCelebrationTimeline.rippleAlpha(1f, isDark = false, ringIndex = 0), 1e-4f)

        assertEquals(0f, GuideCelebrationTimeline.burstAuraIntensity(850f), 1e-4f)
        assertEquals(1f, GuideCelebrationTimeline.burstAuraIntensity(1020f), 1e-4f)
        assertEquals(0f, GuideCelebrationTimeline.burstAuraIntensity(1750f), 1e-4f)

        assertEquals(0f, GuideCelebrationTimeline.particleElapsedSec(849f), 1e-4f)
        assertEquals(0.5f, GuideCelebrationTimeline.particleElapsedSec(1350f), 1e-4f)
        assertEquals(0f, GuideCelebrationTimeline.particleGlobalFade(3420f), 1e-4f)
    }

    @Test
    fun phase6TitleStaggerAnd150MsSubtitleDelay() {
        assertEquals(150f, GuideCelebrationTimeline.SUBTITLE_START_MS - GuideCelebrationTimeline.TITLE_START_MS, 1e-4f)
        assertEquals(0f, GuideCelebrationTimeline.titleCharProgress(1600f, charIndex = 0), 1e-4f)
        assertEquals(0f, GuideCelebrationTimeline.titleCharProgress(1628f, charIndex = 1), 1e-4f)

        val char0 = GuideCelebrationTimeline.titleCharProgress(1680f, charIndex = 0)
        val char1 = GuideCelebrationTimeline.titleCharProgress(1680f, charIndex = 1)
        val char2 = GuideCelebrationTimeline.titleCharProgress(1680f, charIndex = 2)
        assertTrue("Title characters should stagger sequentially", char0 > char1 && char1 > char2 && char2 > 0f)

        // 副标题在主标题之后 150ms（1750ms）才开始出现
        assertEquals(0f, GuideCelebrationTimeline.subtitleProgress(1749f), 1e-4f)
        val subtitleMid = GuideCelebrationTimeline.subtitleProgress(1900f)
        assertTrue("Subtitle should smoothly rise after 1750ms", subtitleMid > 0f && subtitleMid < 1f)
        assertEquals(1f, GuideCelebrationTimeline.subtitleProgress(2120f), 1e-4f)

        assertEquals(1f, GuideCelebrationTimeline.textExitAlpha(3280f), 1e-4f)
        assertEquals(0f, GuideCelebrationTimeline.textExitAlpha(3600f), 1e-4f)
    }

    @Test
    fun phase7StarlightBezierArcAndAiEntryPulseTiming() {
        val start = Offset(540f, 920f)
        val end = Offset(140f, 2120f)

        val p0 = GuideCelebrationTimeline.starlightArcPosition(start, end, 0f)
        val pHalf = GuideCelebrationTimeline.starlightArcPosition(start, end, 0.5f)
        val p1 = GuideCelebrationTimeline.starlightArcPosition(start, end, 1f)

        assertEquals(start.x, p0.x, 1e-3f)
        assertEquals(start.y, p0.y, 1e-3f)
        assertEquals(end.x, p1.x, 1e-3f)
        assertEquals(end.y, p1.y, 1e-3f)

        // 中点应当偏离直线中点，形成柔和贝塞尔弧线
        val linearMidX = (start.x + end.x) * 0.5f
        assertTrue("Bézier midpoint should curve away from linear midpoint", pHalf.x < linearMidX - 20f)

        assertEquals(0f, GuideCelebrationTimeline.cometProgress(3340f), 1e-4f)
        val midComet = GuideCelebrationTimeline.cometProgress(3510f)
        assertTrue("Comet should be mid-flight around 3510ms", midComet in 0.1f..0.95f)
        assertEquals(1f, GuideCelebrationTimeline.cometProgress(3680f), 1e-4f)

        assertFalse(GuideCelebrationTimeline.shouldTriggerAiPulse(3649f))
        assertTrue(GuideCelebrationTimeline.shouldTriggerAiPulse(3650f))
        assertEquals(0f, GuideCelebrationTimeline.landingShimmerProgress(3630f), 1e-4f)
        assertEquals(1f, GuideCelebrationTimeline.landingShimmerProgress(3800f), 1e-4f)
    }
}
