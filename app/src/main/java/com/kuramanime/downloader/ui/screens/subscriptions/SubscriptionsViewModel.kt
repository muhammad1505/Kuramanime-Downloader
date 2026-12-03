package com.kuramanime.downloader.ui.screens.subscriptions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.local.entity.SubscriptionEntity
import com.kuramanime.downloader.data.local.model.SubscriptionMode
import com.kuramanime.downloader.data.preferences.SettingsRepository
import com.kuramanime.downloader.data.repository.SubscriptionCheckResult
import com.kuramanime.downloader.data.repository.SubscriptionChecker
import com.kuramanime.downloader.data.repository.SubscriptionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SubscriptionsUiState(
    val isLoading: Boolean = true,
    val subscriptions: List<SubscriptionEntity> = emptyList(),
    val error: String? = null,
    val isChecking: Boolean = false,
    /** Waktu pengecekan terakhir, 0 bila belum pernah. */
    val lastCheck: Long = 0L,
    val checkResult: SubscriptionCheckResult? = null,
    val checkFailed: Boolean = false
)

class SubscriptionsViewModel(
    private val repository: SubscriptionRepository,
    private val checker: SubscriptionChecker,
    settingsRepository: SettingsRepository
) : ViewModel() {
    private val checking = MutableStateFlow(false)
    private val checkResult = MutableStateFlow<SubscriptionCheckResult?>(null)
    private val checkFailed = MutableStateFlow(false)

    val uiState: StateFlow<SubscriptionsUiState> = combine(
        repository.subscriptions,
        settingsRepository.settings,
        checking,
        checkResult,
        checkFailed
    ) { subscriptions, settings, isChecking, result, failed ->
        SubscriptionsUiState(
            isLoading = false,
            subscriptions = subscriptions,
            isChecking = isChecking,
            lastCheck = settings.lastSubscriptionCheck,
            checkResult = result,
            checkFailed = failed
        )
    }
        .catch {
            emit(SubscriptionsUiState(isLoading = false, error = "Gagal memuat daftar langganan."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SubscriptionsUiState()
        )

    init {
        // Pemeriksaan ringan saat layar dibuka; SubscriptionChecker yang
        // menentukan apakah intervalnya sudah lewat.
        check(force = false)
    }

    fun checkNow() = check(force = true)

    fun setEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setEnabled(id, enabled) }
        }
    }

    fun setMode(id: Long, mode: SubscriptionMode) {
        viewModelScope.launch {
            runCatching { repository.setMode(id, mode) }
        }
    }

    fun setMaxNewEpisodes(id: Long, maxNewEpisodes: Int) {
        viewModelScope.launch {
            runCatching { repository.setMaxNewEpisodes(id, maxNewEpisodes) }
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch {
            runCatching { repository.delete(id) }
        }
    }

    private fun check(force: Boolean) {
        if (checking.value) {
            return
        }
        viewModelScope.launch {
            checking.value = true
            checkFailed.value = false
            try {
                val result = checker.check(force)
                if (result != null) {
                    checkResult.value = result
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                checkFailed.value = force
            } finally {
                checking.value = false
            }
        }
    }
}
