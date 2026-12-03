package com.kuramanime.downloader.ui.screens.logs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.log.LogRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class LogsUiState(
    val isLoading: Boolean = true,
    val lines: List<String> = emptyList(),
    val error: String? = null
)

class LogsViewModel(private val repository: LogRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(LogsUiState())
    val uiState: StateFlow<LogsUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            runCatching { repository.readLastLines(MAX_LINES) }
                .onSuccess { lines ->
                    _uiState.value = LogsUiState(isLoading = false, lines = lines)
                }
                .onFailure {
                    _uiState.value = LogsUiState(
                        isLoading = false,
                        error = "Gagal membaca log aplikasi."
                    )
                }
        }
    }

    fun clear() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            runCatching { repository.clear() }
                .onSuccess { refresh() }
                .onFailure {
                    _uiState.value = LogsUiState(
                        isLoading = false,
                        error = "Gagal membersihkan log aplikasi."
                    )
                }
        }
    }

    private companion object {
        const val MAX_LINES = 300
    }
}
