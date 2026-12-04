package com.kuramanime.downloader.ui.screens.logs

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.log.LogRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LogsUiState(
    val isLoading: Boolean = true,
    val lines: List<String> = emptyList(),
    val tag: String? = null,
    val error: String? = null,
    val isExporting: Boolean = false,
    /** Jumlah baris pada berkas hasil ekspor terakhir. */
    val exportedLines: Int? = null,
    val exportFailed: Boolean = false
) {
    /** Kategori yang benar-benar muncul di log, dengan urutan yang stabil. */
    val tags: List<String> = run {
        val present = lines.mapNotNull(::logTagOf).distinct()
        LOG_TAGS.filter { it in present } + present.filter { it !in LOG_TAGS }.sorted()
    }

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
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val lines = repository.readLastLines(MAX_LINES)
                // Kategori yang sudah tidak ada di log tidak perlu tetap dipilih.
                val tag = _uiState.value.tag?.takeIf { selected ->
                    lines.any { logTagOf(it) == selected }
                }
                _uiState.update {
                    it.copy(isLoading = false, lines = lines, tag = tag, error = null)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    LogsUiState(
                        isLoading = false,
                        tag = it.tag,
                        error = "Gagal membaca log aplikasi."
                    )
                }
            }
        }
    }

    /** `null` menampilkan seluruh kategori. */
    fun selectTag(tag: String?) {
        _uiState.update { it.copy(tag = tag) }
    }

    /** Menyimpan baris yang sedang terlihat ke berkas pilihan pengguna. */
    fun export(uri: Uri) {
        if (_uiState.value.isExporting) {
            return
        }
        val lines = _uiState.value.visibleLines
        viewModelScope.launch {
            _uiState.update {
                it.copy(isExporting = true, exportedLines = null, exportFailed = false)
            }
            try {
                val count = repository.export(uri, lines)
                _uiState.update {
                    it.copy(isExporting = false, exportedLines = count)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(isExporting = false, exportFailed = true)
                }
            }
        }
    }

    fun clear() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                repository.clear()
                refresh()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = "Gagal membersihkan log aplikasi.")
                }
            }
        }
    }

    private companion object {
        const val MAX_LINES = 600
    }
}

/** Kategori yang dipakai [com.kuramanime.downloader.data.log.FileLogger]. */
val LOG_TAGS = listOf("HTTP", "Scraper", "Resolver", "Download", "Langganan", "Worker")

/**
 * Baris log berformat `2026-01-01 10:00:00 [INFO] [HTTP] ...`, jadi tag diambil
 * setelah penanda tingkat, bukan dari awal baris.
 */
private val LOG_TAG_PATTERN = Regex("""\[(?:INFO|WARN|ERROR|DEBUG)]\s+\[([^]]+)]""")

/** Mengambil tag dari baris `2026-01-01 10:00:00 [INFO] [HTTP] ...`. */
internal fun logTagOf(line: String): String? =
    LOG_TAG_PATTERN.find(line)?.groupValues?.get(1)
