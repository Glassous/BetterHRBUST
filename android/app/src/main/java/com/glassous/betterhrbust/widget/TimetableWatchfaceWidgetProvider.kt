package com.glassous.betterhrbust.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.glassous.betterhrbust.MainActivity
import com.glassous.betterhrbust.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalTime
import java.time.ZonedDateTime

/** 2×2 圆形自绘矢量表盘小部件的底部胶囊摘要。 */
internal data class WatchfaceWidgetContent(
    val pillText: String,
    val contentDescription: String
)

/**
 * 2×2 圆形表盘桌面小部件（无字体、无景深重叠）。
 *
 * - 0–9 均使用独立自绘夸张矢量图形（`wf_digit_h_0..9` 与 `wf_digit_m_0..9`）；
 * - 上下两行水平错开（小时左移、分钟右移），与底部课程胶囊干净分离；
 * - 仅在桌面挂有该小部件时调度分钟边界闹钟刷新数字，移除后立即取消。
 */
class TimetableWatchfaceWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action in RefreshActions) {
            triggerUpdate(context)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        triggerUpdate(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        triggerUpdate(context)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        triggerUpdate(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        cancelMinuteTick(context)
        if (!TimetableWidgetUpdater.hasAnyWidget(context)) {
            WidgetRefreshScheduler.cancel(context)
        }
    }

    private fun triggerUpdate(context: Context) {
        val pending = goAsync()
        scope.launch {
            try {
                refreshAll(context)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // 下次分钟闹钟、系统广播或主动刷新继续恢复
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_MINUTE_TICK = "com.glassous.betterhrbust.WATCHFACE_MINUTE_TICK"

        private val RefreshActions = setOf(
            ACTION_MINUTE_TICK,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            TimetableWidgetProvider.ACTION_REFRESH
        )

        private val HourDigits = intArrayOf(
            R.drawable.wf_digit_h_0,
            R.drawable.wf_digit_h_1,
            R.drawable.wf_digit_h_2,
            R.drawable.wf_digit_h_3,
            R.drawable.wf_digit_h_4,
            R.drawable.wf_digit_h_5,
            R.drawable.wf_digit_h_6,
            R.drawable.wf_digit_h_7,
            R.drawable.wf_digit_h_8,
            R.drawable.wf_digit_h_9
        )

        private val MinuteDigits = intArrayOf(
            R.drawable.wf_digit_m_0,
            R.drawable.wf_digit_m_1,
            R.drawable.wf_digit_m_2,
            R.drawable.wf_digit_m_3,
            R.drawable.wf_digit_m_4,
            R.drawable.wf_digit_m_5,
            R.drawable.wf_digit_m_6,
            R.drawable.wf_digit_m_7,
            R.drawable.wf_digit_m_8,
            R.drawable.wf_digit_m_9
        )

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val mutex = Mutex()

        suspend fun refreshAll(context: Context) = mutex.withLock {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, TimetableWatchfaceWidgetProvider::class.java))
            if (ids.isEmpty()) {
                cancelMinuteTick(app)
                return@withLock
            }

            val now = LocalTime.now()
            val snapshot = runCatching { WidgetDataSource.load(app) }.getOrNull()
            val content = buildContent(snapshot)

            for (id in ids) {
                val options = manager.getAppWidgetOptions(id)
                val widthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110)
                val heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
                val views = render(app, now, content, widthDp, heightDp)
                manager.updateAppWidget(id, views)
            }

            scheduleNextMinuteTick(app)
            if (snapshot != null) {
                WidgetRefreshScheduler.schedule(app, snapshot)
            }
        }

        internal fun buildContent(snapshot: WidgetSnapshot?): WatchfaceWidgetContent {
            if (snapshot == null) {
                return WatchfaceWidgetContent(
                    pillText = "同步课表",
                    contentDescription = "暂无课表，点击打开应用同步"
                )
            }

            if (snapshot.isHolidayEgg) {
                val text = if (snapshot.isWinterHoliday) "寒假快乐" else "暑假快乐"
                return WatchfaceWidgetContent(
                    pillText = text,
                    contentDescription = "$text，祝你假期愉快"
                )
            }

            if (snapshot.message.isNotBlank() && snapshot.today.isEmpty()) {
                return WatchfaceWidgetContent(
                    pillText = shortName(snapshot.message, 6),
                    contentDescription = snapshot.message
                )
            }

            val now = snapshot.time
            val activeToday = snapshot.today.filterNot { it.cancelled }
            val tomorrowFirst = if (snapshot.tomorrowUnknown) null else snapshot.tomorrow.firstOrNull { !it.cancelled }

            val ongoing = activeToday.firstOrNull { course ->
                course.ongoing || run {
                    val (s, e) = parseTimeRange(course.time) ?: return@run false
                    !now.isBefore(s) && now.isBefore(e)
                }
            }
            val upcomingToday = activeToday.filter { course ->
                val (s, _) = parseTimeRange(course.time) ?: return@filter false
                s.isAfter(now)
            }

            return when {
                ongoing != null -> {
                    val endStr = ongoing.time.substringAfter('–', "").ifBlank { "" }
                    WatchfaceWidgetContent(
                        pillText = shortName(ongoing.name, 6),
                        contentDescription = "正在上课：${ongoing.name}，至 $endStr，${ongoing.location}"
                    )
                }

                upcomingToday.isNotEmpty() -> {
                    val first = upcomingToday.first()
                    val start = startTimeOf(first)
                    WatchfaceWidgetContent(
                        pillText = "$start ${shortName(first.name, 4)}",
                        contentDescription = "下节课：$start ${first.name}，${first.location}"
                    )
                }

                else -> {
                    val pill = if (tomorrowFirst != null) {
                        "明 ${startTimeOf(tomorrowFirst)}"
                    } else {
                        "已下课"
                    }
                    val desc = if (tomorrowFirst != null) {
                        "今日已下课，明天 ${startTimeOf(tomorrowFirst)} ${tomorrowFirst.name}"
                    } else {
                        "今日已下课，明天无课"
                    }
                    WatchfaceWidgetContent(
                        pillText = pill,
                        contentDescription = desc
                    )
                }
            }
        }

        private fun render(
            context: Context,
            now: LocalTime,
            content: WatchfaceWidgetContent,
            widthDp: Int,
            heightDp: Int
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_watchface)
            val h = now.hour.coerceIn(0, 23)
            val m = now.minute.coerceIn(0, 59)

            views.setImageViewResource(R.id.wf_h1, HourDigits[h / 10])
            views.setImageViewResource(R.id.wf_h2, HourDigits[h % 10])
            views.setImageViewResource(R.id.wf_m1, MinuteDigits[m / 10])
            views.setImageViewResource(R.id.wf_m2, MinuteDigits[m % 10])

            val minSide = minOf(widthDp, heightDp)
            val isVeryCompact = minSide < 105
            val isLarge = minSide >= 175
            views.setViewVisibility(R.id.wf_course_pill, if (isVeryCompact) View.GONE else View.VISIBLE)
            views.setTextViewText(R.id.wf_course_summary, content.pillText)
            views.setTextViewTextSize(
                R.id.wf_date_clock,
                TypedValue.COMPLEX_UNIT_SP,
                if (isLarge) 11f else 9f
            )
            views.setTextViewTextSize(
                R.id.wf_course_summary,
                TypedValue.COMPLEX_UNIT_SP,
                if (isLarge) 11f else 9f
            )

            val timeDesc = "%02d:%02d".format(h, m)
            views.setContentDescription(android.R.id.background, "$timeDesc，${content.contentDescription}")

            val openIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_TIMETABLE)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                20261229,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(android.R.id.background, pendingIntent)

            return views
        }

        private fun minuteTickPendingIntent(context: Context): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                20261230,
                Intent(context, TimetableWatchfaceWidgetProvider::class.java).setAction(ACTION_MINUTE_TICK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        private fun scheduleNextMinuteTick(context: Context) {
            val manager = context.getSystemService(AlarmManager::class.java) ?: return
            val nextMinute = ZonedDateTime.now()
                .plusMinutes(1)
                .withSecond(0)
                .withNano(0)
                .toInstant()
                .toEpochMilli()
            val pi = minuteTickPendingIntent(context)
            val canExact = Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()
            try {
                if (canExact) {
                    manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMinute, pi)
                } else {
                    manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMinute, pi)
                }
            } catch (_: SecurityException) {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMinute, pi)
            }
        }

        private fun cancelMinuteTick(context: Context) {
            val manager = context.getSystemService(AlarmManager::class.java) ?: return
            manager.cancel(minuteTickPendingIntent(context))
        }

        private fun parseTimeRange(raw: String): Pair<LocalTime, LocalTime>? {
            val parts = raw.split('–', '-')
            if (parts.size != 2) return null
            val start = runCatching { LocalTime.parse(parts[0].trim()) }.getOrNull() ?: return null
            val end = runCatching { LocalTime.parse(parts[1].trim()) }.getOrNull() ?: return null
            return start to end
        }

        private fun startTimeOf(course: WidgetCourse): String =
            course.time.substringBefore('–').substringBefore('-').trim()

        private fun shortName(name: String, maxChars: Int): String =
            if (name.length <= maxChars) name else name.take(maxChars - 1) + "…"
    }
}
