package com.glassous.betterhrbust.feature.onboarding

import com.glassous.betterhrbust.navigation.TopLevelDestination

internal object GuideProgress {
    const val COMPLETE = -1

    fun isPending(step: Int?): Boolean = step != null && step in GuidePage.entries.indices

    // If an animated or scrollable target is not positioned yet, don't intercept
    // the whole page: the user must still be able to reach the real control.
    fun shouldBlockSpotlight(blocking: Boolean, hasVisibleTarget: Boolean): Boolean =
        blocking && hasVisibleTarget

    fun needsInitialSync(step: Int?, date: String, accepted: Boolean, running: Boolean): Boolean =
        step == 0 && !accepted && (date.isBlank() || running)

    fun canAddWidget(page: GuidePage?, pinnedCount: Int, pending: Boolean): Boolean =
        !pending && (page != GuidePage.WIDGET || pinnedCount == 0)

    fun widgetUpdateHint(hasWidget: Boolean, needsPermission: Boolean, allowed: Boolean): String? = when {
        !needsPermission -> "当前系统无需额外授权。课前通知请在「外观与提醒 → 上课提示」设置。"
        allowed -> "已允许「闹钟和提醒」。课前通知请在「外观与提醒 → 上课提示」设置。"
        !hasWidget -> "未添加桌面课表，可跳过。允许「闹钟和提醒」可让组件准点刷新。"
        else -> null
    }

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
