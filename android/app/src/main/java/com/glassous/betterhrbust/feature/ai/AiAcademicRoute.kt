package com.glassous.betterhrbust.feature.ai

import java.time.LocalDate
import java.time.LocalTime
import java.time.MonthDay

internal enum class AiAcademicIntent {
    NextExam, UpcomingExams, ExamCourse, ExamsOnDay, TimetableDays, NextClass,
    Assessment, ClarifyExam, ClarifyAssessment, InvalidDate
}
internal data class AiAcademicContext(
    val intent: AiAcademicIntent,
    val courseName: String? = null,
    val onDate: LocalDate? = null
)
internal data class AiAcademicRoute(
    val intent: AiAcademicIntent,
    val courseName: String? = null,
    val choices: List<String> = emptyList(),
    val dayOffsets: List<Int> = emptyList(),
    val exactDate: LocalDate? = null,
    val remainingOnly: Boolean = false,
    val monthDay: MonthDay? = null,
    val dayPart: AiDayPart? = null,
    val nextOnly: Boolean = false
)

internal enum class AiDayPart(val label: String) {
    Morning("上午"), Afternoon("下午"), Evening("晚上");
    fun contains(time: LocalTime): Boolean = when (this) {
        Morning -> time.hour < 12
        Afternoon -> time.hour in 12..17
        Evening -> time.hour >= 18
    }
}

private fun normalizedAcademicText(text: String): String =
    text.lowercase().replace(Regex("[\\p{P}\\p{Z}\\s]+"), "")

private val assessmentTerms = listOf(
    "成绩分成", "成绩构成", "成绩组成", "成绩占比", "成绩比例", "考核权重", "考核比例",
    "考核构成", "考核方式", "总评怎么算", "总评占比", "平时分占", "平时成绩占",
    "期末占", "实验占", "平时和期末", "平时分比例", "平时占", "成绩怎么算"
)
private val explicitExamTerms = listOf("考试", "考场", "开考", "几点考", "什么时候考", "哪天考", "几号考", "啥时候考", "在哪考", "哪里考")
private val examFollowupTerms = listOf("几点开", "几点开始", "什么时候开", "几点结束", "几号开", "哪天开", "什么时间", "在哪考", "哪个教室", "还有几天", "什么时候结束", "几点")
private val nextExamTerms = listOf("下个", "下一场", "下一门", "下一个", "最先", "最早", "最近一场", "最近一次", "下次")
private val upcomingTerms = listOf("近期", "最近", "接下来", "剩下", "还有", "未考", "考试安排", "考试日程", "考几门", "几门考试", "几场考试", "考试有几门", "哪些考试")
private val nonLookupTerms = listOf("复习", "怎么学", "帮我准备", "考试题", "考试范围", "取消考试", "改考试", "推迟考试", "模拟", "出题",
    "怎么写", "写代码", "作业", "学习计划", "规划", "调课", "加课", "停课", "删课", "换教室", "调整课表", "上课怎么办")
private val timetableQueryTerms = listOf(
    "课表", "有什么课", "有啥课", "上什么课", "上啥课", "有课吗", "有没有课", "几节课", "哪些课",
    "课程安排", "几点上课", "什么时候上课", "上课地点", "去哪上课", "在哪上课", "上课在哪", "上课的教室", "的课"
)
private val nextClassTerms = listOf("下一节课", "下节课", "下一堂课", "下堂课", "下一门课")
private val datedExamPhrases = listOf("考什么", "几点考", "有考", "考几门", "考几场", "考吗", "考哪门")
private val relativeDays = listOf("昨天" to -1, "今天" to 0, "今日" to 0, "今晚" to 0, "今早" to 0,
    "明天" to 1, "明日" to 1, "明早" to 1, "明晚" to 1, "后天" to 2)
private val completeDates = Regex("""(?<!\d)\d{4}[-./年]\d{1,2}[-./月]\d{1,2}(?!\d)日?""")
private val partialDate = Regex("""(?<!\d)(\d{1,2})月(\d{1,2})(?!\d)(?:日|号)?""")
private val remainingTerms = listOf("还有", "还剩", "剩下", "未考", "还没", "接下来")

private fun localDayParts(query: String): List<AiDayPart> = buildList {
    if (listOf("上午", "早上", "今早", "明早").any(query::contains)) add(AiDayPart.Morning)
    if (query.contains("下午")) add(AiDayPart.Afternoon)
    if (listOf("晚上", "今晚", "明晚").any(query::contains)) add(AiDayPart.Evening)
}

private data class LocalDateRequest(
    val offsets: List<Int>,
    val exactDate: LocalDate?,
    val monthDay: MonthDay?,
    val invalid: Boolean
) {
    val present get() = offsets.isNotEmpty() || exactDate != null || monthDay != null || invalid
}

private fun localDateRequest(raw: String, query: String): LocalDateRequest {
    val full = completeDates.find(raw)?.value
    val absolute = full?.let(AiAssistantToolset::parseExplicitQueryDate)
    val partial = if (full == null) partialDate.find(raw) else null
    val monthDay = partial?.let {
        runCatching { MonthDay.of(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }.getOrNull()
    }
    val offsets = relativeDays.filter { query.contains(it.first) }.map { it.second }.distinct().sorted()
    return LocalDateRequest(offsets, absolute, monthDay, (full != null && absolute == null) || (partial != null && monthDay == null))
}

private fun timetableQuestion(query: String) =
    timetableQueryTerms.any(query::contains) || nextClassTerms.any(query::contains)

private fun examQuestion(query: String, dated: Boolean) =
    explicitExamTerms.any(query::contains) ||
        (dated && datedExamPhrases.any(query::contains)) ||
        (nextExamTerms.any(query::contains) && query.contains("考"))

/** Match only a real cached course name, with distinctive contiguous fragments. Never invent a course. */
internal fun academicCourseMatches(text: String, names: List<String>): List<String> {
    val query = normalizedAcademicText(text)
    val scored = names.distinct().mapNotNull { name ->
        val normalized = normalizedAcademicText(name)
        if (normalized.isBlank()) return@mapNotNull null
        if (query.contains(normalized)) return@mapNotNull name to (normalized.length + 100)
        val minLength = if (normalized.any { it in '\u4e00'..'\u9fff' }) 3 else 4
        val size = (minOf(query.length, normalized.length) downTo minLength).firstOrNull { length ->
            normalized.windowed(length).any { token ->
                query.contains(token) && token !in setOf("课程名", "软件工程", "计算机", "程序设计", "考试时间", "成绩构成")
            }
        } ?: return@mapNotNull null
        name to size
    }
    val best = scored.maxOfOrNull { it.second } ?: return emptyList()
    return scored.filter { it.second == best }.map { it.first }
}

internal fun looksLikeLocalAcademicQuestion(text: String, context: AiAcademicContext?): Boolean {
    val query = normalizedAcademicText(text)
    if (query.isBlank() || nonLookupTerms.any(query::contains)) return false
    if (assessmentTerms.any(query::contains)) return true
    val dates = localDateRequest(text, query)
    if (listOf("中午", "凌晨", "深夜").any(query::contains) || localDayParts(query).size > 1 ||
        localDayParts(query).isNotEmpty() && !dates.present ||
        completeDates.findAll(text).count() > 1 ||
        !completeDates.containsMatchIn(text) && partialDate.findAll(text).count() > 1) return false
    val timetable = timetableQuestion(query)
    val exam = examQuestion(query, dates.present)
    // A combined question is left to the model with both read tools, not partially answered.
    if (timetable && exam) return false
    if (timetable) return dates.present || nextClassTerms.any(query::contains)
    if (dates.present && exam) return true
    if (context?.intent in setOf(AiAcademicIntent.ClarifyExam, AiAcademicIntent.ClarifyAssessment) && query.length in 2..40) return true
    val concrete = (nextExamTerms + upcomingTerms + examFollowupTerms +
        listOf("开考", "几点考", "什么时候考", "几号考", "哪天考", "考场", "考试地点", "考试时间", "考试日期", "啥时候考", "哪天考试", "什么时候", "哪天", "几号", "几点", "几门", "几场", "结束", "考完", "哪里考")).any(query::contains)
    return (exam && concrete) ||
        (context?.intent in setOf(AiAcademicIntent.NextExam, AiAcademicIntent.UpcomingExams, AiAcademicIntent.ExamCourse, AiAcademicIntent.ExamsOnDay) &&
            examFollowupTerms.any(query::contains))
}

internal fun routeAiAcademicQuestion(
    text: String,
    examCourseNames: List<String>,
    currentCourseNames: List<String>,
    previous: AiAcademicContext?,
    timetableCourseNames: List<String> = currentCourseNames
): AiAcademicRoute? {
    val query = normalizedAcademicText(text)
    if (!looksLikeLocalAcademicQuestion(text, previous)) return null
    val dateRequest = localDateRequest(text, query)
    val dayPart = localDayParts(query).singleOrNull()
    if (!assessmentTerms.any(query::contains)) {
        if (dateRequest.invalid) return AiAcademicRoute(AiAcademicIntent.InvalidDate)
        if (timetableQuestion(query)) {
            if (nextClassTerms.any(query::contains))
                return AiAcademicRoute(AiAcademicIntent.NextClass, dayOffsets = dateRequest.offsets, exactDate = dateRequest.exactDate,
                    monthDay = dateRequest.monthDay, dayPart = dayPart)
            if (dateRequest.present) {
                val names = academicCourseMatches(text, timetableCourseNames)
                if (names.size > 1) return null
                return AiAcademicRoute(AiAcademicIntent.TimetableDays, courseName = names.singleOrNull(),
                    dayOffsets = dateRequest.offsets, exactDate = dateRequest.exactDate,
                    remainingOnly = remainingTerms.any(query::contains), monthDay = dateRequest.monthDay, dayPart = dayPart)
            }
        }
        if (dateRequest.present && examQuestion(query, true)) {
            val matched = academicCourseMatches(text, examCourseNames)
            return AiAcademicRoute(AiAcademicIntent.ExamsOnDay,
                courseName = matched.singleOrNull(), choices = if (matched.size > 1) matched else emptyList(),
                dayOffsets = dateRequest.offsets, exactDate = dateRequest.exactDate,
                remainingOnly = remainingTerms.any(query::contains) || nextExamTerms.any(query::contains),
                monthDay = dateRequest.monthDay, dayPart = dayPart, nextOnly = nextExamTerms.any(query::contains))
        }
    }
    if (previous?.intent == AiAcademicIntent.ClarifyAssessment && !assessmentTerms.any(query::contains)) {
        val names = academicCourseMatches(text, currentCourseNames)
        if (names.size == 1) return AiAcademicRoute(AiAcademicIntent.Assessment, names.first())
        if (names.size > 1) return AiAcademicRoute(AiAcademicIntent.ClarifyAssessment, choices = names)
        if (!explicitExamTerms.any(query::contains)) return null
    }
    if (previous?.intent == AiAcademicIntent.ClarifyExam && !assessmentTerms.any(query::contains)) {
        val names = academicCourseMatches(text, examCourseNames)
        if (names.size == 1) return if (previous.onDate != null)
            AiAcademicRoute(AiAcademicIntent.ExamsOnDay, names.first(), exactDate = previous.onDate)
            else AiAcademicRoute(AiAcademicIntent.ExamCourse, names.first())
        if (names.size > 1) return AiAcademicRoute(AiAcademicIntent.ClarifyExam, choices = names, exactDate = previous.onDate)
        if (!explicitExamTerms.any(query::contains)) return null
    }
    if (assessmentTerms.any(query::contains)) {
        val matched = academicCourseMatches(text, currentCourseNames)
        if (matched.size == 1) return AiAcademicRoute(AiAcademicIntent.Assessment, matched.first())
        if (matched.size > 1) return AiAcademicRoute(AiAcademicIntent.ClarifyAssessment, choices = matched)
        val previousName = previous?.courseName?.takeIf { it in currentCourseNames }
        // A short bare "成绩分成" may refer to the course already named in this conversation.
        if (previousName != null && query in assessmentTerms) return AiAcademicRoute(AiAcademicIntent.Assessment, previousName)
        return AiAcademicRoute(AiAcademicIntent.ClarifyAssessment)
    }

    val matched = academicCourseMatches(text, examCourseNames)
    if (previous?.intent == AiAcademicIntent.ExamsOnDay && previous.onDate != null &&
        query in examFollowupTerms && matched.isEmpty()) {
        return AiAcademicRoute(AiAcademicIntent.ExamsOnDay, previous.courseName, exactDate = previous.onDate)
    }
    if (matched.size == 1) return AiAcademicRoute(AiAcademicIntent.ExamCourse, matched.first())
    if (matched.size > 1) return AiAcademicRoute(AiAcademicIntent.ClarifyExam, choices = matched)
    if (nextExamTerms.any(query::contains)) return AiAcademicRoute(AiAcademicIntent.NextExam)
    if (upcomingTerms.any(query::contains)) return AiAcademicRoute(AiAcademicIntent.UpcomingExams)
    val previousName = previous?.courseName?.takeIf { it in examCourseNames }
    if (previousName != null && (query in examFollowupTerms || query in explicitExamTerms)) {
        return AiAcademicRoute(AiAcademicIntent.ExamCourse, previousName)
    }
    // No explicit date: a generic exam-time question may ask for the next scheduled start.
    if (query in listOf("考试几点", "考试什么时候开始", "考试什么时候", "几点考试")) {
        return AiAcademicRoute(AiAcademicIntent.NextExam)
    }
    return AiAcademicRoute(AiAcademicIntent.ClarifyExam)
}
