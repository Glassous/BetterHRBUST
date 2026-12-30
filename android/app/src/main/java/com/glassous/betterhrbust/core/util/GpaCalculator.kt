package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.CreditCategory
import com.glassous.betterhrbust.core.model.CreditsProgress
import com.glassous.betterhrbust.core.model.CurriculumGroup
import com.glassous.betterhrbust.core.model.DedupedScore
import com.glassous.betterhrbust.core.model.PlanCourseDetail
import com.glassous.betterhrbust.core.model.DegreeStats
import com.glassous.betterhrbust.core.model.EarlyGradStats
import com.glassous.betterhrbust.core.model.RecommendStats
import com.glassous.betterhrbust.core.model.RecommendPolicy
import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.betterhrbust.core.model.RiskStats
import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.model.ScoreStats
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 学业统计模块（哈尔滨理工大学官方口径）
 *
 * 数据来源与算法依据：《哈尔滨理工大学学生管理规定》第二十一条
 *  - 学分绩点 = 成绩绩点 × 学分；平均学分绩点 = Σ(成绩绩点 × 学分) / Σ学分
 *  - 百分制：60 分 = 1 绩点，60 分以上每增 1 分 +0.1（即 (成绩-50)/10，100 分 = 5.0）；低于 60 分绩点为 0
 *  - 五级记分制：不及格 0 / 及格 1.5 / 中等 2.5 / 良好 3.5 / 优秀 4.5
 *
 * 相关门槛：
 *  - 学位证：必修课平均学分绩点 ≥ 1.5
 *  - 学业处理：累计挂科 > 15 学分留降级；> 25 学分退学
 *  - 推免：必修课成绩全部合格，且补考与重修课程累计不超过两门
 *
 * 基础 GPA 与风险指标统计必修课；学位绩点和培养方案学分分别使用独立课程范围。
 *
 * 各学院 / 各年度细则可能存在差异，门槛均为可配置常量，界面须标注"以学校教务处口径为准"。
 *
 * 与 Web 端 web/src/services/academic/stats.js 保持完全一致的算法，便于两端口径统一。
 */
object GpaCalculator {

    /** 学位绩点门槛（必修课平均学分绩点下限，以学校教务处口径为准） */
    const val DEGREE_GPA_THRESHOLD = 1.5

    /** 历史兼容常量：不作为学校政策或资格判定展示 */
    const val EARLY_GRAD_GPA_THRESHOLD = 4.0

    /** 累计挂科学分上限（超过 → 留降级） */
    const val RISK_DOWNGRADE_CREDITS = 15.0

    /** 累计挂科学分上限（超过 → 退学处理） */
    const val RISK_EXPEL_CREDITS = 25.0

    /** 推免：补考 + 重修课程累计门数上限 */
    const val RECOMMEND_RETAKE_LIMIT = 2

    /** 已获得学分是否只统计必修课（限选 / 任选不计） */
    const val EARNED_CREDITS_REQUIRED_ONLY = false

    /** 学分统计口径说明文案（面向用户，保持简短） */
    val EARNED_CREDITS_NOTE: String
        get() = if (EARNED_CREDITS_REQUIRED_ONLY) {
            "仅统计必修课，重修/补考合并计一次"
        } else {
            "按全部课程统计，重修/补考合并计一次"
        }

    /** 学业统计口径说明文案（全部指标仅统计必修课） */
    const val STATS_SCOPE_NOTE = "学位绩点：学业课 + E 类最高 1 门 + 剩余 A–E 类最高 1 门；风险按必修课统计；推免按适用学院细则核对"

    /**
     * 是否参与学业统计的课程。
     * 基础 GPA 与风险指标只统计必修课。
     */
    fun isCountedCourse(property: String?): Boolean = isRequired(property)

    /** 五级记分制 → 成绩绩点（官方折算） */
    private val LEVEL_GPA = mapOf(
        "优秀" to 4.5, "优" to 4.5,
        "良好" to 3.5, "良" to 3.5,
        "中等" to 2.5, "中" to 2.5,
        "及格" to 1.5, "合格" to 1.5, "及格线" to 1.5,
        "不及格" to 0.0, "不合格" to 0.0, "不通过" to 0.0
    )

    /** 五级记分制 → 折算百分制（仅用于加权平均分估算） */
    private val LEVEL_SCORE = mapOf(
        "优秀" to 95.0, "优" to 95.0,
        "良好" to 85.0, "良" to 85.0,
        "中等" to 75.0, "中" to 75.0,
        "及格" to 65.0, "合格" to 65.0, "及格线" to 65.0,
        "不及格" to 0.0, "不合格" to 0.0, "不通过" to 0.0
    )

    /** 补考 / 重修 关键字（用于推免资格自检的补考重修门数统计） */
    private val RETAKE_KEYWORDS = listOf("补考", "重修", "重考", "清考")

    /** 成绩折算结果 */
    data class ScoreValue(
        val numeric: Double?,
        val gradePoint: Double,
        val estimated: Double?
    )

    private val percentageScore = Regex("[0-9]+(?:\\.[0-9]+)?")

    private fun round1(value: Double): Double = (value * 10.0).roundToInt() / 10.0

    private fun round2(value: Double): Double = (value * 100.0).roundToInt() / 100.0

    /**
     * 将成绩文本归一化为百分制数值与官方成绩绩点
     */
    fun parseScoreValue(raw: String?): ScoreValue {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return ScoreValue(null, 0.0, null)

        val num = text.takeIf { percentageScore.matches(it) }?.toDoubleOrNull()
        if (num != null && num in 0.0..100.0) {
            // 官方五分制：60 分 = 1 绩点，每增 1 分 +0.1，上限 5.0；低于 60 分为 0
            val gp = if (num >= 60.0) min(5.0, (num - 50.0) / 10.0) else 0.0
            return ScoreValue(num, gp, num)
        }

        val key = text.replace("\\s".toRegex(), "")
        if (LEVEL_GPA.containsKey(key)) {
            return ScoreValue(null, LEVEL_GPA[key] ?: 0.0, LEVEL_SCORE[key])
        }
        return ScoreValue(null, 0.0, null)
    }

    /** 单门课程成绩绩点（0 ~ 5.0） */
    fun gradePoint(raw: String?): Double = parseScoreValue(raw).gradePoint

    /** 选课属性归一化：required / limited / elective / other */
    fun resolveProperty(property: String?): String {
        val p = property?.trim().orEmpty()
        if (p.isEmpty()) return "other"
        return when {
            p.contains("必修") -> "required"
            p.contains("任选") || p.contains("公选") || p.contains("通识") -> "elective"
            p.contains("限选") || p.contains("选") -> "limited"
            else -> "other"
        }
    }

    /** 是否必修课 */
    fun isRequired(property: String?): Boolean = resolveProperty(property) == "required"

    /** 是否任选课 */
    fun isElective(property: String?): Boolean = resolveProperty(property) == "elective"

    /** 是否学位课（必修 + 限选） */
    fun isDegreeCourse(property: String?): Boolean {
        val p = resolveProperty(property)
        return p == "required" || p == "limited"
    }

    private fun courseKey(item: ScoreItem): String =
        item.courseId.trim().ifEmpty { item.courseName }

    private fun isRetakeRecord(item: ScoreItem): Boolean {
        val text = "${item.examType}${item.remark}"
        return RETAKE_KEYWORDS.any { text.contains(it) }
    }

    /**
     * 成绩记录合并去重：同一门课（courseId，空则回退 courseName）只保留一条
     * 规则：优先保留"通过且折算分最高"的记录；若该课从未通过，则保留折算分最高的一条用于挂科统计
     */
    fun dedupeScores(scores: List<ScoreItem>): List<DedupedScore> {
        val order = mutableListOf<String>()
        val groups = LinkedHashMap<String, MutableList<ScoreItem>>()

        scores.forEach { item ->
            val key = courseKey(item)
            if (key.isEmpty()) return@forEach
            if (!groups.containsKey(key)) {
                groups[key] = mutableListOf()
                order.add(key)
            }
            groups[key]?.add(item)
        }

        return order.map { key ->
            val items = groups[key].orEmpty().distinct()
            val best = items.sortedWith(
                compareBy<ScoreItem> { it.pending }
                    .thenByDescending { it.passed }
                    .thenByDescending { parseScoreValue(it.score).estimated ?: Double.NEGATIVE_INFINITY }
            ).first()
            val retake = items.any { isRetakeRecord(it) } || items.map { it.year to it.term }.distinct().size > 1
            DedupedScore(
                item = best,
                recordCount = items.size,
                isRetake = retake,
                gradePoint = parseScoreValue(best.score).gradePoint
            )
        }
    }

    /** A confirmed score including real zero; pending/unknown never enters GPA. */
    fun hasGradedScore(item: ScoreItem): Boolean = !item.pending && parseScoreValue(item.score).estimated != null
    fun hasGradedCredit(item: ScoreItem): Boolean = item.credit.isFinite() && item.credit > 0 && hasGradedScore(item)

    fun isLowScore(score: String?): Boolean = parseScoreValue(score).estimated?.let { it < 70 } ?: false

    /**
     * 同一公历年份内学期先后：春 → 夏 → 秋；未知学期值排在该年份最后。
     * 兼容教务下拉框序号（1 = 春，2 = 秋）。
     */
    private val TERM_RANK = mapOf(
        "春" to 0, "春季" to 0, "1" to 0,
        "夏" to 1, "夏季" to 1,
        "秋" to 2, "秋季" to 2, "2" to 2
    )

    /**
     * 学期时间轴排序键（学期筛选等需要按时间先后排列的场景使用）
     *
     * 教务成绩单的「学年」列是该学期所在的公历年份：如 2023 秋 → 2024 春 → 2024 秋
     * 是连续三个学期（2023 级大一上的下一学期记为 2024 春），
     * 因此同一「学年」值内必须先春后秋，跨学年按年份升序。
     * 与 Web 端 web/src/services/academic/stats.js 的 semesterSortKey 口径一致。
     */
    fun semesterSortKey(year: String?, term: String?): Int {
        val yearNum = Regex("\\d{4}").find(year.orEmpty())?.value?.toIntOrNull() ?: 0
        val key = term.orEmpty().trim().replace(Regex("\\s"), "")
        return yearNum * 10 + (TERM_RANK[key] ?: 3)
    }

    /** 学期显示标签，与 Web 端保持一致：如 "2024 春" */
    fun semesterLabel(year: String?, term: String?): String =
        listOfNotNull(year, term)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")

    private fun electiveCategory(item: ScoreItem): Char? {
        if (isRequired(item.property) || item.courseGroup.contains("专业")) return null
        val text = "${item.courseGroup} ${item.property} ${if (isElective(item.property)) item.courseName else ""}".uppercase()
        return Regex("([ABCDE])\\s*类|[（(]([ABCDE])[）)]").find(text)
            ?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.first()
    }

    fun degreeCourses(scores: List<ScoreItem>): List<ScoreItem> =
        selectDegreeCourses(dedupeScores(scores))

    private fun selectDegreeCourses(deduped: List<DedupedScore>): List<ScoreItem> {
        val courses = deduped.mapNotNull { it.item.takeIf { item -> item.credit > 0 } }
        val electives = courses.filter { electiveCategory(it) != null }
        val ranking = compareByDescending<ScoreItem> { if (hasGradedScore(it)) parseScoreValue(it.score).estimated ?: Double.NEGATIVE_INFINITY else Double.NEGATIVE_INFINITY }
            .thenBy { it.courseId }
        val academic = courses.filter { electiveCategory(it) == null && (isDegreeCourse(it.property) || it.courseGroup.contains("专业")) }
        val firstE = electives.filter { electiveCategory(it) == 'E' }.sortedWith(ranking).firstOrNull()
        val second = if (firstE != null) electives.filter { it !== firstE }.sortedWith(ranking).firstOrNull() else null
        return academic + listOfNotNull(firstE, second)

    }

    private data class WeightedResult(
        val creditSum: Double,
        val gpa: Double,
        val weightedAvg: Double,
        val excCount: Int,
        val gradedCount: Int
    )

    private fun calcWeighted(courses: List<ScoreItem>): WeightedResult {
        var creditSum = 0.0
        var scoreWeight = 0.0
        var gpaWeight = 0.0
        var excCount = 0
        var gradedCount = 0

        courses.forEach { item ->
            val cr = item.credit
            if (!hasGradedCredit(item)) return@forEach
            val value = parseScoreValue(item.score)
            val estimated = value.estimated ?: return@forEach
            gradedCount += 1

            creditSum += cr
            scoreWeight += estimated * cr
            gpaWeight += value.gradePoint * cr
            val numeric = value.numeric
            if ((numeric != null && numeric >= 90.0) || (numeric == null && value.gradePoint >= 4.5)) {
                excCount += 1
            }
        }

        return WeightedResult(
            creditSum = creditSum,
            gpa = if (creditSum > 0) round2(gpaWeight / creditSum) else 0.0,
            weightedAvg = if (creditSum > 0) round1(scoreWeight / creditSum) else 0.0,
            excCount = excCount,
            gradedCount = gradedCount
        )
    }

    /**
     * 学业统计总入口（五分制 GPA + 必修课学分 + 四项特色算法）
     */
    fun buildStats(scores: List<ScoreItem>, profile: PersonalInfo? = null): ScoreStats =
        buildStatsFromDeduped(dedupeScores(scores), scores.size, profile, scores)

    internal fun buildStatsFromDeduped(deduped: List<DedupedScore>, rawCount: Int, profile: PersonalInfo? = null, rawScores: List<ScoreItem> = deduped.map { it.item }): ScoreStats {
        // 统计口径：仅统计必修课（限选 / 任选均不参与任何计算）
        val requiredRecords = deduped.filter { isRequired(it.item.property) && it.item.credit > 0 }
        val requiredCourses = requiredRecords.map { it.item }

        val totalCredits = round1(requiredCourses.sumOf { it.credit })
        // pending（未出分/缓考等无结论行）不计入已获学分（保守口径：未确认通过 ≠ 已通过）
        val earnedCredits = round1(requiredCourses.filter { it.passed && !it.pending }.sumOf { it.credit })

        // 挂科同样只统计有明确结论的行：pending 不算挂科
        val failedCourses = requiredCourses.filter { !it.passed && !it.pending }
        val failedCredits = round1(failedCourses.sumOf { it.credit })

        // 必修课加权：GPA / 加权平均分 / 优秀率
        val overall = calcWeighted(requiredCourses)

        val selectedDegreeCourses = selectDegreeCourses(deduped)
        val degreeWeight = calcWeighted(selectedDegreeCourses)
        val degreeAllPassed = selectedDegreeCourses.isNotEmpty() && selectedDegreeCourses.all { it.passed }
        val degreeGraded = selectedDegreeCourses.filter(::hasGradedCredit)
        val degreeCredits = degreeGraded.sumOf { it.credit }
        val degreeRawGpa = if (degreeCredits > 0) degreeGraded.sumOf { it.credit.coerceAtLeast(0.0) * gradePoint(it.score) } / degreeCredits else 0.0
        val degreeQualified = degreeCredits > 0 && degreeRawGpa >= DEGREE_GPA_THRESHOLD

        // ---- 特色算法 ③ 学业风险预警 ----
        val riskLevel = when {
            failedCredits > RISK_EXPEL_CREDITS -> "expel"
            failedCredits > RISK_DOWNGRADE_CREDITS -> "downgrade"
            else -> "none"
        }
        val riskLabel = when (riskLevel) {
            "expel" -> "退学风险"
            "downgrade" -> "留降级风险"
            else -> "正常"
        }
        val riskDescription = when (riskLevel) {
            "expel" -> "累计挂科 $failedCredits 学分，已超过 ${RISK_EXPEL_CREDITS.toInt()} 学分退学警戒线"
            "downgrade" -> "累计挂科 $failedCredits 学分，已超过 ${RISK_DOWNGRADE_CREDITS.toInt()} 学分留降级警戒线"
            else -> "累计挂科 $failedCredits 学分，未触及 ${RISK_DOWNGRADE_CREDITS.toInt()} 学分留降级警戒线"
        }

        // ---- 特色算法 ④ 提前毕业 ----
        val earlyQualified = overall.creditSum > 0 && overall.gpa >= EARLY_GRAD_GPA_THRESHOLD

        return ScoreStats(
            gpa = overall.gpa,
            gpaAvailable = overall.creditSum > 0,
            gradedCourseCount = overall.gradedCount,
            gradedCredits = round1(overall.creditSum),
            weightedAvg = overall.weightedAvg,
            totalCredits = totalCredits,
            earnedCredits = earnedCredits,
            failedCount = failedCourses.size,
            excellentRate = if (overall.gradedCount > 0) {
                (overall.excCount * 100.0 / overall.gradedCount).roundToInt().toDouble()
            } else {
                0.0
            },
            failedCredits = failedCredits,
            courseCount = requiredCourses.size,
            rawCourseCount = rawCount,
            dedupedCount = deduped.size,
            retakeCount = deduped.count { it.isRetake && it.item.credit > 0 },
            degree = DegreeStats(
                gpa = degreeWeight.gpa,
                gpaAvailable = degreeWeight.creditSum > 0,
                courseCount = selectedDegreeCourses.size,
                requiredCredits = round1(selectedDegreeCourses.sumOf { it.credit }),
                earnedCredits = round1(selectedDegreeCourses.filter { it.passed && !it.pending }.sumOf { it.credit }),
                allPassed = degreeAllPassed,
                threshold = DEGREE_GPA_THRESHOLD,
                qualified = degreeQualified
            ),
            recommend = RecommendAcademicStatus.build(rawScores, profile),
            risk = RiskStats(
                failedCredits = failedCredits,
                downgradeLine = RISK_DOWNGRADE_CREDITS,
                expelLine = RISK_EXPEL_CREDITS,
                level = riskLevel,
                label = riskLabel,
                description = riskDescription
            ),
            earlyGraduation = EarlyGradStats(
                gpa = overall.gpa,
                threshold = EARLY_GRAD_GPA_THRESHOLD,
                qualified = earlyQualified
            )
        )
    }

    fun isProfessionalElectiveGroup(group: CurriculumGroup): Boolean =
        Regex("专业(?:方向)?(?:选修|限选)").containsMatchIn(group.name)

    fun planGroupRequiredCredits(group: CurriculumGroup): Double = group.requiredCredits

    fun planGroupRequiredCourses(group: CurriculumGroup): Int =
        if (isProfessionalElectiveGroup(group)) 4 else group.requiredCourses

    /** Known course identifiers take precedence over a coinciding course name. */
    fun courseMatchesPlan(score: ScoreItem, course: PlanCourseDetail): Boolean {
        val scoreCode = score.courseId.trim()
        val planCode = course.code.trim()
        if (scoreCode.isNotEmpty() && planCode.isNotEmpty()) return scoreCode == planCode
        return score.courseName.isNotBlank() && score.courseName.trim() == course.name.trim()
    }

    private fun groupKey(group: CurriculumGroup): String = group.id.ifBlank { group.name }

    internal fun choosePlanGroup(score: ScoreItem, groups: List<CurriculumGroup>): CurriculumGroup? {
        val code = score.courseId.trim()
        val namedGroup = score.courseGroup.trim()
        val exactCode = if (code.isBlank()) emptyList() else groups.filter { g ->
            g.courses.any { it.code.trim() == code }
        }
        val nameFallback = groups.filter { g -> g.courses.any { courseMatchesPlan(score, it) } }
        val candidates = exactCode.ifEmpty { nameFallback }
        if (candidates.isNotEmpty()) {
            return candidates.singleOrNull()
                ?: candidates.singleOrNull { namedGroup.isNotBlank() && it.name.trim() == namedGroup }
        }
        // Course group text is supplied by the actual score record. Keep the
        // legacy alias fallback only when it identifies one unique group.
        if (namedGroup.isEmpty()) return null
        groups.singleOrNull { it.name.trim() == namedGroup }?.let { return it }
        return groups.filter { g ->
            val name = g.name.trim()
            name.isNotEmpty() && (name.contains(namedGroup) || namedGroup.contains(name) ||
                (name.length >= 3 && namedGroup.length >= 3 && name.take(3) == namedGroup.take(3)))
        }.singleOrNull()
    }

    /**
     * 计算培养方案课组学分完成度（概览页与培养方案页共用，保证两侧口径一致）
     */
    fun computeCreditsProgress(
        scores: List<ScoreItem>,
        groups: List<CurriculumGroup>,
        requiredOnly: Boolean = EARNED_CREDITS_REQUIRED_ONLY,
        planTotalCredits: Double? = null
    ): CreditsProgress {
        // A pending or deferred attempt is not an earned credit and must
        // not displace an older completed, passing attempt.
        val eligible = dedupeScores(scores.filterNot { it.pending })
            .map { it.item }
            .filter { it.passed && (!requiredOnly || isRequired(it.property)) }

        val matched = mutableSetOf<String>()
        val categories = mutableListOf<CreditCategory>()

        if (groups.isNotEmpty()) {
            val uniqueGroups = groups.distinctBy(::groupKey)
            val earnedByGroup = mutableMapOf<String, Double>()
            eligible.forEach { score ->
                val target = choosePlanGroup(score, uniqueGroups) ?: return@forEach
                val key = groupKey(target)
                earnedByGroup[key] = earnedByGroup.getOrDefault(key, 0.0) + score.credit
                matched.add(courseKey(score))
            }
            uniqueGroups.forEach { group ->
                val key = groupKey(group)
                categories.add(
                    CreditCategory(
                        name = group.name,
                        property = group.property,
                        required = round1(planGroupRequiredCredits(group)),
                        earned = round1(earnedByGroup.getOrDefault(key, 0.0)),
                        groupKey = key
                    )
                )
            }
        } else {
            // 降级：无培养方案数据时，按成绩单中的课组归集（全部标记为已归属，避免重复计入"方案外课程"）
            val groupMap = LinkedHashMap<String, Double>()
            eligible.forEach { s ->
                val grp = s.courseGroup.ifEmpty { "其它" }
                groupMap[grp] = (groupMap[grp] ?: 0.0) + s.credit
                matched.add(courseKey(s))
            }
            groupMap.forEach { (grpName, cr) ->
                categories.add(
                    CreditCategory(
                        name = grpName,
                        property = "必修",
                        required = 0.0,
                        earned = round1(cr)
                    )
                )
            }
        }

        // 汇总未归属到方案课组的学分（方案外课程）
        var leftover = 0.0
        eligible.forEach { s ->
            val key = courseKey(s)
            if (!matched.contains(key)) leftover += s.credit
        }
        if (leftover > 0) {
            categories.add(
                CreditCategory(
                    name = if (groups.isNotEmpty()) "未归入培养方案课组" else "其它课程",
                    property = "任选",
                    required = 0.0,
                    earned = round1(leftover)
                )
            )
        }

        val earnedTotal = round1(categories.sumOf { it.earned })
        val requiredTotalRaw = round1(categories.sumOf { it.required })
        val summary = groups.firstOrNull { it.name.trim() in listOf("总计", "合计", "全部课程", "毕业要求", "培养方案总计") }
        val requiredTotal = planTotalCredits?.takeIf { it > 0 } ?: summary?.requiredCredits?.takeIf { it > 0 } ?: requiredTotalRaw

        return CreditsProgress(
            categories = categories,
            earnedTotal = earnedTotal,
            requiredTotal = requiredTotal,
            completionPercent = if (requiredTotal > 0) {
                min(100, ((earnedTotal / requiredTotal) * 100).roundToInt())
            } else 0,
            requiredOnly = requiredOnly
        )
    }
}


/** 计算机学院2024级起细则的成绩条件，完整使用原始成绩尝试记录。 */
object RecommendAcademicStatus {
    fun policyFor(profile: PersonalInfo?): RecommendPolicy? {
        profile ?: return null
        val grade = Regex("^(\\d{4})\\s*级?$").matchEntire(profile.grade.trim())?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val type = profile.studentType.trim()
        if (profile.college.trim() != "计算机科学与技术学院" || grade < 2024 || !type.contains("本科") || type.contains("非本科") || type.contains("研究生")) return null
        return RecommendPolicy("hrbust-cs-2024", "计算机学院 · 2024级起", "2026-10-26", "https://cs.hrbust.edu.cn/2026/1026/c3708a109329/pagem.htm")
    }
    private fun key(item: ScoreItem): String = item.courseId.trim().ifEmpty { item.courseName }
    private fun type(item: ScoreItem): String = when {
        item.property.contains("必修") -> "required"
        item.property.contains("限选") -> "limited"
        item.property.contains("任选") || item.property.contains("公选") -> "elective"
        else -> "unknown"
    }
    fun build(raw: List<ScoreItem>, profile: PersonalInfo?): RecommendStats {
        val policy = policyFor(profile)
        val released = raw.filterNot { it.pending }.groupBy(::key)
        val deduped = GpaCalculator.dedupeScores(raw).map { entry ->
            val known = released[key(entry.item)].orEmpty()
            if (entry.item.pending && known.isNotEmpty()) entry.copy(item = GpaCalculator.dedupeScores(known).first().item) else entry
        }
        val checked = deduped.filter { if (policy != null) type(it.item) in listOf("required", "limited") else GpaCalculator.isRequired(it.item.property) && it.item.credit > 0 }
        val allRelevant = if (policy != null) deduped else checked
        val pending = allRelevant.count { it.item.pending }
        val unknown = if (policy != null) deduped.count { type(it.item) == "unknown" || it.item.courseId.isBlank() } + raw.count { key(it).isEmpty() } else 0
        val failed = checked.count { !it.item.pending && !it.item.passed }
        val confirmed = checked.count { !it.item.pending }
        val retakes = allRelevant.filter { it.isRetake }.map { key(it.item) }.toMutableSet()
        if (policy != null) raw.filter { type(it) == "elective" && !it.pending && !it.passed }.mapTo(retakes, ::key)
        retakes.remove("")
        val limit = GpaCalculator.RECOMMEND_RETAKE_LIMIT
        val within = retakes.size <= limit
        val allPassed = when { failed > 0 -> false; confirmed == 0 || checked.any { it.item.pending } || unknown > 0 -> null; else -> true }
        val qualified = when { policy == null -> null; allPassed == false || !within -> false; allPassed == true && pending == 0 && unknown == 0 -> true; else -> null }
        val status = when { policy == null -> "rule-unknown"; qualified == false -> "unmet"; qualified == true -> "met"; else -> "pending" }
        return RecommendStats(null, checked.size, allPassed, retakes.size, limit.takeIf { policy != null }, qualified, policy, status, confirmed, failed, pending, unknown)
    }
}
