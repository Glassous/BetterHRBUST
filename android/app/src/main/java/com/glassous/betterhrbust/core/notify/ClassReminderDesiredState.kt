package com.glassous.betterhrbust.core.notify

/** Latest desired reminder wins when an asynchronous main-thread callback executes. */
internal class ClassReminderDesiredState<T : Any> {
    sealed interface Action<out T> {
        data object Start : Action<Nothing>
        data object Stop : Action<Nothing>
        data object Wait : Action<Nothing>
        data class Update<T>(val reminder: T) : Action<T>
    }

    @Volatile
    private var desired: T? = null

    fun update(reminder: T) { desired = reminder }

    fun clear() { desired = null }

    fun current(): T? = desired

    fun action(enteredForeground: Boolean, startPending: Boolean): Action<T> {
        val reminder = current()
        return when {
            reminder == null -> if (enteredForeground && !startPending) Action.Stop else Action.Wait
            enteredForeground -> Action.Update(reminder)
            startPending -> Action.Wait
            else -> Action.Start
        }
    }
}
