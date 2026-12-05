package com.kuramanime.downloader.ui.screens.media

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.local.entity.DownloadEntity
import com.kuramanime.downloader.data.local.entity.WatchProgressEntity
import com.kuramanime.downloader.data.local.model.DownloadStatus
import com.kuramanime.downloader.data.log.FileLogger
import com.kuramanime.downloader.data.preferences.SettingsRepository
import com.kuramanime.downloader.data.repository.DownloadRepository
import com.kuramanime.downloader.data.repository.WatchProgressRepository
import com.kuramanime.downloader.downloader.DownloadStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MediaUiState(
    val isLoading: Boolean = true,
    val continueWatching: List<WatchProgressEntity> = emptyList(),
    val videos: List<DownloadEntity> = emptyList(),
    val totalBytes: Long = 0L,
    val error: String? = null,
    /** Folder akses penyimpanan yang dipilih pengguna, bila ada. */
    val folderUri: String? = null,
    /** Lokasi aktif yang dipindai; default `Download/Kuramanime` bila belum dipilih. */
    val folderLabel: String = "",
    val hasCustomFolder: Boolean = false,
    /** Berkas video yang terbaca langsung dari folder pilihan pengguna. */
    val folderVideos: List<DownloadStorage.StorageVideo> = emptyList(),
    val folderScanning: Boolean = false,
    val folderError: String? = null
)

/** Hasil pemindaian folder terpisah agar daftar unduhan tidak ikut dimuat ulang. */
private data class FolderState(
    val scanning: Boolean = false,
    val videos: List<DownloadStorage.StorageVideo> = emptyList(),
    val error: String? = null
)

/**
 * Menggabungkan posisi tontonan dan berkas unduhan selesai menjadi satu
 * perpustakaan media. Menu akses penyimpanan memindai folder pilihan pengguna
 * agar berkas yang sudah dipindahkan tetap bisa ditemukan dan diputar.
 */
class MediaViewModel(
    private val downloads: DownloadRepository,
    watchProgress: WatchProgressRepository,
    private val settingsRepository: SettingsRepository,
    private val storage: DownloadStorage,
    private val logger: FileLogger
) : ViewModel() {
    private val folderState = MutableStateFlow(FolderState())

    val uiState: StateFlow<MediaUiState> = combine(
        downloads.downloads,
        watchProgress.observeRecent(),
        settingsRepository.settings,
        folderState
    ) { list, progress, settings, folder ->
        val completed = list.filter { it.status == DownloadStatus.COMPLETED }
        val recordedNames = completed.mapNotNull { it.fileName }.toSet()
        MediaUiState(
            isLoading = false,
            continueWatching = progress.take(MAX_CONTINUE_ITEMS),
            videos = completed,
            totalBytes = completed.sumOf { it.totalBytes ?: 0L },
            folderUri = settings.downloadFolderUri,
            folderLabel = storage.storageLocation(settings.downloadFolderUri),
            hasCustomFolder = settings.downloadFolderUri != null,
            // Berkas yang sudah punya catatan unduhan tidak ditampilkan dua kali.
            folderVideos = folder.videos.filterNot { video ->
                recordedNames.any { it.equals(video.name, ignoreCase = true) }
            },
            folderScanning = folder.scanning,
            folderError = folder.error
        )
    }
        .catch { error ->
            logger.error(TAG, "Gagal memuat pustaka media.", error)
            emit(MediaUiState(isLoading = false, error = "Gagal memuat pustaka media."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = MediaUiState()
        )

    init {
        // Folder yang tersimpan dipindai ulang setiap kali pengguna menggantinya
        // dari menu Media atau Pengaturan.
        viewModelScope.launch {
            settingsRepository.settings
                .map { it.downloadFolderUri }
                .distinctUntilChanged()
                .collect { uri -> scanFolder(uri) }
        }
    }

    /** Mencari URI berkas di penyimpanan tanpa memblokir thread utama. */
    fun resolveUri(download: DownloadEntity, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val uri = withContext(Dispatchers.IO) {
                storage.findFileUri(download.folderUri, download.fileName.orEmpty())
            }
            if (uri == null) {
                logger.warn(
                    TAG,
                    "Berkas unduhan tidak ditemukan: ${download.fileName} " +
                        "(folder=${download.folderUri})"
                )
            }
            onResult(uri)
        }
    }

    fun setFolder(uri: String?) {
        viewModelScope.launch {
            runCatching { settingsRepository.setDownloadFolder(uri) }
                .onSuccess {
                    logger.info(TAG, "Folder akses penyimpanan disimpan: $uri")
                }
                .onFailure {
                    logger.error(TAG, "Gagal menyimpan folder akses penyimpanan.", it)
                }
        }
    }

    fun rescanFolder() {
        viewModelScope.launch {
            scanFolder(uiState.value.folderUri)
        }
    }

    fun deleteVideo(id: Long) = downloads.deleteWithFile(id)

    fun removeRecord(id: Long) = downloads.remove(id)

    private suspend fun scanFolder(folderUri: String?) {
        folderState.update { it.copy(scanning = true, error = null) }
        // Lokasi default selalu dipindai walau pengguna belum pernah memilih
        // folder, jadi berkas unduhan langsung muncul tanpa langkah tambahan.
        val videos = withContext(Dispatchers.IO) {
            runCatching { storage.scanVideos(folderUri) }
        }
        videos.onSuccess { list ->
            logger.info(TAG, "Lokasi penyimpanan: ${list.size} berkas video terbaca.")
            folderState.value = FolderState(scanning = false, videos = list)
        }.onFailure { error ->
            logger.error(TAG, "Gagal memindai folder penyimpanan.", error)
            folderState.value = FolderState(
                scanning = false,
                error = "Lokasi penyimpanan tidak bisa dibaca. Periksa izin folder."
            )
        }
    }

    private companion object {
        const val TAG = "Media"
        const val MAX_CONTINUE_ITEMS = 5
    }
}
