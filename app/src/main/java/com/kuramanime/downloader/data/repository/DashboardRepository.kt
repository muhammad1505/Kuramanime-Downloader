package com.kuramanime.downloader.data.repository

import com.kuramanime.downloader.data.local.dao.DownloadDao
import com.kuramanime.downloader.data.local.dao.HistoryDao
import com.kuramanime.downloader.data.local.dao.SubscriptionDao
import com.kuramanime.downloader.data.local.model.DownloadStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class DashboardRepository(
    private val subscriptionDao: SubscriptionDao,
    private val downloadDao: DownloadDao,
    private val historyDao: HistoryDao
) {
    fun observeStats(): Flow<DashboardStats> = combine(
        subscriptionDao.observeCount(),
        downloadDao.observeCountByStatuses(ACTIVE_DOWNLOAD_STATUSES),
        downloadDao.observeCountByStatus(DownloadStatus.FAILED),
        historyDao.observeCount(),
        downloadDao.observeCountByStatus(DownloadStatus.COMPLETED)
    ) { subscriptions, active, failed, history, completed ->
        DashboardStats(
            subscriptions = subscriptions,
            activeDownloads = active,
            failedDownloads = failed,
            historyEntries = history,
            completedDownloads = completed
        )
    }
}

private val ACTIVE_DOWNLOAD_STATUSES = listOf(
    DownloadStatus.PENDING,
    DownloadStatus.DOWNLOADING,
    DownloadStatus.PAUSED
)
