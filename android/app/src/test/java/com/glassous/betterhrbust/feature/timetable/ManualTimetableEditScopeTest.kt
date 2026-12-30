package com.glassous.betterhrbust.feature.timetable

import com.glassous.betterhrbust.core.model.CancelledCourseEntry
import com.glassous.betterhrbust.core.model.CustomCourseEntry
import com.glassous.betterhrbust.core.model.RescheduleSourceMatch
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.model.TimetableRescheduleEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ManualTimetableEditScopeTest {
    private val original = ManualTimetableEditScope("synthetic-A", "A-id", 10L, "2026-2")
    private val nextAccount = ManualTimetableEditScope("synthetic-B", "B-id", 20L, "2026-2")
    private val nextSemester = original.copy(semesterId = "2027-1")
    private val relogin = original.copy(loginAt = 30L)

    @Test fun incompleteIdentityNeverAuthorizesAnEdit() {
        assertNull(ManualTimetableEditScope.capture("", "A", 10, "2026-2"))
        assertNull(ManualTimetableEditScope.capture("A", "", 10, "2026-2"))
        assertNull(ManualTimetableEditScope.capture("A", "A-id", 10, null))
        assertFalse(null.matches(null))
    }

    @Test fun restoredDraftCanSaveUnderIdenticalOwnerAndSemester() = runBlocking {
        val saved = Json.encodeToString(original)
        val restored = Json.decodeFromString<ManualTimetableEditScope>(saved)
        val writes = mutableListOf<ManualTimetableEditScope>()
        assertEquals(ManualEditResult.SAVED, runScopedManualTimetableEdit(restored, { original }) {
            writes += it; true
        })
        assertEquals(listOf(original), writes)
    }

    @Test fun restoredDraftCannotWriteToAnotherAccount() = runBlocking {
        var wrote = false
        assertEquals(ManualEditResult.STALE, runScopedManualTimetableEdit(original, { nextAccount }) {
            wrote = true; true
        })
        assertFalse(wrote)
    }

    @Test fun sameStudentNewSemesterRejectsBlankSemesterDraft() = runBlocking {
        val writes = mutableListOf<ManualTimetableEditScope>()
        assertEquals(ManualEditResult.STALE, runScopedManualTimetableEdit(original, { nextSemester }) {
            writes += it; true
        })
        assertTrue(writes.isEmpty())
    }

    @Test fun aToBToAReloginIsStillANewSession() = runBlocking {
        var current = original
        val savedDraftScope = current
        current = nextAccount
        assertFalse(savedDraftScope.matches(current))
        current = relogin
        val writes = mutableListOf<ManualTimetableEditScope>()
        assertEquals(ManualEditResult.STALE, runScopedManualTimetableEdit(savedDraftScope, { current }) {
            writes += it; true
        })
        assertTrue(writes.isEmpty())
    }

    @Test fun missingOwnerFromOldSavedStateCannotBeRebound() = runBlocking {
        var wrote = false
        assertEquals(ManualEditResult.STALE, runScopedManualTimetableEdit(null, { original }) {
            wrote = true; true
        })
        assertFalse(wrote)
    }

    @Test fun schoolScopeChangesDuringPersistenceNeverRedirectTheWriteOrSuccessUi() = runBlocking {
        var current = original
        val writes = mutableListOf<ManualTimetableEditScope>()
        assertEquals(ManualEditResult.SAVED_PREVIOUS_SCOPE, runScopedManualTimetableEdit(original, { current }) {
            current = nextSemester
            writes += it
            true
        })
        assertEquals(listOf(original), writes)
    }

    @Test fun repositoryRefusalNeverBecomesSuccess() = runBlocking {
        assertEquals(ManualEditResult.REJECTED, runScopedManualTimetableEdit(original, { original }) { false })
    }

    @Test fun cancellationBeforeWriteDoesNotCommit() {
        var wrote = false
        try {
            runBlocking {
                runScopedManualTimetableEdit(original, {
                    currentCoroutineContext()[Job]!!.cancel()
                    original
                }) {
                    wrote = true; true
                }
            }
        } catch (_: CancellationException) { }
        assertFalse(wrote)
    }

    @Test fun cancelledAfterWriteDoesNotDeliverAStaleUiSuccess() {
        var written = false
        var delivered = false
        try {
            runBlocking {
                runScopedManualTimetableEdit(original, { original }) {
                    written = true
                    currentCoroutineContext()[Job]!!.cancel()
                    true
                }
                delivered = true
            }
        } catch (_: CancellationException) { }
        assertTrue(written)
        assertFalse(delivered)
    }

    private fun records(semester: String) = TimetableOverridesPayload(
        customCourses = listOf(CustomCourseEntry(id = "same-id", courseName = "synthetic", semesterId = semester)),
        reschedules = listOf(TimetableRescheduleEntry(id = "same-id", sourceMatch = RescheduleSourceMatch(), semesterId = semester)),
        cancelledCourses = listOf(CancelledCourseEntry(id = "same-id", sourceMatch = RescheduleSourceMatch(), semesterId = semester))
    )

    @Test fun existingRecordsAreOnlyEditableInTheirActualSemester() {
        val owns = records(original.semesterId)
        val foreign = records(nextSemester.semesterId)
        for (kind in ManualOverrideKind.entries) {
            assertTrue(owns.canRemoveInScope(kind, "same-id", original))
            assertTrue(owns.canUpsertInScope(kind, "same-id", original))
            assertFalse(foreign.canRemoveInScope(kind, "same-id", original))
            assertFalse(foreign.canUpsertInScope(kind, "same-id", original))
            assertTrue(owns.canUpsertInScope(kind, "new-id", original))
            assertFalse(owns.canRemoveInScope(kind, "missing", original))
        }
    }

    @Test fun duplicateIdentifiersAcrossSemestersCannotDeleteOrOverwriteForeignRecord() {
        val owns = records(original.semesterId)
        val foreign = records(nextSemester.semesterId)
        val duplicate = owns.copy(
            customCourses = owns.customCourses + foreign.customCourses,
            reschedules = owns.reschedules + foreign.reschedules,
            cancelledCourses = owns.cancelledCourses + foreign.cancelledCourses
        )
        for (kind in ManualOverrideKind.entries) {
            assertFalse(duplicate.canRemoveInScope(kind, "same-id", original))
            assertFalse(duplicate.canUpsertInScope(kind, "same-id", original))
        }
    }
}
