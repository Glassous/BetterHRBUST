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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassous.betterhrbust.core.util.FestivalId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 12–2 月冬季节日（圣诞节、平安夜、元旦）贴地加强版顶栏与首卡联动容器：
 * - 严格保持顶部区域高度不变（首卡顶沿仍位于 112dp + 4dp 处，与普通概览页完全一致）；
 * - 以首卡顶部的积雪作为地面，让插画与对应节日场景直接「站」在雪地上。
 */
@Composable
fun WinterGroundedFestivalHeaderWithHero(
    festivalId: FestivalId,
    @DrawableRes drawableRes: Int,
    contentDescription: String,
    isDark: Boolean,
    syncButton: @Composable () -> Unit,
    heroCard: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "winter_festival_twinkle")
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
        // 1. 底层：未来课程 Hero 卡片（带顶部积雪与略微冰封），顶部偏移 112dp 保持高度不变
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 112.dp)
        ) {
            heroCard()
        }

        // 2. 上层：站在首卡积雪地面上的冬季节日全景（高度 120dp）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas

                val groundY = 116.5.dp.toPx()

                // 角色插画脚下的雪地接触阴影
                drawSnowContactShadow(
                    center = Offset(59.dp.toPx(), groundY + 0.5.dp.toPx()),
                    width = 74.dp.toPx(),
                    height = 5.dp.toPx(),
                    isDark = isDark
                )

                when (festivalId) {
                    FestivalId.CHRISTMAS -> drawChristmasGroundedScene(w, groundY, isDark, twinklePhase)
                    FestivalId.CHRISTMAS_EVE -> drawChristmasEveGroundedScene(w, groundY, isDark, twinklePhase)
                    FestivalId.NEW_YEAR -> drawNewYearGroundedScene(w, groundY, isDark, twinklePhase)
                    else -> Unit
                }
            }

            // 左侧节日插画：直接「站」在首卡积雪地面上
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

            // 前景轻薄雪沿：微微包住人物、建筑与树脚底沿，增强踩雪融合感
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val groundY = 117.dp.toPx()
                val tuckColor = Color.White.copy(alpha = if (isDark) 0.72f else 0.88f)
                drawOval(
                    color = tuckColor,
                    topLeft = Offset(20.dp.toPx(), groundY - 1.5.dp.toPx()),
                    size = Size(78.dp.toPx(), 3.6.dp.toPx())
                )
                val mainRightX = (w - 86.dp.toPx()).coerceAtLeast(212.dp.toPx())
                val sideTreeX = mainRightX - 30.dp.toPx()
                val gapStart = 104.dp.toPx()
                val gapEnd = sideTreeX - 17.dp.toPx()
                val gapW = gapEnd - gapStart
                if (gapW >= 46.dp.toPx()) {
                    val midCenterX = gapStart + gapW * 0.48f
                    val midWidth = (gapW * 0.80f).coerceIn(46.dp.toPx(), 78.dp.toPx())
                    drawOval(
                        color = tuckColor,
                        topLeft = Offset(midCenterX - midWidth * 0.44f, groundY - 1.3.dp.toPx()),
                        size = Size(midWidth * 0.88f, 3.2.dp.toPx())
                    )
                }
                drawOval(
                    color = tuckColor,
                    topLeft = Offset(mainRightX - 36.dp.toPx(), groundY - 1.2.dp.toPx()),
                    size = Size(64.dp.toPx(), 3.2.dp.toPx())
                )
            }

            // 紧凑英文祝福语（替代原中文标题与祝福）
            val (greetingText, fontFamily, textColor, fontSize) = when (festivalId) {
                FestivalId.CHRISTMAS -> Quad(
                    "Merry Christmas",
                    FontFamily.Cursive,
                    if (isDark) Color(0xFFFDE68A) else Color(0xFFC2303F),
                    15.5.sp
                )
                FestivalId.CHRISTMAS_EVE -> Quad(
                    "Silent Night",
                    FontFamily.Cursive,
                    if (isDark) Color(0xFFFDE68A) else Color(0xFF2B4C8C),
                    16.sp
                )
                FestivalId.NEW_YEAR -> Quad(
                    "Happy New Year",
                    FontFamily.Serif,
                    if (isDark) Color(0xFFFDE047) else Color(0xFF1D4ED8),
                    14.sp
                )
                else -> Quad(
                    "",
                    FontFamily.Serif,
                    Color.Unspecified,
                    15.sp
                )
            }
            if (greetingText.isNotEmpty()) {
                val endClearance = if (festivalId == FestivalId.NEW_YEAR) 56.dp else 94.dp
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 100.dp, top = 19.dp, end = endClearance)
                ) {
                    Text(
                        text = greetingText,
                        fontFamily = fontFamily,
                        fontStyle = FontStyle.Italic,
                        fontWeight = if (fontFamily == FontFamily.Serif) FontWeight.Bold else FontWeight.SemiBold,
                        fontSize = fontSize,
                        letterSpacing = 0.2.sp,
                        color = textColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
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

/**
 * 非冬雪月份节日（复活节、万圣节）独立加强版顶栏：
 * - 不挨着下方无积雪卡片，维持原有顶栏位置与高度；
 * - 保留原插画，移除中文祝福，加入对应节日的写实/生动元素与优雅英文祝福。
 */
@Composable
fun SeasonalFestivalHeaderBar(
    festivalId: FestivalId,
    @DrawableRes drawableRes: Int,
    contentDescription: String,
    isDark: Boolean,
    syncButton: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "seasonal_festival_motion")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "seasonal_phase"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(78.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas

                when (festivalId) {
                    FestivalId.EASTER -> drawEasterScene(w, h, isDark, phase)
                    FestivalId.HALLOWEEN -> drawHalloweenScene(w, h, isDark, phase)
                    else -> Unit
                }
            }

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(id = drawableRes),
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .width(74.dp)
                        .height(72.dp)
                        .clip(RoundedCornerShape(14.dp))
                )

                Spacer(modifier = Modifier.width(8.dp))

                val (text, color, fontSize) = when (festivalId) {
                    FestivalId.EASTER -> Triple(
                        "Happy Easter",
                        if (isDark) Color(0xFFFDE68A) else Color(0xFF0284C7),
                        15.sp
                    )
                    FestivalId.HALLOWEEN -> Triple(
                        "Happy Halloween",
                        if (isDark) Color(0xFFFB923C) else Color(0xFFC2410C),
                        13.5.sp
                    )
                    else -> Triple("", Color.Unspecified, 15.sp)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 6.dp, end = 24.dp, bottom = 44.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = text,
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontWeight = FontWeight.Bold,
                        fontSize = fontSize,
                        letterSpacing = 0.2.sp,
                        color = color,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))
        syncButton()
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

// =============================================================================
// 1. 圣诞节（12月25日 — 冬季贴地）
// =============================================================================

private fun DrawScope.drawChristmasGroundedScene(
    w: Float,
    groundY: Float,
    isDark: Boolean,
    twinklePhase: Float
) {
    drawFestiveGarlandLights(
        startX = 24.dp.toPx(),
        endX = (w - 58.dp.toPx()).coerceAtLeast(120.dp.toPx()),
        topY = 4.5.dp.toPx(),
        sag = 5.5.dp.toPx(),
        phase = twinklePhase,
        isDark = isDark
    )

    val mainTreeX = (w - 86.dp.toPx()).coerceAtLeast(212.dp.toPx())
    val sideTreeX = mainTreeX - 30.dp.toPx()

    val gapStart = 104.dp.toPx()
    val gapEnd = sideTreeX - 17.dp.toPx()
    val gapW = gapEnd - gapStart
    if (gapW >= 46.dp.toPx()) {
        val cabinWidth = (gapW * 0.80f).coerceIn(46.dp.toPx(), 78.dp.toPx())
        val cabinHeight = (cabinWidth * 0.76f).coerceIn(42.dp.toPx(), 55.dp.toPx())
        val cabinCenterX = gapStart + gapW * 0.48f
        val cabinRightX = cabinCenterX + cabinWidth * 0.5f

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

    drawCandyCane(
        baseCenter = Offset(mainTreeX - 20.dp.toPx(), groundY),
        heightPx = 22.dp.toPx()
    )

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

    if (gapW >= 54.dp.toPx()) {
        drawHollyCluster(
            center = Offset(104.dp.toPx(), groundY - 3.dp.toPx()),
            scale = 0.88f,
            isDark = isDark
        )
    }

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

// =============================================================================
// 2. 平安夜（12月24日 — 冬季贴地，呼应弯月、提灯与蓝雪松）
// =============================================================================

private fun DrawScope.drawChristmasEveGroundedScene(
    w: Float,
    groundY: Float,
    isDark: Boolean,
    twinklePhase: Float
) {
    // 顶部暖金微光细灯串（比圣诞节更柔和宁静）
    drawFestiveGarlandLights(
        startX = 24.dp.toPx(),
        endX = (w - 58.dp.toPx()).coerceAtLeast(120.dp.toPx()),
        topY = 4.5.dp.toPx(),
        sag = 5.0.dp.toPx(),
        phase = twinklePhase,
        isDark = isDark,
        bulbPalette = arrayOf(
            Color(0xFFFDE68A),
            Color(0xFFFBBF24),
            Color(0xFFFFFBEB),
            Color(0xFF93C5FD),
            Color(0xFFFDE68A),
            Color(0xFFFBBF24)
        )
    )

    val mainTreeX = (w - 86.dp.toPx()).coerceAtLeast(212.dp.toPx())
    val sideTreeX = mainTreeX - 30.dp.toPx()

    // 右上方夜空弯月与星光
    drawCrescentMoon(
        center = Offset(mainTreeX - 24.dp.toPx(), 24.dp.toPx()),
        radius = 7.5.dp.toPx(),
        moonColor = if (isDark) Color(0xFFFEF08A) else Color(0xFFFBBF24),
        glowColor = Color(0xFFFDE047).copy(alpha = if (isDark) 0.22f else 0.14f)
    )

    // 中间地面：平安夜尖顶钟楼雪屋（带彩绘拱窗与悬挂暖光提灯）
    val gapStart = 104.dp.toPx()
    val gapEnd = sideTreeX - 17.dp.toPx()
    val gapW = gapEnd - gapStart
    if (gapW >= 46.dp.toPx()) {
        val chapelW = (gapW * 0.78f).coerceIn(46.dp.toPx(), 74.dp.toPx())
        val chapelH = (chapelW * 0.80f).coerceIn(44.dp.toPx(), 58.dp.toPx())
        val chapelCenterX = gapStart + gapW * 0.48f

        drawSnowContactShadow(
            center = Offset(chapelCenterX, groundY + 0.5.dp.toPx()),
            width = chapelW * 1.05f,
            height = 5.dp.toPx(),
            isDark = isDark
        )
        drawSilentNightChapel(
            centerX = chapelCenterX,
            baseY = groundY,
            width = chapelW,
            height = chapelH,
            isDark = isDark,
            twinklePhase = twinklePhase
        )
    }

    // 右侧：两棵冷杉蓝雪松（与插画右下角蓝松树呼应）
    drawSnowContactShadow(
        center = Offset(sideTreeX, groundY + 0.5.dp.toPx()),
        width = 24.dp.toPx(),
        height = 4.dp.toPx(),
        isDark = isDark
    )
    drawRealisticPineTree(
        centerX = sideTreeX,
        baseY = groundY,
        treeHeight = 48.dp.toPx(),
        treeWidth = 28.dp.toPx(),
        isDark = isDark,
        isMain = false,
        twinklePhase = twinklePhase,
        style = PineStyle.BLUE_SPRUCE
    )

    drawSnowContactShadow(
        center = Offset(mainTreeX, groundY + 0.5.dp.toPx()),
        width = 38.dp.toPx(),
        height = 5.dp.toPx(),
        isDark = isDark
    )
    drawRealisticPineTree(
        centerX = mainTreeX,
        baseY = groundY,
        treeHeight = 80.dp.toPx(),
        treeWidth = 48.dp.toPx(),
        isDark = isDark,
        isMain = true,
        twinklePhase = twinklePhase,
        style = PineStyle.BLUE_SPRUCE
    )

    // 树下暖心点缀：红白圣诞袜 + 平安果礼盒
    val stockingX = mainTreeX - 24.dp.toPx()
    drawChristmasStocking(
        topCenter = Offset(stockingX, groundY - 12.dp.toPx()),
        heightPx = 12.dp.toPx()
    )

    val eveGiftX = mainTreeX + 8.dp.toPx()
    drawSnowContactShadow(
        center = Offset(eveGiftX + 6.5.dp.toPx(), groundY + 0.5.dp.toPx()),
        width = 16.dp.toPx(),
        height = 3.2.dp.toPx(),
        isDark = isDark
    )
    drawGiftBox(
        bottomLeft = Offset(eveGiftX, groundY),
        boxWidth = 13.dp.toPx(),
        boxHeight = 11.dp.toPx(),
        boxColor = Color(0xFFB91C1C),
        ribbonColor = Color(0xFFFDE68A)
    )

    if (gapW >= 54.dp.toPx()) {
        drawHollyCluster(
            center = Offset(104.dp.toPx(), groundY - 3.dp.toPx()),
            scale = 0.88f,
            isDark = isDark
        )
    }

    // 温柔闪烁的星点
    val s1 = 0.45f + 0.50f * ((sin(twinklePhase) + 1f) * 0.5f)
    val s2 = 0.40f + 0.50f * ((sin(twinklePhase + 2.2f) + 1f) * 0.5f)
    val starColor = if (isDark) Color(0xFFFEF08A) else Color(0xFFF59E0B)
    drawFourPointSparkle(Offset(mainTreeX - 42.dp.toPx(), 42.dp.toPx()), 3.8.dp.toPx(), starColor.copy(alpha = s1))
    drawFourPointSparkle(Offset(107.dp.toPx(), 24.dp.toPx()), 3.0.dp.toPx(), starColor.copy(alpha = s2))
}

// =============================================================================
// 3. 元旦（1月1日 — 冬季贴地，呼应礼炮彩带与蓝白气球）
// =============================================================================

private fun DrawScope.drawNewYearGroundedScene(
    w: Float,
    groundY: Float,
    isDark: Boolean,
    twinklePhase: Float
) {
    val mainRightX = (w - 86.dp.toPx()).coerceAtLeast(212.dp.toPx())
    val sideTreeX = mainRightX - 30.dp.toPx()

    // 顶部空中绽放的两朵新年烟花（位于右上同步按钮上方空域，避免遮挡 "Happy New Year"）+ 飘舞彩带纸屑
    val fwPulse1 = 0.55f + 0.45f * ((sin(twinklePhase) + 1f) * 0.5f)
    val fwPulse2 = 0.55f + 0.45f * ((sin(twinklePhase + 1.8f) + 1f) * 0.5f)
    drawFireworkBurst(
        center = Offset(w - 32.dp.toPx(), 17.dp.toPx()),
        radius = 11.dp.toPx(),
        primaryColor = if (isDark) Color(0xFFFDE047) else Color(0xFFF59E0B),
        accentColor = if (isDark) Color(0xFF93C5FD) else Color(0xFF3B82F6),
        alpha = fwPulse1
    )
    drawFireworkBurst(
        center = Offset(w - 70.dp.toPx(), 12.dp.toPx()),
        radius = 7.5.dp.toPx(),
        primaryColor = if (isDark) Color(0xFF93C5FD) else Color(0xFF2563EB),
        accentColor = if (isDark) Color(0xFFFDE68A) else Color(0xFFF59E0B),
        alpha = fwPulse2
    )
    drawNewYearConfetti(
        startX = 96.dp.toPx(),
        endX = w - 58.dp.toPx(),
        topY = 4.dp.toPx(),
        phase = twinklePhase,
        isDark = isDark
    )

    // 中间地面：雪顶迎新小钟亭（暖红金灯笼 + 金色迎新大钟）
    val gapStart = 104.dp.toPx()
    val gapEnd = sideTreeX - 17.dp.toPx()
    val gapW = gapEnd - gapStart
    if (gapW >= 46.dp.toPx()) {
        val pavW = (gapW * 0.80f).coerceIn(48.dp.toPx(), 78.dp.toPx())
        val pavH = (pavW * 0.72f).coerceIn(42.dp.toPx(), 54.dp.toPx())
        val pavCenterX = gapStart + gapW * 0.48f

        drawSnowContactShadow(
            center = Offset(pavCenterX, groundY + 0.5.dp.toPx()),
            width = pavW * 1.05f,
            height = 5.dp.toPx(),
            isDark = isDark
        )
        drawNewYearBellPavilion(
            centerX = pavCenterX,
            baseY = groundY,
            width = pavW,
            height = pavH,
            isDark = isDark,
            twinklePhase = twinklePhase
        )

        // 亭旁斜插的两支仙女棒火花
        val sparkX = pavCenterX + pavW * 0.5f + 5.dp.toPx()
        if (sparkX < gapEnd - 4.dp.toPx()) {
            drawSparklerStick(
                base = Offset(sparkX, groundY),
                heightPx = 15.dp.toPx(),
                phase = twinklePhase
            )
        }
    }

    // 右侧：雪松 + 新年礼盒 + 飘浮的蓝白/香槟金气球（呼应插画气球）
    drawSnowContactShadow(
        center = Offset(sideTreeX, groundY + 0.5.dp.toPx()),
        width = 24.dp.toPx(),
        height = 4.dp.toPx(),
        isDark = isDark
    )
    drawRealisticPineTree(
        centerX = sideTreeX,
        baseY = groundY,
        treeHeight = 46.dp.toPx(),
        treeWidth = 28.dp.toPx(),
        isDark = isDark,
        isMain = false,
        twinklePhase = twinklePhase,
        style = PineStyle.BLUE_SPRUCE
    )

    // 主区域右方：蓝金礼盒 + 系着飘浮气球
    val giftX = mainRightX - 8.dp.toPx()
    drawSnowContactShadow(
        center = Offset(giftX + 8.dp.toPx(), groundY + 0.5.dp.toPx()),
        width = 22.dp.toPx(),
        height = 4.dp.toPx(),
        isDark = isDark
    )
    drawGiftBox(
        bottomLeft = Offset(giftX, groundY),
        boxWidth = 15.dp.toPx(),
        boxHeight = 13.dp.toPx(),
        boxColor = Color(0xFF2563EB),
        ribbonColor = Color(0xFFFDE047)
    )
    drawGiftBox(
        bottomLeft = Offset(giftX + 13.dp.toPx(), groundY),
        boxWidth = 12.dp.toPx(),
        boxHeight = 10.dp.toPx(),
        boxColor = Color(0xFFDC2626),
        ribbonColor = Color(0xFFF8FAFC)
    )

    // 系在礼盒上的两个摇曳庆典气球
    val sway1 = sin(twinklePhase) * 2.2.dp.toPx()
    val sway2 = sin(twinklePhase + 1.4f) * 2.0.dp.toPx()
    drawCelebrationBalloon(
        anchor = Offset(giftX + 7.5.dp.toPx(), groundY - 13.dp.toPx()),
        balloonCenter = Offset(mainRightX - 5.dp.toPx() + sway1, 46.dp.toPx()),
        radiusX = 8.5.dp.toPx(),
        radiusY = 10.5.dp.toPx(),
        color = Color(0xFF3B82F6),
        hasStarPattern = true
    )
    drawCelebrationBalloon(
        anchor = Offset(giftX + 19.dp.toPx(), groundY - 10.dp.toPx()),
        balloonCenter = Offset(mainRightX + 12.dp.toPx() + sway2, 58.dp.toPx()),
        radiusX = 7.5.dp.toPx(),
        radiusY = 9.2.dp.toPx(),
        color = Color(0xFFF59E0B),
        hasStarPattern = false
    )

    // 一旁站一只戴派对帽的小雪人
    drawPartySnowman(
        centerX = mainRightX - 20.dp.toPx(),
        baseY = groundY,
        heightPx = 22.dp.toPx(),
        isDark = isDark
    )
}

// =============================================================================
// 4. 复活节（春季3-4月 — 无雪独立顶栏，春日绿草、彩蛋、小兔与蝴蝶）
// =============================================================================

private fun DrawScope.drawEasterScene(
    w: Float,
    h: Float,
    isDark: Boolean,
    phase: Float
) {
    val groundY = h - 3.dp.toPx()

    // 1. 春日嫩绿小草坪弧线（无雪）
    val meadowPath = Path().apply {
        moveTo(14.dp.toPx(), h)
        quadraticTo(w * 0.45f, groundY - 11.dp.toPx(), w - 2.dp.toPx(), groundY - 3.dp.toPx())
        lineTo(w - 2.dp.toPx(), h)
        close()
    }
    drawPath(
        path = meadowPath,
        brush = Brush.verticalGradient(
            0f to if (isDark) Color(0xFF2F855A).copy(alpha = 0.72f) else Color(0xFF86EFAC).copy(alpha = 0.85f),
            1f to if (isDark) Color(0xFF1E4E38).copy(alpha = 0.82f) else Color(0xFF4ADE80).copy(alpha = 0.72f),
            startY = groundY - 10.dp.toPx(),
            endY = h
        )
    )

    val sceneStartX = 82.dp.toPx()
    val rightEdge = w - 6.dp.toPx()
    val sceneW = (rightEdge - sceneStartX).coerceAtLeast(100.dp.toPx())

    // 2. 草坪右区：编织小藤篮 + 3 颗手绘彩蛋
    val basketX = rightEdge - 28.dp.toPx()
    drawEasterBasket(
        centerX = basketX,
        baseY = groundY - 2.dp.toPx(),
        width = 24.dp.toPx(),
        height = 17.dp.toPx()
    )

    val eggBaseY = groundY - 1.5.dp.toPx()
    drawEasterEgg(
        center = Offset(basketX - 24.dp.toPx(), eggBaseY - 7.5.dp.toPx()),
        rx = 5.5.dp.toPx(),
        ry = 7.5.dp.toPx(),
        baseColor = Color(0xFFF9A8D4),
        patternColor = Color.White,
        patternType = 0
    )
    drawEasterEgg(
        center = Offset(basketX - 36.dp.toPx(), eggBaseY - 6.5.dp.toPx()),
        rx = 5.0.dp.toPx(),
        ry = 6.8.dp.toPx(),
        baseColor = Color(0xFF7DD3FC),
        patternColor = Color(0xFFFEF08A),
        patternType = 1
    )

    // 3. 中下草地：侧坐的长耳小白兔剪影（稳稳位于英文祝福下方）
    if (sceneW >= 110.dp.toPx()) {
        drawEasterBunny(
            baseCenter = Offset(sceneStartX + 34.dp.toPx(), groundY - 1.dp.toPx()),
            heightPx = 22.dp.toPx(),
            isDark = isDark
        )
    }

    // 4. 草坪盛开小雏菊与郁金香
    drawSpringFlower(Offset(sceneStartX + 14.dp.toPx(), groundY - 3.dp.toPx()), 11.dp.toPx(), Color(0xFFF472B6), isTulip = true)
    drawSpringFlower(Offset(sceneStartX + 60.dp.toPx(), groundY - 2.dp.toPx()), 9.dp.toPx(), Color.White, isTulip = false)
    drawSpringFlower(Offset(rightEdge - 8.dp.toPx(), groundY - 2.5.dp.toPx()), 10.dp.toPx(), Color(0xFFFACC15), isTulip = true)

    // 5. 右上空域翩翩起舞的春日小蝴蝶（避开左侧英文标题）
    val flap1 = 0.55f + 0.45f * sin(phase * 3f)
    val bob1 = sin(phase * 1.5f) * 2.5.dp.toPx()
    drawButterfly(
        center = Offset(rightEdge - 20.dp.toPx(), 17.dp.toPx() + bob1),
        sizePx = 7.dp.toPx(),
        wingColor = Color(0xFFFDE047),
        flapScale = flap1
    )
    if (sceneW >= 120.dp.toPx()) {
        val bob2 = sin(phase * 1.5f + 1.7f) * 2.dp.toPx()
        drawButterfly(
            center = Offset(rightEdge - 48.dp.toPx(), 27.dp.toPx() + bob2),
            sizePx = 5.5.dp.toPx(),
            wingColor = Color(0xFF93C5FD),
            flapScale = 0.6f + 0.4f * sin(phase * 3f + 1.2f)
        )
    }
}

// =============================================================================
// 5. 万圣节（10月31日 — 无雪独立顶栏，夜色小坡、南瓜灯、小幽灵、蝙蝠与黑猫）
// =============================================================================

private fun DrawScope.drawHalloweenScene(
    w: Float,
    h: Float,
    isDark: Boolean,
    phase: Float
) {
    val groundY = h - 3.dp.toPx()

    // 1. 午夜深紫剪影土坡（无雪）
    val hillPath = Path().apply {
        moveTo(14.dp.toPx(), h)
        quadraticTo(w * 0.48f, groundY - 11.dp.toPx(), w - 2.dp.toPx(), groundY - 2.dp.toPx())
        lineTo(w - 2.dp.toPx(), h)
        close()
    }
    drawPath(
        path = hillPath,
        brush = Brush.verticalGradient(
            0f to if (isDark) Color(0xFF3B2259).copy(alpha = 0.85f) else Color(0xFF5B3A7D).copy(alpha = 0.72f),
            1f to if (isDark) Color(0xFF231338).copy(alpha = 0.92f) else Color(0xFF3D2359).copy(alpha = 0.85f),
            startY = groundY - 10.dp.toPx(),
            endY = h
        )
    )

    val sceneStartX = 82.dp.toPx()
    val rightEdge = w - 6.dp.toPx()
    val sceneW = (rightEdge - sceneStartX).coerceAtLeast(100.dp.toPx())

    // 2. 歪斜古木小栅栏（位于文字下方）
    if (sceneW >= 115.dp.toPx()) {
        drawSpookyFence(
            startX = sceneStartX + 44.dp.toPx(),
            endX = sceneStartX + 78.dp.toPx(),
            baseY = groundY - 2.dp.toPx()
        )
    }

    // 3. 右上弯月与展翅蝙蝠
    drawCrescentMoon(
        center = Offset(rightEdge - 16.dp.toPx(), 16.dp.toPx()),
        radius = 8.dp.toPx(),
        moonColor = if (isDark) Color(0xFFFEF08A) else Color(0xFFF59E0B),
        glowColor = Color(0xFFFBBF24).copy(alpha = if (isDark) 0.22f else 0.14f)
    )
    drawBat(
        center = Offset(rightEdge - 42.dp.toPx(), 15.dp.toPx() + sin(phase * 2f) * 2.dp.toPx()),
        wingSpan = 13.dp.toPx(),
        color = if (isDark) Color(0xFF1E1B2E) else Color(0xFF2D223C)
    )
    if (sceneW >= 135.dp.toPx()) {
        drawBat(
            center = Offset(rightEdge - 58.dp.toPx(), 26.dp.toPx() + sin(phase * 2f + 1.5f) * 1.5.dp.toPx()),
            wingSpan = 9.5.dp.toPx(),
            color = if (isDark) Color(0xFF1E1B2E) else Color(0xFF2D223C)
        )
    }

    // 4. 右侧上方漂浮的戴巫师帽微笑小幽灵（避开左侧标题）
    val ghostBob = sin(phase * 1.6f) * 2.2.dp.toPx()
    drawCuteGhost(
        center = Offset(rightEdge - 42.dp.toPx(), 42.dp.toPx() + ghostBob),
        sizePx = 14.dp.toPx()
    )

    // 5. 右下土坡：发光大小杰克南瓜灯 + 小黑猫 + 散落糖果
    val mainJackX = rightEdge - 20.dp.toPx()
    drawJackOLantern(
        center = Offset(mainJackX, groundY - 9.dp.toPx()),
        width = 20.dp.toPx(),
        height = 16.dp.toPx(),
        glowPhase = phase
    )
    drawJackOLantern(
        center = Offset(mainJackX - 18.dp.toPx(), groundY - 6.dp.toPx()),
        width = 13.dp.toPx(),
        height = 10.5.dp.toPx(),
        glowPhase = phase + 1.2f
    )
    if (sceneW >= 110.dp.toPx()) {
        drawHalloweenBlackCat(
            baseCenter = Offset(sceneStartX + 26.dp.toPx(), groundY - 1.5.dp.toPx()),
            heightPx = 18.dp.toPx()
        )
    }
    drawWrappedCandy(Offset(mainJackX - 33.dp.toPx(), groundY - 2.dp.toPx()), Color(0xFFA855F7))
    drawWrappedCandy(Offset(rightEdge - 6.dp.toPx(), groundY - 2.5.dp.toPx()), Color(0xFFF97316))
}

// =============================================================================
// 各节日专属建筑与道具绘制函数
// =============================================================================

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

    // 红砖烟囱与热烟
    val chimW = (cabinWidth * 0.14f).coerceAtLeast(7.dp.toPx())
    val chimX = centerX + bodyW * 0.16f
    val chimTopY = roofPeakY - 4.5.dp.toPx()
    val chimBotY = wallTopY - roofH * 0.12f

    for (s in 0 until 3) {
        val t = ((twinklePhase / (2f * PI.toFloat())) + s * 0.33f) % 1f
        val puffY = chimTopY - 2.dp.toPx() - t * 11.dp.toPx()
        val driftX = sin(t * PI.toFloat() * 1.6f + s) * 2.5.dp.toPx() + t * 2.dp.toPx()
        val puffR = 2.0.dp.toPx() + t * 2.4.dp.toPx()
        val puffAlpha = (1f - t) * (if (isDark) 0.24f else 0.34f)
        drawCircle(
            color = Color.White.copy(alpha = puffAlpha),
            radius = puffR,
            center = Offset(chimX + chimW * 0.5f + driftX, puffY)
        )
    }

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

    // 屋身原木墙体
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

    val plankLineColor = Color(0xFF3E1F0D).copy(alpha = 0.28f)
    for (p in 1 until 4) {
        val py = wallTopY + (wallH * p / 4)
        drawLine(
            color = plankLineColor,
            start = Offset(leftX + 1.dp.toPx(), py),
            end = Offset(rightX - 1.dp.toPx(), py),
            strokeWidth = 0.75.dp.toPx()
        )
    }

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

    val plinthH = 3.2.dp.toPx()
    drawRoundRect(
        color = if (isDark) Color(0xFF475569) else Color(0xFF64748B),
        topLeft = Offset(leftX - 0.6.dp.toPx(), baseY - plinthH),
        size = Size(bodyW + 1.2.dp.toPx(), plinthH),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )

    // 暖光十字格子窗
    val winSize = (bodyW * 0.25f).coerceAtLeast(10.dp.toPx())
    val winX = centerX + bodyW * 0.08f
    val winY = wallTopY + wallH * 0.24f
    val glowPulse = 0.85f + 0.15f * ((sin(twinklePhase * 0.9f) + 1f) * 0.5f)

    drawCircle(
        color = Color(0xFFFBBF24).copy(alpha = (if (isDark) 0.28f else 0.16f) * glowPulse),
        radius = winSize * 0.95f,
        center = Offset(winX + winSize * 0.5f, winY + winSize * 0.5f)
    )
    drawRoundRect(
        color = Color(0xFF3E2212),
        topLeft = Offset(winX - 1.2.dp.toPx(), winY - 1.2.dp.toPx()),
        size = Size(winSize + 2.4.dp.toPx(), winSize + 2.4.dp.toPx()),
        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
    )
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
    drawRoundRect(
        color = Color.White.copy(alpha = 0.94f),
        topLeft = Offset(winX - 1.4.dp.toPx(), winY + winSize - 0.3.dp.toPx()),
        size = Size(winSize + 2.8.dp.toPx(), 2.2.dp.toPx()),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )

    // 大门 + 圣诞花环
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

    // 屋顶木檐 + 冰棱 + 厚积雪
    drawSnowyGableRoof(
        centerX = centerX,
        roofLeftX = leftX - overhang,
        roofRightX = rightX + overhang,
        roofPeakY = roofPeakY,
        eaveY = wallTopY + 1.8.dp.toPx(),
        roofFrameColor = if (isDark) Color(0xFF3A1D12) else Color(0xFF5A2D1C),
        isDark = isDark
    )
}

private fun DrawScope.drawSilentNightChapel(
    centerX: Float,
    baseY: Float,
    width: Float,
    height: Float,
    isDark: Boolean,
    twinklePhase: Float
) {
    val bodyW = width * 0.78f
    val wallH = height * 0.52f
    val leftX = centerX - bodyW * 0.5f
    val rightX = centerX + bodyW * 0.5f
    val wallTopY = baseY - wallH
    val roofPeakY = baseY - height
    val overhang = (width - bodyW) * 0.5f

    // 1. 屋顶金色小十字星标 / 钟楼尖顶
    val spireColor = Color(0xFFFACC15)
    drawLine(
        color = spireColor,
        start = Offset(centerX, roofPeakY - 7.dp.toPx()),
        end = Offset(centerX, roofPeakY),
        strokeWidth = 1.4.dp.toPx(),
        cap = StrokeCap.Round
    )
    drawLine(
        color = spireColor,
        start = Offset(centerX - 2.6.dp.toPx(), roofPeakY - 4.5.dp.toPx()),
        end = Offset(centerX + 2.6.dp.toPx(), roofPeakY - 4.5.dp.toPx()),
        strokeWidth = 1.2.dp.toPx(),
        cap = StrokeCap.Round
    )

    // 2. 暖石青砖墙体（静谧夜雪氛围）
    val wallLeft = if (isDark) Color(0xFF475569) else Color(0xFF64748B)
    val wallRight = if (isDark) Color(0xFF334155) else Color(0xFF475569)
    val wallPath = Path().apply {
        moveTo(leftX, baseY)
        lineTo(leftX, wallTopY)
        lineTo(centerX, roofPeakY + 2.dp.toPx())
        lineTo(rightX, wallTopY)
        lineTo(rightX, baseY)
        close()
    }
    drawPath(
        path = wallPath,
        brush = Brush.horizontalGradient(
            0f to wallLeft,
            0.6f to wallLeft,
            1f to wallRight,
            startX = leftX,
            endX = rightX
        )
    )

    // 石砌基座
    val plinthH = 3.dp.toPx()
    drawRoundRect(
        color = if (isDark) Color(0xFF1E293B) else Color(0xFF475569),
        topLeft = Offset(leftX - 0.8.dp.toPx(), baseY - plinthH),
        size = Size(bodyW + 1.6.dp.toPx(), plinthH),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )

    // 3. 上方圆形玫瑰彩窗（透出暖金光芒）
    val roseCenter = Offset(centerX, wallTopY - (wallTopY - roofPeakY) * 0.25f)
    val roseR = (bodyW * 0.12f).coerceAtLeast(3.8.dp.toPx())
    drawCircle(
        color = Color(0xFFFDE047).copy(alpha = if (isDark) 0.34f else 0.20f),
        radius = roseR * 1.8f,
        center = roseCenter
    )
    drawCircle(color = Color(0xFF1E293B), radius = roseR + 0.9.dp.toPx(), center = roseCenter)
    drawCircle(color = Color(0xFFFDE047), radius = roseR, center = roseCenter)

    // 4. 暖光尖拱窗（右侧）
    val winW = (bodyW * 0.22f).coerceAtLeast(8.5.dp.toPx())
    val winH = wallH * 0.56f
    val winX = centerX + bodyW * 0.12f
    val winBotY = baseY - plinthH - 3.dp.toPx()
    val winTopY = winBotY - winH
    val glowPulse = 0.85f + 0.15f * ((sin(twinklePhase) + 1f) * 0.5f)
    drawCircle(
        color = Color(0xFFFBBF24).copy(alpha = (if (isDark) 0.28f else 0.16f) * glowPulse),
        radius = winW * 1.1f,
        center = Offset(winX + winW * 0.5f, winTopY + winH * 0.5f)
    )
    val archWinPath = Path().apply {
        moveTo(winX, winBotY)
        lineTo(winX, winTopY + winW * 0.5f)
        quadraticTo(winX + winW * 0.5f, winTopY - 2.dp.toPx(), winX + winW, winTopY + winW * 0.5f)
        lineTo(winX + winW, winBotY)
        close()
    }
    drawPath(
        path = archWinPath,
        brush = Brush.verticalGradient(
            0f to Color(0xFFFEF3C7),
            1f to Color(0xFFF59E0B),
            startY = winTopY,
            endY = winBotY
        )
    )
    drawPath(
        path = archWinPath,
        color = Color(0xFF1E293B),
        style = Stroke(width = 1.dp.toPx())
    )

    // 5. 胡桃木拱门 + 门边挂着的金色星光提灯（呼应插画女孩手中的提灯）
    val doorW = (bodyW * 0.28f).coerceAtLeast(10.dp.toPx())
    val doorH = wallH * 0.68f
    val doorX = leftX + bodyW * 0.14f
    val doorTopY = baseY - plinthH * 0.4f - doorH
    drawRoundRect(
        color = Color(0xFF5C2D16),
        topLeft = Offset(doorX, doorTopY),
        size = Size(doorW, doorH),
        cornerRadius = CornerRadius(doorW * 0.48f, doorW * 0.48f)
    )
    // 门边悬挂金色小提灯
    val lanternPos = Offset(doorX + doorW + 2.5.dp.toPx(), doorTopY + doorH * 0.35f)
    drawCircle(
        color = Color(0xFFFDE047).copy(alpha = 0.42f * glowPulse),
        radius = 5.5.dp.toPx(),
        center = lanternPos
    )
    drawRoundRect(
        color = Color(0xFFFACC15),
        topLeft = Offset(lanternPos.x - 1.8.dp.toPx(), lanternPos.y - 2.2.dp.toPx()),
        size = Size(3.6.dp.toPx(), 4.4.dp.toPx()),
        cornerRadius = CornerRadius(0.8.dp.toPx(), 0.8.dp.toPx())
    )

    // 6. 覆雪斜坡屋顶（深蓝屋檐 + 厚积雪）
    drawSnowyGableRoof(
        centerX = centerX,
        roofLeftX = leftX - overhang,
        roofRightX = rightX + overhang,
        roofPeakY = roofPeakY,
        eaveY = wallTopY + 1.8.dp.toPx(),
        roofFrameColor = if (isDark) Color(0xFF1E3A5F) else Color(0xFF2B4C7E),
        isDark = isDark
    )
}

private fun DrawScope.drawSnowyGableRoof(
    centerX: Float,
    roofLeftX: Float,
    roofRightX: Float,
    roofPeakY: Float,
    eaveY: Float,
    roofFrameColor: Color,
    isDark: Boolean
) {
    val roofBasePath = Path().apply {
        moveTo(roofLeftX, eaveY + 1.5.dp.toPx())
        lineTo(centerX, roofPeakY)
        lineTo(roofRightX, eaveY + 1.5.dp.toPx())
        lineTo(roofRightX - 1.dp.toPx(), eaveY + 3.8.dp.toPx())
        lineTo(centerX, roofPeakY + 3.2.dp.toPx())
        lineTo(roofLeftX + 1.dp.toPx(), eaveY + 3.8.dp.toPx())
        close()
    }
    drawPath(path = roofBasePath, color = roofFrameColor)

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

    val snowRoofPath = Path().apply {
        moveTo(roofLeftX - 1.dp.toPx(), eaveY + 1.2.dp.toPx())
        quadraticTo(
            (roofLeftX + centerX) * 0.5f - 1.dp.toPx(),
            (eaveY + roofPeakY) * 0.5f - 3.6.dp.toPx(),
            centerX,
            roofPeakY - 2.6.dp.toPx()
        )
        quadraticTo(
            (centerX + roofRightX) * 0.5f + 1.dp.toPx(),
            (eaveY + roofPeakY) * 0.5f - 3.6.dp.toPx(),
            roofRightX + 1.dp.toPx(),
            eaveY + 1.2.dp.toPx()
        )
        quadraticTo(
            roofRightX - 1.5.dp.toPx(),
            eaveY + 3.6.dp.toPx(),
            roofRightX - 4.dp.toPx(),
            eaveY + 2.0.dp.toPx()
        )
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
    drawPath(
        path = snowRoofPath,
        color = if (isDark) Color(0xFFBAE6FD).copy(alpha = 0.35f) else Color(0xFF93C5FD).copy(alpha = 0.38f),
        style = Stroke(width = 0.75.dp.toPx())
    )
}

private fun DrawScope.drawChristmasStocking(
    topCenter: Offset,
    heightPx: Float
) {
    val w = heightPx * 0.58f
    val path = Path().apply {
        moveTo(topCenter.x - w * 0.38f, topCenter.y)
        lineTo(topCenter.x + w * 0.38f, topCenter.y)
        lineTo(topCenter.x + w * 0.38f, topCenter.y + heightPx * 0.65f)
        quadraticTo(topCenter.x + w * 0.4f, topCenter.y + heightPx, topCenter.x - w * 0.55f, topCenter.y + heightPx)
        quadraticTo(topCenter.x - w * 0.9f, topCenter.y + heightPx * 0.8f, topCenter.x - w * 0.38f, topCenter.y + heightPx * 0.55f)
        close()
    }
    drawPath(path = path, color = Color(0xFFDC2626))
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(topCenter.x - w * 0.44f, topCenter.y - 1.dp.toPx()),
        size = Size(w * 0.88f, heightPx * 0.24f),
        cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
    )
}

private fun DrawScope.drawNewYearBellPavilion(
    centerX: Float,
    baseY: Float,
    width: Float,
    height: Float,
    isDark: Boolean,
    twinklePhase: Float
) {
    val bodyW = width * 0.74f
    val leftX = centerX - bodyW * 0.5f
    val rightX = centerX + bodyW * 0.5f
    val eaveY = baseY - height * 0.62f
    val peakY = baseY - height

    // 1. 底座雪石台阶
    val stepH = 4.dp.toPx()
    drawRoundRect(
        color = if (isDark) Color(0xFF475569) else Color(0xFF94A3B8),
        topLeft = Offset(leftX - 3.dp.toPx(), baseY - stepH),
        size = Size(bodyW + 6.dp.toPx(), stepH),
        cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
    )

    // 2. 朱红双立柱 + 亭内背景暖光
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color(0xFFFEF3C7).copy(alpha = if (isDark) 0.16f else 0.25f),
            1f to Color.Transparent,
            startY = eaveY,
            endY = baseY - stepH
        ),
        topLeft = Offset(leftX + 3.dp.toPx(), eaveY),
        size = Size(bodyW - 6.dp.toPx(), baseY - stepH - eaveY)
    )
    val pillarW = 3.5.dp.toPx()
    val pillarColor = Color(0xFFB91C1C)
    drawRoundRect(
        color = pillarColor,
        topLeft = Offset(leftX + 2.dp.toPx(), eaveY),
        size = Size(pillarW, baseY - stepH - eaveY + 0.5.dp.toPx()),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )
    drawRoundRect(
        color = pillarColor,
        topLeft = Offset(rightX - 2.dp.toPx() - pillarW, eaveY),
        size = Size(pillarW, baseY - stepH - eaveY + 0.5.dp.toPx()),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )
    // 顶部红木横梁
    drawRect(
        color = Color(0xFF991B1B),
        topLeft = Offset(leftX, eaveY),
        size = Size(bodyW, 3.2.dp.toPx())
    )

    // 3. 中央悬挂的金色迎新大钟（微微摆动感）
    val bellW = (bodyW * 0.30f).coerceAtLeast(11.dp.toPx())
    val bellH = height * 0.32f
    val bellTopY = eaveY + 4.dp.toPx()
    val bellPath = Path().apply {
        moveTo(centerX - bellW * 0.28f, bellTopY)
        lineTo(centerX + bellW * 0.28f, bellTopY)
        cubicTo(
            centerX + bellW * 0.34f, bellTopY + bellH * 0.55f,
            centerX + bellW * 0.52f, bellTopY + bellH * 0.85f,
            centerX + bellW * 0.55f, bellTopY + bellH
        )
        lineTo(centerX - bellW * 0.55f, bellTopY + bellH)
        cubicTo(
            centerX - bellW * 0.52f, bellTopY + bellH * 0.85f,
            centerX - bellW * 0.34f, bellTopY + bellH * 0.55f,
            centerX - bellW * 0.28f, bellTopY
        )
        close()
    }
    drawPath(
        path = bellPath,
        brush = Brush.horizontalGradient(
            0f to Color(0xFFD97706),
            0.45f to Color(0xFFFDE047),
            1f to Color(0xFFB45309),
            startX = centerX - bellW * 0.55f,
            endX = centerX + bellW * 0.55f
        )
    )
    drawCircle(
        color = Color(0xFFF59E0B),
        radius = 1.6.dp.toPx(),
        center = Offset(centerX, bellTopY + bellH + 1.2.dp.toPx())
    )

    // 4. 左右檐角悬挂的红金发光灯笼
    val lanternPulse = 0.82f + 0.18f * ((sin(twinklePhase) + 1f) * 0.5f)
    for (lx in floatArrayOf(leftX - 1.dp.toPx(), rightX + 1.dp.toPx())) {
        val ly = eaveY + 6.5.dp.toPx()
        drawCircle(
            color = Color(0xFFEF4444).copy(alpha = (if (isDark) 0.32f else 0.18f) * lanternPulse),
            radius = 6.dp.toPx(),
            center = Offset(lx, ly)
        )
        drawOval(
            color = Color(0xFFEF4444),
            topLeft = Offset(lx - 3.dp.toPx(), ly - 3.5.dp.toPx()),
            size = Size(6.dp.toPx(), 7.dp.toPx())
        )
        drawRect(
            color = Color(0xFFFACC15),
            topLeft = Offset(lx - 1.6.dp.toPx(), ly - 4.2.dp.toPx()),
            size = Size(3.2.dp.toPx(), 1.2.dp.toPx())
        )
        drawLine(
            color = Color(0xFFFACC15),
            start = Offset(lx, ly + 3.5.dp.toPx()),
            end = Offset(lx, ly + 6.5.dp.toPx()),
            strokeWidth = 1.dp.toPx()
        )
    }

    // 5. 翘角飞檐屋顶 + 屋顶积雪
    val roofLeftX = centerX - width * 0.54f
    val roofRightX = centerX + width * 0.54f
    val roofPath = Path().apply {
        moveTo(roofLeftX, eaveY + 1.5.dp.toPx())
        quadraticTo((roofLeftX + centerX) * 0.5f, eaveY - 2.dp.toPx(), centerX, peakY)
        quadraticTo((centerX + roofRightX) * 0.5f, eaveY - 2.dp.toPx(), roofRightX, eaveY + 1.5.dp.toPx())
        lineTo(roofRightX - 3.dp.toPx(), eaveY + 3.5.dp.toPx())
        lineTo(roofLeftX + 3.dp.toPx(), eaveY + 3.5.dp.toPx())
        close()
    }
    drawPath(path = roofPath, color = if (isDark) Color(0xFF1E3A5F) else Color(0xFF284770))

    val roofSnow = Path().apply {
        moveTo(roofLeftX - 0.5.dp.toPx(), eaveY + 1.dp.toPx())
        quadraticTo((roofLeftX + centerX) * 0.5f, eaveY - 4.5.dp.toPx(), centerX, peakY - 2.5.dp.toPx())
        quadraticTo((centerX + roofRightX) * 0.5f, eaveY - 4.5.dp.toPx(), roofRightX + 0.5.dp.toPx(), eaveY + 1.dp.toPx())
        quadraticTo((centerX + roofRightX) * 0.5f, eaveY - 1.dp.toPx(), centerX, peakY + 1.5.dp.toPx())
        quadraticTo((roofLeftX + centerX) * 0.5f, eaveY - 1.dp.toPx(), roofLeftX - 0.5.dp.toPx(), eaveY + 1.dp.toPx())
        close()
    }
    drawPath(
        path = roofSnow,
        brush = Brush.verticalGradient(
            0f to Color.White,
            1f to Color(0xFFDCEEFF),
            startY = peakY - 3.dp.toPx(),
            endY = eaveY + 2.dp.toPx()
        )
    )
    drawCircle(
        color = Color(0xFFFACC15),
        radius = 2.4.dp.toPx(),
        center = Offset(centerX, peakY - 3.dp.toPx())
    )
}

private fun DrawScope.drawFireworkBurst(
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

private fun DrawScope.drawNewYearConfetti(
    startX: Float,
    endX: Float,
    topY: Float,
    phase: Float,
    isDark: Boolean
) {
    if (endX <= startX + 20f) return
    val span = endX - startX
    val colors = arrayOf(
        Color(0xFF3B82F6),
        Color(0xFFFACC15),
        if (isDark) Color(0xFFF8FAFC) else Color(0xFF60A5FA),
        Color(0xFFEF4444)
    )
    for (i in 0 until 7) {
        val frac = (i + 0.4f) / 7.4f
        val cx = startX + span * frac
        val cy = topY + (i % 3) * 7.dp.toPx() + sin(phase + i) * 1.8.dp.toPx()
        rotate(degrees = 25f * i + phase * 18f, pivot = Offset(cx, cy)) {
            drawRoundRect(
                color = colors[i % colors.size].copy(alpha = 0.82f),
                topLeft = Offset(cx - 2.dp.toPx(), cy - 1.dp.toPx()),
                size = Size(4.dp.toPx(), 2.dp.toPx()),
                cornerRadius = CornerRadius(0.6.dp.toPx(), 0.6.dp.toPx())
            )
        }
    }
}

private fun DrawScope.drawCelebrationBalloon(
    anchor: Offset,
    balloonCenter: Offset,
    radiusX: Float,
    radiusY: Float,
    color: Color,
    hasStarPattern: Boolean
) {
    val stringPath = Path().apply {
        moveTo(anchor.x, anchor.y)
        quadraticTo(
            (anchor.x + balloonCenter.x) * 0.5f - 3.dp.toPx(),
            (anchor.y + balloonCenter.y) * 0.5f,
            balloonCenter.x,
            balloonCenter.y + radiusY
        )
    }
    drawPath(
        path = stringPath,
        color = Color(0xFFFDE68A).copy(alpha = 0.78f),
        style = Stroke(width = 0.9.dp.toPx())
    )
    drawOval(
        brush = Brush.radialGradient(
            0f to Color.White.copy(alpha = 0.55f),
            0.35f to color,
            1f to color.copy(alpha = 0.92f),
            center = Offset(balloonCenter.x - radiusX * 0.35f, balloonCenter.y - radiusY * 0.35f),
            radius = radiusY * 1.4f
        ),
        topLeft = Offset(balloonCenter.x - radiusX, balloonCenter.y - radiusY),
        size = Size(radiusX * 2f, radiusY * 2f)
    )
    if (hasStarPattern) {
        drawFivePointStar(
            center = Offset(balloonCenter.x + radiusX * 0.1f, balloonCenter.y),
            outerRadius = radiusX * 0.45f,
            innerRadius = radiusX * 0.20f,
            color = Color.White.copy(alpha = 0.85f)
        )
    }
}

private fun DrawScope.drawSparklerStick(
    base: Offset,
    heightPx: Float,
    phase: Float
) {
    val tip = Offset(base.x + 3.dp.toPx(), base.y - heightPx)
    drawLine(
        color = Color(0xFF92400E),
        start = base,
        end = tip,
        strokeWidth = 1.4.dp.toPx(),
        cap = StrokeCap.Round
    )
    val sparkAlpha = 0.6f + 0.4f * sin(phase * 3f)
    drawFourPointSparkle(
        center = tip,
        radius = 4.2.dp.toPx(),
        color = Color(0xFFFDE047).copy(alpha = sparkAlpha)
    )
}

private fun DrawScope.drawPartySnowman(
    centerX: Float,
    baseY: Float,
    heightPx: Float,
    isDark: Boolean
) {
    val bodyR = heightPx * 0.28f
    val headR = heightPx * 0.21f
    val bodyCenter = Offset(centerX, baseY - bodyR + 1.dp.toPx())
    val headCenter = Offset(centerX, bodyCenter.y - bodyR - headR * 0.72f)
    val outlineColor = if (isDark) Color(0xFF93C5FD).copy(alpha = 0.5f) else Color(0xFF64748B).copy(alpha = 0.35f)

    drawCircle(color = Color.White, radius = bodyR, center = bodyCenter)
    drawCircle(color = outlineColor, radius = bodyR, center = bodyCenter, style = Stroke(0.8.dp.toPx()))
    drawCircle(color = Color.White, radius = headR, center = headCenter)
    drawCircle(color = outlineColor, radius = headR, center = headCenter, style = Stroke(0.8.dp.toPx()))

    // 蓝白条纹围巾
    drawRoundRect(
        color = Color(0xFF2563EB),
        topLeft = Offset(centerX - headR * 0.9f, headCenter.y + headR * 0.65f),
        size = Size(headR * 1.8f, 2.4.dp.toPx()),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )
    // 尖顶条纹派对帽
    val hatPath = Path().apply {
        moveTo(headCenter.x - headR * 0.65f, headCenter.y - headR * 0.7f)
        lineTo(headCenter.x, headCenter.y - headR * 2.0f)
        lineTo(headCenter.x + headR * 0.65f, headCenter.y - headR * 0.7f)
        close()
    }
    drawPath(path = hatPath, color = Color(0xFF3B82F6))
    drawCircle(color = Color.White, radius = 1.6.dp.toPx(), center = Offset(headCenter.x, headCenter.y - headR * 2.0f))
    // 笑眼与纽扣
    drawCircle(color = Color(0xFF1E293B), radius = 0.8.dp.toPx(), center = Offset(headCenter.x - headR * 0.35f, headCenter.y - headR * 0.1f))
    drawCircle(color = Color(0xFF1E293B), radius = 0.8.dp.toPx(), center = Offset(headCenter.x + headR * 0.35f, headCenter.y - headR * 0.1f))
}

// =============================================================================
// 复活节与万圣节道具绘制函数
// =============================================================================

private fun DrawScope.drawEasterEgg(
    center: Offset,
    rx: Float,
    ry: Float,
    baseColor: Color,
    patternColor: Color,
    patternType: Int
) {
    drawOval(
        color = baseColor,
        topLeft = Offset(center.x - rx, center.y - ry),
        size = Size(rx * 2f, ry * 2f)
    )
    if (patternType == 0) {
        drawCircle(patternColor, radius = rx * 0.22f, center = Offset(center.x - rx * 0.3f, center.y - ry * 0.25f))
        drawCircle(patternColor, radius = rx * 0.22f, center = Offset(center.x + rx * 0.3f, center.y + ry * 0.2f))
        drawCircle(patternColor, radius = rx * 0.18f, center = Offset(center.x, center.y - ry * 0.02f))
    } else {
        drawLine(
            color = patternColor,
            start = Offset(center.x - rx * 0.85f, center.y),
            end = Offset(center.x + rx * 0.85f, center.y),
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawCircle(patternColor, radius = rx * 0.18f, center = Offset(center.x, center.y - ry * 0.42f))
    }
}

private fun DrawScope.drawEasterBasket(
    centerX: Float,
    baseY: Float,
    width: Float,
    height: Float
) {
    // 篮中彩蛋顶部露头
    drawEasterEgg(Offset(centerX - width * 0.2f, baseY - height * 0.55f), 4.2.dp.toPx(), 5.5.dp.toPx(), Color(0xFFFDE047), Color.White, 0)
    drawEasterEgg(Offset(centerX + width * 0.18f, baseY - height * 0.58f), 4.2.dp.toPx(), 5.5.dp.toPx(), Color(0xFFC4B5FD), Color(0xFFFEF08A), 1)

    // 提手
    drawArc(
        color = Color(0xFF92400E),
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(centerX - width * 0.40f, baseY - height * 1.1f),
        size = Size(width * 0.80f, height * 0.9f),
        style = Stroke(width = 1.8.dp.toPx())
    )
    // 篮身
    val basketPath = Path().apply {
        moveTo(centerX - width * 0.5f, baseY - height * 0.48f)
        lineTo(centerX + width * 0.5f, baseY - height * 0.48f)
        lineTo(centerX + width * 0.36f, baseY)
        lineTo(centerX - width * 0.36f, baseY)
        close()
    }
    drawPath(path = basketPath, color = Color(0xFFB45309))
    drawRoundRect(
        color = Color(0xFF2563EB),
        topLeft = Offset(centerX - 3.dp.toPx(), baseY - height * 0.42f),
        size = Size(6.dp.toPx(), 3.dp.toPx()),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )
}

private fun DrawScope.drawEasterBunny(
    baseCenter: Offset,
    heightPx: Float,
    isDark: Boolean
) {
    val bodyColor = Color.White
    val earInner = Color(0xFFF9A8D4)
    val outline = if (isDark) Color(0xFF93C5FD).copy(alpha = 0.45f) else Color(0xFF64748B).copy(alpha = 0.35f)
    val bodyR = heightPx * 0.28f
    val headR = heightPx * 0.19f
    val bodyPos = Offset(baseCenter.x, baseCenter.y - bodyR)
    val headPos = Offset(baseCenter.x + bodyR * 0.4f, bodyPos.y - bodyR * 0.82f)

    // 小圆尾巴
    drawCircle(color = bodyColor, radius = bodyR * 0.38f, center = Offset(baseCenter.x - bodyR * 0.95f, bodyPos.y + bodyR * 0.2f))
    // 身体与头
    drawOval(color = bodyColor, topLeft = Offset(bodyPos.x - bodyR, bodyPos.y - bodyR * 0.85f), size = Size(bodyR * 1.9f, bodyR * 1.7f))
    drawCircle(color = bodyColor, radius = headR, center = headPos)
    drawCircle(color = outline, radius = headR, center = headPos, style = Stroke(0.7.dp.toPx()))
    // 长耳朵
    for (angle in floatArrayOf(-12f, 14f)) {
        rotate(degrees = angle, pivot = Offset(headPos.x, headPos.y - headR * 0.7f)) {
            drawOval(
                color = bodyColor,
                topLeft = Offset(headPos.x - headR * 0.28f, headPos.y - headR * 2.4f),
                size = Size(headR * 0.56f, headR * 1.7f)
            )
            drawOval(
                color = earInner,
                topLeft = Offset(headPos.x - headR * 0.14f, headPos.y - headR * 2.1f),
                size = Size(headR * 0.28f, headR * 1.2f)
            )
        }
    }
    drawCircle(color = Color(0xFF1E293B), radius = 0.9.dp.toPx(), center = Offset(headPos.x + headR * 0.4f, headPos.y - headR * 0.15f))
}

private fun DrawScope.drawSpringFlower(
    base: Offset,
    stemHeight: Float,
    petalColor: Color,
    isTulip: Boolean
) {
    val top = Offset(base.x, base.y - stemHeight)
    drawLine(
        color = Color(0xFF16A34A),
        start = base,
        end = top,
        strokeWidth = 1.4.dp.toPx(),
        cap = StrokeCap.Round
    )
    if (isTulip) {
        val cup = Path().apply {
            moveTo(top.x - 3.dp.toPx(), top.y - 3.5.dp.toPx())
            lineTo(top.x - 1.dp.toPx(), top.y - 1.2.dp.toPx())
            lineTo(top.x, top.y - 4.dp.toPx())
            lineTo(top.x + 1.dp.toPx(), top.y - 1.2.dp.toPx())
            lineTo(top.x + 3.dp.toPx(), top.y - 3.5.dp.toPx())
            quadraticTo(top.x + 3.2.dp.toPx(), top.y + 1.5.dp.toPx(), top.x, top.y + 1.5.dp.toPx())
            quadraticTo(top.x - 3.2.dp.toPx(), top.y + 1.5.dp.toPx(), top.x - 3.dp.toPx(), top.y - 3.5.dp.toPx())
            close()
        }
        drawPath(path = cup, color = petalColor)
    } else {
        for (i in 0 until 5) {
            val a = i * 2f * PI.toFloat() / 5f
            drawCircle(
                color = petalColor,
                radius = 2.dp.toPx(),
                center = Offset(top.x + cos(a) * 2.2.dp.toPx(), top.y + sin(a) * 2.2.dp.toPx())
            )
        }
        drawCircle(color = Color(0xFFFACC15), radius = 1.5.dp.toPx(), center = top)
    }
}

private fun DrawScope.drawButterfly(
    center: Offset,
    sizePx: Float,
    wingColor: Color,
    flapScale: Float
) {
    val w = sizePx * flapScale.coerceIn(0.35f, 1f)
    drawOval(color = wingColor, topLeft = Offset(center.x - w, center.y - sizePx * 0.55f), size = Size(w, sizePx * 0.7f))
    drawOval(color = wingColor, topLeft = Offset(center.x, center.y - sizePx * 0.55f), size = Size(w, sizePx * 0.7f))
    drawLine(
        color = Color(0xFF475569),
        start = Offset(center.x, center.y - sizePx * 0.45f),
        end = Offset(center.x, center.y + sizePx * 0.45f),
        strokeWidth = 1.1.dp.toPx(),
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawSpookyFence(
    startX: Float,
    endX: Float,
    baseY: Float
) {
    val fenceColor = Color(0xFF2D1B44)
    val postCount = 3
    val span = endX - startX
    drawLine(
        color = fenceColor,
        start = Offset(startX, baseY - 6.dp.toPx()),
        end = Offset(endX, baseY - 5.dp.toPx()),
        strokeWidth = 1.8.dp.toPx()
    )
    for (i in 0 until postCount) {
        val px = startX + span * (i / (postCount - 1f))
        rotate(degrees = (i - 1) * 5f, pivot = Offset(px, baseY)) {
            val post = Path().apply {
                moveTo(px - 1.5.dp.toPx(), baseY)
                lineTo(px - 1.5.dp.toPx(), baseY - 10.dp.toPx())
                lineTo(px, baseY - 13.dp.toPx())
                lineTo(px + 1.5.dp.toPx(), baseY - 10.dp.toPx())
                lineTo(px + 1.5.dp.toPx(), baseY)
                close()
            }
            drawPath(path = post, color = fenceColor)
        }
    }
}

private fun DrawScope.drawBat(
    center: Offset,
    wingSpan: Float,
    color: Color
) {
    val half = wingSpan * 0.5f
    val path = Path().apply {
        moveTo(center.x, center.y)
        quadraticTo(center.x - half * 0.55f, center.y - half * 0.5f, center.x - half, center.y - half * 0.15f)
        quadraticTo(center.x - half * 0.5f, center.y + half * 0.25f, center.x, center.y + half * 0.18f)
        quadraticTo(center.x + half * 0.5f, center.y + half * 0.25f, center.x + half, center.y - half * 0.15f)
        quadraticTo(center.x + half * 0.55f, center.y - half * 0.5f, center.x, center.y)
        close()
    }
    drawPath(path = path, color = color)
}

private fun DrawScope.drawCuteGhost(
    center: Offset,
    sizePx: Float
) {
    val r = sizePx * 0.45f
    val ghostPath = Path().apply {
        moveTo(center.x - r, center.y + r * 0.8f)
        lineTo(center.x - r, center.y)
        arcTo(
            rect = Rect(center.x - r, center.y - r, center.x + r, center.y + r),
            startAngleDegrees = 180f,
            sweepAngleDegrees = 180f,
            forceMoveTo = false
        )
        lineTo(center.x + r, center.y + r * 0.8f)
        quadraticTo(center.x + r * 0.5f, center.y + r * 1.15f, center.x, center.y + r * 0.8f)
        quadraticTo(center.x - r * 0.5f, center.y + r * 1.15f, center.x - r, center.y + r * 0.8f)
        close()
    }
    drawPath(path = ghostPath, color = Color.White.copy(alpha = 0.94f))
    // 迷你紫尖巫师帽
    val hat = Path().apply {
        moveTo(center.x - r * 0.9f, center.y - r * 0.7f)
        lineTo(center.x, center.y - r * 1.75f)
        lineTo(center.x + r * 0.8f, center.y - r * 0.7f)
        close()
    }
    drawPath(path = hat, color = Color(0xFF4C1D95))
    drawLine(
        color = Color(0xFF7C3AED),
        start = Offset(center.x - r * 1.1f, center.y - r * 0.7f),
        end = Offset(center.x + r * 1.0f, center.y - r * 0.7f),
        strokeWidth = 1.6.dp.toPx(),
        cap = StrokeCap.Round
    )
    // 笑眼
    drawCircle(color = Color(0xFF1E1B2E), radius = 1.dp.toPx(), center = Offset(center.x - r * 0.35f, center.y - r * 0.1f))
    drawCircle(color = Color(0xFF1E1B2E), radius = 1.dp.toPx(), center = Offset(center.x + r * 0.35f, center.y - r * 0.1f))
}

private fun DrawScope.drawJackOLantern(
    center: Offset,
    width: Float,
    height: Float,
    glowPhase: Float
) {
    val glowAlpha = 0.25f + 0.12f * sin(glowPhase * 2f)
    drawCircle(
        color = Color(0xFFF97316).copy(alpha = glowAlpha),
        radius = width * 0.75f,
        center = center
    )
    // 瓜蒂
    drawRoundRect(
        color = Color(0xFF15803D),
        topLeft = Offset(center.x - 1.4.dp.toPx(), center.y - height * 0.65f),
        size = Size(2.8.dp.toPx(), height * 0.25f),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )
    // 南瓜本体
    drawOval(
        brush = Brush.verticalGradient(
            0f to Color(0xFFFB923C),
            1f to Color(0xFFEA580C),
            startY = center.y - height * 0.5f,
            endY = center.y + height * 0.5f
        ),
        topLeft = Offset(center.x - width * 0.5f, center.y - height * 0.5f),
        size = Size(width, height)
    )
    // 发光三角眼与咧嘴笑
    val glowColor = Color(0xFFFEF08A)
    for (sign in floatArrayOf(-1f, 1f)) {
        val eye = Path().apply {
            val ex = center.x + sign * width * 0.19f
            val ey = center.y - height * 0.12f
            moveTo(ex, ey - height * 0.11f)
            lineTo(ex - width * 0.08f, ey + height * 0.08f)
            lineTo(ex + width * 0.08f, ey + height * 0.08f)
            close()
        }
        drawPath(path = eye, color = glowColor)
    }
    drawArc(
        color = glowColor,
        startAngle = 15f,
        sweepAngle = 150f,
        useCenter = false,
        topLeft = Offset(center.x - width * 0.26f, center.y - height * 0.02f),
        size = Size(width * 0.52f, height * 0.34f),
        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawHalloweenBlackCat(
    baseCenter: Offset,
    heightPx: Float
) {
    val catColor = Color(0xFF1E1B2E)
    val bodyW = heightPx * 0.45f
    val headR = heightPx * 0.23f
    drawOval(
        color = catColor,
        topLeft = Offset(baseCenter.x - bodyW * 0.5f, baseCenter.y - heightPx * 0.65f),
        size = Size(bodyW, heightPx * 0.68f)
    )
    val headCenter = Offset(baseCenter.x, baseCenter.y - heightPx * 0.72f)
    drawCircle(color = catColor, radius = headR, center = headCenter)
    // 尖耳
    for (sign in floatArrayOf(-1f, 1f)) {
        val ear = Path().apply {
            moveTo(headCenter.x + sign * headR * 0.2f, headCenter.y - headR * 0.75f)
            lineTo(headCenter.x + sign * headR * 0.75f, headCenter.y - headR * 1.45f)
            lineTo(headCenter.x + sign * headR * 0.9f, headCenter.y - headR * 0.45f)
            close()
        }
        drawPath(path = ear, color = catColor)
    }
    // 金色圆眼
    drawCircle(color = Color(0xFFFACC15), radius = 1.1.dp.toPx(), center = Offset(headCenter.x - headR * 0.36f, headCenter.y))
    drawCircle(color = Color(0xFFFACC15), radius = 1.1.dp.toPx(), center = Offset(headCenter.x + headR * 0.36f, headCenter.y))
    // 弯尾巴
    drawArc(
        color = catColor,
        startAngle = 90f,
        sweepAngle = 190f,
        useCenter = false,
        topLeft = Offset(baseCenter.x - bodyW * 1.2f, baseCenter.y - heightPx * 0.55f),
        size = Size(bodyW * 0.9f, heightPx * 0.50f),
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawWrappedCandy(
    center: Offset,
    color: Color
) {
    rotate(degrees = -18f, pivot = center) {
        drawOval(
            color = color,
            topLeft = Offset(center.x - 3.dp.toPx(), center.y - 2.dp.toPx()),
            size = Size(6.dp.toPx(), 4.dp.toPx())
        )
        drawLine(
            color = color,
            start = Offset(center.x - 4.8.dp.toPx(), center.y),
            end = Offset(center.x + 4.8.dp.toPx(), center.y),
            strokeWidth = 1.4.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}
