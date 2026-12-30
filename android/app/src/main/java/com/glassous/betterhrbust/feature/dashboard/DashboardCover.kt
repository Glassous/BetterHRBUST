package com.glassous.betterhrbust.feature.dashboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.AnimatedImageDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.materialkolor.ktx.themeColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

// Coordinates are in preview pixels. The same transform drives the preview and saved image.
internal data class CoverCrop(val scale: Float, val origin: Offset) {
    fun transform(source: IntSize, frame: IntSize, focus: Offset, pan: Offset, zoom: Float): CoverCrop {
        val min = max(frame.width.toFloat() / source.width, frame.height.toFloat() / source.height)
        val next = (scale * zoom).coerceIn(min, min * 6)
        val point = focus + pan + (origin - focus) * (next / scale)
        return CoverCrop(next, Offset(
            point.x.coerceIn((frame.width - source.width * next).coerceAtMost(0f), 0f),
            point.y.coerceIn((frame.height - source.height * next).coerceAtMost(0f), 0f)
        ))
    }

    /**
     * 画框尺寸动态变化（例如拖动调整封面高度）时重新适配缩放与平移，
     * 保持原有画面中心点稳定且绝不露出黑边。
     */
    fun fitFrame(source: IntSize, oldFrame: IntSize, newFrame: IntSize): CoverCrop {
        if (source.width <= 0 || source.height <= 0 || newFrame.width <= 0 || newFrame.height <= 0) return this
        if (oldFrame.width <= 0 || oldFrame.height <= 0) return centered(source, newFrame)
        val oldCenter = Offset(oldFrame.width / 2f, oldFrame.height / 2f)
        val newCenter = Offset(newFrame.width / 2f, newFrame.height / 2f)
        val min = max(newFrame.width.toFloat() / source.width, newFrame.height.toFloat() / source.height)
        val nextScale = scale.coerceIn(min, min * 6)
        val sourceCenter = (oldCenter - origin) / scale
        val nextOrigin = newCenter - sourceCenter * nextScale
        return CoverCrop(
            scale = nextScale,
            origin = Offset(
                nextOrigin.x.coerceIn((newFrame.width - source.width * nextScale).coerceAtMost(0f), 0f),
                nextOrigin.y.coerceIn((newFrame.height - source.height * nextScale).coerceAtMost(0f), 0f)
            )
        )
    }

    companion object {
        fun centered(source: IntSize, frame: IntSize): CoverCrop {
            val scale = max(frame.width.toFloat() / source.width, frame.height.toFloat() / source.height)
            return CoverCrop(scale, Offset((frame.width - source.width * scale) / 2,
                (frame.height - source.height * scale) / 2))
        }
    }
}

internal val Bitmap.dimensions get() = IntSize(width, height)

/** 概览页封面媒体：静态图 / 动图 / 视频统一模型。 */
internal data class CoverMedia(
    val kind: CoverKind,
    /** 静态图本体，或动图 / 视频的首帧（用于裁切、取色、预览与节能模式回退）。 */
    val firstFrame: Bitmap,
    /** 动图 / 视频的源文件：编辑期间为缓存临时文件，保存后为 filesDir 内唯一文件。 */
    val file: File? = null,
    /** 仅动图：解码后的 AnimatedImageDrawable（API 30 原生支持）。 */
    val animated: AnimatedImageDrawable? = null,
    val playback: CoverPlayback = CoverPlayback.LOOP,
    /** 已保存的裁切变换参数（仅动图 / 视频使用；静态图裁切已烘焙进文件）。 */
    val crop: CoverCrop? = null,
    val frame: IntSize? = null,
    /** 媒体自身是否含透明通道像素（为 true 时概览页不填充遮挡底色，直接透出页面底色）。 */
    val isTransparent: Boolean = false
) {
    val sourceSize: IntSize get() = firstFrame.dimensions
}

internal fun Bitmap.hasTransparentPixels(): Boolean {
    if (!hasAlpha() || width <= 0 || height <= 0) return false
    val stepX = (width / 64).coerceAtLeast(1)
    val stepY = (height / 64).coerceAtLeast(1)
    var y = 0
    while (y < height) {
        var x = 0
        while (x < width) {
            if (android.graphics.Color.alpha(getPixel(x, y)) < 250) return true
            x += stepX
        }
        y += stepY
    }
    return android.graphics.Color.alpha(getPixel(0, 0)) < 250 ||
        android.graphics.Color.alpha(getPixel(width - 1, 0)) < 250 ||
        android.graphics.Color.alpha(getPixel(0, height - 1)) < 250 ||
        android.graphics.Color.alpha(getPixel(width - 1, height - 1)) < 250
}

/** 带用户可见提示的封面导入 / 解码异常。 */
internal class CoverImportException(message: String) : Exception(message)

internal class DashboardCoverStore(context: Context, private val prefs: UserPreferencesManager) {
    private val directory = context.filesDir
    private val cacheDirectory = context.cacheDir
    private val resolver = context.contentResolver

    private fun configureDecoder(decoder: ImageDecoder, size: IntSize) {
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        val ratio = 2560f / max(size.width, size.height)
        if (ratio < 1f) decoder.setTargetSize(
            (size.width * ratio).roundToInt().coerceAtLeast(1),
            (size.height * ratio).roundToInt().coerceAtLeast(1)
        )
    }

    // ImageDecoder applies EXIF orientation before returning the software bitmap.
    private fun decode(source: ImageDecoder.Source): Bitmap =
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            configureDecoder(decoder, IntSize(info.size.width, info.size.height))
        }

    private fun decodeAnimatedDrawable(file: File): AnimatedImageDrawable? {
        return try {
            val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
                configureDecoder(decoder, IntSize(info.size.width, info.size.height))
            }
            drawable as? AnimatedImageDrawable
        } catch (_: Exception) {
            null
        }
    }

    private fun scaleBitmapMax(source: Bitmap, maxEdge: Int): Bitmap {
        val longest = max(source.width, source.height)
        if (longest <= maxEdge) return source
        val ratio = maxEdge.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(
            source,
            (source.width * ratio).roundToInt().coerceAtLeast(1),
            (source.height * ratio).roundToInt().coerceAtLeast(1),
            true
        )
        if (scaled != source) source.recycle()
        return scaled
    }

    private fun queryCursor(uri: Uri, columns: Array<String>): android.database.Cursor? =
        runCatching { resolver.query(uri, columns, null, null, null) }.getOrNull()

    private fun querySize(uri: Uri): Long? = queryCursor(uri, arrayOf(OpenableColumns.SIZE))?.use { cursor ->
        if (cursor.moveToFirst()) {
            val index = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (index >= 0 && !cursor.isNull(index)) cursor.getLong(index) else null
        } else null
    }

    private fun queryDisplayName(uri: Uri): String? = queryCursor(uri, arrayOf(OpenableColumns.DISPLAY_NAME))?.use { cursor ->
        if (cursor.moveToFirst()) {
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && !cursor.isNull(index)) cursor.getString(index) else null
        } else null
    } ?: uri.lastPathSegment

    private suspend fun copyUriWithLimit(uri: Uri, kind: CoverKind, extension: String): File {
        val limit = CoverMediaPolicy.maxBytes(kind) ?: Long.MAX_VALUE
        querySize(uri)?.let { size ->
            CoverMediaPolicy.validateSize(kind, size)?.let { throw CoverImportException(it) }
        }
        val out = File(cacheDirectory, "cover-pick-${UUID.randomUUID()}.$extension")
        try {
            val input = resolver.openInputStream(uri) ?: throw CoverImportException("无法读取所选文件")
            input.use { ins ->
                out.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = ins.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > limit) {
                            throw CoverImportException(
                                CoverMediaPolicy.validateSize(kind, total) ?: "文件过大"
                            )
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            return out
        } catch (e: Exception) {
            out.delete()
            if (e is CancellationException || e is CoverImportException) throw e
            throw CoverImportException("无法读取所选文件")
        }
    }

    private suspend fun importVideo(uri: Uri, mime: String?, displayName: String?): CoverMedia {
        val extension = CoverMediaPolicy.extensionFor(mime, displayName).let { if (it == "bin") "mp4" else it }
        val temp = copyUriWithLimit(uri, CoverKind.VIDEO, extension)
        try {
            currentCoroutineContext().ensureActive()
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(temp.absolutePath)
                val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                CoverMediaPolicy.validateVideoDuration(duration)?.let { throw CoverImportException(it) }
                val frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0)
                    ?: throw CoverImportException("无法读取视频画面")
                val scaled = scaleBitmapMax(frame, 2560)
                return CoverMedia(
                    kind = CoverKind.VIDEO,
                    firstFrame = scaled,
                    file = temp,
                    isTransparent = scaled.hasTransparentPixels()
                )
            } finally {
                runCatching { retriever.release() }
            }
        } catch (e: Exception) {
            temp.delete()
            if (e is CancellationException || e is CoverImportException) throw e
            throw CoverImportException("无法解析所选视频")
        }
    }

    private suspend fun importAnimated(uri: Uri, mime: String?, displayName: String?): CoverMedia {
        val extension = CoverMediaPolicy.extensionFor(mime, displayName).let { if (it == "bin") "gif" else it }
        val temp = copyUriWithLimit(uri, CoverKind.ANIMATED, extension)
        try {
            currentCoroutineContext().ensureActive()
            val animated = decodeAnimatedDrawable(temp)
            if (animated != null) {
                val first = decode(ImageDecoder.createSource(temp))
                return CoverMedia(
                    kind = CoverKind.ANIMATED,
                    firstFrame = first,
                    file = temp,
                    animated = animated,
                    isTransparent = first.hasTransparentPixels()
                )
            }
            // 静态 WebP / 仅一帧的 GIF：回退为普通静态图。
            val bitmap = runCatching { decode(ImageDecoder.createSource(temp)) }.getOrNull()
                ?: runCatching { decode(ImageDecoder.createSource(resolver, uri)) }.getOrNull()
            temp.delete()
            if (bitmap == null) throw CoverImportException("无法解析所选图片")
            return CoverMedia(
                kind = CoverKind.STATIC,
                firstFrame = bitmap,
                isTransparent = bitmap.hasTransparentPixels()
            )
        } catch (e: Exception) {
            temp.delete()
            if (e is CancellationException || e is CoverImportException) throw e
            throw CoverImportException("无法解析所选动图")
        }
    }

    suspend fun open(uri: Uri): CoverMedia = loadOwnedCover(Dispatchers.IO, ::discardPending) {
        val mime = runCatching { resolver.getType(uri) }.getOrNull()
        val name = queryDisplayName(uri)
        when (CoverMediaPolicy.kindFromMime(mime, name)) {
            CoverKind.VIDEO -> importVideo(uri, mime, name)
            CoverKind.ANIMATED -> importAnimated(uri, mime, name)
            CoverKind.STATIC -> {
                val bitmap = try {
                    decode(ImageDecoder.createSource(resolver, uri))
                } catch (_: Exception) {
                    throw CoverImportException("无法解析所选图片")
                }
                CoverMedia(
                    kind = CoverKind.STATIC,
                    firstFrame = bitmap,
                    isTransparent = bitmap.hasTransparentPixels()
                )
            }
        }
    }

    /** 兼容旧调用：读取封面首帧 / 静态图。 */
    suspend fun read(name: String) = withContext(Dispatchers.IO) {
        decode(ImageDecoder.createSource(File(directory, name)))
    }

    /** 按持久化的封面类型读取完整媒体（动图保留动画、视频保留源文件）。 */
    suspend fun readCover(
        name: String,
        kind: CoverKind,
        playback: CoverPlayback = CoverPlayback.LOOP,
        cropSpec: CoverCropSpec? = null
    ): CoverMedia = withContext(Dispatchers.IO) {
        val file = File(directory, name)
        if (!file.exists()) throw CoverImportException("封面文件不存在")
        val crop = cropSpec?.toCrop()
        val frame = cropSpec?.toFrame()
        when (kind) {
            CoverKind.STATIC -> {
                val decoded = decode(ImageDecoder.createSource(file))
                CoverMedia(
                    kind = CoverKind.STATIC,
                    firstFrame = decoded,
                    isTransparent = decoded.hasTransparentPixels()
                )
            }
            CoverKind.ANIMATED -> {
                val animated = decodeAnimatedDrawable(file)
                    ?: throw CoverImportException("动图解码失败")
                val first = decode(ImageDecoder.createSource(file))
                CoverMedia(
                    kind = CoverKind.ANIMATED,
                    firstFrame = first,
                    file = file,
                    animated = animated,
                    playback = playback,
                    crop = crop,
                    frame = frame,
                    isTransparent = first.hasTransparentPixels()
                )
            }
            CoverKind.VIDEO -> {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(file.absolutePath)
                    val raw = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.getFrameAtTime(0)
                        ?: throw CoverImportException("视频首帧解码失败")
                    val scaled = scaleBitmapMax(raw, 2560)
                    CoverMedia(
                        kind = CoverKind.VIDEO,
                        firstFrame = scaled,
                        file = file,
                        playback = playback,
                        crop = crop,
                        frame = frame,
                        isTransparent = scaled.hasTransparentPixels()
                    )
                } finally {
                    runCatching { retriever.release() }
                }
            }
        }
    }

    suspend fun remove(name: String) = withContext(Dispatchers.IO + NonCancellable) {
        prefs.clearCover(name)
        File(directory, name).delete()
    }

    /** 清理编辑期临时文件（不触碰已保存的文件）。 */
    fun discardPending(media: CoverMedia?) {
        val file = media?.file ?: return
        runCatching {
            if (file.parentFile?.canonicalPath == cacheDirectory.canonicalPath) file.delete()
        }
    }

    suspend fun save(bitmap: Bitmap, crop: CoverCrop, frame: IntSize, monet: Boolean = false) = withContext(Dispatchers.IO) {
        val multiplier = minOf(1f / crop.scale, 2048f / max(frame.width, frame.height))
        val result = Bitmap.createBitmap(
            (frame.width * multiplier).roundToInt().coerceAtLeast(1),
            (frame.height * multiplier).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888
        )
        val sourceTransparent = bitmap.hasTransparentPixels()
        result.drawCover(bitmap, crop, frame, fillBlack = !sourceTransparent)
        val transparent = sourceTransparent && result.hasTransparentPixels()
        val seed = coverSeed(bitmap, crop, frame, fillBlack = !sourceTransparent)
        val ext = if (transparent) "png" else "jpg"
        val file = File(directory, "cover-${UUID.randomUUID()}.$ext")
        // Publish only a fully written, unique file. Readers keep the old name until DataStore commits.
        withContext(NonCancellable) {
            val old = try {
                file.outputStream().use {
                    val format = if (transparent) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                    val quality = if (transparent) 100 else 94
                    check(result.compress(format, quality, it))
                }
                prefs.replaceCover(file.name, seed, monet)
            } catch (e: Exception) {
                file.delete()
                throw e
            }
            old?.let { File(directory, it).delete() }
            result
        }
    }

    /**
     * 保存编辑器内容：
     * - 静态图：不透明图烘焙 JPEG，含透明区域图保留 PNG 透明通道；
     * - 动图 / 视频：保留原始媒体文件（filesDir 唯一文件名），持久化类型 / 播放方式 / 裁切参数，
     *   并以首帧计算并保存封面种子（用于莫奈取色）。
     */
    suspend fun saveMedia(
        media: CoverMedia,
        crop: CoverCrop,
        frame: IntSize,
        monet: Boolean,
        playback: CoverPlayback = media.playback
    ): CoverMedia = withContext(Dispatchers.IO) {
        if (media.kind == CoverKind.STATIC) {
            val saved = save(media.firstFrame, crop, frame, monet)
            return@withContext CoverMedia(
                kind = CoverKind.STATIC,
                firstFrame = saved,
                isTransparent = media.isTransparent && saved.hasTransparentPixels()
            )
        }
        val sourceFile = media.file?.takeIf { it.exists() }
            ?: throw CoverImportException("封面源文件已丢失")
        val seed = coverSeed(media.firstFrame, crop, frame)
        val extension = sourceFile.extension.ifBlank {
            if (media.kind == CoverKind.VIDEO) "mp4" else "gif"
        }
        val target = File(directory, "cover-${UUID.randomUUID()}.$extension")
        val tmp = File(directory, "${target.name}.tmp")
        val cropEncoded = CoverCropSpec.from(crop, frame).encode()
        withContext(NonCancellable) {
            try {
                sourceFile.inputStream().use { input ->
                    tmp.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
                }
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                val old = prefs.replaceCover(
                    file = target.name,
                    seed = seed,
                    monet = monet,
                    kind = media.kind.key,
                    playback = playback.key,
                    crop = cropEncoded
                )
                old?.let { if (it != target.name) File(directory, it).delete() }
            } catch (e: Exception) {
                tmp.delete()
                target.delete()
                throw e
            }
        }
        discardPending(media)
        media.copy(file = target, playback = playback, crop = crop, frame = frame)
    }
}

private fun Bitmap.drawCover(source: Bitmap, crop: CoverCrop, frame: IntSize, fillBlack: Boolean = true) {
    val sx = width.toFloat() / frame.width
    val sy = height.toFloat() / frame.height
    Canvas(this).apply {
        if (fillBlack) drawColor(android.graphics.Color.BLACK)
        val left = crop.origin.x * sx
        val top = crop.origin.y * sy
        drawBitmap(source, null, RectF(left, top, left + source.width * crop.scale * sx,
            top + source.height * crop.scale * sy), Paint(Paint.FILTER_BITMAP_FLAG))
    }
}

// Use identical sampling for preview and commit without allocating a full-size preview crop.
internal fun coverSeed(source: Bitmap, crop: CoverCrop, frame: IntSize, fillBlack: Boolean = !source.hasTransparentPixels()): Int {
    val thumb = Bitmap.createBitmap(112, 112, Bitmap.Config.ARGB_8888)
    thumb.drawCover(source, crop, frame, fillBlack = fillBlack)
    return thumb.asImageBitmap().themeColors(fallback = Color(0xFF6366F1), desired = 1).first().toArgb()
}
