package com.glassous.betterhrbust.widget

import androidx.compose.ui.graphics.Color
import androidx.glance.unit.ColorProvider
import com.glassous.betterhrbust.core.ui.theme.DarkColorScheme
import com.glassous.betterhrbust.core.ui.theme.LightColorScheme
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow

class WidgetStyleTest {
    private fun ColorProvider.day(): Color =
        (this as? androidx.glance.color.DayNightColorProvider)?.day ?: Color.Unspecified

    private fun ColorProvider.night(): Color =
        (this as? androidx.glance.color.DayNightColorProvider)?.night ?: Color.Unspecified

    private fun luminance(color: Color): Double {
        fun channel(v: Float): Double {
            val c = v.toDouble()
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }

    private fun contrast(a: Color, b: Color): Double {
        val l1 = luminance(a)
        val l2 = luminance(b)
        val high = maxOf(l1, l2)
        val low = minOf(l1, l2)
        return (high + 0.05) / (low + 0.05)
    }

    @Test fun modeAndOverrideParsingDefaultsSafely() {
        assertEquals(WidgetStyleMode.DEFAULT, WidgetStyleMode.parse(null))
        assertEquals(WidgetStyleMode.DEFAULT, WidgetStyleMode.parse("bogus"))
        assertEquals(WidgetStyleMode.MONET, WidgetStyleMode.parse("monet"))
        assertEquals(WidgetStyleMode.COVER_AND_MONET, WidgetStyleMode.parse("cover"))
        assertEquals(WidgetStyleOverride.FOLLOW_GLOBAL, WidgetStyleOverride.parse(null))
        assertEquals(WidgetStyleOverride.FOLLOW_GLOBAL, WidgetStyleOverride.parse("unknown"))
        assertEquals(WidgetStyleOverride.COVER_AND_MONET, WidgetStyleOverride.parse("COVER"))
        assertNull(WidgetStyleOverride.FOLLOW_GLOBAL.toMode())
        assertEquals(WidgetStyleMode.MONET, WidgetStyleOverride.MONET.toMode())
    }

    @Test fun defaultModeIgnoresCoverAndMonet() {
        val decision = WidgetStyleResolver.resolve(
            WidgetStyleInput(
                globalMode = WidgetStyleMode.DEFAULT,
                coverFilePresent = true,
                coverSeed = 0xFF123456.toInt(),
                monetEnabled = true,
                supportsCover = true
            )
        )
        assertEquals(WidgetStyleDecision.Default, decision)
        assertFalse(decision.useMonetPalette)
        assertFalse(decision.showCover)
        assertNull(decision.seed)
    }

    @Test fun monetModeRequiresCoverSeedAndMonetEnabled() {
        val base = WidgetStyleInput(
            globalMode = WidgetStyleMode.MONET,
            coverFilePresent = true,
            coverSeed = 0xFF3366CC.toInt(),
            monetEnabled = true,
            supportsCover = true
        )
        val enabled = WidgetStyleResolver.resolve(base)
        assertEquals(WidgetStyleMode.MONET, enabled.effectiveMode)
        assertTrue(enabled.useMonetPalette)
        assertFalse(enabled.showCover)
        assertEquals(0xFF3366CC.toInt(), enabled.seed)

        assertEquals(
            WidgetStyleDecision.Default,
            WidgetStyleResolver.resolve(base.copy(monetEnabled = false))
        )
        assertEquals(
            WidgetStyleDecision.Default,
            WidgetStyleResolver.resolve(base.copy(coverFilePresent = false))
        )
        assertEquals(
            WidgetStyleDecision.Default,
            WidgetStyleResolver.resolve(base.copy(coverSeed = null))
        )
    }

    @Test fun coverModeRequiresCoverAndRespectsWidgetSizeSupport() {
        val base = WidgetStyleInput(
            globalMode = WidgetStyleMode.COVER_AND_MONET,
            coverFilePresent = true,
            coverSeed = 0xFF3366CC.toInt(),
            monetEnabled = true,
            supportsCover = true
        )
        val wide = WidgetStyleResolver.resolve(base)
        assertEquals(WidgetStyleMode.COVER_AND_MONET, wide.effectiveMode)
        assertTrue(wide.showCover)
        assertTrue(wide.useMonetPalette)
        assertEquals(base.coverSeed, wide.seed)

        // 窄版小部件空间不足：只同步配色，不显示封面
        val narrow = WidgetStyleResolver.resolve(base.copy(supportsCover = false))
        assertEquals(WidgetStyleMode.COVER_AND_MONET, narrow.effectiveMode)
        assertFalse(narrow.showCover)
        assertTrue(narrow.useMonetPalette)
        assertEquals(base.coverSeed, narrow.seed)

        // 莫奈关闭：仍显示封面，配色回退默认
        val coverOnlyPalette = WidgetStyleResolver.resolve(base.copy(monetEnabled = false))
        assertTrue(coverOnlyPalette.showCover)
        assertFalse(coverOnlyPalette.useMonetPalette)
        assertNull(coverOnlyPalette.seed)

        // 未设置封面：整体回退默认样式
        assertEquals(
            WidgetStyleDecision.Default,
            WidgetStyleResolver.resolve(base.copy(coverFilePresent = false))
        )
    }

    @Test fun perWidgetOverrideTakesPrecedenceOverGlobalMode() {
        val base = WidgetStyleInput(
            globalMode = WidgetStyleMode.DEFAULT,
            override = WidgetStyleOverride.COVER_AND_MONET,
            coverFilePresent = true,
            coverSeed = 0xFF3366CC.toInt(),
            monetEnabled = true,
            supportsCover = true
        )
        val overridden = WidgetStyleResolver.resolve(base)
        assertEquals(WidgetStyleMode.COVER_AND_MONET, overridden.effectiveMode)
        assertTrue(overridden.showCover)
        assertTrue(overridden.useMonetPalette)

        // 全局为封面模式，但该小部件单独覆盖为默认样式
        val defaultOverride = WidgetStyleResolver.resolve(
            base.copy(globalMode = WidgetStyleMode.COVER_AND_MONET, override = WidgetStyleOverride.DEFAULT)
        )
        assertEquals(WidgetStyleDecision.Default, defaultOverride)

        // 跟随全局
        val followGlobal = WidgetStyleResolver.resolve(
            base.copy(globalMode = WidgetStyleMode.MONET, override = WidgetStyleOverride.FOLLOW_GLOBAL)
        )
        assertEquals(WidgetStyleMode.MONET, followGlobal.effectiveMode)
        assertTrue(followGlobal.useMonetPalette)

        // 覆盖键为 null 等价于跟随全局
        val nullOverride = WidgetStyleResolver.resolve(
            base.copy(globalMode = WidgetStyleMode.MONET, override = null)
        )
        assertEquals(WidgetStyleMode.MONET, nullOverride.effectiveMode)
    }

    @Test fun defaultPaletteMatchesLegacyWidgetColors() {
        val palette = WidgetPalette.Default
        assertSame(palette, WidgetPalette.fromSeed(null))
        assertEquals(LightColorScheme.surface, palette.Surface.day())
        assertEquals(DarkColorScheme.surface, palette.Surface.night())
        assertEquals(LightColorScheme.surfaceContainerLow, palette.Panel.day())
        assertEquals(DarkColorScheme.surfaceContainerLow, palette.Panel.night())
        assertEquals(LightColorScheme.onSurface, palette.OnSurface.day())
        assertEquals(DarkColorScheme.onSurface, palette.OnSurface.night())
        assertEquals(DarkColorScheme.onSurfaceVariant, palette.OnSurfaceVariant.night())
        assertEquals(LightColorScheme.primary, palette.Primary.day())
        assertEquals(DarkColorScheme.primaryContainer, palette.PrimaryContainer.night())
        assertEquals(LightColorScheme.secondaryContainer, palette.SecondaryContainer.day())
        assertEquals(DarkColorScheme.onSecondaryContainer, palette.OnSecondaryContainer.night())
    }

    @Test fun seededPaletteFollowsMonetPaletteAndStaysReadable() {
        val defaultPalette = WidgetPalette.Default
        val seeds = listOf(
            0xFF6366F1.toInt(),
            0xFFE53935.toInt(),
            0xFF00A65A.toInt(),
            0xFFFBC02D.toInt(),
            0xFF37474F.toInt()
        )
        var differedFromDefault = false
        for (seed in seeds) {
            val palette = WidgetPalette.fromSeed(seed)
            if (palette.OnSurface.day() != defaultPalette.OnSurface.day()) differedFromDefault = true
            for (dark in listOf(false, true)) {
                fun color(provider: ColorProvider): Color = if (dark) provider.night() else provider.day()
                assertTrue(
                    "onSurface/surface contrast too low for seed=$seed dark=$dark",
                    contrast(color(palette.OnSurface), color(palette.Surface)) >= 4.5
                )
                assertTrue(
                    "onPrimaryContainer/primaryContainer contrast too low for seed=$seed dark=$dark",
                    contrast(color(palette.OnPrimaryContainer), color(palette.PrimaryContainer)) >= 4.5
                )
                assertTrue(
                    "onSecondaryContainer/secondaryContainer contrast too low for seed=$seed dark=$dark",
                    contrast(color(palette.OnSecondaryContainer), color(palette.SecondaryContainer)) >= 4.5
                )
                assertTrue(
                    "onSurfaceVariant/surface contrast too low for seed=$seed dark=$dark",
                    contrast(color(palette.OnSurfaceVariant), color(palette.Surface)) >= 3.0
                )
            }
        }
        assertTrue("seed-derived palette should differ from default", differedFromDefault)
    }

    @Test fun coverPaletteUsesTranslucentPanelAndScrim() {
        val palette = WidgetPalette.fromSeed(0xFF6366F1.toInt()).forCover()
        assertEquals(0.88f, palette.Panel.day().alpha, 0.02f)
        assertEquals(0.72f, palette.CoverScrim.day().alpha, 0.02f)
        assertEquals(1f, WidgetPalette.Default.Panel.day().alpha, 0.01f)
    }
}
