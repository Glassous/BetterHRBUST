package com.glassous.betterhrbust

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.core.database.AppDatabase
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.data.repository.AuthRepository
import com.glassous.betterhrbust.data.repository.Resource
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean

/** Real AuthRepository, UserPreferencesManager, Room, and loopback login/profile/context responses. */
@RunWith(AndroidJUnit4::class)
class LoginPublicationDeviceTest {
    private class GatedStore : DataStore<Preferences> {
        private val value = MutableStateFlow(emptyPreferences())
        private val mutex = Mutex()
        override val data: Flow<Preferences> = value
        val pauseNext = AtomicBoolean(false)
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            // Delay the old save at the actual transaction entrance, rather than
            // overriding the production predicate or its result.
            if (pauseNext.compareAndSet(true, false)) {
                entered.complete(Unit)
                release.await()
            }
            return mutex.withLock { transform(value.value).also { value.value = it } }
        }
    }

    @Test fun oldVerifiedLoginCannotResurrectIdentityAfterLogout() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GatedStore()
        val prefs = UserPreferencesManager(context, store)
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val logoutSeen = CompletableDeferred<Unit>()
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 8_000 }
        try {
            // The startup read completes before arming the next transaction.
            prefs.setSessionState(true)
            val client = AcademicHttpClient(baseUrl = "http://127.0.0.1:${server.localPort}/academic/")
            val auth = AuthRepository(client, prefs, db)
            withTimeout(5_000) { while (!auth.isSessionExpired.value) delay(10) }
            val http = launch(Dispatchers.IO) {
                val handlers = listOf(
                    "j_acegi_security_check" to "<html>ok</html>",
                    "showPersonalInfo.do" to "<table class='form'><tr><th>用户名</th><td>fixture-a</td></tr><tr><th>真实姓名</th><td>Fixture</td></tr></table>",
                    "student/currcourse/currcourse.jsdo" to "<html>studentid=101 year=2026<select name='term'><option selected value='1'>1</option></select></html>",
                    "logout_security_check" to "<html>signed out</html>"
                )
                for ((path, html) in handlers) {
                    server.accept().use { socket ->
                        socket.soTimeout = 7_000
                        val reader = socket.getInputStream().bufferedReader()
                        assertTrue(reader.readLine().orEmpty().contains(path))
                        var length = 0
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                                length = line.substringAfter(':').trim().toInt()
                            }
                        }
                        repeat(length) { reader.read() } // fixture login form is ASCII
                        val body = html.toByteArray(Charsets.UTF_8)
                        val cookie = if (path == "j_acegi_security_check") "Set-Cookie: JSESSIONID=fixture; Path=/\r\n" else ""
                        socket.getOutputStream().apply {
                            write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                                cookie + "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray())
                            write(body);flush()
                        }
                        if (path == "logout_security_check") logoutSeen.complete(Unit)
                    }
                }
            }
            var publications = 0
            auth.onLoginCommitted = { publications++ }
            store.pauseNext.set(true)
            val pendingLogin = async { auth.login("fixture-a", "fixture-pass", "fixture-code").last() }
            withTimeout(7_000) { store.entered.await() }
            val logout = async { auth.logout().last() }
            withTimeout(7_000) { logoutSeen.await() }
            store.release.complete(Unit)
            assertTrue(withTimeout(7_000) { pendingLogin.await() } is Resource.Error)
            assertTrue(withTimeout(7_000) { logout.await() } is Resource.Success)
            assertTrue(prefs.preferencesFlow.first().studentId.isEmpty())
            assertEquals(0, publications)
            assertNull(db.profileDao().getProfileOnce("fixture-a"))
            http.join()
        } finally {
            store.release.complete(Unit)
            server.close()
            db.close()
        }
    }

    @Test fun saveAuthPredicateIsCheckedInsideActualDataStoreEdit() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GatedStore()
        val prefs = UserPreferencesManager(context, store)
        var current = true
        store.pauseNext.set(true)
        val pending = async {
            prefs.saveAuthIfCurrent("fixture-a", "101", "2026", "1", isCurrent = { current })
        }
        withTimeout(5_000) { store.entered.await() }
        current = false
        store.release.complete(Unit)
        assertFalse(withTimeout(5_000) { pending.await() })
        assertTrue(prefs.preferencesFlow.first().studentId.isEmpty())
    }
}
