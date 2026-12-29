package com.glassous.betterhrbust.feature.ai

/** The default day and period are safe only when every remaining source has them in common. */
internal fun ambiguousMoveTargetFields(
    sourceDays: List<Int>,
    sourcePeriods: List<Int>,
    explicitTargetDay: Boolean,
    explicitTargetPeriod: Boolean
): List<String> = buildList {
    if (!explicitTargetDay && sourceDays.distinct().size > 1) add("目标日期或星期")
    if (!explicitTargetPeriod && sourcePeriods.distinct().size > 1) add("目标节次")
}

/** Blank requested fields mean inherit the *selected* source, never a previous candidate. */
internal fun resolveMoveField(requested: String, selectedSource: String): String =
    requested.ifBlank { selectedSource }

/** The final component of the rendered target description is its location. */
internal fun moveTargetWithLocation(targetSummary: String, location: String): String =
    targetSummary.substringBeforeLast(" · ") + " · " + location.ifBlank { "待定教室" }
