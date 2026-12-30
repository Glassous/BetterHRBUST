package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.CreditCategory
import com.glassous.betterhrbust.core.model.CreditsProgress
import com.glassous.betterhrbust.core.model.CurriculumGroup
import com.glassous.betterhrbust.core.model.CurriculumPlanResult
import com.glassous.betterhrbust.core.model.PlanCourseDetail
import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.model.ScoreResult

internal enum class PlanCourseStatus(val label: String) {
    PASSED("已通过"),
    FAILED("未通过"),
    PENDING("待出分"),
    UNRECORDED("暂无成绩"),
    UNKNOWN("成绩待同步"),
    AMBIGUOUS("待核对课号")
}

internal data class ProgramGroupPresentation(
    val group: CurriculumGroup,
    val requiredCredits: Double?,
    val requiredCourses: Int?,
    val earnedCredits: Double?,
    val courseStatuses: Map<PlanCourseDetail, PlanCourseStatus>
) {
    val fraction: Float? get() =
        if (earnedCredits != null && requiredCredits != null && requiredCredits > 0)
            (earnedCredits / requiredCredits).toFloat().coerceIn(0f, 1f)
        else null

    val creditQualified: Boolean get() = fraction == 1f
    val status: String get() = when {
        requiredCredits == null -> "要求待同步"
        requiredCredits <= 0 -> "不设最低学分"
        earnedCredits == null -> "成绩待同步"
        creditQualified -> "学分达标"
        else -> "修读中"
    }
}

internal data class ProgramPresentation(
    val earnedCredits: Double?,
    val requiredCredits: Double?,
    val completionPercent: Int?,
    val groups: List<ProgramGroupPresentation>,
    val extraCategories: List<CreditCategory>
)

internal data class CurriculumCreditSummary(
    val earnedCredits: Double?,
    val requiredCredits: Double?,
    val completionPercent: Int?
)

/** Compact callers do not need to build every course's detail status. */
internal fun curriculumCreditSummary(plan: CurriculumPlanResult?, scores: ScoreResult?): CurriculumCreditSummary {
    val groups = plan?.groups.orEmpty().distinctBy { it.id.ifBlank { it.name } }
    val progress = GpaCalculator.computeCreditsProgress(
        scores = scores?.scores.orEmpty(), groups = groups, planTotalCredits = plan?.totalRequiredCredits
    )
    return summarize(plan, scores, groups, progress)
}

private fun summarize(
    plan: CurriculumPlanResult?,
    scores: ScoreResult?,
    groups: List<CurriculumGroup>,
    progress: CreditsProgress
): CurriculumCreditSummary {
    val knownRequirement = plan?.totalRequiredCredits?.takeIf { it > 0 }
        ?: progress.requiredTotal.takeIf {
            it > 0 && plan != null && groups.isNotEmpty() &&
                (groups.all { group -> group.requirementsKnown ?: (group.requiredCredits > 0 || group.requiredCourses > 0) } ||
                    groups.any { group -> group.name.trim() in listOf("总计", "合计", "全部课程", "毕业要求", "培养方案总计") &&
                        group.requiredCredits > 0 && group.requirementsKnown != false })
        }
    return CurriculumCreditSummary(
        earnedCredits = scores?.let { progress.earnedTotal },
        requiredCredits = knownRequirement,
        completionPercent = if (scores != null && knownRequirement != null) progress.completionPercent else null
    )
}

internal fun programPresentation(plan: CurriculumPlanResult?, scores: ScoreResult?): ProgramPresentation {
    val groups = plan?.groups.orEmpty().distinctBy { it.id.ifBlank { it.name } }
    val progress = GpaCalculator.computeCreditsProgress(
        scores = scores?.scores.orEmpty(), groups = groups, planTotalCredits = plan?.totalRequiredCredits
    )
    val earnedByGroup = progress.categories.mapNotNull { category ->
        category.groupKey?.let { it to category }
    }.toMap()
    val summary = summarize(plan, scores, groups, progress)
    return ProgramPresentation(
        earnedCredits = summary.earnedCredits,
        requiredCredits = summary.requiredCredits,
        completionPercent = summary.completionPercent,
        groups = groups.map { group ->
            val key = group.id.ifBlank { group.name }
            val requirementKnown = group.requirementsKnown
                ?: (group.requiredCredits > 0 || group.requiredCourses > 0)
            ProgramGroupPresentation(
                group = group,
                requiredCredits = group.requiredCredits.takeIf { requirementKnown },
                requiredCourses = GpaCalculator.planGroupRequiredCourses(group).takeIf { requirementKnown },
                earnedCredits = earnedByGroup[key]?.earned?.takeIf { scores != null },
                courseStatuses = group.courses.associateWith { course ->
                    if (scores == null) PlanCourseStatus.UNKNOWN else planCourseStatus(group, course, scores.scores, groups)
                }
            )
        },
        extraCategories = if (scores != null) progress.categories.filter { it.groupKey == null } else emptyList()
    )
}

/** Match the actual course identifier; when it is missing, a name must be unambiguous. */
internal fun planCourseStatus(
    group: CurriculumGroup,
    course: PlanCourseDetail,
    scores: List<ScoreItem>,
    groups: List<CurriculumGroup>
): PlanCourseStatus {
    val code = course.code.trim()
    val name = course.name.trim()
    val exact = if (code.isBlank()) emptyList() else scores.filter { it.courseId.trim() == code }
    val matching = if (exact.isNotEmpty()) exact else {
        val byName = scores.filter { GpaCalculator.courseMatchesPlan(it, course) }
        if (byName.isEmpty()) return PlanCourseStatus.UNRECORDED
        val withinGroup = byName.filter {
            GpaCalculator.choosePlanGroup(it, groups)?.let { chosen ->
                chosen.id.ifBlank { chosen.name } == group.id.ifBlank { group.name }
            } == true
        }
        if (withinGroup.isEmpty()) return PlanCourseStatus.AMBIGUOUS
        val planCodes = group.courses.filter { it.name.trim() == name }.map { it.code.trim() }.distinct()
        val scoreCodes = withinGroup.map { it.courseId.trim() }.filter { it.isNotEmpty() }.distinct()
        if (planCodes.size > 1 || scoreCodes.size > 1) return PlanCourseStatus.AMBIGUOUS
        withinGroup

    }
    return when {
        matching.any { it.passed && !it.pending } -> PlanCourseStatus.PASSED
        matching.any { it.pending } -> PlanCourseStatus.PENDING
        else -> PlanCourseStatus.FAILED
    }
}
