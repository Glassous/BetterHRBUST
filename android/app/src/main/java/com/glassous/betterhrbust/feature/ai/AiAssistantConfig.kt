package com.glassous.betterhrbust.feature.ai

import android.content.Context
import com.glassous.betterhrbust.feature.timetable.NoticeKeyStore

/**
 * AI 助手配置与安全存储：
 * - API Key 由 [NoticeKeyStore] 按实际服务端点隔离，使用 Android Keystore 加密保存。
 *   旧密文仅在来源可确定为官方时继续读取。
 * - 模型、接口地址与脱敏学籍开关为非敏感配置，存于本地 SharedPreferences。
 */
data class AiAssistantSettings(
    val apiKeyConfigured: Boolean = false,
    val baseUrl: String = DEFAULT_BASE_URL,
    val model: String = DEFAULT_MODEL,
    val sendMaskedProfile: Boolean = true,
    // 验证码识别已改为本机内嵌模型，自动填充不再依赖 AI 配置，默认开启
    val autoFillCaptcha: Boolean = true,
    val silentLogin: Boolean = false,
    val needsLegacyKeyReentry: Boolean = false
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://api.deepseek.com/chat/completions"
        const val DEFAULT_MODEL = "deepseek-flash"
        /** 自动填充验证码的默认值：开。旧版默认关且要求配云端视觉模型。 */
        const val DEFAULT_AUTO_FILL_CAPTCHA = true
    }

    val isDeepSeekOfficial: Boolean
        get() = aiCredentialScope(baseUrl)?.isOfficial == true

    val supportsVision: Boolean
        get() = !isDeepSeekOfficial || model.trim().lowercase().contains("flash")
}

class AiAssistantConfigStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 没写过就按默认（开）；用户显式写过就尊重用户的选择。 */
    private fun autoFillPref(): Boolean =
        if (prefs.contains(KEY_AUTO_FILL_CAPTCHA)) prefs.getBoolean(KEY_AUTO_FILL_CAPTCHA, false)
        else AiAssistantSettings.DEFAULT_AUTO_FILL_CAPTCHA

    fun loadSettings(): AiAssistantSettings {
        val baseUrl = prefs.getString(KEY_BASE_URL, AiAssistantSettings.DEFAULT_BASE_URL)
            ?.trim().orEmpty().ifBlank { AiAssistantSettings.DEFAULT_BASE_URL }
        val rawModel = prefs.getString(KEY_MODEL, AiAssistantSettings.DEFAULT_MODEL)
            ?.trim().orEmpty().ifBlank { AiAssistantSettings.DEFAULT_MODEL }
        val model = normalizeModel(baseUrl, rawModel)
        return AiAssistantSettings(
            apiKeyConfigured = hasApiKey(baseUrl),
            baseUrl = baseUrl,
            model = model,
            sendMaskedProfile = prefs.getBoolean(KEY_SEND_PROFILE, true),
            autoFillCaptcha = autoFillPref(),
            silentLogin = prefs.getBoolean(KEY_SILENT_LOGIN, false),
            needsLegacyKeyReentry = runCatching {
                NoticeKeyStore(appContext, baseUrl).needsLegacyReentry
            }.getOrDefault(false)
        ).also { cachedSettings = it }
    }

    fun hasApiKey(endpoint: String): Boolean = runCatching {
        NoticeKeyStore(appContext, endpoint).configured
    }.getOrDefault(false)

    // The caller must pass the endpoint captured for this specific request.
    fun readApiKey(endpoint: String): String = runCatching {
        NoticeKeyStore(appContext, endpoint).read()
    }.getOrDefault("")

    fun saveApiKey(rawKey: String, endpoint: String) {
        NoticeKeyStore(appContext, endpoint).save(rawKey)
        cachedSettings = loadSettings()
    }

    fun clearApiKey(endpoint: String) {
        NoticeKeyStore(appContext, endpoint).clear()
        cachedSettings = loadSettings()
    }

    fun savePreferences(
        baseUrl: String,
        model: String,
        sendMaskedProfile: Boolean,
        autoFillCaptcha: Boolean = autoFillPref(),
        silentLogin: Boolean = prefs.getBoolean(KEY_SILENT_LOGIN, false)
    ): AiAssistantSettings {
        val normalizedUrl = normalizeChatEndpoint(baseUrl)
        // Classify legacy storage before overwriting the old endpoint preference.
        NoticeKeyStore(appContext).initializeMigration()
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
        private const val PREFS_NAME = AI_CONFIG_PREFS
        private const val KEY_BASE_URL = AI_BASE_URL_PREF
        private const val KEY_MODEL = "model"
        private const val KEY_SEND_PROFILE = "send_masked_profile"
        private const val KEY_AUTO_FILL_CAPTCHA = "auto_fill_captcha"
        private const val KEY_SILENT_LOGIN = "silent_login"

        @Volatile
        private var cachedSettings: AiAssistantSettings? = null

        /** 无 I/O 读取内存缓存配置，供页面首帧零阻塞渲染。 */
        fun peekCachedSettings(): AiAssistantSettings? = cachedSettings

        internal fun invalidateCachedSettings() { cachedSettings = null }

        fun normalizeChatEndpoint(raw: String): String =
            requireNotNull(aiCredentialScope(raw)) { "请输入有效的 HTTP 或 HTTPS 接口地址" }.endpoint

        private fun normalizeModel(baseUrl: String, rawModel: String): String {
            val trimmed = rawModel.trim().ifBlank { AiAssistantSettings.DEFAULT_MODEL }
            val isOfficial = aiCredentialScope(baseUrl)?.isOfficial == true
            return if (isOfficial && trimmed.equals("deepseek-chat", ignoreCase = true)) {
                AiAssistantSettings.DEFAULT_MODEL
            } else {
                trimmed
            }
        }
    }
}
