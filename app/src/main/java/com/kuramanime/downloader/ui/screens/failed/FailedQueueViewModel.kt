package com.kuramanime.downloader.ui.screens.failed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.local.entity.DownloadEntity
import com.kuramanime.downloader.data.repository.DownloadRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FailedQueueUiState(
    val isLoading: Boolean = true,
    val downloads: List<DownloadEntity> = emptyList(),
    val error: String? = null
)

class FailedQueueViewModel(private val repository: DownloadRepository) : ViewModel() {
    val uiState: StateFlow<FailedQueueUiState> = repository.failedDownloads
        .map { downloads -> FailedQueueUiState(isLoading = false, downloads = downloads) }
        .catch {
            emit(FailedQueueUiState(isLoading = false, error = "Gagal memuat antrean gagal."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = FailedQueueUiState()
        )

    fun delete(id: Long) {
        viewModelScope.launch { repository.delete(id) }
    }

    fun clear() {
        viewModelScope.launch { repository.clearFailed() }
    }
}
