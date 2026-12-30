package com.glassous.betterhrbust.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InterfacePalettePersistenceTest {
    @Test fun choiceSurvivesReopenAndDoesNotMutateScenicOrNightSettings() = runBlocking {
        // Never touch the active application's DataStore.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "palette-${UUID.randomUUID()}.preferences_pb")
        val key = stringPreferencesKey("interface_palette")
        var parent = SupervisorJob()
        fun open() = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + parent)) { file }
        try {
            var store = open()
            var manager = UserPreferencesManager(context, store)
            manager.setDarkTheme("dark")
            manager.setLandscape(Landscape.FOREST)
            manager.setLandscapeMonet(true)
            manager.setInterfacePalette(InterfacePalette.SAND)
            assertEquals("sand", store.data.first()[key])
            parent.cancelAndJoin()
            parent = SupervisorJob()
            store = open()
            manager = UserPreferencesManager(context, store)
            val persisted = manager.preferencesFlow.first()
            assertEquals(InterfacePalette.SAND, persisted.interfacePalette)
            assertEquals(true, persisted.darkTheme)
            assertEquals(Landscape.FOREST, persisted.landscape)
            assertTrue(persisted.landscapeMonet)
            store.edit { it[key] = "obsolete-name" }
            assertEquals(InterfacePalette.DEFAULT, manager.preferencesFlow.first().interfacePalette)
            manager.setInterfacePalette(InterfacePalette.FOREST)
            manager.setInterfacePalette(InterfacePalette.DEFAULT)
            assertNull(store.data.first()[key])
            manager.setInterfacePalette(InterfacePalette.ROSE)
            manager.replaceAvatar(file = null, resetAll = true)
            assertNull(store.data.first()[key])
            assertEquals(true, manager.preferencesFlow.first().darkTheme)
        } finally {
            parent.cancelAndJoin()
            file.delete()
        }
    }
}
