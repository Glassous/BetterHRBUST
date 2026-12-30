package com.glassous.betterhrbust.feature.timetable

import kotlinx.serialization.Serializable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload

/** 以打开编辑界面时的数据归属为准，不能用保存时的新账号或新学期重新解释草稿。 */
@Serializable
internal data class ManualTimetableEditScope(
    val username: String,
    val studentId: String,
    val loginAt: Long,
    val semesterId: String
) {
    companion object {
        fun capture(username: String, studentId: String, loginAt: Long, semesterId: String?): ManualTimetableEditScope? =
            if (username.isBlank() || studentId.isBlank() || semesterId.isNullOrBlank()) null
            else ManualTimetableEditScope(username, studentId, loginAt, semesterId)
    }
}

internal fun ManualTimetableEditScope?.matches(current: ManualTimetableEditScope?): Boolean =
    this != null && this == current

internal enum class ManualEditResult { STALE, REJECTED, SAVED, SAVED_PREVIOUS_SCOPE }

/** 验证实时身份后明确把已冻结的账号和学期交给本地写入，而非再次解析当前偏好。 */
internal suspend fun runScopedManualTimetableEdit(
    expected: ManualTimetableEditScope?,
    readCurrent: suspend () -> ManualTimetableEditScope?,
    persist: suspend (ManualTimetableEditScope) -> Boolean
): ManualEditResult {
    if (expected == null || !expected.matches(readCurrent())) return ManualEditResult.STALE
    currentCoroutineContext().ensureActive()
    if (!persist(expected)) return ManualEditResult.REJECTED
    currentCoroutineContext().ensureActive()
    return if (expected.matches(readCurrent())) ManualEditResult.SAVED else ManualEditResult.SAVED_PREVIOUS_SCOPE
}

internal enum class ManualOverrideKind { CUSTOM, RESCHEDULE, CANCELLED }

private fun TimetableOverridesPayload.semestersFor(kind: ManualOverrideKind, id: String): List<String> = when (kind) {
    ManualOverrideKind.CUSTOM -> customCourses.filter { it.id == id }.map { it.semesterId }
    ManualOverrideKind.RESCHEDULE -> reschedules.filter { it.id == id }.map { it.semesterId }
    ManualOverrideKind.CANCELLED -> cancelledCourses.filter { it.id == id }.map { it.semesterId }
}

/** 防止异常重复的 ID 使基于 ID 的仓库更新/删除波及其它学期。 */
internal fun TimetableOverridesPayload.canUpsertInScope(kind: ManualOverrideKind, id: String, scope: ManualTimetableEditScope): Boolean =
    id.isBlank() || semestersFor(kind, id).all { it == scope.semesterId }

internal fun TimetableOverridesPayload.canRemoveInScope(kind: ManualOverrideKind, id: String, scope: ManualTimetableEditScope): Boolean =
    id.isNotBlank() && semestersFor(kind, id).let { semesters ->
        semesters.isNotEmpty() && semesters.all { it == scope.semesterId }
    }
