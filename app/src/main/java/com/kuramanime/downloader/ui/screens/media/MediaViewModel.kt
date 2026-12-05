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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Berkas video hasil pindai folder, lengkap dengan judul dan sampulnya. */
data class MediaFolderVideo(
    val uri: String,
    val name: String,
    val sizeBytes: Long,
    /** Nama folder judul anime tempat berkas disimpan, bila ada. */
    val folderName: String?,
    val posterUrl: String?
) {
    /** Judul yang ditampilkan: nama folder judul, atau nama berkas lama. */
    val title: String
        get() = folderName ?: name.substringBeforeLast('.')

    /** Kunci unik berkas: judul folder + nama berkas. */
    val key: String
        get() = normalizeMediaKey(folderName, name)
}

/** Nama judul dinormalisasi supaya catatan unduhan dan nama folder saling cocok. */
internal fun normalizeMediaKey(folderOrTitle: String?, fileName: String): String =
    (folderOrTitle.orEmpty().lowercase().filter { it.isLetterOrDigit() }) +
        "|" + fileName.lowercase()

data class MediaUiState(
    val isLoading: Boolean = true,
    val continueWatching: List<WatchProgressEntity> = emptyList(),
    val videos: List<DownloadEntity> = emptyList(),
    val videoCount: Int = 0,
    val totalBytes: Long = 0L,
    val error: String? = null,
    /** Folder akses penyimpanan yang dipilih pengguna, bila ada. */
    val folderUri: String? = null,
    /** Berkas video yang terbaca langsung dari lokasi penyimpanan. */
    val folderVideos: List<MediaFolderVideo> = emptyList()
)

/**
 * Menggabungkan posisi tontonan dan berkas unduhan selesai menjadi satu
 * perpustakaan media. Berkas dipindai dari lokasi unduhan yang dikenal setelah
 * izin baca penyimpanan diberikan, tanpa langkah pilih folder manual.
 */
class MediaViewModel(
    private val downloads: DownloadRepository,
    watchProgress: WatchProgressRepository,
    private val settingsRepository: SettingsRepository,
    private val storage: DownloadStorage,
    private val logger: FileLogger
) : ViewModel() {
    private val folderVideos = MutableStateFlow<List<DownloadStorage.StorageVideo>>(emptyList())

    val uiState: StateFlow<MediaUiState> = combine(
        downloads.downloads,
        watchProgress.observeRecent(),
        settingsRepository.settings,
        folderVideos
    ) { list, progress, settings, folder ->
        val completed = list.filter { it.status == DownloadStatus.COMPLETED }
        // Satu berkas bisa punya nama sama di dua anime berbeda, jadi berkas
        // dicocokkan dengan pasangan judul + nama, bukan nama saja.
        val recordedKeys = completed
            .mapNotNull { download ->
                download.fileName?.let { normalizeMediaKey(download.animeTitle, it) }
            }
            .toSet()
        val recordedNames = completed.mapNotNull { it.fileName }.toSet()
        // Sampul diambil dari catatan unduhan judul yang sama supaya berkas
        // hasil pindai folder tidak tampil sebagai kotak kosong.
        val posterByTitle = completed
            .mapNotNull { download ->
                val poster = download.posterUrl?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                normalizeTitle(download.animeTitle) to poster
            }
            .toMap()
        // Berkas yang sudah punya catatan unduhan tidak ditampilkan dua kali.
        val scanned = folder
            .filterNot { video ->
                video.key in recordedKeys ||
                    (video.folderName == null &&
                        recordedNames.any { it.equals(video.name, ignoreCase = true) })
            }
            .map { video ->
                MediaFolderVideo(
                    uri = video.uri,
                    name = video.name,
                    sizeBytes = video.sizeBytes,
                    folderName = video.folderName,
                    posterUrl = video.folderName?.let { posterByTitle[normalizeTitle(it)] }
                )
            }
        MediaUiState(
            isLoading = false,
            continueWatching = progress.take(MAX_CONTINUE_ITEMS),
            videos = completed,
            videoCount = completed.size + scanned.size,
            totalBytes = completed.sumOf { it.totalBytes ?: 0L } +
                scanned.sumOf { it.sizeBytes },
            folderUri = settings.downloadFolderUri,
            folderVideos = scanned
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

    /**
     * Hapus berkas unduhan beserta catatannya, lalu pindai ulang folder agar
     * berkas tidak muncul lagi dari hasil pemindaian lama.
     */
    fun deleteVideo(id: Long) {
        viewModelScope.launch {
            runCatching { downloads.deleteWithFile(id) }
                .onFailure { logger.error(TAG, "Gagal menghapus berkas unduhan.", it) }
            scanFolder(uiState.value.folderUri)
        }
    }

    /** Hapus berkas yang hanya ditemukan lewat pemindaian folder. */
    fun deleteFolderVideo(video: MediaFolderVideo) {
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                storage.deleteFileByUri(video.uri, video.folderName)
            }
            if (deleted) {
                logger.info(TAG, "Berkas folder dihapus: ${video.name}")
            } else {
                logger.warn(TAG, "Berkas folder gagal dihapus: ${video.name}")
            }
            scanFolder(uiState.value.folderUri)
        }
    }

    fun removeRecord(id: Long) {
        viewModelScope.launch {
            runCatching { downloads.remove(id) }
                .onFailure { logger.error(TAG, "Gagal menghapus catatan unduhan.", it) }
            scanFolder(uiState.value.folderUri)
        }
    }

    private suspend fun scanFolder(folderUri: String?) {
        // Lokasi default selalu dipindai walau pengguna belum pernah memilih
        // folder, jadi berkas unduhan langsung muncul tanpa langkah tambahan.
        val videos = withContext(Dispatchers.IO) {
            runCatching { storage.scanVideos(folderUri) }
        }
        videos.onSuccess { list ->
            logger.info(TAG, "Lokasi penyimpanan: ${list.size} berkas video terbaca.")
            folderVideos.value = list
        }.onFailure { error ->
            logger.error(TAG, "Gagal memindai folder penyimpanan.", error)
        }
    }

    private fun normalizeTitle(value: String): String =
        value.lowercase().filter { it.isLetterOrDigit() }

    private companion object {
        const val TAG = "Media"
        const val MAX_CONTINUE_ITEMS = 5
    }
}
