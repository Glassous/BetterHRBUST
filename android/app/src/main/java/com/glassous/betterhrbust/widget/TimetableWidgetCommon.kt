package com.glassous.betterhrbust.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.glassous.betterhrbust.R
import com.glassous.betterhrbust.core.ui.theme.DarkColorScheme
import com.glassous.betterhrbust.core.ui.theme.LightColorScheme

/*
 * ---------------------------------------------------------------------------
 * 桌面小部件视觉层：与 App 内 MD3E 观感对齐。
 *
 * - 配色：直接读取 App 的 light / dark ColorScheme 角色色（surfaceContainerLow 作面板、
 *   primaryContainer 作强调胶囊、onSurfaceVariant 作次级文字），不再另立一套中性色；
 * - 形状：沿用 AppShapes 的圆角刻度（卡片 28dp / Bento 24dp / 课程块 10dp / 胶囊全圆角）；
 * - 课程块：与课表页 CourseBlock 同构——顶部胶囊徽标（实验 / 自定 / 调课 / 考试 / 停课 / 非本周）、
 *   加粗课程名、弱化地点与教师，正在上课时加主色描边与右上角实时圆点。
 * ---------------------------------------------------------------------------
 */

/** 小部件根容器圆角：AppShapes.Card（28dp）。 */
internal val WidgetRootCorner = 28.dp

/** 小部件内边距：矮小部件收窄到 [WidgetRootPaddingNarrow]，把高度让给课表格子。 */
internal val WidgetRootPadding = 14.dp
internal val WidgetRootPaddingNarrow = 10.dp

/**
 * 按宿主给出的实际尺寸取内边距（高度不足时收窄，保证网格有足够空间）。
 */
internal fun widgetRootPadding(size: DpSize): Dp =
    if (size.height < 280.dp) WidgetRootPaddingNarrow else WidgetRootPadding

/** 内容面板圆角 / 内边距：AppShapes.BentoCard（24dp）。 */
internal val WidgetPanelCorner = 24.dp
internal val WidgetPanelPadding = 6.dp

/** 课程块圆角：与课表页 BlockCornerRadius 一致（10dp）。 */
internal val WidgetBlockCorner = 10.dp

/** 胶囊（徽标 / 周次 / 进度）圆角：取足够大的值即为全圆角。 */
internal val WidgetChipCorner = 100.dp

/** 底部状态行（更新时刻 + 今日已上进度）的高度与上方间隔。 */
internal val WidgetFooterHeight = 18.dp
internal val WidgetFooterGap = 4.dp

/** 周视图时间列宽度：仅放大节序号，把宽度让给课程块。 */
internal val WidgetTimeColumnWidth = 18.dp

/** 顶部标题行 / 星期表头行高。 */
internal val WidgetHeaderHeight = 22.dp
internal val WidgetWeekdayHeight = 30.dp

/**
 * 无课大节行的高度上限：保持「无课行收窄」的观感，
 * 把更多可用高度让给有课行（课程名的换行空间因此更充足）。
 */
internal val WidgetMaxEmptyRowHeight = 22.dp

/** 行高低于该值时不渲染大节序号（避免文字被裁切）。 */
internal val WidgetRowLabelMinHeight = 12.dp

/** 时间列在行高达到该值时才追加起止时间（避免高度不足时文字被裁切）。 */
internal val WidgetTimeRangeMinRowHeight = 40.dp

/** 课程名 / 教室的最大行数：块高允许时给足换行空间。 */
private const val MaxNameLines = 4
private const val MaxNameLinesDetailed = 4
private const val MaxLocationLines = 2

/** 胶囊徽标的额外高度（上下内边距 + 圆角留白），用于行高预算。 */
private const val BadgeExtraHeight = 3f

/**
 * 课程块内的文字排版：课程名 / 教室各自的行数、是否展示教师与徽标。
 *
 * 行数按块高动态计算（而不是写死上限），因此课程名与教室都能获得充足的换行空间，
 * 同时保证文字总高度不超过块高、不会被裁切。
 */
internal data class BlockTextLayout(
    val nameLines: Int,
    val locationLines: Int,
    val showTeacher: Boolean,
    /** 块高是否放得下顶部胶囊徽标 */
    val showBadge: Boolean = false
)

/**
 * 按块高分配课程块的文字行数。
 *
 * 优先级：徽标 → 课程名（最多 [MaxNameLines] / [MaxNameLinesDetailed] 行）→ 教室（最多 [MaxLocationLines] 行）
 * → 教师（仅在高度充裕时）。同一格叠放多门课时（[stacked]）每块只有半高，仅保证课程名一行。
 *
 * @param detailed 宽版排版（课程名 12sp / 次级文字 10sp，行高更大，可容纳更多行）
 */
internal fun blockTextLayout(
    blockHeight: Dp,
    detailed: Boolean,
    stacked: Boolean,
    reserveTagLine: Boolean = false
): BlockTextLayout {
    val nameLineHeight = if (detailed) 15f else 12.5f
    val subLineHeight = if (detailed) 12.5f else 11f
    val badgeHeight = if (reserveTagLine) subLineHeight + BadgeExtraHeight else 0f
    // 减去块内上下内边距与一点余量
    val available = (blockHeight.value - 6f - badgeHeight).coerceAtLeast(0f)

    if (stacked) {
        val showBadge = reserveTagLine && blockHeight.value >= badgeHeight + nameLineHeight + 4f
        return BlockTextLayout(
            nameLines = 1,
            locationLines = 0,
            showTeacher = false,
            showBadge = showBadge
        )
    }

    // 教师在「课程名 2 行 + 教室 2 行 + 教师 1 行」都放得下时才展示
    val showTeacher = detailed && available >= nameLineHeight * 2 + subLineHeight * 3
    val forNameAndLocation = available - if (showTeacher) subLineHeight else 0f
    val locationLines = when {
        forNameAndLocation < nameLineHeight + subLineHeight -> 0
        forNameAndLocation >= nameLineHeight * 2 + subLineHeight * 2 -> MaxLocationLines
        else -> 1
    }
    val maxNameLines = if (detailed) MaxNameLinesDetailed else MaxNameLines
    val nameLines = ((forNameAndLocation - locationLines * subLineHeight) / nameLineHeight)
        .toInt()
        .coerceIn(1, maxNameLines)
    return BlockTextLayout(
        nameLines = nameLines,
        locationLines = locationLines,
        showTeacher = showTeacher,
        showBadge = reserveTagLine
    )
}

/**
 * 有课行与无课行的基础高度比例，对齐 App 内课表（有课 96dp / 无课 30dp ≈ 3.2 : 1）。
 */
private const val OccupiedRowRatio = 3.2f

/**
 * 把 [totalHeight] 精确分配给「有课行 / 无课行」，使网格铺满小部件可用高度（不留底部空白）。
 *
 * 分配规则：先按 [OccupiedRowRatio] 求出无课行高度（不超过 [WidgetMaxEmptyRowHeight]，
 * 保持 App 内的收窄观感），剩余高度全部由有课行均分，因此总和恰好等于 [totalHeight]。
 */
internal fun allocateRowHeights(
    totalHeight: Dp,
    occupiedCount: Int,
    emptyCount: Int
): Pair<Dp, Dp> {
    if (occupiedCount + emptyCount <= 0) return 0.dp to 0.dp
    val unit = totalHeight.value / (occupiedCount * OccupiedRowRatio + emptyCount)
    val emptyRow = unit.dp.coerceAtMost(WidgetMaxEmptyRowHeight)
    val occupiedRow = if (occupiedCount <= 0) {
        0.dp
    } else {
        ((totalHeight - emptyRow * emptyCount) / occupiedCount).coerceAtLeast(unit.dp)
    }
    return occupiedRow to emptyRow
}

/**
 * 小部件配色：直接取 App 的 MD3E 角色色（明暗各一套），与 App 内界面同源。
 *
 * 不启用壁纸动态取色 —— App 本身也不参与动态取色，以保持与课程黄金角配色及 Web 端一致的观感。
 */
data class WidgetPalette(
    /** 纸面底色：App 的 surface。 */
    val Surface: ColorProvider,
    /** 内容面板底色：surfaceContainerLow（App 卡片内的次级容器）。 */
    val Panel: ColorProvider,
    /** 主文字：onSurface。 */
    val OnSurface: ColorProvider,
    /** 次级文字（时间 / 地点 / 更新时刻）：onSurfaceVariant。 */
    val OnSurfaceVariant: ColorProvider,
    /** 强调色（正在上课的实时圆点、星期表头「今天」）：primary。 */
    val Primary: ColorProvider,
    /** 强调容器（周次胶囊、今天列高亮）：primaryContainer。 */
    val PrimaryContainer: ColorProvider,
    val OnPrimaryContainer: ColorProvider,
    /** 次级容器（页脚进度胶囊）：secondaryContainer。 */
    val SecondaryContainer: ColorProvider,
    val OnSecondaryContainer: ColorProvider,
    /** 时间列 / 分隔线：surfaceContainerHigh。 */
    val TimeSurface: ColorProvider,
    /** 封面模式下的可读性遮罩（与纸面同色的浅半透明蒙层，让封面在外框清晰可见） */
    val CoverScrim: ColorProvider,
    /** 封面模式下的半透明内容面板（比外框略深，形成分层深度且透出封面） */
    val CoverPanel: ColorProvider,
    /** 封面模式下的半透明主/次胶囊底色 */
    val CoverPrimaryContainer: ColorProvider,
    val CoverSecondaryContainer: ColorProvider,
    /** 是否处于封面图透出模式（供课程块与表头决定分层透明度） */
    val isCoverActive: Boolean = false
) {
    fun forCover(): WidgetPalette = copy(
        Panel = CoverPanel,
        PrimaryContainer = CoverPrimaryContainer,
        SecondaryContainer = CoverSecondaryContainer,
        isCoverActive = true
    )

    fun dayColor(provider: ColorProvider): Color =
        (provider as? androidx.glance.color.DayNightColorProvider)?.day ?: Color.Unspecified

    fun nightColor(provider: ColorProvider): Color =
        (provider as? androidx.glance.color.DayNightColorProvider)?.night ?: Color.Unspecified

    companion object {
        /**
         * 默认小部件配色：直接取 App 的 MD3E 角色色（明暗各一套），与旧版完全一致。
         * 不启用壁纸动态取色 —— App 本身也不参与动态取色。
         */
        val Default: WidgetPalette = fromSchemes(LightColorScheme, DarkColorScheme)

        /** 使用 App 封面种子色（materialkolor Vibrant，与 appColorScheme 同源）派生明暗两套配色。 */
        fun fromSeed(seed: Int?): WidgetPalette {
            if (seed == null) return Default
            return runCatching {
                val light = dynamicColorScheme(
                    seedColor = Color(seed),
                    isDark = false,
                    style = PaletteStyle.Vibrant
                )
                val dark = dynamicColorScheme(
                    seedColor = Color(seed),
                    isDark = true,
                    style = PaletteStyle.Vibrant
                )
                fromSchemes(light, dark)
            }.getOrDefault(Default)
        }

        private fun fromSchemes(light: ColorScheme, dark: ColorScheme): WidgetPalette = WidgetPalette(
            Surface = dayNightColor(light.surface, dark.surface),
            Panel = dayNightColor(light.surfaceContainerLow, dark.surfaceContainerLow),
            OnSurface = dayNightColor(light.onSurface, dark.onSurface),
            OnSurfaceVariant = dayNightColor(light.onSurfaceVariant, dark.onSurfaceVariant),
            Primary = dayNightColor(light.primary, dark.primary),
            PrimaryContainer = dayNightColor(light.primaryContainer, dark.primaryContainer),
            OnPrimaryContainer = dayNightColor(light.onPrimaryContainer, dark.onPrimaryContainer),
            SecondaryContainer = dayNightColor(light.secondaryContainer, dark.secondaryContainer),
            OnSecondaryContainer = dayNightColor(light.onSecondaryContainer, dark.onSecondaryContainer),
            TimeSurface = dayNightColor(light.surfaceContainerHigh, dark.surfaceContainerHigh),
            CoverScrim = dayNightColor(
                light.surface.copy(alpha = .34f),
                dark.surface.copy(alpha = .42f)
            ),
            CoverPanel = dayNightColor(
                light.surfaceContainerLow.copy(alpha = .46f),
                dark.surfaceContainerLow.copy(alpha = .52f)
            ),
            CoverPrimaryContainer = dayNightColor(
                light.primaryContainer.copy(alpha = .82f),
                dark.primaryContainer.copy(alpha = .82f)
            ),
            CoverSecondaryContainer = dayNightColor(
                light.secondaryContainer.copy(alpha = .80f),
                dark.secondaryContainer.copy(alpha = .80f)
            )
        )
    }
}

/**
 * 明 / 暗双色 → Glance 颜色提供者。
 *
 * API 31+ 由桌面端在渲染时按深浅色择一（无需重新组合小部件即可跟随系统换色）；
 * 低版本在组合期按系统当前深浅色取值。
 */
internal fun dayNightColor(day: Color, night: Color): ColorProvider =
    DayNightColorProvider(day = day, night = night)

/** 课程块配色 → Glance 颜色提供者（封面模式下使用半透明底色，让封面图贯穿课程块透出）。 */
internal fun WidgetCardColors.containerColor(translucent: Boolean = false): ColorProvider =
    if (translucent) {
        dayNightColor(containerDay.copy(alpha = 0.76f), containerNight.copy(alpha = 0.76f))
    } else {
        dayNightColor(containerDay, containerNight)
    }

internal fun WidgetCardColors.contentColor(): ColorProvider =
    dayNightColor(contentDay, contentNight)

internal fun WidgetCardColors.accentColor(): ColorProvider =
    dayNightColor(accentDay, accentNight)

/** 课程块内的次级文字（地点 / 教师）配色。 */
internal fun WidgetCardColors.subContentColor(): ColorProvider =
    dayNightColor(subContentDay, subContentNight)

/** 胶囊徽标底色：课程主色 14% 透明度（与课表页徽标 `content.copy(alpha = 0.14f)` 一致）。 */
internal fun WidgetCardColors.badgeColor(): ColorProvider =
    dayNightColor(contentDay.copy(alpha = 0.14f), contentNight.copy(alpha = 0.14f))

/** 文本样式快捷构造。 */
internal fun widgetText(
    color: ColorProvider,
    sizeSp: Int,
    weight: FontWeight? = null,
    align: TextAlign? = null
): TextStyle = TextStyle(color = color, fontSize = sizeSp.sp, fontWeight = weight, textAlign = align)

/**
 * 小部件文案：在 [TimetableWidgetLoader] 之后、组合之前一次性解析，
 * 避免 Glance 组合期反复访问 Context。
 */
internal class WidgetStrings(baseContext: Context) {
    private val context: Context = com.glassous.betterhrbust.core.i18n.AppLocale.wrapContextForTag(
        baseContext,
        com.glassous.betterhrbust.core.i18n.AppLocale.resolveCurrentLocale(baseContext)
    )
    fun weekTitle(week: Int): String = context.getString(R.string.widget_week_title, week)

    fun dayTitle(dayLabel: String): String = context.getString(R.string.widget_day_title, dayLabel)

    val notCurrentWeek: String = context.getString(R.string.widget_not_current_week)
    val weekEmpty: String = context.getString(R.string.widget_week_empty)
    val dayEmpty: String = context.getString(R.string.widget_day_empty)
    val dayFinished: String = context.getString(R.string.widget_day_finished)
    val noSessionTitle: String = context.getString(R.string.widget_no_session_title)
    val noSessionHint: String = context.getString(R.string.widget_no_session_hint)

    /** 页脚进度：今天已上 x/y 节 */
    fun doneProgress(done: Int, total: Int): String = context.getString(R.string.widget_done_progress, done, total)

    /** 页脚进度（窄版 2 列宽，只显示 x/y 节） */
    fun doneProgressShort(done: Int, total: Int): String = context.getString(R.string.widget_done_progress_short, done, total)
}

/**
 * 胶囊标签：全圆角容器 + 单行文字（周次 / 进度 / 课程徽标共用）。
 *
 * 对应 App 内的 `MetricPill` 与课程徽标 `Surface(shape = AppShapes.Pill)`。
 */
@Composable
internal fun WidgetChip(
    text: String,
    container: ColorProvider,
    content: ColorProvider,
    sizeSp: Int,
    weight: FontWeight = FontWeight.Bold,
    horizontalPadding: Dp = 6.dp,
    verticalPadding: Dp = 2.dp
) {
    Box(
        modifier = GlanceModifier
            .cornerRadius(WidgetChipCorner)
            .background(container)
            .padding(horizontal = horizontalPadding, vertical = verticalPadding)
    ) {
        Text(
            text = text,
            style = widgetText(content, sizeSp, weight),
            maxLines = 1
        )
    }
}

/**
 * 小部件根容器：圆角纸面 + 整块可点击（点击任意位置打开 App 课表页）。
 *
 * 同时标记为小部件「背景视图」（[appWidgetBackground]），供系统做圆角裁剪与过渡优化。
 */
@Composable
internal fun WidgetRoot(
    action: Action,
    padding: Dp = WidgetRootPadding,
    palette: WidgetPalette = WidgetPalette.Default,
    cover: Bitmap? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(WidgetRootCorner)
            .background(palette.Surface)
            .clickable(action)
    ) {
        if (cover != null) {
            Image(
                provider = ImageProvider(cover),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = GlanceModifier.fillMaxSize()
            )
            Box(modifier = GlanceModifier.fillMaxSize().background(palette.CoverScrim)) {}
        }
        Column(
            modifier = GlanceModifier.fillMaxSize().padding(padding),
            content = content
        )
    }
}

/** 宽版（4×4 日视图 / 周视图）假期快乐彩蛋面板：插画 + 「假期快乐」+「去享受寒假/暑假吧」。 */
@Composable
internal fun WidgetHolidayEggWide(
    isWinter: Boolean,
    size: DpSize,
    palette: WidgetPalette = WidgetPalette.Default
) {
    val contentHeight = (size.height - widgetRootPadding(size) * 2).coerceAtLeast(80.dp)
    val panelHeight = (contentHeight - WidgetHeaderHeight - 6.dp)
        .coerceAtLeast(60.dp)
    val imgRes = if (isWinter) R.drawable.holiday_winter else R.drawable.holiday_summer
    val seasonTip = if (isWinter) "去享受寒假吧" else "去享受暑假吧"

    Row(
        modifier = GlanceModifier.fillMaxWidth().height(WidgetHeaderHeight),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = GlanceModifier.defaultWeight()) {
            WidgetChip(
                text = "假期快乐",
                container = palette.PrimaryContainer,
                content = palette.OnPrimaryContainer,
                sizeSp = 10
            )
        }
    }
    WidgetGap(6.dp)
    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(panelHeight)
            .cornerRadius(WidgetPanelCorner)
            .background(palette.Panel)
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = GlanceModifier.fillMaxWidth(),
            horizontalAlignment = Alignment.Horizontal.CenterHorizontally
        ) {
            val imgHeight = (panelHeight - 60.dp).coerceIn(72.dp, 160.dp)
            val imgWidth = imgHeight * 1.25f
            Image(
                provider = ImageProvider(imgRes),
                contentDescription = seasonTip,
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier.width(imgWidth).height(imgHeight)
            )
            WidgetGap(8.dp)
            Text(
                text = "假期快乐",
                style = widgetText(palette.OnSurface, 16, FontWeight.Bold),
                maxLines = 1
            )
            WidgetGap(2.dp)
            Text(
                text = seasonTip,
                style = widgetText(palette.OnSurfaceVariant, 12),
                maxLines = 1
            )
        }
    }
}

/** 窄版（2×3 日视图）假期快乐彩蛋：紧凑垂直居中插画 + 「假期快乐」+「去享受寒假/暑假吧」。 */
@Composable
internal fun WidgetHolidayEggNarrow(
    isWinter: Boolean,
    size: DpSize,
    palette: WidgetPalette = WidgetPalette.Default
) {
    val contentHeight = (size.height - widgetRootPadding(size) * 2).coerceAtLeast(60.dp)
    val imgRes = if (isWinter) R.drawable.holiday_winter else R.drawable.holiday_summer
    val seasonTip = if (isWinter) "去享受寒假吧" else "去享受暑假吧"
    val imgHeight = (contentHeight - 62.dp).coerceIn(48.dp, 96.dp)
    val imgWidth = imgHeight * 1.25f

    Box(
        modifier = GlanceModifier.fillMaxWidth().height(contentHeight),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = GlanceModifier.fillMaxWidth(),
            horizontalAlignment = Alignment.Horizontal.CenterHorizontally
        ) {
            Image(
                provider = ImageProvider(imgRes),
                contentDescription = seasonTip,
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier.width(imgWidth).height(imgHeight)
            )
            WidgetGap(6.dp)
            Text(
                text = "假期快乐",
                style = widgetText(palette.OnSurface, 14, FontWeight.Bold),
                maxLines = 1
            )
            WidgetGap(2.dp)
            Text(
                text = seasonTip,
                style = widgetText(palette.OnSurfaceVariant, 11),
                maxLines = 1
            )
        }
    }
}

/**
 * 内容面板：Bento 圆角纸片 + 内边距，统一用中性底色、不做高亮。
 *
 * 高度由调用方以显式 dp 给出（含内边距），内部行高据此分配，因此面板恒好铺满可用区域。
 */
@Composable
internal fun WidgetPanel(
    height: Dp,
    color: ColorProvider,
    padding: Dp = WidgetPanelPadding,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(height)
            .cornerRadius(WidgetPanelCorner)
            .background(color)
            .padding(padding),
        content = content
    )
}

/**
 * 底部状态行：左侧更新时刻，右侧「今天已上 x/y 节」胶囊。
 */
@Composable
internal fun WidgetFooter(
    updatedAt: String,
    progress: String,
    palette: WidgetPalette = WidgetPalette.Default
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(WidgetFooterHeight),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = updatedAt,
            modifier = GlanceModifier.defaultWeight(),
            style = widgetText(palette.OnSurfaceVariant, 9),
            maxLines = 1
        )
        WidgetChip(
            text = progress,
            container = palette.SecondaryContainer,
            content = palette.OnSecondaryContainer,
            sizeSp = 9,
            horizontalPadding = 7.dp,
            verticalPadding = 1.dp
        )
    }
}

/**
 * 固定高度的空白间隔。
 *
 * 不使用 Glance 的 `Spacer`：其默认沿主轴扩展，会把后续内容挤出可视区域；
 * 这里以「有明确高度的空 Box」表达间隔，几何尺寸完全确定。
 */
@Composable
internal fun WidgetGap(height: Dp) {
    Box(modifier = GlanceModifier.fillMaxWidth().height(height)) {}
}

/**
 * 空态 / 占位：居中标题 + 可选提示（未登录、无课表缓存、本周无课、今天无课共用）。
 *
 * 居中交给外层 Box（FrameLayout 的 gravity），内层 Column 保持 wrap_content，
 * 避免在 Column 中使用 fillMaxHeight 导致高度占满整块小部件。
 */
@Composable
internal fun WidgetEmptyState(
    title: String,
    hint: String = "",
    palette: WidgetPalette = WidgetPalette.Default
) {
    Box(
        modifier = GlanceModifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.Horizontal.CenterHorizontally) {
            Text(
                text = title,
                style = widgetText(palette.OnSurface, 12, FontWeight.Bold),
                maxLines = 2
            )
            if (hint.isNotEmpty()) {
                WidgetGap(3.dp)
                Text(
                    text = hint,
                    style = widgetText(palette.OnSurfaceVariant, 10),
                    maxLines = 2
                )
            }
        }
    }
}

/**
 * 课程块的状态徽标：停课 / 考试 / 实验 / 自定 / 调课 / 非本周（优先级从高到低）。
 *
 * 与 App 内课表卡片的徽标口径一致，供周视图、日视图与窄版列表共用。
 */
internal fun widgetTagOf(cell: WidgetCell, strings: WidgetStrings): String = when {
    cell.course.isCancelled -> "停课"
    cell.course.isExam -> "考试"
    cell.course.customCategory == "lab" -> "实验"
    cell.course.isCustomCourse -> "自定"
    cell.course.isRescheduled -> "调课"
    !cell.activeInWeek -> strings.notCurrentWeek
    else -> ""
}

/** 该课程块是否需要为状态徽标预留一行（否则块高不足时徽标会被裁切）。 */
internal fun WidgetCell.needsTagLine(): Boolean =
    !activeInWeek ||
        course.isCancelled ||
        course.isExam ||
        course.isCustomCourse ||
        course.isRescheduled ||
        course.customTimeText.isNotEmpty()

/**
 * 课表色块（周视图与日视图网格共用）：胶囊徽标 + 加粗课程名 + 上课教室（+ 教师）。
 *
 * 与课表页 `CourseBlock` 同构：
 * - 非本周 / 已停课的课程配色已弱化，并在顶部以胶囊徽标注明；
 * - 自定义时段（实验 / 加课 / 考试）并入地点行，块内不再单独占一行；
 * - 正在上课时加一圈强调色描边与右上角主色实时圆点。
 *
 * 块内文字行数由调用方按块高算好的 [layout] 决定：课程名与教室都会充分换行，
 * 行高不足时才逐级收紧，因此文字不会被裁切。
 *
 * 尺寸完全由调用方以显式 dp 给出，块内不做任何高度填充。
 *
 * @param detailed 宽版排版：课程名 12sp、次级文字 10sp、左右内边距更大
 */
@Composable
internal fun GridCourseBlock(
    cell: WidgetCell,
    strings: WidgetStrings,
    layout: BlockTextLayout,
    detailed: Boolean,
    modifier: GlanceModifier = GlanceModifier,
    palette: WidgetPalette = WidgetPalette.Default
) {
    val badge = widgetTagOf(cell, strings)
    val locationText = buildString {
        // 停课课程不必再重复自定义时段：本周这节课不上
        if (!cell.course.isCancelled && cell.course.customTimeText.isNotEmpty()) {
            append(cell.course.customTimeText.replace(" ", ""))
            append(" · ")
        }
        append(cell.course.location.ifEmpty { "待定" })
    }

    val content: @Composable () -> Unit = {
        Column(
            modifier = GlanceModifier.padding(
                horizontal = if (detailed) 6.dp else 4.dp,
                vertical = if (detailed) 4.dp else 2.dp
            )
        ) {
            if (layout.showBadge && badge.isNotEmpty()) {
                WidgetChip(
                    text = badge,
                    container = cell.colors.badgeColor(),
                    content = cell.colors.contentColor(),
                    sizeSp = if (detailed) 8 else 7,
                    horizontalPadding = 5.dp,
                    verticalPadding = 1.dp
                )
            }
            Text(
                text = cell.course.courseName,
                style = widgetText(
                    color = cell.colors.contentColor(),
                    sizeSp = if (detailed) 12 else 10,
                    weight = FontWeight.Bold
                ),
                maxLines = layout.nameLines
            )
            if (layout.locationLines > 0) {
                Text(
                    text = locationText,
                    style = widgetText(cell.colors.subContentColor(), if (detailed) 10 else 8),
                    maxLines = layout.locationLines
                )
            }
            if (layout.showTeacher) {
                Text(
                    text = cell.course.teacher.ifEmpty { "—" },
                    style = widgetText(cell.colors.subContentColor(), 9),
                    maxLines = 1
                )
            }
        }
    }

    if (cell.isOngoing) {
        // 正在上课：外层强调色描边（1dp）+ 内层课程底色，右上角主色实时圆点
        Box(
            modifier = modifier
                .cornerRadius(WidgetBlockCorner + 1.dp)
                .background(cell.colors.accentColor())
                .padding(1.dp)
        ) {
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .cornerRadius(WidgetBlockCorner)
                    .background(cell.colors.containerColor(translucent = palette.isCoverActive))
            ) {
                content()
                Box(
                    modifier = GlanceModifier.fillMaxSize().padding(top = 4.dp, end = 4.dp),
                    contentAlignment = Alignment.TopEnd
                ) {
                    Box(
                        modifier = GlanceModifier
                            .size(6.dp)
                            .cornerRadius(3.dp)
                            .background(palette.Primary)
                    ) {}
                }
            }
        }
    } else {
        Box(
            modifier = modifier
                .cornerRadius(WidgetBlockCorner)
                .background(cell.colors.containerColor(translucent = palette.isCoverActive))
        ) {
            content()
        }
    }
}
