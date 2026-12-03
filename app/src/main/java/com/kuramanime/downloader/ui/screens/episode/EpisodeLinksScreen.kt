package com.kuramanime.downloader.ui.screens.episode

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kuramanime.downloader.AppContainer
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.remote.EpisodeMirror
import com.kuramanime.downloader.ui.components.EmptyStateScreen
import com.kuramanime.downloader.ui.components.ErrorScreen
import com.kuramanime.downloader.ui.components.LoadingScreen
import com.kuramanime.downloader.ui.components.StageNote
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider
import java.net.URI

@Composable
fun EpisodeLinksScreen(
    container: AppContainer,
    episodeUrl: String,
    animeTitle: String,
    episodeNumber: Int,
    onPlay: (EpisodeMirror) -> Unit
) {
    val viewModel: EpisodeLinksViewModel = viewModel(
        factory = AppViewModelProvider.episodeLinks(
            container = container,
            episodeUrl = episodeUrl,
            animeTitle = animeTitle,
            episodeNumber = episodeNumber
        )
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val queuedMessage = stringResource(R.string.episode_links_queued)
    val error = state.error

    when {
        state.isLoading -> LoadingScreen()
        error != null -> ErrorScreen(message = error, onRetry = viewModel::load)
        state.mirrors.isEmpty() -> EmptyStateScreen(
            iconRes = R.drawable.ic_download,
            title = stringResource(R.string.episode_links_empty_title),
            body = stringResource(R.string.episode_links_empty_body),
            note = stringResource(R.string.episode_links_note)
        )
        else -> MirrorList(
            mirrors = state.mirrors,
            onPlay = onPlay,
            onDownload = { mirror ->
                viewModel.download(mirror)
                Toast.makeText(context, queuedMessage, Toast.LENGTH_SHORT).show()
            },
            onCopy = { url -> copyLink(context, url) }
        )
    }
}

@Composable
private fun MirrorList(
    mirrors: List<EpisodeMirror>,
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
private fun MirrorRow(
    mirror: EpisodeMirror,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onCopy: (String) -> Unit
) {
    val url = mirror.url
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
            }
            if (url != null) {
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onPlay) {
                    Icon(
                        painter = painterResource(R.drawable.ic_play),
                        contentDescription = stringResource(R.string.episode_links_play),
                        modifier = Modifier.size(22.dp),
                        tint = MaterialTheme.colorScheme.primary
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
