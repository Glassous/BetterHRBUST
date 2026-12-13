package com.glassous.betterhrbust

import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.sync.AcademicSyncManager
import org.junit.Assert.*
import org.junit.Test

class SyncVerificationTest {
    private val login = AppPreferences(username = "student-a", studentId = "101", lastLoginAt = 1L)

    @Test fun onlyTheSameLoginCanBeDeduplicated() {
        assertTrue(AcademicSyncManager.sameLogin(login, login.copy(term = "1")))
        assertFalse(AcademicSyncManager.sameLogin(login, login.copy(lastLoginAt = 2L)))
        assertFalse(AcademicSyncManager.sameLogin(login, login.copy(username = "student-b")))
        assertFalse(AcademicSyncManager.sameLogin(login, login.copy(studentId = "202")))
        assertFalse(AcademicSyncManager.sameLogin(login, null))
    }

    @Test fun remoteMismatchBlocksRefreshButMissingContextPreservesOtherEndpoints() {
        assertTrue(AcademicSyncManager.matchesSession(login, login, "101"))
        assertTrue(AcademicSyncManager.matchesSession(login, login, null))
        assertFalse(AcademicSyncManager.matchesSession(login, login, "202"))
    }

    @Test(expected = AccountSwitchedException::class)
    fun staleRemoteResponseMustNotExpireANewerLogin() {
        AcademicSyncManager.matchesSession(login, login.copy(lastLoginAt = 2L), "202")
    }

    @Test fun onlyFreshResultsCountAsCompleteSync() {
        assertTrue(AcademicSyncManager.wasFullyRefreshed(listOf(Resource.Success("课表"), Resource.Success(emptyList<String>()), 6)))
        assertFalse(AcademicSyncManager.wasFullyRefreshed(listOf(Resource.Success("旧课表", isOfflineCache = true), Resource.Success("成绩"), 6)))
        assertFalse(AcademicSyncManager.wasFullyRefreshed(listOf(Resource.Error("HTTP 502"), Resource.Success("成绩"), 6)))
    }
}
