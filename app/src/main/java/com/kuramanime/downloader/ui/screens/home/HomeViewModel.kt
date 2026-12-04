package com.kuramanime.downloader.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.local.entity.WatchProgressEntity
import com.kuramanime.downloader.data.remote.AnimeCard
import com.kuramanime.downloader.data.repository.AnimeRepository
import com.kuramanime.downloader.data.repository.DashboardRepository
import com.kuramanime.downloader.data.repository.DashboardStats
import com.kuramanime.downloader.data.repository.WatchProgressRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val isLoading: Boolean = true,
    val stats: DashboardStats = DashboardStats(),
    val latest: List<AnimeCard> = emptyList(),
    val latestLoading: Boolean = false,
    val latestError: String? = null,
    val continueWatching: WatchProgressEntity? = null,
    val error: String? = null
)

class HomeViewModel(
    dashboardRepository: DashboardRepository,
    private val animeRepository: AnimeRepository,
    watchProgressRepository: WatchProgressRepository
) : ViewModel() {
    private val latest = MutableStateFlow<List<AnimeCard>>(emptyList())
    private val latestLoading = MutableStateFlow(true)
    private val latestError = MutableStateFlow<String?>(null)
    private var loadJob: Job? = null

    val uiState: StateFlow<HomeUiState> = combine(
        dashboardRepository.observeStats(),
        latest,
        latestLoading,
        latestError,
        watchProgressRepository.observeRecent().map { entries -> entries.firstOrNull() }
    ) { stats, cards, loading, error, progress ->
        HomeUiState(
            isLoading = false,
            stats = stats,
            latest = cards,
            latestLoading = loading,
            latestError = error,
            continueWatching = progress
        )
    }
        .catch {
            emit(HomeUiState(isLoading = false, error = "Gagal membaca ringkasan data lokal."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HomeUiState()
        )

    init {
        loadLatest()
    }

    fun loadLatest() {
        if (loadJob?.isActive == true) {
            return
        }
        loadJob = viewModelScope.launch {
            latestLoading.value = true
            latestError.value = null
            try {
                latest.value = animeRepository.latestAnime()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                latestError.value = error.message ?: "Gagal memuat anime terbaru."
            } finally {
                latestLoading.value = false
            }
        }
    }
}
