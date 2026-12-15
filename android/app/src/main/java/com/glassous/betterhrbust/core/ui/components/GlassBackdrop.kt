package com.glassous.betterhrbust.core.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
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
 * 全局液态玻璃效果开关（默认开启；开启节能模式后关闭）。
 */
val LocalLiquidGlassEnabled = compositionLocalOf { true }

/**
 * 主窗口根级背景采样源：供底部导航栏（NavigationDock）、悬浮弹窗（FloatingBottomSheet）与弹窗采样。
 */
val LocalRootBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/**
 * 页面内容层背景采样源：供次级页面顶栏按钮与 AI 助手输入框采样下方滚动内容；
 * 也可以是纯色合成的采样源（如卡片内不便采样自身层级的玻璃控件），不要求来自真实内容层。
 */
val LocalPageContentBackdrop = compositionLocalOf<Backdrop?> { null }

/**
 * 悬浮 BottomSheet 导出的玻璃背景采样源：
 * 仅在 [FloatingBottomSheet] 内部非空，供弹窗内部卡片与分组组件实现无循环嵌套的半透明玻璃化渲染。
 */
val LocalFloatingSheetBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/**
 * 纯色玻璃采样源：用于不透明卡片内、无法采样真实内容层的玻璃控件。
 *
 * 颜色保存在 Snapshot State 中，并在绘制阶段读取：深浅色切换写入新颜色后，
 * 玻璃节点会因该读取失效而重新采样，不会把切换前的主题底色留在玻璃层缓存里。
 */
@Composable
fun rememberSolidColorBackdrop(color: Color): Backdrop {
    val colorState = rememberUpdatedState(color)
    return remember { SolidColorBackdrop(colorState) }
}

private class SolidColorBackdrop(
    private val color: State<Color>,
) : Backdrop {

    override val isCoordinatesDependent: Boolean = false

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    ) {
        drawRect(color.value)
    }
}

/**
 * 液态玻璃是否真正可用：液态玻璃开关打开、提供有效 [backdrop]，且系统版本支持 Backdrop 采样。
 *
 * 供需要「玻璃态 / 实心态」两套完全不同外观的组件统一判定，
 * 避免各自重复 `Build.VERSION` 与 CompositionLocal 判断导致降级口径不一致。
 */
@Composable
fun liquidGlassSurfaceAvailable(backdrop: Backdrop?): Boolean =
    LocalLiquidGlassEnabled.current && backdrop != null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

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
            // backdrop 的 lens 只接受圆角矩形类形状（CornerBasedShape / RoundedRectangularShape），
            // 其它形状（如 RectangleShape）会直接抛 UnsupportedOperationException，
            // 这里统一兜底为「仅模糊」，避免任何调用点因形状不被支持而崩溃。
            if (canUseLens && shape() is CornerBasedShape) {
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
 * 悬浮 BottomSheet 内部组件的半透明玻璃化修饰符（柔和普通玻璃质感）。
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
    val resolvedAlpha = alpha ?: if (isDark) 0.44f else 0.50f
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
 * 适配 BottomSheet 内部的半透明玻璃化容器。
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

@Composable
internal fun dockGlassTint(): Color {
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    return if (colors.surface.luminance() < .5f) colors.surfaceContainerHigh.copy(alpha = .48f)
    else colors.surfaceBright.copy(alpha = .52f)
}

@Composable
internal fun Modifier.dockGlass(
    backdrop: Backdrop?,
    shape: () -> Shape,
    tint: Color = dockGlassTint(),
    enabled: Boolean = LocalLiquidGlassEnabled.current
) = glassSurface(
    backdrop = backdrop, shape = shape, tintColor = tint,
    blurRadius = 6.dp, refractionHeight = 12.dp, refractionAmount = 28.dp,
    liquidGlassEnabled = enabled, depthEffect = true, chromaticAberration = true
)
