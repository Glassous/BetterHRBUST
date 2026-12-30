package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.CurriculumGroup
import com.glassous.betterhrbust.core.model.ScoreItem
import java.math.BigDecimal
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class VerifiedGroupGap(
    val state: String,
    val creditGap: Double? = null,
    val countGap: Int? = null
) {
    fun label(): String = when (state) {
        "review" -> "课组要求或课程归属待核对"
        "countPolicy" -> "教务门数与软件工程旧版的 4 门口径不同，需核对本届方案"
        "countUnknown" -> "教务只列了学分，软件工程旧版另有门数要求，需核对本届方案"
        "met" -> "已达到本组列明的要求"
        else -> "按已出成绩还差 " + listOfNotNull(
            creditGap?.takeIf { it > 0 }?.let { BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() + " 学分" },
            countGap?.takeIf { it > 0 }?.let { "$it 门" }
        ).joinToString("、")
    }
}

/** 对一份培养方案中的明确课号做核对，不从课名猜归属，也不作毕业资格判断。 */
internal object PlanGroupGaps {
    private val summaryNames = setOf("总计", "合计", "全部课程", "毕业要求", "培养方案总计")
    private val pendingWords = setOf("", "待出", "待出分", "未出", "未出分", "待公布", "未录入", "缓考", "-", "--", "—")

    fun published(score: ScoreItem) = !score.pending && score.score.trim() !in pendingWords
    fun key(group: CurriculumGroup) = group.id.trim().ifBlank { group.name.trim() }
    fun isSummary(group: CurriculumGroup) = group.name.trim() in summaryNames

    private fun cents(value: Double): Int? {
        if (!value.isFinite() || value < 0 || value > 100_000) return null
        val scaled = value * 100
        return scaled.roundToInt().takeIf { abs(scaled - it) < 1e-5 }
    }

    private fun mayUseSoftwareRule(major: String): Boolean {
        val name = major.trim().lowercase()
        return name in setOf("", "-", "--", "—", "未知", "未同步", "未登记", "080902") ||
            "软件工程" in name || "software engineering" in name
    }
    fun compare(groups: List<CurriculumGroup>, scores: List<ScoreItem>, major: String = ""): Map<String, VerifiedGroupGap> {
        if (scores.none(::published)) return emptyMap()
        val passed = scores.filter { it.passed && published(it) }
        val active = groups.filter { key(it).isNotEmpty() && !isSummary(it) }
        val ids = active.groupingBy(::key).eachCount()
        val owners = mutableMapOf<String, MutableSet<String>>()
        for (group in active) {
            for (course in group.courses) {
                val code = course.code.trim()
                if (code.isNotEmpty()) owners.getOrPut(code) { mutableSetOf() }.add(key(group))
            }
        }

        return active.associate { group ->
            val id = key(group)
            val row = if (ids[id] == 1) compareGroup(group, owners, passed, major) else null
            id to (row ?: VerifiedGroupGap("review"))
        }
    }

    private fun compareGroup(
        group: CurriculumGroup, owners: Map<String, Set<String>>, passed: List<ScoreItem>, major: String
    ): VerifiedGroupGap? {
        val target = cents(group.requiredCredits) ?: return null
        if (group.requirementsKnown == false || group.requiredCourses < 0 || (target == 0 && group.requiredCourses == 0)) return null
        if (GpaCalculator.isProfessionalElectiveGroup(group) && mayUseSoftwareRule(major) && group.requiredCourses != 4) {
            return VerifiedGroupGap(if (group.requiredCourses > 0) "countPolicy" else "countUnknown")
        }
        val listed = mutableMapOf<String, Int>()
        val earned = mutableMapOf<String, Int>()
        val names = group.courses.map { it.name.trim() }.toSet()
        for (course in group.courses) {
            val code = course.code.trim()
            val units = cents(course.credit) ?: return null
            if (code.isEmpty() || owners[code]?.size != 1 || (code in listed && listed[code] != units)) return null
            listed[code] = units
        }
        if (listed.isEmpty() || listed.size < group.requiredCourses || listed.values.sumOf { it.toLong() } < target) return null

        for (score in passed) {
            val code = score.courseId.trim()
            val planned = listed[code]
            if (planned == null) {
                val nameOnly = code.isEmpty() && score.courseName.isNotBlank() && score.courseName.trim() in names
                val offList = score.courseGroup.isNotBlank() && score.courseGroup.trim() == group.name.trim()
                if (nameOnly || offList) return null
                continue
            }
            val units = cents(score.credit) ?: return null
            if ((units == 0 && planned > 0) || (code in earned && earned[code] != units)) return null
            earned[code] = units
        }
        val creditGap = if (target > 0) (target - earned.values.sumOf { it.toLong() }).coerceAtLeast(0L) / 100.0 else null
        val countGap = if (group.requiredCourses > 0) (group.requiredCourses - earned.size).coerceAtLeast(0) else null
        val state = if ((creditGap ?: 0.0) > 0 || (countGap ?: 0) > 0) "gap" else "met"
        return VerifiedGroupGap(state, creditGap, countGap)
    }
}
