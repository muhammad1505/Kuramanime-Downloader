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
import com.kuramanime.downloader.data.remote.SITE_USER_AGENT
import com.kuramanime.downloader.data.remote.SiteException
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
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Antrean unduhan berbasis OkHttp dengan resume HTTP Range.
 *
 * Berkas ditulis ke folder pilihan pengguna (SAF) atau folder aplikasi.
 * Jumlah unduhan paralel mengikuti pengaturan "Koneksi paralel".
 */
class DownloadEngine(
    context: Context,
    private val client: OkHttpClient,
    private val downloadDao: DownloadDao,
    private val historyDao: HistoryDao,
    settingsRepository: SettingsRepository,
    private val logger: FileLogger
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val storage = DownloadStorage(appContext)
    private val jobs = ConcurrentHashMap<Long, Job>()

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
            storage.delete(entity.folderUri, entity.fileName.orEmpty())
            downloadDao.deleteById(id)
        }
    }

    /** Hapus catatan unduhan. Berkas sementara ikut dihapus, berkas selesai dibiarkan. */
    fun remove(id: Long) {
        scope.launch {
            stopJob(id)
            val entity = downloadDao.findById(id)
            if (entity != null && entity.status != DownloadStatus.COMPLETED) {
                storage.delete(entity.folderUri, entity.fileName.orEmpty())
            }
            downloadDao.deleteById(id)
        }
    }

    /** Hentikan job lalu tunggu sampai selesai agar berkas tidak dihapus saat masih ditulis. */
    private suspend fun stopJob(id: Long) {
        val job = jobs[id] ?: return
        job.cancel()
        job.join()
    }

    private suspend fun download(id: Long) {
        val entity = downloadDao.findById(id) ?: return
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

        downloadDao.updateStatus(id, DownloadStatus.DOWNLOADING, null, now())
        _downloading.update { it + 1 }
        try {
            val result = transfer(entity, fileName)
            downloadDao.updateProgress(id, result.bytes, result.totalBytes, now())
            downloadDao.updateStatus(id, DownloadStatus.COMPLETED, null, now())
            historyDao.insert(
                HistoryEntity(
                    animeTitle = entity.animeTitle,
                    episode = entity.episode,
                    quality = entity.quality,
                    source = entity.source,
                    filePath = result.filePath,
                    fileSize = result.bytes
                )
            )
            logger.info(TAG, "Unduhan selesai: $fileName (${result.bytes} byte)")
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            val attempts = (downloadDao.findById(id)?.attempts ?: entity.attempts) + 1
            downloadDao.updateFailure(
                id,
                DownloadStatus.FAILED,
                error.message ?: "Unduhan gagal.",
                attempts,
                now()
            )
            logger.warn(TAG, "Unduhan gagal ($fileName): ${error.message}")
        } finally {
            _downloading.update { (it - 1).coerceAtLeast(0) }
        }
    }

    private suspend fun transfer(entity: DownloadEntity, fileName: String): TransferResult {
        repeat(MAX_RANGE_ATTEMPTS) {
            val target = storage.target(entity.folderUri, fileName)
            transferOnce(entity, target)?.let { return it }
        }
        throw SiteException("Berkas sementara tidak cocok. Hapus lalu coba lagi.")
    }

    /** @return null bila server menolak rentang; berkas sementara sudah dihapus. */
    private suspend fun transferOnce(
        entity: DownloadEntity,
        target: DownloadStorage.Target
    ): TransferResult? {
        val resumeFrom = target.existingBytes
        val request = Request.Builder()
            .url(entity.url)
            .header("User-Agent", SITE_USER_AGENT)
            .header("Accept", "*/*")
            .header("Accept-Encoding", "identity")
            .header("Referer", SITE_REFERER)
            .apply {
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
            val body = response.body ?: throw SiteException("Tautan unduhan tidak memiliki isi.")

            val resumable = resumeFrom > 0L && response.code == HTTP_PARTIAL_CONTENT
            val startBytes = if (resumable) resumeFrom else 0L
            val contentLength = body.contentLength()
            val totalBytes = if (contentLength >= 0L) startBytes + contentLength else null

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
        const val HTTP_PARTIAL_CONTENT = 206
        const val HTTP_RANGE_NOT_SATISFIABLE = 416
        const val SITE_REFERER = "https://kuramanime.com/"
    }
}
