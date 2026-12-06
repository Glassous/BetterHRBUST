package com.glassous.betterhrbust.core.util

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WinterSnowSeasonTest {
    @After
    fun tearDown() {
        DebugWinterSnowMock.mode = DebugWinterSnowMode.AUTO
    }

    @Test
    fun `december and january are winter snow months`() {
        assertTrue(WinterSnowSeason.isWinterSnowMonth(LocalDate.of(2026, 12, 1)))
        assertTrue(WinterSnowSeason.isWinterSnowMonth(LocalDate.of(2026, 12, 31)))
        assertTrue(WinterSnowSeason.isWinterSnowMonth(LocalDate.of(2027, 1, 1)))
        assertTrue(WinterSnowSeason.isWinterSnowMonth(LocalDate.of(2027, 1, 31)))
    }

    @Test
    fun `other months are not winter snow months`() {
        assertFalse(WinterSnowSeason.isWinterSnowMonth(LocalDate.of(2026, 2, 1)))
        assertFalse(WinterSnowSeason.isWinterSnowMonth(LocalDate.of(2026, 6, 15)))
        assertFalse(WinterSnowSeason.isWinterSnowMonth(LocalDate.of(2026, 11, 30)))
    }

    @Test
    fun `debug mock overrides date resolution`() {
        val summerDay = LocalDate.of(2026, 7, 15)
        val decemberDay = LocalDate.of(2026, 12, 20)

        DebugWinterSnowMock.mode = DebugWinterSnowMode.AUTO
        assertFalse(WinterSnowSeason.isActive(summerDay))
        assertTrue(WinterSnowSeason.isActive(decemberDay))

        DebugWinterSnowMock.mode = DebugWinterSnowMode.FORCE_ON
        assertTrue(WinterSnowSeason.isActive(summerDay))
        assertTrue(WinterSnowSeason.isActive(decemberDay))

        DebugWinterSnowMock.mode = DebugWinterSnowMode.FORCE_OFF
        assertFalse(WinterSnowSeason.isActive(summerDay))
        assertFalse(WinterSnowSeason.isActive(decemberDay))
    }
}
