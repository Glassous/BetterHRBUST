package com.glassous.betterhrbust

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SavedLoginPersistenceTest {
    @get:Rule val folder = TemporaryFolder()

    // Close the actual file-backed DataStore before each reopen, avoiding cached values.
    private suspend fun withStore(block: suspend (UserPreferencesManager) -> Unit) {
        val job = SupervisorJob()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            folder.root.resolve("fixture.preferences_pb")
        }
        try {
            block(UserPreferencesManager(store))
        } finally {
            job.cancelAndJoin()
        }
    }

    private suspend fun UserPreferencesManager.commit(account: String, remember: Boolean) {
        assertTrue(saveAuthIfCurrent(account, "id-$account", "2026", "2",
            passwordToRemember = if (remember) "fixture-$account" else null, isCurrent = { true }))
    }

    @Test fun rememberedLoginSurvivesReopenAndSignOut() = runBlocking {
        withStore { it.commit("alpha", remember = true) }
        withStore { manager ->
            manager.purgeLegacySavedPassword()
            val state = manager.preferencesFlow.first()
            assertEquals("id-alpha", state.studentId)
            assertEquals("fixture-alpha", UserPreferencesManager.resolveSavedPassword("alpha", state.savedCredential))
            manager.clearSession()
        }
        withStore { manager ->
            val state = manager.preferencesFlow.first()
            assertTrue(state.studentId.isEmpty())
            assertEquals("alpha", state.username)
            assertEquals("fixture-alpha", UserPreferencesManager.resolveSavedPassword("alpha", state.savedCredential))
            assertNull(UserPreferencesManager.resolveSavedPassword("beta", state.savedCredential))
        }
    }

    @Test fun uncheckedLoginRemovesPreviousChoiceInSameCommit() = runBlocking {
        withStore { it.commit("alpha", remember = true) }
        withStore { it.commit("alpha", remember = false) }
        withStore { manager ->
            val state = manager.preferencesFlow.first()
            assertEquals("id-alpha", state.studentId)
            assertTrue(state.savedCredential.isEmpty())
        }
    }

    @Test fun staleLoginAndLateUncheckCannotClearNewAccount() = runBlocking {
        withStore { manager ->
            manager.commit("alpha", remember = true)
            val previous = manager.preferencesFlow.first()
            manager.commit("beta", remember = true)
            manager.clearSavedCredential(previous)
            assertFalse(manager.saveAuthIfCurrent("alpha", "old", "2026", "2", isCurrent = { false }))
        }
        withStore { manager ->
            val state = manager.preferencesFlow.first()
            assertEquals("beta", state.username)
            assertNull(UserPreferencesManager.resolveSavedPassword("alpha", state.savedCredential))
            assertEquals("fixture-beta", UserPreferencesManager.resolveSavedPassword("beta", state.savedCredential))
            manager.clearSavedCredential(state)
        }
        withStore { assertTrue(it.preferencesFlow.first().savedCredential.isEmpty()) }
    }
}
