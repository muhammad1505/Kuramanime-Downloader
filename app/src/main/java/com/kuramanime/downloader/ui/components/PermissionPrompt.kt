package com.kuramanime.downloader.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.kuramanime.downloader.R

/**
 * Penjelasan singkat sebelum dialog izin sistem dibuka.
 *
 * Tidak ada izin yang diminta otomatis saat aplikasi atau layar dibuka: dialog
 * sistem baru muncul setelah pengguna menekan tombol di sini.
 */
@Composable
fun PermissionPrompt(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmLabel: String = stringResource(R.string.permission_allow),
    dismissLabel: String = stringResource(R.string.permission_later)
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(dismissLabel)
            }
        }
    )
}
