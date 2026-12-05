package com.kuramanime.downloader.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kuramanime.downloader.BuildConfig
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.update.AppRelease
import com.kuramanime.downloader.ui.screens.update.UpdateNotice
import com.kuramanime.downloader.ui.screens.update.UpdateUiState

/** Ringkasan keadaan pembaruan untuk baris menu. */
@Composable
fun updateStatusText(state: UpdateUiState): String = when {
    state.isChecking -> stringResource(R.string.update_checking)
    state.notice == UpdateNotice.UP_TO_DATE -> stringResource(R.string.update_up_to_date)
    state.notice == UpdateNotice.CHECK_FAILED -> stringResource(R.string.update_check_failed)
    state.latest != null -> stringResource(
        R.string.update_available_status,
        state.latest.versionName
    )
    state.checkedOnce -> stringResource(R.string.update_up_to_date)
    else -> stringResource(R.string.update_idle_status, BuildConfig.VERSION_NAME)
}

/**
 * Dialog pembaruan. Changelog berasal dari isi rilis GitHub dan ditampilkan
 * apa adanya; tombol utama membuka halaman rilis di peramban supaya APK
 * diunduh dan dipasang oleh sistem, bukan oleh aplikasi.
 */
@Composable
fun UpdateAvailableDialog(
    release: AppRelease,
    state: UpdateUiState,
    onOpenRelease: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.update_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(
                        R.string.update_version_available,
                        release.versionName,
                        BuildConfig.VERSION_NAME
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = stringResource(R.string.update_notes_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = release.changelog.ifBlank {
                        stringResource(R.string.update_no_notes)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val notice = updateNoticeText(state.notice)
                if (notice != null) {
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onOpenRelease) {
                Text(stringResource(R.string.update_open_release))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.update_later))
            }
        }
    )
}

@Composable
private fun updateNoticeText(notice: UpdateNotice?): String? = when (notice) {
    UpdateNotice.CHECK_FAILED -> stringResource(R.string.update_check_failed)
    UpdateNotice.UP_TO_DATE -> stringResource(R.string.update_up_to_date)
    null -> null
}
