package com.kuramanime.downloader.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.preferences.AppSettings
import com.kuramanime.downloader.data.preferences.SettingsRepository
import com.kuramanime.downloader.data.preferences.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val isLoading: Boolean = true,
    val settings: AppSettings = AppSettings(),
    val error: String? = null
)

class SettingsViewModel(private val repository: SettingsRepository) : ViewModel() {
    val uiState: StateFlow<SettingsUiState> = repository.settings
        .map { settings -> SettingsUiState(isLoading = false, settings = settings) }
        .catch {
            emit(SettingsUiState(isLoading = false, error = "Gagal membaca pengaturan."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SettingsUiState()
        )

    private val _writeError = MutableStateFlow<String?>(null)
    val writeError: StateFlow<String?> = _writeError.asStateFlow()

    fun setThemeMode(mode: ThemeMode) = update { repository.setThemeMode(mode) }

    fun setDownloadFolder(uri: String?) = update { repository.setDownloadFolder(uri) }

    fun setDefaultQuality(value: String?) = update { repository.setDefaultQuality(value) }

    fun setDefaultSource(value: String?) = update { repository.setDefaultSource(value) }

    fun setMaxConnections(value: Int) = update { repository.setMaxConnections(value) }

    fun setNotificationsEnabled(enabled: Boolean) =
        update { repository.setNotificationsEnabled(enabled) }

    fun setSubscriptionIntervalHours(hours: Int) =
        update { repository.setSubscriptionIntervalHours(hours) }

    fun setHistoryRetentionHours(hours: Int) =
        update { repository.setHistoryRetentionHours(hours) }

    fun setSmartStorageEnabled(enabled: Boolean) =
        update { repository.setSmartStorageEnabled(enabled) }

    fun setSmartStorageGraceHours(hours: Int) =
        update { repository.setSmartStorageGraceHours(hours) }

    fun clearWriteError() {
        _writeError.value = null
    }

    private fun update(action: suspend () -> Unit) {
        viewModelScope.launch {
            _writeError.value = null
            runCatching { action() }
                .onFailure { _writeError.value = "Gagal menyimpan pengaturan." }
        }
    }
}
