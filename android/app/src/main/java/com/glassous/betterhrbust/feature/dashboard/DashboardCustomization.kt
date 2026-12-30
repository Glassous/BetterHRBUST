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

        /**
         * 将指定卡片移至顺序末尾（点击组件库追加到末尾时使用）。
         */
        fun moveToEnd(order: List<DashboardCardId>, cardId: DashboardCardId): List<DashboardCardId> {
            val mutable = order.filterNot { it == cardId }.toMutableList()
            mutable.add(cardId)
            return mutable
        }

        /**
         * 将指定卡片插入到当前可见卡片列表中的 [targetVisibleIndex] 位置对应的完整顺序中
         * （一镜到底拖入概览页时使用，避免先追加到底部）。
         */
        fun moveToVisibleIndex(
            order: List<DashboardCardId>,
            cardId: DashboardCardId,
            visibleCardsWithoutCard: List<DashboardCardId>,
            targetVisibleIndex: Int
        ): List<DashboardCardId> {
            val without = order.filterNot { it == cardId }.toMutableList()
            if (visibleCardsWithoutCard.isEmpty()) {
                without.add(0, cardId)
                return without
            }
            val clamped = targetVisibleIndex.coerceIn(0, visibleCardsWithoutCard.size)
            val insertIndex = if (clamped >= visibleCardsWithoutCard.size) {
                val lastVisible = visibleCardsWithoutCard.last()
                val idx = without.indexOf(lastVisible)
                if (idx >= 0) idx + 1 else without.size
            } else {
                val anchor = visibleCardsWithoutCard[clamped]
                val idx = without.indexOf(anchor)
                if (idx >= 0) idx else without.size
            }
            without.add(insertIndex.coerceIn(0, without.size), cardId)
            return without
        }

        /** Reveal the real community card during its tour step without changing saved layout. */
        fun visibleOrder(
            order: List<DashboardCardId>, hidden: Set<String>,
            hasLatestNotice: Boolean, guideNekoHub: Boolean
        ): List<DashboardCardId> = order.filter {
            (it.key !in hidden || (guideNekoHub && it == NEKOHUB)) &&
                (it != NOTICE || hasLatestNotice)
        }

        /** The grid's first item is its scenic header. A missing card has no scroll target. */
        fun nekoHubGridIndex(visible: List<DashboardCardId>): Int? =
            visible.indexOf(NEKOHUB).takeIf { it >= 0 }?.plus(1)

        fun fromKey(key: String): DashboardCardId? = byKey[key]
    }
}

/**
 * 概览页顶部视觉区内可移除/恢复的组件标识。
 */
internal enum class DashboardHeaderItemId(val key: String, val label: String) {
    GREETING("header_greeting", "顶部概览文字"),
    COURSES("header_courses", "课程表预告");

    companion object {
        private val byKey: Map<String, DashboardHeaderItemId> = entries.associateBy { it.key }
        fun fromKey(key: String): DashboardHeaderItemId? = byKey[key]
    }
}

/**
 * 组件库中展示的可移除组件统一抽象（包含顶部概览文字、课程表预告与全部 Bento 卡片）。
 */
internal sealed class DashboardLibraryItem(val key: String) {
    data class Header(val headerId: DashboardHeaderItemId) : DashboardLibraryItem(headerId.key)
    data class Card(val cardId: DashboardCardId) : DashboardLibraryItem(cardId.key)
}

/**
 * 概览页已移除组件的解析、序列化与查询辅助。
 */
internal object DashboardHiddenItems {
    private val validKeys: Set<String> = buildSet {
        DashboardHeaderItemId.entries.forEach { add(it.key) }
        DashboardCardId.entries.forEach { add(it.key) }
    }

    fun parse(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        val result = LinkedHashSet<String>()
        raw.split(',').forEach { token ->
            val key = token.trim()
            if (key in validKeys) result.add(key)
        }
        return result
    }

    fun serialize(hidden: Collection<String>): String =
        hidden.asSequence()
            .map { it.trim() }
            .filter { it in validKeys }
            .distinct()
            .joinToString(",")

    fun isHeaderGreetingVisible(hidden: Set<String>): Boolean =
        DashboardHeaderItemId.GREETING.key !in hidden

    fun isHeaderCoursesVisible(hidden: Set<String>): Boolean =
        DashboardHeaderItemId.COURSES.key !in hidden

    /**
     * 按确定顺序返回已移除组件列表（顶部组件在前，卡片按默认顺序在后）。
     */
    fun removedLibraryItems(hidden: Set<String>): List<DashboardLibraryItem> {
        if (hidden.isEmpty()) return emptyList()
        val result = ArrayList<DashboardLibraryItem>(hidden.size)
        DashboardHeaderItemId.entries.forEach { headerId ->
            if (headerId.key in hidden) result.add(DashboardLibraryItem.Header(headerId))
        }
        DashboardCardId.DefaultOrder.forEach { cardId ->
            if (cardId.key in hidden) result.add(DashboardLibraryItem.Card(cardId))
        }
        return result
    }
}

/**
 * 概览页顶部图片/风景区域额外高度的规范与边界计算。
 *
 * - [DefaultExtraDp] (`0f`) 为默认预设高度；
 * - 向上拖动可缩得更低（负值，最小至 [minExtraDpForScreen] / [MinExtraDp]）；
 * - 向下拖动最多可增高至 [MaxExtraDp]（小屏设备按屏幕高度自适应缩小上限）。
 */
internal object DashboardHeaderHeightDefaults {
    const val DefaultExtraDp: Float = 0f
    const val MinTargetHeightDp: Float = 288f
    const val MinExtraDp: Float = -240f
    const val MaxExtraDp: Float = 112f

    fun baseHeight(screenHeightDp: Int, wide: Boolean): Float =
        if (wide) (screenHeightDp * 0.44f).coerceIn(340f, 480f)
        else (screenHeightDp * 0.6f).coerceAtLeast(320f)

    /**
     * 按当前屏幕高度计算可缩小的下限（负值 dp），保证收缩后预设风景与文字/课表预告仍完整可辨。
     */
    fun minExtraDpForScreen(screenHeightDp: Int, wide: Boolean = false): Float {
        if (screenHeightDp <= 0) return MinExtraDp
        val baseTarget = baseHeight(screenHeightDp, wide)
        return maxOf(MinExtraDp, MinTargetHeightDp - baseTarget).coerceAtMost(DefaultExtraDp)
    }

    /**
     * 按当前屏幕高度计算可增高的有效上限（dp），避免在小屏设备把内容或封面操作区挤出屏幕。
     */
    fun maxExtraDpForScreen(screenHeightDp: Int): Float {
        if (screenHeightDp <= 0) return MaxExtraDp
        val screenCap = (screenHeightDp * 0.14f).coerceAtLeast(48f)
        return minOf(MaxExtraDp, screenCap)
    }

    /** 将持久化或待保存的额外高度钳制在合法区间。 */
    fun clamp(
        extraDp: Float,
        minExtraDp: Float = MinExtraDp,
        maxExtraDp: Float = MaxExtraDp
    ): Float {
        val lower = minExtraDp.coerceAtMost(DefaultExtraDp)
        val upper = maxExtraDp.coerceAtLeast(DefaultExtraDp)
        return extraDp.coerceIn(lower, upper)
    }

    /**
     * 拖动越界时的轻量橡皮筋阻尼（仅用于拖动过程中的视觉反馈，松手后弹回 [minExtraDp]..[maxExtraDp]）。
     */
    fun withRubberBand(
        rawExtraDp: Float,
        minExtraDp: Float = MinExtraDp,
        maxExtraDp: Float = MaxExtraDp,
        maxOvershootDp: Float = 18f
    ): Float {
        val lower = minExtraDp.coerceAtMost(DefaultExtraDp)
        val upper = maxExtraDp.coerceAtLeast(DefaultExtraDp)
        return when {
            rawExtraDp < lower -> {
                val over = lower - rawExtraDp
                lower - maxOvershootDp * (1f - 1f / (1f + over / (maxOvershootDp * 2.2f)))
            }
            rawExtraDp > upper -> {
                val over = rawExtraDp - upper
                upper + maxOvershootDp * (1f - 1f / (1f + over / (maxOvershootDp * 2.2f)))
            }
            else -> rawExtraDp
        }
    }

    fun isOutOfBounds(
        rawExtraDp: Float,
        minExtraDp: Float = MinExtraDp,
        maxExtraDp: Float = MaxExtraDp
    ): Boolean {
        val lower = minExtraDp.coerceAtMost(DefaultExtraDp)
        val upper = maxExtraDp.coerceAtLeast(DefaultExtraDp)
        return rawExtraDp < lower - 0.5f || rawExtraDp > upper + 0.5f
    }

    fun roughlyEqual(a: Float, b: Float): Boolean = abs(a - b) < 0.25f
}
