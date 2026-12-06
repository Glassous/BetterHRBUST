package com.glassous.betterhrbust.core.util

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.annotation.DrawableRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.glassous.betterhrbust.R
import java.time.LocalDate

enum class FestivalId(
    val label: String,
    val description: String,
    val isWinterSnowSeason: Boolean
) {
    NEW_YEAR("元旦", "1月1日当天展示元旦彩蛋与新年祝福", isWinterSnowSeason = true),
    EASTER("复活节", "按公历复活节算法动态计算每年日期并展示彩蛋", isWinterSnowSeason = false),
    HALLOWEEN("万圣节", "10月31日万圣夜当天展示万圣节彩蛋", isWinterSnowSeason = false),
    CHRISTMAS_EVE("平安夜", "12月24日当天展示平安夜彩蛋与祝福", isWinterSnowSeason = true),
    CHRISTMAS("圣诞节", "12月25日当天展示圣诞节彩蛋与节日祝福", isWinterSnowSeason = true)
}

data class FestivalTheme(
    val id: FestivalId,
    val title: String,
    val subtitle: String,
    val badge: String,
    @param:DrawableRes val drawableRes: Int,
    val matcher: (LocalDate) -> Boolean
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
    /** 计算公历 year 年的复活节主日（Meeus/Jones/Butcher 算法）。 */
    fun computeEasterSunday(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val n = h + l - 7 * m + 114
        return LocalDate.of(year, n / 31, (n % 31) + 1)
    }

    val all: List<FestivalTheme> = listOf(
        FestivalTheme(
            id = FestivalId.NEW_YEAR,
            title = "元旦快乐",
            subtitle = "新年伊始，万事胜意，祝你元旦快乐！",
            badge = "元旦彩蛋",
            drawableRes = R.drawable.holiday_new_year,
            matcher = { d -> d.monthValue == 1 && d.dayOfMonth == 1 }
        ),
        FestivalTheme(
            id = FestivalId.EASTER,
            title = "复活节快乐",
            subtitle = "春意盎然，愿惊喜与好运常伴！",
            badge = "复活节彩蛋",
            drawableRes = R.drawable.holiday_easter,
            matcher = { d -> d == computeEasterSunday(d.year) }
        ),
        FestivalTheme(
            id = FestivalId.HALLOWEEN,
            title = "万圣节快乐",
            subtitle = "不给糖就捣蛋，祝你今晚开心！",
            badge = "万圣节彩蛋",
            drawableRes = R.drawable.holiday_halloween,
            matcher = { d -> d.monthValue == 10 && d.dayOfMonth == 31 }
        ),
        FestivalTheme(
            id = FestivalId.CHRISTMAS_EVE,
            title = "平安夜快乐",
            subtitle = "岁岁平安，夜夜好梦，祝你平安夜快乐！",
            badge = "平安夜彩蛋",
            drawableRes = R.drawable.holiday_christmas_eve,
            matcher = { d -> d.monthValue == 12 && d.dayOfMonth == 24 }
        ),
        FestivalTheme(
            id = FestivalId.CHRISTMAS,
            title = "圣诞快乐",
            subtitle = "愿冬日暖意与好运常伴，祝你圣诞快乐！",
            badge = "圣诞彩蛋",
            drawableRes = R.drawable.holiday_christmas,
            matcher = { d -> d.monthValue == 12 && d.dayOfMonth == 25 }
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
        all.firstOrNull { it.matcher(today) }
}
