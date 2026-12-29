package io.github.greencz.pipflick.update

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber

/** Hears from Android how the installation goes. */
class UpdateReceiver : BroadcastReceiver(), KoinComponent {
    private val update: AppUpdate by inject()

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_RESULT) return
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val question = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                try {
                    context.startActivity(requireNotNull(question).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    // Nothing says so when somebody just goes back
                    update.onEnd(isFailure = false)
                } catch (e: ActivityNotFoundException) {
                    Timber.w(e, "Android has no screen to install apps")
                    update.onEnd(isFailure = true)
                }
            }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> update.onEnd(isFailure = false)
            else -> {
                Timber.w("Android did not install it: %d %s", status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
                update.onEnd(isFailure = true)
            }
        }
    }

    companion object {
        const val ACTION_RESULT = "io.github.greencz.pipflick.UPDATE_RESULT"
    }
}
