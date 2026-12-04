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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
    var showDownloadPicker by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { PosterHero(detail = detail) }
        item {
            DetailHeader(
                detail = detail,
                subscribed = subscribed,
                onToggleSubscription = onToggleSubscription
            )
        }
        item {
            Button(
                onClick = { showDownloadPicker = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(52.dp),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White
                )
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_download),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.anime_detail_download),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        item {
            TabRow(
                selectedTabIndex = tab,
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.primary,
                divider = {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    )
                }
            ) {
                Tab(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    text = {
                        Text(
                            text = stringResource(R.string.anime_detail_tab_episodes),
                            fontWeight = if (tab == 0) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                )
                Tab(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    text = {
                        Text(
                            text = stringResource(R.string.anime_detail_tab_info),
                            fontWeight = if (tab == 1) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                )
            }
        }

        if (tab == 0) {
            items(detail.episodes, key = { it.number }) { episode ->
                EpisodeRow(
                    episode = episode,
                    posterUrl = detail.posterUrl,
                    onClick = { onOpenEpisode(episode, detail.title) }
                )
            }
        } else {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column {
                        detail.info.forEachIndexed { index, item ->
                            if (index > 0) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant
                                        .copy(alpha = 0.35f)
                                )
                            }
                            InfoRow(label = item.label, value = item.value)
                        }
                    }
                }
            }
        }
    }

    if (showDownloadPicker) {
        DownloadEpisodeDialog(
            detail = detail,
            onDismiss = { showDownloadPicker = false },
            onSelect = { episode ->
                showDownloadPicker = false
                onOpenEpisode(episode, detail.title)
            }
        )
    }
}

@Composable
private fun PosterHero(detail: AnimeDetail) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(252.dp)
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
                        0f to Color(0x55000000),
                        0.55f to Color.Transparent,
                        1f to MaterialTheme.colorScheme.background
                    )
                )
        )
    }
}

@Composable
private fun DetailHeader(
    detail: AnimeDetail,
    subscribed: Boolean,
    onToggleSubscription: () -> Unit
) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = detail.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Black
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
                    modifier = Modifier.size(15.dp),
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
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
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
                FilterChip(
                    selected = subscribed,
                    onClick = onToggleSubscription,
                    label = {
                        Text(
                            text = stringResource(
                                if (subscribed) {
                                    R.string.anime_detail_unsubscribe
                                } else {
                                    R.string.anime_detail_subscribe
                                }
                            )
                        )
                    },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(
                                if (subscribed) {
                                    R.drawable.ic_check_circle
                                } else {
                                    R.drawable.ic_subscriptions
                                }
                            ),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }
        } else {
            FilterChip(
                selected = subscribed,
                onClick = onToggleSubscription,
                label = {
                    Text(
                        text = stringResource(
                            if (subscribed) {
                                R.string.anime_detail_unsubscribe
                            } else {
                                R.string.anime_detail_subscribe
                            }
                        )
                    )
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(
                            if (subscribed) {
                                R.drawable.ic_check_circle
                            } else {
                                R.drawable.ic_subscriptions
                            }
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            )
        }

        if (detail.synopsis.isNotBlank()) {
            Text(
                text = detail.synopsis,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: AnimeEpisode,
    posterUrl: String?,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 76.dp, height = 52.dp)
                    .clip(RoundedCornerShape(12.dp))
            ) {
                PosterImage(
                    url = posterUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xCC08040F))
                            )
                        )
                )
                Text(
                    text = episode.number.toString(),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.anime_detail_episode_label, episode.number),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.anime_detail_episode_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                modifier = Modifier
                    .size(38.dp)
                    .clickable(onClick = onClick),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary,
                contentColor = Color.White
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_download),
                        contentDescription = stringResource(R.string.anime_detail_episode_hint),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadEpisodeDialog(
    detail: AnimeDetail,
    onDismiss: () -> Unit,
    onSelect: (AnimeEpisode) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.anime_detail_download_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.anime_detail_download_dialog_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(
                    modifier = Modifier.heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(detail.episodes, key = { it.number }) { episode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelect(episode) }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.anime_detail_episode_label,
                                    episode.number
                                ),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_download),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}
