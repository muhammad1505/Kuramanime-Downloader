package com.kuramanime.downloader.ui.screens.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.local.entity.DownloadEntity
import com.kuramanime.downloader.data.log.FileLogger
import com.kuramanime.downloader.data.repository.DownloadRepository
import com.kuramanime.downloader.downloader.DownloadStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DownloadsUiState(
    val isLoading: Boolean = true,
    val downloads: List<DownloadEntity> = emptyList(),
    val error: String? = null
)

class DownloadsViewModel(
    private val repository: DownloadRepository,
    private val storage: DownloadStorage,
    private val logger: FileLogger
) : ViewModel() {
    val uiState: StateFlow<DownloadsUiState> = repository.downloads
        .map { downloads -> DownloadsUiState(isLoading = false, downloads = downloads) }
        .catch { error ->
            logger.error(TAG, "Gagal memuat antrean unduhan.", error)
            emit(DownloadsUiState(isLoading = false, error = "Gagal memuat antrean unduhan."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DownloadsUiState()
        )

    fun pause(id: Long) = repository.pause(id)

    fun resume(id: Long) = repository.resume(id)

    fun retry(id: Long) = repository.retry(id)

    fun cancel(id: Long) = repository.cancel(id)

    fun remove(id: Long) {
        viewModelScope.launch {
            repository.remove(id)
        }
    }

    /** Mencari URI berkas selesai agar bisa langsung diputar dari daftar unduhan. */
    fun resolveUri(download: DownloadEntity, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val uri = withContext(Dispatchers.IO) {
                storage.findFileUri(download.folderUri, download.fileName.orEmpty())
            }
            if (uri == null) {
                logger.warn(
                    TAG,
                    "Hasil unduhan tidak ditemukan: ${download.fileName} " +
                        "(folder=${download.folderUri})"
                )
            }
            onResult(uri)
        }
    }

    private companion object {
        const val TAG = "Unduhan"
    }
}
