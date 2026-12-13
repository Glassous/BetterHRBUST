package com.glassous.betterhrbust.feature.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.glassous.betterhrbust.core.ui.components.LocalLiquidGlassEnabled
import com.glassous.betterhrbust.core.ui.theme.CourseColorPalette
import com.glassous.betterhrbust.core.util.DebugWinterSnowMock
import com.glassous.betterhrbust.core.util.FestivalTheme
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
    gridState: LazyStaggeredGridState, isSelected: Boolean, isDark: Boolean,
    isSyncing: Boolean, onSync: () -> Unit, onOpen: () -> Unit,
    courses: @Composable () -> Unit
) {
    val spec = sceneFor(clock, festival?.id, DebugWinterSnowMock.mode, isDark, LocalLiquidGlassEnabled.current)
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
    val time = sceneClock(visible && isSelected && spec.motionEnabled)
    val target = (LocalConfiguration.current.screenHeightDp * .6f).dp.coerceAtLeast(320.dp)
    val inset = LocalTopContentInset.current
    val ink = remember(spec) { sceneColors(spec) }
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Column(
            Modifier.fillMaxWidth().layout { measurable, constraints ->
                // Only the first full-span item draws through both grid gutters.
                val gutter = DashboardHorizontalPadding.roundToPx()
                val child = measurable.measure(constraints.offset(horizontal = gutter * 2))
                layout(child.width - gutter * 2, child.height) { child.place(-gutter, 0) }
            }.onSizeChanged { height.intValue = it.height }
                .graphicsLayer { alpha = progress.value.fade(.65f, 1f) }
                .clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
                .background(ink.base)
        ) {
            Box(Modifier.fillMaxWidth().heightIn(min = target - 116.dp)) {
                ScenicLandscape(spec, ink, festival, time, progress, height, Modifier.matchParentSize())
                Row(
                    Modifier.fillMaxWidth().padding(
                        start = 24.dp, top = inset + 16.dp, end = 24.dp,
                        bottom = if (festival == null) 74.dp else 100.dp
                    )
                ) {
                    Column(Modifier.weight(1f)) {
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
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = onSync, enabled = !isSyncing,
                        modifier = Modifier.size(48.dp).graphicsLayer { alpha = progress.value.fade(0f, .20f) }
                            .background(Color(0x550C182B), CircleShape)
                    ) {
                        if (isSyncing) LoadingIndicator(
                            Modifier.size(22.dp).semantics { contentDescription = "正在同步教务数据" },
                            color = Color.White
                        ) else Icon(Icons.Default.Refresh, "同步教务数据", tint = Color.White)
                    }
                }
            }
            Box(Modifier.fillMaxWidth().graphicsLayer { alpha = progress.value.fade(.70f, 1f) }
                .clickable(onClickLabel = "打开课表", onClick = onOpen)
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
                .heightIn(min = 92.dp), contentAlignment = Alignment.CenterStart) {
                courses()
            }
        }
    }
}

@Composable
internal fun DashboardCourseContent(
    today: List<TimetableCell>, tomorrow: List<TimetableCell>, ready: Boolean, vacation: Boolean,
    finished: Boolean, nextWeek: Int?, exams: Boolean, winterHoliday: Boolean
) {
    val weekDone = nextWeek != null && !vacation && !finished
    val preview = today.isEmpty() && !vacation && !finished && !weekDone && tomorrow.isNotEmpty()
    val entries = if (preview) tomorrow else today
    if (!ready || entries.isEmpty()) {
        val (title, hint) = when {
            !ready -> "正在加载今日课程…" to ""
            (vacation || finished) && !exams -> "假期快乐" to if (winterHoliday) "去享受寒假吧" else "去享受暑假吧"
            vacation -> "假期快乐" to "当前不在教学周内，好好休息"
            finished -> "假期快乐" to "本学期课程已全部结束，祝你假期快乐！"
            weekDone -> "本周课程已全部结束" to "点此浏览第 ${nextWeek} 周课表"
            else -> "今日课程已全部结束" to "放松一下，或提前浏览本周课表"
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
                if (hint.isNotBlank()) Text(hint, fontSize = 14.sp, color = mist)
            }
            if (ready) Pill(if (weekDone) "看下周" else "看课表")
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
                (if (preview) "明日第一节" else "下一节") + " · " + next.customTimeText.ifBlank { next.sectionLabel },
                Modifier.weight(1f), fontSize = 14.sp, color = mist
            )
            Pill(if (preview) "明日 ${entries.size} 节" else "${entries.size} 节待上")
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
