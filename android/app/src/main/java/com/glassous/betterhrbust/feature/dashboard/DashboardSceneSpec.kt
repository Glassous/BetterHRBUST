package com.glassous.betterhrbust.feature.dashboard

import com.glassous.betterhrbust.core.util.DebugWinterSnowMode
import com.glassous.betterhrbust.core.util.FestivalId
import com.glassous.betterhrbust.core.util.WinterSnowSeason
import java.time.LocalDateTime

internal enum class Season { SPRING, SUMMER, AUTUMN, WINTER }
internal enum class Light { DAWN, DAY, DUSK, NIGHT }

internal data class DashboardSceneSpec(
    val season: Season,
    val light: Light,
    val blend: Float,
    val festival: FestivalId?,
    val dailySeed: Int,
    val isDark: Boolean,
    val snowEnabled: Boolean,
    val motionEnabled: Boolean
)

internal fun sceneFor(
    clock: LocalDateTime, festival: FestivalId?, snowMode: DebugWinterSnowMode,
    isDark: Boolean, motionEnabled: Boolean
): DashboardSceneSpec {
    val calendar = when {
        WinterSnowSeason.isWinterSnowMonth(clock.toLocalDate()) -> Season.WINTER
        clock.monthValue <= 5 -> Season.SPRING
        clock.monthValue <= 8 -> Season.SUMMER
        else -> Season.AUTUMN
    }
    val season = when {
        snowMode == DebugWinterSnowMode.FORCE_ON || festival?.isWinterSnowSeason == true -> Season.WINTER
        festival == FestivalId.EASTER -> Season.SPRING
        festival == FestivalId.DRAGON_BOAT -> Season.SUMMER
        festival != null -> Season.AUTUMN
        else -> calendar
    }
    val shift = when (season) {
        Season.WINTER -> -1
        Season.SUMMER -> 1
        else -> 0
    }
    val hour = clock.hour
    val (light, start) = when {
        hour < 5 -> Light.NIGHT to -6
        hour < 9 -> Light.DAWN to 5
        hour < 16 + shift -> Light.DAY to 9
        hour < 19 + shift -> Light.DUSK to (16 + shift)
        else -> Light.NIGHT to (19 + shift)
    }
    return DashboardSceneSpec(
        season, light, (((hour - start) * 60 + clock.minute) / 30f).coerceIn(0f, 1f),
        festival, clock.toLocalDate().toEpochDay().toInt(), isDark,
        season == Season.WINTER && snowMode != DebugWinterSnowMode.FORCE_OFF, motionEnabled
    )
}

internal fun collapseFraction(index: Int, offset: Int, height: Int): Float = when {
    index > 0 -> 1f
    height <= 0 -> 0f
    else -> (offset.toFloat() / height).coerceIn(0f, 1f)
}

internal fun Float.fade(start: Float, end: Float): Float {
    val t = ((this - start) / (end - start)).coerceIn(0f, 1f)
    return 1f - t * t * (3f - 2f * t)
}
