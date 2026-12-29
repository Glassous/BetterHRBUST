package com.glassous.betterhrbust.feature.settings

import com.glassous.betterhrbust.feature.onboarding.GuidePage

/** Fixed order of the My screen's lazy-grid sections; item keys do not depend on preferences. */
internal enum class MineSection(val key: String) {
    TITLE("title"),
    PROFILE("profile"),
    HELP("help-guide"),
    AI("ai-assistant"),
    NOTICES("notices"),
    TOOLS("tools"),
    APPEARANCE("appearance"),
    WIDGETS("widgets"),
    ACCOUNT("account"),
    ABOUT("about");

    companion object {
        fun forGuide(page: GuidePage?): MineSection? = when (page) {
            GuidePage.WIDGET, GuidePage.WIDGET_UPDATE -> WIDGETS
            GuidePage.PRIVACY -> ACCOUNT
            GuidePage.EVALUATION -> TOOLS
            GuidePage.AI -> AI
            else -> null
        }
    }
}
