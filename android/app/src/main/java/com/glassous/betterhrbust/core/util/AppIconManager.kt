package com.glassous.betterhrbust.core.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class AppIconMode(val label: String, val description: String) {
    AUTO("自动跟随（节日/假期）", "命中节日或寒暑假时自动切换彩蛋图标，其余时间保持默认"),
    DEFAULT("默认图标", "始终使用 BetterHRBUST 默认桌面图标"),
    WINTER("寒假彩蛋图标", "使用冬日滑雪插画作为桌面图标"),
    SUMMER("暑假彩蛋图标", "使用夏日旅行插画作为桌面图标"),
    NEW_YEAR("元旦彩蛋图标", "使用元旦节日插画作为桌面图标"),
    CHUXI("除夕彩蛋图标", "使用除夕节日插画作为桌面图标"),
    SPRING_FESTIVAL("春节彩蛋图标", "使用春节节日插画作为桌面图标"),
    SETSUBUN("节分彩蛋图标", "使用节分节日插画作为桌面图标"),
    LANTERN_FESTIVAL("元宵节彩蛋图标", "使用元宵节插画作为桌面图标"),
    EASTER("复活节彩蛋图标", "使用复活节彩蛋插画作为桌面图标"),
    DRAGON_BOAT("端午节彩蛋图标", "使用端午节彩蛋插画作为桌面图标"),
    MID_AUTUMN("中秋节彩蛋图标", "使用中秋节彩蛋插画作为桌面图标"),
    HALLOWEEN("万圣节彩蛋图标", "使用万圣节彩蛋插画作为桌面图标"),
    YI_PENG("天灯节彩蛋图标", "使用天灯节彩蛋插画作为桌面图标"),
    THANKSGIVING("感恩节彩蛋图标", "使用感恩节彩蛋插画作为桌面图标"),
    CHRISTMAS_EVE("平安夜彩蛋图标", "使用平安夜彩蛋插画作为桌面图标"),
    CHRISTMAS("圣诞节彩蛋图标", "使用圣诞猫耳少女插画作为桌面图标")
}

enum class AppIconAlias(val className: String) {
    DEFAULT("com.glassous.betterhrbust.MainActivityDefault"),
    WINTER("com.glassous.betterhrbust.MainActivityWinter"),
    SUMMER("com.glassous.betterhrbust.MainActivitySummer"),
    NEW_YEAR("com.glassous.betterhrbust.MainActivityNewYear"),
    CHUXI("com.glassous.betterhrbust.MainActivityChuxi"),
    SPRING_FESTIVAL("com.glassous.betterhrbust.MainActivitySpringFestival"),
    SETSUBUN("com.glassous.betterhrbust.MainActivitySetsubun"),
    LANTERN_FESTIVAL("com.glassous.betterhrbust.MainActivityLanternFestival"),
    EASTER("com.glassous.betterhrbust.MainActivityEaster"),
    DRAGON_BOAT("com.glassous.betterhrbust.MainActivityDragonBoat"),
    MID_AUTUMN("com.glassous.betterhrbust.MainActivityMidAutumn"),
    HALLOWEEN("com.glassous.betterhrbust.MainActivityHalloween"),
    YI_PENG("com.glassous.betterhrbust.MainActivityYiPeng"),
    THANKSGIVING("com.glassous.betterhrbust.MainActivityThanksgiving"),
    CHRISTMAS_EVE("com.glassous.betterhrbust.MainActivityChristmasEve"),
    CHRISTMAS("com.glassous.betterhrbust.MainActivityChristmas")
}

object AppIconManager {
    private const val PREFS_NAME = "app_icon_prefs"
    private const val KEY_MODE = "app_icon_mode"
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var startedActivityCount = 0

    @Volatile
    private var pendingApply = false

    @Volatile
    private var pendingDate: LocalDate = LocalDate.now()

    fun onActivityStarted() {
        startedActivityCount += 1
    }

    fun onActivityStopped(context: Context) {
        startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
        if (startedActivityCount == 0 && pendingApply) {
            pendingApply = false
            val appContext = context.applicationContext
            val targetDate = pendingDate
            ioScope.launch {
                val mode = getMode(appContext)
                val target = resolveTargetAlias(mode, targetDate)
                applyAlias(appContext, target)
            }
        }
    }

    fun getMode(context: Context): AppIconMode {
        if (!com.glassous.betterhrbust.core.notify.isDebuggable(context)) {
            return AppIconMode.AUTO
        }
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
        val appContext = context.applicationContext
        if (startedActivityCount > 0) {
            // 前台禁止直接 disable 当前 LAUNCHER alias，否则部分系统/ROM 会直接强杀前台进程导致闪退；
            // 延后到所有 Activity 退至后台（onStop）后再安全切换。
            pendingDate = today
            pendingApply = true
            return
        }
        val mode = getMode(appContext)
        val target = resolveTargetAlias(mode, today)
        applyAlias(appContext, target)
    }

    fun resolveTargetAlias(mode: AppIconMode, today: LocalDate = LocalDate.now()): AppIconAlias {
        return when (mode) {
            AppIconMode.DEFAULT -> AppIconAlias.DEFAULT
            AppIconMode.WINTER -> AppIconAlias.WINTER
            AppIconMode.SUMMER -> AppIconAlias.SUMMER
            AppIconMode.NEW_YEAR -> AppIconAlias.NEW_YEAR
            AppIconMode.CHUXI -> AppIconAlias.CHUXI
            AppIconMode.SPRING_FESTIVAL -> AppIconAlias.SPRING_FESTIVAL
            AppIconMode.SETSUBUN -> AppIconAlias.SETSUBUN
            AppIconMode.LANTERN_FESTIVAL -> AppIconAlias.LANTERN_FESTIVAL
            AppIconMode.EASTER -> AppIconAlias.EASTER
            AppIconMode.DRAGON_BOAT -> AppIconAlias.DRAGON_BOAT
            AppIconMode.MID_AUTUMN -> AppIconAlias.MID_AUTUMN
            AppIconMode.HALLOWEEN -> AppIconAlias.HALLOWEEN
            AppIconMode.YI_PENG -> AppIconAlias.YI_PENG
            AppIconMode.THANKSGIVING -> AppIconAlias.THANKSGIVING
            AppIconMode.CHRISTMAS_EVE -> AppIconAlias.CHRISTMAS_EVE
            AppIconMode.CHRISTMAS -> AppIconAlias.CHRISTMAS
            AppIconMode.AUTO -> {
                when (FestivalThemes.resolve(today)?.id) {
                    FestivalId.NEW_YEAR -> return AppIconAlias.NEW_YEAR
                    FestivalId.CHUXI -> return AppIconAlias.CHUXI
                    FestivalId.SPRING_FESTIVAL -> return AppIconAlias.SPRING_FESTIVAL
                    FestivalId.SETSUBUN -> return AppIconAlias.SETSUBUN
                    FestivalId.LANTERN_FESTIVAL -> return AppIconAlias.LANTERN_FESTIVAL
                    FestivalId.EASTER -> return AppIconAlias.EASTER
                    FestivalId.DRAGON_BOAT -> return AppIconAlias.DRAGON_BOAT
                    FestivalId.MID_AUTUMN -> return AppIconAlias.MID_AUTUMN
                    FestivalId.HALLOWEEN -> return AppIconAlias.HALLOWEEN
                    FestivalId.YI_PENG -> return AppIconAlias.YI_PENG
                    FestivalId.THANKSGIVING -> return AppIconAlias.THANKSGIVING
                    FestivalId.CHRISTMAS_EVE -> return AppIconAlias.CHRISTMAS_EVE
                    FestivalId.CHRISTMAS -> return AppIconAlias.CHRISTMAS
                    null -> Unit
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
