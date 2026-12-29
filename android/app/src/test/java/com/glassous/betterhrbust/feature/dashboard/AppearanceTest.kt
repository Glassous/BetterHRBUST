package com.glassous.betterhrbust.feature.dashboard

import com.glassous.betterhrbust.core.datastore.Landscape
import com.glassous.betterhrbust.core.util.DebugWinterSnowMode
import com.glassous.betterhrbust.core.util.FestivalId
import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class AppearanceTest {
    @Test fun legacyCoverAndInactiveCoverAreDistinct() {
        assertEquals(Landscape.CUSTOM, Landscape.resolve(null, true))
        assertEquals(Landscape.AUTO, Landscape.resolve(null, false))
        assertEquals(Landscape.AUTO, Landscape.resolve("AUTO", true))
        assertEquals(Landscape.AUTO, Landscape.resolve("CUSTOM", false))
        assertEquals(Landscape.FOREST, Landscape.resolve("FOREST", true))
    }

    @Test fun newLandscapePresetsAreOptionalAndRoundTrip() {
        assertEquals(Landscape.AURORA, Landscape.resolve("AURORA", false))
        assertEquals(Landscape.MEADOW, Landscape.resolve("MEADOW", true))
        assertEquals(0xff218a82.toInt(), Landscape.AURORA.seed)
        assertEquals(0xffa97936.toInt(), Landscape.MEADOW.seed)
        assertEquals(Landscape.AUTO, Landscape.resolve("UNKNOWN_PRESET", false))
        assertEquals(Landscape.CUSTOM, Landscape.resolve(null, true))
        assertEquals(Landscape.AUTO, Landscape.resolve("CUSTOM", false))
    }

    @Test fun presetsResumeAfterTemporaryScenes() {
        val date = LocalDateTime.of(2026, 6, 3, 12, 0)
        for (style in Landscape.entries.filter { it.seed != null }) {
            fun scene(hour: Int, vacation: VacationTheme? = null, festival: FestivalId? = null) =
                sceneFor(date.withHour(hour), festival, DebugWinterSnowMode.AUTO, false, true,
                    vacation = vacation, landscape = style)
            assertEquals(style, scene(12).landscape)
            assertTrue(scene(0).sky.darkness > scene(12).sky.darkness)
            assertEquals(Landscape.AUTO, scene(12, VacationTheme.SUMMER).landscape)
            val festival = scene(12, VacationTheme.WINTER, FestivalId.NEW_YEAR)
            assertNull(festival.vacation)
            assertEquals(Landscape.AUTO, festival.landscape)
            assertEquals(style, scene(0).landscape)
        }
    }
}
