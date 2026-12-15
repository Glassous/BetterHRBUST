package com.glassous.betterhrbust.core.ui.components

import android.os.Build
import android.view.RoundedCorner
import android.view.WindowManager
import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.zIndex
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.glassous.betterhrbust.core.ui.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.isTabletDevice
import com.glassous.betterhrbust.core.ui.theme.AppMotion
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.exp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 悬浮 BottomSheet 的可停靠状态。
 */
enum class FloatingSheetValue {
    /** 隐藏态（位于视口下方）。 */
    Hidden,

    /** 半展开态（内容较高且未设置 `skipPartiallyExpanded` 时使用）。 */
    PartiallyExpanded,

    /** 完全展开态（按内容自适应高度或触及顶部安全上限）。 */
    Expanded
}

internal sealed interface FloatingSheetSettleDecision {
    data object Dismiss : FloatingSheetSettleDecision
    data class SnapTo(
        val targetValue: FloatingSheetValue,
        val animateDismissOffset: Boolean,
        val dismissVelocity: Float,
        val targetExpand: Float?,
        val expandVelocity: Float
    ) : FloatingSheetSettleDecision
}

internal fun shouldSettleFloatingSheetDrag(
    curDismissOffset: Float,
    curExpand: Float,
    velocityY: Float,
    hasPartialDetent: Boolean,
    expandFlingThreshold: Float,
    canExpandFromFling: Boolean = true
): Boolean {
    if (curDismissOffset > 0.5f) return true
    if (!hasPartialDetent) return false
    if (curExpand in 0.001f..0.999f) return true
    return canExpandFromFling && curExpand < 0.999f && velocityY < expandFlingThreshold
}

/**
 * 根据松手时的下拉位移、半展开进度与纵向速度计算停靠决策。
 *
 * 关键约束：当面板已经处于最高位（`curDismissOffset <= 0.5f`）时，绝不把向上的速度
 * 注入 `dismissOffsetAnimatable`，避免在超拉回弹或快速上拉后再次向上弹跳。
 */
internal fun resolveFloatingSheetSettleDecision(
    curDismissOffset: Float,
    curExpand: Float,
    velocityY: Float,
    hasPartialDetent: Boolean,
    expandSpanPx: Float,
    dismissFlingThreshold: Float,
    expandFlingThreshold: Float,
    dismissDistanceThreshold: Float,
    dismissVelocityMinOffsetPx: Float
): FloatingSheetSettleDecision {
    val safeDismissVelocity = if (curDismissOffset > 0.5f) {
        velocityY.coerceAtLeast(-curDismissOffset * 12f)
    } else {
        0f
    }
    val expandVelocity = if (curDismissOffset <= 0.5f && expandSpanPx > 0f) {
        -velocityY / expandSpanPx
    } else {
        0f
    }

    return when {
        (velocityY > dismissFlingThreshold && curDismissOffset > dismissVelocityMinOffsetPx) ||
            curDismissOffset > dismissDistanceThreshold -> {
            FloatingSheetSettleDecision.Dismiss
        }

        velocityY < expandFlingThreshold -> {
            FloatingSheetSettleDecision.SnapTo(
                targetValue = FloatingSheetValue.Expanded,
                animateDismissOffset = curDismissOffset > 0.5f,
                dismissVelocity = safeDismissVelocity,
                targetExpand = if (hasPartialDetent && curExpand < 0.999f) 1f else null,
                expandVelocity = expandVelocity
            )
        }

        hasPartialDetent && curDismissOffset <= 0.5f -> {
            val targetExpand = if (curExpand >= 0.45f) 1f else 0f
            val targetValue = if (targetExpand >= 0.5f) {
                FloatingSheetValue.Expanded
            } else {
                FloatingSheetValue.PartiallyExpanded
            }
            FloatingSheetSettleDecision.SnapTo(
                targetValue = targetValue,
                animateDismissOffset = false,
                dismissVelocity = 0f,
                targetExpand = targetExpand,
                expandVelocity = expandVelocity
            )
        }

        else -> {
            val restValue = if (hasPartialDetent && curExpand < 0.5f) {
                FloatingSheetValue.PartiallyExpanded
            } else {
                FloatingSheetValue.Expanded
            }
            val targetExpand = if (hasPartialDetent && curExpand in 0.001f..0.999f) {
                if (curExpand >= 0.5f) 1f else 0f
            } else {
                null
            }
            FloatingSheetSettleDecision.SnapTo(
                targetValue = restValue,
                animateDismissOffset = curDismissOffset > 0.5f,
                dismissVelocity = safeDismissVelocity,
                targetExpand = targetExpand,
                expandVelocity = 0f
            )
        }
    }
}

/**
 * 内部组件在悬浮卡片中所处的垂直区位，用于按 iOS 26/27 `ConcentricRectangle`
 * 规则自动派生上下不对称的同心圆角。
 */
enum class FloatingSheetSectionPosition {
    /** 靠近卡片顶部圆角（如顶部语义头卡、原排课对照卡）。 */
    Top,

    /** 位于卡片中部（远离上下外圆角，保持统一基准圆角）。 */
    Middle,

    /** 靠近卡片底部圆角（贴近底部大弧度的操作区或末张卡片）。 */
    Bottom,

    /** 同时跨越顶底（单卡片内容）。 */
    Full
}

/**
 * 当前悬浮面板的外层圆角与同心计算上下文。
 *
 * 遵循 iOS 26/27 同心公式：`R_inner = max(R_min, R_outer - padding)`，
 * 避免内部卡片在高曲率外框下出现“内圆外紧”的视觉冲突。
 */
@Immutable
data class FloatingSheetConcentricMetrics(
    val outerTopRadius: Dp = FloatingBottomSheetDefaults.TopCornerRadius,
    val outerBottomRadius: Dp = FloatingBottomSheetDefaults.FallbackBottomCornerRadius
) {
    /** 计算靠近顶部外圆角的内层半径。 */
    fun concentricTopRadius(insetPadding: Dp = 18.dp, minRadius: Dp = 16.dp): Dp =
        (outerTopRadius - insetPadding).coerceAtLeast(minRadius)

    /** 计算靠近底部外圆角的内层半径。 */
    fun concentricBottomRadius(insetPadding: Dp = 18.dp, minRadius: Dp = 18.dp): Dp =
        (outerBottomRadius - insetPadding).coerceAtLeast(minRadius)

    /** 根据内部组件所在区位与边距生成同心 [RoundedCornerShape]。 */
    fun concentricCardShape(
        position: FloatingSheetSectionPosition,
        insetPadding: Dp = 18.dp,
        minRadius: Dp = 16.dp
    ): RoundedCornerShape {
        val topCorner = concentricTopRadius(insetPadding = insetPadding, minRadius = minRadius)
        val bottomCorner = concentricBottomRadius(
            insetPadding = insetPadding,
            minRadius = maxOf(minRadius, 18.dp)
        )
        return when (position) {
            FloatingSheetSectionPosition.Top -> RoundedCornerShape(
                topStart = topCorner,
                topEnd = topCorner,
                bottomStart = minRadius,
                bottomEnd = minRadius
            )
            FloatingSheetSectionPosition.Middle -> RoundedCornerShape(minRadius)
            FloatingSheetSectionPosition.Bottom -> RoundedCornerShape(
                topStart = minRadius,
                topEnd = minRadius,
                bottomStart = bottomCorner,
                bottomEnd = bottomCorner
            )
            FloatingSheetSectionPosition.Full -> RoundedCornerShape(
                topStart = topCorner,
                topEnd = topCorner,
                bottomStart = bottomCorner,
                bottomEnd = bottomCorner
            )
        }
    }
}

val LocalFloatingSheetMetrics = compositionLocalOf { FloatingSheetConcentricMetrics() }

private val LocalFloatingSheetDragging = compositionLocalOf { false }

@Stable
internal class FloatingSheetEntry(
    onDismissRequest: () -> Unit,
    modifier: Modifier,
    sheetState: FloatingBottomSheetState,
    sheetMaxWidth: Dp,
    shape: Shape?,
    containerColor: Color,
    contentColor: Color,
    scrimColor: Color,
    dragHandle: (@Composable () -> Unit)?,
    properties: FloatingBottomSheetProperties,
    content: @Composable FloatingBottomSheetScope.() -> Unit,
) {
    val id: Any = Any()
    var onDismissRequest by mutableStateOf(onDismissRequest)
    var modifier by mutableStateOf(modifier)
    var sheetState by mutableStateOf(sheetState)
    var sheetMaxWidth by mutableStateOf(sheetMaxWidth)
    var shape by mutableStateOf(shape)
    var containerColor by mutableStateOf(containerColor)
    var contentColor by mutableStateOf(contentColor)
    var scrimColor by mutableStateOf(scrimColor)
    var dragHandle by mutableStateOf(dragHandle)
    var properties by mutableStateOf(properties)
    var content by mutableStateOf(content)

    fun update(
        onDismissRequest: () -> Unit,
        modifier: Modifier,
        sheetState: FloatingBottomSheetState,
        sheetMaxWidth: Dp,
        shape: Shape?,
        containerColor: Color,
        contentColor: Color,
        scrimColor: Color,
        dragHandle: (@Composable () -> Unit)?,
        properties: FloatingBottomSheetProperties,
        content: @Composable FloatingBottomSheetScope.() -> Unit,
    ) {
        this.onDismissRequest = onDismissRequest
        this.modifier = modifier
        this.sheetState = sheetState
        this.sheetMaxWidth = sheetMaxWidth
        this.shape = shape
        this.containerColor = containerColor
        this.contentColor = contentColor
        this.scrimColor = scrimColor
        this.dragHandle = dragHandle
        this.properties = properties
        this.content = content
    }
}

@Stable
internal class FloatingDialogEntry(
    onDismissRequest: () -> Unit,
    properties: DialogProperties,
    content: @Composable () -> Unit,
) {
    val id: Any = Any()
    var visible by mutableStateOf(true)
    var onDismissRequest by mutableStateOf(onDismissRequest)
    var properties by mutableStateOf(properties)
    var content by mutableStateOf(content)

    fun update(
        onDismissRequest: () -> Unit,
        properties: DialogProperties,
        content: @Composable () -> Unit,
    ) {
        this.onDismissRequest = onDismissRequest
        this.properties = properties
        this.content = content
    }
}

/**
 * 同窗口内悬浮 BottomSheet 与弹窗宿主状态。
 */
@Stable
class FloatingBottomSheetHostState {
    internal val entries = mutableStateListOf<FloatingSheetEntry>()
    internal val dialogEntries = mutableStateListOf<FloatingDialogEntry>()

    internal fun attach(entry: FloatingSheetEntry) {
        if (entries.none { it.id == entry.id }) {
            entries.add(entry)
        }
    }

    internal fun detach(entry: FloatingSheetEntry) {
        entries.removeAll { it.id == entry.id }
    }

    internal fun attachDialog(entry: FloatingDialogEntry) {
        entry.visible = true
        if (dialogEntries.none { it.id == entry.id }) {
            dialogEntries.add(entry)
        }
    }

    internal fun requestDetachDialog(entry: FloatingDialogEntry) {
        entry.visible = false
    }

    internal fun removeDialog(entry: FloatingDialogEntry) {
        dialogEntries.removeAll { it.id == entry.id }
    }
}

@Composable
fun rememberFloatingBottomSheetHostState(): FloatingBottomSheetHostState =
    remember { FloatingBottomSheetHostState() }

val LocalFloatingBottomSheetHost = compositionLocalOf<FloatingBottomSheetHostState?> { null }

/**
 * 放置在根布局最顶层的悬浮 BottomSheet 与弹窗宿主容器。
 */
@Composable
fun FloatingBottomSheetHost(
    hostState: FloatingBottomSheetHostState,
    modifier: Modifier = Modifier,
) {
    if (hostState.entries.isEmpty() && hostState.dialogEntries.isEmpty()) return
    Box(modifier = modifier.fillMaxSize().zIndex(100f)) {
        hostState.entries.forEach { entry ->
            androidx.compose.runtime.key(entry.id) {
                FloatingBottomSheetOverlay(
                    onDismissRequest = entry.onDismissRequest,
                    modifier = entry.modifier,
                    sheetState = entry.sheetState,
                    sheetMaxWidth = entry.sheetMaxWidth,
                    shape = entry.shape,
                    containerColor = entry.containerColor,
                    contentColor = entry.contentColor,
                    scrimColor = entry.scrimColor,
                    dragHandle = entry.dragHandle,
                    properties = entry.properties,
                    dialogWindow = null,
                    content = entry.content,
                )
            }
        }
        hostState.dialogEntries.forEach { entry ->
            androidx.compose.runtime.key(entry.id) {
                GlassDialogOverlay(
                    visible = entry.visible,
                    onDismissRequest = entry.onDismissRequest,
                    onExitComplete = { hostState.removeDialog(entry) },
                    properties = entry.properties,
                    content = entry.content,
                )
            }
        }
    }
}

/**
 * 控制 [FloatingBottomSheet] 的展开/收起状态。
 */
@Stable
class FloatingBottomSheetState(
    val skipPartiallyExpanded: Boolean = false,
    initialValue: FloatingSheetValue = FloatingSheetValue.Hidden,
    internal val confirmValueChange: (FloatingSheetValue) -> Boolean = { true }
) {
    var currentValue: FloatingSheetValue by mutableStateOf(initialValue)
        internal set

    var targetValue: FloatingSheetValue by mutableStateOf(initialValue)
        internal set

    val isVisible: Boolean
        get() = currentValue != FloatingSheetValue.Hidden || targetValue != FloatingSheetValue.Hidden

    internal var onRequestShow: (suspend () -> Unit)? = null
    internal var onRequestHide: (suspend () -> Unit)? = null
    internal var onRequestExpand: (suspend () -> Unit)? = null
    internal var onRequestPartialExpand: (suspend () -> Unit)? = null

    /** 展开到初始目标档位（半展开或全展开）。 */
    suspend fun show() {
        onRequestShow?.invoke()
    }

    /** 播放退场动画并收起面板。 */
    suspend fun hide() {
        onRequestHide?.invoke()
    }

    /** 展开至全高档位。 */
    suspend fun expand() {
        onRequestExpand?.invoke()
    }

    /** 停靠至半展开档位（当 `skipPartiallyExpanded == false` 且高度允许时有效）。 */
    suspend fun partialExpand() {
        onRequestPartialExpand?.invoke()
    }
}

@Composable
fun rememberFloatingBottomSheetState(
    skipPartiallyExpanded: Boolean = false,
    confirmValueChange: (FloatingSheetValue) -> Boolean = { true }
): FloatingBottomSheetState = remember(skipPartiallyExpanded) {
    FloatingBottomSheetState(
        skipPartiallyExpanded = skipPartiallyExpanded,
        confirmValueChange = confirmValueChange
    )
}

/**
 * [FloatingBottomSheet] 内容作用域：提供同心圆角指标与平滑关闭入口。
 *
 * 不继承带 `@LayoutScopeMarker` 的 `ColumnScope`，避免内层再套 `Column` / `Row` 时
 * 遮蔽 [sheetMetrics] 与 [dismiss] 的隐式接收者。
 */
@Stable
class FloatingBottomSheetScope internal constructor(
    val sheetMetrics: FloatingSheetConcentricMetrics,
    val handleTopInset: Dp,
    private val onDismissWithAnimation: () -> Unit
) {
    /** 触发平滑退场动画并在完成后执行 `onDismissRequest`。 */
    fun dismiss() {
        onDismissWithAnimation()
    }
}

/** 当前悬浮面板顶部拖拽把手预留高度（供内部滚动列表做首屏避让，滚动时内容可穿透把手区）。 */
val LocalFloatingSheetTopInset = compositionLocalOf { 0.dp }

/**
 * 自定义悬浮卡片 Bottom Sheet 配置参数。
 */
@Immutable
data class FloatingBottomSheetProperties(
    val dismissOnBackPress: Boolean = true,
    val dismissOnClickOutside: Boolean = true,
    val isAppearanceLightStatusBars: Boolean? = null,
    val isAppearanceLightNavigationBars: Boolean? = null
)

/**
 * 悬浮卡片 Bottom Sheet 默认尺寸、圆角与 MD3E 把手。
 */
object FloatingBottomSheetDefaults {
    /** 顶部固定圆角（iOS 26/27 悬浮面板顶角固定弧度）。 */
    val TopCornerRadius = 26.dp

    /** 无法读取硬件屏幕底角时的标准底角基准（按 48dp 屏角减去外边距推算）。 */
    val FallbackScreenCornerRadius = 48.dp

    /** 回落默认底部圆角。 */
    val FallbackBottomCornerRadius = 38.dp

    /** 平板居中或三键导航远离底角时的收敛底部圆角。 */
    val DetachedBottomCornerRadius = 28.dp

    /** 手机端水平外边距，使卡片四边悬浮不贴屏。 */
    val HorizontalMargin = 12.dp

    /** 手机端距屏幕底部的最小悬浮外边距。 */
    val MinBottomMargin = 26.dp

    /** 卡片底边在系统导航栏（小白条 / 三键栏）之上的额外悬浮留白。 */
    val BottomMarginAboveNavBar = 6.dp

    /** 顶部避让状态栏后的额外留白。 */
    val TopMarginExtra = 8.dp

    /** 宽屏 / 平板最大卡片宽度。 */
    val SheetMaxWidth = 560.dp

    /** 悬浮投影高度。 */
    val ShadowElevation = 18.dp

    /** 拖拽把手高度（内容区域首屏避让该高度，滚动时可穿透该区域）。 */
    val DragHandleHeight = 34.dp

    /** 默认容器底色（与项目表面层规范一致）。 */
    val containerColor: Color
        @Composable get() = defaultTonalCardColor()

    /** 默认背景遮罩色。 */
    val scrimColor: Color
        @Composable get() = MaterialTheme.colorScheme.scrim.copy(alpha = 0.34f)

    /**
     * MD3E 交互式拖拽把手：静止 `32dp × 4dp`，按压或拖拽时以弹性曲线舒展至 `44dp × 5dp`。
     */
    @Composable
    fun DragHandle(
        modifier: Modifier = Modifier,
        isDraggedOrPressed: Boolean = false,
        color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
        onClick: (() -> Unit)? = null
    ) {
        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        val dragged by interactionSource.collectIsDraggedAsState()
        val sheetDragging = LocalFloatingSheetDragging.current
        val active = isDraggedOrPressed || sheetDragging || pressed || dragged

        val width by animateDpAsState(
            targetValue = if (active) 44.dp else 32.dp,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "dragHandleWidth"
        )
        val height by animateDpAsState(
            targetValue = if (active) 5.dp else 4.dp,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "dragHandleHeight"
        )
        val alpha by animateFloatAsState(
            targetValue = if (active) 0.72f else 0.38f,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "dragHandleAlpha"
        )

        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(DragHandleHeight)
                .semantics {
                    contentDescription = "拖动把手"
                    if (onClick != null) role = Role.Button
                }
                .then(
                    if (onClick != null) {
                        Modifier.clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onClick
                        )
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(width = width, height = height)
                    .background(color = color.copy(alpha = alpha), shape = CircleShape)
            )
        }
    }
}

/**
 * 自定义悬浮卡片式 Modal Bottom Sheet（彻底替代自带 `ModalBottomSheet`）。
 *
 * - **视觉形态**：四边悬浮不贴屏，采用 iOS 26/27 非对称圆角（顶角固定 `26.dp`，底角实时匹配真机屏幕硬件圆角实现同心弧度）；
 *   即使处于半展开态，卡片底边仍保持悬浮并呈现完整的底部圆角；
 * - **MD3E 体验**：保留交互式胶囊把手、可拖拽与嵌套滚动无缝接管、半展开/全展开高度平滑动效、以及系统级预测性返回手势（1:1 跟手缩放与偏转）；
 * - **同心上下文**：向内容区注入 [LocalFloatingSheetMetrics] 与 [FloatingBottomSheetScope]，方便内部头卡与操作区按位置自动派生同心圆角。
 */
@Composable
fun FloatingBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: FloatingBottomSheetState = rememberFloatingBottomSheetState(),
    sheetMaxWidth: Dp = FloatingBottomSheetDefaults.SheetMaxWidth,
    shape: Shape? = null,
    containerColor: Color = FloatingBottomSheetDefaults.containerColor,
    contentColor: Color = contentColorFor(containerColor),
    scrimColor: Color = FloatingBottomSheetDefaults.scrimColor,
    dragHandle: @Composable (() -> Unit)? = { FloatingBottomSheetDefaults.DragHandle() },
    properties: FloatingBottomSheetProperties = FloatingBottomSheetProperties(),
    content: @Composable FloatingBottomSheetScope.() -> Unit
) {
    val hostState = LocalFloatingBottomSheetHost.current

    if (hostState != null) {
        val entry = remember {
            FloatingSheetEntry(
                onDismissRequest = onDismissRequest,
                modifier = modifier,
                sheetState = sheetState,
                sheetMaxWidth = sheetMaxWidth,
                shape = shape,
                containerColor = containerColor,
                contentColor = contentColor,
                scrimColor = scrimColor,
                dragHandle = dragHandle,
                properties = properties,
                content = content,
            )
        }
        SideEffect {
            entry.update(
                onDismissRequest = onDismissRequest,
                modifier = modifier,
                sheetState = sheetState,
                sheetMaxWidth = sheetMaxWidth,
                shape = shape,
                containerColor = containerColor,
                contentColor = contentColor,
                scrimColor = scrimColor,
                dragHandle = dragHandle,
                properties = properties,
                content = content,
            )
        }
        DisposableEffect(hostState, entry) {
            hostState.attach(entry)
            onDispose {
                hostState.detach(entry)
            }
        }
    } else {
        Dialog(
            onDismissRequest = { /* 由内部动画与 PredictiveBackHandler 接管 */ },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            )
        ) {
            val view = LocalView.current
            val dialogWindow = (view.parent as? DialogWindowProvider)?.window
            FloatingBottomSheetOverlay(
                onDismissRequest = onDismissRequest,
                modifier = modifier,
                sheetState = sheetState,
                sheetMaxWidth = sheetMaxWidth,
                shape = shape,
                containerColor = containerColor,
                contentColor = contentColor,
                scrimColor = scrimColor,
                dragHandle = dragHandle,
                properties = properties,
                dialogWindow = dialogWindow,
                content = content,
            )
        }
    }
}

@Composable
private fun FloatingBottomSheetOverlay(
    onDismissRequest: () -> Unit,
    modifier: Modifier,
    sheetState: FloatingBottomSheetState,
    sheetMaxWidth: Dp,
    shape: Shape?,
    containerColor: Color,
    contentColor: Color,
    scrimColor: Color,
    dragHandle: (@Composable () -> Unit)?,
    properties: FloatingBottomSheetProperties,
    dialogWindow: android.view.Window?,
    content: @Composable FloatingBottomSheetScope.() -> Unit,
) {
    val latestOnDismiss by rememberUpdatedState(onDismissRequest)
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val isDark = LocalDarkTheme.current
    val isTablet = isTabletDevice()
    val view = LocalView.current

        // 探测真机屏幕物理底部圆角（API 31+）
        var detectedScreenBottomCornerDp by remember { mutableStateOf<Dp?>(null) }
        SideEffect {
            dialogWindow?.let { win ->
                win.setDimAmount(0f)
                WindowCompat.setDecorFitsSystemWindows(win, false)
                @Suppress("DEPRECATION")
                win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                WindowCompat.getInsetsController(win, view).apply {
                    isAppearanceLightStatusBars = properties.isAppearanceLightStatusBars ?: !isDark
                    isAppearanceLightNavigationBars = properties.isAppearanceLightNavigationBars ?: !isDark
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val rootInsets = view.rootWindowInsets
                val bl = rootInsets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: 0
                val br = rootInsets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius ?: 0
                val maxRadiusPx = maxOf(bl, br)
                if (maxRadiusPx > 0) {
                    detectedScreenBottomCornerDp = with(density) { maxRadiusPx.toDp() }
                }
            }
        }

        // 计算安全区与悬浮边距
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
        val topMargin = maxOf(12.dp, maxOf(statusBarTop, cutoutTop) + FloatingBottomSheetDefaults.TopMarginExtra)

        val navInsets = WindowInsets.navigationBars.asPaddingValues()
        val cutoutInsets = WindowInsets.displayCutout.asPaddingValues()
        val startSafe = maxOf(navInsets.calculateStartPadding(layoutDirection), cutoutInsets.calculateStartPadding(layoutDirection))
        val endSafe = maxOf(navInsets.calculateEndPadding(layoutDirection), cutoutInsets.calculateEndPadding(layoutDirection))
        val navBarBottom = navInsets.calculateBottomPadding()
        val hasTallNavBar = navBarBottom >= 40.dp

        val imeBottomDp = with(density) { WindowInsets.ime.getBottom(density).toDp() }
        val isImeVisible = imeBottomDp > 12.dp
        val baseBottomMargin = maxOf(
            FloatingBottomSheetDefaults.MinBottomMargin,
            navBarBottom + FloatingBottomSheetDefaults.BottomMarginAboveNavBar
        )
        val effectiveBottomMargin = maxOf(baseBottomMargin, imeBottomDp + 12.dp)
        val horizontalMargin = FloatingBottomSheetDefaults.HorizontalMargin

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val availableWidth = maxWidth - startSafe - endSafe
            val maxCardHeight = (maxHeight - topMargin - effectiveBottomMargin).coerceAtLeast(160.dp)
            val partialCardHeight = (maxCardHeight * 0.70f).coerceAtLeast(180.dp)

            val isFullWidthFloating = !isTablet && availableWidth <= sheetMaxWidth + horizontalMargin * 2 + 16.dp
            val useConcentricBottom = isFullWidthFloating && !hasTallNavBar && !isImeVisible

            val targetBottomCorner = if (useConcentricBottom) {
                val baseScreenRadius = detectedScreenBottomCornerDp ?: FloatingBottomSheetDefaults.FallbackScreenCornerRadius
                (baseScreenRadius - horizontalMargin - 2.dp).coerceIn(34.dp, 44.dp)
            } else {
                FloatingBottomSheetDefaults.DetachedBottomCornerRadius
            }

            val animatedBottomCorner by animateDpAsState(
                targetValue = targetBottomCorner,
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                label = "sheetBottomCorner"
            )
            val topCorner = FloatingBottomSheetDefaults.TopCornerRadius
            val resolvedShape = shape ?: RoundedCornerShape(
                topStart = topCorner,
                topEnd = topCorner,
                bottomStart = animatedBottomCorner,
                bottomEnd = animatedBottomCorner
            )
            val sheetMetrics = remember(topCorner, animatedBottomCorner) {
                FloatingSheetConcentricMetrics(
                    outerTopRadius = topCorner,
                    outerBottomRadius = animatedBottomCorner
                )
            }

            // 布局测量与动画状态
            var sheetHeightPx by remember { mutableFloatStateOf(0f) }
            var entranceStarted by remember { mutableStateOf(false) }
            var isDismissing by remember { mutableStateOf(false) }
            var isDraggingSheet by remember { mutableStateOf(false) }

            val initialExpandFraction = if (sheetState.skipPartiallyExpanded) 1f else 0f
            val expandAnimatable = remember {
                Animatable(initialExpandFraction).apply {
                    updateBounds(lowerBound = 0f, upperBound = 1f)
                }
            }
            val dismissOffsetAnimatable = remember {
                Animatable(0f).apply {
                    updateBounds(lowerBound = 0f)
                }
            }
            val overdragAnimatable = remember {
                Animatable(0f).apply {
                    updateBounds(lowerBound = 0f)
                }
            }
            val scrimAnimatable = remember { Animatable(0f) }
            val backProgress = remember { Animatable(0f) }
            var backSwipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
            var settleJob by remember { mutableStateOf<Job?>(null) }

            val spatialSpec: AnimationSpec<Float> = MaterialTheme.motionScheme.defaultSpatialSpec()
            val effectsSpec: AnimationSpec<Float> = MaterialTheme.motionScheme.defaultEffectsSpec()
            val overdragRecoverySpec: AnimationSpec<Float> = remember {
                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 520f)
            }

            val bottomMarginPx = with(density) { effectiveBottomMargin.toPx() }
            val partialCardHeightPx = with(density) { partialCardHeight.toPx() }
            val maxCardHeightPx = with(density) { maxCardHeight.toPx() }
            val expandSpanPx = (maxCardHeightPx - partialCardHeightPx).coerceAtLeast(1f)
            val dismissFlingThreshold = with(density) { 500.dp.toPx() }
            val expandFlingThreshold = with(density) { (-440).dp.toPx() }
            val dismissVelocityMinOffsetPx = with(density) { 20.dp.toPx() }
            // 当面板触及半展开高度上限或已经开始向上展开时，视为具备半展开/全展开两档
            val hasPartialDetent = !sheetState.skipPartiallyExpanded &&
                (sheetHeightPx >= partialCardHeightPx - 2f || expandAnimatable.value > 0.01f) &&
                expandSpanPx > with(density) { 48.dp.toPx() }

            val currentMaxCardHeight = if (sheetState.skipPartiallyExpanded) {
                maxCardHeight
            } else {
                lerp(partialCardHeight, maxCardHeight, expandAnimatable.value.coerceIn(0f, 1f))
            }

            val hiddenOffsetPx = (sheetHeightPx + bottomMarginPx + with(density) { 28.dp.toPx() }).coerceAtLeast(1f)

            suspend fun performDismiss(initialVelocity: Float = 0f) {
                if (isDismissing) return
                if (!sheetState.confirmValueChange(FloatingSheetValue.Hidden)) {
                    if (dismissOffsetAnimatable.value > 0.5f) {
                        dismissOffsetAnimatable.animateTo(0f, spatialSpec)
                    } else if (dismissOffsetAnimatable.value > 0f) {
                        dismissOffsetAnimatable.snapTo(0f)
                    }
                    return
                }
                isDismissing = true
                sheetState.targetValue = FloatingSheetValue.Hidden
                val dismissTarget = (sheetHeightPx + bottomMarginPx + with(density) { 28.dp.toPx() }).coerceAtLeast(900f)
                coroutineScope {
                    launch {
                        scrimAnimatable.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 210, easing = AppMotion.EmphasizedAccelerate)
                        )
                    }
                    launch {
                        dismissOffsetAnimatable.animateTo(
                            targetValue = dismissTarget,
                            animationSpec = spring(dampingRatio = 1f, stiffness = 480f),
                            initialVelocity = initialVelocity.coerceAtLeast(0f)
                        )
                    }
                }
                sheetState.currentValue = FloatingSheetValue.Hidden
                latestOnDismiss()
            }

            suspend fun settleAfterDrag(velocityY: Float) {
                val curDismissOffset = dismissOffsetAnimatable.value
                val curExpand = expandAnimatable.value
                val dismissDistanceThreshold = minOf(sheetHeightPx * 0.30f, with(density) { 128.dp.toPx() })

                val decision = resolveFloatingSheetSettleDecision(
                    curDismissOffset = curDismissOffset,
                    curExpand = curExpand,
                    velocityY = velocityY,
                    hasPartialDetent = hasPartialDetent,
                    expandSpanPx = expandSpanPx,
                    dismissFlingThreshold = dismissFlingThreshold,
                    expandFlingThreshold = expandFlingThreshold,
                    dismissDistanceThreshold = dismissDistanceThreshold,
                    dismissVelocityMinOffsetPx = dismissVelocityMinOffsetPx
                )

                when (decision) {
                    FloatingSheetSettleDecision.Dismiss -> {
                        performDismiss(initialVelocity = velocityY)
                    }
                    is FloatingSheetSettleDecision.SnapTo -> {
                        val confirmed = sheetState.confirmValueChange(decision.targetValue)
                        if (confirmed) {
                            sheetState.targetValue = decision.targetValue
                        }
                        coroutineScope {
                            // 仅在确实存在下拉偏移时才回弹至 0；已处于最高位时绝不把向上的速度注入 dismissOffsetAnimatable
                            if (decision.animateDismissOffset) {
                                launch {
                                    dismissOffsetAnimatable.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spatialSpec,
                                        initialVelocity = decision.dismissVelocity
                                    )
                                }
                            } else if (curDismissOffset > 0f) {
                                dismissOffsetAnimatable.snapTo(0f)
                            }
                            if (confirmed) {
                                val targetExpand = decision.targetExpand
                                if (targetExpand != null && abs(curExpand - targetExpand) > 0.001f) {
                                    launch {
                                        expandAnimatable.animateTo(
                                            targetValue = targetExpand,
                                            animationSpec = spatialSpec,
                                            initialVelocity = decision.expandVelocity
                                        )
                                    }
                                } else if (targetExpand != null && curExpand != targetExpand) {
                                    expandAnimatable.snapTo(targetExpand)
                                }
                            }
                        }
                        if (confirmed) {
                            sheetState.currentValue = decision.targetValue
                        }
                    }
                }
            }

            // 按连续竖向手势增量分配：dismissOffset <-> expandFraction <-> overdrag
            suspend fun applyVerticalDragDelta(deltaY: Float) {
                var remaining = deltaY
                if (remaining < 0f) {
                    // 手指向上滑：先消除下拉关闭位移 -> 再提升半展开至全展开 -> 最后进入轻度超拉阻尼
                    if (dismissOffsetAnimatable.value > 0f) {
                        val consume = minOf(-remaining, dismissOffsetAnimatable.value)
                        dismissOffsetAnimatable.snapTo((dismissOffsetAnimatable.value - consume).coerceAtLeast(0f))
                        remaining += consume
                    }
                    if (remaining < 0f && hasPartialDetent && expandAnimatable.value < 1f) {
                        val deltaExpand = (-remaining / expandSpanPx).coerceAtMost(1f - expandAnimatable.value)
                        expandAnimatable.snapTo((expandAnimatable.value + deltaExpand).coerceIn(0f, 1f))
                        remaining += deltaExpand * expandSpanPx
                    }
                    if (remaining < 0f) {
                        overdragAnimatable.snapTo((overdragAnimatable.value - remaining).coerceAtLeast(0f))
                    }
                } else if (remaining > 0f) {
                    // 手指向下滑：先退回超拉 -> 再从全展开收缩回半展开 -> 最后下拉关闭位移
                    if (overdragAnimatable.value > 0f) {
                        val consume = minOf(remaining, overdragAnimatable.value)
                        overdragAnimatable.snapTo((overdragAnimatable.value - consume).coerceAtLeast(0f))
                        remaining -= consume
                    }
                    if (remaining > 0f && hasPartialDetent && expandAnimatable.value > 0f) {
                        val deltaExpand = (remaining / expandSpanPx).coerceAtMost(expandAnimatable.value)
                        expandAnimatable.snapTo((expandAnimatable.value - deltaExpand).coerceIn(0f, 1f))
                        remaining -= deltaExpand * expandSpanPx
                    }
                    if (remaining > 0f) {
                        dismissOffsetAnimatable.snapTo((dismissOffsetAnimatable.value + remaining).coerceAtLeast(0f))
                    }
                }
            }

            // 绑定外部 SheetState 控制方法
            SideEffect {
                sheetState.onRequestShow = {
                    val targetVal = if (hasPartialDetent) FloatingSheetValue.PartiallyExpanded else FloatingSheetValue.Expanded
                    sheetState.targetValue = targetVal
                    coroutineScope {
                        launch { scrimAnimatable.animateTo(1f, effectsSpec) }
                        launch { dismissOffsetAnimatable.animateTo(0f, spatialSpec) }
                        if (hasPartialDetent) {
                            launch { expandAnimatable.animateTo(0f, spatialSpec) }
                        }
                    }
                    sheetState.currentValue = targetVal
                }
                sheetState.onRequestHide = { performDismiss() }
                sheetState.onRequestExpand = {
                    if (sheetState.confirmValueChange(FloatingSheetValue.Expanded)) {
                        sheetState.targetValue = FloatingSheetValue.Expanded
                        coroutineScope {
                            launch { dismissOffsetAnimatable.animateTo(0f, spatialSpec) }
                            launch { expandAnimatable.animateTo(1f, spatialSpec) }
                        }
                        sheetState.currentValue = FloatingSheetValue.Expanded
                    }
                }
                sheetState.onRequestPartialExpand = {
                    if (hasPartialDetent && sheetState.confirmValueChange(FloatingSheetValue.PartiallyExpanded)) {
                        sheetState.targetValue = FloatingSheetValue.PartiallyExpanded
                        coroutineScope {
                            launch { dismissOffsetAnimatable.animateTo(0f, spatialSpec) }
                            launch { expandAnimatable.animateTo(0f, spatialSpec) }
                        }
                        sheetState.currentValue = FloatingSheetValue.PartiallyExpanded
                    }
                }
            }

            // 首次测量后从视口下方以弹簧物理入场
            val hasMeasuredHeight = sheetHeightPx > 0f
            LaunchedEffect(hasMeasuredHeight) {
                if (!hasMeasuredHeight || entranceStarted) return@LaunchedEffect
                val startHidden = sheetHeightPx + bottomMarginPx + with(density) { 28.dp.toPx() }
                dismissOffsetAnimatable.snapTo(startHidden)
                scrimAnimatable.snapTo(0f)
                entranceStarted = true
                val initialTarget = if (hasPartialDetent) FloatingSheetValue.PartiallyExpanded else FloatingSheetValue.Expanded
                sheetState.targetValue = initialTarget
                coroutineScope {
                    launch { scrimAnimatable.animateTo(1f, effectsSpec) }
                    launch { dismissOffsetAnimatable.animateTo(0f, spatialSpec) }
                }
                sheetState.currentValue = initialTarget
            }

            // 系统预测性返回手势（1:1 跟手缩放、偏移与遮罩衰减）
            PredictiveBackHandler(enabled = properties.dismissOnBackPress && !isDismissing) { progressFlow ->
                try {
                    progressFlow.collect { backEvent ->
                        backSwipeEdge = backEvent.swipeEdge
                        backProgress.snapTo(backEvent.progress.coerceIn(0f, 1f))
                    }
                    performDismiss()
                } catch (_: CancellationException) {
                    backProgress.animateTo(0f, AppMotion.springSnappy)
                }
            }

            // 当禁止返回关闭时屏蔽 Back 键
            BackHandler(enabled = !properties.dismissOnBackPress) {}

            // 嵌套滚动桥接：内层列表滚到顶后无缝接管面板收缩/下拖
            val nestedScrollConnection = remember(density, hasPartialDetent, expandSpanPx) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (isDismissing) return Offset.Zero
                        val deltaY = available.y
                        if (deltaY < 0f && (dismissOffsetAnimatable.value > 0f || (hasPartialDetent && expandAnimatable.value < 1f))) {
                            var remaining = -deltaY
                            var consumed = 0f
                            var newDismissOffset = dismissOffsetAnimatable.value
                            var newExpand = expandAnimatable.value
                            if (newDismissOffset > 0f) {
                                val take = minOf(remaining, newDismissOffset)
                                newDismissOffset = (newDismissOffset - take).coerceAtLeast(0f)
                                coroutineScope.launch {
                                    dismissOffsetAnimatable.snapTo(newDismissOffset)
                                }
                                remaining -= take
                                consumed += take
                            }
                            if (remaining > 0f && hasPartialDetent && newExpand < 1f) {
                                val maxExpandPx = (1f - newExpand) * expandSpanPx
                                val take = minOf(remaining, maxExpandPx)
                                newExpand = (newExpand + take / expandSpanPx).coerceIn(0f, 1f)
                                coroutineScope.launch {
                                    expandAnimatable.snapTo(newExpand)
                                }
                                consumed += take
                            }
                            if (newDismissOffset <= 0f && (!hasPartialDetent || newExpand >= 1f)) {
                                isDraggingSheet = false
                            }
                            return Offset(0f, -consumed)
                        }
                        return Offset.Zero
                    }

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource
                    ): Offset {
                        if (isDismissing || source != NestedScrollSource.UserInput) return Offset.Zero
                        val deltaY = available.y
                        return if (deltaY > 0f) {
                            isDraggingSheet = true
                            coroutineScope.launch { applyVerticalDragDelta(deltaY) }
                            Offset(0f, deltaY)
                        } else {
                            Offset.Zero
                        }
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        if (isDismissing) return Velocity.Zero
                        val midExpand = hasPartialDetent && expandAnimatable.value in 0.001f..0.999f
                        if (dismissOffsetAnimatable.value > 0.5f || midExpand) {
                            isDraggingSheet = false
                            settleAfterDrag(available.y)
                            return available
                        }
                        return Velocity.Zero
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        if (isDismissing) return Velocity.Zero
                        val wasDraggingSheet = isDraggingSheet
                        isDraggingSheet = false
                        if (shouldSettleFloatingSheetDrag(
                                curDismissOffset = dismissOffsetAnimatable.value,
                                curExpand = expandAnimatable.value,
                                velocityY = available.y,
                                hasPartialDetent = hasPartialDetent,
                                expandFlingThreshold = expandFlingThreshold,
                                canExpandFromFling = wasDraggingSheet
                            )
                        ) {
                            settleAfterDrag(available.y)
                            return available
                        }
                        if (dismissOffsetAnimatable.value > 0f) {
                            dismissOffsetAnimatable.snapTo(0f)
                        }
                        if (overdragAnimatable.value > 0f) {
                            overdragAnimatable.animateTo(0f, overdragRecoverySpec)
                        }
                        return Velocity.Zero
                    }
                }
            }

            val draggableState = rememberDraggableState { delta ->
                if (isDismissing) return@rememberDraggableState
                coroutineScope.launch { applyVerticalDragDelta(delta) }
            }

            // 遮罩随拖拽与预测性返回进度联动衰减
            val dragFadeFactor = if (hiddenOffsetPx > 1f) {
                (1f - (dismissOffsetAnimatable.value / hiddenOffsetPx).coerceIn(0f, 1f))
            } else 1f
            val backFadeFactor = 1f - 0.45f * backProgress.value
            val effectiveScrimAlpha = (scrimAnimatable.value * dragFadeFactor * backFadeFactor).coerceIn(0f, 1f)

            val maxOverdragPx = with(density) { 22.dp.toPx() }
            val rawOverdrag = overdragAnimatable.value.coerceAtLeast(0f)
            val dampedOverdragPx = if (rawOverdrag > 0f) {
                maxOverdragPx * (1f - exp(-rawOverdrag / (maxOverdragPx * 2.4f)))
            } else {
                0f
            }

            val outlineColor = MaterialTheme.colorScheme.outlineVariant.copy(
                alpha = if (isDark) 0.52f else 0.36f
            )
            val shadowPx = with(density) { FloatingBottomSheetDefaults.ShadowElevation.toPx() }

            Box(modifier = Modifier.fillMaxSize()) {
                // 背景遮罩
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(scrimColor.copy(alpha = scrimColor.alpha * effectiveScrimAlpha))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = properties.dismissOnClickOutside && entranceStarted && !isDismissing
                        ) {
                            coroutineScope.launch { performDismiss() }
                        }
                )

                // 悬浮卡片容器（四边外边距 + 居中限宽 + 避让键盘）
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            start = startSafe + horizontalMargin,
                            end = endSafe + horizontalMargin,
                            top = topMargin,
                            bottom = effectiveBottomMargin
                        )
                        .widthIn(max = sheetMaxWidth)
                        .fillMaxWidth()
                        .onSizeChanged { sheetHeightPx = it.height.toFloat() }
                        .graphicsLayer {
                            alpha = if (entranceStarted) 1f else 0f
                            val p = backProgress.value
                            val dragRatio = if (hiddenOffsetPx > 1f) {
                                (dismissOffsetAnimatable.value / hiddenOffsetPx).coerceIn(0f, 1f)
                            } else 0f
                            val backScale = 1f - 0.10f * p
                            val dragScale = 1f - 0.025f * dragRatio
                            val overdragScaleY = 1f + (dampedOverdragPx / (maxOverdragPx * 18f))
                            scaleX = backScale * dragScale
                            scaleY = backScale * dragScale * overdragScaleY
                            transformOrigin = TransformOrigin(0.5f, 1f)

                            val edgeDir = if (backSwipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                            translationX = edgeDir * with(density) { 14.dp.toPx() } * p
                            translationY = dismissOffsetAnimatable.value - dampedOverdragPx +
                                with(density) { 26.dp.toPx() } * p
                            shadowElevation = if (entranceStarted) shadowPx * (1f - 0.4f * p) else 0f
                            this.shape = resolvedShape
                            clip = true
                        }
                        .draggable(
                            state = draggableState,
                            orientation = Orientation.Vertical,
                            onDragStarted = {
                                settleJob?.cancel()
                                isDraggingSheet = true
                            },
                            onDragStopped = { velocity ->
                                isDraggingSheet = false
                                settleJob?.cancel()
                                settleJob = coroutineScope.launch {
                                    if (overdragAnimatable.value > 0f) {
                                        launch {
                                            overdragAnimatable.animateTo(0f, overdragRecoverySpec)
                                        }
                                    }
                                    if (shouldSettleFloatingSheetDrag(
                                            curDismissOffset = dismissOffsetAnimatable.value,
                                            curExpand = expandAnimatable.value,
                                            velocityY = velocity,
                                            hasPartialDetent = hasPartialDetent,
                                            expandFlingThreshold = expandFlingThreshold
                                        )
                                    ) {
                                        settleAfterDrag(velocity)
                                    } else if (dismissOffsetAnimatable.value > 0f) {
                                        dismissOffsetAnimatable.snapTo(0f)
                                    }
                                }
                            }
                        )
                        .nestedScroll(nestedScrollConnection)
                ) {
                    val rootBackdrop = LocalRootBackdrop.current
                    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
                    val sheetExportedBackdrop = rememberLayerBackdrop()
                    val translucentContainerColor = if (containerColor == Color.Transparent) {
                        Color.Transparent
                    } else {
                        containerColor.copy(alpha = if (isDark) 0.70f else 0.74f)
                    }
                    Box(
                        modifier = modifier
                            .fillMaxWidth()
                            .heightIn(max = currentMaxCardHeight)
                    ) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .glassSurface(
                                    backdrop = rootBackdrop,
                                    shape = { resolvedShape },
                                    tintColor = translucentContainerColor,
                                    blurRadius = 26.dp,
                                    refractionHeight = 18.dp,
                                    refractionAmount = 22.dp,
                                    liquidGlassEnabled = liquidGlassEnabled,
                                    exportedBackdrop = sheetExportedBackdrop,
                                    depthEffect = true,
                                )
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = resolvedShape,
                            color = Color.Transparent,
                            contentColor = contentColor
                        ) {
                            val handleTopInset = if (dragHandle != null) FloatingBottomSheetDefaults.DragHandleHeight else 0.dp
                            CompositionLocalProvider(
                                LocalFloatingSheetMetrics provides sheetMetrics,
                                LocalFloatingSheetDragging provides isDraggingSheet,
                                LocalFloatingSheetBackdrop provides if (liquidGlassEnabled) sheetExportedBackdrop else null,
                                LocalFloatingSheetTopInset provides handleTopInset,
                                LocalBottomContentInset provides 0.dp
                            ) {
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    val scope = remember(sheetMetrics, handleTopInset) {
                                        FloatingBottomSheetScope(
                                            sheetMetrics = sheetMetrics,
                                            handleTopInset = handleTopInset,
                                            onDismissWithAnimation = {
                                                coroutineScope.launch { performDismiss() }
                                            }
                                        )
                                    }
                                    scope.content()
                                    if (dragHandle != null) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .align(Alignment.TopCenter)
                                        ) {
                                            dragHandle()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
}

/**
 * 可折叠常驻式液态玻璃悬浮 Bottom Sheet（[FloatingBottomSheet] 的常驻可拉出升级形态）：
 * - **折叠态**：直接缩入屏幕底边（不悬浮，仅露出顶部 [peekContentHeight] + 系统导航栏高度的拉手与标题区），便于随时上拉展开；
 * - **展开态**：平滑过渡为四边悬浮的液态玻璃卡片（匹配 [FloatingBottomSheet] 的外边距、硬件屏角同心底角、`glassSurface` 实时折射与 MD3E 胶囊把手）；
 * - 内部始终保持完整展开高度布局，仅通过 `translationY` 缩入底边，保证折叠时不会销毁子列表手势协程（支持长按一镜到底拖出）。
 */
@Composable
fun PeekableFloatingBottomSheet(
    visible: Boolean,
    peekContentHeight: Dp,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = LocalRootBackdrop.current,
    expandedHeightFraction: Float = 0.62f,
    sheetMaxWidth: Dp = FloatingBottomSheetDefaults.SheetMaxWidth,
    containerColor: Color = FloatingBottomSheetDefaults.containerColor,
    contentColor: Color = contentColorFor(containerColor),
    scrimColor: Color = FloatingBottomSheetDefaults.scrimColor,
    forceCollapsed: Boolean = false,
    dragGestureEnabled: Boolean = true,
    isContentAtTop: () -> Boolean = { true },
    onPeekReservePxChange: (Float) -> Unit = {},
    header: @Composable (isExpanded: Boolean, toggle: () -> Unit) -> Unit,
    content: @Composable (expandFraction: Float) -> Unit,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val view = LocalView.current
    val isDark = LocalDarkTheme.current
    val isTablet = isTabletDevice()
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    val coroutineScope = rememberCoroutineScope()
    val latestIsContentAtTop by rememberUpdatedState(isContentAtTop)
    val latestDragGestureEnabled by rememberUpdatedState(dragGestureEnabled)

    val navInsets = WindowInsets.navigationBars.asPaddingValues()
    val cutoutInsets = WindowInsets.displayCutout.asPaddingValues()
    val startSafe = maxOf(
        navInsets.calculateStartPadding(layoutDirection),
        cutoutInsets.calculateStartPadding(layoutDirection)
    )
    val endSafe = maxOf(
        navInsets.calculateEndPadding(layoutDirection),
        cutoutInsets.calculateEndPadding(layoutDirection)
    )
    val navBarBottom = navInsets.calculateBottomPadding()
    val hasTallNavBar = navBarBottom >= 40.dp

    val expandedHorizontalMargin = FloatingBottomSheetDefaults.HorizontalMargin
    val expandedBottomMargin = maxOf(
        FloatingBottomSheetDefaults.MinBottomMargin,
        navBarBottom + FloatingBottomSheetDefaults.BottomMarginAboveNavBar
    )
    val peekVisibleHeightDp = peekContentHeight + navBarBottom
    val peekVisibleHeightPx = with(density) { peekVisibleHeightDp.toPx() }

    LaunchedEffect(peekVisibleHeightPx, visible) {
        onPeekReservePxChange(if (visible) peekVisibleHeightPx else 0f)
    }

    var detectedScreenBottomCornerDp by remember { mutableStateOf<Dp?>(null) }
    SideEffect {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val rootInsets = view.rootWindowInsets
            val bl = rootInsets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: 0
            val br = rootInsets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius ?: 0
            val maxRadiusPx = maxOf(bl, br)
            if (maxRadiusPx > 0) {
                detectedScreenBottomCornerDp = with(density) { maxRadiusPx.toDp() }
            }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = spring(dampingRatio = 0.80f, stiffness = 380f)
        ) { it } + fadeIn(tween(180)),
        exit = slideOutVertically(
            animationSpec = tween(200)
        ) { it } + fadeOut(tween(150)),
        modifier = modifier.fillMaxSize()
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            val availableWidth = maxWidth - startSafe - endSafe
            val expandedHeightDp = (maxHeight * expandedHeightFraction).coerceIn(280.dp, 560.dp)
            val expandedHeightPx = with(density) { expandedHeightDp.toPx() }
            val expandedBottomMarginPx = with(density) { expandedBottomMargin.toPx() }

            // 展开时 translationY = 0（卡片底边悬浮在 expandedBottomMargin 处）；
            // 折叠时 translationY = collapsedOffsetPx（卡片直接缩入屏幕底边，顶部仅露出 peekVisibleHeightPx）
            val collapsedOffsetPx = (expandedHeightPx + expandedBottomMarginPx - peekVisibleHeightPx)
                .coerceAtLeast(1f)

            val sheetOffset = remember { Animatable(collapsedOffsetPx) }
            var isExpanded by remember { mutableStateOf(false) }
            var isDraggingSheet by remember { mutableStateOf(false) }
            val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

            LaunchedEffect(collapsedOffsetPx) {
                val target = if (isExpanded) 0f else collapsedOffsetPx
                sheetOffset.snapTo(target.coerceIn(0f, collapsedOffsetPx))
            }

            LaunchedEffect(forceCollapsed) {
                if (forceCollapsed && isExpanded) {
                    isExpanded = false
                    sheetOffset.animateTo(
                        targetValue = collapsedOffsetPx,
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f)
                    )
                }
            }

            fun animateSheetTo(expand: Boolean) {
                isExpanded = expand
                val target = if (expand) 0f else collapsedOffsetPx
                coroutineScope.launch {
                    sheetOffset.animateTo(targetValue = target, animationSpec = spatialSpec)
                }
            }

            fun settleFromDrag(velocityY: Float) {
                val current = sheetOffset.value
                val shouldExpand = when {
                    velocityY < -520f -> true
                    velocityY > 520f -> false
                    else -> current < collapsedOffsetPx * 0.55f
                }
                animateSheetTo(shouldExpand)
            }

            val expandFraction = (1f - sheetOffset.value / collapsedOffsetPx).coerceIn(0f, 1f)

            val isFullWidthFloating = !isTablet && availableWidth <= sheetMaxWidth + expandedHorizontalMargin * 2 + 16.dp
            val useConcentricBottom = isFullWidthFloating && !hasTallNavBar
            val expandedBottomCorner = if (useConcentricBottom) {
                val baseScreenRadius = detectedScreenBottomCornerDp ?: FloatingBottomSheetDefaults.FallbackScreenCornerRadius
                (baseScreenRadius - expandedHorizontalMargin - 2.dp).coerceIn(34.dp, 44.dp)
            } else {
                FloatingBottomSheetDefaults.DetachedBottomCornerRadius
            }

            // 折叠缩入底部时：水平贴边、底角为 0；拉起展开时平滑过渡为四边悬浮液态玻璃形态
            val currentHorizontalMargin = lerp(0.dp, expandedHorizontalMargin, expandFraction)
            val currentBottomCorner = lerp(0.dp, expandedBottomCorner, expandFraction)
            val topCorner = FloatingBottomSheetDefaults.TopCornerRadius
            val resolvedShape = RoundedCornerShape(
                topStart = topCorner,
                topEnd = topCorner,
                bottomStart = currentBottomCorner,
                bottomEnd = currentBottomCorner
            )
            val sheetMetrics = remember(topCorner, currentBottomCorner) {
                FloatingSheetConcentricMetrics(
                    outerTopRadius = topCorner,
                    outerBottomRadius = currentBottomCorner
                )
            }

            // 展开时点击上方空白区域可折叠面板
            if (expandFraction > 0.15f && latestDragGestureEnabled) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(scrimColor.copy(alpha = scrimColor.alpha * 0.55f * expandFraction))
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val start = down.position
                                val slop = viewConfiguration.touchSlop
                                var moved = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if ((change.position - start).getDistance() > slop) moved = true
                                    if (!change.pressed) {
                                        if (!moved) {
                                            change.consume()
                                            animateSheetTo(false)
                                        }
                                        break
                                    }
                                }
                            }
                        }
                )
            }

            val nestedScrollConnection = remember(collapsedOffsetPx) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (!latestDragGestureEnabled) return Offset.Zero
                        val deltaY = available.y
                        if (deltaY < 0f && sheetOffset.value > 0.5f) {
                            isDraggingSheet = true
                            val newOffset = (sheetOffset.value + deltaY).coerceIn(0f, collapsedOffsetPx)
                            val consumed = newOffset - sheetOffset.value
                            coroutineScope.launch { sheetOffset.snapTo(newOffset) }
                            return Offset(0f, consumed)
                        }
                        if (deltaY > 0f && latestIsContentAtTop() && sheetOffset.value < collapsedOffsetPx) {
                            isDraggingSheet = true
                            val newOffset = (sheetOffset.value + deltaY).coerceIn(0f, collapsedOffsetPx)
                            val consumed = newOffset - sheetOffset.value
                            coroutineScope.launch { sheetOffset.snapTo(newOffset) }
                            return Offset(0f, consumed)
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        isDraggingSheet = false
                        if (!latestDragGestureEnabled) return Velocity.Zero
                        if (sheetOffset.value > 0.5f && sheetOffset.value < collapsedOffsetPx - 0.5f) {
                            settleFromDrag(available.y)
                            return available
                        }
                        if (available.y > 600f && latestIsContentAtTop() && isExpanded) {
                            animateSheetTo(false)
                            return available
                        }
                        return Velocity.Zero
                    }
                }
            }

            val outlineColor = MaterialTheme.colorScheme.outlineVariant.copy(
                alpha = if (isDark) 0.52f else 0.36f
            )
            val shadowPx = with(density) { FloatingBottomSheetDefaults.ShadowElevation.toPx() }
            val sheetExportedBackdrop = rememberLayerBackdrop()
            val translucentContainerColor = if (containerColor == Color.Transparent) {
                Color.Transparent
            } else {
                containerColor.copy(alpha = if (isDark) 0.70f else 0.74f)
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        start = startSafe + currentHorizontalMargin,
                        end = endSafe + currentHorizontalMargin,
                        bottom = expandedBottomMargin
                    )
                    .widthIn(max = sheetMaxWidth)
                    .fillMaxWidth()
                    .height(expandedHeightDp)
                    .graphicsLayer {
                        translationY = sheetOffset.value
                        shadowElevation = shadowPx
                        shape = resolvedShape
                        clip = true
                    }
                    .border(1.dp, outlineColor, resolvedShape)
                    .nestedScroll(nestedScrollConnection)
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .glassSurface(
                            backdrop = backdrop,
                            shape = { resolvedShape },
                            tintColor = translucentContainerColor,
                            blurRadius = 26.dp,
                            refractionHeight = 18.dp,
                            refractionAmount = 22.dp,
                            liquidGlassEnabled = liquidGlassEnabled,
                            exportedBackdrop = sheetExportedBackdrop,
                            depthEffect = true,
                        )
                )

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = resolvedShape,
                    color = Color.Transparent,
                    contentColor = contentColor
                ) {
                    CompositionLocalProvider(
                        LocalFloatingSheetMetrics provides sheetMetrics,
                        LocalFloatingSheetDragging provides isDraggingSheet,
                        LocalFloatingSheetBackdrop provides if (liquidGlassEnabled) sheetExportedBackdrop else null,
                        LocalFloatingSheetTopInset provides FloatingBottomSheetDefaults.DragHandleHeight,
                        LocalBottomContentInset provides 0.dp
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .draggable(
                                        orientation = Orientation.Vertical,
                                        enabled = latestDragGestureEnabled,
                                        state = rememberDraggableState { deltaY ->
                                            if (!latestDragGestureEnabled) return@rememberDraggableState
                                            val next = (sheetOffset.value + deltaY).coerceIn(0f, collapsedOffsetPx)
                                            coroutineScope.launch { sheetOffset.snapTo(next) }
                                        },
                                        onDragStarted = { isDraggingSheet = true },
                                        onDragStopped = { velocity ->
                                            isDraggingSheet = false
                                            if (latestDragGestureEnabled) settleFromDrag(velocity)
                                        }
                                    )
                            ) {
                                FloatingBottomSheetDefaults.DragHandle(
                                    isDraggedOrPressed = isDraggingSheet,
                                    onClick = {
                                        if (latestDragGestureEnabled) animateSheetTo(!isExpanded)
                                    }
                                )
                                header(isExpanded) {
                                    if (latestDragGestureEnabled) animateSheetTo(!isExpanded)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            ) {
                                content(expandFraction)
                            }
                        }
                    }
                }
            }
        }
    }
}
