package io.github.greencz.pipflick.tv

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.Gravity
import android.view.SurfaceView
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.github.greencz.pipflick.phone.getPageOrigins
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.jellyfin.mobile.MainActivity
import org.jellyfin.mobile.utils.extensions.keepScreenOn
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import timber.log.Timber
import kotlin.math.roundToInt

/**
 * Plays films behind the page, which stays see-through above them. The TV knows more formats than the browser inside the app,
 * so the server has less to convert, and a picture in 4K or HDR stays one.
 *
 * The page says what it wants through `window.PipFlickVideo` and hears how far the film is. nativeVideo.js makes a video
 * element of that, so the page does not notice the difference.
 */
@UnstableApi
class TvVideo(
    private val activity: MainActivity,
    private val root: CoordinatorLayout,
    private val scope: CoroutineScope,
    private val buttons: TvButtons,
) : KoinComponent, Player.Listener {
    private var player: ExoPlayer? = null
    private var frame: FrameLayout? = null
    private var picture: AspectRatioFrameLayout? = null
    private var page: JavaScriptReplyProxy? = null
    private var ticker: Job? = null
    private var film = 0
    private var wish = 0
    private var error: Int? = null
    private var firstSound = -1
    private var fit = AspectRatioFrameLayout.RESIZE_MODE_FIT

    @SuppressLint("RequiresFeature")
    fun attach(webView: WebView, server: String) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        WebViewCompat.addWebMessageListener(webView, NAME, getPageOrigins(server)) { _, message, _, isMainFrame, reply ->
            if (!isMainFrame) return@addWebMessageListener
            page = reply
            try {
                onWish(Json.parseToJsonElement(message.data ?: return@addWebMessageListener).jsonObject)
            } catch (e: IllegalArgumentException) {
                Timber.w(e, "The page wanted something of the film that nobody understands")
            }
        }
    }

    private fun onWish(message: JsonObject) {
        fun get(name: String) = requireNotNull(message[name]).jsonPrimitive
        wish = get("wish").int
        when (get("want").content) {
            "load" -> {
                firstSound = get("sound").int
                load(get("film").int, get("url").content, get("start").long)
            }
            "on" -> player?.playWhenReady = get("isOn").boolean
            "seek" -> player?.seekTo(get("position").long)
            "rate" -> player?.setPlaybackSpeed(get("rate").float)
            "volume" -> player?.volume = get("volume").float
            "sound" -> chooseSound(get("index").int)
            "fit" -> {
                fit = when (get("fit").contentOrNull) {
                    "cover" -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    "fill" -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
                picture?.resizeMode = fit
            }
            "place" -> setPlace(get("left").float, get("top").float, get("width").float, get("height").float)
            "stop" -> release()
            else -> throw IllegalArgumentException("unknown")
        }
        tell()
    }

    /** Parts of the page, which fills the screen. */
    private fun setPlace(left: Float, top: Float, width: Float, height: Float) {
        val frame = frame ?: return
        frame.layoutParams = CoordinatorLayout.LayoutParams((width * root.width).roundToInt(), (height * root.height).roundToInt()).apply {
            leftMargin = (left * root.width).roundToInt()
            topMargin = (top * root.height).roundToInt()
        }
    }

    private fun load(newFilm: Int, url: String, start: Long) {
        film = newFilm
        error = null
        // The languages of the film before are not those of this one
        player?.run { trackSelectionParameters = trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_AUDIO).build() }
        val player = player ?: makePlayer().also { player = it }
        player.setMediaItem(MediaItem.fromUri(url), start)
        player.prepare()
    }

    private fun makePlayer(): ExoPlayer {
        val renderers = DefaultRenderersFactory(activity)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        val surface = SurfaceView(activity)
        val shaped = AspectRatioFrameLayout(activity).apply {
            resizeMode = fit
            addView(surface, MATCH_PARENT, MATCH_PARENT)
        }
        picture = shaped
        frame = FrameLayout(activity).apply {
            setBackgroundColor(Color.BLACK)
            addView(shaped, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER))
            root.addView(this, 0, CoordinatorLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        buttons.startSession()
        return ExoPlayer.Builder(activity, renderers, DefaultMediaSourceFactory(get<DataSource.Factory>())).build().apply {
            val attributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
            setAudioAttributes(attributes, true)
            // The page draws the subtitles itself, in the look that somebody chose
            trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            setVideoSurfaceView(surface)
            addListener(this@TvVideo)
        }
    }

    private fun chooseSound(index: Int) {
        val player = player ?: return
        val group = player.currentTracks.getSoundGroups().getOrNull(index) ?: return
        if (group.isSelected) return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
            .build()
    }

    override fun onEvents(player: Player, events: Player.Events) {
        activity.window.keepScreenOn = player.playWhenReady && player.playbackState != Player.STATE_ENDED
        buttons.showInSession(player.isPlaying, player.currentPosition, player.playbackParameters.speed)
        tell()
        if (player.isPlaying && ticker?.isActive != true) {
            ticker = scope.launch {
                while (this@TvVideo.player?.isPlaying == true) {
                    delay(TELL_EVERY)
                    tell()
                }
            }
        }
    }

    override fun onVideoSizeChanged(size: VideoSize) {
        if (size.height > 0) picture?.setAspectRatio(size.width * size.pixelWidthHeightRatio / size.height)
    }

    override fun onTracksChanged(tracks: Tracks) {
        error = error ?: MediaErrorCode.of(tracks)
        // Before anything is heard
        if (firstSound >= 0 && tracks.getSoundGroups().isNotEmpty()) {
            chooseSound(firstSound)
            firstSound = -1
        }
    }

    override fun onPlayerError(e: PlaybackException) {
        Timber.w(e, "The film stopped")
        error = MediaErrorCode.of(e.errorCode)
    }

    @SuppressLint("RequiresFeature")
    private fun tell() {
        val player = player ?: return
        val state = VideoState(
            film = film,
            wish = wish,
            position = player.currentPosition,
            duration = player.duration.takeIf { it != C.TIME_UNSET },
            buffered = player.bufferedPosition,
            isOn = player.playWhenReady,
            isRunning = player.isPlaying,
            isReady = player.playbackState == Player.STATE_READY,
            hasEnded = player.playbackState == Player.STATE_ENDED,
            rate = player.playbackParameters.speed,
            width = player.videoSize.width,
            height = player.videoSize.height,
            sounds = player.getSounds(),
            lost = player.videoDecoderCounters?.droppedBufferCount ?: 0,
            error = error,
        )
        page?.postMessage(Json.encodeToString(VideoState.serializer(), state))
    }

    /** Whoever leaves the app does not hear the film any more. */
    fun onLeave() {
        player?.playWhenReady = false
    }

    fun release() {
        ticker?.cancel()
        player?.removeListener(this)
        player?.release()
        player = null
        frame?.let(root::removeView)
        frame = null
        picture = null
        buttons.endSession()
        activity.window.keepScreenOn = false
    }

    private companion object {
        const val NAME = "PipFlickVideo"
        const val TELL_EVERY = 1000L
    }
}
