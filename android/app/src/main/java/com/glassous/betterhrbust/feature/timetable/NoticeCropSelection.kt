package com.glassous.betterhrbust.feature.timetable

import kotlin.math.abs
import kotlin.math.roundToInt

private const val MIN_NOTICE_CROP = 0.06f
private const val CROP_EPSILON = 0.000001f

/**
 * Keep the stationary handle in place when a quick drag passes the minimum gap,
 * rather than dropping that pointer update. No quantization to percentage steps.
 */
internal fun constrainNoticeCrop(
    previous: ClosedFloatingPointRange<Float>,
    requested: ClosedFloatingPointRange<Float>
): ClosedFloatingPointRange<Float> {
    if (!requested.start.isFinite() || !requested.endInclusive.isFinite()) return previous
    val start = requested.start.coerceIn(0f, 1f)
    val end = requested.endInclusive.coerceIn(0f, 1f)
    if (end - start >= MIN_NOTICE_CROP - CROP_EPSILON) return start..end

    return if (abs(start - previous.start) >= abs(end - previous.endInclusive)) {
        val stationaryEnd = end.coerceAtLeast(MIN_NOTICE_CROP)
        (stationaryEnd - MIN_NOTICE_CROP)..stationaryEnd
    } else {
        val stationaryStart = start.coerceAtMost(1f - MIN_NOTICE_CROP)
        stationaryStart..(stationaryStart + MIN_NOTICE_CROP)
    }
}

internal fun noticeCropAtMinimum(range: ClosedFloatingPointRange<Float>): Boolean =
    range.endInclusive - range.start <= MIN_NOTICE_CROP + CROP_EPSILON

internal data class NoticeCropPixelBounds(val firstY: Int, val endYExclusive: Int) {
    val height: Int get() = endYExclusive - firstY
}

/** Keep preview and encoder on exactly the same pixel boundaries. */
internal fun noticeCropPixelBounds(
    range: ClosedFloatingPointRange<Float>,
    imageHeight: Int
): NoticeCropPixelBounds {
    require(imageHeight > 0)
    val firstY = (range.start * imageHeight).roundToInt().coerceIn(0, imageHeight - 1)
    val endY = (range.endInclusive * imageHeight).roundToInt().coerceIn(firstY + 1, imageHeight)
    return NoticeCropPixelBounds(firstY, endY)
}
