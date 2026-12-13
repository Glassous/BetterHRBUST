package com.glassous.betterhrbust.feature.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import com.glassous.betterhrbust.core.ui.components.*
import com.glassous.betterhrbust.core.util.FestivalId
import com.glassous.betterhrbust.core.util.FestivalTheme
import kotlin.math.*
import kotlin.random.Random

internal data class SceneColors(
    val sky: Color, val middle: Color, val horizon: Color, val base: Color,
    val leaves: Color, val stars: Float, val accent: Color
)

internal fun sceneColors(s: DashboardSceneSpec): SceneColors {
    val (leaf, sky) = when (s.season) {
        Season.SPRING -> Color(0xFF6EA89C) to Color(0xFF67B8C9)
        Season.SUMMER -> Color(0xFF216D67) to Color(0xFF3586C9)
        Season.AUTUMN -> Color(0xFFD9743F) to Color(0xFF8494BA)
        Season.WINTER -> Color(0xFF354568) to Color(0xFF739BCA)
    }
    val tint = when (s.festival) {
        FestivalId.NEW_YEAR -> Color(0xFF254991)
        FestivalId.CHUXI -> Color(0xFFA43C47)
        FestivalId.SPRING_FESTIVAL -> Color(0xFFC24C36)
        FestivalId.SETSUBUN -> Color(0xFF716891)
        FestivalId.LANTERN_FESTIVAL -> Color(0xFF90365D)
        FestivalId.EASTER -> Color(0xFFA89ADE)
        FestivalId.DRAGON_BOAT -> Color(0xFF168C8C)
        FestivalId.MID_AUTUMN -> Color(0xFF424899)
        FestivalId.HALLOWEEN -> Color(0xFF67297C)
        FestivalId.YI_PENG -> Color(0xFF46398A)
        FestivalId.THANKSGIVING -> Color(0xFFBF6634)
        FestivalId.CHRISTMAS_EVE -> Color(0xFF244475)
        FestivalId.CHRISTMAS -> Color(0xFF156663)
        null -> leaf
    }
    fun shade(dawn: Long, day: Color, dusk: Long, night: Long): Color {
        val twilight = if (s.sky.morning) Color(dawn) else Color(dusk)
        val blueHour = lerp(Color(night), twilight, 1f - s.sky.stars)
        val natural = lerp(blueHour, day, s.sky.day)
        val themed = if (s.festival == null) natural else lerp(natural, tint, .21f + .11f * s.sky.darkness)
        return if (s.isDark) lerp(themed, Color(0xFF101933), .2f) else themed
    }
    val middle = shade(0xFFDBA29E, sky, 0xFFBB718A, 0xFF35436C)
    return SceneColors(
        shade(0xFF556C92, lerp(sky, Color(0xFF132D52), .5f), 0xFF483E71, 0xFF17243C),
        middle, shade(0xFFFFE4BC, Color(0xFFDAF4FF), 0xFFFFBC7C, 0xFF8886B0),
        lerp(Color(0xFF101C33), if (s.festival == null) leaf else tint, .13f),
        lerp(leaf, middle, s.sky.darkness * .48f), s.sky.stars, tint
    )
}

private data class Speck(val x: Float, val y: Float, val a: Float, val b: Float)

@Composable
internal fun ScenicLandscape(
    spec: DashboardSceneSpec, c: SceneColors, festival: FestivalTheme?,
    time: FloatState, progress: State<Float>, height: IntState, textHeight: Int, inset: Dp, modifier: Modifier
) {
    val dots = remember(spec.dailySeed) {
        val rng = Random(spec.dailySeed)
        List(180) { Speck(rng.nextFloat(), rng.nextFloat(), rng.nextFloat(), rng.nextFloat()) }
    }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    val safeTop = with(LocalDensity.current) {
        (inset.toPx() + maxOf(textHeight, 48.dp.roundToPx())) / bounds.height.coerceAtLeast(1)
    }
    val layout = celestialLayout(spec, safeTop, bounds.width.toFloat() / bounds.height.coerceAtLeast(1))
    val source = layout.dominant
    val snow = spec.snowEnabled
    fun Modifier.depth(rate: Float) = graphicsLayer {
        val p = progress.value
        translationY = height.intValue * p * (1f - rate)
        scaleY = 1f - p * (1f - rate) * .45f
        transformOrigin = TransformOrigin(.5f, 0f)
        alpha = p.fade(if (rate <= .45f) .18f else .32f, if (rate <= .45f) .46f else .72f)
    }

    Box(modifier.onSizeChanged { bounds = it }.clipToBounds()) {
        Spacer(Modifier.matchParentSize().drawWithCache {
            val sky = Brush.verticalGradient(0f to c.sky, .42f to c.middle, .8f to c.horizon, 1f to c.base)
            onDrawBehind { drawRect(sky) }
        })
        Canvas(Modifier.matchParentSize().depth(.35f)) {
            val t = time.floatValue
            val w = size.width
            val h = size.height
            for (i in 0 until 84) {
                val d = dots[i]
                val point = Offset(d.x * w, d.y * h * .68f)
                val suppression = layout.moon.illumination(d.x, d.y * .68f)
                val a = (1f - .94f * suppression) * c.stars * (.58f + .34f * sin(t * (1f + d.b) + 32 * d.a))
                if (i % 12 == 0) drawFourPointSparkle(point, (2 + d.a * 2).dp.toPx(), Color.White.copy(a))
                else drawCircle(Color.White.copy(a), (.35f + d.a * .65f).dp.toPx(), point)
            }
            if (c.stars > 0f) {
                for (d in dots) {
                    val y = (.62f - .48f*d.x + .14f*d.y) * h
                    drawCircle(Color.White.copy(c.stars * (.15f + .3f*d.a) * (1f - spec.sky.moonlight)),
                        (.3f + .42f*d.b).dp.toPx(), Offset(w*d.x, y))
                }
            }
            for (i in 0..6) {
                val d = dots[90 + i]
                val x = ((d.x + t * (.004f + d.a * .005f)) % 1.4f - .2f) * w
                val y = h * (.27f + d.y * .36f)
                for (k in 0..5) {
                    val r = dots[100 + k + i]
                    val light = source.illumination(x / w, y / h)
                    drawOval(lerp(Color.White, source.color, light).copy(.025f + (1f - c.stars) * .04f + light * .055f),
                        Offset(x + (r.x - .5f) * w * .17f, y - r.y * 8.dp.toPx()),
                        Size(w * (.08f + r.b * .22f), (2 + r.a * 10).dp.toPx()))
                }
            }
            val pass = (t + dots[0].a * 10f) % 16f
            if (c.stars > .5f && pass < 1.2f) {
                val start = Offset(w * (.95f - pass * .38f), h * (.13f + pass * .32f))
                val end = start + Offset(.14f * w, -.118f * h)
                drawLine(Brush.linearGradient(listOf(Color.White, Color.Transparent), start, end),
                    start, end, 1.dp.toPx(), alpha = sin(pass / 1.2f * PI.toFloat()).coerceAtLeast(0f))
            } else if (c.stars < .5f && pass < 11f) {
                for (i in 0..2) {
                    val center = Offset(w * (pass / 9f - .12f + i * .045f), h * (.32f + i * .035f))
                    for (side in -1..1 step 2) drawLine(c.base.copy(.55f), center,
                        center + Offset(side * 4.dp.toPx(), (-2 + sin(4*t+i)).dp.toPx()), 1.dp.toPx())
                }
            }
        }
        if (bounds.width > 0 && bounds.height > 0) {
            CelestialRenderer(spec, layout, time, Modifier.matchParentSize().depth(.45f))
        }
        for (layer in 0..3) {
            Spacer(Modifier.matchParentSize().depth(.55f + layer * .065f).drawWithCache {
                val random = Random(spec.dailySeed + 71 * layer)
                val w = size.width
                val h = size.height
                val ridge = Path()
                val crest = Path()
                val ice = Path()
                var lastY = 0f
                val trees = Path()
                val phase = random.nextFloat() * 6f
                val count = (w / 2.dp.toPx()).toInt().coerceAtLeast(60)
                var jitter = 0f
                ridge.moveTo(0f, h)
                for (i in 0..count) {
                    val u = i.toFloat() / count
                    jitter = jitter * .82f + (random.nextFloat() - .5f) * .021f
                    val edge = abs(u - .57f) * 1.8f
                    val y = h * (.676f + .046f * layer - edge * .153f +
                        .031f * sin(u * 16f + phase) + .014f * sin(u * 50f + phase) + jitter)
                    val x = w * u
                    ridge.lineTo(x, y)
                    if (i == 0) crest.moveTo(x, y) else crest.lineTo(x, y)
                    if (layer < 2 && snow && i > 0) {
                        val spread = (1.4f + 1.2f * sin(44f * u + phase) + random.nextFloat() * 2f).dp.toPx()
                        ice.moveTo(x - w / count, lastY)
                        ice.lineTo(x, y)
                        ice.lineTo(x, y + spread)
                        ice.lineTo(x - w / count, lastY + spread * .7f)
                        ice.close()
                    }
                    lastY = y
                    if (layer >= 2) {
                        val tall = (.012f + random.nextFloat() * .066f) * h * (.33f + edge)
                        trees.pine(x, y + 2.dp.toPx(), tall, tall * .38f)
                    }
                }
                ridge.lineTo(w, h)
                ridge.lineTo(0f, h)
                val shade = lerp(c.horizon, if (layer < 2) c.middle else c.leaves, .39f + layer * .16f)
                val fill = Brush.verticalGradient(listOf(lerp(shade, c.base, .17f * layer), c.horizon),
                    h * .52f, h * (1.08f - .05f * layer))
                val rim = Brush.radialGradient(
                    listOf(source.color.copy(.9f * source.glow), source.color.copy(0f)),
                    source.center(size), size.maxDimension * .54f
                )
                onDrawBehind {
                    drawPath(ridge, fill)
                    drawPath(trees, fill)
                    drawPath(ice, Color.White.copy(.12f + .18f * source.glow))
                    if (layer < 2) drawPath(crest, rim, style = Stroke(.9.dp.toPx()))
                }
            })
        }
        Spacer(Modifier.matchParentSize().depth(.75f).drawWithCache {
            val w = size.width
            val h = size.height
            val water = h * .781f
            val reflectedSky = Brush.verticalGradient(
                listOf(lerp(c.horizon, Color.White, .42f), c.middle, c.base), water, h
            )
            onDrawBehind { drawRect(reflectedSky, Offset(0f, water), Size(w, h-water)) }
        })
        Canvas(Modifier.matchParentSize().depth(.75f)) {
            val w = size.width
            val h = size.height
            val t = time.floatValue
            val water = h * .781f
            for (i in dots.indices) {
                val d = dots[i]
                val orb = if (i % 2 == 0) layout.sun else layout.moon
                val u = if (i < 90) orb.x + (d.x - .5f) * (.06f + .29f*d.y) else d.x
                val pos = Offset(u*w + sin(t+d.a*13)*4.dp.toPx(), water + d.y*(h-water))
                val shimmer = .5f + .5f * sin(d.b*31 + t * (1f+d.a))
                val reflection = if (i < 90) orb.color.copy(.93f * orb.glow * orb.opacity * shimmer)
                    else Color.White.copy((.26f - .16f * c.stars) * shimmer)
                drawLine(reflection,
                    pos, pos + Offset((2 + 14 * d.a * shimmer).dp.toPx(), 0f), (.35f + d.b).dp.toPx(), StrokeCap.Round)
                if (snow && i % 18 == 0) drawLine(Color.White.copy(.23f), pos,
                    pos + Offset(14.dp.toPx(), 3.dp.toPx()), .5.dp.toPx())
            }
        }
        ScenicShore(spec, c, source, time, Modifier.matchParentSize())
        if (festival != null) {
            Canvas(Modifier.matchParentSize()) {
                drawFestivalPanorama(festival.id, time.floatValue, snow, spec.sky.darkness, spec.isDark)
            }
            Row(Modifier.matchParentSize().padding(bottom = 24.dp), verticalAlignment = Alignment.Bottom) {
                Spacer(Modifier.weight(.68f))
                Image(painterResource(festival.drawableRes), null, Modifier.weight(.16f).height(66.dp))
                Spacer(Modifier.weight(.16f))
            }
        }
        SeasonalParticles(spec, layout, time, progress, Modifier.matchParentSize())
        Spacer(Modifier.matchParentSize().drawWithCache {
            val shade = Brush.horizontalGradient(0f to c.base.copy(.72f), .38f to c.base.copy(.54f), .69f to c.base.copy(0f))
            val bottom = Brush.verticalGradient(0f to c.base.copy(0f), .81f to c.base.copy(0f), 1f to c.base)
            onDrawBehind {
                drawRect(shade)
                drawRect(bottom)
                drawRect(c.base, alpha = 1f - progress.value.fade(.23f, .66f))
            }
        })
    }
}

private fun Path.pine(x: Float, y: Float, height: Float, width: Float) {
    for (i in 0..4) {
        val half = width * (.19f + i * .078f)
        val bottom = y - height * (.57f - .14f * i)
        moveTo(x, bottom - height * .43f)
        lineTo(x - half, bottom)
        lineTo(x, bottom - height * .04f)
        lineTo(x + half, bottom)
        close()
    }
}

@Composable
private fun ScenicShore(spec: DashboardSceneSpec, c: SceneColors, source: Orb, time: FloatState, modifier: Modifier) {
    Spacer(modifier.drawWithCache {
        val w = size.width
        val h = size.height
        val random = Random(spec.dailySeed)
        val shore = Path()
        val pine = Path()
        val frost = Path()
        val crowns = List(3) { Path() }
        val dark = lerp(c.base, c.leaves, .26f)
        val colors = when (spec.season) {
            Season.SPRING -> listOf(Color(0xFFFFB4C9), Color(0xFFE791AF), c.leaves)
            Season.AUTUMN -> listOf(Color(0xFFFFB84E), Color(0xFFC34E33), c.leaves)
            else -> listOf(c.leaves, dark, lerp(c.leaves, c.horizon, .24f))
        }
        val winter = spec.season == Season.WINTER
        for (side in 0..1) {
            val start = if (side == 0) 0f else w
            val sign = if (side == 0) 1f else -1f
            val span = w * if (side == 0) .49f else .21f
            shore.moveTo(start, h * .69f)
            shore.cubicTo(start + span * .24f, h * .71f, start + span * .36f, h * .84f,
                start + span, h * .86f)
            shore.lineTo(start, h * .99f)
            shore.close()
            for (i in 0..34) {
                val u = random.nextFloat() * .88f
                val x = start + sign * u * span
                val y = h * (.744f + u * .135f)
                val tall = h * (.08f + random.nextFloat() * .21f) * (1-u)
                if (winter || i % 3 == 0) {
                    pine.pine(x, y, tall, tall * .42f)
                    if (spec.snowEnabled) {
                        for (j in 0..3) {
                            val py = y - tall * (.66f - .14f * j)
                            val r = tall * (.05f + j * .028f)
                            frost.moveTo(x - r, py)
                            frost.lineTo(x, py - tall * .21f)
                            frost.lineTo(x + r, py)
                            frost.lineTo(x, py - tall * .09f)
                            frost.close()
                        }
                    }
                } else {
                    val tree = crowns[i % 3]
                    for (j in 0..7) {
                        val center = Offset(x + (random.nextFloat() - .5f) * tall * .42f,
                            y - random.nextFloat() * tall * .7f)
                        tree.addOval(Rect(center, tall * .22f))
                    }
                }
            }
        }
        val campus = Path()
        val windows = List(3) { Path() }
        val floor = h * .781f
        val unit = min(w / 100, h / 64)
        for (i in 0..8) {
            val x = w * .25f + i * 3.6f * unit
            val tall = if (i == 4) 9 else random.nextInt(2, 6)
            campus.addRect(Rect(x, floor - tall * unit, x + 3.7f * unit, floor))
            for (j in 1 until tall) for (k in 0..2) {
                val l = x + (.4f + k) * unit
                val top = floor - j * unit
                windows[random.nextInt(3)].addRect(Rect(l, top, l + unit * .42f, top + unit * .53f))
            }
        }
        val tower = w * .25f + 16.2f * unit
        campus.moveTo(tower - 2.4f * unit, floor - 9 * unit)
        campus.lineTo(tower, floor - 12 * unit)
        campus.lineTo(tower + 2.4f * unit, floor - 9 * unit)
        campus.close()
        onDrawBehind {
            val t = time.floatValue
            if (spec.festival == null) {
                drawPath(campus, lerp(c.middle, c.base, .44f))
                windows.forEachIndexed { i, path ->
                    drawPath(path, Color(0xFFFFD598).copy(.25f + .42f*c.stars + .14f*sin(t*.45f+i*3)))
                }
                drawCircle(Color(0xFFFFE3B2), unit, Offset(tower, floor - 7.5f * unit))
            }
            drawPath(shore, dark)
            crowns.forEachIndexed { i, path ->
                translate(sin(t + i) * .8.dp.toPx(), 0f) {
                    drawPath(path, lerp(colors[i], c.base, .18f + .44f*c.stars))
                }
            }
            drawPath(pine, dark)
            drawPath(frost, Color(0xFFD8E8FF).copy(.37f + source.glow * .22f))
            if (winter && spec.festival == null && spec.snowEnabled) {
                val x = w * .89f
                val y = h * .844f
                val width = min(46.dp.toPx(), w * .14f)
                drawOval(dark, Offset(x - width * .72f, y - 2.dp.toPx()), Size(width * 2f, 10.dp.toPx()))
                drawOval(Color(0xFFC9D9F1), Offset(x - width * .63f, y - 2.dp.toPx()), Size(width * 1.4f, 4.dp.toPx()))
                drawCozySnowyCabin(x, y, width, width * .73f, true, t)
                for (i in 0..8) {
                    val u = ((t * .21f + i / 9f) % 1f)
                    drawCircle(Color.White.copy(.24f * (1-u)), width * (.05f + .1f*u),
                        Offset(x + width * (.24f + .1f*sin(t+u*4)), y - width * (.58f + u*.8f)))
                }
            }
        }
    })
}

