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
    val tag: String? = null,
    val error: String? = null
) {
    /** Baris yang lolos filter kategori; `null` berarti semua kategori. */
    val visibleLines: List<String> = if (tag == null) {
        lines
    } else {
        lines.filter { logTagOf(it) == tag }
    }
}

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
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        lines = lines,
                        error = null
                    )
                }
                .onFailure {
                    _uiState.value = LogsUiState(
                        isLoading = false,
                        tag = _uiState.value.tag,
                        error = "Gagal membaca log aplikasi."
                    )
                }
        }
    }

    /** `null` menampilkan seluruh kategori. */
    fun selectTag(tag: String?) {
        _uiState.value = _uiState.value.copy(tag = tag)
    }

    fun clear() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            runCatching { repository.clear() }
                .onSuccess { refresh() }
                .onFailure {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = "Gagal membersihkan log aplikasi."
                    )
                }
        }
    }

    private companion object {
        const val MAX_LINES = 600
    }
}

/** Kategori yang dipakai [com.kuramanime.downloader.data.log.FileLogger]. */
val LOG_TAGS = listOf("HTTP", "Scraper", "Resolver", "Download", "Langganan", "Worker")

private val LOG_TAG_PATTERN = Regex("""^\[[A-Z]+\]\s+\[([^\]]+)\]""")

/** Mengambil tag dari baris `2026-01-01 10:00:00 [INFO] [HTTP] ...`. */
internal fun logTagOf(line: String): String? =
    LOG_TAG_PATTERN.find(line)?.groupValues?.get(1)
