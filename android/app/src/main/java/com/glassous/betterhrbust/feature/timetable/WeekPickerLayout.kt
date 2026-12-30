package com.glassous.betterhrbust.feature.timetable

internal const val WEEK_PICKER_GAP_DP = 8
private const val MAX_WEEK_COLUMNS = 5

/** The width already excludes the sheet's outer insets. */
internal fun weekPickerColumns(availableWidthDp: Float, fontScale: Float): Int {
    val minCell = maxOf(56f, 32f * fontScale.coerceAtLeast(1f) + 16f)
    return ((availableWidthDp + WEEK_PICKER_GAP_DP) / (minCell + WEEK_PICKER_GAP_DP))
        .toInt().coerceIn(1, MAX_WEEK_COLUMNS)
}

internal fun stackWeekPickerHeader(availableWidthDp: Float, fontScale: Float): Boolean =
    availableWidthDp < 320f || fontScale >= 1.3f

internal fun weekPickerRows(maxTeachingWeek: Int, columns: Int): List<List<Int>> =
    (1..maxTeachingWeek).chunked(columns.coerceIn(1, MAX_WEEK_COLUMNS))

internal fun showReturnToCurrentWeek(
    selectedWeek: Int, currentWeek: Int, maxTeachingWeek: Int
): Boolean = selectedWeek != currentWeek && currentWeek in 1..maxTeachingWeek
