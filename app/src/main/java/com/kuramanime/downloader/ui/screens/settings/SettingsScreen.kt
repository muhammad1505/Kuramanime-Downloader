package com.kuramanime.downloader.ui.screens.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kuramanime.downloader.AppContainer
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.preferences.SettingsSanitizer
import com.kuramanime.downloader.data.preferences.ThemeMode
import com.kuramanime.downloader.ui.components.ErrorCard
import com.kuramanime.downloader.ui.components.LoadingScreen
import com.kuramanime.downloader.ui.components.labelRes
import com.kuramanime.downloader.ui.components.updateStatusText
import com.kuramanime.downloader.ui.navigation.KuramaDestination
import com.kuramanime.downloader.ui.screens.update.UpdateUiState
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    container: AppContainer,
    onNavigate: (KuramaDestination) -> Unit,
    updateState: UpdateUiState,
    onCheckUpdate: () -> Unit,
    onAutoUpdateChange: (Boolean) -> Unit
) {
    val viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.settings(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val writeError by viewModel.writeError.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var folderError by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSourceDialog by remember { mutableStateOf(false) }
    var showIntervalDialog by remember { mutableStateOf(false) }
    var showConnectionsDialog by remember { mutableStateOf(false) }
    var showRetentionDialog by remember { mutableStateOf(false) }
    var showGraceDialog by remember { mutableStateOf(false) }
    var pendingConnections by remember { mutableFloatStateOf(3f) }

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
    val defaultFolderPath = stringResource(R.string.settings_folder_default)
    val folderNote = if (settings.downloadFolderUri == null) {
        stringResource(R.string.settings_folder_note_default, defaultFolderPath)
    } else {
        stringResource(R.string.settings_folder_note_custom)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        error?.let { message -> ErrorCard(message = message) }
        writeError?.let { message -> ErrorCard(message = message) }
        if (folderError) {
            ErrorCard(message = stringResource(R.string.settings_folder_error))
        }

        SettingsSection(title = stringResource(R.string.settings_download_title)) {
            SettingsRow(
                iconRes = R.drawable.ic_folder,
                title = stringResource(R.string.settings_folder),
                value = folderLabel,
                subtitle = folderNote,
                onClick = { folderPicker.launch(null) }
            )
            if (settings.downloadFolderUri != null) {
                SettingsActionRow(
                    iconRes = R.drawable.ic_refresh,
                    title = stringResource(R.string.action_use_default),
                    onClick = { viewModel.setDownloadFolder(null) }
                )
            }
            SettingsDivider()
            SettingsRow(
                iconRes = R.drawable.ic_hd,
                title = stringResource(R.string.settings_quality),
                value = settings.defaultQuality ?: autoLabel,
                subtitle = stringResource(R.string.settings_quality_note),
                onClick = { showQualityDialog = true }
            )
            SettingsDivider()
            SettingsRow(
                iconRes = R.drawable.ic_source,
                title = stringResource(R.string.settings_source),
                value = settings.defaultSource ?: autoLabel,
                subtitle = stringResource(R.string.settings_source_note),
                onClick = { showSourceDialog = true }
            )
            SettingsDivider()
            SettingsRow(
                iconRes = R.drawable.ic_connections,
                title = stringResource(R.string.settings_connections),
                value = stringResource(
                    R.string.settings_connections_value,
                    settings.maxConnections
                ),
                onClick = {
                    pendingConnections = settings.maxConnections.toFloat()
                    showConnectionsDialog = true
                }
            )
        }

        SettingsSection(title = stringResource(R.string.settings_appearance_title)) {
            SettingsRow(
                iconRes = R.drawable.ic_palette,
                title = stringResource(R.string.settings_theme),
                value = stringResource(settings.themeMode.labelRes()),
                onClick = { showThemeDialog = true }
            )
        }

        SettingsSection(title = stringResource(R.string.settings_storage_title)) {
            SettingsRow(
                iconRes = R.drawable.ic_history,
                title = stringResource(R.string.settings_history_retention),
                value = retentionLabel(settings.historyRetentionHours),
                subtitle = stringResource(R.string.settings_history_retention_note),
                onClick = { showRetentionDialog = true }
            )
            SettingsDivider()
            SettingsSwitchRow(
                iconRes = R.drawable.ic_delete,
                title = stringResource(R.string.settings_smart_storage),
                subtitle = stringResource(R.string.settings_smart_storage_note),
                checked = settings.smartStorageEnabled,
                onCheckedChange = viewModel::setSmartStorageEnabled
            )
            if (settings.smartStorageEnabled) {
                SettingsDivider()
                SettingsRow(
                    iconRes = R.drawable.ic_schedule,
                    title = stringResource(R.string.settings_smart_grace),
                    value = retentionLabel(settings.smartStorageGraceHours),
                    subtitle = stringResource(R.string.settings_smart_grace_note),
                    onClick = { showGraceDialog = true }
                )
            }
        }

        SettingsSection(title = stringResource(R.string.settings_update_title)) {
            SettingsRow(
                iconRes = R.drawable.ic_refresh,
                title = stringResource(R.string.settings_update_check),
                subtitle = updateStatusText(updateState),
                onClick = onCheckUpdate
            )
            SettingsDivider()
            SettingsSwitchRow(
                iconRes = R.drawable.ic_refresh,
                title = stringResource(R.string.settings_auto_update),
                subtitle = stringResource(R.string.settings_auto_update_note),
                checked = settings.autoUpdateCheck,
                onCheckedChange = onAutoUpdateChange
            )
        }

        SettingsSection(title = stringResource(R.string.settings_notifications_title)) {
            SettingsSwitchRow(
                iconRes = R.drawable.ic_bell,
                title = stringResource(R.string.settings_notifications),
                subtitle = stringResource(R.string.settings_notifications_note),
                checked = settings.notificationsEnabled,
                onCheckedChange = viewModel::setNotificationsEnabled
            )
            SettingsDivider()
            SettingsRow(
                iconRes = R.drawable.ic_schedule,
                title = stringResource(R.string.settings_interval),
                value = stringResource(
                    R.string.settings_interval_value,
                    settings.subscriptionIntervalHours
                ),
                onClick = { showIntervalDialog = true }
            )
        }

        SettingsSection(title = stringResource(R.string.settings_player_title)) {
            SettingsRow(
                iconRes = R.drawable.ic_play,
                title = stringResource(R.string.settings_tracks_title),
                subtitle = stringResource(R.string.settings_player_note),
                showChevron = false
            )
        }

        SettingsSection(title = stringResource(R.string.settings_more)) {
            SettingsRow(
                iconRes = R.drawable.ic_more,
                title = stringResource(R.string.title_more),
                subtitle = stringResource(R.string.settings_more_desc),
                onClick = { onNavigate(KuramaDestination.More) }
            )
        }

        Text(
            text = stringResource(R.string.settings_autosave_note),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    if (showThemeDialog) {
        ThemeDialog(
            current = settings.themeMode,
            onDismiss = { showThemeDialog = false },
            onSelect = { mode ->
                viewModel.setThemeMode(mode)
                showThemeDialog = false
            }
        )
    }

    if (showQualityDialog) {
        QualityDialog(
            current = settings.defaultQuality,
            fileTypes = stringArrayResource(R.array.settings_quality_file_types).toList(),
            resolutions = stringArrayResource(R.array.settings_quality_resolutions).toList(),
            onDismiss = { showQualityDialog = false },
            onSelect = { value ->
                viewModel.setDefaultQuality(value)
                showQualityDialog = false
            }
        )
    }

    if (showSourceDialog) {
        SourceDialog(
            current = settings.defaultSource,
            hosts = stringArrayResource(R.array.settings_source_hosts).toList(),
            onDismiss = { showSourceDialog = false },
            onSelect = { value ->
                viewModel.setDefaultSource(value)
                showSourceDialog = false
            }
        )
    }

    if (showRetentionDialog) {
        RetentionDialog(
            title = stringResource(R.string.settings_history_retention_dialog_title),
            note = stringResource(R.string.settings_history_retention_dialog_note),
            current = settings.historyRetentionHours,
            options = SettingsSanitizer.HISTORY_RETENTION_OPTIONS,
            onDismiss = { showRetentionDialog = false },
            onSelect = { hours ->
                viewModel.setHistoryRetentionHours(hours)
                showRetentionDialog = false
            }
        )
    }

    if (showGraceDialog) {
        RetentionDialog(
            title = stringResource(R.string.settings_smart_grace_dialog_title),
            note = stringResource(R.string.settings_smart_grace_dialog_note),
            current = settings.smartStorageGraceHours,
            options = SettingsSanitizer.SMART_GRACE_OPTIONS,
            onDismiss = { showGraceDialog = false },
            onSelect = { hours ->
                viewModel.setSmartStorageGraceHours(hours)
                showGraceDialog = false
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

    if (showConnectionsDialog) {
        ConnectionsDialog(
            value = pendingConnections,
            onValueChange = { pendingConnections = it },
            onDismiss = { showConnectionsDialog = false },
            onConfirm = {
                viewModel.setMaxConnections(pendingConnections.roundToInt())
                showConnectionsDialog = false
            }
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            modifier = Modifier.padding(start = 4.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(content = content)
        }
    }
}

@Composable
private fun SettingsRow(
    @DrawableRes iconRes: Int,
    title: String,
    value: String? = null,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    showChevron: Boolean = onClick != null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIcon(iconRes)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            if (value != null) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (showChevron) {
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsActionRow(
    @DrawableRes iconRes: Int,
    title: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(50.dp))
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
        )
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIcon(iconRes)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsIcon(@DrawableRes iconRes: Int) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .background(
                MaterialTheme.colorScheme.primary.copy(alpha = 0.13f),
                RoundedCornerShape(12.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 64.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    )
}

@Composable
private fun ThemeDialog(
    current: ThemeMode,
    onDismiss: () -> Unit,
    onSelect: (ThemeMode) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_theme_dialog_title)) },
        text = {
            Column {
                ThemeMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(mode) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = current == mode, onClick = { onSelect(mode) })
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(mode.labelRes()),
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
private fun ConnectionsDialog(
    value: Float,
    onValueChange: (Float) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_connections_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(
                        R.string.settings_connections_value,
                        value.roundToInt()
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    (SettingsSanitizer.MIN_CONNECTIONS..SettingsSanitizer.MAX_CONNECTIONS)
                        .forEach { option ->
                            FilterChip(
                                selected = value.roundToInt() == option,
                                onClick = { onValueChange(option.toFloat()) },
                                label = { Text(option.toString()) }
                            )
                        }
                }
                Text(
                    text = stringResource(R.string.settings_connections_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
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
                        Spacer(Modifier.width(8.dp))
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
private fun QualityDialog(
    current: String?,
    fileTypes: List<String>,
    resolutions: List<String>,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit
) {
    var selectedType by remember(current) { mutableStateOf(qualityTypeOf(current)) }
    var selectedResolution by remember(current) {
        mutableStateOf(qualityResolutionOf(current))
    }
    val automatic = selectedType == null && selectedResolution == null
    val canSave = automatic || (selectedType != null && selectedResolution != null)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_quality_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_quality_dialog_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilterChip(
                    selected = automatic,
                    onClick = {
                        selectedType = null
                        selectedResolution = null
                    },
                    label = { Text(stringResource(R.string.settings_value_auto)) }
                )
                Text(
                    text = stringResource(R.string.settings_quality_type_label),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    fileTypes.forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = type },
                            label = { Text(type) }
                        )
                    }
                }
                if (selectedType != null) {
                    Text(
                        text = stringResource(R.string.settings_quality_resolution_label),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        resolutions.forEach { resolution ->
                            FilterChip(
                                selected = selectedResolution == resolution,
                                onClick = { selectedResolution = resolution },
                                label = { Text(resolution) }
                            )
                        }
                    }
                }
                if (current != null && !canSave) {
                    Text(
                        text = current,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    val value = if (selectedType != null && selectedResolution != null) {
                        "$selectedType $selectedResolution"
                    } else {
                        null
                    }
                    onSelect(value)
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

@Composable
private fun SourceDialog(
    current: String?,
    hosts: List<String>,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit
) {
    var selected by remember(current) { mutableStateOf(current) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_source_dialog_title)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_source_dialog_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SourceOption(
                    label = stringResource(R.string.settings_value_auto),
                    selected = selected == null,
                    onClick = { selected = null }
                )
                hosts.forEach { host ->
                    SourceOption(
                        label = host,
                        selected = selected == host,
                        onClick = { selected = host }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSelect(selected) }) {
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

@Composable
private fun SourceOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(8.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun retentionLabel(hours: Int): String = when {
    hours <= 0 -> stringResource(R.string.settings_retention_off)
    hours % 24 == 0 -> stringResource(R.string.settings_retention_days, hours / 24)
    else -> stringResource(R.string.settings_retention_hours, hours)
}

@Composable
private fun RetentionDialog(
    title: String,
    note: String,
    current: Int,
    options: List<Int>,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                options.forEach { hours ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(hours) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = current == hours, onClick = { onSelect(hours) })
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = retentionLabel(hours),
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

private fun qualityTypeOf(value: String?): String? {
    if (value == null) return null
    return Regex("""(?i)\b(MKV|MP4|WEBM)\b""")
        .find(value)
        ?.groupValues
        ?.getOrNull(1)
        ?.uppercase()
}

private fun qualityResolutionOf(value: String?): String? {
    if (value == null) return null
    return Regex("""(?i)\b(\d{3,4}p)\b""")
        .find(value)
        ?.groupValues
        ?.getOrNull(1)
        ?.lowercase()
}
