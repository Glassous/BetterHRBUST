package com.glassous.betterhrbust.feature.dashboard

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.repeatOnLifecycle
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.ui.LocalTopContentInset
import com.glassous.betterhrbust.core.ui.theme.CourseColorPalette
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
private val mist = Color.White.copy(alpha = .86f)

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
    cover: Bitmap?, editor: CoverEditor?, controls: CoverControls, onOpen: () -> Unit,
    extraHeightDp: androidx.compose.ui.unit.Dp = 0.dp,
    openEnabled: Boolean = true,
    courses: @Composable () -> Unit
) {
    val height = remember { mutableIntStateOf(0) }
    val progress = remember(gridState) {
        derivedStateOf {
            collapseFraction(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset, height.intValue)
        }
    }
    val visible by remember(progress) { derivedStateOf { progress.value < 1f } }
    val scenicStatusBar = LocalScenicStatusBar.current
    val behindStatusBar by remember(progress) { derivedStateOf { progress.value < .76f } }
    if (isSelected && behindStatusBar && scenicStatusBar != null) {
        LifecycleResumeEffect(scenicStatusBar) {
            scenicStatusBar.value = true
            onPauseOrDispose { scenicStatusBar.value = false }
        }
    }
    val time = sceneClock(cover == null && visible && isSelected && spec.motionEnabled)
    val baseTarget = (LocalConfiguration.current.screenHeightDp * .6f).dp.coerceAtLeast(320.dp)
    val target = baseTarget + extraHeightDp
    val inset = LocalTopContentInset.current
    var textBottom by remember { mutableIntStateOf(0) }
    val ink = remember(spec) { sceneColors(spec) }
    val frame = controls.frame
    val crop = editor?.crop
    val sampled = remember(cover, frame, crop) {
        if (cover == null || frame.width == 0 || frame.height == 0) null
        else cover.courseBackground(frame, crop ?: CoverCrop.centered(cover.dimensions, frame))
    }
    val courseBase by animateColorAsState(sampled ?: ink.base, tween(320), label = "coverCourseBase")
    DisposableEffect(controls) {
        controls.progress = progress
        onDispose { controls.progress = null }
    }
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        val photoBackdrop = if (cover != null) rememberLayerBackdrop() else null
        Box(
            Modifier.fillMaxWidth().layout { measurable, constraints ->
                // Only the first full-span item draws through both grid gutters.
                val gutter = DashboardHorizontalPadding.roundToPx()
                val child = measurable.measure(constraints.offset(horizontal = gutter * 2))
                layout(child.width - gutter * 2, child.height) { child.place(-gutter, 0) }
            }.onSizeChanged {
                height.intValue = it.height
                controls.frame = it
            }
                .graphicsLayer { alpha = progress.value.fade(.65f, 1f) }
                .clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
                .background(courseBase)
        ) {
            if (cover != null && photoBackdrop != null) {
                CoverPhoto(cover, courseBase, Modifier.matchParentSize().layerBackdrop(photoBackdrop), crop)
            }
            Column {
                Box(Modifier.fillMaxWidth().heightIn(min = target - 116.dp)) {
                    if (cover == null) {
                        ScenicLandscape(spec, ink, festival, time, progress, height, textBottom, inset + 16.dp, Modifier.matchParentSize())
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(
                            start = 24.dp, top = inset + 16.dp, end = 24.dp,
                            bottom = if (festival == null && spec.vacation == null) 74.dp else 100.dp
                        )
                    ) {
                        val greetingStyle = if (cover == null) LocalTextStyle.current else with(LocalDensity.current) {
                            LocalTextStyle.current.copy(shadow = Shadow(
                                Color.Black.copy(alpha = .75f), Offset(0f, 1.dp.toPx()), 4.dp.toPx()
                            ))
                        }
                        ProvideTextStyle(greetingStyle) {
                            HeaderGreeting(clock, festival, greeting, progress,
                                Modifier.weight(1f).onSizeChanged { textBottom = it.height })
                        }
                        Spacer(Modifier.width(8.dp))
                        Spacer(Modifier.size(96.dp, 48.dp).onGloballyPositioned {
                            controls.anchor = it.positionInRoot()
                        })
                    }
                }
                Box(Modifier.fillMaxWidth().graphicsLayer { alpha = progress.value.fade(.70f, 1f) }
                    .clickable(enabled = openEnabled, onClickLabel = "打开课表", onClick = onOpen)
                ) {
                    if (photoBackdrop != null) {
                        CourseGlass(photoBackdrop, courseBase, Modifier.matchParentSize())
                    }
                    Box(
                        Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
                            .heightIn(min = 92.dp), contentAlignment = Alignment.CenterStart
                    ) { courses() }
                }
            }
        }
    }
}

@Composable
internal fun HeaderGreeting(
    clock: LocalDateTime, festival: FestivalTheme?, greeting: String, progress: State<Float>, modifier: Modifier
) {
    Column(modifier) {
        Text(
            festival?.subtitle?.replace("，祝你", "，\n祝你") ?: greeting, color = mist,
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
            fontWeight = FontWeight.Medium, color = mist,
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
                if (hint.isNotBlank()) Text(hint, fontSize = 14.sp, color = mist)
            }
            if (ready) Pill("看课表")
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
        return
    }
    val next = entries.first()
    val key = CourseColorPalette.keyOf(next.courseName, next.courseSeq, next.courseId, next.id)
    val accent = CourseColorPalette.cardColors(key, dark = true).accent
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
                Modifier.weight(1f), fontSize = 14.sp, color = mist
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
            Icon(Icons.Outlined.Place, null, Modifier.size(16.dp), tint = mist)
            Text(next.location.ifBlank { "地点待定" }, Modifier.weight(2f, false), color = mist, fontSize = 14.sp)
            if (next.teacher.isNotBlank()) {
                Icon(Icons.Outlined.Person, null, Modifier.size(16.dp), tint = mist)
                Text(next.teacher, Modifier.weight(1f, false), color = mist, fontSize = 14.sp)
            }
        }
        if (entries.size > 1) HorizontalDivider(Modifier.padding(vertical = 4.dp), color = Color.White.copy(.15f))
        entries.drop(1).take(2).forEach { item ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(item.customTimeText.ifBlank { item.sectionLabel }, item.courseName, item.location)
                    .forEachIndexed { i, text ->
                        Text(text, Modifier.weight(if (i == 1) 2f else 1.2f),
                            color = mist, fontSize = 13.sp, lineHeight = 18.sp,
                            textAlign = if (i == 2) TextAlign.End else TextAlign.Start,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
            }
        }
        if (entries.size > 3) Text("还有 ${entries.size - 3} 节课程 · 点击查看完整课表", fontSize = 13.sp, color = mist)
    }
}

@Composable
private fun Pill(label: String) {
    Text(label, Modifier.background(Color.White.copy(.14f), CircleShape).padding(horizontal = 10.dp, vertical = 3.dp),
        fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
}
