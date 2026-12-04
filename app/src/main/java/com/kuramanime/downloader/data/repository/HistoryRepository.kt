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
}
