package com.kuramanime.downloader.ui.screens.ongoing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.remote.AnimeSearchResult
import com.kuramanime.downloader.data.repository.AnimeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OngoingUiState(
    val results: List<AnimeSearchResult> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasNextPage: Boolean = false,
    val error: String? = null
)

/**
 * Daftar "Sedang Tayang" dari halaman quick situs sumber. Berbeda dari
 * pencarian, daftar ini selalu diurutkan berdasarkan update terakhir dan
 * memakai halaman yang sama untuk tombol "Lihat Semua" di Beranda.
 */
class OngoingViewModel(
    private val repository: AnimeRepository,
    private val fallbackError: String
) : ViewModel() {
    private val _uiState = MutableStateFlow(OngoingUiState(isLoading = true))
    val uiState: StateFlow<OngoingUiState> = _uiState.asStateFlow()

    private var page = 0
    private var loadJob: Job? = null

    init {
        load()
    }

    fun load() {
        if (loadJob?.isActive == true) {
            return
        }
        loadJob = viewModelScope.launch {
            page = 1
            _uiState.update {
                it.copy(
                    isLoading = true,
                    isLoadingMore = false,
                    results = emptyList(),
                    hasNextPage = false,
                    error = null
                )
            }
            try {
                val result = repository.ongoingAnime(page = 1)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        results = result.results,
                        hasNextPage = result.hasNextPage && result.results.isNotEmpty()
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = errorMessage(error))
                }
            }
        }
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || !state.hasNextPage) {
            return
        }
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true, error = null) }
            val nextPage = page + 1
            try {
                val result = repository.ongoingAnime(page = nextPage)
                page = nextPage
                _uiState.update { current ->
                    val knownUrls = current.results.mapTo(HashSet()) { it.url }
                    current.copy(
                        isLoadingMore = false,
                        results = current.results + result.results.filterNot {
                            it.url in knownUrls
                        },
                        hasNextPage = result.hasNextPage && result.results.isNotEmpty()
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(isLoadingMore = false, error = errorMessage(error))
                }
            }
        }
    }

    private fun errorMessage(error: Exception): String =
        error.message?.takeIf { it.isNotBlank() } ?: fallbackError
}
