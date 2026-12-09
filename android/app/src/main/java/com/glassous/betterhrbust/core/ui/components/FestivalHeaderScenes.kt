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
import androidx.compose.ui.unit.TextUnit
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
                    FestivalId.CHUXI -> drawChuxiGroundedScene(w, groundY, isDark, twinklePhase)
                    FestivalId.SPRING_FESTIVAL -> drawSpringFestivalGroundedScene(w, groundY, isDark, twinklePhase)
                    FestivalId.SETSUBUN -> drawSetsubunGroundedScene(w, groundY, isDark, twinklePhase)
                    FestivalId.LANTERN_FESTIVAL -> drawLanternFestivalGroundedScene(w, groundY, isDark, twinklePhase)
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

            // 紧凑节日祝福语（中式传统节日与节分/天灯节使用中文，西式节日保留优雅英文）
            val greetingSpec = when (festivalId) {
                FestivalId.CHRISTMAS -> HeaderGreetingSpec(
                    "Merry Christmas",
                    FontFamily.Cursive,
                    if (isDark) Color(0xFFFDE68A) else Color(0xFFC2303F),
                    15.5.sp,
                    FontStyle.Italic
                )
                FestivalId.CHRISTMAS_EVE -> HeaderGreetingSpec(
                    "Silent Night",
                    FontFamily.Cursive,
                    if (isDark) Color(0xFFFDE68A) else Color(0xFF2B4C8C),
                    16.sp,
                    FontStyle.Italic
                )
                FestivalId.NEW_YEAR -> HeaderGreetingSpec(
                    "Happy New Year",
                    FontFamily.Serif,
                    if (isDark) Color(0xFFFDE047) else Color(0xFF1D4ED8),
                    14.sp,
                    FontStyle.Italic
                )
                FestivalId.CHUXI -> HeaderGreetingSpec(
                    "除夕快乐",
                    FontFamily.Serif,
                    if (isDark) Color(0xFFFDE68A) else Color(0xFFB91C1C),
                    16.sp,
                    FontStyle.Normal
                )
                FestivalId.SPRING_FESTIVAL -> HeaderGreetingSpec(
                    "春节快乐",
                    FontFamily.Serif,
                    if (isDark) Color(0xFFFDE047) else Color(0xFFB91C1C),
                    16.sp,
                    FontStyle.Normal
                )
                FestivalId.SETSUBUN -> HeaderGreetingSpec(
                    "节分快乐",
                    FontFamily.Serif,
                    if (isDark) Color(0xFFFDBA74) else Color(0xFFB91C1C),
                    16.sp,
                    FontStyle.Normal
                )
                FestivalId.LANTERN_FESTIVAL -> HeaderGreetingSpec(
                    "元宵节快乐",
                    FontFamily.Serif,
                    if (isDark) Color(0xFFFDBA74) else Color(0xFFC2410C),
                    15.5.sp,
                    FontStyle.Normal
                )
                else -> HeaderGreetingSpec(
                    "",
                    FontFamily.Serif,
                    Color.Unspecified,
                    15.sp,
                    FontStyle.Normal
                )
            }
            if (greetingSpec.text.isNotEmpty()) {
                val endClearance = when (festivalId) {
                    FestivalId.NEW_YEAR,
                    FestivalId.CHUXI,
                    FestivalId.SPRING_FESTIVAL,
                    FestivalId.SETSUBUN,
                    FestivalId.LANTERN_FESTIVAL -> 56.dp
                    else -> 94.dp
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 100.dp, top = 19.dp, end = endClearance)
                ) {
                    Text(
                        text = greetingSpec.text,
                        fontFamily = greetingSpec.fontFamily,
                        fontStyle = greetingSpec.fontStyle,
                        fontWeight = if (greetingSpec.fontFamily == FontFamily.Serif) FontWeight.Bold else FontWeight.SemiBold,
                        fontSize = greetingSpec.fontSize,
                        letterSpacing = 0.2.sp,
                        color = greetingSpec.color,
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
                    FestivalId.DRAGON_BOAT -> drawDragonBoatScene(w, h, isDark, phase)
                    FestivalId.MID_AUTUMN -> drawMidAutumnScene(w, h, isDark, phase)
                    FestivalId.YI_PENG -> drawYiPengScene(w, h, isDark, phase)
                    FestivalId.THANKSGIVING -> drawThanksgivingScene(w, h, isDark, phase)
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

                val seasonalSpec = when (festivalId) {
                    FestivalId.EASTER -> HeaderGreetingSpec(
                        "Happy Easter",
                        FontFamily.Serif,
                        if (isDark) Color(0xFFFDE68A) else Color(0xFF0284C7),
                        15.sp,
                        FontStyle.Italic
                    )
                    FestivalId.HALLOWEEN -> HeaderGreetingSpec(
                        "Happy Halloween",
                        FontFamily.Serif,
                        if (isDark) Color(0xFFFB923C) else Color(0xFFC2410C),
                        13.5.sp,
                        FontStyle.Italic
                    )
                    FestivalId.DRAGON_BOAT -> HeaderGreetingSpec(
                        "端午安康",
                        FontFamily.Serif,
                        if (isDark) Color(0xFF5EEAD4) else Color(0xFF0F766E),
                        16.sp,
                        FontStyle.Normal
                    )
                    FestivalId.MID_AUTUMN -> HeaderGreetingSpec(
                        "中秋快乐",
                        FontFamily.Serif,
                        if (isDark) Color(0xFFFDE68A) else Color(0xFF3730A3),
                        16.sp,
                        FontStyle.Normal
                    )
                    FestivalId.YI_PENG -> HeaderGreetingSpec(
                        "天灯节快乐",
                        FontFamily.Serif,
                        if (isDark) Color(0xFFFDBA74) else Color(0xFF3730A3),
                        15.5.sp,
                        FontStyle.Normal
                    )
                    FestivalId.THANKSGIVING -> HeaderGreetingSpec(
                        "Happy Thanksgiving",
                        FontFamily.Serif,
                        if (isDark) Color(0xFFFDBA74) else Color(0xFFB45309),
                        12.5.sp,
                        FontStyle.Italic
                    )
                    else -> HeaderGreetingSpec("", FontFamily.Serif, Color.Unspecified, 15.sp, FontStyle.Normal)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 6.dp, end = 24.dp, bottom = 44.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = seasonalSpec.text,
                        fontFamily = seasonalSpec.fontFamily,
                        fontStyle = seasonalSpec.fontStyle,
                        fontWeight = FontWeight.Bold,
                        fontSize = seasonalSpec.fontSize,
                        letterSpacing = 0.2.sp,
                        color = seasonalSpec.color,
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

private data class HeaderGreetingSpec(
    val text: String,
    val fontFamily: FontFamily,
    val color: Color,
    val fontSize: TextUnit,
    val fontStyle: FontStyle
)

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

// =============================================================================
// 6. 除夕（农历腊月最后一天 — 冬季贴地，团圆暖窗亭台、红灯笼、梅花枝与烟花）
// =============================================================================

private fun DrawScope.drawChuxiGroundedScene(
    w: Float,
    groundY: Float,
    isDark: Boolean,
    twinklePhase: Float
) {
    val mainRightX = (w - 86.dp.toPx()).coerceAtLeast(212.dp.toPx())
    val sideTreeX = mainRightX - 30.dp.toPx()

    // 背景剪纸窗花团花纹样（低饱和淡彩，烘托除夕传统剪纸氛围且不抢前景文字）
    drawPaperCutMedallion(
        center = Offset(128.dp.toPx(), 42.dp.toPx()),
        radius = 24.dp.toPx(),
        primaryColor = Color(0xFFDC2626),
        accentColor = Color(0xFFF59E0B),
        alpha = if (isDark) 0.16f else 0.13f
    )
    drawPaperCutMedallion(
        center = Offset(mainRightX - 24.dp.toPx(), 26.dp.toPx()),
        radius = 16.dp.toPx(),
        primaryColor = Color(0xFFEF4444),
        accentColor = Color(0xFFFDE047),
        alpha = if (isDark) 0.15f else 0.11f
    )

    // 顶部夜空烟花（避开祝福文字与同步按钮）
    val fw1 = 0.55f + 0.45f * ((sin(twinklePhase) + 1f) * 0.5f)
    val fw2 = 0.55f + 0.45f * ((sin(twinklePhase + 1.9f) + 1f) * 0.5f)
    drawFireworkBurst(
        center = Offset(w - 30.dp.toPx(), 16.dp.toPx()),
        radius = 10.5.dp.toPx(),
        primaryColor = Color(0xFFFDE047),
        accentColor = Color(0xFFFB7185),
        alpha = fw1
    )
    drawFireworkBurst(
        center = Offset(w - 66.dp.toPx(), 12.dp.toPx()),
        radius = 7.dp.toPx(),
        primaryColor = Color(0xFFF97316),
        accentColor = Color(0xFFFDE68A),
        alpha = fw2
    )

    // 中间地面：暖光除夕团圆阁亭 + 悬垂红灯笼
    val gapStart = 104.dp.toPx()
    val gapEnd = sideTreeX - 17.dp.toPx()
    val gapW = gapEnd - gapStart
    if (gapW >= 46.dp.toPx()) {
        val pavW = (gapW * 0.80f).coerceIn(48.dp.toPx(), 78.dp.toPx())
        val pavH = (pavW * 0.74f).coerceIn(42.dp.toPx(), 55.dp.toPx())
        val pavCenterX = gapStart + gapW * 0.48f

        drawSnowContactShadow(
            center = Offset(pavCenterX, groundY + 0.5.dp.toPx()),
            width = pavW * 1.05f,
            height = 5.dp.toPx(),
            isDark = isDark
        )
        drawReunionPavilion(
            centerX = pavCenterX,
            baseY = groundY,
            width = pavW,
            height = pavH,
            isDark = isDark,
            twinklePhase = twinklePhase
        )
    }

    // 右侧：雪松与挂红灯笼的寒梅花树 + 雪地福袋与礼盒
    drawSnowContactShadow(
        center = Offset(sideTreeX, groundY + 0.5.dp.toPx()),
        width = 22.dp.toPx(),
        height = 4.dp.toPx(),
        isDark = isDark
    )
    drawRealisticPineTree(
        centerX = sideTreeX,
        baseY = groundY,
        treeHeight = 46.dp.toPx(),
        treeWidth = 26.dp.toPx(),
        isDark = isDark,
        isMain = false,
        twinklePhase = twinklePhase,
        style = PineStyle.BLUE_SPRUCE
    )

    drawSnowContactShadow(
        center = Offset(mainRightX, groundY + 0.5.dp.toPx()),
        width = 36.dp.toPx(),
        height = 5.dp.toPx(),
        isDark = isDark
    )
    drawSnowyPlumTree(
        centerX = mainRightX,
        baseY = groundY,
        treeHeight = 76.dp.toPx(),
        treeWidth = 46.dp.toPx(),
        isDark = isDark,
        blossomColor = Color(0xFFEF4444),
        phase = twinklePhase
    )

    val lanternPulse = 0.80f + 0.20f * ((sin(twinklePhase) + 1f) * 0.5f)
    drawRedLantern(
        center = Offset(mainRightX + 18.dp.toPx(), groundY - 50.dp.toPx()),
        rx = 4.2.dp.toPx(),
        ry = 4.8.dp.toPx(),
        isDark = isDark,
        pulse = lanternPulse
    )
    drawRedLantern(
        center = Offset(mainRightX - 18.dp.toPx(), groundY - 43.dp.toPx()),
        rx = 3.2.dp.toPx(),
        ry = 3.8.dp.toPx(),
        isDark = isDark,
        pulse = lanternPulse
    )
    // 梅枝悬挂传统中国结
    drawChineseKnot(
        topAnchor = Offset(mainRightX + 4.dp.toPx(), groundY - 58.dp.toPx()),
        sizePx = 14.dp.toPx(),
        isDark = isDark,
        swayDeg = sin(twinklePhase) * 3.5f
    )

    // 树下福袋与年货红礼盒（位于同步按钮下方安全区域）
    drawLuckyPouch(
        centerX = mainRightX - 16.dp.toPx(),
        baseY = groundY,
        sizePx = 13.dp.toPx()
    )
    drawGiftBox(
        bottomLeft = Offset(mainRightX + 7.dp.toPx(), groundY),
        boxWidth = 14.dp.toPx(),
        boxHeight = 11.dp.toPx(),
        boxColor = Color(0xFFDC2626),
        ribbonColor = Color(0xFFFDE047)
    )
}

// =============================================================================
// 7. 春节（农历正月初一 — 冬季贴地，红门楼春联、鞭炮、金元宝与红包）
// =============================================================================

private fun DrawScope.drawSpringFestivalGroundedScene(
    w: Float,
    groundY: Float,
    isDark: Boolean,
    twinklePhase: Float
) {
    val mainRightX = (w - 86.dp.toPx()).coerceAtLeast(212.dp.toPx())
    val sideTreeX = mainRightX - 30.dp.toPx()

    // 背景剪纸窗花团花纹样（低饱和淡彩，丰富新春年味背景）
    drawPaperCutMedallion(
        center = Offset(132.dp.toPx(), 44.dp.toPx()),
        radius = 25.dp.toPx(),
        primaryColor = Color(0xFFDC2626),
        accentColor = Color(0xFFF59E0B),
        alpha = if (isDark) 0.16f else 0.13f
    )
    drawPaperCutMedallion(
        center = Offset(mainRightX - 22.dp.toPx(), 28.dp.toPx()),
        radius = 16.dp.toPx(),
        primaryColor = Color(0xFFEF4444),
        accentColor = Color(0xFFFDE047),
        alpha = if (isDark) 0.15f else 0.11f
    )

    // 顶部红金花灯串与贺岁烟花
    drawFestiveGarlandLights(
        startX = 24.dp.toPx(),
        endX = (w - 60.dp.toPx()).coerceAtLeast(120.dp.toPx()),
        topY = 4.5.dp.toPx(),
        sag = 5.0.dp.toPx(),
        phase = twinklePhase,
        isDark = isDark,
        bulbPalette = arrayOf(
            Color(0xFFEF4444),
            Color(0xFFFDE047),
            Color(0xFFEF4444),
            Color(0xFFF59E0B),
            Color(0xFFEF4444),
            Color(0xFFFDE047)
        )
    )
    val fwAlpha = 0.55f + 0.45f * ((sin(twinklePhase) + 1f) * 0.5f)
    drawFireworkBurst(
        center = Offset(w - 28.dp.toPx(), 18.dp.toPx()),
        radius = 10.dp.toPx(),
        primaryColor = Color(0xFFEF4444),
        accentColor = Color(0xFFFDE047),
        alpha = fwAlpha
    )

    // 中间地面：雪顶新春牌坊门楼（贴红春联 + 悬大红灯笼）
    val gapStart = 104.dp.toPx()
    val gapEnd = sideTreeX - 17.dp.toPx()
    val gapW = gapEnd - gapStart
    if (gapW >= 46.dp.toPx()) {
        val archW = (gapW * 0.82f).coerceIn(48.dp.toPx(), 78.dp.toPx())
        val archH = (archW * 0.72f).coerceIn(42.dp.toPx(), 54.dp.toPx())
        val archCenterX = gapStart + gapW * 0.48f

        drawSnowContactShadow(
            center = Offset(archCenterX, groundY + 0.5.dp.toPx()),
            width = archW * 1.04f,
            height = 5.dp.toPx(),
            isDark = isDark
        )
        drawFestiveArchway(
            centerX = archCenterX,
            baseY = groundY,
            width = archW,
            height = archH,
            isDark = isDark,
            twinklePhase = twinklePhase
        )
    }

    // 右侧：雪松 + 红梅树（挂鞭炮串与大灯笼）+ 金元宝/红包/福袋
    drawSnowContactShadow(
        center = Offset(sideTreeX, groundY + 0.5.dp.toPx()),
        width = 22.dp.toPx(),
        height = 4.dp.toPx(),
        isDark = isDark
    )
    drawRealisticPineTree(
        centerX = sideTreeX,
        baseY = groundY,
        treeHeight = 45.dp.toPx(),
        treeWidth = 26.dp.toPx(),
        isDark = isDark,
        isMain = false,
        twinklePhase = twinklePhase,
        style = PineStyle.CLASSIC_GREEN,
        showGarlandAndOrnaments = false,
        showTopStar = false
    )

    drawSnowContactShadow(
        center = Offset(mainRightX, groundY + 0.5.dp.toPx()),
        width = 36.dp.toPx(),
        height = 5.dp.toPx(),
        isDark = isDark
    )
    drawSnowyPlumTree(
        centerX = mainRightX,
        baseY = groundY,
        treeHeight = 78.dp.toPx(),
        treeWidth = 48.dp.toPx(),
        isDark = isDark,
        blossomColor = Color(0xFFF43F5E),
        phase = twinklePhase
    )

    drawFirecrackerString(
        topAnchor = Offset(mainRightX - 18.dp.toPx(), groundY - 52.dp.toPx()),
        lengthPx = 28.dp.toPx(),
        phase = twinklePhase
    )
    drawRedLantern(
        center = Offset(mainRightX + 18.dp.toPx(), groundY - 50.dp.toPx()),
        rx = 4.2.dp.toPx(),
        ry = 4.8.dp.toPx(),
        isDark = isDark,
        pulse = 0.85f + 0.15f * sin(twinklePhase)
    )
    // 梅枝悬挂新春中国结（呼应春节.png 右侧中国结）
    drawChineseKnot(
        topAnchor = Offset(mainRightX + 6.dp.toPx(), groundY - 56.dp.toPx()),
        sizePx = 15.dp.toPx(),
        isDark = isDark,
        swayDeg = sin(twinklePhase) * 3.5f
    )

    drawGoldIngot(
        center = Offset(mainRightX - 14.dp.toPx(), groundY - 4.5.dp.toPx()),
        width = 16.dp.toPx(),
        height = 9.dp.toPx()
    )
    drawRedEnvelopeProp(
        bottomCenter = Offset(mainRightX + 10.dp.toPx(), groundY),
        width = 10.dp.toPx(),
        height = 13.dp.toPx()
    )
    drawLuckyPouch(
        centerX = mainRightX + 24.dp.toPx(),
        baseY = groundY,
        sizePx = 12.dp.toPx()
    )
}

// =============================================================================
// 8. 元宵节（农历正月十五 — 冬季贴地，明月孔明灯、赏灯亭架、宫灯与粉梅）
// =============================================================================

private fun DrawScope.drawLanternFestivalGroundedScene(
    w: Float,
    groundY: Float,
    isDark: Boolean,
    twinklePhase: Float
) {
    val mainRightX = (w - 86.dp.toPx()).coerceAtLeast(212.dp.toPx())
    val sideTreeX = mainRightX - 30.dp.toPx()

    // 夜空满月 + 缓缓升空飘摇的孔明灯（位于顶空安全区域）
    drawFullMoon(
        center = Offset(w - 28.dp.toPx(), 17.dp.toPx()),
        radius = 8.5.dp.toPx(),
        moonColor = if (isDark) Color(0xFFFEF08A) else Color(0xFFFBBF24),
        glowColor = Color(0xFFFDE047).copy(alpha = if (isDark) 0.24f else 0.14f)
    )
    val drift1 = sin(twinklePhase) * 2.dp.toPx()
    val drift2 = sin(twinklePhase + 1.7f) * 1.8.dp.toPx()
    drawSkyLantern(
        center = Offset(w - 58.dp.toPx(), 15.dp.toPx() + drift1),
        width = 9.dp.toPx(),
        height = 12.dp.toPx(),
        phase = twinklePhase,
        isDark = isDark
    )
    drawSkyLantern(
        center = Offset(w - 90.dp.toPx(), 24.dp.toPx() + drift2),
        width = 7.dp.toPx(),
        height = 9.5.dp.toPx(),
        phase = twinklePhase + 1.4f,
        isDark = isDark
    )

    // 中间地面：雪顶花灯长廊架（悬挂 3 盏六角宫灯）
    val gapStart = 104.dp.toPx()
    val gapEnd = sideTreeX - 17.dp.toPx()
    val gapW = gapEnd - gapStart
    if (gapW >= 46.dp.toPx()) {
        val rackW = (gapW * 0.82f).coerceIn(48.dp.toPx(), 78.dp.toPx())
        val rackH = (rackW * 0.72f).coerceIn(42.dp.toPx(), 54.dp.toPx())
        val rackCenterX = gapStart + gapW * 0.48f

        drawSnowContactShadow(
            center = Offset(rackCenterX, groundY + 0.5.dp.toPx()),
            width = rackW * 1.04f,
            height = 5.dp.toPx(),
            isDark = isDark
        )
        drawLanternViewingRack(
            centerX = rackCenterX,
            baseY = groundY,
            width = rackW,
            height = rackH,
            isDark = isDark,
            twinklePhase = twinklePhase
        )
    }

    // 右侧：雪地蓝杉 + 粉梅花树（挂发光宫灯）+ 暖心汤圆红碗与福袋
    drawSnowContactShadow(
        center = Offset(sideTreeX, groundY + 0.5.dp.toPx()),
        width = 22.dp.toPx(),
        height = 4.dp.toPx(),
        isDark = isDark
    )
    drawRealisticPineTree(
        centerX = sideTreeX,
        baseY = groundY,
        treeHeight = 44.dp.toPx(),
        treeWidth = 26.dp.toPx(),
        isDark = isDark,
        isMain = false,
        twinklePhase = twinklePhase,
        style = PineStyle.BLUE_SPRUCE
    )

    drawSnowContactShadow(
        center = Offset(mainRightX, groundY + 0.5.dp.toPx()),
        width = 36.dp.toPx(),
        height = 5.dp.toPx(),
        isDark = isDark
    )
    drawSnowyPlumTree(
        centerX = mainRightX,
        baseY = groundY,
        treeHeight = 76.dp.toPx(),
        treeWidth = 46.dp.toPx(),
        isDark = isDark,
        blossomColor = Color(0xFFFB7185),
        phase = twinklePhase
    )

    val palacePulse = 0.82f + 0.18f * sin(twinklePhase)
    drawRedLantern(
        center = Offset(mainRightX + 18.dp.toPx(), groundY - 49.dp.toPx()),
        rx = 4.4.dp.toPx(),
        ry = 5.0.dp.toPx(),
        isDark = isDark,
        pulse = palacePulse,
        isPalace = true
    )

    drawTangyuanBowl(
        centerX = mainRightX - 13.dp.toPx(),
        baseY = groundY,
        width = 18.dp.toPx(),
        height = 10.dp.toPx()
    )
    drawLuckyPouch(
        centerX = mainRightX + 12.dp.toPx(),
        baseY = groundY,
        sizePx = 12.dp.toPx()
    )
}

// =============================================================================
// 9. 端午节（农历五月初五 — 无雪独立顶栏，碧波江浪、龙舟竞渡、翠绿粽子与白荷）
// =============================================================================

private fun DrawScope.drawDragonBoatScene(
    w: Float,
    h: Float,
    isDark: Boolean,
    phase: Float
) {
    val waterBaseY = h - 3.dp.toPx()
    val sceneStartX = 82.dp.toPx()
    val rightEdge = w - 6.dp.toPx()
    val sceneW = (rightEdge - sceneStartX).coerceAtLeast(100.dp.toPx())

    // 1. 底部双层碧波江浪（平滑波峰微动）
    drawRiverWaves(w = w, h = h, baseY = waterBaseY, isDark = isDark, phase = phase)

    // 2. 右上初夏暖阳与微光
    val sunCenter = Offset(rightEdge - 16.dp.toPx(), 15.dp.toPx())
    drawCircle(
        color = Color(0xFFFDE047).copy(alpha = if (isDark) 0.18f else 0.24f),
        radius = 12.dp.toPx(),
        center = sunCenter
    )
    drawCircle(
        color = Color(0xFFFACC15).copy(alpha = if (isDark) 0.70f else 0.85f),
        radius = 5.5.dp.toPx(),
        center = sunCenter
    )

    // 3. 乘风破浪的端午小龙舟（中右江面，位于英文祝福下方）
    val boatBob = sin(phase * 1.6f) * 1.5.dp.toPx()
    val boatWidth = (sceneW * 0.42f).coerceIn(58.dp.toPx(), 86.dp.toPx())
    val boatCenterX = rightEdge - boatWidth * 0.56f
    drawDragonBoat(
        centerX = boatCenterX,
        waterY = waterBaseY - 12.dp.toPx() + boatBob,
        width = boatWidth,
        phase = phase,
        isDark = isDark
    )

    // 4. 左侧水畔荷叶白莲与翠绿粽子
    if (sceneW >= 110.dp.toPx()) {
        drawLotusFlower(
            center = Offset(sceneStartX + 18.dp.toPx(), waterBaseY - 11.dp.toPx()),
            sizePx = 11.dp.toPx()
        )
        drawZongzi(
            center = Offset(sceneStartX + 42.dp.toPx(), waterBaseY - 8.dp.toPx()),
            sizePx = 14.dp.toPx()
        )
    }
    drawZongzi(
        center = Offset(rightEdge - 12.dp.toPx(), waterBaseY - 6.dp.toPx()),
        sizePx = 11.5.dp.toPx()
    )
}

// =============================================================================
// 10. 中秋节（农历八月十五 — 无雪独立顶栏，金秋满月、玉兔、祥云楼阁、孔明灯与桂花）
// =============================================================================

private fun DrawScope.drawMidAutumnScene(
    w: Float,
    h: Float,
    isDark: Boolean,
    phase: Float
) {
    val groundY = h - 3.dp.toPx()
    val sceneStartX = 82.dp.toPx()
    val rightEdge = w - 6.dp.toPx()
    val sceneW = (rightEdge - sceneStartX).coerceAtLeast(100.dp.toPx())

    // 1. 底部月夜深靛青坡与祥云带
    drawAuspiciousClouds(w = w, h = h, groundY = groundY, isDark = isDark)

    // 2. 右上辉光满月 + 飘升孔明灯 + 闪烁星点
    drawFullMoon(
        center = Offset(rightEdge - 18.dp.toPx(), 18.dp.toPx()),
        radius = 9.5.dp.toPx(),
        moonColor = if (isDark) Color(0xFFFEF08A) else Color(0xFFFBBF24),
        glowColor = Color(0xFFFDE047).copy(alpha = if (isDark) 0.26f else 0.16f)
    )
    drawSkyLantern(
        center = Offset(rightEdge - 46.dp.toPx(), 17.dp.toPx() + sin(phase * 1.4f) * 1.8.dp.toPx()),
        width = 7.5.dp.toPx(),
        height = 10.dp.toPx(),
        phase = phase,
        isDark = isDark
    )
    val starAlpha = 0.50f + 0.50f * ((sin(phase * 2f) + 1f) * 0.5f)
    drawFourPointSparkle(
        center = Offset(rightEdge - 66.dp.toPx(), 14.dp.toPx()),
        radius = 2.8.dp.toPx(),
        color = Color(0xFFFEF08A).copy(alpha = starAlpha)
    )

    // 3. 右下月下古韵飞檐阁楼剪影
    drawMoonlightPavilion(
        centerX = rightEdge - 26.dp.toPx(),
        baseY = groundY - 2.dp.toPx(),
        width = 36.dp.toPx(),
        height = 30.dp.toPx(),
        isDark = isDark
    )

    // 4. 左侧草坡赏月小玉兔与金桂花枝
    if (sceneW >= 110.dp.toPx()) {
        drawJadeRabbit(
            baseCenter = Offset(sceneStartX + 26.dp.toPx(), groundY - 3.dp.toPx()),
            heightPx = 19.dp.toPx(),
            isDark = isDark
        )
        drawOsmanthusBranch(
            base = Offset(sceneStartX + 54.dp.toPx(), groundY - 2.dp.toPx()),
            heightPx = 15.dp.toPx()
        )
    }
}

// =============================================================================
// 11. 感恩节（11月第4个周四 — 无雪独立顶栏，金秋丰收草坡、南瓜、麦穗、向日葵与枫叶）
// =============================================================================

private fun DrawScope.drawThanksgivingScene(
    w: Float,
    h: Float,
    isDark: Boolean,
    phase: Float
) {
    val groundY = h - 3.dp.toPx()
    val sceneStartX = 82.dp.toPx()
    val rightEdge = w - 6.dp.toPx()
    val sceneW = (rightEdge - sceneStartX).coerceAtLeast(100.dp.toPx())

    // 1. 金秋丰收暖琥珀小山坡
    val hillPath = Path().apply {
        moveTo(14.dp.toPx(), h)
        quadraticTo(w * 0.45f, groundY - 12.dp.toPx(), w - 2.dp.toPx(), groundY - 3.dp.toPx())
        lineTo(w - 2.dp.toPx(), h)
        close()
    }
    drawPath(
        path = hillPath,
        brush = Brush.verticalGradient(
            0f to if (isDark) Color(0xFF92400E).copy(alpha = 0.78f) else Color(0xFFFDBA74).copy(alpha = 0.85f),
            1f to if (isDark) Color(0xFF451A03).copy(alpha = 0.88f) else Color(0xFFFB923C).copy(alpha = 0.70f),
            startY = groundY - 11.dp.toPx(),
            endY = h
        )
    )

    // 2. 右上飘落秋日枫叶（红枫、橙枫、金叶随风微摆）
    drawMapleLeaf(
        center = Offset(rightEdge - 18.dp.toPx(), 16.dp.toPx() + sin(phase * 1.5f) * 2.dp.toPx()),
        sizePx = 7.dp.toPx(),
        color = Color(0xFFEF4444),
        angleDeg = -18f + sin(phase) * 10f
    )
    drawMapleLeaf(
        center = Offset(rightEdge - 46.dp.toPx(), 23.dp.toPx() + sin(phase * 1.5f + 1.8f) * 1.8.dp.toPx()),
        sizePx = 5.5.dp.toPx(),
        color = Color(0xFFF59E0B),
        angleDeg = 22f - sin(phase) * 12f
    )

    // 3. 右侧金黄麦穗 + 丰收大小南瓜
    drawWheatStalks(
        base = Offset(rightEdge - 44.dp.toPx(), groundY - 3.dp.toPx()),
        heightPx = 26.dp.toPx(),
        swayPx = sin(phase * 1.4f) * 1.6.dp.toPx()
    )
    drawHarvestPumpkin(
        center = Offset(rightEdge - 20.dp.toPx(), groundY - 9.dp.toPx()),
        width = 21.dp.toPx(),
        height = 16.dp.toPx(),
        bodyColor = Color(0xFFF97316),
        ribColor = Color(0xFFC2410C)
    )
    drawHarvestPumpkin(
        center = Offset(rightEdge - 36.dp.toPx(), groundY - 6.dp.toPx()),
        width = 13.5.dp.toPx(),
        height = 11.dp.toPx(),
        bodyColor = Color(0xFFFEF3C7),
        ribColor = Color(0xFFD97706)
    )

    // 4. 左侧丰收向日葵与小枫叶点缀
    if (sceneW >= 110.dp.toPx()) {
        drawSunflower(
            base = Offset(sceneStartX + 26.dp.toPx(), groundY - 3.dp.toPx()),
            stemHeight = 17.dp.toPx()
        )
        drawMapleLeaf(
            center = Offset(sceneStartX + 54.dp.toPx(), groundY - 5.dp.toPx()),
            sizePx = 5.dp.toPx(),
            color = Color(0xFFEA580C),
            angleDeg = -28f
        )
    }
}

// =============================================================================
// 新增节日专属建筑与道具绘制函数
// =============================================================================

private fun DrawScope.drawReunionPavilion(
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
    val eaveY = baseY - height * 0.60f
    val peakY = baseY - height
    val stepH = 3.5.dp.toPx()

    // 底座台阶
    drawRoundRect(
        color = if (isDark) Color(0xFF475569) else Color(0xFF94A3B8),
        topLeft = Offset(leftX - 3.dp.toPx(), baseY - stepH),
        size = Size(bodyW + 6.dp.toPx(), stepH),
        cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
    )

    // 暖灯窗棂墙面
    drawRect(
        color = if (isDark) Color(0xFF7F1D1D) else Color(0xFF991B1B),
        topLeft = Offset(leftX + 1.dp.toPx(), eaveY),
        size = Size(bodyW - 2.dp.toPx(), baseY - stepH - eaveY)
    )
    val winW = bodyW * 0.54f
    val winH = (baseY - stepH - eaveY) * 0.62f
    val winTop = eaveY + (baseY - stepH - eaveY - winH) * 0.55f
    drawRoundRect(
        brush = Brush.radialGradient(
            0f to Color(0xFFFFFBEB),
            0.65f to Color(0xFFFDE047),
            1f to Color(0xFFF59E0B),
            center = Offset(centerX, winTop + winH * 0.5f),
            radius = winW
        ),
        topLeft = Offset(centerX - winW * 0.5f, winTop),
        size = Size(winW, winH),
        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
    )
    // 窗格十字木棂
    drawLine(
        color = Color(0xFF78350F),
        start = Offset(centerX, winTop),
        end = Offset(centerX, winTop + winH),
        strokeWidth = 1.dp.toPx()
    )
    drawLine(
        color = Color(0xFF78350F),
        start = Offset(centerX - winW * 0.5f, winTop + winH * 0.5f),
        end = Offset(centerX + winW * 0.5f, winTop + winH * 0.5f),
        strokeWidth = 1.dp.toPx()
    )

    // 飞檐屋顶与积雪
    val roofLeft = centerX - width * 0.54f
    val roofRight = centerX + width * 0.54f
    val roof = Path().apply {
        moveTo(roofLeft, eaveY + 1.dp.toPx())
        quadraticTo((roofLeft + centerX) * 0.5f, eaveY - 2.dp.toPx(), centerX, peakY)
        quadraticTo((centerX + roofRight) * 0.5f, eaveY - 2.dp.toPx(), roofRight, eaveY + 1.dp.toPx())
        lineTo(roofRight - 2.dp.toPx(), eaveY + 3.5.dp.toPx())
        lineTo(roofLeft + 2.dp.toPx(), eaveY + 3.5.dp.toPx())
        close()
    }
    drawPath(path = roof, color = if (isDark) Color(0xFF991B1B) else Color(0xFFB91C1C))
    val snowRoof = Path().apply {
        moveTo(roofLeft - 0.5.dp.toPx(), eaveY + 1.dp.toPx())
        quadraticTo((roofLeft + centerX) * 0.5f, eaveY - 4.dp.toPx(), centerX, peakY - 2.dp.toPx())
        quadraticTo((centerX + roofRight) * 0.5f, eaveY - 4.dp.toPx(), roofRight + 0.5.dp.toPx(), eaveY + 1.dp.toPx())
        quadraticTo((centerX + roofRight) * 0.5f, eaveY - 0.8.dp.toPx(), centerX, peakY + 1.5.dp.toPx())
        quadraticTo((roofLeft + centerX) * 0.5f, eaveY - 0.8.dp.toPx(), roofLeft - 0.5.dp.toPx(), eaveY + 1.dp.toPx())
        close()
    }
    drawPath(path = snowRoof, color = Color.White.copy(alpha = 0.94f))

    // 檐角双红灯笼 + 檐下中国结与门楣福字斗方
    val pulse = 0.82f + 0.18f * sin(twinklePhase)
    drawRedLantern(Offset(leftX - 1.dp.toPx(), eaveY + 6.5.dp.toPx()), 2.8.dp.toPx(), 3.2.dp.toPx(), isDark, pulse)
    drawRedLantern(Offset(rightX + 1.dp.toPx(), eaveY + 6.5.dp.toPx()), 2.8.dp.toPx(), 3.2.dp.toPx(), isDark, pulse)
    drawFuDiamondPlaque(
        center = Offset(centerX, eaveY + 3.dp.toPx()),
        sizePx = 7.dp.toPx()
    )
}

private fun DrawScope.drawFestiveArchway(
    centerX: Float,
    baseY: Float,
    width: Float,
    height: Float,
    isDark: Boolean,
    twinklePhase: Float
) {
    val span = width * 0.72f
    val leftX = centerX - span * 0.5f
    val rightX = centerX + span * 0.5f
    val beamY = baseY - height * 0.68f
    val peakY = baseY - height

    // 朱红双柱 + 对联红条
    val pillarW = 4.dp.toPx()
    for (px in floatArrayOf(leftX, rightX - pillarW)) {
        drawRoundRect(
            color = Color(0xFFB91C1C),
            topLeft = Offset(px, beamY),
            size = Size(pillarW, baseY - beamY),
            cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
        )
        drawRect(
            color = Color(0xFFEF4444),
            topLeft = Offset(px + 0.8.dp.toPx(), beamY + 6.dp.toPx()),
            size = Size(pillarW - 1.6.dp.toPx(), (baseY - beamY) * 0.58f)
        )
    }

    // 牌坊横梁 + 金字匾额
    drawRect(
        color = Color(0xFF991B1B),
        topLeft = Offset(leftX - 3.dp.toPx(), beamY),
        size = Size(span + 6.dp.toPx(), 4.dp.toPx())
    )
    drawRoundRect(
        color = Color(0xFFF59E0B),
        topLeft = Offset(centerX - 8.dp.toPx(), beamY - 2.dp.toPx()),
        size = Size(16.dp.toPx(), 6.dp.toPx()),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )

    // 牌坊飞檐顶 + 积雪
    val roof = Path().apply {
        moveTo(centerX - width * 0.54f, beamY + 0.5.dp.toPx())
        quadraticTo(centerX, peakY - 1.dp.toPx(), centerX + width * 0.54f, beamY + 0.5.dp.toPx())
        lineTo(centerX + width * 0.46f, beamY + 2.5.dp.toPx())
        lineTo(centerX - width * 0.46f, beamY + 2.5.dp.toPx())
        close()
    }
    drawPath(path = roof, color = Color(0xFFDC2626))
    drawOval(
        color = Color.White.copy(alpha = 0.94f),
        topLeft = Offset(centerX - width * 0.46f, peakY + 1.dp.toPx()),
        size = Size(width * 0.92f, 4.dp.toPx())
    )

    // 中央大红灯笼 + 左右柱悬挂中国结与匾额福字
    drawRedLantern(
        center = Offset(centerX, beamY + 11.dp.toPx()),
        rx = 4.0.dp.toPx(),
        ry = 4.6.dp.toPx(),
        isDark = isDark,
        pulse = 0.85f + 0.15f * sin(twinklePhase)
    )
    drawChineseKnot(
        topAnchor = Offset(leftX - 1.dp.toPx(), beamY + 2.dp.toPx()),
        sizePx = 11.dp.toPx(),
        isDark = isDark,
        swayDeg = sin(twinklePhase + 1f) * 3f
    )
    drawFuDiamondPlaque(
        center = Offset(centerX, beamY + 1.dp.toPx()),
        sizePx = 6.5.dp.toPx()
    )
}

private fun DrawScope.drawLanternViewingRack(
    centerX: Float,
    baseY: Float,
    width: Float,
    height: Float,
    isDark: Boolean,
    twinklePhase: Float
) {
    val span = width * 0.80f
    val leftX = centerX - span * 0.5f
    val rightX = centerX + span * 0.5f
    val beamY = baseY - height * 0.72f

    // 底座与双木柱
    val pillarW = 3.4.dp.toPx()
    val woodColor = if (isDark) Color(0xFF78350F) else Color(0xFF92400E)
    drawRoundRect(
        color = woodColor,
        topLeft = Offset(leftX, beamY),
        size = Size(pillarW, baseY - beamY),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )
    drawRoundRect(
        color = woodColor,
        topLeft = Offset(rightX - pillarW, beamY),
        size = Size(pillarW, baseY - beamY),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )
    // 顶部横梁与积雪
    drawRoundRect(
        color = Color(0xFFB91C1C),
        topLeft = Offset(leftX - 4.dp.toPx(), beamY - 2.dp.toPx()),
        size = Size(span + 8.dp.toPx(), 4.dp.toPx()),
        cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.94f),
        topLeft = Offset(leftX - 3.dp.toPx(), beamY - 3.8.dp.toPx()),
        size = Size(span + 6.dp.toPx(), 2.4.dp.toPx()),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )

    // 悬垂三盏宫灯
    val xs = floatArrayOf(centerX - span * 0.28f, centerX, centerX + span * 0.28f)
    for (i in xs.indices) {
        val lx = xs[i]
        val ly = beamY + (if (i == 1) 13.dp.toPx() else 10.dp.toPx())
        drawLine(
            color = Color(0xFFFACC15),
            start = Offset(lx, beamY + 2.dp.toPx()),
            end = Offset(lx, ly - 4.dp.toPx()),
            strokeWidth = 1.dp.toPx()
        )
        drawRedLantern(
            center = Offset(lx, ly),
            rx = if (i == 1) 4.4.dp.toPx() else 3.4.dp.toPx(),
            ry = if (i == 1) 5.0.dp.toPx() else 4.0.dp.toPx(),
            isDark = isDark,
            pulse = 0.80f + 0.20f * sin(twinklePhase + i * 1.1f),
            isPalace = true
        )
    }
}

private fun DrawScope.drawFirecrackerString(
    topAnchor: Offset,
    lengthPx: Float,
    phase: Float
) {
    drawLine(
        color = Color(0xFFFACC15),
        start = topAnchor,
        end = Offset(topAnchor.x, topAnchor.y + lengthPx),
        strokeWidth = 1.2.dp.toPx()
    )
    val count = 5
    for (i in 0 until count) {
        val fy = topAnchor.y + 4.dp.toPx() + i * (lengthPx - 6.dp.toPx()) / count
        val sign = if (i % 2 == 0) -1f else 1f
        rotate(degrees = sign * 24f, pivot = Offset(topAnchor.x + sign * 2.dp.toPx(), fy)) {
            drawRoundRect(
                color = Color(0xFFDC2626),
                topLeft = Offset(topAnchor.x + sign * 0.5.dp.toPx(), fy - 1.5.dp.toPx()),
                size = Size(5.5.dp.toPx(), 2.6.dp.toPx()),
                cornerRadius = CornerRadius(0.8.dp.toPx(), 0.8.dp.toPx())
            )
            drawRect(
                color = Color(0xFFFDE047),
                topLeft = Offset(topAnchor.x + sign * 0.5.dp.toPx(), fy - 1.5.dp.toPx()),
                size = Size(1.3.dp.toPx(), 2.6.dp.toPx())
            )
        }
    }
    val sparkAlpha = 0.55f + 0.45f * sin(phase * 3f)
    drawFourPointSparkle(
        center = Offset(topAnchor.x, topAnchor.y + lengthPx + 1.dp.toPx()),
        radius = 3.5.dp.toPx(),
        color = Color(0xFFFDE047).copy(alpha = sparkAlpha)
    )
}

private fun DrawScope.drawGoldIngot(
    center: Offset,
    width: Float,
    height: Float
) {
    val boat = Path().apply {
        moveTo(center.x - width * 0.50f, center.y - height * 0.25f)
        quadraticTo(center.x, center.y + height * 0.15f, center.x + width * 0.50f, center.y - height * 0.25f)
        lineTo(center.x + width * 0.34f, center.y + height * 0.50f)
        lineTo(center.x - width * 0.34f, center.y + height * 0.50f)
        close()
    }
    drawPath(
        path = boat,
        brush = Brush.horizontalGradient(
            0f to Color(0xFFD97706),
            0.5f to Color(0xFFFDE047),
            1f to Color(0xFFB45309),
            startX = center.x - width * 0.5f,
            endX = center.x + width * 0.5f
        )
    )
    drawOval(
        brush = Brush.verticalGradient(
            0f to Color(0xFFFEF08A),
            1f to Color(0xFFF59E0B),
            startY = center.y - height * 0.55f,
            endY = center.y + height * 0.05f
        ),
        topLeft = Offset(center.x - width * 0.24f, center.y - height * 0.55f),
        size = Size(width * 0.48f, height * 0.58f)
    )
}

private fun DrawScope.drawRedEnvelopeProp(
    bottomCenter: Offset,
    width: Float,
    height: Float
) {
    val top = bottomCenter.y - height
    val left = bottomCenter.x - width * 0.5f
    drawRoundRect(
        color = Color(0xFFDC2626),
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
    )
    val flap = Path().apply {
        moveTo(left, top)
        lineTo(bottomCenter.x, top + height * 0.34f)
        lineTo(left + width, top)
    }
    drawPath(
        path = flap,
        color = Color(0xFFFDE047),
        style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawCircle(
        color = Color(0xFFFACC15),
        radius = 1.6.dp.toPx(),
        center = Offset(bottomCenter.x, top + height * 0.44f)
    )
}

private fun DrawScope.drawLuckyPouch(
    centerX: Float,
    baseY: Float,
    sizePx: Float
) {
    drawOval(
        brush = Brush.verticalGradient(
            0f to Color(0xFFEF4444),
            1f to Color(0xFF991B1B),
            startY = baseY - sizePx * 0.85f,
            endY = baseY
        ),
        topLeft = Offset(centerX - sizePx * 0.48f, baseY - sizePx * 0.82f),
        size = Size(sizePx * 0.96f, sizePx * 0.82f)
    )
    val topFrill = Path().apply {
        moveTo(centerX - sizePx * 0.30f, baseY - sizePx * 1.05f)
        lineTo(centerX + sizePx * 0.30f, baseY - sizePx * 1.05f)
        lineTo(centerX + sizePx * 0.16f, baseY - sizePx * 0.78f)
        lineTo(centerX - sizePx * 0.16f, baseY - sizePx * 0.78f)
        close()
    }
    drawPath(path = topFrill, color = Color(0xFFDC2626))
    drawRoundRect(
        color = Color(0xFFFACC15),
        topLeft = Offset(centerX - sizePx * 0.22f, baseY - sizePx * 0.82f),
        size = Size(sizePx * 0.44f, 1.8.dp.toPx()),
        cornerRadius = CornerRadius(0.8.dp.toPx(), 0.8.dp.toPx())
    )
    drawCircle(
        color = Color(0xFFFDE047),
        radius = sizePx * 0.13f,
        center = Offset(centerX, baseY - sizePx * 0.42f)
    )
}

private fun DrawScope.drawTangyuanBowl(
    centerX: Float,
    baseY: Float,
    width: Float,
    height: Float
) {
    // 热腾汤圆白球
    for (dx in floatArrayOf(-0.24f, 0f, 0.24f)) {
        drawCircle(
            color = Color.White,
            radius = 2.4.dp.toPx(),
            center = Offset(centerX + width * dx, baseY - height * 0.76f)
        )
    }
    // 喜庆红瓷碗身
    val bowl = Path().apply {
        moveTo(centerX - width * 0.50f, baseY - height * 0.75f)
        lineTo(centerX + width * 0.50f, baseY - height * 0.75f)
        cubicTo(
            centerX + width * 0.46f, baseY - height * 0.10f,
            centerX + width * 0.28f, baseY,
            centerX + width * 0.24f, baseY
        )
        lineTo(centerX - width * 0.24f, baseY)
        cubicTo(
            centerX - width * 0.28f, baseY,
            centerX - width * 0.46f, baseY - height * 0.10f,
            centerX - width * 0.50f, baseY - height * 0.75f
        )
        close()
    }
    drawPath(path = bowl, color = Color(0xFFDC2626))
    drawLine(
        color = Color(0xFFFACC15),
        start = Offset(centerX - width * 0.46f, baseY - height * 0.68f),
        end = Offset(centerX + width * 0.46f, baseY - height * 0.68f),
        strokeWidth = 1.dp.toPx()
    )
}

private fun DrawScope.drawRiverWaves(
    w: Float,
    h: Float,
    baseY: Float,
    isDark: Boolean,
    phase: Float
) {
    val shift = sin(phase) * 5.dp.toPx()
    val backWave = Path().apply {
        moveTo(14.dp.toPx(), h)
        lineTo(14.dp.toPx(), baseY - 9.dp.toPx())
        var x = 14.dp.toPx()
        val seg = 28.dp.toPx()
        while (x < w) {
            quadraticTo(x + seg * 0.5f + shift, baseY - 14.dp.toPx(), x + seg, baseY - 9.dp.toPx())
            x += seg
        }
        lineTo(w - 2.dp.toPx(), h)
        close()
    }
    drawPath(
        path = backWave,
        brush = Brush.verticalGradient(
            0f to if (isDark) Color(0xFF0E7490).copy(alpha = 0.75f) else Color(0xFF38BDF8).copy(alpha = 0.78f),
            1f to if (isDark) Color(0xFF164E63).copy(alpha = 0.88f) else Color(0xFF0284C7).copy(alpha = 0.75f),
            startY = baseY - 14.dp.toPx(),
            endY = h
        )
    )
    val frontWave = Path().apply {
        moveTo(14.dp.toPx(), h)
        lineTo(14.dp.toPx(), baseY - 4.dp.toPx())
        var x = 14.dp.toPx()
        val seg = 24.dp.toPx()
        while (x < w) {
            quadraticTo(x + seg * 0.5f - shift, baseY - 8.dp.toPx(), x + seg, baseY - 4.dp.toPx())
            x += seg
        }
        lineTo(w - 2.dp.toPx(), h)
        close()
    }
    drawPath(
        path = frontWave,
        color = if (isDark) Color(0xFF155E75).copy(alpha = 0.85f) else Color(0xFF0EA5E9).copy(alpha = 0.65f)
    )
}

private fun DrawScope.drawDragonBoat(
    centerX: Float,
    waterY: Float,
    width: Float,
    phase: Float,
    isDark: Boolean
) {
    val hullLeft = centerX - width * 0.42f
    val hullRight = centerX + width * 0.44f
    // 船体
    val hull = Path().apply {
        moveTo(hullLeft, waterY - 4.dp.toPx())
        quadraticTo(centerX, waterY + 3.dp.toPx(), hullRight, waterY - 5.dp.toPx())
        lineTo(hullRight - 5.dp.toPx(), waterY + 4.dp.toPx())
        lineTo(hullLeft + 5.dp.toPx(), waterY + 4.dp.toPx())
        close()
    }
    drawPath(path = hull, color = Color(0xFF0F766E))
    drawLine(
        color = Color(0xFFFACC15),
        start = Offset(hullLeft + 4.dp.toPx(), waterY - 1.dp.toPx()),
        end = Offset(hullRight - 4.dp.toPx(), waterY - 1.5.dp.toPx()),
        strokeWidth = 1.3.dp.toPx(),
        cap = StrokeCap.Round
    )

    // 龙头翘首（左侧朝向）
    val head = Path().apply {
        moveTo(hullLeft + 3.dp.toPx(), waterY)
        quadraticTo(hullLeft - 7.dp.toPx(), waterY - 4.dp.toPx(), hullLeft - 6.dp.toPx(), waterY - 11.dp.toPx())
        lineTo(hullLeft + 1.dp.toPx(), waterY - 9.dp.toPx())
        lineTo(hullLeft + 5.dp.toPx(), waterY - 3.dp.toPx())
        close()
    }
    drawPath(path = head, color = Color(0xFFDC2626))
    drawCircle(color = Color(0xFFFDE047), radius = 1.4.dp.toPx(), center = Offset(hullLeft - 4.dp.toPx(), waterY - 9.dp.toPx()))
    // 龙尾彩旗
    drawLine(
        color = Color(0xFF78350F),
        start = Offset(hullRight - 3.dp.toPx(), waterY - 3.dp.toPx()),
        end = Offset(hullRight + 1.dp.toPx(), waterY - 15.dp.toPx()),
        strokeWidth = 1.3.dp.toPx()
    )
    val flag = Path().apply {
        moveTo(hullRight + 1.dp.toPx(), waterY - 15.dp.toPx())
        lineTo(hullRight + 9.dp.toPx(), waterY - 12.dp.toPx() + sin(phase * 2f) * 1.2.dp.toPx())
        lineTo(hullRight + 0.5.dp.toPx(), waterY - 9.dp.toPx())
        close()
    }
    drawPath(path = flag, color = if (isDark) Color(0xFF2DD4BF) else Color(0xFF14B8A6))

    // 船鼓与动态船桨
    drawRoundRect(
        color = Color(0xFFB91C1C),
        topLeft = Offset(hullLeft + 9.dp.toPx(), waterY - 7.dp.toPx()),
        size = Size(5.5.dp.toPx(), 5.dp.toPx()),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )
    val paddleSwing = sin(phase * 2f) * 10f
    for (k in 0..2) {
        val px = centerX - width * 0.14f + k * width * 0.14f
        rotate(degrees = 24f + paddleSwing, pivot = Offset(px, waterY - 1.dp.toPx())) {
            drawLine(
                color = Color(0xFFF59E0B),
                start = Offset(px, waterY - 4.dp.toPx()),
                end = Offset(px - 2.dp.toPx(), waterY + 8.dp.toPx()),
                strokeWidth = 1.4.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

private fun DrawScope.drawZongzi(
    center: Offset,
    sizePx: Float
) {
    val tri = Path().apply {
        moveTo(center.x, center.y - sizePx * 0.52f)
        quadraticTo(center.x + sizePx * 0.54f, center.y + sizePx * 0.18f, center.x + sizePx * 0.44f, center.y + sizePx * 0.42f)
        quadraticTo(center.x, center.y + sizePx * 0.54f, center.x - sizePx * 0.44f, center.y + sizePx * 0.42f)
        quadraticTo(center.x - sizePx * 0.54f, center.y + sizePx * 0.18f, center.x, center.y - sizePx * 0.52f)
        close()
    }
    drawPath(
        path = tri,
        brush = Brush.verticalGradient(
            0f to Color(0xFF4ADE80),
            1f to Color(0xFF15803D),
            startY = center.y - sizePx * 0.52f,
            endY = center.y + sizePx * 0.50f
        )
    )
    // 金色捆绳
    drawLine(
        color = Color(0xFFFDE047),
        start = Offset(center.x - sizePx * 0.25f, center.y - sizePx * 0.05f),
        end = Offset(center.x + sizePx * 0.30f, center.y + sizePx * 0.32f),
        strokeWidth = 1.1.dp.toPx()
    )
    drawLine(
        color = Color(0xFFFDE047),
        start = Offset(center.x + sizePx * 0.22f, center.y - sizePx * 0.08f),
        end = Offset(center.x - sizePx * 0.28f, center.y + sizePx * 0.35f),
        strokeWidth = 1.1.dp.toPx()
    )
}

private fun DrawScope.drawLotusFlower(
    center: Offset,
    sizePx: Float
) {
    // 碧绿荷叶
    drawOval(
        color = Color(0xFF16A34A),
        topLeft = Offset(center.x - sizePx * 0.72f, center.y + sizePx * 0.12f),
        size = Size(sizePx * 1.44f, sizePx * 0.48f)
    )
    // 玉白花瓣
    for (angle in floatArrayOf(-30f, 0f, 30f)) {
        rotate(degrees = angle, pivot = Offset(center.x, center.y + sizePx * 0.20f)) {
            drawOval(
                color = Color(0xFFFFFBEB),
                topLeft = Offset(center.x - sizePx * 0.18f, center.y - sizePx * 0.45f),
                size = Size(sizePx * 0.36f, sizePx * 0.65f)
            )
        }
    }
    drawCircle(
        color = Color(0xFFFACC15),
        radius = sizePx * 0.14f,
        center = Offset(center.x, center.y - sizePx * 0.05f)
    )
}

private fun DrawScope.drawAuspiciousClouds(
    w: Float,
    h: Float,
    groundY: Float,
    isDark: Boolean
) {
    val hillPath = Path().apply {
        moveTo(14.dp.toPx(), h)
        quadraticTo(w * 0.46f, groundY - 12.dp.toPx(), w - 2.dp.toPx(), groundY - 3.dp.toPx())
        lineTo(w - 2.dp.toPx(), h)
        close()
    }
    drawPath(
        path = hillPath,
        brush = Brush.verticalGradient(
            0f to if (isDark) Color(0xFF312E81).copy(alpha = 0.85f) else Color(0xFF4F46E5).copy(alpha = 0.65f),
            1f to if (isDark) Color(0xFF1E1B4B).copy(alpha = 0.92f) else Color(0xFF3730A3).copy(alpha = 0.82f),
            startY = groundY - 11.dp.toPx(),
            endY = h
        )
    )
    // 浅金祥云卷
    val cloudColor = Color(0xFFFEF3C7).copy(alpha = if (isDark) 0.22f else 0.35f)
    drawOval(color = cloudColor, topLeft = Offset(w * 0.45f, groundY - 13.dp.toPx()), size = Size(22.dp.toPx(), 7.dp.toPx()))
    drawOval(color = cloudColor, topLeft = Offset(w * 0.49f, groundY - 16.dp.toPx()), size = Size(14.dp.toPx(), 7.dp.toPx()))
}

private fun DrawScope.drawMoonlightPavilion(
    centerX: Float,
    baseY: Float,
    width: Float,
    height: Float,
    isDark: Boolean
) {
    val silColor = if (isDark) Color(0xFF1E1B4B) else Color(0xFF312E81)
    val bodyW = width * 0.68f
    val eaveY = baseY - height * 0.56f
    drawRect(
        color = silColor,
        topLeft = Offset(centerX - bodyW * 0.5f, eaveY),
        size = Size(bodyW, baseY - eaveY)
    )
    // 暖黄月夜轩窗
    drawRoundRect(
        color = Color(0xFFFDE047).copy(alpha = 0.85f),
        topLeft = Offset(centerX - bodyW * 0.22f, eaveY + 3.dp.toPx()),
        size = Size(bodyW * 0.44f, (baseY - eaveY) * 0.55f),
        cornerRadius = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx())
    )
    val roof = Path().apply {
        moveTo(centerX - width * 0.52f, eaveY + 1.dp.toPx())
        quadraticTo(centerX, baseY - height, centerX + width * 0.52f, eaveY + 1.dp.toPx())
        close()
    }
    drawPath(path = roof, color = silColor)
}

private fun DrawScope.drawJadeRabbit(
    baseCenter: Offset,
    heightPx: Float,
    isDark: Boolean
) {
    val bodyR = heightPx * 0.30f
    val headR = heightPx * 0.21f
    val bodyCenter = Offset(baseCenter.x, baseCenter.y - bodyR)
    val headCenter = Offset(baseCenter.x + bodyR * 0.4f, bodyCenter.y - bodyR * 0.8f)
    val furColor = Color(0xFFFFFBEB)
    val outline = if (isDark) Color(0xFF93C5FD).copy(alpha = 0.45f) else Color(0xFF4F46E5).copy(alpha = 0.30f)

    drawCircle(color = furColor, radius = bodyR * 0.36f, center = Offset(baseCenter.x - bodyR * 0.9f, bodyCenter.y + bodyR * 0.2f))
    drawOval(color = furColor, topLeft = Offset(bodyCenter.x - bodyR, bodyCenter.y - bodyR * 0.85f), size = Size(bodyR * 1.9f, bodyR * 1.7f))
    drawCircle(color = furColor, radius = headR, center = headCenter)
    drawCircle(color = outline, radius = headR, center = headCenter, style = Stroke(0.7.dp.toPx()))
    for (angle in floatArrayOf(-14f, 12f)) {
        rotate(degrees = angle, pivot = Offset(headCenter.x, headCenter.y - headR * 0.7f)) {
            drawOval(
                color = furColor,
                topLeft = Offset(headCenter.x - headR * 0.25f, headCenter.y - headR * 2.3f),
                size = Size(headR * 0.50f, headR * 1.6f)
            )
            drawOval(
                color = Color(0xFFF9A8D4),
                topLeft = Offset(headCenter.x - headR * 0.12f, headCenter.y - headR * 2.0f),
                size = Size(headR * 0.24f, headR * 1.1f)
            )
        }
    }
    drawCircle(color = Color(0xFFEF4444), radius = 0.9.dp.toPx(), center = Offset(headCenter.x + headR * 0.38f, headCenter.y - headR * 0.12f))
}

private fun DrawScope.drawOsmanthusBranch(
    base: Offset,
    heightPx: Float
) {
    val tip = Offset(base.x + 4.dp.toPx(), base.y - heightPx)
    drawLine(
        color = Color(0xFF78350F),
        start = base,
        end = tip,
        strokeWidth = 1.4.dp.toPx(),
        cap = StrokeCap.Round
    )
    for (p in arrayOf(
        Offset(base.x + 1.dp.toPx(), base.y - heightPx * 0.45f),
        Offset(base.x + 3.dp.toPx(), base.y - heightPx * 0.75f),
        tip
    )) {
        drawCircle(color = Color(0xFFFBBF24), radius = 1.6.dp.toPx(), center = p)
        drawCircle(color = Color(0xFFFEF08A), radius = 1.1.dp.toPx(), center = Offset(p.x - 1.8.dp.toPx(), p.y - 1.dp.toPx()))
    }
}

private fun DrawScope.drawHarvestPumpkin(
    center: Offset,
    width: Float,
    height: Float,
    bodyColor: Color,
    ribColor: Color
) {
    drawRoundRect(
        color = Color(0xFF15803D),
        topLeft = Offset(center.x - 1.3.dp.toPx(), center.y - height * 0.64f),
        size = Size(2.6.dp.toPx(), height * 0.24f),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )
    drawOval(
        color = bodyColor,
        topLeft = Offset(center.x - width * 0.5f, center.y - height * 0.5f),
        size = Size(width, height)
    )
    drawOval(
        color = ribColor.copy(alpha = 0.55f),
        topLeft = Offset(center.x - width * 0.26f, center.y - height * 0.49f),
        size = Size(width * 0.52f, height * 0.98f),
        style = Stroke(width = 1.dp.toPx())
    )
}

private fun DrawScope.drawWheatStalks(
    base: Offset,
    heightPx: Float,
    swayPx: Float
) {
    for (offsetAngle in floatArrayOf(-12f, 4f)) {
        val tip = Offset(base.x + offsetAngle * 0.3f + swayPx, base.y - heightPx)
        drawLine(
            color = Color(0xFFD97706),
            start = base,
            end = tip,
            strokeWidth = 1.2.dp.toPx(),
            cap = StrokeCap.Round
        )
        for (i in 0..3) {
            val gy = tip.y + i * 3.dp.toPx()
            val gx = tip.x - i * swayPx * 0.15f
            drawOval(color = Color(0xFFFACC15), topLeft = Offset(gx - 2.2.dp.toPx(), gy), size = Size(2.2.dp.toPx(), 1.5.dp.toPx()))
            drawOval(color = Color(0xFFF59E0B), topLeft = Offset(gx + 0.5.dp.toPx(), gy), size = Size(2.2.dp.toPx(), 1.5.dp.toPx()))
        }
    }
}

private fun DrawScope.drawMapleLeaf(
    center: Offset,
    sizePx: Float,
    color: Color,
    angleDeg: Float
) {
    rotate(degrees = angleDeg, pivot = center) {
        val leaf = Path().apply {
            moveTo(center.x, center.y - sizePx * 0.7f)
            lineTo(center.x + sizePx * 0.25f, center.y - sizePx * 0.2f)
            lineTo(center.x + sizePx * 0.72f, center.y - sizePx * 0.25f)
            lineTo(center.x + sizePx * 0.35f, center.y + sizePx * 0.15f)
            lineTo(center.x + sizePx * 0.45f, center.y + sizePx * 0.55f)
            lineTo(center.x, center.y + sizePx * 0.30f)
            lineTo(center.x - sizePx * 0.45f, center.y + sizePx * 0.55f)
            lineTo(center.x - sizePx * 0.35f, center.y + sizePx * 0.15f)
            lineTo(center.x - sizePx * 0.72f, center.y - sizePx * 0.25f)
            lineTo(center.x - sizePx * 0.25f, center.y - sizePx * 0.2f)
            close()
        }
        drawPath(path = leaf, color = color)
        drawLine(
            color = color.copy(alpha = 0.85f),
            start = Offset(center.x, center.y + sizePx * 0.3f),
            end = Offset(center.x, center.y + sizePx * 0.85f),
            strokeWidth = 0.9.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawSunflower(
    base: Offset,
    stemHeight: Float
) {
    val head = Offset(base.x, base.y - stemHeight)
    drawLine(
        color = Color(0xFF15803D),
        start = base,
        end = head,
        strokeWidth = 1.5.dp.toPx(),
        cap = StrokeCap.Round
    )
    for (i in 0 until 8) {
        val a = i * 2f * PI.toFloat() / 8f
        drawCircle(
            color = Color(0xFFFACC15),
            radius = 1.9.dp.toPx(),
            center = Offset(head.x + cos(a) * 3.0.dp.toPx(), head.y + sin(a) * 3.0.dp.toPx())
        )
    }
    drawCircle(color = Color(0xFF78350F), radius = 2.2.dp.toPx(), center = head)
}

// =============================================================================
// 12. 节分（立春前一日 — 冬季贴地，雪顶神社鸟居、红白冬梅、升盒福豆、赤鬼面具与惠方卷）
// =============================================================================

private fun DrawScope.drawSetsubunGroundedScene(
    w: Float,
    groundY: Float,
    isDark: Boolean,
    twinklePhase: Float
) {
    val mainRightX = (w - 86.dp.toPx()).coerceAtLeast(212.dp.toPx())
    val sideTreeX = mainRightX - 30.dp.toPx()

    // 1. 空中飞舞的金色福豆（「鬼は外、福は内」）与飘落梅瓣
    for (i in 0 until 6) {
        val bx = 112.dp.toPx() + i * 24.dp.toPx()
        val by = 22.dp.toPx() + (i % 3) * 9.dp.toPx() + sin(twinklePhase + i * 1.1f) * 2.5.dp.toPx()
        rotate(degrees = 20f * i + twinklePhase * 15f, pivot = Offset(bx, by)) {
            drawOval(
                color = Color(0xFFFDE047),
                topLeft = Offset(bx - 2.3.dp.toPx(), by - 1.5.dp.toPx()),
                size = Size(4.6.dp.toPx(), 3.dp.toPx())
            )
            drawOval(
                color = Color(0xFFD97706).copy(alpha = 0.45f),
                topLeft = Offset(bx - 2.3.dp.toPx(), by - 1.5.dp.toPx()),
                size = Size(4.6.dp.toPx(), 3.dp.toPx()),
                style = Stroke(width = 0.6.dp.toPx())
            )
        }
    }

    // 2. 中间雪地：雪顶神社鸟居
    val gapStart = 104.dp.toPx()
    val gapEnd = sideTreeX - 17.dp.toPx()
    val gapW = gapEnd - gapStart
    if (gapW >= 46.dp.toPx()) {
        val toriiW = (gapW * 0.78f).coerceIn(46.dp.toPx(), 74.dp.toPx())
        val toriiH = (toriiW * 0.74f).coerceIn(40.dp.toPx(), 52.dp.toPx())
        val toriiCenterX = gapStart + gapW * 0.48f

        drawSnowContactShadow(
            center = Offset(toriiCenterX, groundY + 0.5.dp.toPx()),
            width = toriiW * 1.02f,
            height = 5.dp.toPx(),
            isDark = isDark
        )
        drawSnowyToriiGate(
            centerX = toriiCenterX,
            baseY = groundY,
            width = toriiW,
            height = toriiH
        )
    }

    // 3. 右侧：雪松 + 红白双色冬梅树 + 木制升盒福豆 + 赤鬼面具 + 惠方卷
    drawSnowContactShadow(
        center = Offset(sideTreeX, groundY + 0.5.dp.toPx()),
        width = 22.dp.toPx(),
        height = 4.dp.toPx(),
        isDark = isDark
    )
    drawRealisticPineTree(
        centerX = sideTreeX,
        baseY = groundY,
        treeHeight = 44.dp.toPx(),
        treeWidth = 26.dp.toPx(),
        isDark = isDark,
        isMain = false,
        twinklePhase = twinklePhase,
        style = PineStyle.CLASSIC_GREEN,
        showGarlandAndOrnaments = false,
        showTopStar = false
    )

    drawSnowContactShadow(
        center = Offset(mainRightX, groundY + 0.5.dp.toPx()),
        width = 36.dp.toPx(),
        height = 5.dp.toPx(),
        isDark = isDark
    )
    drawSnowyPlumTree(
        centerX = mainRightX,
        baseY = groundY,
        treeHeight = 76.dp.toPx(),
        treeWidth = 46.dp.toPx(),
        isDark = isDark,
        blossomColor = Color(0xFFEF4444),
        phase = twinklePhase,
        secondaryBlossomColor = Color(0xFFFFFBEB)
    )

    // 梅枝上的赤鬼面具
    drawOniMask(
        center = Offset(mainRightX + 16.dp.toPx(), groundY - 50.dp.toPx()),
        sizePx = 11.dp.toPx()
    )
    // 树下木升盒福豆与惠方卷寿司
    drawMasuBeanBox(
        bottomCenter = Offset(mainRightX - 13.dp.toPx(), groundY),
        width = 14.dp.toPx(),
        height = 10.dp.toPx()
    )
    drawEhomakiPlate(
        bottomCenter = Offset(mainRightX + 14.dp.toPx(), groundY),
        width = 18.dp.toPx()
    )
}

private fun DrawScope.drawSnowyToriiGate(
    centerX: Float,
    baseY: Float,
    width: Float,
    height: Float
) {
    val span = width * 0.64f
    val leftX = centerX - span * 0.5f
    val rightX = centerX + span * 0.5f
    val topY = baseY - height
    val pillarW = 4.2.dp.toPx()
    val vermilion = Color(0xFFDC2626)

    // 柱基黑石 + 朱红立柱
    for (px in floatArrayOf(leftX, rightX - pillarW)) {
        drawRoundRect(
            color = vermilion,
            topLeft = Offset(px, topY + 6.dp.toPx()),
            size = Size(pillarW, baseY - topY - 6.dp.toPx()),
            cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
        )
        drawRoundRect(
            color = Color(0xFF1E293B),
            topLeft = Offset(px - 0.8.dp.toPx(), baseY - 4.dp.toPx()),
            size = Size(pillarW + 1.6.dp.toPx(), 4.dp.toPx()),
            cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
        )
    }
    // 贯（下横梁）
    drawRect(
        color = vermilion,
        topLeft = Offset(leftX - 4.dp.toPx(), topY + height * 0.28f),
        size = Size(span + 8.dp.toPx(), 3.2.dp.toPx())
    )
    // 笠木（顶翘梁）与积雪
    val kasagi = Path().apply {
        moveTo(centerX - width * 0.54f, topY + 2.dp.toPx())
        quadraticTo(centerX, topY + 6.dp.toPx(), centerX + width * 0.54f, topY + 2.dp.toPx())
        lineTo(centerX + width * 0.48f, topY + 7.dp.toPx())
        quadraticTo(centerX, topY + 9.5.dp.toPx(), centerX - width * 0.48f, topY + 7.dp.toPx())
        close()
    }
    drawPath(path = kasagi, color = Color(0xFF1E293B))
    val snow = Path().apply {
        moveTo(centerX - width * 0.54f, topY + 2.dp.toPx())
        quadraticTo(centerX, topY - 1.dp.toPx(), centerX + width * 0.54f, topY + 2.dp.toPx())
        quadraticTo(centerX, topY + 5.dp.toPx(), centerX - width * 0.54f, topY + 2.dp.toPx())
        close()
    }
    drawPath(path = snow, color = Color.White.copy(alpha = 0.95f))
    // 扁额
    drawRoundRect(
        color = Color(0xFF0F172A),
        topLeft = Offset(centerX - 3.5.dp.toPx(), topY + 7.dp.toPx()),
        size = Size(7.dp.toPx(), height * 0.22f),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )
}

private fun DrawScope.drawOniMask(
    center: Offset,
    sizePx: Float
) {
    val r = sizePx * 0.48f
    // 双金角
    for (sign in floatArrayOf(-1f, 1f)) {
        val horn = Path().apply {
            moveTo(center.x + sign * r * 0.25f, center.y - r * 0.7f)
            lineTo(center.x + sign * r * 0.55f, center.y - r * 1.35f)
            lineTo(center.x + sign * r * 0.72f, center.y - r * 0.55f)
            close()
        }
        drawPath(path = horn, color = Color(0xFFFACC15))
    }
    drawOval(
        color = Color(0xFFEF4444),
        topLeft = Offset(center.x - r, center.y - r * 0.85f),
        size = Size(r * 2f, r * 1.75f)
    )
    drawCircle(color = Color.White, radius = r * 0.18f, center = Offset(center.x - r * 0.34f, center.y - r * 0.1f))
    drawCircle(color = Color.White, radius = r * 0.18f, center = Offset(center.x + r * 0.34f, center.y - r * 0.1f))
    drawCircle(color = Color(0xFF1E293B), radius = r * 0.09f, center = Offset(center.x - r * 0.34f, center.y - r * 0.1f))
    drawCircle(color = Color(0xFF1E293B), radius = r * 0.09f, center = Offset(center.x + r * 0.34f, center.y - r * 0.1f))
    drawArc(
        color = Color(0xFF7F1D1D),
        startAngle = 15f,
        sweepAngle = 150f,
        useCenter = false,
        topLeft = Offset(center.x - r * 0.4f, center.y + r * 0.05f),
        size = Size(r * 0.8f, r * 0.45f),
        style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawMasuBeanBox(
    bottomCenter: Offset,
    width: Float,
    height: Float
) {
    // 堆满金黄福豆
    for (dx in floatArrayOf(-0.28f, 0f, 0.28f, -0.14f, 0.14f)) {
        drawCircle(
            color = Color(0xFFFDE047),
            radius = 2.dp.toPx(),
            center = Offset(bottomCenter.x + width * dx, bottomCenter.y - height * 0.85f)
        )
    }
    drawRoundRect(
        brush = Brush.verticalGradient(
            0f to Color(0xFFFDE68A),
            1f to Color(0xFFD97706),
            startY = bottomCenter.y - height * 0.78f,
            endY = bottomCenter.y
        ),
        topLeft = Offset(bottomCenter.x - width * 0.5f, bottomCenter.y - height * 0.78f),
        size = Size(width, height * 0.78f),
        cornerRadius = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx())
    )
}

private fun DrawScope.drawEhomakiPlate(
    bottomCenter: Offset,
    width: Float
) {
    drawOval(
        color = Color(0xFF9A3412),
        topLeft = Offset(bottomCenter.x - width * 0.5f, bottomCenter.y - 4.dp.toPx()),
        size = Size(width, 4.dp.toPx())
    )
    for (dx in floatArrayOf(-0.22f, 0.16f)) {
        val cx = bottomCenter.x + width * dx
        val cy = bottomCenter.y - 4.5.dp.toPx()
        drawCircle(color = Color(0xFF1E293B), radius = 3.2.dp.toPx(), center = Offset(cx, cy))
        drawCircle(color = Color.White, radius = 2.3.dp.toPx(), center = Offset(cx, cy))
        drawCircle(color = Color(0xFF22C55E), radius = 0.8.dp.toPx(), center = Offset(cx - 0.7.dp.toPx(), cy))
        drawCircle(color = Color(0xFFFB7185), radius = 0.8.dp.toPx(), center = Offset(cx + 0.7.dp.toPx(), cy + 0.5.dp.toPx()))
    }
}

// =============================================================================
// 13. 天灯节（泰历十二月满月夜 — 无雪独立顶栏，暮色河面水灯、兰纳金塔、升空天灯与鸡蛋花）
// =============================================================================

private fun DrawScope.drawYiPengScene(
    w: Float,
    h: Float,
    isDark: Boolean,
    phase: Float
) {
    val waterY = h - 3.dp.toPx()
    val sceneStartX = 82.dp.toPx()
    val rightEdge = w - 6.dp.toPx()
    val sceneW = (rightEdge - sceneStartX).coerceAtLeast(100.dp.toPx())

    // 1. 暮色河面与微光倒影
    val riverPath = Path().apply {
        moveTo(14.dp.toPx(), h)
        quadraticTo(w * 0.48f, waterY - 11.dp.toPx(), w - 2.dp.toPx(), waterY - 2.dp.toPx())
        lineTo(w - 2.dp.toPx(), h)
        close()
    }
    drawPath(
        path = riverPath,
        brush = Brush.verticalGradient(
            0f to if (isDark) Color(0xFF1E1B4B).copy(alpha = 0.86f) else Color(0xFF3730A3).copy(alpha = 0.68f),
            1f to if (isDark) Color(0xFF0F172A).copy(alpha = 0.94f) else Color(0xFF1E3A8A).copy(alpha = 0.82f),
            startY = waterY - 11.dp.toPx(),
            endY = h
        )
    )
    // 河面金灯倒影细波
    for (i in 0..3) {
        val rx = sceneStartX + 24.dp.toPx() + i * 32.dp.toPx()
        if (rx < rightEdge - 10.dp.toPx()) {
            drawLine(
                color = Color(0xFFFDE047).copy(alpha = 0.36f + 0.20f * sin(phase + i)),
                start = Offset(rx - 6.dp.toPx(), waterY - 3.dp.toPx()),
                end = Offset(rx + 6.dp.toPx(), waterY - 3.dp.toPx()),
                strokeWidth = 1.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }

    // 2. 右上飘升的三盏暖光天灯（Khom Loi）
    val d1 = sin(phase * 1.4f) * 2.dp.toPx()
    val d2 = sin(phase * 1.4f + 1.8f) * 1.8.dp.toPx()
    drawSkyLantern(
        center = Offset(rightEdge - 16.dp.toPx(), 16.dp.toPx() + d1),
        width = 9.dp.toPx(),
        height = 12.dp.toPx(),
        phase = phase,
        isDark = isDark
    )
    drawSkyLantern(
        center = Offset(rightEdge - 40.dp.toPx(), 24.dp.toPx() + d2),
        width = 7.dp.toPx(),
        height = 9.5.dp.toPx(),
        phase = phase + 1.3f,
        isDark = isDark
    )
    if (sceneW >= 120.dp.toPx()) {
        drawSkyLantern(
            center = Offset(rightEdge - 62.dp.toPx(), 13.dp.toPx() - d1 * 0.7f),
            width = 5.5.dp.toPx(),
            height = 7.5.dp.toPx(),
            phase = phase + 2.4f,
            isDark = isDark
        )
    }

    // 3. 右下金色兰纳尖顶佛塔殿宇剪影
    drawLannaTempleSilhouette(
        centerX = rightEdge - 28.dp.toPx(),
        baseY = waterY - 5.dp.toPx(),
        width = 36.dp.toPx(),
        height = 28.dp.toPx(),
        isDark = isDark
    )

    // 4. 河面漂浮的泰式荷花水灯（Krathong）与鸡蛋花
    if (sceneW >= 110.dp.toPx()) {
        drawKrathongWaterLantern(
            center = Offset(sceneStartX + 26.dp.toPx(), waterY - 8.dp.toPx() + sin(phase) * 0.8.dp.toPx()),
            width = 16.dp.toPx(),
            phase = phase
        )
        drawPlumeriaFlower(
            center = Offset(sceneStartX + 54.dp.toPx(), waterY - 6.dp.toPx()),
            radius = 5.dp.toPx()
        )
    }
    drawKrathongWaterLantern(
        center = Offset(rightEdge - 10.dp.toPx(), waterY - 6.dp.toPx() + sin(phase + 1.4f) * 0.8.dp.toPx()),
        width = 12.dp.toPx(),
        phase = phase + 1f
    )
}

private fun DrawScope.drawLannaTempleSilhouette(
    centerX: Float,
    baseY: Float,
    width: Float,
    height: Float,
    isDark: Boolean
) {
    val goldDark = if (isDark) Color(0xFFB45309) else Color(0xFF92400E)
    val goldBright = Color(0xFFFBBF24)
    val bodyW = width * 0.72f
    val eaveY = baseY - height * 0.45f

    drawRect(
        color = goldDark,
        topLeft = Offset(centerX - bodyW * 0.5f, eaveY),
        size = Size(bodyW, baseY - eaveY)
    )
    // 发光佛殿窗柱
    for (dx in floatArrayOf(-0.24f, 0f, 0.24f)) {
        drawRoundRect(
            color = goldBright.copy(alpha = 0.85f),
            topLeft = Offset(centerX + bodyW * dx - 1.5.dp.toPx(), eaveY + 3.dp.toPx()),
            size = Size(3.dp.toPx(), (baseY - eaveY) * 0.60f),
            cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
        )
    }
    // 多重泰式尖顶塔刹
    val roof = Path().apply {
        moveTo(centerX - width * 0.54f, eaveY + 1.dp.toPx())
        lineTo(centerX - width * 0.25f, eaveY - height * 0.26f)
        lineTo(centerX, baseY - height)
        lineTo(centerX + width * 0.25f, eaveY - height * 0.26f)
        lineTo(centerX + width * 0.54f, eaveY + 1.dp.toPx())
        close()
    }
    drawPath(
        path = roof,
        brush = Brush.verticalGradient(
            0f to Color(0xFFFDE047),
            1f to goldDark,
            startY = baseY - height,
            endY = eaveY
        )
    )
}

private fun DrawScope.drawKrathongWaterLantern(
    center: Offset,
    width: Float,
    phase: Float
) {
    // 莲花瓣底座
    drawOval(
        color = Color(0xFFF472B6),
        topLeft = Offset(center.x - width * 0.5f, center.y - 2.5.dp.toPx()),
        size = Size(width, 5.dp.toPx())
    )
    drawOval(
        color = Color(0xFF15803D),
        topLeft = Offset(center.x - width * 0.36f, center.y + 0.5.dp.toPx()),
        size = Size(width * 0.72f, 2.5.dp.toPx())
    )
    // 中央蜡烛与暖光火苗
    drawRect(
        color = Color(0xFFFDE047),
        topLeft = Offset(center.x - 1.dp.toPx(), center.y - 6.5.dp.toPx()),
        size = Size(2.dp.toPx(), 5.dp.toPx())
    )
    val flameAlpha = 0.75f + 0.25f * sin(phase * 2.5f)
    drawCircle(
        color = Color(0xFFFB923C).copy(alpha = 0.35f * flameAlpha),
        radius = 4.dp.toPx(),
        center = Offset(center.x, center.y - 8.dp.toPx())
    )
    drawCircle(
        color = Color(0xFFFFFBEB),
        radius = 1.3.dp.toPx(),
        center = Offset(center.x, center.y - 8.dp.toPx())
    )
}

private fun DrawScope.drawPlumeriaFlower(
    center: Offset,
    radius: Float
) {
    for (i in 0 until 5) {
        val a = i * 2f * PI.toFloat() / 5f
        drawCircle(
            color = Color(0xFFFFFBEB),
            radius = radius * 0.42f,
            center = Offset(center.x + cos(a) * radius * 0.5f, center.y + sin(a) * radius * 0.5f)
        )
    }
    drawCircle(color = Color(0xFFFACC15), radius = radius * 0.30f, center = center)
}
