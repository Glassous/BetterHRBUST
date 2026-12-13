package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.feature.dashboard.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class DashboardSceneSpecTest {
    private fun scene(month: Int, hour: Int, minute: Int = 0, day: Int = 1,
                      festival: FestivalId? = null, snow: DebugWinterSnowMode = DebugWinterSnowMode.AUTO) =
        sceneFor(LocalDateTime.of(2026, month, day, hour, minute), festival, snow, false, true)

    @Test fun seasonsAndDaylight() {
        listOf(3, 6, 9, 12).forEachIndexed { index, month ->
            listOf(6, 12, 17, 21).forEachIndexed { slot, hour ->
                val spec = scene(month, hour)
                assertEquals(Season.entries[index], spec.season)
                assertEquals(Light.entries[slot], spec.light)
                assertEquals(month == 12, spec.snowEnabled)
            }
        }
        assertEquals(Light.DUSK, scene(12, 15).light)
        assertEquals(Light.NIGHT, scene(12, 18).light)
        assertEquals(Light.DAY, scene(6, 16).light)
        assertEquals(Light.DUSK, scene(6, 19).light)
        assertEquals(.5f, scene(6, 20, 15).blend)
        assertEquals(1f, scene(6, 20, 30).blend)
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
