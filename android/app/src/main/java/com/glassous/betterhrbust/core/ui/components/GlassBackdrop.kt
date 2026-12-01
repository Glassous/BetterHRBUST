package com.glassous.betterhrbust.core.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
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
 * 悬浮 BottomSheet 导出的玻璃背景采样源：
 * 仅在 [FloatingBottomSheet] 内部非空，供弹窗内部卡片与分组组件实现无循环嵌套的半透明玻璃化渲染。
 */
val LocalFloatingSheetBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/**
 * 统一的液态玻璃表面修饰符：
 * - 开启液态玻璃（未开启节能模式）且 API 31+、提供有效 [backdrop] 时：
 *   使用 `drawBackdrop` 渲染半透明 [tintColor]、高斯模糊，并在 API 33+ 叠加 `vibrancy()` 与 `lens(...)` 折射；
 * - 关闭液态玻璃（开启节能模式）或 API 30 / 无 [backdrop] 时：
 *   直接回退为完全不透明的原始材质（`tintColor.copy(alpha = 1f)`），不执行 Backdrop 采样与着色器渲染。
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
    depthEffect: Boolean = true,
    chromaticAberration: Boolean = false,
): Modifier {
    if (!liquidGlassEnabled || backdrop == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        val opaqueColor = if (tintColor == Color.Transparent) Color.Transparent else tintColor.copy(alpha = 1f)
        return this
            .clip(shape())
            .background(opaqueColor)
    }

    val canUseLens = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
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
                    depthEffect = depthEffect,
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

/**
 * 悬浮 BottomSheet 内部组件的半透明玻璃化修饰符：
 * - 开启液态玻璃且位于 [FloatingBottomSheet] 内部时，采样外层面板通过 `exportedBackdrop` 导出的 [LocalFloatingSheetBackdrop]；
 * - 开启节能模式或位于普通页面时，自动保持完全不透明的原始背景。
 */
@Composable
fun Modifier.sheetInnerGlass(
    shape: Shape,
    tintColor: Color,
    alpha: Float? = null,
): Modifier {
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    val sheetBackdrop = LocalFloatingSheetBackdrop.current
    if (!liquidGlassEnabled || sheetBackdrop == null) {
        return this
            .clip(shape)
            .background(tintColor)
    }
    val isDark = LocalDarkTheme.current
    val resolvedAlpha = alpha ?: if (isDark) 0.50f else 0.56f
    val translucentColor = if (tintColor == Color.Transparent) {
        Color.Transparent
    } else {
        tintColor.copy(alpha = (tintColor.alpha * resolvedAlpha).coerceIn(0f, 1f))
    }
    return this.glassSurface(
        backdrop = sheetBackdrop,
        shape = { shape },
        tintColor = translucentColor,
        blurRadius = 12.dp,
        refractionHeight = 8.dp,
        refractionAmount = 14.dp,
        liquidGlassEnabled = true,
        depthEffect = true,
    )
}

/**
 * 适配 BottomSheet 内部的半透明玻璃化容器：
 * 开启液态玻璃且位于弹窗内时启用半透明玻璃背景；节能模式或非弹窗环境退回完全不透明的标准 [Surface]。
 */
@Composable
fun SheetGlassSurface(
    shape: Shape,
    color: Color,
    modifier: Modifier = Modifier,
    contentColor: Color = contentColorFor(color),
    glassAlpha: Float? = null,
    content: @Composable () -> Unit,
) {
    val inGlassSheet = LocalLiquidGlassEnabled.current && LocalFloatingSheetBackdrop.current != null
    if (!inGlassSheet) {
        Surface(
            modifier = modifier,
            shape = shape,
            color = color,
            contentColor = contentColor,
            content = content,
        )
        return
    }

    Box(modifier = modifier, propagateMinConstraints = true) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .sheetInnerGlass(
                    shape = shape,
                    tintColor = color,
                    alpha = glassAlpha,
                )
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = shape,
            color = Color.Transparent,
            contentColor = contentColor,
            content = content,
        )
    }
}
