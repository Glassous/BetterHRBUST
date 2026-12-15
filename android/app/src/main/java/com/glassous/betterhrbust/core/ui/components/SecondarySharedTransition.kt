package com.glassous.betterhrbust.core.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.ui.theme.AppMotion

/**
 * 次级页面共享元素来源标识：每个可展开为次级页面的入口卡片 / 列表行 / 按钮对应独立枚举项。
 *
 * 双入口页面（如教学评价、资料查找同时存在于「概览」和「我的」两页）按来源区分键，
 * 因为 `HorizontalPager(beyondViewportPageCount = 3)` 会同时保活所有一级页，
 * 独立键可避免同名共享键冲突，并保证从哪张卡片进就飞回哪张卡片。
 *
 * @param containerKey 容器共享键（卡片/按钮 ↔ 次级页面 [SecondaryPageSurface]）
 * @param titleKey 标题共享键（卡片标题 ↔ [FixedPageTopBar] 标题）；为 null 表示仅共享容器
 * @param cornerRadius 入口容器的原始圆角半径，供共享裁剪参考
 */
enum class SecondarySharedOrigin(
    val containerKey: String,
    val titleKey: String?,
    val cornerRadius: Dp,
    val scaleOriginContent: Boolean = true
) {
    DASHBOARD_CLASSROOMS("card_dash_classrooms", "title_dash_classrooms", 24.dp),
    DASHBOARD_PROGRAM("card_dash_program", "title_dash_program", 24.dp),
    DASHBOARD_TEACHING_PROCESS("card_dash_teaching_process", "title_dash_teaching_process", 24.dp),
    DASHBOARD_COURSES("card_dash_courses", "title_dash_courses", 16.dp),
    DASHBOARD_EVALUATION("card_dash_evaluation", "title_dash_evaluation", 16.dp),
    DASHBOARD_RESOURCES("card_dash_resources", "title_dash_resources", 16.dp),
    DASHBOARD_PORTAL("card_dash_portal", "title_dash_portal", 24.dp),
    DASHBOARD_COURSE_LIBRARY("card_dash_course_library", "title_dash_course_library", 16.dp),
    DASHBOARD_NEKOHUB("card_dash_nekohub", null, 24.dp),
    DASHBOARD_CAMPUS_SERVICES("card_dash_campus_services", "title_dash_campus_services", 24.dp),
    MINE_PROFILE("card_mine_profile", null, 32.dp),
    MINE_EVALUATION("card_mine_evaluation", "title_mine_evaluation", 16.dp),
    MINE_RESOURCES("card_mine_resources", "title_mine_resources", 16.dp),
    MINE_PORTAL_FILES("card_mine_portal_files", "title_mine_portal_files", 16.dp),
    /** 我的页「教务通知」卡片 → 门户全部公告（与「教务动态」入口区分键，避免同一目标页共享键冲突） */
    MINE_NOTICES("card_mine_notices", "title_mine_notices", 28.dp),
    MINE_SOURCE_SITE("card_mine_source_site", "title_mine_source_site", 16.dp),
    MINE_NATIVE_ENTRIES("card_mine_native_entries", "title_mine_native_entries", 16.dp),
    MINE_FEEDBACK("card_mine_feedback", "title_mine_feedback", 16.dp),
    MINE_OPEN_SOURCE("card_mine_open_source", "title_mine_open_source", 16.dp),
    MINE_WIDGET_STYLE("card_mine_widget_style", "title_mine_widget_style", 16.dp),
    DOCK_NOTICE_IMPORT("card_dock_notice_import", null, 28.dp, scaleOriginContent = false),

    /** 三级页面：全部公告 / 全部教学新闻，标题与二级分区标题共享 */
    PORTAL_NOTICES_ALL("card_portal_notices_all", "title_portal_notices_all", 16.dp),
    PORTAL_NEWS_ALL("card_portal_news_all", "title_portal_news_all", 16.dp),

    /** 三级页面：教务原生功能入口 → 内置 Web 容器 */
    NATIVE_ENTRY_SOURCE_SITE("card_native_source_site", "title_native_source_site", 28.dp),
    NATIVE_ENTRY_COURSE("card_native_course", "title_native_course", 28.dp),
    NATIVE_ENTRY_EXAM("card_native_exam", "title_native_exam", 28.dp),
    NATIVE_ENTRY_RETAKE("card_native_retake", "title_native_retake", 28.dp),
    NATIVE_ENTRY_PASSWORD("card_native_password", "title_native_password", 28.dp),

    /** 三级页面：校园服务入口 → 内置 Web 容器 */
    CAMPUS_SERVICE_OFFICIAL("card_campus_official", "title_campus_official", 28.dp),
    CAMPUS_SERVICE_EHALL("card_campus_ehall", "title_campus_ehall", 28.dp),
    CAMPUS_SERVICE_FACULTY("card_campus_faculty", "title_campus_faculty", 28.dp),
    CAMPUS_SERVICE_LIB("card_campus_lib", "title_campus_lib", 28.dp),

    /** 二级页面：已结束考试与全部考试筛选 */
    EXAM_HISTORY("card_exam_history", "title_exam_history", 24.dp)
}

/** 顶层 [androidx.compose.animation.SharedTransitionLayout] 提供的共享作用域。 */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/**
 * 以稳定 State 暴露当前次级页面栈中所有已打开页面的共享来源集合，供 [SharedCardOriginContainer]
 * 配合 `derivedStateOf` 做按源精准订阅：
 * - 打开/关闭某一个二级或三级页面时，仅对应那 1 个入口卡片重组，其余常驻卡片 0 重组；
 * - 三级页面压栈/出栈期间，一级页面对应二级页的来源始终保留在集合中，避免一级页卡片误翻回可见并触发幽灵转场。
 */
val LocalSecondaryActiveOriginsState = staticCompositionLocalOf<State<Set<SecondarySharedOrigin>>> {
    mutableStateOf(emptySet())
}

/**
 * 当前次级页面实例自身绑定的共享来源：
 * 在关闭退出动画期间 [LocalSecondaryActiveOriginsState] 已移除该来源以触发入口卡片回显，
 * 而次级页面内部（如 [FixedPageTopBar]）仍需读取自身来源以完成反向共享收折。
 */
val LocalSecondaryPageOrigin = compositionLocalOf<SecondarySharedOrigin?> { null }

/** 当前次级页面转场对应的 [AnimatedVisibilityScope]，供 [FixedPageTopBar] 自动接入标题共享。 */
val LocalSecondaryAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * 返回收尾阶段因下层开始滑动而主动脱离 `sharedBounds` 接管的单个来源：
 * 仅当 `value == origin` 时，该入口卡片与对应退场页脱离共享边界，绝不影响其余卡片的坐标缓存。
 */
val LocalSuppressedReturnOriginState = staticCompositionLocalOf<State<SecondarySharedOrigin?>> {
    mutableStateOf(null)
}

/**
 * 当前组合子树所在的次级宿主层级深度：
 * - `0`：主页（一级页）内的入口卡片；
 * - `1`：二级页内的入口卡片（打开三级页）；
 * 用于按层级递增 `zIndexInOverlay`，防止多层连续转场时高一层级元素被低一层级不透明背景遮挡。
 */
val LocalSecondaryHostDepth = compositionLocalOf { 0 }

/** 单个宿主层级在 `SharedTransitionLayout` 叠加层中占用的 zIndex 步长。 */
internal const val SecondaryOverlayZStep = 10f

/**
 * 二级页面内部打开下级页面（三级）的能力。
 *
 * 由宿主（`MainPagerWithSecondaryHost`）提供：
 * - [push] 压栈，返回时回到当前页；
 * - [replace] 替换栈顶（同层级互跳，如「教务动态」↔「教务资料」）；
 * - [pop] 关闭栈顶。
 */
@Stable
class SecondaryPageNavigator(
    val push: (route: Any, origin: SecondarySharedOrigin?) -> Unit,
    val replace: (route: Any, origin: SecondarySharedOrigin?) -> Unit,
    val replaceTop: (route: Any, origin: SecondarySharedOrigin?) -> Unit = replace,
    val pop: () -> Unit
)

val LocalSecondaryPageNavigator = compositionLocalOf<SecondaryPageNavigator?> { null }

/**
 * 入口卡片 / 行 / 按钮的共享元素包装容器：
 * - 未打开时（`origin !in activeOrigins`）：渲染真实内容并挂载容器与标题的 `sharedBounds`；
 * - 已打开时（`origin in activeOrigins`）：在原位渲染等尺寸透明占位，避免瀑布流或列表重排抖动，
 *   并在预测性返回拖拽时于下层自然露出对应卡槽；松手关闭时与次级页面无缝配对飞回。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SharedCardOriginContainer(
    origin: SecondarySharedOrigin,
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable (titleModifier: Modifier) -> Unit
) {
    val sharedScope = LocalSharedTransitionScope.current
    val activeOriginsState = LocalSecondaryActiveOriginsState.current
    val suppressedReturnOriginState = LocalSuppressedReturnOriginState.current
    val hostDepth = LocalSecondaryHostDepth.current

    if (sharedScope == null) {
        Box(modifier = modifier) {
            content(Modifier)
        }
        return
    }

    val isOpened by remember(origin, activeOriginsState) {
        derivedStateOf { origin in activeOriginsState.value }
    }
    val suppressShared by remember(origin, suppressedReturnOriginState) {
        derivedStateOf { suppressedReturnOriginState.value == origin }
    }
    val zBase = hostDepth * SecondaryOverlayZStep

    AnimatedContent(
        targetState = isOpened,
        transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
        modifier = modifier,
        label = "sharedCardOrigin_${origin.name}"
    ) { opened ->
        if (opened) {
            // 保持与真实卡片完全一致的测量尺寸，避免打开 / 返回时网格发生位移
            Box(modifier = Modifier.alpha(0f)) {
                content(Modifier)
            }
        } else {
            with(sharedScope) {
                val overlayClip = remember(shape) { OverlayClip(shape) }
                val containerModifier = if (suppressShared) {
                    Modifier
                } else if (!origin.scaleOriginContent) {
                    // 图标型入口（如底栏 AI 圆形插画按钮）：
                    // 保留与目标页的共享边界展开/收折轨迹，但源图标始终保持 1.0x 原尺寸不放大，
                    // 展开时快速原位淡出、收起落位时柔和淡入，彻底避免小图标被拉伸成整屏巨图。
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = origin.containerKey),
                        animatedVisibilityScope = this@AnimatedContent,
                        enter = fadeIn(
                            animationSpec = tween(
                                durationMillis = 140,
                                delayMillis = 80,
                                easing = AppMotion.EmphasizedDecelerate
                            )
                        ),
                        exit = fadeOut(
                            animationSpec = tween(
                                durationMillis = 70,
                                easing = AppMotion.EmphasizedAccelerate
                            )
                        ),
                        boundsTransform = AppMotion.sharedBoundsTransform,
                        resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                            contentScale = ContentScale.None,
                            alignment = Alignment.Center
                        ),
                        clipInOverlayDuringTransition = overlayClip,
                        zIndexInOverlay = zBase
                    )
                } else {
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = origin.containerKey),
                        animatedVisibilityScope = this@AnimatedContent,
                        enter = fadeIn(animationSpec = AppMotion.sharedFadeInSpec),
                        exit = fadeOut(animationSpec = AppMotion.sharedFadeOutSpec),
                        boundsTransform = AppMotion.sharedBoundsTransform,
                        // 入口卡片必须用「整体缩放」而非「重新测量」：
                        // RemeasureToBounds 会把卡片内容按每一帧的动画 bounds 重新排版，
                        // 卡片（如含多行列表的公告卡）在收起过程中高度不足，末行被挤出后再出现，形成高度弹跳。
                        resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.TopStart
                        ),
                        clipInOverlayDuringTransition = overlayClip,
                        zIndexInOverlay = zBase
                    )
                }
                val titleModifier = if (!suppressShared && origin.titleKey != null) {
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = origin.titleKey),
                        animatedVisibilityScope = this@AnimatedContent,
                        enter = fadeIn(animationSpec = AppMotion.sharedFadeInSpec),
                        exit = fadeOut(animationSpec = AppMotion.sharedFadeOutSpec),
                        boundsTransform = AppMotion.sharedBoundsTransform,
                        resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.CenterStart
                        ),
                        zIndexInOverlay = zBase + 1f
                    )
                } else {
                    Modifier
                }

                Box(modifier = containerModifier) {
                    content(titleModifier)
                }
            }
        }
    }
}
