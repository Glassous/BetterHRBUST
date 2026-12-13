package com.glassous.betterhrbust.core.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

private fun Color.readableOn(background: Color, ratio: Float = 4.5f): Color {
    val base = background.luminance()
    val target = if (base > .179f) Color.Black else Color.White
    for (i in 0..20) {
        val candidate = lerp(this, target, i / 20f)
        val light = candidate.luminance()
        if ((maxOf(base, light) + .05f) / (minOf(base, light) + .05f) >= ratio) return candidate
    }
    return target
}

internal fun appAmbientColorScheme(
    original: ColorScheme,
    isDark: Boolean,
    night: Float,
    tint: Color,
    isFestival: Boolean
): ColorScheme {
    if (!isDark && night == 0f) return original
    val strength = (if (isFestival) .075f else .045f) * if (isDark) 1f else night
    fun surface(initial: Color, lightNight: Long, darkDay: Long, darkNight: Long): Color {
        val dayColor = if (isDark) Color(darkDay) else initial
        val nightColor = if (isDark) Color(darkNight) else Color(lightNight)
        return lerp(lerp(dayColor, nightColor, night), tint, strength)
    }
    val background = surface(original.background, 0xFFC5CCDD, 0xFF111722, 0xFF090F19)
    val card = surface(original.surfaceContainerLowest, 0xFFD7DDEB, 0xFF1C2432, 0xFF131C2B)
    val tile = surface(original.surfaceContainerLow, 0xFFCBD2E2, 0xFF222C3D, 0xFF192334)
    val primary = surface(original.primaryContainer, 0xFFBDBDDE, 0xFF383655, 0xFF292A46)
    val secondary = surface(original.secondaryContainer, 0xFFC6C6DA, 0xFF323749, 0xFF242B3D)
    val tertiary = surface(original.tertiaryContainer, 0xFFD3C6DD, 0xFF40334B, 0xFF302638)
    val text = lerp(original.onSurface, if (isDark) Color(0xFFDCE3F1) else Color(0xFF182337), night)
    val muted = lerp(original.onSurfaceVariant, if (isDark) Color(0xFFA5B0C5) else Color(0xFF46516A), night)
    val raised = lerp(tile, text, .12f)
    val dim = surface(original.surfaceDim, 0xFFBFC7DA, 0xFF0D131E, 0xFF080D16)
    val bright = surface(original.surfaceBright, 0xFFDFE4F0, 0xFF263142, 0xFF1D283B)
    val primaryAccent = original.primary.readableOn(primary, 3.3f).readableOn(raised)
    val secondaryAccent = original.secondary.readableOn(secondary, 3.3f).readableOn(raised)
    val tertiaryAccent = original.tertiary.readableOn(tertiary, 3.3f).readableOn(raised)
    val errorAccent = original.error.readableOn(raised)
    return original.copy(
        background = background, onBackground = text.readableOn(background),
        surface = card, onSurface = text.readableOn(raised),
        surfaceVariant = raised, onSurfaceVariant = muted.readableOn(raised),
        surfaceDim = dim, surfaceBright = bright,
        surfaceTint = primaryAccent,
        outline = original.outline.readableOn(tile, 3f),
        outlineVariant = lerp(raised, muted, .22f),
        surfaceContainer = card, surfaceContainerLowest = card, surfaceContainerLow = tile,
        surfaceContainerHigh = tile, surfaceContainerHighest = raised,
        primaryContainer = primary, onPrimaryContainer = original.onPrimaryContainer.readableOn(primary, 6f),
        secondaryContainer = secondary, onSecondaryContainer = original.onSecondaryContainer.readableOn(secondary, 6f),
        tertiaryContainer = tertiary, onTertiaryContainer = original.onTertiaryContainer.readableOn(tertiary, 6f),
        primary = primaryAccent, onPrimary = original.onPrimary.readableOn(primaryAccent),
        secondary = secondaryAccent, onSecondary = original.onSecondary.readableOn(secondaryAccent),
        tertiary = tertiaryAccent, onTertiary = original.onTertiary.readableOn(tertiaryAccent),
        error = errorAccent, onError = original.onError.readableOn(errorAccent)
    )
}
