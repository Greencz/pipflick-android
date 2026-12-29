package io.github.greencz.pipflick.player

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource

/**
 * A film whose connection went away is not broken, so it waits and goes on from where it was. Knows nothing about the
 * player, so it can be tested.
 */
class LostConnection(private val now: () -> Long) {
    private var lostAt: Long? = null
    private var triedAt = 0L

    val isLost: Boolean get() = lostAt != null

    /**
     * @return false when it has been gone for so long that somebody should hear about it
     */
    fun onLost(): Boolean {
        val since = lostAt ?: now().also { lostAt = it }
        triedAt = now()
        return now() - since < PATIENCE
    }

    /** Whether it is time to try again. */
    fun shouldTry(): Boolean {
        if (lostAt == null || now() - triedAt < PAUSE) return false
        triedAt = now()
        return true
    }

    fun onBack() {
        lostAt = null
    }

    companion object {
        const val PAUSE = 3_000L

        /** A long tunnel, or a server that starts again */
        const val PATIENCE = 15 * 60_000L

        /** What stands in front of a server says these while the server itself is away */
        private val AWAY = setOf(502, 503, 504) + (520..524) + 530

        fun isMeantBy(error: PlaybackException): Boolean = isMeantBy(
            error.errorCode,
            generateSequence<Throwable>(error) { it.cause }
                .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                .firstOrNull()?.responseCode,
        )

        fun isMeantBy(errorCode: Int, answer: Int?): Boolean = when (errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            -> true
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> answer in AWAY
            else -> false
        }
    }
}
