package com.kuramanime.downloader.ui.screens.home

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kuramanime.downloader.AppContainer
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.remote.AnimeCard
import com.kuramanime.downloader.data.repository.DashboardStats
import com.kuramanime.downloader.ui.components.ErrorScreen
import com.kuramanime.downloader.ui.components.LoadingScreen
import com.kuramanime.downloader.ui.components.PosterImage
import com.kuramanime.downloader.ui.components.StatCard
import com.kuramanime.downloader.ui.navigation.KuramaDestination
import com.kuramanime.downloader.ui.theme.HeroGradientEnd
import com.kuramanime.downloader.ui.theme.HeroGradientStart
import com.kuramanime.downloader.ui.theme.PurpleDeep
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider

@Composable
fun HomeScreen(
    container: AppContainer,
    onNavigate: (KuramaDestination) -> Unit,
    onOpenAnime: (String) -> Unit
) {
    val viewModel: HomeViewModel = viewModel(factory = AppViewModelProvider.home(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val error = state.error

    when {
        state.isLoading -> LoadingScreen()
        error != null -> ErrorScreen(message = error)
        else -> HomeContent(
            state = state,
            onStart = { onNavigate(KuramaDestination.Search) },
            onRetryLatest = viewModel::loadLatest,
            onOpenAnime = onOpenAnime
        )
    }
}

@Composable
private fun HomeContent(
    state: HomeUiState,
    onStart: () -> Unit,
    onRetryLatest: () -> Unit,
    onOpenAnime: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item { HeroCard(onStart = onStart) }

        item {
            SectionHeader(
                title = stringResource(R.string.home_latest_title),
                loading = state.latestLoading && state.latest.isEmpty()
            )
        }

        item {
            when {
                state.latestError != null && state.latest.isEmpty() -> LatestError(
                    message = state.latestError,
                    onRetry = onRetryLatest
                )
                state.latest.isEmpty() && !state.latestLoading -> Text(
                    text = stringResource(R.string.home_latest_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.latest, key = { it.animeUrl }) { card ->
                        AnimePosterCard(card = card, onClick = { onOpenAnime(card.animeUrl) })
                    }
                }
            }
        }

        item { StatsSection(stats = state.stats) }
    }
}

@Composable
private fun HeroCard(onStart: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(Brush.linearGradient(listOf(HeroGradientStart, HeroGradientEnd)))
            .padding(20.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.home_hero_badge),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.78f),
                letterSpacing = 1.6.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.home_hero_title),
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White
            )
            Text(
                text = stringResource(R.string.home_hero_body),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.85f)
            )
            Spacer(Modifier.height(2.dp))
            Button(
                onClick = onStart,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = PurpleDeep
                )
            ) {
                Text(stringResource(R.string.home_hero_action))
                Spacer(Modifier.width(6.dp))
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, loading: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium
        )
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp
            )
        }
    }
}

@Composable
private fun AnimePosterCard(card: AnimeCard, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(116.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
    ) {
        PosterImage(
            url = card.posterUrl,
            contentDescription = card.title,
            modifier = Modifier
                .fillMaxWidth()
                .height(158.dp)
                .clip(MaterialTheme.shapes.medium)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = card.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (card.meta.isNotBlank()) {
            Text(
                text = card.meta,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LatestError(message: String, onRetry: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = message,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = onRetry) {
            Text(stringResource(R.string.action_retry))
        }
    }
}

@Composable
private fun StatsSection(stats: DashboardStats) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.home_stats_title),
            style = MaterialTheme.typography.titleMedium
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(
                label = stringResource(R.string.home_stat_active),
                value = stats.activeDownloads.toString(),
                modifier = Modifier.weight(1f)
            )
            StatCard(
                label = stringResource(R.string.home_stat_subscriptions),
                value = stats.subscriptions.toString(),
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(
                label = stringResource(R.string.home_stat_failed),
                value = stats.failedDownloads.toString(),
                modifier = Modifier.weight(1f)
            )
            StatCard(
                label = stringResource(R.string.home_stat_history),
                value = stats.historyEntries.toString(),
                modifier = Modifier.weight(1f)
            )
        }
    }
}
