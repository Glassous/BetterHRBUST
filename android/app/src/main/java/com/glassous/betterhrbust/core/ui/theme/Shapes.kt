package com.glassous.betterhrbust.core.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Shapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * MD3E 的 8 档圆角令牌（M3 的 5 档 + Expressive 新增 3 档）。
 *
 * 组件优先取 `MaterialTheme.shapes.*`；只有跨页面复用的自定义容器才引用
 * [AppShapes]，避免各处硬编码圆角导致形状语言不统一。
 */
internal val LocalRadiusScale = androidx.compose.runtime.compositionLocalOf { 1f }

internal fun themeShapes(scale: Float) = Shapes(
    extraSmall = RoundedCornerShape(4.dp * scale),
    small = RoundedCornerShape(8.dp * scale),
    medium = RoundedCornerShape(12.dp * scale),
    large = RoundedCornerShape(16.dp * scale),
    extraLarge = RoundedCornerShape(28.dp * scale),
    largeIncreased = RoundedCornerShape(20.dp * scale),
    extraLargeIncreased = RoundedCornerShape(32.dp * scale),
    extraExtraLarge = RoundedCornerShape(48.dp * scale)
)

/** 全应用统一的圆角与有机几何形状令牌（收敛到 MD3E 形状刻度）。 */
object AppShapes {
    /** 页面级卡片 / 分组卡片：extraLarge（28dp）。 */
    val Card: RoundedCornerShape @Composable get() = RoundedCornerShape(28.dp * LocalRadiusScale.current)

    /** 瀑布流 / Bento 双列卡片：24dp，在半宽容器中更舒展不过圆。 */
    val BentoCard: RoundedCornerShape @Composable get() = RoundedCornerShape(24.dp * LocalRadiusScale.current)

    /** 卡片内的次级容器、列表条目：large（16dp）。 */
    val InnerCard: RoundedCornerShape @Composable get() = RoundedCornerShape(16.dp * LocalRadiusScale.current)

    /** 卡片内紧凑数据标签 / 徽章：10dp。 */
    val BentoTag: RoundedCornerShape @Composable get() = RoundedCornerShape(10.dp * LocalRadiusScale.current)

    /** Hero / 统计大卡：extraLargeIncreased（32dp），承担页面的形状强调。 */
    val Hero: RoundedCornerShape @Composable get() = RoundedCornerShape(32.dp * LocalRadiusScale.current)

    /** 悬浮卡片式 BottomSheet 默认上下不对称圆角基准（顶部 26dp / 底部 38dp）。 */
    val Sheet: RoundedCornerShape @Composable get() = RoundedCornerShape(
        topStart = 26.dp * LocalRadiusScale.current,
        topEnd = 26.dp * LocalRadiusScale.current,
        bottomStart = 38.dp * LocalRadiusScale.current,
        bottomEnd = 38.dp * LocalRadiusScale.current
    )

    /** 设置行 / 快捷入口的图标底板：large（16dp）。 */
    val IconTile: RoundedCornerShape @Composable get() = RoundedCornerShape(16.dp * LocalRadiusScale.current)

    /** 胶囊：按钮、分段控件、徽标。 */
    val Pill: Shape = CircleShape

    /** MD3E 有机形状：9 瓣曲奇，适合头像与高光徽章。 */
    val CookieBadge: Shape
        @Composable get() = MaterialShapes.Cookie9Sided.toShape()

    /** MD3E 有机形状：柔和星芒，适合卡片角落装饰底纹与周次强调。 */
    val SoftBurst: Shape
        @Composable get() = MaterialShapes.SoftBurst.toShape()

    /** MD3E 有机形状：四叶草，适合完成/空态与轻松状态徽标。 */
    val Clover: Shape
        @Composable get() = MaterialShapes.Clover4Leaf.toShape()

    /** MD3E 有机形状：拱形，适合学分/建筑类工具底板。 */
    val Arch: Shape
        @Composable get() = MaterialShapes.Arch.toShape()
}
