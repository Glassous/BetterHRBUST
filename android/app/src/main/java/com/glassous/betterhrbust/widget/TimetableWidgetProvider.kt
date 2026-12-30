package com.glassous.betterhrbust.widget

import androidx.compose.ui.graphics.toArgb
import androidx.glance.unit.ColorProvider
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.MainActivity
import com.glassous.betterhrbust.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.LocalTime

class TimetableWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action in setOf(Intent.ACTION_BOOT_COMPLETED,Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,ACTION_REFRESH,"android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED")) update(context)
    }
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        reportWidgetCount(context)
        update(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        reportWidgetCount(context)
        WidgetStyleOverrideStore.clear(context, appWidgetIds)
    }

    private fun reportWidgetCount(context: Context) {
        val provider = ComponentName(context, TimetableWidgetProvider::class.java)
        activeWidgetCount.value = AppWidgetManager.getInstance(context).getAppWidgetIds(provider).size
    }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = update(context)
    override fun onDisabled(context: Context) {
        // 仅在桌面已无任何课表组件时停掉闹钟；只移除双日课表不应影响 Glance 组件
        if (!TimetableWidgetUpdater.hasAnyWidget(context)) WidgetRefreshScheduler.cancel(context)
    }
    private fun update(context: Context) {
        val pending = goAsync()
        scope.launch {
            try { refreshAll(context) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* 下次数据或系统事件继续刷新。 */ }
            finally { pending.finish() }
        }
    }

    companion object {
        const val ACTION_REFRESH="com.glassous.betterhrbust.WIDGET_REFRESH"
        private val activeWidgetCount = kotlinx.coroutines.flow.MutableStateFlow<Int?>(null)
        val widgetCount: kotlinx.coroutines.flow.StateFlow<Int?> = activeWidgetCount
        const val OPEN_TIMETABLE = "open_timetable"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val mutex = Mutex()

        suspend fun refreshAll(context: Context) {
            refreshForProvider(context, TimetableWidgetProvider::class.java, allowShiftToTomorrow = true)
            refreshForProvider(context, TimetableTodayTomorrowWidgetProvider::class.java, allowShiftToTomorrow = false)
        }

        private fun viewport(context:Context,options:Bundle):Pair<Int,Int> {
            val landscape=context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            @Suppress("DEPRECATION")
            val sizes=if(android.os.Build.VERSION.SDK_INT>=31)
                options.getParcelableArrayList<android.util.SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty()
                    .map{it.width.toInt() to it.height.toInt()} else emptyList()
            return DualDayAgendaPolicy.viewport(sizes,
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,300),
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,180),
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,0),
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,0),landscape)
        }

        internal suspend fun refreshForProvider(
            context: Context,
            providerClass: Class<out AppWidgetProvider>,
            allowShiftToTomorrow: Boolean
        ) = mutex.withLock {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, providerClass))
            // 没有对应双日课表时不要取消闹钟：用户可能只添加了其它课表组件，
            // 由 TimetableWidgetUpdater 统一判断并维护排程。
            if (ids.isEmpty()) return@withLock
            val snapshot = WidgetDataSource.load(context)
            if (snapshot == null) {
                // A switch during the Room read can invalidate the snapshot.
                // Actively clear the old private rows instead of leaving them on the launcher.
                val now = java.time.LocalDateTime.now(DualDayAgendaPolicy.academicZone)
                for (id in ids) {
                    val (width,height) = viewport(context,manager.getAppWidgetOptions(id))
                    manager.updateAppWidget(id, render(context,now.toLocalDate(),now.toLocalTime(),null,
                        emptyList(),"正在更新账号",height,width=width,
                        widgetId=id,todayUnknown=true,tomorrowUnknown=true,examCacheLoaded=false,
                        allowShiftToTomorrow=allowShiftToTomorrow))
                }
                return@withLock
            }
            val styleContext = snapshot.prefs.toWidgetStyleContext()
            for (id in ids) {
                val (width,height) = viewport(context,manager.getAppWidgetOptions(id))
                val aspectRatio = (width.toFloat() / height.coerceAtLeast(1).toFloat()).coerceIn(0.6f, 2.8f)
                val resolvedStyle = runCatching {
                    WidgetStyleRuntime.resolve(
                        context = context,
                        widgetId = id,
                        styleContext = styleContext,
                        widgetKind = WidgetKind.DUAL_DAY,
                        aspectRatio = aspectRatio,
                        supportsCover = true,
                        // API 31+ 由宿主与 @android:id/background 的 clipToOutline 按系统圆角统一裁切，
                        // 避免位图预裁圆角与系统圆角不一致而在四角露出底板黑角；API 30 按 28dp 底板圆角裁切。
                        cornerRadiusFraction = if (android.os.Build.VERSION.SDK_INT >= 31) {
                            0f
                        } else {
                            (28f / minOf(width, height).coerceAtLeast(1)).coerceIn(0f, 0.25f)
                        }
                    )
                }.getOrNull()
                val palette = resolvedStyle?.palette?.takeIf {
                    resolvedStyle.decision.useMonetPalette || resolvedStyle.decision.showCover
                }
                val cover = resolvedStyle?.cover
                val views = render(
                    context = context,
                    today = snapshot.date,
                    now = snapshot.time,
                    week = snapshot.week,
                    courses = snapshot.dualToday,
                    message = snapshot.message,
                    height = height,
                    tomorrowCourses = snapshot.dualTomorrow,
                    width = width,
                    tomorrowUnknown = snapshot.dualTomorrowUnknown,
                    widgetId = id,
                    owner = snapshot.prefs,
                    dayAfterTomorrowCourses = snapshot.dualAfterTomorrow,
                    dayAfterTomorrowUnknown = snapshot.dualAfterTomorrowUnknown,
                    semesterCoursesFinished = snapshot.semesterCoursesFinished,
                    hasUpcomingExams = snapshot.hasUpcomingExams,
                    isWinterHoliday = snapshot.isWinterHoliday,
                    palette = palette,
                    cover = cover,
                    allowShiftToTomorrow = allowShiftToTomorrow,
                    todayUnknown = snapshot.dualTodayUnknown,
                    examCacheLoaded = snapshot.dualExamsLoaded,
                    undatedExamCount = snapshot.dualUndatedExams
                )
                // Cover resolution can take time; validate the active login again
                // directly before handing private content to the launcher.
                val current = BetterHrbustApp.instance.preferencesManager.preferencesFlow.first()
                val sameOwner = snapshot.prefs.widgetOwnerIdentity().matches(current.widgetOwnerIdentity())
                val safeViews = if (sameOwner) views else render(context,snapshot.date,snapshot.time,null,
                    emptyList(),"正在更新账号",height,width=width,widgetId=id,
                    todayUnknown=true,tomorrowUnknown=true,examCacheLoaded=false,allowShiftToTomorrow=allowShiftToTomorrow)
                manager.updateAppWidget(id, safeViews)
                val fontScale = context.resources.configuration.fontScale
                val plan = snapshot.dualPlan(width, height, fontScale, allowShiftToTomorrow)
                if (android.os.Build.VERSION.SDK_INT < 31 &&
                    plan.layout != DualDayLayout.SUMMARY &&
                    !plan.holiday) {
                    @Suppress("DEPRECATION")
                    manager.notifyAppWidgetViewDataChanged(id, R.id.widget_courses)
                    manager.notifyAppWidgetViewDataChanged(id, R.id.widget_tomorrow_courses)
                }
            }
            WidgetRefreshScheduler.schedule(context,snapshot)
        }
        /** Render the same agenda plan used by the legacy list service and settings. */
        fun render(context: Context, today: LocalDate, now: LocalTime, week: Int?, courses: List<WidgetCourse>, message: String, height: Int,
                   tomorrowCourses: List<WidgetCourse> = emptyList(), width: Int = 360, tomorrowUnknown: Boolean = false, widgetId: Int = 0,
                   owner: com.glassous.betterhrbust.core.datastore.AppPreferences? = null,
                   dayAfterTomorrowCourses: List<WidgetCourse> = emptyList(), dayAfterTomorrowUnknown: Boolean = false,
                   semesterCoursesFinished: Boolean = false, hasUpcomingExams: Boolean = false, isWinterHoliday: Boolean = false,
                   palette: WidgetPalette? = null, cover: android.graphics.Bitmap? = null, allowShiftToTomorrow: Boolean = true,
                   todayUnknown: Boolean = message.isNotBlank() && message != "假期快乐",
                   examCacheLoaded: Boolean = true, undatedExamCount: Int = 0): RemoteViews {
            val scale=context.resources.configuration.fontScale.coerceIn(1f,2f)
            val plan=DualDayAgendaPolicy.build(today,now,week,courses,tomorrowCourses,dayAfterTomorrowCourses,
                todayUnknown,tomorrowUnknown,dayAfterTomorrowUnknown,message,semesterCoursesFinished,hasUpcomingExams,
                examCacheLoaded,undatedExamCount,allowShiftToTomorrow,width,height,scale)
            val summary=plan.layout==DualDayLayout.SUMMARY
            val views=RemoteViews(context.packageName,when(plan.layout) {
                DualDayLayout.SUMMARY -> R.layout.widget_timetable_summary
                DualDayLayout.STACKED -> R.layout.widget_timetable_stacked
                DualDayLayout.COLUMNS -> R.layout.widget_timetable
            })
            val dark=context.resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK==android.content.res.Configuration.UI_MODE_NIGHT_YES
            val api31=android.os.Build.VERSION.SDK_INT>=31
            fun dp(n:Int)=(n*context.resources.displayMetrics.density).toInt()
            fun styledText(id:Int, provider:ColorProvider) {
                val active=palette ?: return
                val day=active.dayColor(provider).toArgb()
                val night=active.nightColor(provider).toArgb()
                if(api31) views.setColorStateList(id,"setTextColor",android.content.res.ColorStateList.valueOf(day),android.content.res.ColorStateList.valueOf(night))
                else views.setTextColor(id,if(dark)night else day)
            }
            fun styledBackground(id:Int,provider:ColorProvider) {
                val active=palette ?: return
                val day=active.dayColor(provider).toArgb()
                val night=active.nightColor(provider).toArgb()
                if(api31) views.setColorStateList(id,"setBackgroundTintList",android.content.res.ColorStateList.valueOf(day),android.content.res.ColorStateList.valueOf(night))
                else views.setInt(id,"setBackgroundColor",if(dark)night else day)
            }
            fun textColor(id:Int,secondary:Boolean=false) {
                if(palette!=null) styledText(id,if(secondary)palette.OnSurfaceVariant else palette.OnSurface)
                else if(api31) views.setColor(id,"setTextColor",if(secondary)R.color.widget_secondary else R.color.widget_text)
                else views.setTextColor(id,context.getColor(if(secondary)R.color.widget_secondary else R.color.widget_text))
            }
            views.setInt(android.R.id.background,"setBackgroundResource",if(dark)R.drawable.widget_surface_dark else R.drawable.widget_surface_light)
            if(palette!=null) styledBackground(android.R.id.background,palette.Surface)
            if(cover!=null) {
                views.setViewVisibility(R.id.widget_cover_image,android.view.View.VISIBLE)
                views.setImageViewBitmap(R.id.widget_cover_image,cover)
                views.setViewVisibility(R.id.widget_cover_scrim,android.view.View.VISIBLE)
                val scrim=palette ?: WidgetPalette.Default.forCover()
                val day=scrim.dayColor(scrim.CoverScrim).toArgb()
                val night=scrim.nightColor(scrim.CoverScrim).toArgb()
                if(api31) views.setColorStateList(R.id.widget_cover_scrim,"setBackgroundTintList",
                    android.content.res.ColorStateList.valueOf(day),android.content.res.ColorStateList.valueOf(night))
                else views.setInt(R.id.widget_cover_scrim,"setBackgroundColor",if(dark)night else day)
            } else {
                views.setViewVisibility(R.id.widget_cover_image,android.view.View.GONE)
                views.setViewVisibility(R.id.widget_cover_scrim,android.view.View.GONE)
            }
            val edge=if(summary || plan.compact)6 else 8
            views.setViewPadding(R.id.widget_content_root,dp(edge),dp(edge),dp(edge),dp(edge))
            val open=Intent(context,MainActivity::class.java).putExtra(OPEN_TIMETABLE,true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            views.setOnClickPendingIntent(android.R.id.background,PendingIntent.getActivity(context,0,open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            views.setContentDescription(android.R.id.background,
                "${plan.left.title}，${plan.left.subtitle}；${plan.right.title}，${plan.right.subtitle}。${plan.footer}")
            if(summary) {
                views.setTextViewText(R.id.widget_summary,plan.summary)
                views.setTextViewText(R.id.widget_summary_detail,plan.summaryDetail)
                // An OEM can shrink to 110 x 50. Keep the two-day count visible,
                // not a clipped partial lesson; larger short sizes show the nearest item.
                val showDetail=height>=80 && width>=155
                views.setViewVisibility(R.id.widget_summary_detail,if(showDetail)android.view.View.VISIBLE else android.view.View.GONE)
                views.setTextViewTextSize(R.id.widget_summary,android.util.TypedValue.COMPLEX_UNIT_DIP,
                    minOf(14f*scale, if(width<155)12f else 17f))
                views.setTextViewTextSize(R.id.widget_summary_detail,android.util.TypedValue.COMPLEX_UNIT_DIP,minOf(11f*scale,15f))
                textColor(R.id.widget_summary);textColor(R.id.widget_summary_detail,true)
                return views
            }
            val panels=listOf(
                R.id.widget_today_panel to if(dark)R.drawable.widget_today_panel_dark else R.drawable.widget_today_panel_light,
                R.id.widget_tomorrow_panel to if(dark)R.drawable.widget_tomorrow_panel_dark else R.drawable.widget_tomorrow_panel_light,
                R.id.widget_holiday_panel to if(dark)R.drawable.widget_today_panel_dark else R.drawable.widget_today_panel_light
            )
            for((id,drawable)in panels) {
                views.setInt(id,"setBackgroundResource",drawable)
                if(palette!=null)styledBackground(id,palette.Panel)
            }
            views.setViewVisibility(R.id.widget_header,android.view.View.GONE)
            views.setTextViewText(R.id.widget_date,plan.left.title)
            views.setViewVisibility(R.id.widget_columns_container,if(plan.holiday)android.view.View.GONE else android.view.View.VISIBLE)
            views.setViewVisibility(R.id.widget_holiday_panel,if(plan.holiday)android.view.View.VISIBLE else android.view.View.GONE)
            if(plan.holiday) {
                views.setImageViewResource(R.id.widget_holiday_image,if(isWinterHoliday)R.drawable.holiday_winter else R.drawable.holiday_summer)
                views.setTextViewText(R.id.widget_holiday_title,"假期快乐")
                views.setTextViewText(R.id.widget_holiday_subtitle,if(isWinterHoliday)"去享受寒假吧" else "去享受暑假吧")
                textColor(R.id.widget_holiday_title);textColor(R.id.widget_holiday_subtitle,true)
            }
            val inset=if(plan.compact)6 else 8
            for(id in listOf(R.id.widget_today_panel,R.id.widget_tomorrow_panel))
                views.setViewPadding(id,dp(inset),dp(inset),dp(inset),dp(2))
            fun column(col:DualDayColumn, day:Int, listId:Int, emptyId:Int, titleId:Int, subtitleId:Int, emptyTitleId:Int, emptyDetailId:Int) {
                views.setTextViewText(titleId,col.title)
                views.setTextViewText(subtitleId,col.subtitle)
                textColor(titleId);textColor(subtitleId,true)
                // The font follows user size, with a measured cap only in the
                // smallest two-column buckets where date labels must fit.
                val titleSize=minOf(14f*scale,if(plan.layout==DualDayLayout.COLUMNS)17f else 20f)
                val subSize=minOf(11f*scale,if(plan.layout==DualDayLayout.COLUMNS)14f else 17f)
                views.setTextViewTextSize(titleId,android.util.TypedValue.COMPLEX_UNIT_DIP,titleSize)
                views.setTextViewTextSize(subtitleId,android.util.TypedValue.COMPLEX_UNIT_DIP,subSize)
                views.setEmptyView(listId,emptyId)
                views.setTextViewText(emptyTitleId,col.emptyTitle);textColor(emptyTitleId,true)
                views.setViewVisibility(emptyDetailId,android.view.View.GONE)
                if(api31) {
                    val builder=RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(1).setHasStableIds(false)
                    col.items.forEachIndexed { index,course -> builder.addItem(index.toLong(),courseRow(context,course,plan.compact,palette)) }
                    views.setRemoteAdapter(listId,builder.build())
                } else {
                    val adapter=Intent(context,WidgetListService::class.java).apply {
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widgetId)
                        putExtra("allowShift",allowShiftToTomorrow);putExtra("column",day)
                        putExtra("width",width);putExtra("height",height);putExtra("scale",scale)
                        putExtra("owner",owner?.username);putExtra("studentId",owner?.studentId)
                        putExtra("epoch",owner?.lastLoginAt ?: -1)
                        putExtra("snapshotDate",today.toString());putExtra("snapshotTime",now.toString())
                        putExtra("leftDate",plan.left.date.toString());putExtra("rightDate",plan.right.date.toString())
                        putExtra("leftSubtitle",plan.left.subtitle);putExtra("rightSubtitle",plan.right.subtitle)
                        putExtra("progressLabel",plan.progressLabel)
                        // Old hosts may create their list adapter after midnight or the last
                        // class boundary. Pin it to the same header clock/date, not the new one.
                        data=android.net.Uri.parse("betterhrbust-widget://$widgetId/$day/$width/$height/$scale/$allowShiftToTomorrow/${owner?.lastLoginAt ?: -1}/$today/$now/${plan.left.date}/${plan.right.date}")
                    }
                    @Suppress("DEPRECATION") views.setRemoteAdapter(listId,adapter)
                }
                views.setPendingIntentTemplate(listId,PendingIntent.getActivity(context,day+1,open,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE))
            }
            column(plan.left,0,R.id.widget_courses,R.id.widget_today_empty,R.id.widget_today_label,
                R.id.widget_today_weekday,R.id.widget_today_empty_title,R.id.widget_today_empty_detail)
            column(plan.right,1,R.id.widget_tomorrow_courses,R.id.widget_tomorrow_empty,R.id.widget_tomorrow_label,
                R.id.widget_tomorrow_weekday,R.id.widget_tomorrow_empty_title,R.id.widget_tomorrow_empty_detail)
            views.setViewVisibility(R.id.widget_footer_container,if(plan.showFooter)android.view.View.VISIBLE else android.view.View.GONE)
            views.setTextViewText(R.id.widget_footer,plan.footer);textColor(R.id.widget_footer,true)
            views.setTextViewText(R.id.widget_done,plan.progressLabel);textColor(R.id.widget_done,true)
            return views
        }

        fun courseRow(context: Context,course: WidgetCourse,compact: Boolean = false,palette: WidgetPalette?=null):RemoteViews {
            val row=RemoteViews(context.packageName,R.layout.widget_course)
            val dark=context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            val api31=android.os.Build.VERSION.SDK_INT>=31
            val scale=context.resources.configuration.fontScale.coerceIn(1f,2f)
            val status=when {
                course.cancelled -> "停课"
                course.ongoing && course.tag=="考试" -> "考试中"
                course.ongoing -> "上课中"
                else -> course.tag
            }
            row.setTextViewText(R.id.widget_course_name,course.name)
            val times = Regex("""\d{1,2}:\d{2}""").findAll(course.time).map { it.value }.toList()
            val start = times.firstOrNull() ?: course.time
            val end = times.getOrNull(1).orEmpty()
            val supporting = listOf(course.location, status).filter { it.isNotBlank() }.joinToString(" · ")
            row.setTextViewText(R.id.widget_course_detail, start)
            row.setTextViewText(R.id.widget_course_end, end)
            row.setViewVisibility(R.id.widget_course_end, if (end.isBlank()) android.view.View.GONE else android.view.View.VISIBLE)
            row.setTextViewText(R.id.widget_course_location, supporting)
            row.setViewVisibility(R.id.widget_course_location, if (supporting.isBlank()) android.view.View.GONE else android.view.View.VISIBLE)
            val textSize=minOf((if(compact)12.5f else 13.5f)*scale,18f)
            val metaSize=minOf(11f*scale,15f)
            row.setTextViewTextSize(R.id.widget_course_name,android.util.TypedValue.COMPLEX_UNIT_DIP,textSize)
            row.setTextViewTextSize(R.id.widget_course_detail,android.util.TypedValue.COMPLEX_UNIT_DIP,metaSize)
            row.setTextViewTextSize(R.id.widget_course_location,android.util.TypedValue.COMPLEX_UNIT_DIP,metaSize)
            fun ink(id:Int,secondary:Boolean) {
                val active=palette
                if(active!=null) {
                    val role=if(secondary)active.OnSurfaceVariant else active.OnSurface
                    val light=active.dayColor(role).toArgb();val night=active.nightColor(role).toArgb()
                    if(api31)row.setColorStateList(id,"setTextColor",android.content.res.ColorStateList.valueOf(light),android.content.res.ColorStateList.valueOf(night))
                    else row.setTextColor(id,if(dark)night else light)
                } else {
                    val res=if(secondary)R.color.widget_secondary else R.color.widget_text
                    if(api31)row.setColor(id,"setTextColor",res) else row.setTextColor(id,context.getColor(res))
                }
            }
            ink(R.id.widget_course_name,course.cancelled)
            ink(R.id.widget_course_detail,true);ink(R.id.widget_course_end,true);ink(R.id.widget_course_location,true)
            val colors=com.glassous.betterhrbust.core.ui.theme.CourseColorPalette
            val light=colors.cardColors(course.colorKey,false,muted=course.cancelled).accent.toArgb()
            val night=colors.cardColors(course.colorKey,true,muted=course.cancelled).accent.toArgb()
            if(api31)row.setColorStateList(R.id.widget_course_rail,"setBackgroundTintList",
                android.content.res.ColorStateList.valueOf(light),android.content.res.ColorStateList.valueOf(night))
            else row.setInt(R.id.widget_course_rail,"setBackgroundColor",if(dark)night else light)
            row.setOnClickFillInIntent(R.id.widget_course_row,Intent())
            row.setContentDescription(R.id.widget_course_row,listOf(course.name,course.time,course.location,status)
                .filter { it.isNotBlank() }.joinToString("，"))
            return row
        }
    }
}
