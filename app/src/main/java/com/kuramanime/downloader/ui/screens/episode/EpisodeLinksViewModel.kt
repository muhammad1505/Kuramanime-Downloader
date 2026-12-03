package com.kuramanime.downloader.ui.screens.episode

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.remote.EpisodeMirror
import com.kuramanime.downloader.data.repository.AnimeRepository
import com.kuramanime.downloader.data.repository.DownloadRepository
import com.kuramanime.downloader.data.repository.DownloadRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EpisodeLinksUiState(
    val isLoading: Boolean = true,
    val mirrors: List<EpisodeMirror> = emptyList(),
    val error: String? = null
)

class EpisodeLinksViewModel(
    private val repository: AnimeRepository,
    private val downloads: DownloadRepository,
    private val animeTitle: String,
    private val episodeNumber: Int,
    private val episodeUrl: String
) : ViewModel() {
    private val _uiState = MutableStateFlow(EpisodeLinksUiState())
    val uiState: StateFlow<EpisodeLinksUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        load()
    }

    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val mirrors = repository.episodeMirrors(episodeUrl)
                _uiState.update { it.copy(isLoading = false, mirrors = mirrors) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = error.message ?: "Gagal memuat tautan unduhan episode."
                    )
                }
            }
        }
    }

    fun download(mirror: EpisodeMirror) {
        val url = mirror.url ?: return
        viewModelScope.launch {
            runCatching {
                downloads.enqueue(
                    DownloadRequest(
                        animeTitle = animeTitle,
                        episode = episodeNumber.toDouble(),
                        quality = mirror.quality,
                        source = mirror.label,
                        url = url,
                        episodeUrl = episodeUrl
                    )
                )
            }
        }
    }
}
