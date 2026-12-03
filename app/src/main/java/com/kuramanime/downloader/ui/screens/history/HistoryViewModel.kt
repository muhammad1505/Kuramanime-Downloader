package com.kuramanime.downloader.ui.screens.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.local.entity.HistoryEntity
import com.kuramanime.downloader.data.repository.HistoryRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HistoryUiState(
    val isLoading: Boolean = true,
    val history: List<HistoryEntity> = emptyList(),
    val error: String? = null
)

class HistoryViewModel(private val repository: HistoryRepository) : ViewModel() {
    val uiState: StateFlow<HistoryUiState> = repository.history
        .map { history -> HistoryUiState(isLoading = false, history = history) }
        .catch {
            emit(HistoryUiState(isLoading = false, error = "Gagal memuat riwayat unduhan."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HistoryUiState()
        )

    fun delete(id: Long) {
        viewModelScope.launch { repository.delete(id) }
    }

    fun clear() {
        viewModelScope.launch { repository.clear() }
    }
}
