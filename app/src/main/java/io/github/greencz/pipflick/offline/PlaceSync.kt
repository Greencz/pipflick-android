package io.github.greencz.pipflick.offline

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.mobile.app.ApiClientController
import org.jellyfin.mobile.data.entity.DownloadEntity
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.model.api.UpdateUserItemDataDto
import org.jellyfin.sdk.model.api.UserItemDataDto
import org.jellyfin.sdk.model.extensions.inWholeTicks
import org.jellyfin.sdk.model.extensions.ticks
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** Keeps the place in a film the same on the phone and on the server. The one who watched last is right. */
class PlaceSync(
    private val context: Context,
    private val places: OfflinePlaces,
    private val clients: ApiClientController,
) {
    fun keep(download: DownloadEntity, position: Long, runTime: Long, hasEnded: Boolean): OfflinePlace {
        val now = System.currentTimeMillis()
        return OfflinePlace.of(download.serverId, download.userId, download.itemId, position, runTime, hasEnded, now).also(places::keep)
    }

    fun sendSoon() {
        val work = OneTimeWorkRequestBuilder<SendPlaces>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, work)
    }

    /** What waited while the phone was off, for example */
    fun sendWhatWaits() {
        if (places.waiting().isNotEmpty()) sendSoon()
    }

    /**
     * Where a film from the phone starts. Somebody may have watched on somewhere else, so the server is asked, but not for long.
     */
    suspend fun startOf(download: DownloadEntity): Duration {
        val mine = places.find(download.serverId, download.userId, download.itemId)
        val theirs = withTimeoutOrNull(ASK_FOR) { ask(download) } ?: download.item.userData.takeIf { mine == null }
        return when {
            theirs == null -> mine?.startsAt ?: Duration.ZERO
            mine == null || theirs.playedAt() > mine.at -> theirs.playbackPositionTicks.ticks
            else -> mine.startsAt
        }
    }

    private suspend fun ask(download: DownloadEntity): UserItemDataDto? = withContext(Dispatchers.IO) {
        try {
            clients.getApiClient(download.serverId, download.userId).itemsApi.getItemUserData(download.itemId).content
        } catch (e: ApiClientException) {
            Timber.i(e, "No connection, the place on the phone counts")
            null
        }
    }

    /**
     * @return false when it is worth another try
     */
    suspend fun send(): Boolean = withContext(Dispatchers.IO) {
        places.waiting().map { place -> send(place) }.all { it }
    }

    private suspend fun send(place: OfflinePlace): Boolean = try {
        send(clients.getApiClient(place.serverId, place.userId), place)
        places.markSent(place)
        true
    } catch (e: InvalidStatusException) {
        // The film or the account is gone. Asking again does not bring it back.
        Timber.w(e, "The server does not want this place")
        val isGone = e.status in GONE
        if (isGone) places.markSent(place)
        isGone
    } catch (e: ApiClientException) {
        Timber.i(e, "The place waits for a connection")
        false
    }

    private suspend fun send(api: ApiClient, place: OfflinePlace) {
        val itemId = UUID.fromString(place.itemId)
        if (api.itemsApi.getItemUserData(itemId).content.playedAt() > place.at) return
        val change = UpdateUserItemDataDto(
            playbackPositionTicks = place.position.milliseconds.inWholeTicks,
            // Not false, or a film that was seen before would be new again
            played = if (place.isSeen) true else null,
            lastPlayedDate = Instant.ofEpochMilli(place.at).atZone(ZoneId.systemDefault()).toLocalDateTime(),
        )
        api.itemsApi.updateItemUserData(itemId = itemId, data = change)
    }

    /** The SDK turns the times of the server into the time of the phone, and back */
    private fun UserItemDataDto.playedAt(): Long =
        lastPlayedDate?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: 0L

    private companion object {
        const val NAME = "pipflick_places"
        const val ASK_FOR = 1500L
        val GONE = listOf(400, 401, 403, 404)
    }
}

class SendPlaces(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val sync: PlaceSync by inject()

    override suspend fun doWork(): Result = if (sync.send()) Result.success() else Result.retry()
}
