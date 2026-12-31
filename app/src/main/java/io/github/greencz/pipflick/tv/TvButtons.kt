package io.github.greencz.pipflick.tv

import android.app.Activity
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.webkit.WebView

/** The buttons of a remote control that a browser does not know, and what somebody says to the TV. The page hears the ones of other TVs. */
class TvButtons(private val activity: Activity) {
    var webView: WebView? = null
    private var session: MediaSession? = null

    /** Whether the page gets it. */
    fun onKey(event: KeyEvent): Boolean {
        val code = CODES[event.keyCode] ?: return false
        if (webView == null) return false
        if (event.action == KeyEvent.ACTION_DOWN) press(code)
        return true
    }

    /** A web view keeps the button in the middle for itself while a field is chosen. Enter always arrives. */
    fun translate(event: KeyEvent): KeyEvent {
        if (webView == null || event.keyCode !in MIDDLE) return event
        return KeyEvent(
            event.downTime, event.eventTime, event.action, KeyEvent.KEYCODE_ENTER, event.repeatCount,
            event.metaState, event.deviceId, event.scanCode, event.flags, event.source,
        )
    }

    fun press(code: Int) {
        // Whatever has the focus gets it first, for example an open menu
        val script = "(document.activeElement || document.body).dispatchEvent(new KeyboardEvent('keydown', " +
            "{ keyCode: $code, which: $code, bubbles: true, cancelable: true }));"
        webView?.evaluateJavascript(script, null)
    }

    /** "Play this film": whoever says that sees what is there and chooses. */
    private fun search(words: String?) {
        if (words.isNullOrBlank()) return
        webView?.evaluateJavascript("location.hash = '#/search?query=${Uri.encode(words)}';", null)
    }

    /** Google and Alexa pause the film through this. */
    fun startSession() {
        if (session != null) return
        session = MediaSession(activity, "PipFlick").apply {
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() = press(PLAY)
                    override fun onPause() = press(PAUSE)
                    override fun onStop() = press(STOP)
                    override fun onSkipToNext() = press(NEXT)
                    override fun onSkipToPrevious() = press(PREVIOUS)
                    override fun onFastForward() = press(FORWARD)
                    override fun onRewind() = press(REWIND)
                    override fun onPlayFromSearch(query: String?, extras: Bundle?) = search(query)
                },
            )
            isActive = true
        }
    }

    fun showInSession(isPlaying: Boolean, position: Long, rate: Float) {
        val state = if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        session?.setPlaybackState(PlaybackState.Builder().setActions(ACTIONS).setState(state, position, rate).build())
    }

    fun endSession() {
        session?.release()
        session = null
    }

    companion object {
        /** The numbers that Samsung and LG gave these buttons, see keyboardNavigation.js in pipflick-web. */
        const val BACK = 461
        private const val PLAY = 415
        private const val PAUSE = 19
        private const val STOP = 413
        private const val PLAY_PAUSE = 10252
        private const val NEXT = 10233
        private const val PREVIOUS = 10232
        private const val REWIND = 412
        private const val FORWARD = 417

        private val CODES = mapOf(
            KeyEvent.KEYCODE_MEDIA_PLAY to PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE to PAUSE,
            KeyEvent.KEYCODE_MEDIA_STOP to STOP,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to PLAY_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK to PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_NEXT to NEXT,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS to PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_REWIND to REWIND,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD to FORWARD,
        )

        private val MIDDLE = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_NUMPAD_ENTER)

        private const val ACTIONS = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND or PlaybackState.ACTION_PLAY_FROM_SEARCH
    }
}
