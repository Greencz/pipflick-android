package io.github.greencz.pipflick.phone

import android.content.pm.ActivityInfo
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient.CustomViewCallback
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.toColorInt
import org.jellyfin.mobile.player.ui.PlayerFullscreenHelper

/**
 * The page without the bars of the phone. A film asks the app for it. The player of an address uses what every website has
 * for it, and then Android hands over a view of its own.
 */
class FullPage(private val activity: AppCompatActivity) {
    private val bars by lazy { PlayerFullscreenHelper(activity.window) }
    private var isWanted = false
    private var view: View? = null
    private var callback: CustomViewCallback? = null

    private val onBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = hide()
    }

    /** What a film asked for. The bars are changed by whoever asks. */
    fun onAsked(isWanted: Boolean) {
        this.isWanted = isWanted
    }

    /** Android does so for a film by itself, but not for the players of other websites */
    fun keepScreenOn(isOn: Boolean) {
        if (isOn) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    /** Older phones bring the bars back whenever the app was away for a moment. */
    fun onFocus() {
        if (isWanted || view != null) bars.enableFullscreen()
    }

    fun show(view: View, callback: CustomViewCallback) {
        if (this.view != null) {
            callback.onCustomViewHidden()
            return
        }
        this.view = view
        this.callback = callback
        view.setBackgroundColor("#000000".toColorInt())
        val parent = activity.findViewById<ViewGroup>(android.R.id.content)
        parent.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        bars.enableFullscreen()
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        // The newest one is asked first
        activity.onBackPressedDispatcher.addCallback(activity, onBack)
        onBack.isEnabled = true
    }

    fun hide() {
        val view = view ?: return
        this.view = null
        onBack.isEnabled = false
        onBack.remove()
        (view.parent as? ViewGroup)?.removeView(view)
        if (!isWanted) {
            bars.disableFullscreen()
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        callback?.onCustomViewHidden()
        callback = null
    }
}
