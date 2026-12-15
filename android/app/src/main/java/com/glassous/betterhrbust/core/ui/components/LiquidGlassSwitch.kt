package com.glassous.betterhrbust.core.ui.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.glassous.betterhrbust.core.ui.theme.LocalMonetEnabled
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private object LiquidGlassSwitchDefaults {
    val TrackWidth = 54.dp
    val TrackHeight = 30.dp
    val TrackPadding = 2.dp
    val ThumbHeight = 26.dp
    val ThumbWidthRest = 27.dp
    val ThumbWidthPressed = 34.dp
    val DarkCheckedIndigo = Color(0xFF6366F1)
}

/**
 * iPhone 风格液态玻璃开关：
 * - 比例、圆角、阴影与按压/拖拽形变贴合 iPhone UISwitch / iOS Liquid Glass 手感；
 * - 激活态配色使用 BetterHRBUST 品牌靛蓝（浅色 `primary` / 深色 `#6366F1`），不使用 iOS 默认绿色；
 * - 开启液态玻璃（API 31+ 且未开启节能模式）时，滑块通过 `layerBackdrop` + `drawBackdrop`
 *   对轨道进行实时折射、模糊与高光渲染；按压或拖动时滑块横向舒展并呈现通透玻璃透镜质感；
 * - 关闭液态玻璃（节能模式）或低版本系统自动降级为同比例实心材质开关。
 */
@Composable
fun LiquidGlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val isDark = LocalDarkTheme.current
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val canUseLens = liquidGlassEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()

    val currentChecked by rememberUpdatedState(checked)
    val currentOnCheckedChange by rememberUpdatedState(onCheckedChange)

    var isPressed by remember { mutableStateOf(false) }
    val fraction = remember { Animatable(if (checked) 1f else 0f) }

    LaunchedEffect(checked) {
        val target = if (checked) 1f else 0f
        if (abs(fraction.value - target) > 0.001f) {
            fraction.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
            )
        }
    }

    val pressProgress by animateFloatAsState(
        targetValue = if (isPressed && enabled) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 550f),
        label = "switchPress",
    )

    val checkedTrackColor = if (isDark && LocalMonetEnabled.current) {
        MaterialTheme.colorScheme.inversePrimary
    } else if (isDark) {
        LiquidGlassSwitchDefaults.DarkCheckedIndigo
    } else {
        MaterialTheme.colorScheme.primary
    }
    val uncheckedTrackColor = when {
        liquidGlassEnabled && isDark -> Color(0xFF787880).copy(alpha = 0.34f)
        liquidGlassEnabled -> Color(0xFF787880).copy(alpha = 0.20f)
        isDark -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val trackColor by animateColorAsState(
        targetValue = lerp(uncheckedTrackColor, checkedTrackColor, fraction.value.coerceIn(0f, 1f)),
        animationSpec = spring(dampingRatio = 1f, stiffness = 520f),
        label = "switchTrackColor",
    )

    val trackBorderColor by animateColorAsState(
        targetValue = if (fraction.value >= 0.5f) {
            Color.White.copy(alpha = if (isDark) 0.22f else 0.18f)
        } else {
            if (isDark) Color.White.copy(alpha = 0.11f) else Color.Black.copy(alpha = 0.06f)
        },
        animationSpec = spring(dampingRatio = 1f, stiffness = 520f),
        label = "switchTrackBorder",
    )

    val thumbWidth = lerp(
        LiquidGlassSwitchDefaults.ThumbWidthRest,
        LiquidGlassSwitchDefaults.ThumbWidthPressed,
        pressProgress,
    )
    val thumbElevation by animateDpAsState(
        targetValue = if (isPressed && enabled) 6.dp else 3.dp,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
        label = "switchThumbElevation",
    )

    val trackBackdrop = if (liquidGlassEnabled) rememberLayerBackdrop() else null

    val innerWidthPx = with(density) {
        (LiquidGlassSwitchDefaults.TrackWidth - LiquidGlassSwitchDefaults.TrackPadding * 2).toPx()
    }
    val restTravelPx = with(density) {
        (LiquidGlassSwitchDefaults.TrackWidth -
            LiquidGlassSwitchDefaults.TrackPadding * 2 -
            LiquidGlassSwitchDefaults.ThumbWidthRest).toPx()
    }.coerceAtLeast(1f)
    val currentThumbWidthPx = with(density) { thumbWidth.toPx() }
    val thumbOffsetX = ((innerWidthPx - currentThumbWidthPx) * fraction.value.coerceIn(0f, 1f)).roundToInt()

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(
                minWidth = LiquidGlassSwitchDefaults.TrackWidth,
                minHeight = LiquidGlassSwitchDefaults.TrackHeight,
            )
            .alpha(if (enabled) 1f else 0.45f)
            .semantics(mergeDescendants = true) {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    isPressed = true
                    val startX = down.position.x
                    val startFraction = fraction.value
                    var isDragging = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                        if (change == null) {
                            isPressed = false
                            break
                        }
                        if (!change.pressed) {
                            isPressed = false
                            change.consume()
                            val targetChecked = if (isDragging) {
                                fraction.value >= 0.5f
                            } else {
                                !currentChecked
                            }
                            if (targetChecked != currentChecked) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnCheckedChange(targetChecked)
                            }
                            val targetFraction = if (targetChecked) 1f else 0f
                            scope.launch {
                                fraction.animateTo(
                                    targetValue = targetFraction,
                                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                                )
                            }
                            break
                        }
                        val dx = change.position.x - startX
                        if (!isDragging && abs(dx) > viewConfig.touchSlop) {
                            isDragging = true
                        }
                        if (isDragging) {
                            change.consume()
                            val next = (startFraction + dx / restTravelPx).coerceIn(0f, 1f)
                            scope.launch {
                                fraction.snapTo(next)
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(
                    width = LiquidGlassSwitchDefaults.TrackWidth,
                    height = LiquidGlassSwitchDefaults.TrackHeight,
                )
        ) {
            // ① 轨道层：独立兄弟节点，向 trackBackdrop 导出渲染结果供滑块采样
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .let { base ->
                        if (trackBackdrop != null) base.layerBackdrop(trackBackdrop) else base
                    }
                    .clip(CircleShape)
                    .background(trackColor)
                    .border(width = 0.75.dp, color = trackBorderColor, shape = CircleShape),
            )

            // ② 滑块层：液态玻璃透镜（按压/拖动时舒展并通透折射轨道）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(LiquidGlassSwitchDefaults.TrackPadding),
                contentAlignment = Alignment.CenterStart,
            ) {
                val thumbTintAlpha = 0.94f - 0.56f * pressProgress
                val thumbHighlightBrush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.95f - 0.10f * pressProgress),
                        Color.White.copy(alpha = 0.28f),
                        Color.White.copy(alpha = 0.48f + 0.18f * pressProgress),
                    ),
                )

                val thumbModifier = Modifier
                    .offset { IntOffset(x = thumbOffsetX, y = 0) }
                    .size(
                        width = thumbWidth,
                        height = LiquidGlassSwitchDefaults.ThumbHeight,
                    )
                    .shadow(
                        elevation = thumbElevation,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = if (isDark) 0.30f else 0.14f),
                        spotColor = Color.Black.copy(alpha = if (isDark) 0.36f else 0.20f),
                    )
                    .let { base ->
                        if (trackBackdrop != null) {
                            base.drawBackdrop(
                                backdrop = trackBackdrop,
                                shape = { CircleShape },
                                effects = {
                                    if (canUseLens) {
                                        vibrancy()
                                    }
                                    blur(4.dp.toPx())
                                    if (canUseLens) {
                                        lens(
                                            refractionHeight = 7.dp.toPx(),
                                            refractionAmount = 14.dp.toPx(),
                                            depthEffect = true,
                                            chromaticAberration = false,
                                        )
                                    }
                                },
                                highlight = null,
                                shadow = null,
                                onDrawSurface = {
                                    drawRect(Color.White.copy(alpha = thumbTintAlpha))
                                },
                            )
                        } else {
                            base
                                .clip(CircleShape)
                                .background(Color.White)
                        }
                    }
                    .border(
                        width = 0.75.dp,
                        brush = thumbHighlightBrush,
                        shape = CircleShape,
                    )

                Box(modifier = thumbModifier)
            }
        }
    }
}
