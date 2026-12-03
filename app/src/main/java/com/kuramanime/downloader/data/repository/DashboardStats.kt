package com.kuramanime.downloader.data.repository

data class DashboardStats(
    val subscriptions: Int = 0,
    val activeDownloads: Int = 0,
    val failedDownloads: Int = 0,
    val historyEntries: Int = 0,
    val completedDownloads: Int = 0,
    /** Jumlah ukuran berkas pada riwayat unduhan. */
    val totalBytes: Long = 0L,
    val qualityBreakdown: List<StatBreakdown> = emptyList(),
    val sourceBreakdown: List<StatBreakdown> = emptyList()
)

/** Satu baris sebaran statistik, misalnya kualitas "MKV 720p" sebanyak 3 unduhan. */
data class StatBreakdown(
    /** `null` bila data lama tidak mencatat kualitas/sumber. */
    val label: String?,
    val count: Int
)
