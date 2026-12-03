package com.kuramanime.downloader.ui.screens.subscriptions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kuramanime.downloader.AppContainer
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.local.entity.SubscriptionEntity
import com.kuramanime.downloader.ui.components.EmptyStateScreen
import com.kuramanime.downloader.ui.components.ErrorScreen
import com.kuramanime.downloader.ui.components.LoadingScreen
import com.kuramanime.downloader.ui.components.StageNote
import com.kuramanime.downloader.ui.components.labelRes
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider
import com.kuramanime.downloader.util.formatEpisodeNumber

@Composable
fun SubscriptionsScreen(container: AppContainer) {
    val viewModel: SubscriptionsViewModel = viewModel(
        factory = AppViewModelProvider.subscriptions(container)
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val error = state.error

    when {
        state.isLoading -> LoadingScreen()
        error != null -> ErrorScreen(message = error)
        state.subscriptions.isEmpty() -> EmptyStateScreen(
            iconRes = R.drawable.ic_subscriptions,
            title = stringResource(R.string.subscriptions_empty_title),
            body = stringResource(R.string.subscriptions_empty_body),
            note = stringResource(R.string.subscriptions_stage_note)
        )
        else -> SubscriptionList(
            subscriptions = state.subscriptions,
            onToggle = { subscription, enabled -> viewModel.setEnabled(subscription.id, enabled) },
            onDelete = { subscription -> viewModel.delete(subscription.id) }
        )
    }
}

@Composable
private fun SubscriptionList(
    subscriptions: List<SubscriptionEntity>,
    onToggle: (SubscriptionEntity, Boolean) -> Unit,
    onDelete: (SubscriptionEntity) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { StageNote(text = stringResource(R.string.subscriptions_stage_note)) }
        items(subscriptions, key = { it.id }) { subscription ->
            SubscriptionCard(
                subscription = subscription,
                onToggle = { enabled -> onToggle(subscription, enabled) },
                onDelete = { onDelete(subscription) }
            )
        }
    }
}

@Composable
private fun SubscriptionCard(
    subscription: SubscriptionEntity,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = subscription.animeTitle,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                ModePill(modeLabel = stringResource(subscription.mode.labelRes()))
            }
            Text(
                text = stringResource(
                    R.string.subscription_last_episode,
                    formatEpisodeNumber(subscription.lastEpisode)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val details = listOfNotNull(subscription.quality, subscription.source)
            if (details.isNotEmpty()) {
                Text(
                    text = details.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.subscriptions_toggle),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Switch(checked = subscription.enabled, onCheckedChange = onToggle)
                IconButton(onClick = onDelete) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = stringResource(R.string.subscriptions_delete),
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ModePill(modeLabel: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
        contentColor = MaterialTheme.colorScheme.primary
    ) {
        Text(
            text = modeLabel,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall
        )
    }
}
