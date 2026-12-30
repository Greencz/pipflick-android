package io.github.greencz.pipflick.offline

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.mobile.app.ApiClientController
import org.jellyfin.mobile.data.entity.DownloadEntity
import org.jellyfin.mobile.downloads.DownloadStatus
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.model.api.UserItemDataDto
import timber.log.Timber
import java.time.ZoneId

/** Which films on the phone somebody saw to the end, here or on any other screen. */
class SeenDownloads(
    private val places: OfflinePlaces,
    private val clients: ApiClientController,
) {
    /** What the server knows about them, by their id on the phone. Nothing without a connection. */
    suspend fun ask(downloads: List<DownloadEntity>): Map<Long, UserItemDataDto> = withContext(Dispatchers.IO) {
        downloads.groupBy { it.serverId to it.userId }
            .flatMap { (account, all) -> all.chunked(AT_ONCE).map { account to it } }
            .flatMap { (account, some) -> ask(account.first, account.second, some) }
            .toMap()
    }

    private suspend fun ask(serverId: Long, userId: Long, downloads: List<DownloadEntity>): List<Pair<Long, UserItemDataDto>> = try {
        val items = clients.getApiClient(serverId, userId).itemsApi
            .getItems(ids = downloads.map { it.itemId }, enableUserData = true)
            .content.items.associateBy { it.id }
        downloads.mapNotNull { download -> items[download.itemId]?.userData?.let { download.id to it } }
    } catch (e: ApiClientException) {
        Timber.i(e, "No connection, only what was seen on the phone counts")
        emptyList()
    }

    fun find(downloads: List<DownloadEntity>, theirs: Map<Long, UserItemDataDto>): Set<Long> = downloads
        .filter { it.status == DownloadStatus.DOWNLOADED }
        .filter { isSeen(places.find(it.serverId, it.userId, it.itemId), theirs[it.id]) }
        .map { it.id }
        .toSet()

    companion object {
        private const val AT_ONCE = 50

        /** The one who watched last is right. Somebody who is in the middle of it again still needs it. */
        fun isSeen(mine: OfflinePlace?, theirs: UserItemDataDto?): Boolean {
            val at = theirs?.lastPlayedDate?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: 0L
            return when {
                theirs == null -> mine?.isSeen == true
                mine != null && mine.at >= at -> mine.isSeen
                else -> theirs.played && theirs.playbackPositionTicks == 0L
            }
        }
    }
}
