package com.glassous.betterhrbust.core.ui.components

/** All values use dp, so compact windows and gesture insets can be tested without Android. */
internal object AssistantEdgePolicy {
    const val Width = 54f
    const val Height = 54f
    const val Separation = 6f
    const val MinNavigationItemWidth = 48f

    /** Observe Gles' actual public target, but do not re-layout while a finger owns the dock.
     * This also covers cancelled or interrupted drags whose manual change callback may not fire.
     */
    fun settledCollapse(previous: Boolean, target: Boolean, touching: Boolean): Boolean =
        if (touching) previous else target

    /**
     * A collapsed phone reserves a separate lane beside the dock, never over page content.
     * On tablets the edge lives below the vertical rail in the left gutter, never over the pager.
     * Returning null retains the original, accessible dock action instead of hiding the assistant.
     */
    data class Placement(val start: Float, val bottom: Float, val dockExtraStart: Float)

    fun place(
        collapsed: Boolean,
        blocked: Boolean,
        tablet: Boolean,
        width: Float,
        height: Float,
        safeStart: Float,
        safeBottom: Float,
        dockBottom: Float,
        pageBottomInset: Float,
        railStart: Float,
        dockEdgeMargin: Float,
        dockInnerPadding: Float,
        railWidth: Float,
        railHeight: Float,
        shadowRoom: Float,
        itemCount: Int,
    ): Placement? {
        if (!collapsed || blocked || itemCount <= 0) return null

        // Leave a little space beyond the OS back-gesture strip / display cutout.
        val start = maxOf(14f, safeStart + 4f, if (tablet) railStart else 0f)
        if (tablet) {
            val bottom = maxOf(dockBottom, safeBottom + Separation)
            val railBottom = shadowRoom +
                ((height - shadowRoom - dockBottom).coerceAtLeast(0f) + railHeight) / 2f
            if (start + Width > railStart + railWidth || height - bottom - Height < railBottom + Separation) {
                return null
            }
            return Placement(start, bottom, 0f)
        }

        val lane = start + Width + Separation
        // Preserve all destination widths after both the outer margins and capsule padding.
        if (width - lane - 2 * (dockEdgeMargin + dockInnerPadding) < itemCount * MinNavigationItemWidth) return null
        if (dockBottom < safeBottom + Separation || dockBottom + Height > pageBottomInset || height < pageBottomInset) {
            return null
        }
        return Placement(start, dockBottom, lane)
    }
}
