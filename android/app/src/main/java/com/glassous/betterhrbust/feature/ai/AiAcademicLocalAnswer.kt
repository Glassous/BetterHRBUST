package com.glassous.betterhrbust.feature.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

internal data class AiAcademicLocalAnswer(
    val text: String,
    val context: AiAcademicContext,
    val toolName: String? = null
)

private fun JsonObject.field(name: String): String = get(name)?.jsonPrimitive?.contentOrNull.orEmpty()
private fun JsonObject.number(name: String): Int? = get(name)?.jsonPrimitive?.intOrNull
private fun JsonObject.rows(name: String): List<JsonObject> = get(name)?.jsonArray?.map { it.jsonObject }.orEmpty()

/** Answer high-confidence factual questions from exactly the same cache/tool used by chat. */
internal fun answerAiAcademicQuestion(
    text: String,
    snapshot: AcademicAssistantSnapshot,
    previous: AiAcademicContext?
): AiAcademicLocalAnswer? {
    val route = routeAiAcademicQuestion(text, snapshot.exams.orEmpty().map { it.courseName },
        snapshot.currentCourses.orEmpty().map { it.courseName }, previous) ?: return null
    val context = AiAcademicContext(route.intent, route.courseName)
    if (route.intent == AiAcademicIntent.ClarifyAssessment || route.intent == AiAcademicIntent.ClarifyExam) {
        if (route.intent == AiAcademicIntent.ClarifyAssessment && snapshot.currentCourses == null)
            return AiAcademicLocalAnswer("本地暂无在修课程缓存，请先同步课程。", context, "query_my_courses")
        if (route.intent == AiAcademicIntent.ClarifyExam && snapshot.exams == null)
            return AiAcademicLocalAnswer("本地尚无考试缓存，请先在学业页刷新同步。", context, "query_exams")
        val what = if (route.intent == AiAcademicIntent.ClarifyAssessment) "你想查哪门课的成绩构成？" else "你想查哪门考试？"
        val options = route.choices.take(4).joinToString("、")
        return AiAcademicLocalAnswer(if (options.isBlank()) what else "$what\n$options", context)
    }
    if (route.intent == AiAcademicIntent.Assessment) {
        val result = AiAssistantToolset.invoke("query_my_courses", buildJsonObject {
            put("keyword", route.courseName.orEmpty()); put("current_only", true); put("assessment_only", true)
        }, snapshot)
        val root = Json.parseToJsonElement(result.jsonOutput).jsonObject
        if (result.isError) return AiAcademicLocalAnswer(root.field("error"), context, "query_my_courses")
        // Exact course names only. Multiple sections with differing weights are not merged.
        val matches = root.rows("currentCourses").filter { it.field("courseName") == route.courseName }
        val ratio = Regex("[0-9０-９]+\\s*[%％]|百分之")
        val records = matches.map { row ->
            val fields = listOf(row.field("examWay"), row.field("examType")).filter(String::isNotBlank).distinct()
            val relevant = fields.filter(ratio::containsMatchIn).ifEmpty { fields }
            row.field("courseSeq") to relevant.joinToString("；")
        }.filter { it.second.isNotBlank() }
        val weights = records.map { it.second }.distinct()
        val raw = if (weights.size > 1) records.distinct().joinToString("\n") { (seq, value) -> "- 课序${seq.ifBlank { "待核对" }}：$value" }
            else weights.firstOrNull().orEmpty()
        val ratioPresent = ratio.containsMatchIn(raw)
        val answer = when {
            raw.isBlank() -> "${route.courseName} 的在修课程缓存没有记录成绩构成。请核对老师公布的考核方案。"
            ratioPresent && weights.size > 1 -> "${route.courseName} 有不同课序的考核记录：\n$raw\n请按实际课序核对。"
            ratioPresent -> "${route.courseName} 的成绩构成：$raw。"
            else -> "${route.courseName} 的考核记录是：$raw。缓存没有给出平时、期末或实验的具体占比。"
        }
        return AiAcademicLocalAnswer(answer, context, "query_my_courses")
    }

    val result = AiAssistantToolset.invoke("query_exams", buildJsonObject {
        if (route.courseName != null) put("course_keyword", route.courseName)
        put("upcoming_only", route.intent != AiAcademicIntent.ExamCourse)
        if (route.intent == AiAcademicIntent.NextExam) put("next_only", true)
    }, snapshot)
    val root = Json.parseToJsonElement(result.jsonOutput).jsonObject
    if (result.isError) return AiAcademicLocalAnswer(root.field("error"), context, "query_exams")
    val rows = root.rows("exams").filter { route.courseName == null || it.field("courseName") == route.courseName }
    if (rows.isEmpty()) {
        val fallback = when (route.intent) {
            AiAcademicIntent.NextExam -> if ((root.number("unknownTimeCount") ?: 0) > 0)
                "本地暂无已明确开考时间的下一场考试，还有时间待定的记录。"
                else "本地没有尚未开考且时间明确的考试。"
            AiAcademicIntent.UpcomingExams -> "本地考试日程暂无尚未结束的考试。"
            else -> "本地考试日程没有这门课的记录。"
        }
        return AiAcademicLocalAnswer(fallback, context, "query_exams")
    }
    fun examLine(row: JsonObject): String {
        val dates = row.field("date")
        val days = row.number("daysFromToday")
        val dateText = when (days) {
            0 -> "今天（$dates）"
            1 -> "明天（$dates）"
            else -> if (days != null && days > 1) "$dates（${days}天后）" else dates.ifBlank { "日期待定" }
        }
        val start = row.field("startTime")
        val end = row.field("endTime")
        val time = when {
            start.isBlank() -> "时间待定"
            end.isBlank() -> "$start 开考"
            else -> "$start 开考，$end 结束"
        }
        val room = row.field("location").takeIf { it.isNotBlank() }?.let { "，考场 $it" }.orEmpty()
        val state = when (row.field("status")) {
            "已结束" -> "（已结束）"
            "正在考试" -> "（正在考试）"
            else -> ""
        }
        return "${row.field("courseName")}：$dateText $time$room$state。"
    }
    val direct = when (route.intent) {
        AiAcademicIntent.NextExam -> if ((root.number("unknownTimeCount") ?: 0) > 0)
            "下一场已明确开考时间的考试是" + examLine(rows.first()) + " 另有时间待定的记录。"
            else "下一场考试是" + examLine(rows.first())
        AiAcademicIntent.ExamCourse -> rows.take(4).joinToString("\n", transform = ::examLine)
        else -> "还有 ${root.number("total") ?: rows.size} 场尚未结束的考试：\n" +
            rows.take(8).joinToString("\n") { "- " + examLine(it) } +
            if (rows.size > 8 || (root.number("total") ?: 0) > 8) "\n其余考试可在学业 → 考试日程查看。" else ""
    }
    val remembered = if (rows.size == 1) rows.first().field("courseName") else route.courseName
    return AiAcademicLocalAnswer(direct, context.copy(courseName = remembered), "query_exams")
}
