package com.glassous.betterhrbust.feature.classrooms

/** A request is valid only while its selection lane and login snapshot are current. */
internal data class ClassroomQueryOwner(val username: String, val studentId: String, val loginAt: Long)
internal data class ClassroomQueryScope(val area: String, val building: String, val week: Int)
internal data class ClassroomDayQuery(val scope: ClassroomQueryScope, val day: Int)

internal enum class ClassroomQueryLane { OPTIONS, DAY, WEEK }
internal enum class ClassroomRetry { OPTIONS, AREA, DAY, WEEK }

internal class ClassroomQueryGate {
    data class Ticket internal constructor(
        internal val lane: ClassroomQueryLane,
        internal val serial: Long,
        internal val owner: ClassroomQueryOwner?
    )

    private val serials = LongArray(ClassroomQueryLane.entries.size)

    fun begin(lane: ClassroomQueryLane, owner: ClassroomQueryOwner?): Ticket {
        invalidate(lane)
        return Ticket(lane, serials[lane.ordinal], owner)
    }

    fun invalidate(vararg lanes: ClassroomQueryLane) {
        lanes.forEach { serials[it.ordinal]++ }
    }

    fun isCurrent(ticket: Ticket, owner: ClassroomQueryOwner?): Boolean =
        ticket.owner != null && ticket.owner == owner && serials[ticket.lane.ordinal] == ticket.serial

    fun isCurrentFor(ticket: Ticket, uiOwner: ClassroomQueryOwner?, latestOwner: ClassroomQueryOwner?): Boolean =
        isCurrent(ticket, uiOwner) && isCurrent(ticket, latestOwner)
}
