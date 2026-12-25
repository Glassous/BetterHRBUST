package com.glassous.betterhrbust.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 独立的「双日课表（今明）」桌面小部件：
 * 样式与 [TimetableWidgetProvider] 完全一致，但固定展示「今天 + 明天」，
 * 今天课程上完后不会自动切换到「明天 + 后天」。
 */
class TimetableTodayTomorrowWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action in RefreshActions) update(context)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        update(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        WidgetStyleOverrideStore.clear(context, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        options: Bundle
    ) = update(context)

    override fun onDisabled(context: Context) {
        if (!TimetableWidgetUpdater.hasAnyWidget(context)) WidgetRefreshScheduler.cancel(context)
    }

    private fun update(context: Context) {
        val pending = goAsync()
        scope.launch {
            try {
                TimetableWidgetProvider.refreshForProvider(
                    context = context,
                    providerClass = TimetableTodayTomorrowWidgetProvider::class.java,
                    allowShiftToTomorrow = false
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                /* 下次数据或系统事件继续刷新。 */
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val RefreshActions = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            TimetableWidgetProvider.ACTION_REFRESH,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
        )
    }
}
