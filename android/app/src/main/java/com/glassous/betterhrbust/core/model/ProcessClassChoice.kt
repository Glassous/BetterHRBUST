package com.glassous.betterhrbust.core.model

/** A choice may belong to a signed-in account or to public browsing, never to both. */
internal object ProcessClassChoice {
    fun scope(studentId: String?, username: String?): String? = when {
        studentId.isNullOrBlank() -> "guest"
        username.isNullOrBlank() -> null
        else -> "user:" + username.trim()
    }
    fun isCurrent(expected: String?, loginAt: Long, current: String?, currentLoginAt: Long): Boolean =
        expected != null && expected == current && loginAt == currentLoginAt

    fun resolve(campuses: List<ProcessCampus>, name: String, campus: String = ""): Pair<ProcessCampus, ProcessClass>? {
        if (name.isBlank()) return null
        return campuses.asSequence().filter { campus.isEmpty() || it.name == campus }
            .flatMap { c -> c.classes.asSequence().filter { it.name == name }.map { c to it } }
            .singleOrNull()
    }
}
