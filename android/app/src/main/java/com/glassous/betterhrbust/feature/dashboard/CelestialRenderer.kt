package com.glassous.betterhrbust.feature.dashboard

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.util.FestivalId
import kotlin.math.*

internal data class Orb(
    val x: Float, val y: Float, val radius: Float, val opacity: Float,
    val glow: Float, val color: Color
) {
    fun center(size: Size) = Offset(x * size.width, y * size.height)
    fun illumination(u: Float, v: Float): Float {
        val dx = (x - u) / .31f
        val dy = (y - v) / .45f
        return glow * (1f - dx * dx - dy * dy).coerceAtLeast(0f)
    }
}

internal data class SkyLayout(val sun: Orb, val moon: Orb) {
    val dominant get() = if (sun.glow >= moon.glow) sun else moon
}

// Project the southern arc into the free sky between the title, refresh action and ridge.
internal fun celestialLayout(
    spec: DashboardSceneSpec,
    safeTop: Float,
    aspect: Float,
    pillBottomFrac: Float = 0f
): SkyLayout {
    val sky = spec.sky
    fun project(body: SkyPosition, lunar: Boolean): Orb {
        val high = (body.altitude / 70f).coerceIn(0f, 1f)
        val x = if (lunar) (.69f + (body.azimuth - 180f) * .00185f).coerceIn(.48f, .86f) else sky.solarX
        val radius = when {
            lunar && spec.festival == FestivalId.MID_AUTUMN -> .146f
            lunar -> .062f + .05f * sky.darkness
            else -> .112f
        }.coerceAtMost(.127f * aspect)
        val horizon = .727f - abs(x - .57f) * .24f
        val compactZenith = min(horizon - radius * .35f, max(.46f, pillBottomFrac + radius * .45f))
        val zenith = min(compactZenith, max(.19f, safeTop + radius))
        val y = horizon - (horizon - zenith) * high.pow(.62f)
        val warm = body.altitude.fade(0f, 18f)
        val visibility = if (lunar) 1f - body.altitude.fade(0f, 1.5f)
            else 1f - body.altitude.fade(-.833f, .8f)
        val color = if (lunar) lerp(Color(0xFFBED5FF), Color(0xFFFFDBAA), warm)
            else lerp(Color(0xFFFFF0BC), Color(0xFFFF9458), warm)
        val opacity = if (lunar) visibility * (.35f + .65f * sky.darkness) *
            (1f - sky.fraction.fade(.005f, .065f)) else visibility
        val glow = if (lunar) sky.moonlight else 1f - body.altitude.fade(-6f, 0f)
        return Orb(x, y, radius, opacity, glow, color)
    }
    val sun = project(sky.sun, false)
    val moon = project(sky.moon, true)
    if (sun.opacity <= 0f || moon.opacity <= 0f || aspect <= 0f) return SkyLayout(sun, moon)

    // Compressing the whole sky into the right half can otherwise create a false eclipse.
    val gap = sun.radius + moon.radius + .018f
    val dy = moon.y - sun.y
    val dx = sqrt(max(0f, gap * gap - dy * dy)) / aspect
    val side = sky.moon.azimuth - sky.sun.azimuth
    val separated = if (side < 0f) min(moon.x, sun.x - dx) else max(moon.x, sun.x + dx)
    val x = (moon.x + (separated - moon.x) * sun.opacity).coerceIn(.46f, .88f)
    val distance = hypot((x - sun.x) * aspect, dy)
    val visibility = 1f - sun.opacity * distance.fade(sun.radius, gap)
    return SkyLayout(sun, moon.copy(x = x, opacity = moon.opacity * visibility, glow = moon.glow * visibility))
}

private fun moonPath(center: Offset, radius: Float, fraction: Float): Path = Path().apply {
    // The terminator is the projection of a great circle, with semi-axis (1 - 2k)R.
    for (step in 0..64) {
        val theta = PI * (step / 64.0 - .5)
        val x = center.x + radius * cos(theta).toFloat()
        val y = center.y + radius * sin(theta).toFloat()
        if (step == 0) moveTo(x, y) else lineTo(x, y)
    }
    for (step in 64 downTo 0) {
        val theta = PI * (step / 64.0 - .5)
        lineTo(center.x + radius * cos(theta).toFloat() * (1f - 2f * fraction),
            center.y + radius * sin(theta).toFloat())
    }
    close()
}

@Composable
internal fun CelestialRenderer(
    spec: DashboardSceneSpec, layout: SkyLayout, time: FloatState, modifier: Modifier
) {
    for (lunar in listOf(true, false)) {
        val orb = if (lunar) layout.moon else layout.sun
        if (orb.radius <= 0f || (orb.glow <= 0f && orb.opacity <= 0f)) continue
        Spacer(modifier.drawWithCache {
            val center = orb.center(size)
            val radius = orb.radius * size.height
            if (radius <= 0f) return@drawWithCache onDrawBehind { }
            val phase = spec.sky.fraction
            val angle = spec.sky.limbAngle
            val radians = Math.toRadians(angle.toDouble())
            val brightSide = Offset(cos(radians).toFloat(), sin(radians).toFloat())
            val glowCenter = if (lunar) center + brightSide * (radius * .68f * (1f - phase)) else center
            val range = if (lunar) 4.5f * (.55f + phase * .45f)
                else 5.5f + spec.sky.sun.altitude.fade(0f, 12f)
            val extent = radius * range
            val glow = if (lunar) Brush.radialGradient(
                0f to orb.color, 1.08f/4.5f to Color(0xFFE0ECFF).copy(.67f),
                1.6f/4.5f to Color(0xFFC1D8FF).copy(.38f),
                2.8f/4.5f to Color(0xFF91B1ED).copy(.15f),
                1f to Color(0xFF788BD2).copy(0f), center = glowCenter, radius = extent
            ) else Brush.radialGradient(
                0f to Color.White, 1.15f/range to orb.color.copy(.86f),
                1.8f/range to orb.color.copy(.46f), 3.2f/range to orb.color.copy(.18f),
                1f to orb.color.copy(0f), center = glowCenter, radius = extent
            )
            val core = if (lunar) Color(0xFFF3F7FF) else Color(0xFFFFFEF1)
            val disc = Brush.verticalGradient(listOf(core, orb.color), center.y-radius, center.y+radius)
            val mask = if (lunar) moonPath(center, radius, phase) else null
            val power = if (spec.isDark) .68f else 1f
            val alpha = orb.opacity * if (spec.isDark) .84f else 1f
            onDrawBehind {
                val pulse = .975f + .025f * sin(time.floatValue * .49f)
                drawCircle(glow, extent, glowCenter, alpha = orb.glow * pulse * power)
                if (mask == null) {
                    drawCircle(disc, radius, center, alpha = alpha)
                } else {
                    rotate(angle, center) {
                        clipPath(mask) {
                            drawCircle(disc, radius, center, alpha = alpha)
                            for (i in 1..14) {
                                val spot = center + Offset(sin(i*3.4f), cos(i*5.4f)) * (radius * .62f)
                                drawCircle(Color(0xFF6078A2).copy(.073f * alpha),
                                    radius * (.055f + .038f * (i % 5)), spot)
                            }
                        }
                    }
                }
                for (i in 0..2) {
                    val u = (time.floatValue * .015f + i * .37f) % 1f
                    val opacity = sin(u * PI.toFloat()).coerceAtLeast(0f) * .15f * alpha
                    drawOval(orb.color.copy(opacity),
                        Offset(center.x + (u * 6f - 4.5f) * radius, center.y + (i - 1) * radius * .42f),
                        Size(radius * 3f, radius * .12f))
                }
            }
        })
    }
}
