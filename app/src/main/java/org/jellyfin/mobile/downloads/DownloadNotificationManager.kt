package org.jellyfin.mobile.downloads

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.PendingIntentCompat
import androidx.core.content.getSystemService
import androidx.work.ForegroundInfo
import io.github.greencz.pipflick.offline.DownloadNews
import org.jellyfin.mobile.R
import org.jellyfin.mobile.utils.AndroidVersion

class DownloadNotificationManager(
    val context: Context,
) {
    companion object {
        const val CHANNEL_ID = "downloads"
        const val NOTIFICATION_ID = 67
    }

    private val notificationManager = requireNotNull(context.getSystemService<NotificationManager>())

    init {
        if (AndroidVersion.isAtLeastO) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.downloads),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    fun createForegroundInfo() = ForegroundInfo(
        67,
        NotificationCompat.Builder(context, CHANNEL_ID).apply {
            setContentTitle(context.getString(R.string.downloads))
            setSmallIcon(android.R.drawable.stat_sys_download)
            setContentIntent(DownloadNews.openDownloads(context))
        }.build(),
        if (AndroidVersion.isAtLeastQ) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
    )

    fun downloadFile(id: Long, name: String) = NotificationProgressCallback(context, notificationManager, id, name)
}

class NotificationProgressCallback(
    private val context: Context,
    private val notificationManager: NotificationManager,
    private val downloadId: Long,
    private val name: String,
) : FileDownloader.ProgressCallback {
    private var lastProgress = -1
    private var lastShownAt = 0L

    private val builder by lazy {
        NotificationCompat.Builder(context, DownloadNotificationManager.CHANNEL_ID).apply {
            setContentTitle(context.getString(R.string.downloading_title, name))
            setSmallIcon(android.R.drawable.stat_sys_download)
            setContentIntent(DownloadNews.openDownloads(context))
            setPriority(NotificationCompat.PRIORITY_LOW)
            setOnlyAlertOnce(true)
            setOngoing(true)
            setProgress(100, 0, true)

            val cancelPendingIntent = PendingIntentCompat.getBroadcast(
                context,
                0,
                DownloadBroadcastReceiver.cancelDownloadIntent(context, downloadId),
                0,
                false,
            )
            addAction(
                NotificationCompat.Action.Builder(
                    null,
                    context.getString(R.string.download_cancel),
                    cancelPendingIntent,
                ).build(),
            )
        }
    }

    override suspend fun onProgress(downloaded: Long, total: Long) {
        val progress = (downloaded.toFloat() / (total.toFloat()) * 100).toInt().coerceIn(0, 100)

        // Android throws away what comes too often, and then also the word that the film is ready
        val now = SystemClock.elapsedRealtime()
        if (lastProgress == progress || now - lastShownAt < SHOW_EVERY) return
        lastProgress = progress
        lastShownAt = now

        builder.apply {
            setSubText(context.getString(R.string.download_progress, progress))
            setProgress(100, progress, false)
        }

        notificationManager.notify(DownloadNotificationManager.NOTIFICATION_ID, builder.build())
    }

    private companion object {
        const val SHOW_EVERY = 500L
    }
}
