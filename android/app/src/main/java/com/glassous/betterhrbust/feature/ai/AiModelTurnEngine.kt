package com.glassous.betterhrbust.feature.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal data class AiModelTurnResult(
    val markdown: String,
    val traces: List<ToolCallTrace>,
    val proposals: List<TimetableActionProposal>,
    val wireHistory: List<WireMessage>
)

/**
 * The model turn owns its protocol messages, budget and tool calls. A UI/ViewModel
 * only supplies a stable conversation snapshot and receives visible progress.
 */
internal class AiModelTurnEngine(private val transport: AiChatTransport) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun run(
        settings: AiAssistantSettings,
        apiKey: String,
        text: String,
        imageBase64Jpeg: String?,
        stableWire: List<WireMessage>,
        initialSnapshot: AcademicAssistantSnapshot,
        freshSnapshot: suspend () -> AcademicAssistantSnapshot,
        stillCurrent: () -> Boolean,
        onUpdate: suspend (String?, List<ToolCallTrace>, List<TimetableActionProposal>) -> Unit
    ): AiModelTurnResult {
        val snapshot = initialSnapshot.copy(sendMaskedProfile = settings.sendMaskedProfile)
        val requestPolicy = chooseAiRequestPolicy(text, imageBase64Jpeg != null)
        val wire = stableWire.map(WireMessage::withoutImage).map(WireMessage::withoutReasoning).toMutableList()
        val system = WireMessage("system", adaptiveAiSystemPrompt(snapshot, requestPolicy.kind))
        if (wire.firstOrNull()?.role == "system") wire[0] = system else wire.add(0, system)
        val userIndex = wire.size
        wire.add(WireMessage(
            role = "user",
            text = text.ifBlank { "请识别并分析这张图片，涉及课表或考试信息时按实际内容处理。" },
            imageBase64Jpeg = imageBase64Jpeg
        ))

        val toolDefs = selectedAiTools(AiAssistantToolset.buildToolDefinitions(settings.sendMaskedProfile), requestPolicy)
        val allowedNames = toolDefs.mapNotNull { it.jsonObject["function"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull }.toSet()
        val maxToolRounds = if (toolDefs.isEmpty()) 0 else requestPolicy.maxToolRounds
        val toolResults = linkedMapOf<String, ToolExecutionResult>()
        val traces = mutableListOf<ToolCallTrace>()
        val proposals = mutableListOf<TimetableActionProposal>()
        val needsReasoning = officialAiReasoningEffort(settings, requestPolicy) != null && toolDefs.isNotEmpty()
        var forceFinal = false
        var finalText = ""

        fun requireCurrent() {
            if (!stillCurrent()) throw CancellationException("AI turn superseded")
        }
        for (round in 0..maxToolRounds) {
            requireCurrent()
            val roundIsFinal = forceFinal || round == maxToolRounds
            val roundPolicy = requestPolicy.copy(
                forceFinal = roundIsFinal,
                requireTool = round == 0 && requestPolicy.requiresToolForFacts && !roundIsFinal
            )
            val buffer = StringBuilder()
            var lastFlush = 0L
            val canShowPartial = !requestPolicy.requiresToolForFacts || toolResults.isNotEmpty()
            val result = transport.completePlannedStreaming(settings, apiKey, wire, toolDefs, roundPolicy) { delta ->
                buffer.append(delta)
                val time = System.currentTimeMillis()
                if (canShowPartial && time - lastFlush >= 32L) {
                    lastFlush = time
                    onUpdate(buffer.toString(), traces.toList(), proposals.toList())
                }
            }
            requireCurrent()
            if (result.finishReason in setOf("length", "content_filter")) {
                finalText = if (result.finishReason == "length")
                    (if (canShowPartial) result.content.trim() + "\n" else "") +
                        "本轮达到回复长度上限，未执行未完整返回的工具调用。"
                else "当前接口未返回完整回答，请尝试更具体的问题。"
                break
            }
            if (result.toolCalls.isEmpty()) {
                finalText = when {
                    requestPolicy.requiresToolForFacts && toolResults.isEmpty() ->
                        "本轮未取得需要的本地数据，请重新指定要查询的课程或项目。"
                    requestPolicy.requiresToolForFacts && toolResults.values.all { it.isError } ->
                        toolResults.values.mapNotNull { runCatching {
                            json.parseToJsonElement(it.jsonOutput).jsonObject["error"]?.jsonPrimitive?.contentOrNull
                        }.getOrNull() }.distinct().joinToString("；").ifBlank { "本地暂时无法查询该数据，请同步后重试。" }
                    else -> result.content.trim()
                }
                wire.add(WireMessage("assistant", finalText))
                break
            }
            if (roundIsFinal) {
                finalText = when {
                    requestPolicy.requiresToolForFacts && toolResults.isEmpty() ->
                        "本轮未取得需要的本地数据，请重新指定要查询的项目。"
                    proposals.isNotEmpty() -> "已生成上方确认卡片，请核对后保存。其他操作请拆分需求。"
                    toolResults.isNotEmpty() -> "本轮已达到工具调用上限，请拆分剩余需求。"
                    else -> "接口返回了本轮不应执行的工具请求，未执行任何操作。"
                }
                break
            }
            if (result.toolCalls.size > 12) {
                finalText = "接口本次返回过多工具操作，请将需求拆成几项处理。"
                break
            }
            if (result.toolCalls.any { it.id.isBlank() } || result.toolCalls.map { it.id }.distinct().size != result.toolCalls.size) {
                finalText = "接口返回的工具编号不完整，请重试本轮。"
                break
            }
            if (needsReasoning && result.providerReasoning == null) {
                finalText = "当前接口未返回继续思考所需的协议字段，无法安全完成本轮，请重试。"
                break
            }
            wire.add(WireMessage("assistant", result.content, toolCalls = result.toolCalls,
                providerReasoning = result.providerReasoning.takeIf { needsReasoning }))
            if (buffer.isNotEmpty()) onUpdate("", traces.toList(), proposals.toList())

            val fresh = freshSnapshot().copy(sendMaskedProfile = settings.sendMaskedProfile)
            requireCurrent()
            if (fresh.studentId != snapshot.studentId) throw CancellationException("AI account changed")
            var newExecutions = 0
            for (call in result.toolCalls) {
                val trace = ToolCallTrace(toolName = call.name, label = AiAssistantToolset.toolDisplayName(call.name), isRunning = true)
                traces.add(trace)
                onUpdate(null, traces.toList(), proposals.toList())
                val args = runCatching { json.parseToJsonElement(call.argumentsJson.ifBlank { "{}" }).jsonObject }.getOrNull()
                val key = args?.let { aiToolCallKey(call.name, it) }
                val cached = key?.let(toolResults::get)
                val exec = when {
                    call.name !in allowedNames -> ToolExecutionResult(
                        """{"ok":false,"error":"本轮未开放该工具"}""", "该工具不适用于本轮", isError = true)
                    args == null -> ToolExecutionResult(
                        """{"ok":false,"error":"工具参数不是合法 JSON"}""", "参数解析失败", isError = true)
                    cached != null -> cached
                    toolResults.size >= 12 -> ToolExecutionResult(
                        """{"ok":false,"error":"本轮工具数量已达上限，请汇总已有结果或请用户拆分任务"}""",
                        "本轮工具数量已达上限", isError = true)
                    else -> withContext(Dispatchers.Default) { AiAssistantToolset.invoke(call.name, args, fresh) }
                        .also { value -> if (key != null) toolResults[key] = value; newExecutions++ }
                }
                requireCurrent()
                if (exec.proposal != null && cached == null) {
                    proposals.add(exec.proposal)
                    val coalesced = AiAssistantToolset.coalesceProposals(proposals)
                    if (coalesced != proposals) { proposals.clear(); proposals.addAll(coalesced) }
                }
                traces[traces.lastIndex] = trace.copy(
                    summary = if (cached != null) "复用本轮查询" else exec.displaySummary,
                    isRunning = false, isError = exec.isError)
                onUpdate(null, traces.toList(), proposals.toList())
                wire.add(WireMessage("tool", exec.jsonOutput, toolCallId = call.id))
            }
            if (newExecutions == 0 || toolResults.size >= 12) forceFinal = true
        }

        requireCurrent()
        val displayReply = finalText.ifBlank {
            if (proposals.isNotEmpty()) "已为你生成课表变更卡片，请核对后点击确认保存。"
            else "接口未返回有效回答，请尝试重新提问。"
        }
        if (wire[userIndex].imageBase64Jpeg != null) wire[userIndex] = wire[userIndex].withoutImage()
        if (wire.lastOrNull()?.role != "assistant" || wire.lastOrNull()?.toolCalls?.isNotEmpty() == true)
            wire.add(WireMessage("assistant", displayReply))
        else if (wire.last().text.isBlank()) wire[wire.lastIndex] = WireMessage("assistant", displayReply)
        return AiModelTurnResult(displayReply, traces.map { it.copy(isRunning = false) }, proposals.toList(),
            DeepSeekAssistantClient.prepareOutgoingMessages(wire.map(WireMessage::withoutReasoning)))
    }
}
