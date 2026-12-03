package com.kuramanime.downloader.ui.screens.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kuramanime.downloader.AppContainer
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.preferences.SettingsSanitizer
import com.kuramanime.downloader.data.preferences.ThemeMode
import com.kuramanime.downloader.ui.components.ErrorCard
import com.kuramanime.downloader.ui.components.LoadingScreen
import com.kuramanime.downloader.ui.components.MoreRow
import com.kuramanime.downloader.ui.components.SectionTitle
import com.kuramanime.downloader.ui.components.labelRes
import com.kuramanime.downloader.ui.navigation.KuramaDestination
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(container: AppContainer, onNavigate: (KuramaDestination) -> Unit) {
    val viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.settings(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val writeError by viewModel.writeError.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var folderError by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSourceDialog by remember { mutableStateOf(false) }
    var showIntervalDialog by remember { mutableStateOf(false) }
    var pendingConnections by remember(state.settings.maxConnections) {
        mutableFloatStateOf(state.settings.maxConnections.toFloat())
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) {
            return@rememberLauncherForActivityResult
        }
        val persisted = runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }.isSuccess
        folderError = !persisted
        if (persisted) {
            viewModel.setDownloadFolder(uri.toString())
        }
    }

    val settings = state.settings
    val error = state.error

    if (state.isLoading) {
        LoadingScreen()
        return
    }

    val autoLabel = stringResource(R.string.settings_value_auto)
    val folderLabel = settings.downloadFolderUri
        ?.let { storedUri -> Uri.parse(storedUri).lastPathSegment ?: storedUri }
        ?: stringResource(R.string.settings_folder_default)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        error?.let { message -> ErrorCard(message = message) }
        writeError?.let { message -> ErrorCard(message = message) }
        if (folderError) {
            ErrorCard(message = stringResource(R.string.settings_folder_error))
        }

        SectionTitle(stringResource(R.string.settings_appearance_title))
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_theme),
                    style = MaterialTheme.typography.titleMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = { Text(stringResource(mode.labelRes())) }
                        )
                    }
                }
            }
        }

        SectionTitle(stringResource(R.string.settings_download_title))
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column {
                SettingsRow(
                    title = stringResource(R.string.settings_folder),
                    value = folderLabel,
                    onClick = { folderPicker.launch(null) }
                )
                if (settings.downloadFolderUri != null) {
                    TextButton(
                        onClick = { viewModel.setDownloadFolder(null) },
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_folder),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.action_use_default),
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.settings_folder_note),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider()
                SettingsRow(
                    title = stringResource(R.string.settings_quality),
                    value = settings.defaultQuality ?: autoLabel,
                    onClick = { showQualityDialog = true }
                )
                HorizontalDivider()
                SettingsRow(
                    title = stringResource(R.string.settings_source),
                    value = settings.defaultSource ?: autoLabel,
                    onClick = { showSourceDialog = true }
                )
                HorizontalDivider()
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.settings_connections),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = stringResource(
                                R.string.settings_connections_value,
                                pendingConnections.roundToInt()
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = pendingConnections,
                        onValueChange = { pendingConnections = it },
                        onValueChangeFinished = {
                            viewModel.setMaxConnections(pendingConnections.roundToInt())
                        },
                        valueRange = SettingsSanitizer.MIN_CONNECTIONS.toFloat()..
                            SettingsSanitizer.MAX_CONNECTIONS.toFloat(),
                        steps = SettingsSanitizer.MAX_CONNECTIONS -
                            SettingsSanitizer.MIN_CONNECTIONS - 1
                    )
                    Text(
                        text = stringResource(R.string.settings_connections_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        SectionTitle(stringResource(R.string.settings_notifications_title))
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        viewModel.setNotificationsEnabled(!settings.notificationsEnabled)
                    }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_notifications),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = stringResource(R.string.settings_notifications_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.size(12.dp))
                Switch(
                    checked = settings.notificationsEnabled,
                    onCheckedChange = { viewModel.setNotificationsEnabled(it) }
                )
            }
            HorizontalDivider()
            SettingsRow(
                title = stringResource(R.string.settings_interval),
                value = stringResource(
                    R.string.settings_interval_value,
                    settings.subscriptionIntervalHours
                ),
                onClick = { showIntervalDialog = true }
            )
            Text(
                text = stringResource(R.string.settings_interval_note),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SectionTitle(stringResource(R.string.more_manage_title))
        MoreRow(
            iconRes = R.drawable.ic_more,
            title = stringResource(R.string.title_more),
            subtitle = stringResource(R.string.settings_more_desc),
            onClick = { onNavigate(KuramaDestination.More) }
        )

        Text(
            text = stringResource(R.string.settings_autosave_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    if (showQualityDialog) {
        EditValueDialog(
            title = stringResource(R.string.settings_quality_dialog_title),
            hint = stringResource(R.string.settings_quality_hint),
            initialValue = settings.defaultQuality.orEmpty(),
            onDismiss = { showQualityDialog = false },
            onConfirm = { value ->
                viewModel.setDefaultQuality(value)
                showQualityDialog = false
            }
        )
    }

    if (showIntervalDialog) {
        IntervalDialog(
            current = settings.subscriptionIntervalHours,
            onDismiss = { showIntervalDialog = false },
            onSelect = { hours ->
                viewModel.setSubscriptionIntervalHours(hours)
                showIntervalDialog = false
            }
        )
    }

    if (showSourceDialog) {
        EditValueDialog(
            title = stringResource(R.string.settings_source_dialog_title),
            hint = stringResource(R.string.settings_source_hint),
            initialValue = settings.defaultSource.orEmpty(),
            onDismiss = { showSourceDialog = false },
            onConfirm = { value ->
                viewModel.setDefaultSource(value)
                showSourceDialog = false
            }
        )
    }
}

@Composable
private fun SettingsRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun IntervalDialog(current: Int, onDismiss: () -> Unit, onSelect: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_interval_dialog_title)) },
        text = {
            Column {
                SettingsSanitizer.INTERVAL_HOURS_OPTIONS.forEach { hours ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(hours) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = current == hours, onClick = { onSelect(hours) })
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = stringResource(R.string.settings_interval_value, hours),
                            style = MaterialTheme.typography.bodyMedium
                        )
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

@Composable
private fun EditValueDialog(
    title: String,
    hint: String,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String?) -> Unit
) {
    var value by remember { mutableStateOf(initialValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(hint) }
                )
                Text(
                    text = stringResource(R.string.settings_optional_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(value.trim().takeIf { it.isNotEmpty() })
                }
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
