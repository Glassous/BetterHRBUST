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
    // These widths are the actual transparent resource widths, all sharing a 216px upper-body height.
    enum class Pose(val pixelWidth: Int) {
        IDLE(176), WAVE(184), SPEAK(220);
        val width: Float get() = pixelWidth * Height / 216f
    }

    const val MinVisibleNativeArtwork = 12f
    fun canShowNativePose(start: Float): Boolean = Pose.IDLE.width * .96f >= start + MinVisibleNativeArtwork

    data class NativeFrame(val x: Float, val y: Float, val scaleX: Float, val idleAlpha: Float, val waveAlpha: Float, val speakAlpha: Float)
    /**
     * The idle illustration is already drawn leaning out from behind the edge, and the wave
     * and speak illustrations have the same grip and bottom baseline. Small displacement and
     * a brief pose blend make the gesture organic, instead of sliding a square portrait.
     */
    fun nativeFrame(start: Float, progress: Float, speech: Float, entrance: Float = 1f): NativeFrame {
        val t = progress.coerceIn(0f, 1f)
        val tucked = maxOf(-1f, start + MinVisibleNativeArtwork - Pose.IDLE.width * .96f).coerceAtMost(0f)
        val blend = ((t - .24f) / .44f).coerceIn(0f, 1f)
        val smoothBlend = blend * blend * (3f - 2f * blend)
        val speaking = speech.coerceIn(0f, 1f)
        val entry = entrance.coerceIn(0f, 1f)
        return NativeFrame(
            x = tucked * (1f - t) - (1f - entry) * 3f,
            y = (1f - t) * 1.5f + (1f - entry) * 3f,
            scaleX = .96f + .04f * t,
            idleAlpha = (1f - smoothBlend) * entry,
            waveAlpha = smoothBlend * (1f - speaking) * entry,
            speakAlpha = smoothBlend * speaking * entry,
        )
    }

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
        defaultMascot: Boolean = true,
    ): Placement? {
        if (!collapsed || blocked || itemCount <= 0) return null

        // Leave a little space beyond the OS back-gesture strip / display cutout.
        val start = maxOf(14f, safeStart + 4f, if (tablet) railStart else 0f)
        // Large gesture/cutout insets would put the tucked original pose entirely outside
        // its reliable touch area; the original dock action is preferable on those devices.
        if (defaultMascot && !canShowNativePose(start)) return null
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
