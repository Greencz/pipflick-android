package io.github.greencz.pipflick.offline

import android.net.Uri
import androidx.media3.common.MediaItem
import org.jellyfin.mobile.data.entity.DownloadFileEntity
import org.jellyfin.mobile.downloads.DownloadFileType
import org.jellyfin.mobile.downloads.DownloadStatus
import org.jellyfin.mobile.player.deviceprofile.CodecHelpers
import org.jellyfin.mobile.player.source.ExternalSubtitleStream
import org.jellyfin.mobile.player.source.LocalJellyfinMediaSource

/** Subtitles in files of their own, next to a film on the phone. The name of the file says which ones they are. */
object SubtitleFiles {
    private val NAME = Regex("""subtitles-(\d+)\.\w+""")

    /** Pictures of text, like on a DVD, only come inside of a film */
    fun formatOf(codec: String?): String? = when (codec?.lowercase()) {
        "srt", "subrip" -> "srt"
        "ass", "ssa" -> "ass"
        "vtt", "webvtt" -> "vtt"
        else -> null
    }

    fun nameFor(index: Int, format: String) = "subtitles-$index.$format"

    fun indexOf(fileName: String): Int? = NAME.matchEntire(fileName)?.groupValues?.get(1)?.toIntOrNull()

    fun find(files: List<DownloadFileEntity>): Map<Int, Uri> = files
        .filter { it.type == DownloadFileType.SUBTITLE && it.status == DownloadStatus.DOWNLOADED }
        .mapNotNull { file -> indexOf(file.fileName)?.let { it to file.uri } }
        .toMap()

    fun configure(source: LocalJellyfinMediaSource): List<MediaItem.SubtitleConfiguration> =
        source.subtitleStreams.mapNotNull { stream ->
            val uri = source.subtitleFiles[stream.index] ?: return@mapNotNull null
            MediaItem.SubtitleConfiguration.Builder(uri)
                .setId("${ExternalSubtitleStream.ID_PREFIX}${stream.index}")
                .setLabel(stream.displayTitle)
                .setMimeType(CodecHelpers.getSubtitleMimeType(stream.codec))
                .setLanguage(stream.language)
                .build()
        }
}
