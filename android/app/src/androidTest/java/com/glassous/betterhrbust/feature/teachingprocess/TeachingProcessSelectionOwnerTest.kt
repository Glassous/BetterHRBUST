package com.glassous.betterhrbust.feature.teachingprocess

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class TeachingProcessSelectionOwnerTest {
    @Test fun sameAccountRetainsSelectionAndAnotherAccountCannotInheritOrOverwriteIt() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val file=File(context.cacheDir,"teaching-process-owner-${System.nanoTime()}.preferences_pb")
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
        val store=PreferenceDataStoreFactory.create(scope=scope,produceFile={file})
        val prefs=UserPreferencesManager(context,store)
        try {
            prefs.saveAuth("ownerA","101","2026","2")
            val first=prefs.preferencesFlow.first()
            prefs.setTeachingProcessClass("示例A","西区",expected=first)
            delay(10)
            prefs.saveAuth("ownerA","101","2026","2")
            val second=prefs.preferencesFlow.first()
            assertEquals("示例A",second.teachingProcessClass)
            assertEquals("西区",second.teachingProcessCampus)
            assertNotEquals(first.lastLoginAt,second.lastLoginAt)
            prefs.setTeachingProcessClass("旧轮次","南区",expected=first)
            assertEquals("示例A",prefs.preferencesFlow.first().teachingProcessClass)
            prefs.saveAuth("ownerB","202","2026","2")
            val third=prefs.preferencesFlow.first()
            assertEquals("",third.teachingProcessClass)
            assertEquals("",third.teachingProcessCampus)
            prefs.setTeachingProcessClass("迟到A","西区",expected=second)
            assertEquals("",prefs.preferencesFlow.first().teachingProcessClass)
            prefs.setTeachingProcessClass("示例B","南区",expected=third)
            assertEquals("示例B",prefs.preferencesFlow.first().teachingProcessClass)
        } finally {
            scope.cancel()
            scope.coroutineContext[Job]?.join()
            file.delete()
        }
    }
}
