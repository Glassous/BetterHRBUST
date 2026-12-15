package com.glassous.betterhrbust.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

internal data class ResolvedWidgetStyle(
    val decision: WidgetStyleDecision,
    val palette: WidgetPalette,
    val cover: Bitmap?
)

/** 读取封面文件（静态图 / 动图取首帧 / 视频取首帧），按最大边 400px 降采样避免 RemoteViews 事务过大。 */
internal object WidgetCoverLoader {
    private const val MAX_EDGE = 400

    fun load(context: Context, fileName: String?): Bitmap? {
        val name = fileName?.takeIf { it.isNotBlank() } ?: return null
        val file = File(context.filesDir, name)
        if (!file.exists() || !file.isFile) return null
        return runCatching { decodeImage(file) }.getOrNull()
            ?: runCatching { decodeVideoFrame(file) }.getOrNull()
    }

    private fun decodeImage(file: File): Bitmap? {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            val width = info.size.width
            val height = info.size.height
            if (width > 0 && height > 0) {
                val ratio = MAX_EDGE.toFloat() / max(width, height)
                if (ratio < 1f) {
                    decoder.setTargetSize(
                        (width * ratio).roundToInt().coerceAtLeast(1),
                        (height * ratio).roundToInt().coerceAtLeast(1)
                    )
                }
            }
        }
    }

    private fun decodeVideoFrame(file: File): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val raw = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0)
                ?: return null
            val longest = max(raw.width, raw.height)
            if (longest <= MAX_EDGE) raw else {
                val ratio = MAX_EDGE.toFloat() / longest
                val scaled = Bitmap.createScaledBitmap(
                    raw,
                    (raw.width * ratio).roundToInt().coerceAtLeast(1),
                    (raw.height * ratio).roundToInt().coerceAtLeast(1),
                    true
                )
                if (scaled !== raw) raw.recycle()
                scaled
            }
        } finally {
            runCatching { retriever.release() }
        }
    }
}

internal object WidgetStyleRuntime {
    /**
     * 运行期解析：读取单小部件覆盖、检查封面文件是否存在，必要时在 IO 线程解码封面；
     * 封面解码失败时按要求整体回退默认样式。
     */
    suspend fun resolve(
        context: Context,
        widgetId: Int,
        styleContext: WidgetStyleContext,
        supportsCover: Boolean
    ): ResolvedWidgetStyle {
        val override = WidgetStyleOverrideStore.get(context, widgetId)
        val coverFile = styleContext.coverFile?.takeIf { it.isNotBlank() }
        val coverFilePresent = coverFile?.let { File(context.filesDir, it).isFile } == true
        var decision = WidgetStyleResolver.resolve(
            WidgetStyleInput(
                globalMode = styleContext.globalMode,
                override = override,
                coverFilePresent = coverFilePresent,
                coverSeed = styleContext.coverSeed,
                monetEnabled = styleContext.monetEnabled,
                supportsCover = supportsCover
            )
        )
        var coverBitmap: Bitmap? = null
        if (decision.showCover) {
            coverBitmap = withContext(Dispatchers.IO) {
                WidgetCoverLoader.load(context, coverFile)
            }
            if (coverBitmap == null) decision = WidgetStyleDecision.Default
        }
        var palette = WidgetPalette.fromSeed(decision.seed.takeIf { decision.useMonetPalette })
        if (decision.showCover && coverBitmap != null) palette = palette.forCover()
        return ResolvedWidgetStyle(decision, palette, if (decision.showCover) coverBitmap else null)
    }

    /** 设置页预览：按草稿全局模式即时解析（不写入偏好）。 */
    fun resolvePreview(
        styleContext: WidgetStyleContext,
        globalMode: WidgetStyleMode,
        supportsCover: Boolean,
        coverFilePresent: Boolean,
        coverBitmap: Bitmap?
    ): ResolvedWidgetStyle {
        var decision = WidgetStyleResolver.resolve(
            WidgetStyleInput(
                globalMode = globalMode,
                override = null,
                coverFilePresent = coverFilePresent,
                coverSeed = styleContext.coverSeed,
                monetEnabled = styleContext.monetEnabled,
                supportsCover = supportsCover
            )
        )
        if (decision.showCover && coverBitmap == null) decision = WidgetStyleDecision.Default
        var palette = WidgetPalette.fromSeed(decision.seed.takeIf { decision.useMonetPalette })
        if (decision.showCover && coverBitmap != null) palette = palette.forCover()
        return ResolvedWidgetStyle(decision, palette, if (decision.showCover) coverBitmap else null)
    }
}
