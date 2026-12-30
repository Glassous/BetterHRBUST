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

/** Transport of a decision from a separately verified cohort-specific published rule. */
internal data class AiRecommendRuleFacts(
    val policyId: String, val reference: String, val status: String,
    val qualified: Boolean?, val retakeCount: Int, val retakeLimit: Int,
    val confirmedCount: Int, val pendingCount: Int, val unknownCount: Int, val failedCount: Int
)
internal fun aiScoreFactsPayload(stats: ScoreStats, items: List<ScoreItem>, rule: AiRecommendRuleFacts? = null): AiScoreFactsPayload {
    val known = scoreFactsAvailability(items, stats, rule?.qualified)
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
        put("recommendStatus", rule?.status ?: "rule-unknown")
        put("recommendPolicy", rule?.policyId)
        put("recommendRuleReference", rule?.reference)
        put("recommendRetakeCount", (rule?.retakeCount ?: stats.recommend.retakeCount.takeIf { known.requiredRecordsKnown })?.let(::JsonPrimitive) ?: JsonNull)
        put("recommendRetakeLimit", rule?.retakeLimit?.let(::JsonPrimitive) ?: JsonNull)
        put("recommendConfirmedCount", rule?.confirmedCount?.let(::JsonPrimitive) ?: JsonNull)
        put("recommendPendingCount", rule?.pendingCount?.let(::JsonPrimitive) ?: JsonNull)
        put("recommendUnknownCount", rule?.unknownCount?.let(::JsonPrimitive) ?: JsonNull)
        put("recommendFailedCount", rule?.failedCount?.let(::JsonPrimitive) ?: JsonNull)
        put("recommendScope", if (rule == null) "未匹配对应学院细则；只报告本地必修记录" else "核对适用细则第4条两项成绩条件；不含排名和其他资格")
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
        put("availabilityNote", "null 表示缺少有效成绩或结论。待确定课程不视为已通过或挂科，当前绩点只反映已有有效成绩；未匹配学院细则时推免资格及适用上限均为 null，只报告已知必修成绩和补考重修事实。")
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
