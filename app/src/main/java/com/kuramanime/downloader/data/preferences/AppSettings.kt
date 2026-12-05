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
    val lastSubscriptionCheck: Long = 0L,
    /** Periksa rilis aplikasi baru secara otomatis saat aplikasi dibuka. */
    val autoUpdateCheck: Boolean = true,
    /** Waktu pengecekan pembaruan aplikasi terakhir, 0 bila belum pernah. */
    val lastUpdateCheck: Long = 0L,
    /** Versi rilis yang sudah pernah ditawarkan agar tidak ditanya berulang. */
    val lastPromptedUpdateVersion: String? = null,
    /** Umur maksimal riwayat unduhan selesai, 0 berarti disimpan terus. */
    val historyRetentionHours: Int = 0,
    /** Hapus berkas video yang sudah selesai ditonton setelah masa tenggang. */
    val smartStorageEnabled: Boolean = false,
    /** Masa tenggang Smart Storage setelah video selesai ditonton, dalam jam. */
    val smartStorageGraceHours: Int = SettingsSanitizer.DEFAULT_SMART_GRACE_HOURS
)
