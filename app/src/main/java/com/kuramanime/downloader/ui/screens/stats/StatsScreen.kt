package com.kuramanime.downloader.ui.screens.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kuramanime.downloader.AppContainer
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.repository.DashboardStats
import com.kuramanime.downloader.ui.components.ErrorScreen
import com.kuramanime.downloader.ui.components.LoadingScreen
import com.kuramanime.downloader.ui.components.SectionTitle
import com.kuramanime.downloader.ui.components.StageNote
import com.kuramanime.downloader.ui.components.StatCard
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider

@Composable
fun StatsScreen(container: AppContainer) {
    val viewModel: StatsViewModel = viewModel(factory = AppViewModelProvider.stats(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val error = state.error

    when {
        state.isLoading -> LoadingScreen()
        error != null -> ErrorScreen(message = error)
        else -> StatsContent(stats = state.stats)
    }
}

@Composable
private fun StatsContent(stats: DashboardStats) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionTitle(stringResource(R.string.stats_summary_title))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(
                label = stringResource(R.string.stats_subscriptions),
                value = stats.subscriptions.toString(),
                modifier = Modifier.weight(1f)
            )
            StatCard(
                label = stringResource(R.string.stats_active),
                value = stats.activeDownloads.toString(),
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(
                label = stringResource(R.string.stats_failed),
                value = stats.failedDownloads.toString(),
                modifier = Modifier.weight(1f)
            )
            StatCard(
                label = stringResource(R.string.stats_history),
                value = stats.historyEntries.toString(),
                modifier = Modifier.weight(1f)
            )
        }
        StatCard(
            label = stringResource(R.string.stats_completed),
            value = stats.completedDownloads.toString(),
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = stringResource(R.string.stats_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        StageNote(text = stringResource(R.string.stats_note))
    }
}
