package com.glassous.betterhrbust

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ProcessClassOwnershipTest {
    @Test fun changingAccountsRestoresEachRecordAndRejectsQueuedOldSelections() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(ctx.cacheDir, "process-owner-${UUID.randomUUID()}.preferences_pb")
        val job = SupervisorJob()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
        val prefs = UserPreferencesManager(ctx, store)
        try {
            store.edit { it[stringPreferencesKey("teaching_process_class")] = "旧设备数据" }
            val guest = prefs.preferencesFlow.first()
            assertEquals("", guest.teachingProcessClass)
            prefs.setTeachingProcessClass("公开查看的班级", "示例校区", guest)
            prefs.saveAuth("sample-A", "test-internal-A", "2026", "1")
            val a = prefs.preferencesFlow.first()
            assertEquals("", a.teachingProcessClass)
            prefs.setTeachingProcessClass("示例甲班", "西区", a)
            prefs.saveAuth("sample-B", "test-internal-B", "2026", "1")
            val b = prefs.preferencesFlow.first()
            assertEquals("", b.teachingProcessClass)
            prefs.setTeachingProcessClass("延迟的旧选择", "西区", a)
            assertEquals("", prefs.preferencesFlow.first().teachingProcessClass)
            prefs.setTeachingProcessClass("示例乙班", "东区", b)
            prefs.clearSession()
            assertEquals("公开查看的班级", prefs.preferencesFlow.first().teachingProcessClass)
            prefs.saveAuth("sample-A", "test-internal-A", "2026", "1")
            val again = prefs.preferencesFlow.first()
            assertEquals("示例甲班", again.teachingProcessClass)
            assertEquals("西区", again.teachingProcessCampus)
        } finally {
            job.cancelAndJoin()
            file.delete()
        }
    }
}
