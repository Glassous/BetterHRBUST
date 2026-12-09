package com.glassous.betterhrbust.core.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal fun DrawScope.drawSnowContactShadow(
    center: Offset,
    width: Float,
    height: Float,
    isDark: Boolean
) {
    drawOval(
        color = if (isDark) {
            Color(0xFF0F172A).copy(alpha = 0.34f)
        } else {
            Color(0xFF6488B8).copy(alpha = 0.20f)
        },
        topLeft = Offset(center.x - width / 2f, center.y - height / 2f),
        size = Size(width, height)
    )
}

internal enum class PineStyle {
    CLASSIC_GREEN,
    BLUE_SPRUCE
}

/**
 * 绘制多层写实圣诞松树：
 * - 5 层自然下垂且带羽毛状针叶锯齿的松枝；
 * - 支持经典冷杉绿（圣诞）与冬夜蓝灰冷杉（平安夜 / 元旦）；
 * - 枝梢带自然落雪，主树可缀以灯串、彩球与发光树顶金星。
 */
internal fun DrawScope.drawRealisticPineTree(
    centerX: Float,
    baseY: Float,
    treeHeight: Float,
    treeWidth: Float,
    isDark: Boolean,
    isMain: Boolean,
    twinklePhase: Float,
    style: PineStyle = PineStyle.CLASSIC_GREEN,
    showGarlandAndOrnaments: Boolean = isMain,
    showTopStar: Boolean = isMain
) {
    val trunkW = treeWidth * 0.14f
    val trunkH = treeHeight * 0.13f
    drawRoundRect(
        brush = Brush.horizontalGradient(
            0f to Color(0xFF4A2E1B),
            0.55f to Color(0xFF6F472B),
            1f to Color(0xFF3E2414),
            startX = centerX - trunkW / 2f,
            endX = centerX + trunkW / 2f
        ),
        topLeft = Offset(centerX - trunkW / 2f, baseY - trunkH),
        size = Size(trunkW, trunkH + 1.dp.toPx()),
        cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
    )

    val foliageBottom = baseY - trunkH + 3.dp.toPx()
    val foliageHeight = treeHeight - trunkH
    val foliageTop = foliageBottom - foliageHeight

    val tiers = arrayOf(
        floatArrayOf(0.60f, 1.00f, 1.00f, 7f),
        floatArrayOf(0.42f, 0.80f, 0.86f, 6f),
        floatArrayOf(0.26f, 0.61f, 0.70f, 5f),
        floatArrayOf(0.11f, 0.43f, 0.52f, 4f),
        floatArrayOf(0.00f, 0.25f, 0.34f, 3f)
    )

    val deepShadow: Color
    val midPine: Color
    val lightNeedle: Color
    when (style) {
        PineStyle.CLASSIC_GREEN -> {
            deepShadow = if (isMain) {
                if (isDark) Color(0xFF0F3D28) else Color(0xFF103A24)
            } else {
                if (isDark) Color(0xFF123A2B) else Color(0xFF1B4B36)
            }
            midPine = if (isMain) {
                if (isDark) Color(0xFF226F47) else Color(0xFF1E643E)
            } else {
                if (isDark) Color(0xFF1E5C42) else Color(0xFF2B6F4E)
            }
            lightNeedle = if (isMain) {
                if (isDark) Color(0xFF3E9E69) else Color(0xFF358A58)
            } else {
                if (isDark) Color(0xFF2F7D5A) else Color(0xFF428B65)
            }
        }
        PineStyle.BLUE_SPRUCE -> {
            deepShadow = if (isDark) Color(0xFF1B2E4B) else Color(0xFF284266)
            midPine = if (isDark) Color(0xFF2D4C73) else Color(0xFF3D618C)
            lightNeedle = if (isDark) Color(0xFF4F78A8) else Color(0xFF5D87B8)
        }
    }

    val snowBrushTop = Color.White.copy(alpha = if (isDark) 0.86f else 0.95f)
    val snowBrushBot = Color(0xFFD8EEFF).copy(alpha = if (isDark) 0.46f else 0.68f)

    for (idx in tiers.indices) {
        val tier = tiers[idx]
        val topY = foliageTop + foliageHeight * tier[0]
        val botY = foliageTop + foliageHeight * tier[1]
        val halfW = (treeWidth * tier[2]) * 0.5f
        val scallops = tier[3].toInt()
        val tierH = botY - topY

        val boughPath = Path().apply {
            moveTo(centerX, topY)
            cubicTo(
                centerX + halfW * 0.32f, topY + tierH * 0.42f,
                centerX + halfW * 0.78f, topY + tierH * 0.74f,
                centerX + halfW, botY - tierH * 0.08f
            )
            val stepX = (2f * halfW) / scallops
            for (s in 0 until scallops) {
                val xRight = centerX + halfW - s * stepX
                val xMid = xRight - stepX * 0.5f
                val xLeft = xRight - stepX
                val droop = if (s == 0 || s == scallops - 1) tierH * 0.08f else tierH * 0.16f
                quadraticTo(xMid, botY + droop, xLeft, botY - tierH * 0.06f)
            }
            cubicTo(
                centerX - halfW * 0.78f, topY + tierH * 0.74f,
                centerX - halfW * 0.32f, topY + tierH * 0.42f,
                centerX, topY
            )
            close()
        }

        drawPath(
            path = boughPath,
            brush = Brush.linearGradient(
                0f to lightNeedle,
                0.48f to midPine,
                1f to deepShadow,
                start = Offset(centerX - halfW * 0.35f, topY),
                end = Offset(centerX + halfW * 0.45f, botY + tierH * 0.15f)
            )
        )

        val needleColor = lightNeedle.copy(alpha = 0.42f)
        val needleCount = scallops + 1
        for (n in 1 until needleCount) {
            val frac = n.toFloat() / needleCount - 0.5f
            val sx = centerX + frac * halfW * 1.45f
            val sy = topY + tierH * (0.38f + (n % 2) * 0.14f)
            drawLine(
                color = needleColor,
                start = Offset(sx, sy),
                end = Offset(sx + frac * 4.dp.toPx(), botY - tierH * 0.08f),
                strokeWidth = 0.85.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        val snowTipPath = Path().apply {
            val snowOffset = if (idx % 2 == 0) 0.18f else -0.14f
            val sx1 = centerX + halfW * (snowOffset - 0.54f)
            val sx2 = centerX + halfW * (snowOffset + 0.50f)
            val sy = botY - tierH * 0.12f
            moveTo(sx1, sy)
            quadraticTo(centerX + halfW * snowOffset, sy - tierH * 0.22f, sx2, sy)
            quadraticTo(centerX + halfW * snowOffset, sy + tierH * 0.12f, sx1, sy)
            close()
        }
        drawPath(
            path = snowTipPath,
            brush = Brush.verticalGradient(
                0f to snowBrushTop,
                1f to snowBrushBot,
                startY = botY - tierH * 0.30f,
                endY = botY
            )
        )
    }

    if (showGarlandAndOrnaments) {
        val garlandColor = Color(0xFFFDE68A).copy(alpha = if (isDark) 0.65f else 0.75f)
        val garlandBands = arrayOf(
            Triple(0.32f, -0.26f, 0.24f),
            Triple(0.56f, -0.35f, 0.34f),
            Triple(0.79f, -0.42f, 0.40f)
        )
        for ((yFrac, lFrac, rFrac) in garlandBands) {
            val y = foliageTop + foliageHeight * yFrac
            val lx = centerX + treeWidth * lFrac
            val rx = centerX + treeWidth * rFrac
            val strand = Path().apply {
                moveTo(lx, y - 2.dp.toPx())
                quadraticTo((lx + rx) * 0.5f, y + 4.5.dp.toPx(), rx, y + 1.5.dp.toPx())
            }
            drawPath(
                path = strand,
                color = garlandColor,
                style = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        val ornamentPulse = 0.78f + 0.22f * ((sin(twinklePhase * 1.2f) + 1f) * 0.5f)
        val ornaments = if (style == PineStyle.BLUE_SPRUCE) {
            arrayOf(
                Triple(Offset(centerX - treeWidth * 0.14f, foliageTop + foliageHeight * 0.32f), Color(0xFFFDE68A), 1.9f),
                Triple(Offset(centerX + treeWidth * 0.16f, foliageTop + foliageHeight * 0.48f), Color(0xFFFBBF24), 2.0f),
                Triple(Offset(centerX - treeWidth * 0.20f, foliageTop + foliageHeight * 0.68f), Color(0xFFFFFBEB), 1.9f),
                Triple(Offset(centerX + treeWidth * 0.18f, foliageTop + foliageHeight * 0.78f), Color(0xFFFDE047), 2.0f)
            )
        } else {
            arrayOf(
                Triple(Offset(centerX - treeWidth * 0.14f, foliageTop + foliageHeight * 0.28f), Color(0xFFDC2626), 2.1f),
                Triple(Offset(centerX + treeWidth * 0.16f, foliageTop + foliageHeight * 0.39f), Color(0xFFF59E0B), 2.2f),
                Triple(Offset(centerX - treeWidth * 0.22f, foliageTop + foliageHeight * 0.54f), Color(0xFF2563EB), 2.1f),
                Triple(Offset(centerX + treeWidth * 0.06f, foliageTop + foliageHeight * 0.59f), Color(0xFFDC2626), 2.2f),
                Triple(Offset(centerX + treeWidth * 0.27f, foliageTop + foliageHeight * 0.72f), Color(0xFFF59E0B), 2.2f),
                Triple(Offset(centerX - treeWidth * 0.28f, foliageTop + foliageHeight * 0.80f), Color(0xFFDC2626), 2.2f),
                Triple(Offset(centerX - treeWidth * 0.02f, foliageTop + foliageHeight * 0.84f), Color(0xFFFBBF24), 2.1f),
                Triple(Offset(centerX + treeWidth * 0.22f, foliageTop + foliageHeight * 0.88f), Color(0xFF3B82F6), 2.0f)
            )
        }
        for ((pos, color, rDp) in ornaments) {
            val r = rDp.dp.toPx()
            if (isDark) {
                drawCircle(
                    color = color.copy(alpha = 0.28f * ornamentPulse),
                    radius = r * 1.9f,
                    center = pos
                )
            }
            drawCircle(color = color.copy(alpha = 0.94f), radius = r, center = pos)
            drawCircle(
                color = Color.White.copy(alpha = 0.78f),
                radius = r * 0.34f,
                center = Offset(pos.x - r * 0.28f, pos.y - r * 0.28f)
            )
        }
    }

    if (showTopStar) {
        val starCenter = Offset(centerX, foliageTop - 1.5.dp.toPx())
        val starPulse = 0.65f + 0.35f * ((sin(twinklePhase) + 1f) * 0.5f)
        drawCircle(
            color = Color(0xFFFDE047).copy(alpha = (if (isDark) 0.38f else 0.24f) * starPulse),
            radius = 8.dp.toPx(),
            center = starCenter
        )
        drawFivePointStar(
            center = starCenter,
            outerRadius = 5.0.dp.toPx(),
            innerRadius = 2.2.dp.toPx(),
            color = Color(0xFFFACC15)
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.75f * starPulse),
            radius = 1.4.dp.toPx(),
            center = starCenter
        )
    }
}

internal fun DrawScope.drawFestiveGarlandLights(
    startX: Float,
    endX: Float,
    topY: Float,
    sag: Float,
    phase: Float,
    isDark: Boolean,
    bulbPalette: Array<Color> = arrayOf(
        Color(0xFFEF4444),
        Color(0xFFFBBF24),
        Color(0xFF22C55E),
        Color(0xFF60A5FA),
        Color(0xFFEF4444),
        Color(0xFFFBBF24),
        Color(0xFF22C55E)
    )
) {
    if (endX <= startX + 24f) return
    val midX = (startX + endX) * 0.5f
    val wirePath = Path().apply {
        moveTo(startX, topY)
        quadraticTo(midX, topY + sag * 2f, endX, topY + 2.dp.toPx())
    }
    drawPath(
        path = wirePath,
        color = if (isDark) Color(0xFF476257).copy(alpha = 0.68f) else Color(0xFF4A6B5D).copy(alpha = 0.44f),
        style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
    )

    val bulbCount = bulbPalette.size
    val bulbRadius = 2.2.dp.toPx()

    for (i in 0 until bulbCount) {
        val t = (i + 0.55f) / (bulbCount + 0.1f)
        val oneMinusT = 1f - t
        val bx = oneMinusT * oneMinusT * startX +
            2f * oneMinusT * t * midX +
            t * t * endX
        val by = oneMinusT * oneMinusT * topY +
            2f * oneMinusT * t * (topY + sag * 2f) +
            t * t * (topY + 2.dp.toPx()) + 2.4.dp.toPx()

        val pulse = 0.60f + 0.40f * ((sin(phase + i * 1.1f) + 1f) * 0.5f)
        val c = bulbPalette[i]

        drawCircle(
            color = c.copy(alpha = (if (isDark) 0.34f else 0.22f) * pulse),
            radius = bulbRadius * 2.2f,
            center = Offset(bx, by)
        )
        drawCircle(
            color = c.copy(alpha = 0.85f + 0.15f * pulse),
            radius = bulbRadius,
            center = Offset(bx, by)
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.7f * pulse),
            radius = bulbRadius * 0.35f,
            center = Offset(bx - bulbRadius * 0.25f, by - bulbRadius * 0.25f)
        )
    }
}

internal fun DrawScope.drawFivePointStar(
    center: Offset,
    outerRadius: Float,
    innerRadius: Float,
    color: Color
) {
    val path = Path()
    for (i in 0 until 10) {
        val radius = if (i % 2 == 0) outerRadius else innerRadius
        val angle = (-PI / 2.0 + i * PI / 5.0).toFloat()
        val x = center.x + cos(angle) * radius
        val y = center.y + sin(angle) * radius
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path = path, color = color)
}

internal fun DrawScope.drawFourPointSparkle(
    center: Offset,
    radius: Float,
    color: Color
) {
    val inner = radius * 0.26f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticTo(center.x + inner * 0.3f, center.y - inner * 0.3f, center.x + radius, center.y)
        quadraticTo(center.x + inner * 0.3f, center.y + inner * 0.3f, center.x, center.y + radius)
        quadraticTo(center.x - inner * 0.3f, center.y + inner * 0.3f, center.x - radius, center.y)
        quadraticTo(center.x - inner * 0.3f, center.y - inner * 0.3f, center.x, center.y - radius)
        close()
    }
    drawPath(path = path, color = color)
}

internal fun DrawScope.drawCrescentMoon(
    center: Offset,
    radius: Float,
    moonColor: Color,
    glowColor: Color
) {
    drawCircle(
        color = glowColor,
        radius = radius * 1.65f,
        center = center
    )
    val moonPath = Path().apply {
        moveTo(center.x + radius * 0.25f, center.y - radius)
        cubicTo(
            center.x - radius * 0.95f, center.y - radius * 0.72f,
            center.x - radius * 0.95f, center.y + radius * 0.72f,
            center.x + radius * 0.25f, center.y + radius
        )
        cubicTo(
            center.x - radius * 0.36f, center.y + radius * 0.56f,
            center.x - radius * 0.36f, center.y - radius * 0.56f,
            center.x + radius * 0.25f, center.y - radius
        )
        close()
    }
    drawPath(path = moonPath, color = moonColor)
}

internal fun DrawScope.drawGiftBox(
    bottomLeft: Offset,
    boxWidth: Float,
    boxHeight: Float,
    boxColor: Color,
    ribbonColor: Color
) {
    val top = bottomLeft.y - boxHeight
    val left = bottomLeft.x
    val corner = CornerRadius(2.dp.toPx(), 2.dp.toPx())

    drawRoundRect(
        color = boxColor,
        topLeft = Offset(left, top),
        size = Size(boxWidth, boxHeight),
        cornerRadius = corner
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.14f),
        topLeft = Offset(left - 0.8.dp.toPx(), top),
        size = Size(boxWidth + 1.6.dp.toPx(), boxHeight * 0.28f),
        cornerRadius = corner
    )
    val ribbonW = 2.4.dp.toPx()
    drawRect(
        color = ribbonColor,
        topLeft = Offset(left + (boxWidth - ribbonW) / 2f, top),
        size = Size(ribbonW, boxHeight)
    )
    drawRect(
        color = ribbonColor,
        topLeft = Offset(left, top + boxHeight * 0.44f),
        size = Size(boxWidth, ribbonW * 0.85f)
    )
    val bowCenterX = left + boxWidth / 2f
    val bowRadius = 2.2.dp.toPx()
    drawCircle(
        color = ribbonColor,
        radius = bowRadius,
        center = Offset(bowCenterX - bowRadius * 0.85f, top - 0.8.dp.toPx()),
        style = Stroke(width = 1.2.dp.toPx())
    )
    drawCircle(
        color = ribbonColor,
        radius = bowRadius,
        center = Offset(bowCenterX + bowRadius * 0.85f, top - 0.8.dp.toPx()),
        style = Stroke(width = 1.2.dp.toPx())
    )
}

internal fun DrawScope.drawCandyCane(
    baseCenter: Offset,
    heightPx: Float
) {
    rotate(degrees = -14f, pivot = baseCenter) {
        val hookR = heightPx * 0.19f
        val strokeW = 3.2.dp.toPx()
        val stemTopY = baseCenter.y - heightPx + hookR

        val canePath = Path().apply {
            moveTo(baseCenter.x, baseCenter.y)
            lineTo(baseCenter.x, stemTopY)
            arcTo(
                rect = Rect(
                    left = baseCenter.x - 2f * hookR,
                    top = stemTopY - hookR,
                    right = baseCenter.x,
                    bottom = stemTopY + hookR
                ),
                startAngleDegrees = 0f,
                sweepAngleDegrees = -180f,
                forceMoveTo = false
            )
        }
        drawPath(
            path = canePath,
            color = Color(0xFFFFFBFB),
            style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        val stripeColor = Color(0xFFE03A3E)
        val stripeH = strokeW * 0.65f
        for (k in 0..2) {
            val sy = baseCenter.y - heightPx * (0.20f + k * 0.22f)
            drawLine(
                color = stripeColor,
                start = Offset(baseCenter.x - strokeW * 0.35f, sy - stripeH * 0.35f),
                end = Offset(baseCenter.x + strokeW * 0.35f, sy + stripeH * 0.35f),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        drawCircle(
            color = stripeColor,
            radius = strokeW * 0.42f,
            center = Offset(baseCenter.x - hookR, stemTopY - hookR)
        )
    }
}

internal fun DrawScope.drawHollyCluster(
    center: Offset,
    scale: Float,
    isDark: Boolean
) {
    val leafColor = if (isDark) Color(0xFF2F855A) else Color(0xFF27794D)
    val leafLen = 9.dp.toPx() * scale
    val leafW = 4.2.dp.toPx() * scale

    for (angleDeg in floatArrayOf(-32f, 26f)) {
        rotate(degrees = angleDeg, pivot = center) {
            val leaf = Path().apply {
                moveTo(center.x, center.y)
                quadraticTo(center.x + leafLen * 0.45f, center.y - leafW, center.x + leafLen, center.y)
                quadraticTo(center.x + leafLen * 0.45f, center.y + leafW, center.x, center.y)
                close()
            }
            drawPath(path = leaf, color = leafColor)
        }
    }
    val berryR = 2.0.dp.toPx() * scale
    val berryColor = Color(0xFFDC2626)
    val berries = arrayOf(
        Offset(center.x - berryR * 0.6f, center.y - berryR * 0.3f),
        Offset(center.x + berryR * 0.65f, center.y - berryR * 0.1f),
        Offset(center.x, center.y + berryR * 0.75f)
    )
    for (b in berries) {
        drawCircle(color = berryColor, radius = berryR, center = b)
        drawCircle(
            color = Color.White.copy(alpha = 0.6f),
            radius = berryR * 0.32f,
            center = Offset(b.x - berryR * 0.25f, b.y - berryR * 0.25f)
        )
    }
}

internal fun DrawScope.drawSnowyFence(
    startX: Float,
    endX: Float,
    baseY: Float,
    isDark: Boolean
) {
    if (endX <= startX + 6.dp.toPx()) return
    val fenceH = 9.5.dp.toPx()
    val railColor = if (isDark) Color(0xFF6B3E22) else Color(0xFF8C5332)
    val postColor = if (isDark) Color(0xFF7C4A2A) else Color(0xFF9C5E39)

    drawRect(
        color = railColor,
        topLeft = Offset(startX, baseY - fenceH * 0.62f),
        size = Size(endX - startX, 1.8.dp.toPx())
    )
    drawRect(
        color = railColor,
        topLeft = Offset(startX, baseY - fenceH * 0.28f),
        size = Size(endX - startX, 1.8.dp.toPx())
    )

    val postW = 2.6.dp.toPx()
    for (px in floatArrayOf(startX + 1.dp.toPx(), endX - postW - 1.dp.toPx())) {
        drawRoundRect(
            color = postColor,
            topLeft = Offset(px, baseY - fenceH),
            size = Size(postW, fenceH),
            cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
        )
        drawOval(
            color = Color.White.copy(alpha = 0.94f),
            topLeft = Offset(px - 0.6.dp.toPx(), baseY - fenceH - 1.2.dp.toPx()),
            size = Size(postW + 1.2.dp.toPx(), 2.2.dp.toPx())
        )
    }
}

internal fun DrawScope.drawFireworkBurst(
    center: Offset,
    radius: Float,
    primaryColor: Color,
    accentColor: Color,
    alpha: Float
) {
    val rays = 10
    for (i in 0 until rays) {
        val angle = (i * 2f * PI.toFloat() / rays)
        val innerR = radius * 0.25f
        val outerR = radius * (if (i % 2 == 0) 1.0f else 0.72f)
        val c = if (i % 2 == 0) primaryColor else accentColor
        val start = Offset(center.x + cos(angle) * innerR, center.y + sin(angle) * innerR)
        val end = Offset(center.x + cos(angle) * outerR, center.y + sin(angle) * outerR)
        drawLine(
            color = c.copy(alpha = 0.85f * alpha),
            start = start,
            end = end,
            strokeWidth = 1.2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.9f * alpha),
            radius = 1.1.dp.toPx(),
            center = end
        )
    }
}

internal fun DrawScope.drawFullMoon(
    center: Offset,
    radius: Float,
    moonColor: Color,
    glowColor: Color
) {
    drawCircle(
        color = glowColor,
        radius = radius * 1.85f,
        center = center
    )
    drawCircle(
        color = glowColor.copy(alpha = glowColor.alpha * 1.35f),
        radius = radius * 1.32f,
        center = center
    )
    drawCircle(
        brush = Brush.radialGradient(
            0f to Color.White.copy(alpha = 0.85f),
            0.55f to moonColor,
            1f to moonColor.copy(alpha = 0.92f),
            center = Offset(center.x - radius * 0.25f, center.y - radius * 0.25f),
            radius = radius * 1.4f
        ),
        radius = radius,
        center = center
    )
    drawCircle(
        color = Color(0xFFD97706).copy(alpha = 0.14f),
        radius = radius * 0.22f,
        center = Offset(center.x - radius * 0.30f, center.y - radius * 0.15f)
    )
    drawCircle(
        color = Color(0xFFD97706).copy(alpha = 0.12f),
        radius = radius * 0.16f,
        center = Offset(center.x + radius * 0.26f, center.y + radius * 0.28f)
    )
}

internal fun DrawScope.drawRedLantern(
    center: Offset,
    rx: Float,
    ry: Float,
    isDark: Boolean,
    pulse: Float,
    isPalace: Boolean = false
) {
    // 暖光光晕
    drawCircle(
        color = Color(0xFFEF4444).copy(alpha = (if (isDark) 0.36f else 0.20f) * pulse),
        radius = ry * 1.85f,
        center = center
    )
    drawCircle(
        color = Color(0xFFFBBF24).copy(alpha = (if (isDark) 0.22f else 0.14f) * pulse),
        radius = ry * 1.25f,
        center = center
    )
    // 灯笼主体
    if (isPalace) {
        val hex = Path().apply {
            moveTo(center.x - rx * 0.65f, center.y - ry)
            lineTo(center.x + rx * 0.65f, center.y - ry)
            lineTo(center.x + rx * 1.05f, center.y)
            lineTo(center.x + rx * 0.65f, center.y + ry)
            lineTo(center.x - rx * 0.65f, center.y + ry)
            lineTo(center.x - rx * 1.05f, center.y)
            close()
        }
        drawPath(
            path = hex,
            brush = Brush.radialGradient(
                0f to Color(0xFFFEF08A),
                0.55f to Color(0xFFEF4444),
                1f to Color(0xFF991B1B),
                center = center,
                radius = ry * 1.2f
            )
        )
        drawPath(
            path = hex,
            color = Color(0xFFFACC15),
            style = Stroke(width = 0.85.dp.toPx())
        )
    } else {
        drawOval(
            brush = Brush.radialGradient(
                0f to Color(0xFFFDE047).copy(alpha = 0.90f),
                0.55f to Color(0xFFEF4444),
                1f to Color(0xFF991B1B),
                center = Offset(center.x - rx * 0.18f, center.y - ry * 0.15f),
                radius = ry * 1.3f
            ),
            topLeft = Offset(center.x - rx, center.y - ry),
            size = Size(rx * 2f, ry * 2f)
        )
        // 灯笼纵向筋骨
        drawOval(
            color = Color(0xFFFACC15).copy(alpha = 0.55f),
            topLeft = Offset(center.x - rx * 0.48f, center.y - ry),
            size = Size(rx * 0.96f, ry * 2f),
            style = Stroke(width = 0.75.dp.toPx())
        )
    }
    // 上下金盖与穗子
    drawRoundRect(
        color = Color(0xFFFACC15),
        topLeft = Offset(center.x - rx * 0.52f, center.y - ry - 1.2.dp.toPx()),
        size = Size(rx * 1.04f, 1.8.dp.toPx()),
        cornerRadius = CornerRadius(0.6.dp.toPx(), 0.6.dp.toPx())
    )
    drawRoundRect(
        color = Color(0xFFFACC15),
        topLeft = Offset(center.x - rx * 0.45f, center.y + ry - 0.6.dp.toPx()),
        size = Size(rx * 0.90f, 1.6.dp.toPx()),
        cornerRadius = CornerRadius(0.6.dp.toPx(), 0.6.dp.toPx())
    )
    drawLine(
        color = Color(0xFFF59E0B),
        start = Offset(center.x, center.y + ry + 1.dp.toPx()),
        end = Offset(center.x, center.y + ry + 4.5.dp.toPx()),
        strokeWidth = 1.1.dp.toPx(),
        cap = StrokeCap.Round
    )
}

internal fun DrawScope.drawSkyLantern(
    center: Offset,
    width: Float,
    height: Float,
    phase: Float,
    isDark: Boolean
) {
    val glowPulse = 0.80f + 0.20f * sin(phase)
    drawCircle(
        color = Color(0xFFFB923C).copy(alpha = (if (isDark) 0.28f else 0.16f) * glowPulse),
        radius = height * 1.15f,
        center = Offset(center.x, center.y + height * 0.1f)
    )
    val lanternBody = Path().apply {
        moveTo(center.x - width * 0.36f, center.y - height * 0.50f)
        quadraticTo(center.x, center.y - height * 0.64f, center.x + width * 0.36f, center.y - height * 0.50f)
        lineTo(center.x + width * 0.50f, center.y - height * 0.08f)
        lineTo(center.x + width * 0.30f, center.y + height * 0.50f)
        lineTo(center.x - width * 0.30f, center.y + height * 0.50f)
        lineTo(center.x - width * 0.50f, center.y - height * 0.08f)
        close()
    }
    drawPath(
        path = lanternBody,
        brush = Brush.verticalGradient(
            0f to Color(0xFFEA580C),
            0.55f to Color(0xFFFB923C),
            1f to Color(0xFFFEF08A),
            startY = center.y - height * 0.55f,
            endY = center.y + height * 0.50f
        )
    )
    drawCircle(
        color = Color(0xFFFFFBEB),
        radius = width * 0.14f,
        center = Offset(center.x, center.y + height * 0.38f)
    )
}

internal fun DrawScope.drawSnowyPlumTree(
    centerX: Float,
    baseY: Float,
    treeHeight: Float,
    treeWidth: Float,
    isDark: Boolean,
    blossomColor: Color,
    phase: Float,
    secondaryBlossomColor: Color? = null
) {
    val trunkColor = if (isDark) Color(0xFF5C3A28) else Color(0xFF4A2E1B)
    val mainTrunk = Path().apply {
        moveTo(centerX - 3.dp.toPx(), baseY)
        quadraticTo(centerX - 4.dp.toPx(), baseY - treeHeight * 0.45f, centerX + 2.dp.toPx(), baseY - treeHeight * 0.85f)
    }
    drawPath(
        path = mainTrunk,
        color = trunkColor,
        style = Stroke(width = 4.2.dp.toPx(), cap = StrokeCap.Round)
    )
    // 伸展花枝
    val boughs = arrayOf(
        Pair(Offset(centerX - 1.dp.toPx(), baseY - treeHeight * 0.42f), Offset(centerX - treeWidth * 0.42f, baseY - treeHeight * 0.68f)),
        Pair(Offset(centerX + 0.5.dp.toPx(), baseY - treeHeight * 0.58f), Offset(centerX + treeWidth * 0.44f, baseY - treeHeight * 0.78f)),
        Pair(Offset(centerX + 1.5.dp.toPx(), baseY - treeHeight * 0.76f), Offset(centerX - treeWidth * 0.18f, baseY - treeHeight * 0.96f))
    )
    for ((start, end) in boughs) {
        drawLine(
            color = trunkColor,
            start = start,
            end = end,
            strokeWidth = 2.4.dp.toPx(),
            cap = StrokeCap.Round
        )
        // 枝条积雪
        val mid = Offset((start.x + end.x) * 0.5f, (start.y + end.y) * 0.5f - 1.2.dp.toPx())
        drawOval(
            color = Color.White.copy(alpha = if (isDark) 0.82f else 0.94f),
            topLeft = Offset(mid.x - 4.dp.toPx(), mid.y - 1.1.dp.toPx()),
            size = Size(8.dp.toPx(), 2.2.dp.toPx())
        )
    }
    // 梅花簇
    val flowerSpots = arrayOf(
        Triple(Offset(centerX - treeWidth * 0.40f, baseY - treeHeight * 0.68f), 3.4f, 0f),
        Triple(Offset(centerX - treeWidth * 0.25f, baseY - treeHeight * 0.56f), 2.8f, 1.1f),
        Triple(Offset(centerX + treeWidth * 0.40f, baseY - treeHeight * 0.78f), 3.5f, 2.0f),
        Triple(Offset(centerX + treeWidth * 0.22f, baseY - treeHeight * 0.66f), 2.7f, 0.7f),
        Triple(Offset(centerX - treeWidth * 0.14f, baseY - treeHeight * 0.95f), 3.3f, 1.6f),
        Triple(Offset(centerX + treeWidth * 0.08f, baseY - treeHeight * 0.86f), 3.0f, 2.5f)
    )
    for (idx in flowerSpots.indices) {
        val (pos, rDp, offsetPhase) = flowerSpots[idx]
        val petalColor = if (secondaryBlossomColor != null && idx % 2 == 1) secondaryBlossomColor else blossomColor
        val r = rDp.dp.toPx() * (0.94f + 0.06f * sin(phase + offsetPhase))
        for (p in 0 until 5) {
            val a = p * 2f * PI.toFloat() / 5f
            drawCircle(
                color = petalColor,
                radius = r * 0.46f,
                center = Offset(pos.x + cos(a) * r * 0.54f, pos.y + sin(a) * r * 0.54f)
            )
        }
        drawCircle(
            color = Color(0xFFFDE047),
            radius = r * 0.28f,
            center = pos
        )
    }
}

/**
 * 绘制传统中国结（盘长结菱形结心 + 耳环 + 金珠与红金流苏）。
 */
internal fun DrawScope.drawChineseKnot(
    topAnchor: Offset,
    sizePx: Float,
    isDark: Boolean,
    swayDeg: Float = 0f
) {
    rotate(degrees = swayDeg, pivot = topAnchor) {
        val knotRed = if (isDark) Color(0xFFEF4444) else Color(0xFFDC2626)
        val knotDark = Color(0xFF991B1B)
        val gold = Color(0xFFFACC15)

        // 顶部挂绳
        val cy = topAnchor.y + sizePx * 0.42f
        drawLine(
            color = knotRed,
            start = topAnchor,
            end = Offset(topAnchor.x, cy - sizePx * 0.26f),
            strokeWidth = 1.2.dp.toPx(),
            cap = StrokeCap.Round
        )

        // 四个对称耳环
        val earR = sizePx * 0.14f
        val earOffset = sizePx * 0.22f
        for (dx in floatArrayOf(-1f, 1f)) {
            for (dy in floatArrayOf(-1f, 1f)) {
                drawCircle(
                    color = knotRed,
                    radius = earR,
                    center = Offset(topAnchor.x + dx * earOffset, cy + dy * earOffset * 0.85f),
                    style = Stroke(width = 1.4.dp.toPx())
                )
            }
        }

        // 中心菱形盘长结
        val r = sizePx * 0.28f
        val diamond = Path().apply {
            moveTo(topAnchor.x, cy - r)
            lineTo(topAnchor.x + r, cy)
            lineTo(topAnchor.x, cy + r)
            lineTo(topAnchor.x - r, cy)
            close()
        }
        drawPath(path = diamond, color = knotRed)
        drawPath(path = diamond, color = knotDark, style = Stroke(width = 1.dp.toPx()))
        // 编织十字纹
        drawLine(
            color = gold.copy(alpha = 0.85f),
            start = Offset(topAnchor.x - r * 0.55f, cy - r * 0.55f),
            end = Offset(topAnchor.x + r * 0.55f, cy + r * 0.55f),
            strokeWidth = 0.9.dp.toPx()
        )
        drawLine(
            color = gold.copy(alpha = 0.85f),
            start = Offset(topAnchor.x + r * 0.55f, cy - r * 0.55f),
            end = Offset(topAnchor.x - r * 0.55f, cy + r * 0.55f),
            strokeWidth = 0.9.dp.toPx()
        )
        drawCircle(color = gold, radius = sizePx * 0.08f, center = Offset(topAnchor.x, cy))

        // 下方金珠与双股红流苏
        val beadY = cy + r + 1.5.dp.toPx()
        drawCircle(color = gold, radius = 1.6.dp.toPx(), center = Offset(topAnchor.x, beadY))
        for (dx in floatArrayOf(-1.2f, 0f, 1.2f)) {
            drawLine(
                color = knotRed,
                start = Offset(topAnchor.x + dx * 0.5.dp.toPx(), beadY + 1.dp.toPx()),
                end = Offset(topAnchor.x + dx * 1.4.dp.toPx(), beadY + sizePx * 0.42f),
                strokeWidth = 1.1.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * 绘制传统红底金边菱形「福」斗方小装饰。
 */
internal fun DrawScope.drawFuDiamondPlaque(
    center: Offset,
    sizePx: Float
) {
    val half = sizePx * 0.5f
    val diamond = Path().apply {
        moveTo(center.x, center.y - half)
        lineTo(center.x + half, center.y)
        lineTo(center.x, center.y + half)
        lineTo(center.x - half, center.y)
        close()
    }
    drawPath(path = diamond, color = Color(0xFFDC2626))
    drawPath(path = diamond, color = Color(0xFFFDE047), style = Stroke(width = 0.9.dp.toPx()))
    // 简笔吉祥交叉线寓意「福」纹
    drawLine(
        color = Color(0xFFFDE047),
        start = Offset(center.x, center.y - half * 0.48f),
        end = Offset(center.x, center.y + half * 0.48f),
        strokeWidth = 0.85.dp.toPx(),
        cap = StrokeCap.Round
    )
    drawLine(
        color = Color(0xFFFDE047),
        start = Offset(center.x - half * 0.45f, center.y),
        end = Offset(center.x + half * 0.45f, center.y),
        strokeWidth = 0.85.dp.toPx(),
        cap = StrokeCap.Round
    )
}

/**
 * 绘制八瓣对称传统窗花剪纸团花（可用于顶栏背景纹样与概览 Hero 卡片内窗花艺术）。
 */
internal fun DrawScope.drawPaperCutMedallion(
    center: Offset,
    radius: Float,
    primaryColor: Color,
    accentColor: Color,
    alpha: Float
) {
    val mainStroke = (radius * 0.036f).coerceIn(1.dp.toPx(), 2.0.dp.toPx())
    val fineStroke = (radius * 0.022f).coerceIn(0.75.dp.toPx(), 1.3.dp.toPx())
    val cMain = primaryColor.copy(alpha = alpha)
    val cSoft = primaryColor.copy(alpha = alpha * 0.55f)
    val cGold = accentColor.copy(alpha = alpha * 0.85f)

    // 1. 外圈花边锯齿与双同心细环
    drawCircle(color = cMain, radius = radius, center = center, style = Stroke(width = mainStroke))
    drawCircle(color = cSoft, radius = radius * 0.88f, center = center, style = Stroke(width = fineStroke))
    val scallopCount = 16
    for (i in 0 until scallopCount) {
        val a = i * 2f * PI.toFloat() / scallopCount
        val dotPos = Offset(center.x + cos(a) * radius * 0.94f, center.y + sin(a) * radius * 0.94f)
        drawCircle(color = if (i % 2 == 0) cMain else cGold, radius = radius * 0.045f, center = dotPos)
    }

    // 2. 八瓣镂空水滴/如意花瓣 + 瓣间吉祥云芽
    for (i in 0 until 8) {
        val deg = i * 45f
        rotate(degrees = deg, pivot = center) {
            val petal = Path().apply {
                moveTo(center.x, center.y - radius * 0.24f)
                cubicTo(
                    center.x + radius * 0.17f, center.y - radius * 0.44f,
                    center.x + radius * 0.14f, center.y - radius * 0.72f,
                    center.x, center.y - radius * 0.84f
                )
                cubicTo(
                    center.x - radius * 0.14f, center.y - radius * 0.72f,
                    center.x - radius * 0.17f, center.y - radius * 0.44f,
                    center.x, center.y - radius * 0.24f
                )
                close()
            }
            drawPath(path = petal, color = cSoft.copy(alpha = alpha * 0.22f))
            drawPath(path = petal, color = cMain, style = Stroke(width = mainStroke * 0.85f))

            // 花瓣内镂空细芯
            val innerPetal = Path().apply {
                moveTo(center.x, center.y - radius * 0.36f)
                quadraticTo(center.x + radius * 0.06f, center.y - radius * 0.56f, center.x, center.y - radius * 0.71f)
                quadraticTo(center.x - radius * 0.06f, center.y - radius * 0.56f, center.x, center.y - radius * 0.36f)
                close()
            }
            drawPath(path = innerPetal, color = cGold, style = Stroke(width = fineStroke))
        }

        // 瓣间 45° 小菱芽
        rotate(degrees = deg + 22.5f, pivot = center) {
            val tip = Offset(center.x, center.y - radius * 0.72f)
            drawCircle(color = cGold, radius = radius * 0.032f, center = tip)
            drawLine(
                color = cSoft,
                start = Offset(center.x, center.y - radius * 0.42f),
                end = tip,
                strokeWidth = fineStroke,
                cap = StrokeCap.Round
            )
        }
    }

    // 3. 中心对称菱形窗花花心
    val coreR = radius * 0.24f
    val diamond = Path().apply {
        moveTo(center.x, center.y - coreR)
        lineTo(center.x + coreR, center.y)
        lineTo(center.x, center.y + coreR)
        lineTo(center.x - coreR, center.y)
        close()
    }
    drawPath(path = diamond, color = cMain, style = Stroke(width = mainStroke * 0.9f))
    drawCircle(color = cGold, radius = coreR * 0.34f, center = center)
}

/**
 * 绘制中式四角回纹窗棂剪纸角花。
 */
internal fun DrawScope.drawPaperCutCornerFret(
    corner: Offset,
    sizePx: Float,
    dirX: Float,
    dirY: Float,
    color: Color
) {
    val stroke = 1.25.dp.toPx()
    val fret = Path().apply {
        moveTo(corner.x, corner.y + dirY * sizePx)
        lineTo(corner.x, corner.y)
        lineTo(corner.x + dirX * sizePx, corner.y)
        moveTo(corner.x + dirX * sizePx * 0.26f, corner.y + dirY * sizePx * 0.85f)
        lineTo(corner.x + dirX * sizePx * 0.26f, corner.y + dirY * sizePx * 0.26f)
        lineTo(corner.x + dirX * sizePx * 0.85f, corner.y + dirY * sizePx * 0.26f)
        moveTo(corner.x + dirX * sizePx * 0.52f, corner.y + dirY * sizePx * 0.62f)
        lineTo(corner.x + dirX * sizePx * 0.52f, corner.y + dirY * sizePx * 0.52f)
        lineTo(corner.x + dirX * sizePx * 0.62f, corner.y + dirY * sizePx * 0.52f)
    }
    drawPath(
        path = fret,
        color = color,
        style = Stroke(width = stroke, cap = StrokeCap.Square, join = StrokeJoin.Miter)
    )
}
