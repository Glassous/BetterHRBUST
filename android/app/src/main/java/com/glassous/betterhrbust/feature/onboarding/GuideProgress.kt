package com.glassous.betterhrbust.feature.onboarding

import com.glassous.betterhrbust.navigation.TopLevelDestination

internal object GuideProgress {
    const val COMPLETE = -1

    fun isPending(step: Int?): Boolean = step != null && step >= 0

    fun needsInitialSync(step: Int?, date: String, accepted: Boolean, running: Boolean): Boolean =
        step == 0 && !accepted && (date.isBlank() || running)

    fun afterNext(page: Int, count: Int): Int = if (page >= count - 1) COMPLETE else page + 1
}

/** These IDs share the append-only order of the persisted tour steps. */
internal enum class GuidePage {
    TIMETABLE, WIDGET, WIDGET_UPDATE, SCORES, EXAMS, EVALUATION, NEKOHUB, AI, PRIVACY
}

/** These steps start by pointing to the same tabs and entry controls used outside the guide. */
internal val GuidePage.manualEntryTab: TopLevelDestination? get() = when (this) {
    GuidePage.EVALUATION, GuidePage.AI -> TopLevelDestination.MINE
    GuidePage.NEKOHUB -> TopLevelDestination.DASHBOARD
    else -> null
}
