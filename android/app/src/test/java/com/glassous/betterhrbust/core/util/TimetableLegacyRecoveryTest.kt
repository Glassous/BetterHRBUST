package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.*
import com.glassous.betterhrbust.core.parser.AcademicParsers
import java.io.File
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class TimetableLegacyRecoveryTest {
    @Serializable private data class Cases(val cases: List<Case>)
    @Serializable private data class Case(
        val name: String, val account: String, val profile: String, val studentId: String,
        val year: String, val term: String, val date: String, val expected: Boolean,
        val start: String? = null, val through: String? = null
    )

    private fun rootFile(path: String): File = listOf(File(path), File("../../$path"), File("../$path"))
        .firstOrNull { it.isFile } ?: error("missing fixture $path")

    @Test fun sharedTermScopeCases() {
        val fixture = Json { ignoreUnknownKeys = true }.decodeFromString<Cases>(
            rootFile("shared/testdata/academic-term-scope.json").readText())
        fixture.cases.forEach { item ->
            val actual = LegacyTimetableScope.capture(item.account, item.profile, item.studentId, 10L,
                item.year, item.term, "direct", item.date, LocalDate.parse(item.date))
            assertEquals(item.name, item.expected, actual != null)
        }
        assertNull(LegacyTimetableScope.capture("a", "a", "101", 10L, "48", "1", "direct",
            "2028-02-28", LocalDate.parse("2028-03-01")))
        assertNull(LegacyTimetableScope.capture("a", "a", "101", 10L, "46", "2", "custom",
            "2026-12-30", LocalDate.parse("2026-12-30")))
    }

    private fun grid(rows: Int, broken: Boolean = false, merged: Boolean = false): String = buildString {
        append("<table id='timetable'>")
        for (row in 1..rows) {
            append("<tr class='infolist_hr_common'><th>节次</th>")
            for (day in 1..7) {
                val id = if (broken && row == rows && day == 7) 6 else day
                val span = if (merged && row == 1 && day == 1) " colspan='2'" else ""
                append("<td id='$id-$row'$span>&nbsp;</td>")
            }
            append("</tr>")
        }
        append("</table>")
    }

    @Test fun verifiesRealGridAndRejectsIncompleteResponse() {
        val real = rootFile("android/app/src/test/resources/fixtures/0032-timetable.student.html").readText()
        assertTrue(AcademicParsers.parseTimetable(real).completeGrid)
        assertTrue(AcademicParsers.parseTimetable(grid(6)).completeGrid)
        assertFalse(AcademicParsers.parseTimetable(grid(5)).completeGrid)
        assertFalse(AcademicParsers.parseTimetable(grid(6, broken = true)).completeGrid)
        assertFalse(AcademicParsers.parseTimetable(grid(6, merged = true)).completeGrid)
        assertFalse(AcademicParsers.parseTimetable("<form>login</form>").completeGrid)
        assertFalse(Json.decodeFromString<TimetableResult>("{}").completeGrid)
    }

    private val scope = LegacyTimetableScope("a", "101", 10L, "2026-2")
    private val old = CustomCourseEntry(id = "same", courseName = "旧实验", note = "原备注", createdAt = 1L)
    private val previous = old.copy(semesterId = "2026-1", courseName = "上一学期")
    private val source = RescheduleSourceMatch(courseName = "离散数学", originDay = 2, originCombineSection = 3)
    private val original = TimetableOverridesPayload(
        customCourses = listOf(previous, old),
        reschedules = listOf(TimetableRescheduleEntry(id = "move", sourceMatch = source, targetDay = 3)),
        cancelledCourses = listOf(CancelledCourseEntry(id = "cancel", sourceMatch = source))
    )

    @Test fun restoreAllThreeKindsOneAtATimeAndKeepOtherTerms() {
        var payload = original
        val items = TimetableLegacyRecovery.pending(payload)
        assertEquals(3, items.size)
        // Same projection used by phone, widget and Wear's phone-generated data.
        assertTrue(TimetableOverrides.scopeToSemester(payload, scope.semesterId).customCourses.isEmpty())
        payload = TimetableLegacyRecovery.adopt(payload, items.first(), scope)!!
        assertEquals(listOf(previous, old.copy(semesterId = scope.semesterId)), payload.customCourses)
        assertEquals(listOf(old.copy(semesterId = scope.semesterId)),
            TimetableOverrides.scopeToSemester(payload, scope.semesterId).customCourses)
        assertEquals(2, TimetableLegacyRecovery.pending(payload).size)
        assertNull(TimetableLegacyRecovery.adopt(payload, items.first(), scope))
        payload = TimetableLegacyRecovery.adopt(payload, items[1], scope)!!
        assertEquals(original.reschedules.single().copy(semesterId = scope.semesterId), payload.reschedules.single())
        payload = TimetableLegacyRecovery.adopt(payload, items[2], scope)!!
        assertEquals(original.cancelledCourses.single().copy(semesterId = scope.semesterId), payload.cancelledCourses.single())
        assertTrue(TimetableLegacyRecovery.pending(payload).isEmpty())
        assertEquals(listOf(previous), TimetableOverrides.scopeToSemester(payload, "2026-1").customCourses)
        assertEquals(payload, Json.decodeFromString<TimetableOverridesPayload>(Json.encodeToString(TimetableOverridesPayload.serializer(), payload)))
    }

    @Test fun rejectsAmbiguousOrChangedOldRecordWithoutOverwriting() {
        val item = TimetableLegacyRecovery.pending(original).first()
        assertNull(TimetableLegacyRecovery.adopt(original.copy(customCourses = listOf(old, old.copy(courseName = "重复旧记录"))), item, scope))
        assertNull(TimetableLegacyRecovery.adopt(original.copy(customCourses = listOf(old, old.copy(semesterId = scope.semesterId))), item, scope))
        assertNull(TimetableLegacyRecovery.adopt(original.copy(customCourses = listOf(old.copy(courseName = "已变化"))), item, scope))
        assertNull(TimetableLegacyRecovery.adopt(original, item, scope.copy(semesterId = "")))
    }
}
