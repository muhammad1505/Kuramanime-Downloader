package com.kuramanime.downloader.ui.screens.more

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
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
import com.kuramanime.downloader.ui.components.InfoCard
import com.kuramanime.downloader.ui.components.MoreRow
import com.kuramanime.downloader.ui.components.SectionTitle
import com.kuramanime.downloader.ui.components.updateStatusText
import com.kuramanime.downloader.ui.navigation.KuramaDestination
import com.kuramanime.downloader.ui.screens.update.UpdateUiState
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider
import java.time.LocalDate

@Composable
fun MoreScreen(
    container: AppContainer,
    onNavigate: (KuramaDestination) -> Unit,
    updateState: UpdateUiState,
    onCheckUpdate: () -> Unit
) {
    val viewModel: MoreViewModel = viewModel(factory = AppViewModelProvider.more(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val createBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(JSON_MIME)
    ) { uri -> uri?.let(viewModel::export) }
    val openBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::restore) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionTitle(stringResource(R.string.more_manage_title))
        MoreRow(
            iconRes = R.drawable.ic_history,
            title = stringResource(R.string.title_history),
            subtitle = stringResource(R.string.more_history_desc),
            onClick = { onNavigate(KuramaDestination.History) }
        )
        MoreRow(
            iconRes = R.drawable.ic_failed,
            title = stringResource(R.string.title_failed),
            subtitle = stringResource(R.string.more_failed_desc),
            onClick = { onNavigate(KuramaDestination.FailedQueue) }
        )
        MoreRow(
            iconRes = R.drawable.ic_stats,
            title = stringResource(R.string.title_stats),
            subtitle = stringResource(R.string.more_stats_desc),
            onClick = { onNavigate(KuramaDestination.Stats) }
        )
        MoreRow(
            iconRes = R.drawable.ic_logs,
            title = stringResource(R.string.title_logs),
            subtitle = stringResource(R.string.more_logs_desc),
            onClick = { onNavigate(KuramaDestination.Logs) }
        )
        SectionTitle(stringResource(R.string.more_data_title))
        MoreRow(
            iconRes = R.drawable.ic_backup,
            title = stringResource(R.string.more_backup_title),
            subtitle = stringResource(R.string.more_backup_desc),
            onClick = {
                createBackup.launch("kuramanime-backup-${LocalDate.now()}.json")
            }
        )
        MoreRow(
            iconRes = R.drawable.ic_folder,
            title = stringResource(R.string.more_restore_title),
            subtitle = stringResource(R.string.more_restore_desc),
            onClick = {
                openBackup.launch(
                    arrayOf("application/json", "text/plain", "application/octet-stream")
                )
            }
        )
        if (state.isWorking) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        BackupStatus(state = state)

        SectionTitle(stringResource(R.string.more_info_title))
        MoreRow(
            iconRes = R.drawable.ic_refresh,
            title = stringResource(R.string.settings_update_check),
            subtitle = updateStatusText(updateState),
            onClick = onCheckUpdate
        )
        MoreRow(
            iconRes = R.drawable.ic_about,
            title = stringResource(R.string.title_about),
            subtitle = stringResource(R.string.more_about_desc),
            onClick = { onNavigate(KuramaDestination.About) }
        )

        InfoCard(
            title = stringResource(R.string.more_roadmap_title),
            body = stringResource(R.string.more_roadmap_body)
        )
        Text(
            text = stringResource(R.string.more_roadmap_download),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.more_roadmap_player),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.more_roadmap_backup),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun BackupStatus(state: MoreUiState) {
    val text = when {
        state.isWorking -> stringResource(R.string.more_backup_running)
        state.failed -> stringResource(R.string.more_backup_failed)
        state.exportedSubscriptions != null -> stringResource(
            R.string.more_backup_exported,
            state.exportedSubscriptions
        )
        state.restoredSubscriptions != null -> stringResource(
            R.string.more_backup_imported,
            state.restoredSubscriptions
        )
        else -> null
    } ?: return

    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = if (state.failed) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    )
}

private const val JSON_MIME = "application/json"
