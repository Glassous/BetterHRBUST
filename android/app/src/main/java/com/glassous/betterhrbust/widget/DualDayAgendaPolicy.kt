package com.glassous.betterhrbust.widget

import com.glassous.betterhrbust.core.model.ExamItem
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

internal enum class DualDayLayout { COLUMNS, STACKED, SUMMARY }

internal data class WidgetOwnerIdentity(val studentId:String,val username:String,val loginAt:Long) {
    /** Equality includes both credentials' identity and session epoch. */
    fun matches(other:WidgetOwnerIdentity?):Boolean=other!=null && this==other
    fun mayReadRows(other:WidgetOwnerIdentity?):Boolean=studentId.isNotBlank() && matches(other)
}

internal data class WidgetExamTiming(val date: LocalDate, val start: LocalDateTime?, val end: LocalDateTime?)
internal data class WidgetExamProjection(
    val activeExams: List<ExamItem>,
    val byDate: Map<LocalDate, List<WidgetCourse>>,
    val undatedCount: Int
)
internal data class DualDayColumn(
    val date: LocalDate,
    val title: String,
    val subtitle: String,
    val items: List<WidgetCourse>,
    val emptyTitle: String
)
internal data class DualDayAgenda(
    val layout: DualDayLayout,
    val left: DualDayColumn,
    val right: DualDayColumn,
    val footer: String,
    val progressLabel: String,
    val summary: String,
    val summaryDetail: String,
    val showFooter: Boolean,
    val holiday: Boolean,
    val compact: Boolean
)

/** Fences delayed Android 11 collection factories to the exact two headers. */
internal data class DualDayAdapterStamp(
    val snapshotDate:LocalDate,val snapshotTime:LocalTime,
    val leftDate:LocalDate,val rightDate:LocalDate,
    val leftSubtitle:String,val rightSubtitle:String,val progressLabel:String
) {
    fun matches(actualDate:LocalDate,actual:DualDayAgenda):Boolean =
        actualDate==snapshotDate && !actual.holiday && actual.layout!=DualDayLayout.SUMMARY &&
            actual.left.date==leftDate && actual.right.date==rightDate &&
            actual.left.subtitle==leftSubtitle && actual.right.subtitle==rightSubtitle &&
            actual.progressLabel==progressLabel
}

/**
 * One plan for the home-screen RemoteViews, Android 11 collection service and
 * settings preview. No "next course" card steals vertical space from both days.
 */
internal object DualDayAgendaPolicy {
    val academicZone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val dateFormat = DateTimeFormatter.ofPattern("MM/dd")
    private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
    private val weekdays = listOf("周一","周二","周三","周四","周五","周六","周日")

    fun range(time: String): Pair<LocalTime,LocalTime>? {
        val parts = time.split(Regex("[–—-]"), limit = 2)
        if (parts.size != 2) return null
        val start = runCatching { LocalTime.parse(parts[0].trim()) }.getOrNull() ?: return null
        val end = runCatching { LocalTime.parse(parts[1].trim()) }.getOrNull() ?: return null
        return if (end.isAfter(start)) start to end else null
    }

    fun progress(courses: List<WidgetCourse>, now: LocalTime): WidgetDayProgress {
        val effective = courses.filterNot { it.cancelled }
        val remaining = effective.filter { course -> range(course.time)?.let { now.isBefore(it.second) } ?: true }
        return WidgetDayProgress(remaining,effective.size-remaining.size,effective.size)
    }

    fun boundaries(date: LocalDate, now: LocalTime, courses: List<WidgetCourse>): LocalDateTime =
        courses.filterNot { it.cancelled }.mapNotNull { range(it.time) }.flatMap { listOf(it.first,it.second) }
            .filter { it.isAfter(now) }.minOrNull()?.let(date::atTime) ?: date.plusDays(1).atStartOfDay()

    fun projectExams(exams: List<ExamItem>, now: LocalDateTime, parse: (String)->WidgetExamTiming?): WidgetExamProjection {
        val active = mutableListOf<ExamItem>()
        val rows = linkedMapOf<LocalDate, MutableList<WidgetCourse>>()
        var undated = 0
        for (exam in exams) {
            val timing = parse(exam.time)
            if (timing == null) {
                undated++
                active += exam.copy(countdownDays = null, isUpcoming = true)
                continue
            }
            val start = timing.start
            val end = timing.end
            val exact = start != null && end != null && start.toLocalDate()==timing.date &&
                end.toLocalDate()==timing.date && end.isAfter(start)
            val days = ChronoUnit.DAYS.between(now.toLocalDate(),timing.date).toInt()
            if (days < 0) continue
            if (!exact || now.isBefore(end!!)) active += exam.copy(countdownDays = days, isUpcoming = true)
            val time = if (exact) "${start!!.toLocalTime().format(clockFormat)}–${end!!.toLocalTime().format(clockFormat)}"
                else "时间待定"
            rows.getOrPut(timing.date) { mutableListOf() } += WidgetCourse(
                name = exam.courseName.ifBlank { "未命名考试" },
                location = exam.location.ifBlank { "考场待定" },
                time = time,
                ongoing = exact && !now.isBefore(start!!) && now.isBefore(end!!),
                colorKey = exam.courseName.ifBlank { exam.courseId }.filterNot { it.isWhitespace() },
                tag = "考试"
            )
        }
        return WidgetExamProjection(active,rows,undated)
    }

    fun sorted(items: List<WidgetCourse>): List<WidgetCourse> =
        items.sortedWith(compareBy<WidgetCourse> { range(it.time)?.first ?: LocalTime.MAX }
            .thenBy { it.name })

    /**
     * Launcher options report portrait and landscape bounds independently.
     * Prefer a coherent SizeF pair on Android 12+, otherwise the documented
     * min-width/max-height portrait (max-width/min-height landscape) pair.
     */
    fun viewport(sizes:List<Pair<Int,Int>>, minWidth:Int,minHeight:Int,maxWidth:Int,maxHeight:Int,landscape:Boolean):Pair<Int,Int> {
        val valid=sizes.filter{it.first>0 && it.second>0}
        if(valid.isNotEmpty()) {
            return if(landscape) valid.maxWith(compareBy<Pair<Int,Int>>{it.first}.thenBy{it.second})
                else valid.minWith(compareBy<Pair<Int,Int>>{it.first}.thenByDescending{it.second})
        }
        val w=if(landscape && maxWidth>0)maxWidth else minWidth
        val h=if(!landscape && maxHeight>0)maxHeight else minHeight
        return w.takeIf{it>0}?.let{it to (h.takeIf{n->n>0}?:180)} ?: (300 to (h.takeIf{it>0}?:180))
    }

    fun layout(width: Int, height: Int, fontScale: Float): DualDayLayout {
        val scale = fontScale.coerceIn(1f,2f)
        return when {
            width < 155 || height < (112f * minOf(scale,1.35f)) -> DualDayLayout.SUMMARY
            width >= 260 * scale -> DualDayLayout.COLUMNS
            height >= 170 * minOf(scale,1.25f) -> DualDayLayout.STACKED
            else -> DualDayLayout.SUMMARY
        }
    }

    fun build(
        today: LocalDate, now: LocalTime, week: Int?, todayItems: List<WidgetCourse>,
        tomorrow: List<WidgetCourse>, afterTomorrow: List<WidgetCourse>,
        todayUnknown: Boolean, tomorrowUnknown: Boolean, afterUnknown: Boolean,
        message: String, semesterFinished: Boolean, hasExams: Boolean, examCacheLoaded: Boolean,
        undatedExamCount: Int, allowShift: Boolean, width: Int, height: Int, fontScale: Float
    ): DualDayAgenda {
        val mode = layout(width,height,fontScale)
        val actualToday = todayItems.map { course ->
            val time = range(course.time)
            course.copy(ongoing = !course.cancelled && time != null && !now.isBefore(time.first) && now.isBefore(time.second))
        }
        val p = progress(actualToday, now)
        val noData = todayUnknown || message.isNotBlank()
        val holiday = !todayUnknown && (message.isBlank() || message=="假期快乐") &&
            semesterFinished && examCacheLoaded && !hasExams && undatedExamCount==0
        val shift = allowShift && message.isBlank() && !todayUnknown && !semesterFinished &&
            p.remaining.isEmpty() && !tomorrowUnknown
        val leftDate=today.plusDays(if(shift) 1 else 0)
        val rightDate=leftDate.plusDays(1)
        // Today disappears only after a real lesson ends. Future cancelled
        // events remain visibly labelled but never add to the progress count.
        val cancelledFuture = actualToday.filter { it.cancelled && (range(it.time)?.let { r -> now.isBefore(r.second) } ?: true) }
        val leftItems=sorted(if(shift) tomorrow.map { it.copy(ongoing=false) } else p.remaining + cancelledFuture)
        val rightItems=sorted((if(shift) afterTomorrow else tomorrow).map { it.copy(ongoing=false) })
        fun column(date:LocalDate, label:String, list:List<WidgetCourse>, unknown:Boolean, isToday:Boolean): DualDayColumn {
            val count=list.count { !it.cancelled }
            val countLabel=when {
                unknown -> if(count>0) "${count}项 · 课表待同步" else "课表待同步"
                isToday -> "剩 $count/${p.total}"
                else -> "${count}节"
            }
            val empty=when {
                unknown -> if (message.isNotBlank() && message!="假期快乐") message else "课表待同步"
                isToday && p.completed>0 -> "今日已结束"
                else -> "暂无安排"
            }
            return DualDayColumn(date, "$label ${date.format(dateFormat)}", "${weekdays[date.dayOfWeek.value-1]} · $countLabel",
                list,empty)
        }
        val left=column(leftDate,if(shift) "明天" else "今天",leftItems,if(shift) tomorrowUnknown else todayUnknown,!shift)
        val right=column(rightDate,if(shift) "后天" else "明天",rightItems,if(shift) afterUnknown else tomorrowUnknown,false)
        val footer = when {
            undatedExamCount>0 -> "${undatedExamCount}场考试日期待定"
            noData -> "课表待同步"
            !examCacheLoaded -> "考试待同步"
            else -> listOfNotNull(week?.let{"第${it}周"}, "${now.format(clockFormat)} 刷新").joinToString(" · ")
        }
        fun abbrev(c: DualDayColumn, unknown: Boolean):String =
            if(unknown && c.items.isEmpty()) "待同步" else if(unknown) "${c.items.count{!it.cancelled}}+项" else "${c.items.count{!it.cancelled}}节"
        val short="${if(shift) "明" else "今"} ${abbrev(left,if(shift)tomorrowUnknown else todayUnknown)} · ${if(shift) "后" else "明"} ${abbrev(right,if(shift)afterUnknown else tomorrowUnknown)}"
        val first=listOf(left,right).firstNotNullOfOrNull { col -> col.items.firstOrNull { !it.cancelled }?.let { col to it } }
        val detail=when {
            holiday -> "假期快乐"
            undatedExamCount>0 -> "${undatedExamCount}场考试日期待定"
            first!=null -> "${first.first.title.substringBefore(' ')} ${range(first.second.time)?.first?.format(clockFormat) ?: "待定"} ${first.second.name}"
            message.isNotBlank() && message!="假期快乐" -> message
            else -> "暂无安排"
        }
        val summary = when {
            holiday -> "假期快乐"
            todayUnknown && tomorrowUnknown && leftItems.isEmpty() && rightItems.isEmpty() ->
                message.takeIf { it.isNotBlank() && it!="假期快乐" } ?: "课表待同步"
            leftItems.isEmpty() && rightItems.isEmpty() && undatedExamCount>0 -> "考试日期待定"
            else -> short
        }
        return DualDayAgenda(mode,left,right,footer,
            if(todayUnknown) "今日待同步" else "今日已上 ${p.completed}/${p.total}",
            summary,detail,
            mode!=DualDayLayout.SUMMARY && (height>=195 || undatedExamCount>0 || !examCacheLoaded),
            holiday, height<185 || (mode==DualDayLayout.COLUMNS && width<330))
    }
}
