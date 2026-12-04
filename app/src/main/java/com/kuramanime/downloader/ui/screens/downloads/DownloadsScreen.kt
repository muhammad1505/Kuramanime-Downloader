package com.kuramanime.downloader.ui.screens.downloads

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.kuramanime.downloader.ui.components.InitialThumb
import com.kuramanime.downloader.ui.components.LoadingScreen
import com.kuramanime.downloader.ui.components.PosterImage
import com.kuramanime.downloader.ui.components.labelRes
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider
import com.kuramanime.downloader.util.formatEpisode
import com.kuramanime.downloader.util.formatFileSize

@Composable
fun DownloadsScreen(
    container: AppContainer,
    onPlayDownload: (DownloadEntity, String) -> Unit
) {
    val viewModel: DownloadsViewModel = viewModel(
        factory = AppViewModelProvider.downloads(container)
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val error = state.error
    var missingFile by remember { mutableStateOf<DownloadEntity?>(null) }

    when {
        state.isLoading -> LoadingScreen()
        error != null -> ErrorScreen(message = error)
        else -> DownloadsContent(
            downloads = state.downloads,
            onPause = viewModel::pause,
            onResume = viewModel::resume,
            onRetry = viewModel::retry,
            onCancel = viewModel::cancel,
            onRemove = viewModel::remove,
            onPlay = { download ->
                viewModel.resolveUri(download) { uri ->
                    if (uri != null) {
                        onPlayDownload(download, uri)
                    } else {
                        missingFile = download
                    }
                }
            }
        )
    }

    missingFile?.let { download ->
        AlertDialog(
            onDismissRequest = { missingFile = null },
            title = { Text(stringResource(R.string.media_file_missing)) },
            text = {
                Text(stringResource(R.string.media_file_missing_body, download.animeTitle))
            },
            confirmButton = {
                TextButton(onClick = { missingFile = null }) {
                    Text(stringResource(R.string.action_close))
                }
            }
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
    onRemove: (Long) -> Unit,
    onPlay: (DownloadEntity) -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    val active = downloads.filter { it.isActive() }
    val finished = downloads.filterNot { it.isActive() }
    val runningCount = active.count { it.status != DownloadStatus.PENDING }

    Column(modifier = Modifier.fillMaxSize()) {
        DownloadsTabs(
            selectedTab = tab,
            activeCount = runningCount,
            finishedCount = finished.size,
            onSelect = { tab = it }
        )
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        )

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
                onPlay = onPlay,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun DownloadsTabs(
    selectedTab: Int,
    activeCount: Int,
    finishedCount: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        DownloadTab(
            text = stringResource(R.string.downloads_tab_active, activeCount),
            selected = selectedTab == 0,
            onClick = { onSelect(0) }
        )
        DownloadTab(
            text = stringResource(R.string.downloads_tab_finished, finishedCount),
            selected = selectedTab == 1,
            onClick = { onSelect(1) }
        )
    }
}

@Composable
private fun DownloadTab(text: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
        Box(
            modifier = Modifier
                .width(30.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(50))
                .background(
                    if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                )
        )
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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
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
    onPlay: (DownloadEntity) -> Unit,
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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(downloads, key = { it.id }) { download ->
            DownloadCard(
                download = download,
                onRetry = { onRetry(download.id) },
                onRemove = { onRemove(download.id) },
                onPlay = if (download.status == DownloadStatus.COMPLETED) {
                    { onPlay(download) }
                } else {
                    null
                }
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun DownloadCard(
    download: DownloadEntity,
    onPause: (() -> Unit)? = null,
    onResume: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    onPlay: (() -> Unit)? = null
) {
    val total = download.totalBytes
    val percent = if (total != null && total > 0L) {
        (download.bytesDownloaded * 100L / total).coerceIn(0L, 100L).toInt()
    } else {
        null
    }
    val targetProgress = if (total != null && total > 0L) {
        (download.bytesDownloaded.toFloat() / total).coerceIn(0f, 1f)
    } else {
        0f
    }
    // Database hanya menulis progres beberapa kali per detik. Animasi linier
    // membuat bilah bergerak halus di antara pembaruan tersebut, terutama saat
    // unduhan paralel memperbarui beberapa kartu sekaligus.
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 650, easing = LinearEasing),
        label = "download-progress"
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DownloadThumb(download = download)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = download.animeTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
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
                    if (download.status == DownloadStatus.DOWNLOADING && percent != null) {
                        Text(
                            text = stringResource(
                                R.string.downloads_progress_summary,
                                percent,
                                formatFileSize(download.bytesDownloaded)
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                when (download.status) {
                    DownloadStatus.DOWNLOADING -> ActionCircle(
                        iconRes = R.drawable.ic_pause,
                        descriptionRes = R.string.download_action_pause,
                        onClick = onPause
                    )
                    DownloadStatus.PAUSED -> ActionCircle(
                        iconRes = R.drawable.ic_play,
                        descriptionRes = R.string.download_action_resume,
                        onClick = onResume
                    )
                    DownloadStatus.FAILED -> ActionCircle(
                        iconRes = R.drawable.ic_refresh,
                        descriptionRes = R.string.action_retry,
                        onClick = onRetry
                    )
                    DownloadStatus.COMPLETED -> ActionCircle(
                        iconRes = R.drawable.ic_play,
                        descriptionRes = R.string.media_play,
                        onClick = onPlay
                    )
                    else -> Unit
                }
                IconButton(
                    onClick = onCancel ?: onRemove ?: {},
                    enabled = onCancel != null || onRemove != null,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = stringResource(
                            if (onCancel != null) {
                                R.string.download_action_cancel
                            } else {
                                R.string.action_delete
                            }
                        ),
                        modifier = Modifier.size(19.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (download.status == DownloadStatus.DOWNLOADING ||
                download.status == DownloadStatus.PAUSED
            ) {
                if (total != null && total > 0L) {
                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(50)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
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
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(50))
                    )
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
private fun DownloadThumb(download: DownloadEntity) {
    val posterUrl = download.posterUrl
    if (posterUrl.isNullOrBlank()) {
        InitialThumb(title = download.animeTitle, iconRes = R.drawable.ic_download)
    } else {
        PosterImage(
            url = posterUrl,
            contentDescription = download.animeTitle,
            modifier = Modifier
                .size(width = 58.dp, height = 74.dp)
                .clip(RoundedCornerShape(14.dp))
        )
    }
}

@Composable
private fun ActionCircle(
    iconRes: Int,
    descriptionRes: Int,
    onClick: (() -> Unit)?
) {
    if (onClick == null) {
        return
    }
    FilledIconButton(
        onClick = onClick,
        modifier = Modifier.size(40.dp),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = Color.White
        )
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = stringResource(descriptionRes),
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
private fun subtitleOf(download: DownloadEntity): String {
    val parts = mutableListOf(
        formatEpisode(download.episode),
        download.quality ?: stringResource(R.string.episode_quality_unknown)
    )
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
