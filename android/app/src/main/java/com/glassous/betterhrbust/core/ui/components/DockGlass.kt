package com.glassous.betterhrbust.core.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.glassous.glescompose.glass.LocalLiquidGlassEnabled
import com.glassous.glescompose.glass.glassSurface
import com.kyant.backdrop.Backdrop

/**
 * 与底部导航坞一致的玻璃护栏底色。
 *
 * GlesCompose 的 `dockGlassTint` 为库内部实现，应用侧需要相同观感时在此复刻一份。
 */
@Composable
internal fun dockGlassTint(): Color {
    val colors = MaterialTheme.colorScheme
    return if (colors.surface.luminance() < .5f) colors.surfaceContainerHigh.copy(alpha = .60f)
    else colors.surfaceBright.copy(alpha = .66f)
}

/**
 * 与底部导航坞一致的液态玻璃表面：模糊 / 折射参数跟随 GlesCompose 导航坞，
 * 用于页面内的悬浮胶囊按钮、封面操作条等需要同款质感的元素。
 */
@Composable
internal fun Modifier.dockGlass(
    backdrop: Backdrop?,
    shape: () -> Shape,
    tint: Color = dockGlassTint(),
    enabled: Boolean = LocalLiquidGlassEnabled.current,
) = glassSurface(
    backdrop = backdrop,
    shape = shape,
    tintColor = tint,
    blurRadius = 14.dp,
    refractionHeight = 12.dp,
    refractionAmount = 22.dp,
    liquidGlassEnabled = enabled,
    depthEffect = true,
    chromaticAberration = false,
)
