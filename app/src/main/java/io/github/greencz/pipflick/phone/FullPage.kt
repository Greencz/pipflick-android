package io.github.greencz.pipflick.phone

import androidx.appcompat.app.AppCompatActivity
import org.jellyfin.mobile.player.ui.PlayerFullscreenHelper
import org.jellyfin.mobile.utils.extensions.keepScreenOn

/** The page without the bars of the phone, and with a screen that stays on. */
class FullPage(private val activity: AppCompatActivity) {
    private val bars by lazy { PlayerFullscreenHelper(activity.window) }
    private var isWanted = false

    /** The page asked for it. The bars are changed by whoever asks. */
    fun onAsked(isWanted: Boolean) {
        this.isWanted = isWanted
    }

    /** Older phones bring the bars back whenever the app was away for a moment. */
    fun onFocus() {
        if (isWanted) bars.enableFullscreen()
    }

    /** Android does so for a film by itself, but not for the players of other websites */
    fun keepScreenOn(isOn: Boolean) {
        activity.window.keepScreenOn = isOn
    }
}
