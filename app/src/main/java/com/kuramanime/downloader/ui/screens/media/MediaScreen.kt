package com.kuramanime.downloader.ui.screens.media

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kuramanime.downloader.AppContainer
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.local.entity.DownloadEntity
import com.kuramanime.downloader.data.local.entity.WatchProgressEntity
import com.kuramanime.downloader.ui.components.ErrorScreen
import com.kuramanime.downloader.ui.components.InitialThumb
import com.kuramanime.downloader.ui.components.LoadingScreen
import com.kuramanime.downloader.ui.components.PermissionPrompt
import com.kuramanime.downloader.ui.components.PosterImage
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider
import com.kuramanime.downloader.util.formatEpisode
import com.kuramanime.downloader.util.formatFileSize

@Composable
fun MediaScreen(
    container: AppContainer,
    onPlayDownload: (DownloadEntity, String) -> Unit,
    onPlayFile: (String, String, String?, Long) -> Unit,
    onContinueWatching: (WatchProgressEntity) -> Unit
) {
    val viewModel: MediaViewModel = viewModel(factory = AppViewModelProvider.media(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val error = state.error
    val context = LocalContext.current
    var missingFile by remember { mutableStateOf<DownloadEntity?>(null) }

    // Android hanya mengizinkan aplikasi membaca baris MediaStore milik instalasi
    // sebelumnya lewat izin media. Izin tidak diminta otomatis saat layar dibuka:
    // banner dan dialog konfirmasi membuat pengguna yang memutuskan.
    val readPermission = remember {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                Manifest.permission.READ_MEDIA_VIDEO
            Build.VERSION.SDK_INT == Build.VERSION_CODES.Q ->
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            else -> Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }
    var readGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, readPermission) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var showReadPrompt by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        readGranted = granted
        if (!granted) {
            container.logger.warn(
                "Media",
                "Izin baca penyimpanan ditolak; hanya berkas milik instalasi ini yang terbaca."
            )
        }
        viewModel.rescanFolder()
    }

    LaunchedEffect(Unit) {
        // Pindai ulang setiap kali layar dibuka agar berkas baru atau berkas yang
        // sudah dihapus tidak tertinggal di daftar lama.
        viewModel.rescanFolder()
    }

    // Pilih folder manual hanya dipakai sebagai jalan terakhir saat berkas unduhan
    // tertentu tidak ditemukan, bukan langkah wajib membuka menu Media.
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
            needsReadAccess = !readGranted,
            onRequestReadAccess = { showReadPrompt = true },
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
            onDeleteFolderVideo = viewModel::deleteFolderVideo,
            onContinueWatching = onContinueWatching
        )
    }

    if (showReadPrompt) {
        PermissionPrompt(
            title = stringResource(R.string.permission_media_title),
            message = stringResource(R.string.permission_media_body),
            onConfirm = {
                showReadPrompt = false
                permissionLauncher.launch(readPermission)
            },
            onDismiss = { showReadPrompt = false }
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
    needsReadAccess: Boolean,
    onRequestReadAccess: () -> Unit,
    onPlay: (DownloadEntity) -> Unit,
    onPlayFile: (String, String, String?, Long) -> Unit,
    onDelete: (Long) -> Unit,
    onDeleteFolderVideo: (MediaFolderVideo) -> Unit,
    onContinueWatching: (WatchProgressEntity) -> Unit
) {
    var pendingDelete by remember { mutableStateOf<DownloadEntity?>(null) }
    var pendingFolderDelete by remember { mutableStateOf<MediaFolderVideo?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MediaSummary(videoCount = state.videoCount, totalBytes = state.totalBytes)
        }

        if (needsReadAccess) {
            item {
                MediaAccessBanner(onAllow = onRequestReadAccess)
            }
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

        if (state.videos.isEmpty()) {
            // Pesan kosong hanya muncul bila tidak ada berkas sama sekali,
            // termasuk berkas hasil pemindaian folder di bagian bawah.
            if (state.folderVideos.isEmpty()) {
                item {
                    MediaSectionTitle(text = stringResource(R.string.media_videos_title))
                }
                item {
                    Text(
                        text = stringResource(R.string.media_videos_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            item {
                MediaSectionTitle(text = stringResource(R.string.media_videos_title))
            }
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
                    title = video.title,
                    subtitle = video.folderName?.let {
                        stringResource(R.string.media_folder_name, it)
                    } ?: stringResource(R.string.media_folder_video),
                    detail = formatFileSize(video.sizeBytes),
                    posterUrl = video.posterUrl,
                    onPlay = {
                        onPlayFile(video.uri, video.title, video.posterUrl, video.sizeBytes)
                    },
                    onDelete = { pendingFolderDelete = video }
                )
            }
        }
    }

    pendingFolderDelete?.let { video ->
        AlertDialog(
            onDismissRequest = { pendingFolderDelete = null },
            title = { Text(stringResource(R.string.media_delete_title)) },
            text = {
                Text(stringResource(R.string.media_delete_file_body, video.title))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteFolderVideo(video)
                        pendingFolderDelete = null
                    }
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingFolderDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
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
private fun MediaAccessBanner(onAllow: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.permission_media_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.media_access_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onAllow) {
                Text(stringResource(R.string.permission_allow))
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
