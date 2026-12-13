package com.glassous.betterhrbust.feature.dashboard

import androidx.compose.ui.graphics.Color
import com.glassous.betterhrbust.core.util.FestivalId

internal fun seasonLandColor(season: Season): Color = when (season) {
    Season.SPRING -> Color(0xFF6EA89C)
    Season.SUMMER -> Color(0xFF216D67)
    Season.AUTUMN -> Color(0xFFD9743F)
    Season.WINTER -> Color(0xFF354568)
}

internal fun sceneAccent(season: Season, festival: FestivalId?): Color = when (festival) {
    FestivalId.NEW_YEAR -> Color(0xFF254991)
    FestivalId.CHUXI -> Color(0xFFA43C47)
    FestivalId.SPRING_FESTIVAL -> Color(0xFFC24C36)
    FestivalId.SETSUBUN -> Color(0xFF716891)
    FestivalId.LANTERN_FESTIVAL -> Color(0xFF90365D)
    FestivalId.EASTER -> Color(0xFFA89ADE)
    FestivalId.DRAGON_BOAT -> Color(0xFF168C8C)
    FestivalId.MID_AUTUMN -> Color(0xFF424899)
    FestivalId.HALLOWEEN -> Color(0xFF67297C)
    FestivalId.YI_PENG -> Color(0xFF46398A)
    FestivalId.THANKSGIVING -> Color(0xFFBF6634)
    FestivalId.CHRISTMAS_EVE -> Color(0xFF244475)
    FestivalId.CHRISTMAS -> Color(0xFF156663)
    null -> seasonLandColor(season)
}
