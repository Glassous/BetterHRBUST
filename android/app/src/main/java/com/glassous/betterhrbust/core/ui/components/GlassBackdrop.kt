package com.glassous.betterhrbust.core.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

/**
 * 全局液态玻璃效果开关（默认开启）。
 * 关闭后回退为纯高斯模糊，且保持与开启时相同的半透明表面 alpha。
 */
val LocalLiquidGlassEnabled = compositionLocalOf { true }

/**
 * 主窗口根级背景采样源：供底部导航栏（NavigationDock）与悬浮弹窗（FloatingBottomSheet）采样。
 */
val LocalRootBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/**
 * 页面内容层背景采样源：供次级页面顶栏按钮与 AI 助手输入框采样下方滚动内容。
 */
val LocalPageContentBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/**
 * 统一的半透明高斯模糊 / 液态玻璃表面修饰符：
 * - API 31+ 且提供有效 [backdrop] 时：使用 `drawBackdrop` 渲染高斯模糊与半透明表面 [tintColor]；
 * - 开启 [liquidGlassEnabled] 且 API 33+ 时：额外叠加 `vibrancy()`、`lens(...)` 折射与边缘高光；
 * - 无论是否开启液态玻璃，表面半透明度均由 [tintColor] 统一控制，保证透明度完全一致；
 * - API 30 或无 [backdrop] 时自动回退为半透明纯色背景。
 */
@Composable
fun Modifier.glassSurface(
    backdrop: Backdrop?,
    shape: () -> Shape,
    tintColor: Color,
    blurRadius: Dp = 20.dp,
    refractionHeight: Dp = 12.dp,
    refractionAmount: Dp = 24.dp,
    liquidGlassEnabled: Boolean = LocalLiquidGlassEnabled.current,
    exportedBackdrop: LayerBackdrop? = null,
    chromaticAberration: Boolean = false,
): Modifier {
    if (backdrop == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        return this
            .clip(shape())
            .background(tintColor)
    }

    val canUseLens = liquidGlassEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = shape,
        effects = {
            if (canUseLens) {
                vibrancy()
            }
            blur(blurRadius.toPx())
            if (canUseLens) {
                lens(
                    refractionHeight = refractionHeight.toPx(),
                    refractionAmount = refractionAmount.toPx(),
                    chromaticAberration = chromaticAberration,
                )
            }
        },
        highlight = null,
        shadow = null,
        exportedBackdrop = exportedBackdrop,
        onDrawSurface = {
            drawRect(tintColor)
        },
    )
}
