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
import com.glassous.betterhrbust.R
import com.glassous.betterhrbust.core.ui.components.*
import com.glassous.glescompose.glass.LocalLiquidGlassEnabled
import com.glassous.betterhrbust.core.util.FestivalId
import com.glassous.betterhrbust.core.util.FestivalTheme
import kotlin.math.*
import kotlin.random.Random

internal data class SceneColors(
    val sky: Color, val middle: Color, val horizon: Color, val base: Color,
    val leaves: Color, val stars: Float, val accent: Color
)

internal fun sceneColors(s: DashboardSceneSpec): SceneColors {
    val leaf = seasonLandColor(s.season)
    val sky = when (s.season) {
        Season.SPRING -> Color(0xFF67B8C9)
        Season.SUMMER -> Color(0xFF3586C9)
        Season.AUTUMN -> Color(0xFF8494BA)
        Season.WINTER -> Color(0xFF739BCA)
    }
    val tint = sceneAccent(s.season, s.festival)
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
    val (safeTop, pillBottomFrac) = with(LocalDensity.current) {
        val h = bounds.height.coerceAtLeast(1)
        val topSafe = (inset.toPx() + maxOf(textHeight, 48.dp.roundToPx())) / h
        val pillSafe = (inset.toPx() + 48.dp.roundToPx()) / h
        topSafe to pillSafe
    }
    val layout = celestialLayout(spec, safeTop, bounds.width.toFloat() / bounds.height.coerceAtLeast(1), pillBottomFrac)
    val source = layout.dominant
    val snow = spec.snowEnabled
    fun Modifier.depth(rate: Float) = graphicsLayer {
        val p = progress.value
        alpha = p.fade(if (rate <= .45f) .18f else .32f, if (rate <= .45f) .46f else .72f)
    }

    BoxWithConstraints(modifier.onSizeChanged { bounds = it }.clipToBounds()) {
        val containerHeight = maxHeight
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
        if (spec.vacation == null) {
            ScenicShore(spec, c, source, time, Modifier.matchParentSize())
        }
        if (festival != null) {
            val festivalBottom = (containerHeight * 0.07f).coerceIn(12.dp, 24.dp)
            val festivalHeight = (containerHeight * 0.24f).coerceIn(42.dp, 66.dp)
            Canvas(Modifier.matchParentSize()) {
                drawFestivalPanorama(festival.id, time.floatValue, snow, spec.sky.darkness, spec.isDark)
            }
            Row(Modifier.matchParentSize().padding(bottom = festivalBottom), verticalAlignment = Alignment.Bottom) {
                Spacer(Modifier.weight(.68f))
                Image(painterResource(festival.drawableRes), null, Modifier.weight(.16f).height(festivalHeight))
                Spacer(Modifier.weight(.16f))
            }
        } else if (spec.vacation != null) {
            VacationScenicLayer(spec, c, time, containerHeight, Modifier.matchParentSize())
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

@Composable
private fun VacationScenicLayer(
    spec: DashboardSceneSpec,
    c: SceneColors,
    time: FloatState,
    containerHeight: Dp,
    modifier: Modifier
) {
    val isWinter = spec.vacation == VacationTheme.WINTER
    val mascotRes = if (isWinter) R.drawable.holiday_winter else R.drawable.holiday_summer
    val mascotBottom = (containerHeight * 0.07f).coerceIn(12.dp, if (isWinter) 24.dp else 22.dp)
    val mascotHeight = (containerHeight * 0.25f).coerceIn(46.dp, 74.dp)
    Box(modifier) {
        // 1. 专属滑雪雪坡 / 冲浪海浪背景层
        Canvas(Modifier.matchParentSize()) {
            val t = time.floatValue
            val bottomPx = mascotBottom.toPx()
            if (isWinter) {
                drawWinterSkiSlopeBackdrop(c, spec.sky.darkness, t, bottomPx)
            } else {
                drawSummerSurfWaveBackdrop(c, spec.sky.darkness, t, bottomPx)
            }
        }
        // 2. 融入坡面/浪尖的动态吉祥物（随雪坡微倾滑行 / 随海浪起伏）
        Row(
            Modifier.matchParentSize().padding(bottom = mascotBottom),
            verticalAlignment = Alignment.Bottom
        ) {
            Spacer(Modifier.weight(.64f))
            Image(
                painter = painterResource(mascotRes),
                contentDescription = null,
                modifier = Modifier
                    .weight(.22f)
                    .height(mascotHeight)
                    .graphicsLayer {
                        val t = time.floatValue
                        if (isWinter) {
                            translationY = sin(t * 2.4f) * 2.2.dp.toPx()
                            rotationZ = -4f + sin(t * 1.8f) * 1.8f
                        } else {
                            translationY = sin(t * 2.1f) * 3.2.dp.toPx()
                            rotationZ = -3f + cos(t * 1.9f) * 2.4f
                        }
                    }
            )
            Spacer(Modifier.weight(.14f))
        }
        // 3. 前景飞溅雪粉 / 冲浪水花与泡沫层（叠加在板尾前侧，增强立体融入感）
        Canvas(Modifier.matchParentSize()) {
            val t = time.floatValue
            val bottomPx = mascotBottom.toPx()
            if (isWinter) {
                drawWinterSkiSprayForeground(t, bottomPx)
            } else {
                drawSummerSurfSprayForeground(t, bottomPx)
            }
        }
    }
}

private fun DrawScope.drawWinterSkiSlopeBackdrop(c: SceneColors, darkness: Float, t: Float, mascotBottomPx: Float) {
    val w = size.width
    val h = size.height
    val snowLight = lerp(Color(0xFFF3F8FF), Color(0xFF9EB9DC), darkness * .58f)
    val snowMid = lerp(Color(0xFFD5E6FA), Color(0xFF537099), darkness * .62f)
    val snowShadow = lerp(Color(0xFF8FB0D9), c.base, .48f + darkness * .25f)

    // 远景右侧缓坡（营造层次）
    val backSlope = Path().apply {
        moveTo(w * .18f, h)
        cubicTo(w * .46f, h * .76f, w * .72f, h * .67f, w, h * .58f)
        lineTo(w, h)
        close()
    }
    drawPath(backSlope, Brush.verticalGradient(listOf(snowMid.copy(.92f), snowShadow), h * .58f, h))

    // 主滑雪雪道（自右上向左下俯冲）
    val mainSlope = Path().apply {
        moveTo(0f, h * .92f)
        cubicTo(w * .28f, h * .89f, w * .62f, h * .75f, w, h * .63f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(mainSlope, Brush.verticalGradient(listOf(snowLight, snowMid, snowShadow), h * .62f, h))

    // 雪道边缘覆雪小松树剪影
    val pineDark = lerp(Color(0xFF284366), c.base, .35f + darkness * .35f)
    val trees = Path()
    val frost = Path()
    val treeSpecs = listOf(
        Triple(.93f, .67f, .14f),
        Triple(.88f, .70f, .10f),
        Triple(.46f, .83f, .09f),
        Triple(.39f, .86f, .07f),
        Triple(.12f, .90f, .11f)
    )
    for ((ux, uy, uh) in treeSpecs) {
        val tx = w * ux
        val ty = h * uy
        val tall = h * uh
        trees.pine(tx, ty, tall, tall * .44f)
        for (j in 0..2) {
            val py = ty - tall * (.62f - .16f * j)
            val r = tall * (.06f + j * .03f)
            frost.moveTo(tx - r, py)
            frost.lineTo(tx, py - tall * .20f)
            frost.lineTo(tx + r, py)
            frost.close()
        }
    }
    drawPath(trees, pineDark)
    drawPath(frost, Color.White.copy(.42f - darkness * .15f))

    // 滑雪回转旗门（红/蓝两支小旗门）
    fun drawGate(ux: Float, uy: Float, flagColor: Color, phaseOff: Float) {
        val gx = w * ux
        val gy = h * uy
        val poleH = min(22.dp.toPx(), h * .11f)
        val flutter = sin(t * 3.2f + phaseOff) * 2.dp.toPx()
        drawLine(Color(0xFFE2E8F0).copy(.9f), Offset(gx, gy), Offset(gx, gy - poleH), 1.6.dp.toPx(), StrokeCap.Round)
        val flag = Path().apply {
            moveTo(gx, gy - poleH)
            lineTo(gx - 11.dp.toPx(), gy - poleH + 3.dp.toPx() + flutter * .5f)
            lineTo(gx, gy - poleH + 7.5.dp.toPx())
            close()
        }
        drawPath(flag, flagColor.copy(.88f))
    }
    drawGate(.56f, .80f, Color(0xFFEF4444), 0f)
    drawGate(.84f, .70f, Color(0xFF3B82F6), 1.6f)

    // 顺坡向右上延伸的双道弧形滑雪板刻痕（从角色板底延伸到右上方雪道）
    val track1 = Path().apply {
        moveTo(w * .76f, h - mascotBottomPx - 2.dp.toPx())
        quadraticTo(w * .86f, h - mascotBottomPx - 14.dp.toPx(), w * .99f, h * .65f)
    }
    val track2 = Path().apply {
        moveTo(w * .78f, h - mascotBottomPx + 2.dp.toPx())
        quadraticTo(w * .88f, h - mascotBottomPx - 9.dp.toPx(), w * 1.01f, h * .675f)
    }
    val trackCol = lerp(Color(0xFF6488B8), c.base, .28f).copy(.42f)
    drawPath(track1, trackCol, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
    drawPath(track2, trackCol, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))

    // 滑雪板底接触阴影
    drawOval(
        Color(0xFF1D3557).copy(.26f),
        Offset(w * .69f, h - mascotBottomPx - 3.dp.toPx()),
        Size(w * .13f, 5.5.dp.toPx())
    )
}

private fun DrawScope.drawWinterSkiSprayForeground(t: Float, mascotBottomPx: Float) {
    val w = size.width
    val h = size.height
    val baseX = w * .79f
    val baseY = h - mascotBottomPx - 4.dp.toPx()
    // 板尾向右上扬起的动态雪粉飞溅
    for (i in 0..8) {
        val u = (t * .85f + i * .11f) % 1f
        val px = baseX + u * 34.dp.toPx() + sin(i * 2.1f) * 4.dp.toPx()
        val py = baseY - u * 16.dp.toPx() - sin(u * PI.toFloat()) * 9.dp.toPx() + (i % 3) * 2.dp.toPx()
        val r = (1.6f + (1f - u) * 2.6f).dp.toPx()
        val a = (1f - u) * .78f
        drawCircle(Color.White.copy(a), r, Offset(px, py))
    }
}

private fun DrawScope.drawSummerSurfWaveBackdrop(c: SceneColors, darkness: Float, t: Float, mascotBottomPx: Float) {
    val w = size.width
    val h = size.height
    val oceanDeep = lerp(Color(0xFF0A4D8C), c.base, .30f + darkness * .45f)
    val oceanMid = lerp(Color(0xFF1386C8), Color(0xFF1E4C78), darkness * .58f)
    val oceanCrest = lerp(Color(0xFF4AD3E8), Color(0xFF3E78A8), darkness * .55f)
    val foamCol = lerp(Color(0xFFF0FAFF), Color(0xFFBAD9F0), darkness * .45f)

    // 远景左侧热带小岛与椰树剪影
    val islandCol = lerp(Color(0xFF134B5F), c.base, .42f + darkness * .32f)
    val island = Path().apply {
        moveTo(0f, h * .79f)
        quadraticTo(w * .14f, h * .71f, w * .31f, h * .79f)
        lineTo(0f, h * .82f)
        close()
    }
    drawPath(island, islandCol.copy(.85f))
    // 两棵椰树剪影
    fun drawPalm(bx: Float, by: Float, trunkH: Float, lean: Float) {
        val top = Offset(bx + lean, by - trunkH)
        val trunk = Path().apply {
            moveTo(bx, by)
            quadraticTo(bx + lean * .35f, by - trunkH * .55f, top.x, top.y)
        }
        drawPath(trunk, islandCol, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
        for (a in listOf(-2.5f, -1.7f, -.9f, -.25f, .35f)) {
            val len = trunkH * .48f
            val tip = Offset(top.x + cos(a) * len, top.y + sin(a) * len * .65f + 3.dp.toPx())
            val leaf = Path().apply {
                moveTo(top.x, top.y)
                quadraticTo((top.x + tip.x) * .5f, top.y - 4.dp.toPx(), tip.x, tip.y)
            }
            drawPath(leaf, islandCol, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
        }
    }
    drawPalm(w * .11f, h * .76f, min(22.dp.toPx(), h * .11f), 5.dp.toPx())
    drawPalm(w * .17f, h * .77f, min(16.dp.toPx(), h * .08f), -4.dp.toPx())

    // 后层起伏海面
    val backWave = Path().apply {
        moveTo(0f, h * .78f)
        for (i in 0..24) {
            val u = i / 24f
            val y = h * .785f + sin(u * 10f - t * 1.4f) * 3.5.dp.toPx()
            lineTo(w * u, y)
        }
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(backWave, Brush.verticalGradient(listOf(oceanMid, oceanDeep), h * .76f, h))

    // 右侧卷起的标志性冲浪弧形巨浪壁
    val waveSwell = sin(t * 2.1f) * 2.5.dp.toPx()
    val surfWave = Path().apply {
        moveTo(0f, h * .91f)
        cubicTo(
            w * .34f, h * .88f + waveSwell * .4f,
            w * .58f, h * .80f + waveSwell,
            w * .74f, h * .67f + waveSwell
        )
        cubicTo(
            w * .84f, h * .59f + waveSwell,
            w * .94f, h * .61f + waveSwell * .6f,
            w, h * .64f
        )
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(
        surfWave,
        Brush.verticalGradient(listOf(oceanCrest, oceanMid, oceanDeep), h * .60f, h)
    )

    // 浪壁内部亮青色折射高光带
    val waveGlow = Path().apply {
        moveTo(w * .48f, h * .89f)
        quadraticTo(w * .72f, h * .76f + waveSwell, w * .98f, h * .69f + waveSwell * .5f)
    }
    drawPath(waveGlow, Color(0xFF9DF2FF).copy(.30f - darkness * .12f), style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round))

    // 浪尖翻涌的白色泡沫弧线
    val crestFoam = Path().apply {
        moveTo(w * .62f, h * .77f + waveSwell)
        cubicTo(w * .74f, h * .67f + waveSwell, w * .85f, h * .595f + waveSwell, w, h * .64f)
    }
    drawPath(crestFoam, foamCol.copy(.82f), style = Stroke(3.2.dp.toPx(), cap = StrokeCap.Round))
    for (i in 0..7) {
        val u = i / 7f
        val fx = w * (.66f + u * .33f)
        val fy = h * (.74f - sin(u * PI.toFloat() * .78f) * .135f) + waveSwell + sin(t * 3f + i) * 1.5.dp.toPx()
        drawCircle(foamCol.copy(.65f), (2.4f + (i % 3) * 1.3f).dp.toPx(), Offset(fx, fy))
    }

    // 冲浪板下方水影与尾流白痕
    val wake = Path().apply {
        moveTo(w * .73f, h - mascotBottomPx - 2.dp.toPx() + waveSwell * .6f)
        quadraticTo(w * .84f, h - mascotBottomPx - 7.dp.toPx() + waveSwell * .4f, w * .98f, h - mascotBottomPx)
    }
    drawPath(wake, foamCol.copy(.68f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
}

private fun DrawScope.drawSummerSurfSprayForeground(t: Float, mascotBottomPx: Float) {
    val w = size.width
    val h = size.height
    val baseX = w * .76f
    val baseY = h - mascotBottomPx - 2.dp.toPx() + sin(t * 2.1f) * 2.dp.toPx()
    // 冲浪板尾飞溅的白色水花与泡沫粒子
    for (i in 0..9) {
        val u = (t * .92f + i * .10f) % 1f
        val px = baseX + u * 36.dp.toPx() + sin(i * 1.9f) * 4.dp.toPx()
        val py = baseY - sin(u * PI.toFloat()) * 13.dp.toPx() + u * 3.dp.toPx()
        val r = (1.5f + (1f - u) * 2.5f).dp.toPx()
        drawCircle(Color.White.copy((1f - u) * .80f), r, Offset(px, py))
    }
    // 底部前景轻浪白边
    for (i in 0..4) {
        val u = (t * .25f + i * .2f) % 1f
        val lx = w * (.42f + u * .52f)
        val ly = h - (10 + (i % 3) * 5).dp.toPx()
        drawOval(
            Color.White.copy(.28f * sin(u * PI.toFloat())),
            Offset(lx, ly),
            Size(18.dp.toPx(), 2.dp.toPx())
        )
    }
}

/**
 * 供课视图末卡复用的概览页寒假/暑假专属动态风景背景（含天空、雪坡/海浪与专属吉祥物）。
 */
@Composable
internal fun HolidayScenicBackdrop(
    isWinterHoliday: Boolean,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val motionEnabled = LocalLiquidGlassEnabled.current
    val clock = remember(isWinterHoliday) {
        val today = java.time.LocalDate.now()
        java.time.LocalDateTime.of(today, java.time.LocalTime.of(10, 30))
    }
    val spec = remember(clock, isWinterHoliday, isDark, motionEnabled) {
        sceneFor(
            clock = clock,
            festival = null,
            snowMode = com.glassous.betterhrbust.core.util.DebugWinterSnowMode.AUTO,
            isDark = isDark,
            motionEnabled = motionEnabled,
            vacation = if (isWinterHoliday) VacationTheme.WINTER else VacationTheme.SUMMER
        )
    }
    val colors = remember(spec) { sceneColors(spec) }
    val time = remember { mutableFloatStateOf(0f) }
    val progress = remember { mutableFloatStateOf(0f) }
    val heightPx = remember { mutableIntStateOf(0) }

    LaunchedEffect(motionEnabled) {
        if (!motionEnabled) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    time.floatValue += dt
                }
                lastNanos = frameNanos
            }
        }
    }

    ScenicLandscape(
        spec = spec,
        c = colors,
        festival = null,
        time = time,
        progress = progress,
        height = heightPx,
        textHeight = 0,
        inset = 16.dp,
        modifier = modifier.onSizeChanged { heightPx.intValue = it.height }
    )
}



@Composable
internal fun AutomaticThumbnail(modifier: Modifier) {
    val spec = remember {
        sceneFor(java.time.LocalDateTime.now(HarbinAstronomyCalculator.zone), null,
            com.glassous.betterhrbust.core.util.DebugWinterSnowMode.AUTO, false, false)
    }
    val time = remember { mutableFloatStateOf(0f) }
    val height = remember { mutableIntStateOf(0) }
    ScenicLandscape(spec, sceneColors(spec), null, time, time, height, 0, 0.dp,
        modifier.onSizeChanged { height.intValue = it.height })
}
