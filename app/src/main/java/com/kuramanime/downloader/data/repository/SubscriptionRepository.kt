package com.kuramanime.downloader.data.repository

import com.kuramanime.downloader.data.local.dao.SubscriptionDao
import com.kuramanime.downloader.data.local.entity.SubscriptionEntity
import kotlinx.coroutines.flow.Flow

class SubscriptionRepository(private val subscriptionDao: SubscriptionDao) {
    val subscriptions: Flow<List<SubscriptionEntity>> = subscriptionDao.observeAll()

    suspend fun delete(id: Long) {
        subscriptionDao.deleteById(id)
    }
}
