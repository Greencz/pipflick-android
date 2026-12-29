package io.github.greencz.pipflick.offline

import android.text.format.Formatter
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.jellyfin.mobile.R
import org.jellyfin.mobile.data.entity.DownloadFiles

private const val MINUTE = 60_000L

/** What came last is first, but the episodes of a series stay together and in their order */
fun sortDownloads(downloads: List<DownloadFiles>): List<DownloadFiles> {
    val newest = downloads.groupBy { it.download.item.seriesId ?: it.download.itemId }
    return newest.values
        .sortedByDescending { group -> group.maxOf { it.download.createdAt } }
        .flatMap { group -> group.sortedWith(compareBy({ it.download.item.parentIndexNumber }, { it.download.item.indexNumber })) }
}

/** Above the list: how many there are, and how much room is left */
@Composable
fun SpaceUsed(downloads: List<DownloadFiles>) {
    val context = LocalContext.current
    val used = downloads.sumOf { download -> download.files.sumOf { it.size } }
    val free = remember(downloads) { context.getExternalFilesDir(null)?.usableSpace ?: 0L }
    Text(
        text = listOf(
            pluralStringResource(R.plurals.downloads_count, downloads.size, downloads.size),
            Formatter.formatShortFileSize(context, used),
            stringResource(R.string.downloads_free, Formatter.formatShortFileSize(context, free)),
        ).joinToString(" · "),
        style = MaterialTheme.typography.body2,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** How far somebody is in a film from the phone */
@Composable
fun wordsFor(place: OfflinePlace?): String? = when {
    place == null -> null
    place.isSeen -> stringResource(R.string.downloads_seen)
    place.position == 0L -> null
    else -> {
        val minutes = ((place.runTime - place.position + MINUTE - 1) / MINUTE).toInt()
        pluralStringResource(R.plurals.downloads_left, minutes, minutes)
    }
}
