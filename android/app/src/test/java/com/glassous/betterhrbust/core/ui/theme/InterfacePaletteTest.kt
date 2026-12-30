package com.glassous.betterhrbust.core.ui.theme

import com.glassous.betterhrbust.core.datastore.InterfacePalette
import kotlin.math.pow
import org.junit.Assert.*
import org.junit.Test

class InterfacePaletteTest {
    private val optional = InterfacePalette.entries.filterNot { it == InterfacePalette.DEFAULT }

    @Test fun keysAreStableAndUnknownOrAbsentMeansOldBehavior() {
        assertEquals(listOf("default", "graphite", "forest", "sand", "rose"), InterfacePalette.entries.map { it.key })
        for (p in InterfacePalette.entries) assertEquals(p, InterfacePalette.resolve(p.key))
        for (key in listOf(null, "", "unknown")) assertEquals(InterfacePalette.DEFAULT, InterfacePalette.resolve(key))
        for (dark in listOf(false, true)) assertNull(InterfacePalette.DEFAULT.generateScheme(dark))
    }

    @Test fun optingInIsIndependentOfAnExistingCoverSeed() {
        for (seed in listOf(null, 0xff336633.toInt(), 0)) {
            assertEquals(seed, InterfacePalette.DEFAULT.globalCoverSeed(seed))
            for (p in optional) assertNull(p.globalCoverSeed(seed))
        }
    }

    private fun ratio(a: Int, b: Int): Double {
        fun luminosity(color: Int): Double {
            fun channel(shift: Int): Double {
                val v = (color.ushr(shift) and 255) / 255.0
                return if (v <= .04045) v / 12.92 else ((v + .055) / 1.055).pow(2.4)
            }
            return .2126 * channel(16) + .7152 * channel(8) + .0722 * channel(0)
        }
        val x = luminosity(a); val y = luminosity(b)
        return (maxOf(x, y) + .05) / (minOf(x, y) + .05)
    }

    @Test fun bodyAndSelectedTextPassAaAcrossSurfaceLayersInBothModes() {
        for (p in optional) for (dark in listOf(false, true)) {
            val s = checkNotNull(p.generateScheme(dark))
            val pairs = listOf(s.onPrimary to s.primary, s.onPrimaryContainer to s.primaryContainer,
                s.onSecondaryContainer to s.secondaryContainer, s.onBackground to s.background,
                s.primary to s.surface, s.primary to s.surfaceContainer,
                s.onTertiaryContainer to s.tertiaryContainer) +
                listOf(s.surface,s.surfaceContainerLow,s.surfaceContainer,s.surfaceContainerHigh,s.surfaceContainerHighest)
                    .flatMap { listOf(s.onSurface to it, s.onSurfaceVariant to it) }
            // Outline as the only visible boundary needs 3:1, not the text threshold.
            assertTrue("$p/$dark outline", ratio(s.outline, s.surfaceContainer) >= 3.0)
            for ((fg,bg) in pairs) assertTrue("$p/$dark ${fg.toUInt().toString(16)} on ${bg.toUInt().toString(16)}",
                ratio(fg,bg) >= 4.5)
        }
    }

    @Test fun huesReachSurfacesInLightAndDarkAndGraphiteIsNeutral() {
        for (dark in listOf(false,true)) {
            assertEquals(optional.size, optional.map { it.generateScheme(dark)!!.surface }.distinct().size)
            for (p in optional) {
                val s = p.generateScheme(dark)!!
                assertNotEquals(s.surface, s.surfaceContainer)
                assertNotEquals(s.surfaceContainer, s.surfaceContainerHigh)
                assertNotEquals(s.surfaceContainer, s.secondaryContainer)
                if (p == InterfacePalette.GRAPHITE) {
                    for (color in listOf(s.background,s.surface,s.surfaceContainer,s.surfaceContainerHigh,s.primary)) {
                        val r = color.ushr(16) and 255; val g = color.ushr(8) and 255; val b = color and 255
                        assertTrue("graphite should not cast blue", maxOf(r,g,b) - minOf(r,g,b) <= 2)
                    }
                }
            }
        }
    }
}
