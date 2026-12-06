package com.glassous.betterhrbust.core.util

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.annotation.DrawableRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.glassous.betterhrbust.R
import java.time.LocalDate

enum class FestivalId(val label: String, val description: String) {
    CHRISTMAS("圣诞节", "12月25日当天展示圣诞节彩蛋与节日祝福")
}

data class FestivalTheme(
    val id: FestivalId,
    val month: Int,
    val day: Int,
    val title: String,
    val subtitle: String,
    val badge: String,
    @param:DrawableRes val drawableRes: Int
)

object DebugFestivalMock {
    private const val PREFS_NAME = "debug_mock_prefs"
    private const val KEY_FESTIVAL_ID = "festival_id"
    private var appContext: Context? = null
    private var selectedState by mutableStateOf<FestivalId?>(null)

    var selectedFestival: FestivalId?
        get() = selectedState
        set(value) {
            selectedState = value
            appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                ?.edit()
                ?.apply {
                    if (value == null) remove(KEY_FESTIVAL_ID) else putString(KEY_FESTIVAL_ID, value.name)
                }
                ?.apply()
        }

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val isDebuggable = (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!isDebuggable) {
            selectedState = null
            prefs.edit().remove(KEY_FESTIVAL_ID).apply()
            return
        }
        val raw = prefs.getString(KEY_FESTIVAL_ID, null)
        selectedState = if (raw.isNullOrBlank()) {
            null
        } else {
            runCatching { FestivalId.valueOf(raw) }.getOrNull()
        }
    }
}

object FestivalThemes {
    val all: List<FestivalTheme> = listOf(
        FestivalTheme(
            id = FestivalId.CHRISTMAS,
            month = 12,
            day = 25,
            title = "圣诞快乐",
            subtitle = "愿冬日暖意与好运常伴，祝你圣诞快乐！",
            badge = "圣诞彩蛋",
            drawableRes = R.drawable.holiday_christmas
        )
    )

    fun byId(id: FestivalId): FestivalTheme? = all.firstOrNull { it.id == id }

    fun resolve(today: LocalDate): FestivalTheme? {
        DebugFestivalMock.selectedFestival?.let { mocked ->
            return byId(mocked)
        }
        return resolveByDate(today)
    }

    fun resolveByDate(today: LocalDate): FestivalTheme? =
        all.firstOrNull { it.month == today.monthValue && it.day == today.dayOfMonth }
}
