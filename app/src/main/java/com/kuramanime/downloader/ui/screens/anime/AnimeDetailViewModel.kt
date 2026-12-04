package com.kuramanime.downloader.ui.screens.anime

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.local.entity.SubscriptionEntity
import com.kuramanime.downloader.data.remote.AnimeDetail
import com.kuramanime.downloader.data.repository.AnimeRepository
import com.kuramanime.downloader.data.repository.SubscriptionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AnimeDetailUiState(
    val isLoading: Boolean = true,
    val detail: AnimeDetail? = null,
    val error: String? = null
)

class AnimeDetailViewModel(
    private val repository: AnimeRepository,
    private val subscriptions: SubscriptionRepository,
    private val animeUrl: String
) : ViewModel() {
    private val _uiState = MutableStateFlow(AnimeDetailUiState())
    val uiState: StateFlow<AnimeDetailUiState> = _uiState.asStateFlow()

    val subscription: StateFlow<SubscriptionEntity?> = subscriptions.observe(animeUrl)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null
        )

    private var loadJob: Job? = null

    init {
        load()
    }

    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val detail = repository.animeDetail(animeUrl)
                _uiState.update { it.copy(isLoading = false, detail = detail) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = error.message ?: "Gagal memuat detail anime."
                    )
                }
            }
        }
    }

    fun toggleSubscription() {
        val detail = _uiState.value.detail ?: return
        val lastEpisode = detail.episodes.maxOfOrNull { it.number }?.toDouble() ?: 0.0
        viewModelScope.launch {
            runCatching {
                subscriptions.toggle(
                    animeTitle = detail.title,
                    animeUrl = animeUrl,
                    lastEpisode = lastEpisode,
                    posterUrl = detail.posterUrl
                )
            }
        }
    }
}
