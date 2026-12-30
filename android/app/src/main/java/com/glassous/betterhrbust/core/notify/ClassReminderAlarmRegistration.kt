package com.glassous.betterhrbust.core.notify

/**
 * Only suppress a duplicate alarm after the system actually accepted it.
 * Exact permission can change between the permission check and registration.
 */
internal class ClassReminderAlarmRegistration {
    sealed interface Result {
        data object Unchanged : Result
        data class Registered(val exact: Boolean) : Result
        data class Failed(val cause: Exception) : Result
    }

    private data class Alarm(val targetMillis: Long, val exact: Boolean)
    private var registered: Alarm? = null

    @Synchronized
    fun schedule(
        targetMillis: Long,
        exactAllowed: Boolean,
        force: Boolean,
        register: (exact: Boolean) -> Unit
    ): Result {
        val requested = Alarm(targetMillis, exactAllowed)
        if (!force && registered == requested) return Result.Unchanged

        // A failed or interrupted registration may have left the preceding
        // alarm in place. Never mistake it for the newly requested alarm.
        registered = null
        return try {
            register(exactAllowed)
            registered = requested
            Result.Registered(exactAllowed)
        } catch (denied: SecurityException) {
            if (!exactAllowed) {
                Result.Failed(denied)
            } else {
                // Permission may have been revoked since canScheduleExactAlarms().
                // Remember the actual inexact fallback, so a later exact attempt
                // is not swallowed by the duplicate check.
                try {
                    register(false)
                    registered = Alarm(targetMillis, false)
                    Result.Registered(false)
                } catch (failure: Exception) {
                    Result.Failed(failure)
                }
            }
        } catch (failure: Exception) {
            Result.Failed(failure)
        }
    }

    @Synchronized
    fun cancel(cancelSystemAlarm: () -> Unit) {
        registered = null
        cancelSystemAlarm()
    }
}
