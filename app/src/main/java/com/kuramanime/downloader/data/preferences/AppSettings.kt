package com.kuramanime.downloader.data.preferences

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val downloadFolderUri: String? = null,
    val defaultQuality: String? = null,
    val defaultSource: String? = null,
    val maxConnections: Int = SettingsSanitizer.DEFAULT_CONNECTIONS,
    val notificationsEnabled: Boolean = true,
    /** Waktu pengecekan episode langganan terakhir, 0 bila belum pernah. */
    val lastSubscriptionCheck: Long = 0L
)
