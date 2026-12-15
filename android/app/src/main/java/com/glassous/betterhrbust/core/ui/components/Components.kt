package com.glassous.betterhrbust.core.ui.components

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import com.glassous.betterhrbust.core.ui.LocalTopContentInset
import com.glassous.betterhrbust.core.ui.theme.AppMotion
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

/**
 * 页面大标题。
 *
 * 作为滚动内容的一部分渲染（而非固定的 TopAppBar），
 * 使页面内容可以穿透状态栏区域滚动；
 * 顶部安全距离由列表的 contentPadding 统一提供。
 *
 * @param onBack 传入时在标题左侧显示返回按钮（二级页面用），点击回调用于关闭该页面
 * @param emphasized 顶层主页面（概览 / 考试 / 设置）使用 `displaySmall` 大字级，
 *   二级页面使用 `headlineMedium`，形成 MD3E 的编辑式层级
 */
@Composable
fun PageHeaderTitle(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    emphasized: Boolean = false
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            FilledTonalIconButton(
                onClick = onBack,
                modifier = Modifier.size(44.dp),
                shape = AppShapes.Pill
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
        }
        Text(
            text = title,
            style = if (emphasized) {
                MaterialTheme.typography.displaySmall.copy(letterSpacing = (-0.6).sp)
            } else {
                MaterialTheme.typography.headlineMedium.copy(letterSpacing = (-0.2).sp)
            },
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** 固定顶栏内容区高度（不含状态栏安全区）。 */
val PageTopBarHeight = 56.dp

/**
 * 固定顶栏 / 悬浮页头的边缘过渡笔刷：
 * 顶部保持接近不透明（0.88），向下平滑衰减到完全透明，
 * 让上滑的内容自然羽化融入页头，避免出现硬切边。
 */
fun topBarFadeBrush(backgroundColor: Color): Brush = Brush.verticalGradient(
    0.00f to backgroundColor.copy(alpha = 0.88f),
    0.55f to backgroundColor.copy(alpha = 0.72f),
    0.84f to backgroundColor.copy(alpha = 0.36f),
    1.00f to backgroundColor.copy(alpha = 0f)
)

/**
 * 固定顶栏占用的上边距：给滚动列表的 `contentPadding.top` 用。
 *
 * @param extra 顶栏与首条内容之间的额外留白
 */
@Composable
fun pageTopBarTopPadding(extra: Dp = 8.dp): Dp =
    LocalTopContentInset.current + PageTopBarHeight + extra

/**
 * 二级页面固定顶栏：返回按钮 + 大号编辑式标题固定在状态栏下方，不随内容滚动。
 *
 * 保持 [PageTopBarHeight] 高度不变，底色在状态栏区与顶栏上方保持 100% 不透明，
 * 在顶栏内部最底部约 19dp 区间向内平滑渐变至透明，让向上滚动的卡片自然羽化融入顶栏，
 * 既不加高顶栏也避免硬切边。
 *
 * 使用方式：把列表 `contentPadding.top` 设为 [pageTopBarTopPadding]，
 * 顶栏与本页内容同处一个 `Box`（顶栏后放置即可覆盖在内容之上）。
 */
/**
 * 次级页面顶栏图标按钮：支持半透明高斯模糊与液态玻璃效果，采样 [LocalPageContentBackdrop]。
 */
@Composable
fun GlassTopBarIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    content: @Composable () -> Unit,
) {
    val backdrop = LocalPageContentBackdrop.current
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    val isDark = LocalDarkTheme.current
    val tintColor = defaultTonalCardColor().copy(alpha = if (isDark) 0.48f else 0.54f)

    IconButton(
        onClick = onClick,
        modifier = modifier
            .size(size)
            .glassSurface(
                backdrop = backdrop,
                shape = { AppShapes.Pill },
                tintColor = tintColor,
                blurRadius = 6.dp,
                refractionHeight = 12.dp,
                refractionAmount = 28.dp,
                liquidGlassEnabled = liquidGlassEnabled,
                depthEffect = true,
                chromaticAberration = true,
            ),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        content = content,
    )
}

/**
 * 为包含 [FixedPageTopBar] 的次级页面提供内容层 Backdrop 录制与注入。
 */
@Composable
fun PageBackdropBox(
    modifier: Modifier = Modifier,
    topBar: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val contentBackdrop = rememberLayerBackdrop()
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(contentBackdrop),
            content = content,
        )
        CompositionLocalProvider(LocalPageContentBackdrop provides contentBackdrop) {
            topBar()
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun FixedPageTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val backgroundColor = MaterialTheme.colorScheme.background
    val barFadeBrush = remember(backgroundColor) { topBarFadeBrush(backgroundColor) }
    val sharedScope = LocalSharedTransitionScope.current
    val animatedVisibilityScope = LocalSecondaryAnimatedVisibilityScope.current
    val pageOrigin = LocalSecondaryPageOrigin.current
    val titleKey = pageOrigin?.titleKey
    val suppressedOriginState = LocalSuppressedReturnOriginState.current
    val suppressShared by remember(pageOrigin, suppressedOriginState) {
        derivedStateOf { pageOrigin != null && suppressedOriginState.value == pageOrigin }
    }
    val titleZIndex = (LocalSecondaryHostDepth.current - 1).coerceAtLeast(0) * SecondaryOverlayZStep + 1f

    val sharedTitleModifier = if (sharedScope != null && animatedVisibilityScope != null && titleKey != null && !suppressShared) {
        with(sharedScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = titleKey),
                animatedVisibilityScope = animatedVisibilityScope,
                enter = fadeIn(animationSpec = AppMotion.sharedFadeInSpec),
                exit = fadeOut(animationSpec = AppMotion.sharedFadeOutSpec),
                boundsTransform = AppMotion.sharedBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart
                ),
                zIndexInOverlay = titleZIndex
            )
        }
    } else {
        Modifier
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // 状态栏区域与顶栏上半部分平滑衔接
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(LocalTopContentInset.current)
                .background(backgroundColor.copy(alpha = 0.88f))
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(PageTopBarHeight)
                .background(barFadeBrush)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                GlassTopBarIconButton(
                    onClick = onBack,
                    size = 44.dp
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
            }
            Box(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 26.sp,
                        letterSpacing = (-0.5).sp
                    ),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = sharedTitleModifier
                )
            }
            actions()
        }
    }
}

@Composable
fun LoadingView(
    message: String = "正在加载数据...",
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // MD3E 多边形形变加载指示器
            LoadingIndicator(modifier = Modifier.size(48.dp))
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ErrorView(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = AppShapes.Hero,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = AppShapes.Pill,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = "错误",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "发生错误",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(20.dp))
                Button(
                    onClick = onRetry,
                    shape = AppShapes.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Icon(imageVector = Icons.Outlined.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("点击重试")
                }
            }
        }
    }
}

@Composable
fun EmptyView(
    title: String = "暂无数据",
    description: String = "暂时没有可展示的内容",
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = AppShapes.Pill,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(88.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Inbox,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** 指标项：用于 [ResponsiveStatGrid] */
data class StatEntry(
    val label: String,
    val value: String,
    val valueColor: Color = Color.Unspecified
)

/**
 * 自适应指标网格：
 * - 手机（窗口宽度 < [tabletWidthDp]）：每行 [compactColumns] 列（默认 2 列，即 2×N）
 * - 平板 / 横屏（窗口宽度 ≥ [tabletWidthDp]）：单行等分展示全部指标（1×N）
 *
 * 以「窗口宽度」而非容器宽度判定，避免成绩页在平板双栏布局下因列表栏变窄而误判为手机。
 */
@Composable
fun ResponsiveStatGrid(
    entries: List<StatEntry>,
    modifier: Modifier = Modifier,
    compactColumns: Int = 2,
    tabletWidthDp: Int = 600
) {
    if (entries.isEmpty()) return

    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val columns = if (screenWidthDp >= tabletWidthDp) entries.size else compactColumns.coerceAtLeast(1)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        entries.chunked(columns).forEach { rowEntries ->
            Row(modifier = Modifier.fillMaxWidth()) {
                rowEntries.forEach { entry ->
                    StatEntryCell(entry = entry, modifier = Modifier.weight(1f))
                }
                // 末行不足时补占位，保证与上一行对齐
                repeat(columns - rowEntries.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun StatEntryCell(
    entry: StatEntry,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = entry.value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (entry.valueColor == Color.Unspecified) {
                MaterialTheme.colorScheme.onSurface
            } else {
                entry.valueColor
            },
            maxLines = 1
        )
        Text(
            text = entry.label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

/**
 * MD3E 单选分段控件：胶囊轨道 + 内嵌胶囊滑块。
 *
 * 默认使用实心材质（`surfaceContainerHighest` 轨道 + `primary` 实心选中块），
 * 传 [liquidGlass] = true 时改为液态玻璃轨道 + 玻璃透镜滑块：
 * 直接采样 [LocalPageContentBackdrop]（即其下方可滚动内容），
 * 模糊与折射参数与底部导航坞保持一致。
 */
@Composable
fun <T> SegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    liquidGlass: Boolean = false,
    itemDecoration: (@Composable (T) -> Modifier)? = null
) {
    val contentBackdrop = if (liquidGlass) LocalPageContentBackdrop.current else null
    if (options.isNotEmpty() && contentBackdrop != null && liquidGlassSurfaceAvailable(contentBackdrop)) {
        GlassSegmentedControl(
            options = options,
            selected = selected,
            onSelect = onSelect,
            modifier = modifier,
            backdrop = contentBackdrop,
            itemDecoration = itemDecoration
        )
    } else {
        SolidSegmentedControl(
            options = options,
            selected = selected,
            onSelect = onSelect,
            modifier = modifier,
            itemDecoration = itemDecoration
        )
    }
}

/** 实心分段控件：材质色轨道 + 主色实心选中块（默认外观，其余页面沿用）。 */
@Composable
private fun <T> SolidSegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier,
    itemDecoration: (@Composable (T) -> Modifier)?
) {
    Surface(
        modifier = modifier,
        shape = AppShapes.Pill,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                val container by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color.Transparent
                    },
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "segmentedContainer"
                )
                val content by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "segmentedContent"
                )
                Box(
                    modifier = Modifier
                        // 等分轨道宽度：避免选项在轨道内被挤到左侧、右侧留白
                        .weight(1f)
                        .then(itemDecoration?.invoke(value) ?: Modifier)
                        .clip(AppShapes.Pill)
                        .background(container)
                        .clickable { if (!isSelected) onSelect(value) }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = content,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private object SegmentedLensDefaults {
    const val JellySpeed = 8f
    const val JellyStretch = 0.25f
    const val OverDrag = 0.35f
    const val PullLimitRatio = 7f / 32f
    const val PullStretch = 0.5f
    val TrackSpring = DockSpringSpec(stiffness = 12_000f, dampingRatio = 1f)
    val SettleSpring = DockSpringSpec(stiffness = 380f, dampingRatio = 0.66f)
}

private fun segmentedRubberBand(overshoot: Float, limit: Float): Float {
    val pull = 1f - 1f / (abs(overshoot) * 0.55f / limit + 1f)
    return limit * pull * if (overshoot < 0f) -1f else 1f
}

/**
 * 液态玻璃分段控件：半透明玻璃轨道 + 可按住拖动/点击的玻璃透镜选中块。
 *
 * - 轨道与透镜各自独立采样 [backdrop]，均不嵌套玻璃，避免二次模糊发灰；
 * - 物理手感与底部导航坞一致（弹簧追踪/回弹、快速滑动速度预测、果冻拉伸、越界橡皮筋、触感反馈与文字逐像素染色），
 *   按压/拖动时不放大。
 */
@Composable
private fun <T> GlassSegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier,
    backdrop: Backdrop,
    itemDecoration: (@Composable (T) -> Modifier)?
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val inset = 4.dp
    val insetPx = with(density) { inset.toPx() }
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    // 与底部导航坞护栏色保持一致：深色 #222836 @0.48 / 浅色 White @0.52
    val trackTintColor = (if (isDarkSurface) Color(0xFF222836) else Color.White)
        .copy(alpha = if (isDarkSurface) 0.48f else 0.52f)
    // 选中透镜与导航坞选中块同源：primaryContainer 半透明
    val lensTintColor = MaterialTheme.colorScheme.primaryContainer
        .copy(alpha = if (isDarkSurface) 0.34f else 0.38f)

    val selectedIndex = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val lens = rememberResettableSpring(selectedIndex.toFloat())
    val stretch = rememberResettableSpring(0f)
    var pressedIndex = remember { mutableListOf<Int?>(null) }

    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentOptions by rememberUpdatedState(options)
    val currentOnSelect by rememberUpdatedState(onSelect)

    LaunchedEffect(selectedIndex) {
        if (pressedIndex[0] == null && lens.target != selectedIndex.toFloat()) {
            lens.springTo(selectedIndex.toFloat(), SegmentedLensDefaults.SettleSpring)
        }
    }

    val unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer

    Box(
        modifier = modifier
            .graphicsLayer {
                if (size.width <= 0f || size.height <= 0f) return@graphicsLayer
                val pull = stretch.value
                scaleX = 1f + abs(pull) / size.width * SegmentedLensDefaults.PullStretch
                translationX = pull
            }
            .pointerInput(options.size) {
                val count = options.size
                val lastIndex = count - 1

                fun indexAt(position: Float): Int = position.roundToInt().coerceIn(0, lastIndex)

                fun positionAt(x: Float, width: Float): Float {
                    val extent = ((width - insetPx * 2f) / count).coerceAtLeast(1f)
                    val raw = (x - insetPx) / extent - 0.5f
                    return when {
                        raw < 0f -> segmentedRubberBand(raw, SegmentedLensDefaults.OverDrag)
                        raw > lastIndex ->
                            lastIndex + segmentedRubberBand(raw - lastIndex, SegmentedLensDefaults.OverDrag)
                        else -> raw
                    }
                }

                fun settleReleasedLens(commit: Boolean) {
                    val index = pressedIndex[0] ?: return
                    pressedIndex[0] = null
                    stretch.springTo(0f, SegmentedLensDefaults.SettleSpring)
                    if (!commit) {
                        lens.springTo(currentSelectedIndex.toFloat(), SegmentedLensDefaults.SettleSpring)
                        return
                    }
                    lens.springTo(index.toFloat(), SegmentedLensDefaults.SettleSpring)
                    if (index != currentSelectedIndex) {
                        currentOnSelect(currentOptions[index].first)
                    }
                }

                awaitPointerEventScope {
                    while (true) {
                        val down: PointerInputChange = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val barWidth = size.width.toFloat()
                        val downX = down.position.x
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        var wasDragging = false

                        val pressIndex = indexAt(positionAt(downX, barWidth))
                        pressedIndex[0] = pressIndex
                        lens.springTo(pressIndex.toFloat(), SegmentedLensDefaults.SettleSpring)

                        var released = false
                        while (!released) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null) {
                                settleReleasedLens(commit = false)
                                break
                            }
                            if (change.changedToUpIgnoreConsumed()) {
                                tracker.addPosition(change.uptimeMillis, change.position)
                                if (wasDragging) {
                                    val anchor = pressedIndex[0] ?: pressIndex
                                    val extent = ((barWidth - insetPx * 2f) / count).coerceAtLeast(1f)
                                    val velocityX = tracker.calculateVelocity().x
                                    val lead = velocityX / extent * 0.1f
                                    val projected = (lens.target + lead)
                                        .roundToInt()
                                        .coerceIn(anchor - 1, anchor + 1)
                                        .coerceIn(0, lastIndex)
                                    if (projected != pressedIndex[0]) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        pressedIndex[0] = projected
                                    }
                                } else {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                settleReleasedLens(commit = true)
                                change.consume()
                                released = true
                                break
                            }
                            if (!change.pressed) {
                                settleReleasedLens(commit = false)
                                released = true
                                break
                            }
                            val positionX = change.position.x
                            val deltaX = positionX - downX
                            tracker.addPosition(change.uptimeMillis, change.position)
                            if (!wasDragging && abs(deltaX) > viewConfiguration.touchSlop) {
                                wasDragging = true
                            }
                            if (wasDragging) {
                                val overshoot = positionX - positionX.coerceIn(0f, barWidth)
                                stretch.springTo(
                                    segmentedRubberBand(
                                        overshoot,
                                        minOf(size.width, size.height) * SegmentedLensDefaults.PullLimitRatio,
                                    ),
                                    SegmentedLensDefaults.TrackSpring,
                                )
                                val position = positionAt(positionX, barWidth)
                                lens.springTo(position, SegmentedLensDefaults.TrackSpring)
                                val index = indexAt(position)
                                if (index != pressedIndex[0]) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    pressedIndex[0] = index
                                }
                            }
                            change.consume()
                        }
                    }
                }
            }
    ) {
        // ① 玻璃轨道
        Box(
            modifier = Modifier
                .matchParentSize()
                .glassSurface(
                    backdrop = backdrop,
                    shape = { AppShapes.Pill },
                    tintColor = trackTintColor,
                    blurRadius = 6.dp,
                    refractionHeight = 12.dp,
                    refractionAmount = 28.dp,
                    depthEffect = true,
                    chromaticAberration = true
                )
        )
        // ② 玻璃透镜（独立层级，跟随弹簧位置与速度果冻形变，不放大）
        Box(modifier = Modifier.matchParentSize().padding(inset)) {
            Box(
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val slotWidthPx = constraints.maxWidth.toFloat() / options.size.coerceAtLeast(1)
                        val heightPx = constraints.maxHeight.toFloat()
                        val jelly = (abs(lens.velocity) / SegmentedLensDefaults.JellySpeed)
                            .coerceAtMost(1f) * SegmentedLensDefaults.JellyStretch
                        val width = slotWidthPx * (1f + jelly)
                        val height = heightPx * (1f - jelly / 2f)
                        val left = (lens.value + 0.5f) * slotWidthPx - width / 2f
                        val top = (heightPx - height) / 2f
                        val placeable = measurable.measure(
                            Constraints.fixed(
                                width = width.roundToInt().coerceAtLeast(0),
                                height = height.roundToInt().coerceAtLeast(0),
                            )
                        )
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.placeRelative(left.roundToInt(), top.roundToInt())
                        }
                    }
                    .glassSurface(
                        backdrop = backdrop,
                        shape = { AppShapes.Pill },
                        tintColor = lensTintColor,
                        blurRadius = 6.dp,
                        refractionHeight = 12.dp,
                        refractionAmount = 28.dp,
                        depthEffect = true,
                        chromaticAberration = true
                    )
            )
        }
        // ③ 文字层：透镜外渲染未选中色，透镜内逐像素裁剪染色为主容器色
        Row(
            modifier = Modifier.padding(inset),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, (value, label) ->
                val isSelected = value == selected
                val tintPaint = remember { Paint() }
                val tintFilter = remember(selectedTextColor) {
                    ColorFilter.tint(selectedTextColor, BlendMode.SrcIn)
                }
                val lensPath = remember { Path() }
                val outsidePath = remember { Path() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .then(itemDecoration?.invoke(value) ?: Modifier)
                        .semantics {
                            role = Role.Tab
                            semanticsSelected = isSelected
                        }
                        .drawWithContent {
                            val width = size.width
                            val height = size.height
                            if (width <= 0f || height <= 0f) {
                                drawContent()
                                return@drawWithContent
                            }
                            val position = lens.value - index
                            val jelly = (abs(lens.velocity) / SegmentedLensDefaults.JellySpeed)
                                .coerceAtMost(1f) * SegmentedLensDefaults.JellyStretch
                            val lensWidth = width * (1f + jelly)
                            val lensHeight = height * (1f - jelly / 2f)
                            val lensLeft = (position + 0.5f) * width - lensWidth / 2f
                            val lensTop = (height - lensHeight) / 2f

                            if (lensLeft >= width || lensLeft + lensWidth <= 0f) {
                                drawContent()
                                return@drawWithContent
                            }

                            lensPath.reset()
                            lensPath.addRoundRect(
                                RoundRect(
                                    rect = Rect(
                                        lensLeft,
                                        lensTop,
                                        lensLeft + lensWidth,
                                        lensTop + lensHeight,
                                    ),
                                    cornerRadius = CornerRadius(minOf(lensWidth, lensHeight) / 2f),
                                )
                            )

                            outsidePath.reset()
                            outsidePath.fillType = PathFillType.EvenOdd
                            outsidePath.addRect(Rect(Offset.Zero, size))
                            outsidePath.addPath(lensPath)
                            clipPath(outsidePath) {
                                this@drawWithContent.drawContent()
                            }

                            tintPaint.colorFilter = tintFilter
                            val canvas = drawContext.canvas
                            canvas.saveLayer(Rect(Offset.Zero, size), tintPaint)
                            clipPath(lensPath) {
                                this@drawWithContent.drawContent()
                            }
                            canvas.restore()
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = unselectedTextColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    // 指示器下移，避免与穿透后的状态栏 / 悬浮页头重叠
    indicatorTopPadding: Dp = LocalTopContentInset.current,
    // false 时指示器从屏幕最顶端滑出（系统顶栏区域完整可见、不被裁切），静止位置仍避让 indicatorTopPadding
    clipIndicatorAtTopPadding: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val state = rememberPullToRefreshState()
    Box(
        modifier = modifier.pullToRefresh(
            isRefreshing = isRefreshing,
            state = state,
            enabled = enabled,
            onRefresh = onRefresh
        )
    ) {
        content()
        if (enabled || isRefreshing) {
            if (clipIndicatorAtTopPadding) {
                PullToRefreshDefaults.LoadingIndicator(
                    state = state,
                    isRefreshing = isRefreshing,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = indicatorTopPadding)
                )
            } else {
                PullToRefreshDefaults.LoadingIndicator(
                    state = state,
                    isRefreshing = isRefreshing,
                    maxDistance = PullToRefreshDefaults.PositionalThreshold + indicatorTopPadding,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }
        }
    }
}
