package com.glassous.betterhrbust

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.core.database.AppDatabase
import com.glassous.betterhrbust.core.database.ScoreEntity
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.data.repository.AcademicRepository
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Real Room transaction queue, separate preferences and a loopback score result. */
@RunWith(AndroidJUnit4::class)
class PrivateCacheCommitDeviceTest {
    @Test fun queuedOldScoreWriteCannotReplaceReloginCache() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "cache-commit-${System.nanoTime()}.preferences_pb")
        val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = storeScope, produceFile = { file })
        val prefs = UserPreferencesManager(context, store)
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val requested = CountDownLatch(1)
        val send = CountDownLatch(1)
        val sent = CompletableDeferred<Unit>()
        val transactionHeld = CompletableDeferred<Unit>()
        val releaseTransaction = CompletableDeferred<Unit>()
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 8_000 }
        try {
            prefs.saveAuth("fixture-a", "101", "2026", "1")
            val original = prefs.preferencesFlow.first()
            val repo = AcademicRepository(AcademicHttpClient(baseUrl = "http://127.0.0.1:${server.localPort}/academic/"), db, prefs)
            val http = launch(Dispatchers.IO) {
                server.accept().use { socket ->
                    socket.soTimeout = 7_000
                    val reader = socket.getInputStream().bufferedReader()
                    assertTrue(reader.readLine().orEmpty().contains("studentOwnScore.do"))
                    while (reader.readLine()?.isNotEmpty() == true) {}
                    requested.countDown()
                    check(send.await(7_000, TimeUnit.MILLISECONDS))
                    val html = """<table class="datalist"><tr><th>学年</th><th>学期</th><th>课程号</th><th>课程名</th><th>总评</th><th>学分</th><th>学时</th></tr>
                        <tr><td>2026</td><td>1</td><td>C01</td><td>Fixture</td><td>11</td><td>3</td><td>48</td></tr></table>"""
                    val body = html.toByteArray(Charsets.UTF_8)
                    socket.getOutputStream().apply {
                        write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                            "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray())
                        write(body);flush()
                    }
                    sent.complete(Unit)
                }
            }
            val stale = async { runCatching { repo.getScores("101", forceRefresh = true).last() } }
            assertTrue(withContext(Dispatchers.IO) { requested.await(5, TimeUnit.SECONDS) })
            val holder = launch {
                db.withTransaction {
                    transactionHeld.complete(Unit)
                    releaseTransaction.await()
                    // Newer session's score snapshot occupies the same student key.
                    db.scoreDao().insert(ScoreEntity("101", "{\"fixture_new\":true}"))
                }
            }
            withTimeout(5_000) { transactionHeld.await() }
            send.countDown()
            withTimeout(5_000) { sent.await() }
            // Give the old parser/repository an opportunity to queue its write;
            // the host regression has a deterministic DAO-entry gate as well.
            delay(180)
            prefs.saveAuth("fixture-a", "101", "2026", "1")
            val current = prefs.preferencesFlow.first()
            assertNotEquals(original.lastLoginAt, current.lastLoginAt)
            releaseTransaction.complete(Unit)
            assertTrue(withTimeout(8_000) { stale.await() }.exceptionOrNull() is AccountSwitchedException)
            withTimeout(5_000) { holder.join(); http.join() }
            assertEquals("{\"fixture_new\":true}", db.scoreDao().getScoresOnce("101")?.json)
        } finally {
            send.countDown()
            releaseTransaction.complete(Unit)
            server.close()
            db.close()
            storeScope.cancel()
            file.delete()
        }
    }
}
