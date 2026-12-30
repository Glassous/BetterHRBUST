package com.glassous.betterhrbust

import android.database.sqlite.SQLiteDatabase
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.core.database.AppDatabase
import com.glassous.betterhrbust.core.database.ExamEntity
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.data.repository.AcademicRepository
import com.glassous.betterhrbust.data.repository.Resource
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.last
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket

@RunWith(AndroidJUnit4::class)
class ExamHistoryCompletenessDeviceTest {
    @Test fun migrationFromFivePreservesExamRowsAndMarksLegacyCoverageUnknown() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "exam-history-migration-${System.nanoTime()}.db"
        fun open() = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(
            AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4,
            AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6
        ).build()
        val fixture = ExamEntity("fixture", "[{\"legacy\":true}]", updatedAt = 123456, historyComplete = true)
        try {
            val initial = open()
            try { initial.examDao().insert(fixture) } finally { initial.close() }
            // Build the exact v5 exam table shape from the current test DB.
            // Other v5 entities are unchanged by this migration.
            SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { old ->
                old.beginTransaction()
                try {
                    old.execSQL("ALTER TABLE exam_cache RENAME TO exam_cache_v6")
                    old.execSQL("CREATE TABLE exam_cache (studentId TEXT NOT NULL PRIMARY KEY, json TEXT NOT NULL, updatedAt INTEGER NOT NULL)")
                    old.execSQL("INSERT INTO exam_cache(studentId,json,updatedAt) SELECT studentId,json,updatedAt FROM exam_cache_v6")
                    old.execSQL("DROP TABLE exam_cache_v6")
                    old.version = 5
                    old.setTransactionSuccessful()
                } finally {
                    old.endTransaction()
                }
            }
            val migrated = open()
            try {
                val stored = migrated.examDao().getExamsOnce("fixture")
                assertEquals(fixture.studentId, stored?.studentId)
                assertEquals(fixture.json, stored?.json)
                assertEquals(fixture.updatedAt, stored?.updatedAt)
                assertNull(stored?.historyComplete)
                migrated.examDao().insert(fixture.copy(historyComplete = false))
                assertEquals(false, migrated.examDao().getExamsOnce("fixture")?.historyComplete)
            } finally { migrated.close() }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun partialRecentRowsSurviveProcessLocalReadWithoutDestroyingHistory() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val file = File(context.cacheDir, "exam-history-${System.nanoTime()}.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        val prefs = UserPreferencesManager(context, store)
        val server = ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 8_000 }
        try {
            prefs.saveAuth("fixture-account", "101", "2026", "2")
            val old = ExamItem("OLD", "Fixture history", "2025-07-01 08:10--09:50", "A", "正常考试")
            db.examDao().insert(ExamEntity("101", Json.encodeToString(listOf(old)), historyComplete = true))
            val repo = AcademicRepository(AcademicHttpClient(baseUrl = "http://127.0.0.1:${server.localPort}/academic/"), db, prefs)
            val serverJob = launch(Dispatchers.IO) {
                repeat(2) { number ->
                    server.accept().use { socket ->
                        socket.soTimeout = 7_000
                        val reader = socket.getInputStream().bufferedReader()
                        val request = reader.readLine().orEmpty()
                        assertTrue(request.contains(if (number == 0) "studentQueryAllExam.do" else "student/exam/index.jsdo"))
                        while (reader.readLine()?.isNotEmpty() == true) {}
                        val html = if (number == 0) "<html>系统维护中</html>" else
                            "<table class='infolist_tab'><tr><th>课程号</th><th>课程名称</th><th>考试时间</th><th>考试地点</th><th>考试性质</th></tr><tr><td>NEW</td><td>Fixture new</td><td>2026-12-25 08:10--09:50</td><td>B</td><td>正常考试</td></tr></table>"
                        val bytes = html.toByteArray(Charsets.UTF_8)
                        socket.getOutputStream().apply {
                            write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                                "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray())
                            write(bytes)
                            flush()
                        }
                    }
                }
            }
            val live = withTimeout(8_000) { repo.getExams("101", forceRefresh = true).last() }
            assertTrue(live is Resource.Success<*> && live.isOfflineCache && live.refreshError != null)
            val stored = db.examDao().getExamsOnce("101")
            assertEquals(false, stored?.historyComplete)
            val offline = repo.getExams("101", cacheOnly = true).last()
            assertTrue(offline is Resource.Success<*> && offline.refreshError != null)
            val cached = offline as Resource.Success<List<ExamItem>>
            assertEquals(setOf("OLD", "NEW"), cached.data.map { it.courseId }.toSet())
            serverJob.join()
        } finally {
            server.close()
            db.close()
            scope.cancel()
            file.delete()
        }
    }
}
