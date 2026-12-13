package com.glassous.betterhrbust.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.staticCompositionLocalOf
import com.glassous.betterhrbust.core.util.DebugFestivalMock
import com.glassous.betterhrbust.core.util.DebugWinterSnowMock
import com.glassous.betterhrbust.core.util.FestivalThemes
import com.glassous.betterhrbust.feature.dashboard.LocalHarbinObservation
import com.glassous.betterhrbust.feature.dashboard.rememberHarbinObservation
import com.glassous.betterhrbust.feature.dashboard.sceneAccent
import com.glassous.betterhrbust.feature.dashboard.sceneSeason

/**
 * 当前应用内是否处于深色主题。
 *
 * 应用支持独立于系统主题的深浅色切换，需要感知明暗的组件（如课表课程配色）
 * 应读取该值而不是 isSystemInDarkTheme()，否则在应用内主题与系统主题不一致时配色错乱。
 */
val LocalDarkTheme = staticCompositionLocalOf { false }

/**
 * 应用主题：Material 3 Expressive。
 *
 * - 配色：在品牌 indigo 色板上叠加哈尔滨的自然昼夜色调；
 * - 动效：`MotionScheme.expressive()`，组件动画统一走弹簧，位置/尺寸用 Spatial、颜色/透明度用 Effects；
 * - 字体：MD3E 默认 15 档正文 + 15 档 Emphasized 字阶；
 * - 形状：8 档圆角令牌（含 M3E 新增的 largeIncreased / extraLargeIncreased / extraExtraLarge）。
 */
@Composable
fun BetterHRBUSTTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    motionEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val observation = rememberHarbinObservation(motionEnabled)
    val date by remember(observation) {
        derivedStateOf(structuralEqualityPolicy()) { observation.value.localTime.toLocalDate() }
    }
    val night by remember(observation) {
        derivedStateOf(structuralEqualityPolicy()) { observation.value.sky.darkness }
    }
    val previewFestival = DebugFestivalMock.selectedFestival
    val festival = remember(date, previewFestival) { FestivalThemes.resolve(date)?.id }
    val tint = sceneAccent(sceneSeason(date, festival, DebugWinterSnowMock.mode), festival)
    val palette = remember(darkTheme, night, tint, festival) {
        appAmbientColorScheme(betterHrbustColorScheme(darkTheme), darkTheme, night, tint, festival != null)
    }
    CompositionLocalProvider(LocalDarkTheme provides darkTheme, LocalHarbinObservation provides observation) {
        MaterialExpressiveTheme(
            colorScheme = palette,
            motionScheme = MotionScheme.expressive(),
            typography = Typography,
            shapes = ThemeShapes,
            content = content
        )
    }
}
