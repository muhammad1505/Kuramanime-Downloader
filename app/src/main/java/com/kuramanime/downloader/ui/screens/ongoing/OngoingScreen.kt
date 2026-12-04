package com.kuramanime.downloader.ui.screens.ongoing

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kuramanime.downloader.AppContainer
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.remote.AnimeSearchResult
import com.kuramanime.downloader.ui.components.EmptyStateScreen
import com.kuramanime.downloader.ui.components.ErrorCard
import com.kuramanime.downloader.ui.components.ErrorScreen
import com.kuramanime.downloader.ui.components.LoadingScreen
import com.kuramanime.downloader.ui.components.PosterImage
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider

@Composable
fun OngoingScreen(
    container: AppContainer,
    onOpenAnime: (String) -> Unit
) {
    val fallbackError = stringResource(R.string.ongoing_error)
    val viewModel: OngoingViewModel = viewModel(
        factory = AppViewModelProvider.ongoing(container, fallbackError)
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize()) {
        OngoingHeader(
            count = state.results.size,
            loading = state.isLoading && state.results.isEmpty()
        )

        when {
            state.isLoading && state.results.isEmpty() -> LoadingScreen()
            state.error != null && state.results.isEmpty() -> ErrorScreen(
                message = state.error.orEmpty(),
                onRetry = viewModel::load
            )
            state.results.isEmpty() -> EmptyStateScreen(
                iconRes = R.drawable.ic_fire,
                title = stringResource(R.string.ongoing_empty_title),
                body = stringResource(R.string.ongoing_empty_body)
            )
            else -> OngoingGrid(
                results = state.results,
                error = state.error,
                hasNextPage = state.hasNextPage,
                isLoadingMore = state.isLoadingMore,
                onOpenAnime = onOpenAnime,
                onLoadMore = viewModel::loadMore
            )
        }
    }
}

@Composable
private fun OngoingHeader(count: Int, loading: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.ongoing_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (count > 0) {
                Text(
                    text = stringResource(R.string.ongoing_count, count),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp
            )
        } else {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Text(
                    text = stringResource(R.string.ongoing_order),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun OngoingGrid(
    results: List<AnimeSearchResult>,
    error: String?,
    hasNextPage: Boolean,
    isLoadingMore: Boolean,
    onOpenAnime: (String) -> Unit,
    onLoadMore: () -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (error != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                ErrorCard(
                    message = error,
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = onLoadMore
                )
            }
        }

        items(results, key = { it.url }) { result ->
            OngoingCard(result = result, onClick = { onOpenAnime(result.url) })
        }

        if (hasNextPage) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Button(
                    onClick = onLoadMore,
                    enabled = !isLoadingMore,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        stringResource(
                            if (isLoadingMore) {
                                R.string.search_loading_more
                            } else {
                                R.string.search_load_more
                            }
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun OngoingCard(result: AnimeSearchResult, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(18.dp))
        ) {
            PosterImage(
                url = result.posterUrl,
                contentDescription = result.title,
                modifier = Modifier.fillMaxSize()
            )
            if (result.status.isNotBlank()) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp),
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.62f),
                    contentColor = Color.White
                ) {
                    Text(
                        text = result.status,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Spacer(Modifier.size(6.dp))
        Text(
            text = result.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        val meta = result.meta.ifBlank { result.type }
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
