package com.glassous.betterhrbust.feature.dashboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.materialkolor.ktx.themeColors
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

internal class DashboardCoverStore(context: Context, private val prefs: UserPreferencesManager) {
    private val directory = context.filesDir
    private val resolver = context.contentResolver

    // ImageDecoder applies EXIF orientation before returning the software bitmap.
    private fun decode(source: ImageDecoder.Source): Bitmap =
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB))
            val size = info.size
            val ratio = 2560f / max(size.width, size.height)
            if (ratio < 1) decoder.setTargetSize(
                (size.width * ratio).roundToInt().coerceAtLeast(1),
                (size.height * ratio).roundToInt().coerceAtLeast(1)
            )
        }

    suspend fun open(uri: Uri) = withContext(Dispatchers.IO) {
        decode(ImageDecoder.createSource(resolver, uri))
    }

    suspend fun read(name: String) = withContext(Dispatchers.IO) {
        decode(ImageDecoder.createSource(File(directory, name)))
    }

    suspend fun remove(name: String) = withContext(Dispatchers.IO + NonCancellable) {
        prefs.clearCover(name)
        File(directory, name).delete()
    }

    suspend fun save(bitmap: Bitmap, crop: CoverCrop, frame: IntSize, monet: Boolean = false) = withContext(Dispatchers.IO) {
        val multiplier = minOf(1f / crop.scale, 2048f / max(frame.width, frame.height))
        val result = Bitmap.createBitmap(
            (frame.width * multiplier).roundToInt().coerceAtLeast(1),
            (frame.height * multiplier).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888
        )
        result.drawCover(bitmap, crop, frame)
        val seed = coverSeed(bitmap, crop, frame)
        val file = File(directory, "cover-${UUID.randomUUID()}.jpg")
        // Publish only a fully written, unique file. Readers keep the old name until DataStore commits.
        withContext(NonCancellable) {
            val old = try {
                file.outputStream().use { check(result.compress(Bitmap.CompressFormat.JPEG, 94, it)) }
                prefs.replaceCover(file.name, seed, monet)
            } catch (e: Exception) {
                file.delete()
                throw e
            }
            old?.let { File(directory, it).delete() }
            result
        }
    }
}

private fun Bitmap.drawCover(source: Bitmap, crop: CoverCrop, frame: IntSize) {
    val sx = width.toFloat() / frame.width
    val sy = height.toFloat() / frame.height
    Canvas(this).apply {
        drawColor(android.graphics.Color.BLACK)
        val left = crop.origin.x * sx
        val top = crop.origin.y * sy
        drawBitmap(source, null, RectF(left, top, left + source.width * crop.scale * sx,
            top + source.height * crop.scale * sy), Paint(Paint.FILTER_BITMAP_FLAG))
    }
}

// Use identical sampling for preview and commit without allocating a full-size preview crop.
internal fun coverSeed(source: Bitmap, crop: CoverCrop, frame: IntSize): Int {
    val thumb = Bitmap.createBitmap(112, 112, Bitmap.Config.ARGB_8888)
    thumb.drawCover(source, crop, frame)
    return thumb.asImageBitmap().themeColors(fallback = Color(0xFF6366F1), desired = 1).first().toArgb()
}
