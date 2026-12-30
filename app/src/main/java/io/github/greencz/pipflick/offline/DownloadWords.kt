package io.github.greencz.pipflick.offline

import android.text.format.Formatter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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

/** Episodes of one series, or a single film with no name above it */
class DownloadGroup(val seriesName: String?, val downloads: List<DownloadFiles>)

/** For a list that is sorted already */
fun groupDownloads(downloads: List<DownloadFiles>): List<DownloadGroup> =
    downloads.groupBy { it.download.item.seriesId ?: it.download.itemId }
        .values
        .map { group -> DownloadGroup(group.first().download.item.run { seriesName.takeIf { seriesId != null } }, group) }

/** The name of the series stands above it, so only what is different */
fun nameInSeries(season: Int?, episode: Int?, name: String?): String {
    val place = if (season == null || episode == null) null else "S$season:E$episode"
    return listOfNotNull(place, name).joinToString(" · ")
}

/** Above the episodes of a series. Held for a moment it chooses all of them. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SeriesName(group: DownloadGroup, isChoosing: Boolean, onChooseAll: () -> Unit) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (isChoosing) onChooseAll() },
                onLongClickLabel = stringResource(R.string.downloads_choose_series),
                onLongClick = onChooseAll,
            )
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
            .semantics(mergeDescendants = true) { heading() },
    ) {
        Text(text = group.seriesName.orEmpty(), style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Bold)
        Text(
            text = listOf(
                pluralStringResource(R.plurals.downloads_episodes, group.downloads.size, group.downloads.size),
                Formatter.formatShortFileSize(context, group.downloads.sumOf { download -> download.files.sumOf { it.size } }),
            ).joinToString(" · "),
            style = MaterialTheme.typography.body2,
        )
    }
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

/** What was seen only takes up room. It never goes by itself. */
@Composable
fun SeenOffer(seen: List<DownloadFiles>, onRemove: () -> Unit) {
    val context = LocalContext.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp),
    ) {
        Text(
            text = pluralStringResource(
                R.plurals.downloads_seen_offer,
                seen.size,
                seen.size,
                Formatter.formatShortFileSize(context, seen.sumOf { download -> download.files.sumOf { it.size } }),
            ),
            style = MaterialTheme.typography.body2,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRemove) { Text(text = stringResource(R.string.downloads_remove)) }
    }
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
