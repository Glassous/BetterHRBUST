package com.glassous.betterhrbust

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassous.betterhrbust.core.database.AppDatabase
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.core.network.SessionCookieJar
import com.glassous.betterhrbust.data.repository.AuthRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SessionStatePersistenceDeviceTest {

    private class Gate(val delayedValue: Boolean) {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        val otherStarted = CompletableDeferred<Unit>()
        val otherFinished = CompletableDeferred<Unit>()
    }

    /**
     * Uses the actual UserPreferencesManager edit functions. The fixture delays
     * arrival at the serial DataStore transaction (not an already-committed edit)
     * to reproduce the two IO coroutines' different scheduling orders.
     */
    private class GatedStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        private val mutex = Mutex()
        override val data: Flow<Preferences> = state
        @Volatile var gate: Gate? = null

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val active = gate
            if (active == null) return mutex.withLock { transform(state.value).also { state.value = it } }
            val before = state.value
            val preview = transform(before)
            val keys = before.asMap().keys + preview.asMap().keys
            val changed = keys.filter { k -> before.asMap()[k] != preview.asMap()[k] }.toSet()
            val key = booleanPreferencesKey("session_expired")
            // No-op status recovery can occur while the earlier expiry is blocked.
            val statusEdit = changed.isEmpty() || changed == setOf(key)
            val delayed = (preview[key] ?: false) == active.delayedValue
            if (statusEdit) {
                if (delayed) {
                    active.started.complete(Unit)
                    active.release.await()
                } else active.otherStarted.complete(Unit)
            }
            val result = mutex.withLock { transform(state.value).also { state.value = it } }
            if (statusEdit) {
                if (delayed) active.finished.complete(Unit) else active.otherFinished.complete(Unit)
            }
            return result
        }
    }

    @Test fun delayedExpiryDoesNotOverwriteRecovery() = runBlocking { checkLatest(first = true) }

    @Test fun delayedRecoveryDoesNotOverwriteExpiry() = runBlocking { checkLatest(first = false) }

    private suspend fun checkLatest(first: Boolean) = coroutineScope {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GatedStore()
        val prefs = UserPreferencesManager(context, store)
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val gate = Gate(first)
        val base = "http://127.0.0.1:9999/academic/" // cookie check only; no network
        try {
            prefs.saveAuth("fixture-owner", "fixture-id", "2026", "1")
            prefs.setAcademicBaseUrl(base)
            prefs.setSessionState(true)
            val jar = SessionCookieJar().apply { setJSessionId("127.0.0.1", "fixture") }
            val auth = AuthRepository(AcademicHttpClient(cookieJar = jar, baseUrl = base), prefs, db)
            withTimeout(5_000) { while (!auth.isSessionExpired.value) delay(10) }
            if (first) {
                auth.markSessionExpired(false)
                withTimeout(5_000) { prefs.preferencesFlow.first { !it.sessionExpired } }
            }
            store.gate = gate
            auth.markSessionExpired(first)
            withTimeout(5_000) { gate.started.await() }
            auth.markSessionExpired(!first)
            assertEquals(!first, auth.isSessionExpired.value)
            if (withTimeoutOrNull(250) { gate.otherStarted.await() } != null) {
                withTimeout(5_000) { gate.otherFinished.await() }
            }
            gate.release.complete(Unit)
            withTimeout(5_000) { gate.finished.await(); gate.otherFinished.await() }
            assertEquals(!first, prefs.preferencesFlow.first().sessionExpired)
            assertEquals(!first, auth.isSessionExpired.value)
        } finally {
            gate.release.complete(Unit)
            db.close()
        }
    }
}
