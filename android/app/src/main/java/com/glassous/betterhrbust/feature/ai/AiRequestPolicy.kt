package com.glassous.betterhrbust.feature.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull

enum class AiTaskKind { QuickAcademic, ScheduleChange, Vision, General, DeepGeneral, Balanced }

/** Per-completion ceilings, not actual usage or a claim about any compatible provider. */
data class AiRequestPolicy(
    val kind: AiTaskKind,
    val maxTokens: Int,
    val maxToolRounds: Int,
    val reasoningEffort: String? = null,
    val allowedTools: Set<String>? = null,
    val forceFinal: Boolean = false,
    val timeoutSeconds: Long = 120,
    val requiresToolForFacts: Boolean = false,
    val requireTool: Boolean = false
) {
    companion object {
        val ConnectionTest = AiRequestPolicy(AiTaskKind.QuickAcademic, 2048, 1)
    }
}

private val timetableTools = setOf("query_timetable", "propose_add_course", "propose_move_course", "propose_delete_or_restore_course")
private val relatedReadTools = setOf("query_timetable", "query_exams", "query_my_courses", "query_overview", "query_scores_and_gpa", "query_curriculum_and_credits", "query_notices", "query_profile")

internal fun chooseAiRequestPolicy(text: String, hasImage: Boolean): AiRequestPolicy {
    val query = text.trim().lowercase()
    val deep = listOf("深入", "详细分析", "推导", "一步一步", "仔细分析", "深度", "全面分析").any(query::contains)
    val quick = listOf("简单说", "一句话", "快速回答", "简短回答").any(query::contains)
    val mutation = listOf("加课", "加一节", "补课", "调课", "换教室", "改课", "停课", "删课", "删除课程", "取消课程", "还原课程", "改成周", "移到周", "新增课程", "调整课表").any(query::contains)
    if (hasImage) return AiRequestPolicy(AiTaskKind.Vision, if (deep) 16384 else 12288, 4,
        if (deep) "max" else "high", timetableTools + setOf("query_exams", "query_my_courses"), timeoutSeconds = 180)
    if (mutation) return AiRequestPolicy(AiTaskKind.ScheduleChange, if (deep) 16384 else 12288, 4,
        if (deep) "max" else "high", timetableTools, timeoutSeconds = 180)

    val personalPlanning = listOf("我的考试", "我的课表", "根据考试日程", "根据课表", "接下来考试").any(query::contains) &&
        listOf("复习", "规划", "计划", "安排").any(query::contains)
    val lookups = buildSet {
        if (listOf("gpa", "绩点", "均分", "成绩单", "挂科", "分数", "考了多少分").any(query::contains)) add("query_scores_and_gpa")
        if (listOf("学分", "培养方案", "学业进度").any(query::contains)) {
            add("query_curriculum_and_credits")
            if (query.contains("进度")) add("query_overview")
        }
        if (listOf("成绩构成", "成绩分成", "考核", "平时占", "实验占", "期末占", "在修", "已修课程").any(query::contains)) add("query_my_courses")
        if (listOf("课表", "有什么课", "有啥课", "上课地点", "几节课", "什么时候上课", "下节课", "下一节课", "有课吗", "几点上课", "在哪上课").any(query::contains)) add("query_timetable")
        if (listOf("考试", "考场", "开考", "考什么", "几点考", "有考吗", "考几门").any(query::contains) &&
            (personalPlanning || !listOf("复习", "题目", "出题").any(query::contains))) add("query_exams")
        if (listOf("公告", "通知公告").any(query::contains)) add("query_notices")
        if (listOf("我的学籍", "我的专业", "我的班级", "我的学院").any(query::contains)) add("query_profile")
    }
    val personalSignal = listOf("我的", "教室", "老师", "周几", "在修", "在哪", "几点", "过了吗", "及格", "挂科", "学分", "成绩").any(query::contains)
    val learningIntent = listOf("怎么学", "如何复习", "出题", "考试范围", "帮我准备", "复习", "写代码", "解释", "是什么", "算法题").any(query::contains)
    if (lookups.isNotEmpty() && (!learningIntent || personalPlanning || personalSignal)) {
        if (deep || personalPlanning) return AiRequestPolicy(AiTaskKind.Balanced,
            12288, 3, "high", lookups, timeoutSeconds = 180, requiresToolForFacts = true)
        return AiRequestPolicy(AiTaskKind.QuickAcademic, 2048, 2, null, lookups, timeoutSeconds = 75, requiresToolForFacts = true)
    }
    val obviouslyGeneral = !personalSignal && lookups.isEmpty() && (
        learningIntent || listOf("c++", "python", "java", "golang", "rust", "代码", "算法", "你好", "天气", "翻译", "写一篇", "讲个", "推荐电影", "数学", "英语").any(query::contains)
    )
    if (obviouslyGeneral || deep) {
        val detailed = deep || !quick && query.length > 50
        return AiRequestPolicy(if (detailed) AiTaskKind.DeepGeneral else AiTaskKind.General,
            if (detailed) 16384 else if (quick) 2048 else 4096, 0,
            if (detailed) "high" else null, emptySet(), timeoutSeconds = if (detailed) 180 else 100)
    }
    // An ambiguous follow-up may need fresh academic reads, but does not get write tools by default.
    return AiRequestPolicy(AiTaskKind.Balanced, if (quick) 2048 else 6144, 3,
        if (quick) null else "low", relatedReadTools, timeoutSeconds = 120)
}

internal fun selectedAiTools(all: JsonArray, policy: AiRequestPolicy): JsonArray =
    JsonArray(all.filter { item ->
        val name = item.jsonObject["function"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
        policy.allowedTools == null || name in policy.allowedTools
    })

/** A repeated tool with reordered JSON properties is still the same operation. */
internal fun aiToolCallKey(name: String, args: JsonObject): String {
    fun sort(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(element.toSortedMap().mapValues { sort(it.value) })
        is JsonArray -> JsonArray(element.map(::sort))
        else -> element
    }
    return name + ":" + sort(args).toString()
}

/** Official vendor options are emitted only for known models on the exact official origin. */
internal fun officialAiReasoningEffort(settings: AiAssistantSettings, policy: AiRequestPolicy): String? =
    policy.reasoningEffort?.takeIf {
        isOfficialAiRequestEndpoint(settings.baseUrl) && settings.model.trim().lowercase() in setOf(
            "deepseek-flash", "deepseek-v4-flash", "deepseek-v4-flash-vision-exp", "deepseek-v4-pro"
        )
    }


/** The old fixed-official JSON extraction path has no function calls to replay. */
internal fun noticeExtractionPolicy(hasImage: Boolean, textLength: Int): AiRequestPolicy =
    if (hasImage || textLength >= 320) AiRequestPolicy(AiTaskKind.Vision, 12288, 0, "high", emptySet(), timeoutSeconds = 150)
    else AiRequestPolicy(AiTaskKind.ScheduleChange, 3072, 0, null, emptySet(), timeoutSeconds = 60)


/** Do not depend on settings-UI changes: extension fields only go to the exact official HTTPS host. */
internal fun isOfficialAiRequestEndpoint(url: String): Boolean = runCatching {
    val uri = java.net.URI(url.trim())
    uri.scheme.equals("https", true) && uri.host.equals("api.deepseek.com", true)
        && uri.userInfo == null && (uri.port == -1 || uri.port == 443)
}.getOrDefault(false)
