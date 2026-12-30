package org.jellyfin.mobile.downloads

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import io.github.greencz.pipflick.offline.DownloadNews
import io.github.greencz.pipflick.offline.DownloadProgress
import io.github.greencz.pipflick.offline.DownloadRefusedException
import io.github.greencz.pipflick.offline.FilmFolder
import io.github.greencz.pipflick.offline.SubtitleFiles
import io.github.greencz.pipflick.offline.checkRoomFor
import io.github.greencz.pipflick.offline.isPhoneFull
import java.io.IOException
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import org.jellyfin.mobile.app.ApiClientController
import org.jellyfin.mobile.app.StorageManager
import org.jellyfin.mobile.data.dao.DownloadDao
import org.jellyfin.mobile.data.entity.DownloadFileEntity
import org.jellyfin.mobile.data.entity.DownloadFiles
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.imageApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.subtitleApi
import org.jellyfin.sdk.model.api.ImageFormat
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.MediaStreamType
import timber.log.Timber

class DownloadQueue(
    private val context: Context,
    private val apiClientController: ApiClientController,
    private val downloadDao: DownloadDao,
    private val downloadNotificationManager: DownloadNotificationManager,
    private val storageManager: StorageManager,
    private val progress: DownloadProgress,
    private val news: DownloadNews,
    okHttpClient: OkHttpClient,
) {
    private data class QueuedFile(val file: DownloadFileEntity, val remoteUri: Uri, val size: Long = 0)

    private val _downloader = FileDownloader(okHttpClient)
    private val _downloads = mutableListOf<DownloadFiles>()

    suspend fun prepare(): Boolean {
        val queuedDownloads = downloadDao.getQueuedDownloads()
        _downloads.clear()
        _downloads.addAll(queuedDownloads)
        return _downloads.any()
    }

    suspend fun process() {
        while (_downloads.any()) {
            val iterator = _downloads.iterator()
            while (iterator.hasNext()) {
                val downloadWithFiles = iterator.next()
                process(downloadWithFiles)
                iterator.remove()
            }

            // Refetch the queued downloads
            prepare()
        }
    }

    private suspend fun process(downloadWithFiles: DownloadFiles) {
        // Mark as downloading
        downloadDao.update(downloadWithFiles.download.copy(status = DownloadStatus.DOWNLOADING))
        val api = apiClientController.getApiClient(downloadWithFiles.download.serverId, downloadWithFiles.download.userId)
        val name = downloadWithFiles.download.getDisplayName(context).orEmpty()

        try {
            val queuedFiles = prepareFiles(api, downloadWithFiles)

            val notificationProgressCallback = downloadNotificationManager.downloadFile(
                downloadWithFiles.download.id,
                name,
            )

            for (queuedFile in queuedFiles) {
                if (queuedFile.file.type != DownloadFileType.ITEM) {
                    downloadExtra(api, queuedFile)
                    continue
                }
                download(api, queuedFile) { done, total ->
                    progress.report(downloadWithFiles.download.id, done, total)
                    notificationProgressCallback.onProgress(done, total)
                }
            }

            downloadDao.update(downloadWithFiles.download.copy(status = DownloadStatus.DOWNLOADED))
            news.sayReady(name)
        } catch (e: CancellationException) {
            // The download could've been canceled by the app, in which case we need to refresh it before making changes
            val download = downloadDao.getDownload(downloadWithFiles.download.id)
            if (download?.status == DownloadStatus.DOWNLOADING) {
                downloadDao.update(download.copy(status = DownloadStatus.QUEUED))
            }
            throw e
        } catch (e: Exception) {
            // The connection comes back. Anything else does not get better by itself, and the others do not wait for it.
            val isWaiting = e is IOException && !e.isPhoneFull()
            downloadDao.update(downloadWithFiles.download.copy(status = if (isWaiting) DownloadStatus.QUEUED else DownloadStatus.ERROR))
            if (isWaiting) throw e
            Timber.w(e, "This download does not work")
            news.sayFailed(name, e)
        } finally {
            progress.end(downloadWithFiles.download.id)
        }
    }

    /** Subtitles and the picture. The film is worth having without them. */
    private suspend fun downloadExtra(api: ApiClient, queuedFile: QueuedFile) = try {
        download(api, queuedFile, FileDownloader.ProgressCallback.Empty)
    } catch (e: IOException) {
        Timber.w(e, "No %s for this download", queuedFile.file.type)
    } catch (e: DownloadRefusedException) {
        Timber.w(e, "No %s for this download", queuedFile.file.type)
    }

    private suspend fun download(
        api: ApiClient,
        queuedFile: QueuedFile,
        progressCallback: FileDownloader.ProgressCallback,
    ) {
        val (file, remoteUri, size) = queuedFile

        // Verify downloaded files and skip if valid
        if (file.status == DownloadStatus.DOWNLOADED && file.size > 0) {
            val documentFile = FilmFolder.fileAt(context, file.uri)
            if (documentFile?.exists() == true && documentFile.length() == file.size) return
        }

        val fileDescriptor = context.contentResolver.openFileDescriptor(file.uri, "rw")
            ?: error("Unable to open file descriptor for ${file.fileName}")

        downloadDao.updateFile(file.copy(status = DownloadStatus.DOWNLOADING))

        try {
            fileDescriptor.checkRoomFor(size)
            _downloader.downloadAndSave(
                api = api,
                from = remoteUri,
                to = fileDescriptor,
                progressCallback = progressCallback,
            )

            // Update file record with final size and status
            downloadDao.updateFile(
                file.copy(
                    size = FilmFolder.fileAt(context, file.uri)?.length() ?: 0L,
                    status = DownloadStatus.DOWNLOADED,
                ),
            )
        } catch (e: IOException) {
            downloadDao.updateFile(file.copy(status = DownloadStatus.QUEUED))
            throw e
        } catch (e: Exception) {
            downloadDao.updateFile(file.copy(status = DownloadStatus.ERROR))
            throw e
        }
    }

    private suspend fun prepareFiles(api: ApiClient, downloadWithFiles: DownloadFiles): List<QueuedFile> {
        val storageLocation = storageManager.getStorageLocation()
        val itemLocation = storageLocation?.findFile(downloadWithFiles.download.path)
            ?: storageLocation?.createDirectory(downloadWithFiles.download.path)
            ?: error("Unable to find or create folder ${downloadWithFiles.download.path}")

        return buildList {
            // Add image as first item so it can be shown in UI during downloads
            preparePrimaryImageFile(api, downloadWithFiles, itemLocation)?.let(::add)

            prepareSubtitles(api, downloadWithFiles, itemLocation).let(::addAll)

            // Add main item last as it is (often) the largest and important file
            prepareMainFile(api, downloadWithFiles, itemLocation).let(::add)
        }
    }

    private suspend fun prepareMainFile(
        api: ApiClient,
        downloadWithFiles: DownloadFiles,
        itemLocation: DocumentFile,
    ) = QueuedFile(
        file = createOrUpdateFile(
            filter = { it.type == DownloadFileType.ITEM },
            downloadWithFiles = downloadWithFiles,
            itemLocation = itemLocation,
            type = DownloadFileType.ITEM,
            fileName = downloadWithFiles.download.item.path?.replace(Regex("^.*[\\\\/]"), "") ?: error("Missing item path"),
        ),
        remoteUri = api.libraryApi.getDownloadUrl(downloadWithFiles.download.item.id).toUri(),
        size = downloadWithFiles.download.item.mediaSources?.firstOrNull()?.size ?: 0,
    )

    private suspend fun prepareSubtitles(
        api: ApiClient,
        downloadWithFiles: DownloadFiles,
        itemLocation: DocumentFile,
    ): List<QueuedFile> {
        val source = downloadWithFiles.download.item.mediaSources?.firstOrNull() ?: return emptyList()
        val streams = source.mediaStreams.orEmpty().filter { it.type == MediaStreamType.SUBTITLE && it.isExternal }
        return streams.mapNotNull { stream ->
            val format = SubtitleFiles.formatOf(stream.codec) ?: return@mapNotNull null
            val fileName = SubtitleFiles.nameFor(stream.index, format)
            QueuedFile(
                file = createOrUpdateFile(
                    filter = { it.type == DownloadFileType.SUBTITLE && it.fileName == fileName },
                    downloadWithFiles = downloadWithFiles,
                    itemLocation = itemLocation,
                    type = DownloadFileType.SUBTITLE,
                    fileName = fileName,
                ),
                remoteUri = api.subtitleApi.getSubtitleUrl(
                    routeItemId = downloadWithFiles.download.item.id,
                    routeMediaSourceId = requireNotNull(source.id),
                    routeIndex = stream.index,
                    routeFormat = format,
                ).toUri(),
            )
        }
    }

    private suspend fun preparePrimaryImageFile(
        api: ApiClient,
        downloadWithFiles: DownloadFiles,
        itemLocation: DocumentFile
    ): QueuedFile? = downloadWithFiles.download.item.imageTags?.get(ImageType.PRIMARY)?.let { imageTag ->
        QueuedFile(
            file = createOrUpdateFile(
                filter = { it.type == DownloadFileType.IMAGE_PRIMARY },
                downloadWithFiles = downloadWithFiles,
                itemLocation = itemLocation,
                type = DownloadFileType.IMAGE_PRIMARY,
                fileName = "primary.webp",
            ),
            remoteUri = api.imageApi.getItemImageUrl(
                itemId = downloadWithFiles.download.item.id,
                imageType = ImageType.PRIMARY,
                tag = imageTag,
                format = ImageFormat.WEBP,
            ).toUri()
        )
    }

    private suspend fun createOrUpdateFile(
        filter: (DownloadFileEntity) -> Boolean,
        downloadWithFiles: DownloadFiles,
        itemLocation: DocumentFile,
        type: DownloadFileType,
        fileName: String,
    ): DownloadFileEntity {
        var downloadFile = downloadWithFiles.files.firstOrNull(filter)

        val file = itemLocation.findFile(fileName)
            ?: itemLocation.createFile("", fileName)
            ?: error("Unable to create file $fileName")

        if (downloadFile != null) {
            downloadFile = downloadFile.copy(
                type = type,
                size = 0L,
                fileName = fileName,
                uri = file.uri,
                status = DownloadStatus.QUEUED,
            )
            downloadDao.updateFile(downloadFile)
            return downloadFile
        } else {
            downloadFile = DownloadFileEntity(
                downloadId = downloadWithFiles.download.id,
                type = type,
                size = 0L,
                fileName = fileName,
                uri = file.uri,
                status = DownloadStatus.QUEUED,
            )

            val id = downloadDao.insertFile(downloadFile)
            downloadFile = downloadFile.copy(id = id)
            return downloadFile
        }
    }
}
