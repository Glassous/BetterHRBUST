package com.glassous.betterhrbust.core.util

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate

enum class DebugWinterSnowMode(val label: String, val description: String) {
    AUTO("自动（12-2月）", "仅在 12 月、1 月与 2 月自动开启概览页下雪与首卡积雪冰封"),
    FORCE_ON("强制开启", "无视当前月份，在概览页强制预览冬日下雪与积雪冰封"),
    FORCE_OFF("强制关闭", "即使处于 12 月至 2 月也不显示冬日下雪与积雪冰封")
}

object DebugWinterSnowMock {
    private const val PREFS_NAME = "debug_mock_prefs"
    private const val KEY_WINTER_SNOW_MODE = "winter_snow_mode"
    private var appContext: Context? = null
    private var modeState by mutableStateOf(DebugWinterSnowMode.AUTO)

    var mode: DebugWinterSnowMode
        get() = modeState
        set(value) {
            modeState = value
            appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                ?.edit()
                ?.apply {
                    if (value == DebugWinterSnowMode.AUTO) {
                        remove(KEY_WINTER_SNOW_MODE)
                    } else {
                        putString(KEY_WINTER_SNOW_MODE, value.name)
                    }
                }
                ?.apply()
        }

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val isDebuggable = (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!isDebuggable) {
            modeState = DebugWinterSnowMode.AUTO
            prefs.edit().remove(KEY_WINTER_SNOW_MODE).apply()
            return
        }
        val raw = prefs.getString(KEY_WINTER_SNOW_MODE, null)
        modeState = if (raw.isNullOrBlank()) {
            DebugWinterSnowMode.AUTO
        } else {
            runCatching { DebugWinterSnowMode.valueOf(raw) }.getOrDefault(DebugWinterSnowMode.AUTO)
        }
    }
}

object WinterSnowSeason {
    /** 12 月、1 月与 2 月启用冬日下雪与首卡积雪冰封效果。 */
    fun isWinterSnowMonth(date: LocalDate): Boolean =
        date.monthValue == 12 || date.monthValue == 1 || date.monthValue == 2

    fun isActive(date: LocalDate): Boolean = when (DebugWinterSnowMock.mode) {
        DebugWinterSnowMode.AUTO -> isWinterSnowMonth(date)
        DebugWinterSnowMode.FORCE_ON -> true
        DebugWinterSnowMode.FORCE_OFF -> false
    }
}
