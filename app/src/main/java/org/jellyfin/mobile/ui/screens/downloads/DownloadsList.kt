package org.jellyfin.mobile.ui.screens.downloads

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Checkbox
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.ProvideTextStyle
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.greencz.pipflick.offline.DownloadProgress
import io.github.greencz.pipflick.offline.OfflinePlaces
import io.github.greencz.pipflick.offline.SeenOffer
import io.github.greencz.pipflick.offline.SeriesName
import io.github.greencz.pipflick.offline.SpaceUsed
import io.github.greencz.pipflick.offline.groupDownloads
import io.github.greencz.pipflick.offline.nameInSeries
import io.github.greencz.pipflick.offline.wordsFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.mobile.R
import org.jellyfin.mobile.app.StorageManager
import org.jellyfin.mobile.data.entity.DownloadEntity
import org.jellyfin.mobile.data.entity.DownloadFiles
import org.jellyfin.mobile.downloads.DownloadFileType
import org.jellyfin.mobile.downloads.DownloadStatus
import org.koin.compose.koinInject

@Composable
fun DownloadsList(
    downloads: List<DownloadFiles>,
    onOpen: (DownloadEntity) -> Unit,
    onDownload: (DownloadEntity) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues.Zero,
    selection: Set<Long> = emptySet(),
    seen: Set<Long> = emptySet(),
    onRemoveSeen: () -> Unit = {},
    onToggleSelection: (DownloadEntity) -> Unit = {},
    onToggleAll: (List<DownloadEntity>) -> Unit = {},
) {
    val selectionMode = selection.isNotEmpty()
    val groups = remember(downloads) { groupDownloads(downloads) }

    LazyColumn(
        modifier = modifier,
        contentPadding = contentPadding,
    ) {
        item(key = "space") { SpaceUsed(downloads) }
        if (seen.isNotEmpty() && !selectionMode) {
            item(key = "seen") { SeenOffer(downloads.filter { it.download.id in seen }, onRemoveSeen) }
        }
        for (group in groups) {
            if (group.seriesName != null) {
                item(key = "series-${group.downloads.first().download.item.seriesId}") {
                    SeriesName(group, selectionMode) { onToggleAll(group.downloads.map { it.download }) }
                }
            }
            items(
                group.downloads,
                key = { it.download.id },
            ) { downloadFiles ->
                DownloadItem(
                    downloadFiles = downloadFiles,
                    onOpen = { onOpen(downloadFiles.download) },
                    onDownload = { onDownload(downloadFiles.download) },
                    onToggleSelection = { onToggleSelection(downloadFiles.download) },
                    isSelected = selection.contains(downloadFiles.download.id),
                    selectionMode = selectionMode,
                    isInSeries = group.seriesName != null,
                    isSeen = downloadFiles.download.id in seen,
                )
            }
        }
    }
}

@Composable
fun DownloadItem(
    downloadFiles: DownloadFiles,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onToggleSelection: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    selectionMode: Boolean = false,
    isInSeries: Boolean = false,
    isSeen: Boolean = false,
) {
    val (download, files) = downloadFiles
    val context = LocalContext.current
    val storageManager: StorageManager = koinInject()
    val places: OfflinePlaces = koinInject()
    val progress: DownloadProgress = koinInject()
    val parts by progress.all.collectAsState()
    val changes by places.changes.collectAsState()

    val isVerified by produceState(initialValue = false, downloadFiles) {
        value = withContext(Dispatchers.IO) {
            storageManager.verify(downloadFiles)
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = {
                    when {
                        selectionMode -> onToggleSelection()
                        !isVerified -> onDownload()
                        else -> onOpen()
                    }
                },
                onLongClick = { onToggleSelection() },
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        AnimatedVisibility(
            visible = selectionMode,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally(),
        ) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = null,
                modifier = Modifier.padding(end = 8.dp)
            )
        }

        val uri = remember(files) {
            files.find { it.type == DownloadFileType.IMAGE_PRIMARY }?.uri
        }
        AsyncImage(
            model = uri,
            placeholder = painterResource(R.drawable.ic_local_movies_white_64),
            fallback = painterResource(R.drawable.ic_local_movies_white_64),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(width = 96.dp, height = 64.dp)
                .clip(RoundedCornerShape(8.dp)),
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .weight(1f)
                .padding(start = 16.dp),
        ) {
            val name = remember(download, context) {
                val item = download.item
                if (isInSeries) nameInSeries(item.parentIndexNumber, item.indexNumber, item.name) else download.getDisplayName(context).orEmpty()
            }
            Text(
                text = name,
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
            )
            ProvideTextStyle(MaterialTheme.typography.body2) {
                if (download.status == DownloadStatus.DOWNLOADING || download.status == DownloadStatus.QUEUED) {
                    val part = parts[download.id]
                    if (part == null) LinearProgressIndicator() else LinearProgressIndicator(progress = part)
                } else if (isVerified) {
                    val place = remember(downloadFiles, changes) { places.find(download.serverId, download.userId, download.itemId) }
                    val words = if (isSeen) stringResource(R.string.downloads_seen) else wordsFor(place)
                    Text(
                        text = listOfNotNull(Formatter.formatShortFileSize(context, files.sumOf { it.size }), words).joinToString(" · "),
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.download_incomplete),
                        color = Color(0xFFFFDE9E),
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
