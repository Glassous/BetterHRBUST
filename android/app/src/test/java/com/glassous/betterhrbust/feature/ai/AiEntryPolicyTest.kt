package com.glassous.betterhrbust.feature.ai

import org.junit.Assert.*
import org.junit.Test

class AiEntryPolicyTest {
    private val queries = listOf(AiEntry.Progress, AiEntry.Timetable, AiEntry.Exams)
    private fun plan(
        entry: AiEntry, configured: Boolean = true, vision: Boolean = true,
        draft: String = "", hasImage: Boolean = false, busy: Boolean = false
    ) = planAiEntry(entry, configured, vision, draft, hasImage, busy)

    @Test fun emptyReadOnlyCardsSendOneActualQuery() {
        for (entry in queries) {
            val result = plan(entry)
            assertEquals(AiEntryRoute.SendQuery, result.route)
            assertFalse(result.textToInsert.isNullOrBlank())
        }
    }

    @Test fun existingDraftIsNeverOverwrittenOrSent() {
        for (entry in queries + AiEntry.AddCourse) {
            val result = plan(entry, draft = "我要保留的草稿")
            assertEquals(AiEntryRoute.Compose, result.route)
            assertNull(result.textToInsert)
        }
    }

    @Test fun screenshotCannotAccidentallyAccompanyAQuickQuestion() {
        for (entry in queries + AiEntry.AddCourse) {
            val result = plan(entry, hasImage = true)
            assertEquals(AiEntryRoute.Compose, result.route)
            assertNull(result.textToInsert)
        }
    }

    @Test fun addCourseIsEditableAndNeverInventsASchedule() {
        val result = plan(AiEntry.AddCourse)
        assertEquals(AiEntryRoute.Compose, result.route)
        assertEquals("帮我加一节课：", result.textToInsert)
        assertFalse(result.textToInsert!!.contains("周四"))
        assertFalse(result.textToInsert!!.contains("算法课"))
    }

    @Test fun setupKeepsSelectedIntentWithoutSending() {
        for (entry in (queries + AiEntry.AddCourse).filterNot { it == AiEntry.Exams }) {
            val result = plan(entry, configured = false)
            assertEquals(AiEntryRoute.Configure, result.route)
            assertFalse(result.textToInsert.isNullOrBlank())
            assertNull(plan(entry, configured = false, draft = "保留").textToInsert)
        }
    }

    @Test fun examShortcutUsesLocalCacheWithoutAKey() {
        assertEquals(AiEntryRoute.SendQuery, plan(AiEntry.Exams, configured = false).route)
        assertEquals(AiEntryRoute.Compose, plan(AiEntry.Exams, configured = false, draft = "保留").route)
        assertNull(plan(AiEntry.Exams, configured = false, hasImage = true).textToInsert)
    }

    @Test fun imageAndVoiceBeforeSetupDoNotRequestMediaOrMicrophone() {
        assertEquals(AiEntryRoute.Configure, plan(AiEntry.Image, configured = false).route)
        assertEquals(AiEntryRoute.Configure, plan(AiEntry.Voice, configured = false).route)
        assertEquals(AiEntryRoute.Configure, plan(AiEntry.Image, vision = false).route)
        assertEquals(AiEntryRoute.PickImage, plan(AiEntry.Image).route)
        assertEquals(AiEntryRoute.StartVoice, plan(AiEntry.Voice).route)
    }

    @Test fun busyActionsKeepExistingState() {
        for (entry in AiEntry.entries) {
            assertEquals(AiEntryRoute.Busy, plan(entry, busy = true).route)
            assertNull(plan(entry, busy = true).textToInsert)
        }
    }

    @Test fun streamedOrAmbiguousProposalsCannotBeApplied() {
        assertFalse(proposalCanConfirm(true, true, true))
        assertFalse(proposalCanConfirm(false, true, false))
        assertFalse(proposalCanConfirm(false, false, true))
        assertTrue(proposalCanConfirm(false, true, true))
    }

    @Test fun narrowAndLargeTextActionButtonsStack() {
        assertTrue(stackProposalActions(220f, 1f))
        assertTrue(stackProposalActions(280f, 1.5f))
        assertFalse(stackProposalActions(300f, 1f))
        assertFalse(stackProposalActions(430f, 1.5f))
    }

    @Test fun historyHeaderKeepsAvatarAndTwoTouchTargetsSeparated() {
        for (width in listOf(240f, 280f, 320f, 360f, 390f, 600f)) {
            for (scale in listOf(1f, 1.3f, 1.5f, 2f)) {
                val layout = aiHistoryHeaderLayout(width, scale, true)
                val side = 24f + if (layout.showStandaloneNewChat) 100f else 48f
                assertTrue(2 * side + layout.avatarWidthDp <= width + 0.01f)
                assertTrue(layout.avatarWidthDp <= layout.centerMaxWidthDp)
                assertTrue(layout.avatarWidthDp <= 88f)
                assertFalse(aiHistoryHeaderLayout(width, scale, false).showStandaloneNewChat)
            }
        }
        assertFalse(aiHistoryHeaderLayout(320f, 1f, true).showStandaloneNewChat)
        assertTrue(aiHistoryHeaderLayout(390f, 1f, true).showStandaloneNewChat)
        assertFalse(aiHistoryHeaderLayout(390f, 1.5f, true).showStandaloneNewChat)
    }

    @Test fun scrollTailAndSnackbarFollowActualDockRatherThanStaticPadding() {
        assertEquals(128f, aiChatBottomPaddingDp(24f, 0f), 0.001f)
        assertEquals(228f, aiChatBottomPaddingDp(24f, 228f), 0.001f)
        assertEquals(404f, aiChatBottomPaddingDp(300f, 340f), 0.001f)
        assertEquals(515f, aiChatBottomPaddingDp(300f, 515f), 0.001f)
        assertEquals(223f, aiSnackbarAboveDockDp(300f, 515f), 0.001f)
        assertEquals(92f, aiSnackbarAboveDockDp(24f, 76f), 0.001f)
    }

    @Test fun composerUsesFullWidthToolsForNarrowLargeFontScreens() {
        assertTrue(forceAiComposerMultiline(320f, 1.5f))
        assertTrue(forceAiComposerMultiline(390f, 2f))
        assertFalse(forceAiComposerMultiline(320f, 1f))
        assertFalse(forceAiComposerMultiline(600f, 1.5f))
    }

    @Test fun officialBrandIsAnExactHttpsHostNotASubstring() {
        assertTrue(isOfficialAiEndpoint("https://api.deepseek.com/chat/completions"))
        assertTrue(isOfficialAiEndpoint("https://API.DEEPSEEK.COM:443/v1"))
        assertFalse(isOfficialAiEndpoint("https://api.deepseek.com.example.invalid/chat/completions"))
        assertFalse(isOfficialAiEndpoint("https://example.invalid/?q=api.deepseek.com"))
        assertFalse(isOfficialAiEndpoint("https://user@api.deepseek.com"))
        assertFalse(isOfficialAiEndpoint("http://api.deepseek.com"))
    }

    @Test fun endpointChangesDoNotReuseOldSecrets() {
        val old = "https://api.deepseek.com/chat/completions"
        val unrelated = "https://example.invalid/v1"
        val change = aiEndpointPlan(old, unrelated, savedKeyConfigured = true, newKey = "")
        assertTrue(change.requiresNewKey)
        assertFalse(change.canTest)
        assertFalse(change.canSave)
        assertTrue(aiEndpointPlan(old, unrelated, true, "fixture-new-key").canTest)
        assertTrue(aiEndpointPlan(old, unrelated, false, "").canSave)
        assertFalse(aiEndpointPlan(old, unrelated, false, "").canTest)
    }

    @Test fun sameNormalizedEndpointCanReuseItsExistingKey() {
        val old = "https://api.deepseek.com/chat/completions"
        for (candidate in listOf("", "https://api.deepseek.com/", "https://API.DEEPSEEK.COM:443/chat/completions")) {
            val plan = aiEndpointPlan(old, candidate, true, "")
            assertEquals(old, plan.endpoint)
            assertFalse(plan.requiresNewKey)
            assertTrue(plan.canTest)
        }
    }

    @Test fun invalidEndpointsCannotBeTestedOrSavedEvenWithANewKey() {
        for (bad in listOf("ftp://example.invalid", "example.invalid", "https://user:pass@example.invalid", "https://example.invalid/?q=secret", "https://example.invalid#fragment")) {
            val plan = aiEndpointPlan("https://api.deepseek.com", bad, true, "fixture")
            assertNull(plan.endpoint)
            assertFalse(plan.canTest)
            assertFalse(plan.canSave)
        }
        assertEquals("http://127.0.0.1:8080/v1/chat/completions", canonicalAiEndpoint("http://127.0.0.1:8080/v1/"))
    }
    @Test fun endpointPathEncodingIsNotChangedAndMalformedKeysDoNotTest() {
        assertEquals("https://example.invalid/a%2Fb/chat/completions", canonicalAiEndpoint("https://example.invalid/a%2Fb"))
        assertNull(canonicalAiEndpoint("https://example.invalid:0"))
        val invalid = aiEndpointPlan("https://example.invalid", "https://example.invalid", true, "key space")
        assertFalse(invalid.canTest)
        assertFalse(invalid.canSave)
    }

    @Test fun threeSettingsActionsWrapAtNarrowLargeText() {
        assertTrue(stackAiSettingsActions(284f, 1.5f, true))
        assertFalse(stackAiSettingsActions(354f, 1f, true))
        assertFalse(stackAiSettingsActions(284f, 1f, false))
    }
}
