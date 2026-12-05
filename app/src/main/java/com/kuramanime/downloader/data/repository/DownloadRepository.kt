package com.kuramanime.downloader.data.repository

import com.kuramanime.downloader.data.local.dao.DownloadDao
import com.kuramanime.downloader.data.local.entity.DownloadEntity
import com.kuramanime.downloader.data.local.model.DownloadStatus
import com.kuramanime.downloader.downloader.DownloadEngine
import com.kuramanime.downloader.util.formatEpisodeNumber
import kotlinx.coroutines.flow.Flow

/** Permintaan unduh satu tautan mirror. */
data class DownloadRequest(
    val animeTitle: String,
    val episode: Double?,
    val quality: String,
    val source: String,
    val url: String,
    /** Halaman episode, dipakai untuk mengambil mirror pengganti saat unduhan gagal. */
    val episodeUrl: String? = null,
    /** Sampul anime untuk antrean dan daftar unduhan selesai. */
    val posterUrl: String? = null
)

class DownloadRepository(
    private val downloadDao: DownloadDao,
    private val engine: DownloadEngine
) {
    val downloads: Flow<List<DownloadEntity>> = downloadDao.observeAll()

    val activeDownloads: Flow<List<DownloadEntity>> = downloadDao.observeByStatuses(
        listOf(DownloadStatus.PENDING, DownloadStatus.DOWNLOADING)
    )

    val failedDownloads: Flow<List<DownloadEntity>> =
        downloadDao.observeByStatus(DownloadStatus.FAILED)

    /** Melengkapi sampul baris unduhan lama dari judul yang sama. */
    suspend fun fillPosterByTitle(animeTitle: String, posterUrl: String?) {
        if (posterUrl.isNullOrBlank()) {
            return
        }
        downloadDao.fillPosterByTitle(animeTitle, posterUrl)
    }

    suspend fun enqueue(request: DownloadRequest): Long {
        // Baris dari versi lama belum menyimpan sampul. Saat anime yang sama
        // diunduh lagi, lengkapi semua barisnya supaya daftar tidak belang.
        fillPosterByTitle(request.animeTitle, request.posterUrl)
        val existing = downloadDao.findActiveByUrl(request.url, ACTIVE_STATUSES)
        if (existing != null) {
            if (existing.status == DownloadStatus.PAUSED) {
                engine.resume(existing.id)
            } else {
                engine.start(existing.id)
            }
            return existing.id
        }

        val id = downloadDao.upsert(
            DownloadEntity(
                animeTitle = request.animeTitle,
                episode = request.episode,
                quality = request.quality,
                source = request.source,
                url = request.url,
                fileName = buildFileName(request),
                episodeUrl = request.episodeUrl,
                posterUrl = request.posterUrl,
                folderUri = engine.currentFolderUri,
                status = DownloadStatus.PENDING
            )
        )
        engine.start(id)
        return id
    }

    fun pause(id: Long) = engine.pause(id)

    fun resume(id: Long) = engine.resume(id)

    fun retry(id: Long) = engine.retry(id)

    /** Batalkan sekaligus hapus berkas sementara. */
    fun cancel(id: Long) = engine.cancel(id)

    /** Hapus catatan tanpa menghapus berkas yang sudah selesai. */
    suspend fun remove(id: Long) = engine.remove(id)

    /** Hapus berkas video selesai beserta catatannya. */
    suspend fun deleteWithFile(id: Long) = engine.deleteWithFile(id)

    suspend fun delete(id: Long) {
        downloadDao.deleteById(id)
    }

    suspend fun clearFailed() {
        downloadDao.deleteByStatus(DownloadStatus.FAILED)
    }

    /**
     * Menghapus baris unduhan selesai yang lebih tua dari [hours]. Berkas video
     * tidak ikut dihapus dan tetap bisa dibuka dari tab Media.
     */
    suspend fun applyRetention(hours: Int, now: Long = System.currentTimeMillis()): Int {
        if (hours <= 0) return 0
        val cutoff = now - hours * HOUR_MILLIS
        if (cutoff <= 0L) return 0
        return downloadDao.deleteOlderThan(DownloadStatus.COMPLETED, cutoff)
    }

    /** Menghapus catatan selesai setelah berkasnya dibersihkan Smart Storage. */
    suspend fun deleteCompletedByFileName(fileName: String): Int {
        if (fileName.isBlank()) return 0
        return downloadDao.deleteByFileName(DownloadStatus.COMPLETED, fileName)
    }

    private suspend fun buildFileName(request: DownloadRequest): String {
        val episodePart = request.episode
            ?.let { " - Episode ${formatEpisodeNumber(it)}" }
            .orEmpty()
        val qualityPart = request.quality
            .trim()
            .takeIf { it.isNotEmpty() }
            ?.let { " [$it]" }
            .orEmpty()
        val base = sanitize(request.animeTitle + episodePart + qualityPart)
            .take(MAX_NAME_LENGTH)
            .trim()
            .ifBlank { "unduhan" }
        // Link mirror seperti kDrive/kTurbo tidak memuat ekstensi, jadi kualitas
        // (mis. "MKV 720p") dipakai lebih dulu agar berkas tidak salah nama.
        val extension = extensionFromQuality(request.quality) ?: extensionOf(request.url)

        var candidate = "$base.$extension"
        var index = 2
        while (downloadDao.countByFileName(candidate) > 0 && index <= MAX_NAME_TRIES) {
            candidate = "$base ($index).$extension"
            index++
        }
        return candidate
    }

    private fun sanitize(value: String): String = value
        .replace(ILLEGAL_CHARACTERS, " ")
        .replace(WHITESPACE, " ")
        .trim()

    private fun extensionFromQuality(quality: String): String? =
        QUALITY_FORMAT.find(quality)?.groupValues?.get(1)?.lowercase()

    private fun extensionOf(url: String): String {
        val segment = url.substringBefore('?').substringAfterLast('/')
        val extension = segment.substringAfterLast('.', "").lowercase()
        return if (extension in SUPPORTED_EXTENSIONS) extension else "mp4"
    }

    private companion object {
        const val MAX_NAME_LENGTH = 100
        const val MAX_NAME_TRIES = 50
        const val HOUR_MILLIS = 60L * 60L * 1000L
        val ACTIVE_STATUSES = listOf(
            DownloadStatus.PENDING,
            DownloadStatus.DOWNLOADING,
            DownloadStatus.PAUSED
        )
        val SUPPORTED_EXTENSIONS = setOf("mkv", "mp4", "webm", "m4v")
        val QUALITY_FORMAT = Regex("\\b(mkv|mp4|webm|m4v)\\b", RegexOption.IGNORE_CASE)
        val ILLEGAL_CHARACTERS = Regex("""[\\/:*?"<>|]""")
        val WHITESPACE = Regex("""\s+""")
    }
}
