package com.glassous.betterhrbust.core.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import java.time.LocalDate

enum class AppIconMode(val label: String, val description: String) {
    AUTO("自动跟随（节日/假期）", "命中节日或寒暑假时自动切换彩蛋图标，其余时间保持默认"),
    DEFAULT("默认图标", "始终使用 BetterHRBUST 默认桌面图标"),
    WINTER("寒假彩蛋图标", "使用冬日滑雪插画作为桌面图标"),
    SUMMER("暑假彩蛋图标", "使用夏日旅行插画作为桌面图标"),
    CHRISTMAS("圣诞节彩蛋图标", "使用圣诞猫耳少女插画作为桌面图标")
}

enum class AppIconAlias(val className: String) {
    DEFAULT("com.glassous.betterhrbust.MainActivityDefault"),
    WINTER("com.glassous.betterhrbust.MainActivityWinter"),
    SUMMER("com.glassous.betterhrbust.MainActivitySummer"),
    CHRISTMAS("com.glassous.betterhrbust.MainActivityChristmas")
}

object AppIconManager {
    private const val PREFS_NAME = "app_icon_prefs"
    private const val KEY_MODE = "app_icon_mode"

    fun getMode(context: Context): AppIconMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_MODE, AppIconMode.AUTO.name) ?: AppIconMode.AUTO.name
        return runCatching { AppIconMode.valueOf(raw) }.getOrDefault(AppIconMode.AUTO)
    }

    fun setModeAndApply(context: Context, mode: AppIconMode, today: LocalDate = LocalDate.now()) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, mode.name)
            .apply()
        sync(context, today)
    }

    fun sync(context: Context, today: LocalDate = LocalDate.now()) {
        val mode = getMode(context)
        val target = resolveTargetAlias(mode, today)
        applyAlias(context, target)
    }

    fun resolveTargetAlias(mode: AppIconMode, today: LocalDate = LocalDate.now()): AppIconAlias {
        return when (mode) {
            AppIconMode.DEFAULT -> AppIconAlias.DEFAULT
            AppIconMode.WINTER -> AppIconAlias.WINTER
            AppIconMode.SUMMER -> AppIconAlias.SUMMER
            AppIconMode.CHRISTMAS -> AppIconAlias.CHRISTMAS
            AppIconMode.AUTO -> {
                val festival = FestivalThemes.resolve(today)?.id
                if (festival == FestivalId.CHRISTMAS) {
                    return AppIconAlias.CHRISTMAS
                }
                when (DebugScheduleMock.mode) {
                    DebugScheduleMode.WINTER_HOLIDAY -> return AppIconAlias.WINTER
                    DebugScheduleMode.SUMMER_HOLIDAY -> return AppIconAlias.SUMMER
                    else -> Unit
                }
                if (SchoolCalendar.weekOn(today) == null) {
                    if (ScheduleAdvance.isWinterOn(today)) AppIconAlias.WINTER else AppIconAlias.SUMMER
                } else {
                    AppIconAlias.DEFAULT
                }
            }
        }
    }

    private fun applyAlias(context: Context, target: AppIconAlias) {
        runCatching {
            val pm = context.packageManager
            val pkg = context.packageName

            val targetCn = ComponentName(pkg, target.className)
            val targetState = pm.getComponentEnabledSetting(targetCn)
            val targetAlreadyEnabled = targetState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                (target == AppIconAlias.DEFAULT && targetState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)

            val othersAlreadyDisabled = AppIconAlias.entries.all { alias ->
                if (alias == target) true
                else pm.getComponentEnabledSetting(ComponentName(pkg, alias.className)) ==
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            if (targetAlreadyEnabled && othersAlreadyDisabled) return

            // 先启用目标 alias，再禁用其余 alias，确保任何时刻至少有一个 LAUNCHER 入口可用
            pm.setComponentEnabledSetting(
                targetCn,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            AppIconAlias.entries.forEach { alias ->
                if (alias != target) {
                    pm.setComponentEnabledSetting(
                        ComponentName(pkg, alias.className),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
        }
    }
}
