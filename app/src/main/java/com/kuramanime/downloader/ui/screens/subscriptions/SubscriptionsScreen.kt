package com.kuramanime.downloader.ui.screens.subscriptions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kuramanime.downloader.AppContainer
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.local.entity.SubscriptionEntity
import com.kuramanime.downloader.data.local.model.SubscriptionMode
import com.kuramanime.downloader.ui.components.EmptyStateScreen
import com.kuramanime.downloader.ui.components.ErrorScreen
import com.kuramanime.downloader.ui.components.InitialThumb
import com.kuramanime.downloader.ui.components.LoadingScreen
import com.kuramanime.downloader.ui.components.PosterImage
import com.kuramanime.downloader.ui.components.StageNote
import com.kuramanime.downloader.ui.components.labelRes
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider
import com.kuramanime.downloader.util.formatDateTime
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
            state = state,
            onCheck = viewModel::checkNow,
            onToggle = { subscription, enabled -> viewModel.setEnabled(subscription.id, enabled) },
            onMode = { subscription, mode -> viewModel.setMode(subscription.id, mode) },
            onMaxNewEpisodes = { subscription, limit ->
                viewModel.setMaxNewEpisodes(subscription.id, limit)
            },
            onDelete = { subscription -> viewModel.delete(subscription.id) }
        )
    }
}

@Composable
private fun SubscriptionList(
    state: SubscriptionsUiState,
    onCheck: () -> Unit,
    onToggle: (SubscriptionEntity, Boolean) -> Unit,
    onMode: (SubscriptionEntity, SubscriptionMode) -> Unit,
    onMaxNewEpisodes: (SubscriptionEntity, Int) -> Unit,
    onDelete: (SubscriptionEntity) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            CheckHeader(
                isChecking = state.isChecking,
                lastCheck = state.lastCheck,
                newEpisodes = state.checkResult?.newEpisodes,
                animeWithNewEpisodes = state.checkResult?.animeWithNewEpisodes,
                queuedDownloads = state.checkResult?.queuedDownloads ?: 0,
                failed = state.checkFailed,
                onCheck = onCheck
            )
        }
        items(state.subscriptions, key = { it.id }) { subscription ->
            SubscriptionCard(
                subscription = subscription,
                onToggle = { enabled -> onToggle(subscription, enabled) },
                onMode = { mode -> onMode(subscription, mode) },
                onMaxNewEpisodes = { limit -> onMaxNewEpisodes(subscription, limit) },
                onDelete = { onDelete(subscription) }
            )
        }
    }
}

@Composable
private fun CheckHeader(
    isChecking: Boolean,
    lastCheck: Long,
    newEpisodes: Int?,
    animeWithNewEpisodes: Int?,
    queuedDownloads: Int,
    failed: Boolean,
    onCheck: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StageNote(text = stringResource(R.string.subscriptions_stage_note))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = when {
                    isChecking -> stringResource(R.string.subscriptions_checking)
                    failed -> stringResource(R.string.subscriptions_check_failed)
                    newEpisodes != null && newEpisodes > 0 -> stringResource(
                        R.string.subscriptions_check_found,
                        newEpisodes,
                        animeWithNewEpisodes ?: 0
                    )
                    newEpisodes != null -> stringResource(R.string.subscriptions_check_none)
                    lastCheck > 0L -> stringResource(
                        R.string.subscriptions_last_check,
                        formatDateTime(lastCheck)
                    )
                    else -> stringResource(R.string.subscriptions_never_checked)
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onCheck, enabled = !isChecking) {
                if (isChecking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_refresh),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.subscriptions_check_now))
            }
        }
        if (newEpisodes != null && newEpisodes > 0 && queuedDownloads > 0) {
            Text(
                text = stringResource(R.string.subscriptions_check_queued, queuedDownloads),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun SubscriptionCard(
    subscription: SubscriptionEntity,
    onToggle: (Boolean) -> Unit,
    onMode: (SubscriptionMode) -> Unit,
    onMaxNewEpisodes: (Int) -> Unit,
    onDelete: () -> Unit
) {
    var showLimitDialog by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val posterUrl = subscription.posterUrl
                if (posterUrl.isNullOrBlank()) {
                    InitialThumb(
                        title = subscription.animeTitle,
                        iconRes = R.drawable.ic_subscriptions
                    )
                } else {
                    PosterImage(
                        url = posterUrl,
                        contentDescription = subscription.animeTitle,
                        modifier = Modifier
                            .size(width = 58.dp, height = 74.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = subscription.animeTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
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
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(checked = subscription.enabled, onCheckedChange = onToggle)
            }

            Text(
                text = stringResource(R.string.subscriptions_mode_label),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SubscriptionMode.entries.forEach { mode ->
                    FilterChip(
                        selected = subscription.mode == mode,
                        onClick = { onMode(mode) },
                        label = { Text(text = stringResource(mode.labelRes())) }
                    )
                }
            }

            LimitRow(
                maxNewEpisodes = subscription.maxNewEpisodes,
                onChange = { showLimitDialog = true }
            )

            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onDelete) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.subscriptions_delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }

    if (showLimitDialog) {
        LimitDialog(
            current = subscription.maxNewEpisodes,
            onDismiss = { showLimitDialog = false },
            onSelect = { limit ->
                onMaxNewEpisodes(limit)
                showLimitDialog = false
            }
        )
    }
}

@Composable
private fun LimitRow(maxNewEpisodes: Int, onChange: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.subscriptions_limit_label),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (maxNewEpisodes > 0) {
                    stringResource(R.string.subscriptions_limit_value, maxNewEpisodes)
                } else {
                    stringResource(R.string.subscriptions_limit_all)
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
        }
        TextButton(onClick = onChange) {
            Text(text = stringResource(R.string.action_change))
        }
    }
}

@Composable
private fun LimitDialog(current: Int, onDismiss: () -> Unit, onSelect: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.subscriptions_limit_dialog_title)) },
        text = {
            Column {
                LIMIT_OPTIONS.forEach { limit ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(limit) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = current == limit, onClick = { onSelect(limit) })
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (limit > 0) {
                                stringResource(R.string.subscriptions_limit_value, limit)
                            } else {
                                stringResource(R.string.subscriptions_limit_all)
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.subscriptions_limit_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_close))
            }
        }
    )
}

/** 0 berarti tanpa batas. */
private val LIMIT_OPTIONS = listOf(0, 1, 2, 3, 5, 10)
