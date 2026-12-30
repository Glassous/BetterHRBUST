package com.glassous.betterhrbust.feature.ai

internal fun validAiProposalSemester(id: String?): Boolean =
    id != null && Regex("^[0-9]{4}-[12]$").matches(id)

internal fun aiProposalSemesterMatches(proposed: String, active: String?): Boolean =
    validAiProposalSemester(proposed) && proposed == active

internal fun TimetableActionProposal.withSemester(id: String): TimetableActionProposal = when (this) {
    is TimetableActionProposal.AddCourse -> copy(semesterId = id)
    is TimetableActionProposal.MoveCourse -> copy(semesterId = id)
    is TimetableActionProposal.DeleteOrRestore -> copy(semesterId = id)
}

/** Legacy history remains readable but old unsigned plans must be regenerated. */
internal fun TimetableActionProposal.safeAfterHistoryLoad(): TimetableActionProposal =
    if (!validAiProposalSemester(semesterId) && status in setOf(ProposalStatus.PENDING, ProposalStatus.FAILED, ProposalStatus.EXECUTING))
        withStatus(ProposalStatus.DISMISSED, "旧方案未记录学期，请重新生成后确认")
    else this
