package com.kuramanime.downloader.ui.screens.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.local.entity.DownloadEntity
import com.kuramanime.downloader.data.repository.DownloadRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class DownloadsUiState(
    val isLoading: Boolean = true,
    val downloads: List<DownloadEntity> = emptyList(),
    val error: String? = null
)

class DownloadsViewModel(private val repository: DownloadRepository) : ViewModel() {
    val uiState: StateFlow<DownloadsUiState> = repository.downloads
        .map { downloads -> DownloadsUiState(isLoading = false, downloads = downloads) }
        .catch {
            emit(DownloadsUiState(isLoading = false, error = "Gagal memuat antrean unduhan."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DownloadsUiState()
        )

    fun pause(id: Long) = repository.pause(id)

    fun resume(id: Long) = repository.resume(id)

    fun retry(id: Long) = repository.retry(id)

    fun cancel(id: Long) = repository.cancel(id)

    fun remove(id: Long) = repository.remove(id)
}
