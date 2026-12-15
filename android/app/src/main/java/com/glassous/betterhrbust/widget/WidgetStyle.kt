package com.glassous.betterhrbust.widget

import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.feature.dashboard.CoverKind
import kotlin.math.max

/** 5 种桌面课表小部件形态。 */
internal enum class WidgetKind(
    val key: String,
    val label: String,
    val shortLabel: String,
    val defaultAspectRatio: Float
) {
    WEEK("WEEK", "周视图（4×4）", "周视图", 1.0f),
    DAY_WIDE("DAY_WIDE", "日视图（4×4）", "日视图 4×4", 1.0f),
    DAY_NARROW("DAY_NARROW", "日视图（2×3）", "日视图 2×3", 0.68f),
    LESSON("LESSON", "课视图（2×2 / 4×2）", "课视图", 2.0f),
    DUAL_DAY("DUAL_DAY", "双日课表", "双日课表", 1.38f);

    companion object {
        fun parse(raw: String?): WidgetKind =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: WEEK
    }
}

/**
 * 桌面课表小部件全局样式模式（持久化键为 [key]）。
 *
 * 将「莫奈配色」与「封面图」拆分为可独立 / 同时开启的两项：
 * - [DEFAULT]：默认样式（不开启莫奈、不显示封面）
 * - [MONET]：仅莫奈配色
 * - [COVER_ONLY]：仅封面图（使用默认配色 + 封面背景）
 * - [COVER_AND_MONET]：莫奈配色 + 封面图
 */
internal enum class WidgetStyleMode(
    val key: String,
    val label: String,
    val description: String,
    val useMonet: Boolean,
    val useCover: Boolean
) {
    DEFAULT(
        key = "DEFAULT",
        label = "默认样式",
        description = "保持应用默认配色与纯净底板，忽略封面与莫奈配色",
        useMonet = false,
        useCover = false
    ),
    MONET(
        key = "MONET",
        label = "莫奈配色",
        description = "提取当前封面的莫奈主题色同步小部件配色",
        useMonet = true,
        useCover = false
    ),
    COVER_ONLY(
        key = "COVER_ONLY",
        label = "封面图",
        description = "在小部件中显示当前静态封面图，保留默认配色",
        useMonet = false,
        useCover = true
    ),
    COVER_AND_MONET(
        key = "COVER",
        label = "莫奈配色 + 封面图",
        description = "同时启用封面的莫奈主题色与全区域分层封面背景",
        useMonet = true,
        useCover = true
    );

    companion object {
        fun parse(raw: String?): WidgetStyleMode =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: DEFAULT

        fun fromFlags(useMonet: Boolean, useCover: Boolean): WidgetStyleMode = when {
            useMonet && useCover -> COVER_AND_MONET
            useMonet -> MONET
            useCover -> COVER_ONLY
            else -> DEFAULT
        }
    }
}

/** 单个小部件的样式覆盖：默认跟随全局，也可单独指定。 */
internal enum class WidgetStyleOverride(val key: String, val label: String) {
    FOLLOW_GLOBAL("GLOBAL", "跟随全局"),
    DEFAULT("DEFAULT", "默认样式"),
    MONET("MONET", "仅莫奈配色"),
    COVER_ONLY("COVER_ONLY", "仅封面图"),
    COVER_AND_MONET("COVER", "莫奈配色 + 封面图");

    fun toMode(): WidgetStyleMode? = when (this) {
        FOLLOW_GLOBAL -> null
        DEFAULT -> WidgetStyleMode.DEFAULT
        MONET -> WidgetStyleMode.MONET
        COVER_ONLY -> WidgetStyleMode.COVER_ONLY
        COVER_AND_MONET -> WidgetStyleMode.COVER_AND_MONET
    }

    companion object {
        fun parse(raw: String?): WidgetStyleOverride =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: FOLLOW_GLOBAL
    }
}

/**
 * 帧无关的归一化小部件封面变换：
 * - [scale]：相对 CenterCrop 基准的缩放倍率（`1f..4f`）；
 * - [offsetX] / [offsetY]：相对可平移余量的归一化偏移（`-1f..1f`），保证任意尺寸与比例的小部件均绝不露黑边。
 */
internal data class WidgetCoverTransform(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
) {
    data class DrawRect(
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float
    ) {
        val right: Float get() = left + width
        val bottom: Float get() = top + height
    }

    fun clamped(): WidgetCoverTransform = WidgetCoverTransform(
        scale = if (scale.isFinite()) scale.coerceIn(MIN_SCALE, MAX_SCALE) else 1f,
        offsetX = if (offsetX.isFinite()) offsetX.coerceIn(-1f, 1f) else 0f,
        offsetY = if (offsetY.isFinite()) offsetY.coerceIn(-1f, 1f) else 0f
    )

    val isDefault: Boolean
        get() = kotlin.math.abs(scale - 1f) < 0.005f &&
            kotlin.math.abs(offsetX) < 0.005f &&
            kotlin.math.abs(offsetY) < 0.005f

    /** 计算在目标画框 `(dstWidth, dstHeight)` 中绘制源图 `(srcWidth, srcHeight)` 的精确矩形（严格覆盖画框）。 */
    fun computeDrawRect(srcWidth: Float, srcHeight: Float, dstWidth: Float, dstHeight: Float): DrawRect {
        if (srcWidth <= 0f || srcHeight <= 0f || dstWidth <= 0f || dstHeight <= 0f) {
            return DrawRect(0f, 0f, dstWidth.coerceAtLeast(0f), dstHeight.coerceAtLeast(0f))
        }
        val safe = clamped()
        val baseScale = max(dstWidth / srcWidth, dstHeight / srcHeight)
        val actualScale = baseScale * safe.scale
        val scaledW = srcWidth * actualScale
        val scaledH = srcHeight * actualScale
        val maxPanX = ((scaledW - dstWidth) / 2f).coerceAtLeast(0f)
        val maxPanY = ((scaledH - dstHeight) / 2f).coerceAtLeast(0f)
        val left = (dstWidth - scaledW) / 2f + safe.offsetX * maxPanX
        val top = (dstHeight - scaledH) / 2f + safe.offsetY * maxPanY
        return DrawRect(left = left, top = top, width = scaledW, height = scaledH)
    }

    /** 根据手势增量（像素级平移 `panX/panY` 与缩放倍率 `zoom`）生成新的归一化变换。 */
    fun applyGesture(
        srcWidth: Float,
        srcHeight: Float,
        dstWidth: Float,
        dstHeight: Float,
        panX: Float,
        panY: Float,
        zoom: Float
    ): WidgetCoverTransform {
        if (srcWidth <= 0f || srcHeight <= 0f || dstWidth <= 0f || dstHeight <= 0f) return clamped()
        val current = clamped()
        val oldRect = current.computeDrawRect(srcWidth, srcHeight, dstWidth, dstHeight)
        val nextScale = (current.scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
        val baseScale = max(dstWidth / srcWidth, dstHeight / srcHeight)
        val nextActualScale = baseScale * nextScale
        val nextW = srcWidth * nextActualScale
        val nextH = srcHeight * nextActualScale
        val ratio = if (oldRect.width > 0f) nextW / oldRect.width else 1f
        val cx = dstWidth / 2f
        val cy = dstHeight / 2f
        val nextLeft = cx + panX + (oldRect.left - cx) * ratio
        val nextTop = cy + panY + (oldRect.top - cy) * ratio
        val maxPanX = ((nextW - dstWidth) / 2f).coerceAtLeast(0f)
        val maxPanY = ((nextH - dstHeight) / 2f).coerceAtLeast(0f)
        val nextOffsetX = if (maxPanX > 0.5f) {
            ((nextLeft - (dstWidth - nextW) / 2f) / maxPanX).coerceIn(-1f, 1f)
        } else 0f
        val nextOffsetY = if (maxPanY > 0.5f) {
            ((nextTop - (dstHeight - nextH) / 2f) / maxPanY).coerceIn(-1f, 1f)
        } else 0f
        return WidgetCoverTransform(nextScale, nextOffsetX, nextOffsetY).clamped()
    }

    fun encode(): String {
        val safe = clamped()
        return "${safe.scale},${safe.offsetX},${safe.offsetY}"
    }

    companion object {
        const val MIN_SCALE = 1f
        const val MAX_SCALE = 4f
        val Default = WidgetCoverTransform()

        fun parse(raw: String?): WidgetCoverTransform {
            val parts = raw?.split(',') ?: return Default
            if (parts.size != 3) return Default
            val s = parts[0].trim().toFloatOrNull() ?: return Default
            val x = parts[1].trim().toFloatOrNull() ?: return Default
            val y = parts[2].trim().toFloatOrNull() ?: return Default
            return WidgetCoverTransform(s, x, y).clamped()
        }
    }
}

/** 与小部件样式相关的持久化偏好快照。 */
internal data class WidgetStyleContext(
    val globalMode: WidgetStyleMode = WidgetStyleMode.DEFAULT,
    val coverSeed: Int? = null,
    val monetEnabled: Boolean = false,
    val coverFile: String? = null,
    val coverKind: CoverKind = CoverKind.STATIC
) {
    /** 仅静态图片支持作为小部件封面图；视频与动图不支持。 */
    val supportsStaticCover: Boolean
        get() = !coverFile.isNullOrBlank() && coverKind == CoverKind.STATIC
}

/** 样式解析输入（纯逻辑）。 */
internal data class WidgetStyleInput(
    val globalMode: WidgetStyleMode = WidgetStyleMode.DEFAULT,
    val override: WidgetStyleOverride? = null,
    val coverFilePresent: Boolean = false,
    val coverKind: CoverKind = CoverKind.STATIC,
    val coverSeed: Int? = null,
    val monetEnabled: Boolean = false,
    val supportsCover: Boolean = true
)

/** 样式决策结果：是否启用莫奈配色、是否绘制封面、使用的种子色。 */
internal data class WidgetStyleDecision(
    val effectiveMode: WidgetStyleMode,
    val useMonetPalette: Boolean,
    val showCover: Boolean,
    val seed: Int?
) {
    val isDefaultStyle: Boolean get() = effectiveMode == WidgetStyleMode.DEFAULT

    companion object {
        val Default = WidgetStyleDecision(
            effectiveMode = WidgetStyleMode.DEFAULT,
            useMonetPalette = false,
            showCover = false,
            seed = null
        )
    }
}

internal object WidgetStyleResolver {
    /**
     * 样式应用规则：
     * - 未设置封面（`coverFilePresent == false`）时无任何可自定义依据，统一回退默认样式；
     * - 莫奈配色与封面图相互独立：
     *   · 勾选莫奈配色且存在 `coverSeed` 时启用莫奈配色；
     *   · 勾选封面图且封面为静态图片（`CoverKind.STATIC`）且 `supportsCover == true` 时绘制封面；
     *   · 视频 / 动图封面不支持作为小部件背景，自动关闭 `showCover`（若同时勾选了莫奈配色则保留莫奈配色，否则回退默认）；
     * - 单小部件覆盖优先于全局模式。
     */
    fun resolve(input: WidgetStyleInput): WidgetStyleDecision {
        val overrideMode = input.override
            ?.takeIf { it != WidgetStyleOverride.FOLLOW_GLOBAL }
            ?.toMode()
        val requested = overrideMode ?: input.globalMode
        if (requested == WidgetStyleMode.DEFAULT || !input.coverFilePresent) {
            return WidgetStyleDecision.Default
        }
        val canUseMonet = requested.useMonet && input.coverSeed != null
        val canShowCover = requested.useCover &&
            input.supportsCover &&
            input.coverKind == CoverKind.STATIC
        val effective = WidgetStyleMode.fromFlags(useMonet = canUseMonet, useCover = canShowCover)
        if (effective == WidgetStyleMode.DEFAULT) return WidgetStyleDecision.Default
        return WidgetStyleDecision(
            effectiveMode = effective,
            useMonetPalette = canUseMonet,
            showCover = canShowCover,
            seed = input.coverSeed.takeIf { canUseMonet }
        )
    }
}

internal fun AppPreferences.toWidgetStyleContext(): WidgetStyleContext = WidgetStyleContext(
    globalMode = WidgetStyleMode.parse(widgetStyleMode),
    coverSeed = coverSeed,
    monetEnabled = monetEnabled,
    coverFile = coverFile,
    coverKind = if (coverFile.isNullOrBlank()) {
        CoverKind.STATIC
    } else {
        CoverKind.parse(coverKind).takeIf { coverKind.isNotBlank() } ?: CoverKind.fromFileName(coverFile)
    }
)
