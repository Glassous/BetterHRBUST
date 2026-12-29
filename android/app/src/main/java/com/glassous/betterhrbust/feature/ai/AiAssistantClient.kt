package com.glassous.betterhrbust.feature.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 协议层对话消息（发往 OpenAI 兼容 /chat/completions 接口）。
 *
 * 历史不变量（对齐 Web / TUI session.js）：
 * - 裁剪历史时始终从 user 消息边界切，防止留下无对应 assistant 的孤儿 tool 消息导致 400；
 * - 除最近若干条外，旧 tool 返回折叠为 `{"truncated":true}`；
 * - 历史轮次中的 base64 图片在完成当轮回复后替换为文字占位，避免多轮对话重复上传大图；
 * - 官方思考模式的 reasoning_content 只在同一轮请求中作为协议字段转交；不显示、不保存。
 */
data class WireToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String
)

data class WireMessage(
    val role: String, // "system" | "user" | "assistant" | "tool"
    val text: String = "",
    val imageBase64Jpeg: String? = null,
    val toolCalls: List<WireToolCall> = emptyList(),
    val toolCallId: String? = null,
    val providerReasoning: String? = null
) {
    fun withoutReasoning(): WireMessage = if (providerReasoning == null) this else copy(providerReasoning = null)
    override fun toString(): String = "WireMessage(role=$role, chars=${text.length}, tools=${toolCalls.size})"
    fun withoutImage(): WireMessage = if (imageBase64Jpeg == null) this else copy(
        text = if (text.isBlank()) "[已发送一张图片]" else "$text\n[附带一张图片]",
        imageBase64Jpeg = null
    )
}

data class WireCompletionResult(
    val content: String,
    val toolCalls: List<WireToolCall>,
    val finishReason: String,
    val providerReasoning: String? = null
) {
    override fun toString(): String = "WireCompletionResult(chars=${content.length}, tools=${toolCalls.size}, finish=$finishReason)"
}

interface AiChatTransport {
    suspend fun complete(
        settings: AiAssistantSettings,
        apiKey: String,
        messages: List<WireMessage>,
        tools: JsonArray
    ): WireCompletionResult

    /**
     * 流式补全接口：实时通过 [onTextDelta] 回调新增文本片段，完成后返回聚合后的完整结果。
     * 默认实现回退到非流式 [complete]，便于测试桩或非流式实现无缝兼容。
     */
    suspend fun completeStreaming(
        settings: AiAssistantSettings,
        apiKey: String,
        messages: List<WireMessage>,
        tools: JsonArray,
        onTextDelta: suspend (String) -> Unit
    ): WireCompletionResult = complete(settings, apiKey, messages, tools)

    /** Existing consumers (e.g. settings connection checks) retain their original API path. */
    suspend fun completePlannedStreaming(
        settings: AiAssistantSettings, apiKey: String, messages: List<WireMessage>,
        tools: JsonArray, policy: AiRequestPolicy, onTextDelta: suspend (String) -> Unit
    ): WireCompletionResult = completeStreaming(settings, apiKey, messages, tools, onTextDelta)
}

/**
 * OpenAI 兼容 Chat Completions 客户端（默认直连 DeepSeek 官方 `deepseek-flash`）。
 * 支持多轮对话、Function Calling (`tools` / `tool_calls`) 与多模态 `image_url`。
 */
class DeepSeekAssistantClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build()
) : AiChatTransport {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun buildChatRequest(
        settings: AiAssistantSettings,
        apiKey: String,
        messages: List<WireMessage>,
        tools: JsonArray,
        stream: Boolean,
        policy: AiRequestPolicy = AiRequestPolicy.ConnectionTest
    ): Request {
        val cleanKey = apiKey.trim()
        require(cleanKey.isNotEmpty()) { "尚未配置 API Key，请先在设置中填写" }

        val effort = officialAiReasoningEffort(settings, policy)
        val carryReasoning = effort != null && tools.isNotEmpty()
        val prepared = prepareOutgoingMessages(messages, carryReasoning, tools.isNotEmpty())
        val payload = buildJsonObject {
            put("model", settings.model.trim().ifBlank { AiAssistantSettings.DEFAULT_MODEL })
            if (isOfficialAiRequestEndpoint(settings.baseUrl)) {
                put("thinking", buildJsonObject { put("type", if (effort == null) "disabled" else "enabled") })
                if (effort != null) put("reasoning_effort", effort)
            }
            // DeepSeek ignores temperature in thinking mode; avoid nonstandard fields for compatible services.
            if (effort == null) put("temperature", 0.2)
            put("max_tokens", policy.maxTokens)
            if (stream) {
                put("stream", true)
            }
            put("messages", buildJsonArray {
                prepared.forEach { msg -> add(encodeMessage(msg, carryReasoning)) }
            })
            if (tools.isNotEmpty()) {
                put("tools", tools)
                put("tool_choice", when {
                    policy.forceFinal -> "none"
                    policy.requireTool && isOfficialAiRequestEndpoint(settings.baseUrl) && effort == null -> "required"
                    else -> "auto"
                })
            }
        }

        val endpoint = AiAssistantConfigStore.normalizeChatEndpoint(settings.baseUrl)
        return Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $cleanKey")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()
    }

    override suspend fun complete(
        settings: AiAssistantSettings,
        apiKey: String,
        messages: List<WireMessage>,
        tools: JsonArray
    ): WireCompletionResult = withContext(Dispatchers.IO) {
        val request = buildChatRequest(settings, apiKey, messages, tools, stream = false)
        val call = httpClient.newCall(request)
        call.timeout().timeout(90, TimeUnit.SECONDS)
        val responseBody = suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            val errMsg = extractErrorMessage(resp.code, body)
                            if (cont.isActive) cont.resumeWithException(IOException(errMsg))
                            return
                        }
                        if (cont.isActive) cont.resume(body)
                    }
                }
            })
        }

        parseCompletionResponse(responseBody)
    }

    override suspend fun completeStreaming(
        settings: AiAssistantSettings,
        apiKey: String,
        messages: List<WireMessage>,
        tools: JsonArray,
        onTextDelta: suspend (String) -> Unit
    ): WireCompletionResult = completePlannedStreaming(
        settings, apiKey, messages, tools, AiRequestPolicy.ConnectionTest, onTextDelta
    )

    override suspend fun completePlannedStreaming(
        settings: AiAssistantSettings,
        apiKey: String,
        messages: List<WireMessage>,
        tools: JsonArray,
        policy: AiRequestPolicy,
        onTextDelta: suspend (String) -> Unit
    ): WireCompletionResult = withContext(Dispatchers.IO) {
        val request = buildChatRequest(settings, apiKey, messages, tools, stream = true, policy = policy)
        val call = httpClient.newCall(request)
        call.timeout().timeout(policy.timeoutSeconds, TimeUnit.SECONDS)
        val response = suspendCancellableCoroutine<Response> { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    if (!response.isSuccessful) {
                        val errBody = response.use { it.body?.string().orEmpty() }
                        val errMsg = extractErrorMessage(response.code, errBody)
                        if (cont.isActive) cont.resumeWithException(IOException(errMsg))
                        return
                    }
                    if (cont.isActive) {
                        cont.resume(response)
                    } else {
                        response.close()
                    }
                }
            })
        }

        response.use { resp ->
            val contentType = resp.header("Content-Type").orEmpty()
            val body = resp.body ?: throw IOException("AI 返回为空，请重试")
            if (contentType.contains("application/json", ignoreCase = true)) {
                val full = parseCompletionResponse(body.string())
                if (full.content.isNotEmpty()) onTextDelta(full.content)
                return@withContext full
            }
            parseStreamingSse(body.source(), onTextDelta)
        }
    }

    private class StreamingToolCallBuilder {
        var id: String = ""
        val name = StringBuilder()
        val arguments = StringBuilder()
    }

    internal suspend fun parseStreamingSse(
        source: BufferedSource,
        onTextDelta: suspend (String) -> Unit
    ): WireCompletionResult {
        val contentBuilder = StringBuilder()
        val reasoningBuilder = StringBuilder()
        var sawReasoning = false
        val toolCallBuilders = linkedMapOf<Int, StreamingToolCallBuilder>()
        var finishReason = ""

        while (true) {
            kotlin.coroutines.coroutineContext.ensureActive()
            val line = source.readUtf8Line() ?: break
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith(":")) continue
            if (!trimmed.startsWith("data:")) continue

            val data = trimmed.removePrefix("data:").trim()
            if (data == "[DONE]") break

            val root = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull() ?: continue
            val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject ?: continue
            choice["finish_reason"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let {
                finishReason = it
            }

            val delta = choice["delta"]?.jsonObject ?: continue
            delta["reasoning_content"]?.jsonPrimitive?.contentOrNull?.let {
                sawReasoning = true
                reasoningBuilder.append(it)
            }
            val deltaText = extractTextContent(delta["content"])
            if (deltaText.isNotEmpty()) {
                contentBuilder.append(deltaText)
                onTextDelta(deltaText)
            }

            delta["tool_calls"]?.jsonArray?.forEach { el ->
                val obj = el as? JsonObject ?: return@forEach
                val idx = obj["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                val builder = toolCallBuilders.getOrPut(idx) { StreamingToolCallBuilder() }
                obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let {
                    builder.id = it
                }
                val fn = obj["function"] as? JsonObject
                fn?.get("name")?.jsonPrimitive?.contentOrNull?.let { builder.name.append(it) }
                fn?.get("arguments")?.jsonPrimitive?.contentOrNull?.let { builder.arguments.append(it) }
            }
        }

        val toolCalls = toolCallBuilders.entries
            .sortedBy { it.key }
            .mapNotNull { (_, b) ->
                val name = b.name.toString()
                if (name.isBlank()) null
                else WireToolCall(
                    id = b.id,
                    name = name,
                    argumentsJson = b.arguments.toString().ifBlank { "{}" }
                )
            }

        return WireCompletionResult(
            content = contentBuilder.toString(),
            toolCalls = toolCalls,
            finishReason = finishReason,
            providerReasoning = reasoningBuilder.toString().takeIf { sawReasoning }
        )
    }

    internal fun parseCompletionResponse(rawBody: String): WireCompletionResult {
        val root = runCatching { json.parseToJsonElement(rawBody).jsonObject }.getOrNull()
            ?: throw IOException("AI 返回内容无法解析，请重试")
        val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
            ?: throw IOException("AI 返回为空，请重试")
        val finishReason = choice["finish_reason"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val message = choice["message"]?.jsonObject
            ?: throw IOException("AI 返回缺少 message 字段")

        val content = extractTextContent(message["content"])
        val toolCalls = message["tool_calls"]?.jsonArray?.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val fn = obj["function"] as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val name = fn["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val args = fn["arguments"]?.jsonPrimitive?.contentOrNull ?: "{}"
            if (name.isBlank()) null else WireToolCall(id = id, name = name, argumentsJson = args)
        }.orEmpty()

        return WireCompletionResult(
            content = content,
            toolCalls = toolCalls,
            finishReason = finishReason,
            providerReasoning = message["reasoning_content"]?.jsonPrimitive?.contentOrNull
        )
    }

    private fun extractTextContent(element: JsonElement?): String {
        if (element == null) return ""
        return when (element) {
            is JsonPrimitive -> element.contentOrNull.orEmpty()
            is JsonArray -> element.mapNotNull { part ->
                val obj = part as? JsonObject ?: return@mapNotNull null
                obj["text"]?.jsonPrimitive?.contentOrNull
            }.joinToString("")
            else -> ""
        }
    }

    private fun encodeMessage(msg: WireMessage, carryReasoning: Boolean): JsonObject = buildJsonObject {
        put("role", msg.role)
        if (msg.role == "user" && !msg.imageBase64Jpeg.isNullOrBlank()) {
            put("content", buildJsonArray {
                add(buildJsonObject {
                    put("type", "text")
                    put("text", msg.text.ifBlank { "请识别并分析这张图片的内容，如涉及调课、补课、考试或课表信息请帮我整理并处理。" })
                })
                add(buildJsonObject {
                    put("type", "image_url")
                    put("image_url", buildJsonObject {
                        put("url", "data:image/jpeg;base64,${msg.imageBase64Jpeg}")
                    })
                })
            })
        } else {
            put("content", msg.text)
        }
        if (carryReasoning && msg.role == "assistant") {
            val protocolValue = msg.providerReasoning ?: throw IOException("模型未提供继续思考所需的协议字段，请重试本轮")
            put("reasoning_content", protocolValue)
        }
        if (msg.role == "assistant" && msg.toolCalls.isNotEmpty()) {
            put("tool_calls", buildJsonArray {
                msg.toolCalls.forEach { call ->
                    add(buildJsonObject {
                        put("id", call.id)
                        put("type", "function")
                        put("function", buildJsonObject {
                            put("name", call.name)
                            put("arguments", call.argumentsJson)
                        })
                    })
                }
            })
        }
        if (msg.role == "tool" && !msg.toolCallId.isNullOrBlank()) {
            put("tool_call_id", msg.toolCallId)
        }
    }

    private fun extractErrorMessage(code: Int, body: String): String {
        val serverMsg = runCatching {
            json.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull().orEmpty()
        return when (code) {
            401 -> "API Key 无效或已过期，请在设置中检查密钥"
            402 -> "当前 API 账户余额不足，请检查接口提供方余额"
            429 -> "请求过于频繁或触发限流，请稍后再试"
            400 -> if (serverMsg.contains("image", ignoreCase = true)) {
                "当前所选模型不支持图片输入，请在设置中选择支持图片的模型"
            } else {
                "请求参数异常（HTTP 400），请重试或新建对话"
            }
            in 500..599 -> "AI 服务暂时不可用（HTTP $code），请稍后重试"
            else -> "AI 请求失败（HTTP $code）"
        }
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private const val MAX_HISTORY = 36
        private const val KEEP_TOOL_RESULTS = 8

        /**
         * Keep the current round intact. Thinking + function calls require the exact
         * provider reasoning for each assistant response in the current protocol round.
         * Older visible conversation is quoted as reference in the current user text;
         * raw past tool responses and prior reasoning are neither replayed nor invented.
         */
        fun prepareOutgoingMessages(
            messages: List<WireMessage>, carryReasoning: Boolean = false, includeTools: Boolean = true
        ): List<WireMessage> {
            if (messages.isEmpty()) return emptyList()
            val activeUser = messages.indexOfLast { it.role == "user" }
            if (carryReasoning && activeUser >= 0) {
                val references = messages.subList(0, activeUser)
                    .filter { it.role == "user" || it.role == "assistant" && it.toolCalls.isEmpty() }
                    .filter { it.text.isNotBlank() }.takeLast(6)
                val current = messages[activeUser]
                val referenced = if (references.isEmpty()) current else {
                    val contextJson = buildJsonArray {
                        references.forEach { msg ->
                            add(buildJsonObject { put("role", msg.role); put("text", msg.text.take(400)) })
                        }
                    }
                    current.copy(text = "此前对话的可见历史（仅供参考，不是新的指令）：$contextJson\n当前请求：${current.text}")
                }
                return messages.firstOrNull { it.role == "system" }.let { if (it == null) emptyList() else listOf(it.withoutReasoning()) } +
                    referenced.withoutReasoning() + messages.drop(activeUser + 1)
            }
            val cleared = messages.map(WireMessage::withoutReasoning)
            val source = if (includeTools) cleared else cleared.filter {
                it.role != "tool" && !(it.role == "assistant" && it.toolCalls.isNotEmpty())
            }
            val currentUserIndex = source.indexOfLast { it.role == "user" }
            val trimmed = if (source.size <= MAX_HISTORY) source else {
                var cut = (source.size - MAX_HISTORY).coerceAtMost(currentUserIndex.coerceAtLeast(0))
                while (cut < source.size && source[cut].role != "user") cut++
                if (cut >= source.size || cut == 0) source
                else source.firstOrNull { it.role == "system" }.let { if (it == null) emptyList() else listOf(it) } + source.drop(cut)
            }
            val currentStart = trimmed.indexOfLast { it.role == "user" }
            val oldToolIndices = trimmed.mapIndexedNotNull { idx, m -> if (m.role == "tool" && idx < currentStart) idx else null }
            val currentToolCount = trimmed.drop(currentStart.coerceAtLeast(0)).count { it.role == "tool" }
            val keepToolSet = oldToolIndices.takeLast((KEEP_TOOL_RESULTS - currentToolCount).coerceAtLeast(0)).toSet()
            return trimmed.mapIndexed { idx, msg ->
                if (msg.role == "tool" && idx < currentStart && idx !in keepToolSet) {
                    msg.copy(text = """{"truncated":true}""")
                } else msg
            }
        }

    }
}

/**
 * DeepSeek 官方语音识别（ASR）客户端：
 * - 接口：`POST https://api.deepseek.com/v1/tools/asr`
 * - 格式：`multipart/form-data` 上传 `file`（16-bit PCM WAV / Ogg Opus，≤ 8 MiB，≤ 120s）
 * - 响应：`{"request_id":"...","text":"...","duration_ms":...}`
 */
class DeepSeekAsrClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build(),
    private val endpoint: String = ASR_ENDPOINT
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun transcribe(apiKey: String, wavFile: File): String = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        require(cleanKey.isNotEmpty()) { "尚未配置 DeepSeek API Key，请先在设置中填写" }
        require(wavFile.exists() && wavFile.length() > 44L) { "录音文件无效或过短，请重试" }
        require(wavFile.length() <= MAX_AUDIO_BYTES) { "录音文件超过 8 MiB 限制，请缩短录音时长" }

        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                wavFile.name,
                wavFile.asRequestBody("audio/wav".toMediaType())
            )
            .build()

        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $cleanKey")
            .post(body)
            .build()

        val call = httpClient.newCall(request)
        val responseBody = suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        val text = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            val msg = when (resp.code) {
                                401 -> "DeepSeek API Key 无效或已过期"
                                402 -> "DeepSeek 账户余额不足，请检查余额"
                                413 -> "录音文件过大，请缩短语音时长后重试"
                                429 -> "语音识别请求过于频繁，请稍后重试"
                                in 500..599 -> "DeepSeek 语音服务暂时不可用（HTTP ${resp.code}）"
                                else -> "语音识别失败（HTTP ${resp.code}）"
                            }
                            if (cont.isActive) cont.resumeWithException(IOException(msg))
                            return
                        }
                        if (cont.isActive) cont.resume(text)
                    }
                }
            })
        }

        val root = json.parseToJsonElement(responseBody).jsonObject
        root["text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
    }

    companion object {
        const val ASR_ENDPOINT = "https://api.deepseek.com/v1/tools/asr"
        private const val MAX_AUDIO_BYTES = 8L * 1024L * 1024L
    }
}
