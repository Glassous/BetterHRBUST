package com.glassous.betterhrbust.core.ui.components

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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
    // Natural, complete transparent silhouettes. Their common 256px baseline is retained.
    const val PreferredArtworkHeight = 66f
    private const val MaxArtworkHeight = 68f
    enum class Pose(val pixelWidth: Int) {
        IDLE(169), WAVE(178), SPEAK(200);
        val width: Float get() = widthAt(PreferredArtworkHeight)
        fun widthAt(height: Float): Float = pixelWidth * height / 256f
    }

    const val MinVisibleNativeArtwork = 12f
    data class NativeArtwork(val height: Float, val extraBottom: Float)
    /**
     * Give the complete garment hem room in the existing dock's bottom margin. This area is
     * decorative only. The 54dp target stays exactly beside the navigation dock.
     */
    fun artwork(start: Float, dockBottom: Float): NativeArtwork {
        val needed = (start + MinVisibleNativeArtwork) * 256f / (Pose.IDLE.pixelWidth * .96f)
        val desired = maxOf(PreferredArtworkHeight, needed)
        val widthLimit = (start + Width) * 256f / Pose.SPEAK.pixelWidth
        val height = minOf(desired, MaxArtworkHeight, Height + dockBottom.coerceAtLeast(0f), widthLimit)
        return NativeArtwork(height, (height - Height).coerceAtLeast(0f))
    }
    fun canShowNativePose(start: Float, dockBottom: Float = 30f): Boolean =
        Pose.IDLE.widthAt(artwork(start, dockBottom).height) * .96f + .001f >= start + MinVisibleNativeArtwork

    data class PoseAlpha(val pose: Pose, val alpha: Float)

    /** Use at most two poses, and blend only over the brief middle of the handoff.
     * Speech never needs an intermediate wave when the previous pose is resting.
     */
    fun poseWeights(from: Pose, to: Pose, transition: Float, entrance: Float = 1f): List<PoseAlpha> {
        val alpha = entrance.coerceIn(0f, 1f)
        if (from == to) return listOf(PoseAlpha(to, alpha))
        val t = ((transition.coerceIn(0f, 1f) - .34f) / .32f).coerceIn(0f, 1f)
        val blend = t * t * (3f - 2f * t)
        return listOf(PoseAlpha(from, (1f - blend) * alpha), PoseAlpha(to, blend * alpha))
            .filter { it.alpha > 0f }
    }

    data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val width get() = right - left
        val height get() = bottom - top
    }

    data class PoseTransform(
        val x: Float, val y: Float, val width: Float, val height: Float,
        val rotation: Float, val gripX: Float, val gripY: Float, val bounds: Bounds
    ) {
        val left get() = x + bounds.left
        val right get() = x + bounds.right
        val top get() = y + bounds.top
        val bottom get() = y + bounds.bottom

        /** Map a landmark of the source drawing into the physical edge lane. */
        fun pointAt(xFraction: Float, yFraction: Float): Pair<Float, Float> {
            val radians = rotation * PI / 180.0
            val px = xFraction * width - gripX
            val py = yFraction * height - gripY
            return (x + gripX + (px * cos(radians) - py * sin(radians)).toFloat()) to
                (y + gripY + (px * sin(radians) + py * cos(radians)).toFloat())
        }
    }

    private fun rotatedBounds(width: Float, height: Float, gripX: Float, gripY: Float, degrees: Float): Bounds {
        val radians = degrees * PI / 180.0
        val c = cos(radians).toFloat(); val s = sin(radians).toFloat()
        val corners = listOf(0f to 0f, width to 0f, 0f to height, width to height).map { (x,y) ->
            val px = x-gripX; val py = y-gripY
            (gripX + px*c - py*s) to (gripY + px*s + py*c)
        }
        return Bounds(corners.minOf { it.first },corners.minOf { it.second },
            corners.maxOf { it.first },corners.maxOf { it.second })
    }

    /** The hand is the weight-bearing point. Rock the entire illustration very slightly
     * about that grip, then settle on its original bottom baseline. The only permitted
     * clipping is at the real screen edge, never through the rounded garment hem.
     */
    fun poseTransform(pose: Pose, start: Float, progress: Float, entrance: Float = 1f,
                      artworkHeight: Float = PreferredArtworkHeight): PoseTransform {
        val t = progress.coerceIn(0f, 1f)
        val e = entrance.coerceIn(0f, 1f)
        val lean = sin(PI * t).toFloat()
        val angle = -2f * (1f - t) + 3.4f * lean
        val sourceW = pose.widthAt(artworkHeight)
        // Align the same physical hand while slightly shrinking to fit the rotated silhouette.
        val rawBounds = rotatedBounds(sourceW, artworkHeight, sourceW * .055f, artworkHeight * .69f, angle)
        val scale = minOf(1f - .012f * lean, artworkHeight / rawBounds.height,
            (start + Width) / rawBounds.width)
        val w = sourceW * scale; val h = artworkHeight * scale
        val gripX = w * .055f; val gripY = h * .69f
        val bounds = rotatedBounds(w,h,gripX,gripY,angle)
        val easing = t * t * (3f - 2f * t)
        val tucked = -minOf(9f, Pose.IDLE.widthAt(artworkHeight) * .20f)
        val requestedLeft = tucked * (1f - easing) - (1f - e) * 4f
        // Preserve enough actual visible artwork inside the accessible hit target.
        val minimumLeft = start + MinVisibleNativeArtwork - bounds.width
        val maximumLeft = start + Width - bounds.width
        val left = requestedLeft.coerceIn(minimumLeft, maximumLeft)
        return PoseTransform(left-bounds.left, artworkHeight-bounds.bottom, w,h,angle,gripX,gripY,bounds)
    }

    /** The centrally speaking pose's mouth, rather than the invisible touch-box center. */
    fun speechAnchor(start: Float, artworkHeight: Float): Float =
        poseTransform(Pose.SPEAK,start,1f,1f,artworkHeight).pointAt(.47f,.49f).first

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
        val bottom = if (tablet) maxOf(dockBottom, safeBottom + Separation) else dockBottom
        if (defaultMascot && !canShowNativePose(start, bottom)) return null
        if (tablet) {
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
