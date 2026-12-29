package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.ProcessCampus
import com.glassous.betterhrbust.core.model.ProcessClass
import com.glassous.betterhrbust.core.model.ProcessSemester
import com.glassous.betterhrbust.core.model.StageSegment
import com.glassous.betterhrbust.core.model.StageStatus
import java.time.LocalDate

internal enum class ProcessSemesterPhase(val label: String) {
    UPCOMING("学期尚未开始"),
    ACTIVE("当前学期"),
    FINISHED("学期已结束"),
    GAP("当前日期不在公布的教学周"),
    UNKNOWN("学期日期待确认")
}

internal data class ProcessSemesterState(
    val phase: ProcessSemesterPhase,
    val week: Int? = null,
    val firstDay: LocalDate? = null,
    val lastDay: LocalDate? = null
) {
    fun stageStatus(segment: StageSegment): StageStatus = when (phase) {
        ProcessSemesterPhase.UPCOMING -> StageStatus.UPCOMING
        ProcessSemesterPhase.FINISHED -> StageStatus.PAST
        ProcessSemesterPhase.ACTIVE -> TeachingProcessCalculator.stageStatusOf(segment, week ?: 0)
        ProcessSemesterPhase.GAP, ProcessSemesterPhase.UNKNOWN -> StageStatus.UNKNOWN
    }
}

internal fun processSemesterState(semester: ProcessSemester?, date: LocalDate): ProcessSemesterState {
    val ranges = semester?.weeks.orEmpty().mapNotNull { week ->
        val start = runCatching { LocalDate.parse(week.monday) }.getOrNull() ?: return@mapNotNull null
        val end = runCatching { LocalDate.parse(week.sunday) }.getOrNull() ?: return@mapNotNull null
        if (week.week <= 0 || end.isBefore(start)) null else Triple(week.week, start, end)
    }
    if (ranges.isEmpty()) return ProcessSemesterState(ProcessSemesterPhase.UNKNOWN)
    val first = ranges.minOf { it.second }
    val last = ranges.maxOf { it.third }
    val active = ranges.singleOrNull { date >= it.second && date <= it.third }
    val phase = when {
        active != null -> ProcessSemesterPhase.ACTIVE
        date < first -> ProcessSemesterPhase.UPCOMING
        date > last -> ProcessSemesterPhase.FINISHED
        else -> ProcessSemesterPhase.GAP
    }
    return ProcessSemesterState(phase, active?.first, first, last)
}

/** Default view is active, otherwise the nearest upcoming or latest ended snapshot. */
internal fun defaultProcessSemester(semesters: List<ProcessSemester>, date: LocalDate): ProcessSemester? {
    val states = semesters.map { it to processSemesterState(it, date) }
    return states.firstOrNull { it.second.phase == ProcessSemesterPhase.ACTIVE }?.first
        ?: states.firstOrNull { it.second.phase == ProcessSemesterPhase.GAP }?.first
        ?: states.filter { it.second.phase == ProcessSemesterPhase.UPCOMING }
            .minByOrNull { it.second.firstDay!! }?.first
        ?: states.filter { it.second.phase == ProcessSemesterPhase.FINISHED }
            .maxByOrNull { it.second.lastDay!! }?.first
        ?: semesters.firstOrNull()
}

internal data class CampusProcessClass(val campus: String, val item: ProcessClass)

/**
 * Prefer the saved campus. A unique same-name row in a historical semester
 * can represent the actual class relocation; the UI names that source campus.
 * An ambiguous unscoped name never selects the first arbitrary entry.
 */
internal fun resolveProcessClass(
    campuses: List<ProcessCampus>, name: String, campus: String, allowRelocation: Boolean = false
): CampusProcessClass? {
    if (name.isBlank()) return null
    val matches = campuses.flatMap { site ->
        site.classes.filter { it.name == name }.map { CampusProcessClass(site.name, it) }
    }
    if (campus.isBlank()) return matches.singleOrNull()
    val exact = matches.filter { it.campus == campus }
    if (exact.isNotEmpty()) return exact.singleOrNull()
    return if (allowRelocation) matches.singleOrNull() else null
}

internal fun processClassCandidates(
    campuses: List<ProcessCampus>, campus: String, query: String
): List<CampusProcessClass> = campuses
    .filter { campus.isBlank() || it.name == campus }
    .flatMap { site ->
        site.classes.filter { matchesProcessClassQuery(it.name, query) }.map { CampusProcessClass(site.name, it) }
    }

/** Accept familiar exact class numbers inside the actual grouped range in the source table. */
internal fun matchesProcessClassQuery(name: String, query: String): Boolean {
    fun normalize(value: String): String = ClassNameMatcher.normalizeClassName(value)
        .replace(Regex("(?<!\\d)(?:19|20)(\\d{2})(?=\\D|$)")) { it.groupValues[1] }
    val keyword = normalize(query)
    if (keyword.isBlank()) return true
    val target = normalize(name)
    val requested = ClassNameMatcher.parseClassName(keyword)
    val exactClassNumber = requested.abbr.isNotBlank() && requested.grade.isNotBlank() && requested.numbers.size == 1
    if (!exactClassNumber) return target.contains(keyword)
    val candidate = ClassNameMatcher.parseClassName(target)
    if (requested.grade != candidate.grade || candidate.abbr.isBlank() ||
        !(requested.abbr.startsWith(candidate.abbr) || candidate.abbr.startsWith(requested.abbr))) return false
    val number = requested.numbers.single()
    if (number in candidate.numbers) return true
    val range = Regex("(\\d+)\\s*[-–—~～至]\\s*(\\d+)").find(target.substringAfter(candidate.grade)) ?: return false
    val from = range.groupValues[1].toIntOrNull() ?: return false
    val to = range.groupValues[2].toIntOrNull() ?: return false
    return number in from..to
}
