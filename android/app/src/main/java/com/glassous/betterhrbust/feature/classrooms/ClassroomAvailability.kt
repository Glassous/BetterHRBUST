package com.glassous.betterhrbust.feature.classrooms

import com.glassous.betterhrbust.core.model.ClassroomDaySchedule
import com.glassous.betterhrbust.core.model.ClassroomOccupancy
import com.glassous.betterhrbust.core.model.ClassroomRoom
import com.glassous.betterhrbust.core.parser.ClassroomFreeRange
import com.glassous.betterhrbust.core.parser.ClassroomScheduleLogic

internal enum class RoomAvailabilityStatus { MATCHING, SHORT_ONLY, FULL, UNKNOWN }

/** Free slots can only be inferred from actual per-day classroom rows returned by the server. */
internal data class RoomSummary(
    val key: String,
    val room: ClassroomRoom,
    val knownDays: Set<Int>,
    val expectedDays: Set<Int>,
    val allRanges: List<ClassroomFreeRange>,
    val occupiedCount: Int,
    val ranges: List<ClassroomFreeRange> = allRanges
) {
    val labels: List<String> get() = ranges.map(ClassroomScheduleLogic::formatRange)
    val freeSpan: Int get() = ranges.sumOf { it.span }
    val complete: Boolean get() = expectedDays.isNotEmpty() && knownDays.containsAll(expectedDays)
    val status: RoomAvailabilityStatus get() = when {
        ranges.isNotEmpty() -> RoomAvailabilityStatus.MATCHING
        allRanges.isNotEmpty() -> RoomAvailabilityStatus.SHORT_ONLY
        complete && occupiedCount == expectedDays.size * ClassroomScheduleLogic.SECTION_COUNT -> RoomAvailabilityStatus.FULL
        else -> RoomAvailabilityStatus.UNKNOWN
    }
}

internal object ClassroomAvailability {
    val WeekDays = (1..7).toSet()

    private fun roomKey(room: ClassroomRoom): String =
        if (room.id.isNotBlank()) "id:${room.id}" else "name:${room.name.trim()}"

    private data class Accumulator(
        var room: ClassroomRoom,
        val perDay: MutableMap<Int, MutableList<ClassroomOccupancy>> = linkedMapOf(),
        val uncertainDays: MutableSet<Int> = linkedSetOf(),
    )

    private fun validOccupancy(item: ClassroomOccupancy, day: Int): Boolean =
        item.day == day && item.start in 1..ClassroomScheduleLogic.SECTION_COUNT &&
            item.span > 0 && item.start.toLong() + item.span - 1L <= ClassroomScheduleLogic.SECTION_COUNT

    fun summarize(schedules: Map<Int,ClassroomDaySchedule>, expectedDays: Set<Int>,
                  preferredDay: Int): List<RoomSummary> {
        val byRoom = linkedMapOf<String,Accumulator>()
        for (day in expectedDays.sorted()) {
            val schedule = schedules[day] ?: continue
            for (room in schedule.rooms) {
                if (room.name.isBlank() && room.id.isBlank()) continue
                val key = roomKey(room)
                val acc = byRoom.getOrPut(key) { Accumulator(room) }
                if (day == preferredDay) acc.room = room
                // If a room's row is inconsistent, do not manufacture free slots from an ignored record.
                if (room.occupancy.any { !validOccupancy(it,day) }) {
                    acc.uncertainDays.add(day)
                    acc.perDay.remove(day)
                } else if (day !in acc.uncertainDays) {
                    acc.perDay.getOrPut(day) { mutableListOf() }.addAll(room.occupancy)
                }
            }
        }
        return byRoom.map { (key,acc) ->
            val known = acc.perDay.keys.toSet()
            val occupied = acc.perDay.values.flatten()
            val ranges = known.sorted().flatMap { day ->
                ClassroomScheduleLogic.dayRanges(acc.perDay.getValue(day),day,minSpan=1)
            }
            RoomSummary(key,acc.room.copy(occupancy=occupied),known,expectedDays,ranges,
                ClassroomScheduleLogic.occupiedSections(occupied))
        }.sortedWith(compareByDescending<RoomSummary> { it.freeSpan }
            .thenBy { it.occupiedCount }.thenBy { it.room.name }.thenBy { it.key })
    }

    fun filter(items: List<RoomSummary>, search: String, minimum: Int, onlyFree: Boolean): List<RoomSummary> {
        val keyword = search.trim()
        return items.mapNotNull { item ->
            if (keyword.isNotEmpty() && !item.room.name.contains(keyword,ignoreCase=true) &&
                !item.room.roomType.contains(keyword,ignoreCase=true)) return@mapNotNull null
            val matching = item.allRanges.filter { it.span >= minimum.coerceAtLeast(1) }
            if (onlyFree && matching.isEmpty()) return@mapNotNull null
            item.copy(ranges=matching)
        }.sortedWith(compareByDescending<RoomSummary>{ it.freeSpan }
            .thenByDescending { it.ranges.maxOfOrNull(ClassroomFreeRange::span) ?: 0 }
            .thenBy { it.occupiedCount }.thenBy { it.room.name }.thenBy { it.key })
    }

    fun statusLabel(status: RoomAvailabilityStatus, threshold: Int): String = when (status) {
        RoomAvailabilityStatus.MATCHING -> "有空档"
        RoomAvailabilityStatus.SHORT_ONLY -> "空档不足连续 ${threshold.coerceAtLeast(1)} 节"
        RoomAvailabilityStatus.FULL -> "所查时段已排满"
        RoomAvailabilityStatus.UNKNOWN -> "占用信息待确认"
    }

    fun nextLimit(current: Int,total: Int,step: Int=30): Int =
        (current.coerceAtLeast(0).toLong()+step.coerceAtLeast(1)).coerceAtMost(total.coerceAtLeast(0).toLong()).toInt()
}
