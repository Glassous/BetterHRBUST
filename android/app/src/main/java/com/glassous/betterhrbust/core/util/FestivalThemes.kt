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
    CHUXI("除夕", "农历腊月最后一天展示除夕彩蛋与团圆祝福", isWinterSnowSeason = true),
    SPRING_FESTIVAL("春节", "农历正月初一当天展示春节彩蛋与新春祝福", isWinterSnowSeason = true),
    LANTERN_FESTIVAL("元宵节", "农历正月十五当天展示元宵节彩蛋与节日祝福", isWinterSnowSeason = true),
    EASTER("复活节", "按公历复活节算法动态计算每年日期并展示彩蛋", isWinterSnowSeason = false),
    DRAGON_BOAT("端午节", "农历五月初五当天展示端午节彩蛋与安康祝福", isWinterSnowSeason = false),
    MID_AUTUMN("中秋节", "农历八月十五当天展示中秋节彩蛋与团圆祝福", isWinterSnowSeason = false),
    HALLOWEEN("万圣节", "10月31日万圣夜当天展示万圣节彩蛋", isWinterSnowSeason = false),
    THANKSGIVING("感恩节", "11月第4个星期四展示感恩节彩蛋与温暖祝福", isWinterSnowSeason = false),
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
    // 1900-2100 年农历压缩表：bit 0..3 为闰月（0 表示无闰月），bit 4..15 为 12..1 月大小月，bit 16 为闰月大小月。
    private val LUNAR_INFO = intArrayOf(
        0x04bd8, 0x04ae0, 0x0a570, 0x054d5, 0x0d260, 0x0d950, 0x16554, 0x056a0, 0x09ad0, 0x055d2,
        0x04ae0, 0x0a5b6, 0x0a4d0, 0x0d250, 0x1d255, 0x0b540, 0x0d6a0, 0x0ada2, 0x095b0, 0x14977,
        0x04970, 0x0a4b0, 0x0b4b5, 0x06a50, 0x06d40, 0x1ab54, 0x02b60, 0x09570, 0x052f2, 0x04970,
        0x06566, 0x0d4a0, 0x0ea50, 0x16a95, 0x05ad0, 0x02b60, 0x186e3, 0x092e0, 0x1c8d7, 0x0c950,
        0x0d4a0, 0x1d8a6, 0x0b550, 0x056a0, 0x1a5b4, 0x025d0, 0x092d0, 0x0d2b2, 0x0a950, 0x0b557,
        0x06ca0, 0x0b550, 0x15355, 0x04da0, 0x0a5b0, 0x14573, 0x052b0, 0x0a9a8, 0x0e950, 0x06aa0,
        0x0aea6, 0x0ab50, 0x04b60, 0x0aae4, 0x0a570, 0x05260, 0x0f263, 0x0d950, 0x05b57, 0x056a0,
        0x096d0, 0x04dd5, 0x04ad0, 0x0a4d0, 0x0d4d4, 0x0d250, 0x0d558, 0x0b540, 0x0b6a0, 0x195a6,
        0x095b0, 0x049b0, 0x0a974, 0x0a4b0, 0x0b27a, 0x06a50, 0x06d40, 0x0af46, 0x0ab60, 0x09570,
        0x04af5, 0x04970, 0x064b0, 0x074a3, 0x0ea50, 0x06b58, 0x05ac0, 0x0ab60, 0x096d5, 0x092e0,
        0x0c960, 0x0d954, 0x0d4a0, 0x0da50, 0x07552, 0x056a0, 0x0abb7, 0x025d0, 0x092d0, 0x0cab5,
        0x0a950, 0x0b4a0, 0x0baa4, 0x0ad50, 0x055d9, 0x04ba0, 0x0a5b0, 0x15176, 0x052b0, 0x0a930,
        0x07954, 0x06aa0, 0x0ad50, 0x05b52, 0x04b60, 0x0a6e6, 0x0a4e0, 0x0d260, 0x0ea65, 0x0d530,
        0x05aa0, 0x076a3, 0x096d0, 0x04afb, 0x04ad0, 0x0a4d0, 0x1d0b6, 0x0d250, 0x0d520, 0x0dd45,
        0x0b5a0, 0x056d0, 0x055b2, 0x049b0, 0x0a577, 0x0a4b0, 0x0aa50, 0x1b255, 0x06d20, 0x0ada0,
        0x14b63, 0x09370, 0x049f8, 0x04970, 0x064b0, 0x168a6, 0x0ea50, 0x06b20, 0x1a6c4, 0x0aae0,
        0x092e0, 0x0d2e3, 0x0c960, 0x0d557, 0x0d4a0, 0x0da50, 0x05d55, 0x056a0, 0x0a6d0, 0x055d4,
        0x052d0, 0x0a9b8, 0x0a950, 0x0b4a0, 0x0b6a6, 0x0ad50, 0x055a0, 0x0aba4, 0x0a5b0, 0x052b0,
        0x0b273, 0x06930, 0x07337, 0x06aa0, 0x0ad50, 0x14b55, 0x04b60, 0x0a570, 0x054e4, 0x0d260,
        0x0e968, 0x0d520, 0x0daa0, 0x16aa6, 0x056d0, 0x04ae0, 0x0a9d4, 0x0a4d0, 0x0d150, 0x0f252,
        0x0d520
    )

    private val LUNAR_BASE_DATE: LocalDate = LocalDate.of(1900, 1, 31)

    private fun lunarYearDays(year: Int): Int {
        val info = LUNAR_INFO[year - 1900]
        var sum = 348
        for (m in 1..12) {
            if ((info and (1 shl (16 - m))) != 0) sum += 1
        }
        if ((info and 0xf) != 0) {
            sum += if ((info and 0x10000) != 0) 30 else 29
        }
        return sum
    }

    /** 将 1900-2100 年范围内的非闰农历月日换算为公历日期。 */
    fun lunarToSolar(lunarYear: Int, lunarMonth: Int, lunarDay: Int): LocalDate? {
        if (lunarYear !in 1900..2100 || lunarMonth !in 1..12) return null
        var offset = 0L
        for (y in 1900 until lunarYear) {
            offset += lunarYearDays(y)
        }
        val info = LUNAR_INFO[lunarYear - 1900]
        val leap = info and 0xf
        for (m in 1 until lunarMonth) {
            offset += if ((info and (1 shl (16 - m))) != 0) 30 else 29
            if (leap > 0 && m == leap) {
                offset += if ((info and 0x10000) != 0) 30 else 29
            }
        }
        offset += (lunarDay - 1)
        return LUNAR_BASE_DATE.plusDays(offset)
    }

    /** 计算公历 year 年的感恩节（11 月第 4 个星期四）。 */
    fun computeThanksgivingDay(year: Int): LocalDate {
        val nov1 = LocalDate.of(year, 11, 1)
        val day = 22 + ((4 - nov1.dayOfWeek.value + 7) % 7)
        return LocalDate.of(year, 11, day)
    }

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
            id = FestivalId.CHUXI,
            title = "除夕快乐",
            subtitle = "辞旧迎新，阖家团圆，祝你除夕夜平安顺遂！",
            badge = "除夕彩蛋",
            drawableRes = R.drawable.holiday_chuxi,
            matcher = { d -> lunarToSolar(d.year, 1, 1)?.minusDays(1) == d }
        ),
        FestivalTheme(
            id = FestivalId.SPRING_FESTIVAL,
            title = "春节快乐",
            subtitle = "岁岁常欢愉，年年皆胜意，祝你新春快乐！",
            badge = "春节彩蛋",
            drawableRes = R.drawable.holiday_spring_festival,
            matcher = { d -> lunarToSolar(d.year, 1, 1) == d }
        ),
        FestivalTheme(
            id = FestivalId.LANTERN_FESTIVAL,
            title = "元宵节快乐",
            subtitle = "花好月圆，灯火可亲，祝你元宵节快乐！",
            badge = "元宵彩蛋",
            drawableRes = R.drawable.holiday_lantern_festival,
            matcher = { d -> lunarToSolar(d.year, 1, 15) == d }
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
            id = FestivalId.DRAGON_BOAT,
            title = "端午安康",
            subtitle = "粽香飘溢，龙舟竞渡，祝你端午安康顺遂！",
            badge = "端午彩蛋",
            drawableRes = R.drawable.holiday_dragon_boat,
            matcher = { d -> lunarToSolar(d.year, 5, 5) == d }
        ),
        FestivalTheme(
            id = FestivalId.MID_AUTUMN,
            title = "中秋快乐",
            subtitle = "但愿人长久，千里共婵娟，祝你中秋快乐！",
            badge = "中秋彩蛋",
            drawableRes = R.drawable.holiday_mid_autumn,
            matcher = { d -> lunarToSolar(d.year, 8, 15) == d }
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
            id = FestivalId.THANKSGIVING,
            title = "感恩节快乐",
            subtitle = "心怀感恩，岁岁温暖，祝你感恩节快乐！",
            badge = "感恩节彩蛋",
            drawableRes = R.drawable.holiday_thanksgiving,
            matcher = { d -> d == computeThanksgivingDay(d.year) }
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
