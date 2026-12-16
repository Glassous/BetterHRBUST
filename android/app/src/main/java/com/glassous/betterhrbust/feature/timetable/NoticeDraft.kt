package com.glassous.betterhrbust.feature.timetable

import com.glassous.betterhrbust.core.model.CustomCourseEntry
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.model.TimetableRescheduleEntry
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.util.TimetableOverrides
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

@Serializable
internal data class NoticeSlot(
    val date: String,
    val period: Int,
    val unit: String,
    val weekday: Int? = null,
    val start: String? = null,
    val end: String? = null,
    val span: Int? = null
)

@Serializable
internal data class NoticeDraft(
    val action: String,
    val course: String = "",
    val classes: List<String> = emptyList(),
    val source: NoticeSlot? = null,
    val target: NoticeSlot? = null,
    val room: String = "",
    val reason: String = ""
)

internal data class CheckedSlot(
    val date: LocalDate,
    val week: Int,
    val slot: TimeSlot,
    val unit: String,
    val span: Int = 1,
    val endSlot: TimeSlot = slot
) {
    val day: Int get() = date.dayOfWeek.value
    val combineSection: Int
        get() = if (unit == "base") sectionOfBasePeriod(slot.period) else slot.period
    val baseStartSection: Int
        get() = if (unit == "base") slot.period else (slot.period - 1) * 2 + 1
    val startTime: String get() = slot.start
    val endTime: String get() = endSlot.end
    val isStandardCombinePair: Boolean
        get() = unit == "combine" || (unit == "base" && span == 2 && slot.period % 2 == 1)

    val label: String
        get() {
            val sectionText = when {
                unit == "combine" -> "第 ${slot.period} 大节"
                span > 1 -> "第 ${slot.period}-${endSlot.period} 小节"
                else -> "第 ${slot.period} 小节"
            }
            return "$date（第 $week 周${DayNames[day - 1]}）$sectionText  $startTime - $endTime"
        }
}

internal data class NoticePreview(
    val course: String,
    val from: CheckedSlot?,
    val to: CheckedSlot,
    val room: String,
    val classes: List<String>,
    val match: TimetableCell?,
    val needsClassConfirmation: Boolean = false,
    val isRoomOnlyChange: Boolean = false
) {
    /**
     * 生成与 [TimetableOverrides] 大小节口径完全一致的调课记录。
     * 若目标是标准连续两小节（如第 9-10 小节 = 第 5 大节），自动归并为大节模式，保持课表整格展示一致。
     */
    fun moveEntry(): TimetableRescheduleEntry {
        val origin = requireNotNull(from)
        val matched = requireNotNull(match)
        val effectiveUnit = if (to.isStandardCombinePair) "combine" else "base"
        val targetCombine = to.combineSection
        val targetBase = if (effectiveUnit == "base") to.slot.period else (targetCombine - 1) * 2 + 1
        return TimetableRescheduleEntry(
            id = "",
            week = origin.week,
            targetWeek = to.week,
            sourceMatch = TimetableOverrides.buildRescheduleSourceMatch(matched),
            targetDay = to.day,
            targetSectionMode = effectiveUnit,
            targetCombineSection = targetCombine,
            targetBaseSection = targetBase,
            location = room,
            teacher = matched.teacher
        )
    }

    /**
     * 生成一次补课 / 实验加课记录，完整保留大节或小节及连堂跨度。
     */
    fun addedEntry(): CustomCourseEntry {
        val useCombine = to.unit == "combine" || (to.unit == "base" && to.isStandardCombinePair)
        val slotType = if (useCombine) "combine" else "base"
        val slotPeriod = if (useCombine) to.combineSection else to.slot.period
        val slotSpan = if (useCombine) 1 else to.span
        val category = if (course.contains("实验")) "lab" else "custom"
        return CustomCourseEntry(
            id = "",
            category = category,
            courseName = course,
            week = to.week,
            day = to.day,
            timeMode = "slot",
            slotType = slotType,
            slotPeriod = slotPeriod,
            slotSpan = slotSpan,
            location = room
        )
    }
}

internal sealed interface NoticeResolution {
    data class Ready(val preview: NoticePreview) : NoticeResolution

    /**
     * 原课匹配到多门同名课，或通知课程名与本地课表名称存在括号/简称差异时，
     * 展示候选项让用户显式选择，不静默猜课。
     */
    data class NeedsSourceSelection(
        val course: String,
        val from: CheckedSlot,
        val to: CheckedSlot,
        val room: String,
        val classes: List<String>,
        val needsClassConfirmation: Boolean,
        val candidates: List<TimetableCell>,
        val reason: String
    ) : NoticeResolution

    data class Failure(
        val message: String,
        val needsCalendarCalibration: Boolean = false
    ) : NoticeResolution
}

private class CalendarRangeException(message: String) : IllegalArgumentException(message)

private fun normalizeClock(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val match = Regex("""^(\d{1,2}):(\d{2})$""").matchEntire(trimmed) ?: return trimmed
    val h = match.groupValues[1].toIntOrNull() ?: return trimmed
    val m = match.groupValues[2].toIntOrNull() ?: return trimmed
    if (h !in 0..23 || m !in 0..59) return trimmed
    return "%02d:%02d".format(h, m)
}

private fun NoticeSlot.check(firstMonday: LocalDate, weeks: Int): CheckedSlot {
    val parsed = runCatching { LocalDate.parse(date.trim()) }.getOrNull()
        ?: throw IllegalArgumentException("通知日期不完整或格式错误，请核对具体年月日")
    val days = ChronoUnit.DAYS.between(firstMonday, parsed)
    if (days !in 0L until weeks * 7L) {
        val semesterEnd = firstMonday.plusDays(weeks * 7L - 1)
        throw CalendarRangeException(
            "通知日期 $parsed 不在当前学期教学周内（当前范围 $firstMonday 至 $semesterEnd，共 $weeks 周），请核对日期或校准教学周"
        )
    }
    require(weekday == null || parsed.dayOfWeek.value == weekday) {
        "通知里的日期（$parsed 为${DayNames[parsed.dayOfWeek.value - 1]}）与星期不一致，请核对原文"
    }
    val normalizedUnit = unit.trim().lowercase()
    val slots = when (normalizedUnit) {
        "combine" -> CombineSlots
        "base" -> BaseSlots
        else -> throw IllegalArgumentException("请明确节次是大节还是小节")
    }
    val slot = slots.singleOrNull { it.period == period }
        ?: throw IllegalArgumentException("节次超出课表范围")
    val resolvedSpan = span ?: 1
    if (normalizedUnit == "combine") {
        require(resolvedSpan == 1) { "暂仅支持单个大节或连续小节调整，请手动排课核对" }
    } else {
        require(resolvedSpan in 1..4) { "小节连堂跨度超出支持范围（1-4 节）" }
    }
    val endPeriod = period + resolvedSpan - 1
    val endSlot = slots.singleOrNull { it.period == endPeriod }
        ?: throw IllegalArgumentException("节次连堂范围超出课表最大节次")
    val normStart = normalizeClock(start)
    val normEnd = normalizeClock(end)
    require((normStart == null || normStart == slot.start) && (normEnd == null || normEnd == endSlot.end)) {
        "通知中的起止时间与第 ${slot.period}${if (resolvedSpan > 1) "-$endPeriod" else ""}${if (normalizedUnit == "base") "小节" else "大节"}（${slot.start}-${endSlot.end}）不一致，请核对或手动排课"
    }
    return CheckedSlot(
        date = parsed,
        week = (days / 7).toInt() + 1,
        slot = slot,
        unit = normalizedUnit,
        span = resolvedSpan,
        endSlot = endSlot
    )
}

internal fun normalizedClassName(name: String): String {
    val halfWidth = buildString(name.length) {
        for (ch in name) {
            when {
                ch == '\u3000' -> append(' ')
                ch in '\uFF01'..'\uFF5E' -> append((ch.code - 0xFEE0).toChar())
                else -> append(ch)
            }
        }
    }
    return halfWidth.trim()
        .removeSuffix("班")
        .replace(Regex("""\s+"""), "")
        .replace('－', '-')
        .replace('–', '-')
        .replace('—', '-')
        .replace('_', '-')
        .lowercase()
}

private fun normalizedCourseTitle(name: String): String {
    val halfWidth = buildString(name.length) {
        for (ch in name) {
            when {
                ch == '\u3000' -> append(' ')
                ch in '\uFF01'..'\uFF5E' -> append((ch.code - 0xFEE0).toChar())
                else -> append(ch)
            }
        }
    }
    return halfWidth
        .replace(Regex("""[（(][^）)]*[）)]"""), "")
        .replace(Regex("""[\s·•\-—–:：,，。、]"""), "")
        .lowercase()
}

private fun isLooseCourseNameMatch(noticeName: String, cellName: String): Boolean {
    val a = normalizedCourseTitle(noticeName)
    val b = normalizedCourseTitle(cellName)
    if (a.isEmpty() || b.isEmpty()) return false
    if (a == b) return true
    if (minOf(a.length, b.length) >= 2 && (a.contains(b) || b.contains(a))) return true
    return false
}

/**
 * 完整解析与校验草稿：返回结构化结果，支持候选原课选择、班级待核对提示与校历校准引导。
 */
internal fun NoticeDraft.resolvePreview(
    firstMonday: LocalDate,
    weeks: Int,
    cells: List<TimetableCell>,
    overrides: TimetableOverridesPayload,
    studentClass: String,
    selectedSourceCellId: String? = null,
    semesterScope: com.glassous.betterhrbust.core.util.SemesterScope? =
        com.glassous.betterhrbust.core.util.SchoolCalendar.semesterOn(firstMonday)?.let { sem ->
            com.glassous.betterhrbust.core.util.SchoolCalendar.semesterIdOf(sem.label)?.let { id ->
                com.glassous.betterhrbust.core.util.SemesterScope(id, sem.start, sem.teachingEnd, sem.periodEnd, sem.weeks)
            }
        }
): NoticeResolution {
    val normalizedAction = action.trim().lowercase()
    when (normalizedAction) {
        "move", "add" -> Unit
        "cancel" -> return NoticeResolution.Failure(
            reason.ifBlank { "该通知为停课或取消课程，暂不支持自动删除教务原排课，请在课表页手动核对" }
        )
        "multiple" -> return NoticeResolution.Failure(
            reason.ifBlank { "通知包含多项排课变更，请拆分为单条通知逐一导入" }
        )
        else -> return NoticeResolution.Failure(
            reason.ifBlank { "未能识别为单次调课或补课通知，请核对日期、节次与课程名是否完整" }
        )
    }

    val name = course.trim()
    if (name.isEmpty()) return NoticeResolution.Failure("通知缺少课程名")

    val cleanClasses = classes.map { it.trim() }.filter { it.isNotEmpty() }
    val needsClassConfirmation = if (cleanClasses.isNotEmpty() && studentClass.isNotBlank()) {
        val myClass = normalizedClassName(studentClass)
        val matched = cleanClasses.any { normalizedClassName(it) == myClass }
        if (!matched) {
            return NoticeResolution.Failure(
                "通知适用班级（${cleanClasses.joinToString("、")}）与当前账号班级（$studentClass）不符"
            )
        }
        false
    } else {
        cleanClasses.isNotEmpty()
    }

    val to = try {
        val rawTarget = target ?: return NoticeResolution.Failure("缺少调整后或新增课程的日期与节次")
        rawTarget.check(firstMonday, weeks)
    } catch (e: CalendarRangeException) {
        return NoticeResolution.Failure(e.message ?: "通知日期不在当前学期内", needsCalendarCalibration = true)
    } catch (e: IllegalArgumentException) {
        return NoticeResolution.Failure(e.message ?: "目标时段校验失败")
    }

    val from = try {
        source?.check(firstMonday, weeks)
    } catch (e: CalendarRangeException) {
        return NoticeResolution.Failure(e.message ?: "原上课日期不在当前学期内", needsCalendarCalibration = true)
    } catch (e: IllegalArgumentException) {
        return NoticeResolution.Failure(e.message ?: "原上课时段校验失败")
    }

    val targetRoom = room.trim()
    var isRoomOnlyChange = false

    val match: TimetableCell? = if (normalizedAction == "move") {
        if (from == null) return NoticeResolution.Failure("调课通知缺少原上课日期或节次")
        if (!from.isStandardCombinePair) {
            return NoticeResolution.Failure("原课按大节排课，单个小节的拆课调整请手动核对")
        }
        val activeAtOrigin = cells.filter {
            it.day == from.day &&
                it.sectionIndex == from.combineSection &&
                AcademicParsers.isCourseActiveInWeek(it.weeks, from.week)
        }
        if (activeAtOrigin.isEmpty()) {
            return NoticeResolution.Failure(
                "第 ${from.week} 周${DayNames[from.day - 1]}第 ${from.combineSection} 大节在本地课表中没有开课，请核对原上课日期与节次"
            )
        }

        val chosenCell: TimetableCell = if (!selectedSourceCellId.isNullOrBlank()) {
            activeAtOrigin.firstOrNull { it.id == selectedSourceCellId }
                ?: return NoticeResolution.Failure("所选原课已不在本地课表中，请重新识别核对")
        } else {
            val exactMatches = activeAtOrigin.filter { it.courseName.trim() == name }
            when {
                exactMatches.size == 1 -> exactMatches.single()
                exactMatches.size > 1 -> return NoticeResolution.NeedsSourceSelection(
                    course = name,
                    from = from,
                    to = to,
                    room = targetRoom,
                    classes = cleanClasses,
                    needsClassConfirmation = needsClassConfirmation,
                    candidates = exactMatches,
                    reason = "该时段存在 ${exactMatches.size} 门同名课程，请选择需要调整的那一门"
                )
                else -> {
                    val looseMatches = activeAtOrigin.filter { isLooseCourseNameMatch(name, it.courseName) }
                    val candidates = if (looseMatches.isNotEmpty()) looseMatches else activeAtOrigin
                    val hint = if (looseMatches.isNotEmpty()) {
                        "通知课程名「$name」与本地课表名称不完全一致，请确认要调整的原课"
                    } else {
                        "该时段未找到名为「$name」的课程，请核对通知日期，或从该时段已有课程中手动指定原课"
                    }
                    return NoticeResolution.NeedsSourceSelection(
                        course = name,
                        from = from,
                        to = to,
                        room = targetRoom,
                        classes = cleanClasses,
                        needsClassConfirmation = needsClassConfirmation,
                        candidates = candidates,
                        reason = hint
                    )
                }
            }
        }

        if (overrides.reschedules.any {
                it.week == from.week && TimetableOverrides.matchesRescheduleSource(chosenCell, it.sourceMatch)
            }
        ) {
            return NoticeResolution.Failure("这节原课已有调课记录，请勿重复导入；可在原课程详情中查看或还原")
        }

        val sameTime = from.date == to.date &&
            from.startTime == to.startTime &&
            from.endTime == to.endTime
        if (sameTime) {
            if (targetRoom.isBlank() || targetRoom == chosenCell.location.trim()) {
                return NoticeResolution.Failure("调整后的日期、节次和教室均与原排课相同，无需重复调整")
            }
            isRoomOnlyChange = true
        }
        chosenCell
    } else {
        if (from != null) return NoticeResolution.Failure("补课/加课通知包含原课时间，请核对是否应作为调课处理")
        null
    }

    val effectiveRoom = targetRoom.ifBlank { match?.location.orEmpty() }
    val targetStart = LocalTime.parse(to.startTime)
    val targetEnd = LocalTime.parse(to.endTime)
    val collision = TimetableOverrides.buildEffectiveTimetableCells(
        cells,
        to.week,
        SectionMode.COMBINE,
        overrides,
        semesterScope = semesterScope
    )
        .firstOrNull { cell ->
            val time = TimetableOverrides.effectiveTimeRangeOf(cell)
            val isSameOriginCell = match != null && from?.week == to.week && cell == match
            cell.day == to.day &&
                !cell.isMovedOut &&
                !isSameOriginCell &&
                AcademicParsers.isCourseActiveInWeek(cell.weeks, to.week) &&
                time != null &&
                time.first < targetEnd &&
                time.second > targetStart
        }
    if (collision != null) {
        val sameName = collision.courseName.trim() == (match?.courseName?.trim() ?: name)
        val msg = if (sameName) {
            "目标时段已存在《${collision.courseName}》，请勿重复导入"
        } else {
            "目标时段已有《${collision.courseName}》，请核对重复通知或时间冲突"
        }
        return NoticeResolution.Failure(msg)
    }

    val displayCourseName = match?.courseName?.ifBlank { name } ?: name
    return NoticeResolution.Ready(
        NoticePreview(
            course = displayCourseName,
            from = from,
            to = to,
            room = effectiveRoom,
            classes = cleanClasses,
            match = match,
            needsClassConfirmation = needsClassConfirmation,
            isRoomOnlyChange = isRoomOnlyChange
        )
    )
}

/**
 * 严格预览入口：仅在精确无歧义（或已显式指定 [selectedSourceCellId]）时返回 [NoticePreview]，
 * 其余情况抛出 [IllegalArgumentException]（供单元测试与事务内最终复核复用）。
 */
internal fun NoticeDraft.preview(
    firstMonday: LocalDate,
    weeks: Int,
    cells: List<TimetableCell>,
    overrides: TimetableOverridesPayload,
    studentClass: String,
    selectedSourceCellId: String? = null
): NoticePreview = when (
    val res = resolvePreview(firstMonday, weeks, cells, overrides, studentClass, selectedSourceCellId)
) {
    is NoticeResolution.Ready -> res.preview
    is NoticeResolution.NeedsSourceSelection -> throw IllegalArgumentException(res.reason)
    is NoticeResolution.Failure -> throw IllegalArgumentException(res.message)
}
