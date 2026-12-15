package com.glassous.betterhrbust.feature.dashboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardCustomizationTest {

    @Test
    fun parseOrderReturnsDefaultWhenBlankOrNull() {
        assertEquals(DashboardCardId.DefaultOrder, DashboardCardId.parseOrder(null))
        assertEquals(DashboardCardId.DefaultOrder, DashboardCardId.parseOrder(""))
        assertEquals(DashboardCardId.DefaultOrder, DashboardCardId.parseOrder("   "))
    }

    @Test
    fun parseOrderPreservesSavedOrderDeduplicatesAndAppendsMissing() {
        val raw = "nekohub_bento, unknown_card, gpa_bento, nekohub_bento, campus_services_bento"
        val parsed = DashboardCardId.parseOrder(raw)
        assertEquals(DashboardCardId.entries.size, parsed.size)
        assertEquals(DashboardCardId.NEKOHUB, parsed[0])
        assertEquals(DashboardCardId.GPA, parsed[1])
        assertEquals(DashboardCardId.CAMPUS_SERVICES, parsed[2])
        assertEquals(DashboardCardId.entries.toSet(), parsed.toSet())
    }

    @Test
    fun serializeAndParseRoundTrip() {
        val reversed = DashboardCardId.DefaultOrder.reversed()
        val serialized = DashboardCardId.serializeOrder(reversed)
        assertEquals(reversed, DashboardCardId.parseOrder(serialized))
    }

    @Test
    fun moveByKeyReordersCardsAccurately() {
        val initial = listOf(
            DashboardCardId.GPA,
            DashboardCardId.WEEK,
            DashboardCardId.EXAM,
            DashboardCardId.PORTAL
        )
        val moved = DashboardCardId.moveByKey(initial, DashboardCardId.GPA.key, DashboardCardId.EXAM.key)
        assertEquals(
            listOf(
                DashboardCardId.WEEK,
                DashboardCardId.EXAM,
                DashboardCardId.GPA,
                DashboardCardId.PORTAL
            ),
            moved
        )
        assertEquals(initial, DashboardCardId.moveByKey(initial, "missing", DashboardCardId.GPA.key))
        assertEquals(initial, DashboardCardId.moveByKey(initial, DashboardCardId.GPA.key, DashboardCardId.GPA.key))
    }

    @Test
    fun headerHeightClampingAndRubberBandBounds() {
        assertEquals(0f, DashboardHeaderHeightDefaults.clamp(-20f), 0.001f)
        assertEquals(DashboardHeaderHeightDefaults.MaxExtraDp, DashboardHeaderHeightDefaults.clamp(500f), 0.001f)
        assertEquals(42f, DashboardHeaderHeightDefaults.clamp(42f), 0.001f)

        val smallScreenCap = DashboardHeaderHeightDefaults.maxExtraDpForScreen(600)
        assertTrue(smallScreenCap in 48f..DashboardHeaderHeightDefaults.MaxExtraDp)

        val tallScreenCap = DashboardHeaderHeightDefaults.maxExtraDpForScreen(1000)
        assertEquals(DashboardHeaderHeightDefaults.MaxExtraDp, tallScreenCap, 0.001f)

        val overMax = DashboardHeaderHeightDefaults.withRubberBand(200f, maxExtraDp = 112f, maxOvershootDp = 18f)
        assertTrue(overMax > 112f && overMax < 130f)

        val underMin = DashboardHeaderHeightDefaults.withRubberBand(-100f, maxExtraDp = 112f, maxOvershootDp = 18f)
        assertTrue(underMin < 0f && underMin > -18f)

        assertFalse(DashboardHeaderHeightDefaults.isOutOfBounds(50f, 112f))
        assertTrue(DashboardHeaderHeightDefaults.isOutOfBounds(-2f, 112f))
        assertTrue(DashboardHeaderHeightDefaults.isOutOfBounds(115f, 112f))
    }
}
