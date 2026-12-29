package com.glassous.betterhrbust.feature.ai

import org.junit.Assert.*
import org.junit.Test
import javax.crypto.spec.SecretKeySpec

class AiCredentialScopeTest {
    private val official = requireNotNull(aiCredentialScope("https://api.deepseek.com"))
    private val customA = requireNotNull(aiCredentialScope("https://a.example.invalid/v1"))
    private val customB = requireNotNull(aiCredentialScope("https://b.example.invalid/v1"))

    private class TestFiles(
        var explicitEndpoint: Boolean = false,
        val values: MutableMap<String, String> = mutableMapOf()
    ) : AiCredentialFiles {
        var marker: Boolean? = null
        var canPersistMarker = true
        var legacyReadCount = 0
        override fun exists(name: String) = name in values
        override fun read(name: String): String {
            if (name == LEGACY_AI_KEY_FILE) legacyReadCount++
            return values.getValue(name)
        }
        override fun write(name: String, value: String) { values[name] = value }
        override fun delete(name: String) { values.remove(name) }
        override fun legacyAllowed() = marker
        override fun persistLegacyAllowed(allowed: Boolean): Boolean {
            if (canPersistMarker) marker = allowed
            return canPersistMarker
        }
        override fun hasExplicitBaseUrl() = explicitEndpoint
    }

    @Test fun officialAliasesShareOneScopeAndOnlyExactSecureOfficialRoutesQualify() {
        val equivalent = requireNotNull(aiCredentialScope("HTTPS://API.DEEPSEEK.COM:443/v1/"))
        assertTrue(equivalent.isOfficial)
        assertEquals(official.fileName, equivalent.fileName)
        listOf(
            "https://api.deepseek.com.fake.invalid/v1", "https://fake.invalid/api.deepseek.com/v1",
            "http://api.deepseek.com", "https://api.deepseek.com:8443/v1",
            "https://api.deepseek.com/another"
        ).forEach {
            val scope = requireNotNull(aiCredentialScope(it))
            assertFalse(it, scope.isOfficial)
            assertNotEquals(it, official.fileName, scope.fileName)
        }
    }

    @Test fun normalizationMatchesRequestDestinationAndRejectsAmbiguousUrls() {
        assertEquals("https://a.example.invalid/v1/chat/completions", customA.endpoint)
        assertEquals(customA.fileName, aiCredentialScope(" HTTPS://A.EXAMPLE.INVALID:443/v1/ ")?.fileName)
        assertNotEquals(customA.fileName, aiCredentialScope("https://a.example.invalid/other")?.fileName)
        assertNotEquals(customA.fileName, aiCredentialScope("https://a.example.invalid:8443/v1")?.fileName)
        assertNotEquals(customA.fileName, aiCredentialScope("http://a.example.invalid/v1")?.fileName)
        listOf("file:///tmp", "https://user:password@a.example.invalid/v1",
            "https://a.example.invalid/v1?q=x", "https://a.example.invalid/v1#fragment",
            "https://a.example.invalid:0", "https://a.example.invalid:65536", "not a URL"
        ).forEach { assertNull(it, aiCredentialScope(it)) }
    }

    @Test fun officialCustomAAndCustomBKeepIndependentKeysAndClearOnlySelectedScope() {
        val files = TestFiles()
        val first = ScopedAiCredentials(files)
        first.save(official, "fixture-official")
        first.save(customA, "fixture-a")
        // A separate configuration instance sees the same scope and no unrelated key.
        val second = ScopedAiCredentials(files)
        assertFalse(second.configured(customB))
        assertEquals("", second.read(customB))
        second.save(customB, "fixture-b")
        first.clear(customA)
        assertEquals("fixture-official", second.read(official))
        assertEquals("fixture-b", second.read(customB))
        assertEquals("", second.read(customA))
        assertFalse(second.configured(customA))
    }

    @Test fun preConfigLegacyFixedOfficialRemainsReadableEvenAfterChangingActiveEndpoint() {
        val files = TestFiles(values = mutableMapOf(LEGACY_AI_KEY_FILE to "fixture-legacy"))
        val oldReader = ScopedAiCredentials(files)
        oldReader.initializeMigration()
        files.explicitEndpoint = true
        val afterSwitch = ScopedAiCredentials(files)
        assertEquals("fixture-legacy", afterSwitch.read(official))
        assertEquals("", afterSwitch.read(customA))
        assertEquals(true, files.marker)
        afterSwitch.save(customA, "fixture-new-a")
        assertEquals("fixture-legacy", oldReader.read(official))
        afterSwitch.save(official, "fixture-new-official")
        assertFalse(files.exists(LEGACY_AI_KEY_FILE))
        assertEquals("fixture-new-official", oldReader.read(official))
    }

    @Test fun configuredLegacySourceUnknownIsNeverReadEvenWhenSwitchingBackToOfficial() {
        val files = TestFiles(true, mutableMapOf(LEGACY_AI_KEY_FILE to "fixture-unknown"))
        val store = ScopedAiCredentials(files)
        assertFalse(store.configured(official))
        assertFalse(store.configured(customA))
        assertTrue(store.needsLegacyReentry(customA))
        assertEquals("", store.read(customA))
        assertEquals("", store.read(official))
        assertEquals(0, files.legacyReadCount)
        assertEquals(false, files.marker)
        files.explicitEndpoint = false
        val restart = ScopedAiCredentials(files)
        assertEquals("", restart.read(official))
        restart.save(customA, "fixture-new")
        assertEquals("fixture-new", restart.read(customA))
        assertFalse(restart.needsLegacyReentry(customA))
        assertEquals("", restart.read(official))
        assertEquals("fixture-unknown", files.values[LEGACY_AI_KEY_FILE])
    }

    @Test fun markerMustPersistBeforeLegacyRead() {
        val files = TestFiles(values=mutableMapOf(LEGACY_AI_KEY_FILE to "fixture-legacy"))
        files.canPersistMarker = false
        val s = ScopedAiCredentials(files)
        assertEquals("", s.read(official))
        assertEquals(0, files.legacyReadCount)
    }

    @Test fun frozenDestinationDoesNotReadTheNewActiveProviderAfterDelayedSwitch() {
        val files = TestFiles()
        val store = ScopedAiCredentials(files)
        store.save(customA, "fixture-a")
        store.save(customB, "fixture-b")
        var active = customA
        val captured = active
        active = customB
        val delayedKey = store.read(captured)
        assertEquals("fixture-a", delayedKey)
        assertEquals("fixture-b", store.read(active))
    }

    @Test fun actualAesGcmCiphertextCannotBeReadAsAnotherScopeAndLegacyIsCompatible() {
        val key = SecretKeySpec(ByteArray(32) { (it + 1).toByte() }, "AES")
        val ciphertext = AiCredentialCipher.encrypt(key, customA.fileName, "fixture-a")
        assertEquals("fixture-a", AiCredentialCipher.decrypt(key, customA.fileName, ciphertext))
        assertFalse(String(ciphertext, Charsets.UTF_8).contains("fixture-a"))
        assertTrue(runCatching { AiCredentialCipher.decrypt(key, customB.fileName, ciphertext) }.isFailure)
        val legacy = AiCredentialCipher.encrypt(key, LEGACY_AI_KEY_FILE, "fixture-legacy")
        assertEquals("fixture-legacy", AiCredentialCipher.decrypt(key, LEGACY_AI_KEY_FILE, legacy))
        assertTrue(runCatching { AiCredentialCipher.decrypt(key, official.fileName, legacy) }.isFailure)
    }
}
