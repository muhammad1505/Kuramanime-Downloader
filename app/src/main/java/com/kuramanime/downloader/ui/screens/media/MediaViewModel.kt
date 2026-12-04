package com.kuramanime.downloader.ui.screens.media

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.local.entity.DownloadEntity
import com.kuramanime.downloader.data.local.entity.WatchProgressEntity
import com.kuramanime.downloader.data.local.model.DownloadStatus
import com.kuramanime.downloader.data.repository.DownloadRepository
import com.kuramanime.downloader.data.repository.WatchProgressRepository
import com.kuramanime.downloader.downloader.DownloadStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MediaUiState(
    val isLoading: Boolean = true,
    val continueWatching: List<WatchProgressEntity> = emptyList(),
    val videos: List<DownloadEntity> = emptyList(),
    val totalBytes: Long = 0L,
    val error: String? = null
)

/**
 * Menggabungkan posisi tontonan dan berkas unduhan selesai menjadi satu
 * perpustakaan media. Berkas yang sudah selesai tidak lagi ditampilkan di
 * antrean Unduhan agar kedua layar tidak saling menduplikasi.
 */
class MediaViewModel(
    private val downloads: DownloadRepository,
    watchProgress: WatchProgressRepository,
    private val storage: DownloadStorage
) : ViewModel() {
    val uiState: StateFlow<MediaUiState> = combine(
        downloads.downloads,
        watchProgress.observeRecent()
    ) { list, progress ->
        val completed = list.filter { it.status == DownloadStatus.COMPLETED }
        MediaUiState(
            isLoading = false,
            continueWatching = progress.take(MAX_CONTINUE_ITEMS),
            videos = completed,
            totalBytes = completed.sumOf { it.totalBytes ?: 0L }
        )
    }
        .catch {
            emit(MediaUiState(isLoading = false, error = "Gagal memuat pustaka media."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = MediaUiState()
        )

    /** Mencari URI berkas di penyimpanan tanpa memblokir thread utama. */
    fun resolveUri(download: DownloadEntity, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val uri = withContext(Dispatchers.IO) {
                storage.findFileUri(download.folderUri, download.fileName.orEmpty())
            }
            onResult(uri)
        }
    }

    fun deleteVideo(id: Long) = downloads.deleteWithFile(id)

    fun removeRecord(id: Long) = downloads.remove(id)

    private companion object {
        const val MAX_CONTINUE_ITEMS = 5
    }
}
