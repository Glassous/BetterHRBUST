package com.glassous.betterhrbust.core.i18n

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.notify.ClassIslandNotifier
import com.glassous.betterhrbust.core.notify.ClassReminderTicker
import com.glassous.betterhrbust.wear.WearSnapshotPublisher
import com.glassous.betterhrbust.widget.TimetableWidgetProvider
import com.glassous.betterhrbust.widget.TimetableWidgetUpdater
import com.glassous.betterhrbust.widget.WidgetDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.util.Locale

/**
 * Supported in-app language preferences.
 * Adding another language later only requires appending an enum entry and
 * providing matching `values-<tag>/strings.xml` resources.
 */
enum class AppLanguage(val code: String, val displayLabel: String) {
    SYSTEM("system", "跟随系统"),
    ZH_CN("zh-CN", "简体中文"),
    EN("en", "English");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: SYSTEM
    }
}

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.SYSTEM }
val LocalResolvedLocale = staticCompositionLocalOf { AppLocale.ZH_CN }

/** Composable shorthand: returns `true` when the active in-app locale is English. */
@Composable
@ReadOnlyComposable
fun isEnglish(): Boolean = LocalResolvedLocale.current == AppLocale.EN

/** Composable shorthand for inline localized UI copy (never use on raw academic data). */
@Composable
@ReadOnlyComposable
fun L(zh: String, en: String): String =
    if (LocalResolvedLocale.current == AppLocale.EN) en else zh

object AppLocale {
    const val ZH_CN = "zh-CN"
    const val EN = "en"
    const val PREF_SYSTEM = "system"

    private const val PREFS_FILE = "app_locale_prefs"
    private const val PREFS_KEY = "app_language"

    @Volatile
    private var cachedPreference: String = PREF_SYSTEM

    /**
     * Resolves an explicit preference or `"system"` into `"zh-CN"` or `"en"`.
     * Rules (from `shared/i18n/glossary.md`):
     * - explicit `zh-CN` / `en` used directly
     * - `system` or empty/unknown scans [systemLocales] in order: `en*` -> `en`, `zh*` -> `zh-CN`, else `zh-CN`
     */
    fun resolveLocale(pref: String?, systemLocales: List<Locale>): String {
        val normalized = pref?.trim()?.replace('_', '-')?.lowercase(Locale.ROOT).orEmpty()
        if (normalized == "en") return EN
        if (normalized == "zh-cn" || normalized == "zh") return ZH_CN
        for (locale in systemLocales) {
            val tag = locale.toLanguageTag().replace('_', '-').lowercase(Locale.ROOT)
            val lang = locale.language.lowercase(Locale.ROOT)
            if (tag.startsWith("en") || lang == "en") return EN
            if (tag.startsWith("zh") || lang == "zh") return ZH_CN
        }
        return ZH_CN
    }

    fun resolveLocale(pref: String?, systemLocales: LocaleList): String {
        val list = ArrayList<Locale>(systemLocales.size())
        for (i in 0 until systemLocales.size()) {
            list.add(systemLocales[i])
        }
        return resolveLocale(pref, list)
    }

    fun resolveLocale(pref: String?, context: Context): String {
        val config = context.applicationContext?.resources?.configuration ?: context.resources.configuration
        return resolveLocale(pref, config.locales)
    }

    fun resolveCurrentLocale(context: Context): String =
        resolveLocale(getCachedPreference(context), context)

    fun isEnglish(context: Context): Boolean = resolveCurrentLocale(context) == EN

    fun isEnglishTag(localeTag: String?): Boolean = localeTag == EN

    fun tr(context: Context, zh: String, en: String): String =
        if (isEnglish(context)) en else zh

    fun toJavaLocale(resolvedTag: String): Locale =
        if (resolvedTag == EN) Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE

    /** Synchronous read backed by volatile memory + lightweight SharedPreferences for cold receivers/widgets. */
    fun getCachedPreference(context: Context): String {
        val current = cachedPreference
        val persisted = runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
                .getString(PREFS_KEY, null)
        }.getOrNull()
        if (!persisted.isNullOrBlank()) {
            cachedPreference = persisted
            return persisted
        }
        return current
    }

    fun cachePreference(context: Context, pref: String?) {
        val normalized = AppLanguage.fromCode(pref).code
        cachedPreference = normalized
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
                .edit()
                .putString(PREFS_KEY, normalized)
                .apply()
        }
    }

    /** Wraps [base] with a locale-configured [Context] so resources resolve immediately on API 30+. */
    fun wrapContext(base: Context, pref: String?): Context {
        val resolvedTag = resolveLocale(pref, base)
        return wrapContextForTag(base, resolvedTag)
    }

    fun wrapContextForTag(base: Context, resolvedTag: String): Context {
        val targetLocale = toJavaLocale(resolvedTag)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(targetLocale))
        config.setLayoutDirection(targetLocale)
        return base.createConfigurationContext(config)
    }

    /** Syncs per-app locale with Android 13+ LocaleManager while keeping in-app preference authoritative. */
    fun syncPlatformLocale(context: Context, language: AppLanguage) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        runCatching {
            val localeManager = context.getSystemService(LocaleManager::class.java) ?: return
            val targetLocales = when (language) {
                AppLanguage.SYSTEM -> LocaleList.getEmptyLocaleList()
                AppLanguage.ZH_CN -> LocaleList.forLanguageTags(ZH_CN)
                AppLanguage.EN -> LocaleList.forLanguageTags(EN)
            }
            localeManager.applicationLocales = targetLocales
        }
    }

    /**
     * Persists the selected language and immediately refreshes:
     * 1. In-memory / SharedPreferences cache & Android 13+ LocaleManager
     * 2. Glance desktop widgets + traditional RemoteViews widgets
     * 3. ClassReminder notification channel & active alerts
     * 4. Wear OS companion snapshot via Wearable Data Layer
     */
    suspend fun applyAndRefreshAll(
        context: Context,
        prefsManager: UserPreferencesManager,
        language: AppLanguage
    ) {
        val appContext = context.applicationContext
        cachePreference(appContext, language.code)
        prefsManager.setAppLanguage(language.code)
        syncPlatformLocale(appContext, language)

        withContext(Dispatchers.IO) {
            // 1. Refresh notification channel & active class reminder alerts immediately
            runCatching {
                ClassIslandNotifier.ensureChannel(appContext)
                ClassReminderTicker.refreshAsync(appContext)
            }
            // 2. Refresh all desktop widgets (RemoteViews + Watchface + Glance)
            runCatching {
                TimetableWidgetProvider.refreshAll(appContext)
                TimetableWidgetUpdater.refreshAllWidgets(appContext)
            }
            // 3. Force Wear OS companion sync with the new locale tag
            runCatching {
                val snapshot = WidgetDataSource.load(appContext)
                WearSnapshotPublisher.publishAsync(appContext, snapshot, force = true)
            }
        }
    }

    fun weekdayShort(day: Int, english: Boolean): String = if (english) {
        when (day) {
            1 -> "Mon"
            2 -> "Tue"
            3 -> "Wed"
            4 -> "Thu"
            5 -> "Fri"
            6 -> "Sat"
            7 -> "Sun"
            else -> "D$day"
        }
    } else {
        when (day) {
            1 -> "周一"
            2 -> "周二"
            3 -> "周三"
            4 -> "周四"
            5 -> "周五"
            6 -> "周六"
            7 -> "周日"
            else -> "周$day"
        }
    }

    fun weekdayShort(dayOfWeek: DayOfWeek, english: Boolean): String =
        weekdayShort(dayOfWeek.value, english)

    fun weekLabel(week: Int, english: Boolean): String =
        if (english) "Week $week" else "第 $week 周"

    fun localizedTag(tag: String, english: Boolean): String {
        if (!english || tag.isBlank()) return tag
        return when (tag.trim()) {
            "实验" -> "Lab"
            "自定" -> "Custom"
            "调课" -> "Moved"
            "补课" -> "Makeup"
            "考试" -> "Exam"
            "停课" -> "Cancelled"
            "非本周" -> "Other wk"
            "线上" -> "Online"
            "必修" -> "Required"
            "限选" -> "Restricted"
            "任选" -> "Elective"
            "选修" -> "Elective"
            "重修" -> "Retake"
            "补考" -> "Makeup"
            else -> tag
        }
    }

    fun localizedCourseProperty(property: String, english: Boolean): String {
        if (!english || property.isBlank()) return property
        return when (property.trim()) {
            "必修" -> "Required"
            "限选" -> "Restricted Elective"
            "任选" -> "Free Elective"
            "选修" -> "Elective"
            "公选" -> "General Elective"
            "实践" -> "Practical"
            "重修" -> "Retake"
            "补考" -> "Makeup Exam"
            else -> property
        }
    }

    fun localizedScoreText(score: String, english: Boolean): String {
        if (!english || score.isBlank()) return score
        return when (score.trim()) {
            "优秀" -> "Excellent"
            "良好" -> "Good"
            "中等" -> "Fair"
            "及格" -> "Pass"
            "不及格" -> "Fail"
            "合格" -> "Pass"
            "不合格" -> "Fail"
            "缺考" -> "Absent"
            "缓考" -> "Deferred"
            "免修" -> "Exempt"
            else -> score
        }
    }

    /** Convenience accessor used when calling from background tasks / widgets without passing prefsManager. */
    fun ensureInitialized(context: Context) {
        val cached = getCachedPreference(context)
        if (cached == PREF_SYSTEM) {
            runCatching {
                val latest = BetterHrbustApp.instance.preferencesManager.latest?.appLanguage
                if (!latest.isNullOrBlank()) {
                    cachePreference(context, latest)
                }
            }
        }
    }
}
