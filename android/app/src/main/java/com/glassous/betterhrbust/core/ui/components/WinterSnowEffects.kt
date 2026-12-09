package com.glassous.betterhrbust.core.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

@Immutable
private data class SnowflakeSpec(
    val baseX: Float,
    val initialY: Float,
    val radiusDp: Float,
    val speed: Float,
    val swayAmp: Float,
    val swayFreq: Float,
    val phase: Float,
    val baseAlpha: Float
)

private fun buildSnowflakes(count: Int = 34): List<SnowflakeSpec> {
    val rng = Random(20261201)
    return List(count) { index ->
        val depth = when {
            index % 5 == 0 -> 2 // 近景大白点
            index % 2 == 0 -> 1 // 中景白点
            else -> 0           // 远景小白点
        }
        val radiusDp = when (depth) {
            2 -> 2.5f + rng.nextFloat() * 1.1f
            1 -> 1.8f + rng.nextFloat() * 0.7f
            else -> 1.1f + rng.nextFloat() * 0.55f
        }
        val speed = when (depth) {
            2 -> 0.088f + rng.nextFloat() * 0.032f
            1 -> 0.062f + rng.nextFloat() * 0.024f
            else -> 0.042f + rng.nextFloat() * 0.018f
        }
        val baseAlpha = when (depth) {
            2 -> 0.82f + rng.nextFloat() * 0.16f
            1 -> 0.62f + rng.nextFloat() * 0.22f
            else -> 0.40f + rng.nextFloat() * 0.20f
        }
        SnowflakeSpec(
            baseX = (index + 0.15f + rng.nextFloat() * 0.7f) / count,
            initialY = rng.nextFloat(),
            radiusDp = radiusDp,
            speed = speed,
            swayAmp = 0.012f + rng.nextFloat() * 0.022f,
            swayFreq = 0.65f + rng.nextFloat() * 0.85f,
            phase = rng.nextFloat() * (2f * PI.toFloat()),
            baseAlpha = baseAlpha
        )
    }
}

/**
 * 概览页顶部冬日冷色天空氛围层（位于内容下方）。
 * 在浅色主题下为白色雪花提供柔和对比底色，在深色主题下营造静谧冷夜感。
 */
@Composable
fun DashboardWinterSkyBackdrop(
    isDark: Boolean,
    scrollFade: Float,
    modifier: Modifier = Modifier
) {
    val fade = scrollFade.coerceIn(0f, 1f)
    if (fade <= 0.01f) return

    Canvas(modifier = modifier.fillMaxWidth()) {
        val topColor = if (isDark) {
            Color(0xFF1B3458).copy(alpha = 0.34f * fade)
        } else {
            Color(0xFFC7DEFF).copy(alpha = 0.42f * fade)
        }
        val midColor = if (isDark) {
            Color(0xFF172B47).copy(alpha = 0.12f * fade)
        } else {
            Color(0xFFDBEAFE).copy(alpha = 0.16f * fade)
        }
        drawRect(
            brush = Brush.verticalGradient(
                0f to topColor,
                0.55f to midColor,
                1f to Color.Transparent
            )
        )
    }
}

/**
 * 概览页顶部下雪前景层（纯 Canvas 绘制，不拦截任何触控事件）。
 *
 * @param isDark 是否深色主题
 * @param scrollFade 随列表向下滚动的淡出系数（0f..1f）
 */
@Composable
fun DashboardTopSnowfallOverlay(
    isDark: Boolean,
    scrollFade: Float,
    modifier: Modifier = Modifier
) {
    val flakes = remember { buildSnowflakes(count = 34) }
    var elapsedSec by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var lastFrameNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val dt = ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    elapsedSec += dt
                }
                lastFrameNanos = frameNanos
            }
        }
    }

    val fade = scrollFade.coerceIn(0f, 1f)
    if (fade <= 0.01f) return

    Canvas(modifier = modifier.fillMaxWidth()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val dotColor = if (isDark) Color(0xFFF8FBFF) else Color.White

        for (i in flakes.indices) {
            val f = flakes[i]
            val progressY = (f.initialY + elapsedSec * f.speed) % 1f
            // 顶部柔和淡入，底部 35% 柔和淡出，避免硬边界截断
            val verticalEnvelope = when {
                progressY < 0.08f -> progressY / 0.08f
                progressY > 0.65f -> ((1f - progressY) / 0.35f).coerceIn(0f, 1f)
                else -> 1f
            }
            val alpha = f.baseAlpha * verticalEnvelope * fade
            if (alpha <= 0.02f) continue

            val sway = sin(elapsedSec * f.swayFreq + f.phase) * f.swayAmp
            val cx = ((f.baseX + sway) % 1f + 1f) % 1f * w
            val cy = progressY * h
            val r = f.radiusDp.dp.toPx()

            drawCircle(
                color = dotColor.copy(alpha = alpha),
                radius = r,
                center = Offset(cx, cy)
            )
        }
    }
}

/**
 * 概览页首卡（未来课程 Hero 卡片）的冬日积雪与略微冰封包裹容器。
 *
 * - 关闭时直接透传 [content]，无额外布局与绘制开销。
 * - 开启时在顶部预留 4dp 空间使积雪自然覆盖于卡片顶沿与两侧圆角，并在卡片 32dp 圆角轮廓内
 *   叠加淡冰雾、冰晶高光描边以及克制的小冰棱。
 */
@Composable
fun WinterFrostedHeroCardContainer(
    enabled: Boolean,
    isDark: Boolean,
    springFestivalPaperCut: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    if (!enabled && !springFestivalPaperCut) {
        content()
        return
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = if (enabled) 4.dp else 0.dp)
    ) {
        content()

        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val cornerRadiusPx = 32.dp.toPx().coerceAtMost(minOf(w, h) / 2f)
            val cardPath = Path().apply {
                addRoundRect(
                    RoundRect(
                        rect = Rect(0f, 0f, w, h),
                        cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx)
                    )
                )
            }

            val snowPath = if (enabled) buildSnowCapPath(width = w, cornerRadius = cornerRadiusPx) else null

            // 1. 卡片内部的凝冰效果、积雪底影与（除夕/春节专属）窗花剪纸艺术（裁剪在 32dp 圆角内）
            clipPath(cardPath) {
                if (springFestivalPaperCut) {
                    drawSpringFestivalPaperCutOverlay(width = w, height = h, isDark = isDark)
                }

                if (enabled) {
                    // 顶部淡冰雾层：克制透明度，不干扰标题与时间胶囊可读性
                    val frostHeight = 46.dp.toPx().coerceAtMost(h * 0.55f)
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to if (isDark) Color(0xFFBAE6FD).copy(alpha = 0.20f) else Color(0xFFE6F4FF).copy(alpha = 0.44f),
                            0.55f to if (isDark) Color(0xFF7DD3FC).copy(alpha = 0.07f) else Color(0xFFD6ECFF).copy(alpha = 0.16f),
                            1f to Color.Transparent,
                            startY = 0f,
                            endY = frostHeight
                        ),
                        size = Size(w, frostHeight)
                    )

                    // 顶部冰晶高光描边（沿顶部圆角延伸并在两侧柔和衰减）
                    val rimStrokePx = 1.4.dp.toPx()
                    val rimFadeY = 56.dp.toPx().coerceAtMost(h * 0.6f)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0f to if (isDark) Color(0xFFE0F2FE).copy(alpha = 0.50f) else Color.White.copy(alpha = 0.85f),
                            0.45f to if (isDark) Color(0xFF7DD3FC).copy(alpha = 0.22f) else Color(0xFFBAE6FD).copy(alpha = 0.42f),
                            1f to Color.Transparent,
                            startY = 0f,
                            endY = rimFadeY
                        ),
                        topLeft = Offset(rimStrokePx / 2f, rimStrokePx / 2f),
                        size = Size(w - rimStrokePx, h - rimStrokePx),
                        cornerRadius = CornerRadius(cornerRadiusPx - rimStrokePx / 2f, cornerRadiusPx - rimStrokePx / 2f),
                        style = Stroke(width = rimStrokePx)
                    )

                    // 略微冰封的细小冰棱（挂在积雪下沿，严格控制在顶部安全留白内）
                    drawDelicateIcicles(width = w, isDark = isDark)

                    // 柔和冰蓝底影（裁剪在卡片内），确保浅色纯白卡片上积雪轮廓分明
                    if (snowPath != null) {
                        translate(top = 2.dp.toPx()) {
                            drawPath(
                                path = snowPath,
                                color = if (isDark) {
                                    Color(0xFF020617).copy(alpha = 0.34f)
                                } else {
                                    Color(0xFF6488B8).copy(alpha = 0.18f)
                                }
                            )
                        }
                    }
                }
            }

            if (enabled && snowPath != null) {
                // 2. 顶部完整包覆双侧圆角的自然起伏积雪层
                drawPath(
                    path = snowPath,
                    brush = Brush.verticalGradient(
                        0f to Color.White,
                        0.55f to if (isDark) Color(0xFFEAF5FF) else Color(0xFFF5FAFF),
                        1f to if (isDark) Color(0xFFCDE6FF) else Color(0xFFDCEEFF),
                        startY = (-3).dp.toPx(),
                        endY = cornerRadiusPx
                    )
                )

                // 积雪表层细微高光描边
                drawPath(
                    path = snowPath,
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.95f),
                        0.55f to Color(0xFFBAE6FD).copy(alpha = if (isDark) 0.32f else 0.42f),
                        1f to Color.Transparent,
                        startY = (-3).dp.toPx(),
                        endY = cornerRadiusPx
                    ),
                    style = Stroke(width = 0.9.dp.toPx())
                )
            }
        }
    }
}

/**
 * 构建完整覆盖 Hero 卡片顶边与左右 32dp 圆角的自然起伏积雪路径。
 * 左右两侧精确沿卡片 32dp 圆弧包覆至垂直边缘（x = 0 与 x = width），消除两侧露空。
 */
private fun DrawScope.buildSnowCapPath(width: Float, cornerRadius: Float): Path {
    val r = cornerRadius
    val flatSpan = (width - 2f * r).coerceAtLeast(1f)
    fun fx(fraction: Float) = r + flatSpan * fraction

    val riseHigh = (-2.8).dp.toPx()
    val riseMid = (-1.6).dp.toPx()
    val riseDip = (-0.4).dp.toPx()

    val bellyDeep = 12.dp.toPx()
    val bellyMid = 9.dp.toPx()
    val bellyThin = 6.dp.toPx()

    return Path().apply {
        // 1. 左上圆角外缘：从最左侧切点 (0, r) 沿 32dp 圆弧完整包覆到顶部切点 (r, 0)
        arcTo(
            rect = Rect(0f, 0f, 2f * r, 2f * r),
            startAngleDegrees = 180f,
            sweepAngleDegrees = 90f,
            forceMoveTo = true
        )

        // 2. 顶部平直段：柔和隆起的自然雪丘（两端水平相切，无缝衔接双侧圆角）
        cubicTo(
            fx(0.10f), 0f,
            fx(0.18f), riseHigh,
            fx(0.30f), riseHigh
        )
        cubicTo(
            fx(0.42f), riseHigh,
            fx(0.47f), riseDip,
            fx(0.56f), riseMid
        )
        cubicTo(
            fx(0.67f), riseHigh * 0.92f,
            fx(0.84f), 0f,
            width - r, 0f
        )

        // 3. 右上圆角外缘：从 (width - r, 0) 沿 32dp 圆弧完整包覆到最右侧切点 (width, r)
        arcTo(
            rect = Rect(width - 2f * r, 0f, width, 2f * r),
            startAngleDegrees = 270f,
            sweepAngleDegrees = 90f,
            forceMoveTo = false
        )

        // 4. 右侧圆角内收：从 (width, r) 平滑收薄并过渡到顶边下方积雪下沿
        cubicTo(
            width - 2.dp.toPx(), r * 0.46f,
            width - r * 0.52f, bellyMid,
            fx(0.95f), bellyMid
        )

        // 5. 中段积雪下沿自然波浪
        cubicTo(
            fx(0.82f), bellyDeep,
            fx(0.74f), bellyThin,
            fx(0.62f), bellyThin + 1.2.dp.toPx()
        )
        cubicTo(
            fx(0.50f), bellyDeep * 1.05f,
            fx(0.40f), bellyDeep * 0.95f,
            fx(0.30f), bellyThin + 0.8.dp.toPx()
        )
        cubicTo(
            fx(0.20f), bellyThin,
            fx(0.12f), bellyDeep * 0.96f,
            fx(0.05f), bellyMid
        )

        // 6. 左侧圆角内收：平滑过渡回最左侧切点 (0, r)
        cubicTo(
            r * 0.52f, bellyMid,
            2.dp.toPx(), r * 0.46f,
            0f, r
        )
        close()
    }
}

/**
 * 在积雪下沿点缀数根克制的半透明小冰棱，体现「略微冰封」质感。
 */
private fun DrawScope.drawDelicateIcicles(width: Float, isDark: Boolean) {
    // (水平位置比例, 顶部起始 y(dp), 冰棱长度(dp), 根部半宽(dp))
    val icicles = arrayOf(
        floatArrayOf(0.18f, 8.5f, 8.0f, 2.1f),
        floatArrayOf(0.33f, 6.5f, 5.5f, 1.6f),
        floatArrayOf(0.51f, 9.0f, 9.0f, 2.2f),
        floatArrayOf(0.71f, 7.2f, 6.2f, 1.7f),
        floatArrayOf(0.83f, 8.5f, 7.8f, 2.0f)
    )

    val topColor = if (isDark) Color(0xFFE0F2FE).copy(alpha = 0.52f) else Color(0xFFD6EEFF).copy(alpha = 0.72f)
    val tipColor = if (isDark) Color(0xFF7DD3FC).copy(alpha = 0.14f) else Color(0xFF93C5FD).copy(alpha = 0.22f)
    val glintColor = Color.White.copy(alpha = if (isDark) 0.45f else 0.75f)

    for (spec in icicles) {
        val cx = width * spec[0]
        val topY = spec[1].dp.toPx()
        val len = spec[2].dp.toPx()
        val halfW = spec[3].dp.toPx()
        val tipY = topY + len

        val path = Path().apply {
            moveTo(cx - halfW, topY)
            quadraticTo(cx - halfW * 0.45f, topY + len * 0.62f, cx, tipY)
            quadraticTo(cx + halfW * 0.45f, topY + len * 0.62f, cx + halfW, topY)
            close()
        }

        drawPath(
            path = path,
            brush = Brush.verticalGradient(
                0f to topColor,
                0.7f to tipColor,
                1f to tipColor.copy(alpha = 0.05f),
                startY = topY,
                endY = tipY
            )
        )

        // 左侧极细冰晶反光高光
        drawLine(
            color = glintColor,
            start = Offset(cx - halfW * 0.28f, topY + 1.dp.toPx()),
            end = Offset(cx - halfW * 0.06f, topY + len * 0.65f),
            strokeWidth = 0.8.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

/**
 * 除夕与春节专属：在概览 Hero 卡片圆角轮廓内部绘制传统窗花剪纸艺术（四角回纹窗棂 + 右侧八瓣团花窗花）。
 */
private fun DrawScope.drawSpringFestivalPaperCutOverlay(
    width: Float,
    height: Float,
    isDark: Boolean
) {
    val crimson = if (isDark) Color(0xFFF87171) else Color(0xFFDC2626)
    val gold = if (isDark) Color(0xFFFDE047) else Color(0xFFD97706)

    // 1. 右侧暖红金渐变喜庆底晕，保持左侧文字高对比度
    drawRect(
        brush = Brush.horizontalGradient(
            0f to Color.Transparent,
            0.42f to crimson.copy(alpha = if (isDark) 0.05f else 0.04f),
            1f to crimson.copy(alpha = if (isDark) 0.16f else 0.12f),
            startX = 0f,
            endX = width
        ),
        size = Size(width, height)
    )

    // 2. 四角回纹窗棂角花（内嵌于 32dp 圆角内侧，留出顶部积雪带）
    val cornerInset = 11.dp.toPx()
    val topInset = 13.dp.toPx()
    val fretSize = 14.dp.toPx()
    val fretColor = crimson.copy(alpha = if (isDark) 0.34f else 0.28f)
    drawPaperCutCornerFret(Offset(cornerInset, topInset), fretSize, dirX = 1f, dirY = 1f, color = fretColor)
    drawPaperCutCornerFret(Offset(width - cornerInset, topInset), fretSize, dirX = -1f, dirY = 1f, color = fretColor)
    drawPaperCutCornerFret(Offset(cornerInset, height - cornerInset), fretSize, dirX = 1f, dirY = -1f, color = fretColor)
    drawPaperCutCornerFret(Offset(width - cornerInset, height - cornerInset), fretSize, dirX = -1f, dirY = -1f, color = fretColor)

    // 3. 右侧主体八瓣镂空团花窗花剪纸
    val mainRadius = minOf(height * 0.39f, 34.dp.toPx())
    val mainCenter = Offset(width - 48.dp.toPx(), height * 0.54f)
    drawCircle(
        color = crimson.copy(alpha = if (isDark) 0.12f else 0.08f),
        radius = mainRadius * 1.18f,
        center = mainCenter
    )
    drawPaperCutMedallion(
        center = mainCenter,
        radius = mainRadius,
        primaryColor = crimson,
        accentColor = gold,
        alpha = if (isDark) 0.58f else 0.50f
    )

    // 4. 伴生小号窗花与菱格剪纸点缀
    val subCenter = Offset(width - 92.dp.toPx(), height * 0.70f)
    if (subCenter.x > width * 0.45f) {
        drawPaperCutMedallion(
            center = subCenter,
            radius = minOf(height * 0.20f, 16.dp.toPx()),
            primaryColor = crimson,
            accentColor = gold,
            alpha = if (isDark) 0.32f else 0.26f
        )
    }
    // 顶部细长剪纸菱格虚线连接窗花
    val latticeY = height - 8.5.dp.toPx()
    val step = 10.dp.toPx()
    var lx = width * 0.46f
    while (lx < width - 28.dp.toPx()) {
        val d = 2.2.dp.toPx()
        val diamond = Path().apply {
            moveTo(lx, latticeY - d)
            lineTo(lx + d, latticeY)
            lineTo(lx, latticeY + d)
            lineTo(lx - d, latticeY)
            close()
        }
        drawPath(
            path = diamond,
            color = gold.copy(alpha = if (isDark) 0.34f else 0.28f),
            style = Stroke(width = 0.9.dp.toPx())
        )
        lx += step
    }
}
