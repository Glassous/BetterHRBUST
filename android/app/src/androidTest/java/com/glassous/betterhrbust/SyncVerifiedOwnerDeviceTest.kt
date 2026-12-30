package com.glassous.betterhrbust

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.core.database.AppDatabase
import com.glassous.betterhrbust.core.database.ScoreEntity
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.model.ScoreResult
import com.glassous.betterhrbust.core.model.YearOption
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.core.network.SessionCookieJar
import com.glassous.betterhrbust.data.repository.AcademicRepository
import com.glassous.betterhrbust.data.repository.AuthRepository
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.data.sync.AcademicSyncManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.ConcurrentLinkedQueue

@RunWith(AndroidJUnit4::class)
class SyncVerifiedOwnerDeviceTest {
    @Test fun unverifiedCookieCannotOverwriteLocalScoreCache() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "sync-proof-${System.nanoTime()}.preferences_pb")
        val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = storeScope, produceFile = { file })
        val prefs = UserPreferencesManager(context, store)
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val owner = "fixture-owner"
        val ownerId = "fixture-id"
        val scoreJson = Json.encodeToString(ScoreResult(
            yearOptions = listOf(YearOption("2026", "Fixture owner's existing cache"))
        ))
        val paths = ConcurrentLinkedQueue<String>()
        try {
            prefs.saveAuth(owner, ownerId, "2026", "1")
            db.scoreDao().insert(ScoreEntity(ownerId, scoreJson))
            // Only the local fixture server is used; identity pages are network
            // errors, but a cookie-bound private score endpoint would respond.
            ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 10_000
                val base = "http://127.0.0.1:${server.localPort}/academic/"
                prefs.setAcademicBaseUrl(base)
                val jar = SessionCookieJar().apply { setJSessionId("127.0.0.1", "fixture-cookie") }
                val client = AcademicHttpClient(baseUrl = base, cookieJar = jar)
                val repo = AcademicRepository(client, db, prefs)
                val auth = AuthRepository(client, prefs, db)
                val sync = AcademicSyncManager(repo, prefs, auth)
                val responder = launch(Dispatchers.IO) {
                    while (isActive) {
                        val socket = try { server.accept() } catch (_: java.io.IOException) { break }
                        socket.use {
                            it.soTimeout = 5_000
                            val reader = it.getInputStream().bufferedReader()
                            val path = reader.readLine().orEmpty().substringAfter(' ').substringBefore(' ')
                            paths.add(path.substringBefore('?'))
                            while (reader.readLine()?.isNotEmpty() == true) { }
                            val scoreRequest = path.startsWith("/academic/manager/score/studentOwnScore.do")
                            val html = if (scoreRequest) """
                                <select name='year'><option value='2099'>unverified fixture</option></select>
                                <table class='datalist'><tr><th>学年</th><th>学期</th><th>课程号</th>
                                <th>课程名</th><th>总评</th><th>学分</th></tr>
                                <tr><td>2099</td><td>1</td><td>OTHER</td>
                                <td>Other fixture's score</td><td>99</td><td>3</td></tr></table>
                            """.trimIndent() else "fixture identity endpoint unavailable"
                            val body = html.toByteArray(Charsets.UTF_8)
                            val status = if (scoreRequest) "200 OK" else "503 Unavailable"
                            it.getOutputStream().apply {
                                write(("HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\n" +
                                    "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray())
                                write(body); flush()
                            }
                        }
                    }
                }
                try {
                    val outcome = withTimeout(20_000) { sync.syncAll(manual = true) }
                    assertFalse(outcome.success)
                    assertFalse(outcome.expired)
                    assertEquals("", prefs.preferencesFlow.first().lastFullSyncDate)
                    assertEquals("只请求实际身份核验接口，不请求会话绑定的数据",
                        setOf("/academic/showPersonalInfo.do",
                            "/academic/student/currcourse/currcourse.jsdo",
                            "/academic/student/studentinfo/studentInfoModifyIndex.do"),
                        paths.toSet())
                    assertEquals(scoreJson, db.scoreDao().getScoresOnce(ownerId)?.json)
                    val cache = repo.getScores(ownerId, cacheOnly = true).last()
                    assertTrue(cache is Resource.Success && cache.isOfflineCache)
                } finally {
                    server.close()
                    responder.cancelAndJoin()
                }
            }
        } finally {
            db.close()
            storeScope.cancel()
            storeScope.coroutineContext[Job]?.join()
            file.delete()
        }
    }
}
