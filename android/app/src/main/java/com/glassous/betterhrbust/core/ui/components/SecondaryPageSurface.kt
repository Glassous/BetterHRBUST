package com.glassous.betterhrbust.core.ui.components

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.ui.theme.AppMotion

/** 二级页面进入起始圆角半径（从 Bento 卡片感展开至全屏）。 */
val SecondaryPageEnterCorner = 36.dp

/** 二级页面返回 / 预测性返回收折时的圆角半径（MD3E extraLargeIncreased）。 */
val SecondaryPageExitCorner = 32.dp

/** 二级页面返回 / 预测性返回收折时的最大悬浮投影高度。 */
private val SecondaryPageExitElevation = 18.dp

/**
 * 二级页面立体空间容器：
 * - 正向进入（`PreEnter -> Visible`）：圆角由 [SecondaryPageEnterCorner] 丝滑展开至 0dp；
 * - 返回与系统预测性返回手势（`Visible -> PostExit`）：Navigation Compose 会实时 seek 同一条
 *   [transition]，因此圆角（0dp → 32dp）、悬浮投影（0dp → 18dp）与边缘微弱轮廓均与手指进度 1:1 同步；
 *   手势取消回弹时自动收回。
 *
 * 保持整页底色不透明，避免收折或滑出时下层主界面从文字缝隙中透出穿帮。
 */
@Composable
fun AnimatedContentScope.SecondaryPageSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val enterProgress by transition.animateFloat(
        transitionSpec = {
            tween(AppMotion.SecondaryEnterMillis, easing = AppMotion.EmphasizedDecelerate)
        },
        label = "secondaryPageEnterCornerProgress"
    ) { state -> if (state == EnterExitState.PreEnter) 1f else 0f }

    val exitProgress by transition.animateFloat(
        transitionSpec = {
            tween(AppMotion.SecondaryExitMillis, easing = AppMotion.StandardEasing)
        },
        label = "secondaryPageExitProgress"
    ) { state -> if (state == EnterExitState.PostExit) 1f else 0f }

    val density = LocalDensity.current
    val enterCornerPx = with(density) { SecondaryPageEnterCorner.toPx() } * enterProgress
    val exitCornerPx = with(density) { SecondaryPageExitCorner.toPx() } * exitProgress
    val cornerPx = maxOf(enterCornerPx, exitCornerPx)
    val cornerShape = if (cornerPx > 0.5f) RoundedCornerShape(cornerPx) else RectangleShape
    val elevationPx = with(density) { SecondaryPageExitElevation.toPx() } * exitProgress
    val outlineAlpha = (exitProgress * 0.45f).coerceIn(0f, 0.45f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                shape = cornerShape
                clip = cornerPx > 0.5f
                shadowElevation = elevationPx
            }
            .background(MaterialTheme.colorScheme.background)
            .then(
                if (outlineAlpha > 0.01f) {
                    Modifier.border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = outlineAlpha),
                        shape = cornerShape
                    )
                } else {
                    Modifier
                }
            )
    ) {
        content()
    }
}
