package com.kuramanime.downloader.data.repository

import com.kuramanime.downloader.data.local.dao.SubscriptionDao
import com.kuramanime.downloader.data.local.entity.SubscriptionEntity
import com.kuramanime.downloader.data.local.model.SubscriptionMode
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
        lastEpisode: Double,
        posterUrl: String? = null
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
                posterUrl = posterUrl,
                lastEpisode = lastEpisode
            )
        )
        return true
    }

    suspend fun setEnabled(id: Long, enabled: Boolean) {
        subscriptionDao.setEnabled(id, enabled, System.currentTimeMillis())
    }

    suspend fun setMode(id: Long, mode: SubscriptionMode) {
        subscriptionDao.setMode(id, mode, System.currentTimeMillis())
    }

    /** 0 berarti semua episode baru diunduh tanpa batas. */
    suspend fun setMaxNewEpisodes(id: Long, maxNewEpisodes: Int) {
        subscriptionDao.setMaxNewEpisodes(
            id,
            maxNewEpisodes.coerceAtLeast(0),
            System.currentTimeMillis()
        )
    }

    suspend fun setLastEpisode(id: Long, lastEpisode: Double) {
        subscriptionDao.setLastEpisode(id, lastEpisode, System.currentTimeMillis())
    }

    /** Melengkapi poster langganan lama saat detail anime berhasil dimuat. */
    suspend fun setPoster(id: Long, posterUrl: String?) {
        if (posterUrl.isNullOrBlank()) {
            return
        }
        subscriptionDao.setPoster(id, posterUrl, System.currentTimeMillis())
    }

    suspend fun delete(id: Long) {
        subscriptionDao.deleteById(id)
    }

    /** Langganan yang masih dipantau untuk episode baru. */
    suspend fun activeForCheck(): List<SubscriptionEntity> =
        subscriptionDao.getAll().filter { it.enabled && it.mode != SubscriptionMode.OFF }
}
