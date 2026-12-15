package com.glassous.betterhrbust.feature.dashboard

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.*
import com.glassous.betterhrbust.core.ui.components.dockGlass
import com.glassous.betterhrbust.core.ui.components.liquidGlassSurfaceAvailable
import com.glassous.betterhrbust.core.ui.components.LiquidGlassSwitch
import com.glassous.betterhrbust.core.ui.theme.appColorScheme
import com.glassous.betterhrbust.core.ui.theme.LocalMonetEnabled
import com.materialkolor.ktx.animateColorScheme
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.kyant.backdrop.Backdrop
import kotlin.math.roundToInt

internal class CoverEditor(val bitmap: Bitmap, initialFrame: IntSize) {
    var frame by mutableStateOf(initialFrame)
        private set
    var crop by mutableStateOf(CoverCrop.centered(bitmap.dimensions, initialFrame))

    fun updateFrame(newFrame: IntSize) {
        if (newFrame == frame || newFrame.width <= 0 || newFrame.height <= 0) return
        val oldFrame = frame
        frame = newFrame
        crop = crop.fitFrame(bitmap.dimensions, oldFrame, newFrame)
    }
}

// Sample the lower band of the actual crop before drawing any gradients.
// Preserve the hue but limit luminance for white course text on bright covers.
internal fun Bitmap.courseBackground(frame: IntSize, crop: CoverCrop): Color {
    var red = 0f
    var green = 0f
    var blue = 0f
    for (row in 0..3) for (col in 0..9) {
        val x = ((frame.width * (col + .5f) / 10 - crop.origin.x) / crop.scale).toInt().coerceIn(0, width - 1)
        val y = ((frame.height * (.69f + row * .09f) - crop.origin.y) / crop.scale).toInt().coerceIn(0, height - 1)
        val color = Color(getPixel(x, y))
        red += color.red * color.alpha
        green += color.green * color.alpha
        blue += color.blue * color.alpha
    }
    val average = Color(red / 40, green / 40, blue / 40)
    val gain = minOf(.86f, .30f / kotlin.math.sqrt(average.luminance().coerceAtLeast(.001f)))
    return Color(average.red * gain, average.green * gain, average.blue * gain)
}

@Composable
internal fun CoverPhoto(bitmap: Bitmap, base: Color, modifier: Modifier, crop: CoverCrop? = null) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    Canvas(modifier.clipToBounds()) {
        val transform = crop ?: CoverCrop.centered(bitmap.dimensions, IntSize(size.width.roundToInt(), size.height.roundToInt()))
        val origin = transform.origin
        withTransform({
            translate(origin.x, origin.y)
            scale(transform.scale, transform.scale, androidx.compose.ui.geometry.Offset.Zero)
        }) { drawImage(image) }
        drawRect(Brush.verticalGradient(
            .58f to base.copy(alpha = 0f), .76f to base.copy(alpha = .18f),
            .92f to base.copy(alpha = .32f), 1f to base.copy(alpha = .58f)
        ))
    }
}

// Extend the glass above the course text, fading in only the material, never the lettering.
@Composable
internal fun CourseGlass(backdrop: Backdrop, base: Color, modifier: Modifier) {
    val shape = RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp)
    val tint = Color(base.red * .72f, base.green * .72f, base.blue * .72f, .68f)
    val feather = 56.dp
    val material = if (liquidGlassSurfaceAvailable(backdrop)) {
        Modifier.dockGlass(backdrop, { shape }, tint)
    } else Modifier.background(tint)
    Box(modifier.layout { measurable, constraints ->
        val extra = feather.roundToPx()
        val child = measurable.measure(constraints.offset(vertical = extra))
        layout(child.width, child.height - extra) { child.place(0, -extra) }
    }.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val fade = Brush.verticalGradient(
                0f to Color.Transparent, .25f to Color.Black.copy(alpha = .16f),
                .75f to Color.Black.copy(alpha = .84f), 1f to Color.Black,
                endY = feather.toPx()
            )
            onDrawWithContent {
                drawContent()
                drawRect(fade, blendMode = BlendMode.DstIn)
            }
        }.then(material))
}

// Keep the same composition for the grid and picker while entering or leaving preview.
@Composable
internal fun DashboardSurface(
    modifier: Modifier, editor: CoverEditor?, monet: Boolean,
    initialSeed: Int? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val scheme = if (editor == null) MaterialTheme.colorScheme else {
        var seed by remember(editor) { mutableStateOf<Int?>(null) }
        val crop = editor.crop
        val currentFrame = editor.frame
        // Precompute even when disabled so toggling never waits on image processing.
        LaunchedEffect(editor, crop, currentFrame) {
            if (seed != null) delay(120)
            seed = withContext(Dispatchers.Default) { coverSeed(editor.bitmap, crop, currentFrame) }
        }
        // 新封面取色完成前沿用当前已生效的莫奈种子，避免进入预览时先闪回关闭莫奈态再切回。
        val effectiveSeed = seed ?: initialSeed
        animateColorScheme(appColorScheme(LocalDarkTheme.current, if (monet) effectiveSeed else null))
    }
    val enabled = if (editor == null) LocalMonetEnabled.current else monet
    CompositionLocalProvider(LocalMonetEnabled provides enabled, LocalContentColor provides scheme.onBackground) {
        MaterialTheme(colorScheme = scheme) {
            Box(modifier.background(scheme.background), content = content)
        }
    }
}

@Composable
internal fun BoxScope.CoverEditorOverlay(
    editor: CoverEditor, backdrop: Backdrop, busy: Boolean,
    monet: Boolean, onMonetChange: (Boolean) -> Unit,
    extraHeightDp: Float, effectiveExtraHeightDp: Dp, maxExtraHeightDp: Float,
    onResizeStart: () -> Unit, onResizeDeltaPx: (Float) -> Unit, onResizeEnd: () -> Unit,
    onMaxPreviewExtraDpChange: (Float) -> Unit,
    canRestoreDefault: Boolean,
    onRestoreDefault: () -> Unit,
    onCancel: () -> Unit, onReselect: () -> Unit, onConfirm: () -> Unit
) {
    // A sibling of the grid intercepts gestures before pull-to-refresh or course links.
    Box(Modifier.matchParentSize().pointerInput(editor, busy) {
        detectTransformGestures { focus, pan, zoom, _ ->
            if (!busy) editor.crop = editor.crop.transform(editor.bitmap.dimensions, editor.frame, focus, pan, zoom)
        }
    })
    val photoHeight = with(LocalDensity.current) { editor.frame.height.toDp() }
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.align(Alignment.BottomCenter).fillMaxSize().navigationBarsPadding()) {
        val size = if (maxHeight < 480.dp) 56.dp else 72.dp
        val gap = 16.dp
        val controlsGap = 14.dp
        val controlsHeight = size * 2 + gap
        // 用当前实际渲染的 effectiveExtraHeightDp 反推基准高度，确保拖动过程中 basePhotoHeight 恒定不变，消除底部边界震荡
        val basePhotoHeight = (photoHeight - effectiveExtraHeightDp.coerceAtLeast(0.dp)).coerceAtLeast(0.dp)
        val safeMaxExtra = (maxHeight - basePhotoHeight - HeaderResizeHandleHeight - controlsGap - controlsHeight - 16.dp)
            .value.coerceIn(0f, maxExtraHeightDp)
        LaunchedEffect(safeMaxExtra) {
            onMaxPreviewExtraDpChange(safeMaxExtra)
        }
        // 把手与下方取消/重选/确定/莫奈取色组件统一锚定在封面底边，拖动调高时同步 1:1 下移，间距实时恒定。
        val maxTopOffset = (maxHeight - HeaderResizeHandleHeight - controlsGap - controlsHeight - 12.dp)
            .coerceAtLeast(0.dp)
        val topOffset = photoHeight.coerceAtMost(maxTopOffset)
        Column(
            Modifier.align(Alignment.TopCenter).padding(top = topOffset).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            DashboardHeaderResizeHandle(
                atMinBound = extraHeightDp <= DashboardHeaderHeightDefaults.MinExtraDp + 0.5f,
                atMaxBound = extraHeightDp >= safeMaxExtra - 0.5f,
                enabled = !busy && safeMaxExtra > 1f,
                requireLongPress = false,
                onDragStart = onResizeStart,
                onDragDeltaPx = onResizeDeltaPx,
                onDragEnd = onResizeEnd
            )
            Spacer(Modifier.height(controlsGap))
            Column(
                Modifier.padding(horizontal = 20.dp)
                    .widthIn(max = 464.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(gap),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    EditorAction(Modifier.weight(1f).height(size), backdrop, !busy, onCancel) {
                        Text("取消", color = colors.onSurface, style = MaterialTheme.typography.titleMedium)
                    }
                    EditorAction(Modifier.weight(1f).height(size), backdrop, !busy, onReselect) {
                        Text("重选", color = colors.onSurface, style = MaterialTheme.typography.titleMedium)
                    }
                    EditorAction(Modifier.size(size), backdrop, !busy, onConfirm, primary = true) {
                        if (busy) CircularProgressIndicator(Modifier.size(28.dp), color = colors.onPrimary)
                        else Icon(Icons.Rounded.Check, "确定", Modifier.size(36.dp), tint = colors.onPrimary)
                    }
                }
                if (canRestoreDefault) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        EditorAction(
                            Modifier.weight(1.25f).height(size), backdrop, !busy,
                            action = { onMonetChange(!monet) }
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(start = 18.dp, end = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    "莫奈取色",
                                    Modifier.weight(1f),
                                    color = colors.onSurface,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                LiquidGlassSwitch(monet, onMonetChange, enabled = !busy)
                            }
                        }
                        EditorAction(
                            Modifier.weight(0.95f).height(size), backdrop, !busy,
                            action = onRestoreDefault
                        ) {
                            Text(
                                "恢复默认",
                                color = colors.onSurface,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                } else {
                    EditorAction(
                        Modifier.fillMaxWidth().height(size), backdrop, !busy,
                        action = { onMonetChange(!monet) }
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("莫奈取色", Modifier.weight(1f), color = colors.onSurface,
                                style = MaterialTheme.typography.titleMedium)
                            LiquidGlassSwitch(monet, onMonetChange, enabled = !busy)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorAction(
    modifier: Modifier, backdrop: Backdrop, enabled: Boolean, action: () -> Unit,
    primary: Boolean = false, content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    // Keep card text and saturated chart colors from competing with the controls.
    val tint = if (primary) colors.primary.copy(alpha = .94f)
        else colors.surfaceContainerHigh.copy(alpha = .84f)
    val glass = Modifier.dockGlass(backdrop, { CircleShape }, tint)
    Box(
        modifier.shadow(8.dp, CircleShape, clip = false).then(glass)
            .border(1.dp, colors.outlineVariant.copy(alpha = .48f), CircleShape)
            .clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = action),
        contentAlignment = Alignment.Center
    ) { content() }
}
