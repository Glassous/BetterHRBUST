package com.glassous.betterhrbust.feature.dashboard

import com.glassous.betterhrbust.core.datastore.Landscape
import com.glassous.betterhrbust.core.util.DebugWinterSnowMode
import com.glassous.betterhrbust.core.util.FestivalId
import com.glassous.betterhrbust.core.util.WinterSnowSeason
import java.time.LocalDate
import java.time.LocalDateTime

internal enum class Season { SPRING, SUMMER, AUTUMN, WINTER }
internal enum class Light { DAWN, DAY, DUSK, NIGHT }
internal enum class VacationTheme { WINTER, SUMMER }

internal data class DashboardSceneSpec(
    val season: Season,
    val sky: CelestialState,
    val festival: FestivalId?,
    val dailySeed: Int,
    val isDark: Boolean,
    val snowEnabled: Boolean,
    val motionEnabled: Boolean,
    val vacation: VacationTheme? = null,
    val landscape: Landscape = Landscape.AUTO
)

internal fun sceneFor(
    clock: LocalDateTime, festival: FestivalId?, snowMode: DebugWinterSnowMode,
    isDark: Boolean, motionEnabled: Boolean,
    sky: CelestialState = HarbinAstronomyCalculator.at(clock.atZone(HarbinAstronomyCalculator.zone).toInstant()),
    vacation: VacationTheme? = null,
    landscape: Landscape = Landscape.AUTO
): DashboardSceneSpec {
    val activeVacation = if (festival != null) null else vacation
    val season = sceneSeason(clock.toLocalDate(), festival, snowMode, activeVacation)
    return DashboardSceneSpec(
        season, sky, festival, clock.toLocalDate().toEpochDay().toInt(), isDark,
        season == Season.WINTER && snowMode != DebugWinterSnowMode.FORCE_OFF, motionEnabled,
        activeVacation,
        if (festival == null && activeVacation == null) landscape else Landscape.AUTO
    )
}

internal fun sceneSeason(
    date: LocalDate,
    festival: FestivalId?,
    snowMode: DebugWinterSnowMode,
    vacation: VacationTheme? = null
): Season {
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
        vacation == VacationTheme.WINTER -> Season.WINTER
        vacation == VacationTheme.SUMMER -> Season.SUMMER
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
