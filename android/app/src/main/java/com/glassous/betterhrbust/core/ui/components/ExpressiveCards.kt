package com.glassous.betterhrbust.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.glassous.glescompose.glass.SheetGlassSurface
import com.glassous.glescompose.motion.pressClickable

/**
 * MD3E 色彩表面分层卡片（无生硬 1dp 灰边框）。
 *
 * 浅色模式下以干净的 `surfaceContainerLowest`（纯白）悬浮于冷白页面底色之上；
 * 深色模式下使用 `surfaceContainer` 与深炭底色形成清晰层次。
 * 传入 [onClick] 时自动叠加 [pressClickable] 的弹性按压反馈。
 */
@Composable
fun TonalSurfaceCard(
    modifier: Modifier = Modifier,
    shape: Shape = AppShapes.BentoCard,
    containerColor: Color = defaultTonalCardColor(),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    pressedScale: Float = 0.972f,
    content: @Composable ColumnScope.() -> Unit
) {
    val interactiveModifier = if (onClick != null) {
        modifier
            .clip(shape)
            .pressClickable(pressedScale = pressedScale, onClick = onClick)
    } else {
        modifier
    }

    SheetGlassSurface(
        modifier = interactiveModifier,
        shape = shape,
        color = containerColor,
        contentColor = contentColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content
        )
    }
}

/**
 * 带有机几何角落底纹的 MD3E 强调 Bento 卡片。
 *
 * 适合概览页、学业页、我的页的高光信息卡（GPA、周次、考试倒计时、个人头卡等），
 * 通过半裁切的 [MaterialShapes] 装饰层打破传统矩形卡片的呆板感。
 */
@Composable
fun BentoAccentCard(
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    shape: Shape = AppShapes.BentoCard,
    decorShape: Shape? = null,
    decorColor: Color = contentColor.copy(alpha = 0.08f),
    decorSize: Dp = 88.dp,
    decorAlignment: Alignment = Alignment.TopEnd,
    decorOffsetX: Dp = 20.dp,
    decorOffsetY: Dp = (-18).dp,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    pressedScale: Float = 0.972f,
    content: @Composable BoxScope.() -> Unit
) {
    val interactiveModifier = if (onClick != null) {
        modifier
            .clip(shape)
            .pressClickable(pressedScale = pressedScale, onClick = onClick)
    } else {
        modifier
    }

    SheetGlassSurface(
        modifier = interactiveModifier,
        shape = shape,
        color = containerColor,
        contentColor = contentColor
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (decorShape != null) {
                // 装饰底纹只作背景：外层 matchParentSize 不参与测量，卡片高度完全由内容决定；
                // requiredSize 保证底纹仍按 decorSize 溢出后被卡片形状裁切。
                // 若让底纹直接参与测量，内容较少的卡片会被撑高，内容贴顶导致上下内边距不等。
                Box(modifier = Modifier.matchParentSize()) {
                    Box(
                        modifier = Modifier
                            .align(decorAlignment)
                            .offset(x = decorOffsetX, y = decorOffsetY)
                            .requiredSize(decorSize)
                            .clip(decorShape)
                            .background(decorColor)
                    )
                }
            }
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(contentPadding),
                    content = content
                )
            }
        }
    }
}

/**
 * 使用 MD3E 有机几何形状（如 Cookie9Sided / Clover4Leaf / Arch）作为底板的图标徽章。
 */
@Composable
fun OrganicIconBadge(
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    shape: Shape = AppShapes.CookieBadge,
    size: Dp = 42.dp,
    iconSize: Dp = 20.dp,
    contentDescription: String? = null
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * 紧凑数据胶囊标签：用于卡片内次级数值、状态徽标或元数据。
 */
@Composable
fun MetricPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    shape: Shape = AppShapes.Pill,
    leadingIcon: ImageVector? = null
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = containerColor,
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .size(13.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** 返回适配深浅色主题的默认 Tonal 卡片底色。 */
@Composable
fun defaultTonalCardColor(): Color =
    if (LocalDarkTheme.current) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
