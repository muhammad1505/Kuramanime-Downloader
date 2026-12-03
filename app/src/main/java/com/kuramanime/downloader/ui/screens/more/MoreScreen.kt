package com.kuramanime.downloader.ui.screens.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kuramanime.downloader.R
import com.kuramanime.downloader.ui.components.InfoCard
import com.kuramanime.downloader.ui.components.MoreRow
import com.kuramanime.downloader.ui.components.SectionTitle
import com.kuramanime.downloader.ui.navigation.KuramaDestination

@Composable
fun MoreScreen(onNavigate: (KuramaDestination) -> Unit) {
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
        MoreRow(
            iconRes = R.drawable.ic_settings,
            title = stringResource(R.string.title_settings),
            subtitle = stringResource(R.string.more_settings_desc),
            onClick = { onNavigate(KuramaDestination.Settings) }
        )

        SectionTitle(stringResource(R.string.more_info_title))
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
