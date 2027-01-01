package com.glassous.betterhrbust.feature.scores

import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.model.ScoreStats
import com.glassous.betterhrbust.core.util.GpaCalculator
import java.util.Locale

internal enum class ScorePhase(val label: String) {
    PASSED("及格"), FAILED("未通过"), PENDING("待确定")
}

internal data class ScoreOverviewValues(
    val gpa: String,
    val average: String,
    val credits: String,
    val failed: String,
    val degreeQualified: Boolean?,
    val recommendQualified: Boolean?,
    val riskClear: Boolean?,
    val pendingCount: Int
)

/** Keeps presentation faithful to the model's explicit pending state and existing statistics. */
internal object ScorePresentation {
    const val ALL = "全部"
    val passOptions = listOf(ALL, "仅及格", "未通过", "待确定")
    val propertyOptions = listOf(ALL, "必修", "限选", "任选")

    fun key(item: ScoreItem): String = item.courseId.trim().ifEmpty { item.courseName }

    fun sortDescending(scores: List<ScoreItem>): List<ScoreItem> =
        scores.sortedWith(
            compareByDescending<ScoreItem> { GpaCalculator.semesterSortKey(it.year, it.term) }
                .thenBy { key(it) }
        )

    fun phase(item: ScoreItem): ScorePhase = when {
        item.pending -> ScorePhase.PENDING
        item.passed -> ScorePhase.PASSED
        else -> ScorePhase.FAILED
    }

    fun displayScore(item: ScoreItem): String = item.score.trim().ifEmpty { "—" }

    fun detailStatus(item: ScoreItem): String {
        val status = phase(item)
        if (status == ScorePhase.PENDING) return status.label
        val mark = item.passMark.trim()
        return if (mark.isEmpty() || mark == status.label ||
            (status == ScorePhase.FAILED && mark == "不及格")) status.label
        else "${status.label} ($mark)"
    }

    fun filter(
        scores: List<ScoreItem>, query: String, semester: String, property: String, pass: String
    ): List<ScoreItem> = scores.filter { item ->
        val q = query.trim()
        val propertyMatch = when (property) {
            ALL -> true
            "必修" -> GpaCalculator.isRequired(item.property)
            "限选" -> GpaCalculator.resolveProperty(item.property) == "limited"
            "任选" -> GpaCalculator.isElective(item.property)
            else -> false
        }
        (q.isEmpty() || item.courseName.contains(q, ignoreCase = true) ||
            item.courseId.contains(q, ignoreCase = true)) &&
            (semester == ALL || GpaCalculator.semesterLabel(item.year, item.term) == semester) &&
            propertyMatch && when (pass) {
                ALL -> true
                "仅及格" -> phase(item) == ScorePhase.PASSED
                "未通过" -> phase(item) == ScorePhase.FAILED
                "待确定" -> phase(item) == ScorePhase.PENDING
                else -> false
            }
    }

    fun stackCard(innerWidthDp: Float, fontScale: Float): Boolean =
        innerWidthDp < 260f || fontScale >= 1.3f

    fun statColumns(innerWidthDp: Float, fontScale: Float): Int {
        val safeScale = fontScale.coerceAtLeast(1f)
        return when {
            innerWidthDp >= 560f * safeScale -> 4
            innerWidthDp >= 160f * safeScale -> 2
            else -> 1
        }
    }

    private fun number(value: Double, digits: Int): String =
        String.format(Locale.ROOT, "%.${digits}f", value)

    fun credit(value: Double): String =
        if (value % 1.0 == 0.0) value.toLong().toString() else number(value, 1)

    private fun hasGrade(item: ScoreItem): Boolean =
        !item.pending && item.credit > 0 && GpaCalculator.parseScoreValue(item.score).estimated != null

    fun overview(items: List<ScoreItem>, stats: ScoreStats?): ScoreOverviewValues {
        // The existing calculator returns 0.0 for an empty denominator. That
        // is not a released 0-point GPA; a real failing mark still is.
        val required = items.filter { GpaCalculator.isRequired(it.property) && it.credit > 0 }
        val hasMarks = required.any(::hasGrade)
        val hasConcluded = required.any { !it.pending }
        val degree = GpaCalculator.degreeCourses(items)
        val degreeReady = degree.any(::hasGrade) && degree.none { it.pending }
        val recommend = when {
            stats == null || required.isEmpty() -> null
            required.any { phase(it) == ScorePhase.FAILED } ||
                (stats.recommend.retakeLimit != null && stats.recommend.retakeCount > stats.recommend.retakeLimit) -> false
            required.any { it.pending } -> null
            else -> stats.recommend.qualified
        }
        return ScoreOverviewValues(
            gpa = if (stats != null && hasMarks) number(stats.gpa, 2) else "—",
            average = if (stats != null && hasMarks) number(stats.weightedAvg, 1) else "—",
            credits = if (stats != null && required.isNotEmpty())
                "${credit(stats.earnedCredits)}/${credit(stats.totalCredits)}" else "—",
            failed = if (stats != null && hasConcluded) stats.failedCount.toString() else "—",
            degreeQualified = stats?.degree?.qualified?.takeIf { degreeReady },
            recommendQualified = recommend,
            riskClear = stats?.risk?.let { if (hasConcluded) it.level == "none" else null },
            pendingCount = items.count { it.pending }
        )
    }

    fun emptyTitle(accountPresent: Boolean, cacheLoaded: Boolean, failed: Boolean, syncing: Boolean, filtered: Boolean): String =
        when {
            !accountPresent -> "登录后同步成绩"
            !cacheLoaded && syncing -> "正在同步成绩"
            !cacheLoaded && failed -> "尚无本机成绩"
            !cacheLoaded -> "正在读取成绩"
            filtered -> "没有符合条件的课程"
            failed -> "本机暂无成绩记录"
            else -> "暂无成绩记录"
        }
}
