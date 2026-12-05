package com.kuramanime.downloader.downloader

import android.content.Context
import com.kuramanime.downloader.data.local.dao.DownloadDao
import com.kuramanime.downloader.data.local.dao.HistoryDao
import com.kuramanime.downloader.data.local.entity.DownloadEntity
import com.kuramanime.downloader.data.local.entity.HistoryEntity
import com.kuramanime.downloader.data.local.model.DownloadStatus
import com.kuramanime.downloader.data.log.FileLogger
import com.kuramanime.downloader.data.preferences.SettingsRepository
import com.kuramanime.downloader.data.preferences.SettingsSanitizer
import com.kuramanime.downloader.data.remote.EpisodeMirror
import com.kuramanime.downloader.data.remote.MediaResolver
import com.kuramanime.downloader.data.remote.SITE_USER_AGENT
import com.kuramanime.downloader.data.remote.SiteException
import com.kuramanime.downloader.util.formatFileSize
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Ruang penyimpanan tidak cukup untuk menyelesaikan unduhan. */
private class DownloadSpaceException(message: String) : Exception(message)

/**
 * Antrean unduhan berbasis OkHttp dengan resume HTTP Range.
 *
 * Berkas ditulis ke folder pilihan pengguna (SAF) atau folder publik
 * `Download/Kuramanime`. Jumlah unduhan paralel mengikuti pengaturan
 * "Koneksi paralel".
 */
class DownloadEngine(
    context: Context,
    private val client: OkHttpClient,
    private val downloadDao: DownloadDao,
    private val historyDao: HistoryDao,
    settingsRepository: SettingsRepository,
    private val logger: FileLogger,
    /** Mengubah halaman mirror menjadi tautan media langsung. */
    private val resolver: MediaResolver,
    /** Mengambil daftar mirror terbaru untuk sebuah halaman episode. */
    private val resolveMirrors: suspend (episodeUrl: String) -> List<EpisodeMirror>
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val storage = DownloadStorage(appContext, logger)
    private val jobs = ConcurrentHashMap<Long, Job>()

    /** Folder pilihan pengguna yang dipakai untuk unduhan baru. */
    @Volatile
    var currentFolderUri: String? = null
        private set

    private var maxConnections = SettingsSanitizer.DEFAULT_CONNECTIONS
    private var semaphore = Semaphore(maxConnections)

    private val _downloading = MutableStateFlow(0)
    val downloading: StateFlow<Int> = _downloading.asStateFlow()

    init {
        scope.launch {
            runCatching {
                // Tidak ada job yang hidup setelah proses dimulai ulang, jadi entri
                // yang masih berstatus berjalan harus dipindah ke PAUSED agar bisa
                // dilanjutkan pengguna, bukan menggantung sebagai antrean kosong.
                downloadDao.replaceStatus(DownloadStatus.DOWNLOADING, DownloadStatus.PAUSED, now())
                downloadDao.replaceStatus(DownloadStatus.PENDING, DownloadStatus.PAUSED, now())
            }
        }
        scope.launch {
            settingsRepository.settings.collect { settings ->
                currentFolderUri = settings.downloadFolderUri
                if (settings.maxConnections != maxConnections) {
                    maxConnections = settings.maxConnections
                    semaphore = Semaphore(maxConnections)
                }
            }
        }
    }

    /** Memulai satu entri antrean. Tidak melakukan apa pun bila sudah berjalan. */
    fun start(id: Long) {
        if (jobs.containsKey(id)) {
            return
        }
        DownloadService.start(appContext)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                semaphore.withPermit { download(id) }
            } finally {
                jobs.remove(id)
            }
        }
        jobs[id] = job
        job.start()
    }

    fun pause(id: Long) {
        scope.launch {
            downloadDao.updateStatus(id, DownloadStatus.PAUSED, null, now())
            jobs[id]?.cancel()
        }
    }

    fun resume(id: Long) {
        scope.launch {
            // Tunggu job lama benar-benar berhenti: bila tidak, job baru bisa
            // menulis ke berkas yang sama sementara job lama belum melepas handle.
            val previous = jobs[id]
            if (previous != null) {
                previous.cancel()
                previous.join()
            }
            downloadDao.updateStatus(id, DownloadStatus.PENDING, null, now())
            start(id)
        }
    }

    fun retry(id: Long) = resume(id)

    /** Batalkan unduhan dan hapus berkas sementaranya. */
    fun cancel(id: Long) {
        scope.launch {
            stopJob(id)
            val entity = downloadDao.findById(id) ?: return@launch
            storage.delete(
                effectiveFolder(entity),
                entity.fileName.orEmpty(),
                entity.animeTitle
            )
            downloadDao.deleteById(id)
        }
    }

    /**
     * Hapus berkas video selesai beserta catatannya. Hanya dipanggil setelah
     * pengguna memberi konfirmasi eksplisit dari layar Media. Fungsi suspend
     * agar pemanggil bisa memindai ulang folder setelah berkas benar-benar hilang.
     */
    suspend fun deleteWithFile(id: Long) = withContext(Dispatchers.IO) {
        stopJob(id)
        val entity = downloadDao.findById(id) ?: return@withContext
        storage.delete(
            effectiveFolder(entity),
            entity.fileName.orEmpty(),
            entity.animeTitle
        )
        downloadDao.deleteById(id)
    }

    /** Hapus catatan unduhan. Berkas sementara ikut dihapus, berkas selesai dibiarkan. */
    suspend fun remove(id: Long) = withContext(Dispatchers.IO) {
        stopJob(id)
        val entity = downloadDao.findById(id)
        if (entity != null && entity.status != DownloadStatus.COMPLETED) {
            storage.delete(
                effectiveFolder(entity),
                entity.fileName.orEmpty(),
                entity.animeTitle
            )
        }
        downloadDao.deleteById(id)
    }

    /** Hentikan job lalu tunggu sampai selesai agar berkas tidak dihapus saat masih ditulis. */
    private suspend fun stopJob(id: Long) {
        val job = jobs[id] ?: return
        job.cancel()
        job.join()
    }

    private suspend fun download(id: Long) {
        var entity = downloadDao.findById(id) ?: return
        if (entity.status == DownloadStatus.COMPLETED) {
            return
        }
        val fileName = entity.fileName
        if (fileName.isNullOrBlank()) {
            downloadDao.updateFailure(
                id,
                DownloadStatus.FAILED,
                "Nama berkas tidak valid.",
                entity.attempts + 1,
                now()
            )
            return
        }

        logger.info(
            TAG,
            "Mulai unduh: $fileName dari ${entity.source} (${hostOf(entity.url)})"
        )
        downloadDao.updateStatus(id, DownloadStatus.DOWNLOADING, null, now())
        _downloading.update { it + 1 }
        val triedUrls = mutableSetOf(entity.url)
        try {
            var switches = 0
            var transientRetries = 0
            while (true) {
                try {
                    val result = transfer(entity, fileName, effectiveFolder(entity))
                    downloadDao.updateProgress(id, result.bytes, result.totalBytes, now())
                    downloadDao.updateStatus(id, DownloadStatus.COMPLETED, null, now())
                    historyDao.insert(
                        HistoryEntity(
                            animeTitle = entity.animeTitle,
                            episode = entity.episode,
                            quality = entity.quality,
                            source = entity.source,
                            filePath = result.filePath,
                            fileSize = result.bytes,
                            posterUrl = entity.posterUrl
                        )
                    )
                    logger.info(TAG, "Unduhan selesai: $fileName (${result.bytes} byte)")
                    return
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: DownloadSpaceException) {
                    // Mirror lain tidak akan memperbesar ruang penyimpanan.
                    recordFailure(entity, fileName, error)
                    return
                } catch (error: Exception) {
                    // Putus jaringan sesaat bukan alasan membuang berkas parsial
                    // dan pindah mirror. Ulangi tautan yang sama agar resume HTTP
                    // Range melanjutkan unduhan dari posisi terakhir.
                    if (error is IOException && transientRetries < MAX_TRANSIENT_RETRIES) {
                        transientRetries++
                        logger.warn(
                            TAG,
                            "Unduhan $fileName terputus (${error.message}), " +
                                "mencoba ulang tautan yang sama"
                        )
                        delay(TRANSIENT_RETRY_DELAY_MS * transientRetries)
                        continue
                    }
                    val alternative = if (switches < MAX_MIRROR_SWITCHES) {
                        alternativeMirror(entity, fileName, triedUrls)
                    } else {
                        null
                    }
                    if (alternative == null) {
                        recordFailure(entity, fileName, error)
                        return
                    }
                    switches++
                    transientRetries = 0
                    triedUrls += alternative.url.orEmpty()
                    logger.warn(
                        TAG,
                        "Mirror ${entity.source} gagal (${error.message}), mencoba ${alternative.label}"
                    )
                    entity = switchMirror(entity, fileName, alternative)
                }
            }
        } finally {
            _downloading.update { (it - 1).coerceAtLeast(0) }
        }
    }

    private fun effectiveFolder(entity: DownloadEntity): String? =
        entity.folderUri ?: currentFolderUri

    private suspend fun recordFailure(entity: DownloadEntity, fileName: String, error: Throwable) {
        val attempts = (downloadDao.findById(entity.id)?.attempts ?: entity.attempts) + 1
        downloadDao.updateFailure(
            entity.id,
            DownloadStatus.FAILED,
            error.message ?: "Unduhan gagal.",
            attempts,
            now()
        )
        logger.warn(TAG, "Unduhan gagal ($fileName): ${error.message}")
    }

    /** Pindah ke mirror lain: berkas parsial mirror lama dibuang agar tidak bercampur. */
    private suspend fun switchMirror(
        entity: DownloadEntity,
        fileName: String,
        mirror: EpisodeMirror
    ): DownloadEntity {
        runCatching { storage.delete(effectiveFolder(entity), fileName, entity.animeTitle) }
        val url = mirror.url ?: entity.url
        val source = mirror.label.ifBlank { entity.source }
        downloadDao.updateSource(entity.id, url, source, now())
        downloadDao.updateProgress(entity.id, 0L, null, now())
        return entity.copy(url = url, source = source)
    }

    /**
     * Mirror pengganti dengan kualitas dan ekstensi sama. Tautan diambil ulang dari
     * halaman episode karena tautan mirror situs bisa kedaluwarsa.
     */
    private suspend fun alternativeMirror(
        entity: DownloadEntity,
        fileName: String,
        triedUrls: Set<String>
    ): EpisodeMirror? {
        val page = entity.episodeUrl?.takeIf { it.isNotBlank() } ?: return null
        val extension = fileName.substringAfterLast('.', "").lowercase()
        val mirrors = runCatching { resolveMirrors(page) }.getOrNull().orEmpty()

        val candidates = mirrors.filter { mirror ->
            val url = mirror.url ?: return@filter false
            // Halaman mirror seperti kDrive/kTurbo tidak punya ekstensi berkas;
            // tautannya tetap layak dicoba karena akan di-resolve ke media.
            val mirrorExtension = extensionOf(url)
            url !in triedUrls &&
                (mirrorExtension.isEmpty() || mirrorExtension == extension) &&
                (entity.quality.isNullOrBlank() || mirror.quality == entity.quality)
        }
        if (candidates.isEmpty()) {
            return null
        }
        // Dahulukan host yang benar-benar punya alur resolve/berkas langsung.
        // Mirror seperti mypikpak hanya mengirim halaman web dan tidak boleh
        // dipilih sebelum kandidat yang bisa diunduh.
        val resolvable = candidates.filter { mirror ->
            val url = mirror.url ?: return@filter false
            resolver.canPlay(url) || extensionOf(url).isNotEmpty()
        }
        val ordered = resolvable.ifEmpty { candidates }
        return ordered.firstOrNull { hostOf(it.url) != hostOf(entity.url) }
            ?: ordered.first()
    }

    private fun extensionOf(url: String): String =
        url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").lowercase()

    private fun hostOf(url: String?): String =
        url.orEmpty().substringAfter("://").substringBefore('/').substringBefore(':')

    private suspend fun transfer(
        entity: DownloadEntity,
        fileName: String,
        folderUri: String?
    ): TransferResult {
        repeat(MAX_RANGE_ATTEMPTS) {
            val target = storage.target(folderUri, fileName, entity.animeTitle)
            transferOnce(entity, target)?.let { return it }
        }
        throw SiteException("Berkas sementara tidak cocok. Hapus lalu coba lagi.")
    }

    /** @return null bila server menolak rentang; berkas sementara sudah dihapus. */
    private suspend fun transferOnce(
        entity: DownloadEntity,
        target: DownloadStorage.Target
    ): TransferResult? {
        val folderUri = entity.folderUri ?: currentFolderUri
        val resumeFrom = target.existingBytes
        val media = resolver.resolve(entity.url)
        val request = Request.Builder()
            .url(media.url)
            .header("User-Agent", SITE_USER_AGENT)
            .header("Accept", "*/*")
            .header("Accept-Encoding", "identity")
            .header("Referer", SITE_REFERER)
            .apply {
                media.headers.forEach { (key, value) -> header(key, value) }
                if (resumeFrom > 0L) {
                    header("Range", "bytes=$resumeFrom-")
                }
            }
            .build()

        client.newCall(request).execute().use { response ->
            if (response.code == HTTP_RANGE_NOT_SATISFIABLE) {
                storage.delete(target)
                return null
            }
            if (!response.isSuccessful) {
                throw SiteException("Server tautan mengembalikan kode ${response.code}.")
            }
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            if (contentType.startsWith("text/html") || contentType.startsWith("application/xhtml")) {
                throw SiteException(
                    "Server mengirim halaman web, bukan berkas video. " +
                        "Coba mirror lain pada halaman episode."
                )
            }
            val body = response.body ?: throw SiteException("Tautan unduhan tidak memiliki isi.")

            val resumable = resumeFrom > 0L && response.code == HTTP_PARTIAL_CONTENT
            val startBytes = if (resumable) resumeFrom else 0L
            val contentLength = body.contentLength()
            val totalBytes = if (contentLength >= 0L) startBytes + contentLength else null
            ensureSpace(folderUri, contentLength)

            var output: OutputStream? = null
            try {
                output = if (resumable) storage.openForAppend(target) else storage.reset(target)
                var downloaded = startBytes
                var lastUpdate = 0L
                val buffer = ByteArray(BUFFER_SIZE)
                body.byteStream().use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) {
                            break
                        }
                        output?.write(buffer, 0, read)
                        downloaded += read

                        val timestamp = System.currentTimeMillis()
                        if (timestamp - lastUpdate >= PROGRESS_INTERVAL_MS) {
                            downloadDao.updateProgress(entity.id, downloaded, totalBytes, timestamp)
                            lastUpdate = timestamp
                        }
                    }
                }
                output?.flush()
                if (totalBytes != null && downloaded != totalBytes) {
                    throw IOException("Unduhan terputus sebelum selesai.")
                }
                // Tutup dulu sebelum melepas status pending MediaStore agar
                // ukuran akhir sudah terlihat oleh galeri dan pengelola berkas.
                output?.close()
                output = null
                storage.finish(target)
                return TransferResult(
                    bytes = downloaded,
                    totalBytes = totalBytes,
                    filePath = target.displayPath
                )
            } finally {
                runCatching { output?.close() }
            }
        }
    }

    private fun ensureSpace(folderUri: String?, requiredBytes: Long) {
        if (requiredBytes <= 0L) {
            return
        }
        val available = storage.availableBytes(folderUri) ?: return
        if (requiredBytes > available) {
            throw DownloadSpaceException(
                "Ruang penyimpanan tidak cukup: butuh ${formatFileSize(requiredBytes)}, " +
                    "tersedia ${formatFileSize(available)}."
            )
        }
    }

    private fun now(): Long = System.currentTimeMillis()

    private data class TransferResult(
        val bytes: Long,
        val totalBytes: Long?,
        val filePath: String
    )

    private companion object {
        const val TAG = "Download"
        const val BUFFER_SIZE = 64 * 1024
        const val PROGRESS_INTERVAL_MS = 500L
        const val MAX_RANGE_ATTEMPTS = 2
        const val MAX_MIRROR_SWITCHES = 2
        const val MAX_TRANSIENT_RETRIES = 1
        const val TRANSIENT_RETRY_DELAY_MS = 1_500L
        const val HTTP_PARTIAL_CONTENT = 206
        const val HTTP_RANGE_NOT_SATISFIABLE = 416
        const val SITE_REFERER = "https://kuramanime.com/"
    }
}
