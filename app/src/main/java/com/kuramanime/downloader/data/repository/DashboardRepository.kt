package com.kuramanime.downloader.data.repository

import com.kuramanime.downloader.data.local.dao.DownloadDao
import com.kuramanime.downloader.data.local.dao.HistoryDao
import com.kuramanime.downloader.data.local.dao.SubscriptionDao
import com.kuramanime.downloader.data.local.entity.HistoryEntity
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
        historyDao.observeAll(),
        downloadDao.observeCountByStatus(DownloadStatus.COMPLETED)
    ) { subscriptions, active, failed, history, completed ->
        DashboardStats(
            subscriptions = subscriptions,
            activeDownloads = active,
            failedDownloads = failed,
            historyEntries = history.size,
            completedDownloads = completed,
            totalBytes = history.sumOf { entry -> entry.fileSize ?: 0L },
            qualityBreakdown = history.topBreakdown { entry -> entry.quality },
            sourceBreakdown = history.topBreakdown { entry -> entry.source }
        )
    }
}

/** Tiga nilai tersering; nilai kosong dikelompokkan sebagai satu baris tanpa label. */
private fun List<HistoryEntity>.topBreakdown(
    selector: (HistoryEntity) -> String?
): List<StatBreakdown> = groupingBy { entry ->
    selector(entry)?.trim()?.takeIf { it.isNotEmpty() }
}
    .eachCount()
    .entries
    .sortedByDescending { it.value }
    .take(BREAKDOWN_LIMIT)
    .map { StatBreakdown(label = it.key, count = it.value) }

private const val BREAKDOWN_LIMIT = 3

private val ACTIVE_DOWNLOAD_STATUSES = listOf(
    DownloadStatus.PENDING,
    DownloadStatus.DOWNLOADING,
    DownloadStatus.PAUSED
)
