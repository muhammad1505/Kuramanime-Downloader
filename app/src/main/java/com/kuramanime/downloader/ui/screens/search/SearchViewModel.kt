package com.kuramanime.downloader.ui.screens.search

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

data class SearchUiState(
    val query: String = "",
    val results: List<AnimeSearchResult> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasSearched: Boolean = false,
    val hasNextPage: Boolean = false,
    val error: String? = null
)

class SearchViewModel(private val repository: AnimeRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var page = 0
    private var lastQuery = ""

    fun onQueryChange(value: String) {
        _uiState.update { it.copy(query = value) }
    }

    fun clearQuery() {
        searchJob?.cancel()
        page = 0
        lastQuery = ""
        _uiState.value = SearchUiState()
    }

    fun search() {
        val query = _uiState.value.query.trim()
        if (query.isEmpty()) {
            return
        }

        lastQuery = query
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            page = 1
            _uiState.update {
                it.copy(
                    isLoading = true,
                    isLoadingMore = false,
                    hasSearched = true,
                    results = emptyList(),
                    hasNextPage = false,
                    error = null
                )
            }

            try {
                val result = repository.search(query, page = 1)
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
                _uiState.update { it.copy(isLoading = false, error = errorMessage(error)) }
            }
        }
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || !state.hasNextPage || lastQuery.isEmpty()) {
            return
        }

        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true, error = null) }
            val nextPage = page + 1

            try {
                val result = repository.search(lastQuery, nextPage)
                page = nextPage
                _uiState.update { current ->
                    val knownUrls = current.results.mapTo(HashSet()) { it.url }
                    current.copy(
                        isLoadingMore = false,
                        results = current.results + result.results.filterNot { it.url in knownUrls },
                        hasNextPage = result.hasNextPage && result.results.isNotEmpty()
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update { it.copy(isLoadingMore = false, error = errorMessage(error)) }
            }
        }
    }

    private fun errorMessage(error: Exception): String =
        error.message ?: "Gagal memuat data dari situs. Periksa koneksi internet lalu coba lagi."
}
