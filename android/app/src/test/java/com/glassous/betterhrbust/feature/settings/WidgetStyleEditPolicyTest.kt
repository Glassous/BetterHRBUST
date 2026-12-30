package com.glassous.betterhrbust.feature.settings

import com.glassous.betterhrbust.widget.WidgetCoverTransform
import com.glassous.betterhrbust.widget.WidgetKind
import com.glassous.betterhrbust.widget.WidgetStyleMode
import org.junit.Assert.*
import org.junit.Test

class WidgetStyleEditPolicyTest {
    private val none = emptyMap<WidgetKind, WidgetCoverTransform>()

    @Test fun backStopsAdjustmentBeforeAskingToDiscard() {
        assertEquals(WidgetStyleBackAction.WAIT, widgetStyleBackAction(true, true, true))
        assertEquals(WidgetStyleBackAction.FINISH_ADJUSTMENT, widgetStyleBackAction(false, true, true))
        assertEquals(WidgetStyleBackAction.ASK_DISCARD, widgetStyleBackAction(false, false, true))
        assertEquals(WidgetStyleBackAction.LEAVE, widgetStyleBackAction(false, false, false))
    }

    @Test fun modeChangeAndReturnToOriginal() {
        assertTrue(hasWidgetStyleChanges(WidgetStyleMode.DEFAULT, WidgetStyleMode.MONET, none, none, true))
        assertFalse(hasWidgetStyleChanges(WidgetStyleMode.MONET, WidgetStyleMode.MONET, none, none, true))
    }

    @Test fun noStaticCoverDoesNotCreatePhantomUnsavedChange() {
        assertFalse(hasWidgetStyleChanges(WidgetStyleMode.COVER_AND_MONET, WidgetStyleMode.MONET, none, none, false))
        assertTrue(hasWidgetStyleChanges(WidgetStyleMode.MONET, WidgetStyleMode.COVER_AND_MONET, none, none, true))
    }

    @Test fun individualCoverTransformsAreComparedAndDefaultElisionMatchesStore() {
        val transformed = mapOf(WidgetKind.WEEK to WidgetCoverTransform(1.5f, .2f, 0f))
        assertTrue(hasWidgetStyleChanges(WidgetStyleMode.DEFAULT, WidgetStyleMode.DEFAULT, none, transformed, true))
        assertFalse(hasWidgetStyleChanges(WidgetStyleMode.DEFAULT, WidgetStyleMode.DEFAULT, transformed, transformed, true))
        val sameDefault = mapOf(WidgetKind.WEEK to WidgetCoverTransform(1.001f, .001f, 0f))
        assertFalse(hasWidgetStyleChanges(WidgetStyleMode.DEFAULT, WidgetStyleMode.DEFAULT, none, sameDefault, true))
        val otherKind = mapOf(WidgetKind.LESSON to transformed.getValue(WidgetKind.WEEK))
        assertTrue(hasWidgetStyleChanges(WidgetStyleMode.DEFAULT, WidgetStyleMode.DEFAULT, transformed, otherKind, true))
    }

    @Test fun previewKeepsAspectAndFitsConstrainedViewport() {
        assertEquals(300f, widgetStylePreviewWidth(300f, 560f, 64f, 1f, WidgetKind.WEEK), .01f)
        assertEquals(196f, widgetStylePreviewWidth(300f, 560f, 64f, 1f, WidgetKind.DAY_NARROW), .01f)
        val largeText = widgetStylePreviewWidth(260f, 440f, 72f, 1.6f, WidgetKind.WEEK)
        assertTrue(largeText >= 240f && largeText < 260f)
        val narrow = widgetStylePreviewWidth(100f, 220f, 64f, 2f, WidgetKind.DAY_NARROW)
        assertTrue(narrow > 0 && narrow <= 100f)
    }

    @Test fun actionsStackInNarrowOrLargeFontPanels() {
        assertFalse(stackWidgetStyleActions(360f, 1f))
        assertTrue(stackWidgetStyleActions(320f, 1f))
        assertTrue(stackWidgetStyleActions(360f, 1.6f))
        assertFalse(stackWidgetStyleActions(600f, 1f))
    }
}
