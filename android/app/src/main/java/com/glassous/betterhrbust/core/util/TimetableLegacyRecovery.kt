package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import java.time.LocalDate

enum class LegacyTimetableKind(val title: String) {
    CUSTOM("自建 / 实验课"), RESCHEDULE("临时调课"), CANCELLED("停课")
}

data class LegacyTimetableItem(
    val kind: LegacyTimetableKind,
    val id: String,
    val courseName: String,
    val detail: String
)

/** Freeze the original account, login generation and verified teaching semester for explicit recovery. */
data class LegacyTimetableScope(val account: String, val studentId: String, val loginAt: Long, val semesterId: String) {
    companion object {
        fun capture(account: String, profileAccount: String, studentId: String, loginAt: Long,
                    year: String, term: String, realm: String, lastFullSyncDate: String,
                    today: LocalDate): LegacyTimetableScope? {
            if (account.isBlank() || account != profileAccount || studentId.isBlank() || loginAt <= 0L) return null
            if (realm !in setOf("direct", "atrust")) return null
            val id = SchoolCalendar.normalizeSemesterId(year, term) ?: return null
            val current = SchoolCalendar.semesterOn(today)
            if (current != null) {
                if (SchoolCalendar.semesterIdOf(current.label) != id) return null
            } else if (lastFullSyncDate != today.toString()) {
                // Unknown calendar: only a verified full sync on this date may establish the term.
                return null
            }
            return LegacyTimetableScope(account, studentId, loginAt, id)
        }
    }
}

object TimetableLegacyRecovery {
    fun pending(payload: TimetableOverridesPayload): List<LegacyTimetableItem> =
        (payload.customCourses.filter { it.semesterId.isBlank() }.map {
            LegacyTimetableItem(LegacyTimetableKind.CUSTOM, it.id, it.courseName,
                "第 ${it.week} 周 · 周${it.day} · ${it.location.ifBlank { "地点待定" }}")
        } + payload.reschedules.filter { it.semesterId.isBlank() }.map {
            val targetWeek = it.targetWeek.takeIf { week -> week > 0 } ?: it.week
            LegacyTimetableItem(LegacyTimetableKind.RESCHEDULE, it.id, it.sourceMatch.courseName,
                "第 ${it.week} 周 → 第 $targetWeek 周 · 周${it.targetDay} 第${it.targetCombineSection}大节")
        } + payload.cancelledCourses.filter { it.semesterId.isBlank() }.map {
            LegacyTimetableItem(LegacyTimetableKind.CANCELLED, it.id, it.sourceMatch.courseName, "第 ${it.week} 周")
        }).distinctBy { it.kind to it.id }

    /** Only the selected old record receives a term. Other terms and old records remain untouched. */
    fun adopt(payload: TimetableOverridesPayload, item: LegacyTimetableItem,
              scope: LegacyTimetableScope): TimetableOverridesPayload? {
        if (!scope.semesterId.matches(Regex("[0-9]{4}-[12]")) || item.id.isBlank()) return null
        if (pending(payload).none { it == item }) return null // the displayed record changed in the meantime
        return when (item.kind) {
            LegacyTimetableKind.CUSTOM -> {
                val items = payload.customCourses
                val targets = items.withIndex().filter { it.value.id == item.id && it.value.semesterId.isBlank() }
                if (targets.size != 1 || items.any { it.id == item.id && it.semesterId == scope.semesterId }) null
                else payload.copy(customCourses = items.mapIndexed { i, record ->
                    if (i == targets.single().index) record.copy(semesterId = scope.semesterId) else record
                })
            }
            LegacyTimetableKind.RESCHEDULE -> {
                val items = payload.reschedules
                val targets = items.withIndex().filter { it.value.id == item.id && it.value.semesterId.isBlank() }
                if (targets.size != 1 || items.any { it.id == item.id && it.semesterId == scope.semesterId }) null
                else payload.copy(reschedules = items.mapIndexed { i, record ->
                    if (i == targets.single().index) record.copy(semesterId = scope.semesterId) else record
                })
            }
            LegacyTimetableKind.CANCELLED -> {
                val items = payload.cancelledCourses
                val targets = items.withIndex().filter { it.value.id == item.id && it.value.semesterId.isBlank() }
                if (targets.size != 1 || items.any { it.id == item.id && it.semesterId == scope.semesterId }) null
                else payload.copy(cancelledCourses = items.mapIndexed { i, record ->
                    if (i == targets.single().index) record.copy(semesterId = scope.semesterId) else record
                })
            }
        }
    }
}
