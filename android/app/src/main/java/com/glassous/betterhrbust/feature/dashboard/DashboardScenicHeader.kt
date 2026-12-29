package com.glassous.betterhrbust.feature.dashboard

import androidx.compose.animation.core.animateDpAsState
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.repeatOnLifecycle
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.glescompose.motion.GlesMotion
import com.glassous.betterhrbust.core.ui.theme.CourseColorPalette
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.glassous.betterhrbust.core.util.FestivalTheme
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlin.coroutines.coroutineContext

internal val LocalScenicStatusBar = staticCompositionLocalOf<MutableState<Boolean>?> { null }

private val dateFormat = DateTimeFormatter.ofPattern("M月d日  EEEE", Locale.CHINA)

@Composable
private fun sceneClock(active: Boolean): FloatState {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val seconds = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active, lifecycle) {
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val scale = coroutineContext[MotionDurationScale]
            var last = withFrameNanos { it }
            while (true) {
                val factor = scale?.scaleFactor ?: 1f
                if (factor == 0f) {
                    snapshotFlow { scale?.scaleFactor }.first { it != 0f }
                    last = withFrameNanos { it }
                }
                val now = withFrameNanos { it }
                if (factor > 0 && now - last >= 32_000_000L) {
                    seconds.floatValue += ((now - last).coerceAtMost(100_000_000L) / 1e9f) / factor
                    last = now
                }
            }
        }
    }
    return seconds
}

@Composable
internal fun DashboardScenicHeader(
    clock: LocalDateTime, festival: FestivalTheme?, greeting: String,
    gridState: LazyStaggeredGridState, isSelected: Boolean, spec: DashboardSceneSpec,
    cover: CoverMedia?, editor: CoverEditor?, controls: CoverControls, onOpen: () -> Unit,
    extraHeightDp: androidx.compose.ui.unit.Dp = 0.dp,
    powerSavingMode: Boolean = false,
    openEnabled: Boolean = true,
    isCustomizing: Boolean = false,
    showGreeting: Boolean = true,
    showCourses: Boolean = true,
    onRemoveGreeting: () -> Unit = {},
    onRemoveCourses: () -> Unit = {},
    courses: @Composable () -> Unit
) {
    val height = remember { mutableIntStateOf(0) }
    val progress = remember(gridState) {
        derivedStateOf {
            collapseFraction(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset, height.intValue)
        }
    }
    val visible by remember(progress) { derivedStateOf { progress.value < 1f } }
    val activeMedia = editor?.media ?: cover
    val isTransparentCover = activeMedia?.isTransparent == true
    val window = LocalConfiguration.current
    val insetHeader = window.screenWidthDp >= 600
    val scenicStatusBar = LocalScenicStatusBar.current
    val behindStatusBar by remember(progress, isTransparentCover) {
        derivedStateOf { !isTransparentCover && progress.value < .76f }
    }
    if (!insetHeader && isSelected && behindStatusBar && scenicStatusBar != null) {
        LifecycleResumeEffect(scenicStatusBar) {
            scenicStatusBar.value = true
            onPauseOrDispose { scenicStatusBar.value = false }
        }
    }
    val time = sceneClock(cover == null && spec.landscape.seed == null && visible && isSelected && spec.motionEnabled)
    val baseTarget = DashboardHeaderHeightDefaults.baseHeight(
        window.screenHeightDp, window.screenWidthDp >= 600
    ).dp
    val baseHeight by animateDpAsState(
        baseTarget, animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(), label = "dashboardBaseHeight"
    )
    val target = baseHeight + extraHeightDp
    val inset = if (insetHeader) 0.dp else LocalTopContentInset.current
    var textBottom by remember { mutableIntStateOf(0) }
    val ink = remember(spec) { sceneColors(spec) }
    val frame = controls.frame
    val effectiveCrop = editor?.crop ?: cover?.let { media ->
        val saved = media.crop
        val savedFrame = media.frame
        if (saved != null && savedFrame != null && frame.width > 0 && frame.height > 0) {
            saved.fitFrame(media.sourceSize, savedFrame, frame)
        } else null
    }
    val sampled = remember(cover, frame, effectiveCrop) {
        if (cover == null || frame.width == 0 || frame.height == 0) null
        else cover.firstFrame.courseBackground(
            frame,
            effectiveCrop ?: CoverCrop.centered(cover.sourceSize, frame)
        )
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> resumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val playing = isSelected && visible && resumed && !powerSavingMode
    val courseBase by animateColorAsState(sampled ?: ink.base, tween(320), label = "coverCourseBase")
    DisposableEffect(controls) {
        controls.progress = progress
        onDispose { controls.progress = null }
    }
    val pageBackground = MaterialTheme.colorScheme.background
    val headerContentColor = if (isTransparentCover) MaterialTheme.colorScheme.onBackground else Color.White
    CompositionLocalProvider(LocalContentColor provides headerContentColor) {
        val photoBackdrop = if (cover != null) rememberLayerBackdrop() else null
        Box(
            Modifier.fillMaxWidth()
                .padding(top = if (insetHeader) LocalTopContentInset.current + 12.dp else 0.dp)
                .layout { measurable, constraints ->
                // Only the first full-span item draws through both grid gutters.
                val gutter = if (insetHeader) 0 else DashboardHorizontalPadding.roundToPx()
                val child = measurable.measure(constraints.offset(horizontal = gutter * 2))
                layout(child.width - gutter * 2, child.height) { child.place(-gutter, 0) }
            }.onSizeChanged {
                height.intValue = it.height
                controls.frame = it
            }
                .graphicsLayer { alpha = progress.value.fade(.65f, 1f) }
                .clip(if (insetHeader) MaterialTheme.shapes.extraLarge else RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
                .background(if (isTransparentCover) Color.Transparent else courseBase)
        ) {
            if (activeMedia != null && photoBackdrop != null) {
                CoverMediaPhoto(
                    media = activeMedia,
                    base = courseBase,
                    modifier = Modifier.matchParentSize().layerBackdrop(photoBackdrop),
                    crop = effectiveCrop,
                    playing = playing,
                    playback = if (editor != null) controls.previewPlayback else activeMedia.playback,
                    degradeToStatic = powerSavingMode
                )
            }
            Column {
                Box(Modifier.fillMaxWidth().heightIn(min = (target - 116.dp).coerceAtLeast(160.dp))) {
                    if (cover == null && spec.landscape.seed != null) {
                        LandscapeArt(spec.landscape, spec.sky.darkness, Modifier.matchParentSize(), spec.sky.day)
                    } else if (cover == null) {
                        ScenicLandscape(spec, ink, festival, time, progress, height, textBottom, inset + 16.dp, Modifier.matchParentSize())
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(
                            start = 24.dp, top = inset + 16.dp, end = 24.dp,
                            bottom = if (festival == null && spec.vacation == null) 24.dp else 36.dp
                        )
                    ) {
                        val greetingStyle = if (cover == null || isTransparentCover) {
                            LocalTextStyle.current
                        } else with(LocalDensity.current) {
                            LocalTextStyle.current.copy(shadow = Shadow(
                                Color.Black.copy(alpha = .75f), Offset(0f, 1.dp.toPx()), 4.dp.toPx()
                            ))
                        }
                        Box(Modifier.weight(1f)) {
                            LaunchedEffect(showGreeting) {
                                if (!showGreeting) textBottom = 0
                            }
                            androidx.compose.animation.AnimatedVisibility(
                                visible = showGreeting,
                                enter = fadeIn(tween(220)) + scaleIn(
                                    initialScale = 0.90f,
                                    animationSpec = GlesMotion.springSnappy
                                ),
                                exit = fadeOut(tween(170)) + scaleOut(
                                    targetScale = 0.86f,
                                    animationSpec = tween(170)
                                )
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (isCustomizing) {
                                                // 使用 drawBehind 外扩绘制编辑框，完全不改变布局宽高，避免撑高顶部图片区域
                                                Modifier.drawBehind {
                                                    val outsetX = 10.dp.toPx()
                                                    val outsetY = 6.dp.toPx()
                                                    val corner = CornerRadius(20.dp.toPx())
                                                    val topLeft = Offset(-outsetX, -outsetY)
                                                    val frameSize = Size(size.width + outsetX * 2f, size.height + outsetY * 2f)
                                                    drawRoundRect(
                                                        color = Color.Black.copy(alpha = 0.14f),
                                                        topLeft = topLeft,
                                                        size = frameSize,
                                                        cornerRadius = corner
                                                    )
                                                    drawRoundRect(
                                                        color = Color.White.copy(alpha = 0.32f),
                                                        topLeft = topLeft,
                                                        size = frameSize,
                                                        cornerRadius = corner,
                                                        style = Stroke(width = 1.dp.toPx())
                                                    )
                                                }
                                            } else {
                                                Modifier
                                            }
                                        )
                                ) {
                                    ProvideTextStyle(greetingStyle) {
                                        HeaderGreeting(
                                            clock, festival, greeting, progress,
                                            Modifier.fillMaxWidth().onSizeChanged { textBottom = it.height }
                                        )
                                    }
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = isCustomizing,
                                        enter = fadeIn(tween(180)) + scaleIn(
                                            initialScale = 0.65f,
                                            animationSpec = GlesMotion.springSnappy
                                        ),
                                        exit = fadeOut(tween(130)) + scaleOut(
                                            targetScale = 0.65f,
                                            animationSpec = tween(130)
                                        ),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 6.dp, y = (-4).dp)
                                    ) {
                                        DashboardRemoveCornerButton(
                                            contentDescription = "移除顶部概览文字",
                                            onClick = onRemoveGreeting
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Spacer(Modifier.size(96.dp, 48.dp).onGloballyPositioned {
                            controls.anchor = it.positionInRoot()
                        })
                    }
                }
                AnimatedVisibility(
                    visible = showCourses,
                    enter = expandVertically(spring(dampingRatio = 0.78f, stiffness = 360f)) +
                        fadeIn(tween(220)) +
                        scaleIn(initialScale = 0.94f, animationSpec = GlesMotion.springSnappy),
                    exit = shrinkVertically(spring(dampingRatio = 0.84f, stiffness = 400f)) +
                        fadeOut(tween(170)) +
                        scaleOut(targetScale = 0.90f, animationSpec = tween(170))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = openEnabled, onClickLabel = "打开课表", onClick = onOpen)
                    ) {
                        if (photoBackdrop != null) {
                            CourseGlass(
                                backdrop = photoBackdrop,
                                base = if (isTransparentCover) pageBackground else courseBase,
                                modifier = Modifier.matchParentSize(),
                                alpha = { progress.value.fade(.70f, 1f) },
                                transparentCover = isTransparentCover
                            )
                        }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .graphicsLayer { alpha = progress.value.fade(.70f, 1f) }
                                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
                                .heightIn(min = 92.dp)
                                .then(
                                    if (isCustomizing) {
                                        // 保持与非自定义态完全一致的边距与高度，通过 drawBehind 外扩绘制编辑框
                                        Modifier.drawBehind {
                                            val outsetX = 12.dp.toPx()
                                            val outsetY = 8.dp.toPx()
                                            val corner = CornerRadius(24.dp.toPx())
                                            val topLeft = Offset(-outsetX, -outsetY)
                                            val frameSize = Size(size.width + outsetX * 2f, size.height + outsetY * 2f)
                                            drawRoundRect(
                                                color = Color.Black.copy(alpha = 0.14f),
                                                topLeft = topLeft,
                                                size = frameSize,
                                                cornerRadius = corner
                                            )
                                            drawRoundRect(
                                                color = Color.White.copy(alpha = 0.32f),
                                                topLeft = topLeft,
                                                size = frameSize,
                                                cornerRadius = corner,
                                                style = Stroke(width = 1.dp.toPx())
                                            )
                                        }
                                    } else {
                                        Modifier
                                    }
                                ),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            courses()
                            androidx.compose.animation.AnimatedVisibility(
                                visible = isCustomizing,
                                enter = fadeIn(tween(180)) + scaleIn(
                                    initialScale = 0.65f,
                                    animationSpec = GlesMotion.springSnappy
                                ),
                                exit = fadeOut(tween(130)) + scaleOut(
                                    targetScale = 0.65f,
                                    animationSpec = tween(130)
                                ),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 8.dp, y = (-4).dp)
                            ) {
                                DashboardRemoveCornerButton(
                                    contentDescription = "移除课程表预告",
                                    onClick = onRemoveCourses
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HeaderGreeting(
    clock: LocalDateTime, festival: FestivalTheme?, greeting: String, progress: State<Float>, modifier: Modifier
) {
    val subColor = LocalContentColor.current.copy(alpha = .82f)
    Column(modifier) {
        Text(
            festival?.subtitle?.replace("，祝你", "，\n祝你") ?: greeting, color = subColor,
            fontSize = if (festival == null) 16.sp else 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.graphicsLayer { alpha = progress.value.fade(0f, .20f) }
        )
        Text(
            festival?.id?.label ?: "概览", fontSize = 36.sp, lineHeight = 45.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.graphicsLayer { alpha = progress.value.fade(.15f, .45f) }
        )
        Text(
            dateFormat.format(clock), fontSize = 15.sp, lineHeight = 22.sp,
            fontWeight = FontWeight.Medium, color = subColor,
            modifier = Modifier.graphicsLayer { alpha = progress.value.fade(0f, .20f) }
        )
    }
}

@Composable
internal fun DashboardCourseContent(
    upcomingPlan: DashboardUpcomingPlan?,
    ready: Boolean,
    vacation: Boolean,
    finished: Boolean,
    exams: Boolean,
    winterHoliday: Boolean
) {
    val subColor = LocalContentColor.current.copy(alpha = .82f)
    val isDarkSurface = LocalContentColor.current == Color.White || LocalDarkTheme.current
    val entries = upcomingPlan?.courses.orEmpty()
    if (!ready || entries.isEmpty()) {
        val (title, hint) = when {
            !ready -> "正在加载今日课程…" to ""
            (vacation || finished) && !exams -> "假期快乐" to if (winterHoliday) "去享受寒假吧" else "去享受暑假吧"
            vacation -> "假期快乐" to "当前不在教学周内，好好休息"
            finished -> "假期快乐" to "本学期课程已全部结束，祝你假期快乐！"
            else -> "今日课程已全部结束" to "放松一下，或提前浏览本周课表"
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
                if (hint.isNotBlank()) Text(hint, fontSize = 14.sp, color = subColor)
            }
            if (ready) Pill("看课表")
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
        return
    }
    val next = entries.first()
    val key = CourseColorPalette.keyOf(next.courseName, next.courseSeq, next.courseId, next.id)
    val accent = CourseColorPalette.cardColors(key, dark = isDarkSurface).accent
    val tag = when {
        next.isExam -> "考试"
        next.isCustomCourse -> if (next.customCategory == "lab") "实验" else "自定"
        next.isRescheduled -> "调课"
        else -> null
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                upcomingPlan!!.headerPrefix() + " · " + next.customTimeText.ifBlank { next.sectionLabel },
                Modifier.weight(1f), fontSize = 14.sp, color = subColor
            )
            Pill(upcomingPlan.pillLabel())
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.size(3.dp, 21.dp).background(accent, CircleShape))
            Text(next.courseName, Modifier.weight(1f), fontSize = 24.sp, lineHeight = 30.sp,
                fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (tag != null) Pill(tag)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(Icons.Outlined.Place, null, Modifier.size(16.dp), tint = subColor)
            Text(next.location.ifBlank { "地点待定" }, Modifier.weight(2f, false), color = subColor, fontSize = 14.sp)
            if (next.teacher.isNotBlank()) {
                Icon(Icons.Outlined.Person, null, Modifier.size(16.dp), tint = subColor)
                Text(next.teacher, Modifier.weight(1f, false), color = subColor, fontSize = 14.sp)
            }
        }
        if (entries.size > 1) HorizontalDivider(Modifier.padding(vertical = 4.dp), color = LocalContentColor.current.copy(.15f))
        entries.drop(1).take(2).forEach { item ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(item.customTimeText.ifBlank { item.sectionLabel }, item.courseName, item.location)
                    .forEachIndexed { i, text ->
                        Text(text, Modifier.weight(if (i == 1) 2f else 1.2f),
                            color = subColor, fontSize = 13.sp, lineHeight = 18.sp,
                            textAlign = if (i == 2) TextAlign.End else TextAlign.Start,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
            }
        }
        if (entries.size > 3) Text("还有 ${entries.size - 3} 节课程 · 点击查看完整课表", fontSize = 13.sp, color = subColor)
    }
}

@Composable
private fun Pill(label: String) {
    Text(label, Modifier.background(LocalContentColor.current.copy(.14f), CircleShape).padding(horizontal = 10.dp, vertical = 3.dp),
        fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
}
