package com.glassous.betterhrbust.core.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/*
 * ---------------------------------------------------------------------------
 * Material 3 Expressive 配色。
 *
 * 色板由品牌主色 #6366F1（与官网 / landing 的 indigo 品牌色一致）经
 * Material Color Utilities 的 VIBRANT 方案派生：保留品牌蓝紫色相，
 * 同时把亮度与色度拉开到 MD3E 需要的对比层级。
 * 所有色值均为 HCT 计算结果，勿手工微调（会破坏角色间的对比关系）。
 * ---------------------------------------------------------------------------
 */

// ---------------- 中性色阶（桌面小部件仍沿用，保持与旧版组件一致） ----------------

val Zinc50 = Color(0xFFFAFAFA)
val Zinc100 = Color(0xFFF4F4F5)
val Zinc200 = Color(0xFFE4E4E7)
val Zinc300 = Color(0xFFD4D4D8)
val Zinc400 = Color(0xFFA1A1AA)
val Zinc500 = Color(0xFF71717A)
val Zinc600 = Color(0xFF52525B)
val Zinc700 = Color(0xFF3F3F46)
val Zinc800 = Color(0xFF27272A)
val Zinc900 = Color(0xFF18181B)
val Zinc950 = Color(0xFF09090B)

// ---------------- 页面底色 / 表面 ----------------

/** 页面底色（浅色）：清爽中性冷白。 */
val AppBackgroundLight = Color(0xFFF5F6FA)

/** 页面底色（深色）：深邃中性碳灰。 */
val AppBackgroundDark = Color(0xFF0E1117)

/** 卡片 / 弹层表面。 */
val AppSurfaceLight = Color(0xFFFFFFFF)
val AppSurfaceDark = Color(0xFF161A23)

// ---------------- 语义色（品牌色板配套） ----------------

/** danger / rose 系列。 */
val Rose100 = Color(0xFFFFDAD6)
val Rose200 = Color(0xFFFECDD3)
val Rose400 = Color(0xFFFB7185)
val Rose500 = Color(0xFFF43F5E)
val Rose600 = Color(0xFFBA1A1A)
val Rose800 = Color(0xFF93000A)
val Rose950 = Color(0xFF4C0519)

/** warning / amber 系列。 */
val Amber400 = Color(0xFFFFB95E)
val Amber500 = Color(0xFFF0A03C)
val Amber600 = Color(0xFFD97706)
val Amber700 = Color(0xFF8A5100)
val Amber950 = Color(0xFF2E2115)

/** success / emerald 系列。 */
val Emerald500 = Color(0xFF10B981)

/**
 * 明 / 暗两套「警告提示」配色（登录失效横幅等）。
 *
 * 语义上仍是警示（琥珀），但容器 / 描边取 MD3E 的柔和容器层级，
 * 与新的蓝紫主色共存时不会显得突兀。
 */
data class WarningBannerColors(
    val container: Color,
    val border: Color,
    val content: Color,
    val accent: Color
)

fun warningBannerColors(dark: Boolean): WarningBannerColors = if (dark) {
    WarningBannerColors(
        container = Color(0xFF2E2115),
        border = Color(0xFF6B4A1C),
        content = Amber400,
        accent = Amber500
    )
} else {
    WarningBannerColors(
        container = Color(0xFFFFF4E5),
        border = Color(0xFFF0C48A),
        content = Amber700,
        accent = Amber600
    )
}

// ---------------- Material 3 配色方案 ----------------
// internal：桌面小部件（Glance / RemoteViews）直接读取同一套角色色，避免两处各写一份色值而漂移。

internal val LightColorScheme = lightColorScheme(
    // 主色：清澈品牌靛蓝，提升按钮与激活态辨识度
    primary = Color(0xFF4355B9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0E4FF),
    onPrimaryContainer = Color(0xFF0E1B5E),
    inversePrimary = Color(0xFFB8C4FF),
    primaryFixed = Color(0xFFE0E4FF),
    primaryFixedDim = Color(0xFFB8C4FF),
    onPrimaryFixed = Color(0xFF09144B),
    onPrimaryFixedVariant = Color(0xFF2A3B9E),
    secondary = Color(0xFF565E71),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6E9F8),
    onSecondaryContainer = Color(0xFF171E30),
    secondaryFixed = Color(0xFFE6E9F8),
    secondaryFixedDim = Color(0xFFC4C9DD),
    onSecondaryFixed = Color(0xFF131A2C),
    onSecondaryFixedVariant = Color(0xFF3E4659),
    tertiary = Color(0xFF6B538C),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFEDE2FF),
    onTertiaryContainer = Color(0xFF251244),
    tertiaryFixed = Color(0xFFEDE2FF),
    tertiaryFixedDim = Color(0xFFD6BFF7),
    onTertiaryFixed = Color(0xFF251244),
    onTertiaryFixedVariant = Color(0xFF523B72),
    background = AppBackgroundLight,
    onBackground = Color(0xFF171923),
    surface = AppBackgroundLight,
    onSurface = Color(0xFF171923),
    surfaceVariant = Color(0xFFE4E7F0),
    onSurfaceVariant = Color(0xFF4A4E5C),
    surfaceTint = Color(0xFF4355B9),
    inverseSurface = Color(0xFF2B2E38),
    inverseOnSurface = Color(0xFFF3F4F8),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A),
    outline = Color(0xFF757988),
    outlineVariant = Color(0xFFD8DCE8),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFDDE0EA),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F2F8),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFE9ECF4),
    surfaceContainerHighest = Color(0xFFE1E5F0)
)

internal val DarkColorScheme = darkColorScheme(
    // 主色：柔和亮靛蓝，深色下保持高可读性
    primary = Color(0xFFB8C4FF),
    onPrimary = Color(0xFF10206D),
    primaryContainer = Color(0xFF2B397A),
    onPrimaryContainer = Color(0xFFE0E4FF),
    inversePrimary = Color(0xFF4355B9),
    primaryFixed = Color(0xFFE0E4FF),
    primaryFixedDim = Color(0xFFB8C4FF),
    onPrimaryFixed = Color(0xFF09144B),
    onPrimaryFixedVariant = Color(0xFF2A3B9E),
    secondary = Color(0xFFC4C9DD),
    onSecondary = Color(0xFF283041),
    secondaryContainer = Color(0xFF272D3C),
    onSecondaryContainer = Color(0xFFE2E6F5),
    secondaryFixed = Color(0xFFE6E9F8),
    secondaryFixedDim = Color(0xFFC4C9DD),
    onSecondaryFixed = Color(0xFF131A2C),
    onSecondaryFixedVariant = Color(0xFF3E4659),
    tertiary = Color(0xFFD6BFF7),
    onTertiary = Color(0xFF3A255A),
    tertiaryContainer = Color(0xFF483369),
    onTertiaryContainer = Color(0xFFEDE2FF),
    tertiaryFixed = Color(0xFFEDE2FF),
    tertiaryFixedDim = Color(0xFFD6BFF7),
    onTertiaryFixed = Color(0xFF251244),
    onTertiaryFixedVariant = Color(0xFF523B72),
    background = AppBackgroundDark,
    onBackground = Color(0xFFE6E8F0),
    surface = AppBackgroundDark,
    onSurface = Color(0xFFE6E8F0),
    surfaceVariant = Color(0xFF2A2F3C),
    onSurfaceVariant = Color(0xFFB3B8C7),
    surfaceTint = Color(0xFFB8C4FF),
    inverseSurface = Color(0xFFE6E8F0),
    inverseOnSurface = Color(0xFF1E222B),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF8C91A1),
    outlineVariant = Color(0xFF2D3342),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF323846),
    surfaceDim = Color(0xFF0E1117),
    surfaceContainerLowest = Color(0xFF161A23),
    surfaceContainerLow = Color(0xFF1B202B),
    surfaceContainer = Color(0xFF1A1F29),
    surfaceContainerHigh = Color(0xFF232936),
    surfaceContainerHighest = Color(0xFF2C3342)
)

/** 应用当前使用的 Material 3 Expressive 配色方案。 */
internal fun betterHrbustColorScheme(darkTheme: Boolean) =
    if (darkTheme) DarkColorScheme else LightColorScheme

/**
 * 中性灰课程配色：非当前教学周的课程统一走该语义色（对齐 Web 的 COURSE_MUTED）。
 * 当前教学周的课程配色由 [CourseColorPalette] 的黄金角 HSL 算法动态生成。
 */
val CourseMutedColor = CourseMutedColors(
    backgroundLight = Color(0xFFE9ECF4),
    textLight = Color(0xFF6E7382),
    backgroundDark = Color(0xFF212734),
    textDark = Color(0xFFB3B8C7)
)

data class CourseMutedColors(
    val backgroundLight: Color,
    val textLight: Color,
    val backgroundDark: Color,
    val textDark: Color
)
