package org.jellyfin.mobile.player.interaction

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import org.jellyfin.mobile.utils.AndroidVersion
import org.jellyfin.mobile.utils.Constants.VIDEO_PLAYER_NOTIFICATION_ID
import timber.log.Timber

class PlayerService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent, flags: Int, startId: Int): Int {
        val notification = requireNotNull(IntentCompat.getParcelableExtra(intent, EXTRA_NOTIFICATION, Notification::class.java))

        val foregroundServiceType = when {
            AndroidVersion.isAtLeastQ -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            else -> 0
        }

        ServiceCompat.startForeground(
            this,
            VIDEO_PLAYER_NOTIFICATION_ID,
            notification,
            foregroundServiceType,
        )

        waiting = (waiting - 1).coerceAtLeast(0)
        if (isUnwanted && waiting == 0) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    companion object {
        private const val EXTRA_NOTIFICATION = "org.jellyfin.mobile.intent.extra.NOTIFICATION"

        // Android closes the app when a service like this one is stopped before it got as far as showing its notification
        private var waiting = 0
        private var isUnwanted = false

        fun start(context: Context, notification: Notification) {
            val intent = Intent(context, PlayerService::class.java).apply {
                putExtra(EXTRA_NOTIFICATION, notification)
            }

            isUnwanted = false
            try {
                ContextCompat.startForegroundService(context, intent)
                waiting++
            } catch (e: IllegalStateException) {
                Timber.w(e, "Not allowed to start player foreground service")
            }
        }

        fun stop(context: Context) {
            isUnwanted = true
            if (waiting == 0) context.stopService(Intent(context, PlayerService::class.java))
        }
    }
}
