package com.glassous.betterhrbust.core.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.glassous.betterhrbust.core.ui.theme.AppMotion
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme

/**
 * 同窗口居中模态弹窗容器：
 * - 当存在 [LocalFloatingBottomSheetHost] 时，挂载到主窗口最顶层，使弹窗卡片可通过 `LocalRootBackdrop` 渲染玻璃效果；
 * - 无宿主（如预览或测试）时自动回退至标准 [Dialog]。
 */
@Composable
fun GlassDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    val hostState = LocalFloatingBottomSheetHost.current
    if (hostState != null) {
        val entry = remember {
            FloatingDialogEntry(
                onDismissRequest = onDismissRequest,
                properties = properties,
                content = content,
            )
        }
        SideEffect {
            entry.update(
                onDismissRequest = onDismissRequest,
                properties = properties,
                content = content,
            )
        }
        DisposableEffect(hostState, entry) {
            hostState.attachDialog(entry)
            onDispose {
                hostState.requestDetachDialog(entry)
            }
        }
    } else {
        Dialog(
            onDismissRequest = onDismissRequest,
            properties = properties,
            content = content,
        )
    }
}

@Composable
internal fun GlassDialogOverlay(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    onExitComplete: () -> Unit,
    properties: DialogProperties,
    content: @Composable () -> Unit,
) {
    val enterProgress = remember { Animatable(0f) }
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

    LaunchedEffect(visible) {
        if (visible) {
            enterProgress.animateTo(1f, spatialSpec)
        } else {
            enterProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 160, easing = AppMotion.EmphasizedAccelerate)
            )
            onExitComplete()
        }
    }

    BackHandler(enabled = visible && properties.dismissOnBackPress) {
        onDismissRequest()
    }

    val scrimAlpha = (0.34f * enterProgress.value).coerceIn(0f, 0.34f)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = scrimAlpha))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = visible && properties.dismissOnClickOutside,
                onClick = onDismissRequest,
            )
            .safeDrawingPadding()
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val p = enterProgress.value.coerceIn(0f, 1f)
                    val s = 0.94f + 0.06f * p
                    scaleX = s
                    scaleY = s
                    alpha = p
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

/**
 * 为自定义弹窗内容提供柔和玻璃卡片容器（节能模式下自动退回完全不透明材质）。
 */
@Composable
fun GlassDialogSurface(
    shape: Shape = RoundedCornerShape(28.dp),
    color: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val rootBackdrop = LocalRootBackdrop.current
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    val isDark = LocalDarkTheme.current
    val translucentColor = if (color == Color.Transparent) {
        Color.Transparent
    } else {
        color.copy(alpha = if (isDark) 0.72f else 0.76f)
    }

    Box(modifier = modifier, propagateMinConstraints = true) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .glassSurface(
                    backdrop = rootBackdrop,
                    shape = { shape },
                    tintColor = translucentColor,
                    blurRadius = 26.dp,
                    refractionHeight = 16.dp,
                    refractionAmount = 22.dp,
                    liquidGlassEnabled = liquidGlassEnabled,
                    depthEffect = true,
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

/**
 * 接入玻璃材质的确认/提示弹窗，签名与 Material3 `AlertDialog` 保持一致。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlassAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = DialogProperties(),
) {
    GlassDialog(
        onDismissRequest = onDismissRequest,
        properties = properties,
    ) {
        GlassDialogSurface(
            shape = shape,
            color = containerColor,
            contentColor = textContentColor,
            modifier = modifier
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .widthIn(min = 280.dp, max = 560.dp)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(DialogPadding),
            ) {
                if (icon != null) {
                    CompositionLocalProvider(LocalContentColor provides iconContentColor) {
                        Box(
                            modifier = Modifier
                                .padding(IconPadding)
                                .align(Alignment.CenterHorizontally)
                        ) {
                            icon()
                        }
                    }
                }
                if (title != null) {
                    CompositionLocalProvider(LocalContentColor provides titleContentColor) {
                        ProvideTextStyle(MaterialTheme.typography.headlineSmall) {
                            Box(
                                modifier = Modifier
                                    .padding(TitlePadding)
                                    .align(if (icon == null) Alignment.Start else Alignment.CenterHorizontally)
                            ) {
                                title()
                            }
                        }
                    }
                }
                if (text != null) {
                    CompositionLocalProvider(LocalContentColor provides textContentColor) {
                        ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                            Box(
                                modifier = Modifier
                                    .weight(weight = 1f, fill = false)
                                    .fillMaxWidth()
                                    .padding(TextPadding)
                                    .verticalScroll(rememberScrollState())
                                    .align(Alignment.Start)
                            ) {
                                text()
                            }
                        }
                    }
                }
                Box(modifier = Modifier.align(Alignment.End)) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) {
                        ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                dismissButton?.invoke()
                                confirmButton()
                            }
                        }
                    }
                }
            }
        }
    }
}

private val DialogPadding = PaddingValues(all = 24.dp)
private val IconPadding = PaddingValues(bottom = 16.dp)
private val TitlePadding = PaddingValues(bottom = 16.dp)
private val TextPadding = PaddingValues(bottom = 24.dp)
