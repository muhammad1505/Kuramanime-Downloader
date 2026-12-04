package com.kuramanime.downloader.ui.screens.logs

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kuramanime.downloader.AppContainer
import com.kuramanime.downloader.R
import com.kuramanime.downloader.ui.components.EmptyStateScreen
import com.kuramanime.downloader.ui.components.ErrorScreen
import com.kuramanime.downloader.ui.components.LoadingScreen
import com.kuramanime.downloader.ui.components.StageNote
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider

@Composable
fun LogsScreen(container: AppContainer) {
    val viewModel: LogsViewModel = viewModel(factory = AppViewModelProvider.logs(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val error = state.error
    var showClearDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (state.tag == null) {
                    stringResource(R.string.logs_line_count, state.lines.size)
                } else {
                    stringResource(
                        R.string.logs_filtered_count,
                        state.visibleLines.size,
                        state.lines.size
                    )
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = viewModel::refresh) {
                Icon(
                    painter = painterResource(R.drawable.ic_refresh),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.action_refresh),
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
            TextButton(onClick = { showClearDialog = true }) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.action_clear),
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = state.tag == null,
                onClick = { viewModel.selectTag(null) },
                label = { Text(text = stringResource(R.string.logs_filter_all)) }
            )
            LOG_TAGS.forEach { tag ->
                FilterChip(
                    selected = state.tag == tag,
                    onClick = { viewModel.selectTag(tag) },
                    label = { Text(text = tag) }
                )
            }
        }

        when {
            state.isLoading -> LoadingScreen(modifier = Modifier.weight(1f))
            error != null -> ErrorScreen(
                message = error,
                modifier = Modifier.weight(1f),
                onRetry = viewModel::refresh
            )
            state.lines.isEmpty() -> EmptyStateScreen(
                iconRes = R.drawable.ic_logs,
                title = stringResource(R.string.logs_empty_title),
                body = stringResource(R.string.logs_empty_body),
                modifier = Modifier.weight(1f),
                note = stringResource(R.string.logs_stage_note)
            )
            state.visibleLines.isEmpty() -> EmptyStateScreen(
                iconRes = R.drawable.ic_logs,
                title = stringResource(R.string.logs_filter_empty_title),
                body = stringResource(R.string.logs_filter_empty_body),
                modifier = Modifier.weight(1f),
                note = stringResource(R.string.logs_stage_note)
            )
            else -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp)
            ) {
                items(state.visibleLines) { line ->
                    Text(
                        text = line,
                        modifier = Modifier.padding(bottom = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (line.contains(WARN_MARKER) || line.contains(ERROR_MARKER)) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }

        if (state.lines.isNotEmpty()) {
            StageNote(
                text = stringResource(R.string.logs_stage_note),
                modifier = Modifier.padding(16.dp)
            )
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.logs_clear_title)) },
            text = { Text(stringResource(R.string.logs_clear_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clear()
                        showClearDialog = false
                    }
                ) {
                    Text(stringResource(R.string.action_clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

private const val WARN_MARKER = "[WARN]"
private const val ERROR_MARKER = "[ERROR]"
