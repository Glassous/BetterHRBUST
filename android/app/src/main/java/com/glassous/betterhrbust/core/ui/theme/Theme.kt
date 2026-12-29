package com.glassous.betterhrbust.core.ui.theme

import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.glassous.betterhrbust.core.datastore.InterfacePalette
import com.materialkolor.toColorScheme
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
internal val LocalInterfacePalette = staticCompositionLocalOf { InterfacePalette.DEFAULT }
internal val LocalScenicSeed = staticCompositionLocalOf<Int?> { null }
internal val LocalMonetEnabled = staticCompositionLocalOf { false }

@Composable
internal fun appColorScheme(darkTheme: Boolean, coverSeed: Int?, palette: InterfacePalette) =
    if (coverSeed != null) rememberDynamicColorScheme(
        seedColor = Color(coverSeed), isDark = darkTheme, style = PaletteStyle.Vibrant
    ) else remember(darkTheme, palette) {
        val brand = betterHrbustColorScheme(darkTheme)
        palette.generateScheme(darkTheme)?.toColorScheme()?.copy(
            // Errors must keep their established semantic color, including on monochrome.
            error = brand.error, onError = brand.onError,
            errorContainer = brand.errorContainer, onErrorContainer = brand.onErrorContainer
        ) ?: brand
    }

/**
 * 应用主题：Material 3 Expressive。
 *
 * - 默认沿用品牌 / 封面取色；手选界面色系时，概览仍保留自己的封面。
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
    interfacePalette: InterfacePalette = InterfacePalette.DEFAULT,
    content: @Composable () -> Unit
) {
    val globalSeed = interfacePalette.globalCoverSeed(coverSeed)
    val scheme = appColorScheme(darkTheme, globalSeed, interfacePalette)
    val device = androidx.compose.ui.platform.LocalDensity.current
    val scaled = androidx.compose.runtime.remember(device, fontScale) {
        androidx.compose.ui.unit.Density(device.density, device.fontScale * fontScale)
    }
    CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides scaled,
        LocalRadiusScale provides radiusScale,
        LocalDarkTheme provides darkTheme,
        LocalInterfacePalette provides interfacePalette,
        LocalScenicSeed provides coverSeed,
        LocalMonetEnabled provides (globalSeed != null)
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
