package io.github.greencz.pipflick.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import io.github.greencz.pipflick.notices.NoticePoster
import org.jellyfin.mobile.BuildConfig
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** The first thing the newer version does. Android has closed the app by then, and does not open it again. */
class UpdatedReceiver : BroadcastReceiver(), KoinComponent {
    private val poster: NoticePoster by inject()

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val file = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        // Only for somebody who pressed the button in the app and waits for it
        if (!file.getBoolean(ASKED, false)) return
        file.edit { remove(ASKED) }
        poster.showUpdated(BuildConfig.VERSION_NAME)
    }

    companion object {
        private const val FILE = "pipflick_updated"
        private const val ASKED = "asked"

        fun expect(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit(commit = true) { putBoolean(ASKED, true) }
    }
}
