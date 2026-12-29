package com.glassous.betterhrbust

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.model.GitHubAsset
import com.glassous.betterhrbust.core.model.GitHubRelease
import com.glassous.betterhrbust.core.model.UpdateState
import com.glassous.betterhrbust.core.util.MirrorReleaseParser
import com.glassous.betterhrbust.data.repository.UpdateRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class ReleaseTrustDeviceTest {
    private val releasePage = "https://github.com/Glassous/BetterHRBUST/releases"
    private class MemoryStore : DataStore<Preferences> {
        private val value = MutableStateFlow(emptyPreferences())
        private val mutex = Mutex()
        override val data: Flow<Preferences> = value
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            mutex.withLock { transform(value.value).also { value.value = it } }
    }

    private class Fixture(
        val mirrorVersion: String = "2.2.0",
        val stale: Boolean = true,
        val githubBody: String? = """{"tag_name":"v2.3.0","html_url":"https://github.com/Glassous/BetterHRBUST/releases/tag/v2.3.0","assets":[{"name":"BetterHRBUST-2.3.0-android.apk","browser_download_url":"https://github.com/Glassous/BetterHRBUST/releases/download/v2.3.0/BetterHRBUST-2.3.0-android.apk"}]}"""
    ) {
        val githubCalls = AtomicInteger()
        val prefs = UserPreferencesManager(InstrumentationRegistry.getInstrumentation().targetContext, MemoryStore())
        private val client = OkHttpClient.Builder().addInterceptor { chain ->
            val isMirror = chain.request().url.host == "mirror.example.test"
            val body = if (isMirror) {
                """{"code":0,"data":{"version":"$mirrorVersion","stale":$stale,"notes":"cached","releaseUrl":"https://github.com/Glassous/BetterHRBUST/releases"}}"""
            } else {
                githubCalls.incrementAndGet()
                githubBody ?: throw IOException("github offline")
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()

        fun repo(current: String) = UpdateRepository(
            currentVersion = current, prefs = prefs,
            mirrorApiUrl = "https://mirror.example.test/latest", githubApiUrl = "https://github.example.test/latest",
            okHttpClient = client
        )
    }

    @Test fun staleMirrorChecksOfficialReleaseInsteadOfClaimingCurrent() = runBlocking {
        val f = Fixture()
        val repo = f.repo("2.2.0")
        repo.check()
        assertEquals(1, f.githubCalls.get())
        assertEquals("2.3.0", (repo.state.value as UpdateState.Available).latestVersion)
    }

    @Test fun staleMirrorWithoutOfficialAccessCannotClaimLatestVersion() = runBlocking {
        val f = Fixture(githubBody = null)
        val repo = f.repo("2.2.0")
        repo.check()
        assertEquals(1, f.githubCalls.get())
        assertTrue(repo.state.value is UpdateState.Error)
        assertEquals(0L, f.prefs.preferencesFlow.first().lastUpdateCheckAt)
    }

    @Test fun knownNewerStaleReleaseIsMarkedAndDoesNotConsumeFreshCheck() = runBlocking {
        val f = Fixture(githubBody = null)
        val repo = f.repo("2.1.0")
        repo.check()
        assertEquals(1, f.githubCalls.get())
        val update = repo.state.value as UpdateState.Available
        assertEquals("2.2.0", update.latestVersion)
        assertTrue(update.notes.contains("缓存可能不是最新版本"))
        assertEquals(0L, f.prefs.preferencesFlow.first().lastUpdateCheckAt)
    }

    @Test fun freshMirrorAvoidsUnneededOfficialRequest() = runBlocking {
        val f = Fixture(stale = false)
        val repo = f.repo("2.1.0")
        repo.check()
        assertEquals(0, f.githubCalls.get())
        assertTrue(repo.state.value is UpdateState.Available)
        assertTrue(f.prefs.preferencesFlow.first().lastUpdateCheckAt > 0L)
    }

    @Test fun emptyOfficialSuccessIsNotProofThatThereIsNoUpdate() = runBlocking {
        val f = Fixture(githubBody = "")
        val repo = f.repo("2.2.0")
        repo.check()
        assertTrue(repo.state.value is UpdateState.Error)
        assertEquals(0L, f.prefs.preferencesFlow.first().lastUpdateCheckAt)
    }

    @Test fun matchingApkAndHttpsUrlAreRequiredForDirectLink() {
        // Actual historical release v2.1.0 has the v2.1.0 and v2.1.1 APK names.
        val release = GitHubRelease(tagName = "v2.1.0", htmlUrl = releasePage,
            assets = listOf(
                GitHubAsset("BetterHRBUST-2.1.1-android.apk", "https://github.com/wrong.apk"),
                GitHubAsset("BetterHRBUST-2.1.0-android.apk", "https://github.com/right.apk")
            ))
        assertEquals("https://github.com/right.apk", MirrorReleaseParser.fromGitHub(release, releasePage)?.downloadUrl)
        val unsafe = release.copy(htmlUrl = "intent://bad#Intent;end", assets = listOf(
            GitHubAsset("BetterHRBUST-2.1.0-android.apk", "http://example.test/unsafe.apk"),
            GitHubAsset("app-debug.apk", "https://github.com/debug.apk")
        ))
        assertEquals(releasePage, MirrorReleaseParser.fromGitHub(unsafe, releasePage)?.downloadUrl)
    }

    @Test fun mirrorUsesSafeOfficialLinkWhenReportedDownloadIsUnsafe() {
        val body = """{"code":0,"data":{"version":"2.3.0","assets":[{"name":"BetterHRBUST-2.3.0-android.apk","downloadUrl":"https://wrong:password@example.test/package.apk","githubUrl":"https://github.com/right.apk"}]}}"""
        assertEquals("https://github.com/right.apk", MirrorReleaseParser.parseMirror(body, releasePage)?.downloadUrl)
    }
}
