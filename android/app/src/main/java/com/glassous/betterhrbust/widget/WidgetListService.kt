package com.glassous.betterhrbust.widget

import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalTime

/** Android 11 使用系统列表服务；Android 12+ 由内联 RemoteCollectionItems 提供数据。 */
class WidgetListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = object: RemoteViewsFactory {
        @Volatile private var rows=emptyList<RemoteViews>()
        private val expectedOwner=WidgetOwnerIdentity(intent.getStringExtra("studentId").orEmpty(),
            intent.getStringExtra("owner").orEmpty(),intent.getLongExtra("epoch",-1))
        private fun stillOwnsRows():Boolean =
            expectedOwner.mayReadRows(com.glassous.betterhrbust.BetterHrbustApp.instance
                .preferencesManager.latest?.widgetOwnerIdentity())
        private var refreshRequested=false
        private fun rebindOnce() {
            if(!refreshRequested) {
                refreshRequested=true
                TimetableWidgetUpdater.refreshAsync()
            }
        }
        override fun onCreate() { onDataSetChanged() }
        override fun onDestroy() { rows=emptyList() }
        override fun onDataSetChanged() = runBlocking {
            rows=emptyList()
            val snapshot=WidgetDataSource.load(this@WidgetListService) ?: return@runBlocking
            if(!expectedOwner.mayReadRows(snapshot.prefs.widgetOwnerIdentity())) return@runBlocking
            val width=intent.getIntExtra("width",300)
            val height=intent.getIntExtra("height",180)
            val scale=intent.getFloatExtra("scale",1f)
            val stamp=runCatching {
                DualDayAdapterStamp(
                    LocalDate.parse(intent.getStringExtra("snapshotDate")),LocalTime.parse(intent.getStringExtra("snapshotTime")),
                    LocalDate.parse(intent.getStringExtra("leftDate")),LocalDate.parse(intent.getStringExtra("rightDate")),
                    intent.getStringExtra("leftSubtitle").orEmpty(),intent.getStringExtra("rightSubtitle").orEmpty(),
                    intent.getStringExtra("progressLabel").orEmpty()
                )
            }.getOrNull()
            if(stamp==null || stamp.snapshotDate!=snapshot.date) {
                rebindOnce()
                return@runBlocking
            }
            val plan=snapshot.dualPlan(width,height,scale,intent.getBooleanExtra("allowShift",true),clock=stamp.snapshotTime)
            if (plan.holiday) return@runBlocking
            if(!stamp.matches(snapshot.date,plan)) {
                rebindOnce()
                return@runBlocking
            }
            val style=runCatching {
                WidgetStyleRuntime.resolve(this@WidgetListService,
                    intent.getIntExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID,0),
                    snapshot.prefs.toWidgetStyleContext(),WidgetKind.DUAL_DAY,
                    (width.toFloat()/height.coerceAtLeast(1)).coerceIn(0.6f,2.8f),supportsCover=true)
            }.getOrNull()
            val palette=style?.palette?.takeIf { style.decision.useMonetPalette || style.decision.showCover }
            // Only the row colors are needed in this service.
            style?.cover?.recycle()
            val visible=if(intent.getIntExtra("column",0)==0)plan.left.items else plan.right.items
            val current=com.glassous.betterhrbust.BetterHrbustApp.instance.preferencesManager.preferencesFlow.first()
            if(!expectedOwner.mayReadRows(current.widgetOwnerIdentity()))return@runBlocking
            rows=visible.map { TimetableWidgetProvider.courseRow(this@WidgetListService,it,plan.compact,palette) }
        }
        override fun getCount()=if(stillOwnsRows())rows.size else 0
        override fun getViewAt(position: Int)=if(stillOwnsRows())rows.getOrNull(position) else null
        override fun getLoadingView(): RemoteViews?=null
        override fun getViewTypeCount()=1
        override fun getItemId(position: Int)=position.toLong()
        override fun hasStableIds()=false
    }
}
