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
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.mobile.app.ApiClientController
import org.jellyfin.mobile.app.AppPreferences
import org.jellyfin.mobile.data.dao.DownloadDao
import org.jellyfin.mobile.data.entity.DownloadEntity
import org.jellyfin.mobile.downloads.DownloadManager
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.extensions.tvShowsApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.LocationType
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Loads the next episodes after somebody saw one from the phone. Only for those who switched it on. */
class NextEpisodes(
    private val context: Context,
    private val preferences: AppPreferences,
    private val clients: ApiClientController,
    private val downloads: DownloadDao,
    private val manager: DownloadManager,
) {
    /** They may have seen it on a plane, so it waits for a connection */
    fun onSeen(download: DownloadEntity) {
        val series = download.item.seriesId ?: return
        if (preferences.nextEpisodes == 0) return
        val work = OneTimeWorkRequestBuilder<TakeNextEpisodes>()
            .setInputData(
                workDataOf(
                    TakeNextEpisodes.SERVER to download.serverId,
                    TakeNextEpisodes.USER to download.userId,
                    TakeNextEpisodes.SERIES to series.toString(),
                    TakeNextEpisodes.EPISODE to download.itemId.toString(),
                ),
            )
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("pipflick_next_$series", ExistingWorkPolicy.REPLACE, work)
    }

    suspend fun take(serverId: Long, userId: Long, series: UUID, episode: UUID) = withContext(Dispatchers.IO) {
        // Somebody else may use the app by now
        val account = clients.loadSavedServerUser()?.takeIf { it.server.id == serverId && it.user.id == userId } ?: return@withContext
        val count = preferences.nextEpisodes
        if (count == 0) return@withContext
        val following = clients.getApiClient(serverId, userId).tvShowsApi.getEpisodes(
            seriesId = series,
            startItemId = episode,
            fields = setOf(ItemFields.MEDIA_SOURCES),
            enableUserData = true,
            limit = count + SPARE,
        ).content.items
        val next = pickNext(following, episode, count)
        // Also what they removed or stopped: they did not want it
        val known = downloads.getDownloadsByItemIds(next.map { it.id }).filter { it.serverId == serverId }.map { it.itemId }
        val missing = next.filterNot { it.id in known }
        val sizes = missing.map { it.mediaSources?.firstOrNull()?.size ?: 0L }
        val wanted = missing.take(howManyFit(sizes, context.getExternalFilesDir(null)?.usableSpace ?: 0L))
        if (wanted.isNotEmpty()) manager.enqueueItems(account.server, account.user, wanted.map { it.id })
    }

    companion object {
        /** The episode itself comes first, and there may be some that nobody has */
        private const val SPARE = 5

        /** What happens by itself does not fill up the phone */
        const val LEAVE_FREE = 1_000_000_000L

        fun pickNext(following: List<BaseItemDto>, episode: UUID, count: Int): List<BaseItemDto> = following
            .dropWhile { it.id != episode }
            .drop(1)
            .filter { it.locationType != LocationType.VIRTUAL && it.parentIndexNumber != 0 }
            // Who watches a series again wants the seen ones too
            .let { all -> all.filterNot { it.userData?.played == true }.ifEmpty { all } }
            .take(count)

        /** How many of these sizes. In their order, so nobody misses one in the middle. */
        fun howManyFit(sizes: List<Long>, free: Long): Int {
            var left = free - LEAVE_FREE
            return sizes.takeWhile { size ->
                left -= size
                left >= 0
            }.size
        }
    }
}

class TakeNextEpisodes(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val next: NextEpisodes by inject()

    override suspend fun doWork(): Result = try {
        next.take(
            serverId = inputData.getLong(SERVER, 0),
            userId = inputData.getLong(USER, 0),
            series = UUID.fromString(inputData.getString(SERIES)),
            episode = UUID.fromString(inputData.getString(EPISODE)),
        )
        Result.success()
    } catch (e: InvalidStatusException) {
        Timber.w(e, "The server does not say what comes next")
        Result.failure()
    } catch (e: ApiClientException) {
        Timber.i(e, "The next episodes wait for a connection")
        Result.retry()
    }

    companion object {
        const val SERVER = "server"
        const val USER = "user"
        const val SERIES = "series"
        const val EPISODE = "episode"
    }
}
