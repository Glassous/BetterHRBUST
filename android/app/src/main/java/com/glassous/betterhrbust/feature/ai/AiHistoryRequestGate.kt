package com.glassous.betterhrbust.feature.ai

/** A delayed load may complete only for the most recent intent and the same account. */
internal class AiHistoryRequestGate {
    data class Ticket(val owner: String, val revision: Long)
    private var revision = 0L

    fun begin(owner: String?): Ticket? {
        val next = ++revision
        return owner?.takeUnless { it.isBlank() }?.let { Ticket(it, next) }
    }

    fun invalidate() { revision++ }

    fun accepts(ticket: Ticket, currentOwner: String?): Boolean =
        ticket.revision == revision && ticket.owner == currentOwner
}

/** Main-thread persistence snapshots need strict order even if actions share a millisecond. */
internal fun nextAiHistoryTime(previous: Long, wallTime: Long): Long =
    maxOf(if (previous == Long.MAX_VALUE) previous else previous + 1, wallTime)
