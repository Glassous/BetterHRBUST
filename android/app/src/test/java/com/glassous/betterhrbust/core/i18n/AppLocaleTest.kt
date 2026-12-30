package com.glassous.betterhrbust.core.i18n

import com.glassous.betterhrbust.feature.ai.AiAssistantPrompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class AppLocaleTest {

    @Test
    fun resolveLocale_explicitPreferencesOverrideSystem() {
        assertEquals("en", AppLocale.resolveLocale("en", listOf(Locale.SIMPLIFIED_CHINESE)))
        assertEquals("zh-CN", AppLocale.resolveLocale("zh-CN", listOf(Locale.US)))
        assertEquals("en", AppLocale.resolveLocale("EN", listOf(Locale.JAPAN)))
        assertEquals("zh-CN", AppLocale.resolveLocale("zh", listOf(Locale.ENGLISH)))
    }

    @Test
    fun resolveLocale_systemFollowsPriorityAndFallsBackToZhCn() {
        assertEquals("en", AppLocale.resolveLocale("system", listOf(Locale.US)))
        assertEquals("en", AppLocale.resolveLocale("system", listOf(Locale.FRANCE, Locale.UK)))
        assertEquals("zh-CN", AppLocale.resolveLocale("system", listOf(Locale.SIMPLIFIED_CHINESE)))
        assertEquals("zh-CN", AppLocale.resolveLocale("system", listOf(Locale.TRADITIONAL_CHINESE)))
        assertEquals("zh-CN", AppLocale.resolveLocale("system", listOf(Locale.JAPAN, Locale.KOREA)))
        assertEquals("zh-CN", AppLocale.resolveLocale("", emptyList()))
        assertEquals("zh-CN", AppLocale.resolveLocale("unknown", listOf(Locale.GERMAN)))
    }

    @Test
    fun weekdayAndWeekLabels_useInternationalFormatsInEnglish() {
        assertEquals("Mon", AppLocale.weekdayShort(1, english = true))
        assertEquals("Sun", AppLocale.weekdayShort(7, english = true))
        assertEquals("Week 5", AppLocale.weekLabel(5, english = true))
        assertEquals("第 5 周", AppLocale.weekLabel(5, english = false))
    }

    @Test
    fun localizedGlossaryMappings_matchSpec() {
        assertEquals("Required", AppLocale.localizedCourseProperty("必修", english = true))
        assertEquals("Restricted Elective", AppLocale.localizedCourseProperty("限选", english = true))
        assertEquals("Free Elective", AppLocale.localizedCourseProperty("任选", english = true))
        assertEquals("Excellent", AppLocale.localizedScoreText("优秀", english = true))
        assertEquals("Fail", AppLocale.localizedScoreText("不及格", english = true))
        assertEquals("必修", AppLocale.localizedCourseProperty("必修", english = false))
    }

    @Test
    fun aiAssistantPrompt_respectsLocaleAndUserLanguageFallback() {
        val today = LocalDate.of(2026, 12, 30)
        val enPrompt = AiAssistantPrompt.buildSystemPrompt(
            today = today,
            currentWeek = 18,
            maxTeachingWeeks = 20,
            semesterName = "2026-2027-1",
            firstMonday = LocalDate.of(2026, 8, 31),
            studentClass = "CS2401",
            sendMaskedProfile = true,
            locale = AppLocale.EN
        )
        assertTrue(enPrompt.contains("Default reply language"))
        assertTrue(enPrompt.contains("English"))
        assertTrue(enPrompt.contains("Week 18"))
        assertTrue(enPrompt.contains("Mon="))
        assertTrue(enPrompt.contains("reply in the exact language the user used"))

        val zhPrompt = AiAssistantPrompt.buildSystemPrompt(
            today = today,
            currentWeek = 18,
            maxTeachingWeeks = 20,
            semesterName = "2026-2027-1",
            firstMonday = LocalDate.of(2026, 8, 31),
            studentClass = "CS2401",
            sendMaskedProfile = true,
            locale = AppLocale.ZH_CN
        )
        assertTrue(zhPrompt.contains("简体中文"))
        assertTrue(zhPrompt.contains("用用户提问的语言回复"))
        assertTrue(zhPrompt.contains("第 18 周"))
    }
}
