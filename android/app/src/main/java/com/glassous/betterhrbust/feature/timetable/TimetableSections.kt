package com.glassous.betterhrbust.feature.timetable

import androidx.compose.runtime.Immutable
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.util.TimetableOverrides

/**
 * 课表节次模式：大节（6 节）/ 小节（12 节），与 Web 端 COMBINE / BASE 模式对齐。
 */
enum class SectionMode(val label: String) {
    COMBINE("大节"),
    BASE("小节")
}

/** 单一节次的起止时间。 */
@Immutable
data class TimeSlot(
    val period: Int,
    val start: String,
    val end: String
)

/** 大节起止时间（对齐 Web `COMBINE_SLOT_TIMES` / 学校官方作息表）。 */
val CombineSlots = listOf(
    TimeSlot(1, "08:10", "09:50"),
    TimeSlot(2, "10:10", "11:50"),
    TimeSlot(3, "13:30", "15:10"),
    TimeSlot(4, "15:30", "17:10"),
    TimeSlot(5, "18:00", "19:40"),
    TimeSlot(6, "19:50", "21:30")
)

/** 小节起止时间（对齐 Web `BASE_SLOT_TIMES` / 学校官方作息表）。 */
val BaseSlots = listOf(
    TimeSlot(1, "08:10", "08:55"),
    TimeSlot(2, "09:05", "09:50"),
    TimeSlot(3, "10:10", "10:55"),
    TimeSlot(4, "11:05", "11:50"),
    TimeSlot(5, "13:30", "14:15"),
    TimeSlot(6, "14:25", "15:10"),
    TimeSlot(7, "15:30", "16:15"),
    TimeSlot(8, "16:25", "17:10"),
    TimeSlot(9, "18:00", "18:45"),
    TimeSlot(10, "18:55", "19:40"),
    TimeSlot(11, "19:50", "20:35"),
    TimeSlot(12, "20:45", "21:30")
)

/** 一学期最大教学周数（与 Web 周选择保持一致）。 */
const val MaxTeachingWeek = 20

val DayNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

/** 星期单选用的紧凑文案（周一 → 一）。 */
val DayShortNames = listOf("一", "二", "三", "四", "五", "六", "日")

fun slotsOf(mode: SectionMode): List<TimeSlot> = when (mode) {
    SectionMode.COMBINE -> CombineSlots
    SectionMode.BASE -> BaseSlots
}

/**
 * 解析持久化的节次模式（[SectionMode.name]，如 `COMBINE` / `BASE`）。
 *
 * 大小写不敏感；缺失或未知值回落为大节，保证旧数据 / 手工写入的异常值能够优雅降级。
 */
fun sectionModeOfStored(value: String?): SectionMode =
    SectionMode.entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
        ?: SectionMode.COMBINE

/**
 * 大节 → 覆盖的小节行区间（1-based，闭区间）。
 *
 * 教务数据只到大节粒度（`TimetableCell.sectionIndex` 1..6），小节模式下次序为 s 的大节
 * 占第 2s-1、2s 两行，课程块跨两行显示。
 */
fun baseRowRangeOf(sectionIndex: Int): IntRange {
    val start = (sectionIndex.coerceIn(1, CombineSlots.size) - 1) * 2 + 1
    return start..(start + 1)
}

/** 小节序号（1..12）所属的大节序号（1..6）。 */
fun sectionOfBasePeriod(period: Int): Int = (period.coerceIn(1, BaseSlots.size) + 1) / 2

/** 节次时间展示文案，如 `13:30 - 15:10`。 */
fun slotRangeText(slot: TimeSlot): String = "${slot.start} - ${slot.end}"

/** 课程在当日的实时进度状态。 */
enum class CourseTimeStatus {
    ONGOING,
    UPCOMING,
    FINISHED,
    NONE
}

/** 当前时间在时间轴上的高亮信息（对应节次序号 + 状态）。 */
data class CurrentSlotHighlight(
    val period: Int,
    val status: CourseTimeStatus,
    /** 当前时间在该节次内的进度比例 [0f, 1f]；若处于课间/课前则为 null。 */
    val progressInSlot: Float?
)

/** 将 `HH:mm` 转为当天分钟数（如 `08:10` → 490）。 */
fun parseSlotMinutes(hhmm: String): Int {
    val parts = hhmm.split(":")
    if (parts.size != 2) return 0
    val h = parts[0].toIntOrNull() ?: return 0
    val m = parts[1].toIntOrNull() ?: return 0
    return h * 60 + m
}

/**
 * 根据当前分钟数计算时间轴上需要高亮的节次与实时进度。
 * 仅在 07:30 ~ 21:40 的教学时段内返回高亮；放学后返回 null。
 */
fun resolveCurrentSlotHighlight(nowMinutes: Int, mode: SectionMode): CurrentSlotHighlight? {
    val slots = slotsOf(mode)
    if (slots.isEmpty()) return null
    val firstStart = parseSlotMinutes(slots.first().start)
    val lastEnd = parseSlotMinutes(slots.last().end)
    if (nowMinutes < firstStart - 40 || nowMinutes > lastEnd + 10) return null

    for (slot in slots) {
        val start = parseSlotMinutes(slot.start)
        val end = parseSlotMinutes(slot.end)
        if (nowMinutes in start..end) {
            val fraction = ((nowMinutes - start).toFloat() / (end - start).coerceAtLeast(1)).coerceIn(0f, 1f)
            return CurrentSlotHighlight(
                period = slot.period,
                status = CourseTimeStatus.ONGOING,
                progressInSlot = fraction
            )
        }
        if (nowMinutes < start) {
            return CurrentSlotHighlight(
                period = slot.period,
                status = CourseTimeStatus.UPCOMING,
                progressInSlot = null
            )
        }
    }
    return null
}

/**
 * 计算当天某大节课程的实时状态。
 * @param nextUpcomingSection 当天尚未开始的最早一节大节序号（用于在多节未开始课程中仅高亮“即将开始”的那一节）。
 */
fun resolveCourseTimeStatus(
    sectionIndex: Int,
    nowMinutes: Int,
    nextUpcomingSection: Int?
): CourseTimeStatus {
    val slot = CombineSlots.getOrNull(sectionIndex - 1) ?: return CourseTimeStatus.NONE
    val start = parseSlotMinutes(slot.start)
    val end = parseSlotMinutes(slot.end)
    return when {
        nowMinutes in start..end -> CourseTimeStatus.ONGOING
        nowMinutes > end -> CourseTimeStatus.FINISHED
        nextUpcomingSection != null && sectionIndex == nextUpcomingSection -> CourseTimeStatus.UPCOMING
        else -> CourseTimeStatus.NONE
    }
}

/** 日程条目真实开始时间；时间待定的考试不进入具体时间排序或高亮。 */
fun agendaStartMinutes(cell: TimetableCell): Int? =
    TimetableOverrides.effectiveTimeRangeOf(cell)?.first?.let {
        it.hour * 60 + it.minute
    }

/** 课表日视图按真实时段判断状态，避免用网格占位节次表示考试中、即将开考或考试结束。 */
fun resolveAgendaCourseTimeStatus(
    cell: TimetableCell,
    nowMinutes: Int,
    nextUpcomingStart: Int?
): CourseTimeStatus {
    val range = TimetableOverrides.effectiveTimeRangeOf(cell)
        ?: return CourseTimeStatus.NONE
    val start = range.first.hour * 60 + range.first.minute
    val end = range.second.hour * 60 + range.second.minute
    return when {
        nowMinutes >= end -> CourseTimeStatus.FINISHED
        nowMinutes >= start -> CourseTimeStatus.ONGOING
        start == nextUpcomingStart -> CourseTimeStatus.UPCOMING
        else -> CourseTimeStatus.NONE
    }
}

/**
 * 计算周视图应展示的星期列：
 * - 关闭智能隐藏或处于调课模式时固定返回周一至周日 7 列；
 * - 开启智能隐藏时，若周末存在课程或当前周正值周末，则展开 7 列，否则仅展示周一至周五 5 列。
 */
fun resolveVisibleWeekDays(
    cells: List<com.glassous.betterhrbust.core.model.TimetableCell>,
    hideEmptyWeekend: Boolean,
    todayDay: Int,
    isCurrentWeek: Boolean,
    rescheduleMode: Boolean
): List<Int> {
    if (!hideEmptyWeekend || rescheduleMode) return (1..7).toList()
    val hasWeekendCourse = cells.any { it.day >= 6 }
    return if (hasWeekendCourse || (isCurrentWeek && todayDay >= 6)) {
        (1..7).toList()
    } else {
        (1..5).toList()
    }
}
