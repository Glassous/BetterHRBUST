package com.glassous.betterhrbust.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.LinearProgressIndicator
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import com.glassous.betterhrbust.wear.contract.WatchCourse
import com.glassous.betterhrbust.wear.contract.WatchExam
import com.glassous.betterhrbust.wear.contract.WatchSnapshot
import com.glassous.betterhrbust.wear.data.NextClassStatus
import com.glassous.betterhrbust.wear.data.WatchScheduleEvaluator
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val SyncTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun WearHomeScreen(
    snapshot: WatchSnapshot?,
    nowEpochMs: Long,
    syncStatusText: String?,
    isSyncing: Boolean,
    onRequestSync: () -> Unit
) {
    val listState = rememberScalingLazyListState()
    val displaySnapshot = WatchScheduleEvaluator.snapshotForDisplay(snapshot, nowEpochMs)
    val nextStatus = WatchScheduleEvaluator.evaluateNextClass(displaySnapshot, nowEpochMs)
    val english = when (snapshot?.locale) {
        "en" -> true
        "zh-CN" -> false
        else -> java.util.Locale.getDefault().language.equals("en", ignoreCase = true)
    }

    AppScaffold(
        timeText = { TimeText() }
    ) {
        ScreenScaffold(scrollState = listState) { contentPadding ->
            ScalingLazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentPadding = PaddingValues(
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 36.dp,
                    start = 10.dp,
                    end = 10.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "header") {
                    HeaderStatusRow(snapshot = displaySnapshot, english = english)
                }

                item(key = "next_card") {
                    NextClassHeroCard(status = nextStatus, english = english)
                }

                if (displaySnapshot != null && displaySnapshot.today.isNotEmpty()) {
                    item(key = "today_header") {
                        ListHeader {
                            val count = displaySnapshot.today.count { !it.cancelled }
                            Text(
                                text = if (english) "Today ($count)" else "今日课程（$count）",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    items(
                        items = displaySnapshot.today,
                        key = { "today_${it.timeRange}_${it.name}_${it.location}" }
                    ) { course ->
                        CourseRowCard(
                            course = course,
                            ongoing = WatchScheduleEvaluator.isCourseOngoing(course, nowEpochMs),
                            ended = WatchScheduleEvaluator.isCourseEnded(course, nowEpochMs),
                            english = english
                        )
                    }
                }

                if (displaySnapshot != null && displaySnapshot.tomorrow.isNotEmpty()) {
                    item(key = "tomorrow_header") {
                        ListHeader {
                            val count = displaySnapshot.tomorrow.count { !it.cancelled }
                            Text(
                                text = if (english) "Tomorrow ($count)" else "明日预告（$count）",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    items(
                        items = displaySnapshot.tomorrow.take(4),
                        key = { "tmr_${it.timeRange}_${it.name}_${it.location}" }
                    ) { course ->
                        CourseRowCard(
                            course = course,
                            ongoing = false,
                            ended = false,
                            english = english
                        )
                    }
                }

                if (displaySnapshot != null && displaySnapshot.upcomingExams.isNotEmpty()) {
                    item(key = "exams_header") {
                        ListHeader {
                            Text(
                                text = if (english) "Exams (${displaySnapshot.upcomingExams.size})" else "近期考试（${displaySnapshot.upcomingExams.size}）",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    snapshot?.examOverlap?.takeIf { it.visibleAt(nowEpochMs) }?.let { overlap ->
                        item(key = "exam_overlap") {
                            Text(overlap.label, style=MaterialTheme.typography.labelSmall, color=MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    items(
                        items = displaySnapshot.upcomingExams.take(5),
                        key = { "exam_${it.courseName}_${it.timeText}" }
                    ) { exam ->
                        ExamRowCard(exam = exam, english = english)
                    }
                }

                if (snapshot != null && snapshot.dateIso.isNotBlank() && !WatchScheduleEvaluator.examHistoryKnown(snapshot)) {
                    item(key = "exam_sync_state") {
                        Text(
                            text = if (snapshot.upcomingExams.isEmpty()) WatchScheduleEvaluator.examEmptyLabel(snapshot)
                            else if (english) "Showing exams stored on this watch" else "仅显示本机已知考试",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                        )
                    }
                }

                item(key = "sync_action") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = onRequestSync,
                            enabled = !isSyncing,
                            colors = ButtonDefaults.filledTonalButtonColors(),
                            modifier = Modifier.fillMaxWidth(0.88f)
                        ) {
                            Text(
                                text = if (english) {
                                    if (isSyncing) "Syncing..." else "Refresh from Phone"
                                } else {
                                    if (isSyncing) "正在请求同步..." else "从手机刷新"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (!syncStatusText.isNullOrBlank()) {
                            Text(
                                text = syncStatusText,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderStatusRow(snapshot: WatchSnapshot?, english: Boolean) {
    val weekLabel = snapshot?.teachingWeek?.let {
        if (english) "Week $it" else "第${it}周"
    } ?: "BetterHRBUST"
    val syncLabel = snapshot?.updatedAtEpochMs?.takeIf { it > 0L }?.let { ms ->
        val t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime()
        if (english) "Synced ${SyncTimeFormatter.format(t)}" else "同步 ${SyncTimeFormatter.format(t)}"
    } ?: if (english) "Not synced" else "未同步"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = weekLabel,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1
        )
        Text(
            text = syncLabel,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun NextClassHeroCard(status: NextClassStatus, english: Boolean) {
    val containerColor = when (status) {
        is NextClassStatus.Ongoing -> MaterialTheme.colorScheme.primaryContainer
        is NextClassStatus.Upcoming -> MaterialTheme.colorScheme.surfaceContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    Card(
        onClick = {},
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        when (status) {
            is NextClassStatus.Ongoing -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusBadge(
                        text = if (english) {
                            "In progress · ${WatchScheduleEvaluator.formatMinutesCompact(status.remainingMinutes)} left"
                        } else {
                            "上课中 · 剩${WatchScheduleEvaluator.formatMinutesCompact(status.remainingMinutes)}"
                        },
                        background = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                        content = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = status.course.name,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${status.course.timeRange} · ${status.course.location}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    LinearProgressIndicator(
                        progress = { status.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                    )
                }
            }

            is NextClassStatus.Upcoming -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusBadge(
                        text = if (english) {
                            "Next · in ${WatchScheduleEvaluator.formatMinutesCompact(status.minutesUntilStart)}"
                        } else {
                            "下一节 · ${WatchScheduleEvaluator.formatMinutesCompact(status.minutesUntilStart)}后"
                        },
                        background = MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f),
                        content = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = status.course.name,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${status.course.timeRange} · ${status.course.location}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            is NextClassStatus.FinishedToday -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (english) "Done for today" else "今日课程已结束",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val tmr = status.tomorrowFirst
                    Text(
                        text = if (tmr != null) {
                            if (english) "Tomorrow: ${WatchScheduleEvaluator.startTimeText(tmr)} ${tmr.name}"
                            else "明天首节：${WatchScheduleEvaluator.startTimeText(tmr)} ${tmr.name}"
                        } else if (status.tomorrowUnknown) {
                            if (english) "Tomorrow's schedule pending sync" else "明天课表待同步"
                        } else {
                            if (english) "No classes tomorrow" else "明天暂时无课"
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            is NextClassStatus.Holiday -> {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = status.label,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "好好休息，保持关注考试安排",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            is NextClassStatus.Empty -> {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "暂无课程数据",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = status.message,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CourseRowCard(
    course: WatchCourse,
    ongoing: Boolean,
    ended: Boolean,
    english: Boolean
) {
    val alpha = when {
        course.cancelled -> 0.5f
        ended -> 0.6f
        else -> 1f
    }
    Card(
        onClick = {},
        modifier = Modifier
            .fillMaxWidth()
            .alpha(alpha),
        colors = CardDefaults.cardColors(
            containerColor = if (ongoing) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        )
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = course.timeRange,
                    fontSize = 11.sp,
                    color = if (ongoing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                val badge = when {
                    course.cancelled -> if (english) "Cancelled" else "停课"
                    ongoing -> if (english) "Now" else "上课中"
                    course.tag.isNotBlank() -> course.tag
                    ended -> if (english) "Ended" else "已结束"
                    else -> ""
                }
                if (badge.isNotBlank()) {
                    Text(
                        text = badge,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (course.cancelled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                    )
                }
            }
            Text(
                text = course.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = course.location,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExamRowCard(exam: WatchExam, english: Boolean) {
    Card(
        onClick = {},
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = exam.courseName,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                exam.countdownDays?.let { days ->
                    val label = when {
                        days < 0 -> if (english) "Ended" else "已结束"
                        days == 0 -> if (english) "Today" else "今天"
                        else -> if (english) "${days}d" else "${days}天后"
                    }
                    Text(
                        text = label,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (days in 0..3) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }
            }
            Text(
                text = exam.timeText,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = exam.location,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StatusBadge(
    text: String,
    background: Color,
    content: Color
) {
    Box(
        modifier = Modifier
            .background(background, RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = content,
            maxLines = 1
        )
    }
}
