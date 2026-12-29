package io.github.greencz.pipflick.offline

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Where somebody stopped in a film that plays from the phone. The server hears about it once there is a connection.
 */
@Serializable
data class OfflinePlace(
    val serverId: Long,
    val userId: Long,
    val itemId: String,
    val position: Long,
    val runTime: Long,
    val isSeen: Boolean,
    val at: Long,
    val isSent: Boolean = false,
) {
    val key: String get() = "$serverId/$userId/$itemId"

    /** Somebody who saw the end starts from the beginning next time */
    val startsAt: Duration get() = if (isSeen) Duration.ZERO else position.milliseconds

    companion object {
        private const val SEEN = 0.9
        private const val STARTED = 0.02

        /** Like on the server: the credits are not part of the film, and the first moments do not count */
        @Suppress("LongParameterList")
        fun of(
            serverId: Long,
            userId: Long,
            itemId: UUID,
            position: Long,
            runTime: Long,
            hasEnded: Boolean,
            now: Long,
        ): OfflinePlace {
            val part = if (runTime > 0) position.toDouble() / runTime else 0.0
            val isSeen = hasEnded || part >= SEEN
            val place = if (isSeen || part < STARTED) 0 else position
            return OfflinePlace(serverId, userId, itemId.toString(), place, runTime, isSeen, now)
        }
    }
}

/** Not in the database of the app, so that a new version of Jellyfin for Android can change that one freely */
class OfflinePlaces(context: Context) {
    private val saved = context.getSharedPreferences("pipflick_places", Context.MODE_PRIVATE)

    /** Counts the changes, so that a list on the screen can follow them */
    private val counter = MutableStateFlow(0)
    val changes: StateFlow<Int> get() = counter

    /** Whether the next episode starts by itself. The server knows, but not on a plane. */
    val goesOn: Boolean get() = saved.getBoolean(GOES_ON, true)

    fun rememberGoesOn(isOn: Boolean) = saved.edit { putBoolean(GOES_ON, isOn) }

    fun find(serverId: Long, userId: Long, itemId: UUID): OfflinePlace? =
        read(saved.getString("$serverId/$userId/$itemId", null))

    fun keep(place: OfflinePlace) {
        saved.edit { putString(place.key, Json.encodeToString(place)) }
        counter.update { it + 1 }
    }

    fun waiting(): List<OfflinePlace> = saved.all.values.mapNotNull { read(it as? String) }.filterNot { it.isSent }

    /** Unless somebody watched on in the meantime */
    fun markSent(place: OfflinePlace) {
        val now = read(saved.getString(place.key, null))
        if (now?.at == place.at) keep(place.copy(isSent = true))
    }

    private fun read(json: String?): OfflinePlace? =
        json?.let { runCatching { Json.decodeFromString<OfflinePlace>(it) }.getOrNull() }

    private companion object {
        const val GOES_ON = "goes_on"
    }
}
