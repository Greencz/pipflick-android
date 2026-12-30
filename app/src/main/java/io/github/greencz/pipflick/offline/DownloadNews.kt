package io.github.greencz.pipflick.offline

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.system.ErrnoException
import android.system.OsConstants
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import io.github.greencz.pipflick.links.LinkOpener
import org.jellyfin.mobile.MainActivity
import org.jellyfin.mobile.R
import org.jellyfin.mobile.downloads.DownloadNotificationManager

/** The server does not give this film to this account, or does not have it any more. Asking again does not help. */
class DownloadRefusedException(code: Int) : IllegalStateException("The server answered $code") {
    companion object {
        private val CODES = listOf(400, 403, 404, 410)

        fun isRefusal(code: Int) = code in CODES
    }
}

/** Whether something went wrong because the phone is full. That does not get better by itself. */
fun Throwable.isPhoneFull(): Boolean =
    generateSequence(this) { it.cause }.any { it is ErrnoException && it.errno == OsConstants.ENOSPC }

/** Says what is ready to watch and what is not. The one that shows how far it is goes away with the work. */
class DownloadNews(private val context: Context) {
    private val manager = requireNotNull(context.getSystemService<NotificationManager>())
    private val ready = mutableListOf<String>()
    private var saidAt = 0L

    /** A whole season is one notification, not ten */
    fun sayReady(name: String) {
        // Somebody took it away, so those are old news. Android needs a moment to show one, though.
        val now = SystemClock.elapsedRealtime()
        if (now - saidAt > MOMENT && manager.activeNotifications.none { it.id == READY }) ready.clear()
        saidAt = now
        ready.remove(name)
        ready.add(name)
        val title = when (ready.size) {
            1 -> name
            else -> context.resources.getQuantityString(R.plurals.downloads_ready_count, ready.size, ready.size)
        }
        val text = if (ready.size == 1) context.getString(R.string.downloads_ready) else ready.asReversed().joinToString()
        show(READY, title, text)
    }

    fun sayFailed(name: String, cause: Throwable) = show(
        FAILED,
        context.getString(R.string.downloads_failed, name),
        context.getString(
            when {
                cause.isPhoneFull() -> R.string.downloads_failed_full
                cause is DownloadRefusedException -> R.string.downloads_failed_refused
                else -> R.string.downloads_failed_text
            },
        ),
    )

    /** They are looking at the list */
    fun takeAway() {
        ready.clear()
        manager.cancel(READY)
        manager.cancel(FAILED)
    }

    private fun show(id: Int, title: String, text: String) {
        val notification = NotificationCompat.Builder(context, DownloadNotificationManager.CHANNEL_ID)
            .setSmallIcon(R.drawable.pipflick_badge)
            .setColor(ContextCompat.getColor(context, R.color.pipflick_purple))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openDownloads(context))
            .build()
        manager.notify(id, notification)
    }

    companion object {
        private const val READY = 68
        private const val FAILED = 69
        private const val MOMENT = 3000L

        fun openDownloads(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .setAction("open:downloads")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(LinkOpener.EXTRA_DOWNLOADS, true)
            return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
