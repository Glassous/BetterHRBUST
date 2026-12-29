package com.glassous.betterhrbust.wear.tile

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material.Colors
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.protolayout.material.layouts.PrimaryLayout
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.glassous.betterhrbust.wear.WearMainActivity
import com.glassous.betterhrbust.wear.data.NextClassStatus
import com.glassous.betterhrbust.wear.data.WatchScheduleEvaluator
import com.glassous.betterhrbust.wear.data.WatchSnapshotStore
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.guava.future

/**
 * Wear OS 磁贴：一眼查看下一节课 / 当前课程进度。
 */
class NextClassTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        scope.future {
            val nowMs = System.currentTimeMillis()
            val snapshot = WatchScheduleEvaluator.snapshotForDisplay(WatchSnapshotStore.load(applicationContext), nowMs)
            val status = WatchScheduleEvaluator.evaluateNextClass(snapshot, nowMs)
            val layout = buildLayout(applicationContext, requestParams.deviceConfiguration, status, snapshot?.teachingWeek)
            TileBuilders.Tile.Builder()
                .setResourcesVersion(RESOURCES_VERSION)
                .setFreshnessIntervalMillis(FRESHNESS_INTERVAL_MS)
                .setTileTimeline(
                    TimelineBuilders.Timeline.Builder()
                        .addTimelineEntry(
                            TimelineBuilders.TimelineEntry.Builder()
                                .setLayout(LayoutElementBuilders.Layout.Builder().setRoot(layout).build())
                                .build()
                        )
                        .build()
                )
                .build()
        }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest
    ): ListenableFuture<ResourceBuilders.Resources> = scope.future {
        ResourceBuilders.Resources.Builder()
            .setVersion(RESOURCES_VERSION)
            .build()
    }

    private fun buildLayout(
        context: Context,
        deviceParams: DeviceParametersBuilders.DeviceParameters,
        status: NextClassStatus,
        teachingWeek: Int?
    ): LayoutElementBuilders.LayoutElement {
        val openAppAction = ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(context.packageName)
                    .setClassName(WearMainActivity::class.java.name)
                    .build()
            )
            .build()

        val clickable = ModifiersBuilders.Clickable.Builder()
            .setId("open_wear_app")
            .setOnClick(openAppAction)
            .build()

        val primaryLabel = teachingWeek?.let { "第${it}周" } ?: "BetterHRBUST"
        val (title, subtitle) = when (status) {
            is NextClassStatus.Ongoing -> status.course.name to
                "上课中 · 剩${WatchScheduleEvaluator.formatMinutesCompact(status.remainingMinutes)}\n${status.course.location}"
            is NextClassStatus.Upcoming -> status.course.name to
                "${WatchScheduleEvaluator.startTimeText(status.course)} (${WatchScheduleEvaluator.formatMinutesCompact(status.minutesUntilStart)}后)\n${status.course.location}"
            is NextClassStatus.FinishedToday -> "今日已下课" to
                (status.tomorrowFirst?.let { "明天 ${WatchScheduleEvaluator.startTimeText(it)} ${it.name}" } ?: if (status.tomorrowUnknown) "明天待同步" else "明天无课")
            is NextClassStatus.Holiday -> status.label to "祝你假期愉快"
            is NextClassStatus.Empty -> "暂无课表" to status.message
        }

        val content = LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(
                Text.Builder(context, title)
                    .setTypography(Typography.TYPOGRAPHY_TITLE3)
                    .setColor(argb(0xFFF2F5FA.toInt()))
                    .setMaxLines(2)
                    .build()
            )
            .addContent(
                Text.Builder(context, subtitle)
                    .setTypography(Typography.TYPOGRAPHY_CAPTION1)
                    .setColor(argb(0xFFA9B4C6.toInt()))
                    .setMaxLines(3)
                    .build()
            )
            .build()

        return LayoutElementBuilders.Box.Builder()
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(clickable).build())
            .addContent(
                PrimaryLayout.Builder(deviceParams)
                    .setPrimaryLabelTextContent(
                        Text.Builder(context, primaryLabel)
                            .setTypography(Typography.TYPOGRAPHY_CAPTION2)
                            .setColor(argb(Colors.DEFAULT.primary))
                            .build()
                    )
                    .setContent(content)
                    .build()
            )
            .build()
    }

    companion object {
        private const val RESOURCES_VERSION = "1"
        private const val FRESHNESS_INTERVAL_MS = 15 * 60 * 1000L
    }
}
