package io.github.greencz.pipflick.tv

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import kotlinx.serialization.Serializable

/** What nativeVideo.js knows about the film, so that it can say it like a video element of a browser. Times in milliseconds. */
@Serializable
data class VideoState(
    /** The film this is about. */
    val film: Int,
    /** The newest wish of the page that is in it. */
    val wish: Int,
    val position: Long,
    val duration: Long?,
    val buffered: Long,
    /** Somebody wants it to run. */
    val isOn: Boolean,
    /** It really runs. */
    val isRunning: Boolean,
    val isReady: Boolean,
    val hasEnded: Boolean,
    val rate: Float,
    val width: Int,
    val height: Int,
    val sounds: List<Sound>,
    val lost: Int,
    /** A number of the web's MediaError. */
    val error: Int?,
)

@Serializable
data class Sound(val language: String?, val label: String?, val isOn: Boolean)

/** The numbers of the web's MediaError. The page then tries it another way, for example converted by the server. */
object MediaErrorCode {
    const val NETWORK = 2
    const val DECODE = 3
    const val NOT_SUPPORTED = 4

    fun of(code: Int): Int = when (code) {
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
        PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
        -> NOT_SUPPORTED
        in PlaybackException.ERROR_CODE_IO_UNSPECIFIED until PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED -> NETWORK
        in PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED until PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> NOT_SUPPORTED
        else -> DECODE
    }

    /** ExoPlayer goes on without the picture or the sound when it does not know them. Nobody wants a film like that. */
    fun of(tracks: Tracks): Int? {
        val isMissing = listOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO).any { tracks.containsType(it) && !tracks.isTypeSupported(it, true) }
        return if (isMissing) NOT_SUPPORTED else null
    }
}

/** In the order of the file, which the server counts by. Android puts those first that it decodes itself. */
fun Tracks.getSoundGroups(): List<Tracks.Group> = groups.filter { it.type == C.TRACK_TYPE_AUDIO }.sortedBy { getPlaceInFile(it.mediaTrackGroup.id) }

/** The groups are called "0", "1", … and "0:1" when a film has several files. */
fun getPlaceInFile(id: String): Int = id.substringAfterLast(':').toIntOrNull() ?: 0

fun Player.getSounds(): List<Sound> = currentTracks.getSoundGroups().map { group ->
    val format = group.getTrackFormat(0)
    Sound(format.language, format.label, group.isSelected)
}
