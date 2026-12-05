package com.kuramanime.downloader.data.preferences

object SettingsSanitizer {
    const val MIN_CONNECTIONS = 1
    const val MAX_CONNECTIONS = 8
    const val DEFAULT_CONNECTIONS = 3

    const val MIN_INTERVAL_HOURS = 1
    const val MAX_INTERVAL_HOURS = 24
    const val DEFAULT_INTERVAL_HOURS = 3

    /** Pilihan jadwal pengecekan langganan di layar Pengaturan. */
    val INTERVAL_HOURS_OPTIONS = listOf(1, 3, 6, 12, 24)

    /** 0 berarti riwayat disimpan terus. */
    val HISTORY_RETENTION_OPTIONS = listOf(0, 24, 72, 168, 720)

    val SMART_GRACE_OPTIONS = listOf(1, 24, 72, 168)
    const val DEFAULT_SMART_GRACE_HOURS = 24

    fun normalizeHistoryRetentionHours(value: Int?): Int {
        val candidate = value ?: 0
        if (candidate <= 0) return 0
        return HISTORY_RETENTION_OPTIONS
            .filter { it > 0 }
            .minByOrNull { kotlin.math.abs(it - candidate) } ?: 0
    }

    fun normalizeSmartGraceHours(value: Int?): Int =
        SMART_GRACE_OPTIONS.minByOrNull {
            kotlin.math.abs(it - (value ?: DEFAULT_SMART_GRACE_HOURS))
        } ?: DEFAULT_SMART_GRACE_HOURS

    fun normalizeMaxConnections(value: Int?): Int =
        (value ?: DEFAULT_CONNECTIONS).coerceIn(MIN_CONNECTIONS, MAX_CONNECTIONS)

    fun normalizeIntervalHours(value: Int?): Int =
        (value ?: DEFAULT_INTERVAL_HOURS).coerceIn(MIN_INTERVAL_HOURS, MAX_INTERVAL_HOURS)

    fun normalizeOptionalText(value: String?): String? =
        value?.trim()?.takeIf { it.isNotEmpty() }
}
