package com.glassous.betterhrbust.feature.ai

internal const val AI_WELCOME_SIDE_PADDING_DP = 16
internal const val AI_WELCOME_GAP_DP = 8

/** The panel may be narrower than the display (tablet panels and split screen). */
internal fun aiWelcomeColumns(panelWidthDp: Float, fontScale: Float): Int {
    if (fontScale >= 1.5f) return 1
    val available = panelWidthDp - 2 * AI_WELCOME_SIDE_PADDING_DP
    // Keep room for the longest heading and its icon without clipping larger text.
    val minCardWidth = 148f * fontScale.coerceAtLeast(1f)
    return when {
        panelWidthDp >= 600f && available >= 3 * minCardWidth + 2 * AI_WELCOME_GAP_DP -> 3
        available >= 2 * minCardWidth + AI_WELCOME_GAP_DP -> 2
        else -> 1
    }
}
