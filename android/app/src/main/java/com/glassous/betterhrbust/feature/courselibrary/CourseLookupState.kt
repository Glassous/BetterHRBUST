package com.glassous.betterhrbust.feature.courselibrary

import com.glassous.betterhrbust.core.model.CourseSearchItem
import com.glassous.betterhrbust.data.repository.Resource

internal data class CourseLookupOwner(val username: String, val studentId: String, val loginAt: Long) {
    fun sameAccount(other: CourseLookupOwner) =
        username == other.username && studentId == other.studentId
}

internal data class CourseLookupQuery(val text: String, val byCourseCode: Boolean) {
    val label: String get() = if (byCourseCode) "课程号 · $text" else "课程名 · $text"

    companion object {
        fun fromDraft(text: String, byCourseCode: Boolean): CourseLookupQuery? =
            text.trim().takeIf { it.isNotEmpty() }?.let { CourseLookupQuery(it, byCourseCode) }
    }
}

internal data class CourseLookupTicket(
    val owner: CourseLookupOwner,
    val sequence: Long,
    val query: CourseLookupQuery
)

/** A query means the submitted field and text, not the editable controls. */
internal data class CourseLookupState(
    val ticket: CourseLookupTicket? = null,
    val resource: Resource<List<CourseSearchItem>>? = null
) {
    fun begin(owner: CourseLookupOwner, query: CourseLookupQuery): CourseLookupState {
        if (ticket?.let { it.owner == owner && it.query == query } == true && resource == Resource.Loading) return this
        return CourseLookupState(
            CourseLookupTicket(owner, (ticket?.sequence ?: 0) + 1, query),
            Resource.Loading
        )
    }

    fun waitForLogin(owner: CourseLookupOwner, query: CourseLookupQuery): CourseLookupState =
        CourseLookupState(
            CourseLookupTicket(owner, (ticket?.sequence ?: 0) + 1, query),
            Resource.Error("登录状态已失效，请重新登录")
        )

    fun accept(
        finished: CourseLookupTicket,
        owner: CourseLookupOwner?,
        result: Resource<List<CourseSearchItem>>
    ): CourseLookupState =
        if (ticket == finished && finished.owner == owner) copy(resource = result) else this
}

internal enum class ResumeLookup { WAIT, RESUME, DROP }

internal data class PendingCourseLookup(
    val previousOwner: CourseLookupOwner?,
    val query: CourseLookupQuery,
    val loginSucceeded: Boolean = false
) {
    fun decision(owner: CourseLookupOwner?, expired: Boolean): ResumeLookup {
        if (!loginSucceeded || owner == null) return ResumeLookup.WAIT
        if (previousOwner != null && !previousOwner.sameAccount(owner)) return ResumeLookup.DROP
        if (expired || previousOwner == owner) return ResumeLookup.WAIT
        return ResumeLookup.RESUME
    }
}
