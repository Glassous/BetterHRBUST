package com.glassous.betterhrbust

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.core.database.AppDatabase
import com.glassous.betterhrbust.core.database.NoticeEntity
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

@RunWith(AndroidJUnit4::class)
class CalendarDataIntegrityDeviceTest {
    @Test fun staleSemesterAndInvalidWeekCannotPartiallyOverwriteWeekData() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "calendar-prefs-${System.nanoTime()}.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        val prefs = UserPreferencesManager(context, store)
        try {
            prefs.saveAuth("fixture-a", "101", "2042", "1")
            val old = prefs.preferencesFlow.first()
            assertTrue(prefs.setCurrentWeek(6, expected = old, teachingWeeks = 20))
            assertFalse(prefs.setCurrentWeek(25, expected = old, teachingWeeks = 19))
            assertEquals(20, prefs.preferencesFlow.first().semesterTeachingWeeks)
            assertEquals(6, prefs.preferencesFlow.first().currentWeek)
            prefs.updateSemester("2042", "2", old)
            val current = prefs.preferencesFlow.first()
            assertFalse(prefs.setCurrentWeek(6, expected = old, teachingWeeks = 20))
            assertTrue(prefs.preferencesFlow.first().currentWeekReferenceDate.isBlank())
            assertFalse(prefs.preferencesFlow.first().calendarWeekCountKnown)
            assertTrue(prefs.setCurrentWeek(1, expected = current, teachingWeeks = 19))
            assertEquals(1, prefs.preferencesFlow.first().currentWeek)
            assertEquals(19, prefs.preferencesFlow.first().semesterTeachingWeeks)
        } finally {
            scope.cancel()
            file.delete()
        }
    }

    @Test fun outdatedNoticeCannotMutateRoomAfterIdentityChanges() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "calendar-room-${System.nanoTime()}.preferences_pb")
        val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = storeScope, produceFile = { file })
        val prefs = UserPreferencesManager(context, store)
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 8_000 }
        val arrived = CountDownLatch(1)
        val send = CountDownLatch(1)
        val sent = CompletableDeferred<Unit>()
        val held = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        try {
            prefs.saveAuth("fixture-a", "101", "2026", "2")
            val old = NoticeEntity("old", "Fixture old", "Fixture old", "", true)
            db.noticeDao().insertAll(listOf(old))
            val repo = AcademicRepository(AcademicHttpClient(baseUrl = "http://127.0.0.1:${server.localPort}/academic/"), db, prefs)
            val http = launch(Dispatchers.IO) {
                server.accept().use { socket ->
                    socket.soTimeout = 7_000
                    val reader = socket.getInputStream().bufferedReader()
                    assertTrue(reader.readLine().orEmpty().contains("calendarinfo/viewCalendarInfo.do"))
                    while (reader.readLine()?.isNotEmpty() == true) {}
                    arrived.countDown()
                    check(send.await(7, TimeUnit.SECONDS))
                    val body = "<div id='textwrapper'><p>Fixture replacement</p></div>".toByteArray(Charsets.UTF_8)
                    socket.getOutputStream().apply {
                        write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                            "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray())
                        write(body)
                        flush()
                    }
                    sent.complete(Unit)
                }
            }
            val stale = async { runCatching { repo.getNotices(forceRefresh = true).last() } }
            assertTrue(withContext(Dispatchers.IO) { arrived.await(5, TimeUnit.SECONDS) })
            val holder = launch {
                db.withTransaction {
                    held.complete(Unit)
                    release.await()
                }
            }
            withTimeout(5_000) { held.await() }
            send.countDown()
            withTimeout(5_000) { sent.await() }
            prefs.saveAuth("fixture-b", "102", "2026", "2")
            release.complete(Unit)
            assertTrue(withTimeout(8_000) { stale.await() }.exceptionOrNull() is AccountSwitchedException)
            holder.join()
            http.join()
            assertEquals(listOf(old), db.noticeDao().getNoticesOnce())
        } finally {
            send.countDown()
            release.complete(Unit)
            server.close()
            db.close()
            storeScope.cancel()
            file.delete()
        }
    }
}
