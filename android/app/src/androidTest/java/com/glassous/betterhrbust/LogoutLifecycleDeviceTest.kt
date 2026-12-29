package com.glassous.betterhrbust

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.core.database.AppDatabase
import com.glassous.betterhrbust.core.database.ExamEntity
import com.glassous.betterhrbust.core.database.ProfileEntity
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.core.network.SessionCookieJar
import com.glassous.betterhrbust.data.repository.AuthRepository
import com.glassous.betterhrbust.data.repository.Resource
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Device regression uses separate preferences/Room and only a loopback HTTP response. */
@RunWith(AndroidJUnit4::class)
class LogoutLifecycleDeviceTest {
    @Test fun removingScreenAfterLoadingCannotCancelConfirmedLogout() = runBlocking {
        checkLogout(cancelOnLoading = true)
    }

    @Test fun removingScreenDuringLogoutRequestCannotCancelLocalCleanup() = runBlocking {
        checkLogout(cancelOnLoading = false)
    }

    private suspend fun checkLogout(cancelOnLoading: Boolean) = coroutineScope {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "logout-lifecycle-${System.nanoTime()}.preferences_pb")
        val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = storeScope, produceFile = { file })
        val prefs = UserPreferencesManager(context, store)
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val release = CountDownLatch(1)
        val entered = CountDownLatch(1)
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).apply {
            soTimeout = 7_000
        }
        try {
            prefs.saveAuth("fixture-a", "fixture-id-a", "2026", "1")
            prefs.setSessionState(true)
            db.profileDao().insert(ProfileEntity("fixture-a", "{}"))
            db.examDao().insert(ExamEntity("fixture-id-a", "[]"))
            val jar = SessionCookieJar().apply { setJSessionId("127.0.0.1", "fixture") }
            val client = AcademicHttpClient(cookieJar = jar, baseUrl = "http://127.0.0.1:${server.localPort}/academic/")
            val auth = AuthRepository(client, prefs, db)
            withTimeout(5_000) { while (!auth.isSessionExpired.value) delay(10) }
            assertTrue(client.hasActiveSession())
            val http = launch(Dispatchers.IO) {
                server.accept().use { socket ->
                    socket.soTimeout = 7_000
                    val reader = socket.getInputStream().bufferedReader()
                    assertTrue(reader.readLine().orEmpty().contains("logout_security_check"))
                    while (reader.readLine()?.isNotEmpty() == true) {}
                    entered.countDown()
                    check(release.await(7, TimeUnit.SECONDS))
                    socket.getOutputStream().apply {
                        write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                        flush()
                    }
                }
            }
            val screen = launch {
                auth.logout().collect { value ->
                    if (cancelOnLoading && value is Resource.Loading) currentCoroutineContext().cancel()
                }
            }
            if (cancelOnLoading) {
                withTimeout(5_000) { screen.join() }
            } else {
                assertTrue(withContext(Dispatchers.IO) { entered.await(5, TimeUnit.SECONDS) })
                screen.cancel()
            }
            release.countDown()
            withTimeout(7_000) { prefs.preferencesFlow.first { it.studentId.isEmpty() } }
            withTimeout(5_000) { screen.join(); http.join() }
            assertNull(db.profileDao().getProfileOnce("fixture-a"))
            assertNull(db.examDao().getExamsOnce("fixture-id-a"))
            assertFalse(client.hasActiveSession())
        } finally {
            release.countDown()
            server.close()
            db.close()
            storeScope.cancel()
            file.delete()
        }
    }
}
