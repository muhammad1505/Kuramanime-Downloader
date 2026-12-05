package com.kuramanime.downloader.data.smartstorage

import com.kuramanime.downloader.data.log.FileLogger
import com.kuramanime.downloader.data.preferences.SettingsRepository
import com.kuramanime.downloader.data.repository.DownloadRepository
import com.kuramanime.downloader.data.repository.HistoryRepository
import com.kuramanime.downloader.downloader.DownloadStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Membersihkan riwayat lama dan berkas yang sudah selesai ditonton.
 *
 * Retensi riwayat hanya menghapus baris daftar (Unduhan/Riwayat). Berkas video
 * baru dihapus oleh Smart Storage, setelah masa tenggang, dan hanya bila ukuran
 * berkas masih sama dengan ukuran yang dicatat saat selesai ditonton. Berkas
 * yang tidak bisa dibaca atau ukurannya berubah dibiarkan agar data pengguna
 * tidak hilang karena tebakan.
 */
class SmartStorageManager(
    private val store: WatchedFileStore,
    private val storage: DownloadStorage,
    private val downloads: DownloadRepository,
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
    private val logger: FileLogger
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun markWatchedAsync(
        uri: String,
        title: String,
        sizeBytes: Long,
        downloadId: Long
    ) {
        scope.launch { runCatching { markWatched(uri, title, sizeBytes, downloadId) } }
    }

    fun runCleanupAsync() {
        scope.launch { runCatching { runCleanup() } }
    }

    suspend fun markWatched(uri: String, title: String, sizeBytes: Long, downloadId: Long) {
        if (uri.isBlank()) return
        val size = sizeBytes.takeIf { it > 0L } ?: storage.sizeOf(uri)
        if (size <= 0L) {
            logger.warn(TAG, "Penanda tonton dilewati: ukuran $uri tidak diketahui.")
            return
        }
        store.put(
            WatchedFile(
                uri = uri,
                title = title,
                sizeBytes = size,
                watchedAt = System.currentTimeMillis(),
                downloadId = downloadId
            )
        )
        logger.info(TAG, "Ditandai sudah ditonton: $title ($size byte).")
    }

    suspend fun runCleanup(now: Long = System.currentTimeMillis()) {
        val config = settings.settings.first()
        runCatching {
            val removedHistory = history.applyRetention(config.historyRetentionHours, now)
            val removedDownloads = downloads.applyRetention(config.historyRetentionHours, now)
            if (removedHistory > 0 || removedDownloads > 0) {
                logger.info(
                    TAG,
                    "Retensi riwayat: $removedDownloads baris unduhan, " +
                        "$removedHistory baris riwayat dihapus."
                )
            }
        }.onFailure { logger.error(TAG, "Gagal menerapkan retensi riwayat.", it) }

        if (!config.smartStorageEnabled) return
        val graceMillis = config.smartStorageGraceHours.coerceAtLeast(1) * HOUR_MILLIS
        val due = store.all().filter { entry ->
            entry.watchedAt > 0L &&
                now >= entry.watchedAt &&
                now - entry.watchedAt >= graceMillis
        }
        if (due.isEmpty()) return

        var deletedFiles = 0
        var reclaimed = 0L
        for (entry in due) {
            val currentSize = storage.sizeOf(entry.uri)
            if (currentSize < 0L) {
                // Berkas sudah tidak ada; penanda saja yang dibersihkan.
                store.remove(entry.uri)
                continue
            }
            if (currentSize != entry.sizeBytes) {
                logger.warn(
                    TAG,
                    "Smart Storage melewati ${entry.title}: ukuran berubah " +
                        "(${entry.sizeBytes} -> $currentSize)."
                )
                continue
            }
            val deleted = runCatching {
                storage.deleteFileByUri(entry.uri, entry.title)
            }.getOrDefault(false)
            if (!deleted) {
                logger.warn(TAG, "Smart Storage gagal menghapus ${entry.title}.")
                continue
            }
            val name = storage.displayName(entry.uri)
            if (entry.downloadId > 0L) {
                runCatching { downloads.delete(entry.downloadId) }
            } else if (!name.isNullOrBlank()) {
                // Pemutaran dari Lanjut Ditonton tidak membawa ID unduhan;
                // cocokkan catatan selesai lewat nama berkasnya.
                runCatching { downloads.deleteCompletedByFileName(name) }
            }
            runCatching { history.deleteByPath(entry.uri) }
            if (!name.isNullOrBlank()) {
                runCatching { history.deleteByFileName(name) }
            }
            store.remove(entry.uri)
            deletedFiles++
            reclaimed += entry.sizeBytes
        }
        if (deletedFiles > 0) {
            logger.info(
                TAG,
                "Smart Storage menghapus $deletedFiles berkas " +
                    "(${reclaimed / (1024 * 1024)} MB)."
            )
        }
    }

    private companion object {
        const val TAG = "SmartStorage"
        const val HOUR_MILLIS = 60L * 60L * 1000L
    }
}
