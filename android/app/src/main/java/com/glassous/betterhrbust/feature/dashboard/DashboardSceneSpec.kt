package com.glassous.betterhrbust.feature.dashboard

import com.glassous.betterhrbust.core.util.DebugWinterSnowMode
import com.glassous.betterhrbust.core.util.FestivalId
import com.glassous.betterhrbust.core.util.WinterSnowSeason
import java.time.LocalDate
import java.time.LocalDateTime

internal enum class Season { SPRING, SUMMER, AUTUMN, WINTER }
internal enum class Light { DAWN, DAY, DUSK, NIGHT }

internal data class DashboardSceneSpec(
    val season: Season,
    val sky: CelestialState,
    val festival: FestivalId?,
    val dailySeed: Int,
    val isDark: Boolean,
    val snowEnabled: Boolean,
    val motionEnabled: Boolean
)

internal fun sceneFor(
    clock: LocalDateTime, festival: FestivalId?, snowMode: DebugWinterSnowMode,
    isDark: Boolean, motionEnabled: Boolean,
    sky: CelestialState = HarbinAstronomyCalculator.at(clock.atZone(HarbinAstronomyCalculator.zone).toInstant())
): DashboardSceneSpec {
    val season = sceneSeason(clock.toLocalDate(), festival, snowMode)
    return DashboardSceneSpec(
        season, sky, festival, clock.toLocalDate().toEpochDay().toInt(), isDark,
        season == Season.WINTER && snowMode != DebugWinterSnowMode.FORCE_OFF, motionEnabled
    )
}

internal fun sceneSeason(date: LocalDate, festival: FestivalId?, snowMode: DebugWinterSnowMode): Season {
    val calendar = when {
        WinterSnowSeason.isWinterSnowMonth(date) -> Season.WINTER
        date.monthValue <= 5 -> Season.SPRING
        date.monthValue <= 8 -> Season.SUMMER
        else -> Season.AUTUMN
    }
    return when {
        snowMode == DebugWinterSnowMode.FORCE_ON || festival?.isWinterSnowSeason == true -> Season.WINTER
        festival == FestivalId.EASTER -> Season.SPRING
        festival == FestivalId.DRAGON_BOAT -> Season.SUMMER
        festival != null -> Season.AUTUMN
        else -> calendar
    }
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
