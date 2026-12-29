package com.glassous.betterhrbust.core.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.blockPointerInput
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.glescompose.motion.GlesMotion
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.FloatingSheetConcentricMetrics
import com.glassous.glescompose.sheet.LocalFloatingSheetMetrics
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import kotlin.math.roundToInt
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// The pager keeps neighbouring tabs composed. Only the visible tab can own a sheet or Back.
internal val LocalDetailOwner = compositionLocalOf { true }

@Composable
internal inline fun <reified T : Any> rememberDetailSelection(): MutableState<T?> =
    rememberSaveable(stateSaver = Saver<T?, String>(
        save = { it?.let { item -> Json.encodeToString(item) } },
        restore = { Json.decodeFromString<T>(it) }
    )) { mutableStateOf(null) }

// Width is measured inside the dock and any parent pane, not against the physical display.
internal fun detailWidth(available: Dp, minMain: Dp, fontScale: Float): Dp {
    val minimum = 360.dp * fontScale.coerceIn(1f, 1.35f)
    if (available < minMain + minimum) return 0.dp
    return (available * 0.40f).coerceIn(minimum, 520.dp).coerceAtMost(available - minMain)
}

// 列表按整体入场，滚动时不重复播放每张卡片的动画。
@Composable
internal fun Modifier.tabletEntrance(): Modifier {
    if (LocalConfiguration.current.screenWidthDp < 600) return this
    val progress = remember { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    LaunchedEffect(Unit) { progress.animateTo(1f, spec) }
    return graphicsLayer {
        alpha = progress.value
        translationY = 12.dp.toPx() * (1f - progress.value)
    }
}

// 主区让位和固定宽度的右栏共用进度。只在布局、放置阶段读值，避免逐帧重组整个页面。
@Composable
internal fun <T> Transition<T>.paneProgress(isPane: (T) -> Boolean): State<Float> =
    animateFloat(
        transitionSpec = {
            if (isPane(targetState)) tween(GlesMotion.SecondaryEnterMillis, easing = FastOutSlowInEasing)
            else tween(GlesMotion.SecondaryExitMillis, easing = FastOutSlowInEasing)
        },
        label = "paneProgress"
    ) { if (isPane(it)) 1f else 0f }

internal fun Modifier.reservePane(width: Dp, progress: State<Float>): Modifier =
    layout { measurable, constraints ->
        val reserved = (width.roundToPx() * progress.value).roundToInt().coerceIn(0, constraints.maxWidth)
        val available = constraints.maxWidth - reserved
        val child = measurable.measure(constraints.copy(minWidth = available, maxWidth = available))
        layout(constraints.maxWidth, child.height) { child.placeRelative(0, 0) }
    }

// 瀑布流从双列变为单列时，重算每张卡片的高度很昂贵。滑动过程只裁切可见区域，
// 在右栏完全展开时切到窄布局。收起时先恢复宽布局，卡片由 animateItem 负责移动。
@Composable
internal fun Modifier.revealPane(width: Dp, progress: State<Float>): Modifier {
    if (width <= 0.dp) return this
    val settled = remember(progress) { derivedStateOf { if (progress.value >= 1f) 1f else 0f } }
    return drawWithContent {
        val edge = width.toPx() * progress.value
        val start = if (layoutDirection == LayoutDirection.Rtl) edge else 0f
        clipRect(left = start, right = start + size.width - edge) { this@drawWithContent.drawContent() }
    }.reservePane(width, settled)
}

internal fun Modifier.paneOffset(width: Dp, progress: State<Float>): Modifier =
    offset { IntOffset(width.roundToPx() - (width.roundToPx() * progress.value).roundToInt(), 0) }

// 切换条目时保留栏宽。关闭时让旧内容一直留到主区完全展开。
internal fun paneTransform(replacing: Boolean): ContentTransform =
    if (replacing) {
        (fadeIn(tween(200)) + slideInVertically(tween(GlesMotion.SmoothMillis, easing = GlesMotion.StandardEasing)) { it / 24 })
            .togetherWith(fadeOut(tween(150)) + slideOutVertically(tween(200)) { -it / 32 })
    } else {
        fadeIn(tween(GlesMotion.SmoothMillis)).togetherWith(fadeOut(tween(GlesMotion.SecondaryExitMillis)))
    }

@Composable
internal fun <T : Any> AdaptiveDetailLayout(
    selection: T?,
    modifier: Modifier = Modifier,
    minMain: Dp = 440.dp,
    detail: @Composable (T, Boolean) -> Unit,
    main: @Composable () -> Unit
) {
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val width = detailWidth(maxWidth, minMain, LocalDensity.current.fontScale)
        val active = selection.takeIf { LocalDetailOwner.current }
        val target = active.takeIf { width > 0.dp }
        val pane = updateTransition(target, label = "detailPane")
        val progress = pane.paneProgress { it != null }

        Box(Modifier.fillMaxSize().reservePane(width, progress).clipToBounds()) { main() }
        if (width > 0.dp) {
            pane.AnimatedContent(
                modifier = Modifier.align(Alignment.CenterEnd).width(width).fillMaxHeight()
                    .paneOffset(width, progress),
                transitionSpec = {
                    paneTransform(initialState != null && targetState != null).using(null)
                }
            ) { item ->
                if (item != null) {
                    val current = item == target
                    CompositionLocalProvider(LocalDetailOwner provides current) {
                        Box(if (current) Modifier else Modifier.blockPointerInput().clearAndSetSemantics { }) {
                            detail(item, true)
                        }
                    }
                }
            }
        } else if (active != null) {
            detail(active, false)
        }
    }
}

/** Reuse the same GLES concentric shapes and actions in a pane and in a floating sheet. */
@Composable
internal fun DetailSurface(
    inPane: Boolean,
    title: String,
    onDismiss: () -> Unit,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    topInset: Dp = LocalTopContentInset.current + 16.dp,
    content: @Composable (FloatingSheetConcentricMetrics, Dp) -> Unit
) {
    if (!inPane) {
        FloatingBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberFloatingBottomSheetState(skipPartiallyExpanded = true),
            containerColor = color
        ) { content(sheetMetrics, handleTopInset) }
        return
    }
    BackHandler(enabled = LocalDetailOwner.current, onBack = onDismiss)
    Surface(
        modifier = Modifier.fillMaxSize().padding(
            top = topInset, end = 16.dp, bottom = LocalBottomContentInset.current + 16.dp
        ),
        shape = MaterialTheme.shapes.extraLarge,
        color = color
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭$title")
                }
            }
            content(LocalFloatingSheetMetrics.current, 0.dp)
        }
    }
}
