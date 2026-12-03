package com.kuramanime.downloader.ui.screens.anime

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import com.kuramanime.downloader.data.remote.AnimeDetail
import com.kuramanime.downloader.data.remote.AnimeEpisode
import com.kuramanime.downloader.ui.components.EmptyStateScreen
import com.kuramanime.downloader.ui.components.ErrorScreen
import com.kuramanime.downloader.ui.components.InfoRow
import com.kuramanime.downloader.ui.components.LoadingScreen
import com.kuramanime.downloader.ui.components.PosterImage
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider

private const val SEPARATOR = " · "

@Composable
fun AnimeDetailScreen(
    container: AppContainer,
    animeUrl: String,
    onOpenEpisode: (AnimeEpisode, String) -> Unit
) {
    val viewModel: AnimeDetailViewModel = viewModel(
        factory = AppViewModelProvider.animeDetail(container, animeUrl)
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val subscription by viewModel.subscription.collectAsStateWithLifecycle()
    val error = state.error
    val detail = state.detail

    when {
        state.isLoading -> LoadingScreen()
        error != null -> ErrorScreen(message = error, onRetry = viewModel::load)
        detail == null || detail.episodes.isEmpty() -> EmptyStateScreen(
            iconRes = R.drawable.ic_failed,
            title = stringResource(R.string.anime_detail_empty),
            body = stringResource(R.string.anime_detail_empty_body)
        )
        else -> DetailContent(
            detail = detail,
            subscribed = subscription != null,
            onToggleSubscription = viewModel::toggleSubscription,
            onOpenEpisode = onOpenEpisode
        )
    }
}

@Composable
private fun DetailContent(
    detail: AnimeDetail,
    subscribed: Boolean,
    onToggleSubscription: () -> Unit,
    onOpenEpisode: (AnimeEpisode, String) -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { PosterHero(detail = detail) }
        item { DetailHeader(detail = detail) }
        item {
            OutlinedButton(
                onClick = onToggleSubscription,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Icon(
                    painter = painterResource(
                        if (subscribed) R.drawable.ic_delete else R.drawable.ic_subscriptions
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        if (subscribed) {
                            R.string.anime_detail_unsubscribe
                        } else {
                            R.string.anime_detail_subscribe
                        }
                    )
                )
            }
        }
        item {
            TabRow(
                selectedTabIndex = tab,
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Tab(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    text = { Text(stringResource(R.string.anime_detail_tab_episodes)) }
                )
                Tab(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    text = { Text(stringResource(R.string.anime_detail_tab_info)) }
                )
            }
        }

        if (tab == 0) {
            items(detail.episodes, key = { it.number }) { episode ->
                EpisodeRow(
                    episode = episode,
                    onClick = { onOpenEpisode(episode, detail.title) }
                )
            }
        } else {
            items(detail.info) { item -> InfoRow(label = item.label, value = item.value) }
        }
    }
}

@Composable
private fun PosterHero(detail: AnimeDetail) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
    ) {
        PosterImage(
            url = detail.posterUrl,
            contentDescription = detail.title,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, MaterialTheme.colorScheme.background)
                    )
                )
        )
    }
}

@Composable
private fun DetailHeader(detail: AnimeDetail) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = detail.title,
            style = MaterialTheme.typography.headlineSmall
        )

        val episodesLabel = stringResource(
            R.string.anime_detail_episode_count,
            detail.episodes.size
        )
        val meta = listOfNotNull(
            detail.type.takeIf { it.isNotBlank() },
            detail.status.takeIf { it.isNotBlank() },
            episodesLabel
        ).joinToString(SEPARATOR)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            detail.score?.let { score ->
                Icon(
                    painter = painterResource(R.drawable.ic_star),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.tertiary
                )
                Text(
                    text = stringResource(R.string.anime_detail_score, score),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = SEPARATOR,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (detail.genres.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                detail.genres.forEach { genre ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = genre,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (detail.synopsis.isNotBlank()) {
            Text(
                text = detail.synopsis,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EpisodeRow(episode: AnimeEpisode, onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.medium
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = episode.number.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.anime_detail_episode_label, episode.number),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = stringResource(R.string.anime_detail_episode_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_download),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}
