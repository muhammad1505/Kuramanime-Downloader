package com.kuramanime.downloader.data.repository

data class DashboardStats(
    val subscriptions: Int = 0,
    val activeDownloads: Int = 0,
    val failedDownloads: Int = 0,
    val historyEntries: Int = 0,
    val completedDownloads: Int = 0
)
