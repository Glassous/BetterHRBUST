package com.glassous.betterhrbust.feature.timetable

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.glassous.betterhrbust.feature.ai.AI_BASE_URL_PREF
import com.glassous.betterhrbust.feature.ai.AI_CONFIG_PREFS
import com.glassous.betterhrbust.feature.ai.AiAssistantConfigStore
import com.glassous.betterhrbust.feature.ai.AiAssistantSettings
import com.glassous.betterhrbust.feature.ai.AiCredentialCipher
import com.glassous.betterhrbust.feature.ai.AiCredentialFiles
import com.glassous.betterhrbust.feature.ai.ScopedAiCredentials
import com.glassous.betterhrbust.feature.ai.aiCredentialScope
import java.io.File
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Fixed official callers keep the default scope; compatible chat callers supply their own endpoint. */
internal class NoticeKeyStore(
    context: Context,
    endpoint: String = AiAssistantSettings.DEFAULT_BASE_URL
) {
    private val scope = requireNotNull(aiCredentialScope(endpoint)) { "请输入有效的接口地址" }
    private val credentials = ScopedAiCredentials(AndroidAiCredentialFiles(context.applicationContext))
    val configured get() = credentials.configured(scope)
    val needsLegacyReentry get() = credentials.needsLegacyReentry(scope)
    fun initializeMigration() = credentials.initializeMigration()
    fun clear() {
        credentials.clear(scope)
        AiAssistantConfigStore.invalidateCachedSettings()
    }
    fun save(value: String) {
        credentials.save(scope, value)
        AiAssistantConfigStore.invalidateCachedSettings()
    }
    fun read(): String = credentials.read(scope).also { check(it.isNotBlank()) { "请先设置当前接口的 API Key" } }
}

private class AndroidAiCredentialFiles(private val context: Context) : AiCredentialFiles {
    private val prefs = context.getSharedPreferences(AI_CONFIG_PREFS, Context.MODE_PRIVATE)
    private val alias = "betterhrbust.deepseek.notices"
    private val migrationKey = "credential_scope_legacy_official_v1"
    private fun file(name: String) = AtomicFile(File(context.noBackupFilesDir, name))

    override fun legacyAllowed(): Boolean? =
        if (prefs.contains(migrationKey)) prefs.getBoolean(migrationKey, false) else null

    override fun persistLegacyAllowed(allowed: Boolean): Boolean =
        prefs.edit().putBoolean(migrationKey, allowed).commit()

    override fun hasExplicitBaseUrl(): Boolean = prefs.contains(AI_BASE_URL_PREF)
    override fun exists(name: String): Boolean = file(name).baseFile.exists()
    override fun delete(name: String) = file(name).delete()

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
            generateKey()
        }
    }

    override fun write(name: String, value: String) {
        val atomic = file(name)
        val bytes = AiCredentialCipher.encrypt(key(), name, value)
        val out = atomic.startWrite()
        try {
            out.write(bytes)
            atomic.finishWrite(out)
        } catch (e: Exception) {
            atomic.failWrite(out)
            throw e
        }
    }

    override fun read(name: String): String = try {
        AiCredentialCipher.decrypt(key(), name, file(name).readFully())
    } catch (e: Exception) {
        throw IllegalStateException("密钥读取失败，请在设置中重新保存", e)
    }
}
