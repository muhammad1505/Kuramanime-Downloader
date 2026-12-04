package com.kuramanime.downloader.data.repository

import com.kuramanime.downloader.data.local.dao.DownloadDao
import com.kuramanime.downloader.data.local.dao.HistoryDao
import com.kuramanime.downloader.data.log.FileLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Melengkapi sampul unduhan lama yang dibuat sebelum argumen poster diteruskan
 * ke layar tautan. Berjalan sekali per proses dan dibatasi beberapa baris agar
 * tidak membebani situs saat aplikasi dibuka. Riwayat ikut diisi berdasarkan
 * judul yang sama.
 */
class PosterBackfill(
    private val downloadDao: DownloadDao,
    private val historyDao: HistoryDao,
    private val animeRepository: AnimeRepository,
    private val logger: FileLogger
) {
    private val mutex = Mutex()
    private var finished = false

    suspend fun runOnce() {
        mutex.withLock {
            if (finished) {
                return
            }
            finished = true

            val rows = try {
                downloadDao.missingPosters(MAX_ROWS)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                logger.warn(TAG, "Gagal membaca unduhan tanpa sampul: ${error.message}")
                return
            }

            for ((title, items) in rows.groupBy { it.animeTitle }) {
                val episodeUrl = items.firstNotNullOfOrNull { item ->
                    item.episodeUrl?.takeIf { it.isNotBlank() }
                } ?: continue

                val poster = try {
                    animeRepository.posterForEpisode(episodeUrl)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    logger.warn(TAG, "Gagal mengambil sampul \"$title\": ${error.message}")
                    continue
                } ?: continue

                try {
                    downloadDao.fillPosterByTitle(title, poster)
                    historyDao.fillPosterByTitle(title, poster)
                    logger.info(TAG, "Sampul \"$title\" dilengkapi dari halaman anime")
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    logger.warn(TAG, "Gagal menyimpan sampul \"$title\": ${error.message}")
                }
            }
        }
    }

    private companion object {
        const val TAG = "PosterBackfill"
        const val MAX_ROWS = 8
    }
}
