package com.glassous.betterhrbust.feature.dashboard

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize

/** 概览页封面类型：静态图 / 动图（GIF、动态 WebP） / 视频（MP4 等）。 */
internal enum class CoverKind(val key: String) {
    STATIC("STATIC"),
    ANIMATED("ANIMATED"),
    VIDEO("VIDEO");

    val isDynamic: Boolean get() = this != STATIC

    companion object {
        fun parse(raw: String?): CoverKind =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: STATIC

        fun fromFileName(name: String): CoverKind {
            val ext = name.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "gif", "webp" -> ANIMATED
                "mp4", "m4v", "mov", "webm", "3gp", "mkv" -> VIDEO
                else -> STATIC
            }
        }
    }
}

/** 动图 / 视频封面的播放方式。默认循环播放；静态图忽略该设置。 */
internal enum class CoverPlayback(val key: String, val label: String) {
    ONCE("ONCE", "播完停止"),
    LOOP("LOOP", "循环播放");

    companion object {
        fun parse(raw: String?): CoverPlayback =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: LOOP
    }
}

/** 动图 / 视频封面的裁切变换参数（持久化到 UserPreferences，概览页按当前画框重新适配）。 */
internal data class CoverCropSpec(
    val scale: Float,
    val originX: Float,
    val originY: Float,
    val frameWidth: Int,
    val frameHeight: Int
) {
    fun toCrop(): CoverCrop = CoverCrop(scale, Offset(originX, originY))
    fun toFrame(): IntSize = IntSize(frameWidth, frameHeight)

    fun encode(): String = "$scale,$originX,$originY,$frameWidth,$frameHeight"

    companion object {
        fun from(crop: CoverCrop, frame: IntSize): CoverCropSpec =
            CoverCropSpec(crop.scale, crop.origin.x, crop.origin.y, frame.width, frame.height)

        fun parse(raw: String?): CoverCropSpec? {
            val parts = raw?.split(',') ?: return null
            if (parts.size != 5) return null
            val scale = parts[0].trim().toFloatOrNull() ?: return null
            val originX = parts[1].trim().toFloatOrNull() ?: return null
            val originY = parts[2].trim().toFloatOrNull() ?: return null
            val frameWidth = parts[3].trim().toIntOrNull() ?: return null
            val frameHeight = parts[4].trim().toIntOrNull() ?: return null
            if (!scale.isFinite() || scale <= 0f || !originX.isFinite() || !originY.isFinite()) return null
            if (frameWidth <= 0 || frameHeight <= 0) return null
            return CoverCropSpec(scale, originX, originY, frameWidth, frameHeight)
        }
    }
}

/** 封面导入限制与格式判定（纯逻辑，便于单元测试）。 */
internal object CoverMediaPolicy {
    const val MAX_ANIMATED_BYTES = 30L * 1024L * 1024L
    const val MAX_VIDEO_BYTES = 100L * 1024L * 1024L
    const val MAX_VIDEO_DURATION_MS = 60_000L

    fun maxBytes(kind: CoverKind): Long? = when (kind) {
        CoverKind.ANIMATED -> MAX_ANIMATED_BYTES
        CoverKind.VIDEO -> MAX_VIDEO_BYTES
        CoverKind.STATIC -> null
    }

    /** 返回用户可见错误提示；合法时返回 null。 */
    fun validateSize(kind: CoverKind, bytes: Long): String? = when (kind) {
        CoverKind.ANIMATED -> if (bytes > MAX_ANIMATED_BYTES) "动图文件不能超过 30MB" else null
        CoverKind.VIDEO -> if (bytes > MAX_VIDEO_BYTES) "视频文件不能超过 100MB" else null
        CoverKind.STATIC -> null
    }

    fun validateVideoDuration(durationMs: Long?): String? =
        if (durationMs != null && durationMs > MAX_VIDEO_DURATION_MS) "视频时长不能超过 60 秒" else null

    fun kindFromMime(mime: String?, fileName: String?): CoverKind {
        val normalized = mime?.trim()?.lowercase().orEmpty()
        if (normalized.startsWith("video/")) return CoverKind.VIDEO
        if (normalized == "image/gif" || normalized == "image/webp") return CoverKind.ANIMATED
        if (normalized.startsWith("image/")) return CoverKind.STATIC
        return if (!fileName.isNullOrBlank()) CoverKind.fromFileName(fileName) else CoverKind.STATIC
    }

    fun extensionFor(mime: String?, sourceName: String?): String {
        val normalized = mime?.trim()?.lowercase().orEmpty()
        return when {
            normalized.contains("gif") -> "gif"
            normalized.contains("webp") -> "webp"
            normalized == "video/mp4" -> "mp4"
            normalized.contains("webm") -> "webm"
            normalized.contains("quicktime") -> "mov"
            normalized == "video/3gpp" -> "3gp"
            else -> {
                val ext = sourceName?.substringAfterLast('.', "")?.lowercase().orEmpty()
                if (ext.isNotEmpty() && ext.length <= 5 && ext.all { it.isLetterOrDigit() }) ext else "bin"
            }
        }
    }
}
