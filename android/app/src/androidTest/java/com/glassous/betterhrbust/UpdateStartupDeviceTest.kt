package com.glassous.betterhrbust

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.model.UpdateState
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
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class UpdateStartupDeviceTest {
    private class MemoryStore : DataStore<Preferences> {
        private val value = MutableStateFlow(emptyPreferences())
        private val mutex = Mutex()
        override val data: Flow<Preferences> = value
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            mutex.withLock { transform(value.value).also { value.value = it } }
    }

    private class Fixture {
        val calls = AtomicInteger()
        var releaseVersion = "2.0.0"
        var fail = false
        val prefs = UserPreferencesManager(InstrumentationRegistry.getInstrumentation().targetContext, MemoryStore())
        private val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls.incrementAndGet()
            if (fail) throw IOException("offline")
            val body = """{"code":0,"data":{"version":"$releaseVersion","notes":"release","releaseUrl":"https://github.com/Glassous/BetterHRBUST/releases"}}"""
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val repo = UpdateRepository(
            currentVersion = "1.0.0", prefs = prefs,
            mirrorApiUrl = "https://update.example.test/latest",
            githubApiUrl = "https://github.example.test/latest", okHttpClient = client
        )
    }

    @Test fun startupThrottlesSuccessfulChecksButManualAlwaysRuns() = runBlocking {
        val f = Fixture()
        f.repo.checkIfNeeded()
        assertEquals(1, f.calls.get())
        assertTrue(f.repo.state.value is UpdateState.Available)
        f.repo.checkIfNeeded()
        assertEquals(1, f.calls.get())
        f.repo.check()
        assertEquals(2, f.calls.get())
    }

    @Test fun existingSuccessfulDateSkipsStartup() = runBlocking {
        val f = Fixture()
        f.prefs.setLastUpdateCheckAt(System.currentTimeMillis())
        f.repo.checkIfNeeded()
        assertEquals(0, f.calls.get())
        assertEquals(UpdateState.Idle, f.repo.state.value)
    }

    @Test fun yesterdayAndFutureTimestampsDoNotBlockChecks() = runBlocking {
        val f = Fixture()
        val yesterday = LocalDate.now().minusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        f.prefs.setLastUpdateCheckAt(yesterday)
        f.repo.checkIfNeeded()
        assertEquals(1, f.calls.get())
        f.prefs.setLastUpdateCheckAt(System.currentTimeMillis() + 60_000L)
        f.repo.checkIfNeeded()
        assertEquals(2, f.calls.get())
    }

    @Test fun failedSilentCheckRetainsPreviousKnownUpdateAndCanRetry() = runBlocking {
        val f = Fixture()
        f.repo.check()
        val available = f.repo.state.value
        assertTrue(available is UpdateState.Available)
        f.prefs.setLastUpdateCheckAt(0L)
        f.fail = true
        f.repo.checkIfNeeded()
        assertEquals(available, f.repo.state.value)
        assertEquals(0L, f.prefs.preferencesFlow.first().lastUpdateCheckAt)
        assertTrue(f.repo.showGlobalPrompt.value)
        f.fail = false
        f.repo.checkIfNeeded()
        assertTrue(f.prefs.preferencesFlow.first().lastUpdateCheckAt > 0L)
        assertTrue(f.repo.state.value is UpdateState.Available)
    }

    @Test fun successfulNoUpdateClearsPreviousPrompt() = runBlocking {
        val f = Fixture()
        f.repo.check()
        assertTrue(f.repo.showGlobalPrompt.value)
        f.releaseVersion = "1.0.0"
        f.repo.check()
        assertTrue(f.repo.state.value is UpdateState.UpToDate)
        assertFalse(f.repo.showGlobalPrompt.value)
    }

    @Test fun ignoredVersionRemainsSuppressedUntilManualCheck() = runBlocking {
        val f = Fixture()
        f.prefs.setIgnoredUpdateVersion("2.0.0")
        f.repo.checkIfNeeded()
        assertTrue(f.repo.state.value is UpdateState.Available)
        assertFalse(f.repo.showGlobalPrompt.value)
        f.repo.check()
        assertTrue(f.repo.showGlobalPrompt.value)
        assertEquals("", f.prefs.preferencesFlow.first().ignoredUpdateVersion)
    }
}
