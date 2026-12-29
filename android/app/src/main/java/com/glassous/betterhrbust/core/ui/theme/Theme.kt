package com.glassous.betterhrbust.core.ui.theme

import androidx.compose.ui.graphics.Color
import com.materialkolor.PaletteStyle
import com.materialkolor.ktx.animateColorScheme
import com.materialkolor.rememberDynamicColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 当前应用内是否处于深色主题。
 *
 * 应用支持独立于系统主题的深浅色切换，需要感知明暗的组件（如课表课程配色）
 * 应读取该值而不是 isSystemInDarkTheme()，否则在应用内主题与系统主题不一致时配色错乱。
 */
val LocalDarkTheme = staticCompositionLocalOf { false }
internal val LocalMonetEnabled = staticCompositionLocalOf { false }

@Composable
internal fun appColorScheme(darkTheme: Boolean, coverSeed: Int?) =
    if (coverSeed == null) betterHrbustColorScheme(darkTheme) else
        rememberDynamicColorScheme(
            seedColor = Color(coverSeed), isDark = darkTheme, style = PaletteStyle.Vibrant
        )

/**
 * 应用主题：Material 3 Expressive。
 *
 * - 配色：默认品牌 indigo，开启莫奈取色后使用封面派生的 Vibrant 色板；
 * - 动效：`MotionScheme.expressive()`，组件动画统一走弹簧，位置/尺寸用 Spatial、颜色/透明度用 Effects；
 * - 字体：MD3E 默认 15 档正文 + 15 档 Emphasized 字阶；
 * - 形状：8 档圆角令牌（含 M3E 新增的 largeIncreased / extraLargeIncreased / extraExtraLarge）。
 */
@Composable
fun BetterHRBUSTTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    coverSeed: Int? = null,
    fontScale: Float = 1f,
    radiusScale: Float = 1f,
    content: @Composable () -> Unit
) {
    val scheme = appColorScheme(darkTheme, coverSeed)
    val device = androidx.compose.ui.platform.LocalDensity.current
    val scaled = androidx.compose.runtime.remember(device, fontScale) {
        androidx.compose.ui.unit.Density(device.density, device.fontScale * fontScale)
    }
    CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides scaled,
        LocalRadiusScale provides radiusScale,
        LocalDarkTheme provides darkTheme,
        LocalMonetEnabled provides (coverSeed != null)
    ) {
        MaterialExpressiveTheme(
            colorScheme = animateColorScheme(scheme),
            motionScheme = MotionScheme.expressive(),
            typography = Typography,
            shapes = androidx.compose.runtime.remember(radiusScale) { themeShapes(radiusScale) },
            content = content
        )
    }
}
