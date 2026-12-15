package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.feature.dashboard.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.glassous.betterhrbust.core.ui.theme.betterHrbustColorScheme
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class DashboardSceneSpecTest {
    private fun scene(month: Int, hour: Int, minute: Int = 0, day: Int = 1,
                      festival: FestivalId? = null, snow: DebugWinterSnowMode = DebugWinterSnowMode.AUTO) =
        sceneFor(LocalDateTime.of(2026, month, day, hour, minute), festival, snow, false, true)

    // Independent PyEphem reference, 45.75 N, 126.65 E, UTC+8, sea level.
    @Test fun solarEventsAndPositions() {
        val cases = listOf(
            listOf(3, 20, 337, 1065, 44, 187),
            listOf(6, 21, 223, 1167, 67, 195),
            listOf(9, 23, 320, 1050, 44, 192),
            listOf(12, 21, 430, 951, 21, 187)
        )
        cases.forEachIndexed { index, row ->
            val (month, day, rise, set) = row
            val date = java.time.LocalDate.of(2026, month, day)
            val events = HarbinAstronomyCalculator.events(date)
            assertEquals(rise.toDouble(), events.sunrise.toLocalTime().toSecondOfDay() / 60.0, 3.0)
            assertEquals(set.toDouble(), events.sunset.toLocalTime().toSecondOfDay() / 60.0, 3.0)
            val noon = scene(month, 12, day = day)
            assertEquals(Season.entries[index], noon.season)
            assertEquals(row[4].toFloat(), noon.sky.sun.altitude, .8f)
            assertEquals(row[5].toFloat(), noon.sky.sun.azimuth, .8f)
            assertEquals(Light.DAY, noon.sky.light)
            assertEquals(Light.NIGHT, scene(month, 0, day = day).sky.light)
            assertTrue(events.noon.isAfter(events.sunrise) && events.noon.isBefore(events.sunset))
        }
        assertEquals(Light.DAWN, scene(6, 4, day = 21).sky.light)
        assertEquals(Light.DUSK, scene(12, 16, day = 21).sky.light)
    }

    // JPL Horizons, observer 126.65 E / 45.75 N, UTC 04:00 and 12:00.
    @Test fun lunarPositionAndIllumination() {
        val winter = scene(12, 20, day = 21).sky
        assertEquals(65.04f, winter.moon.altitude, .8f)
        assertEquals(150.086f, winter.moon.azimuth, 1f)
        assertEquals(.903f, winter.fraction, .025f)
        val summer = scene(6, 12, day = 21)
        assertEquals(11.1f, summer.sky.moon.altitude, .8f)
        assertEquals(99.437f, summer.sky.moon.azimuth, 1f)
        assertEquals(194.803f, summer.sky.sun.azimuth, .3f)
        assertEquals(67.126f, summer.sky.sun.altitude, .3f)
        assertEquals(20.505f, scene(12, 12, day = 21).sky.sun.altitude, .3f)
        val layout = celestialLayout(summer, .25f, 1f)
        assertTrue(layout.sun.opacity > 0 && layout.moon.opacity > 0)
        assertTrue(layout.sun.y < celestialLayout(scene(12, 12), .25f, 1f).sun.y)
        val moonless = celestialLayout(scene(3, 20, day = 20), .25f, 1f)
        assertEquals(0f, moonless.moon.opacity)
        assertEquals(0f, moonless.moon.glow)
    }

    @Test fun harbinLocalMidnightAndLeapDay() {
        val leap = java.time.Instant.parse("2024-02-28T16:00:00Z")
        assertEquals(java.time.LocalDate.of(2024, 2, 29), leap.atZone(HarbinAstronomyCalculator.zone).toLocalDate())
        assertEquals(Light.NIGHT, HarbinAstronomyCalculator.at(leap).light)
        assertEquals(scene(3, 12).sky, scene(3, 12, festival = FestivalId.CHRISTMAS).sky)
    }

    @Test fun stableSeedUntilMidnight() {
        assertEquals(scene(3, 0).dailySeed, scene(3, 23, 59).dailySeed)
        assertNotEquals(scene(3, 23, 59).dailySeed, scene(3, 0, day = 2).dailySeed)
    }

    @Test fun snowOverrideDoesNotHideFestivals() {
        for (id in FestivalId.entries) {
            val forced = scene(6, 10, festival = id, snow = DebugWinterSnowMode.FORCE_OFF)
            assertEquals(id, forced.festival)
            assertFalse(forced.snowEnabled)
            assertEquals(id.isWinterSnowSeason, scene(6, 10, festival = id).snowEnabled)
        }
        assertTrue(scene(7, 10, snow = DebugWinterSnowMode.FORCE_ON).snowEnabled)
    }

    @Test fun paletteAndContrastAcrossDaylight() {
        fun checkPair(text: Color, surface: Color, minimum: Float = 4.5f) {
            val a = text.luminance()
            val b = surface.luminance()
            assertTrue((maxOf(a, b) + .05f) / (minOf(a, b) + .05f) >= minimum)
        }
        val light = betterHrbustColorScheme(false)
        assertEquals(Color(0xFFF5F6FA), light.background)
        assertEquals(Color(0xFFF5F6FA), light.surface)
        assertEquals(Color(0xFFFFFFFF), light.surfaceContainer)
        assertEquals(Color(0xFF4355B9), light.primary)
        assertEquals(Color(0xFFE0E4FF), light.primaryContainer)

        val darkScheme = betterHrbustColorScheme(true)
        assertEquals(Color(0xFF0E1117), darkScheme.background)
        assertEquals(Color(0xFF0E1117), darkScheme.surface)
        assertEquals(Color(0xFF161A23), darkScheme.surfaceContainerLowest)
        assertEquals(Color(0xFF1A1F29), darkScheme.surfaceContainer)
        assertEquals(Color(0xFFB8C4FF), darkScheme.primary)
        assertEquals(Color(0xFF2B397A), darkScheme.primaryContainer)

        for (palette in listOf(light, darkScheme)) {
            checkPair(palette.onBackground, palette.background)
            checkPair(palette.onSurface, palette.surfaceContainer)
            checkPair(palette.onSurface, palette.surfaceContainerHighest)
            checkPair(palette.onPrimary, palette.primary)
            checkPair(palette.onSecondary, palette.secondary)
            checkPair(palette.onSurfaceVariant, palette.surfaceContainerLow)
            checkPair(palette.onPrimaryContainer, palette.primaryContainer)
            checkPair(palette.onSecondaryContainer, palette.secondaryContainer)
            checkPair(palette.onTertiaryContainer, palette.tertiaryContainer)
            checkPair(palette.primary, palette.primaryContainer, 3f)
        }
        val noonColors = sceneColors(scene(12, 12, day = 21))
        val nightColors = sceneColors(scene(12, 0, day = 21))
        val festivalColors = sceneColors(scene(2, 17, 20, day = 17, festival = FestivalId.SPRING_FESTIVAL))
        assertNotEquals(noonColors.sky, nightColors.sky)
        assertNotEquals(nightColors.base, festivalColors.base)
    }

    @Test fun compactHeaderKeepsCelestialVisibleAboveHorizon() {
        val summerNoon = scene(6, 12, day = 21)
        val compact = celestialLayout(summerNoon, safeTop = .75f, aspect = 2.2f, pillBottomFrac = .56f)
        val horizon = .727f - kotlin.math.abs(compact.sun.x - .57f) * .24f
        assertTrue(compact.sun.y > .55f)
        assertTrue(compact.sun.y < horizon)
    }

    @Test fun normalizedCollapse() {
        assertEquals(0f, collapseFraction(0, 100, 0))
        assertEquals(0f, collapseFraction(0, -8, 400))
        assertEquals(.5f, collapseFraction(0, 200, 400))
        assertEquals(1f, collapseFraction(0, 500, 400))
        assertEquals(1f, collapseFraction(1, 0, 400))
        assertEquals(1f, .6f.fade(.7f, 1f))
        assertEquals(0f, 1f.fade(.7f, 1f))
    }
}
