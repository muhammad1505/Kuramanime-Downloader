package com.kuramanime.downloader.ui.screens.home

import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kuramanime.downloader.AppContainer
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.local.entity.WatchProgressEntity
import com.kuramanime.downloader.data.remote.AnimeCard
import com.kuramanime.downloader.ui.components.ErrorScreen
import com.kuramanime.downloader.ui.components.LoadingScreen
import com.kuramanime.downloader.ui.components.PosterImage
import com.kuramanime.downloader.ui.navigation.KuramaDestination
import com.kuramanime.downloader.ui.theme.HeroGradientEnd
import com.kuramanime.downloader.ui.theme.HeroGradientStart
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider
import com.kuramanime.downloader.util.formatEpisode
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    container: AppContainer,
    onNavigate: (KuramaDestination) -> Unit,
    onOpenAnime: (String) -> Unit,
    onContinueWatching: (WatchProgressEntity, String?) -> Unit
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
            onSeeAllLatest = { onNavigate(KuramaDestination.Ongoing) },
            onSeeHistory = { onNavigate(KuramaDestination.History) },
            onRetryLatest = viewModel::loadLatest,
            onOpenAnime = onOpenAnime,
            onContinueWatching = onContinueWatching
        )
    }
}

@Composable
private fun HomeContent(
    state: HomeUiState,
    onStart: () -> Unit,
    onSeeAllLatest: () -> Unit,
    onSeeHistory: () -> Unit,
    onRetryLatest: () -> Unit,
    onOpenAnime: (String) -> Unit,
    onContinueWatching: (WatchProgressEntity, String?) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            HeroSection(
                latest = state.latest.take(HERO_PAGE_LIMIT),
                onStart = onStart,
                onOpenAnime = onOpenAnime
            )
        }

        item {
            SectionHeader(
                title = stringResource(R.string.home_latest_title),
                iconRes = R.drawable.ic_fire,
                actionLabel = stringResource(R.string.action_see_all),
                onAction = onSeeAllLatest,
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

        item {
            SectionHeader(
                title = stringResource(R.string.home_continue_title),
                actionLabel = stringResource(R.string.action_see_all),
                onAction = onSeeHistory
            )
        }
        item {
            val progress = state.continueWatching
            if (progress != null) {
                val posterUrl = state.latest
                    .firstOrNull { it.title == progress.animeTitle }
                    ?.posterUrl
                ContinueWatchingCard(
                    progress = progress,
                    posterUrl = posterUrl,
                    onClick = { onContinueWatching(progress, posterUrl) }
                )
            } else {
                ContinueWatchingEmpty()
            }
        }
    }
}

@Composable
private fun HeroSection(
    latest: List<AnimeCard>,
    onStart: () -> Unit,
    onOpenAnime: (String) -> Unit
) {
    val pages = latest.take(HERO_PAGE_LIMIT)
    if (pages.isEmpty()) {
        HeroCard(card = null, onStart = onStart, onOpenAnime = onOpenAnime)
        return
    }

    val pagerState = rememberPagerState(pageCount = { pages.size })
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .height(HERO_HEIGHT),
            pageSpacing = 12.dp
        ) { page ->
            HeroCard(
                card = pages[page],
                onStart = onStart,
                onOpenAnime = onOpenAnime
            )
        }
        if (pages.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                pages.indices.forEach { index ->
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .size(if (index == pagerState.currentPage) 18.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (index == pagerState.currentPage) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                }
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroCard(
    card: AnimeCard?,
    onStart: () -> Unit,
    onOpenAnime: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(24.dp))
            .clickable { card?.let { onOpenAnime(it.animeUrl) } ?: onStart() }
    ) {
        if (card?.posterUrl != null) {
            PosterImage(
                url = card.posterUrl,
                contentDescription = card.title,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(listOf(HeroGradientStart, HeroGradientEnd))
                    )
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0x22000000),
                        0.42f to Color(0x44000000),
                        0.72f to Color(0xD908040F),
                        1f to Color(0xFA08040F)
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.home_hero_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                color = Color.White
            )
            Text(
                text = stringResource(R.string.home_hero_body),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.82f)
            )
            Spacer(Modifier.height(2.dp))
            Button(
                onClick = onStart,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White
                )
            ) {
                Text(stringResource(R.string.home_hero_action))
                Spacer(Modifier.width(8.dp))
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
private fun SectionHeader(
    title: String,
    @DrawableRes iconRes: Int? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    loading: Boolean = false
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier
                    .padding(end = 7.dp)
                    .size(20.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp
            )
        } else if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun AnimePosterCard(card: AnimeCard, onClick: () -> Unit) {
    // Judul menyatu di dalam kartu sampul supaya tidak terpotong oleh sudut
    // melengkung dan daftar tetap ringkas saat digulir horizontal.
    Box(
        modifier = Modifier
            .width(132.dp)
            .height(196.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        PosterImage(
            url = card.posterUrl,
            contentDescription = card.title,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.38f to Color.Transparent,
                        0.72f to Color(0x6608040F),
                        1f to Color(0xF208040F)
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = card.title,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (card.meta.isNotBlank()) {
                Text(
                    text = card.meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    progress: WatchProgressEntity,
    posterUrl: String?,
    onClick: () -> Unit
) {
    val fraction = if (progress.durationMs > 0L) {
        (progress.positionMs.toFloat() / progress.durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    val percent = (fraction * 100).roundToInt().coerceIn(1, 99)
    val episodeLabel = formatEpisode(progress.episode)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(156.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        if (posterUrl != null) {
            PosterImage(
                url = posterUrl,
                contentDescription = progress.animeTitle,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(HeroGradientStart, HeroGradientEnd, Color(0xFF2A123F))
                        )
                    )
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xE608040F), Color(0x9908040F), Color(0x2208040F))
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.72f)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = progress.animeTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(
                    R.string.home_continue_episode,
                    episodeLabel,
                    percent
                ),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.78f)
            )
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(50)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.White.copy(alpha = 0.18f)
            )
        }
        FilledIconButton(
            onClick = onClick,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp)
                .size(52.dp),
            colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White
            )
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_play),
                contentDescription = stringResource(
                    R.string.home_continue_open,
                    progress.animeTitle
                ),
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun ContinueWatchingEmpty() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_play),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.home_continue_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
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

private const val HERO_PAGE_LIMIT = 5
private val HERO_HEIGHT = 336.dp
