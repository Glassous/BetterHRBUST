package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.model.ScoreStats

/**
 * Source availability for both numeric consumers (AI tools) and score presentation.
 * A zero-valued empty denominator is not a released zero mark. Pending and failed are distinct.
 * This layer does not change the school's existing score weighting rules.
 */
internal data class ScoreFactsAvailability(
    val requiredRecordsKnown: Boolean,
    val requiredMarksKnown: Boolean,
    val requiredConclusionsKnown: Boolean,
    val degreeMarksKnown: Boolean,
    val degreeQualified: Boolean?,
    val recommendQualified: Boolean?,
    val riskClear: Boolean?,
    val pendingCount: Int,
    val requiredPendingCount: Int,
    val degreePendingCount: Int
)

internal fun hasConfirmedScore(item: ScoreItem): Boolean =
    !item.pending && GpaCalculator.parseScoreValue(item.score).estimated != null

/** The caller passes course-level deduplicated records, with statistics from the same source. */
internal fun scoreFactsAvailability(items: List<ScoreItem>, stats: ScoreStats?): ScoreFactsAvailability {
    val required = items.filter { GpaCalculator.isRequired(it.property) && it.credit > 0 }
    val marksKnown = required.any(::hasConfirmedScore)
    val concluded = required.any { !it.pending }
    val degree = GpaCalculator.degreeCourses(items)
    val degreeMarks = degree.any { it.credit > 0 && hasConfirmedScore(it) }
    val degreeReady = degreeMarks && degree.none { it.pending }
    val recommend = when {
        stats == null || required.isEmpty() -> null
        required.any { !it.pending && !it.passed } ||
            stats.recommend.retakeCount > stats.recommend.retakeLimit -> false
        required.any { it.pending } -> null
        else -> stats.recommend.qualified
    }
    return ScoreFactsAvailability(
        requiredRecordsKnown = stats != null && required.isNotEmpty(),
        requiredMarksKnown = stats != null && marksKnown,
        requiredConclusionsKnown = stats != null && concluded,
        degreeMarksKnown = stats != null && degreeMarks,
        degreeQualified = stats?.degree?.qualified?.takeIf { degreeReady },
        recommendQualified = recommend,
        riskClear = stats?.risk?.let { if (concluded) it.level == "none" else null },
        pendingCount = items.count { it.pending },
        requiredPendingCount = required.count { it.pending },
        degreePendingCount = degree.count { it.pending }
    )
}
