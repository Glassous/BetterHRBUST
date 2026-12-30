package com.glassous.betterhrbust.feature.timetable

import com.glassous.betterhrbust.feature.ai.noticeExtractionPolicy
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

/**
 * DeepSeek 官方多模态通知提取客户端：
 * - 端点：`https://api.deepseek.com/chat/completions`
 * - 模型：`deepseek-flash`（多模态与 JSON 输出；按通知复杂度选择思考模式）
 * - 隐私约束：绝不记录密钥、通知正文、学生信息或图像到日志；仅发送用户明确提交的文本/裁剪图与发布日期。
 */
internal class DeepSeekNotices(private val client: OkHttpClient = noticeClient) {
    companion object {
        private val strictJson = Json {
            ignoreUnknownKeys = false
            isLenient = false
        }

        private val noticeClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(180, TimeUnit.SECONDS)
            .build()

        private val prompt = """
            你是教务调课通知提取器。仅从用户提供的一条教务通知中提取结构化排课变更，只返回严格 JSON 对象（不要输出 Markdown 代码块或额外说明）。
            字段说明：
            - action: 仅可为 "move"（一次调课或同时间更换教室）、"add"（一次新增补课或实验课）、"cancel"（停课或取消课程）、"multiple"（通知含多项不同排课变更）、"unknown"（纯聊天、信息缺失、日期缺失或相对日期存在歧义）。
            - course: 课程名字符串，保留通知原文。
            - classes: 适用班级数组（如 ["软件24-3","软件24-4"]），通知未限定班级时为空数组 []。
            - source: 仅 action="move" 时填写原上课时段对象；action="add" 时省略或为 null。
            - target: action="move" 或 "add" 时填写目标上课时段对象。
            - room: 调整后或新增课程的教室/地点，未注明时为空字符串 ""。
            - reason: 仅当 action 为 "unknown"、"cancel" 或 "multiple" 时简短说明需要用户核对的原因。

            source / target 对象字段：
            - date: 必须为 ISO 年月日 "YYYY-MM-DD"。必须严格区分「通知发布日期」和「实际调课日期」；若通知使用“本周五”“下周一”等相对表述，仅在基于给出的通知发布日期能唯一确定时换算，存在歧义或缺少具体日期时返回 action="unknown" 并说明原因，绝不可猜测。
            - weekday: 仅填写通知原文明确提到的星期（周一=1..周日=7）；原文未写星期时省略。
            - unit: "combine"（大节，period 为 1..6）或 "base"（小节，period 为 1..12）。
            - period: 节次整数（若原文为连续小节如“第9-10节”可写 unit="combine", period=5 或 unit="base", period=9, span=2）。
            - span: 选填，连续小节数（1..4），大节或单小节可省略。
            - start / end: 选填，仅当原文明确给出起止时刻时填写 "HH:mm"（如 "18:00"、"19:40"），否则省略。

            输出结构示例（仅用于说明 JSON 字段格式，严禁复制示例中的课程名、班级、日期、节次或教室去补全输入）：
            {"action":"move","course":"示例课程","classes":["专业24-1"],"source":{"date":"2026-10-16","weekday":5,"period":3,"unit":"combine"},"target":{"date":"2026-10-19","weekday":1,"period":5,"unit":"combine","start":"18:00","end":"19:40"},"room":"示例教室"}
            若截图为群聊记录，只提取实际通知正文，忽略无关闲聊。
        """.trimIndent()
    }

    suspend fun parse(key: String, date: LocalDate, notice: String, imageJpeg: String?): NoticeDraft {
        val cleanNotice = notice.trim()
        require(cleanNotice.isNotEmpty() || !imageJpeg.isNullOrBlank()) { "请粘贴通知正文或选择通知截图" }
        val userText = buildString {
            append("通知发布日期：").append(date)
            if (cleanNotice.isNotEmpty()) {
                append('\n').append(cleanNotice)
            } else {
                append("\n请识别图片中的调课或补课通知。")
            }
        }
        val userContent = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", userText)
            })
            if (!imageJpeg.isNullOrBlank()) {
                add(buildJsonObject {
                    put("type", "image_url")
                    putJsonObject("image_url") {
                        put("url", "data:image/jpeg;base64,$imageJpeg")
                    }
                })
            }
        }
        val policy = noticeExtractionPolicy(!imageJpeg.isNullOrBlank(), cleanNotice.length)
        val body = buildJsonObject {
            put("model", "deepseek-flash")
            put("max_tokens", policy.maxTokens)
            putJsonObject("thinking") { put("type", if (policy.reasoningEffort != null) "enabled" else "disabled") }
            if (policy.reasoningEffort != null) put("reasoning_effort", policy.reasoningEffort)
            else put("temperature", 0)
            putJsonObject("response_format") { put("type", "json_object") }
            putJsonArray("messages") {
                add(buildJsonObject { put("role", "system"); put("content", prompt) })
                add(buildJsonObject { put("role", "user"); put("content", userContent) })
            }
        }
        val request = Request.Builder()
            .url("https://api.deepseek.com/chat/completions")
            .header("Authorization", "Bearer $key")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            call.timeout().timeout(policy.timeoutSeconds, TimeUnit.SECONDS)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isCancelled) return
                    continuation.resumeWithException(IOException("连接 DeepSeek 失败，请检查网络后重试", e))
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        val result = runCatching {
                            check(it.isSuccessful) {
                                when (it.code) {
                                    401, 403 -> "DeepSeek 密钥无效或权限不足"
                                    402 -> "DeepSeek 账户余额不足"
                                    429 -> "DeepSeek 请求过于频繁，请稍后重试"
                                    in 500..599 -> "DeepSeek 服务暂时不可用（HTTP ${it.code}），请稍后重试"
                                    else -> "DeepSeek 请求失败（HTTP ${it.code}）"
                                }
                            }
                            val data = checkNotNull(it.body) { "服务返回了空响应" }.string()
                            check(data.isNotBlank()) { "服务返回了空响应" }
                            val root = runCatching { strictJson.parseToJsonElement(data).jsonObject }
                                .getOrElse { error("服务响应格式异常，请重试") }
                            val choices = root["choices"]?.jsonArray
                            check(!choices.isNullOrEmpty()) { "服务未返回识别结果，请重试" }
                            val firstChoice = choices.first().jsonObject
                            val finishReason = firstChoice["finish_reason"]?.jsonPrimitive?.contentOrNull
                            check(finishReason == "stop") {
                                if (finishReason == "length") "识别结果被截断，请精简通知范围后重试"
                                else "识别结果不完整，请重试"
                            }
                            val content = firstChoice["message"]?.jsonObject
                                ?.get("content")?.jsonPrimitive?.contentOrNull?.trim()
                            check(!content.isNullOrBlank()) { "DeepSeek 返回了空草稿，请重试或补充更清晰的通知" }
                            try {
                                strictJson.decodeFromString<NoticeDraft>(content)
                            } catch (_: Exception) {
                                error("识别结果格式有误或包含未识别字段，请重试或手动调课")
                            }
                        }
                        if (!continuation.isCancelled) {
                            continuation.resumeWith(result)
                        }
                    }
                }
            })
        }
    }
}
