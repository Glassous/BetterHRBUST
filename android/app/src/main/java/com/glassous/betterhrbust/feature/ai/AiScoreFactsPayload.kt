package com.glassous.betterhrbust.feature.ai

import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.model.ScoreStats
import com.glassous.betterhrbust.core.util.GpaCalculator
import com.glassous.betterhrbust.core.util.ScoreFactsAvailability
import com.glassous.betterhrbust.core.util.hasConfirmedScore
import com.glassous.betterhrbust.core.util.scoreFactsAvailability
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal data class AiScoreFactsPayload(val json: JsonObject, val availability: ScoreFactsAvailability)

internal fun aiScoreFactsPayload(stats: ScoreStats, items: List<ScoreItem>): AiScoreFactsPayload {
    val known = scoreFactsAvailability(items, stats)
    val json = buildJsonObject {
        put("requiredGpa", stats.gpa.takeIf { known.requiredMarksKnown }?.let(::JsonPrimitive) ?: JsonNull)
        put("weightedAvg", stats.weightedAvg.takeIf { known.requiredMarksKnown }?.let(::JsonPrimitive) ?: JsonNull)
        put("totalRequiredCredits", stats.totalCredits.takeIf { known.requiredRecordsKnown }?.let(::JsonPrimitive) ?: JsonNull)
        put("earnedRequiredCredits", stats.earnedCredits.takeIf { known.requiredRecordsKnown }?.let(::JsonPrimitive) ?: JsonNull)
        put("failedCount", stats.failedCount.takeIf { known.requiredConclusionsKnown }?.let(::JsonPrimitive) ?: JsonNull)
        put("failedCredits", stats.failedCredits.takeIf { known.requiredConclusionsKnown }?.let(::JsonPrimitive) ?: JsonNull)
        put("excellentRatePercent", stats.excellentRate.takeIf { known.requiredMarksKnown }?.let(::JsonPrimitive) ?: JsonNull)
        put("degreeGpa", stats.degree.gpa.takeIf { known.degreeMarksKnown }?.let(::JsonPrimitive) ?: JsonNull)
        put("degreeQualified", known.degreeQualified?.let(::JsonPrimitive) ?: JsonNull)
        put("recommendQualified", known.recommendQualified?.let(::JsonPrimitive) ?: JsonNull)
        put("recommendRetakeCount", stats.recommend.retakeCount.takeIf { known.requiredRecordsKnown }?.let(::JsonPrimitive) ?: JsonNull)
        put("riskLevel", stats.risk.level.takeIf { known.requiredConclusionsKnown }?.let(::JsonPrimitive) ?: JsonNull)
        put("riskLabel", stats.risk.label.takeIf { known.requiredConclusionsKnown }?.let(::JsonPrimitive) ?: JsonNull)
        put("riskDescription", stats.risk.description.takeIf { known.requiredConclusionsKnown }?.let(::JsonPrimitive) ?: JsonNull)
        put("riskClear", known.riskClear?.let(::JsonPrimitive) ?: JsonNull)
        put("requiredMarksAvailable", known.requiredMarksKnown)
        put("requiredConclusionsAvailable", known.requiredConclusionsKnown)
        put("degreeMarksAvailable", known.degreeMarksKnown)
        put("pendingCount", known.pendingCount)
        put("requiredPendingCount", known.requiredPendingCount)
        put("degreePendingCount", known.degreePendingCount)
        put("scoreRecordCount", stats.rawCourseCount)
        put("scopeNote", GpaCalculator.STATS_SCOPE_NOTE)
        put("availabilityNote", "null 表示缺少有效成绩或结论。待确定课程不视为已通过或挂科，当前绩点只反映已有有效成绩；推免字段仅为本地自检，不代表学校最终认定。")
    }
    return AiScoreFactsPayload(json, known)
}

/** Share pending semantics between detailed scores and the previously studied courses tool. */
internal fun JsonObjectBuilder.putScoreFactFields(item: ScoreItem, gradePoint: Double? = null) {
    put("score", item.score.takeIf { it.isNotBlank() }?.let(::JsonPrimitive) ?: JsonNull)
    if (gradePoint != null) {
        put("gradePoint", gradePoint.takeIf { hasConfirmedScore(item) }?.let(::JsonPrimitive) ?: JsonNull)
    }
    put("passed", if (item.pending) JsonNull else JsonPrimitive(item.passed))
    put("pending", item.pending)
    put("status", if (item.pending) "待确定" else if (item.passed) "已通过" else "未通过")
}
