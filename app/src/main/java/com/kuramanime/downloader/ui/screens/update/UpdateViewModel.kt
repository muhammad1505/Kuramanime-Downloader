package com.kuramanime.downloader.ui.screens.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.BuildConfig
import com.kuramanime.downloader.data.log.FileLogger
import com.kuramanime.downloader.data.preferences.AppSettings
import com.kuramanime.downloader.data.preferences.SettingsRepository
import com.kuramanime.downloader.data.update.AppRelease
import com.kuramanime.downloader.data.update.UpdateChecker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Pesan sekali tampil untuk hasil pengecekan pembaruan. */
enum class UpdateNotice {
    UP_TO_DATE,
    CHECK_FAILED
}

data class UpdateUiState(
    val isChecking: Boolean = false,
    /** Rilis yang lebih baru dari versi terpasang, bila ada. */
    val latest: AppRelease? = null,
    val showDialog: Boolean = false,
    /** Pengecekan sudah pernah dijalankan pada sesi ini. */
    val checkedOnce: Boolean = false,
    val notice: UpdateNotice? = null
)

/**
 * Memeriksa rilis terbaru di GitHub Releases.
 *
 * Aplikasi tidak mengunduh atau memasang APK sendiri: pemasangan APK dari
 * dalam aplikasi membutuhkan izin `REQUEST_INSTALL_PACKAGES` yang membuat
 * pemindai keamanan menandai aplikasi dan tidak lagi diizinkan Play. Pengguna
 * diarahkan ke halaman rilis resmi untuk mengunduh APK-nya.
 *
 * Pengecekan otomatis dilakukan paling sering sekali sehari saat aplikasi
 * dibuka. Rilis yang sama hanya ditawarkan sekali.
 */
class UpdateViewModel(
    private val checker: UpdateChecker,
    private val settingsRepository: SettingsRepository,
    private val logger: FileLogger
) : ViewModel() {
    private val _uiState = MutableStateFlow(UpdateUiState())
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val settings = settingsRepository.settings.first()
            val elapsed = System.currentTimeMillis() - settings.lastUpdateCheck
            if (settings.autoUpdateCheck && elapsed >= AUTO_CHECK_INTERVAL_MS) {
                check(manual = false, settings = settings)
            } else if (settings.lastUpdateCheck > 0L) {
                _uiState.update { it.copy(checkedOnce = true) }
            }
        }
    }

    fun checkManually() {
        viewModelScope.launch {
            check(manual = true, settings = settingsRepository.settings.first())
        }
    }

    fun setAutoUpdateCheck(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { settingsRepository.setAutoUpdateCheck(enabled) }
                .onFailure { logger.error(TAG, "Gagal menyimpan pengaturan pembaruan.", it) }
        }
    }

    /** Menutup dialog dan mengingat rilis agar tidak ditawarkan otomatis lagi. */
    fun dismissDialog() {
        val release = _uiState.value.latest
        _uiState.update { it.copy(showDialog = false) }
        if (release != null) {
            viewModelScope.launch {
                runCatching {
                    settingsRepository.setLastPromptedUpdateVersion(release.versionName)
                }
            }
        }
    }

    private suspend fun check(manual: Boolean, settings: AppSettings) {
        if (_uiState.value.isChecking) {
            return
        }
        _uiState.update { it.copy(isChecking = true, notice = null) }
        val result = checker.check()
        runCatching {
            settingsRepository.setLastUpdateCheck(System.currentTimeMillis())
        }
        result.onSuccess { release ->
            val newer = release != null &&
                UpdateChecker.isNewerVersion(release.versionName, BuildConfig.VERSION_NAME)
            val alreadyPrompted =
                release != null && settings.lastPromptedUpdateVersion == release.versionName
            _uiState.update {
                it.copy(
                    isChecking = false,
                    latest = release?.takeIf { newer },
                    checkedOnce = true,
                    showDialog = newer && (manual || !alreadyPrompted),
                    notice = if (manual && !newer) UpdateNotice.UP_TO_DATE else null
                )
            }
        }.onFailure {
            _uiState.update {
                it.copy(
                    isChecking = false,
                    checkedOnce = true,
                    notice = UpdateNotice.CHECK_FAILED
                )
            }
        }
    }

    private companion object {
        const val TAG = "Update"
        const val AUTO_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
    }
}
