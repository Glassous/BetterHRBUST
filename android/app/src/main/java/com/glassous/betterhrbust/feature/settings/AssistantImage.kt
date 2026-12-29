package com.glassous.betterhrbust.feature.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable2
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.view.View
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.R
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.ui.components.AppSharedOrigin
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.feature.dashboard.hasTransparentPixels
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.dialog.LocalLiquidGlassDialogDismiss
import com.glassous.glescompose.dock.NavigationDockDefaults
import com.glassous.glescompose.glass.LiquidGlassSwitch
import com.glassous.glescompose.glass.LocalLiquidGlassEnabled
import com.glassous.glescompose.navigation.LocalSecondaryActiveOriginsState
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.LocalFloatingSheetTopInset
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID
import kotlin.math.min
import kotlin.math.roundToInt

internal const val DEFAULT_ASSISTANT_NAME = "BetterHRBUST"
private const val STATIC_LIMIT_BYTES = 10 * 1024 * 1024
private const val ANIMATED_LIMIT_BYTES = 15 * 1024 * 1024
private const val AVATAR_EXPORT_EDGE = 512

internal data class SquareCrop(
    val zoom: Float = 1f,
    val x: Float = 0.5f,
    val y: Float = 0.5f
) {
    fun clamped(): SquareCrop = SquareCrop(
        zoom = zoom.coerceIn(1f, 4f),
        x = x.coerceIn(0f, 1f),
        y = y.coerceIn(0f, 1f)
    )

    fun encode(): String = "$zoom,$x,$y"

    fun sourceRect(width: Int, height: Int): IntRect {
        val safeW = width.coerceAtLeast(1)
        val safeH = height.coerceAtLeast(1)
        val edge = (min(safeW, safeH) / zoom.coerceIn(1f, 4f)).roundToInt().coerceAtLeast(1)
        val left = ((safeW - edge) * x.coerceIn(0f, 1f)).roundToInt().coerceIn(0, (safeW - edge).coerceAtLeast(0))
        val top = ((safeH - edge) * y.coerceIn(0f, 1f)).roundToInt().coerceIn(0, (safeH - edge).coerceAtLeast(0))
        return IntRect(left, top, left + edge, top + edge)
    }

    companion object {
        fun parse(raw: String?): SquareCrop {
            val parts = raw?.split(',') ?: return SquareCrop()
            if (parts.size != 3) return SquareCrop()
            val zoom = parts[0].trim().toFloatOrNull()?.takeIf { it.isFinite() } ?: return SquareCrop()
            val x = parts[1].trim().toFloatOrNull()?.takeIf { it.isFinite() } ?: return SquareCrop()
            val y = parts[2].trim().toFloatOrNull()?.takeIf { it.isFinite() } ?: return SquareCrop()
            return SquareCrop(zoom, x, y).clamped()
        }
    }
}

internal data class AssistantAvatar(
    val fileName: String,
    val file: File,
    val bitmap: ImageBitmap,
    val rawBitmap: Bitmap,
    val isAnimated: Boolean,
    val isTransparent: Boolean,
    val showBorder: Boolean,
    val crop: SquareCrop = SquareCrop()
)

internal val LocalAssistantAvatar = compositionLocalOf<AssistantAvatar?> { null }

private fun Context.avatarFile(name: String): File {
    require(name.startsWith("assistant-") && File(name).name == name)
    return File(noBackupFilesDir, name)
}

@Composable
internal fun rememberAssistantAvatar(prefs: AppPreferences?): AssistantAvatar? {
    val context = LocalContext.current
    val name = prefs?.avatarFile
    val kind = prefs?.avatarKind ?: "STATIC"
    val storedTransparent = prefs?.avatarTransparent ?: false
    val storedBorder = prefs?.avatarBorder ?: !storedTransparent
    val cropRaw = prefs?.avatarCrop

    return key(name, kind, storedTransparent, storedBorder, cropRaw) {
        produceState<AssistantAvatar?>(null) {
            if (name == null) return@produceState
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val file = context.avatarFile(name)
                    require(file.exists() && file.length() in 1L..ANIMATED_LIMIT_BYTES.toLong())
                    val isAnimated = kind.equals("ANIMATED", ignoreCase = true)
                    val crop = SquareCrop.parse(cropRaw)
                    val decoded = decodeStaticBitmap(file)
                    val hasAlpha = storedTransparent || decoded.hasTransparentPixels()
                    // 不透明图片强制开启正圆形边框；透明图片遵循用户设置（默认无边框）
                    val showBorder = if (!hasAlpha) true else storedBorder
                    val displayBitmap = if (isAnimated) {
                        cropSquareBitmap(decoded, crop, 256)
                    } else {
                        decoded
                    }
                    AssistantAvatar(
                        fileName = name,
                        file = file,
                        bitmap = displayBitmap.asImageBitmap(),
                        rawBitmap = decoded,
                        isAnimated = isAnimated,
                        isTransparent = hasAlpha,
                        showBorder = showBorder,
                        crop = crop
                    )
                }.getOrNull()
            }
            if (value == null) {
                Toast.makeText(context, "头像文件已损坏，已显示默认图标", Toast.LENGTH_SHORT).show()
            }
        }.value
    }
}

private fun decodeStaticBitmap(file: File): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
        val (width, height) = info.size.let { it.width to it.height }
        require(width > 0 && height > 0 && width.toLong() * height <= 36_000_000L)
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        val scale = 1280f / maxOf(width, height)
        if (scale < 1f) {
            decoder.setTargetSize(
                (width * scale).roundToInt().coerceAtLeast(1),
                (height * scale).roundToInt().coerceAtLeast(1)
            )
        }
    }

private fun decodeAnimatedDrawable(file: File): AnimatedImageDrawable? = runCatching {
    val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
        val (width, height) = info.size.let { it.width to it.height }
        val scale = 720f / maxOf(width, height).coerceAtLeast(1)
        if (scale < 1f) {
            decoder.setTargetSize(
                (width * scale).roundToInt().coerceAtLeast(1),
                (height * scale).roundToInt().coerceAtLeast(1)
            )
        }
    }
    drawable as? AnimatedImageDrawable
}.getOrNull()

private fun cropSquareBitmap(source: Bitmap, crop: SquareCrop, targetEdge: Int): Bitmap {
    val rect = crop.sourceRect(source.width, source.height)
    val sub = Bitmap.createBitmap(
        source,
        rect.left,
        rect.top,
        rect.width.coerceAtLeast(1),
        rect.height.coerceAtLeast(1)
    )
    return if (sub.width == targetEdge && sub.height == targetEdge) {
        sub
    } else {
        Bitmap.createScaledBitmap(sub, targetEdge, targetEdge, true).also {
            if (it !== sub && sub !== source) sub.recycle()
        }
    }
}

private data class PickedAvatarSource(
    val bitmap: Bitmap,
    val isAnimated: Boolean,
    val tempFile: File?,
    val extension: String,
    val isTransparent: Boolean
)

private fun Context.importPickedAvatar(uri: Uri): PickedAvatarSource {
    val mime = runCatching { contentResolver.getType(uri) }.getOrNull()?.lowercase().orEmpty()
    val maybeAnimated = mime == "image/gif" || mime == "image/webp"
    val limit = if (maybeAnimated) ANIMATED_LIMIT_BYTES else STATIC_LIMIT_BYTES
    val ext = when {
        mime.contains("gif") -> "gif"
        mime.contains("webp") -> "webp"
        mime.contains("png") -> "png"
        else -> "jpg"
    }
    val temp = File(cacheDir, "avatar-pick-${UUID.randomUUID()}.$ext")
    try {
        val input = requireNotNull(contentResolver.openInputStream(uri))
        input.use { ins ->
            temp.outputStream().use { out ->
                val buffer = ByteArray(32 * 1024)
                var total = 0L
                while (true) {
                    val read = ins.read(buffer)
                    if (read < 0) break
                    total += read
                    require(total <= limit)
                    out.write(buffer, 0, read)
                }
                require(total > 0L)
            }
        }
        val animated = if (maybeAnimated) decodeAnimatedDrawable(temp) else null
        val firstFrame = decodeStaticBitmap(temp)
        val hasAlpha = firstFrame.hasTransparentPixels()
        if (animated != null) {
            return PickedAvatarSource(
                bitmap = firstFrame,
                isAnimated = true,
                tempFile = temp,
                extension = ext,
                isTransparent = hasAlpha
            )
        }
        temp.delete()
        return PickedAvatarSource(
            bitmap = firstFrame,
            isAnimated = false,
            tempFile = null,
            extension = "png",
            isTransparent = hasAlpha
        )
    } catch (e: Exception) {
        temp.delete()
        throw e
    }
}

internal suspend fun saveAssistantStaticImage(
    image: Bitmap?,
    showBorderIfTransparent: Boolean = false,
    resetAll: Boolean = false
) {
    val app = BetterHrbustApp.instance
    withContext(Dispatchers.IO + NonCancellable) {
        val file = image?.let { File.createTempFile("assistant-", ".png", app.noBackupFilesDir) }
        try {
            val transparent = image?.hasTransparentPixels() ?: false
            if (file != null) {
                file.outputStream().use {
                    check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            }
            val previous = app.preferencesManager.replaceAvatar(
                file = file?.name,
                kind = "STATIC",
                transparent = transparent,
                border = if (!transparent) true else showBorderIfTransparent,
                crop = null,
                resetAll = resetAll
            )
            if (previous != null && previous.startsWith("assistant-") && File(previous).name == previous) {
                app.avatarFile(previous).delete()
            }
        } catch (e: Exception) {
            file?.delete()
            throw e
        }
    }
}

internal suspend fun saveAssistantAnimatedFile(
    sourceFile: File,
    extension: String,
    isTransparent: Boolean,
    showBorderIfTransparent: Boolean,
    crop: SquareCrop
) {
    val app = BetterHrbustApp.instance
    withContext(Dispatchers.IO + NonCancellable) {
        val safeExt = extension.lowercase().takeIf { it == "gif" || it == "webp" } ?: "gif"
        val dest = File.createTempFile("assistant-", ".$safeExt", app.noBackupFilesDir)
        try {
            sourceFile.copyTo(dest, overwrite = true)
            val previous = app.preferencesManager.replaceAvatar(
                file = dest.name,
                kind = "ANIMATED",
                transparent = isTransparent,
                border = if (!isTransparent) true else showBorderIfTransparent,
                crop = crop.clamped().encode(),
                resetAll = false
            )
            if (previous != null && previous.startsWith("assistant-") && File(previous).name == previous) {
                app.avatarFile(previous).delete()
            }
        } catch (e: Exception) {
            dest.delete()
            throw e
        }
    }
}

/**
 * 兼容历史调用：清空头像并可选重置全部外观设置。
 */
internal suspend fun saveAssistantImage(image: Bitmap?, resetAll: Boolean = false) {
    saveAssistantStaticImage(image = image, showBorderIfTransparent = false, resetAll = resetAll)
}

/**
 * 导航坞左侧 AI 助手入口自定义头像绘制：
 * - 保留原按钮的点击、语义和共享元素锚点；
 * - 不透明图片或启用了边框的透明图片，自动裁切为正圆形并绘制正圆形边框；
 * - 透明且关闭边框时直接透出液态玻璃底色。
 */
@Composable
internal fun Modifier.assistantDockImage(avatar: AssistantAvatar?, center: Offset?): Modifier {
    if (avatar == null || center == null) return this
    val active = LocalSecondaryActiveOriginsState.current
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
    var origin by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { origin = it.positionInRoot() }.drawWithContent {
        drawContent()
        if (AppSharedOrigin.DOCK_NOTICE_IMPORT !in active.value) {
            val edge = NavigationDockDefaults.LeadingActionSize.roundToPx()
            val local = center - origin
            val left = local.x.roundToInt() - edge / 2
            val top = local.y.roundToInt() - edge / 2
            if (avatar.showBorder) {
                val rect = Rect(left.toFloat(), top.toFloat(), (left + edge).toFloat(), (top + edge).toFloat())
                val circle = Path().apply { addOval(rect) }
                clipPath(circle) {
                    drawImage(
                        image = avatar.bitmap,
                        dstOffset = IntOffset(left, top),
                        dstSize = IntSize(edge, edge)
                    )
                }
                val strokeWidth = 1.25.dp.toPx()
                drawCircle(
                    color = borderColor,
                    radius = edge / 2f - strokeWidth / 2f,
                    center = Offset(left + edge / 2f, top + edge / 2f),
                    style = Stroke(width = strokeWidth)
                )
            } else {
                drawImage(
                    image = avatar.bitmap,
                    dstOffset = IntOffset(left, top),
                    dstSize = IntSize(edge, edge)
                )
            }
        }
    }
}

/**
 * AI 助手头像统一渲染组件（支持静态图与动图；动图默认播完自动暂停在最后一帧）。
 */
@Composable
internal fun AssistantAvatarContent(
    avatar: AssistantAvatar?,
    modifier: Modifier = Modifier,
    replayToken: Int = 0
) {
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    if (avatar == null) {
        Image(
            painter = painterResource(R.drawable.ic_ai_copilot),
            contentDescription = "AI 助手",
            contentScale = ContentScale.Fit,
            modifier = modifier
        )
        return
    }
    if (avatar.isAnimated && liquidGlassEnabled) {
        AnimatedAvatarMedia(
            file = avatar.file,
            fallback = avatar.bitmap,
            crop = avatar.crop,
            replayToken = replayToken,
            modifier = modifier
        )
    } else {
        Image(
            painter = BitmapPainter(avatar.bitmap),
            contentDescription = "AI 助手",
            contentScale = if (avatar.showBorder) ContentScale.Crop else ContentScale.Fit,
            modifier = modifier
        )
    }
}

@Composable
private fun AnimatedAvatarMedia(
    file: File,
    fallback: ImageBitmap,
    crop: SquareCrop,
    replayToken: Int,
    modifier: Modifier = Modifier
) {
    val drawable by produceState<AnimatedImageDrawable?>(null, file) {
        value = withContext(Dispatchers.IO) { decodeAnimatedDrawable(file) }
    }
    Box(modifier.clipToBounds()) {
        val activeDrawable = drawable
        if (activeDrawable == null) {
            Image(
                painter = BitmapPainter(fallback),
                contentDescription = "AI 助手",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            key(activeDrawable) {
                AndroidView(
                    factory = { AnimatedAvatarView(it) },
                    modifier = Modifier.fillMaxSize(),
                    update = { view ->
                        view.bind(activeDrawable, crop, replayToken)
                    },
                    onRelease = { view -> view.release() }
                )
            }
        }
    }
}

/**
 * 动图头像播放 View：使用 Android 原生 [AnimatedImageDrawable]，设置 `repeatCount = 0`，
 * 播放完一遍后自动停留在最后一帧；支持外部 [replayToken] 手动重播。
 */
private class AnimatedAvatarView(context: Context) : View(context) {
    private var drawable: AnimatedImageDrawable? = null
    private var crop: SquareCrop = SquareCrop()
    private var lastReplayToken: Int = -1
    private var completedOnce: Boolean = false

    private val endCallback = object : Animatable2.AnimationCallback() {
        override fun onAnimationEnd(drawable: Drawable?) {
            completedOnce = true
        }
    }

    fun bind(drawable: AnimatedImageDrawable, crop: SquareCrop, replayToken: Int) {
        val drawableChanged = this.drawable !== drawable
        val replayRequested = !drawableChanged && lastReplayToken != replayToken
        if (drawableChanged) {
            release()
            this.drawable = drawable
            drawable.callback = this
            drawable.repeatCount = 0
            drawable.registerAnimationCallback(endCallback)
            completedOnce = false
            lastReplayToken = replayToken
            try { drawable.start() } catch (_: Exception) {}
        } else if (replayRequested) {
            lastReplayToken = replayToken
            completedOnce = false
            drawable.repeatCount = 0
            try {
                drawable.stop()
                drawable.start()
            } catch (_: Exception) {}
        }
        this.crop = crop
        invalidate()
    }

    fun release() {
        drawable?.let { old ->
            try { old.unregisterAnimationCallback(endCallback) } catch (_: Exception) {}
            if (old.callback === this) old.callback = null
            if (old.isRunning) try { old.stop() } catch (_: Exception) {}
        }
        drawable = null
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        val d = drawable ?: return
        if (width <= 0 || height <= 0) return
        val iw = d.intrinsicWidth.takeIf { it > 0 } ?: width
        val ih = d.intrinsicHeight.takeIf { it > 0 } ?: height
        val rect = crop.sourceRect(iw, ih)
        val srcEdge = rect.width.coerceAtLeast(1).toFloat()
        val dstEdge = min(width, height).toFloat()
        val scale = dstEdge / srcEdge
        val offsetX = (width - dstEdge) / 2f - rect.left * scale
        val offsetY = (height - dstEdge) / 2f - rect.top * scale

        canvas.save()
        canvas.clipRect(0f, 0f, width.toFloat(), height.toFloat())
        canvas.translate(offsetX, offsetY)
        canvas.scale(scale, scale)
        d.setBounds(0, 0, iw, ih)
        d.draw(canvas)
        canvas.restore()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        val d = drawable ?: return
        if (!d.isRunning) completedOnce = true
        if (d.isRunning) try { d.stop() } catch (_: Exception) {}
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val d = drawable ?: return
        if (!completedOnce && !d.isRunning) {
            try { d.start() } catch (_: Exception) {}
        }
    }
}

/**
 * AI 助手头像自定义 BottomSheet（在 AI 助手页面点击展开后的头像触发）：
 * - 支持选择静态图片或动图（GIF / 动态 WebP，动图播完暂停）；
 * - 支持双指缩放与拖动裁切；
 * - 不透明图片自动加正圆形边框；透明图片默认无边框且可切换；
 * - 内置纯本地运行的一键抠图功能（支持柔和 / 标准 / 强力三档与撤销原图）。
 */
@Composable
internal fun AssistantAvatarEditorSheet(
    currentAvatar: AssistantAvatar?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val app = BetterHrbustApp.instance
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberFloatingBottomSheetState(skipPartiallyExpanded = true)

    var picked by remember { mutableStateOf<PickedAvatarSource?>(null) }
    var mattedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var mattingStrength by remember { mutableStateOf(MattingStrength.BALANCED) }
    var mattingBusy by remember { mutableStateOf(false) }
    var savingBusy by remember { mutableStateOf(false) }
    var crop by remember { mutableStateOf(currentAvatar?.crop ?: SquareCrop()) }
    var borderForTransparent by remember {
        mutableStateOf(
            if (currentAvatar != null && currentAvatar.isTransparent) currentAvatar.showBorder else false
        )
    }
    var replayToken by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onDispose {
            picked?.tempFile?.delete()
        }
    }

    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (savingBusy || mattingBusy) return@rememberLauncherForActivityResult
        savingBusy = true
        scope.launch {
            try {
                val imported = withContext(Dispatchers.IO) { context.importPickedAvatar(uri) }
                picked?.tempFile?.delete()
                picked = imported
                mattedBitmap = null
                crop = SquareCrop()
                borderForTransparent = false
                replayToken++
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(
                    context,
                    "无法读取，仅支持 10 MB 内图片或 15 MB 内动图",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                savingBusy = false
            }
        }
    }

    // 当前用于预览/抠图的源图（优先使用本次新选媒体，其次使用当前已保存的自定义头像）
    val activePicked = picked
    val isEditingExistingStatic = activePicked == null && currentAvatar != null && !currentAvatar.isAnimated
    val isAnimated = activePicked?.isAnimated ?: (currentAvatar?.isAnimated == true)
    val baseBitmap: Bitmap? = activePicked?.bitmap ?: currentAvatar?.rawBitmap
    val displayBitmap: Bitmap? = mattedBitmap ?: baseBitmap
    val hasTransparent: Boolean = when {
        mattedBitmap != null -> true
        activePicked != null -> activePicked.isTransparent
        currentAvatar != null -> currentAvatar.isTransparent
        else -> true // 默认图标本身为透明插画
    }
    val hasEditableImage = displayBitmap != null
    val effectiveShowBorder = if (!hasEditableImage) false else if (!hasTransparent) true else borderForTransparent
    val canMatte = !isAnimated && baseBitmap != null && !savingBusy && !mattingBusy
    val hasUnsavedChanges = activePicked != null || mattedBitmap != null ||
        (currentAvatar != null && currentAvatar.isTransparent && borderForTransparent != currentAvatar.showBorder) ||
        (currentAvatar != null && currentAvatar.isAnimated && crop != currentAvatar.crop)

    fun runLocalMatting(strength: MattingStrength) {
        val target = baseBitmap ?: return
        if (mattingBusy || savingBusy) return
        mattingBusy = true
        mattingStrength = strength
        scope.launch {
            try {
                val result = LocalImageMatting.removeBackground(target, strength)
                if (result.alreadyTransparent) {
                    Toast.makeText(context, "已有透明背景", Toast.LENGTH_SHORT).show()
                } else {
                    mattedBitmap = result.bitmap
                    borderForTransparent = false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, "抠图失败，请重试", Toast.LENGTH_SHORT).show()
            } finally {
                mattingBusy = false
            }
        }
    }

    FloatingBottomSheet(
        onDismissRequest = { if (!savingBusy && !mattingBusy) onDismiss() },
        sheetState = sheetState
    ) {
        val topInset = LocalFloatingSheetTopInset.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(top = topInset, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "助手头像",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Text(
                    text = "支持图片与动图，动图播完暂停",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }

            // 预览区（透明棋盘底 + 实时圆形边框预览 + 双指缩放/拖动）
            val previewShape = if (effectiveShowBorder) CircleShape else RoundedCornerShape(24.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(204.dp)
                    .clip(previewShape)
                    .border(
                        width = if (effectiveShowBorder) 2.dp else 1.dp,
                        color = if (effectiveShowBorder) colors.outlineVariant else colors.outlineVariant.copy(alpha = 0.35f),
                        shape = previewShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                CheckerboardBackground(Modifier.fillMaxSize())

                if (activePicked != null && activePicked.isAnimated && activePicked.tempFile != null) {
                    AnimatedAvatarMedia(
                        file = activePicked.tempFile,
                        fallback = activePicked.bitmap.asImageBitmap(),
                        crop = crop,
                        replayToken = replayToken,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(activePicked) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val nextZoom = (crop.zoom * zoom).coerceIn(1f, 4f)
                                    val dx = -pan.x / size.width.coerceAtLeast(1)
                                    val dy = -pan.y / size.height.coerceAtLeast(1)
                                    crop = SquareCrop(
                                        zoom = nextZoom,
                                        x = (crop.x + dx).coerceIn(0f, 1f),
                                        y = (crop.y + dy).coerceIn(0f, 1f)
                                    )
                                }
                            }
                    )
                } else if (activePicked == null && currentAvatar != null && currentAvatar.isAnimated) {
                    AnimatedAvatarMedia(
                        file = currentAvatar.file,
                        fallback = currentAvatar.bitmap,
                        crop = crop,
                        replayToken = replayToken,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(currentAvatar) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val nextZoom = (crop.zoom * zoom).coerceIn(1f, 4f)
                                    val dx = -pan.x / size.width.coerceAtLeast(1)
                                    val dy = -pan.y / size.height.coerceAtLeast(1)
                                    crop = SquareCrop(
                                        zoom = nextZoom,
                                        x = (crop.x + dx).coerceIn(0f, 1f),
                                        y = (crop.y + dy).coerceIn(0f, 1f)
                                    )
                                }
                            }
                    )
                } else if (displayBitmap != null) {
                    val previewImage = remember(displayBitmap) { displayBitmap.asImageBitmap() }
                    val rect = crop.sourceRect(displayBitmap.width, displayBitmap.height)
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(displayBitmap) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val nextZoom = (crop.zoom * zoom).coerceIn(1f, 4f)
                                    val dx = -pan.x / size.width.coerceAtLeast(1)
                                    val dy = -pan.y / size.height.coerceAtLeast(1)
                                    crop = SquareCrop(
                                        zoom = nextZoom,
                                        x = (crop.x + dx).coerceIn(0f, 1f),
                                        y = (crop.y + dy).coerceIn(0f, 1f)
                                    )
                                }
                            }
                    ) {
                        drawImage(
                            image = previewImage,
                            srcOffset = IntOffset(rect.left, rect.top),
                            srcSize = IntSize(rect.width.coerceAtLeast(1), rect.height.coerceAtLeast(1)),
                            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                        )
                    }
                } else {
                    Image(
                        painter = painterResource(R.drawable.ic_ai_copilot),
                        contentDescription = "默认头像",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(132.dp)
                    )
                }

                if (isAnimated && !mattingBusy) {
                    Surface(
                        onClick = { replayToken++ },
                        shape = CircleShape,
                        color = colors.surface.copy(alpha = 0.84f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "重播动图",
                                modifier = Modifier.size(14.dp),
                                tint = colors.onSurface
                            )
                            Text("重播", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                if (mattingBusy) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.scrim.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LoadingIndicator(color = Color.White, modifier = Modifier.size(34.dp))
                            Text(
                                text = "抠图中…",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            // 缩放微调滑块
            if (hasEditableImage) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "缩放",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant
                        )
                        Text(
                            text = "${(crop.zoom * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    AppearanceSlider("缩放", crop.zoom, 1f..4f) { z ->
                        crop = crop.copy(zoom = z).clamped()
                    }
                }
            }

            // 操作按钮：等高单行，不换行
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                    enabled = !savingBusy && !mattingBusy,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Icon(Icons.Outlined.Image, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (hasEditableImage) "更换图片" else "选择图片",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!isAnimated && baseBitmap != null) {
                    if (mattedBitmap == null) {
                        FilledTonalButton(
                            onClick = { runLocalMatting(mattingStrength) },
                            enabled = canMatte,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.tertiaryContainer,
                                contentColor = colors.onTertiaryContainer
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Icon(Icons.Outlined.AutoFixHigh, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "抠图",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = { mattedBitmap = null },
                            enabled = !savingBusy && !mattingBusy,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Undo, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "原图",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 抠图强度调节（三等分等高胶囊，避免窄屏/大字号下按钮换行）
            if (mattedBitmap != null && !isAnimated && baseBitmap != null) {
                Surface(
                    shape = AppShapes.InnerCard,
                    color = colors.surfaceContainerHigh.copy(alpha = 0.72f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "强度",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MattingStrength.entries.forEach { level ->
                                val selected = level == mattingStrength
                                Surface(
                                    onClick = { if (!selected) runLocalMatting(level) },
                                    enabled = !mattingBusy && !savingBusy,
                                    shape = CircleShape,
                                    color = if (selected) colors.secondaryContainer else colors.surface.copy(alpha = 0.65f),
                                    contentColor = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .border(
                                            width = if (selected) 0.dp else 1.dp,
                                            color = if (selected) Color.Transparent else colors.outlineVariant.copy(alpha = 0.6f),
                                            shape = CircleShape
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (selected) {
                                            Icon(Icons.Rounded.Check, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        Text(
                                            text = level.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 边框规则卡片（不透明强制圆形边框；透明默认无边框可自由开关）
            if (hasEditableImage) {
                Surface(
                    shape = AppShapes.InnerCard,
                    color = colors.surfaceContainerHigh.copy(alpha = 0.78f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "圆形边框",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface
                            )
                            Text(
                                text = if (!hasTransparent) {
                                    "不透明图片自动显示边框"
                                } else {
                                    "透明背景默认无边框"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        LiquidGlassSwitch(
                            checked = effectiveShowBorder,
                            onCheckedChange = { if (hasTransparent) borderForTransparent = it },
                            enabled = hasTransparent && !savingBusy && !mattingBusy
                        )
                    }
                }
            }

            // 底部确认/恢复按钮栏（统一高度、单行不换行）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (currentAvatar != null) {
                    TextButton(
                        enabled = !savingBusy && !mattingBusy,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(44.dp),
                        onClick = {
                            savingBusy = true
                            scope.launch {
                                try {
                                    saveAssistantStaticImage(null)
                                    onDismiss()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    Toast.makeText(context, "恢复失败，请重试", Toast.LENGTH_SHORT).show()
                                } finally {
                                    savingBusy = false
                                }
                            }
                        }
                    ) {
                        Icon(Icons.Outlined.RestartAlt, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("恢复默认", maxLines = 1, softWrap = false)
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    enabled = !savingBusy && !mattingBusy,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(44.dp),
                    onClick = onDismiss
                ) {
                    Text("取消", maxLines = 1, softWrap = false)
                }
                Button(
                    enabled = hasEditableImage && (hasUnsavedChanges || isEditingExistingStatic) && !savingBusy && !mattingBusy,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                    modifier = Modifier.height(44.dp),
                    onClick = {
                        savingBusy = true
                        scope.launch {
                            try {
                                when {
                                    activePicked != null && activePicked.isAnimated && activePicked.tempFile != null -> {
                                        saveAssistantAnimatedFile(
                                            sourceFile = activePicked.tempFile,
                                            extension = activePicked.extension,
                                            isTransparent = activePicked.isTransparent,
                                            showBorderIfTransparent = borderForTransparent,
                                            crop = crop
                                        )
                                    }
                                    activePicked == null && currentAvatar != null && currentAvatar.isAnimated -> {
                                        saveAssistantAnimatedFile(
                                            sourceFile = currentAvatar.file,
                                            extension = currentAvatar.fileName.substringAfterLast('.', "gif"),
                                            isTransparent = currentAvatar.isTransparent,
                                            showBorderIfTransparent = borderForTransparent,
                                            crop = crop
                                        )
                                    }
                                    activePicked == null && mattedBitmap == null && crop == SquareCrop() && currentAvatar != null && !currentAvatar.isAnimated -> {
                                        app.preferencesManager.setAvatarBorder(borderForTransparent)
                                    }
                                    displayBitmap != null -> {
                                        val cropped = withContext(Dispatchers.Default) {
                                            cropSquareBitmap(displayBitmap, crop, AVATAR_EXPORT_EDGE)
                                        }
                                        saveAssistantStaticImage(
                                            image = cropped,
                                            showBorderIfTransparent = borderForTransparent
                                        )
                                    }
                                }
                                onDismiss()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                Toast.makeText(context, "保存失败，请重试", Toast.LENGTH_SHORT).show()
                            } finally {
                                savingBusy = false
                            }
                        }
                    }
                ) {
                    if (savingBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = colors.onPrimary
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text("保存", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/**
 * 自定义 AI 助手名称弹窗（点击 AI 助手面板中的名称胶囊触发）。
 */
@Composable
internal fun AssistantNameEditorDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var draft by remember(currentName) {
        mutableStateOf(if (currentName == DEFAULT_ASSISTANT_NAME) "" else currentName)
    }
    LiquidGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("助手名称") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= 24) draft = it },
                    singleLine = true,
                    placeholder = { Text(DEFAULT_ASSISTANT_NAME) },
                    supportingText = { Text("留空使用默认名称") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = {
            val dismiss = LocalLiquidGlassDialogDismiss.current
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (currentName != DEFAULT_ASSISTANT_NAME) {
                    TextButton(
                        modifier = Modifier.height(42.dp),
                        onClick = {
                            onSave("")
                            dismiss()
                        }
                    ) {
                        Text("恢复默认", maxLines = 1, softWrap = false)
                    }
                }
                TextButton(
                    modifier = Modifier.height(42.dp),
                    onClick = dismiss
                ) { Text("取消", maxLines = 1, softWrap = false) }
            }
        },
        confirmButton = {
            val dismiss = LocalLiquidGlassDialogDismiss.current
            Button(
                modifier = Modifier.height(42.dp),
                onClick = {
                    onSave(draft)
                    dismiss()
                }
            ) {
                Text("保存", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
private fun CheckerboardBackground(modifier: Modifier = Modifier) {
    val light = MaterialTheme.colorScheme.surfaceContainerLowest
    val dark = MaterialTheme.colorScheme.surfaceContainerHigh
    Canvas(modifier) {
        val cell = 12.dp.toPx().coerceAtLeast(8f)
        val cols = (size.width / cell).toInt() + 1
        val rows = (size.height / cell).toInt() + 1
        drawRect(light)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if ((r + c) % 2 == 1) {
                    drawRect(
                        color = dark,
                        topLeft = Offset(c * cell, r * cell),
                        size = Size(cell, cell)
                    )
                }
            }
        }
    }
}
