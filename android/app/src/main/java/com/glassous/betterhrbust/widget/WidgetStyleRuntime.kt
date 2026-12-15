package com.glassous.betterhrbust.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.glassous.betterhrbust.feature.dashboard.CoverKind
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

/**
 * 读取并裁切桌面小部件静态封面图：
 * - 仅静态图参与桌面小部件封面绘制；
 * - 按小部件目标宽高比与 [WidgetCoverTransform] 精确裁剪出图，长边上限 480px 以控制 RemoteViews Binder 事务体积；
 * - 可选圆角裁剪供 RemoteViews XML 布局直接使用。
 */
internal object WidgetCoverLoader {
    private const val PREVIEW_MAX_EDGE = 1280
    private const val WIDGET_MAX_EDGE = 480

    fun load(context: Context, fileName: String?, maxEdge: Int = PREVIEW_MAX_EDGE): Bitmap? {
        val name = fileName?.takeIf { it.isNotBlank() } ?: return null
        val file = File(context.filesDir, name)
        if (!file.exists() || !file.isFile) return null
        return runCatching { decodeImage(file, maxEdge) }.getOrNull()
    }

    fun loadCropped(
        context: Context,
        fileName: String?,
        aspectRatio: Float,
        transform: WidgetCoverTransform = WidgetCoverTransform.Default,
        cornerRadiusFraction: Float = 0f
    ): Bitmap? {
        val source = load(context, fileName, maxEdge = PREVIEW_MAX_EDGE) ?: return null
        return try {
            renderCropped(
                source = source,
                aspectRatio = aspectRatio,
                transform = transform,
                maxEdge = WIDGET_MAX_EDGE,
                cornerRadiusFraction = cornerRadiusFraction
            )
        } finally {
            source.recycle()
        }
    }

    fun renderCropped(
        source: Bitmap,
        aspectRatio: Float,
        transform: WidgetCoverTransform = WidgetCoverTransform.Default,
        maxEdge: Int = WIDGET_MAX_EDGE,
        cornerRadiusFraction: Float = 0f
    ): Bitmap {
        val safeRatio = if (aspectRatio.isFinite() && aspectRatio > 0.1f) aspectRatio.coerceIn(0.3f, 3.5f) else 1f
        val dstW: Int
        val dstH: Int
        if (safeRatio >= 1f) {
            dstW = maxEdge
            dstH = (maxEdge / safeRatio).roundToInt().coerceAtLeast(1)
        } else {
            dstH = maxEdge
            dstW = (maxEdge * safeRatio).roundToInt().coerceAtLeast(1)
        }
        val output = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        if (cornerRadiusFraction > 0f) {
            val radius = minOf(dstW, dstH) * cornerRadiusFraction
            val clipPath = Path().apply {
                addRoundRect(RectF(0f, 0f, dstW.toFloat(), dstH.toFloat()), radius, radius, Path.Direction.CW)
            }
            canvas.clipPath(clipPath)
        }
        val rect = transform.computeDrawRect(
            srcWidth = source.width.toFloat(),
            srcHeight = source.height.toFloat(),
            dstWidth = dstW.toFloat(),
            dstHeight = dstH.toFloat()
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, null, RectF(rect.left, rect.top, rect.right, rect.bottom), paint)
        return output
    }

    private fun decodeImage(file: File, maxEdge: Int): Bitmap? {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            val width = info.size.width
            val height = info.size.height
            if (width > 0 && height > 0) {
                val ratio = maxEdge.toFloat() / max(width, height)
                if (ratio < 1f) {
                    decoder.setTargetSize(
                        (width * ratio).roundToInt().coerceAtLeast(1),
                        (height * ratio).roundToInt().coerceAtLeast(1)
                    )
                }
            }
        }
    }
}

internal object WidgetStyleRuntime {
    /**
     * 运行期解析：读取单小部件覆盖与该形态的精调变换，检查静态封面文件，按需在 IO 线程裁剪封面；
     * 封面解码失败时安全降级（若启用了莫奈配色则保留莫奈配色，否则回退默认样式）。
     */
    suspend fun resolve(
        context: Context,
        widgetId: Int,
        styleContext: WidgetStyleContext,
        widgetKind: WidgetKind,
        aspectRatio: Float = widgetKind.defaultAspectRatio,
        supportsCover: Boolean = true,
        cornerRadiusFraction: Float = 0f
    ): ResolvedWidgetStyle {
        val override = WidgetStyleOverrideStore.get(context, widgetId)
        val coverFile = styleContext.coverFile?.takeIf { it.isNotBlank() }
        val coverFilePresent = coverFile?.let { File(context.filesDir, it).isFile } == true
        var decision = WidgetStyleResolver.resolve(
            WidgetStyleInput(
                globalMode = styleContext.globalMode,
                override = override,
                coverFilePresent = coverFilePresent,
                coverKind = styleContext.coverKind,
                coverSeed = styleContext.coverSeed,
                monetEnabled = styleContext.monetEnabled,
                supportsCover = supportsCover
            )
        )
        var coverBitmap: Bitmap? = null
        if (decision.showCover) {
            val transform = WidgetCoverTransformStore.get(context, widgetKind)
            coverBitmap = withContext(Dispatchers.IO) {
                WidgetCoverLoader.loadCropped(
                    context = context,
                    fileName = coverFile,
                    aspectRatio = aspectRatio,
                    transform = transform,
                    cornerRadiusFraction = cornerRadiusFraction
                )
            }
            if (coverBitmap == null) {
                val fallbackMode = WidgetStyleMode.fromFlags(useMonet = decision.useMonetPalette, useCover = false)
                decision = if (fallbackMode == WidgetStyleMode.DEFAULT) {
                    WidgetStyleDecision.Default
                } else {
                    decision.copy(effectiveMode = fallbackMode, showCover = false)
                }
            }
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
                coverKind = styleContext.coverKind,
                coverSeed = styleContext.coverSeed,
                monetEnabled = styleContext.monetEnabled,
                supportsCover = supportsCover
            )
        )
        if (decision.showCover && (coverBitmap == null || styleContext.coverKind != CoverKind.STATIC)) {
            val fallbackMode = WidgetStyleMode.fromFlags(useMonet = decision.useMonetPalette, useCover = false)
            decision = if (fallbackMode == WidgetStyleMode.DEFAULT) {
                WidgetStyleDecision.Default
            } else {
                decision.copy(effectiveMode = fallbackMode, showCover = false)
            }
        }
        var palette = WidgetPalette.fromSeed(decision.seed.takeIf { decision.useMonetPalette })
        if (decision.showCover && coverBitmap != null) palette = palette.forCover()
        return ResolvedWidgetStyle(decision, palette, if (decision.showCover) coverBitmap else null)
    }
}
