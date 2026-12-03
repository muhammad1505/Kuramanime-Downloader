package com.kuramanime.downloader.ui.screens.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kuramanime.downloader.AppContainer
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.local.entity.DownloadEntity
import com.kuramanime.downloader.data.local.model.DownloadStatus
import com.kuramanime.downloader.ui.components.EmptyStateScreen
import com.kuramanime.downloader.ui.components.ErrorScreen
import com.kuramanime.downloader.ui.components.LoadingScreen
import com.kuramanime.downloader.ui.components.labelRes
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider
import com.kuramanime.downloader.util.formatEpisode
import com.kuramanime.downloader.util.formatFileSize

@Composable
fun DownloadsScreen(container: AppContainer) {
    val viewModel: DownloadsViewModel = viewModel(
        factory = AppViewModelProvider.downloads(container)
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val error = state.error

    when {
        state.isLoading -> LoadingScreen()
        error != null -> ErrorScreen(message = error)
        state.downloads.isEmpty() -> EmptyStateScreen(
            iconRes = R.drawable.ic_download,
            title = stringResource(R.string.downloads_empty_title),
            body = stringResource(R.string.downloads_empty_body)
        )
        else -> DownloadsContent(
            downloads = state.downloads,
            onPause = viewModel::pause,
            onResume = viewModel::resume,
            onRetry = viewModel::retry,
            onCancel = viewModel::cancel,
            onRemove = viewModel::remove
        )
    }
}

@Composable
private fun DownloadsContent(
    downloads: List<DownloadEntity>,
    onPause: (Long) -> Unit,
    onResume: (Long) -> Unit,
    onRetry: (Long) -> Unit,
    onCancel: (Long) -> Unit,
    onRemove: (Long) -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    val active = downloads.filter { it.isActive() }
    val finished = downloads.filterNot { it.isActive() }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(
            selectedTabIndex = tab,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            Tab(
                selected = tab == 0,
                onClick = { tab = 0 },
                text = {
                    Text(stringResource(R.string.downloads_tab_active, active.size))
                }
            )
            Tab(
                selected = tab == 1,
                onClick = { tab = 1 },
                text = {
                    Text(stringResource(R.string.downloads_tab_finished, finished.size))
                }
            )
        }

        if (tab == 0) {
            ActiveList(
                running = active.filter { it.status != DownloadStatus.PENDING },
                queued = active.filter { it.status == DownloadStatus.PENDING },
                onPause = onPause,
                onResume = onResume,
                onCancel = onCancel,
                modifier = Modifier.weight(1f)
            )
        } else {
            FinishedList(
                downloads = finished,
                onRetry = onRetry,
                onRemove = onRemove,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ActiveList(
    running: List<DownloadEntity>,
    queued: List<DownloadEntity>,
    onPause: (Long) -> Unit,
    onResume: (Long) -> Unit,
    onCancel: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    if (running.isEmpty() && queued.isEmpty()) {
        EmptyStateScreen(
            iconRes = R.drawable.ic_download,
            title = stringResource(R.string.downloads_empty_active_title),
            body = stringResource(R.string.downloads_empty_active_body),
            modifier = modifier
        )
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (running.isNotEmpty()) {
            item { SectionLabel(stringResource(R.string.downloads_section_running)) }
            items(running, key = { it.id }) { download ->
                DownloadCard(
                    download = download,
                    onPause = { onPause(download.id) },
                    onResume = { onResume(download.id) },
                    onCancel = { onCancel(download.id) }
                )
            }
        }
        if (queued.isNotEmpty()) {
            item {
                SectionLabel(
                    stringResource(R.string.downloads_section_queue, queued.size)
                )
            }
            items(queued, key = { it.id }) { download ->
                DownloadCard(
                    download = download,
                    onCancel = { onCancel(download.id) }
                )
            }
        }
    }
}

@Composable
private fun FinishedList(
    downloads: List<DownloadEntity>,
    onRetry: (Long) -> Unit,
    onRemove: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    if (downloads.isEmpty()) {
        EmptyStateScreen(
            iconRes = R.drawable.ic_history,
            title = stringResource(R.string.downloads_empty_finished_title),
            body = stringResource(R.string.downloads_empty_finished_body),
            modifier = modifier
        )
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(downloads, key = { it.id }) { download ->
            DownloadCard(
                download = download,
                onRetry = { onRetry(download.id) },
                onRemove = { onRemove(download.id) }
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun DownloadCard(
    download: DownloadEntity,
    onPause: (() -> Unit)? = null,
    onResume: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = download.animeTitle,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitleOf(download),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                when (download.status) {
                    DownloadStatus.DOWNLOADING -> ActionButton(
                        iconRes = R.drawable.ic_pause,
                        descriptionRes = R.string.download_action_pause,
                        onClick = onPause
                    )
                    DownloadStatus.PAUSED -> ActionButton(
                        iconRes = R.drawable.ic_play,
                        descriptionRes = R.string.download_action_resume,
                        onClick = onResume
                    )
                    DownloadStatus.FAILED -> ActionButton(
                        iconRes = R.drawable.ic_refresh,
                        descriptionRes = R.string.action_retry,
                        onClick = onRetry
                    )
                    else -> Unit
                }
                if (download.status == DownloadStatus.DOWNLOADING ||
                    download.status == DownloadStatus.PAUSED ||
                    download.status == DownloadStatus.PENDING
                ) {
                    ActionButton(
                        iconRes = R.drawable.ic_delete,
                        descriptionRes = R.string.download_action_cancel,
                        onClick = onCancel
                    )
                } else {
                    ActionButton(
                        iconRes = R.drawable.ic_delete,
                        descriptionRes = R.string.action_delete,
                        onClick = onRemove
                    )
                }
            }

            val total = download.totalBytes
            if (download.status == DownloadStatus.DOWNLOADING ||
                download.status == DownloadStatus.PAUSED
            ) {
                if (total != null && total > 0L) {
                    LinearProgressIndicator(
                        progress = {
                            (download.bytesDownloaded.toFloat() / total).coerceIn(0f, 1f)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = stringResource(
                            R.string.download_progress_detail,
                            formatFileSize(download.bytesDownloaded),
                            formatFileSize(total)
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (download.status == DownloadStatus.DOWNLOADING) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = stringResource(
                            R.string.download_progress_unknown_total,
                            formatFileSize(download.bytesDownloaded)
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            download.errorMessage?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun ActionButton(
    iconRes: Int,
    descriptionRes: Int,
    onClick: (() -> Unit)?
) {
    if (onClick == null) {
        return
    }
    IconButton(onClick = onClick) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = stringResource(descriptionRes),
            tint = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun subtitleOf(download: DownloadEntity): String {
    val parts = mutableListOf(
        formatEpisode(download.episode),
        download.quality ?: stringResource(R.string.episode_quality_unknown)
    )
    val total = download.totalBytes
    if (download.status == DownloadStatus.DOWNLOADING && total != null && total > 0L) {
        val percent = (download.bytesDownloaded * 100L / total).coerceIn(0L, 100L)
        parts += stringResource(R.string.download_percent, percent)
    }
    parts += stringResource(download.status.labelRes())
    if (download.status == DownloadStatus.COMPLETED && download.totalBytes != null) {
        parts += formatFileSize(download.totalBytes)
    }
    return parts.joinToString(" · ")
}

private fun DownloadEntity.isActive(): Boolean =
    status == DownloadStatus.DOWNLOADING ||
        status == DownloadStatus.PAUSED ||
        status == DownloadStatus.PENDING
