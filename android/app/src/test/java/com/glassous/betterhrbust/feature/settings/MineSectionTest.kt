package com.glassous.betterhrbust.feature.settings

import com.glassous.betterhrbust.feature.onboarding.GuidePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MineSectionTest {
    @Test
    fun helpAndAiHaveStableIndependentKeysBeforeTools() {
        val keys = MineSection.entries.map { it.key }
        assertEquals(
            listOf("title", "profile", "help-guide", "ai-assistant", "notices",
                "tools", "appearance", "widgets", "account", "about"),
            keys
        )
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun guideTargetsTheActualNewGroup() {
        assertEquals(MineSection.WIDGETS, MineSection.forGuide(GuidePage.WIDGET))
        assertEquals(MineSection.WIDGETS, MineSection.forGuide(GuidePage.WIDGET_UPDATE))
        assertEquals(MineSection.ACCOUNT, MineSection.forGuide(GuidePage.PRIVACY))
        assertEquals(MineSection.TOOLS, MineSection.forGuide(GuidePage.EVALUATION))
        assertEquals(MineSection.AI, MineSection.forGuide(GuidePage.AI))
        assertEquals(3, MineSection.forGuide(GuidePage.AI)?.ordinal)
        assertEquals(7, MineSection.forGuide(GuidePage.WIDGET)?.ordinal)
        assertEquals(8, MineSection.forGuide(GuidePage.PRIVACY)?.ordinal)
    }

    @Test
    fun otherTourStepsDoNotScrollTheMineScreen() {
        for (page in listOf(GuidePage.TIMETABLE, GuidePage.SCORES, GuidePage.EXAMS, GuidePage.NEKOHUB)) {
            assertNull(MineSection.forGuide(page))
        }
        assertNull(MineSection.forGuide(null))
    }
}
