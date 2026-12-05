package com.kuramanime.downloader.ui.screens.episode

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kuramanime.downloader.AppContainer
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.remote.EpisodeLoadStage
import com.kuramanime.downloader.data.remote.EpisodeMirror
import com.kuramanime.downloader.ui.components.EmptyStateScreen
import com.kuramanime.downloader.ui.components.ErrorScreen
import com.kuramanime.downloader.ui.components.InitialThumb
import com.kuramanime.downloader.ui.components.PermissionPrompt
import com.kuramanime.downloader.ui.components.PosterImage
import com.kuramanime.downloader.ui.components.StageNote
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider
import java.net.URI

@Composable
fun EpisodeLinksScreen(
    container: AppContainer,
    episodeUrl: String,
    animeTitle: String,
    episodeNumber: Int,
    posterUrl: String? = null,
    autoPlay: Boolean = false,
    preferredQuality: String = "",
    preferredMirror: String = "",
    onPlay: (EpisodeMirror) -> Unit
) {
    val viewModel: EpisodeLinksViewModel = viewModel(
        factory = AppViewModelProvider.episodeLinks(
            container = container,
            episodeUrl = episodeUrl,
            animeTitle = animeTitle,
            episodeNumber = episodeNumber,
            posterUrl = posterUrl,
            autoPlay = autoPlay,
            preferredQuality = preferredQuality,
            preferredMirror = preferredMirror
        )
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val queuedMessage = stringResource(R.string.episode_links_queued)
    val error = state.error
    val autoPlayMirror = state.autoPlayMirror

    // Izin unduhan bersifat opsional dan hanya diajukan setelah pengguna
    // menyetujui dialog penjelasan, bukan otomatis saat aplikasi dibuka.
    var pendingDownload by remember { mutableStateOf<EpisodeMirror?>(null) }
    var pendingPermission by remember { mutableStateOf<String?>(null) }

    fun queueDownload(mirror: EpisodeMirror) {
        viewModel.download(mirror)
        Toast.makeText(context, queuedMessage, Toast.LENGTH_SHORT).show()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        // Penolakan tidak membatalkan unduhan: notifikasi hanya informatif dan
        // Android 8–9 otomatis memakai folder aplikasi sebagai cadangan.
        pendingDownload?.let(::queueDownload)
        pendingDownload = null
        pendingPermission = null
    }

    // Episode berikutnya langsung diputar tanpa menunggu pengguna memilih
    // ulang mirror. Penanda dikonsumsi dulu agar kembali dari pemutar tidak
    // memicu pemutaran berulang.
    LaunchedEffect(autoPlayMirror) {
        if (autoPlayMirror != null) {
            viewModel.consumeAutoPlay()
            onPlay(autoPlayMirror)
        }
    }

    when {
        state.isLoading -> EpisodeLinksLoading(state, autoPlay)
        state.timedOut -> ErrorScreen(
            message = stringResource(R.string.episode_links_timeout),
            onRetry = viewModel::load
        )
        error != null -> ErrorScreen(message = error, onRetry = viewModel::load)
        state.mirrors.isEmpty() -> EmptyStateScreen(
            iconRes = R.drawable.ic_download,
            title = stringResource(R.string.episode_links_empty_title),
            body = stringResource(R.string.episode_links_empty_body),
            note = stringResource(R.string.episode_links_not_ready_note),
            actionLabel = stringResource(R.string.action_retry),
            onAction = viewModel::load
        )
        else -> MirrorList(
            animeTitle = animeTitle,
            episodeNumber = episodeNumber,
            posterUrl = posterUrl,
            mirrors = state.mirrors,
            canPlay = container.mediaResolver::canPlay,
            onPlay = onPlay,
            onDownload = { mirror ->
                val missing = missingDownloadPermission(context)
                if (missing == null) {
                    queueDownload(mirror)
                } else {
                    pendingDownload = mirror
                    pendingPermission = missing
                }
            },
            onCopy = { url -> copyLink(context, url) }
        )
    }

    pendingPermission?.let { permission ->
        val notification = permission == Manifest.permission.POST_NOTIFICATIONS
        PermissionPrompt(
            title = stringResource(
                if (notification) R.string.permission_notification_title
                else R.string.permission_storage_title
            ),
            message = stringResource(
                if (notification) R.string.permission_notification_body
                else R.string.permission_storage_body
            ),
            dismissLabel = stringResource(R.string.permission_skip_download),
            onConfirm = { permissionLauncher.launch(permission) },
            onDismiss = {
                pendingPermission = null
                pendingDownload?.let(::queueDownload)
                pendingDownload = null
            }
        )
    }
}

/** Izin opsional yang belum diberikan sebelum mengunduh; null bila tidak perlu. */
private fun missingDownloadPermission(context: Context): String? = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) != PackageManager.PERMISSION_GRANTED -> Manifest.permission.POST_NOTIFICATIONS

    Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) != PackageManager.PERMISSION_GRANTED -> Manifest.permission.WRITE_EXTERNAL_STORAGE

    else -> null
}

/**
 * Progres bertahap supaya pengguna tahu aplikasi masih bekerja ketika
 * jaringan lambat, bukan langsung menampilkan "tautan belum tersedia".
 */
@Composable
private fun EpisodeLinksLoading(state: EpisodeLinksUiState, autoPlay: Boolean = false) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.episode_links_loading_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stageText(state.stage),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(
                R.string.episode_links_loading_attempt,
                state.attempt,
                state.totalAttempts
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (autoPlay) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.episode_links_autoplay_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(22.dp))
        StageNote(text = stringResource(R.string.episode_links_loading_note))
    }
}

@Composable
private fun stageText(stage: EpisodeLoadStage): String = when (stage) {
    EpisodeLoadStage.CONNECTING -> stringResource(R.string.episode_links_stage_connecting)
    EpisodeLoadStage.TOKEN -> stringResource(R.string.episode_links_stage_token)
    EpisodeLoadStage.LINKS -> stringResource(R.string.episode_links_stage_links)
    EpisodeLoadStage.RETRY -> stringResource(R.string.episode_links_stage_retry)
}

@Composable
private fun MirrorList(
    animeTitle: String,
    episodeNumber: Int,
    posterUrl: String?,
    mirrors: List<EpisodeMirror>,
    canPlay: (String) -> Boolean,
    onPlay: (EpisodeMirror) -> Unit,
    onDownload: (EpisodeMirror) -> Unit,
    onCopy: (String) -> Unit
) {
    val groups = mirrors.groupBy { it.quality }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            EpisodeHeader(
                animeTitle = animeTitle,
                episodeNumber = episodeNumber,
                posterUrl = posterUrl,
                linkCount = mirrors.size
            )
        }

        groups.forEach { (quality, groupMirrors) ->
            item {
                Text(
                    text = quality.ifBlank { stringResource(R.string.episode_quality_unknown) },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            items(groupMirrors) { mirror ->
                MirrorRow(
                    mirror = mirror,
                    canPlay = canPlay,
                    onPlay = { onPlay(mirror) },
                    onDownload = { onDownload(mirror) },
                    onCopy = onCopy
                )
            }
        }

        item {
            StageNote(
                text = stringResource(R.string.episode_links_note),
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Composable
private fun EpisodeHeader(
    animeTitle: String,
    episodeNumber: Int,
    posterUrl: String?,
    linkCount: Int
) {
    val fallbackTitle = stringResource(R.string.title_episode_links)
    val episodeText = if (episodeNumber > 0) {
        stringResource(R.string.anime_detail_episode_label, episodeNumber)
    } else {
        null
    }
    val detail = listOfNotNull(
        episodeText,
        stringResource(R.string.episode_links_count, linkCount)
    ).joinToString(" · ")

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!posterUrl.isNullOrBlank()) {
                PosterImage(
                    url = posterUrl,
                    contentDescription = animeTitle.ifBlank { fallbackTitle },
                    modifier = Modifier
                        .size(width = 58.dp, height = 74.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
            } else {
                InitialThumb(
                    title = animeTitle.ifBlank { fallbackTitle },
                    iconRes = R.drawable.ic_play
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = animeTitle.ifBlank { fallbackTitle },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun MirrorRow(
    mirror: EpisodeMirror,
    canPlay: (String) -> Boolean,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onCopy: (String) -> Unit
) {
    val url = mirror.url
    val playable = url != null && canPlay(url)
    val shape = MaterialTheme.shapes.medium

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = if (url == null) {
            MaterialTheme.colorScheme.surfaceVariant
        } else {
            MaterialTheme.colorScheme.surface
        }
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = mirror.label,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = url?.let { hostOf(it) }
                        ?: stringResource(R.string.episode_links_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (url != null && !playable) {
                    Text(
                        text = stringResource(R.string.episode_links_play_unavailable_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (url != null) {
                Spacer(Modifier.width(4.dp))
                // Dimatikan untuk host tanpa resolver media supaya pemutar tidak
                // menerima halaman mirror dan langsung gagal.
                IconButton(onClick = onPlay, enabled = playable) {
                    Icon(
                        painter = painterResource(R.drawable.ic_play),
                        contentDescription = stringResource(
                            if (playable) {
                                R.string.episode_links_play
                            } else {
                                R.string.episode_links_play_unavailable
                            }
                        ),
                        modifier = Modifier.size(22.dp),
                        tint = if (playable) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        }
                    )
                }
                IconButton(onClick = { onCopy(url) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_copy),
                        contentDescription = stringResource(R.string.episode_links_copy),
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDownload) {
                    Icon(
                        painter = painterResource(R.drawable.ic_download),
                        contentDescription = stringResource(R.string.episode_links_download),
                        modifier = Modifier.size(22.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

private fun copyLink(context: Context, url: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("tautan", url))
    Toast.makeText(context, R.string.episode_links_copied, Toast.LENGTH_SHORT).show()
}

private fun hostOf(url: String): String =
    runCatching { URI(url).host }.getOrNull().orEmpty().ifBlank { url }
