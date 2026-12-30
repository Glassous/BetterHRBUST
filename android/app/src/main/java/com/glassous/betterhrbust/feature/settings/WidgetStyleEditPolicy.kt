package com.glassous.betterhrbust.feature.settings

import com.glassous.betterhrbust.widget.WidgetCoverTransform
import com.glassous.betterhrbust.widget.WidgetKind
import com.glassous.betterhrbust.widget.WidgetStyleMode

internal enum class WidgetStyleBackAction { WAIT, FINISH_ADJUSTMENT, ASK_DISCARD, LEAVE }

internal fun widgetStyleBackAction(
    busy: Boolean, adjusting: Boolean, changed: Boolean
): WidgetStyleBackAction = when {
    busy -> WidgetStyleBackAction.WAIT
    adjusting -> WidgetStyleBackAction.FINISH_ADJUSTMENT
    changed -> WidgetStyleBackAction.ASK_DISCARD
    else -> WidgetStyleBackAction.LEAVE
}

internal fun widgetStyleVisibleMode(mode: WidgetStyleMode, staticCover: Boolean): WidgetStyleMode =
    WidgetStyleMode.fromFlags(mode.useMonet, mode.useCover && staticCover)

/** Match the transform store's clamping and default-value elision. */
private fun savedTransform(value: WidgetCoverTransform?): WidgetCoverTransform {
    val safe = (value ?: WidgetCoverTransform.Default).clamped()
    return if (safe.isDefault) WidgetCoverTransform.Default else safe
}

internal fun hasWidgetStyleChanges(
    savedMode: WidgetStyleMode,
    draftMode: WidgetStyleMode,
    savedTransforms: Map<WidgetKind, WidgetCoverTransform>,
    draftTransforms: Map<WidgetKind, WidgetCoverTransform>,
    staticCover: Boolean
): Boolean =
    widgetStyleVisibleMode(savedMode, staticCover) != widgetStyleVisibleMode(draftMode, staticCover) ||
        WidgetKind.entries.any { savedTransform(savedTransforms[it]) != savedTransform(draftTransforms[it]) }

internal fun stackWidgetStyleActions(panelWidthDp: Float, fontScale: Float): Boolean =
    panelWidthDp < 352f || fontScale >= 1.3f

/**
 * Keep the complete widget aspect ratio visible where practical. The viewport
 * excludes the persistent action bar; reserve room for top bar and card controls.
 */
internal fun widgetStylePreviewWidth(
    availableWidthDp: Float,
    viewportHeightDp: Float,
    topInsetDp: Float,
    fontScale: Float,
    kind: WidgetKind
): Float {
    val aspect = kind.defaultAspectRatio
    val reserve = 124f * fontScale.coerceAtLeast(1f)
    val heightBudget = (viewportHeightDp - topInsetDp - reserve).coerceAtLeast(96f)
    val requested = if (kind == WidgetKind.DAY_NARROW) 196f else availableWidthDp
    // Do not turn a dense weekly preview into an unreadable miniature solely
    // to fit a short viewport. The list remains scrollable outside the preview itself;
    // its persistent action bar always provides a way out of adjustment mode.
    val readableWidth = minOf(requested, availableWidthDp, if (kind == WidgetKind.DAY_NARROW) 168f else 240f)
    return minOf(requested, availableWidthDp, maxOf(readableWidth, heightBudget * aspect)).coerceAtLeast(0f)
}
