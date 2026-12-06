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
