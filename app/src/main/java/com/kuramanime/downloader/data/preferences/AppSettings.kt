package com.kuramanime.downloader.data.preferences

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val downloadFolderUri: String? = null,
    val defaultQuality: String? = null,
    val defaultSource: String? = null,
    val maxConnections: Int = SettingsSanitizer.DEFAULT_CONNECTIONS,
    val notificationsEnabled: Boolean = true,
    /** Jarak pengecekan episode langganan di latar belakang, dalam jam. */
    val subscriptionIntervalHours: Int = SettingsSanitizer.DEFAULT_INTERVAL_HOURS,
    /** Waktu pengecekan episode langganan terakhir, 0 bila belum pernah. */
    val lastSubscriptionCheck: Long = 0L
)
