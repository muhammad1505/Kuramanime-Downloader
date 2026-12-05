package com.kuramanime.downloader.data.repository

import com.kuramanime.downloader.data.local.dao.HistoryDao
import com.kuramanime.downloader.data.local.entity.HistoryEntity
import kotlinx.coroutines.flow.Flow

class HistoryRepository(private val historyDao: HistoryDao) {
    val history: Flow<List<HistoryEntity>> = historyDao.observeAll()

    /** Melengkapi sampul riwayat lama dari judul yang sama. */
    suspend fun fillPosterByTitle(animeTitle: String, posterUrl: String?) {
        if (posterUrl.isNullOrBlank()) {
            return
        }
        historyDao.fillPosterByTitle(animeTitle, posterUrl)
    }

    suspend fun delete(id: Long) {
        historyDao.deleteById(id)
    }

    suspend fun clear() {
        historyDao.deleteAll()
    }

    suspend fun deleteByPath(filePath: String) {
        if (filePath.isNotBlank()) {
            historyDao.deleteByPath(filePath)
        }
    }

    suspend fun deleteByFileName(fileName: String) {
        if (fileName.isNotBlank()) {
            historyDao.deleteByFileName(fileName)
        }
    }

    /**
     * Menghapus baris riwayat yang lebih tua dari [hours]. Hanya daftar yang
     * dibersihkan; berkas video tetap di penyimpanan.
     */
    suspend fun applyRetention(hours: Int, now: Long = System.currentTimeMillis()): Int {
        if (hours <= 0) return 0
        val cutoff = now - hours * HOUR_MILLIS
        if (cutoff <= 0L) return 0
        return historyDao.deleteOlderThan(cutoff)
    }

    private companion object {
        const val HOUR_MILLIS = 60L * 60L * 1000L
    }
}
