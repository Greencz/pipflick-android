package io.github.greencz.pipflick.offline

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.mobile.data.dao.DownloadDao
import org.jellyfin.mobile.data.entity.DownloadEntity
import org.jellyfin.mobile.downloads.DownloadStatus
import org.jellyfin.mobile.events.ActivityEvent
import org.jellyfin.mobile.events.ActivityEventHandler
import org.jellyfin.mobile.player.interaction.PlayOptions
import org.jellyfin.sdk.model.api.MediaType
import java.util.UUID

/** Plays a film from the phone, and after an episode the later ones that are on it too. */
class PlayDownload(private val downloads: DownloadDao, private val events: ActivityEventHandler) {
    /** False when it is not on the phone, or not all of it yet. */
    suspend fun play(itemId: UUID): Boolean {
        val all = withContext(Dispatchers.IO) { downloads.getFinishedDownloads() }
        val wanted = all.find { it.itemId == itemId && it.item.mediaType == MediaType.VIDEO } ?: return false
        play(wanted, all)
        return true
    }

    fun play(download: DownloadEntity, all: List<DownloadEntity>) {
        val options = PlayOptions(
            ids = findQueue(download, all),
            mediaSourceId = download.itemId.toString(),
            startIndex = 0,
            startPosition = null,
            audioStreamIndex = null,
            subtitleStreamIndex = null,
            playFromDownloads = true,
        )
        events.emit(ActivityEvent.LaunchNativePlayer(options))
    }

    companion object {
        fun findQueue(download: DownloadEntity, all: List<DownloadEntity>): List<UUID> {
            val series = download.item.seriesId ?: return listOf(download.itemId)
            return all
                .filter { it.item.seriesId == series && it.status == DownloadStatus.DOWNLOADED && it.serverId == download.serverId }
                .sortedWith(compareBy({ it.item.parentIndexNumber }, { it.item.indexNumber }))
                .map { it.itemId }
                .dropWhile { it != download.itemId }
                .ifEmpty { listOf(download.itemId) }
        }
    }
}
