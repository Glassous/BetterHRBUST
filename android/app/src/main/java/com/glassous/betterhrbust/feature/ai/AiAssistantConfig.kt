package com.glassous.betterhrbust.feature.ai

import android.content.Context
import com.glassous.betterhrbust.feature.timetable.NoticeKeyStore

/**
 * AI 助手配置与安全存储：
 * - API Key 复用 [NoticeKeyStore]（Android Keystore AES-256-GCM 加密存于 noBackupFilesDir），
 *   老版本已保存的 DeepSeek 密钥无缝延续，无需重复填写；
 * - 模型、接口地址与脱敏学籍开关为非敏感配置，存于本地 SharedPreferences。
 */
data class AiAssistantSettings(
    val apiKeyConfigured: Boolean = false,
    val baseUrl: String = DEFAULT_BASE_URL,
    val model: String = DEFAULT_MODEL,
    val sendMaskedProfile: Boolean = true,
    val autoFillCaptcha: Boolean = false,
    val silentLogin: Boolean = false
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://api.deepseek.com/chat/completions"
        const val DEFAULT_MODEL = "deepseek-flash"
    }

    val isDeepSeekOfficial: Boolean
        get() = baseUrl.trim().lowercase().contains("api.deepseek.com")

    val supportsVision: Boolean
        get() = !isDeepSeekOfficial || model.trim().lowercase().contains("flash")
}

class AiAssistantConfigStore(context: Context) {
    private val appContext = context.applicationContext
    private val keyStore = NoticeKeyStore(appContext)
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSettings(): AiAssistantSettings {
        val baseUrl = prefs.getString(KEY_BASE_URL, AiAssistantSettings.DEFAULT_BASE_URL)
            ?.trim().orEmpty().ifBlank { AiAssistantSettings.DEFAULT_BASE_URL }
        val rawModel = prefs.getString(KEY_MODEL, AiAssistantSettings.DEFAULT_MODEL)
            ?.trim().orEmpty().ifBlank { AiAssistantSettings.DEFAULT_MODEL }
        val model = normalizeModel(baseUrl, rawModel)
        return AiAssistantSettings(
            apiKeyConfigured = keyStore.configured,
            baseUrl = baseUrl,
            model = model,
            sendMaskedProfile = prefs.getBoolean(KEY_SEND_PROFILE, true),
            autoFillCaptcha = prefs.getBoolean(KEY_AUTO_FILL_CAPTCHA, false),
            silentLogin = prefs.getBoolean(KEY_SILENT_LOGIN, false)
        ).also { cachedSettings = it }
    }

    fun readApiKey(): String = keyStore.read()

    fun saveApiKey(rawKey: String) {
        keyStore.save(rawKey)
        cachedSettings = loadSettings()
    }

    fun clearApiKey() {
        keyStore.clear()
        cachedSettings = loadSettings()
    }

    fun savePreferences(
        baseUrl: String,
        model: String,
        sendMaskedProfile: Boolean,
        autoFillCaptcha: Boolean = prefs.getBoolean(KEY_AUTO_FILL_CAPTCHA, false),
        silentLogin: Boolean = prefs.getBoolean(KEY_SILENT_LOGIN, false)
    ): AiAssistantSettings {
        val normalizedUrl = normalizeChatEndpoint(baseUrl)
        val normalizedModel = normalizeModel(normalizedUrl, model)
        prefs.edit()
            .putString(KEY_BASE_URL, normalizedUrl)
            .putString(KEY_MODEL, normalizedModel)
            .putBoolean(KEY_SEND_PROFILE, sendMaskedProfile)
            .putBoolean(KEY_AUTO_FILL_CAPTCHA, autoFillCaptcha)
            .putBoolean(KEY_SILENT_LOGIN, silentLogin)
            .apply()
        return loadSettings()
    }

    companion object {
        private const val PREFS_NAME = "betterhrbust_ai_assistant_prefs"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_MODEL = "model"
        private const val KEY_SEND_PROFILE = "send_masked_profile"
        private const val KEY_AUTO_FILL_CAPTCHA = "auto_fill_captcha"
        private const val KEY_SILENT_LOGIN = "silent_login"

        @Volatile
        private var cachedSettings: AiAssistantSettings? = null

        /** 无 I/O 读取内存缓存配置，供页面首帧零阻塞渲染。 */
        fun peekCachedSettings(): AiAssistantSettings? = cachedSettings

        fun normalizeChatEndpoint(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isBlank()) return AiAssistantSettings.DEFAULT_BASE_URL
            if (trimmed.endsWith("/chat/completions", ignoreCase = true)) return trimmed
            if (trimmed.endsWith("/v1", ignoreCase = true)) return "$trimmed/chat/completions"
            return "$trimmed/chat/completions"
        }

        private fun normalizeModel(baseUrl: String, rawModel: String): String {
            val trimmed = rawModel.trim().ifBlank { AiAssistantSettings.DEFAULT_MODEL }
            val isOfficial = baseUrl.trim().lowercase().contains("api.deepseek.com")
            return if (isOfficial && trimmed.equals("deepseek-chat", ignoreCase = true)) {
                AiAssistantSettings.DEFAULT_MODEL
            } else {
                trimmed
            }
        }
    }
}
