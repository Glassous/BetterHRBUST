package com.glassous.betterhrbust.feature.dashboard

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Transfer temporary media ownership only after a replacement is available. */
internal suspend fun <T : Any> replaceCoverDraft(
    previous: T?,
    load: suspend () -> T,
    discard: (T?) -> Unit,
    canPublish: () -> Boolean = { true },
    publish: (T) -> Unit
) {
    val replacement = load()
    try {
        currentCoroutineContext().ensureActive()
        if (!canPublish()) {
            if (replacement !== previous) discard(replacement)
            return
        }
        publish(replacement)
    } catch (error: Throwable) {
        if (replacement !== previous) discard(replacement)
        throw error
    }
    if (previous !== replacement) discard(previous)
}

/** A cancelled IO→UI handoff can drop a decoded temporary file before the caller sees it. */
internal suspend fun <T : Any> loadOwnedCover(
    dispatcher: CoroutineDispatcher,
    discard: (T) -> Unit,
    load: suspend () -> T
): T {
    var owned: T? = null
    return try {
        withContext(dispatcher) { load().also { owned = it } }
    } catch (cancelled: CancellationException) {
        owned?.let(discard)
        throw cancelled
    }
}
