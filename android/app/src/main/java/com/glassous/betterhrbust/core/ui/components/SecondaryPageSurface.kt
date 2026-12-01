package com.glassous.betterhrbust.core.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.ui.theme.AppMotion

/** 二级页面进入起始圆角半径（无共享来源回退时，从 Bento 卡片感展开至全屏）。 */
val SecondaryPageEnterCorner = 36.dp

/** 二级页面返回 / 预测性返回拖拽收折时的圆角半径（MD3E extraLargeIncreased）。 */
val SecondaryPageExitCorner = 32.dp

/** 二级页面预测性返回拖拽时的最大悬浮投影高度。 */
private val SecondaryPageExitElevation = 20.dp

/** 预测性返回拖拽阶段的最大缩小幅度（1.0 -> 0.85）。 */
private const val PredictiveBackMaxScaleDelta = 0.15f

/**
 * 预测性返回拖拽阶段的水平推移比例（相对屏幕宽度）。
 * 保持 0.065 < (1 - 0.85) / 2 = 0.075，确保缩小后的窗口始终完整落在屏幕内不裁边。
 */
private const val PredictiveBackHorizontalPushFraction = 0.065f

/**
 * 二级页面立体空间与共享元素容器：
 * - 正向进入与关闭：当绑定了 [origin] 时接入 [SharedTransitionScope.sharedBounds]，
 *   从入口卡片平滑展开至全屏，关闭时反向精准飞回原卡片；
 * - 预测性返回拖拽阶段（未松手，[predictiveProgress] 跟随手指 0f..1f）：
 *   不提前触发共享形变，仅执行「左右推 + 缩小 + 圆角 + 悬浮投影」，背后露出下层主页；
 * - 松手确认后：外层清空打开状态触发共享元素反向动画，同时 [predictiveProgress] 平滑衰减回 0f，
 *   实现「缩小偏移窗口 → 原入口卡片」起止零跳变的无缝衔接。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AnimatedVisibilityScope.SecondaryPageSurface(
    origin: SecondarySharedOrigin? = null,
    predictiveProgress: Float = 0f,
    predictiveSwipeEdge: Int = 0,
    predictiveTouchYOffsetPx: Float = 0f,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val sharedScope = LocalSharedTransitionScope.current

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
    val baseEnterCorner = origin?.cornerRadius ?: SecondaryPageEnterCorner
    val baseExitCorner = origin?.cornerRadius ?: SecondaryPageExitCorner
    val enterCornerPx = with(density) { baseEnterCorner.toPx() } * enterProgress
    val exitCornerPx = with(density) { baseExitCorner.toPx() } * exitProgress
    val predictiveCornerPx = with(density) { SecondaryPageExitCorner.toPx() } * predictiveProgress
    val cornerPx = maxOf(enterCornerPx, exitCornerPx, predictiveCornerPx)
    val cornerShape = if (cornerPx > 0.5f) RoundedCornerShape(cornerPx) else RectangleShape

    val predictiveScale = 1f - PredictiveBackMaxScaleDelta * predictiveProgress
    // 左边缘右滑（swipeEdge == 0）向右侧推移（+1）；右边缘左滑（swipeEdge == 1）向左侧推移（-1）
    val pushDirection = if (predictiveSwipeEdge == 1) -1f else 1f
    val elevationPx = with(density) { SecondaryPageExitElevation.toPx() } *
        maxOf(predictiveProgress, if (origin == null) exitProgress else 0f)
    val outlineAlpha = (maxOf(predictiveProgress, if (origin == null) exitProgress else 0f) * 0.45f)
        .coerceIn(0f, 0.45f)

    val sharedContainerModifier = if (origin != null && sharedScope != null) {
        with(sharedScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = origin.containerKey),
                animatedVisibilityScope = this@SecondaryPageSurface,
                enter = fadeIn(animationSpec = AppMotion.sharedFadeInSpec),
                exit = fadeOut(animationSpec = AppMotion.sharedFadeOutSpec),
                boundsTransform = AppMotion.sharedBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                clipInOverlayDuringTransition = OverlayClip(cornerShape),
                zIndexInOverlay = 0f
            )
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(sharedContainerModifier)
            .graphicsLayer {
                scaleX = predictiveScale
                scaleY = predictiveScale
                translationX = size.width * PredictiveBackHorizontalPushFraction * pushDirection * predictiveProgress
                translationY = predictiveTouchYOffsetPx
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
        CompositionLocalProvider(
            LocalSecondaryPageOrigin provides origin,
            LocalSecondaryAnimatedVisibilityScope provides this@SecondaryPageSurface
        ) {
            content()
        }
    }
}
