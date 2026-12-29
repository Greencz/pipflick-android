package io.github.greencz.pipflick.player

/**
 * Stops a film for somebody who falls asleep. Knows nothing about Android, so it can be tested.
 */
class SleepTimer(private val now: () -> Long) {
    var choice: SleepChoice = SleepChoice.Off
        private set
    private var endsAt = 0L

    fun choose(choice: SleepChoice) {
        this.choice = choice
        endsAt = if (choice is SleepChoice.After) now() + choice.minutes * MINUTE else 0L
    }

    /**
     * Milliseconds until the film stops, or null when no time was chosen
     */
    fun left(): Long? = if (choice is SleepChoice.After) (endsAt - now()).coerceAtLeast(0L) else null

    /**
     * How loud the film is, 0 to 1. It gets quiet slowly, because a sudden silence wakes people up.
     */
    fun volume(): Float = left()?.let { (it.toFloat() / FADE).coerceIn(0f, 1f) } ?: 1f

    companion object {
        const val MINUTE = 60_000L
        const val FADE = 15_000L

        /** From here on the screen says that the film will stop */
        const val WARNING = 60_000L
    }
}

sealed interface SleepChoice {
    data object Off : SleepChoice
    data object EndOfThis : SleepChoice
    data class After(val minutes: Int) : SleepChoice
}
