package com.glassous.betterhrbust.feature.dashboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.graphics.drawable.AnimatedImageDrawable
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.view.View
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import com.glassous.betterhrbust.core.ui.components.dockGlass
import com.glassous.glescompose.glass.liquidGlassSurfaceAvailable
import com.glassous.glescompose.glass.LiquidGlassSwitch
import com.glassous.betterhrbust.core.ui.theme.appColorScheme
import com.glassous.betterhrbust.core.datastore.InterfacePalette
import com.glassous.betterhrbust.core.ui.theme.LocalInterfacePalette
import com.glassous.betterhrbust.core.ui.theme.LocalScenicSeed
import com.glassous.betterhrbust.core.ui.theme.LocalMonetEnabled
import com.materialkolor.ktx.animateColorScheme
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.kyant.backdrop.Backdrop
import java.io.File
import kotlin.math.roundToInt

internal class CoverEditor(val media: CoverMedia, initialFrame: IntSize) {
    val bitmap: Bitmap get() = media.firstFrame
    private val sourceSize: IntSize get() = media.sourceSize
    var frame by mutableStateOf(initialFrame)
        private set
    var crop by mutableStateOf(
        media.crop?.let { saved ->
            media.frame?.let { savedFrame -> saved.fitFrame(media.sourceSize, savedFrame, initialFrame) } ?: saved
        } ?: CoverCrop.centered(media.sourceSize, initialFrame)
    )

    fun updateFrame(newFrame: IntSize) {
        if (newFrame == frame || newFrame.width <= 0 || newFrame.height <= 0) return
        val oldFrame = frame
        frame = newFrame
        crop = crop.fitFrame(media.sourceSize, oldFrame, newFrame)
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

/**
 * 统一封面绘制：静态图 / 动图（AnimatedImageDrawable）/ 视频（TextureView + MediaPlayer）
 * 均应用同一套 [CoverCrop] 裁切与底部渐变；[degradeToStatic] 为节能模式回退首帧。
 */
@Composable
internal fun CoverMediaPhoto(
    media: CoverMedia,
    base: Color,
    modifier: Modifier,
    crop: CoverCrop? = null,
    playing: Boolean = true,
    playback: CoverPlayback = media.playback,
    degradeToStatic: Boolean = false
) {
    val frameImage = remember(media.firstFrame) { media.firstFrame.asImageBitmap() }
    val sourceSize = media.sourceSize
    val drawable = media.animated
    val file = media.file
    val showAnimatedView = media.kind == CoverKind.ANIMATED && !degradeToStatic && drawable != null
    val showVideoView = media.kind == CoverKind.VIDEO && !degradeToStatic && file != null
    Box(modifier.clipToBounds()) {
        // 动图启用中时不再把首帧静态 Canvas 垫在下方，避免透明动图出现首帧重影
        if (!showAnimatedView) {
            Canvas(Modifier.matchParentSize()) {
                if (size.width <= 0f || size.height <= 0f) return@Canvas
                val frameSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                val transform = crop ?: CoverCrop.centered(sourceSize, frameSize)
                withTransform({
                    translate(transform.origin.x, transform.origin.y)
                    scale(transform.scale, transform.scale, Offset.Zero)
                }) { drawImage(frameImage) }
            }
        }
        if (showAnimatedView && drawable != null) {
            key(drawable) {
                AndroidView(
                    factory = { AnimatedCoverView(it) },
                    modifier = Modifier.matchParentSize(),
                    update = { view ->
                        view.bind(drawable, sourceSize, crop, playing, playback)
                    }
                )
            }
        } else if (showVideoView && file != null) {
            key(file) {
                AndroidView(
                    factory = { ctx -> VideoCoverView(ctx, file) },
                    modifier = Modifier.matchParentSize(),
                    update = { view ->
                        view.update(sourceSize, crop, playing, playback)
                    },
                    onRelease = { view -> view.release() }
                )
            }
        }
        // 透明媒体不叠加底部底色渐变，直接透出页面底色
        if (!media.isTransparent) {
            Canvas(Modifier.matchParentSize()) {
                drawRect(Brush.verticalGradient(
                    .58f to base.copy(alpha = 0f), .76f to base.copy(alpha = .18f),
                    .92f to base.copy(alpha = .32f), 1f to base.copy(alpha = .58f)
                ))
            }
        }
    }
}

@Composable
private fun PlaybackSelector(
    playback: CoverPlayback,
    enabled: Boolean,
    height: Dp,
    backdrop: Backdrop,
    onPlaybackChange: (CoverPlayback) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val shape = CircleShape
    val compact = height < 42.dp
    val labelStyle = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge
    val tint = colors.surfaceContainerHigh.copy(alpha = .84f)
    Row(
        modifier = Modifier.fillMaxWidth().height(height)
            .shadow(8.dp, shape, clip = false)
            .dockGlass(backdrop, { shape }, tint)
            .border(1.dp, colors.outlineVariant.copy(alpha = .48f), shape)
            .clip(shape)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "播放方式",
            modifier = Modifier.padding(start = 12.dp, end = 6.dp),
            color = colors.onSurfaceVariant,
            style = labelStyle,
            maxLines = 1,
            softWrap = false
        )
        Spacer(Modifier.weight(1f))
        CoverPlayback.entries.forEach { option ->
            val selected = playback == option
            Box(
                modifier = Modifier
                    .padding(vertical = if (compact) 2.dp else 5.dp)
                    .clip(shape)
                    .background(if (selected) colors.primary.copy(alpha = .92f) else Color.Transparent)
                    .clickable(enabled = enabled, role = Role.RadioButton) { onPlaybackChange(option) }
                    .padding(horizontal = if (compact) 11.dp else 13.dp, vertical = if (compact) 4.dp else 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = option.label,
                    color = if (selected) colors.onPrimary else colors.onSurface,
                    style = labelStyle,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

private class AnimatedCoverView(context: Context) : View(context) {
    private var drawable: AnimatedImageDrawable? = null
    private var sourceSize: IntSize = IntSize.Zero
    private var crop: CoverCrop? = null
    private var playing: Boolean = true
    private var playback: CoverPlayback = CoverPlayback.LOOP
    private var completedOnce: Boolean = false

    fun bind(
        drawable: AnimatedImageDrawable,
        sourceSize: IntSize,
        crop: CoverCrop?,
        playing: Boolean,
        playback: CoverPlayback
    ) {
        val drawableChanged = this.drawable !== drawable
        if (drawableChanged) {
            this.drawable?.let { old ->
                if (old.callback === this) old.callback = null
                runCatching { old.stop() }
            }
            this.drawable = drawable
            drawable.callback = this
            completedOnce = false
        } else if (this.playing && this.playback == CoverPlayback.ONCE && !drawable.isRunning) {
            // 播完停止后 drawable 自然停下：记录完成态，重新组合/附着时保持最后一帧不重播。
            completedOnce = true
        }
        val repeatChanged = this.playback != playback
        val playChanged = this.playing != playing
        this.sourceSize = sourceSize
        this.crop = crop
        this.playback = playback
        drawable.repeatCount =
            if (playback == CoverPlayback.LOOP) AnimatedImageDrawable.REPEAT_INFINITE else 0
        if (repeatChanged) completedOnce = false
        if (playing) {
            if (repeatChanged) runCatching { drawable.stop() }
            if (!completedOnce && (drawableChanged || repeatChanged || playChanged) && !drawable.isRunning) {
                runCatching { drawable.start() }
            }
        } else if (drawable.isRunning) {
            runCatching { drawable.stop() }
        }
        this.playing = playing
        invalidate()
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        val d = drawable ?: return
        if (width <= 0 || height <= 0) return
        val source = sourceSize.takeIf { it.width > 0 && it.height > 0 }
            ?: IntSize(d.intrinsicWidth, d.intrinsicHeight)
        val transform = crop ?: CoverCrop.centered(source, IntSize(width, height))
        canvas.save()
        canvas.clipRect(0f, 0f, width.toFloat(), height.toFloat())
        canvas.translate(transform.origin.x, transform.origin.y)
        canvas.scale(transform.scale, transform.scale)
        d.setBounds(0, 0, source.width, source.height)
        d.draw(canvas)
        canvas.restore()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        val d = drawable ?: return
        if (playing && playback == CoverPlayback.ONCE && !d.isRunning) {
            completedOnce = true
        }
        // 仅停止仍在播放的动画；已播完的动画保持当前（最后一帧）画面，stop() 会重置到首帧。
        if (d.isRunning) runCatching { d.stop() }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (playing && !completedOnce) runCatching { drawable?.start() }
    }
}

private class VideoCoverView(context: Context, private val file: File) :
    TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var prepared = false
    private var playing = true
    private var loop = true
    private var completedOnce = false
    private var crop: CoverCrop? = null
    private var sourceSize: IntSize = IntSize.Zero
    private var released = false

    init {
        surfaceTextureListener = this
        setOpaque(false)
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        if (released) return
        runCatching { surface?.release() }
        val s = Surface(st)
        surface = s
        try {
            val mp = MediaPlayer()
            player = mp
            mp.setVolume(0f, 0f)
            mp.isLooping = loop
            mp.setDataSource(file.absolutePath)
            mp.setSurface(s)
            mp.setOnPreparedListener {
                prepared = true
                applyPlayback()
            }
            mp.setOnCompletionListener {
                if (!loop) {
                    // 播完停止：停在最后一帧，不 seekTo(0) 回退到开头。
                    completedOnce = true
                }
            }
            mp.setOnErrorListener { _, _, _ -> true }
            mp.prepareAsync()
        } catch (_: Exception) {
            // 播放失败时保留首帧兜底（上层 Canvas 已绘制 firstFrame）。
            runCatching { player?.release() }
            player = null
        }
        updateTransform()
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
        updateTransform()
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        releasePlayer()
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}

    fun update(sourceSize: IntSize, crop: CoverCrop?, playing: Boolean, playback: CoverPlayback) {
        this.sourceSize = sourceSize
        this.crop = crop
        val newLoop = playback == CoverPlayback.LOOP
        val loopChanged = loop != newLoop
        loop = newLoop
        val playChanged = this.playing != playing
        this.playing = playing
        if (loopChanged) {
            if (newLoop) {
                // ONCE（可能已停在最后一帧）切回循环：从头开始循环。
                completedOnce = false
                player?.let { p ->
                    runCatching { p.isLooping = true }
                    if (playing) runCatching { p.start() }
                }
            } else {
                player?.let { p -> runCatching { p.isLooping = false } }
            }
        }
        applyPlayback()
        updateTransform()
    }

    private fun applyPlayback() {
        val p = player ?: return
        if (!prepared) return
        runCatching {
            if (playing) {
                // 播完停止状态：保持最后一帧，不自动重新播放。
                if (completedOnce && !loop) return@runCatching
                if (!p.isPlaying) p.start()
            } else if (p.isPlaying) {
                p.pause()
            }
        }
    }

    private fun updateTransform() {
        if (width <= 0 || height <= 0) return
        val src = sourceSize.takeIf { it.width > 0 && it.height > 0 } ?: return
        val transform = crop ?: CoverCrop.centered(src, IntSize(width, height))
        val matrix = Matrix()
        matrix.setScale(
            transform.scale * src.width / width.toFloat(),
            transform.scale * src.height / height.toFloat()
        )
        matrix.postTranslate(transform.origin.x, transform.origin.y)
        setTransform(matrix)
    }

    private fun releasePlayer() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        prepared = false
        runCatching { surface?.release() }
        surface = null
    }

    fun release() {
        released = true
        releasePlayer()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        releasePlayer()
    }
}

// Extend the glass above the course text, fading in only the material, never the lettering.
@Composable
internal fun CourseGlass(
    backdrop: Backdrop,
    base: Color,
    modifier: Modifier,
    alpha: () -> Float = { 1f },
    transparentCover: Boolean = false
) {
    val shape = RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp)
    val tint = if (transparentCover) {
        base.copy(alpha = .45f)
    } else {
        Color(base.red * .72f, base.green * .72f, base.blue * .72f, .68f)
    }
    val feather = 56.dp
    val material = if (liquidGlassSurfaceAvailable(backdrop)) {
        Modifier.dockGlass(backdrop, { shape }, tint)
    } else if (transparentCover) {
        Modifier.background(Color.Transparent)
    } else {
        Modifier.background(tint)
    }
    Box(modifier.layout { measurable, constraints ->
        val extra = feather.roundToPx()
        val child = measurable.measure(constraints.offset(vertical = extra))
        layout(child.width, child.height - extra) { child.place(0, -extra) }
    }.graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
        this.alpha = alpha()
    }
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
    val palette = LocalInterfacePalette.current
    val scenicSeed = LocalScenicSeed.current
    val scheme = if (editor == null) {
        if (scenicSeed != null && palette != InterfacePalette.DEFAULT)
            animateColorScheme(appColorScheme(LocalDarkTheme.current, scenicSeed, palette))
        else MaterialTheme.colorScheme
    } else {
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
        animateColorScheme(appColorScheme(LocalDarkTheme.current, if (monet) effectiveSeed else null, palette))
    }
    val enabled = if (editor == null) scenicSeed != null else monet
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
    playback: CoverPlayback, onPlaybackChange: (CoverPlayback) -> Unit,
    extraHeightDp: Float, effectiveExtraHeightDp: Dp,
    minExtraHeightDp: Float, maxExtraHeightDp: Float,
    onResizeStart: () -> Unit, onResizeDeltaPx: (Float) -> Unit, onResizeEnd: () -> Unit,
    onMaxPreviewExtraDpChange: (Float) -> Unit,
    canRestoreDefault: Boolean,
    onRestoreDefault: () -> Unit,
    onCancel: () -> Unit, onReselect: () -> Unit, onConfirm: () -> Unit
) {
    // A sibling of the grid intercepts gestures before pull-to-refresh or course links.
    Box(Modifier.matchParentSize().pointerInput(editor, busy) {
        detectTransformGestures { focus, pan, zoom, _ ->
            if (!busy) editor.crop = editor.crop.transform(editor.media.sourceSize, editor.frame, focus, pan, zoom)
        }
    })
    val photoHeight = with(LocalDensity.current) { editor.frame.height.toDp() }
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.align(Alignment.BottomCenter).fillMaxSize().navigationBarsPadding()) {
        val size = if (maxHeight < 480.dp) 56.dp else 72.dp
        val gap = 16.dp
        val controlsGap = 14.dp
        val showPlayback = editor.media.kind.isDynamic
        // 动态封面显示三行（操作 / 播放方式 / 莫奈取色）时，压缩其他控件高度与行距，
        // 使三行总高度仍与静态封面的两行一致，避免把上方把手顶起导致位置指示失真。
        val playbackHeight = if (maxHeight < 480.dp) 34.dp else 38.dp
        val rowGap = if (showPlayback) (if (maxHeight < 480.dp) 8.dp else 10.dp) else gap
        val compactRowHeight = if (showPlayback) {
            ((size * 2 + gap - playbackHeight - rowGap * 2) / 2).coerceAtLeast(32.dp)
        } else {
            size
        }
        val controlsHeight = size * 2 + gap
        val confirmSize = if (showPlayback) compactRowHeight else size
        val confirmIconSize = if (showPlayback) 28.dp else 36.dp
        // 用当前实际渲染的 effectiveExtraHeightDp 反推基准高度（支持负值收缩），确保拖动过程中 basePhotoHeight 恒定不变
        val basePhotoHeight = (photoHeight - effectiveExtraHeightDp).coerceAtLeast(0.dp)
        val safeMinExtra = minExtraHeightDp.coerceAtMost(DashboardHeaderHeightDefaults.DefaultExtraDp)
        val safeMaxExtra = (maxHeight - basePhotoHeight - HeaderResizeHandleHeight - controlsGap - controlsHeight - 16.dp)
            .value.coerceIn(safeMinExtra, maxExtraHeightDp)
        LaunchedEffect(safeMaxExtra) {
            onMaxPreviewExtraDpChange(safeMaxExtra)
        }
        // 把手与下方取消/重选/确定/莫奈取色组件统一锚定在封面底边，拖动调高/调矮时同步 1:1 跟随，间距实时恒定。
        val maxTopOffset = (maxHeight - HeaderResizeHandleHeight - controlsGap - controlsHeight - 12.dp)
            .coerceAtLeast(0.dp)
        val topOffset = photoHeight.coerceAtMost(maxTopOffset)
        Column(
            Modifier.align(Alignment.TopCenter).padding(top = topOffset).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            DashboardHeaderResizeHandle(
                atMinBound = extraHeightDp <= safeMinExtra + 0.5f,
                atMaxBound = extraHeightDp >= safeMaxExtra - 0.5f,
                enabled = !busy && (safeMaxExtra - safeMinExtra) > 1f,
                requireLongPress = false,
                onDragStart = onResizeStart,
                onDragDeltaPx = onResizeDeltaPx,
                onDragEnd = onResizeEnd
            )
            Spacer(Modifier.height(controlsGap))
            Column(
                Modifier.padding(horizontal = 20.dp)
                    .widthIn(max = 464.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(rowGap),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    EditorAction(Modifier.weight(1f).height(compactRowHeight), backdrop, !busy, onCancel) {
                        Text("取消", color = colors.onSurface, style = MaterialTheme.typography.titleMedium)
                    }
                    EditorAction(Modifier.weight(1f).height(compactRowHeight), backdrop, !busy, onReselect) {
                        Text("重选", color = colors.onSurface, style = MaterialTheme.typography.titleMedium)
                    }
                    EditorAction(Modifier.size(confirmSize), backdrop, !busy, onConfirm, primary = true) {
                        if (busy) CircularProgressIndicator(Modifier.size(if (showPlayback) 22.dp else 28.dp), color = colors.onPrimary)
                        else Icon(Icons.Rounded.Check, "确定", Modifier.size(confirmIconSize), tint = colors.onPrimary)
                    }
                }
                if (showPlayback) {
                    PlaybackSelector(
                        playback = playback,
                        enabled = !busy,
                        height = playbackHeight,
                        backdrop = backdrop,
                        onPlaybackChange = onPlaybackChange
                    )
                }
                if (canRestoreDefault) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        EditorAction(
                            Modifier.weight(1.25f).height(compactRowHeight), backdrop, !busy,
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
                            Modifier.weight(0.95f).height(compactRowHeight), backdrop, !busy,
                            action = onRestoreDefault
                        ) {
                            Text(
                                "移除封面",
                                color = colors.onSurface,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                } else {
                    EditorAction(
                        Modifier.fillMaxWidth().height(compactRowHeight), backdrop, !busy,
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
