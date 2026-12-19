package com.glassous.betterhrbust.feature.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.MotionDurationScale
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import com.glassous.glescompose.motion.GlesMotion
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.coroutines.coroutineContext

internal val LocalGuidePage = compositionLocalOf<GuidePage?> { null }

internal val LocalSpotlight = compositionLocalOf<GuideSpotlight?> { null }

internal class GuideSpotlight(val blocking: Boolean) {
    val targets = mutableStateMapOf<Any, Rect>()
    var hint by mutableStateOf<String?>(null)
    var origin by mutableStateOf(Offset.Zero)
    var bottom by mutableStateOf(0)
    var width by mutableStateOf(0)
    val path = Path().apply { fillType = PathFillType.NonZero }
    val focus = Animatable(0f)
    val feedback = Animatable(1f)
    val gesture = Animatable(0f)
    var tap by mutableStateOf<Offset?>(null)
}

@Composable
internal fun GuideHint(page: GuidePage, message: String?) {
    val spot = LocalSpotlight.current ?: return
    if (LocalGuidePage.current != page) return
    DisposableEffect(spot, message) {
        spot.hint = message
        onDispose { spot.hint = null }
    }
}

@Composable
internal fun Modifier.spotlight(spot: GuideSpotlight?): Modifier {
    if (spot == null) return this
    val glow = MaterialTheme.colorScheme.inversePrimary
    val rim = remember(glow) {
        Brush.linearGradient(listOf(glow, Color.White, glow, Color.White))
    }
    // Keep a continuous background across steps, including the few frames between
    // disposing the old target and positioning the next one in a scrolling list.
    val firstTarget by remember(spot) { derivedStateOf { spot.targets.keys.firstOrNull() } }
    val opacity by animateFloatAsState(
        targetValue = when {
            firstTarget == null -> 0.22f
            spot.blocking -> 0.68f
            else -> 0.55f
        },
        animationSpec = tween(GlesMotion.SmoothMillis, easing = GlesMotion.StandardEasing),
        label = "guideScrim"
    )
    LaunchedEffect(spot, firstTarget) {
        if (firstTarget == null) return@LaunchedEffect
        spot.focus.snapTo(0f)
        spot.focus.animateTo(1f, tween(GlesMotion.SecondaryEnterMillis, easing = GlesMotion.EmphasizedDecelerate))
    }
    LaunchedEffect(spot, firstTarget) {
        if (!spot.blocking || firstTarget == null || coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
            return@LaunchedEffect
        }
        while (isActive) {
            spot.gesture.snapTo(0f)
            delay(450)
            spot.gesture.animateTo(1f, tween(1150, easing = GlesMotion.StandardEasing))
            delay(650)
        }
    }
    LaunchedEffect(spot, spot.tap) {
        if (spot.tap == null) return@LaunchedEffect
        spot.feedback.snapTo(0f)
        spot.feedback.animateTo(1f, tween(GlesMotion.ScreenMillis, easing = GlesMotion.StandardEasing))
        spot.tap = null
    }
    return onGloballyPositioned {
        spot.origin = it.positionInRoot()
        spot.width = it.size.width
        spot.bottom = spot.origin.y.toInt() + it.size.height
    }.pointerInput(spot) {
        awaitPointerEventScope {
            while (true) {
                val down = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull {
                    it.pressed && !it.previousPressed
                } ?: continue
                if (spot.targets.values.any { down.position + spot.origin in it }) spot.tap = down.position
            }
        }
    }.drawWithContent {
        drawContent()
        if (spot.targets.isEmpty()) {
            drawRect(Color.Black.copy(alpha = opacity))
            return@drawWithContent
        }
        val focus = spot.focus.value
        val margin = (3f + 18f * (1f - focus)).dp.toPx()
        spot.path.rewind()
        for (target in spot.targets.values) {
            val rect = target.translate(-spot.origin)
            val radius = minOf(22.dp.toPx(), rect.height / 2) + margin
            spot.path.addRoundRect(RoundRect(rect.inflate(margin), CornerRadius(radius)))
        }
        clipPath(spot.path, ClipOp.Difference) {
            drawRect(Color.Black.copy(alpha = opacity))
            drawPath(spot.path, glow.copy(alpha = 0.12f * focus), style = Stroke(16.dp.toPx()))
            drawPath(spot.path, rim, alpha = focus, style = Stroke(4.dp.toPx()))
            if (spot.blocking) {
                val wave = spot.gesture.value
                drawPath(spot.path, glow.copy(alpha = (1 - wave) * 0.32f), style = Stroke((4 + 24 * wave).dp.toPx()))
            }
        }
        spot.tap?.let { center ->
            val fraction = spot.feedback.value
            drawCircle(glow.copy(alpha = 0.8f * (1f - fraction)), (10 + 42 * fraction).dp.toPx(),
                center, style = Stroke(3.dp.toPx()))
        }
    }
}

// Hit-test above the dock: its drag recognizer also accepts consumed down events.
@Composable
internal fun SpotlightShield(spot: GuideSpotlight, modifier: Modifier) {
    val blue = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onPrimary
    val arrow = remember { Path() }
    Layout(
        modifier = modifier,
        content = {
            repeat(4) {
                Box(Modifier.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                })
            }
            Row(
                modifier = Modifier.graphicsLayer {
                    alpha = spot.focus.value
                    val target = spot.targets.values.firstOrNull()
                    val direction = if (target != null && target.top > size.height + 30.dp.toPx()) -1 else 1
                    translationY = direction * (1f - spot.focus.value) * 12.dp.toPx()
                    val press = kotlin.math.sin(spot.gesture.value * kotlin.math.PI).toFloat()
                    scaleX = 0.88f + 0.12f * spot.focus.value - 0.04f * press
                    scaleY = scaleX
                }.drawWithContent {
                    val target = spot.targets.values.firstOrNull() ?: return@drawWithContent
                    val above = target.top > size.height + 30.dp.toPx()
                    val tip = if (above) size.height else 0f
                    val direction = if (above) 1f else -1f
                    val bubbleLeft = (target.center.x - size.width / 2)
                        .coerceIn(0f, (spot.width - size.width).coerceAtLeast(0f))
                    val x = (target.center.x - bubbleLeft).coerceIn(size.width * 0.22f, size.width * 0.78f)
                    arrow.rewind()
                    arrow.moveTo(x - 8.dp.toPx(), tip - direction * 2.dp.toPx())
                    arrow.lineTo(x + 8.dp.toPx(), tip - direction * 2.dp.toPx())
                    arrow.lineTo(x, tip + direction * 8.dp.toPx())
                    arrow.close()
                    drawPath(arrow, blue)
                    drawContent()
                }.background(blue, AppShapes.Pill).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.TouchApp, null, tint = ink, modifier = Modifier.size(22.dp).graphicsLayer {
                    translationY = 3.dp.toPx() * kotlin.math.sin(spot.gesture.value * kotlin.math.PI).toFloat()
                })
                Text("点击亮区", Modifier.padding(start = 5.dp), color = ink,
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    ) { children, constraints ->
        val width = constraints.maxWidth
        val height = spot.bottom.coerceIn(0, constraints.maxHeight)
        val rect = spot.targets.values.firstOrNull() ?: Rect.Zero
        val left = rect.left.toInt().coerceIn(0, width)
        val right = rect.right.toInt().coerceIn(left, width)
        val top = rect.top.toInt().coerceIn(0, height)
        val bottom = rect.bottom.toInt().coerceIn(top, height)
        val above = children[0].measure(Constraints.fixed(width, top))
        val below = children[1].measure(Constraints.fixed(width, height - bottom))
        val before = children[2].measure(Constraints.fixed(left, bottom - top))
        val after = children[3].measure(Constraints.fixed(width - right, bottom - top))
        val bubble = children[4].measure(Constraints(maxWidth = width))
        val gap = 16.dp.roundToPx()
        val x = ((left + right - bubble.width) / 2).coerceIn(0, width - bubble.width)
        val y = if (top > bubble.height + 30.dp.roundToPx()) top - gap - bubble.height else bottom + gap
        layout(width, constraints.maxHeight) {
            if (!rect.isEmpty && y >= 0 && y + bubble.height <= height) bubble.place(x, y)
            above.place(0, 0)
            below.place(0, bottom)
            before.place(0, top)
            after.place(right, top)
        }
    }
}

/** Draw on the real control. The outline and pointer have no hit area and add no layout space. */
@Composable
internal fun Modifier.guideHighlight(page: GuidePage, pointer: Boolean = true, shape: Shape = AppShapes.InnerCard): Modifier =
    guideHighlight(
        active = LocalGuidePage.current == page,
        pointer = pointer,
        shape = shape,
        awaitingTap = pointer && page.manualEntryTab != null
    )

@Composable
internal fun Modifier.guideHighlight(
    active: Boolean,
    pointer: Boolean = true,
    shape: Shape = AppShapes.InnerCard,
    awaitingTap: Boolean = false,
    registerTarget: Boolean = true
): Modifier {
    if (!active) return this
    val spot = if (registerTarget) LocalSpotlight.current else null
    val targetModifier = if (spot != null) {
        val token = remember(spot) { Any() }
        DisposableEffect(spot) {
            onDispose { spot.targets.remove(token) }
        }
        onGloballyPositioned {
            val bounds = it.boundsInRoot()
            if (bounds.isEmpty) spot.targets.remove(token) else spot.targets[token] = bounds
        }
    } else this
    // The overlay owns emphasis; single controls outside it still draw their own outline.
    if (spot != null) return targetModifier
    val highlight = MaterialTheme.colorScheme.primary
    val pulse = remember(awaitingTap) { Animatable(0f) }
    val marker = remember { Path() }
    LaunchedEffect(awaitingTap) {
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        var remaining = 3
        while (isActive && (awaitingTap || remaining > 0)) {
            pulse.animateTo(1f, tween(380))
            pulse.animateTo(0f, tween(540))
            if (awaitingTap) delay(650) else remaining--
        }
    }
    return targetModifier.drawWithContent {
        val inset = (if (awaitingTap) 4.dp else 3.dp).toPx()
        if (size.width <= inset * 2 || size.height <= inset * 2) {
            drawContent()
            return@drawWithContent
        }
        val phase = pulse.value
        val bounds = Size(size.width - inset * 2, size.height - inset * 2)
        val outline = shape.createOutline(bounds, layoutDirection, this)
        drawContent()
        translate(inset, inset) {
            val fill = if (awaitingTap) 0.12f + phase * 0.08f else 0.04f + phase * 0.04f
            val halo = if (awaitingTap) 0.20f + phase * 0.18f else 0.16f * phase
            val stroke = if (awaitingTap) 3.dp else 2.dp
            drawOutline(outline, highlight.copy(alpha = fill))
            drawOutline(outline, highlight.copy(alpha = halo), style = Stroke((stroke + 3.dp).toPx()))
            drawOutline(outline, highlight, style = Stroke(stroke.toPx()))
        }
        if (pointer) {
            val x = size.width / 2
            val y = -(1 + phase * 7).dp.toPx()
            val halfWidth = 8.dp.toPx()
            marker.rewind()
            marker.moveTo(x - halfWidth, y - 8.dp.toPx())
            marker.lineTo(x + halfWidth, y - 8.dp.toPx())
            marker.lineTo(x, y + 2.dp.toPx())
            marker.close()
            drawPath(marker, highlight)
        }
    }
}
