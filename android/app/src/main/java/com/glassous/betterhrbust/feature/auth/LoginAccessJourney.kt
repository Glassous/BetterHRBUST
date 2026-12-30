package com.glassous.betterhrbust.feature.auth

/** The selected network route and the route on which an academic challenge was obtained. */
internal data class LoginAccessJourney(
    val mode: String? = null,
    val route: String? = null,
    val revision: Long = 0L,
) {
    data class Ticket(val mode: String, val route: String, val revision: Long, val gatewayEpoch: Long)
    enum class Stage { PREPARING, CUSTOM_ADDRESS, GATEWAY, ACADEMIC, AUTHENTICATING }

    fun selecting(mode: String) = copy(mode = mode, route = null, revision = revision + 1)
    fun applied(mode: String, route: String) = copy(mode = mode, route = route, revision = revision + 1)

    fun ticket(activeRoute: String, gatewayReady: Boolean, gatewayEpoch: Long): Ticket? {
        val name = mode?.takeIf { it in setOf("direct", "atrust", "custom") } ?: return null
        val endpoint = route?.takeIf { it == activeRoute } ?: return null
        if (name == "atrust" && !gatewayReady) return null
        return Ticket(name, endpoint, revision, if (name == "atrust") gatewayEpoch else 0)
    }

    fun stage(ticket: Ticket?, authenticating: Boolean): Stage = when {
        authenticating -> Stage.AUTHENTICATING
        mode == "custom" && route == null -> Stage.CUSTOM_ADDRESS
        route == null -> Stage.PREPARING
        mode == "atrust" && ticket == null -> Stage.GATEWAY
        ticket == null -> Stage.PREPARING
        else -> Stage.ACADEMIC
    }

    companion object {
        /** Never submit a challenge that came from a previous endpoint or gateway session. */
        fun canSubmit(live: Ticket?, challenge: Ticket?, busy: Boolean, challengeLoading: Boolean): Boolean =
            live != null && live == challenge && !busy && !challengeLoading
    }
}

/** Actual completed items, including failures; pending items are never counted as complete. */
internal data class LoginSyncProgress(val handled: Int, val total: Int) {
    val fraction: Float get() = if (total == 0) 0f else handled.toFloat() / total

    companion object {
        fun <T> from(successes: Set<T>, failures: Set<T>, pending: Set<T>): LoginSyncProgress? {
            val all = successes + failures + pending
            if (all.isEmpty()) return null
            return LoginSyncProgress((all - pending).size, all.size)
        }
    }
}
