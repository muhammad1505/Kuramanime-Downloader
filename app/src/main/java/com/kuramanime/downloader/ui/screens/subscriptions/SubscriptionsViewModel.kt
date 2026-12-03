package com.kuramanime.downloader.ui.screens.subscriptions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.local.entity.SubscriptionEntity
import com.kuramanime.downloader.data.repository.SubscriptionRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SubscriptionsUiState(
    val isLoading: Boolean = true,
    val subscriptions: List<SubscriptionEntity> = emptyList(),
    val error: String? = null
)

class SubscriptionsViewModel(private val repository: SubscriptionRepository) : ViewModel() {
    val uiState: StateFlow<SubscriptionsUiState> = repository.subscriptions
        .map { subscriptions ->
            SubscriptionsUiState(isLoading = false, subscriptions = subscriptions)
        }
        .catch {
            emit(SubscriptionsUiState(isLoading = false, error = "Gagal memuat daftar langganan."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SubscriptionsUiState()
        )

    fun setEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setEnabled(id, enabled) }
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch {
            runCatching { repository.delete(id) }
        }
    }
}
