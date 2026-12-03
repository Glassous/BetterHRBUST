package com.glassous.betterhrbust.core.ui.theme

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.pow

/**
 * 全应用统一动效令牌：时长、弹簧与错峰延迟。
 *
 * 交互反馈（按压 / 选中 / 回弹）用 MD3E 风格的弹簧（轻微过冲后稳定），
 * 页面与内容入场用短时长缓动，避免同类动效在各页面快慢不一。
 */
object AppMotion {
    /** 整块内容 / 面板滑入时长（毫秒）。 */
    const val ScreenMillis = 360

    /** 次级页面空间景深浮现时长（毫秒）。 */
    const val SecondaryEnterMillis = 380

    /** 次级页面收折返回 / 可预测性返回时长（毫秒）。 */
    const val SecondaryExitMillis = 340

    /** 内容淡入淡出 / 颜色切换时长（毫秒）。 */
    const val SmoothMillis = 280

    /** MD3E 强调型减速曲线：快速起势、末端丝滑落位（用于次级页面浮现）。 */
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

    /** MD3E 强调型加速曲线：柔和离场。 */
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

    /** 标准丝滑缓动：适合可预测性返回与跟手收折。 */
    val StandardEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

    /** 按压、选中、回弹：带明显过冲的 Expressive 弹簧。 */
    val springSnappy = spring<Float>(dampingRatio = 0.62f, stiffness = 520f)

    /** 大面积容器的展开 / 收起：比 [springSnappy] 更柔和。 */
    val springGentle = spring<Float>(dampingRatio = 0.78f, stiffness = 320f)

    /**
     * 共享元素容器与标题边界形变：MD3E 表达型空间弹簧，快速响应且可随时打断。
     *
     * 显式放宽 `visibilityThreshold` 至 4px（约 1.3dp）：避免默认 0.5px 阈值在视觉已落位后
     * 仍拖尾 600ms+，导致卡片长时间滞留在 `SharedTransitionLayout` 叠加层（底栏上方）。
     */
    @OptIn(ExperimentalSharedTransitionApi::class)
    val sharedBoundsTransform = BoundsTransform { _, _ ->
        spring<Rect>(
            dampingRatio = 0.88f,
            stiffness = 420f,
            visibilityThreshold = Rect(4f, 4f, 4f, 4f)
        )
    }

    /** 共享元素交叉淡入规格。 */
    val sharedFadeInSpec = tween<Float>(durationMillis = 220, easing = EmphasizedDecelerate)

    /** 共享元素交叉淡出规格。 */
    val sharedFadeOutSpec = tween<Float>(durationMillis = 120, easing = EmphasizedAccelerate)

    /** 预测性返回拖拽阻尼曲线：前段跟手、后段渐增阻力（对齐 Android 15/16 系统手感）。 */
    fun predictiveBackDecelerate(rawProgress: Float): Float {
        val clamped = rawProgress.coerceIn(0f, 1f)
        return 1f - (1f - clamped).pow(1.8f)
    }

    /** 错峰入场延迟（毫秒），最多 200ms。 */
    fun stagger(index: Int): Int = (index * 40).coerceAtMost(200)
}

/**
 * 可点击 + 按下微缩的通用组合，替代单纯的 [clickable]。
 *
 * 按下 0.975 缩放、松手弹性回弹，并保留原有 ripple 指示；
 * 用在卡片、快捷入口、设置行等大面积可点区域，提供更跟手的触感。
 */
fun Modifier.pressClickable(
    pressedScale: Float = 0.975f,
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = AppMotion.springSnappy,
        label = "pressScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = LocalIndication.current,
            enabled = enabled,
            onClick = onClick
        )
}
