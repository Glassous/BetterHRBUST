package com.glassous.betterhrbust.widget

import com.glassous.betterhrbust.core.datastore.AppPreferences

/** 桌面课表小部件全局样式模式（持久化键为 [key]）。 */
internal enum class WidgetStyleMode(
    val key: String,
    val label: String,
    val description: String
) {
    DEFAULT("DEFAULT", "默认样式", "保持现有小部件外观，忽略封面与莫奈配色"),
    MONET("MONET", "仅同步莫奈配色", "使用当前封面的莫奈取色同步小部件配色"),
    COVER_AND_MONET("COVER", "同步封面和配色", "在莫奈配色基础上，在空间足够的小部件上显示封面");

    companion object {
        fun parse(raw: String?): WidgetStyleMode =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: DEFAULT
    }
}

/** 单个小部件的样式覆盖：默认跟随全局，也可单独指定。 */
internal enum class WidgetStyleOverride(val key: String, val label: String) {
    FOLLOW_GLOBAL("GLOBAL", "跟随全局"),
    DEFAULT("DEFAULT", "默认样式"),
    MONET("MONET", "仅同步莫奈配色"),
    COVER_AND_MONET("COVER", "同步封面和配色");

    fun toMode(): WidgetStyleMode? = when (this) {
        FOLLOW_GLOBAL -> null
        DEFAULT -> WidgetStyleMode.DEFAULT
        MONET -> WidgetStyleMode.MONET
        COVER_AND_MONET -> WidgetStyleMode.COVER_AND_MONET
    }

    companion object {
        fun parse(raw: String?): WidgetStyleOverride =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: FOLLOW_GLOBAL
    }
}

/** 与小部件样式相关的持久化偏好快照。 */
internal data class WidgetStyleContext(
    val globalMode: WidgetStyleMode = WidgetStyleMode.DEFAULT,
    val coverSeed: Int? = null,
    val monetEnabled: Boolean = false,
    val coverFile: String? = null
)

/** 样式解析输入（纯逻辑）。 */
internal data class WidgetStyleInput(
    val globalMode: WidgetStyleMode = WidgetStyleMode.DEFAULT,
    val override: WidgetStyleOverride? = null,
    val coverFilePresent: Boolean = false,
    val coverSeed: Int? = null,
    val monetEnabled: Boolean = false,
    val supportsCover: Boolean = false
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
     * - 默认样式：忽略封面 / 莫奈；
     * - 仅同步莫奈配色：需要封面存在且莫奈开启，否则回退默认；
     * - 同步封面和配色：未设置封面（文件不存在 / 解码失败由调用方判定）时回退默认样式；
     *   有封面时在支持封面的尺寸绘制封面，配色按莫奈开关同步；
     * - 单小部件覆盖优先于全局模式。
     */
    fun resolve(input: WidgetStyleInput): WidgetStyleDecision {
        val overrideMode = input.override
            ?.takeIf { it != WidgetStyleOverride.FOLLOW_GLOBAL }
            ?.toMode()
        val requested = overrideMode ?: input.globalMode
        if (requested == WidgetStyleMode.DEFAULT) return WidgetStyleDecision.Default
        val seed = input.coverSeed?.takeIf { input.monetEnabled && input.coverFilePresent }
        return when (requested) {
            WidgetStyleMode.DEFAULT -> WidgetStyleDecision.Default
            WidgetStyleMode.MONET -> if (seed != null) {
                WidgetStyleDecision(
                    effectiveMode = WidgetStyleMode.MONET,
                    useMonetPalette = true,
                    showCover = false,
                    seed = seed
                )
            } else {
                WidgetStyleDecision.Default
            }
            WidgetStyleMode.COVER_AND_MONET -> if (!input.coverFilePresent) {
                WidgetStyleDecision.Default
            } else {
                WidgetStyleDecision(
                    effectiveMode = WidgetStyleMode.COVER_AND_MONET,
                    useMonetPalette = seed != null,
                    showCover = input.supportsCover,
                    seed = seed
                )
            }
        }
    }
}

internal fun AppPreferences.toWidgetStyleContext(): WidgetStyleContext = WidgetStyleContext(
    globalMode = WidgetStyleMode.parse(widgetStyleMode),
    coverSeed = coverSeed,
    monetEnabled = monetEnabled,
    coverFile = coverFile
)
