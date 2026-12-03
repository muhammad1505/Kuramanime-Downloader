package com.kuramanime.downloader.ui.screens.more

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.backup.BackupManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class MoreUiState(
    val isWorking: Boolean = false,
    /** Jumlah langganan pada backup yang baru dibuat. */
    val exportedSubscriptions: Int? = null,
    /** Jumlah langganan yang berhasil dipulihkan. */
    val restoredSubscriptions: Int? = null,
    val failed: Boolean = false
)

class MoreViewModel(private val backupManager: BackupManager) : ViewModel() {
    private val _uiState = MutableStateFlow(MoreUiState())
    val uiState: StateFlow<MoreUiState> = _uiState.asStateFlow()

    fun export(uri: Uri) = run(uri, exporting = true)

    fun restore(uri: Uri) = run(uri, exporting = false)

    private fun run(uri: Uri, exporting: Boolean) {
        if (_uiState.value.isWorking) {
            return
        }
        viewModelScope.launch {
            _uiState.value = MoreUiState(isWorking = true)
            try {
                _uiState.value = if (exporting) {
                    val summary = backupManager.export(uri)
                    MoreUiState(exportedSubscriptions = summary.subscriptions)
                } else {
                    val summary = backupManager.import(uri)
                    MoreUiState(restoredSubscriptions = summary.subscriptions)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.value = MoreUiState(failed = true)
            }
        }
    }
}
