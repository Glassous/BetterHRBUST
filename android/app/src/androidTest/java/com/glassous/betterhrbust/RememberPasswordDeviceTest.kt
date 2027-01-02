package com.glassous.betterhrbust

import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.feature.auth.AcademicLoginFields
import com.glassous.betterhrbust.feature.auth.rememberAcademicLoginFields
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RememberPasswordDeviceTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun delayedPreferencesAndAccountEditsRespectTheUsersChoice() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val job = SupervisorJob()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            folder.root.resolve("fixture.preferences_pb")
        }
        val manager = UserPreferencesManager(store)
        val prefs = mutableStateOf<AppPreferences?>(null)
        val latest = MutableStateFlow<AcademicLoginFields?>(null)
        suspend fun waitFor(predicate: (AcademicLoginFields) -> Boolean): AcademicLoginFields =
            withTimeout(8_000) { latest.first { it != null && predicate(it) }!! }

        try {
            manager.saveAuthIfCurrent("alpha", "id-alpha", "2026", "2",
                passwordToRemember = "fixture", isCurrent = { true })
            manager.clearSession()
            val saved = manager.preferencesFlow.first()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent {
                        val fields = rememberAcademicLoginFields(prefs.value, manager)
                        SideEffect { latest.value = fields }
                    }
                }
                val blank = waitFor { it.username.isEmpty() }
                instrumentation.runOnMainSync { blank.changeRemember(true) }
                val checked = waitFor { it.rememberPassword }
                instrumentation.runOnMainSync { checked.changeUsername("1") }
                val typed = waitFor { it.username == "1" }
                assertTrue(typed.rememberPassword)
                instrumentation.runOnMainSync { typed.changeUsername("") }
                val cleared = waitFor { it.username.isEmpty() && !it.rememberPassword }
                instrumentation.runOnMainSync { cleared.changeUsername("alpha") }
                prefs.value = saved.copy(savedCredential = "")
                waitFor { it.username == "alpha" && !it.rememberPassword }
                prefs.value = saved
                val restored = waitFor { it.rememberPassword && it.password == "fixture" }
                instrumentation.runOnMainSync { restored.changeUsername("beta") }
                val other = waitFor { it.username == "beta" }
                assertFalse(other.rememberPassword)
                assertTrue(other.password.isEmpty())
                instrumentation.runOnMainSync { other.changeUsername("alpha") }
                val original = waitFor { it.username == "alpha" && it.password == "fixture" }
                instrumentation.runOnMainSync { original.changePassword("") }
                val latestBeforeRefresh = waitFor { it.password.isEmpty() }
                prefs.value = saved.copy(offlineMode = !saved.offlineMode)
                val edited = waitFor { it !== latestBeforeRefresh && it.password.isEmpty() }
                instrumentation.runOnMainSync { edited.changeRemember(false) }
                waitFor { !it.rememberPassword }
                withTimeout(5_000) { manager.preferencesFlow.first { it.savedCredential.isEmpty() } }
                assertTrue(manager.preferencesFlow.first().savedCredential.isEmpty())
            }
        } finally {
            job.cancelAndJoin()
        }
    }
}
