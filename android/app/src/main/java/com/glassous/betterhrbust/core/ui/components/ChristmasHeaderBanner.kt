package com.glassous.betterhrbust.core.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 圣诞节深度适配的顶栏与首卡联动容器（仅非节能模式且命中圣诞节时使用）：
 * - 严格保持顶部区域高度不变（首卡顶沿仍位于 112dp + 4dp 处，与普通概览页完全一致）；
 * - 以首卡顶部的积雪作为地面，让圣诞插画、屋顶覆雪的温馨小木屋、写实高大松树、
 *   伴生小松树、礼盒堆、拐杖糖直接「站」在雪地上；
 * - 顶部留白处点缀弧形彩灯串与紧凑手写体 "Merry Christmas"，不显示中文标题与祝福。
 */
@Composable
fun ChristmasGroundedHeaderWithHero(
    @DrawableRes drawableRes: Int,
    contentDescription: String,
    isDark: Boolean,
    syncButton: @Composable () -> Unit,
    heroCard: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "christmas_banner_twinkle")
    val twinklePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "twinkle_phase"
    )

    Box(modifier = modifier.fillMaxWidth()) {
        // 1. 底层：未来课程 Hero 卡片（带顶部积雪与略微冰封），位置与普通概览页完全一致（顶部偏移 112dp）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 112.dp)
        ) {
            heroCard()
        }

        // 2. 上层：站在首卡积雪地面上的圣诞全景（高度 120dp，底部 4dp 自然融入积雪表面）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
        ) {
            // 背景层：顶部彩灯串、后景小松树、高大写实主圣诞树、拐杖糖、礼盒堆、闪烁星点
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas

                // 地面基准线：精准落在首卡顶部积雪隆起面（112dp + 4dp ≈ 116dp）
                val groundY = 116.5.dp.toPx()

                // 1) 顶部弧形彩灯串（避开右侧同步按钮，保持紧凑弧度给下方文字与小屋留出呼吸空间）
                drawFestiveGarlandLights(
                    startX = 24.dp.toPx(),
                    endX = (w - 58.dp.toPx()).coerceAtLeast(120.dp.toPx()),
                    topY = 4.5.dp.toPx(),
                    sag = 5.5.dp.toPx(),
                    phase = twinklePhase,
                    isDark = isDark
                )

                // 2) 角色插画脚下的柔和雪地接触阴影
                drawSnowContactShadow(
                    center = Offset(59.dp.toPx(), groundY + 0.5.dp.toPx()),
                    width = 74.dp.toPx(),
                    height = 5.dp.toPx(),
                    isDark = isDark
                )

                // 3) 右侧圣诞树林区域（紧贴同步按钮左侧）
                val mainTreeX = (w - 86.dp.toPx()).coerceAtLeast(212.dp.toPx())
                val sideTreeX = mainTreeX - 30.dp.toPx()

                // 4) 中部留白区域（"Merry Christmas" 下方、树林左侧）：圣诞积雪小木屋 + 温暖壁炉灯窗 + 烟囱缕烟
                val gapStart = 104.dp.toPx()
                val gapEnd = sideTreeX - 17.dp.toPx()
                val gapW = gapEnd - gapStart
                var cabinRightX = gapStart
                if (gapW >= 46.dp.toPx()) {
                    val cabinWidth = (gapW * 0.80f).coerceIn(46.dp.toPx(), 78.dp.toPx())
                    val cabinHeight = (cabinWidth * 0.76f).coerceIn(42.dp.toPx(), 55.dp.toPx())
                    val cabinCenterX = gapStart + gapW * 0.48f
                    cabinRightX = cabinCenterX + cabinWidth * 0.5f

                    drawSnowContactShadow(
                        center = Offset(cabinCenterX, groundY + 0.5.dp.toPx()),
                        width = cabinWidth * 1.05f,
                        height = 5.dp.toPx(),
                        isDark = isDark
                    )
                    drawCozySnowyCabin(
                        centerX = cabinCenterX,
                        baseY = groundY,
                        cabinWidth = cabinWidth,
                        cabinHeight = cabinHeight,
                        isDark = isDark,
                        twinklePhase = twinklePhase
                    )

                    // 若小屋与小树之间仍有空间，点缀一截覆雪矮木栅栏或冬青
                    val postGap = gapEnd - cabinRightX
                    if (postGap >= 14.dp.toPx()) {
                        drawSnowyFence(
                            startX = cabinRightX + 2.dp.toPx(),
                            endX = (cabinRightX + 16.dp.toPx()).coerceAtMost(gapEnd - 2.dp.toPx()),
                            baseY = groundY,
                            isDark = isDark
                        )
                    }
                }

                // 后景伴生小松树（写实松枝 + 积雪）
                drawSnowContactShadow(
                    center = Offset(sideTreeX, groundY + 0.5.dp.toPx()),
                    width = 24.dp.toPx(),
                    height = 4.dp.toPx(),
                    isDark = isDark
                )
                drawRealisticPineTree(
                    centerX = sideTreeX,
                    baseY = groundY,
                    treeHeight = 50.dp.toPx(),
                    treeWidth = 30.dp.toPx(),
                    isDark = isDark,
                    isMain = false,
                    twinklePhase = twinklePhase
                )

                // 拐杖糖（插在两棵树之间的雪地上）
                drawCandyCane(
                    baseCenter = Offset(mainTreeX - 20.dp.toPx(), groundY),
                    heightPx = 22.dp.toPx()
                )

                // 主圣诞树：更高大（84dp）且更写实的 5 层羽毛状松枝 + 积雪梢 + 灯串 + 彩球 + 金星
                drawSnowContactShadow(
                    center = Offset(mainTreeX, groundY + 0.5.dp.toPx()),
                    width = 40.dp.toPx(),
                    height = 5.dp.toPx(),
                    isDark = isDark
                )
                drawRealisticPineTree(
                    centerX = mainTreeX,
                    baseY = groundY,
                    treeHeight = 84.dp.toPx(),
                    treeWidth = 50.dp.toPx(),
                    isDark = isDark,
                    isMain = true,
                    twinklePhase = twinklePhase
                )

                // 5) 放在雪地上的礼盒堆（红金 + 蓝白，呼应角色手中的礼盒）
                val redGiftX = mainTreeX - 30.dp.toPx()
                drawSnowContactShadow(
                    center = Offset(redGiftX + 7.5.dp.toPx(), groundY + 0.5.dp.toPx()),
                    width = 18.dp.toPx(),
                    height = 3.5.dp.toPx(),
                    isDark = isDark
                )
                drawGiftBox(
                    bottomLeft = Offset(redGiftX, groundY),
                    boxWidth = 15.dp.toPx(),
                    boxHeight = 13.dp.toPx(),
                    boxColor = Color(0xFFD63B43),
                    ribbonColor = Color(0xFFF6C744)
                )

                val blueGiftX = mainTreeX + 9.dp.toPx()
                drawSnowContactShadow(
                    center = Offset(blueGiftX + 6.dp.toPx(), groundY + 0.5.dp.toPx()),
                    width = 15.dp.toPx(),
                    height = 3.2.dp.toPx(),
                    isDark = isDark
                )
                drawGiftBox(
                    bottomLeft = Offset(blueGiftX, groundY),
                    boxWidth = 12.5.dp.toPx(),
                    boxHeight = 10.5.dp.toPx(),
                    boxColor = Color(0xFF2858A8),
                    ribbonColor = Color(0xFFF8FAFC)
                )

                // 6) 冬青叶与小红浆果（落在插画与小屋交界处的雪地上）
                if (gapW >= 54.dp.toPx()) {
                    drawHollyCluster(
                        center = Offset(104.dp.toPx(), groundY - 3.dp.toPx()),
                        scale = 0.88f,
                        isDark = isDark
                    )
                }

                // 7) 闪烁金色四角星点缀
                val starAlpha1 = 0.48f + 0.48f * ((sin(twinklePhase) + 1f) * 0.5f)
                val starAlpha2 = 0.42f + 0.48f * ((sin(twinklePhase + 2.1f) + 1f) * 0.5f)
                val sparkleColor = if (isDark) Color(0xFFFDE68A) else Color(0xFFEAB308)
                drawFourPointSparkle(
                    center = Offset(mainTreeX - 34.dp.toPx(), 42.dp.toPx()),
                    radius = 4.0.dp.toPx(),
                    color = sparkleColor.copy(alpha = starAlpha1)
                )
                drawFourPointSparkle(
                    center = Offset(106.dp.toPx(), 24.dp.toPx()),
                    radius = 3.0.dp.toPx(),
                    color = sparkleColor.copy(alpha = starAlpha2)
                )
            }

            // 左侧圣诞插画：直接「站」在首卡积雪地面上（底沿落于 y = 117.5dp）
            Image(
                painter = painterResource(id = drawableRes),
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, bottom = 2.5.dp)
                    .width(86.dp)
                    .height(84.dp)
            )

            // 前景轻薄雪沿：微微包住人物、小屋与树脚底部 1.5dp，增强「踩在雪里」的贴地融合感
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val groundY = 117.dp.toPx()
                val tuckColor = Color.White.copy(alpha = if (isDark) 0.72f else 0.88f)
                drawOval(
                    color = tuckColor,
                    topLeft = Offset(20.dp.toPx(), groundY - 1.5.dp.toPx()),
                    size = Size(78.dp.toPx(), 3.6.dp.toPx())
                )
                val mainTreeX = (w - 86.dp.toPx()).coerceAtLeast(212.dp.toPx())
                val sideTreeX = mainTreeX - 30.dp.toPx()
                val gapStart = 104.dp.toPx()
                val gapEnd = sideTreeX - 17.dp.toPx()
                val gapW = gapEnd - gapStart
                if (gapW >= 46.dp.toPx()) {
                    val cabinWidth = (gapW * 0.80f).coerceIn(46.dp.toPx(), 78.dp.toPx())
                    val cabinCenterX = gapStart + gapW * 0.48f
                    drawOval(
                        color = tuckColor,
                        topLeft = Offset(cabinCenterX - cabinWidth * 0.44f, groundY - 1.3.dp.toPx()),
                        size = Size(cabinWidth * 0.88f, 3.2.dp.toPx())
                    )
                }
                drawOval(
                    color = tuckColor,
                    topLeft = Offset(mainTreeX - 36.dp.toPx(), groundY - 1.2.dp.toPx()),
                    size = Size(64.dp.toPx(), 3.2.dp.toPx())
                )
            }

            // 紧凑手写体 Merry Christmas：位于顶部彩灯与下方积雪小屋之间的中上留白处
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 104.dp, top = 19.dp, end = 122.dp)
            ) {
                Text(
                    text = "Merry Christmas",
                    fontFamily = FontFamily.Cursive,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.5.sp,
                    letterSpacing = 0.4.sp,
                    color = if (isDark) Color(0xFFFDE68A) else Color(0xFFC2303F),
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
            }

            // 右上角同步按钮：保持与普通概览页一致的位置
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 36.dp)
            ) {
                syncButton()
            }
        }
    }
}

private fun DrawScope.drawSnowContactShadow(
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

/**
 * 绘制更写实的多层松树：
 * - 5 层自然下垂且带锯齿针叶边缘的松枝；
 * - 暗松阴影基底 + 中层冷杉绿 + 上缘受光针叶 + 细腻针叶纹理笔触；
 * - 树梢自然落雪，与下方卡片积雪视觉连成一体；
 * - 主树额外缠绕暖金细灯串、光泽彩球与发光树顶金星。
 */
private fun DrawScope.drawRealisticPineTree(
    centerX: Float,
    baseY: Float,
    treeHeight: Float,
    treeWidth: Float,
    isDark: Boolean,
    isMain: Boolean,
    twinklePhase: Float
) {
    // 1. 树干（带左右明暗渐变）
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

    // 5 层松枝（自底向上叠加，宽度递减、底部自然微垂）
    val tiers = arrayOf(
        // (顶部比例, 底部比例, 宽度比例, 针叶锯齿数)
        floatArrayOf(0.60f, 1.00f, 1.00f, 7f),
        floatArrayOf(0.42f, 0.80f, 0.86f, 6f),
        floatArrayOf(0.26f, 0.61f, 0.70f, 5f),
        floatArrayOf(0.11f, 0.43f, 0.52f, 4f),
        floatArrayOf(0.00f, 0.25f, 0.34f, 3f)
    )

    val deepShadow = if (isMain) {
        if (isDark) Color(0xFF0F3D28) else Color(0xFF103A24)
    } else {
        if (isDark) Color(0xFF123A2B) else Color(0xFF1B4B36)
    }
    val midPine = if (isMain) {
        if (isDark) Color(0xFF226F47) else Color(0xFF1E643E)
    } else {
        if (isDark) Color(0xFF1E5C42) else Color(0xFF2B6F4E)
    }
    val lightNeedle = if (isMain) {
        if (isDark) Color(0xFF3E9E69) else Color(0xFF358A58)
    } else {
        if (isDark) Color(0xFF2F7D5A) else Color(0xFF428B65)
    }
    val snowBrushTop = Color.White.copy(alpha = if (isDark) 0.84f else 0.94f)
    val snowBrushBot = Color(0xFFD8EEFF).copy(alpha = if (isDark) 0.42f else 0.65f)

    for (idx in tiers.indices) {
        val tier = tiers[idx]
        val topY = foliageTop + foliageHeight * tier[0]
        val botY = foliageTop + foliageHeight * tier[1]
        val halfW = (treeWidth * tier[2]) * 0.5f
        val scallops = tier[3].toInt()
        val tierH = botY - topY

        // 构造带自然下垂松枝与底部羽毛锯齿的写实轮廓
        val boughPath = Path().apply {
            moveTo(centerX, topY)
            // 右侧微凹的自然松枝弧线
            cubicTo(
                centerX + halfW * 0.32f, topY + tierH * 0.42f,
                centerX + halfW * 0.78f, topY + tierH * 0.74f,
                centerX + halfW, botY - tierH * 0.08f
            )
            // 底部羽毛状针叶锯齿（从右向左）
            val stepX = (2f * halfW) / scallops
            for (s in 0 until scallops) {
                val xRight = centerX + halfW - s * stepX
                val xMid = xRight - stepX * 0.5f
                val xLeft = xRight - stepX
                val droop = if (s == 0 || s == scallops - 1) tierH * 0.08f else tierH * 0.16f
                quadraticTo(
                    xMid, botY + droop,
                    xLeft, botY - tierH * 0.06f
                )
            }
            // 左侧自然松枝弧线回到顶点
            cubicTo(
                centerX - halfW * 0.78f, topY + tierH * 0.74f,
                centerX - halfW * 0.32f, topY + tierH * 0.42f,
                centerX, topY
            )
            close()
        }

        // 先画底层松枝（左暗右微亮的立体光照 + 纵向深浅渐变）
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

        // 细腻针叶纹理笔触（提升写实质感）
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

        // 每层松枝上缘与枝梢的自然落雪
        val snowTipPath = Path().apply {
            val snowOffset = if (idx % 2 == 0) 0.18f else -0.14f
            val sx1 = centerX + halfW * (snowOffset - 0.52f)
            val sx2 = centerX + halfW * (snowOffset + 0.48f)
            val sy = botY - tierH * 0.12f
            moveTo(sx1, sy)
            quadraticTo(centerX + halfW * snowOffset, sy - tierH * 0.20f, sx2, sy)
            quadraticTo(centerX + halfW * snowOffset, sy + tierH * 0.10f, sx1, sy)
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

    if (!isMain) return

    // 2. 主树缠绕的暖金色细灯串（三段斜挂）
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

    // 3. 光泽圣诞彩球（红、金、深蓝，带微光晕与白色反光点）
    val ornamentPulse = 0.78f + 0.22f * ((sin(twinklePhase * 1.2f) + 1f) * 0.5f)
    val ornaments = arrayOf(
        Triple(Offset(centerX - treeWidth * 0.14f, foliageTop + foliageHeight * 0.28f), Color(0xFFDC2626), 2.1f),
        Triple(Offset(centerX + treeWidth * 0.16f, foliageTop + foliageHeight * 0.39f), Color(0xFFF59E0B), 2.2f),
        Triple(Offset(centerX - treeWidth * 0.22f, foliageTop + foliageHeight * 0.54f), Color(0xFF2563EB), 2.1f),
        Triple(Offset(centerX + treeWidth * 0.06f, foliageTop + foliageHeight * 0.59f), Color(0xFFDC2626), 2.2f),
        Triple(Offset(centerX + treeWidth * 0.27f, foliageTop + foliageHeight * 0.72f), Color(0xFFF59E0B), 2.2f),
        Triple(Offset(centerX - treeWidth * 0.28f, foliageTop + foliageHeight * 0.80f), Color(0xFFDC2626), 2.2f),
        Triple(Offset(centerX - treeWidth * 0.02f, foliageTop + foliageHeight * 0.84f), Color(0xFFFBBF24), 2.1f),
        Triple(Offset(centerX + treeWidth * 0.22f, foliageTop + foliageHeight * 0.88f), Color(0xFF3B82F6), 2.0f)
    )
    for ((pos, color, rDp) in ornaments) {
        val r = rDp.dp.toPx()
        if (isDark) {
            drawCircle(
                color = color.copy(alpha = 0.26f * ornamentPulse),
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

    // 4. 树顶发光金色五角星
    val starCenter = Offset(centerX, foliageTop - 1.5.dp.toPx())
    val starPulse = 0.65f + 0.35f * ((sin(twinklePhase) + 1f) * 0.5f)
    drawCircle(
        color = Color(0xFFFDE047).copy(alpha = (if (isDark) 0.38f else 0.24f) * starPulse),
        radius = 8.dp.toPx(),
        center = starCenter
    )
    drawFivePointStar(
        center = starCenter,
        outerRadius = 5.2.dp.toPx(),
        innerRadius = 2.3.dp.toPx(),
        color = Color(0xFFFACC15)
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.75f * starPulse),
        radius = 1.4.dp.toPx(),
        center = starCenter
    )
}

private fun DrawScope.drawFestiveGarlandLights(
    startX: Float,
    endX: Float,
    topY: Float,
    sag: Float,
    phase: Float,
    isDark: Boolean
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

    val bulbColors = arrayOf(
        Color(0xFFEF4444),
        Color(0xFFFBBF24),
        Color(0xFF22C55E),
        Color(0xFF60A5FA),
        Color(0xFFEF4444),
        Color(0xFFFBBF24),
        Color(0xFF22C55E)
    )
    val bulbCount = bulbColors.size
    val bulbRadius = 2.3.dp.toPx()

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
        val c = bulbColors[i]

        drawCircle(
            color = c.copy(alpha = (if (isDark) 0.34f else 0.20f) * pulse),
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

private fun DrawScope.drawFivePointStar(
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

private fun DrawScope.drawGiftBox(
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

private fun DrawScope.drawCandyCane(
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

private fun DrawScope.drawHollyCluster(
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

private fun DrawScope.drawFourPointSparkle(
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

/**
 * 绘制站在雪地上的温馨圣诞积雪小木屋：
 * - 石砌矮基座与原木横纹墙体；
 * - 红砖烟囱（顶部覆雪并飘出随微风轻晃的淡淡白烟）；
 * - 深松木斜坡屋顶，覆盖厚实柔和的自然起伏积雪，屋檐下挂有极细小冰棱；
 * - 胡桃木大门（挂迷你圣诞花环）与暖黄发光十字格子窗（窗台覆雪）。
 */
private fun DrawScope.drawCozySnowyCabin(
    centerX: Float,
    baseY: Float,
    cabinWidth: Float,
    cabinHeight: Float,
    isDark: Boolean,
    twinklePhase: Float
) {
    val bodyW = cabinWidth * 0.82f
    val wallH = cabinHeight * 0.50f
    val roofH = cabinHeight * 0.50f
    val leftX = centerX - bodyW * 0.5f
    val rightX = centerX + bodyW * 0.5f
    val wallTopY = baseY - wallH
    val roofPeakY = baseY - cabinHeight
    val overhang = (cabinWidth - bodyW) * 0.5f

    // 1. 红砖烟囱（位于右侧屋坡之后，先画底层）
    val chimW = (cabinWidth * 0.14f).coerceAtLeast(7.dp.toPx())
    val chimX = centerX + bodyW * 0.16f
    val chimTopY = roofPeakY - 4.5.dp.toPx()
    val chimBotY = wallTopY - roofH * 0.12f

    // 烟囱随风轻摆的淡淡热烟（3 团半透明柔和烟圈上升消散）
    for (s in 0 until 3) {
        val t = ((twinklePhase / (2f * PI.toFloat())) + s * 0.33f) % 1f
        val puffY = chimTopY - 2.dp.toPx() - t * 11.dp.toPx()
        val driftX = sin(t * PI.toFloat() * 1.6f + s) * 2.5.dp.toPx() + t * 2.dp.toPx()
        val puffR = (2.0.dp.toPx() + t * 2.4.dp.toPx())
        val puffAlpha = (1f - t) * (if (isDark) 0.24f else 0.34f)
        drawCircle(
            color = Color.White.copy(alpha = puffAlpha),
            radius = puffR,
            center = Offset(chimX + chimW * 0.5f + driftX, puffY)
        )
    }

    // 烟囱砖体
    drawRoundRect(
        brush = Brush.horizontalGradient(
            0f to Color(0xFFA94438),
            0.6f to Color(0xFF8E352B),
            1f to Color(0xFF6B251D),
            startX = chimX,
            endX = chimX + chimW
        ),
        topLeft = Offset(chimX, chimTopY),
        size = Size(chimW, chimBotY - chimTopY),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )
    // 烟囱顶沿石檐 + 顶部积雪帽
    drawRoundRect(
        color = Color(0xFF7D2E25),
        topLeft = Offset(chimX - 1.dp.toPx(), chimTopY - 1.dp.toPx()),
        size = Size(chimW + 2.dp.toPx(), 2.6.dp.toPx()),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )
    drawOval(
        color = Color.White.copy(alpha = 0.94f),
        topLeft = Offset(chimX - 0.6.dp.toPx(), chimTopY - 2.4.dp.toPx()),
        size = Size(chimW + 1.2.dp.toPx(), 2.4.dp.toPx())
    )

    // 2. 屋身（原木墙体 + 山墙三角立面）
    val wallColorLeft = if (isDark) Color(0xFF8B5230) else Color(0xFFA4643E)
    val wallColorRight = if (isDark) Color(0xFF63371D) else Color(0xFF7C4829)
    val houseBodyPath = Path().apply {
        moveTo(leftX, baseY)
        lineTo(leftX, wallTopY)
        lineTo(centerX, roofPeakY + 2.dp.toPx())
        lineTo(rightX, wallTopY)
        lineTo(rightX, baseY)
        close()
    }
    drawPath(
        path = houseBodyPath,
        brush = Brush.horizontalGradient(
            0f to wallColorLeft,
            0.55f to wallColorLeft,
            1f to wallColorRight,
            startX = leftX,
            endX = rightX
        )
    )

    // 原木水平拼接纹理线
    val plankLineColor = Color(0xFF3E1F0D).copy(alpha = 0.28f)
    val plankCount = 4
    for (p in 1 until plankCount) {
        val py = wallTopY + (wallH * p / plankCount)
        drawLine(
            color = plankLineColor,
            start = Offset(leftX + 1.dp.toPx(), py),
            end = Offset(rightX - 1.dp.toPx(), py),
            strokeWidth = 0.75.dp.toPx()
        )
    }

    // 屋檐下的柔和投影
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color(0xFF2B1408).copy(alpha = 0.32f),
            1f to Color.Transparent,
            startY = wallTopY,
            endY = wallTopY + 5.dp.toPx()
        ),
        topLeft = Offset(leftX, wallTopY),
        size = Size(bodyW, 5.dp.toPx())
    )

    // 石砌矮基座（贴地防潮石基）
    val plinthH = 3.2.dp.toPx()
    drawRoundRect(
        color = if (isDark) Color(0xFF475569) else Color(0xFF64748B),
        topLeft = Offset(leftX - 0.6.dp.toPx(), baseY - plinthH),
        size = Size(bodyW + 1.2.dp.toPx(), plinthH),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )

    // 3. 温暖发光的十字格子窗（位于屋身右侧）
    val winSize = (bodyW * 0.25f).coerceAtLeast(10.dp.toPx())
    val winX = centerX + bodyW * 0.08f
    val winY = wallTopY + wallH * 0.24f
    val glowPulse = 0.85f + 0.15f * ((sin(twinklePhase * 0.9f) + 1f) * 0.5f)

    // 窗外溢出暖光晕（深色模式下尤显壁炉暖意）
    drawCircle(
        color = Color(0xFFFBBF24).copy(alpha = (if (isDark) 0.28f else 0.16f) * glowPulse),
        radius = winSize * 0.95f,
        center = Offset(winX + winSize * 0.5f, winY + winSize * 0.5f)
    )
    // 深色窗框
    drawRoundRect(
        color = Color(0xFF3E2212),
        topLeft = Offset(winX - 1.2.dp.toPx(), winY - 1.2.dp.toPx()),
        size = Size(winSize + 2.4.dp.toPx(), winSize + 2.4.dp.toPx()),
        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
    )
    // 暖黄玻璃窗格
    drawRoundRect(
        brush = Brush.radialGradient(
            0f to Color(0xFFFFF3C4),
            0.65f to Color(0xFFFBBF24),
            1f to Color(0xFFD97706),
            center = Offset(winX + winSize * 0.45f, winY + winSize * 0.45f),
            radius = winSize * 0.75f
        ),
        topLeft = Offset(winX, winY),
        size = Size(winSize, winSize),
        cornerRadius = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx())
    )
    // 十字木窗棂
    drawLine(
        color = Color(0xFF4A2814),
        start = Offset(winX + winSize * 0.5f, winY),
        end = Offset(winX + winSize * 0.5f, winY + winSize),
        strokeWidth = 1.dp.toPx()
    )
    drawLine(
        color = Color(0xFF4A2814),
        start = Offset(winX, winY + winSize * 0.5f),
        end = Offset(winX + winSize, winY + winSize * 0.5f),
        strokeWidth = 1.dp.toPx()
    )
    // 窗台小积雪
    drawRoundRect(
        color = Color.White.copy(alpha = 0.94f),
        topLeft = Offset(winX - 1.4.dp.toPx(), winY + winSize - 0.3.dp.toPx()),
        size = Size(winSize + 2.8.dp.toPx(), 2.2.dp.toPx()),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )

    // 4. 胡桃木大门 + 门口圣诞花环（位于屋身左侧）
    val doorW = (bodyW * 0.26f).coerceAtLeast(10.dp.toPx())
    val doorH = wallH * 0.68f
    val doorX = leftX + bodyW * 0.14f
    val doorTopY = baseY - plinthH * 0.4f - doorH
    drawRoundRect(
        color = Color(0xFF4A2511),
        topLeft = Offset(doorX, doorTopY),
        size = Size(doorW, doorH),
        cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
    )
    // 门框线与门把手
    drawRoundRect(
        color = Color(0xFF33180A),
        topLeft = Offset(doorX, doorTopY),
        size = Size(doorW, doorH),
        cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
        style = Stroke(width = 0.9.dp.toPx())
    )
    drawCircle(
        color = Color(0xFFFACC15),
        radius = 0.9.dp.toPx(),
        center = Offset(doorX + doorW * 0.78f, doorTopY + doorH * 0.56f)
    )
    // 门上迷你圣诞花环（松绿圆环 + 小红果结）
    val wreathCenter = Offset(doorX + doorW * 0.5f, doorTopY + doorH * 0.34f)
    val wreathR = (doorW * 0.27f).coerceAtLeast(2.4.dp.toPx())
    drawCircle(
        color = Color(0xFF1F7A46),
        radius = wreathR,
        center = wreathCenter,
        style = Stroke(width = 1.8.dp.toPx())
    )
    drawCircle(
        color = Color(0xFFDC2626),
        radius = 1.1.dp.toPx(),
        center = Offset(wreathCenter.x, wreathCenter.y + wreathR * 0.88f)
    )

    // 5. 斜坡深木屋檐 + 厚实弧形屋顶积雪 + 屋檐小冰棱
    val roofLeftX = leftX - overhang
    val roofRightX = rightX + overhang
    val eaveY = wallTopY + 1.8.dp.toPx()

    // 深色木屋架/瓦檐底边
    val roofBasePath = Path().apply {
        moveTo(roofLeftX, eaveY + 1.5.dp.toPx())
        lineTo(centerX, roofPeakY)
        lineTo(roofRightX, eaveY + 1.5.dp.toPx())
        lineTo(roofRightX - 1.dp.toPx(), eaveY + 3.8.dp.toPx())
        lineTo(centerX, roofPeakY + 3.2.dp.toPx())
        lineTo(roofLeftX + 1.dp.toPx(), eaveY + 3.8.dp.toPx())
        close()
    }
    drawPath(
        path = roofBasePath,
        color = if (isDark) Color(0xFF3A1D12) else Color(0xFF5A2D1C)
    )

    // 屋檐挂着的两根迷你冰棱（呼应下面卡片的微冰封效果）
    val icicleColor = if (isDark) Color(0xFFE0F2FE).copy(alpha = 0.60f) else Color(0xFFBAE6FD).copy(alpha = 0.80f)
    for (ix in floatArrayOf(roofLeftX + 4.dp.toPx(), roofRightX - 4.dp.toPx())) {
        val icPath = Path().apply {
            moveTo(ix - 1.1.dp.toPx(), eaveY + 3.dp.toPx())
            lineTo(ix, eaveY + 7.2.dp.toPx())
            lineTo(ix + 1.1.dp.toPx(), eaveY + 3.dp.toPx())
            close()
        }
        drawPath(path = icPath, color = icicleColor)
    }

    // 屋顶厚实积雪层（顶部圆润鼓起，屋檐两端自然收圆微垂）
    val snowRoofPath = Path().apply {
        moveTo(roofLeftX - 1.dp.toPx(), eaveY + 1.2.dp.toPx())
        // 左侧雪坡鼓起
        quadraticTo(
            (roofLeftX + centerX) * 0.5f - 1.dp.toPx(),
            (eaveY + roofPeakY) * 0.5f - 3.6.dp.toPx(),
            centerX,
            roofPeakY - 2.6.dp.toPx()
        )
        // 右侧雪坡鼓起
        quadraticTo(
            (centerX + roofRightX) * 0.5f + 1.dp.toPx(),
            (eaveY + roofPeakY) * 0.5f - 3.6.dp.toPx(),
            roofRightX + 1.dp.toPx(),
            eaveY + 1.2.dp.toPx()
        )
        // 右侧雪檐下垂弧度
        quadraticTo(
            roofRightX - 1.5.dp.toPx(),
            eaveY + 3.6.dp.toPx(),
            roofRightX - 4.dp.toPx(),
            eaveY + 2.0.dp.toPx()
        )
        // 雪檐内收起伏回到左檐
        quadraticTo(
            (centerX + roofRightX) * 0.5f,
            (eaveY + roofPeakY) * 0.5f + 1.4.dp.toPx(),
            centerX,
            roofPeakY + 2.2.dp.toPx()
        )
        quadraticTo(
            (roofLeftX + centerX) * 0.5f,
            (eaveY + roofPeakY) * 0.5f + 1.4.dp.toPx(),
            roofLeftX + 4.dp.toPx(),
            eaveY + 2.0.dp.toPx()
        )
        quadraticTo(
            roofLeftX + 1.5.dp.toPx(),
            eaveY + 3.6.dp.toPx(),
            roofLeftX - 1.dp.toPx(),
            eaveY + 1.2.dp.toPx()
        )
        close()
    }
    drawPath(
        path = snowRoofPath,
        brush = Brush.verticalGradient(
            0f to Color.White,
            0.68f to Color(0xFFF1F8FF),
            1f to Color(0xFFCDE6FF),
            startY = roofPeakY - 3.dp.toPx(),
            endY = eaveY + 3.5.dp.toPx()
        )
    )
    // 屋顶积雪柔和边界描边
    drawPath(
        path = snowRoofPath,
        color = if (isDark) Color(0xFFBAE6FD).copy(alpha = 0.35f) else Color(0xFF93C5FD).copy(alpha = 0.38f),
        style = Stroke(width = 0.75.dp.toPx())
    )
}

/**
 * 绘制小屋旁的矮木栅栏（木桩顶部带圆润积雪帽）。
 */
private fun DrawScope.drawSnowyFence(
    startX: Float,
    endX: Float,
    baseY: Float,
    isDark: Boolean
) {
    if (endX <= startX + 6.dp.toPx()) return
    val fenceH = 9.5.dp.toPx()
    val railColor = if (isDark) Color(0xFF6B3E22) else Color(0xFF8C5332)
    val postColor = if (isDark) Color(0xFF7C4A2A) else Color(0xFF9C5E39)

    // 横木栏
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

    // 两根立桩 + 雪帽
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
