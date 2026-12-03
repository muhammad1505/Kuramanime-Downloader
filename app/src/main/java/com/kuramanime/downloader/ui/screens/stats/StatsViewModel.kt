package com.kuramanime.downloader.ui.screens.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.repository.DashboardRepository
import com.kuramanime.downloader.data.repository.DashboardStats
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class StatsUiState(
    val isLoading: Boolean = true,
    val stats: DashboardStats = DashboardStats(),
    val error: String? = null
)

class StatsViewModel(repository: DashboardRepository) : ViewModel() {
    val uiState: StateFlow<StatsUiState> = repository.observeStats()
        .map { stats -> StatsUiState(isLoading = false, stats = stats) }
        .catch {
            emit(StatsUiState(isLoading = false, error = "Gagal memuat statistik."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = StatsUiState()
        )
}
