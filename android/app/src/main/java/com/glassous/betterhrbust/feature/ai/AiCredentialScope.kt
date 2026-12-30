package com.glassous.betterhrbust.feature.ai

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal const val LEGACY_AI_KEY_FILE = "deepseek-notices.key"
internal const val AI_CONFIG_PREFS = "betterhrbust_ai_assistant_prefs"
internal const val AI_BASE_URL_PREF = "base_url"

/** Match the endpoint actually handed to OkHttp. Official /v1 is an alias of the same API. */
internal data class AiCredentialScope(val endpoint: String, val identity: String, val isOfficial: Boolean) {
    val fileName: String
        get() = "ai-api-" + MessageDigest.getInstance("SHA-256")
            .digest(identity.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) } + ".key"
}

internal fun aiCredentialScope(raw: String): AiCredentialScope? {
    val trimmed = raw.trim().trimEnd('/').ifBlank { AiAssistantSettings.DEFAULT_BASE_URL }
    val candidate = if (trimmed.endsWith("/chat/completions", ignoreCase = true)) trimmed
        else "$trimmed/chat/completions"
    val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
    if (uri.userInfo != null || uri.query != null || uri.fragment != null ||
        uri.host.isNullOrBlank() || uri.port == 0 || uri.port > 65535) return null
    val url = candidate.toHttpUrlOrNull() ?: return null
    if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.query != null || url.fragment != null) return null
    val official = url.isHttps && url.host == "api.deepseek.com" && url.port == 443 &&
        url.encodedPath in setOf("/chat/completions", "/v1/chat/completions")
    val endpoint = url.toString()
    return AiCredentialScope(endpoint, if (official) "deepseek-official" else endpoint, official)
}

/** The old file had no provider metadata; only an untouched base URL can identify fixed-provider history. */
internal fun legacyAiCredentialMayBeOfficial(hasExplicitBaseUrl: Boolean): Boolean = !hasExplicitBaseUrl

/**
 * Storage is injected so endpoint routing and legacy migration can be exercised independently
 * of Android Keystore. The same lock serializes migration and scope writes across callers.
 */
internal interface AiCredentialFiles {
    fun exists(name: String): Boolean
    fun read(name: String): String
    fun write(name: String, value: String)
    fun delete(name: String)
    fun legacyAllowed(): Boolean?
    fun persistLegacyAllowed(allowed: Boolean): Boolean
    fun hasExplicitBaseUrl(): Boolean
}

internal class ScopedAiCredentials(private val files: AiCredentialFiles) {
    companion object {
        private val lock = Any()
    }

    private fun ensureMigrationLocked(): Boolean {
        files.legacyAllowed()?.let { return it }
        val allowed = files.exists(LEGACY_AI_KEY_FILE) &&
            legacyAiCredentialMayBeOfficial(files.hasExplicitBaseUrl())
        // Never use the unmarked legacy file if its classification cannot be durably recorded.
        return files.persistLegacyAllowed(allowed) && allowed
    }

    fun initializeMigration() { synchronized(lock) { ensureMigrationLocked() } }

    fun needsLegacyReentry(scope: AiCredentialScope): Boolean = synchronized(lock) {
        val legacy = ensureMigrationLocked()
        !legacy && files.exists(LEGACY_AI_KEY_FILE) && !files.exists(scope.fileName)
    }

    fun configured(scope: AiCredentialScope): Boolean = synchronized(lock) {
        val legacy = ensureMigrationLocked()
        files.exists(scope.fileName) ||
            (scope.isOfficial && legacy && files.exists(LEGACY_AI_KEY_FILE))
    }

    fun read(scope: AiCredentialScope): String = synchronized(lock) {
        val legacy = ensureMigrationLocked()
        when {
            files.exists(scope.fileName) -> files.read(scope.fileName)
            scope.isOfficial && legacy && files.exists(LEGACY_AI_KEY_FILE) -> files.read(LEGACY_AI_KEY_FILE)
            else -> ""
        }
    }

    fun save(scope: AiCredentialScope, value: String) = synchronized(lock) {
        val legacy = ensureMigrationLocked()
        val trimmed = value.trim()
        require(trimmed.isNotBlank() && trimmed.all { it.code in 33..126 }) { "请检查 API Key 格式" }
        files.write(scope.fileName, trimmed)
        // Successful explicit official save supersedes a legacy key whose source is known.
        if (scope.isOfficial && legacy) files.delete(LEGACY_AI_KEY_FILE)
    }

    fun clear(scope: AiCredentialScope) = synchronized(lock) {
        val legacy = ensureMigrationLocked()
        files.delete(scope.fileName)
        if (scope.isOfficial && legacy) files.delete(LEGACY_AI_KEY_FILE)
    }
}

/** New ciphertext is bound to its storage scope; legacy ciphertext keeps its original format. */
internal object AiCredentialCipher {
    fun encrypt(key: SecretKey, fileName: String, value: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        if (fileName != LEGACY_AI_KEY_FILE) cipher.updateAAD(fileName.toByteArray(Charsets.UTF_8))
        return cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
    }

    fun decrypt(key: SecretKey, fileName: String, bytes: ByteArray): String {
        require(bytes.size > 12) { "密文长度异常" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
        if (fileName != LEGACY_AI_KEY_FILE) cipher.updateAAD(fileName.toByteArray(Charsets.UTF_8))
        return String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    }
}
