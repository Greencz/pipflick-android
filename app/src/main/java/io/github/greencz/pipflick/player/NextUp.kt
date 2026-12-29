package io.github.greencz.pipflick.player

/**
 * When to say what comes next: with the credits when the server knows where they start, or shortly before the end.
 */
object NextUp {
    private const val BEFORE_THE_END = 30_000L

    /** What is shorter than this is no episode, and a card would cover half of it */
    private const val SHORTEST = 120_000L

    /**
     * Milliseconds until the next one starts, or null when it is too early to say so
     */
    fun startsIn(position: Long, duration: Long, creditsStart: Long?): Long? {
        if (duration < SHORTEST) return null
        val shortlyBefore = duration - BEFORE_THE_END
        val from = creditsStart?.takeIf { it > duration / 2 }?.coerceAtMost(shortlyBefore) ?: shortlyBefore
        return (duration - position).takeIf { position >= from && it > 0 }
    }
}
