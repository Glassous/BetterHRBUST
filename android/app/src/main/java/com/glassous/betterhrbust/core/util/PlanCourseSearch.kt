package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.CurriculumGroup
import com.glassous.betterhrbust.core.model.PlanCourseDetail

internal data class PlanCourseHit(val group: CurriculumGroup, val courses: List<PlanCourseDetail>)

internal fun searchPlanCourses(groups: List<CurriculumGroup>, keyword: String): List<PlanCourseHit> {
    val q = keyword.trim()
    return groups.mapNotNull { group ->
        val whole = q.isEmpty() || group.name.contains(q, true) || group.property.contains(q, true)
        val shown = if (whole) group.courses else group.courses.filter { it.name.contains(q, true) || it.code.contains(q, true) }
        if (whole || shown.isNotEmpty()) PlanCourseHit(group, shown) else null
    }
}
