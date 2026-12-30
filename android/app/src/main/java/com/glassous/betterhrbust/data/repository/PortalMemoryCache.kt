package com.glassous.betterhrbust.data.repository

/** A refresh boundary and a per-key request identity prevent belated responses restoring old cache. */
internal class PortalMemoryCache(private val ttlMillis: Long) {
    data class Key(val endpoint: String, val resource: String)
    data class Ticket(val key: Key, val generation: Long, val sequence: Long)
    sealed interface Lookup {
        data class Hit(val value: Any, val at: Long) : Lookup
        data class Miss(val ticket: Ticket) : Lookup
    }
    private data class Entry(val value: Any, val at: Long)
    private val entries = mutableMapOf<Key, Entry>()
    private val latest = mutableMapOf<Key, Long>()
    private var generation = 0L
    private var sequence = 0L
    @Volatile var lastSuccessAt: Long = 0L
        private set

    @Synchronized fun begin(key: Key, force: Boolean, now: Long): Lookup {
        val hit = entries[key]
        if (!force && hit != null && now >= hit.at && now - hit.at < ttlMillis) {
            lastSuccessAt = maxOf(lastSuccessAt, hit.at)
            return Lookup.Hit(hit.value, hit.at)
        }
        val ticket = Ticket(key, generation, ++sequence)
        latest[key] = ticket.sequence
        return Lookup.Miss(ticket)
    }

    @Synchronized fun publish(ticket: Ticket, value: Any, at: Long): Boolean {
        if (ticket.generation != generation || latest[ticket.key] != ticket.sequence) return false
        entries[ticket.key] = Entry(value, at)
        latest.remove(ticket.key)
        lastSuccessAt = maxOf(lastSuccessAt, at)
        return true
    }

    @Synchronized fun clear() {
        generation++
        entries.clear()
        latest.clear()
    }
}
