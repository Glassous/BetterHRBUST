package com.glassous.betterhrbust.feature.dashboard

import kotlin.math.abs

/**
 * 概览页顶部视觉区下方可自定义排序的全部卡片标识。
 *
 * 枚举声明顺序即默认顺序；[key] 用于持久化与 `LazyVerticalStaggeredGrid` 稳定键，请勿随意改动。
 */
internal enum class DashboardCardId(val key: String) {
    GPA("gpa_bento"),
    WEEK("week_bento"),
    EXAM("exam_bento"),
    PORTAL("portal_bento"),
    CLASSROOM("classroom_bento"),
    CREDITS("credits_bento"),
    TEACHING_PROCESS("teaching_process_bento"),
    MORE_TOOLS("more_tools_bento"),
    SCORES("scores_bento"),
    NEKOHUB("nekohub_bento"),
    NOTICE("notice_bento"),
    CAMPUS_SERVICES("campus_services_bento");

    companion object {
        val DefaultOrder: List<DashboardCardId> = entries.toList()
        private val byKey: Map<String, DashboardCardId> = entries.associateBy { it.key }

        /**
         * 解析持久化顺序字符串：
         * - 保留合法且不重复的卡片顺序；
         * - 忽略未知或废弃 key；
         * - 缺失的新增卡片按 [DefaultOrder] 顺序追加至末尾。
         */
        fun parseOrder(raw: String?): List<DashboardCardId> {
            if (raw.isNullOrBlank()) return DefaultOrder
            val parsed = ArrayList<DashboardCardId>(entries.size)
            val seen = HashSet<DashboardCardId>(entries.size)
            raw.split(',').forEach { token ->
                val id = byKey[token.trim()]
                if (id != null && seen.add(id)) {
                    parsed.add(id)
                }
            }
            DefaultOrder.forEach { id ->
                if (seen.add(id)) parsed.add(id)
            }
            return parsed
        }

        fun serializeOrder(order: List<DashboardCardId>): String =
            order.distinct().joinToString(",") { it.key }

        /**
         * 将 [fromKey] 移动到 [toKey] 所在位置（返回新列表；任一键无效或相同时返回原列表）。
         */
        fun moveByKey(order: List<DashboardCardId>, fromKey: String, toKey: String): List<DashboardCardId> {
            if (fromKey == toKey) return order
            val fromIdx = order.indexOfFirst { it.key == fromKey }
            val toIdx = order.indexOfFirst { it.key == toKey }
            if (fromIdx < 0 || toIdx < 0 || fromIdx == toIdx) return order
            val mutable = order.toMutableList()
            val moved = mutable.removeAt(fromIdx)
            mutable.add(toIdx, moved)
            return mutable
        }
    }
}

/**
 * 概览页顶部图片/风景区域额外高度的规范与边界计算。
 *
 * 默认值 `0f` 即原始最低高度；向下拖动最多可增加 [MaxExtraDp]（小屏设备按屏幕高度自适应缩小上限）。
 */
internal object DashboardHeaderHeightDefaults {
    const val MinExtraDp: Float = 0f
    const val MaxExtraDp: Float = 112f

    /**
     * 按当前屏幕高度计算可增高的有效上限（dp），避免在小屏设备把内容或封面操作区挤出屏幕。
     */
    fun maxExtraDpForScreen(screenHeightDp: Int): Float {
        if (screenHeightDp <= 0) return MaxExtraDp
        val screenCap = (screenHeightDp * 0.14f).coerceAtLeast(48f)
        return minOf(MaxExtraDp, screenCap)
    }

    /** 将持久化或待保存的额外高度钳制在合法区间。 */
    fun clamp(extraDp: Float, maxExtraDp: Float = MaxExtraDp): Float {
        val upper = maxExtraDp.coerceAtLeast(MinExtraDp)
        return extraDp.coerceIn(MinExtraDp, upper)
    }

    /**
     * 拖动越界时的轻量橡皮筋阻尼（仅用于拖动过程中的视觉反馈，松手后弹回 [MinExtraDp]..[maxExtraDp]）。
     */
    fun withRubberBand(rawExtraDp: Float, maxExtraDp: Float = MaxExtraDp, maxOvershootDp: Float = 18f): Float {
        val upper = maxExtraDp.coerceAtLeast(MinExtraDp)
        return when {
            rawExtraDp < MinExtraDp -> {
                val over = MinExtraDp - rawExtraDp
                MinExtraDp - maxOvershootDp * (1f - 1f / (1f + over / (maxOvershootDp * 2.2f)))
            }
            rawExtraDp > upper -> {
                val over = rawExtraDp - upper
                upper + maxOvershootDp * (1f - 1f / (1f + over / (maxOvershootDp * 2.2f)))
            }
            else -> rawExtraDp
        }
    }

    fun isOutOfBounds(rawExtraDp: Float, maxExtraDp: Float = MaxExtraDp): Boolean =
        rawExtraDp < MinExtraDp - 0.5f || rawExtraDp > maxExtraDp.coerceAtLeast(MinExtraDp) + 0.5f

    fun roughlyEqual(a: Float, b: Float): Boolean = abs(a - b) < 0.25f
}
