package com.kuramanime.downloader.data.repository

import com.kuramanime.downloader.data.local.dao.SubscriptionDao
import com.kuramanime.downloader.data.local.entity.SubscriptionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class SubscriptionRepository(private val subscriptionDao: SubscriptionDao) {
    val subscriptions: Flow<List<SubscriptionEntity>> = subscriptionDao.observeAll()

    fun observe(animeUrl: String): Flow<SubscriptionEntity?> =
        subscriptionDao.observeByUrl(animeUrl)

    /**
     * Menambah atau menghapus langganan untuk satu anime.
     * Mengembalikan `true` bila langganan kini aktif.
     */
    suspend fun toggle(
        animeTitle: String,
        animeUrl: String,
        lastEpisode: Double
    ): Boolean {
        val existing = subscriptionDao.observeByUrl(animeUrl).first()
        if (existing != null) {
            subscriptionDao.deleteById(existing.id)
            return false
        }
        subscriptionDao.upsert(
            SubscriptionEntity(
                animeTitle = animeTitle,
                animeUrl = animeUrl,
                lastEpisode = lastEpisode
            )
        )
        return true
    }

    suspend fun setEnabled(id: Long, enabled: Boolean) {
        subscriptionDao.setEnabled(id, enabled, System.currentTimeMillis())
    }

    suspend fun delete(id: Long) {
        subscriptionDao.deleteById(id)
    }
}
