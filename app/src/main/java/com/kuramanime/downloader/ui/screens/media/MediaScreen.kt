package com.kuramanime.downloader.ui.screens.media

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import com.kuramanime.downloader.data.local.entity.WatchProgressEntity
import com.kuramanime.downloader.ui.components.ErrorScreen
import com.kuramanime.downloader.ui.components.InitialThumb
import com.kuramanime.downloader.ui.components.LoadingScreen
import com.kuramanime.downloader.ui.components.PosterImage
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider
import com.kuramanime.downloader.util.formatEpisode
import com.kuramanime.downloader.util.formatFileSize

@Composable
fun MediaScreen(
    container: AppContainer,
    onPlayDownload: (DownloadEntity, String) -> Unit,
    onPlayFile: (String, String, Long) -> Unit,
    onContinueWatching: (WatchProgressEntity) -> Unit
) {
    val viewModel: MediaViewModel = viewModel(factory = AppViewModelProvider.media(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val error = state.error
    val context = LocalContext.current
    var missingFile by remember { mutableStateOf<DownloadEntity?>(null) }
    var folderPickFailed by remember { mutableStateOf(false) }

    // Folder dipilih dengan SAF agar izinnya bertahan setelah aplikasi dibuka
    // ulang. Folder inilah yang dipindai untuk daftar berkas di bawah.
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri == null) {
            return@rememberLauncherForActivityResult
        }
        val persisted = runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }.isSuccess
        folderPickFailed = !persisted
        if (persisted) {
            viewModel.setFolder(uri.toString())
        } else {
            container.logger.warn("Media", "Izin baca/tulis folder ditolak: $uri")
        }
    }

    when {
        state.isLoading -> LoadingScreen()
        error != null -> ErrorScreen(message = error)
        else -> MediaContent(
            state = state,
            folderPickFailed = folderPickFailed,
            onPickFolder = { folderPicker.launch(null) },
            onRescanFolder = viewModel::rescanFolder,
            onPlay = { download ->
                viewModel.resolveUri(download) { uri ->
                    if (uri != null) {
                        onPlayDownload(download, uri)
                    } else {
                        missingFile = download
                    }
                }
            },
            onPlayFile = onPlayFile,
            onDelete = viewModel::deleteVideo,
            onContinueWatching = onContinueWatching
        )
    }

    missingFile?.let { download ->
        AlertDialog(
            onDismissRequest = { missingFile = null },
            title = { Text(stringResource(R.string.media_file_missing)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.media_file_missing_body, download.animeTitle))
                    Text(
                        text = stringResource(
                            R.string.media_file_missing_hint,
                            download.fileName.orEmpty()
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        missingFile = null
                        folderPicker.launch(null)
                    }
                ) {
                    Text(stringResource(R.string.media_storage_pick))
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            viewModel.removeRecord(download.id)
                            missingFile = null
                        }
                    ) {
                        Text(stringResource(R.string.media_remove_record))
                    }
                    TextButton(onClick = { missingFile = null }) {
                        Text(stringResource(R.string.action_close))
                    }
                }
            }
        )
    }
}

@Composable
private fun MediaContent(
    state: MediaUiState,
    folderPickFailed: Boolean,
    onPickFolder: () -> Unit,
    onRescanFolder: () -> Unit,
    onPlay: (DownloadEntity) -> Unit,
    onPlayFile: (String, String, Long) -> Unit,
    onDelete: (Long) -> Unit,
    onContinueWatching: (WatchProgressEntity) -> Unit
) {
    var pendingDelete by remember { mutableStateOf<DownloadEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MediaSummary(videoCount = state.videos.size, totalBytes = state.totalBytes)
        }

        item {
            StorageAccessCard(
                folderLabel = state.folderLabel,
                scanning = state.folderScanning,
                fileCount = state.folderVideos.size,
                hasFolder = state.folderUri != null,
                error = state.folderError ?: if (folderPickFailed) {
                    stringResource(R.string.media_storage_permission_failed)
                } else {
                    null
                },
                onPickFolder = onPickFolder,
                onRescan = onRescanFolder
            )
        }

        if (state.continueWatching.isNotEmpty()) {
            item {
                MediaSectionTitle(text = stringResource(R.string.media_continue_title))
            }
            items(state.continueWatching, key = { "progress-${it.id}" }) { progress ->
                ContinueWatchingRow(
                    progress = progress,
                    onClick = { onContinueWatching(progress) }
                )
            }
        }

        item {
            MediaSectionTitle(text = stringResource(R.string.media_videos_title))
        }
        if (state.videos.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.media_videos_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(state.videos, key = { "video-${it.id}" }) { download ->
                VideoRow(
                    title = download.animeTitle,
                    subtitle = listOfNotNull(
                        formatEpisode(download.episode),
                        download.quality?.takeIf { it.isNotBlank() }
                    ).joinToString(" · "),
                    detail = formatFileSize(download.totalBytes),
                    posterUrl = download.posterUrl,
                    onPlay = { onPlay(download) },
                    onDelete = { pendingDelete = download }
                )
            }
        }

        if (state.folderVideos.isNotEmpty()) {
            item {
                MediaSectionTitle(text = stringResource(R.string.media_folder_title))
            }
            items(state.folderVideos, key = { "folder-${it.uri}" }) { video ->
                VideoRow(
                    title = video.name,
                    subtitle = stringResource(R.string.media_folder_video),
                    detail = formatFileSize(video.sizeBytes),
                    posterUrl = null,
                    onPlay = { onPlayFile(video.uri, video.name, video.sizeBytes) },
                    onDelete = null
                )
            }
        }
    }

    pendingDelete?.let { download ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.media_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.media_delete_body,
                        download.animeTitle,
                        formatEpisode(download.episode)
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(download.id)
                        pendingDelete = null
                    }
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun StorageAccessCard(
    folderLabel: String?,
    scanning: Boolean,
    fileCount: Int,
    hasFolder: Boolean,
    error: String?,
    onPickFolder: () -> Unit,
    onRescan: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_folder),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.media_storage_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = folderLabel ?: stringResource(R.string.media_storage_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = if (hasFolder) {
                    when {
                        scanning -> stringResource(R.string.media_storage_scanning)
                        fileCount > 0 -> stringResource(
                            R.string.media_storage_count,
                            fileCount
                        )
                        else -> stringResource(R.string.media_storage_empty)
                    }
                } else {
                    stringResource(R.string.media_storage_note)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (error != null) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onPickFolder) {
                    Text(
                        stringResource(
                            if (hasFolder) {
                                R.string.media_storage_change
                            } else {
                                R.string.media_storage_pick
                            }
                        )
                    )
                }
                if (hasFolder) {
                    TextButton(onClick = onRescan, enabled = !scanning) {
                        Text(stringResource(R.string.media_storage_rescan))
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaSummary(videoCount: Int, totalBytes: Long) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_play),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = Color.White
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.media_summary_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(
                        R.string.media_summary_detail,
                        videoCount,
                        formatFileSize(totalBytes)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MediaSectionTitle(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun ContinueWatchingRow(
    progress: WatchProgressEntity,
    onClick: () -> Unit
) {
    val fraction = if (progress.durationMs > 0L) {
        (progress.positionMs.toFloat() / progress.durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PosterImage(
                url = progress.posterUrl,
                contentDescription = progress.animeTitle,
                modifier = Modifier
                    .size(width = 58.dp, height = 74.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = progress.animeTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(
                        R.string.home_continue_progress,
                        formatEpisode(progress.episode),
                        (fraction * 100).toInt()
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
            Spacer(Modifier.width(10.dp))
            Icon(
                painter = painterResource(R.drawable.ic_play),
                contentDescription = stringResource(R.string.home_continue_resume),
                modifier = Modifier.size(26.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun VideoRow(
    title: String,
    subtitle: String,
    detail: String,
    posterUrl: String?,
    onPlay: () -> Unit,
    onDelete: (() -> Unit)?
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onPlay),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, top = 10.dp, end = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (posterUrl.isNullOrBlank()) {
                InitialThumb(title = title, iconRes = R.drawable.ic_play)
            } else {
                PosterImage(
                    url = posterUrl,
                    contentDescription = title,
                    modifier = Modifier
                        .size(width = 58.dp, height = 74.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onPlay) {
                Icon(
                    painter = painterResource(R.drawable.ic_play),
                    contentDescription = stringResource(R.string.media_play),
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = stringResource(R.string.media_delete),
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
