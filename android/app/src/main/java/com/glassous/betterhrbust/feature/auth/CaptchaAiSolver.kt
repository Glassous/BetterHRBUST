package com.glassous.betterhrbust.feature.auth

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.glassous.betterhrbust.feature.ai.AiAssistantConfigStore
import com.glassous.betterhrbust.feature.ai.AiAssistantSettings
import com.glassous.betterhrbust.feature.ai.AiChatTransport
import com.glassous.betterhrbust.feature.ai.DeepSeekAssistantClient
import com.glassous.betterhrbust.feature.ai.WireMessage
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.buildJsonArray
import java.io.ByteArrayOutputStream

/**
 * 基于已配置的 AI 视觉模型识别 4 位登录验证码。
 * 复用 [DeepSeekAssistantClient] 与 [AiAssistantConfigStore]。
 */
object CaptchaAiSolver {
    const val MAX_ATTEMPTS = 5

    private const val SYSTEM_PROMPT =
        "你是一个验证码识别助手。图片中的验证码一定是 4 位纯数字（0-9），绝对没有字母、汉字或其他符号。请只输出这 4 位数字本身，不要输出任何标点、空格、解释或 Markdown。"

    private val emptyTools = buildJsonArray {}
    private val defaultTransport: AiChatTransport by lazy { DeepSeekAssistantClient() }

    /** 从模型返回文本中提取 4 位纯数字验证码；不符合格式则返回 null。 */
    internal fun extractCaptchaCode(raw: String): String? {
        val cleaned = raw.replace(Regex("[`*\\s\\-_.,，。:：'\"“”‘’]"), "")
        if (cleaned.matches(Regex("\\d{4}"))) return cleaned
        return Regex("\\d{4}").find(cleaned)?.value
    }

    internal fun encodeImageBytesToJpegBase64(bytes: ByteArray): String? {
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        return try {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun recognize(
        settings: AiAssistantSettings,
        apiKey: String,
        imageBytes: ByteArray,
        transport: AiChatTransport = defaultTransport
    ): String? {
        if (!settings.apiKeyConfigured || apiKey.isBlank() || !settings.supportsVision) return null
        val base64Jpeg = encodeImageBytesToJpegBase64(imageBytes) ?: return null
        val result = transport.complete(
            settings = settings,
            apiKey = apiKey,
            messages = listOf(
                WireMessage(role = "system", text = SYSTEM_PROMPT),
                WireMessage(
                    role = "user",
                    text = "请识别图中的 4 位纯数字验证码（仅包含 0-9，没有字母和符号），只返回 4 位数字。",
                    imageBase64Jpeg = base64Jpeg
                )
            ),
            tools = emptyTools
        )
        return extractCaptchaCode(result.content)
    }

    data class RetryOutcome(
        val code: String?,
        val lastBytes: ByteArray?
    )

    suspend fun solveWithRetry(
        context: Context,
        fetchCaptcha: suspend () -> ByteArray,
        verifyCaptcha: suspend (String) -> Boolean = { true },
        shouldStop: () -> Boolean = { false },
        onImageReady: (ByteArray) -> Unit = {},
        transport: AiChatTransport = defaultTransport
    ): RetryOutcome {
        val store = AiAssistantConfigStore(context)
        val settings = runCatching { store.loadSettings() }.getOrNull() ?: return RetryOutcome(null, null)
        if (!settings.apiKeyConfigured || !settings.supportsVision) return RetryOutcome(null, null)
        val apiKey = runCatching { store.readApiKey(settings.baseUrl) }.getOrDefault("")
        if (apiKey.isBlank()) return RetryOutcome(null, null)

        var lastBytes: ByteArray? = null
        repeat(MAX_ATTEMPTS) {
            if (shouldStop()) return RetryOutcome(null, lastBytes)
            try {
                val bytes = fetchCaptcha()
                if (BitmapFactory.decodeByteArray(bytes, 0, bytes.size) == null) {
                    throw java.io.IOException("验证码图片无效")
                }
                lastBytes = bytes
                onImageReady(bytes)
                if (shouldStop()) return RetryOutcome(null, lastBytes)
                val code = recognize(settings, apiKey, bytes, transport)
                if (code != null) {
                    if (shouldStop()) return RetryOutcome(null, lastBytes)
                    if (verifyCaptcha(code)) {
                        return RetryOutcome(code, lastBytes)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: com.glassous.betterhrbust.core.network.VpnExpiredException) {
                throw e
            } catch (_: Exception) {
                // 失败计入重试上限，继续下一次尝试
            }
        }
        return RetryOutcome(null, lastBytes)
    }
}
