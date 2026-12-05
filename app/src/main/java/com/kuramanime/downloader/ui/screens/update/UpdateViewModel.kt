package com.kuramanime.downloader.ui.screens.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.BuildConfig
import com.kuramanime.downloader.data.log.FileLogger
import com.kuramanime.downloader.data.preferences.AppSettings
import com.kuramanime.downloader.data.preferences.SettingsRepository
import com.kuramanime.downloader.data.update.AppRelease
import com.kuramanime.downloader.data.update.InstallResult
import com.kuramanime.downloader.data.update.UpdateChecker
import com.kuramanime.downloader.data.update.UpdateInstaller
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Pesan sekali tampil untuk hasil pengecekan atau pemasangan. */
enum class UpdateNotice {
    UP_TO_DATE,
    CHECK_FAILED,
    NO_APK,
    DOWNLOAD_FAILED,
    INSTALL_PERMISSION,
    INSTALL_FAILED
}

data class UpdateUiState(
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float? = null,
    /** Rilis yang lebih baru dari versi terpasang, bila ada. */
    val latest: AppRelease? = null,
    /** APK yang sudah terunduh dan siap dipasang. */
    val apkFile: File? = null,
    val showDialog: Boolean = false,
    /** Pengecekan sudah pernah dijalankan pada sesi ini. */
    val checkedOnce: Boolean = false,
    val notice: UpdateNotice? = null
)

/**
 * Menjalankan pengecekan pembaruan, mengunduh APK, dan membuka pemasang Android.
 *
 * Pengecekan otomatis dilakukan paling sering sekali sehari saat aplikasi
 * dibuka. Rilis yang sama hanya ditawarkan sekali; pengguna yang menutup dialog
 * tidak diganggu lagi sampai versi berikutnya muncul.
 */
class UpdateViewModel(
    private val checker: UpdateChecker,
    private val installer: UpdateInstaller,
    private val settingsRepository: SettingsRepository,
    private val logger: FileLogger
) : ViewModel() {
    private val _uiState = MutableStateFlow(UpdateUiState())
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    private var downloadJob: Job? = null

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

    /** Mengunduh APK rilis lalu membuka pemasang Android. */
    fun installUpdate() {
        val state = _uiState.value
        val release = state.latest ?: return
        val downloaded = state.apkFile
        if (downloaded != null && downloaded.isFile) {
            launchInstaller(downloaded)
            return
        }
        if (downloadJob?.isActive == true) {
            return
        }
        if (release.downloadUrl == null) {
            _uiState.update { it.copy(notice = UpdateNotice.NO_APK) }
            return
        }
        downloadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isDownloading = true,
                    downloadProgress = 0f,
                    notice = null
                )
            }
            installer.download(release) { fraction ->
                _uiState.update { it.copy(downloadProgress = fraction) }
            }.onSuccess { file ->
                _uiState.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = 1f,
                        apkFile = file
                    )
                }
                launchInstaller(file)
            }.onFailure {
                _uiState.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = null,
                        notice = UpdateNotice.DOWNLOAD_FAILED
                    )
                }
            }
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

    fun clearNotice() {
        _uiState.update { it.copy(notice = null) }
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

    private fun launchInstaller(file: File) {
        val notice = when (installer.install(file)) {
            InstallResult.LAUNCHED -> null
            InstallResult.NEED_PERMISSION -> UpdateNotice.INSTALL_PERMISSION
            InstallResult.FAILED -> UpdateNotice.INSTALL_FAILED
        }
        _uiState.update { it.copy(notice = notice) }
    }

    private companion object {
        const val TAG = "Update"
        const val AUTO_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
    }
}
