package com.glassous.betterhrbust.feature.academic

import androidx.compose.animation.AnimatedContent
import androidx.compose.ui.platform.LocalConfiguration
import com.glassous.betterhrbust.core.ui.components.tabletEntrance
import com.glassous.betterhrbust.feature.onboarding.GuidePage
import com.glassous.betterhrbust.feature.onboarding.guideHighlight
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.glescompose.glass.LocalPageContentBackdrop
import com.glassous.glescompose.glass.LiquidGlassSegmentedControl
import com.glassous.glescompose.motion.GlesMotion
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.feature.exams.ExamsScreen
import com.glassous.betterhrbust.feature.scores.ScoresScreen
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

/**
 * 悬浮页头在状态栏之下的估算高度（标题 + 切换器 + 内外留白）。
 * 仅用于实测前的首帧内容留白，避免首帧内容被页头压住或跳动。
 */
private val AcademicHeaderEstimatedHeight: Dp = 130.dp

/** 页头下沿与首条内容之间的额外留白。 */
private val AcademicHeaderContentGap: Dp = 8.dp

/**
 * 「学业」一级 Tab：整合「成绩单」与「考试日程」两个高频学业视图。
 *
 * 页头由完全不透明的顶部标题区与独立悬浮的液态玻璃切换器组成：
 * - 内容层与页面底色一同录制为 Backdrop 采样源，上滑时可从切换器下方穿过；
 * - 顶部标题区完全不透明，与页面底色一致；
 * - 切换器为独立液态玻璃胶囊，采样下方滚动内容。
 */
@Composable
fun AcademicHubScreen(
    subTab: Int,
    onSubTabChange: (Int) -> Unit,
    onOpenExamHistory: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeTab = subTab.coerceIn(0, 1)
    val contentBackdrop = rememberLayerBackdrop()
    val density = LocalDensity.current
    val topContentInset = LocalTopContentInset.current
    var headerHeightPx by remember { mutableIntStateOf(0) }

    // 首帧使用估算高度，布局完成后以实测高度为准（字体缩放 / 安全区变化时自动跟随）
    val headerHeight: Dp = if (headerHeightPx > 0) {
        with(density) { headerHeightPx.toDp() }
    } else {
        topContentInset + AcademicHeaderEstimatedHeight
    }
    val contentTopPadding = headerHeight + AcademicHeaderContentGap

    Box(modifier = modifier.fillMaxSize()) {
        Crossfade(
            targetState = activeTab,
            animationSpec = tween(GlesMotion.SmoothMillis),
            label = "academicSubTab",
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(contentBackdrop)
                .background(MaterialTheme.colorScheme.background)
        ) { tab ->
            when (tab) {
                0 -> ScoresScreen(embedded = true, embeddedTopPadding = contentTopPadding)
                else -> ExamsScreen(
                    embedded = true,
                    onOpenHistory = onOpenExamHistory,
                    embeddedTopPadding = contentTopPadding
                )
            }
        }

        CompositionLocalProvider(LocalPageContentBackdrop provides contentBackdrop) {
            AnimatedContent(
                targetState = LocalConfiguration.current.screenWidthDp >= 840,
                modifier = Modifier.align(Alignment.TopCenter).tabletEntrance()
                    .onSizeChanged { headerHeightPx = it.height },
                label = "academicHeader"
            ) { wide ->
                AcademicHubHeader(activeTab, onSubTabChange, wide)
            }
        }
    }
}

/**
 * 学业页悬浮页头：拱桥型不透明顶部遮罩（精确贴合切换器顶部圆角，无间隙）+ 独立悬浮的液态玻璃切换器。
 */
@Composable
private fun AcademicHubHeader(
    activeTab: Int,
    onSubTabChange: (Int) -> Unit,
    wide: Boolean,
    modifier: Modifier = Modifier
) {
    val pageBackground = MaterialTheme.colorScheme.background
    var titleAreaHeightPx by remember { mutableIntStateOf(0) }
    var pillHeightPx by remember { mutableIntStateOf(0) }
    val archPath = remember { Path() }

    if (wide) {
        Row(
            modifier = modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(start = 20.dp, end = 16.dp, top = LocalTopContentInset.current + 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(L("学业", "Academics"), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
            LiquidGlassSegmentedControl(
                options = listOf(0 to L("成绩单", "Grades"), 1 to L("考试日程", "Exams")),
                selected = activeTab,
                onSelect = onSubTabChange,
                modifier = Modifier.widthIn(max = 416.dp).fillMaxWidth(0.72f),
                liquidGlass = true,
                itemDecoration = { tab ->
                    if (tab == activeTab) Modifier.guideHighlight(
                        if (tab == 0) GuidePage.SCORES else GuidePage.EXAMS, pointer = false
                    ) else Modifier
                }
            )
        }
        return
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val yPillTop = titleAreaHeightPx.toFloat().coerceAtLeast(0f)
                val sideMarginPx = 16.dp.toPx()
                val fallbackPillHeightPx = 42.dp.toPx()
                val resolvedPillHeight = if (pillHeightPx > 0) pillHeightPx.toFloat() else fallbackPillHeightPx
                val r = minOf(resolvedPillHeight / 2f, (size.width - sideMarginPx * 2f) / 2f)
                    .coerceAtLeast(0f)

                archPath.reset()
                archPath.moveTo(0f, 0f)
                archPath.lineTo(size.width, 0f)
                archPath.lineTo(size.width, yPillTop + r)
                archPath.lineTo(size.width - sideMarginPx, yPillTop + r)
                if (r > 0f) {
                    archPath.arcTo(
                        rect = Rect(
                            left = size.width - sideMarginPx - r * 2f,
                            top = yPillTop,
                            right = size.width - sideMarginPx,
                            bottom = yPillTop + r * 2f
                        ),
                        startAngleDegrees = 0f,
                        sweepAngleDegrees = -90f,
                        forceMoveTo = false
                    )
                }
                archPath.lineTo(sideMarginPx + r, yPillTop)
                if (r > 0f) {
                    archPath.arcTo(
                        rect = Rect(
                            left = sideMarginPx,
                            top = yPillTop,
                            right = sideMarginPx + r * 2f,
                            bottom = yPillTop + r * 2f
                        ),
                        startAngleDegrees = 270f,
                        sweepAngleDegrees = -90f,
                        forceMoveTo = false
                    )
                }
                archPath.lineTo(0f, yPillTop + r)
                archPath.close()

                drawPath(path = archPath, color = pageBackground)
            }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 顶部标题区：实测高度作为拱桥挖空起点，与下方切换按钮无缝衔接
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { titleAreaHeightPx = it.height }
                    .padding(
                        top = LocalTopContentInset.current + 16.dp,
                        start = 16.dp,
                        end = 16.dp,
                        bottom = 12.dp
                    )
            ) {
                Text(
                    text = L("学业", "Academics"),
                    style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-0.6).sp),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            // 独立悬浮的胶囊液态玻璃切换器，顶部圆角由拱桥遮罩精确包裹
            LiquidGlassSegmentedControl(
                options = listOf(0 to L("成绩单", "Grades"), 1 to L("考试日程", "Exams")),
                selected = activeTab,
                onSelect = onSubTabChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                    .onSizeChanged { pillHeightPx = it.height },
                liquidGlass = true,
                itemDecoration = { tab ->
                    if (tab == activeTab) {
                        Modifier.guideHighlight(if (tab == 0) GuidePage.SCORES else GuidePage.EXAMS, pointer = false)
                    } else Modifier
                }
            )
        }
    }
}
