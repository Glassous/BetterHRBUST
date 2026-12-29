package com.glassous.betterhrbust.feature.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

internal fun AiAcademicRoute.requestedDates(today: LocalDate): List<LocalDate> =
    (dayOffsets.map { today.plusDays(it.toLong()) } + listOfNotNull(exactDate)).distinct().sorted()

internal fun queryDayLabel(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "今天（$date）"
    today.plusDays(1) -> "明天（$date）"
    today.plusDays(2) -> "后天（$date）"
    today.minusDays(1) -> "昨天（$date）"
    else -> date.toString()
}

internal fun JsonObject.scheduleText(name: String): String = get(name)?.jsonPrimitive?.contentOrNull.orEmpty()
internal fun JsonObject.scheduleNumber(name: String): Int? = get(name)?.jsonPrimitive?.intOrNull
internal fun JsonObject.scheduleRows(name: String): List<JsonObject> = get(name)?.jsonArray?.map { it.jsonObject }.orEmpty()
private fun JsonObject.scheduleBool(name: String): Boolean = get(name)?.jsonPrimitive?.booleanOrNull == true
private fun JsonObject.startTime(): LocalTime? = runCatching { LocalTime.parse(scheduleText("startTime")) }.getOrNull()
private fun JsonObject.endTime(): LocalTime? = runCatching { LocalTime.parse(scheduleText("endTime")) }.getOrNull()
private fun JsonObject.courseDate(): LocalDate? = runCatching { LocalDate.parse(scheduleText("date")) }.getOrNull()

private fun courseLine(row: JsonObject, viewingDate: LocalDate, now: LocalDateTime): String {
    val start = row.startTime()
    val end = row.endTime()
    val time = if (start != null && end != null) "$start–$end"
        else if (start != null) "$start 开始" else "时间待定"
    val room = row.scheduleText("location").takeIf { it.isNotBlank() }?.let { "，$it" }.orEmpty()
    val adjustment = when {
        row.scheduleBool("isRescheduled") -> "（已调课）"
        row.scheduleBool("isCustomCourse") -> "（自定义）"
        else -> ""
    }
    val status = if (viewingDate == now.toLocalDate() && start != null && end != null) {
        if (now.toLocalTime() >= end) "（已结束）"
        else if (now.toLocalTime() >= start) "（正在上课）" else ""
    } else ""
    return "$time " + row.scheduleText("courseName") + room + adjustment + status
}

internal fun answerLocalTimetable(
    route: AiAcademicRoute,
    snapshot: AcademicAssistantSnapshot
): AiAcademicLocalAnswer {
    val now = snapshot.campusNow
    val today = now.toLocalDate()
    val context = AiAcademicContext(route.intent, route.courseName)
    if (snapshot.timetable == null) return AiAcademicLocalAnswer(
        "本地尚无课表缓存，请先在课表页下拉同步。", context, "query_timetable")

    fun queryDate(date: LocalDate): ToolExecutionResult =
        AiAssistantToolset.invoke("query_timetable", buildJsonObject {
            put("date", date.toString())
            route.courseName?.let { put("course_keyword", it) }
        }, snapshot)

    if (route.intent == AiAcademicIntent.TimetableDays) {
        val dates = route.requestedDates(today)
        val results = dates.map { date ->
            val label = queryDayLabel(date, today) + route.dayPart?.label.orEmpty()
            val result = queryDate(date)
            val json = Json.parseToJsonElement(result.jsonOutput).jsonObject
            if (result.isError) return@map "$label：" + json.scheduleText("error") + "。"
            val matching = json.scheduleRows("courses").filter {
                (route.courseName == null || it.scheduleText("courseName") == route.courseName) &&
                    (!route.remainingOnly || date != today || it.endTime()?.let { end -> end > now.toLocalTime() } != false)
            }
            val unknownPart = if (route.dayPart != null) matching.count { it.startTime() == null } else 0
            val rows = matching.filter { route.dayPart == null || it.startTime()?.let(route.dayPart::contains) == true }
                .sortedWith(compareBy<JsonObject> { it.startTime() ?: LocalTime.MAX }.thenBy { it.scheduleText("courseName") })
            val what = if (route.remainingOnly && date == today) "尚未结束的课程" else "课程"
            val unknownNote = if (unknownPart > 0) " 另有 $unknownPart 节课程开始时间待定，无法确定时段。" else ""
            if (rows.isEmpty()) return@map "$label 本地没有记录" + (route.courseName ?: what) + "。" + unknownNote
            "$label " + rows.size + " 节" + what + "：\n" +
                rows.take(12).joinToString("\n") { "- " + courseLine(it, date, now) } +
                (if (rows.size > 12) "\n其余课程可在课表页查看。" else "") + unknownNote
        }
        return AiAcademicLocalAnswer(results.joinToString("\n\n"),
            context.copy(onDate = dates.singleOrNull()), "query_timetable")
    }

    val requestedDates = route.requestedDates(today)
    val anchor = snapshot.semesterScope?.startDate ?: snapshot.firstMonday
        ?: return AiAcademicLocalAnswer("本地尚未确定当前学期起始日期，请同步或校准教学周。", context, "query_timetable")
    val teachingEnd = snapshot.semesterScope?.teachingEndDate
        ?: anchor.plusWeeks(snapshot.maxTeachingWeeks.toLong()).minusDays(1)
    val searchStart = if (today.isBefore(anchor)) anchor else today
    if (requestedDates.isEmpty() && searchStart.isAfter(teachingEnd)) {
        return AiAcademicLocalAnswer("当前缓存学期的教学周已经结束，没有可确定的后续课程。", context, "query_timetable")
    }

    // For an unrestricted next-class query inspect one actual effective week at a time;
    // a semester has at most 26 weeks. Never reuse the old last-synced weekday.
    val firstWeek = AiAssistantToolset.dateToWeekDay(searchStart, snapshot)?.first
    val batches = if (requestedDates.isNotEmpty()) requestedDates.asSequence().map(::queryDate)
        else if (firstWeek != null) (firstWeek..snapshot.maxTeachingWeeks).asSequence().map { week ->
            AiAssistantToolset.invoke("query_timetable", buildJsonObject { put("week", week) }, snapshot)
        } else emptySequence()
    var unknown = false
    val errors = mutableListOf<String>()
    for (result in batches) {
        val json = Json.parseToJsonElement(result.jsonOutput).jsonObject
        if (result.isError) {
            errors += json.scheduleText("error")
            continue
        }
        val candidates = json.scheduleRows("courses").mapNotNull { row ->
            val date = row.courseDate() ?: return@mapNotNull null
            if (date < today || (requestedDates.isNotEmpty() && date !in requestedDates)) return@mapNotNull null
            val start = row.startTime()
            if (start == null) {
                unknown = true
                return@mapNotNull null
            }
            if (route.dayPart != null && !route.dayPart.contains(start)) return@mapNotNull null
            val time = date.atTime(start)
            if (time <= now) return@mapNotNull null
            time to row
        }.sortedBy { it.first }
        val first = candidates.firstOrNull()?.first ?: continue
        val simultaneous = candidates.takeWhile { it.first == first }.map { it.second }
        val dateLabel = queryDayLabel(first.toLocalDate(), today)
        val header = if (simultaneous.size == 1) "下一节课是$dateLabel " else "下一时段有多门课（$dateLabel）：\n"
        val answer = header + simultaneous.joinToString("\n") { courseLine(it, first.toLocalDate(), now) } +
            if (unknown) "\n另有开始时间待定的排课，请在课表页核对。" else ""
        return AiAcademicLocalAnswer(answer, context.copy(courseName = simultaneous.singleOrNull()?.scheduleText("courseName"),
            onDate = first.toLocalDate()), "query_timetable")
    }
    val answer = when {
        errors.isNotEmpty() -> errors.distinct().joinToString("；") + "。"
        unknown -> "当前缓存没有开始时间明确的后续课程，但还有时间待定的排课。"
        requestedDates.isNotEmpty() -> "指定日期本地没有尚未开始的课程。"
        else -> "当前缓存学期没有尚未开始的课程。"
    }
    return AiAcademicLocalAnswer(answer, context, "query_timetable")
}
