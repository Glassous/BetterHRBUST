package com.glassous.betterhrbust

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.core.database.AppDatabase
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.data.repository.AcademicRepository
import com.glassous.betterhrbust.data.repository.AuthRepository
import com.glassous.betterhrbust.data.sync.AcademicSyncManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Uses a synthetic profile and loopback HTTP only. No campus login or persistent user store. */
@RunWith(AndroidJUnit4::class)
class SyncSessionIsolationDeviceTest {
    @Test fun delayedProfileFailureCannotExpireOtherAccount() = runBlocking {
        delayedProfile(responseCode = 401, profile = "fixture-a", newAccountExpired = false)
    }

    @Test fun delayedProfileSuccessCannotRecoverOtherAccountsExpiredSession() = runBlocking {
        delayedProfile(responseCode = 200, profile = "fixture-a", newAccountExpired = true)
    }

    @Test fun delayedMismatchedProfileCannotExpireOtherAccount() = runBlocking {
        delayedProfile(responseCode = 200, profile = "fixture-b", newAccountExpired = false)
    }

    @Test fun delayedProfileSuccessCannotRecoverSameAccountAfterRelogin() = runBlocking {
        delayedProfile(responseCode = 200, profile = "fixture-a",
            newAccountExpired = true, sameStudent = true)
    }

    private suspend fun delayedProfile(
        responseCode: Int,
        profile: String,
        newAccountExpired: Boolean,
        sameStudent: Boolean = false
    ) = coroutineScope {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "sync-owner-${System.nanoTime()}.preferences_pb")
        val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = storeScope, produceFile = { file })
        val prefs = UserPreferencesManager(context, store)
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val sent = CountDownLatch(1)
        val release = CountDownLatch(1)

        try {
            prefs.saveAuth("fixture-a", "fixture-id-a", "2026", "1")
            // Make the repository's asynchronous startup state deterministic.
            prefs.setSessionState(expired = true)
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 10_000
                val client = AcademicHttpClient(baseUrl = "http://127.0.0.1:${server.localPort}/academic/")
                // No global client.onSessionExpired callback in this test: the
                // independent HTTP request-epoch boundary must be tested separately.
                val auth = AuthRepository(client, prefs, db)
                withTimeout(5_000) { while (!auth.isSessionExpired.value) delay(10) }
                auth.markSessionExpired(false)
                withTimeout(5_000) { prefs.preferencesFlow.first { !it.sessionExpired } }
                val manager = AcademicSyncManager(AcademicRepository(client, db, prefs), prefs, auth)
                val response = launch(Dispatchers.IO) {
                    server.accept().use { socket ->
                        socket.soTimeout = 10_000
                        val reader = socket.getInputStream().bufferedReader()
                        assertTrue(reader.readLine().orEmpty().contains("showPersonalInfo.do"))
                        while (reader.readLine()?.isNotEmpty() == true) { }
                        sent.countDown()
                        check(release.await(10, TimeUnit.SECONDS))
                        val body = ("<table class='form'><tr><th>用户名</th><td>$profile</td></tr>" +
                            "<tr><th>真实姓名</th><td>Fixture</td></tr></table>").toByteArray(Charsets.UTF_8)
                        val status = if (responseCode == 200) "200 OK" else "401 Unauthorized"
                        socket.getOutputStream().apply {
                            write(("HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\n" +
                                "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray())
                            write(body)
                            flush()
                        }
                    }
                    server.close() // further requests are not part of this expired attempt
                }
                val old = prefs.preferencesFlow.first()
                val running = async { manager.syncAll(manual = true) }
                assertTrue(withContext(Dispatchers.IO) { sent.await(10, TimeUnit.SECONDS) })
                try {
                    // The test commits another local identity instead of submitting
                    // credentials to a live service. The delayed old response must
                    // not mutate the new login's flag or journal.
                    prefs.saveAuth(if (sameStudent) "fixture-a" else "fixture-b",
                        if (sameStudent) "fixture-id-a" else "fixture-id-b", "2026", "1")
                    val current = prefs.preferencesFlow.first()
                    assertTrue(old.lastLoginAt != current.lastLoginAt)
                    auth.markSessionExpired(newAccountExpired)
                    withTimeout(5_000) { prefs.preferencesFlow.first { it.sessionExpired == newAccountExpired } }
                    release.countDown()
                    val result = withTimeout(15_000) { running.await() }
                    assertFalse(result.success)
                    assertFalse(result.expired)
                    assertEquals(newAccountExpired, auth.isSessionExpired.value)
                    assertFalse(manager.report.value!!.expired)
                    assertEquals("", prefs.preferencesFlow.first().lastFullSyncDate)
                    assertFalse(manager.isSyncing.value)
                } finally {
                    release.countDown()
                    response.join()
                }
            }
        } finally {
            release.countDown()
            db.close()
            storeScope.cancel()
            storeScope.coroutineContext[Job]?.join()
            file.delete()
        }
    }
}
