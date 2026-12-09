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
    fun `december january and february are winter snow months`() {
        assertTrue(WinterSnowSeason.isWinterSnowMonth(LocalDate.of(2026, 12, 1)))
        assertTrue(WinterSnowSeason.isWinterSnowMonth(LocalDate.of(2026, 12, 31)))
        assertTrue(WinterSnowSeason.isWinterSnowMonth(LocalDate.of(2027, 1, 1)))
        assertTrue(WinterSnowSeason.isWinterSnowMonth(LocalDate.of(2027, 1, 31)))
        assertTrue(WinterSnowSeason.isWinterSnowMonth(LocalDate.of(2027, 2, 1)))
        assertTrue(WinterSnowSeason.isWinterSnowMonth(LocalDate.of(2027, 2, 28)))
    }

    @Test
    fun `other months are not winter snow months`() {
        assertFalse(WinterSnowSeason.isWinterSnowMonth(LocalDate.of(2026, 3, 1)))
        assertFalse(WinterSnowSeason.isWinterSnowMonth(LocalDate.of(2026, 6, 15)))
        assertFalse(WinterSnowSeason.isWinterSnowMonth(LocalDate.of(2026, 11, 30)))
    }

    @Test
    fun `winter grounded festival flags match winter snow months`() {
        assertTrue(FestivalId.NEW_YEAR.isWinterSnowSeason)
        assertTrue(FestivalId.CHUXI.isWinterSnowSeason)
        assertTrue(FestivalId.SPRING_FESTIVAL.isWinterSnowSeason)
        assertTrue(FestivalId.SETSUBUN.isWinterSnowSeason)
        assertTrue(FestivalId.LANTERN_FESTIVAL.isWinterSnowSeason)
        assertTrue(FestivalId.CHRISTMAS_EVE.isWinterSnowSeason)
        assertTrue(FestivalId.CHRISTMAS.isWinterSnowSeason)
        assertFalse(FestivalId.EASTER.isWinterSnowSeason)
        assertFalse(FestivalId.DRAGON_BOAT.isWinterSnowSeason)
        assertFalse(FestivalId.MID_AUTUMN.isWinterSnowSeason)
        assertFalse(FestivalId.HALLOWEEN.isWinterSnowSeason)
        assertFalse(FestivalId.YI_PENG.isWinterSnowSeason)
        assertFalse(FestivalId.THANKSGIVING.isWinterSnowSeason)
    }

    @Test
    fun `debug mock overrides date resolution`() {
        val summerDay = LocalDate.of(2026, 7, 15)
        val februaryDay = LocalDate.of(2027, 2, 10)

        DebugWinterSnowMock.mode = DebugWinterSnowMode.AUTO
        assertFalse(WinterSnowSeason.isActive(summerDay))
        assertTrue(WinterSnowSeason.isActive(februaryDay))

        DebugWinterSnowMock.mode = DebugWinterSnowMode.FORCE_ON
        assertTrue(WinterSnowSeason.isActive(summerDay))
        assertTrue(WinterSnowSeason.isActive(februaryDay))

        DebugWinterSnowMock.mode = DebugWinterSnowMode.FORCE_OFF
        assertFalse(WinterSnowSeason.isActive(summerDay))
        assertFalse(WinterSnowSeason.isActive(februaryDay))
    }
}
