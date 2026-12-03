package com.kuramanime.downloader.data.preferences

object SettingsSanitizer {
    const val MIN_CONNECTIONS = 1
    const val MAX_CONNECTIONS = 8
    const val DEFAULT_CONNECTIONS = 3

    fun normalizeMaxConnections(value: Int?): Int =
        (value ?: DEFAULT_CONNECTIONS).coerceIn(MIN_CONNECTIONS, MAX_CONNECTIONS)

    fun normalizeOptionalText(value: String?): String? =
        value?.trim()?.takeIf { it.isNotEmpty() }
}
